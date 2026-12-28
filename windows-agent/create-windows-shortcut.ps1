$WshShell = New-Object -ComObject WScript.Shell
$DesktopPath = [Environment]::GetFolderPath("Desktop")
$ShortcutPath = Join-Path $DesktopPath "NYXIE Companion.lnk"
$AgentDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$IconPath = Join-Path $AgentDir "assets\nyxie.ico"
$PythonW = Join-Path $AgentDir ".venv\Scripts\pythonw.exe"
$LauncherPy = Join-Path $AgentDir "nyxie_launcher.py"

$Shortcut = $WshShell.CreateShortcut($ShortcutPath)
$Shortcut.TargetPath = $PythonW
$Shortcut.Arguments = "`"$LauncherPy`""
$Shortcut.WorkingDirectory = $AgentDir
$Shortcut.IconLocation = $IconPath
$Shortcut.Description = "NYXIE Personal Companion & Server Control"
$Shortcut.Save()
Write-Output "Created Windows shortcut at $ShortcutPath"
