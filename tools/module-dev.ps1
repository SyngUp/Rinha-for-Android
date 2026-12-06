<#
.SYNOPSIS
Unified build, install, Xposed activation, environment check, and log workflow
for Rinha for Android (Vector / LSPosed / rooted device or emulator).

.EXAMPLE
.\tools\module-dev.ps1 doctor
.\tools\module-dev.ps1 dev -Native
.\tools\module-dev.ps1 dev
.\tools\module-dev.ps1 logs -Follow
.\tools\module-dev.ps1 export-check
.\tools\module-dev.ps1 test
.\tools\module-dev.ps1 release 2.2.0
#>
[CmdletBinding()]
param(
    [Parameter(Position = 0)]
    [ValidateSet(
        "dev",
        "doctor",
        "setup-mumu",
        "build-native",
        "build",
        "deploy",
        "push-apk",
        "logs",
        "restart-am",
        "export-check",
        "cleanup-legacy-ampp",
        "test",
        "release"
    )]
    [string]$Action = "dev",

    [Parameter(Position = 1)]
    [string]$Version = "",
    [int]$VersionCode = 0,

    [string]$Serial = $env:RINHA_ADB_SERIAL,
    [switch]$Native,
    [switch]$DebugNative,
    [switch]$Follow,
    [switch]$ClearLogs,
    [string]$MuMuManager = $env:MUMU_MANAGER
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Continue"

$RepoRoot = (Resolve-Path "$PSScriptRoot\..").Path
$NativeDir = Join-Path $RepoRoot "native"
$NativeManifest = Join-Path $NativeDir "Cargo.toml"
$ModuleDir = Join-Path $RepoRoot "module"

$AndroidSdk = @(
    $env:ANDROID_HOME,
    $env:ANDROID_SDK_ROOT,
    (Join-Path $RepoRoot ".android-sdk")
) | Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1
if (-not $AndroidSdk) {
    $AndroidSdk = Join-Path $RepoRoot ".android-sdk"
}

$NdkDir = @(
    $env:ANDROID_NDK_HOME,
    $env:ANDROID_NDK_ROOT
) | Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1
if (-not $NdkDir) {
    $ndkRoot = Join-Path $AndroidSdk "ndk"
    if (Test-Path $ndkRoot) {
        $latestNdk = Get-ChildItem $ndkRoot -Directory -ErrorAction SilentlyContinue |
            Sort-Object Name -Descending |
            Select-Object -First 1
        if ($latestNdk) { $NdkDir = $latestNdk.FullName }
    }
}

$AdbExe = @(
    (Join-Path $AndroidSdk "platform-tools\adb.exe"),
    $(if ($MuMuManager) { Join-Path (Split-Path $MuMuManager) "adb.exe" })
) | Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1
if (-not $AdbExe) {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { $AdbExe = $cmd.Source }
}

# Ensure local JDK 17 and Cargo are on PATH when present
$LocalJdk = Get-ChildItem (Join-Path $RepoRoot ".tools") -Directory -Filter "jdk-17*" -ErrorAction SilentlyContinue |
    Select-Object -First 1
if ($LocalJdk -and -not $env:JAVA_HOME) {
    $env:JAVA_HOME = $LocalJdk.FullName
    $env:Path = "$($LocalJdk.FullName)\bin;$env:Path"
} elseif ($LocalJdk) {
    $env:JAVA_HOME = $LocalJdk.FullName
    $env:Path = "$($LocalJdk.FullName)\bin;$env:Path"
}

$UserCargoHome = [Environment]::GetEnvironmentVariable("CARGO_HOME", "User")
$UserRustupHome = [Environment]::GetEnvironmentVariable("RUSTUP_HOME", "User")
if ($UserCargoHome -and -not $env:CARGO_HOME) { $env:CARGO_HOME = $UserCargoHome }
if ($UserRustupHome -and -not $env:RUSTUP_HOME) { $env:RUSTUP_HOME = $UserRustupHome }
$cargoCandidates = @()
if ($env:CARGO_HOME) { $cargoCandidates += (Join-Path $env:CARGO_HOME "bin") }
$cargoCandidates += (Join-Path $env:USERPROFILE ".cargo\bin")
foreach ($cargoCandidate in $cargoCandidates) {
    if ($cargoCandidate -and (Test-Path $cargoCandidate) -and ($env:Path -notlike "*$cargoCandidate*")) {
        $env:Path = "$cargoCandidate;$env:Path"
    }
}
$env:ANDROID_HOME = $AndroidSdk
$env:ANDROID_SDK_ROOT = $AndroidSdk

$ModulePropsPath = Join-Path $ModuleDir "module.properties"
$ModuleApkPath = Join-Path $ModuleDir "build\dist\rinha-for-android.apk"
$NativeSoPath = Join-Path $ModuleDir "jniLibs\arm64-v8a\librinha.so"
$ModulePackage = "dev.rinha.android"
$AmPackage = "com.apple.android.music"
$VectorCli = "/data/adb/modules/zygisk_vector/cli"

function Write-Step([string]$Message) {
    Write-Host "`n==> $Message" -ForegroundColor Cyan
}

function Write-Ok([string]$Message) {
    Write-Host "  [OK] $Message" -ForegroundColor Green
}

function Write-Warn([string]$Message) {
    Write-Host "  [WARN] $Message" -ForegroundColor Yellow
}

function Resolve-AdbSerial {
    if (-not [string]::IsNullOrWhiteSpace($script:Serial)) {
        return $script:Serial
    }
    if (-not $AdbExe) { return "" }
    $lines = & $AdbExe devices 2>$null
    foreach ($line in $lines) {
        if ($line -match "^(\S+)\s+device$") {
            $script:Serial = $Matches[1]
            return $script:Serial
        }
    }
    # Fast probe for common local emulator ADB loopback ports (e.g. MuMu default 16384)
    foreach ($port in @(16384, 5555)) {
        $client = New-Object System.Net.Sockets.TcpClient
        try {
            $ar = $client.BeginConnect("127.0.0.1", $port, $null, $null)
            if ($ar.AsyncWaitHandle.WaitOne(150, $false) -and $client.Connected) {
                $client.EndConnect($ar)
                $script:Serial = "127.0.0.1:$port"
                return $script:Serial
            }
        } catch {
        } finally {
            $client.Close()
        }
    }
    return ""
}

function Ensure-AdbConnected {
    if (-not $AdbExe) {
        throw "adb not found. Set ANDROID_HOME or add platform-tools to PATH."
    }
    $target = Resolve-AdbSerial
    if ([string]::IsNullOrWhiteSpace($target)) {
        throw "No ADB device detected. Connect a device or set -Serial / RINHA_ADB_SERIAL (e.g. 127.0.0.1:16384)."
    }
    if ($target -match "^\d+\.\d+\.\d+\.\d+:\d+$") {
        & $AdbExe connect $target 2>&1 | Out-Null
    }
    $state = (& $AdbExe -s $target get-state 2>$null)
    if (-not $state -or $state.Trim() -ne "device") {
        throw "ADB device '$target' is not ready (state='$state')."
    }
}

function Invoke-RootShell([string]$Script) {
    Ensure-AdbConnected
    $normalized = $Script.Replace("`r`n", "`n")
    $normalized | & $AdbExe -s $Serial shell su
    if ($LASTEXITCODE -ne 0) {
        throw "Root shell command exited with code $LASTEXITCODE"
    }
}

function Get-ModuleProps {
    $map = @{}
    foreach ($line in (Get-Content $ModulePropsPath -Encoding UTF8)) {
        $trimmed = $line.Trim()
        if (-not $trimmed -or $trimmed.StartsWith("#")) { continue }
        $idx = $trimmed.IndexOf('=')
        if ($idx -gt 0) {
            $map[$trimmed.Substring(0, $idx).Trim()] = $trimmed.Substring($idx + 1).Trim()
        }
    }
    return $map
}

function Invoke-Doctor {
    Write-Step "Local Toolchain"
    $javaVer = (& java -version 2>&1 | Select-Object -First 1) -as [string]
    Write-Ok "JAVA_HOME: $env:JAVA_HOME ($javaVer)"
    Write-Ok "ANDROID_HOME: $AndroidSdk"
    if ($NdkDir -and (Test-Path $NdkDir)) { Write-Ok "NDK: $NdkDir" } else { Write-Warn "Android NDK not found (set ANDROID_NDK_HOME or install under $AndroidSdk\ndk)" }
    $resolvedSerial = Resolve-AdbSerial
    Write-Ok "ADB: $AdbExe (target=$(if ($resolvedSerial) { $resolvedSerial } else { '<auto>' }))"
    $targets = & rustup target list --installed
    if ($targets -contains "aarch64-linux-android") {
        Write-Ok "Rust target: aarch64-linux-android installed"
    } else {
        Write-Warn "Rust target aarch64-linux-android missing (run: rustup target add aarch64-linux-android)"
    }
    if (Test-Path $NativeSoPath) {
        $soSize = (Get-Item $NativeSoPath).Length
        Write-Ok "Native JNI library: $NativeSoPath ($soSize bytes)"
    } else {
        Write-Warn "Native library missing: $NativeSoPath (run: .\tools\module-dev.ps1 build-native)"
    }

    if ($MuMuManager -and (Test-Path $MuMuManager)) {
        Write-Step "MuMu Emulator"
        $info = (& $MuMuManager info -v 0) | ConvertFrom-Json
        Write-Ok "MuMu #0: $($info.name) | Android $($info.android_version) | state=$($info.player_state) | port=$($info.adb_port)"
    }

    Write-Step "Device / Root / Vector / Module Status"
    $doctorSh = @'
echo "Android SDK: $(getprop ro.build.version.sdk) ($(getprop ro.build.version.release)) | ABI: $(getprop ro.product.cpu.abilist)"
echo "Root: $(id)"
echo "ksud: $(/data/adb/ksud --version 2>&1 || echo unavailable)"
echo "--- Vector ---"
__VECTOR_CLI__ status 2>&1 || echo "Vector CLI unavailable"
__VECTOR_CLI__ modules ls 2>&1 || true
__VECTOR_CLI__ scope ls __MOD_PKG__ 2>&1 || true
echo "--- Packages ---"
dumpsys package __MOD_PKG__ | grep -E "primaryCpuAbi|versionName|versionCode" | head -n 4
dumpsys package __AM_PKG__ | grep -E "primaryCpuAbi|versionName|versionCode" | head -n 4
echo "--- Module Data ---"
ls -la /data/data/__AM_PKG__/files/rinha-module/data 2>/dev/null || echo "(rinha-module data not initialized yet)"
'@
    $doctorSh = $doctorSh.Replace("__VECTOR_CLI__", $VectorCli).Replace("__MOD_PKG__", $ModulePackage).Replace("__AM_PKG__", $AmPackage)
    Invoke-RootShell $doctorSh
}

function Invoke-SetupMuMu {
    Write-Step "Bootstrapping Emulator Environment (NeoZygisk + Vector API 102)"
    $envDir = Join-Path $RepoRoot ".tools\mumu-env"
    New-Item -ItemType Directory -Force $envDir | Out-Null

    $neoZip = Join-Path $envDir "NeoZygisk-v2.4-289-release.zip"
    $vecZip = Join-Path $envDir "Vector-v2.2-3119-Release.zip"

    $files = @(
        @{ path = $neoZip; url = "https://github.com/JingMatrix/NeoZygisk/releases/download/v2.4/NeoZygisk-v2.4-289-release.zip" },
        @{ path = $vecZip; url = "https://github.com/JingMatrix/Vector/releases/download/canary-3119/Vector-v2.2-3119-Release.zip" }
    )
    foreach ($f in $files) {
        if (-not (Test-Path $f.path)) {
            Write-Host "  Downloading $($f.url)..."
            & curl.exe -sSL --ssl-no-revoke -o $f.path $f.url
        }
        Write-Ok "Ready: $($f.path)"
    }

    Ensure-AdbConnected
    $modulesJson = (& $AdbExe -s $Serial shell "su -c '/data/adb/ksud module list'") -join "`n"
    $needReboot = $false

    if ($modulesJson -notmatch '"zygisksu"') {
        & $AdbExe -s $Serial push $neoZip /data/local/tmp/NeoZygisk.zip | Out-Null
        Invoke-RootShell "/data/adb/ksud module install /data/local/tmp/NeoZygisk.zip && rm -f /data/local/tmp/NeoZygisk.zip"
        $needReboot = $true
    } else {
        Write-Ok "NeoZygisk already installed"
    }

    if ($modulesJson -notmatch '"zygisk_vector"') {
        & $AdbExe -s $Serial push $vecZip /data/local/tmp/Vector.zip | Out-Null
        Invoke-RootShell "/data/adb/ksud module install /data/local/tmp/Vector.zip && rm -f /data/local/tmp/Vector.zip"
        $needReboot = $true
    } else {
        Write-Ok "Vector already installed"
    }

    if ($needReboot) {
        Write-Step "Restarting emulator to activate KernelSU modules"
        if (-not $MuMuManager -or -not (Test-Path $MuMuManager)) {
            throw "MUMU_MANAGER not configured. Please restart the emulator manually and re-run setup-mumu."
        }
        & $MuMuManager control -v 0 restart | Out-Null
        for ($i = 0; $i -lt 45; $i++) {
            Start-Sleep -Seconds 2
            $info = (& $MuMuManager info -v 0) | ConvertFrom-Json
            if ($info.player_state -eq "start_finished") {
                & $AdbExe connect $Serial 2>&1 | Out-Null
                $boot = (& $AdbExe -s $Serial shell "getprop sys.boot_completed" 2>$null)
                if ($boot -and $boot.Trim() -eq "1") {
                    Write-Ok "Emulator restarted cleanly"
                    break
                }
            }
        }
    }
}

function Invoke-BuildNative {
    $profile = if ($DebugNative) { "debug" } else { "release" }
    Write-Step "Building Rust JNI library librinha.so (aarch64-linux-android, $profile)"
    if (-not $NdkDir -or -not (Test-Path $NdkDir)) {
        throw "Android NDK not found. Set ANDROID_NDK_HOME or install NDK under $AndroidSdk\ndk."
    }
    $clang = Join-Path $NdkDir "toolchains\llvm\prebuilt\windows-x86_64\bin\aarch64-linux-android26-clang.cmd"
    if (-not (Test-Path $clang)) {
        throw "NDK clang not found: $clang"
    }
    $env:CC_aarch64_linux_android = $clang
    $env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = $clang

    Push-Location $RepoRoot
    try {
        $args = @("build", "--manifest-path", $NativeManifest, "-p", "rinha-jni", "--target", "aarch64-linux-android", "--lib")
        if (-not $DebugNative) { $args += "--release" }
        & cargo @args
        if ($LASTEXITCODE -ne 0) { throw "cargo build failed" }

        $builtSo = Join-Path $NativeDir "target\aarch64-linux-android\$profile\librinha.so"
        if (-not (Test-Path $builtSo)) { throw "Built library not found: $builtSo" }

        $llvmStrip = Join-Path $NdkDir "toolchains\llvm\prebuilt\windows-x86_64\bin\llvm-strip.exe"
        New-Item -ItemType Directory -Force (Split-Path $NativeSoPath) | Out-Null
        Copy-Item $builtSo $NativeSoPath -Force
        if (-not $DebugNative -and (Test-Path $llvmStrip)) {
            & $llvmStrip --strip-unneeded $NativeSoPath
        }
        $sizeMb = [Math]::Round((Get-Item $NativeSoPath).Length / 1MB, 2)
        Write-Ok "Updated $NativeSoPath ($sizeMb MB)"
    } finally {
        Pop-Location
    }
}

function Invoke-BuildModule {
    if (-not (Test-Path $NativeSoPath)) {
        Write-Warn "module/jniLibs/arm64-v8a/librinha.so missing; building native library first..."
        Invoke-BuildNative
    }

    Write-Step "Building & verifying Rinha for Android Xposed APK"
    Push-Location $RepoRoot
    try {
        & .\gradlew.bat clean verifyModuleApk "-PandroidSdk=$AndroidSdk"
        if ($LASTEXITCODE -ne 0) { throw "Gradle build failed" }
    } finally {
        Pop-Location
    }
    Write-Ok "Built $ModuleApkPath"
}

function Invoke-CleanupLegacyAmppPlugin {
    Write-Step "Cleaning up legacy AM++ plugin entry (dev.amenhancer.rinha.applemusic_exporter) to prevent double-hooking"
    $cleanupSh = @'
STORE="/data/data/__AM_PKG__/files/ampp-plugins-v1"
LEGACY_ID="dev.amenhancer.rinha.applemusic_exporter"
if [ -d "$STORE/versions/$LEGACY_ID" ]; then
    rm -rf "$STORE/versions/$LEGACY_ID"
    echo "Removed legacy plugin binaries: $STORE/versions/$LEGACY_ID"
fi
if [ -f "$STORE/installed.json" ]; then
    python3 -c '
import json, sys
p = sys.argv[1]
lid = sys.argv[2]
try:
    with open(p, "r", encoding="utf-8") as f:
        data = json.load(f)
    if lid in data:
        del data[lid]
        with open(p, "w", encoding="utf-8") as f:
            json.dump(data, f, separators=(",", ":"))
        print("Removed legacy entry from installed.json")
except Exception as e:
    print("Note:", e)
' "$STORE/installed.json" "$LEGACY_ID" 2>/dev/null || \
    sed -i 's/"dev\.amenhancer\.rinha\.applemusic_exporter":{[^}]*},\?//g; s/,}/}/g' "$STORE/installed.json"
fi
'@
    $cleanupSh = $cleanupSh.Replace("__AM_PKG__", $AmPackage)
    Invoke-RootShell $cleanupSh
    Write-Ok "Legacy AM++ plugin cleanup complete (user settings preserved for automatic migration)"
}

function Invoke-DeployModule {
    if (-not (Test-Path $ModuleApkPath)) {
        throw "Module APK not found at $ModuleApkPath. Run build first."
    }

    $props = Get-ModuleProps
    Ensure-AdbConnected
    Write-Step "Installing $($props.moduleId) v$($props.versionName) (code $($props.versionCode)) -> $Serial"

    # Install explicitly with --abi arm64-v8a so x86_64+Houdini emulators install arm64 native libs cleanly
    & $AdbExe -s $Serial install -r --abi arm64-v8a $ModuleApkPath
    if ($LASTEXITCODE -ne 0) {
        Write-Warn "install --abi arm64-v8a failed; retrying standard adb install -r"
        & $AdbExe -s $Serial install -r $ModuleApkPath
        if ($LASTEXITCODE -ne 0) { throw "adb install failed" }
    }
    Write-Ok "Installed $ModulePackage"

    Write-Step "Enabling $ModulePackage and Apple Music scope in Vector"
    $activateSh = @'
if [ -x "__VECTOR_CLI__" ]; then
    __VECTOR_CLI__ modules enable __MOD_PKG__ || true
    __VECTOR_CLI__ scope set __MOD_PKG__ __AM_PKG__/0 || true
    __VECTOR_CLI__ modules ls
    __VECTOR_CLI__ scope ls __MOD_PKG__ || true
else
    echo "Vector CLI not present; enable __MOD_PKG__ manually in your Xposed manager (LSPosed/Vector)."
fi
'@
    $activateSh = $activateSh.Replace("__VECTOR_CLI__", $VectorCli).Replace("__MOD_PKG__", $ModulePackage).Replace("__AM_PKG__", $AmPackage)
    Invoke-RootShell $activateSh

    Invoke-RestartAppleMusic -ShowLogs
}

function Invoke-RestartAppleMusic([switch]$ShowLogs) {
    Write-Step "Restarting Apple Music"
    Invoke-RootShell @"
logcat -c
am force-stop $AmPackage
monkey -p $AmPackage -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
"@
    if ($ShowLogs) {
        Start-Sleep -Seconds 5
        Write-Step "Startup Logs (RinhaAM)"
        Ensure-AdbConnected
        & $AdbExe -s $Serial logcat -d -v threadtime -s RinhaAM:V
    }
}

function Invoke-PushApk {
    if (-not (Test-Path $ModuleApkPath)) {
        Invoke-BuildModule
    }
    Write-Step "Pushing standalone APK to /sdcard/Download/"
    Ensure-AdbConnected
    $remotePath = "/sdcard/Download/rinha-for-android.apk"
    & $AdbExe -s $Serial push $ModuleApkPath $remotePath
    Write-Ok "Pushed to $remotePath"
}

function Invoke-Logs {
    Ensure-AdbConnected
    if ($ClearLogs) {
        & $AdbExe -s $Serial logcat -c
        Write-Ok "Cleared logcat buffer"
    }
    if ($Follow) {
        Write-Step "Streaming RinhaAM logs (Ctrl+C to stop)"
        & $AdbExe -s $Serial logcat -v threadtime -s RinhaAM:V
    } else {
        & $AdbExe -s $Serial logcat -d -v threadtime -s RinhaAM:V
    }
}

function Invoke-ExportCheck {
    Write-Step "Inspecting exported M4A files on device"
    Invoke-RootShell @"
echo "--- /sdcard/Music/Rinha ---"
find /sdcard/Music/Rinha -maxdepth 4 -type f 2>/dev/null -exec ls -lh {} + || echo "(Directory /sdcard/Music/Rinha does not exist yet)"
echo "--- /sdcard/Download/Rinha ---"
find /sdcard/Download/Rinha -maxdepth 4 -type f 2>/dev/null -exec ls -lh {} + || echo "(Directory /sdcard/Download/Rinha does not exist yet)"
"@
}

function Invoke-Test {
    Write-Step "Running Rust workspace test suite (cargo test --workspace)"
    Push-Location $RepoRoot
    try {
        & cargo test --manifest-path $NativeManifest --workspace
        if ($LASTEXITCODE -ne 0) { throw "cargo test failed" }
    } finally {
        Pop-Location
    }
    Invoke-BuildModule
    Write-Ok "All Rust workspace tests and Rinha for Android APK verification passed"
}

function Invoke-ReleasePrepare {
    $props = Get-ModuleProps
    $currentVer = $props.versionName
    $currentCode = [int]$props.versionCode

    if ([string]::IsNullOrWhiteSpace($Version)) {
        throw "Usage: .\tools\module-dev.ps1 release <version> [-VersionCode <int>]  (current: $currentVer / code $currentCode)"
    }

    $normalized = $Version.Trim()
    if ($normalized.StartsWith("v")) {
        $normalized = $normalized.Substring(1)
    }
    if ($normalized -notmatch '^(\d+)\.(\d+)\.(\d+)(?:-[0-9A-Za-z.-]+)?$') {
        throw "Invalid SemVer '$Version'. Expected e.g. 2.2.0 or 2.2.0-rc.1"
    }

    $major = [int]$Matches[1]
    $minor = [int]$Matches[2]
    $patch = [int]$Matches[3]
    $targetCode = if ($VersionCode -gt 0) {
        $VersionCode
    } else {
        $computed = ($major * 100) + ($minor * 10) + $patch
        if ($normalized -eq $currentVer) { $currentCode }
        elseif ($computed -le $currentCode) { $currentCode + 1 }
        else { $computed }
    }

    $tag = "v$normalized"
    Write-Step "Preparing release $tag (versionName=$normalized, versionCode=$targetCode)"

    $updatedLines = foreach ($line in (Get-Content $ModulePropsPath -Encoding UTF8)) {
        if ($line -match '^\s*versionName\s*=') {
            "versionName=$normalized"
        } elseif ($line -match '^\s*versionCode\s*=') {
            "versionCode=$targetCode"
        } else {
            $line
        }
    }
    [System.IO.File]::WriteAllText($ModulePropsPath, (($updatedLines -join "`n") + "`n"), (New-Object System.Text.UTF8Encoding($false)))
    Write-Ok "Updated $ModulePropsPath (versionName=$normalized, versionCode=$targetCode)"

    $changelogPath = Join-Path $RepoRoot "CHANGELOG.md"
    $hasEntry = $false
    if (Test-Path $changelogPath) {
        $changelogText = Get-Content $changelogPath -Raw -Encoding UTF8
        $escapedVer = [regex]::Escape($normalized)
        if ($changelogText -match "(?m)^##\s+\[?v?$escapedVer\]?(?:\s*-|\s*$)") {
            $hasEntry = $true
        }
    }
    if ($hasEntry) {
        Write-Ok "Found CHANGELOG.md section for $tag"
    } else {
        $today = Get-Date -Format "yyyy-MM-dd"
        Write-Warn "No section for $tag found in CHANGELOG.md yet."
        Write-Host "  Add '## [$tag] - $today' under CHANGELOG.md before tagging (otherwise CI falls back to git log)." -ForegroundColor Yellow
    }

    $pyCmd = Get-Command python -ErrorAction SilentlyContinue
    if (-not $pyCmd) { $pyCmd = Get-Command py -ErrorAction SilentlyContinue }
    $notesScript = Join-Path $RepoRoot "tools\generate-release-notes.py"
    if ($pyCmd -and (Test-Path $notesScript)) {
        Write-Step "Release Notes Preview ($tag)"
        $pyArgs = @($notesScript, "--tag", $tag, "--strict-version")
        $metaPath = Join-Path $ModuleDir "build\dist\build-metadata.properties"
        if ((Test-Path $metaPath) -and (Test-Path $ModuleApkPath)) {
            $pyArgs += @("--metadata", $metaPath, "--apk", $ModuleApkPath, "--apk-name", "rinha-for-android-$tag.apk")
        }
        & $pyCmd.Source @pyArgs
    }

    Write-Step "Next Steps to Publish $tag"
    Write-Host "  1. Review/update CHANGELOG.md for $tag"
    Write-Host "  2. Run full verification:  .\tools\module-dev.ps1 test"
    Write-Host "  3. Commit and push main:   git add module/module.properties CHANGELOG.md; git commit -m `"chore(release): prepare $tag`"; git push origin main"
    Write-Host "  4. Tag and trigger CI:     git tag -a $tag -m `"Release $tag`"; git push origin $tag"
}

switch ($Action) {
    "doctor"              { Invoke-Doctor }
    "setup-mumu"          { Invoke-SetupMuMu }
    "build-native"        { Invoke-BuildNative }
    "build"               { Invoke-BuildModule }
    "deploy"              { Invoke-DeployModule }
    "push-apk"            { Invoke-PushApk }
    "logs"                { Invoke-Logs }
    "restart-am"          { Invoke-RestartAppleMusic -ShowLogs }
    "export-check"        { Invoke-ExportCheck }
    "cleanup-legacy-ampp" { Invoke-CleanupLegacyAmppPlugin }
    "test"                { Invoke-Test }
    "release"             { Invoke-ReleasePrepare }
    "dev" {
        if ($Native -or -not (Test-Path $NativeSoPath)) {
            Invoke-BuildNative
        }
        Invoke-BuildModule
        Invoke-DeployModule
    }
}
