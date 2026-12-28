from __future__ import annotations

import hashlib
import sqlite3
from datetime import datetime, timezone
from pathlib import Path
from typing import Any


def _utc_now() -> str:
    return datetime.now(timezone.utc).isoformat()


def _today_str() -> str:
    return datetime.now().strftime("%Y-%m-%d")


def _hash_token(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


class NyxieStorage:
    """SQLite store for paired private devices, session revocation, and activity audit logs."""

    def __init__(self, db_path: Path):
        self.db_path = db_path
        self.db_path.parent.mkdir(parents=True, exist_ok=True)
        self._init_schema()

    def _connect(self) -> sqlite3.Connection:
        conn = sqlite3.connect(self.db_path)
        conn.row_factory = sqlite3.Row
        return conn

    def _init_schema(self) -> None:
        with self._connect() as conn:
            conn.executescript(
                """
                CREATE TABLE IF NOT EXISTS devices (
                    device_id TEXT PRIMARY KEY,
                    device_name TEXT NOT NULL,
                    platform TEXT NOT NULL,
                    token_hash TEXT NOT NULL,
                    paired_at TEXT NOT NULL,
                    last_seen TEXT NOT NULL,
                    revoked INTEGER NOT NULL DEFAULT 0
                );
                CREATE TABLE IF NOT EXISTS activity_logs (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    ts TEXT NOT NULL,
                    device_id TEXT NOT NULL,
                    action TEXT NOT NULL,
                    status TEXT NOT NULL,
                    detail TEXT NOT NULL DEFAULT ''
                );
                CREATE TABLE IF NOT EXISTS todos (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    title TEXT NOT NULL,
                    badge TEXT NOT NULL DEFAULT '',
                    done INTEGER NOT NULL DEFAULT 0,
                    created_at TEXT NOT NULL,
                    due_date TEXT NOT NULL DEFAULT '',
                    icon TEXT NOT NULL DEFAULT 'task',
                    color_theme TEXT NOT NULL DEFAULT 'violet',
                    carried_from TEXT NOT NULL DEFAULT ''
                );
                CREATE TABLE IF NOT EXISTS notifications (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    title TEXT NOT NULL,
                    body TEXT NOT NULL DEFAULT '',
                    level TEXT NOT NULL DEFAULT 'info',
                    ts TEXT NOT NULL
                );
                CREATE TABLE IF NOT EXISTS rules (
                    id TEXT PRIMARY KEY,
                    label TEXT NOT NULL,
                    enabled INTEGER NOT NULL DEFAULT 0
                );
                CREATE TABLE IF NOT EXISTS user_profile (
                    id INTEGER PRIMARY KEY CHECK (id = 1),
                    name TEXT NOT NULL DEFAULT 'Owner',
                    avatar_b64 TEXT NOT NULL DEFAULT '',
                    age TEXT NOT NULL DEFAULT '',
                    height TEXT NOT NULL DEFAULT '',
                    weight TEXT NOT NULL DEFAULT '',
                    bio TEXT NOT NULL DEFAULT '',
                    instagram TEXT NOT NULL DEFAULT '',
                    twitter TEXT NOT NULL DEFAULT '',
                    facebook TEXT NOT NULL DEFAULT '',
                    youtube TEXT NOT NULL DEFAULT '',
                    updated_at TEXT NOT NULL DEFAULT ''
                );
                CREATE TABLE IF NOT EXISTS ai_messages (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    provider TEXT NOT NULL,
                    role TEXT NOT NULL,
                    content TEXT NOT NULL,
                    ts TEXT NOT NULL
                );
                CREATE TABLE IF NOT EXISTS custom_shortcuts (
                    id TEXT PRIMARY KEY,
                    label TEXT NOT NULL,
                    action TEXT NOT NULL,
                    icon TEXT NOT NULL DEFAULT 'bolt',
                    tint TEXT NOT NULL DEFAULT '#A78BFA',
                    group_name TEXT NOT NULL DEFAULT 'Apps',
                    custom_path TEXT NOT NULL DEFAULT '',
                    sort_order INTEGER NOT NULL DEFAULT 0
                );
                """
            )
            if conn.execute("SELECT COUNT(*) FROM user_profile").fetchone()[0] == 0:
                conn.execute(
                    "INSERT INTO user_profile (id, name, bio, updated_at) VALUES (1, 'Owner', 'NYXIE Personal Companion User', ?)",
                    (_utc_now(),),
                )
            if conn.execute("SELECT COUNT(*) FROM rules").fetchone()[0] == 0:
                conn.executemany(
                    "INSERT INTO rules (id, label, enabled) VALUES (?, ?, ?)",
                    [
                        ("music", "Music", 1),
                        ("claude_needs_me", "Claude needs me", 0),
                        ("in_meeting", "In a meeting", 0),
                        ("review_requested", "Review requested", 0),
                        ("evenings", "Evenings", 0),
                    ],
                )
            if conn.execute("SELECT COUNT(*) FROM todos").fetchone()[0] == 0:
                now = _utc_now()
                today = _today_str()
                conn.executemany(
                    "INSERT INTO todos (title, badge, done, created_at, due_date, icon, color_theme) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    [
                        ("Release NYXIE Companion", "today", 0, now, today, "rocket", "violet"),
                        ("Test live desktop stream", "done", 1, now, today, "code", "teal"),
                        ("Configure webhooks & /api/notify", "done", 1, now, today, "bolt", "amber"),
                    ],
                )
            cols = {r["name"] for r in conn.execute("PRAGMA table_info(todos)").fetchall()}
            for col_name, col_def in [
                ("due_date", "TEXT NOT NULL DEFAULT ''"),
                ("icon", "TEXT NOT NULL DEFAULT 'task'"),
                ("color_theme", "TEXT NOT NULL DEFAULT 'violet'"),
                ("carried_from", "TEXT NOT NULL DEFAULT ''"),
            ]:
                if col_name not in cols:
                    conn.execute(f"ALTER TABLE todos ADD COLUMN {col_name} {col_def}")
            conn.execute("UPDATE todos SET due_date = ? WHERE due_date = ''", (_today_str(),))

    def upsert_device(self, device_id: str, device_name: str, platform: str, raw_token: str) -> dict[str, Any]:
        now = _utc_now()
        thash = _hash_token(raw_token)
        with self._connect() as conn:
            conn.execute(
                """
                INSERT INTO devices (device_id, device_name, platform, token_hash, paired_at, last_seen, revoked)
                VALUES (?, ?, ?, ?, ?, ?, 0)
                ON CONFLICT(device_id) DO UPDATE SET
                    device_name = excluded.device_name,
                    platform = excluded.platform,
                    token_hash = excluded.token_hash,
                    last_seen = excluded.last_seen,
                    revoked = 0
                """,
                (device_id, device_name, platform, thash, now, now),
            )
        return self.get_device(device_id) or {}

    def verify_device_token(self, raw_token: str, device_id: str | None = None) -> dict[str, Any] | None:
        if not raw_token:
            return None
        thash = _hash_token(raw_token)
        with self._connect() as conn:
            if device_id:
                row = conn.execute(
                    "SELECT * FROM devices WHERE device_id = ? AND token_hash = ? AND revoked = 0",
                    (device_id, thash),
                ).fetchone()
            else:
                row = conn.execute(
                    "SELECT * FROM devices WHERE token_hash = ? AND revoked = 0",
                    (thash,),
                ).fetchone()
            if not row:
                return None
            conn.execute("UPDATE devices SET last_seen = ? WHERE device_id = ?", (_utc_now(), row["device_id"]))
            return dict(row)

    def get_device(self, device_id: str) -> dict[str, Any] | None:
        with self._connect() as conn:
            row = conn.execute(
                "SELECT device_id, device_name, platform, paired_at, last_seen, revoked FROM devices WHERE device_id = ?",
                (device_id,),
            ).fetchone()
            return dict(row) if row else None

    def list_devices(self) -> list[dict[str, Any]]:
        with self._connect() as conn:
            rows = conn.execute(
                "SELECT device_id, device_name, platform, paired_at, last_seen, revoked FROM devices ORDER BY last_seen DESC"
            ).fetchall()
            return [dict(r) for r in rows]

    def revoke_device(self, device_id: str) -> bool:
        with self._connect() as conn:
            cur = conn.execute("UPDATE devices SET revoked = 1 WHERE device_id = ?", (device_id,))
            return cur.rowcount > 0

    def log_activity(self, device_id: str, action: str, status: str, detail: str = "") -> None:
        with self._connect() as conn:
            conn.execute(
                "INSERT INTO activity_logs (ts, device_id, action, status, detail) VALUES (?, ?, ?, ?, ?)",
                (_utc_now(), device_id, action, status, detail[:500]),
            )

    def get_logs(self, limit: int = 80) -> list[dict[str, Any]]:
        with self._connect() as conn:
            rows = conn.execute(
                "SELECT id, ts, device_id, action, status, detail FROM activity_logs ORDER BY id DESC LIMIT ?",
                (limit,),
            ).fetchall()
            return [dict(r) for r in rows]

    def rollover_undone_todos(self, target_date: str | None = None) -> None:
        today = target_date or _today_str()
        with self._connect() as conn:
            conn.execute(
                """
                UPDATE todos
                SET carried_from = CASE WHEN carried_from = '' THEN due_date ELSE carried_from END,
                    due_date = ?
                WHERE done = 0 AND due_date != '' AND due_date < ?
                """,
                (today, today),
            )

    def list_todos(self, today_override: str | None = None) -> list[dict[str, Any]]:
        self.rollover_undone_todos(today_override)
        with self._connect() as conn:
            rows = conn.execute(
                "SELECT id, title, badge, done, created_at, due_date, icon, color_theme, carried_from FROM todos ORDER BY due_date ASC, done ASC, id ASC"
            ).fetchall()
            return [
                {
                    "id": r["id"],
                    "title": r["title"],
                    "badge": r["badge"],
                    "done": bool(r["done"]),
                    "due_date": r["due_date"] or _today_str(),
                    "icon": r["icon"] or "task",
                    "color_theme": r["color_theme"] or "violet",
                    "carried_from": r["carried_from"] or "",
                }
                for r in rows
            ]

    def add_todo(
        self,
        title: str,
        badge: str = "today",
        due_date: str = "",
        icon: str = "task",
        color_theme: str = "violet",
    ) -> dict[str, Any]:
        now = _utc_now()
        d = due_date.strip() or _today_str()
        with self._connect() as conn:
            cur = conn.execute(
                "INSERT INTO todos (title, badge, done, created_at, due_date, icon, color_theme, carried_from) VALUES (?, ?, 0, ?, ?, ?, ?, '')",
                (title, badge, now, d, icon or "task", color_theme or "violet"),
            )
            return {
                "id": cur.lastrowid,
                "title": title,
                "badge": badge,
                "done": False,
                "due_date": d,
                "icon": icon or "task",
                "color_theme": color_theme or "violet",
                "carried_from": "",
            }

    def toggle_todo(self, todo_id: int) -> None:
        with self._connect() as conn:
            conn.execute("UPDATE todos SET done = CASE WHEN done = 1 THEN 0 ELSE 1 END WHERE id = ?", (todo_id,))

    def delete_todo(self, todo_id: int) -> None:
        with self._connect() as conn:
            conn.execute("DELETE FROM todos WHERE id = ?", (todo_id,))

    def reset_todos(self, mode: str = "completed", due_date: str = "") -> None:
        with self._connect() as conn:
            if mode == "all":
                conn.execute("DELETE FROM todos")
            elif mode == "day" and due_date:
                conn.execute("DELETE FROM todos WHERE due_date = ?", (due_date,))
            elif mode == "uncheck_day" and due_date:
                conn.execute("UPDATE todos SET done = 0 WHERE due_date = ?", (due_date,))
            else:
                if due_date:
                    conn.execute("DELETE FROM todos WHERE done = 1 AND due_date = ?", (due_date,))
                else:
                    conn.execute("DELETE FROM todos WHERE done = 1")

    def add_notification(self, title: str, body: str = "", level: str = "info") -> dict[str, Any]:
        now = _utc_now()
        with self._connect() as conn:
            cur = conn.execute(
                "INSERT INTO notifications (title, body, level, ts) VALUES (?, ?, ?, ?)",
                (title, body, level, now),
            )
            return {"id": cur.lastrowid, "title": title, "body": body, "level": level, "ts": now}

    def list_notifications(self, limit: int = 20) -> list[dict[str, Any]]:
        with self._connect() as conn:
            rows = conn.execute("SELECT id, title, body, level, ts FROM notifications ORDER BY id DESC LIMIT ?", (limit,)).fetchall()
            return [dict(r) for r in rows]

    def clear_notifications(self) -> None:
        with self._connect() as conn:
            conn.execute("DELETE FROM notifications")

    def list_rules(self) -> list[dict[str, Any]]:
        with self._connect() as conn:
            rows = conn.execute("SELECT id, label, enabled FROM rules ORDER BY rowid ASC").fetchall()
            return [{"id": r["id"], "label": r["label"], "enabled": bool(r["enabled"])} for r in rows]

    def toggle_rule(self, rule_id: str) -> None:
        with self._connect() as conn:
            conn.execute("UPDATE rules SET enabled = CASE WHEN enabled = 1 THEN 0 ELSE 1 END WHERE id = ?", (rule_id,))

    def get_profile(self) -> dict[str, Any]:
        with self._connect() as conn:
            row = conn.execute("SELECT * FROM user_profile WHERE id = 1").fetchone()
            if not row:
                return {"name": "Owner", "avatar_b64": "", "age": "", "height": "", "weight": "", "bio": "", "instagram": "", "twitter": "", "facebook": "", "youtube": ""}
            d = dict(row)
            d.pop("id", None)
            return d

    def update_profile(self, data: dict[str, Any]) -> dict[str, Any]:
        fields = ["name", "avatar_b64", "age", "height", "weight", "bio", "instagram", "twitter", "facebook", "youtube"]
        current = self.get_profile()
        merged = {k: str(data.get(k, current.get(k, "")) or "") for k in fields}
        if not merged["name"].strip():
            merged["name"] = "Owner"
        with self._connect() as conn:
            conn.execute(
                """
                UPDATE user_profile SET
                    name = ?, avatar_b64 = ?, age = ?, height = ?, weight = ?,
                    bio = ?, instagram = ?, twitter = ?, facebook = ?, youtube = ?,
                    updated_at = ?
                WHERE id = 1
                """,
                (
                    merged["name"], merged["avatar_b64"], merged["age"], merged["height"],
                    merged["weight"], merged["bio"], merged["instagram"], merged["twitter"],
                    merged["facebook"], merged["youtube"], _utc_now(),
                ),
            )
        return self.get_profile()

    def add_ai_message(self, provider: str, role: str, content: str) -> dict[str, Any]:
        now = _utc_now()
        with self._connect() as conn:
            cur = conn.execute(
                "INSERT INTO ai_messages (provider, role, content, ts) VALUES (?, ?, ?, ?)",
                (provider, role, content, now),
            )
            return {"id": cur.lastrowid, "provider": provider, "role": role, "content": content, "ts": now}

    def list_ai_messages(self, limit: int = 40) -> list[dict[str, Any]]:
        with self._connect() as conn:
            rows = conn.execute(
                "SELECT id, provider, role, content, ts FROM ai_messages ORDER BY id DESC LIMIT ?",
                (limit,),
            ).fetchall()
            return [dict(r) for r in reversed(rows)]

    def clear_ai_messages(self) -> None:
        with self._connect() as conn:
            conn.execute("DELETE FROM ai_messages")

    def list_shortcuts(self) -> list[dict[str, Any]]:
        with self._connect() as conn:
            rows = conn.execute(
                "SELECT id, label, action, icon, tint, group_name, custom_path, sort_order FROM custom_shortcuts ORDER BY sort_order ASC, rowid ASC"
            ).fetchall()
            return [dict(r) for r in rows]

    def replace_shortcuts(self, items: list[dict[str, Any]]) -> list[dict[str, Any]]:
        with self._connect() as conn:
            conn.execute("DELETE FROM custom_shortcuts")
            for idx, it in enumerate(items):
                sid = str(it.get("id") or f"sc-{idx}")[:40]
                conn.execute(
                    """
                    INSERT INTO custom_shortcuts (id, label, action, icon, tint, group_name, custom_path, sort_order)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    (
                        sid,
                        str(it.get("label") or "Shortcut")[:40],
                        str(it.get("action") or "app.custom")[:64],
                        str(it.get("icon") or "bolt")[:32],
                        str(it.get("tint") or "#A78BFA")[:16],
                        str(it.get("group_name") or "Custom")[:24],
                        str(it.get("custom_path") or "")[:300],
                        int(it.get("sort_order", idx)),
                    ),
                )
        return self.list_shortcuts()


