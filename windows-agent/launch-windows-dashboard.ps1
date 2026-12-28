$edge = "${env:ProgramFiles(x86)}\Microsoft\Edge\Application\msedge.exe"
$chrome = "$env:ProgramFiles\Google\Chrome\Application\chrome.exe"
$url = "https://127.0.0.1:8765/"

if (Test-Path $edge) {
    Start-Process $edge "--app=$url --ignore-certificate-errors"
} elseif (Test-Path $chrome) {
    Start-Process $chrome "--app=$url --ignore-certificate-errors"
} else {
    Start-Process $url
}
