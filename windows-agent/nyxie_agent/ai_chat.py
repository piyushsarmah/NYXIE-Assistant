from __future__ import annotations

import ast
import asyncio
import operator
import os
import re
import shutil
import subprocess
from datetime import datetime
from pathlib import Path
from typing import Any, Awaitable, Callable

import httpx

from .actions import execute_deck_action
from .config import OwnerSettings

_OPS = {
    ast.Add: operator.add,
    ast.Sub: operator.sub,
    ast.Mult: operator.mul,
    ast.Div: operator.truediv,
    ast.Pow: operator.pow,
    ast.USub: operator.neg,
}

API_KEY_PORTALS = {
    "claude": "https://console.anthropic.com/",
    "openai": "https://platform.openai.com/api-keys",
    "gemini": "https://aistudio.google.com/apikey",
}


def _safe_eval_math(expr: str) -> float | None:
    try:
        node = ast.parse(expr, mode="eval").body

        def _eval(n: ast.AST) -> float:
            if isinstance(n, ast.Constant) and isinstance(n.value, (int, float)):
                return float(n.value)
            if isinstance(n, ast.BinOp) and type(n.op) in _OPS:
                return _OPS[type(n.op)](_eval(n.left), _eval(n.right))
            if isinstance(n, ast.UnaryOp) and type(n.op) in _OPS:
                return _OPS[type(n.op)](_eval(n.operand))
            raise ValueError("Unsupported")

        return _eval(node)
    except Exception:
        return None


async def list_ollama_models(ollama_url: str) -> dict[str, Any]:
    url = ollama_url.rstrip("/") + "/api/tags"
    try:
        async with httpx.AsyncClient(timeout=1.5) as client:
            r = await client.get(url)
            if r.status_code == 200:
                models = [m.get("name", "") for m in r.json().get("models", []) if m.get("name")]
                return {"running": True, "models": models}
    except Exception:
        pass
    return {"running": False, "models": []}


def detect_cli_tools() -> dict[str, dict[str, Any]]:
    """Detect official Claude Code, OpenAI Codex, and Gemini CLI binaries & local config presence."""
    home = Path.home()
    specs = {
        "claude": ("claude", home / ".claude", "npm install -g @anthropic-ai/claude-code && claude"),
        "codex": ("codex", home / ".codex", "npm install -g @openai/codex && codex login"),
        "gemini": ("gemini", home / ".gemini", "npm install -g @google/gemini-cli && gemini"),
    }
    out: dict[str, dict[str, Any]] = {}
    for pid, (cmd, cfg_dir, setup_cmd) in specs.items():
        path = shutil.which(cmd)
        configured = cfg_dir.exists() and any(cfg_dir.iterdir()) if cfg_dir.exists() else False
        out[pid] = {
            "installed": bool(path),
            "path": path or "",
            "configured": configured,
            "internet_required": True,
            "setup_hint": setup_cmd,
        }
    return out


async def detect_ai_capabilities(settings: OwnerSettings) -> dict[str, Any]:
    ollama = await list_ollama_models(settings.ollama_url)
    clis = detect_cli_tools()
    return {
        "provider": settings.ai_provider,
        "execution_mode": settings.ai_execution_mode,
        "model": settings.ai_model,
        "offline_builtin": {"available": True, "internet_required": False},
        "ollama": {**ollama, "internet_required": False},
        "clis": clis,
        "api_keys": {
            "openai": bool(settings.openai_api_key.strip()),
            "gemini": bool(settings.gemini_api_key.strip()),
            "claude": bool(settings.claude_api_key.strip()),
        },
        "portals": API_KEY_PORTALS,
    }


def _try_desktop_command_routing(
    prompt: str,
    telemetry: dict[str, Any] | None,
    coding: dict[str, Any] | None,
) -> dict[str, Any] | None:
    """
    Deterministic intent router: matches structured local desktop, search, media,
    hardware query, and math commands without passing arbitrary strings to a shell.
    """
    low = prompt.strip().lower()

    # 1. Explicit web search
    m_search = re.search(r"^(?:search\s+(?:google\s+)?(?:for\s+)?|google\s+)(.+)$", low)
    if m_search:
        q = prompt.strip()[m_search.start(1) :].strip()
        execute_deck_action("browser.search", {"query": q, "engine": "google"})
        return {"reply": f"Opened Google Search on your PC for: \"{q}\".", "action": "browser.search", "mode": "router"}

    # 2. Allowlisted app launching & safe immediate desktop actions
    app_map = {
        "terminal": "app.terminal",
        "vs code": "app.vscode",
        "visual studio code": "app.vscode",
        "vscode": "app.vscode",
        "chrome": "app.browser",
        "browser": "app.browser",
        "file explorer": "app.files",
        "files": "app.files",
        "spotify": "app.spotify",
        "discord": "app.discord",
        "snipping": "app.snip",
        "snip": "app.snip",
        "task manager": "app.taskmgr",
        "settings": "app.settings",
        "lock": "system.lock",
        "mute": "system.mute",
    }
    if any(low.startswith(p) or f" {p}" in low for p in ("open ", "launch ", "start ", "lock ", "mute ")):
        for key, act in app_map.items():
            if key in low:
                execute_deck_action(act)
                return {"reply": f"Executed '{key.title()}' on your Windows PC.", "action": act, "mode": "router"}

    # 3. Media controls
    m_vol = re.search(r"volume\s+(?:to\s+)?(\d+)", low)
    if m_vol:
        lvl = max(0, min(100, int(m_vol.group(1))))
        execute_deck_action("media.volume", {"level": lvl})
        return {"reply": f"Set Windows volume to {lvl}%.", "action": "media.volume", "mode": "router"}

    if any(k in low for k in ("play music", "pause music", "pause the music", "play/pause", "resume music")):
        execute_deck_action("media.play_pause")
        return {"reply": "Toggled media playback on your PC.", "action": "media.play_pause", "mode": "router"}
    if "next track" in low or "next song" in low:
        execute_deck_action("media.next")
        return {"reply": "Skipped to next track on your PC.", "action": "media.next", "mode": "router"}
    if "previous track" in low or "previous song" in low:
        execute_deck_action("media.prev")
        return {"reply": "Returned to previous track on your PC.", "action": "media.prev", "mode": "router"}

    # 4. Real hardware status queries
    if any(k in low for k in ("cpu", "gpu", "ram", "memory", "storage", "disk", "ping", "temp", "telemetry", "my pc status")):
        t = telemetry or {}
        cpu = t.get("cpu", {})
        gpu = t.get("gpu", {})
        ram = t.get("ram", {})
        disk = t.get("storage", {})
        net = t.get("network", {})
        cpu_temp = f"{cpu.get('temp_c')}°C" if cpu.get("temp_c") is not None else "Sensor unavailable"
        gpu_temp = f"{gpu.get('temp_c')}°C" if gpu.get("temp_c") is not None else "Unavailable"
        return {
            "reply": (
                f"Real-Time Windows Hardware Status:\n"
                f"• CPU: {cpu.get('usage', 0)}% ({cpu_temp})\n"
                f"• GPU: {gpu.get('usage', 0)}% ({gpu_temp})\n"
                f"• RAM: {ram.get('used_gb', 0)} / {ram.get('total_gb', 0)} GB ({ram.get('percent', 0)}%)\n"
                f"• Storage (C:): {disk.get('used_gb') or '--'} / {disk.get('total_gb') or '--'} GB\n"
                f"• Network: ↓ {net.get('down_mbs', 0)} MB/s · Ping: {net.get('ping_ms') or '--'} ms"
            ),
            "action": None,
            "mode": "telemetry",
        }

    # 5. Simple offline arithmetic
    m_math = re.match(r"^(?:what\s+is\s+|calc(?:ulate)?\s+)?([0-9\.\+\-\*\/\(\)\s]+)\??$", low)
    if m_math:
        val = _safe_eval_math(m_math.group(1))
        if val is not None:
            formatted = int(val) if val.is_integer() else round(val, 4)
            return {"reply": f"Result: {formatted}", "action": None, "mode": "offline"}

    return None


def _offline_reply(
    prompt: str,
    telemetry: dict[str, Any] | None,
    coding: dict[str, Any] | None,
) -> dict[str, Any]:
    routed = _try_desktop_command_routing(prompt, telemetry, coding)
    if routed is not None:
        return routed

    low = prompt.strip().lower()
    if any(k in low for k in ("time", "date")):
        now = datetime.now()
        return {"reply": f"Local time is {now.strftime('%I:%M %p')} on {now.strftime('%A, %d %B %Y')}.", "action": None}

    return {
        "reply": (
            "NYXIE Offline Router handled this locally. Built-in offline mode supports real hardware queries, "
            "Google Search, media playback, app launching, and math.\n"
            "For conversational AI:\n"
            "• 100% Offline LLM: install Ollama (`ollama run llama3.2`) and pick Ollama.\n"
            "• Cloud / CLI Agents (internet required): install Claude/Codex/Gemini CLI or configure an API key in Settings."
        ),
        "action": None,
    }


async def _run_cli_prompt(provider: str, prompt: str) -> dict[str, Any]:
    clis = detect_cli_tools()
    info = clis.get(provider)
    if not info or not info["installed"]:
        return {
            "reply": (
                f"{provider.title()} CLI is not installed on your Windows PC.\n"
                f"Setup command: `{info['setup_hint'] if info else ''}`\n"
                "Note: Consumer subscriptions do not include API credits automatically; CLI tools authenticate separately and require internet access."
            ),
            "action": None,
            "error": "cli_missing",
        }

    exe = info["path"]
    if provider == "claude":
        cmd = [exe, "-p", prompt]
    elif provider == "codex":
        cmd = [exe, "exec", prompt]
    elif provider == "gemini":
        cmd = [exe, "-p", prompt]
    else:
        return {"reply": f"No CLI adapter for {provider}.", "action": None, "error": "unsupported"}

    flags = getattr(subprocess, "CREATE_NO_WINDOW", 0)
    try:
        proc = await asyncio.create_subprocess_exec(
            *cmd,
            stdout=asyncio.subprocess.PIPE,
            stderr=asyncio.subprocess.PIPE,
            creationflags=flags,
        )
        stdout, stderr = await asyncio.wait_for(proc.communicate(), timeout=60.0)
        out_txt = stdout.decode("utf-8", errors="replace").strip()
        err_txt = stderr.decode("utf-8", errors="replace").strip()
        if proc.returncode != 0:
            return {
                "reply": f"{provider.title()} CLI returned exit code {proc.returncode}: {err_txt or out_txt or 'Check CLI login/quota.'}",
                "action": None,
                "error": "cli_error",
            }
        return {"reply": out_txt or "(Empty response from CLI)", "action": None, "mode": "cli"}
    except asyncio.TimeoutError:
        return {"reply": f"{provider.title()} CLI timed out after 60s.", "action": None, "error": "timeout"}
    except Exception as exc:
        return {"reply": f"{provider.title()} CLI error: {exc}", "action": None, "error": "cli_exception"}


async def chat_with_ai(
    prompt: str,
    provider: str,
    model: str,
    settings: OwnerSettings,
    history: list[dict[str, Any]],
    telemetry: dict[str, Any] | None = None,
    coding: dict[str, Any] | None = None,
    on_chunk: Callable[[str], Awaitable[None]] | None = None,
) -> dict[str, Any]:
    prov = (provider or settings.ai_provider or "offline").lower()
    if prov == "chatgpt":
        prov = "openai"
    if prov == "codex" and not shutil.which("codex") and settings.openai_api_key.strip():
        prov = "openai"
    exec_mode = (settings.ai_execution_mode or "auto").lower()
    mdl = (model or settings.ai_model or "").strip()

    # Deterministic command routing always runs locally first for explicit desktop commands
    routed = _try_desktop_command_routing(prompt, telemetry, coding)
    if routed is not None:
        return routed

    if prov == "offline" or exec_mode == "offline":
        return _offline_reply(prompt, telemetry, coding)

    if prov == "ollama":
        base = settings.ollama_url.rstrip("/")
        use_model = mdl if mdl and mdl != "nyxie-offline" else "llama3.2"
        msgs = [{"role": "system", "content": "You are NYXIE, a concise private desktop AI companion."}]
        for h in history[-8:]:
            msgs.append({"role": h["role"], "content": h["content"]})
        msgs.append({"role": "user", "content": prompt})
        try:
            async with httpx.AsyncClient(timeout=60.0) as client:
                r = await client.post(
                    f"{base}/api/chat",
                    json={"model": use_model, "messages": msgs, "stream": False},
                )
                r.raise_for_status()
                content = r.json().get("message", {}).get("content", "")
                return {"reply": content or "(Empty response from Ollama)", "action": None, "mode": "ollama"}
        except Exception as exc:
            return {
                "reply": (
                    f"Could not reach local Ollama at {base} ({exc}). "
                    "Start Ollama locally for 100% offline LLM chat, or switch providers."
                ),
                "action": None,
                "error": "ollama_unreachable",
            }

    # CLI execution when explicitly selected OR in auto mode when no API key is set and CLI exists
    clis = detect_cli_tools()
    has_api_key = {
        "claude": bool(settings.claude_api_key.strip()),
        "openai": bool(settings.openai_api_key.strip()),
        "codex": bool(settings.openai_api_key.strip()),
        "gemini": bool(settings.gemini_api_key.strip()),
    }.get(prov, False)

    cli_id = "codex" if prov == "openai" and not has_api_key and clis["codex"]["installed"] else prov
    if exec_mode == "cli" or (exec_mode == "auto" and not has_api_key and cli_id in clis and clis[cli_id]["installed"]):
        return await _run_cli_prompt(cli_id, prompt)

    # API-based providers (explicitly never fall back silently to a different provider)
    if prov in ("openai", "codex"):
        if not settings.openai_api_key.strip():
            return {
                "reply": (
                    "OpenAI API key is not configured (and `codex` CLI is unavailable). "
                    f"Get an API key at {API_KEY_PORTALS['openai']} and save it in NYXIE AI Settings."
                ),
                "action": None,
                "error": "missing_key",
            }
        use_model = mdl if mdl and mdl != "nyxie-offline" else "gpt-4o-mini"
        msgs = [{"role": "system", "content": "You are NYXIE, a concise personal desktop assistant."}]
        for h in history[-8:]:
            msgs.append({"role": h["role"], "content": h["content"]})
        msgs.append({"role": "user", "content": prompt})
        try:
            async with httpx.AsyncClient(timeout=45.0) as client:
                r = await client.post(
                    "https://api.openai.com/v1/chat/completions",
                    headers={"Authorization": f"Bearer {settings.openai_api_key.strip()}"},
                    json={"model": use_model, "messages": msgs},
                )
                r.raise_for_status()
                text = r.json()["choices"][0]["message"]["content"]
                if on_chunk:
                    await on_chunk(text)
                return {"reply": text, "action": None, "mode": "api"}
        except httpx.HTTPStatusError as exc:
            return {"reply": f"OpenAI API error HTTP {exc.response.status_code}: Check key/quota/model '{use_model}'.", "action": None, "error": "api_error"}
        except Exception as exc:
            return {"reply": f"OpenAI network error: {exc}", "action": None, "error": "network_error"}

    if prov == "gemini":
        if not settings.gemini_api_key.strip():
            return {
                "reply": (
                    "Google Gemini API key is not configured (and `gemini` CLI is unavailable). "
                    f"Get an API key at {API_KEY_PORTALS['gemini']} and save it in NYXIE AI Settings."
                ),
                "action": None,
                "error": "missing_key",
            }
        use_model = mdl if mdl and mdl != "nyxie-offline" else "gemini-2.5-flash"
        url = f"https://generativelanguage.googleapis.com/v1beta/models/{use_model}:generateContent?key={settings.gemini_api_key.strip()}"
        try:
            async with httpx.AsyncClient(timeout=45.0) as client:
                r = await client.post(url, json={"contents": [{"parts": [{"text": prompt}]}]})
                r.raise_for_status()
                text = r.json()["candidates"][0]["content"]["parts"][0]["text"]
                if on_chunk:
                    await on_chunk(text)
                return {"reply": text, "action": None, "mode": "api"}
        except httpx.HTTPStatusError as exc:
            return {"reply": f"Gemini API error HTTP {exc.response.status_code}: Check API key/quota/model '{use_model}'.", "action": None, "error": "api_error"}
        except Exception as exc:
            return {"reply": f"Gemini network error: {exc}", "action": None, "error": "network_error"}

    if prov == "claude":
        if not settings.claude_api_key.strip():
            return {
                "reply": (
                    "Anthropic Claude API key is not configured (and `claude` CLI is unavailable). "
                    f"Get an API key at {API_KEY_PORTALS['claude']} and save it in NYXIE AI Settings."
                ),
                "action": None,
                "error": "missing_key",
            }
        use_model = mdl if mdl and mdl != "nyxie-offline" else "claude-3-7-sonnet-latest"
        try:
            async with httpx.AsyncClient(timeout=45.0) as client:
                r = await client.post(
                    "https://api.anthropic.com/v1/messages",
                    headers={
                        "x-api-key": settings.claude_api_key.strip(),
                        "anthropic-version": "2023-06-01",
                        "content-type": "application/json",
                    },
                    json={"model": use_model, "max_tokens": 1024, "messages": [{"role": "user", "content": prompt}]},
                )
                r.raise_for_status()
                text = r.json()["content"][0]["text"]
                if on_chunk:
                    await on_chunk(text)
                return {"reply": text, "action": None, "mode": "api"}
        except httpx.HTTPStatusError as exc:
            return {"reply": f"Claude API error HTTP {exc.response.status_code}: Check API key/quota/model '{use_model}'.", "action": None, "error": "api_error"}
        except Exception as exc:
            return {"reply": f"Claude network error: {exc}", "action": None, "error": "network_error"}

    return {"reply": f"Unsupported AI provider '{prov}'.", "action": None, "error": "unsupported"}
