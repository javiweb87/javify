# Sube el codigo fuente a GitHub (lo exige la licencia GPLv3). Ejecutar ANTES de publicar.ps1,
# con la misma version, para que la etiqueta de la version apunte a su codigo.
# Uso:  .\subir-codigo.ps1 -Version 0.14
param([Parameter(Mandatory = $true)][string]$Version)
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { $env:Path += ";C:\Program Files\GitHub CLI" }
$utf8 = New-Object Text.UTF8Encoding $false
$repo = (Select-String -Path gradle.properties -Pattern '^javify\.updateRepo=(.+)$').Matches[0].Groups[1].Value.Trim()
$owner = $repo.Split('/')[0]

function Send-Api($path, $body, $method = 'POST') {
    $tmp = [IO.Path]::GetTempFileName()
    try {
        [IO.File]::WriteAllText($tmp, ($body | ConvertTo-Json -Depth 6 -Compress), $utf8)
        $out = gh api -X $method "repos/$repo/$path" --input $tmp
        if ($LASTEXITCODE -ne 0) { throw "Fallo GitHub en $path" }
        ($out -join '') | ConvertFrom-Json
    } finally { Remove-Item $tmp }
}

# Solo lo de esta lista: nada de claves, APK, capturas ni rutas de este ordenador.
$files = @('.gitignore', 'LICENSE', 'README.md', 'build.gradle.kts', 'settings.gradle.kts', 'gradle.properties',
    'gradlew', 'gradlew.bat', 'publicar.ps1', 'subir-codigo.ps1', 'version.properties',
    'app/build.gradle.kts', 'app/proguard-rules.pro')
$files += Get-ChildItem gradle, app\src -Recurse -File | ForEach-Object {
    $_.FullName.Substring($PSScriptRoot.Length + 1).Replace('\', '/')
}

$tree = foreach ($path in $files) {
    $bytes = [IO.File]::ReadAllBytes("$PSScriptRoot\$path")
    if ($path -eq 'gradle.properties') {
        $text = $utf8.GetString($bytes) -replace '(?m)^org\.gradle\.java\.installations\.paths=.*\r?\n(\r?\n)?', ''
        $bytes = $utf8.GetBytes($text)
    }
    if ($path -eq 'version.properties') {
        # La version que pondra publicar.ps1.
        $text = $utf8.GetString($bytes)
        $code = [int][regex]::Match($text, 'versionCode=(\d+)').Groups[1].Value + 1
        $text = $text -replace 'versionCode=\d+', "versionCode=$code" -replace 'versionName=[^\r\n]*', "versionName=$Version"
        $bytes = $utf8.GetBytes($text)
    }
    $blob = Send-Api 'git/blobs' @{ content = [Convert]::ToBase64String($bytes); encoding = 'base64' }
    $mode = if ($path -eq 'gradlew') { '100755' } else { '100644' }
    @{ path = $path; mode = $mode; type = 'blob'; sha = $blob.sha }
}

$parent = gh api "repos/$repo/git/ref/heads/main" --jq .object.sha
$newTree = Send-Api 'git/trees' @{ tree = @($tree) }
$who = @{ name = $owner; email = "$owner@users.noreply.github.com" }
$commit = Send-Api 'git/commits' @{
    message = "Javify $Version`n`nCo-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
    tree = $newTree.sha; parents = @($parent); author = $who; committer = $who
}
Send-Api 'git/refs/heads/main' @{ sha = $commit.sha; force = $false } 'PATCH' | Out-Null
Write-Host "Codigo de la $Version subido: $($files.Count) archivos, $($commit.sha)"
