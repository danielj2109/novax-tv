# Compila y firma NOVA X TV sin Gradle. Resultado: build\NOVAX-TV.apk
# La clave de la llave se pide al ejecutar (o se toma de la variable de entorno NOVAX_CLAVE); no se guarda.
param(
    [Parameter(Mandatory = $true)][string]$BuildTools,
    [Parameter(Mandatory = $true)][string]$AndroidJar,
    [Parameter(Mandatory = $true)][string]$Llave,
    [Parameter(Mandatory = $true)][string]$Alias,
    [string]$Javac = "javac",
    [string]$Java = "java"
)
$ErrorActionPreference = "Stop"
$RAIZ = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$COD = "$RAIZ\app"
$WORK = "$RAIZ\build"
foreach ($p in $BuildTools, $AndroidJar, $Llave, $COD) { if (-not (Test-Path $p)) { throw "No encuentro: $p" } }
function Correr($exe, [string[]]$a) { & $exe @a; if ($LASTEXITCODE -ne 0) { throw "Fallo: $exe (codigo $LASTEXITCODE)" } }
if (Test-Path $WORK) { Remove-Item $WORK -Recurse -Force }
New-Item -ItemType Directory -Force "$WORK\gen", "$WORK\obj", "$WORK\apk" | Out-Null

Correr "$BuildTools\aapt2.exe" @("compile", "--dir", "$COD\res", "-o", "$WORK\res.zip")
Correr "$BuildTools\aapt2.exe" @("link", "-o", "$WORK\base.apk", "-I", $AndroidJar, "--manifest", "$COD\AndroidManifest.xml", "-A", "$COD\assets", "--java", "$WORK\gen", "$WORK\res.zip")
$lista = Get-ChildItem "$COD\src", "$WORK\gen" -Recurse -Filter *.java | ForEach-Object { '"' + ($_.FullName -replace '\\', '/') + '"' }
[IO.File]::WriteAllLines("$WORK\fuentes.txt", [string[]]$lista, (New-Object Text.UTF8Encoding($false)))
Correr $Javac @("-source", "8", "-target", "8", "-encoding", "UTF-8", "-nowarn", "-Xlint:none", "-bootclasspath", $AndroidJar, "-classpath", $AndroidJar, "-d", "$WORK\obj", "@$WORK\fuentes.txt")
Correr $Java @("-Xmx1024M", "-cp", "$BuildTools\lib\dx.jar", "com.android.dx.command.Main", "--dex", "--min-sdk-version=26", "--output=$WORK\apk\classes.dex", "$WORK\obj")
Copy-Item "$WORK\base.apk" "$WORK\unsigned.apk"
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::Open("$WORK\unsigned.apk", "Update")
try { [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$WORK\apk\classes.dex", "classes.dex") } finally { $zip.Dispose() }
Correr "$BuildTools\zipalign.exe" @("-f", "-p", "4", "$WORK\unsigned.apk", "$WORK\aligned.apk")

$pedida = $false
if (-not $env:NOVAX_CLAVE) {
    $segura = Read-Host "Clave de la llave" -AsSecureString
    $env:NOVAX_CLAVE = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($segura))
    $pedida = $true
}
try {
    Correr $Java @("-jar", "$BuildTools\lib\apksigner.jar", "sign", "--ks", $Llave, "--ks-pass", "env:NOVAX_CLAVE", "--key-pass", "env:NOVAX_CLAVE", "--ks-key-alias", $Alias, "--out", "$WORK\NOVAX-TV.apk", "$WORK\aligned.apk")
}
finally { if ($pedida) { Remove-Item Env:NOVAX_CLAVE } }
Correr $Java @("-jar", "$BuildTools\lib\apksigner.jar", "verify", "$WORK\NOVAX-TV.apk")
Write-Host ("LISTO: $WORK\NOVAX-TV.apk  ({0:N0} KB)" -f ((Get-Item "$WORK\NOVAX-TV.apk").Length / 1KB))
