from __future__ import annotations

import hashlib
import io
import ipaddress
import json
import secrets
import socket
import time
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any

import qrcode
from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.x509.oid import NameOID

from .config import OwnerSettings
from .network_discovery import detect_tailscale_status
from .storage import NyxieStorage


def detect_lan_ip() -> str:
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            s.connect(("8.8.8.8", 80))
            ip = s.getsockname()[0]
            if ip and not ip.startswith("127."):
                return ip
    except Exception:
        pass
    try:
        return socket.gethostbyname(socket.gethostname())
    except Exception:
        return "127.0.0.1"


def ensure_tls_certificate(certs_dir: Path, lan_ip: str) -> tuple[Path, Path, str]:
    """Generate a self-signed TLS cert with SANs for localhost and LAN IP, returning (cert, key, sha256)."""
    certs_dir.mkdir(parents=True, exist_ok=True)
    cert_path = certs_dir / "nyxie-cert.pem"
    key_path = certs_dir / "nyxie-key.pem"

    if not cert_path.exists() or not key_path.exists():
        private_key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
        subject = issuer = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "NYXIE Personal Agent")])
        san_entries: list[x509.GeneralName] = [
            x509.DNSName("localhost"),
            x509.IPAddress(ipaddress.ip_address("127.0.0.1")),
        ]
        for candidate in (lan_ip, *[]):
            try:
                san_entries.append(x509.IPAddress(ipaddress.ip_address(candidate)))
            except ValueError:
                pass
        ts_info = detect_tailscale_status()
        ts_ip = str(ts_info.get("tailscale_ip") or "")
        ts_dns = str(ts_info.get("magic_dns") or "")
        if ts_ip:
            try:
                san_entries.append(x509.IPAddress(ipaddress.ip_address(ts_ip)))
            except ValueError:
                pass
        if ts_dns:
            san_entries.append(x509.DNSName(ts_dns))

        now = datetime.now(timezone.utc)
        cert = (
            x509.CertificateBuilder()
            .subject_name(subject)
            .issuer_name(issuer)
            .public_key(private_key.public_key())
            .serial_number(x509.random_serial_number())
            .not_valid_before(now - timedelta(minutes=5))
            .not_valid_after(now + timedelta(days=825))
            .add_extension(x509.SubjectAlternativeName(san_entries), critical=False)
            .sign(private_key, hashes.SHA256())
        )
        key_path.write_bytes(
            private_key.private_bytes(
                encoding=serialization.Encoding.PEM,
                format=serialization.PrivateFormat.TraditionalOpenSSL,
                encryption_algorithm=serialization.NoEncryption(),
            )
        )
        cert_path.write_bytes(cert.public_bytes(serialization.Encoding.PEM))

    loaded_cert = x509.load_pem_x509_certificate(cert_path.read_bytes())
    fp = hashlib.sha256(loaded_cert.public_bytes(serialization.Encoding.DER)).hexdigest()
    return cert_path, key_path, fp


class SecurityManager:
    def __init__(
        self,
        settings: OwnerSettings,
        storage: NyxieStorage,
        cert_fingerprint: str = "",
        tunnel_manager: Any = None,
    ):
        self.settings = settings
        self.storage = storage
        self.cert_fingerprint = cert_fingerprint
        self.tunnel_manager = tunnel_manager
        self._pin = self._new_pin()
        self._pin_ts = time.time()
        self._pin_ttl = 300
        self._pin_nonce = secrets.token_hex(6)
        self._failed_pair_attempts = 0
        self._pair_locked_until = 0.0

    def _new_pin(self) -> str:
        return f"{secrets.randbelow(900000) + 100000}"

    def rotate_pin(self) -> str:
        self._pin = self._new_pin()
        self._pin_ts = time.time()
        self._pin_nonce = secrets.token_hex(6)
        self._failed_pair_attempts = 0
        self._pair_locked_until = 0.0
        return self._pin

    def current_pin(self) -> str:
        if time.time() - self._pin_ts > self._pin_ttl:
            return self.rotate_pin()
        return self._pin

    def pairing_payload(self, compact: bool = False) -> dict[str, Any]:
        ip = detect_lan_ip()
        scheme = "https" if self.settings.use_tls else "http"
        ws_scheme = "wss" if self.settings.use_tls else "ws"
        lan_http_url = f"{scheme}://{ip}:{self.settings.port}"

        ts_info = detect_tailscale_status(self.settings.port, self.settings.use_tls) if self.settings.tailscale_enabled else {}
        ts_ip = str(ts_info.get("tailscale_ip", "") or "").strip() if ts_info.get("running") else ""
        ts_dns = str(ts_info.get("magic_dns", "") or "").strip() if ts_info.get("running") else ""

        tunnel_snap = self.tunnel_manager.snapshot() if self.tunnel_manager else {}
        cf_host = str(tunnel_snap.get("public_host", "") or "").strip()
        cf_url = str(tunnel_snap.get("public_url", "") or "").strip()
        cf_status = str(tunnel_snap.get("status", "disabled") or "disabled")

        pin = self.current_pin()
        exp_ts = int(self._pin_ts + self._pin_ttl)

        if compact:
            # Compact QR JSON (<260 bytes) for rapid scanning on older Android cameras
            qr_obj: dict[str, Any] = {
                "v": 2,
                "id": self.settings.pc_id,
                "name": self.settings.pc_name,
                "ip": ip,
                "port": self.settings.port,
                "tls": 1 if self.settings.use_tls else 0,
                "fp": self.cert_fingerprint,
                "pin": pin,
                "n": self._pin_nonce,
                "exp": exp_ts,
            }
            if ts_ip:
                qr_obj["ts"] = ts_ip
            if ts_dns:
                qr_obj["tsd"] = ts_dns
            if cf_url:
                qr_obj["cf"] = cf_url
            return qr_obj

        # Full descriptive payload for UI / API inspection
        if cf_host and cf_url:
            primary_mode = "cloudflare"
            primary_host = cf_host
            primary_port = 443
            primary_tls = True
            primary_sha = ""
            primary_http = cf_url
            primary_ws_ctrl = f"wss://{cf_host}/ws/control"
            primary_ws_screen = f"wss://{cf_host}/ws/screen"
        elif ts_ip or ts_dns:
            primary_mode = "tailscale"
            primary_host = ts_dns or ts_ip
            primary_port = self.settings.port
            primary_tls = self.settings.use_tls
            primary_sha = self.cert_fingerprint
            primary_http = f"{scheme}://{primary_host}:{primary_port}"
            primary_ws_ctrl = f"{ws_scheme}://{primary_host}:{primary_port}/ws/control"
            primary_ws_screen = f"{ws_scheme}://{primary_host}:{primary_port}/ws/screen"
        else:
            primary_mode = "lan"
            primary_host = ip
            primary_port = self.settings.port
            primary_tls = self.settings.use_tls
            primary_sha = self.cert_fingerprint
            primary_http = lan_http_url
            primary_ws_ctrl = f"{ws_scheme}://{ip}:{self.settings.port}/ws/control"
            primary_ws_screen = f"{ws_scheme}://{ip}:{self.settings.port}/ws/screen"

        return {
            "v": 2,
            "app": "NYXIE",
            "mode": primary_mode,
            "pc_id": self.settings.pc_id,
            "pc_name": self.settings.pc_name,
            "host": primary_host,
            "port": primary_port,
            "tls": primary_tls,
            "cert_sha256": primary_sha,
            "http_url": primary_http,
            "ws_control_url": primary_ws_ctrl,
            "ws_screen_url": primary_ws_screen,
            "tailscale_ip": ts_ip,
            "tailscale_dns": ts_dns,
            "tailscale_status": ts_info.get("backend_state", "Disabled"),
            "tunnel_url": cf_url,
            "tunnel_status": cf_status,
            "lan_host": ip,
            "lan_port": self.settings.port,
            "lan_tls": self.settings.use_tls,
            "lan_cert_sha256": self.cert_fingerprint,
            "lan_http_url": lan_http_url,
            "pin": pin,
            "nonce": self._pin_nonce,
            "exp": exp_ts,
        }

    def pairing_qr_png(self) -> bytes:
        raw = json.dumps(self.pairing_payload(compact=True), separators=(",", ":"))
        qr = qrcode.QRCode(border=3, box_size=9)
        qr.add_data(raw)
        qr.make(fit=True)
        img = qr.make_image(fill_color="#0A080E", back_color="#FFFFFF")
        buf = io.BytesIO()
        img.save(buf, format="PNG")
        return buf.getvalue()

    def is_pair_locked(self) -> int:
        rem = int(self._pair_locked_until - time.time())
        return max(0, rem)

    def pair_device_detailed(
        self,
        pin: str,
        device_id: str,
        device_name: str,
        platform: str = "android",
        nonce: str = "",
    ) -> tuple[str | None, str]:
        if time.time() < self._pair_locked_until:
            self.storage.log_activity(device_id, "pair", "locked", "Too many failed attempts")
            return None, "locked"
        if time.time() > self._pin_ts + self._pin_ttl:
            self.rotate_pin()
            self.storage.log_activity(device_id, "pair", "expired", "Pairing PIN/QR expired")
            return None, "expired"
        if nonce and not secrets.compare_digest(nonce.strip(), self._pin_nonce):
            self.storage.log_activity(device_id, "pair", "denied", "Single-use QR already used or expired")
            return None, "qr_expired"
        if not secrets.compare_digest(pin.strip(), self._pin):
            self._failed_pair_attempts += 1
            if self._failed_pair_attempts >= 5:
                self._pair_locked_until = time.time() + 60.0
                self.storage.log_activity(device_id, "pair", "locked", "Too many failed attempts")
                return None, "locked"
            self.storage.log_activity(device_id, "pair", "denied", "Invalid PIN")
            return None, "invalid_pin"
        self._failed_pair_attempts = 0
        self._pair_locked_until = 0.0
        token = secrets.token_urlsafe(32)
        self.storage.upsert_device(device_id, device_name or "Android Phone", platform, token)
        self.storage.log_activity(device_id, "pair", "ok", f"Paired {device_name}")
        # Single-use pairing PIN/nonce: rotate immediately after pairing succeeds
        self.rotate_pin()
        return token, "ok"

    def pair_device(self, pin: str, device_id: str, device_name: str, platform: str = "android") -> str | None:
        tok, _ = self.pair_device_detailed(pin, device_id, device_name, platform)
        return tok

    def requires_confirmation(self, action: str) -> bool:
        return action in self.settings.require_confirmation_for
