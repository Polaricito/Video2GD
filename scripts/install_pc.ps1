param(
    [switch]$ModOnly,
    [switch]$WithApp,
    [string]$GdDir = ""
)

$ErrorActionPreference = "Stop"

try {
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12 -bor [Net.ServicePointManager]::SecurityProtocol
} catch {
}

$RepoOwner = "Polaricito"
$RepoName = "Video2GD"
$ReleaseApi = "https://api.github.com/repos/$RepoOwner/$RepoName/releases/latest"
$Headers = @{ "User-Agent" = "Video2GD-Installer" }

function Write-Info([string]$msg) { Write-Host "[Video2GD] $msg" -ForegroundColor Cyan }
function Write-Ok([string]$msg)   { Write-Host "[OK]       $msg" -ForegroundColor Green }
function Write-Warn([string]$msg) { Write-Host "[WARN]     $msg" -ForegroundColor Yellow }

function Get-SteamLibraryPaths([string]$vdfPath) {
    $paths = New-Object System.Collections.Generic.List[string]
    if (-not (Test-Path $vdfPath)) { return $paths }
    $raw = Get-Content -Path $vdfPath -Raw -Encoding UTF8
    $matches = [regex]::Matches($raw, '"path"\s+"([^"]+)"')
    foreach ($m in $matches) {
        $p = $m.Groups[1].Value -replace '\\\\', '\'
        if ($p -and -not $paths.Contains($p)) {
            $paths.Add($p)
        }
    }
    return $paths
}

function Find-GeometryDashDir([string]$explicitDir) {
    if ($explicitDir) {
        if (Test-Path $explicitDir) { return $explicitDir }
        throw "La ruta especificada no existe: $explicitDir"
    }

    $candidates = New-Object System.Collections.Generic.List[string]
    $regKeys = @(
        "HKCU:\Software\Valve\Steam",
        "HKLM:\SOFTWARE\WOW6432Node\Valve\Steam",
        "HKLM:\SOFTWARE\Valve\Steam"
    )
    foreach ($rk in $regKeys) {
        if (Test-Path $rk) {
            try {
                $props = Get-ItemProperty -Path $rk -ErrorAction SilentlyContinue
                $sp = $props.SteamPath
                if (-not $sp) { $sp = $props.InstallPath }
                if ($sp) {
                    $sp = $sp -replace '/', '\'
                    $candidates.Add((Join-Path $sp "steamapps\common\Geometry Dash"))
                    $vdf = Join-Path $sp "steamapps\libraryfolders.vdf"
                    foreach ($lib in (Get-SteamLibraryPaths $vdf)) {
                        $candidates.Add((Join-Path $lib "steamapps\common\Geometry Dash"))
                    }
                }
            } catch {}
        }
    }

    foreach ($fallback in @(
        "C:\Program Files (x86)\Steam\steamapps\common\Geometry Dash",
        "C:\Program Files\Steam\steamapps\common\Geometry Dash",
        "D:\SteamLibrary\steamapps\common\Geometry Dash",
        "E:\SteamLibrary\steamapps\common\Geometry Dash",
        "F:\SteamLibrary\steamapps\common\Geometry Dash"
    )) {
        if (-not $candidates.Contains($fallback)) { $candidates.Add($fallback) }
    }

    foreach ($dir in $candidates) {
        if (Test-Path (Join-Path $dir "GeometryDash.exe")) {
            return $dir
        }
    }
    return $null
}

Write-Info "Consultando ultima release de $RepoOwner/$RepoName..."
$release = Invoke-RestMethod -Uri $ReleaseApi -Headers $Headers -UseBasicParsing
$tagName = $release.tag_name
Write-Ok "Release encontrada: $tagName"

$modAsset = $release.assets | Where-Object { $_.name -eq "meowl.video2gd.geode" } | Select-Object -First 1
if (-not $modAsset) {
    throw "No se encontro 'meowl.video2gd.geode' en la release $tagName."
}

$resolvedGdDir = Find-GeometryDashDir $GdDir
if (-not $resolvedGdDir) {
    Write-Warn "No se detecto automaticamente Geometry Dash."
    $resolvedGdDir = Read-Host "Ingresa la ruta de la carpeta de Geometry Dash (ej. C:\Program Files (x86)\Steam\steamapps\common\Geometry Dash)"
    if (-not $resolvedGdDir -or -not (Test-Path $resolvedGdDir)) {
        throw "Carpeta de Geometry Dash invalida."
    }
}
Write-Ok "Geometry Dash detectado en: $resolvedGdDir"

if (-not (Test-Path (Join-Path $resolvedGdDir "Geode.dll")) -and -not (Test-Path (Join-Path $resolvedGdDir "geode"))) {
    Write-Warn "No se detecto Geode.dll en esa carpeta. Asegurate de tener Geode instalado (https://geode-sdk.org)."
}

$modsDir = Join-Path $resolvedGdDir "geode\mods"
New-Item -ItemType Directory -Path $modsDir -Force | Out-Null
$modDest = Join-Path $modsDir "meowl.video2gd.geode"

Write-Info "Descargando meowl.video2gd.geode ($tagName)..."
Invoke-WebRequest -Uri $modAsset.browser_download_url -Headers $Headers -OutFile $modDest -UseBasicParsing
Write-Ok "Mod instalado en: $modDest"

$shouldInstallApp = $WithApp
if (-not $ModOnly -and -not $WithApp) {
    $ans = Read-Host "Deseas descargar e instalar tambien Video2GD App para Windows (Video2GD-Setup.exe)? [S/n]"
    if ($ans -eq "" -or $ans -match '^(s|si|y|yes)$') {
        $shouldInstallApp = $true
    }
}

if ($shouldInstallApp) {
    $setupAsset = $release.assets | Where-Object { $_.name -eq "Video2GD-Setup.exe" } | Select-Object -First 1
    if ($setupAsset) {
        $setupPath = Join-Path $env:TEMP "Video2GD-Setup-$tagName.exe"
        Write-Info "Descargando Video2GD-Setup.exe ($tagName)..."
        Invoke-WebRequest -Uri $setupAsset.browser_download_url -Headers $Headers -OutFile $setupPath -UseBasicParsing
        Write-Ok "Iniciando instalador: $setupPath"
        Start-Process -FilePath $setupPath
    } else {
        Write-Warn "No se encontro Video2GD-Setup.exe en la release $tagName."
    }
}

Write-Ok "Instalacion completada. Reinicia Geometry Dash si estaba abierto."
