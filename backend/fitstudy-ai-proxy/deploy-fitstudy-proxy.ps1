# FitStudy AI Proxy — 1-Schritt Live-Deployment auf deinem Cloudflare-Konto
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

Write-Host "=== 1/5 Cloudflare Login prüfen ===" -ForegroundColor Cyan
$whoami = npx wrangler whoami 2>&1 | Out-String
if ($whoami -match "not authenticated") {
    Write-Host "Öffne Browser für Cloudflare-Login..." -ForegroundColor Yellow
    npx wrangler login
}

Write-Host "=== 2/5 KV-Namespace QUOTA_KV anlegen (falls neu) ===" -ForegroundColor Cyan
$kvOut = npx wrangler kv namespace create QUOTA_KV 2>&1 | Out-String
Write-Host $kvOut
if ($kvOut -match '"id":\s*"([a-f0-9]+)"') {
    $kvId = $Matches[1]
    $cfg = Get-Content "wrangler.jsonc" -Raw
    $cfg = $cfg -replace "fitstudy-quota-kv-placeholder", $kvId
    Set-Content "wrangler.jsonc" $cfg -NoNewline
    Write-Host "wrangler.jsonc mit echter KV-ID ($kvId) aktualisiert." -ForegroundColor Green
}

Write-Host "=== 3/5 SESSION_SECRET sicher generieren & setzen ===" -ForegroundColor Cyan
$bytes = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$sessionSecret = -join ($bytes | ForEach-Object { $_.ToString("x2") })
$sessionSecret | npx wrangler secret put SESSION_SECRET

Write-Host "=== 4/5 GEMINI_API_KEY als Cloudflare-Secret setzen ===" -ForegroundColor Cyan
Write-Host "Bitte füge jetzt deinen Google AI Studio Key ein (aistudio.google.com/apikey) und drücke Enter:" -ForegroundColor Yellow
npx wrangler secret put GEMINI_API_KEY

Write-Host "=== 5/5 Worker live deployen ===" -ForegroundColor Cyan
npx wrangler deploy
Write-Host "`nFertig! Kopiere die angezeigte https://fitstudy-ai-proxy.<dein-name>.workers.dev URL in die FitStudy-App (oder sag sie mir für den Default-Build)." -ForegroundColor Green
