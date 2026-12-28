# NYXIE — Complete User Manual & Package Guide

**NYXIE** is a private, single-owner Windows & Android companion system featuring live desktop streaming, touch-to-mouse control, real-time system telemetry, AI coding monitoring, offline/cloud AI chat, a customizable 12-screen mobile control deck, and a matching Windows desktop dashboard.

---

## 1. What This ZIP Contains & What Every File Does

The archive is organized into separate **Android** and **PC** folders so you can easily install each side on its own device.

### Root
| File | Purpose |
|---|---|
| `NYXIE_USER_MANUAL.md` | This complete installation, file reference, and step-by-step operating guide. |

### `Android/` Folder
| File / Folder | Purpose |
|---|---|
| `Android/NYXIE-Android.apk` | Ready-to-install Android application (`minSdk 26` / Android 8.0+, `targetSdk 36`). Includes all 12 screens, Live Desktop viewer, Cinema Dark & Cinematic Light themes, Landscape support, Profile, Google Search bar, and AI Chat. |
| `Android/source/` | Full Kotlin + Jetpack Compose + Gradle source code (`MainActivity.kt`, `NyxieClient.kt`, `NyxieModels.kt`, `DashboardWidgets.kt`, `DashboardPages.kt`, `LiveDesktopScreen.kt`, `PairingScreen.kt`, `DevicesSecurityScreen.kt`, `ProfileScreen.kt`, `AiChatScreen.kt`, `HomeScreen.kt`, and launcher mipmap icons). Only needed if you want to modify or rebuild the APK in Android Studio. |

### `PC/` Folder
| File / Folder | Purpose |
|---|---|
| `PC/windows-agent/Setup-Windows.bat` | **Run this first on Windows.** Checks Python 3.11+, creates `.venv`, installs dependencies from `requirements.txt`, creates the **NYXIE Companion** Desktop shortcut, and opens the PC app. |
| `PC/windows-agent/Launch NYXIE.bat` | Launches the NYXIE Windows GUI application silently (no terminal window) once setup is complete. |
| `PC/windows-agent/nyxie_launcher.py` | Native Windows GUI control centre: shows dynamic time-of-day greeting, manual **TURN SERVER ON / OFF** toggle, live 6-digit pairing PIN, **Open Windows Dashboard** button, QR launcher, and **Settings & Paths** tab. |
| `PC/windows-agent/main.py` | Headless server entrypoint (generates self-signed TLS cert if missing, prints LAN IP & PIN, and starts the HTTPS/WSS FastAPI server on port `8765`). |
| `PC/windows-agent/launch-windows-dashboard.ps1` | Opens the NYXIE Windows Dashboard (`https://127.0.0.1:8765/`) in a standalone Edge/Chrome app window. |
| `PC/windows-agent/create-windows-shortcut.ps1` | Creates a **NYXIE Companion** shortcut on your Windows Desktop using `assets/nyxie.ico`. |
| `PC/windows-agent/requirements.txt` | Python package dependencies (`fastapi`, `uvicorn`, `websockets`, `mss`, `pillow`, `psutil`, `pyperclip`, `pycaw`, `comtypes`, `cryptography`, `qrcode`, `httpx`, `pydantic`, `pytest`). |
| `PC/windows-agent/assets/` | Contains `nyxie.ico` (multi-size Windows icon) and `nyxie-icon.png`. |
| `PC/windows-agent/static/dashboard/` | Pre-built production bundle of the Windows Dashboard served directly at `https://127.0.0.1:8765/`. |
| `PC/windows-agent/nyxie_agent/` | Core backend Python modules: |
| `  ├── __init__.py` | Package version metadata. |
| `  ├── config.py` | Loads/saves `data/settings.json` (`pc_name`, `port`, `use_tls`, `auto_start_server`, `weather_city`, AI provider settings, confirmation policy). |
| `  ├── storage.py` | SQLite database (`data/nyxie.db`) storing paired devices, hashed tokens, revocation flags, activity audit logs, To-Do tasks, notifications, rules, user profile (`avatar_b64`, bio, metrics, social handles), and AI chat history. |
| `  ├── security.py` | Generates self-signed TLS certificates (`data/certs/`), rotating 6-digit pairing PINs, QR code PNGs, and PIN validation. |
| `  ├── capture.py` | Real-time Windows desktop screen capture (`mss.MSS`) with cursor overlay and adaptive JPEG compression for `/ws/screen`. |
| `  ├── input_win32.py` | Native Windows `user32.dll` `SendInput` driver for virtual-desktop mouse movement, clicks, scroll wheel, Unicode typing, hotkeys, and clipboard sync. |
| `  ├── actions.py` | Real Windows actions for the 12 Control Deck buttons (`Terminal`, `VS Code`, `Browser`, `Files`, `Spotify`, `Discord`, `Snip`, `Task Manager`, `Mute`, `Screen Off`, `Lock`, `Settings`), media transport, volume control, and `browser.search`. |
| `  ├── telemetry.py` | Collects live CPU, GPU (`nvidia-smi`), RAM, network throughput, ping latency, Windows media session (`SMTC`), laptop battery, and Open-Meteo weather/AQI. |
| `  ├── coding_monitor.py` | Scans local sessions and running processes for Claude Code (`~/.claude`), Codex (`~/.codex`), and Gemini/Antigravity (`~/.gemini/antigravity`). |
| `  ├── ai_chat.py` | AI Chat engine supporting **NYXIE Offline** (built-in), **Ollama** (offline local LLMs), **ChatGPT**, **Gemini**, and **Claude**. |
| `  └── server.py` | FastAPI HTTPS + WSS server (`/ws/control`, `/ws/screen`, `/api/pair`, `/api/notify`, `/api/profile`, `/api/settings`, `/api/devices`, `/api/logs`, `/api/local-bootstrap`). |
| `PC/windows-agent/tests/test_phase1.py` | Automated pytest verification suite. |
| `PC/windows-dashboard-source/` | Full React + Vite + TypeScript source code for the Windows Dashboard (`npm install && npm run build` rebuilds into `windows-agent/static/dashboard/`). |

---

## 2. Step-by-Step PC Setup

1. **Install Python 3.11+** from [python.org](https://www.python.org/downloads/) (check **"Add Python to PATH"** during installation).
2. **Extract `nyxie.zip`** to a permanent folder on your PC (for example `C:\nyxie`).
3. Open `C:\nyxie\PC\windows-agent\` and double-click **`Setup-Windows.bat`**.
   - Wait for dependencies to install into `.venv`.
   - A **NYXIE Companion** shortcut will appear on your Desktop and the PC app will open.
4. **Control the Server**:
   - On the opening screen, you will see your greeting (**Good Morning / Afternoon / Evening / Night, \<Name\>**) and server status.
   - Click **TURN SERVER ON** (or **TURN SERVER OFF** anytime) to start or stop the background server manually without opening a terminal.
5. **Open the Windows Dashboard**:
   - Click **Open Windows Dashboard** inside the NYXIE PC app (or open `https://127.0.0.1:8765/` in Edge/Chrome and accept the local self-signed certificate).
6. **Configure Settings & Locate Folders**:
   - Open the **Settings & Paths** tab inside the PC app to edit your **Name**, **Port** (`8765`), **TLS Encryption**, **Auto-Start Server**, or **Weather City**, or click **App Folder**, **Data & DB**, or **TLS Certs** to open those folders directly.

---

## 3. Step-by-Step Android Installation & Pairing

1. Copy **`Android/NYXIE-Android.apk`** onto your Android phone and tap it to install (enable *"Install unknown apps"* if Android asks).
2. Connect your Android phone and Windows PC to the **same Wi-Fi network**.
3. Start the server on your PC (**TURN SERVER ON** in NYXIE Companion).
4. Open **NYXIE** on your phone:
   - **Option A (QR Code)**: On your PC app click **Open Pairing QR in Browser** (or open **Pair Phone** in the Windows Dashboard), then tap **Scan Pairing QR Code** on your phone.
   - **Option B (Manual PIN)**: Enter the PC's **LAN IP** (e.g., `192.168.1.x`), **Port** (`8765`), and the **6-digit PIN** shown in the PC app, keep **Encrypted TLS** checked, and tap **Pair Laptop**.
5. Once paired, your phone saves the pinned TLS certificate fingerprint and bearer token automatically.

---

## 4. How to Operate Every Feature

### Top Utility Bar & Navigation (Android & Windows Dashboard)
- **Bottom Pagination Dots**: Swipe left/right on Android (or click the dots at the bottom on either device) to move through all views.
- **Themes (Palette Icon)**: Switch between **Cinema Dark**, **Cinematic Light**, **Obsidian**, **Neon Pulse**, **Crimson**, **Phantom**, **Aurora**, and **Minimal**.
- **Rotate Button (Android Top Bar)**: Tap the rotation icon to cycle between **Landscape**, **Portrait**, and **Auto (Sensor)** at any time.
- **Profile Avatar (Top Bar)**: Tap your avatar/initial to open your Profile & To-Do screen.
- **AI Chat (`Sparkles` Icon)**: Jump straight to the AI Assistant.
- **Pair (`QR` Icon)**: Pair another PC or switch between paired laptops.

### Page-by-Page Guide
1. **Overview**:
   - **Search Google Widget Bar**: Type any search query and tap **Search PC** to open Google search on your Windows browser (or tap the phone icon on Android to search on your phone).
   - **Clock & Weather**: Live digital clock with seconds and local temperature/conditions.
   - **Media Player**: Displays currently playing Windows media (`Spotify`, browser, etc.) with Play/Pause, Next, Previous, Mute, and a live Windows Volume slider.
   - **Live Telemetry Cards**: Real-time `CPU`, `GPU`, `RAM`, and `NETWORK` cards with live wave graphs.
2. **Gauges & Deck**: Circular ring gauges (`CPU`, `GPU`, `RAM`, `GPU TEMP`), compact media controls, and a 3×4 quick action deck.
3. **Control Deck**: 12 one-tap Windows controls (**Terminal**, **VS Code**, **Browser**, **Files**, **Spotify**, **Discord**, **Snip**, **Task Manager**, **Mute**, **Screen Off**, **Lock**, **Settings**).
4. **AI Quotas**: Monitors local activity windows for **Claude**, **Codex**, and **Gemini / Antigravity**.
5. **Focus & Sessions**: Interactive `25:00` Pomodoro timer (`Start` / `Pause` / `Reset`), live local coding sessions (`working` / `waiting` / `idle`), and quick Rules toggles.
6. **Studio & On Air**: Rules toggles, **ON AIR** status toggle, laptop battery readout, and live notifications feed.
7. **Tasks & Alerts**: Persistent SQLite **TO DO** list (add tasks, tap to toggle `done`) and live **Notifications** (send alerts via `POST https://<pc-ip>:8765/api/notify` with JSON `{"title": "...", "body": "..."}`).
8. **Environment**: Analog clock, sunrise/sunset solar cycle, Air Quality (`AQI`, `PM2.5`, `PM10`, `O3`), and multi-day weather forecast.
9. **Live Desktop (Android)**:
   - Streams your real Windows desktop screen at low latency.
   - **Touch Mouse Mode**: Tap = Left Click, Double-Tap = Double Click, Long-Press = Right Click, Drag = Move Cursor.
   - **Zoom/Pan Mode**: Tap the **Touch Mouse / Zoom/Pan** chip to pinch-zoom and pan around your screen.
   - **Toolbar**: Keyboard icon (type text + `Enter`, `Bksp`, `Esc`, `Ctrl+C`, `Ctrl+V`, `Win+D`, `Alt+Tab`), Clipboard icon (copy PC clipboard to phone or push phone clipboard to PC), and Fullscreen toggle.
10. **Security & Logs**:
    - View all paired devices and their online status.
    - Tap **Revoke** to immediately disconnect a device and invalidate its token.
    - View the SQLite **Activity Audit Log** and test the **Confirmation Required** safety prompt before sensitive commands execute.
11. **Profile & Social**:
    - Upload a profile photo (syncs between Android and Windows), edit **Name**, **Age**, **Height**, **Weight**, **About/Bio**, **Instagram**, **Twitter/X**, **Facebook**, **YouTube** handles, and manage your **To-Do List**.
12. **AI Chat & Offline Extensions**:
    - **NYXIE Offline**: Works offline immediately—ask about live CPU/GPU/RAM/Network, say `"open vs code"`, `"search google for python"`, `"set volume to 50"`, `"what time is it?"`, or type math like `25 * 4`.
    - **Ollama (Offline Local LLM)**: Install Ollama on your PC (`ollama run llama3.2`), select **Ollama** in AI Chat, and talk to local LLMs completely offline.
    - **ChatGPT / Gemini / Claude**: Enter your API key in Settings (or via the tune icon in Android AI Chat) and switch provider pills anytime.

---

## 5. Troubleshooting

- **Phone cannot connect to PC**: Ensure both devices are on the same Wi-Fi network, the server is **ON** in NYXIE Companion, and Windows Firewall allows Python / port `8765` on your private network.
- **Browser shows certificate warning on Windows Dashboard**: This is expected for your private self-signed TLS certificate (`https://127.0.0.1:8765/`). Click **Advanced -> Proceed to 127.0.0.1** (or use `launch-windows-dashboard.ps1`, which passes `--ignore-certificate-errors`).
- **PIN rejected**: Make sure you are reading the current PIN from the running NYXIE Companion window or `/api/pairing` (PINs rotate automatically or when **Rotate PIN** is clicked).
