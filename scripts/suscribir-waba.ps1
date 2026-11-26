# Suscribe la cuenta de WhatsApp Business (WABA) a esta app para que Meta envíe los mensajes al webhook.
# Lee el token de application-local.properties y nunca lo muestra.
param([Parameter(Mandatory = $true)][string]$IdCuentaWhatsApp)

$archivo = Join-Path $PSScriptRoot "..\src\main\resources\application-local.properties"
$props = @{}
Get-Content $archivo -Encoding UTF8 | Where-Object { $_ -match '^\s*[^#].*=' } | ForEach-Object {
    $k, $v = $_ -split '=', 2; $props[$k.Trim()] = $v.Trim()
}
$token = $props['whatsapp.token-acceso']
$version = if ($props['whatsapp.version-graph']) { $props['whatsapp.version-graph'] } else { 'v25.0' }
if (-not $token) { Write-Host "Falta whatsapp.token-acceso" -ForegroundColor Red; exit 1 }

$url = "https://graph.facebook.com/$version/$IdCuentaWhatsApp/subscribed_apps"
$cabeceras = @{ Authorization = "Bearer $token" }

try {
    Write-Host "Apps suscritas ANTES:" -ForegroundColor Cyan
    (Invoke-RestMethod -Uri $url -Headers $cabeceras -Method Get) | ConvertTo-Json -Depth 5
    Write-Host "Suscribiendo..." -ForegroundColor Cyan
    (Invoke-RestMethod -Uri $url -Headers $cabeceras -Method Post) | ConvertTo-Json -Depth 5
    Write-Host "Apps suscritas DESPUÉS:" -ForegroundColor Cyan
    (Invoke-RestMethod -Uri $url -Headers $cabeceras -Method Get) | ConvertTo-Json -Depth 5
} catch {
    Write-Host "Error: $($_.Exception.Message)" -ForegroundColor Red
    if ($_.ErrorDetails) { Write-Host $_.ErrorDetails.Message -ForegroundColor Red }
}
