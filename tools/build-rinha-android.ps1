param(
    [ValidateSet("lib", "bin")]
    [string]$Mode = "lib",
    [string]$Ndk = $env:ANDROID_NDK_HOME,
    [string]$Adb = "",
    [switch]$DebugBuild,
    [switch]$Push
)

$ErrorActionPreference = "Stop"

if ($Mode -eq "lib") {
    $args = @{ Action = "build-native" }
    if ($DebugBuild) { $args.DebugNative = $true }
    & "$PSScriptRoot\module-dev.ps1" @args
    return
}

$root = (Resolve-Path "$PSScriptRoot\..").Path
$sdkRoot = @(
    $env:ANDROID_HOME,
    $env:ANDROID_SDK_ROOT,
    (Join-Path $root ".android-sdk")
) | Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1

if (-not $Ndk -and $sdkRoot) {
    $ndkBase = Join-Path $sdkRoot "ndk"
    if (Test-Path $ndkBase) {
        $latest = Get-ChildItem $ndkBase -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending | Select-Object -First 1
        if ($latest) { $Ndk = $latest.FullName }
    }
}

$clang = if ($Ndk) { Join-Path $Ndk "toolchains\llvm\prebuilt\windows-x86_64\bin\aarch64-linux-android26-clang.cmd" } else { "" }
if (-not $clang -or -not (Test-Path $clang)) {
    throw "Android NDK clang not found. Set ANDROID_NDK_HOME or install NDK under ANDROID_HOME\ndk."
}

if (-not $Adb) {
    if ($sdkRoot -and (Test-Path (Join-Path $sdkRoot "platform-tools\adb.exe"))) {
        $Adb = Join-Path $sdkRoot "platform-tools\adb.exe"
    } else {
        $adbCmd = Get-Command adb -ErrorAction SilentlyContinue
        if ($adbCmd) { $Adb = $adbCmd.Source }
    }
}

$env:CC_aarch64_linux_android = $clang
$env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = $clang
Push-Location $root
try {
    $profile = if ($DebugBuild) { "debug" } else { "release" }
    $cargoArgs = @("build", "--manifest-path", "native/Cargo.toml", "-p", "rinha", "--target", "aarch64-linux-android", "--bin", "rinha")
    if (-not $DebugBuild) { $cargoArgs += "--release" }
    & cargo @cargoArgs
    if ($LASTEXITCODE -ne 0) { throw "cargo build failed" }
    $binary = Join-Path $root "native\target\aarch64-linux-android\$profile\rinha"
    if ($Push) {
        if (-not $Adb) { throw "adb not found on PATH or under ANDROID_HOME\platform-tools" }
        & $Adb push $binary /data/local/tmp/rinha
        & $Adb shell chmod 755 /data/local/tmp/rinha
    }
    Write-Host "Android CLI binary: $binary"
} finally {
    Pop-Location
}
