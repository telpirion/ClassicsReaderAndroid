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

# Win32 helper to clear stale jpackage PE Security Data Directory entries (JDK-8326447)
# and recalculate the PE OptionalHeader CheckSum via imagehlp.dll.
Add-Type -TypeDefinition @"
using System;
using System.IO;
using System.Runtime.InteropServices;

public static class PeRepair {
    [DllImport("imagehlp.dll", SetLastError = true)]
    private static extern IntPtr CheckSumMappedFile(
        IntPtr BaseAddress,
        uint FileLength,
        out uint HeaderSum,
        out uint CheckSum);

    public static bool RepairStaleSignature(string path) {
        byte[] data = File.ReadAllBytes(path);
        if (data.Length < 0x40 || data[0] != 0x4D || data[1] != 0x5A) return false;
        int peOff = BitConverter.ToInt32(data, 0x3C);
        if (peOff <= 0 || peOff + 24 + 160 > data.Length) return false;
        if (data[peOff] != 0x50 || data[peOff + 1] != 0x45 || data[peOff + 2] != 0 || data[peOff + 3] != 0) return false;

        ushort magic = BitConverter.ToUInt16(data, peOff + 24);
        int secDirOff = peOff + 24 + (magic == 0x20B ? 144 : 128);
        uint certAddr = BitConverter.ToUInt32(data, secDirOff);
        uint certSize = BitConverter.ToUInt32(data, secDirOff + 4);
        if (certSize == 0) return false;
        if ((long)certAddr + (long)certSize == (long)data.Length) return false;

        // Zero out stale mid-file IMAGE_DIRECTORY_ENTRY_SECURITY left by jpackage UpdateResourceW.
        Array.Clear(data, secDirOff, 8);
        int checksumOff = peOff + 24 + 64;
        Array.Clear(data, checksumOff, 4);

        GCHandle handle = GCHandle.Alloc(data, GCHandleType.Pinned);
        try {
            uint headerSum, checkSum;
            IntPtr res = CheckSumMappedFile(handle.AddrOfPinnedObject(), (uint)data.Length, out headerSum, out checkSum);
            if (res == IntPtr.Zero) throw new InvalidOperationException("CheckSumMappedFile failed for " + path);
            byte[] csBytes = BitConverter.GetBytes(checkSum);
            Buffer.BlockCopy(csBytes, 0, data, checksumOff, 4);
        } finally {
            handle.Free();
        }
        FileAttributes attrs = File.GetAttributes(path);
        if ((attrs & FileAttributes.ReadOnly) != 0) {
            File.SetAttributes(path, attrs & ~FileAttributes.ReadOnly);
        }
        File.WriteAllBytes(path, data);
        return true;
    }
}
"@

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
Get-ChildItem -Path $StagingDir -File -Recurse | Where-Object { $_.IsReadOnly } | ForEach-Object { $_.IsReadOnly = $false }

Write-Host "2b. Checking & repairing stale jpackage PE Authenticode headers..."
Get-ChildItem -Path (Join-Path $StagingDir "app") -Filter "*.exe" -Recurse | ForEach-Object {
    if ([PeRepair]::RepairStaleSignature($_.FullName)) {
        Write-Host "    Repaired stale PE Security Directory & checksum in $($_.Name)"
    }
}

$ManifestXml = Get-Content -Raw (Join-Path $ScriptDir "AppxManifest.xml")
$ManifestXml = $ManifestXml -creplace '(?s)(<Identity\b[^>]*?\b)Version="[^"]+"', "`$1Version=`"$Version`""
Set-Content -Path (Join-Path $StagingDir "AppxManifest.xml") -Value $ManifestXml -Encoding UTF8NoBOM

Write-Host "3. Locating Windows SDK makeappx.exe and signtool.exe..."
$MakeAppx = Get-ChildItem -Path "${env:ProgramFiles(x86)}\Windows Kits\10\bin" -Filter "makeappx.exe" -Recurse -ErrorAction SilentlyContinue |
    Where-Object { $_.FullName -like "*\x64\*" } |
    Sort-Object FullName -Descending |
    Select-Object -First 1

if (-not $MakeAppx) {
    throw "Could not locate makeappx.exe under Windows Kits\10\bin. Install Windows 10/11 SDK."
}
$SignTool = Join-Path (Split-Path -Parent $MakeAppx.FullName) "signtool.exe"

Write-Host "4. Packing MSIX -> $OutputMsix..."
& $MakeAppx.FullName pack /d $StagingDir /p $OutputMsix /o
if ($LASTEXITCODE -ne 0) { throw "makeappx failed with exit code $LASTEXITCODE" }

Write-Host "4b. Smoke-testing Store-style Authenticode signing on a temporary copy..."
$VerifyDir = Join-Path $MsixRoot "sign-verify"
if (Test-Path $VerifyDir) { Remove-Item -Recurse -Force $VerifyDir }
New-Item -ItemType Directory -Path $VerifyDir | Out-Null
$TempExe = Join-Path $VerifyDir "Latin Reader.exe"
$TempMsix = Join-Path $VerifyDir "verify.msix"
Copy-Item -Force (Join-Path $StagingDir "app\Latin Reader.exe") $TempExe
Copy-Item -Force $OutputMsix $TempMsix

$Cert = New-SelfSignedCertificate -Type Custom -Subject "CN=29C1DBCC-BFDE-4A70-A39C-78B117134E60" -KeyUsage DigitalSignature -FriendlyName "LatinReaderVerifyTemp" -CertStoreLocation "Cert:\CurrentUser\My" -TextExtension @("2.5.29.37={text}1.3.6.1.5.5.7.3.3", "2.5.29.19={text}")
try {
    $PfxPath = Join-Path $VerifyDir "temp.pfx"
    $PfxPass = ConvertTo-SecureString -String "TempVerify123!" -Force -AsPlainText
    Export-PfxCertificate -Cert $Cert -FilePath $PfxPath -Password $PfxPass | Out-Null

    & $SignTool sign /fd SHA256 /f $PfxPath /p "TempVerify123!" $TempExe
    if ($LASTEXITCODE -ne 0) { throw "signtool verification FAILED on Latin Reader.exe (exit $LASTEXITCODE)" }

    & $SignTool sign /fd SHA256 /f $PfxPath /p "TempVerify123!" $TempMsix
    if ($LASTEXITCODE -ne 0) { throw "signtool verification FAILED on MSIX package (exit $LASTEXITCODE)" }
    Write-Host "    Verified: signtool.exe signed both Latin Reader.exe and MSIX cleanly!"
} finally {
    Remove-Item -Path "Cert:\CurrentUser\My\$($Cert.Thumbprint)" -Force -ErrorAction SilentlyContinue
    Remove-Item -Recurse -Force $VerifyDir -ErrorAction SilentlyContinue
}

if ($SignCertPath -ne "") {
    Write-Host "5. Signing MSIX for local sideloading with $SignCertPath..."
    & $SignTool sign /fd SHA256 /a /f $SignCertPath /p $SignCertPassword $OutputMsix
    if ($LASTEXITCODE -ne 0) { throw "signtool failed with exit code $LASTEXITCODE" }
} else {
    Write-Host "5. Leaving final MSIX unsigned (ready for Microsoft Partner Center Store signing)."
}

$SizeMb = [math]::Round((Get-Item $OutputMsix).Length / 1MB, 2)
Write-Host "Done: $OutputMsix ($SizeMb MB)"
