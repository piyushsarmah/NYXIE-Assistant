from __future__ import annotations

import uvicorn

from nyxie_agent.config import CERTS_DIR, DB_PATH, load_settings
from nyxie_agent.network_discovery import MdnsAdvertiser, detect_tailscale_status
from nyxie_agent.security import SecurityManager, detect_lan_ip, ensure_tls_certificate
from nyxie_agent.server import create_app
from nyxie_agent.storage import NyxieStorage
from nyxie_agent.tunnel import CloudflareTunnelManager


def main() -> None:
    settings = load_settings()
    storage = NyxieStorage(DB_PATH)
    lan_ip = detect_lan_ip()

    cert_path = None
    key_path = None
    fp = ""
    if settings.use_tls:
        cert_path, key_path, fp = ensure_tls_certificate(CERTS_DIR, lan_ip)

    ts = detect_tailscale_status(settings.port, settings.use_tls)
    tunnel = CloudflareTunnelManager(settings)
    mdns = MdnsAdvertiser(settings.pc_id, settings.pc_name, lan_ip, settings.port, settings.use_tls, fp)
    sec = SecurityManager(settings, storage, fp, tunnel_manager=tunnel)
    scheme = "https" if settings.use_tls else "http"

    print("=" * 64)
    print("  NYXIE 2.0 — Private Windows Companion Agent")
    print("=" * 64)
    print(f"  PC Name      : {settings.pc_name} ({settings.pc_id})")
    print(f"  Windows UI   : {scheme}://127.0.0.1:{settings.port}/")
    print(f"  LAN Endpoint : {scheme}://{lan_ip}:{settings.port} (mDNS advertised)")
    print(f"  Tailscale    : {ts.get('http_url') or ts.get('backend_state')}")
    print(f"  Cloudflare   : {'Enabled' if settings.cloudflare_enabled else 'Optional (Disabled)'}")
    print(f"  TLS SHA-256  : {fp[:24]}..." if fp else "  TLS          : Disabled")
    print(f"  Pairing QR   : {scheme}://{lan_ip}:{settings.port}/api/pairing/qr.png")
    print(f"  Pairing PIN  : {sec.current_pin()}")
    print("=" * 64)

    app = create_app(
        settings=settings,
        storage=storage,
        cert_fingerprint=fp,
        security=sec,
        tunnel_manager=tunnel,
        start_tunnel=True,
        mdns_advertiser=mdns,
        start_mdns=True,
    )
    uvicorn.run(
        app,
        host=settings.bind_host,
        port=settings.port,
        ssl_certfile=str(cert_path) if cert_path else None,
        ssl_keyfile=str(key_path) if key_path else None,
        log_level="info",
    )


if __name__ == "__main__":
    main()
