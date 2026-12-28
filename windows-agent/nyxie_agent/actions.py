from __future__ import annotations

import ctypes
import os
import shutil
import subprocess
import urllib.parse
import webbrowser
from typing import Any

from .input_win32 import press_hotkey

user32 = ctypes.windll.user32
HWND_BROADCAST = 0xFFFF
WM_SYSCOMMAND = 0x0112
SC_MONITORPOWER = 0xF170

VK_MEDIA_NEXT_TRACK = 0xB0
VK_MEDIA_PREV_TRACK = 0xB1
VK_MEDIA_PLAY_PAUSE = 0xB3
VK_VOLUME_MUTE = 0xAD
KEYEVENTF_EXTENDEDKEY = 0x0001
KEYEVENTF_KEYUP = 0x0002


def _send_vk(vk: int) -> None:
    user32.keybd_event(vk, 0, KEYEVENTF_EXTENDEDKEY, 0)
    user32.keybd_event(vk, 0, KEYEVENTF_EXTENDEDKEY | KEYEVENTF_KEYUP, 0)


def set_master_volume(level: int | None = None, toggle_mute: bool = False) -> dict[str, Any]:
    if toggle_mute:
        _send_vk(VK_VOLUME_MUTE)
        return {"toggled_mute": True}
    if level is not None:
        clamped = max(0, min(100, int(level)))
        try:
            import comtypes
            from ctypes import POINTER, cast
            from comtypes import CLSCTX_ALL
            from pycaw.pycaw import AudioUtilities, IAudioEndpointVolume

            comtypes.CoInitialize()
            try:
                devices = AudioUtilities.GetSpeakers()
                interface = devices.Activate(IAudioEndpointVolume._iid_, CLSCTX_ALL, None)
                vol = cast(interface, POINTER(IAudioEndpointVolume))
                vol.SetMasterVolumeLevelScalar(clamped / 100.0, None)
                return {"volume": clamped}
            finally:
                comtypes.CoUninitialize()
        except Exception as exc:
            return {"volume": clamped, "error": str(exc)}
    return {}


def execute_deck_action(action_id: str, params: dict[str, Any] | None = None) -> dict[str, Any]:
    params = params or {}

    if action_id == "app.terminal":
        exe = shutil.which("wt") or shutil.which("cmd")
        subprocess.Popen([exe or "cmd.exe"])
        return {"launched": "Terminal"}

    if action_id == "app.vscode":
        cand = shutil.which("code") or os.path.expandvars(r"%LOCALAPPDATA%\Programs\Microsoft VS Code\Code.exe")
        subprocess.Popen([cand])
        return {"launched": "VS Code"}

    if action_id == "app.browser":
        webbrowser.open_new_tab("https://www.google.com")
        return {"launched": "Browser"}

    if action_id == "app.files":
        subprocess.Popen(["explorer.exe"])
        return {"launched": "File Explorer"}

    if action_id == "app.spotify":
        os.startfile("spotify:")  # type: ignore[attr-defined]
        return {"launched": "Spotify"}

    if action_id == "app.discord":
        disc = os.path.expandvars(r"%LOCALAPPDATA%\Discord\Update.exe")
        if os.path.exists(disc):
            subprocess.Popen([disc, "--processStart", "Discord.exe"])
        else:
            webbrowser.open_new_tab("https://discord.com/app")
        return {"launched": "Discord"}

    if action_id == "app.snip":
        press_hotkey(["win", "shift", "s"])
        return {"triggered": "Snipping Tool"}

    if action_id == "app.taskmgr":
        subprocess.Popen(["taskmgr.exe"])
        return {"launched": "Task Manager"}

    if action_id == "app.settings":
        os.startfile("ms-settings:")  # type: ignore[attr-defined]
        return {"launched": "Windows Settings"}

    if action_id == "system.mute":
        return set_master_volume(toggle_mute=True)

    if action_id == "system.screen_off":
        user32.SendMessageW(HWND_BROADCAST, WM_SYSCOMMAND, SC_MONITORPOWER, 2)
        return {"screen": "off"}

    if action_id == "system.lock":
        user32.LockWorkStation()
        return {"locked": True}

    if action_id == "system.sleep":
        ctypes.windll.powrprof.SetSuspendState(False, True, False)
        return {"sleep": True}

    if action_id == "system.restart":
        subprocess.Popen(["shutdown", "/r", "/t", "5"])
        return {"restarting_in_sec": 5}

    if action_id == "system.shutdown":
        subprocess.Popen(["shutdown", "/s", "/t", "5"])
        return {"shutting_down_in_sec": 5}

    if action_id == "media.play_pause":
        _send_vk(VK_MEDIA_PLAY_PAUSE)
        return {"media": "play_pause"}

    if action_id == "media.next":
        _send_vk(VK_MEDIA_NEXT_TRACK)
        return {"media": "next"}

    if action_id == "media.prev":
        _send_vk(VK_MEDIA_PREV_TRACK)
        return {"media": "prev"}

    if action_id == "media.volume":
        return set_master_volume(level=int(params.get("level", 50)))

    if action_id == "media.vol_delta":
        delta = int(params.get("delta", 5))
        try:
            import comtypes
            from ctypes import POINTER, cast
            from comtypes import CLSCTX_ALL
            from pycaw.pycaw import AudioUtilities, IAudioEndpointVolume

            comtypes.CoInitialize()
            try:
                devices = AudioUtilities.GetSpeakers()
                interface = devices.Activate(IAudioEndpointVolume._iid_, CLSCTX_ALL, None)
                vol = cast(interface, POINTER(IAudioEndpointVolume))
                cur = round(vol.GetMasterVolumeLevelScalar() * 100)
                nxt = max(0, min(100, cur + delta))
                vol.SetMasterVolumeLevelScalar(nxt / 100.0, None)
                return {"volume": nxt}
            finally:
                comtypes.CoUninitialize()
        except Exception as exc:
            return {"error": str(exc)}

    if action_id == "app.custom":
        target = str(params.get("custom_path", "")).strip()
        if not target:
            raise ValueError("Missing custom application path or URL")
        if target.startswith(("http://", "https://")):
            webbrowser.open_new_tab(target)
            return {"opened_url": target}
        if not os.path.exists(target) and not shutil.which(target):
            raise ValueError(f"Application path not found: {target}")
        os.startfile(target)  # type: ignore[attr-defined]
        return {"launched_custom": target}

    if action_id == "browser.search":
        query = str(params.get("query", "")).strip()
        if not query:
            raise ValueError("Missing search query")
        engine = str(params.get("engine", "google")).lower()
        q = urllib.parse.quote_plus(query)
        urls = {
            "google": f"https://www.google.com/search?q={q}",
            "youtube": f"https://www.youtube.com/results?search_query={q}",
            "github": f"https://github.com/search?q={q}",
            "duckduckgo": f"https://duckduckgo.com/?q={q}",
            "bing": f"https://www.bing.com/search?q={q}",
            "chatgpt": f"https://chatgpt.com/?q={q}",
            "claude": f"https://claude.ai/new?q={q}",
            "gemini": f"https://gemini.google.com/app",
            "perplexity": f"https://www.perplexity.ai/search?q={q}",
        }
        url = urls.get(engine, urls["google"])
        webbrowser.open_new_tab(url)
        return {"searched": query, "engine": engine, "url": url}

    if action_id == "browser.open":
        url = str(params.get("url", "")).strip()
        if not url:
            raise ValueError("Missing URL")
        if not url.startswith(("http://", "https://")):
            url = "https://" + url
        webbrowser.open_new_tab(url)
        return {"opened": url}

    raise ValueError(f"Unknown deck action: {action_id}")
