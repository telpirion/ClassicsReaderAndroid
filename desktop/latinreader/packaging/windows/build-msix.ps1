<#
.SYNOPSIS
    Builds a self-contained Windows MSIX package for Latin Reader (25342ErSchmid.LatinReader)
    suitable for direct submission to Microsoft Partner Center as an in-place upgrade over
    the legacy Windows 8.1 ClassicsReaderWindows listing (1.4.0.1 -> 3.2.0.0).
#>
param(
    [string]$Version = "3.2.0.0",
    [string]$SignCertPath = "",
    [string]$SignCertPassword = ""
)

$ErrorActionPreference = "Stop"

$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$RepoRoot = (Resolve-Path (Join-Path $ScriptDir "..\..\..\..")).Path
$ModuleDir = Join-Path $RepoRoot "desktop\latinreader"
$DistDir = Join-Path $ModuleDir "build\compose\binaries\main\app\Latin Reader"
$MsixRoot = Join-Path $ModuleDir "build\msix"
$StagingDir = Join-Path $MsixRoot "staging"
$OutputMsix = Join-Path $MsixRoot "LatinReader-$Version-x64.msix"

Write-Host "1. Building self-contained Compose Desktop app image..."
Push-Location $RepoRoot
try {
    & .\gradlew.bat :desktop:latinreader:createDistributable
    if ($LASTEXITCODE -ne 0) { throw "Gradle createDistributable failed with exit code $LASTEXITCODE" }
} finally {
    Pop-Location
}

if (-not (Test-Path $DistDir)) {
    throw "Expected distributable output not found at $DistDir"
}

Write-Host "2. Staging MSIX layout at $StagingDir..."
if (Test-Path $StagingDir) { Remove-Item -Recurse -Force $StagingDir }
New-Item -ItemType Directory -Path (Join-Path $StagingDir "app") | Out-Null
Copy-Item -Recurse -Force (Join-Path $DistDir "*") (Join-Path $StagingDir "app")
Copy-Item -Recurse -Force (Join-Path $ScriptDir "Assets") (Join-Path $StagingDir "Assets")

$ManifestXml = Get-Content -Raw (Join-Path $ScriptDir "AppxManifest.xml")
$ManifestXml = $ManifestXml -creplace '(?s)(<Identity\b[^>]*?\b)Version="[^"]+"', "`$1Version=`"$Version`""
Set-Content -Path (Join-Path $StagingDir "AppxManifest.xml") -Value $ManifestXml -Encoding UTF8NoBOM

Write-Host "3. Locating Windows SDK makeappx.exe..."
$MakeAppx = Get-ChildItem -Path "${env:ProgramFiles(x86)}\Windows Kits\10\bin" -Filter "makeappx.exe" -Recurse -ErrorAction SilentlyContinue |
    Where-Object { $_.FullName -like "*\x64\*" } |
    Sort-Object FullName -Descending |
    Select-Object -First 1

if (-not $MakeAppx) {
    throw "Could not locate makeappx.exe under Windows Kits\10\bin. Install Windows 10/11 SDK."
}

Write-Host "4. Packing MSIX -> $OutputMsix..."
& $MakeAppx.FullName pack /d $StagingDir /p $OutputMsix /o
if ($LASTEXITCODE -ne 0) { throw "makeappx failed with exit code $LASTEXITCODE" }

if ($SignCertPath -ne "") {
    $SignTool = Join-Path (Split-Path -Parent $MakeAppx.FullName) "signtool.exe"
    Write-Host "5. Signing MSIX for local sideloading with $SignCertPath..."
    & $SignTool sign /fd SHA256 /a /f $SignCertPath /p $SignCertPassword $OutputMsix
    if ($LASTEXITCODE -ne 0) { throw "signtool failed with exit code $LASTEXITCODE" }
} else {
    Write-Host "5. Skipping local signing (unsigned MSIX is ready for Microsoft Partner Center upload)."
}

$SizeMb = [math]::Round((Get-Item $OutputMsix).Length / 1MB, 2)
Write-Host "Done: $OutputMsix ($SizeMb MB)"
