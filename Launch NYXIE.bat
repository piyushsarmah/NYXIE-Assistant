@echo off
cd /d "%~dp0windows-agent"
start "" "%~dp0windows-agent\.venv\Scripts\pythonw.exe" "%~dp0windows-agent\nyxie_launcher.py"
