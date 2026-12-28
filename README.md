# NYXIE — Private AI Desktop & Android Companion

NYXIE is a private, single-owner remote desktop, voice-intelligence, and Windows automation companion connecting your Android phone and Windows laptop over an encrypted local-first connection.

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
