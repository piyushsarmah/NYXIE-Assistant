from __future__ import annotations

import os
import subprocess
import sys
import threading
import time
import tkinter as tk
import winreg
from datetime import datetime
from tkinter import messagebox, ttk

import httpx
from PIL import Image, ImageTk

from nyxie_agent.ai_chat import detect_cli_tools
from nyxie_agent.config import BASE_DIR, CERTS_DIR, DATA_DIR, DB_PATH, load_settings, save_settings
from nyxie_agent.network_discovery import detect_tailscale_status
from nyxie_agent.security import detect_lan_ip
from nyxie_agent.storage import NyxieStorage

RUN_REG_PATH = r"Software\Microsoft\Windows\CurrentVersion\Run"
RUN_VALUE_NAME = "NYXIECompanion"


def set_windows_startup(enabled: bool) -> None:
    try:
        key = winreg.OpenKey(winreg.HKEY_CURRENT_USER, RUN_REG_PATH, 0, winreg.KEY_SET_VALUE)
        try:
            if enabled:
                bat = BASE_DIR / "Launch NYXIE.bat"
                winreg.SetValueEx(key, RUN_VALUE_NAME, 0, winreg.REG_SZ, f'"{bat}"')
            else:
                try:
                    winreg.DeleteValue(key, RUN_VALUE_NAME)
                except FileNotFoundError:
                    pass
        finally:
            winreg.CloseKey(key)
    except Exception:
        pass


def time_greeting(name: str) -> str:
    hour = datetime.now().hour
    if 5 <= hour < 12:
        part = "Good Morning"
    elif 12 <= hour < 17:
        part = "Good Afternoon"
    elif 17 <= hour < 21:
        part = "Good Evening"
    else:
        part = "Good Night"
    display = name.strip() or "Owner"
    return f"{part}, {display}"


def is_port_open(port: int) -> bool:
    import socket

    try:
        with socket.create_connection(("127.0.0.1", port), timeout=0.4):
            return True
    except Exception:
        return False


class NyxieDesktopApp:
    def __init__(self) -> None:
        self.settings = load_settings()
        self.storage = NyxieStorage(DB_PATH)
        self.proc: subprocess.Popen[bytes] | None = None
        self._tray = None
        self._last_lan_url = ""
        self._last_ts_url = ""
        self._last_cf_url = ""

        self.root = tk.Tk()
        self.root.title("NYXIE 2.0 — Personal Desktop Companion")
        self.root.geometry("580x730")
        self.root.resizable(False, False)
        self.root.configure(bg="#0A080E")

        ico_path = BASE_DIR / "assets" / "nyxie.ico"
        if ico_path.exists():
            try:
                self.root.iconbitmap(str(ico_path))
            except Exception:
                pass

        self._setup_styles()
        self._build_ui()
        self.root.protocol("WM_DELETE_WINDOW", self._minimize_to_tray)

        if self.settings.auto_start_server and not is_port_open(self.settings.port):
            self.start_server()
        self._start_tray_icon()
        self._poll_status()

    def _setup_styles(self) -> None:
        style = ttk.Style()
        style.theme_use("clam")
        style.configure("TNotebook", background="#0A080E", borderwidth=0)
        style.configure("TNotebook.Tab", background="#15121C", foreground="#9E98AC", padding=(14, 8), font=("Segoe UI", 10, "bold"))
        style.map("TNotebook.Tab", background=[("selected", "#261E38")], foreground=[("selected", "#F4F3F8")])

    def _build_ui(self) -> None:
        header = tk.Frame(self.root, bg="#0A080E", pady=14, padx=22)
        header.pack(fill="x")

        png_path = BASE_DIR / "assets" / "nyxie-icon.png"
        if png_path.exists():
            img = Image.open(png_path).resize((64, 64), Image.Resampling.LANCZOS)
            self._logo_photo = ImageTk.PhotoImage(img)
            tk.Label(header, image=self._logo_photo, bg="#0A080E").pack(side="left", padx=(0, 14))

        title_col = tk.Frame(header, bg="#0A080E")
        title_col.pack(side="left", fill="x", expand=True)

        profile = self.storage.get_profile()
        self.greeting_var = tk.StringVar(value=time_greeting(profile.get("name", "Owner")))
        tk.Label(title_col, textvariable=self.greeting_var, bg="#0A080E", fg="#F4F3F8", font=("Segoe UI Light", 18), anchor="w").pack(fill="x")

        self.status_var = tk.StringVar(value="Checking server...")
        self.status_label = tk.Label(title_col, textvariable=self.status_var, bg="#0A080E", fg="#9E98AC", font=("Segoe UI", 10, "bold"), anchor="w")
        self.status_label.pack(fill="x", pady=(4, 0))

        nb = ttk.Notebook(self.root)
        nb.pack(fill="both", expand=True, padx=18, pady=(0, 16))

        home_tab = tk.Frame(nb, bg="#15121C", padx=20, pady=16)
        settings_tab = tk.Frame(nb, bg="#15121C", padx=20, pady=12)
        nb.add(home_tab, text="  Control Centre  ")
        nb.add(settings_tab, text="  Settings & Paths  ")

        # --- CONTROL CENTRE TAB ---
        self.toggle_btn = tk.Button(
            home_tab,
            text="START SERVER",
            command=self.toggle_server,
            bg="#22C55E",
            fg="#090B0E",
            activebackground="#16A34A",
            font=("Segoe UI", 11, "bold"),
            relief="flat",
            pady=10,
            cursor="hand2",
        )
        self.toggle_btn.pack(fill="x", pady=(2, 10))

        top_btns = tk.Frame(home_tab, bg="#15121C")
        top_btns.pack(fill="x", pady=(0, 12))
        tk.Button(
            top_btns,
            text="Open Windows Dashboard",
            command=self.open_dashboard,
            bg="#261E38",
            fg="#F4F3F8",
            font=("Segoe UI", 10, "bold"),
            relief="flat",
            pady=9,
            cursor="hand2",
        ).pack(side="left", fill="x", expand=True, padx=(0, 6))
        tk.Button(
            top_btns,
            text="Quit NYXIE Completely",
            command=self._quit_completely,
            bg="#2A151B",
            fg="#FCA5A5",
            font=("Segoe UI", 9, "bold"),
            relief="flat",
            pady=9,
            cursor="hand2",
        ).pack(side="left")

        info_box = tk.Frame(home_tab, bg="#0F0C15", padx=14, pady=12, highlightbackground="#2E2640", highlightthickness=1)
        info_box.pack(fill="x", pady=4)

        tk.Label(info_box, text="PHONE PAIRING & HYBRID ROUTES", bg="#0F0C15", fg="#A78BFA", font=("Segoe UI", 9, "bold")).pack(anchor="w")
        self.pin_var = tk.StringVar(value="PIN: ------ (5m TTL · Single-Use)")
        tk.Label(info_box, textvariable=self.pin_var, bg="#0F0C15", fg="#F4F3F8", font=("Consolas", 16, "bold")).pack(anchor="w", pady=(5, 2))
        self.url_var = tk.StringVar(value="LAN Endpoint: Server Offline")
        tk.Label(info_box, textvariable=self.url_var, bg="#0F0C15", fg="#22C55E", font=("Segoe UI", 9, "bold")).pack(anchor="w")
        self.ts_var = tk.StringVar(value="Tailscale (Remote): Checking...")
        tk.Label(info_box, textvariable=self.ts_var, bg="#0F0C15", fg="#38BDF8", font=("Segoe UI", 9), wraplength=500, justify="left").pack(anchor="w", pady=(2, 0))
        self.cf_var = tk.StringVar(value="Cloudflare (Optional): Disabled")
        tk.Label(info_box, textvariable=self.cf_var, bg="#0F0C15", fg="#9E98AC", font=("Segoe UI", 9), wraplength=500, justify="left").pack(anchor="w", pady=(2, 0))

        btn_row = tk.Frame(home_tab, bg="#15121C")
        btn_row.pack(fill="x", pady=(10, 8))
        tk.Button(btn_row, text="Open Pairing QR", command=self.open_qr_page, bg="#1D1827", fg="#F4F3F8", font=("Segoe UI", 9, "bold"), relief="flat", pady=8, cursor="hand2").pack(side="left", fill="x", expand=True, padx=(0, 5))
        tk.Button(btn_row, text="Refresh PIN/QR", command=self.rotate_pin, bg="#1D1827", fg="#A78BFA", font=("Segoe UI", 9, "bold"), relief="flat", pady=8, cursor="hand2").pack(side="left", fill="x", expand=True, padx=(0, 5))
        tk.Button(btn_row, text="Copy LAN", command=lambda: self._copy_text(self._last_lan_url, "LAN"), bg="#1D1827", fg="#22C55E", font=("Segoe UI", 9), relief="flat", pady=8, cursor="hand2").pack(side="left", padx=(0, 5))
        tk.Button(btn_row, text="Copy Remote", command=lambda: self._copy_text(self._last_ts_url or self._last_cf_url, "Remote"), bg="#1D1827", fg="#38BDF8", font=("Segoe UI", 9), relief="flat", pady=8, cursor="hand2").pack(side="left")

        diag_box = tk.Frame(home_tab, bg="#0F0C15", padx=12, pady=10, highlightbackground="#2E2640", highlightthickness=1)
        diag_box.pack(fill="both", expand=True, pady=(4, 0))
        tk.Label(diag_box, text="AI AGENTS, SESSIONS & TRAY", bg="#0F0C15", fg="#A78BFA", font=("Segoe UI", 9, "bold")).pack(anchor="w")
        self.diag_var = tk.StringVar(value="Closing window minimizes NYXIE cleanly to the Windows System Tray.")
        tk.Label(diag_box, textvariable=self.diag_var, bg="#0F0C15", fg="#CBD5E1", font=("Segoe UI", 9), justify="left", wraplength=500).pack(anchor="w", pady=(4, 0))

        # --- SETTINGS TAB ---
        self.name_entry = self._add_field(settings_tab, "Your Name (for Greeting & Profile):", profile.get("name", "Owner"))
        self.port_entry = self._add_field(settings_tab, "Server Port:", str(self.settings.port))
        self.city_entry = self._add_field(settings_tab, "Weather City (blank = auto):", self.settings.weather_city)

        self.ts_var_enabled = tk.BooleanVar(value=self.settings.tailscale_enabled)
        tk.Checkbutton(settings_tab, text="Enable Tailscale Private Mesh Endpoint Detection (Recommended)", variable=self.ts_var_enabled, bg="#15121C", fg="#38BDF8", selectcolor="#0A080E", activebackground="#15121C", font=("Segoe UI", 9, "bold")).pack(anchor="w", pady=(4, 2))

        self.cf_var_enabled = tk.BooleanVar(value=self.settings.cloudflare_enabled)
        tk.Checkbutton(settings_tab, text="Enable Optional Cloudflare Fallback Tunnel", variable=self.cf_var_enabled, bg="#15121C", fg="#2DD4BF", selectcolor="#0A080E", activebackground="#15121C", font=("Segoe UI", 9)).pack(anchor="w", pady=(2, 2))

        self.cf_token_entry = self._add_field(settings_tab, "Optional Named Cloudflare Token:", self.settings.cloudflare_tunnel_token)
        self.cf_host_entry = self._add_field(settings_tab, "Optional Cloudflare Hostname:", self.settings.cloudflare_hostname)

        self.tls_var = tk.BooleanVar(value=self.settings.use_tls)
        tk.Checkbutton(settings_tab, text="Enable TLS Encryption (HTTPS / WSS)", variable=self.tls_var, bg="#15121C", fg="#F4F3F8", selectcolor="#0A080E", activebackground="#15121C", font=("Segoe UI", 9)).pack(anchor="w", pady=(2, 1))

        self.autostart_var = tk.BooleanVar(value=self.settings.auto_start_server)
        tk.Checkbutton(settings_tab, text="Auto-start server when NYXIE opens", variable=self.autostart_var, bg="#15121C", fg="#F4F3F8", selectcolor="#0A080E", activebackground="#15121C", font=("Segoe UI", 9)).pack(anchor="w", pady=(1, 1))

        self.win_startup_var = tk.BooleanVar(value=self.settings.start_with_windows)
        tk.Checkbutton(settings_tab, text="Start NYXIE automatically on Windows login", variable=self.win_startup_var, bg="#15121C", fg="#22C55E", selectcolor="#0A080E", activebackground="#15121C", font=("Segoe UI", 9)).pack(anchor="w", pady=(1, 8))

        tk.Button(settings_tab, text="Save Settings (Secrets Stored in Windows Credential Manager)", command=self.save_user_settings, bg="#A78BFA", fg="#0A080E", font=("Segoe UI", 9, "bold"), relief="flat", pady=8, cursor="hand2").pack(fill="x", pady=(0, 10))

        loc_row = tk.Frame(settings_tab, bg="#15121C")
        loc_row.pack(fill="x")
        for label, target in [("App Folder", BASE_DIR), ("Data & DB", DATA_DIR), ("TLS Certs", CERTS_DIR)]:
            tk.Button(loc_row, text=label, command=lambda p=target: os.startfile(str(p)), bg="#1D1827", fg="#E2E8F0", relief="flat", padx=10, pady=6, cursor="hand2").pack(side="left", padx=(0, 8))

        tk.Button(settings_tab, text="Desktop Shortcut", command=self.create_shortcut, bg="#1D1827", fg="#2DD4BF", relief="flat", pady=6, cursor="hand2").pack(fill="x", pady=(8, 0))

    def _add_field(self, parent: tk.Frame, label: str, initial: str) -> tk.Entry:
        tk.Label(parent, text=label, bg="#15121C", fg="#9E98AC", font=("Segoe UI", 8)).pack(anchor="w", pady=(2, 1))
        ent = tk.Entry(parent, bg="#0A080E", fg="#F4F3F8", insertbackground="#F4F3F8", relief="flat", font=("Segoe UI", 9))
        ent.insert(0, initial)
        ent.pack(fill="x", ipady=4, pady=(0, 2))
        return ent

    def _start_tray_icon(self) -> None:
        try:
            import pystray

            png_path = BASE_DIR / "assets" / "nyxie-icon.png"
            icon_img = Image.open(png_path) if png_path.exists() else Image.new("RGB", (64, 64), "#A78BFA")
            menu = pystray.Menu(
                pystray.MenuItem("Open NYXIE", lambda: self.root.after(0, self._restore_from_tray), default=True),
                pystray.MenuItem("Open Web Dashboard", lambda: self.root.after(0, self.open_dashboard)),
                pystray.MenuItem("Exit NYXIE", lambda: self.root.after(0, self._quit_completely)),
            )
            self._tray = pystray.Icon("NYXIE", icon_img, "NYXIE 2.0 Companion", menu)
            threading.Thread(target=self._tray.run, daemon=True).start()
        except Exception:
            self._tray = None

    def _minimize_to_tray(self) -> None:
        if self._tray is not None:
            self.root.withdraw()
        else:
            self._quit_completely()

    def _restore_from_tray(self) -> None:
        self.root.deiconify()
        self.root.lift()
        self.root.focus_force()

    def _quit_completely(self) -> None:
        self.stop_server()
        if self._tray is not None:
            try:
                self._tray.stop()
            except Exception:
                pass
        self.root.destroy()

    def start_server(self) -> None:
        if is_port_open(self.settings.port):
            return
        py_exe = BASE_DIR / ".venv" / "Scripts" / "python.exe"
        flags = getattr(subprocess, "CREATE_NO_WINDOW", 0)
        self.proc = subprocess.Popen([str(py_exe if py_exe.exists() else sys.executable), str(BASE_DIR / "main.py")], cwd=str(BASE_DIR), creationflags=flags)

    def stop_server(self) -> None:
        if self.proc and self.proc.poll() is None:
            self.proc.terminate()
            try:
                self.proc.wait(timeout=4)
            except Exception:
                self.proc.kill()
            self.proc = None
        else:
            subprocess.run(
                [
                    "powershell",
                    "-NoProfile",
                    "-Command",
                    f"Get-NetTCPConnection -LocalPort {self.settings.port} -State Listen -ErrorAction SilentlyContinue | ForEach-Object {{ Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue }}",
                ],
                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
            )

    def toggle_server(self) -> None:
        if is_port_open(self.settings.port):
            self.stop_server()
        else:
            self.start_server()
        self.root.after(450, self._refresh_now)

    def _refresh_now(self) -> None:
        profile = self.storage.get_profile()
        self.greeting_var.set(time_greeting(profile.get("name", "Owner")))
        running = is_port_open(self.settings.port)
        if running:
            self.status_var.set(f"● SERVER ONLINE  •  Port {self.settings.port} (mDNS Active)")
            self.status_label.configure(fg="#22C55E")
            self.toggle_btn.configure(text="TURN SERVER OFF", bg="#EF4444", fg="#FFFFFF", activebackground="#DC2626")
            threading.Thread(target=self._fetch_pairing, daemon=True).start()
        else:
            self.status_var.set("○ SERVER OFFLINE")
            self.status_label.configure(fg="#EF4444")
            self.toggle_btn.configure(text="TURN SERVER ON", bg="#22C55E", fg="#090B0E", activebackground="#16A34A")
            self.pin_var.set("PIN: ------")
            self.url_var.set("LAN Endpoint: Server Offline")
            ts = detect_tailscale_status(self.settings.port, self.settings.use_tls)
            self.ts_var.set(f"Tailscale: {ts['backend_state']} {ts.get('tailscale_ip') or ''}")
            self.cf_var.set("Cloudflare: Offline")

    def _fetch_pairing(self) -> None:
        scheme = "https" if self.settings.use_tls else "http"
        try:
            with httpx.Client(verify=False, timeout=2.0) as client:
                r = client.get(f"{scheme}://127.0.0.1:{self.settings.port}/api/pairing")
                ts = detect_tailscale_status(self.settings.port, self.settings.use_tls)
                if r.status_code == 200:
                    d = r.json()
                    lan_url = d.get("lan_http_url", f"{scheme}://{detect_lan_ip()}:{self.settings.port}")
                    cf_url = d.get("tunnel_url", "") or ""
                    cf_status = d.get("tunnel_status", "disabled")
                    ts_url = ts.get("http_url", "")
                    self._last_lan_url = lan_url
                    self._last_ts_url = ts_url
                    self._last_cf_url = cf_url

                    clis = detect_cli_tools()
                    cli_summary = " | ".join(
                        f"{k.title()}: {'Ready' if v['installed'] else 'Not Installed'}" for k, v in clis.items()
                    )
                    cf_line = f"Cloudflare (Fallback): {cf_url}" if cf_url else f"Cloudflare (Optional): {cf_status}"
                    ts_line = (
                        f"Tailscale (Ready): {ts_url} ({ts['direct_peers']} direct / {ts['relayed_peers']} relay)"
                        if ts.get("running")
                        else f"Tailscale: {ts.get('backend_state')} — install official Tailscale app for remote mesh"
                    )
                    self.root.after(
                        0,
                        lambda: (
                            self.pin_var.set(f"PIN: {d.get('pin', '------')} (5m · Single-Use)"),
                            self.url_var.set(f"LAN (Local): {lan_url}"),
                            self.ts_var.set(ts_line),
                            self.cf_var.set(cf_line),
                            self.diag_var.set(f"AI CLIs -> {cli_summary}\nMinimize closes to Windows System Tray."),
                        ),
                    )
        except Exception:
            pass

    def _copy_text(self, val: str, label: str) -> None:
        if not val:
            messagebox.showinfo("Copy", f"No active {label} address yet.")
            return
        self.root.clipboard_clear()
        self.root.clipboard_append(val)
        self.root.update()
        messagebox.showinfo("Copied", f"Copied {label} URL:\n{val}")

    def rotate_pin(self) -> None:
        if not is_port_open(self.settings.port):
            return
        scheme = "https" if self.settings.use_tls else "http"

        def _work() -> None:
            try:
                with httpx.Client(verify=False, timeout=2.0) as client:
                    client.post(f"{scheme}://127.0.0.1:{self.settings.port}/api/pairing/rotate")
                self.root.after(300, self._refresh_now)
            except Exception:
                pass

        threading.Thread(target=_work, daemon=True).start()

    def _poll_status(self) -> None:
        self._refresh_now()
        self.root.after(2500, self._poll_status)

    def open_dashboard(self) -> None:
        if not is_port_open(self.settings.port):
            self.start_server()
            time.sleep(1.2)
        ps = BASE_DIR / "launch-windows-dashboard.ps1"
        subprocess.Popen(["powershell", "-ExecutionPolicy", "Bypass", "-File", str(ps)], creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))

    def open_qr_page(self) -> None:
        scheme = "https" if self.settings.use_tls else "http"
        os.startfile(f"{scheme}://127.0.0.1:{self.settings.port}/api/pairing/qr.png")  # type: ignore[attr-defined]

    def save_user_settings(self) -> None:
        name = self.name_entry.get().strip() or "Owner"
        self.storage.update_profile({"name": name})
        try:
            self.settings.port = int(self.port_entry.get().strip())
        except ValueError:
            messagebox.showerror("Invalid Port", "Please enter a valid port number.")
            return
        self.settings.weather_city = self.city_entry.get().strip()
        self.settings.tailscale_enabled = bool(self.ts_var_enabled.get())
        self.settings.cloudflare_enabled = bool(self.cf_var_enabled.get())
        if self.cf_token_entry.get().strip():
            self.settings.cloudflare_tunnel_token = self.cf_token_entry.get().strip()
        self.settings.cloudflare_hostname = self.cf_host_entry.get().strip()
        self.settings.use_tls = bool(self.tls_var.get())
        self.settings.auto_start_server = bool(self.autostart_var.get())
        self.settings.start_with_windows = bool(self.win_startup_var.get())
        save_settings(self.settings)
        set_windows_startup(self.settings.start_with_windows)
        self.greeting_var.set(time_greeting(name))
        messagebox.showinfo("NYXIE Settings", "Settings saved safely (secrets stored in Windows Credential Manager).")

    def create_shortcut(self) -> None:
        ps = BASE_DIR / "create-windows-shortcut.ps1"
        res = subprocess.run(["powershell", "-ExecutionPolicy", "Bypass", "-File", str(ps)], capture_output=True, text=True)
        messagebox.showinfo("Desktop Shortcut", res.stdout.strip() or "Shortcut created on Desktop.")

    def run(self) -> None:
        self.root.mainloop()


if __name__ == "__main__":
    NyxieDesktopApp().run()
