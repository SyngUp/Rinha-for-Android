# Rinha for Android

[![CI & Release](https://github.com/SyngUp/Rinha-for-Android/actions/workflows/ci.yml/badge.svg)](https://github.com/SyngUp/Rinha-for-Android/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

[简体中文](README.zh-CN.md) | English

A standalone Android Xposed enhancement module for Apple Music, powered by a pure-Rust port of [SyngUp/Rinha](https://github.com/SyngUp/Rinha).

Part of the [SyngUp!](https://github.com/SyngUp) family — named after [Kaya Rinha (賀陽燐羽)](https://bangumi.tv/character/168342).

## Highlights

- **Dual-Mode Xposed Compatibility**:
  - Works out of the box on both modern **libxposed API 102** (Vector / modern LSPosed) and **legacy Xposed API 82** (LSPosed / LSPatch) behind a unified `HookBridge` abstraction.
  - Built on a fail-open, pluggable `ModuleFeature` architecture for clean extensibility (including future native audio features).
- **Native In-App Integration (Conflict-Free with AM++, Bilingual EN / 简体中文)**:
  - **Settings → Rinha Enhancement (`Rinha 增强`)**: Dedicated module hub showing Xposed framework status, native core status, feature health, visual quality breakdown, batch export, live interface language switching (`Auto / English / 简体中文`), and unified settings.
  - **Download Quality Picker & Settings → Audio Quality**: Choose download quality per download without toggling Apple Music's global Lossless switch — supports **Dolby Atmos** (automatically unlocked for downloading even on non-Atmos devices, with smart fallback when Atmos is unavailable), **Hi-Res Lossless ALAC**, **Lossless ALAC**, **High Quality AAC 256k**, and **High Efficiency HE-AAC 64k**.
  - **Settings → Downloaded Music**: Export downloaded tracks to standard progressive `.m4a` files by single track, artist, album, playlist, edit-mode multi-select, or entire library, published via zero-permission Android MediaStore (`/sdcard/Music/Rinha`).
- **Complete Metadata, Artwork & Offline Lyrics**:
  - Writes standard iTunes MP4 atoms (`©nam`, `©ART`, `©alb`, `aART`, `©day`, `©gen`, `trkn`, `disk`, `covr`, `©lyr`).
  - Decrypts Apple Music's offline lyrics locally and embeds them as line-by-line or word-by-word enhanced LRC (with translations, transliterations, and spatial audio `lyricOffset`), or raw TTML.
- **High-Performance Rust Native Core (`native/rinha`)**:
  - Zero external binary dependencies, zero network access, streaming in-memory SAMPLE-AES/cbcs decryption directly to Android MediaStore file descriptors, progressive MP4 defragmentation, length-preserving ALAC end-tag repair, and runtime-autodetected ARMv8 AES hardware acceleration.

## Installation

1. Download the latest `rinha-for-android-v*.apk` from [Releases](https://github.com/SyngUp/Rinha-for-Android/releases) (see [CHANGELOG.md](CHANGELOG.md) for detailed release history).
2. Install the APK on your Android device (Android 8.0+ / `arm64-v8a`).
3. Open **Vector** or **LSPosed**, enable **Rinha for Android** (`dev.rinha.android`), and ensure **Apple Music** (`com.apple.android.music`) is checked in its scope.
4. Force-stop and relaunch Apple Music. Open **Settings → Rinha Enhancement** to verify status and configure preferences.

> **Upgrading from legacy AM++ plugin?** Preferences are migrated automatically on first launch. Remove the legacy plugin binary so hooks do not run twice.

## Project Structure

```text
.
├── module/               # Android Xposed module (Java + Android resources, Gradle :module)
├── native/               # Rust Cargo workspace subproject
│   ├── rinha/            # Pure-Rust core library & CLI (ported from SyngUp/Rinha)
│   └── rinha-jni/        # Android JNI cdylib bridge (builds librinha.so)
├── docs/                 # Module architecture & development guide
├── tools/                # Build and emulator/device dev helpers
└── .github/workflows/    # GitHub Actions CI & automated Release workflow
```

- **Module Architecture & Developer Guide**: [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md)
- **Rust Core Subproject (Library & CLI)**: [native/rinha/README.md](native/rinha/README.md) ([中文](native/rinha/README.zh-CN.md))

## Building from Source

### Prerequisites

- **JDK 17+**
- **Rust 1.75+** with target `aarch64-linux-android` (`rustup target add aarch64-linux-android`)
- **Android SDK** (`platforms;android-35+`, `build-tools;35.0.0+`) and **Android NDK** (r27 recommended)

### Linux / macOS

```bash
# 1. Run Rust workspace unit tests
cargo test --manifest-path native/Cargo.toml --workspace

# 2. Cross-compile native JNI library (module/jniLibs/arm64-v8a/librinha.so)
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/27.2.12479018
bash tools/build-native.sh

# 3. Build, test, and verify the 16KB-aligned signed Xposed APK
./gradlew verifyModuleApk
```

### Windows (PowerShell)

```powershell
# Environment check
.\tools\module-dev.ps1 doctor

# Run all Rust tests + Java logic tests + build & verify APK
.\tools\module-dev.ps1 test

# Build native librinha.so + APK + install & enable on connected device/emulator
.\tools\module-dev.ps1 dev -Native
```

The signed, 16KB-aligned APK is generated at `module/build/dist/rinha-for-android.apk`.

## Upstream & Credits

- Core FairPlay Streaming key derivation algorithms are ported from the upstream Python implementation **[SyngUp/Rinha](https://github.com/SyngUp/Rinha)** (MIT Licensed, by [WorldObservationLog](https://github.com/WorldObservationLog)).
- Extensions introduced in this repository include the pure-Rust native port (`native/rinha`), in-memory streaming fMP4 decryption & progressive MP4 defragmentation, ALAC end-tag repair, Android JNI integration (`native/rinha-jni`), offline lyrics decryption/conversion, and the standalone dual-API Android Xposed module (`module/`).

## Privacy & Disclaimer

- This project performs all operations **100% locally on-device**. It collects no telemetry, opens no network sockets, and ships no device identifiers, account credentials, or copyrighted media.
- This software is provided solely for educational, interoperability, and personal offline archival purposes with content you are lawfully authorized to access. Users are solely responsible for complying with applicable laws and terms of service.

## License

[MIT License](LICENSE)
