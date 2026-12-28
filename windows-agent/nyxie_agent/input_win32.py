from __future__ import annotations

import ctypes
import ctypes.wintypes
from typing import Any

import pyperclip

user32 = ctypes.windll.user32

INPUT_MOUSE = 0
INPUT_KEYBOARD = 1

MOUSEEVENTF_MOVE = 0x0001
MOUSEEVENTF_LEFTDOWN = 0x0002
MOUSEEVENTF_LEFTUP = 0x0004
MOUSEEVENTF_RIGHTDOWN = 0x0008
MOUSEEVENTF_RIGHTUP = 0x0010
MOUSEEVENTF_MIDDLEDOWN = 0x0020
MOUSEEVENTF_MIDDLEUP = 0x0040
MOUSEEVENTF_WHEEL = 0x0800
MOUSEEVENTF_HWHEEL = 0x01000
MOUSEEVENTF_VIRTUALDESK = 0x4000
MOUSEEVENTF_ABSOLUTE = 0x8000

KEYEVENTF_KEYUP = 0x0002
KEYEVENTF_UNICODE = 0x0004

SM_XVIRTUALSCREEN = 76
SM_YVIRTUALSCREEN = 77
SM_CXVIRTUALSCREEN = 78
SM_CYVIRTUALSCREEN = 79


class MOUSEINPUT(ctypes.Structure):
    _fields_ = [
        ("dx", ctypes.wintypes.LONG),
        ("dy", ctypes.wintypes.LONG),
        ("mouseData", ctypes.wintypes.DWORD),
        ("dwFlags", ctypes.wintypes.DWORD),
        ("time", ctypes.wintypes.DWORD),
        ("dwExtraInfo", ctypes.POINTER(ctypes.c_ulong)),
    ]


class KEYBDINPUT(ctypes.Structure):
    _fields_ = [
        ("wVk", ctypes.wintypes.WORD),
        ("wScan", ctypes.wintypes.WORD),
        ("dwFlags", ctypes.wintypes.DWORD),
        ("time", ctypes.wintypes.DWORD),
        ("dwExtraInfo", ctypes.POINTER(ctypes.c_ulong)),
    ]


class _INPUT_UNION(ctypes.Union):
    _fields_ = [("mi", MOUSEINPUT), ("ki", KEYBDINPUT)]


class INPUT(ctypes.Structure):
    _fields_ = [("type", ctypes.wintypes.DWORD), ("union", _INPUT_UNION)]


VK_MAP: dict[str, int] = {
    "backspace": 0x08,
    "tab": 0x09,
    "enter": 0x0D,
    "return": 0x0D,
    "shift": 0x10,
    "ctrl": 0x11,
    "control": 0x11,
    "alt": 0x12,
    "pause": 0x13,
    "capslock": 0x14,
    "esc": 0x1B,
    "escape": 0x1B,
    "space": 0x20,
    "pageup": 0x21,
    "pagedown": 0x22,
    "end": 0x23,
    "home": 0x24,
    "left": 0x25,
    "up": 0x26,
    "right": 0x27,
    "down": 0x28,
    "printscreen": 0x2C,
    "insert": 0x2D,
    "del": 0x2E,
    "delete": 0x2E,
    "win": 0x5B,
    "lwin": 0x5B,
    "f1": 0x70, "f2": 0x71, "f3": 0x72, "f4": 0x73,
    "f5": 0x74, "f6": 0x75, "f7": 0x76, "f8": 0x77,
    "f9": 0x78, "f10": 0x79, "f11": 0x7A, "f12": 0x7B,
}
for _ch in "abcdefghijklmnopqrstuvwxyz0123456789":
    VK_MAP[_ch] = ord(_ch.upper())


def _send_inputs(items: list[INPUT]) -> None:
    arr = (INPUT * len(items))(*items)
    user32.SendInput(len(items), arr, ctypes.sizeof(INPUT))


def _move_norm_on_screen(nx: float, ny: float, mon_left: int, mon_top: int, mon_w: int, mon_h: int) -> None:
    vx = user32.GetSystemMetrics(SM_XVIRTUALSCREEN)
    vy = user32.GetSystemMetrics(SM_YVIRTUALSCREEN)
    vw = max(1, user32.GetSystemMetrics(SM_CXVIRTUALSCREEN))
    vh = max(1, user32.GetSystemMetrics(SM_CYVIRTUALSCREEN))

    px = mon_left + max(0.0, min(1.0, nx)) * mon_w
    py = mon_top + max(0.0, min(1.0, ny)) * mon_h
    abs_x = int(((px - vx) * 65535.0) / vw)
    abs_y = int(((py - vy) * 65535.0) / vh)
    _send_inputs(
        [
            INPUT(
                type=INPUT_MOUSE,
                union=_INPUT_UNION(
                    mi=MOUSEINPUT(
                        dx=max(0, min(65535, abs_x)),
                        dy=max(0, min(65535, abs_y)),
                        mouseData=0,
                        dwFlags=MOUSEEVENTF_MOVE | MOUSEEVENTF_ABSOLUTE | MOUSEEVENTF_VIRTUALDESK,
                        time=0,
                        dwExtraInfo=None,
                    )
                ),
            )
        ]
    )


def handle_mouse(op: str, params: dict[str, Any], mon_geo: dict[str, Any]) -> dict[str, Any]:
    if op == "move_norm":
        _move_norm_on_screen(
            float(params.get("nx", 0.5)),
            float(params.get("ny", 0.5)),
            int(mon_geo.get("left", 0)),
            int(mon_geo.get("top", 0)),
            int(mon_geo.get("width", 1920)),
            int(mon_geo.get("height", 1080)),
        )
        return {"moved": "norm"}

    if op == "move_rel":
        dx = int(round(float(params.get("dx", 0))))
        dy = int(round(float(params.get("dy", 0))))
        _send_inputs(
            [
                INPUT(
                    type=INPUT_MOUSE,
                    union=_INPUT_UNION(mi=MOUSEINPUT(dx=dx, dy=dy, mouseData=0, dwFlags=MOUSEEVENTF_MOVE, time=0, dwExtraInfo=None)),
                )
            ]
        )
        return {"moved": "rel"}

    if op == "click":
        if "nx" in params and "ny" in params:
            _move_norm_on_screen(
                float(params["nx"]),
                float(params["ny"]),
                int(mon_geo.get("left", 0)),
                int(mon_geo.get("top", 0)),
                int(mon_geo.get("width", 1920)),
                int(mon_geo.get("height", 1080)),
            )
        button = params.get("button", "left")
        down_flag, up_flag = {
            "left": (MOUSEEVENTF_LEFTDOWN, MOUSEEVENTF_LEFTUP),
            "right": (MOUSEEVENTF_RIGHTDOWN, MOUSEEVENTF_RIGHTUP),
            "middle": (MOUSEEVENTF_MIDDLEDOWN, MOUSEEVENTF_MIDDLEUP),
        }.get(button, (MOUSEEVENTF_LEFTDOWN, MOUSEEVENTF_LEFTUP))
        count = 2 if params.get("double") else int(params.get("count", 1))
        events: list[INPUT] = []
        for _ in range(count):
            events.append(INPUT(type=INPUT_MOUSE, union=_INPUT_UNION(mi=MOUSEINPUT(0, 0, 0, down_flag, 0, None))))
            events.append(INPUT(type=INPUT_MOUSE, union=_INPUT_UNION(mi=MOUSEINPUT(0, 0, 0, up_flag, 0, None))))
        _send_inputs(events)
        return {"click": button, "count": count}

    if op in ("down", "up"):
        button = params.get("button", "left")
        flag = {
            ("left", "down"): MOUSEEVENTF_LEFTDOWN,
            ("left", "up"): MOUSEEVENTF_LEFTUP,
            ("right", "down"): MOUSEEVENTF_RIGHTDOWN,
            ("right", "up"): MOUSEEVENTF_RIGHTUP,
            ("middle", "down"): MOUSEEVENTF_MIDDLEDOWN,
            ("middle", "up"): MOUSEEVENTF_MIDDLEUP,
        }.get((button, op), MOUSEEVENTF_LEFTDOWN)
        _send_inputs([INPUT(type=INPUT_MOUSE, union=_INPUT_UNION(mi=MOUSEINPUT(0, 0, 0, flag, 0, None)))])
        return {"button": button, "state": op}

    if op == "scroll":
        dy = int(params.get("dy", 0))
        dx = int(params.get("dx", 0))
        events = []
        if dy:
            events.append(INPUT(type=INPUT_MOUSE, union=_INPUT_UNION(mi=MOUSEINPUT(0, 0, dy & 0xFFFFFFFF, MOUSEEVENTF_WHEEL, 0, None))))
        if dx:
            events.append(INPUT(type=INPUT_MOUSE, union=_INPUT_UNION(mi=MOUSEINPUT(0, 0, dx & 0xFFFFFFFF, MOUSEEVENTF_HWHEEL, 0, None))))
        if events:
            _send_inputs(events)
        return {"dx": dx, "dy": dy}

    raise ValueError(f"Unsupported mouse op: {op}")


def type_unicode_text(text: str) -> int:
    events: list[INPUT] = []
    for ch in text:
        if ch == "\n":
            events.append(INPUT(type=INPUT_KEYBOARD, union=_INPUT_UNION(ki=KEYBDINPUT(0x0D, 0, 0, 0, None))))
            events.append(INPUT(type=INPUT_KEYBOARD, union=_INPUT_UNION(ki=KEYBDINPUT(0x0D, 0, KEYEVENTF_KEYUP, 0, None))))
            continue
        code = ord(ch)
        events.append(INPUT(type=INPUT_KEYBOARD, union=_INPUT_UNION(ki=KEYBDINPUT(0, code, KEYEVENTF_UNICODE, 0, None))))
        events.append(INPUT(type=INPUT_KEYBOARD, union=_INPUT_UNION(ki=KEYBDINPUT(0, code, KEYEVENTF_UNICODE | KEYEVENTF_KEYUP, 0, None))))
    if events:
        _send_inputs(events)
    return len(text)


def press_hotkey(keys: list[str]) -> list[str]:
    vks = [VK_MAP[k.lower()] for k in keys if k.lower() in VK_MAP]
    if not vks:
        raise ValueError(f"No valid virtual keys in {keys}")
    events = [INPUT(type=INPUT_KEYBOARD, union=_INPUT_UNION(ki=KEYBDINPUT(vk, 0, 0, 0, None))) for vk in vks]
    events.extend(
        INPUT(type=INPUT_KEYBOARD, union=_INPUT_UNION(ki=KEYBDINPUT(vk, 0, KEYEVENTF_KEYUP, 0, None)))
        for vk in reversed(vks)
    )
    _send_inputs(events)
    return keys


def get_clipboard() -> str:
    return pyperclip.paste() or ""


def set_clipboard(text: str) -> int:
    pyperclip.copy(text)
    return len(text)
