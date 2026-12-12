# Changelog

All notable changes to **Rinha for Android** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/).

## [Unreleased]

### What's New
- _No unreleased changes yet._

### 更新说明（中文）
- _暂无未发布改动。_

## [v2.3.0] - 2026-12-13

### What's New

#### Highlights
- **Hi-Res ALAC Playback Fix**: Streaming playback now forces the subscription lease path (Tier 3), bypassing the fast-playback cache and Media API asset URLs, so Hi-Res Lossless ALAC is no longer downgraded.
- **Standalone Lyrics Files**: Optionally save `.lrc` or `.ttml` lyrics files alongside exported M4A tracks.

#### Added
- `LeasePlaybackHook` with `HlsManifestInspector` to force lease streaming and refresh stale multi-DRM HLS caches; new "force lease playback" toggle (default on) in Apple Music Audio Quality settings, Rinha Settings and Module Hub.
- `LyricsFileMode` (LRC / TTML / Off, default Off) with a selector and live path preview in Settings; sidecar files are written via MediaStore (Android 10+) or atomic direct writes.

#### Improved
- Embedded and sidecar lyrics are resolved in a single pass without re-decrypting or re-parsing TTML.

### 更新说明（中文）

#### 更新亮点
- **修复 Hi-Res ALAC 播放降级**：在线播放强制走订阅租约（Tier 3）通道，绕过快速播放缓存与 Media API 资源地址，不再降级 Hi-Res 无损 ALAC。
- **独立歌词文件**：导出 M4A 时可选择同时保存 `.lrc` 或 `.ttml` 歌词文件。

#### 新增
- 新增 `LeasePlaybackHook` 与 `HlsManifestInspector`，强制租约流式播放并刷新过期的多 DRM HLS 缓存；在「音频质量」设置、Rinha 设置与模块总控中新增「强制租约播放」开关（默认开启）。
- 新增 `LyricsFileMode`（LRC / TTML / 关闭，默认关闭），设置中提供选择器与实时路径预览；通过 MediaStore（Android 10+）或原子直写保存歌词文件。

#### 优化
- 内嵌与独立歌词一次性解析，无需重复解密或解析 TTML。
## [v2.2.0] - 2026-12-07

### What's New

#### Highlights
- **Apple HIG Acoustic Studio UI Redesign**: Rebuilt all in-app sheets and the standalone companion Activity with WCAG 2.1 Level AA verified color tokens (automatic runtime host `key_color` contrast calibration), iOS inset-grouped surfaces, restrained monochrome utility iconography, scroll-edge fades, and adaptive centered layouts for tablets, foldables, and landscape widths (`≥ 600 dp`).
- **New About Screen & In-Sheet MIT License Reader**: Added a dedicated bilingual **About Rinha** screen accessible from both **Settings → Rinha** (in-sheet drill-down) and the standalone companion app, featuring 1-tap diagnostic version copy, direct links to Source Code, Telegram Group, Upstream Core, offline privacy badge, credits, and a built-in MIT License viewer.
- **Zero-Stack In-Sheet Navigation & Comprehensive Accessibility**: Upgraded `SheetNavigationHost` to a multi-level navigation stack so Default Download Quality, Lyrics Preview, About, and MIT License never stack modal dialogs. Added full TalkBack roles/labels, `44×44 dp` touch targets, Dynamic Type (`fontScale ≥ 1.3`) stacking, reduced-motion fallbacks, and high-contrast support.

#### Added
- Dedicated **About Rinha** sheet (`AboutSheet`) with centered Studio Colophon, tappable version/build diagnostic copy pill, Source Code (`github.com/SyngUp/Rinha-for-Android`), Telegram Group (`t.me/apple_music_alac`), Upstream Core (`SyngUp/Rinha`), Local & Offline status badge, Credits, and an in-sheet **MIT License** reader.
- Multi-level `BottomSheetHost.SheetNavigationHost` supporting smooth in-sheet push/pop transitions, system Back interception, and gesture navigation bar inset propagation across all pushed pages.
- Acoustic Library Signal Card in `ModuleHubSheet` featuring a large tabular exported/total ratio, shape-coded status badge, 10 dp segmented codec bar, and wrapping inline codec legend (`Hi-Res`, `Lossless`, `Atmos`, `AAC`).
- Pure-Java WCAG 2.1 contrast calculation & runtime guarantor (`AppleMusicTheme.contrastRatio`, `compositeOver`, `ensureContrast`) covered by automated unit tests (`testUiThemeContrastAa`).
- New geometric vector glyphs (`CHEVRON_LEFT`, `CLEAR`, `INFO`, `CODE`, `SEND`, `DOCUMENT`) and keyboard/path validation UX in Settings.

#### Changed
- Redesigned `DownloadQualitySheets` into one-tap mastering format rows with leading audio-coded glyphs and trailing monospaced codec spec tags (`E-AC-3`, `24/192`, `24/48`, `256k`, `64k`), removing duplicate right-side icon noise.
- Replaced cramped 2×3 default quality pills in `SettingsSheet` with a clean in-sheet Default Download Quality selector, explicit equal-width `Cancel` / `Save Changes` actions, focus-ring directory input, 1-tap reset button, and live path validation.
- Standardized all modal and companion footers to equal-width (`1:1`) buttons distinguished by style rather than size, styled destructive overwrite confirmation in system destructive red with a warning icon, and matched light-mode `windowBackground` (`#F2F2F7`) to eliminate launch flash.
- Consolidated `RinhaModuleActivity` into a unified Hardware & Runtime Spec Card with shape-coded status indicators, clear click affordances, and `560 dp` centered regular-width layout.

### 更新说明（中文）

#### 更新亮点
- **遵循 Apple HIG 的 Acoustic Studio 界面全面重构**：重构 Apple Music 内全部面板与独立伴侣应用，采用全量通过 WCAG 2.1 AA（≥ 4.5:1）校验的浅/深/高对比度语义色板（支持宿主 `key_color` 运行时自动对比度校准）、浅色 Inset Grouped 卡片层级、克制的单色工具图标、滚动边缘渐变，以及平板/折叠屏/横屏（`≥ 600 dp`）居中悬浮适配。
- **全新「关于」界面与内嵌 MIT 开源许可证阅读页**：在 Apple Music「设置 → Rinha 增强」总控面板与独立伴侣应用中均新增「关于 Rinha」入口，提供版本诊断信息一键复制、源代码、Telegram 群组、上游核心项目链接、纯离线声明、致谢及内置可复制的 MIT 许可证全文阅读。
- **单面板多级内推导航与全面无障碍升级**：升级 `SheetNavigationHost` 支持多级栈式推入与系统返回键逐层回退，默认音质选择、歌词预览、关于与 MIT 许可证均在同一面板内流畅切换，彻底消除多层弹窗叠加；补齐 TalkBack 语义角色、`44×44 dp` 触控热区、大字号自动堆叠、减弱动态效果与高对比度适配。

#### 新增
- 全新 `AboutSheet` **「关于 Rinha」** 界面：含居中品牌标识与可点按复制构建信息的版本胶囊、源代码（`github.com/SyngUp/Rinha-for-Android`）、Telegram 群组（`t.me/apple_music_alac`）、上游核心（`SyngUp/Rinha`）、纯离线安全徽章、致谢与内推式 **MIT 开源许可证** 阅读页。
- 多级单面板导航栈 `BottomSheetHost.SheetNavigationHost`，自动处理系统返回键与手势导航栏安全区透传。
- 总控面板全新 **离线曲库声学信号卡**：展示等宽导出比例、图形+文字状态徽章、10dp 分段编码条与自动换行编码图例（`Hi-Res / 无损 / 全景声 / AAC`），导出时平滑切换为带百分比的实时进度条。
- `AppleMusicTheme` 内置 WCAG 2.1 对比度计算与运行时保底校准引擎，并在 `ModuleLogicSelfTest` 中新增 `testUiThemeContrastAa` 自动化对比度校验。
- 新增 `CHEVRON_LEFT`、`CLEAR`、`INFO`、`CODE`、`SEND`、`DOCUMENT` 等自绘矢量图标，设置页目录输入框新增聚焦描边、一键重置与路径格式实时校验。

#### 优化
- 下载音质选择面板重构为一触式母带规格行，移除右侧冗余下载圆圈图标，改为等宽编码规格标签（`E-AC-3`、`24/192`、`24/48`、`256k`、`64k`）。
- 设置页移除拥挤的 2×3 胶囊网格，改为点击内推完整默认音质列表，并将底栏规范为等宽的「取消 / 保存更改」双按钮；曲目详情页复制路径新增行内即时「已复制」状态反馈。
- 全应用底栏双按钮统一采用等宽（`1:1`）布局并以样式区分主次；覆盖确认弹窗采用破坏性红按钮与警示图标；同步浅色模式窗口背景色（`#F2F2F7`）消除冷启动白屏闪烁。
- 独立伴侣应用合并诊断卡片与运行规格表，改用图形+文字状态标识区分健康与异常，并为宽屏设备提供 `560 dp` 居中阅读栏。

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
