from __future__ import annotations

import os
import re
import shutil
import subprocess
import threading
import time
from pathlib import Path
from typing import Any
from urllib.parse import urlparse

import httpx

from .config import OwnerSettings

TRYCF_PATTERN = re.compile(r"https://([a-zA-Z0-9-]+\.trycloudflare\.com)")


def find_cloudflared(custom_path: str = "") -> str | None:
    """Locate the cloudflared binary on Windows or PATH."""
    candidates: list[str] = []
    if custom_path.strip():
        candidates.append(custom_path.strip())
    which = shutil.which("cloudflared")
    if which:
        candidates.append(which)
    candidates.extend(
        [
            r"C:\Program Files (x86)\cloudflared\cloudflared.exe",
            r"C:\Program Files\cloudflared\cloudflared.exe",
            str(Path.home() / "scoop" / "shims" / "cloudflared.exe"),
        ]
    )
    for item in candidates:
        p = Path(item)
        if p.is_file():
            return str(p)
    return None


class CloudflareTunnelManager:
    """Supervises a local cloudflared tunnel exposing NYXIE without LAN/Wi-Fi."""

    def __init__(self, settings: OwnerSettings) -> None:
        self.settings = settings
        self._lock = threading.Lock()
        self._stop_event = threading.Event()
        self._thread: threading.Thread | None = None
        self._proc: subprocess.Popen[str] | None = None

        self.binary_path: str = find_cloudflared(settings.cloudflared_path) or ""
        self.status: str = "disabled" if not settings.cloudflare_enabled else ("starting" if self.binary_path else "missing_binary")
        self.public_url: str = ""
        self.public_host: str = ""
        self.last_error: str = ""
        self.mode: str = "token" if settings.cloudflare_tunnel_token.strip() else "quick"

    def start(self) -> None:
        self.binary_path = find_cloudflared(self.settings.cloudflared_path) or ""
        self.mode = "token" if self.settings.cloudflare_tunnel_token.strip() else "quick"
        if not self.settings.cloudflare_enabled:
            with self._lock:
                self.status = "disabled"
                self.public_url = ""
                self.public_host = ""
                self.last_error = ""
            return
        if not self.binary_path:
            with self._lock:
                self.status = "missing_binary"
                self.last_error = "cloudflared.exe not found"
            return
        if self._thread and self._thread.is_alive():
            return
        self._stop_event.clear()
        self._thread = threading.Thread(target=self._supervisor_loop, name="nyxie-cloudflared", daemon=True)
        self._thread.start()

    def stop(self) -> None:
        self._stop_event.set()
        self._terminate_proc()
        with self._lock:
            self.public_url = ""
            self.public_host = ""
            if self.status not in ("disabled", "missing_binary"):
                self.status = "stopped"

    def restart(self) -> None:
        self.stop()
        if self._thread and self._thread.is_alive():
            self._thread.join(timeout=2.5)
        self._thread = None
        self.start()

    def _terminate_proc(self) -> None:
        with self._lock:
            proc = self._proc
            self._proc = None
        if proc and proc.poll() is None:
            try:
                proc.terminate()
                proc.wait(timeout=3)
            except Exception:
                try:
                    proc.kill()
                except Exception:
                    pass

    def _supervisor_loop(self) -> None:
        flags = getattr(subprocess, "CREATE_NO_WINDOW", 0)
        while not self._stop_event.is_set() and self.settings.cloudflare_enabled:
            exe = find_cloudflared(self.settings.cloudflared_path)
            if not exe:
                with self._lock:
                    self.binary_path = ""
                    self.status = "missing_binary"
                    self.last_error = "cloudflared.exe not found"
                return

            with self._lock:
                self.binary_path = exe
                self.status = "starting"
                self.public_url = ""
                self.public_host = ""
                self.last_error = ""

            token = self.settings.cloudflare_tunnel_token.strip()
            custom_host = self.settings.cloudflare_hostname.strip().removeprefix("https://").removeprefix("http://").strip("/")
            scheme = "https" if self.settings.use_tls else "http"
            origin_url = f"{scheme}://127.0.0.1:{self.settings.port}"

            if token:
                cmd = [exe, "tunnel", "--no-autoupdate", "run", "--token", token]
            else:
                cmd = [exe, "tunnel", "--no-autoupdate", "--url", origin_url]
                if self.settings.use_tls:
                    cmd.append("--no-tls-verify")

            env = os.environ.copy()
            env["NO_AUTOUPDATE"] = "true"

            try:
                proc = subprocess.Popen(
                    cmd,
                    stdout=subprocess.PIPE,
                    stderr=subprocess.STDOUT,
                    stdin=subprocess.DEVNULL,
                    text=True,
                    encoding="utf-8",
                    errors="replace",
                    creationflags=flags,
                    env=env,
                )
            except Exception as exc:
                with self._lock:
                    self.status = "error"
                    self.last_error = str(exc)
                if self._stop_event.wait(5.0):
                    break
                continue

            with self._lock:
                self._proc = proc

            last_lines: list[str] = []
            pending_host = ""
            pending_url = ""
            registered = False
            activated = False
            try:
                assert proc.stdout is not None
                for raw_line in proc.stdout:
                    if self._stop_event.is_set():
                        break
                    line = raw_line.strip()
                    if line:
                        last_lines.append(line)
                        if len(last_lines) > 12:
                            last_lines.pop(0)

                    m = TRYCF_PATTERN.search(line)
                    if m:
                        pending_host = m.group(1)
                        pending_url = f"https://{pending_host}"
                        with self._lock:
                            self.status = "registering"
                    elif "Registered tunnel connection" in line:
                        registered = True
                        if token and custom_host and not pending_host:
                            parsed_host = urlparse(f"https://{custom_host}").hostname or custom_host
                            pending_host = parsed_host
                            pending_url = f"https://{parsed_host}"

                    if pending_host and registered and not activated:
                        activated = True
                        threading.Thread(
                            target=self._activate_when_dns_ready,
                            args=(proc, pending_host, pending_url),
                            daemon=True,
                        ).start()
            except Exception as exc:
                with self._lock:
                    self.last_error = str(exc)

            rc = proc.poll()
            self._terminate_proc()
            if self._stop_event.is_set() or not self.settings.cloudflare_enabled:
                break

            with self._lock:
                self.public_url = ""
                self.public_host = ""
                self.status = "error"
                self.last_error = f"cloudflared exited ({rc}): {last_lines[-1] if last_lines else 'restarting...'}"

            if self._stop_event.wait(5.0):
                break

    def _activate_when_dns_ready(self, proc: subprocess.Popen[str], host: str, url: str) -> None:
        """Wait briefly until Cloudflare DNS (1.1.1.1) resolves the new hostname before publishing QR."""
        for _ in range(12):
            if self._stop_event.is_set() or proc.poll() is not None:
                return
            try:
                r = httpx.get(
                    f"https://1.1.1.1/dns-query?name={host}&type=A",
                    headers={"Accept": "application/dns-json"},
                    timeout=3.0,
                )
                if r.status_code == 200:
                    data = r.json()
                    if data.get("Status") == 0 and data.get("Answer"):
                        break
            except Exception:
                pass
            if self._stop_event.wait(0.8):
                return
        with self._lock:
            if self._proc is proc and not self._stop_event.is_set():
                self.public_host = host
                self.public_url = url
                self.status = "online"
                self.last_error = ""

    def snapshot(self) -> dict[str, Any]:
        with self._lock:
            proc_alive = self._proc is not None and self._proc.poll() is None
            return {
                "enabled": bool(self.settings.cloudflare_enabled),
                "installed": bool(self.binary_path),
                "running": proc_alive,
                "status": self.status,
                "mode": self.mode,
                "public_url": self.public_url,
                "public_host": self.public_host,
                "binary_path": self.binary_path,
                "last_error": self.last_error,
            }
