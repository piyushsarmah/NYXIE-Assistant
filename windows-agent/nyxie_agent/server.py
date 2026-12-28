from __future__ import annotations

import asyncio
import hashlib
import json
import time
import uuid
from collections import OrderedDict
from contextlib import asynccontextmanager
from pathlib import Path
from typing import Any

from fastapi import FastAPI, HTTPException, Query, Request, Response, WebSocket, WebSocketDisconnect
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse, HTMLResponse
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel

from .actions import execute_deck_action
from .ai_chat import chat_with_ai, detect_ai_capabilities, list_ollama_models
from .capture import capture_screen_jpeg
from .coding_monitor import collect_coding_command_centre
from .config import BASE_DIR, CONFIG_PATH, OwnerSettings, load_settings, save_settings
from .input_win32 import get_clipboard, handle_mouse, press_hotkey, set_clipboard, type_unicode_text
from .network_discovery import MdnsAdvertiser, detect_tailscale_status
from .security import SecurityManager, detect_lan_ip
from .storage import NyxieStorage
from .telemetry import TelemetryCollector
from .tunnel import CloudflareTunnelManager


class PairRequest(BaseModel):
    pin: str
    device_id: str
    device_name: str = "Android Phone"
    platform: str = "android"
    nonce: str = ""


class NotifyRequest(BaseModel):
    title: str
    body: str = ""
    level: str = "info"


class TodoRequest(BaseModel):
    title: str
    badge: str = "today"


class ConnectionHub:
    def __init__(self) -> None:
        self.control_sockets: dict[str, tuple[WebSocket, str]] = {}
        self.paused_sockets: set[str] = set()
        self.screen_sockets: dict[str, tuple[WebSocket, str]] = {}
        self.pending_confirmations: dict[str, asyncio.Future[bool]] = {}
        self.processed_ids: OrderedDict[tuple[str, str], tuple[float, dict[str, Any]]] = OrderedDict()

    def check_duplicate(self, device_id: str, msg_id: str) -> dict[str, Any] | None:
        if not msg_id:
            return None
        now = time.time()
        entry = self.processed_ids.get((device_id, msg_id))
        if entry and (now - entry[0]) <= 180.0:
            return entry[1]
        return None

    def record_ack(self, device_id: str, msg_id: str, ack_payload: dict[str, Any]) -> None:
        if not msg_id:
            return
        self.processed_ids[(device_id, msg_id)] = (time.time(), ack_payload)
        while len(self.processed_ids) > 512:
            self.processed_ids.popitem(last=False)

    async def broadcast_control(self, payload: dict[str, Any], skip_paused: bool = False) -> None:
        raw = json.dumps(payload)
        dead: list[str] = []
        for cid, (ws, _dev) in list(self.control_sockets.items()):
            if skip_paused and cid in self.paused_sockets:
                continue
            try:
                await ws.send_text(raw)
            except Exception:
                dead.append(cid)
        for cid in dead:
            self.control_sockets.pop(cid, None)
            self.paused_sockets.discard(cid)

    async def disconnect_device(self, device_id: str, reason: str = "Session revoked") -> None:
        for pool in (self.control_sockets, self.screen_sockets):
            for cid, (ws, dev) in list(pool.items()):
                if dev == device_id:
                    try:
                        await ws.close(code=4003, reason=reason)
                    except Exception:
                        pass
                    pool.pop(cid, None)


def create_app(
    settings: OwnerSettings | None = None,
    storage: NyxieStorage | None = None,
    cert_fingerprint: str = "",
    security: SecurityManager | None = None,
    tunnel_manager: CloudflareTunnelManager | None = None,
    start_tunnel: bool = False,
    settings_path: Path = CONFIG_PATH,
    mdns_advertiser: MdnsAdvertiser | None = None,
    start_mdns: bool = False,
    use_keyring: bool = True,
) -> FastAPI:
    from .config import DB_PATH

    settings = settings or load_settings(settings_path, use_keyring=use_keyring)
    storage = storage or NyxieStorage(DB_PATH)
    tunnel = tunnel_manager or CloudflareTunnelManager(settings)
    security = security or SecurityManager(settings, storage, cert_fingerprint, tunnel_manager=tunnel)
    mdns = mdns_advertiser or MdnsAdvertiser(
        settings.pc_id, settings.pc_name, detect_lan_ip(), settings.port, settings.use_tls, cert_fingerprint
    )
    hub = ConnectionHub()
    telemetry = TelemetryCollector()
    last_monitor_geo: dict[str, Any] = {"left": 0, "top": 0, "width": 1920, "height": 1080}

    def _build_endpoints_snapshot() -> dict[str, Any]:
        ip = detect_lan_ip()
        scheme = "https" if settings.use_tls else "http"
        ts = detect_tailscale_status(settings.port, settings.use_tls) if settings.tailscale_enabled else {"installed": False, "running": False, "backend_state": "Disabled"}
        cf = tunnel.snapshot()
        return {
            "pc_id": settings.pc_id,
            "pc_name": settings.pc_name,
            "lan_host": ip,
            "lan_port": settings.port,
            "lan_tls": settings.use_tls,
            "lan_cert_sha256": security.cert_fingerprint,
            "lan_http_url": f"{scheme}://{ip}:{settings.port}",
            "tailscale": ts,
            "cloudflare": cf,
            "connection_preference": settings.connection_preference,
        }

    async def _telemetry_loop() -> None:
        tick = 0
        last_lists_hash = ""
        while True:
            try:
                active_cids = [cid for cid in hub.control_sockets if cid not in hub.paused_sockets]
                if active_cids:
                    snap = await telemetry.sample()
                    coding = await asyncio.to_thread(collect_coding_command_centre) if tick % 5 == 0 else None
                    payload: dict[str, Any] = {
                        "type": "dashboard.state",
                        "telemetry": snap,
                    }
                    todos = storage.list_todos()
                    notifs = storage.list_notifications()
                    rules = storage.list_rules()
                    list_blob = json.dumps({"t": todos, "n": notifs, "r": rules}, sort_keys=True)
                    list_hash = hashlib.md5(list_blob.encode("utf-8")).hexdigest()
                    if list_hash != last_lists_hash:
                        last_lists_hash = list_hash
                        payload["todos"] = todos
                        payload["notifications"] = notifs
                        payload["rules"] = rules
                    if coding is not None:
                        payload["coding"] = coding
                    await hub.broadcast_control(payload, skip_paused=True)
                    tick += 1
            except asyncio.CancelledError:
                break
            except Exception:
                pass
            await asyncio.sleep(1.0)

    @asynccontextmanager
    async def lifespan(_app: FastAPI):
        if start_tunnel:
            tunnel.start()
        if start_mdns:
            mdns.start()
        task = asyncio.create_task(_telemetry_loop())
        try:
            yield
        finally:
            task.cancel()
            if start_tunnel:
                tunnel.stop()
            if start_mdns:
                mdns.stop()

    app = FastAPI(
        title="NYXIE Windows Agent",
        version="0.2.0",
        lifespan=lifespan,
        telemetry={"tracing": False, "logs": False, "metering": False},
    )
    app.add_middleware(
        CORSMiddleware,
        allow_origins=["*"],
        allow_credentials=True,
        allow_methods=["*"],
        allow_headers=["*"],
    )

    def _auth_token(token: str | None) -> dict[str, Any]:
        dev = storage.verify_device_token(token or "")
        if not dev:
            raise HTTPException(status_code=401, detail="Unauthorized or revoked device token")
        return dev

    def _is_cf_proxied(request: Request) -> bool:
        hdrs = request.headers
        return any(k in hdrs for k in ("cf-connecting-ip", "cf-ray", "x-forwarded-for", "x-forwarded-host"))

    @app.get("/api/health")
    async def health() -> dict[str, Any]:
        tsnap = tunnel.snapshot()
        return {
            "status": "online",
            "app": "NYXIE",
            "pc_id": settings.pc_id,
            "pc_name": settings.pc_name,
            "tls": settings.use_tls,
            "tunnel_status": tsnap.get("status", "disabled"),
            "active_sessions": len({dev for (_, dev) in hub.control_sockets.values()}),
        }

    @app.get("/api/pairing")
    async def pairing_info(request: Request) -> dict[str, Any]:
        if _is_cf_proxied(request):
            raise HTTPException(status_code=403, detail="Pairing details are restricted to local network / PC")
        return security.pairing_payload()

    @app.post("/api/pairing/rotate")
    async def rotate_pin(request: Request) -> dict[str, Any]:
        if _is_cf_proxied(request):
            raise HTTPException(status_code=403, detail="PIN rotation is restricted to local network / PC")
        security.rotate_pin()
        return security.pairing_payload()

    @app.get("/api/pairing/qr.png")
    async def pairing_qr(request: Request) -> Response:
        if _is_cf_proxied(request):
            raise HTTPException(status_code=403, detail="Pairing QR is restricted to local network / PC")
        return Response(content=security.pairing_qr_png(), media_type="image/png")

    @app.post("/api/pair")
    async def pair_device(req: PairRequest) -> dict[str, Any]:
        token, reason = security.pair_device_detailed(
            req.pin, req.device_id, req.device_name, req.platform, req.nonce
        )
        if not token:
            if reason == "locked":
                raise HTTPException(status_code=429, detail=f"Too many wrong PINs. Retry in {security.is_pair_locked()}s")
            if reason in ("expired", "qr_expired"):
                raise HTTPException(status_code=410, detail="Pairing PIN or QR expired — generate a new QR/PIN on PC")
            raise HTTPException(status_code=403, detail="Invalid pairing PIN")
        return {
            "token": token,
            "pc_id": settings.pc_id,
            "pc_name": settings.pc_name,
            "cert_sha256": security.cert_fingerprint,
            "endpoints": _build_endpoints_snapshot(),
        }

    @app.get("/api/endpoints")
    async def get_endpoints(token: str = Query(default="")) -> dict[str, Any]:
        _auth_token(token)
        return _build_endpoints_snapshot()

    @app.get("/api/tailscale")
    async def get_tailscale(request: Request, token: str = Query(default="")) -> dict[str, Any]:
        if _is_cf_proxied(request):
            _auth_token(token)
        return detect_tailscale_status(settings.port, settings.use_tls)

    @app.get("/api/shortcuts")
    async def get_shortcuts(token: str = Query(default="")) -> dict[str, Any]:
        _auth_token(token)
        return {"shortcuts": storage.list_shortcuts()}

    @app.put("/api/shortcuts")
    async def put_shortcuts(payload: dict[str, Any], token: str = Query(default="")) -> dict[str, Any]:
        _auth_token(token)
        items = storage.replace_shortcuts(list(payload.get("shortcuts") or []))
        await hub.broadcast_control({"type": "shortcuts.update", "shortcuts": items})
        return {"shortcuts": items}

    @app.get("/api/tunnel")
    async def get_tunnel_status(request: Request, token: str = Query(default="")) -> dict[str, Any]:
        if _is_cf_proxied(request):
            _auth_token(token)
        return tunnel.snapshot()

    @app.post("/api/tunnel/restart")
    async def restart_tunnel(request: Request, token: str = Query(default="")) -> dict[str, Any]:
        if _is_cf_proxied(request):
            _auth_token(token)
        await asyncio.to_thread(tunnel.restart)
        return tunnel.snapshot()

    @app.post("/api/notify")
    async def post_notify(req: NotifyRequest, request: Request, token: str = Query(default="")) -> dict[str, Any]:
        if _is_cf_proxied(request):
            _auth_token(token)
        item = storage.add_notification(req.title, req.body, req.level)
        await hub.broadcast_control({"type": "notifications.update", "notifications": storage.list_notifications()})
        return {"ok": True, "notification": item}

    @app.get("/api/devices")
    async def list_devices(token: str = Query(default="")) -> dict[str, Any]:
        _auth_token(token)
        active_devs = {dev for (_, dev) in hub.control_sockets.values()}
        items = storage.list_devices()
        for item in items:
            item["online"] = item["device_id"] in active_devs
        return {"devices": items}

    @app.post("/api/devices/{device_id}/revoke")
    async def revoke_device(device_id: str, token: str = Query(default="")) -> dict[str, Any]:
        caller = _auth_token(token)
        ok = storage.revoke_device(device_id)
        if not ok:
            raise HTTPException(status_code=404, detail="Device not found")
        storage.log_activity(caller["device_id"], "device.revoke", "ok", f"Revoked {device_id}")
        await hub.disconnect_device(device_id)
        return {"revoked": True, "device_id": device_id}

    @app.get("/api/logs")
    async def get_logs(token: str = Query(default=""), limit: int = Query(default=60)) -> dict[str, Any]:
        _auth_token(token)
        return {"logs": storage.get_logs(limit=min(200, max(1, limit)))}

    @app.get("/api/local-bootstrap")
    async def local_bootstrap(request: Request) -> dict[str, Any]:
        client_host = request.client.host if request.client else ""
        if client_host not in ("127.0.0.1", "::1", "localhost") or _is_cf_proxied(request):
            raise HTTPException(status_code=403, detail="Windows dashboard bootstrap is restricted to localhost")
        local_id = "windows-local-dashboard"
        import secrets
        token = secrets.token_urlsafe(24)
        storage.upsert_device(local_id, f"{settings.pc_name} Dashboard", "windows", token)
        return {
            "token": token,
            "device_id": local_id,
            "pc_id": settings.pc_id,
            "pc_name": settings.pc_name,
            "pairing": security.pairing_payload(),
            "profile": storage.get_profile(),
            "settings": settings.to_public_dict(),
            "ai_messages": storage.list_ai_messages(),
        }

    @app.get("/api/profile")
    async def get_profile(token: str = Query(default="")) -> dict[str, Any]:
        _auth_token(token)
        return {"profile": storage.get_profile()}

    @app.put("/api/profile")
    async def put_profile(payload: dict[str, Any], token: str = Query(default="")) -> dict[str, Any]:
        _auth_token(token)
        updated = storage.update_profile(payload)
        await hub.broadcast_control({"type": "profile.update", "profile": updated})
        return {"profile": updated}

    @app.get("/api/settings")
    async def get_settings(token: str = Query(default="")) -> dict[str, Any]:
        _auth_token(token)
        return {"settings": settings.to_public_dict()}

    @app.put("/api/settings")
    async def put_settings(payload: dict[str, Any], token: str = Query(default="")) -> dict[str, Any]:
        _auth_token(token)
        secret_fields = {"openai_api_key", "gemini_api_key", "claude_api_key", "cloudflare_tunnel_token"}
        for k in (
            "pc_name",
            "port",
            "use_tls",
            "auto_start_server",
            "start_with_windows",
            "connection_preference",
            "tailscale_enabled",
            "cloudflare_enabled",
            "cloudflare_tunnel_token",
            "cloudflare_hostname",
            "cloudflared_path",
            "weather_city",
            "theme_id",
            "ai_provider",
            "ai_execution_mode",
            "ai_model",
            "ollama_url",
            "openai_api_key",
            "gemini_api_key",
            "claude_api_key",
            "require_confirmation_for",
        ):
            if k in payload:
                val = payload[k]
                if k in secret_fields and isinstance(val, str) and not val.strip():
                    # Ignore blank secret strings so masked UI reloads never overwrite saved keys
                    continue
                setattr(settings, k, val)
        save_settings(settings, path=settings_path, use_keyring=use_keyring)
        if any(k in payload for k in ("cloudflare_enabled", "cloudflare_tunnel_token", "cloudflare_hostname", "cloudflared_path")):
            if settings.cloudflare_enabled:
                await asyncio.to_thread(tunnel.restart)
            else:
                await asyncio.to_thread(tunnel.stop)
        await hub.broadcast_control({"type": "settings.update", "settings": settings.to_public_dict()})
        return {"settings": settings.to_public_dict()}

    @app.get("/api/ai/status")
    async def ai_status(token: str = Query(default="")) -> dict[str, Any]:
        _auth_token(token)
        return await detect_ai_capabilities(settings)

    @app.post("/api/ai/test")
    async def ai_test(payload: dict[str, Any], token: str = Query(default="")) -> dict[str, Any]:
        _auth_token(token)
        prov = str(payload.get("provider") or settings.ai_provider)
        mdl = str(payload.get("model") or settings.ai_model)
        res = await chat_with_ai("Reply with exactly: OK", prov, mdl, settings, [])
        ok = "error" not in res
        return {"ok": ok, "provider": prov, "reply": res.get("reply", ""), "error": res.get("error")}

    @app.websocket("/ws/control")
    async def ws_control(
        websocket: WebSocket,
        token: str = Query(default=""),
        device_id: str = Query(default=""),
    ) -> None:
        dev = storage.verify_device_token(token, device_id or None)
        if not dev:
            await websocket.close(code=4001, reason="Unauthorized")
            return
        dev_id = dev["device_id"]
        await websocket.accept()
        conn_id = uuid.uuid4().hex
        hub.control_sockets[conn_id] = (websocket, dev_id)
        storage.log_activity(dev_id, "ws.connect", "ok", "Control channel opened")

        async def _request_confirmation(action: str, summary: str) -> bool:
            req_id = uuid.uuid4().hex[:10]
            fut: asyncio.Future[bool] = asyncio.get_running_loop().create_future()
            hub.pending_confirmations[req_id] = fut
            await websocket.send_text(
                json.dumps(
                    {
                        "type": "confirmation.request",
                        "request_id": req_id,
                        "action": action,
                        "summary": summary,
                    }
                )
            )
            try:
                return await asyncio.wait_for(fut, timeout=45.0)
            except asyncio.TimeoutError:
                return False
            finally:
                hub.pending_confirmations.pop(req_id, None)

        try:
            snap = await telemetry.sample()
            coding = await asyncio.to_thread(collect_coding_command_centre)
            await websocket.send_text(
                json.dumps(
                    {
                        "type": "hello",
                        "pc_id": settings.pc_id,
                        "pc_name": settings.pc_name,
                        "device_id": dev_id,
                        "screen": last_monitor_geo,
                        "telemetry": snap,
                        "coding": coding,
                        "todos": storage.list_todos(),
                        "notifications": storage.list_notifications(),
                        "rules": storage.list_rules(),
                        "shortcuts": storage.list_shortcuts(),
                        "endpoints": _build_endpoints_snapshot(),
                        "profile": storage.get_profile(),
                        "settings": settings.to_public_dict(),
                        "ai_messages": storage.list_ai_messages(),
                    }
                )
            )

            while True:
                msg = json.loads(await websocket.receive_text())
                mtype = msg.get("type")
                msg_id = str(msg.get("id", "") or "")

                if mtype in ("deck.action", "system.action", "keyboard.type", "keyboard.hotkey", "todo.add", "todo.delete", "todo.reset"):
                    dup = hub.check_duplicate(dev_id, msg_id)
                    if dup is not None:
                        await websocket.send_text(json.dumps({**dup, "deduped": True}))
                        continue

                if mtype == "ping":
                    await websocket.send_text(json.dumps({"type": "pong", "id": msg_id, "ts": msg.get("ts")}))

                elif mtype == "telemetry.pause":
                    hub.paused_sockets.add(conn_id)

                elif mtype == "telemetry.resume":
                    hub.paused_sockets.discard(conn_id)
                    snap = await telemetry.sample()
                    await websocket.send_text(json.dumps({"type": "dashboard.state", "telemetry": snap}))

                elif mtype == "shortcuts.save":
                    items = storage.replace_shortcuts(list(msg.get("shortcuts") or []))
                    await hub.broadcast_control({"type": "shortcuts.update", "shortcuts": items})

                elif mtype == "confirmation.response":
                    req_id = msg.get("request_id", "")
                    fut = hub.pending_confirmations.get(req_id)
                    if fut and not fut.done():
                        fut.set_result(bool(msg.get("approved", False)))

                elif mtype == "mouse":
                    op = msg.get("op", "move_norm")
                    params = msg.get("params", {})
                    try:
                        res = await asyncio.to_thread(handle_mouse, op, params, last_monitor_geo)
                        if msg_id:
                            await websocket.send_text(json.dumps({"type": "ack", "id": msg_id, "ok": True, "result": res}))
                    except Exception as exc:
                        await websocket.send_text(json.dumps({"type": "ack", "id": msg_id, "ok": False, "error": str(exc)}))

                elif mtype == "keyboard.type":
                    text = str(msg.get("text", ""))
                    count = await asyncio.to_thread(type_unicode_text, text)
                    storage.log_activity(dev_id, "keyboard.type", "ok", f"{count} chars")
                    ack = {"type": "ack", "id": msg_id, "ok": True, "typed": count}
                    hub.record_ack(dev_id, msg_id, ack)
                    await websocket.send_text(json.dumps(ack))

                elif mtype == "keyboard.hotkey":
                    keys = list(msg.get("keys", []))
                    try:
                        await asyncio.to_thread(press_hotkey, keys)
                        storage.log_activity(dev_id, "keyboard.hotkey", "ok", "+".join(keys))
                        ack = {"type": "ack", "id": msg_id, "ok": True, "keys": keys}
                        hub.record_ack(dev_id, msg_id, ack)
                        await websocket.send_text(json.dumps(ack))
                    except Exception as exc:
                        await websocket.send_text(json.dumps({"type": "ack", "id": msg_id, "ok": False, "error": str(exc)}))

                elif mtype == "deck.action":
                    action_id = str(msg.get("action", ""))
                    params = msg.get("params", {})
                    try:
                        res = await asyncio.to_thread(execute_deck_action, action_id, params)
                        storage.log_activity(dev_id, action_id, "ok", json.dumps(res))
                        ack = {"type": "ack", "id": msg_id, "ok": True, "action": action_id, "result": res}
                        hub.record_ack(dev_id, msg_id, ack)
                        await websocket.send_text(json.dumps(ack))
                    except Exception as exc:
                        await websocket.send_text(json.dumps({"type": "ack", "id": msg_id, "ok": False, "error": str(exc)}))

                elif mtype == "todo.toggle":
                    storage.toggle_todo(int(msg.get("todo_id", 0)))
                    await hub.broadcast_control({"type": "todos.update", "todos": storage.list_todos()})

                elif mtype == "todo.add":
                    title = str(msg.get("title", "")).strip()
                    if title:
                        storage.add_todo(
                            title=title,
                            badge=str(msg.get("badge", "today")),
                            due_date=str(msg.get("due_date", "")),
                            icon=str(msg.get("icon", "task")),
                            color_theme=str(msg.get("color_theme", "violet")),
                        )
                        await hub.broadcast_control({"type": "todos.update", "todos": storage.list_todos()})

                elif mtype == "todo.delete":
                    storage.delete_todo(int(msg.get("todo_id", 0)))
                    await hub.broadcast_control({"type": "todos.update", "todos": storage.list_todos()})

                elif mtype == "todo.reset":
                    storage.reset_todos(
                        mode=str(msg.get("mode", "completed")),
                        due_date=str(msg.get("due_date", "")),
                    )
                    await hub.broadcast_control({"type": "todos.update", "todos": storage.list_todos()})

                elif mtype == "rule.toggle":
                    storage.toggle_rule(str(msg.get("rule_id", "")))
                    await hub.broadcast_control({"type": "rules.update", "rules": storage.list_rules()})

                elif mtype == "profile.save":
                    updated = storage.update_profile(msg.get("profile") or {})
                    storage.log_activity(dev_id, "profile.save", "ok", updated.get("name", ""))
                    await hub.broadcast_control({"type": "profile.update", "profile": updated})

                elif mtype == "ai.chat":
                    prompt = str(msg.get("text", "")).strip()
                    prov = str(msg.get("provider", settings.ai_provider))
                    mdl = str(msg.get("model", settings.ai_model))
                    if prompt:
                        storage.add_ai_message(prov, "user", prompt)
                        snap = await telemetry.sample()
                        coding_snap = await asyncio.to_thread(collect_coding_command_centre)
                        hist = storage.list_ai_messages(limit=12)
                        res = await chat_with_ai(prompt, prov, mdl, settings, hist, snap, coding_snap)
                        storage.add_ai_message(prov, "assistant", res["reply"])
                        await hub.broadcast_control(
                            {
                                "type": "ai.reply",
                                "provider": prov,
                                "reply": res["reply"],
                                "action": res.get("action"),
                                "messages": storage.list_ai_messages(),
                            }
                        )

                elif mtype == "ai.clear":
                    storage.clear_ai_messages()
                    await hub.broadcast_control({"type": "ai.reply", "messages": []})

                elif mtype == "ai.models":
                    ollama = await list_ollama_models(settings.ollama_url)
                    await websocket.send_text(json.dumps({"type": "ai.models", "ollama": ollama}))

                elif mtype == "notifications.clear":
                    storage.clear_notifications()
                    await hub.broadcast_control({"type": "notifications.update", "notifications": []})

                elif mtype == "clipboard.get":
                    clip = await asyncio.to_thread(get_clipboard)
                    await websocket.send_text(json.dumps({"type": "clipboard.value", "id": msg_id, "text": clip}))

                elif mtype == "clipboard.set":
                    text = str(msg.get("text", ""))
                    await asyncio.to_thread(set_clipboard, text)
                    storage.log_activity(dev_id, "clipboard.set", "ok", f"{len(text)} chars")
                    await websocket.send_text(json.dumps({"type": "ack", "id": msg_id, "ok": True}))

                elif mtype == "system.action":
                    action = str(msg.get("action", ""))
                    params = msg.get("params", {})
                    if security.requires_confirmation(action):
                        approved = await _request_confirmation(action, f"Confirm sensitive action '{action}' on {settings.pc_name}?")
                        if not approved:
                            storage.log_activity(dev_id, action, "denied", "Owner rejected confirmation")
                            await websocket.send_text(json.dumps({"type": "ack", "id": msg_id, "ok": False, "error": "Denied by owner"}))
                            continue
                    try:
                        res = await asyncio.to_thread(execute_deck_action, action, params)
                        storage.log_activity(dev_id, action, "ok", json.dumps(res))
                        ack = {"type": "ack", "id": msg_id, "ok": True, "action": action, "result": res}
                        hub.record_ack(dev_id, msg_id, ack)
                        await websocket.send_text(json.dumps(ack))
                    except Exception as exc:
                        storage.log_activity(dev_id, action, "error", str(exc))
                        await websocket.send_text(json.dumps({"type": "ack", "id": msg_id, "ok": False, "error": str(exc)}))

        except WebSocketDisconnect:
            pass
        finally:
            hub.control_sockets.pop(conn_id, None)
            hub.paused_sockets.discard(conn_id)
            storage.log_activity(dev_id, "ws.disconnect", "ok", "Control channel closed")

    @app.websocket("/ws/screen")
    async def ws_screen(
        websocket: WebSocket,
        token: str = Query(default=""),
        device_id: str = Query(default=""),
        fps: int = Query(default=18),
        quality: int = Query(default=62),
        max_width: int = Query(default=1280),
        monitor: int = Query(default=1),
    ) -> None:
        dev = storage.verify_device_token(token, device_id or None)
        if not dev:
            await websocket.close(code=4001, reason="Unauthorized")
            return
        dev_id = dev["device_id"]
        await websocket.accept()
        conn_id = uuid.uuid4().hex
        hub.screen_sockets[conn_id] = (websocket, dev_id)

        target_fps = max(2, min(30, fps))
        target_quality = max(25, min(90, quality))
        target_width = max(480, min(1920, max_width))
        target_mon = monitor
        sent_meta = False

        async def _recv_stream_settings() -> None:
            nonlocal target_fps, target_quality, target_width, target_mon, sent_meta
            try:
                while True:
                    raw = await websocket.receive_text()
                    cfg = json.loads(raw)
                    if "fps" in cfg:
                        target_fps = max(2, min(30, int(cfg["fps"])))
                    if "quality" in cfg:
                        target_quality = max(25, min(90, int(cfg["quality"])))
                    if "max_width" in cfg:
                        target_width = max(480, min(1920, int(cfg["max_width"])))
                    if "monitor" in cfg:
                        target_mon = int(cfg["monitor"])
                        sent_meta = False
            except Exception:
                pass

        recv_task = asyncio.create_task(_recv_stream_settings())
        try:
            while True:
                t0 = asyncio.get_running_loop().time()
                jpeg_bytes, meta = await asyncio.to_thread(
                    capture_screen_jpeg, target_mon, target_width, target_quality, True
                )
                last_monitor_geo.update(meta)
                if not sent_meta:
                    await websocket.send_text(json.dumps({"type": "screen.meta", **meta}))
                    sent_meta = True
                await websocket.send_bytes(jpeg_bytes)
                elapsed = asyncio.get_running_loop().time() - t0
                delay = max(0.005, (1.0 / target_fps) - elapsed)
                await asyncio.sleep(delay)
        except (WebSocketDisconnect, Exception):
            pass
        finally:
            recv_task.cancel()
            hub.screen_sockets.pop(conn_id, None)

    dash_dist = BASE_DIR / "static" / "dashboard"
    if dash_dist.exists():
        assets_dir = dash_dist / "assets"
        if assets_dir.exists():
            app.mount("/assets", StaticFiles(directory=str(assets_dir)), name="dashboard-assets")

        @app.get("/")
        @app.get("/dashboard")
        async def serve_dashboard() -> FileResponse:
            return FileResponse(dash_dist / "index.html")

        @app.get("/favicon.ico")
        async def serve_favicon() -> FileResponse:
            return FileResponse(dash_dist / "favicon.ico")

        @app.get("/nyxie-icon.png")
        async def serve_icon_png() -> FileResponse:
            return FileResponse(dash_dist / "nyxie-icon.png")
    else:
        @app.get("/")
        async def dashboard_placeholder() -> HTMLResponse:
            return HTMLResponse("<html><body style='background:#0A080E;color:#F4F3F8;font-family:sans-serif;padding:40px'><h2>NYXIE Windows Dashboard</h2><p>Build <code>windows-dashboard/</code> to view the UI.</p></body></html>")

    return app
