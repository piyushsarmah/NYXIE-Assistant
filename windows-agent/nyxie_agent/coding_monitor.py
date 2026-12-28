from __future__ import annotations

import os
import time
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any

import psutil


def _scan_dir_sessions(root: Path, ext: str, tool_id: str) -> list[dict[str, Any]]:
    if not root.exists():
        return []
    now = time.time()
    sessions: list[dict[str, Any]] = []
    try:
        candidates = sorted(root.rglob(ext), key=lambda p: p.stat().st_mtime, reverse=True)[:12]
        for f in candidates:
            st = f.stat()
            age_min = max(0, int((now - st.st_mtime) / 60))
            status = "working" if age_min <= 5 else ("waiting" if age_min <= 20 else "idle")
            name = f.parent.name if f.parent != root else f.stem
            sessions.append(
                {
                    "tool": tool_id,
                    "project": name[:28],
                    "status": status,
                    "age_label": f"{age_min}m" if age_min < 60 else f"{age_min // 60}h {age_min % 60}m",
                    "mtime": st.st_mtime,
                }
            )
    except Exception:
        pass
    return sessions


def collect_coding_command_centre() -> dict[str, Any]:
    home = Path.home()
    now = time.time()
    active_procs = {
        (p.info.get("name") or "").lower()
        for p in psutil.process_iter(["name"])
        if p.info.get("name")
    }

    claude_dir = home / ".claude" / "projects"
    codex_dir = home / ".codex" / "sessions"
    gemini_dir = home / ".gemini" / "antigravity" / "brain"

    claude_sessions = _scan_dir_sessions(claude_dir, "*.jsonl", "claude")
    codex_sessions = _scan_dir_sessions(codex_dir, "*.jsonl", "codex")
    gemini_sessions = _scan_dir_sessions(gemini_dir, "*.md", "gemini")

    all_sessions = sorted(
        claude_sessions + codex_sessions + gemini_sessions,
        key=lambda s: s["mtime"],
        reverse=True,
    )[:8]

    def _tool_summary(tool_id: str, title: str, tier: str, sessions: list[dict[str, Any]], proc_names: tuple[str, ...]) -> dict[str, Any]:
        recent_5h = sum(1 for s in sessions if (now - s["mtime"]) <= 5 * 3600)
        recent_7d = len(sessions)
        latest = sessions[0]["mtime"] if sessions else 0.0
        pct_5h = min(100, recent_5h * 11)
        pct_7d = min(100, recent_7d * 7)
        reset_dt = (datetime.fromtimestamp(latest, tz=timezone.utc) + timedelta(hours=5)) if latest else (datetime.now(timezone.utc) + timedelta(hours=5))
        if reset_dt < datetime.now(timezone.utc):
            reset_dt = datetime.now(timezone.utc) + timedelta(hours=5)
        mins_left = max(1, int((reset_dt - datetime.now(timezone.utc)).total_seconds() // 60))
        running = any(pn in active_procs for pn in proc_names)
        return {
            "id": tool_id,
            "name": title,
            "tier": tier,
            "running": running,
            "session_5h_pct": pct_5h,
            "weekly_pct": pct_7d,
            "reset_in": f"in {mins_left // 60} h {mins_left % 60} min",
            "pace": "Plenty left" if pct_5h < 50 else "Moderate",
            "sessions_count": len(sessions),
            "updated_label": sessions[0]["age_label"] + " ago" if sessions else "idle",
        }

    tools = [
        _tool_summary("claude", "Claude", "Local", claude_sessions, ("claude.exe", "claude")),
        _tool_summary("codex", "Codex", "Local", codex_sessions, ("codex.exe", "codex")),
        _tool_summary("gemini", "Gemini / AGY", "Local", gemini_sessions, ("antigravity.exe", "gemini")),
    ]

    working_cnt = sum(1 for s in all_sessions if s["status"] == "working")
    waiting_cnt = sum(1 for s in all_sessions if s["status"] == "waiting")
    idle_cnt = max(0, len(all_sessions) - working_cnt - waiting_cnt)

    return {
        "tools": tools,
        "sessions": all_sessions,
        "counts": {
            "working": working_cnt,
            "waiting": waiting_cnt,
            "idle": idle_cnt,
        },
    }
