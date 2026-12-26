# STORM DS - Unified Rust + STORM INSTALLER Build & Sign Pipeline (Laws 31-36, 44, E241)
param(
    [switch]$SkipCargoBuild
)
$ErrorActionPreference = "Stop"
[System.Diagnostics.Process]::GetCurrentProcess().PriorityClass = [System.Diagnostics.ProcessPriorityClass]::BelowNormal
$env:CARGO_BUILD_JOBS = "4"
$env:SCCACHE_CACHE_SIZE = "30G"
$sccacheCandidate = "C:\Users\ReiKa\AppData\Local\Microsoft\WinGet\Packages\Mozilla.sccache_Microsoft.Winget.Source_8wekyb3d8bbwe\sccache-v0.21.0-x86_64-pc-windows-msvc\sccache.exe"
if (Test-Path $sccacheCandidate) { $env:RUSTC_WRAPPER = $sccacheCandidate }
$env:CARGO_TARGET_DIR = "F:\STORM ALL PROJECTS\WORK\RUST_MIGRATION_2026_12\cargo_target"

$scriptDir = $PSScriptRoot
if (-not $scriptDir) { $scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path }
$repoRoot = Split-Path -Parent $scriptDir
$cargoToml = Join-Path $scriptDir "Cargo.toml"
$installerDir = Join-Path $scriptDir "installer"
$installerProj = Join-Path $installerDir "StormDs.Installer.csproj"
$filesDir = Join-Path $repoRoot "Files"
$releasesDir = Join-Path $repoRoot "releases"
$stageDir = Join-Path $env:CARGO_TARGET_DIR "stage_ds"
$portableStage = Join-Path $env:CARGO_TARGET_DIR "portable_ds"

if (-not (Test-Path $filesDir)) { New-Item -ItemType Directory -Path $filesDir | Out-Null }
if (-not (Test-Path $releasesDir)) { New-Item -ItemType Directory -Path $releasesDir | Out-Null }

# Read version dynamically from Cargo.toml (Single Source of Truth)
$cargoTxt = Get-Content $cargoToml -Raw
$verMatch = [regex]::Match($cargoTxt, '(?m)^version\s*=\s*"([^"]+)"')
if (-not $verMatch.Success) { throw "Could not read version from Cargo.toml" }
$appVersion = $verMatch.Groups[1].Value

$setupExeName = "STORM_DS_${appVersion}_Setup.exe"
$portableZipName = "STORM_DS_${appVersion}_Portable.zip"
$setupExeFiles = Join-Path $filesDir $setupExeName
$portableZipFiles = Join-Path $filesDir $portableZipName
$signtool = "C:\Program Files (x86)\Windows Kits\10\bin\10.0.26100.0\x64\signtool.exe"

# Locate trusted CN=STORM TEAM cert from Windows store (zero passwords)
$cert = $null
$trustedThumb = "D996584B7CA0B17D2A348D321D06F1071CA46E58"
foreach ($loc in @('CurrentUser', 'LocalMachine')) {
    if ($cert) { break }
    try {
        $store = [System.Security.Cryptography.X509Certificates.X509Store]::new('My', $loc)
        $store.Open('ReadOnly')
        $cert = $store.Certificates | Where-Object { $_.HasPrivateKey -and $_.Thumbprint -eq $trustedThumb } | Select-Object -First 1
        if (-not $cert) {
            $cert = $store.Certificates | Where-Object { $_.HasPrivateKey -and $_.Subject -like "*CN=STORM TEAM*" } | Select-Object -First 1
        }
        $store.Close()
    } catch { }
}
if (-not $cert) { throw "CRITICAL: CN=STORM TEAM certificate not found in store!" }
$certThumb = $cert.Thumbprint

function Invoke-StormSign([string]$FilePath) {
    $tsUrls = @("http://timestamp.digicert.com", "http://timestamp.sectigo.com", "http://tsa.starfieldtech.com")
    $signed = $false
    foreach ($ts in $tsUrls) {
        if (Test-Path $signtool) {
            & $signtool sign /fd SHA256 /tr $ts /td SHA256 /d "STORM DS" /du "https://github.com/ReiKatari/STORM_DS" /sha1 $certThumb $FilePath | Out-Null
            if ($LASTEXITCODE -eq 0) { $signed = $true; break }
        }
    }
    if (-not $signed -and (Test-Path $signtool)) {
        & $signtool sign /fd SHA256 /d "STORM DS" /du "https://github.com/ReiKatari/STORM_DS" /sha1 $certThumb $FilePath | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "signtool failed for $FilePath" }
    }
}

Write-Host "=== STORM DS $appVersion - Rust + STORM INSTALLER ===" -ForegroundColor Cyan

# 1. Build Rust release binary (Low-CPU, offline)
if (-not $SkipCargoBuild) {
    Push-Location $scriptDir
    try {
        cargo build --release --offline -j 4
        if ($LASTEXITCODE -ne 0) { throw "cargo build failed ($LASTEXITCODE)" }
    } finally {
        Pop-Location
    }
}

$builtExe = Join-Path $env:CARGO_TARGET_DIR "release\storm_ds.exe"
if (-not (Test-Path $builtExe)) { throw "Missing built exe: $builtExe" }

# 2. Prepare staging directory
if (Test-Path $stageDir) { Remove-Item $stageDir -Recurse -Force }
New-Item -ItemType Directory -Path $stageDir | Out-Null

$cleanExe = Join-Path $stageDir "STORM DS.exe"
Copy-Item $builtExe $cleanExe -Force

# Copy native core DLLs from canonical staged dir
$dllDir = "F:\STORM ALL PROJECTS\WORK\RUST_MIGRATION_2026_12\win_dlls\DS"
if (Test-Path $dllDir) {
    Copy-Item (Join-Path $dllDir "*.dll") $stageDir -Force
} else {
    throw "Missing staged native DLL dir: $dllDir"
}

# Copy assets (bezels, skins3d, tv_card, guide, icon)
$winAssets = Join-Path $scriptDir "assets"
if (Test-Path $winAssets) {
    Copy-Item $winAssets (Join-Path $stageDir "assets") -Recurse -Force
}
$rootIco = Join-Path $repoRoot "assets\AppIcon.ico"
if (Test-Path $rootIco) {
    Copy-Item $rootIco (Join-Path $stageDir "AppIcon.ico") -Force
}

# 3. Sign main exe & native core DLLs (strictly clean display name without underscores or version)
Invoke-StormSign $cleanExe
Get-ChildItem $stageDir -Filter "*.dll" | ForEach-Object {
    $s = Get-AuthenticodeSignature $_.FullName
    if ($s.Status -ne [System.Management.Automation.SignatureStatus]::Valid) {
        Invoke-StormSign $_.FullName
    }
}

# 4. Pack Portable ZIP (with .portable marker for Law 32)
if (Test-Path $portableStage) { Remove-Item $portableStage -Recurse -Force }
Copy-Item $stageDir $portableStage -Recurse -Force
New-Item -ItemType File -Path (Join-Path $portableStage ".portable") -Force | Out-Null
if (Test-Path $portableZipFiles) { Remove-Item $portableZipFiles -Force }
$sevenZip = @("F:\STORM SWITCH BOX\tools\7z.exe", "C:\Program Files\7-Zip\7z.exe") | Where-Object { Test-Path $_ } | Select-Object -First 1
if ($sevenZip) {
    & $sevenZip a -tzip -mx=7 -mmt=2 "$portableZipFiles" "$portableStage\*" | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "7z portable zip failed ($LASTEXITCODE)" }
} else {
    Compress-Archive -Path (Join-Path $portableStage "*") -DestinationPath $portableZipFiles -CompressionLevel Optimal
}
Copy-Item $portableZipFiles (Join-Path $releasesDir $portableZipName) -Force

# 5. Pack Payload.zip and build signed single-file Setup.exe
$payloadZip = Join-Path $installerDir "Payload.zip"
if (Test-Path $payloadZip) { Remove-Item $payloadZip -Force }
if ($sevenZip) {
    & $sevenZip a -tzip -mx=5 -mmt=2 "$payloadZip" "$stageDir\*" | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "7z payload zip failed ($LASTEXITCODE)" }
} else {
    Compress-Archive -Path (Join-Path $stageDir "*") -DestinationPath $payloadZip -CompressionLevel Optimal
}

$instOut = Join-Path $env:CARGO_TARGET_DIR "installer_ds"
New-Item -ItemType Directory -Path $instOut -Force | Out-Null
Get-ChildItem $instOut -Filter "*_Setup.exe" -ErrorAction SilentlyContinue | Remove-Item -Force -ErrorAction SilentlyContinue
$instAssets = Join-Path $installerDir "obj\project.assets.json"
$needRestore = (-not (Test-Path $instAssets)) -or ((Get-Item $installerProj).LastWriteTimeUtc -gt (Get-Item $instAssets).LastWriteTimeUtc)
if ($needRestore) {
    dotnet restore $installerProj -r win-x64 -m:2 /nr:false
    if ($LASTEXITCODE -ne 0) { throw "dotnet restore installer failed ($LASTEXITCODE)" }
}
dotnet publish $installerProj -c Release -r win-x64 --self-contained true --no-restore -p:PublishSingleFile=true -p:IncludeNativeLibrariesForSelfExtract=true -p:EnableCompressionInSingleFile=false -o $instOut -m:2 /nr:false
if ($LASTEXITCODE -ne 0) { throw "dotnet publish installer failed ($LASTEXITCODE)" }

$builtSetup = Join-Path $instOut $setupExeName
if (-not (Test-Path $builtSetup)) {
    $builtSetup = (Get-ChildItem $instOut -Filter "*_Setup.exe" | Select-Object -First 1).FullName
}
Copy-Item $builtSetup $setupExeFiles -Force
Remove-Item $payloadZip -Force -ErrorAction SilentlyContinue

# 6. Sign Setup.exe and verify Authenticode signature
Invoke-StormSign $setupExeFiles
Unblock-File $setupExeFiles -ErrorAction SilentlyContinue
$sig = Get-AuthenticodeSignature $setupExeFiles
if ($sig.Status -ne [System.Management.Automation.SignatureStatus]::Valid) {
    throw "Signature verification failed: $($sig.Status)"
}
Copy-Item $setupExeFiles (Join-Path $releasesDir $setupExeName) -Force

Write-Host "OK: $setupExeFiles ($((Get-Item $setupExeFiles).Length) bytes, Signed=$($sig.Status))" -ForegroundColor Green
Write-Host "OK: $portableZipFiles ($((Get-Item $portableZipFiles).Length) bytes)" -ForegroundColor Green
