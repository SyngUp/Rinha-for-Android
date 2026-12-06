# Changelog

All notable changes to **Rinha for Android** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/).

## [Unreleased]

### What's New
- _No unreleased changes yet._

### 更新说明（中文）
- _暂无未发布改动。_

## [v2.1.0] - 2026-12-06

### What's New

#### Highlights
- **Full Bilingual Localization (English & Simplified Chinese)**: Complete in-app localization across the standalone companion app and all Apple Music injected UI surfaces, with automatic locale detection (including Android 13+ per-app language) and instant live switching (`Auto / English / 简体中文`) without restarting Apple Music.
- **Apple Music UI Overhaul & Modular Architecture**: Redesigned bottom sheets with interactive swipe-down dismissal, a dual-mode audio quality breakdown / live export progress bar, Bento-style health status tiles, and refined OLED dark styling.
- **Upgraded Automated GitHub Releases**: Releases now ship with versioned APK names, bilingual release notes, build/compatibility tables, inline SHA-256 checksums, signing certificate fingerprints, and tag-to-version consistency guards.

#### Added
- Pure-Java localization layer (`dev.rinha.android.i18n`) paired with multi-locale Android resources (English default in `values/` + Simplified Chinese in `values-zh/`).
- Live **Interface Language** selector in **Settings → Rinha Enhancement** (including a 1-tap header cycler in the Module Hub) and in the standalone companion app.
- Interactive swipe-down-to-dismiss gesture on Apple Music bottom sheet grabbers and headers.
- Dual-mode `QualityBreakdownBar` displaying proportional downloaded track quality mix (Dolby Atmos / Hi-Res / Lossless / AAC) when idle and smooth live export progress during batch exports.
- Technical audio spec row and status pills in Track Detail sheets, plus live descriptions beneath Download Quality Preset and Lyrics Embed Mode selectors.
- Automated release notes generator (`tools/generate-release-notes.py`), `CHANGELOG.md`, `.github/release.yml`, and local release preparation helper (`tools/module-dev.ps1 release`).

#### Changed
- Refactored the former monolithic dialog implementation into cohesive UI modules (`BottomSheetHost`, `ModuleHubSheet`, `DownloadQualitySheets`, `SettingsSheet`, `TrackSheets`) with non-flicker in-place refresh on language change.
- Redesigned `RinhaModuleActivity` with 2-column Bento health tiles for Apple Music host and native core status, runtime details, and setup guidance.
- Elevated `AppleMusicTheme` and custom components with OLED card depth strokes, tabular numeric metrics, geometric status pills, and vector glyphs.
- Release APK assets are now version-tagged (`rinha-for-android-vX.Y.Z.apk`) alongside matching `.sha256` checksum files.

### 更新说明（中文）

#### 更新亮点
- **完整中英双语界面（免重启实时切换）**：全面覆盖独立模块主页与 Apple Music 内所有注入面板，自动适配系统语言与 Android 13+ 应用独立语言，并支持 `跟随系统 / English / 简体中文` 一键实时切换。
- **Apple Music 界面重构与交互升级**：重构全部底部面板，新增手势下拉关闭、音质占比与导出进度双模式进度条、Bento 卡片化健康状态与更细腻的 OLED 深色层次。
- **GitHub Release 发布流程升级**：发版自动提取中英双语更新日志，附带版本化 APK 命名、内联 SHA-256 校验和、签名证书指纹、兼容性信息与标签版本号一致性校验。

#### 新增
- 全新 `dev.rinha.android.i18n` 本地化模块与多语言 Android 资源（默认英文 `values/` + 简体中文 `values-zh/`）。
- 在 Apple Music **「设置 → Rinha 增强」**（含总控面板顶栏快捷切换）与独立管理页中新增实时界面语言切换。
- 底部弹窗手柄与标题栏支持交互式下拉手势关闭动画。
- 新增双模式 `QualityBreakdownBar`：空闲时按比例展示杜比全景声 / Hi-Res / 无损 / AAC 曲目分布，导出时平滑切换为实时进度条。
- 曲目详情页新增音频技术规格行与状态胶囊；下载音质预设与歌词嵌入模式下方新增实时说明文案。
- 新增 `CHANGELOG.md`、自动发布说明生成脚本（`tools/generate-release-notes.py`）、`.github/release.yml` 与本地发版辅助命令（`tools/module-dev.ps1 release`）。

#### 优化
- 将原单体弹窗拆分为职责清晰的 UI 子模块（`BottomSheetHost`、`ModuleHubSheet`、`DownloadQualitySheets`、`SettingsSheet`、`TrackSheets`），切换语言时无闪烁原地刷新。
- 重构独立模块管理页 `RinhaModuleActivity`，提供双列 Bento 状态卡片、运行时信息卡与快捷入口引导。
- 升级 `AppleMusicTheme` 与自绘控件库，增强 OLED 卡片描边、等宽数字指标与矢量状态图标。
- GitHub Release 产物升级为带版本号命名（`rinha-for-android-vX.Y.Z.apk`）及对应 `.sha256` 校验文件。

## [v2.0.0] - 2026-12-06

### What's New

#### Highlights
- **Initial Open-Source Release of Rinha for Android**: A standalone Android Xposed enhancement module for Apple Music powered by a pure-Rust native port of [SyngUp/Rinha](https://github.com/SyngUp/Rinha).
- **Dual-API Xposed Support**: Ships a single 16KB-aligned `arm64-v8a` APK supporting both modern **libxposed API 102** (Vector / modern LSPosed) and **legacy Xposed API 82** (LSPosed / LSPatch).
- **100% Local, Zero-Network Processing**: Streaming in-memory SAMPLE-AES/cbcs decryption, progressive MP4 defragmentation, ALAC end-tag repair, complete iTunes metadata + artwork + offline lyrics embedding, and per-download quality selection (including Dolby Atmos unlock on non-Atmos devices).

#### Added
- **Rust Native Core (`native/rinha` & `native/rinha-jni`)**: FairPlay Streaming key derivation, streaming fMP4 decryption directly into Android MediaStore file descriptors, progressive MP4 reconstruction, length-preserving ALAC repair, and runtime-autodetected ARMv8 AES hardware acceleration.
- **Apple Music Native Integration (Conflict-Free with AM++)**:
  - **Settings → Rinha Hub**: Status overview for Xposed runtime, native core, pluggable `ModuleFeature` health, batch export, and unified settings.
  - **Download Quality Picker & Audio Quality Settings**: Per-download quality selection (`Dolby Atmos`, `Hi-Res Lossless`, `Lossless ALAC`, `High Quality AAC 256k`, `High Efficiency HE-AAC 64k`) with automatic Dolby Atmos download unlock on non-Atmos devices and smart fallback.
  - **Downloaded Music Exporter**: Export tracks to standard `.m4a` files under `/sdcard/Music/Rinha` by single track, artist, album, playlist, edit-mode multi-select, or entire library.
- **Metadata, Artwork & Offline Lyrics**: Embeds standard iTunes atoms (`©nam`, `©ART`, `©alb`, `aART`, `©day`, `©gen`, `trkn`, `disk`, `covr`, `©lyr`) and locally decrypted offline lyrics as line/word-synced enhanced LRC (with translations, transliterations, and Atmos `lyricOffset`) or raw TTML.
- **Standalone Companion App & Migration**: Edge-to-edge module companion Activity and automatic settings migration from legacy AM++ plugin installations.

### 更新说明（中文）

#### 更新亮点
- **Rinha for Android 首个开源正式版本**：基于 [SyngUp/Rinha](https://github.com/SyngUp/Rinha) 纯 Rust 原生内核构建的 Apple Music 独立 Android Xposed 增强模块。
- **双模式 Xposed 兼容**：单个 16KB 页对齐 `arm64-v8a` APK 同时支持 **libxposed API 102**（Vector / 现代 LSPosed）与 **传统 Xposed API 82**（LSPosed / LSPatch）。
- **100% 本地离线处理**：零外部二进制依赖、零网络请求，支持流式内存 fMP4 解密、标准 MP4 重建、ALAC 结束标记修补、完整元数据/封面/离线歌词写入与按次下载选音质（含非全景声设备解锁杜比全景声）。

#### 新增
- **纯 Rust 原生内核（`native/rinha` 与 `native/rinha-jni`）**：FairPlay 密钥派生、直写 Android MediaStore 文件描述符的零临时文件流式解密、渐进式 MP4 重建、无损 ALAC 修补与 ARMv8 AES 硬件加速。
- **Apple Music 原生多入口集成（与 AM++ 零冲突共存）**：
  - **「设置 → Rinha 增强」**：模块状态总控面板、可插拔 `ModuleFeature` 健康监测、一键批量导出与统一设置。
  - **下载选音质 & 「设置 → 音频质量」**：无需开启全局无损即可按次选择杜比全景声 / Hi-Res / 无损 / 高质量 AAC 256k / 高效 HE-AAC 64k，支持非全景声设备解锁下载与无源智能回退。
  - **「设置 → 已下载的音乐」**：支持按单曲 / 艺人 / 专辑 / 播放列表 / 编辑模式多选 / 全部曲库导出标准 `.m4a` 至 `/sdcard/Music/Rinha`。
- **完整标签、封面与离线歌词解密**：自动写入标准 iTunes MP4 标签与封面，本地解密离线歌词并支持逐行/逐字增强 LRC（含翻译、音译与杜比全景声 `lyricOffset` 偏移）或原始 TTML。
- **独立模块管理页与无缝迁移**：提供边到边独立模块管理页，首次启动自动迁移旧版 AM++ 插件配置。
