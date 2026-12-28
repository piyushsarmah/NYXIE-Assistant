from __future__ import annotations

import json
import socket
import uuid
from pathlib import Path

from pydantic import BaseModel, Field

BASE_DIR = Path(__file__).resolve().parent.parent
DATA_DIR = BASE_DIR / "data"
CERTS_DIR = DATA_DIR / "certs"
DB_PATH = DATA_DIR / "nyxie.db"
CONFIG_PATH = DATA_DIR / "settings.json"
KEYRING_SERVICE = "NYXIE-Windows-Agent"
SECRET_FIELDS = ("openai_api_key", "gemini_api_key", "claude_api_key", "cloudflare_tunnel_token")


def _keyring_get(account: str) -> str:
    try:
        import keyring

        val = keyring.get_password(KEYRING_SERVICE, account)
        return val or ""
    except Exception:
        return ""


def _keyring_set(account: str, value: str) -> bool:
    try:
        import keyring

        if value.strip():
            keyring.set_password(KEYRING_SERVICE, account, value.strip())
        else:
            try:
                keyring.delete_password(KEYRING_SERVICE, account)
            except Exception:
                pass
        return True
    except Exception:
        return False


class OwnerSettings(BaseModel):
    pc_id: str = Field(default_factory=lambda: f"nyxie-pc-{uuid.uuid4().hex[:8]}")
    pc_name: str = Field(default_factory=socket.gethostname)
    bind_host: str = "0.0.0.0"
    port: int = 8765
    use_tls: bool = True
    auto_start_server: bool = True
    start_with_windows: bool = False
    connection_preference: str = "auto"  # auto | lan | tailscale | cloudflare
    tailscale_enabled: bool = True
    cloudflare_enabled: bool = False  # Optional fallback; Tailscale is preferred remote transport
    cloudflare_tunnel_token: str = ""
    cloudflare_hostname: str = ""
    cloudflared_path: str = ""
    weather_city: str = ""
    theme_id: str = "cinema_dark"
    ai_provider: str = "offline"  # offline | ollama | openai | gemini | claude
    ai_execution_mode: str = "auto"  # auto | cli | api | offline
    ai_model: str = "nyxie-offline"
    ollama_url: str = "http://127.0.0.1:11434"
    openai_api_key: str = ""
    gemini_api_key: str = ""
    claude_api_key: str = ""
    require_confirmation_for: list[str] = Field(
        default_factory=lambda: [
            "system.shutdown",
            "system.restart",
            "system.sleep",
            "files.delete",
            "shell.elevated",
        ]
    )

    def to_public_dict(self) -> dict[str, object]:
        data = self.model_dump()
        data["has_openai_key"] = bool(self.openai_api_key.strip())
        data["has_gemini_key"] = bool(self.gemini_api_key.strip())
        data["has_claude_key"] = bool(self.claude_api_key.strip())
        data["has_cloudflare_token"] = bool(self.cloudflare_tunnel_token.strip())
        for f in SECRET_FIELDS:
            data[f] = ""
        return data


def save_settings(cfg: OwnerSettings, path: Path = CONFIG_PATH, use_keyring: bool = True) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    raw = cfg.model_dump()
    if use_keyring:
        for field in SECRET_FIELDS:
            val = str(raw.get(field) or "")
            if _keyring_set(f"{cfg.pc_id}:{field}", val):
                raw[field] = ""
    path.write_text(json.dumps(raw, indent=2), encoding="utf-8")


def load_settings(path: Path = CONFIG_PATH, use_keyring: bool = True) -> OwnerSettings:
    path.parent.mkdir(parents=True, exist_ok=True)
    if path.exists():
        try:
            raw = json.loads(path.read_text(encoding="utf-8"))
            cfg = OwnerSettings.model_validate(raw)
            migrated = False
            if use_keyring:
                for field in SECRET_FIELDS:
                    cur = str(getattr(cfg, field) or "").strip()
                    if cur:
                        if _keyring_set(f"{cfg.pc_id}:{field}", cur):
                            migrated = True
                    else:
                        loaded = _keyring_get(f"{cfg.pc_id}:{field}")
                        if loaded:
                            setattr(cfg, field, loaded)
            if migrated:
                save_settings(cfg, path=path, use_keyring=True)
            return cfg
        except Exception:
            pass
    cfg = OwnerSettings()
    save_settings(cfg, path=path, use_keyring=use_keyring)
    return cfg
