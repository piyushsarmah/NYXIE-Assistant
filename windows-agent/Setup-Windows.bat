@echo off
title NYXIE — Windows Setup
cd /d "%~dp0"

echo ========================================================
echo   NYXIE — Setting up Windows Companion Agent
echo ========================================================
python --version >nul 2>&1
if errorlevel 1 (
    echo [ERROR] Python 3.11+ was not found in PATH.
    echo Please install Python from https://www.python.org/downloads/ and check "Add Python to PATH".
    pause
    exit /b 1
)

if not exist ".venv\Scripts\python.exe" (
    echo Creating Python virtual environment...
    python -m venv .venv
)

echo Installing required packages...
".venv\Scripts\python.exe" -m pip install --upgrade pip
".venv\Scripts\python.exe" -m pip install -r requirements.txt

echo Creating Desktop Shortcut...
powershell -ExecutionPolicy Bypass -File "%~dp0create-windows-shortcut.ps1"

echo.
echo Setup complete! Launching NYXIE Companion...
start "" "%~dp0.venv\Scripts\pythonw.exe" "%~dp0nyxie_launcher.py"
