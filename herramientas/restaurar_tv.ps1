# Deja el televisor Challenger como estaba antes de NOVA X TV:
# vuelve a activar el inicio de Google, las apps de sistema desactivadas, las animaciones y el DNS.
$adb = if (Get-Command adb -ErrorAction SilentlyContinue) { "adb" } else { Read-Host "Ruta de adb.exe (de platform-tools)" }
$ip = Read-Host "IP del televisor"; if (-not $ip) { exit }
$d = "$ip`:5555"
$ok = $false
for ($i = 1; $i -le 8; $i++) {
    & $adb connect $d 2>&1 | Out-Null; Start-Sleep 4
    $s = (& $adb -s $d get-state 2>&1 | ForEach-Object { "$_" }) -join " "
    if ($s -match "^device") { $ok = $true; break }
    Write-Host "Esperando al televisor... (si sale 'Permitir depuracion', marca 'Permitir siempre' y acepta)"
}
if (-not $ok) { Write-Host "No pude conectar. Revisa que la Depuracion USB este prendida en el televisor." -ForegroundColor Red; Read-Host "Enter para cerrar"; exit }
function T($c) { Write-Host "> $c"; (& $adb -s $d shell $c 2>&1 | ForEach-Object { "$_" }) -join " " | Write-Host }
T "pm enable com.google.android.apps.tv.launcherx"
T "pm enable com.google.android.tungsten.setupwraith"
T "pm enable com.mediatek.tv.retaildemo"
T "pm enable com.electronic.manual"
T "pm enable com.google.android.feedback"
T "settings put global window_animation_scale 1.0"
T "settings put global transition_animation_scale 1.0"
T "settings put global animator_duration_scale 1.0"
T "settings delete global private_dns_specifier"
T "settings delete global private_dns_mode"
# fotos de reposo y apagado automatico, como venian
T "settings put secure screensaver_enabled 1"
T "settings put secure screensaver_activate_on_sleep 1"
T "settings put secure screensaver_activate_on_dock 1"
T "settings put secure sleep_timeout 1200000"
T "settings put secure attentive_timeout 14400000"
T "settings put system screen_off_timeout 600000"
# permiso de encender la pantalla que usa el boton de encendido
T "cmd appops set com.novax.tv TURN_SCREEN_ON default"
# quitar el permiso de accesibilidad de NOVA X TV (barra lateral y cursor)
$acc = (& $adb -s $d shell "settings get secure enabled_accessibility_services" 2>&1 | ForEach-Object { "$_" }) -join ""
if ($acc -match "com\.novax\.tv") {
    $resto = ($acc.Trim() -split ":" | Where-Object { $_ -and $_ -notmatch "com\.novax\.tv" }) -join ":"
    if ($resto) { T "settings put secure enabled_accessibility_services $resto" } else { T "settings delete secure enabled_accessibility_services" }
}
T "input keyevent KEYCODE_HOME"
Write-Host "`nListo: el televisor quedo como antes." -ForegroundColor Green
Read-Host "Enter para cerrar"
