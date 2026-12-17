# Publica una nueva version de Javify en GitHub Releases.
# Uso:  .\publicar.ps1 -Version 0.2 -Notas "Que hay de nuevo"
# Requisitos: GitHub CLI (gh) con sesion iniciada (gh auth login) y la firma en %USERPROFILE%\.javify-firma
param(
    [Parameter(Mandatory = $true)][string]$Version,
    [string]$Notas = ""
)
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

# Repo destino, desde gradle.properties (javify.updateRepo=usuario/repo)
$repoLine = Select-String -Path gradle.properties -Pattern '^javify\.updateRepo=(.+)$'
if (-not $repoLine) { throw "Falta javify.updateRepo=usuario/repo en gradle.properties" }
$repo = $repoLine.Matches[0].Groups[1].Value.Trim()

if (-not (Get-Command gh -ErrorAction SilentlyContinue) -and (Test-Path "C:\Program Files\GitHub CLI\gh.exe")) { $env:Path += ";C:\Program Files\GitHub CLI" }
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { throw "No encuentro gh. Instalalo con: winget install GitHub.cli" }
gh auth status | Out-Null
if ($LASTEXITCODE -ne 0) { throw "gh no tiene sesion. Ejecuta: gh auth login" }
if (-not (Test-Path "$env:USERPROFILE\.javify-firma\keystore.properties")) { throw "No encuentro la firma en $env:USERPROFILE\.javify-firma" }

# Subir versionCode
$props = Get-Content version.properties
$oldCode = [int](($props | Select-String '^versionCode=(\d+)').Matches[0].Groups[1].Value)
$newCode = $oldCode + 1
$original = $props
$props = $props -replace '^versionCode=\d+', "versionCode=$newCode" -replace '^versionName=.*', "versionName=$Version"
$props | Out-File -Encoding ascii version.properties
Write-Host "Version $Version (codigo $newCode) -> $repo"

try {
    $jdk = Get-ChildItem "$env:LOCALAPPDATA\Android" -Directory -Filter "jdk-21*" | Select-Object -First 1
    if ($jdk) { $env:JAVA_HOME = $jdk.FullName }
    .\gradlew.bat assembleRelease --quiet
    if ($LASTEXITCODE -ne 0) { throw "Fallo la compilacion" }

    New-Item -ItemType Directory -Force dist | Out-Null
    $apk = "dist\javify-$newCode.apk"
    Copy-Item app\build\outputs\apk\release\app-release.apk $apk -Force

    if (-not $Notas) { $Notas = "Javify $Version" }
    gh release create "v$Version" $apk --repo $repo --title "Javify $Version" --notes $Notas
    if ($LASTEXITCODE -ne 0) { throw "Fallo al crear la release en GitHub" }
}
catch {
    $original | Out-File -Encoding ascii version.properties
    Write-Host "Error: $_  (version restaurada a codigo $oldCode)" -ForegroundColor Red
    exit 1
}
Write-Host "Publicada. Al abrir Javify en el movil te ofrecera actualizar." -ForegroundColor Green
