from __future__ import annotations

import ipaddress
import json
import shutil
import socket
import subprocess
from pathlib import Path
from typing import Any

import psutil

try:
    from zeroconf import IPVersion, ServiceInfo, Zeroconf
except Exception:  # pragma: no cover - optional runtime fallback
    IPVersion = None  # type: ignore[assignment]
    ServiceInfo = None  # type: ignore[assignment]
    Zeroconf = None  # type: ignore[assignment]

TAILSCALE_CIDR = ipaddress.ip_network("100.64.0.0/10")


def find_tailscale_binary() -> str | None:
    """Locate the official Tailscale CLI binary if installed."""
    for cand in (
        shutil.which("tailscale"),
        r"C:\Program Files\Tailscale\tailscale.exe",
        r"C:\Program Files (x86)\Tailscale\tailscale.exe",
    ):
        if cand and Path(cand).is_file():
            return str(cand)
    return None


def _detect_tailscale_if_ips() -> list[str]:
    ips: list[str] = []
    try:
        for iface, addrs in psutil.net_if_addrs().items():
            for addr in addrs:
                if addr.family != socket.AF_INET:
                    continue
                try:
                    ip_obj = ipaddress.ip_address(addr.address)
                    if ip_obj in TAILSCALE_CIDR or "tailscale" in iface.lower():
                        ips.append(addr.address)
                except ValueError:
                    continue
    except Exception:
        pass
    return ips


def detect_tailscale_status(port: int = 8765, use_tls: bool = True) -> dict[str, Any]:
    """Inspect official Tailscale client availability, Tailscale IP, MagicDNS hostname, and route mode."""
    exe = find_tailscale_binary()
    if_ips = _detect_tailscale_if_ips()
    result: dict[str, Any] = {
        "installed": bool(exe or if_ips),
        "running": False,
        "backend_state": "NotInstalled" if not (exe or if_ips) else "Unknown",
        "tailscale_ip": if_ips[0] if if_ips else "",
        "magic_dns": "",
        "http_url": "",
        "ws_control_url": "",
        "direct_peers": 0,
        "relayed_peers": 0,
        "setup_hint": (
            "Install the official Tailscale app on Windows & Android (sign into the same account) for zero-config encrypted access anywhere."
            if not exe
            else ""
        ),
    }

    if exe:
        try:
            proc = subprocess.run(
                [exe, "status", "--json"],
                capture_output=True,
                text=True,
                timeout=2.2,
                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
            )
            if proc.returncode == 0 and proc.stdout.strip():
                data = json.loads(proc.stdout)
                backend_state = str(data.get("BackendState", "Unknown"))
                result["backend_state"] = backend_state
                result["running"] = backend_state == "Running"

                self_node = data.get("Self") or {}
                ts_ips = [ip for ip in (self_node.get("TailscaleIPs") or []) if ":" not in str(ip)]
                if ts_ips:
                    result["tailscale_ip"] = str(ts_ips[0])

                dns_name = str(self_node.get("DNSName") or "").rstrip(".")
                if dns_name:
                    result["magic_dns"] = dns_name

                direct = 0
                relayed = 0
                for peer in (data.get("Peer") or {}).values():
                    if not peer.get("Online"):
                        continue
                    if peer.get("CurAddr"):
                        direct += 1
                    elif peer.get("Relay"):
                        relayed += 1
                result["direct_peers"] = direct
                result["relayed_peers"] = relayed

                if not result["running"]:
                    result["setup_hint"] = f"Tailscale is {backend_state}. Open Tailscale and sign in to activate remote access."
        except Exception:
            if if_ips:
                result["running"] = True
                result["backend_state"] = "InterfaceActive"
    elif if_ips:
        result["running"] = True
        result["backend_state"] = "InterfaceActive"

    scheme = "https" if use_tls else "http"
    ws_scheme = "wss" if use_tls else "ws"
    target_host = result["magic_dns"] or result["tailscale_ip"]
    if result["running"] and target_host:
        result["http_url"] = f"{scheme}://{target_host}:{port}"
        result["ws_control_url"] = f"{ws_scheme}://{target_host}:{port}/ws/control"

    return result


class MdnsAdvertiser:
    """Broadcasts NYXIE over local LAN via mDNS/DNS-SD (_nyxie._tcp.local.) for Find My Laptop."""

    SERVICE_TYPE = "_nyxie._tcp.local."

    def __init__(self, pc_id: str, pc_name: str, lan_ip: str, port: int, use_tls: bool, cert_sha256: str = "") -> None:
        self.pc_id = pc_id
        self.pc_name = pc_name
        self.lan_ip = lan_ip
        self.port = port
        self.use_tls = use_tls
        self.cert_sha256 = cert_sha256
        self._zc: Zeroconf | None = None
        self._info: ServiceInfo | None = None

    def start(self) -> bool:
        if Zeroconf is None or ServiceInfo is None:
            return False
        if self._zc is not None:
            return True
        try:
            safe_name = "".join(c if (c.isalnum() or c in "-_") else "-" for c in self.pc_name).strip("-") or "NYXIE-PC"
            service_name = f"{safe_name}-{self.pc_id[-4:]}.{self.SERVICE_TYPE}"
            props = {
                b"v": b"2",
                b"pc_id": self.pc_id.encode("utf-8"),
                b"pc_name": self.pc_name.encode("utf-8"),
                b"tls": b"1" if self.use_tls else b"0",
                b"host": self.lan_ip.encode("utf-8"),
                b"fp": self.cert_sha256[:16].encode("utf-8"),
            }
            self._info = ServiceInfo(
                self.SERVICE_TYPE,
                service_name,
                addresses=[socket.inet_aton(self.lan_ip)],
                port=self.port,
                properties=props,
                server=f"{safe_name}.local.",
            )
            self._zc = Zeroconf(ip_version=IPVersion.V4Only)
            self._zc.register_service(self._info, allow_name_change=True)
            return True
        except Exception:
            self.stop()
            return False

    def stop(self) -> None:
        if self._zc is not None:
            try:
                if self._info is not None:
                    self._zc.unregister_service(self._info)
            except Exception:
                pass
            try:
                self._zc.close()
            except Exception:
                pass
        self._zc = None
        self._info = None
