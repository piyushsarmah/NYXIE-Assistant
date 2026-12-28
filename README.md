# NYXIE — Private AI Desktop & Android Companion

NYXIE is a private, single-owner remote desktop, voice-intelligence, and Windows automation companion connecting your Android phone and Windows laptop over an encrypted local-first connection.

## 📱 NYXIE in Action

Explore the Android companion, real-time hardware monitoring,
remote desktop controls and productivity tools.

### Dashboard & System Controls

| Home Dashboard | Hardware Monitor | Control Deck |
|:---:|:---:|:---:|
| ![Home](nyxie%20screenshot/home.png) | ![Hardware](nyxie%20screenshot/hardware-monitor.png) | ![Controls](nyxie%20screenshot/control-deck.png) |

### AI & Productivity

| AI Assistant | AI Quotas | Focus Timer |
|:---:|:---:|:---:|
| ![AI](nyxie%20screenshot/search-ai.png) | ![Quotas](nyxie%20screenshot/ai-quotas.png) | ![Focus](nyxie%20screenshot/focus.png) |

### Automation & Lifestyle

| Studio & Alerts | Quick Notes | Environment |
|:---:|:---:|:---:|
| ![Studio](nyxie%20screenshot/studio-alerts.png) | ![Notes](nyxie%20screenshot/quick-notes.png) | ![Environment](nyxie%20screenshot/environment.png) |

### Remote Access & Planning

| Live Desktop | To-Do Calendar |
|:---:|:---:|
| ![Desktop](nyxie%20screenshot/live-desktop.png) | ![Calendar](nyxie%20screenshot/calendar.png) |

---

## Folder Structure
- `windows-agent/` — Lightweight Python 3.14 Windows companion service (HTTPS/WSS, SQLite audit & device store, DXGI/GDI screen capture, Win32 `SendInput` automation).
- `android-app/` — Native Kotlin + Jetpack Compose Android control centre (QR/PIN pairing, live low-latency desktop streaming, touch-to-mouse, keyboard, clipboard, themes, session security).
- `web-editor/` — Browser-based visual dashboard editor (Phase 6 expansion).
- `shared/` — Shared protocol schemas and documentation.

## Phase 1 Quick Start
1. Start the Windows Agent:
   ```powershell
   cd windows-agent
   .\.venv\Scripts\python.exe main.py
   ```
2. Pair your Android phone by scanning the QR code (`/api/pairing/qr.png`) or entering the LAN IP, port (`8765`), and 6-digit PIN printed in the console.
3. Open **Live Desktop** in the Android app to view your real Windows screen with touch-to-mouse, scrolling, zoom, keyboard input, and clipboard sync.
