# NYXIE — Quick Setup Guide

This package contains everything needed to run **NYXIE** on Windows and Android, plus the full source code.

## Included in This Archive
- `NYXIE-Android.apk` — Ready-to-install Android companion app
- `windows-agent/` — Windows desktop agent, GUI launcher (`nyxie_launcher.py`), and pre-built Windows Dashboard (`static/dashboard/`)
- `windows-dashboard/` — React + TypeScript source code for the Windows Dashboard
- `android-app/` — Kotlin + Jetpack Compose source code for the Android app

## Step 1: Install on Windows
1. Make sure **Python 3.11+** is installed (`Add Python to PATH` enabled).
2. Extract `nyxie.zip` to a folder (for example `C:\nyxie`).
3. Open `nyxie\windows-agent\` and double-click **`Setup-Windows.bat`**.
   - It creates a local `.venv`, installs dependencies, adds a **NYXIE Companion** shortcut to your Desktop, and launches the NYXIE PC app.
4. Click **TURN SERVER ON** (or leave auto-start enabled) and click **Open Windows Dashboard** to view the dashboard.

## Step 2: Install & Pair on Android
1. Copy **`NYXIE-Android.apk`** to your Android phone and install it (allow installing from unknown sources if prompted).
2. Make sure your phone and Windows PC are on the **same Wi-Fi network**.
3. Open **NYXIE** on your phone, tap **Scan Pairing QR Code** (from the Windows app's QR button or Dashboard -> Pair Phone), or enter your PC's LAN IP, port `8765`, and the 6-digit PIN.

## Building From Source (Optional)
- **Windows Dashboard**: `cd windows-dashboard && npm install && npm run build`
- **Android App**: Open `android-app/` in Android Studio (or configure `local.properties` with `sdk.dir=...` and run Gradle `assembleDebug`).
