from __future__ import annotations

import json
from pathlib import Path

from fastapi.testclient import TestClient

from nyxie_agent.capture import capture_screen_jpeg
from nyxie_agent.config import OwnerSettings
from nyxie_agent.security import ensure_tls_certificate
from nyxie_agent.server import create_app
from nyxie_agent.storage import NyxieStorage


def _build_client(tmp_path: Path, client_host: str = "127.0.0.1") -> TestClient:
    settings = OwnerSettings(pc_id="nyxie-test-pc", pc_name="TEST-LAPTOP", use_tls=True)
    storage = NyxieStorage(tmp_path / "nyxie.db")
    _, _, fp = ensure_tls_certificate(tmp_path / "certs", "127.0.0.1")
    app = create_app(
        settings=settings,
        storage=storage,
        cert_fingerprint=fp,
        settings_path=tmp_path / "settings.json",
        use_keyring=False,
    )
    return TestClient(app, client=(client_host, 50000))


def test_pairing_revocation_and_audit_logs(tmp_path: Path) -> None:
    with _build_client(tmp_path) as client:
        h = client.get("/api/health")
        assert h.status_code == 200
        assert h.json()["app"] == "NYXIE"

        p = client.get("/api/pairing").json()
        assert len(p["pin"]) == 6
        assert len(p["cert_sha256"]) == 64

        qr = client.get("/api/pairing/qr.png")
        assert qr.status_code == 200
        assert qr.content[:4] == b"\x89PNG"

        bad = client.post("/api/pair", json={"pin": "000000", "device_id": "phone-1", "device_name": "Pixel"})
        assert bad.status_code == 403

        ok = client.post("/api/pair", json={"pin": p["pin"], "device_id": "phone-1", "device_name": "My Android"})
        assert ok.status_code == 200
        token = ok.json()["token"]

        # Single-use PIN: reusing the same PIN must be rejected immediately
        reused = client.post("/api/pair", json={"pin": p["pin"], "device_id": "phone-reuse", "device_name": "Attacker"})
        assert reused.status_code == 403

        # Control WS connects with valid token
        with client.websocket_connect(f"/ws/control?token={token}&device_id=phone-1") as ws:
            hello = {}
            for _ in range(5):
                msg = json.loads(ws.receive_text())
                if msg.get("type") == "hello":
                    hello = msg
                    break
            assert hello.get("type") == "hello"
            assert "telemetry" in hello
            assert "coding" in hello
            ws.send_text(json.dumps({"type": "ping", "id": "p1", "ts": 100}))
            for _ in range(5):
                pong = json.loads(ws.receive_text())
                if pong.get("type") == "pong":
                    break
            assert pong["type"] == "pong"

        # Notify webhook
        n = client.post("/api/notify", json={"title": "Build #143", "body": "main passed", "level": "success"})
        assert n.status_code == 200
        assert n.json()["notification"]["title"] == "Build #143"

        # Logs recorded
        logs = client.get(f"/api/logs?token={token}").json()["logs"]
        actions = [l["action"] for l in logs]
        assert "pair" in actions
        assert "ws.connect" in actions

        # Revoke session
        rev = client.post(f"/api/devices/phone-1/revoke?token={token}")
        assert rev.status_code == 200
        assert rev.json()["revoked"] is True

        # Revoked token is blocked
        denied = client.get(f"/api/logs?token={token}")
        assert denied.status_code == 401


def test_real_screen_capture_jpeg_and_stream(tmp_path: Path) -> None:
    jpeg_bytes, meta = capture_screen_jpeg(monitor_index=1, max_width=800, quality=55)
    assert jpeg_bytes[:2] == b"\xff\xd8"  # Valid JPEG SOI marker
    assert meta["width"] > 0 and meta["height"] > 0
    assert meta["stream_width"] <= 800

    with _build_client(tmp_path) as client:
        pin = client.get("/api/pairing").json()["pin"]
        token = client.post("/api/pair", json={"pin": pin, "device_id": "phone-2"}).json()["token"]

        with client.websocket_connect(f"/ws/screen?token={token}&device_id=phone-2&fps=10&max_width=640") as ws:
            meta_msg = json.loads(ws.receive_text())
            assert meta_msg["type"] == "screen.meta"
            frame = ws.receive_bytes()
            assert frame[:2] == b"\xff\xd8"


def test_windows_dashboard_routes(tmp_path: Path) -> None:
    with _build_client(tmp_path, client_host="127.0.0.1") as client:
        root = client.get("/")
        assert root.status_code == 200
        assert "NYXIE" in root.text

        boot = client.get("/api/local-bootstrap")
        assert boot.status_code == 200
        data = boot.json()
        assert data["token"]
        assert data["pairing"]["pin"]
        tok = data["token"]

        prof_up = client.put(
            f"/api/profile?token={tok}",
            json={
                "name": "Pijus",
                "age": "24",
                "height": "176 cm",
                "weight": "70 kg",
                "bio": "Building NYXIE",
                "instagram": "@pijus",
                "twitter": "@pijus_dev",
                "facebook": "pijus.fb",
                "youtube": "@pijusyt",
            },
        )
        assert prof_up.status_code == 200
        assert prof_up.json()["profile"]["instagram"] == "@pijus"
        assert client.get(f"/api/profile?token={tok}").json()["profile"]["name"] == "Pijus"

        st_up = client.put(
            f"/api/settings?token={tok}",
            json={"weather_city": "Kolkata", "auto_start_server": False, "openai_api_key": "sk-test-secret-1234"},
        )
        assert st_up.status_code == 200
        assert st_up.json()["settings"]["weather_city"] == "Kolkata"
        assert st_up.json()["settings"]["openai_api_key"] == ""
        assert st_up.json()["settings"]["has_openai_key"] is True
        fetched = client.get(f"/api/settings?token={tok}").json()["settings"]
        assert fetched["openai_api_key"] == ""
        assert fetched["has_openai_key"] is True

        ai_st = client.get(f"/api/ai/status?token={tok}")
        assert ai_st.status_code == 200
        assert ai_st.json()["provider"] == "offline"

        with client.websocket_connect(f"/ws/control?token={tok}&device_id=windows-local-dashboard") as ws:
            ws.send_text(json.dumps({"type": "ai.chat", "text": "21 * 2", "provider": "offline", "model": "nyxie-offline"}))
            got_reply = False
            for _ in range(6):
                msg = json.loads(ws.receive_text())
                if msg.get("type") == "ai.reply":
                    assert "42" in msg["reply"]
                    got_reply = True
                    break
            assert got_reply

            ws.send_text(json.dumps({"type": "todo.add", "title": "Study Kotlin", "due_date": "2026-12-05", "icon": "study", "color_theme": "teal"}))
            got_todo = False
            for _ in range(6):
                msg = json.loads(ws.receive_text())
                if msg.get("type") == "todos.update":
                    assert any(t["title"] == "Study Kotlin" and t["icon"] == "study" for t in msg["todos"])
                    got_todo = True
                    break
            assert got_todo


def test_todo_calendar_rollover_and_reset(tmp_path: Path) -> None:
    store = NyxieStorage(tmp_path / "todo_test.db")
    store.add_todo("Old unfinished task", due_date="2025-01-01", icon="work", color_theme="amber")
    store.add_todo("Old finished task", due_date="2025-01-01", icon="task", color_theme="teal")
    items = store.list_todos(today_override="2025-01-01")
    finished = next(t for t in items if t["title"] == "Old finished task")
    store.toggle_todo(finished["id"])

    rolled = store.list_todos(today_override="2026-12-05")
    unfinished = next(t for t in rolled if t["title"] == "Old unfinished task")
    assert unfinished["due_date"] == "2026-12-05"
    assert unfinished["carried_from"] == "2025-01-01"

    done_item = next(t for t in rolled if t["title"] == "Old finished task")
    assert done_item["due_date"] == "2025-01-01"

    store.reset_todos(mode="completed")
    after_clear = store.list_todos(today_override="2026-12-05")
    assert not any(t["title"] == "Old finished task" for t in after_clear)

    with _build_client(tmp_path, client_host="192.168.1.99") as remote_client:
        denied = remote_client.get("/api/local-bootstrap")
        assert denied.status_code == 403


def test_cloudflare_proxy_security_and_pairing_payload(tmp_path: Path) -> None:
    from nyxie_agent.tunnel import CloudflareTunnelManager

    settings = OwnerSettings(pc_id="nyxie-cf-pc", pc_name="CF-PC", use_tls=True, cloudflare_enabled=True)
    storage = NyxieStorage(tmp_path / "cf.db")
    _, _, fp = ensure_tls_certificate(tmp_path / "certs", "127.0.0.1")
    tunnel = CloudflareTunnelManager(settings)
    tunnel.public_host = "demo-unit-test.trycloudflare.com"
    tunnel.public_url = "https://demo-unit-test.trycloudflare.com"
    tunnel.status = "online"

    app = create_app(settings=settings, storage=storage, cert_fingerprint=fp, tunnel_manager=tunnel, start_tunnel=False, settings_path=tmp_path / "settings.json", use_keyring=False)
    with TestClient(app, client=("127.0.0.1", 50000)) as client:
        local_pairing = client.get("/api/pairing")
        assert local_pairing.status_code == 200
        pdata = local_pairing.json()
        assert pdata["mode"] == "cloudflare"
        assert pdata["host"] == "demo-unit-test.trycloudflare.com"
        assert pdata["port"] == 443
        assert pdata["cert_sha256"] == ""
        assert pdata["lan_cert_sha256"] == fp

        cf_headers = {"cf-connecting-ip": "203.0.113.9", "cf-ray": "abc123"}
        assert client.get("/api/local-bootstrap", headers=cf_headers).status_code == 403
        assert client.get("/api/pairing", headers=cf_headers).status_code == 403
        assert client.get("/api/pairing/qr.png", headers=cf_headers).status_code == 403
        assert client.post("/api/pairing/rotate", headers=cf_headers).status_code == 403
        assert client.post("/api/notify", json={"title": "x"}, headers=cf_headers).status_code == 401

        # Remote phone on mobile data (through Cloudflare headers) CAN pair with valid PIN
        pair_ok = client.post(
            "/api/pair",
            json={"pin": pdata["pin"], "device_id": "cell-phone-1", "device_name": "Mobile 5G"},
            headers=cf_headers,
        )
        assert pair_ok.status_code == 200
        token = pair_ok.json()["token"]
        assert client.get(f"/api/devices?token={token}", headers=cf_headers).status_code == 200

        # Wrong PIN lockout triggers 429 after 5 failed attempts
        for _ in range(5):
            r = client.post("/api/pair", json={"pin": "000000", "device_id": "attacker"}, headers=cf_headers)
        assert r.status_code == 429


def test_command_dedup_endpoints_and_compact_qr(tmp_path: Path) -> None:
    with _build_client(tmp_path) as client:
        p = client.get("/api/pairing").json()
        assert "nonce" in p and "exp" in p

        tok = client.post("/api/pair", json={"pin": p["pin"], "device_id": "dedup-phone", "nonce": p["nonce"]}).json()["token"]

        eps = client.get(f"/api/endpoints?token={tok}")
        assert eps.status_code == 200
        assert eps.json()["pc_id"] == "nyxie-test-pc"

        sc_put = client.put(
            f"/api/shortcuts?token={tok}",
            json={"shortcuts": [{"id": "s1", "label": "GitHub", "action": "browser.open", "icon": "github", "group_name": "Web"}]},
        )
        assert sc_put.status_code == 200
        assert sc_put.json()["shortcuts"][0]["label"] == "GitHub"

        with client.websocket_connect(f"/ws/control?token={tok}&device_id=dedup-phone") as ws:
            ws.send_text(json.dumps({"type": "todo.add", "id": "dup-1", "title": "Once Only"}))
            for _ in range(6):
                msg = json.loads(ws.receive_text())
                if msg.get("type") == "todos.update":
                    assert sum(1 for t in msg["todos"] if t["title"] == "Once Only") == 1
                    break

            ws.send_text(json.dumps({"type": "keyboard.type", "id": "kt-1", "text": ""}))
            first_ack = {}
            for _ in range(6):
                msg = json.loads(ws.receive_text())
                if msg.get("type") == "ack" and msg.get("id") == "kt-1":
                    first_ack = msg
                    break
            assert first_ack.get("ok") is True

            ws.send_text(json.dumps({"type": "keyboard.type", "id": "kt-1", "text": ""}))
            dup_ack = {}
            for _ in range(6):
                msg = json.loads(ws.receive_text())
                if msg.get("type") == "ack" and msg.get("id") == "kt-1":
                    dup_ack = msg
                    break
            assert dup_ack.get("deduped") is True


def test_nyxie2_ai_capabilities_telemetry_and_tailscale(tmp_path: Path) -> None:
    import asyncio
    from nyxie_agent.ai_chat import chat_with_ai, detect_ai_capabilities
    from nyxie_agent.network_discovery import MdnsAdvertiser, detect_tailscale_status
    from nyxie_agent.telemetry import TelemetryCollector

    s = OwnerSettings(pc_id="ai-pc", pc_name="AI-PC")
    caps = asyncio.run(detect_ai_capabilities(s))
    assert "clis" in caps and set(caps["clis"].keys()) == {"claude", "codex", "gemini"}

    # Missing API key & missing CLI must return clear actionable error, never fake AI response
    res_missing = asyncio.run(chat_with_ai("Explain quantum computing", "gemini", "gemini-2.5-flash", s, []))
    assert "error" in res_missing

    # Telemetry snapshot includes real per-core CPU and C: storage without fabricating CPU temp
    tc = TelemetryCollector()
    snap = asyncio.run(tc.sample())
    assert len(snap["cpu"]["per_core"]) >= 1
    assert snap["storage"]["total_gb"] is not None

    # Deterministic router answers real telemetry query offline
    res_hw = asyncio.run(chat_with_ai("What is my CPU status?", "offline", "nyxie-offline", s, [], telemetry=snap))
    assert "CPU:" in res_hw["reply"]

    ts = detect_tailscale_status(8765, True)
    assert "installed" in ts and "backend_state" in ts

    adv = MdnsAdvertiser("ai-pc", "AI-PC", "127.0.0.1", 18771, True, "deadbeef")
    started = adv.start()
    assert started is True
    adv.stop()




