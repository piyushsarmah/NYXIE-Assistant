from __future__ import annotations

import ctypes
import ctypes.wintypes
import io
from typing import Any

import mss
from PIL import Image, ImageDraw


class _POINT(ctypes.Structure):
    _fields_ = [("x", ctypes.c_long), ("y", ctypes.c_long)]


def _get_cursor_pos() -> tuple[int, int]:
    pt = _POINT()
    if ctypes.windll.user32.GetCursorPos(ctypes.byref(pt)):
        return int(pt.x), int(pt.y)
    return 0, 0


def capture_screen_jpeg(
    monitor_index: int = 1,
    max_width: int = 1280,
    quality: int = 65,
    draw_cursor: bool = True,
) -> tuple[bytes, dict[str, Any]]:
    """Capture real Windows desktop frame and encode as JPEG bytes with geometry metadata."""
    with mss.MSS() as sct:
        monitors = sct.monitors
        idx = monitor_index if 0 <= monitor_index < len(monitors) else 1
        mon = monitors[idx]
        raw = sct.grab(mon)
        img = Image.frombytes("RGB", raw.size, raw.bgra, "raw", "BGRX")

        orig_w, orig_h = img.size
        if draw_cursor:
            cx, cy = _get_cursor_pos()
            rel_x = cx - mon["left"]
            rel_y = cy - mon["top"]
            if 0 <= rel_x < orig_w and 0 <= rel_y < orig_h:
                draw = ImageDraw.Draw(img)
                r = 7
                draw.ellipse((rel_x - r, rel_y - r, rel_x + r, rel_y + r), outline="#00E5FF", width=2)
                draw.ellipse((rel_x - 2, rel_y - 2, rel_x + 2, rel_y + 2), fill="#FFFFFF")

        if max_width > 0 and orig_w > max_width:
            scale = max_width / float(orig_w)
            new_h = max(1, int(orig_h * scale))
            img = img.resize((max_width, new_h), Image.Resampling.BILINEAR)

        buf = io.BytesIO()
        img.save(buf, format="JPEG", quality=max(20, min(95, quality)), optimize=False)
        meta = {
            "monitor": idx,
            "left": mon["left"],
            "top": mon["top"],
            "width": orig_w,
            "height": orig_h,
            "stream_width": img.size[0],
            "stream_height": img.size[1],
            "monitor_count": len(monitors) - 1,
        }
        return buf.getvalue(), meta
