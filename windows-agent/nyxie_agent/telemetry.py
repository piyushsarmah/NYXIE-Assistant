from __future__ import annotations

import asyncio
import base64
import ctypes
import io
import json
import re
import subprocess
import time
from collections import deque
from typing import Any

import httpx
import psutil
from PIL import Image


class TelemetryCollector:
    def __init__(self, history_len: int = 40) -> None:
        self.cpu_hist: deque[float] = deque(maxlen=history_len)
        self.gpu_hist: deque[float] = deque(maxlen=history_len)
        self.ram_hist: deque[float] = deque(maxlen=history_len)
        self.net_hist: deque[float] = deque(maxlen=history_len)
        self._last_net = psutil.net_io_counters()
        self._last_ts = time.time()
        self._last_hw_ts = 0.0
        self._last_ping_ts = 0.0
        self._last_media_ts = 0.0
        self._last_weather_ts = 0.0
        self._last_bat_ts = 0.0
        self._cached_gpu: dict[str, Any] = {
            "name": "GPU",
            "usage": 0.0,
            "temp_c": None,
            "power_w": None,
            "fan_pct": None,
            "clock_mhz": None,
            "mem_used_mb": None,
            "mem_total_mb": None,
        }
        self._cached_cpu_temp: float | None = None
        self._cached_storage: dict[str, Any] = {"used_gb": None, "total_gb": None, "percent": None}
        self._cached_ping_ms: float | None = None
        self._cached_media: dict[str, Any] = {
            "source": "MEDIA",
            "title": "Nothing Playing",
            "artist": "Windows Audio",
            "playing": False,
            "volume": 50,
            "muted": False,
            "position_sec": 0,
            "duration_sec": 0,
            "art_b64": "",
        }
        self._last_art_key: str = ""
        self._last_art_b64: str = ""
        self._cached_weather: dict[str, Any] = {
            "city": "Local",
            "temp_c": None,
            "condition": "Offline",
            "high_c": None,
            "low_c": None,
            "feels_c": None,
            "aqi": None,
            "pm25": None,
            "pm10": None,
            "o3": None,
            "no2": None,
            "sunrise": "06:30",
            "sunset": "18:00",
            "forecast": [],
        }
        self._cached_batteries: list[dict[str, Any]] = []
        psutil.cpu_percent(interval=None)

    def _query_nvidia_sync(self) -> dict[str, Any] | None:
        try:
            res = subprocess.run(
                [
                    "nvidia-smi",
                    "--query-gpu=name,utilization.gpu,temperature.gpu,power.draw,fan.speed,clocks.current.graphics,memory.used,memory.total",
                    "--format=csv,noheader,nounits",
                ],
                capture_output=True,
                text=True,
                timeout=1.5,
                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
            )
            if res.returncode != 0 or not res.stdout.strip():
                return None
            parts = [p.strip() for p in res.stdout.strip().splitlines()[0].split(",")]
            if len(parts) < 6:
                return None

            def _num(v: str) -> float | None:
                try:
                    return round(float(v), 1)
                except Exception:
                    return None

            def _int_num(v: str) -> int | None:
                try:
                    return int(round(float(v)))
                except Exception:
                    return None

            return {
                "name": parts[0],
                "usage": _num(parts[1]) or 0.0,
                "temp_c": _num(parts[2]),
                "power_w": _num(parts[3]),
                "fan_pct": _num(parts[4]),
                "clock_mhz": _int_num(parts[5]),
                "mem_used_mb": _int_num(parts[6]) if len(parts) > 6 else None,
                "mem_total_mb": _int_num(parts[7]) if len(parts) > 7 else None,
            }
        except Exception:
            return None

    def _query_cpu_temp_sync(self) -> float | None:
        try:
            if hasattr(psutil, "sensors_temperatures"):
                temps = psutil.sensors_temperatures()  # type: ignore[attr-defined]
                if temps:
                    for entries in temps.values():
                        if entries and getattr(entries[0], "current", None):
                            return round(float(entries[0].current), 1)
        except Exception:
            pass
        return None

    def _query_storage_sync(self) -> dict[str, Any]:
        try:
            du = psutil.disk_usage("C:\\")
            return {
                "used_gb": round(du.used / (1024**3), 1),
                "total_gb": round(du.total / (1024**3), 1),
                "percent": round(du.percent, 1),
            }
        except Exception:
            return {"used_gb": None, "total_gb": None, "percent": None}

    def _query_volume_sync(self) -> tuple[int, bool]:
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
                return round(vol.GetMasterVolumeLevelScalar() * 100), bool(vol.GetMute())
            finally:
                comtypes.CoUninitialize()
        except Exception:
            return 50, False

    async def _query_media_winrt(self) -> dict[str, Any]:
        vol_lvl, muted = await asyncio.to_thread(self._query_volume_sync)
        info: dict[str, Any] = {
            "source": "WINDOWS MEDIA",
            "title": "Nothing Playing",
            "artist": "System Audio",
            "playing": False,
            "volume": vol_lvl,
            "muted": muted,
            "position_sec": 0,
            "duration_sec": 0,
            "art_b64": "",
        }
        try:
            from winrt.windows.media.control import (
                GlobalSystemMediaTransportControlsSessionManager as GSMTC,
                GlobalSystemMediaTransportControlsSessionPlaybackStatus as PlayStatus,
            )
            from winrt.windows.storage.streams import DataReader

            mgr = await GSMTC.request_async()
            sess = mgr.get_current_session() if mgr else None
            if sess is not None:
                props = await sess.try_get_media_properties_async()
                pb = sess.get_playback_info()
                tl = sess.get_timeline_properties()
                app_id = str(sess.source_app_user_model_id or "Media").split("!")[0].replace(".exe", "")
                title = (props.title or "").strip() if props else ""
                if title:
                    info["source"] = app_id.upper()
                    info["title"] = title
                    info["artist"] = (props.artist or "").strip() or app_id
                    info["playing"] = pb.playback_status == PlayStatus.PLAYING if pb else False
                    if tl:
                        info["position_sec"] = max(0, int(tl.position.total_seconds()))
                        info["duration_sec"] = max(0, int(tl.end_time.total_seconds()))

                    art_key = f"{info['source']}:{title}:{info['artist']}"
                    if art_key == self._last_art_key and self._last_art_b64:
                        info["art_b64"] = self._last_art_b64
                    elif props and props.thumbnail is not None:
                        try:
                            stream = await props.thumbnail.open_read_async()
                            size = int(stream.size)
                            if 0 < size <= 2_000_000:
                                reader = DataReader(stream)
                                await reader.load_async(size)
                                raw = bytes(reader.read_bytes(size))
                                reader.close()
                                img = Image.open(io.BytesIO(raw)).convert("RGB")
                                img.thumbnail((96, 96), Image.Resampling.LANCZOS)
                                buf = io.BytesIO()
                                img.save(buf, format="JPEG", quality=76)
                                self._last_art_key = art_key
                                self._last_art_b64 = base64.b64encode(buf.getvalue()).decode("ascii")
                                info["art_b64"] = self._last_art_b64
                        except Exception:
                            pass
        except Exception:
            pass
        return info

    def _query_batteries_sync(self) -> list[dict[str, Any]]:
        items: list[dict[str, Any]] = []
        try:
            bat = psutil.sensors_battery()
            if bat is not None:
                items.append(
                    {
                        "name": "Laptop Battery",
                        "percent": round(bat.percent),
                        "plugged": bool(bat.power_plugged),
                        "kind": "laptop",
                    }
                )
        except Exception:
            pass
        return items

    def _ping_sync(self) -> float | None:
        try:
            res = subprocess.run(
                ["ping", "-n", "1", "-w", "800", "1.1.1.1"],
                capture_output=True,
                text=True,
                timeout=1.4,
                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
            )
            m = re.search(r"time[=<]\s*(\d+(?:\.\d+)?)\s*ms", res.stdout, re.IGNORECASE)
            if m:
                return float(m.group(1))
        except Exception:
            pass
        return None

    async def _refresh_weather(self) -> None:
        try:
            async with httpx.AsyncClient(timeout=4.0) as client:
                geo = await client.get("https://ipapi.co/json/")
                lat, lon, city = 28.6139, 77.2090, "Local"
                if geo.status_code == 200:
                    g = geo.json()
                    lat = float(g.get("latitude", lat))
                    lon = float(g.get("longitude", lon))
                    city = str(g.get("city") or city)
                w_url = (
                    f"https://api.open-meteo.com/v1/forecast?latitude={lat}&longitude={lon}"
                    "&current=temperature_2m,apparent_temperature,weather_code"
                    "&daily=temperature_2m_max,temperature_2m_min,sunrise,sunset,weather_code"
                    "&timezone=auto&forecast_days=5"
                )
                aqi_url = (
                    f"https://air-quality-api.open-meteo.com/v1/air-quality?latitude={lat}&longitude={lon}"
                    "&current=european_aqi,pm2_5,pm10,ozone,nitrogen_dioxide"
                )
                wr, ar = await asyncio.gather(client.get(w_url), client.get(aqi_url))
                if wr.status_code == 200:
                    wd = wr.json()
                    cur = wd.get("current", {})
                    daily = wd.get("daily", {})
                    fc = []
                    dates = daily.get("time", [])
                    highs = daily.get("temperature_2m_max", [])
                    lows = daily.get("temperature_2m_min", [])
                    codes = daily.get("weather_code", [])
                    for i in range(min(4, len(dates))):
                        fc.append(
                            {
                                "day": dates[i],
                                "high": round(highs[i]) if i < len(highs) else None,
                                "low": round(lows[i]) if i < len(lows) else None,
                                "code": codes[i] if i < len(codes) else 0,
                            }
                        )
                    self._cached_weather.update(
                        {
                            "city": city,
                            "temp_c": round(cur.get("temperature_2m", 0)),
                            "feels_c": round(cur.get("apparent_temperature", 0)),
                            "condition": _wmo_label(int(cur.get("weather_code", 0))),
                            "high_c": round(highs[0]) if highs else None,
                            "low_c": round(lows[0]) if lows else None,
                            "sunrise": str(daily.get("sunrise", ["06:30"])[0])[-5:],
                            "sunset": str(daily.get("sunset", ["18:00"])[0])[-5:],
                            "forecast": fc,
                        }
                    )
                if ar.status_code == 200:
                    ac = ar.json().get("current", {})
                    self._cached_weather.update(
                        {
                            "aqi": ac.get("european_aqi"),
                            "pm25": round(ac.get("pm2_5", 0)),
                            "pm10": round(ac.get("pm10", 0)),
                            "o3": round(ac.get("ozone", 0)),
                            "no2": round(ac.get("nitrogen_dioxide", 0)),
                        }
                    )
        except Exception:
            pass

    async def sample(self) -> dict[str, Any]:
        now = time.time()
        dt = max(0.1, now - self._last_ts)

        cpu_pct = round(psutil.cpu_percent(interval=None), 1)
        per_core = [round(x, 1) for x in psutil.cpu_percent(interval=None, percpu=True)]
        vm = psutil.virtual_memory()
        ram_used_gb = round(vm.used / (1024**3), 1)
        ram_total_gb = round(vm.total / (1024**3), 1)

        net = psutil.net_io_counters()
        down_mbs = max(0.0, round((net.bytes_recv - self._last_net.bytes_recv) / (dt * 1024 * 1024), 2))
        up_kbs = max(0.0, round((net.bytes_sent - self._last_net.bytes_sent) / (dt * 1024), 1))
        self._last_net = net
        self._last_ts = now

        if now - self._last_hw_ts >= 2.0:
            self._last_hw_ts = now
            nv = await asyncio.to_thread(self._query_nvidia_sync)
            if nv:
                self._cached_gpu = nv
            self._cached_cpu_temp = await asyncio.to_thread(self._query_cpu_temp_sync)
            self._cached_storage = await asyncio.to_thread(self._query_storage_sync)

        if now - self._last_ping_ts >= 3.0:
            self._last_ping_ts = now
            self._cached_ping_ms = await asyncio.to_thread(self._ping_sync)

        if now - self._last_media_ts >= 1.5:
            self._last_media_ts = now
            self._cached_media = await self._query_media_winrt()

        if now - self._last_bat_ts >= 10.0:
            self._last_bat_ts = now
            self._cached_batteries = await asyncio.to_thread(self._query_batteries_sync)

        if now - self._last_weather_ts >= 900.0:
            self._last_weather_ts = now
            asyncio.create_task(self._refresh_weather())

        self.cpu_hist.append(cpu_pct)
        self.gpu_hist.append(float(self._cached_gpu.get("usage", 0.0)))
        self.ram_hist.append(round(vm.percent, 1))
        self.net_hist.append(down_mbs)

        return {
            "cpu": {
                "usage": cpu_pct,
                "temp_c": self._cached_cpu_temp,
                "per_core": per_core,
                "history": list(self.cpu_hist),
            },
            "gpu": {
                **self._cached_gpu,
                "history": list(self.gpu_hist),
            },
            "ram": {
                "used_gb": ram_used_gb,
                "total_gb": ram_total_gb,
                "percent": round(vm.percent, 1),
                "history": list(self.ram_hist),
            },
            "storage": self._cached_storage,
            "network": {
                "down_mbs": down_mbs,
                "up_kbs": up_kbs,
                "ping_ms": self._cached_ping_ms,
                "history": list(self.net_hist),
            },
            "media": self._cached_media,
            "weather": self._cached_weather,
            "batteries": self._cached_batteries,
        }


def _wmo_label(code: int) -> str:
    if code == 0:
        return "Clear sky"
    if code in (1, 2):
        return "Mostly clear"
    if code == 3:
        return "Overcast"
    if code in (45, 48):
        return "Foggy"
    if code in (51, 53, 55, 61, 63, 65, 80, 81, 82):
        return "Rain"
    if code in (71, 73, 75, 85, 86):
        return "Snow"
    if code >= 95:
        return "Thunderstorm"
    return "Cloudy"
