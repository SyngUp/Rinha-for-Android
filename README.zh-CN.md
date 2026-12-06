# Rinha for Android

[![CI & Release](https://github.com/SyngUp/Rinha-for-Android/actions/workflows/ci.yml/badge.svg)](https://github.com/SyngUp/Rinha-for-Android/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

简体中文 | [English](README.md)

基于 [SyngUp/Rinha](https://github.com/SyngUp/Rinha) 纯 Rust 原生内核构建的 **Apple Music 独立 Android Xposed 增强模块**。

隶属于 [SyngUp!](https://github.com/SyngUp) 组织，项目名源自 [贺阳燐羽（Kaya Rinha）](https://bangumi.tv/character/168342)。

## 核心特性

- **双模式 Xposed 兼容**：
  - 同一 APK 同时原生适配 **Vector / 现代 LSPosed（libxposed API 102）** 与 **传统 LSPosed / LSPatch（Xposed API 82）**。
  - 内部通过统一 `HookBridge` 抽象层隔离框架差异，采用 fail-open 可插拔 `ModuleFeature` 架构，便于持续扩展新功能。
- **Apple Music 原生多入口集成（与 AM++ 零冲突共存，完整中英双语）**：
  - **「设置 → Rinha 增强」**：独立模块总控面板，查看 Xposed 框架 / 原生内核 / 各功能健康状态、音质分布与导出进度、一键批量导出、界面语言实时切换（`跟随系统 / English / 简体中文`）与统一设置。
  - **下载按钮 & 「设置 → 音频质量」**：无需打开全局「无损音频」开关即可在下载时弹窗选择音质，支持 **杜比全景声（非全景声设备自动解锁下载，无全景声源自动智能回退）**、**Hi-Res 无损**、**无损 ALAC**、**高质量 AAC 256k** 与 **高效 HE-AAC 64k**。
  - **「设置 → 已下载的音乐」**：支持按全部 / 艺人 / 专辑 / 播放列表 / 单曲 / 编辑模式多选导出标准 `.m4a` 文件，通过 Android 10–16 MediaStore 零权限发布至 `/sdcard/Music/Rinha`。
- **完整 iTunes 标签、封面与离线歌词解密嵌入**：
  - 自动写入 `©nam`、`©ART`、`©alb`、`aART`、`©day`、`©gen`、`trkn`、`disk`、`covr` 与 `©lyr`。
  - 本地只读解密 Apple Music 离线歌词，支持转为 **逐行 / 逐字增强 LRC**（含翻译、音译与杜比全景声空间音频 `lyricOffset` 自动偏移）或原样嵌入 **TTML**，上传/匹配曲目回退曲库明文歌词。
- **高性能 Rust 原生内核子项目（`native/rinha`）**：
  - 零外部二进制依赖、零网络调用；支持直接流式写入 Android MediaStore 文件描述符的零临时文件 fMP4 解密、标准 MP4 重建、无损 ALAC 结束标记修补，以及运行时自动检测的 ARMv8 AES 硬件加速。

## 安装与使用

1. 前往 [Releases](https://github.com/SyngUp/Rinha-for-Android/releases) 下载最新的 `rinha-for-android-v*.apk`（各版本详尽更新记录见 [CHANGELOG.md](CHANGELOG.md)）。
2. 安装至 Android 8.0+（`arm64-v8a`）设备。
3. 在 **Vector** 或 **LSPosed** 管理器中启用 **Rinha for Android**（`dev.rinha.android`），确认勾选作用域 **Apple Music**（`com.apple.android.music`）。
4. 强行停止并重新打开 Apple Music，进入 **「设置 → Rinha 增强」** 即可开始使用。

> **旧版 AM++ 插件用户说明**：首次启动会自动无损迁移原配置目录中的设置；请清理旧版 AM++ 插件文件以免重复 Hook。

## 仓库结构

```text
.
├── module/               # Android Xposed 模块主体（Java + 资源，Gradle :module）
├── native/               # Rust Cargo Workspace 子项目
│   ├── rinha/            # 纯 Rust 核心库与 CLI（移植自 SyngUp/Rinha）
│   └── rinha-jni/        # Android JNI cdylib 桥接层（编译产出 librinha.so）
├── docs/                 # 模块架构与扩展开发指南
├── tools/                # 跨平台构建与设备调试脚本
└── .github/workflows/    # GitHub Actions 自动测试、构建与发版流水线
```

- **模块架构与开发指南**：[docs/DEVELOPMENT.md](docs/DEVELOPMENT.md)
- **Rust 核心子项目（库与 CLI 用法）**：[native/rinha/README.zh-CN.md](native/rinha/README.zh-CN.md)（[English](native/rinha/README.md)）

## 从源码构建

### 环境要求

- **JDK 17+**
- **Rust 1.75+** 与 `aarch64-linux-android` 编译目标（`rustup target add aarch64-linux-android`）
- **Android SDK**（`platforms;android-35+`、`build-tools;35.0.0+`）与 **Android NDK**（推荐 r27）

### Linux / macOS

```bash
# 1. 运行 Rust Workspace 单元测试
cargo test --manifest-path native/Cargo.toml --workspace

# 2. 交叉编译 arm64-v8a 原生库 (module/jniLibs/arm64-v8a/librinha.so)
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/27.2.12479018
bash tools/build-native.sh

# 3. 编译、测试并校验 16KB 对齐签名 APK
./gradlew verifyModuleApk
```

### Windows (PowerShell)

```powershell
# 环境体检
.\tools\module-dev.ps1 doctor

# 运行全套 Rust 测试 + Java 模块单测 + APK 构建与完整性校验
.\tools\module-dev.ps1 test

# 编译 librinha.so + 签名 APK + 安装并启用至已连接的设备/模拟器
.\tools\module-dev.ps1 dev -Native
```

构建产物位于 `module/build/dist/rinha-for-android.apk`（含未压缩 16KB 页对齐 `lib/arm64-v8a/librinha.so` 与 v1/v2/v3 签名）。

## 上游项目与致谢

- 核心 FairPlay Streaming 密钥派生算法移植自同组织上游 Python 项目 **[SyngUp/Rinha](https://github.com/SyngUp/Rinha)**（MIT 许可，原作者 [WorldObservationLog](https://github.com/WorldObservationLog)）。
- 本项目在其基础上完成了纯 Rust 原生移植（`native/rinha`）、内存流式 fMP4 解密与标准 MP4 重建、ALAC 结束标记修补、Android JNI 桥接（`native/rinha-jni`）、离线歌词解密转换以及独立双 API Android Xposed 模块（`module/`）。

## 隐私与免责声明

- 本项目所有处理均在**设备本地离线完成**，不收集任何遥测数据，不发起网络请求，不内置任何设备标识、账号凭据或受版权保护的内容。
- 本项目仅供技术学习、互操作性研究及合法授权内容的个人离线备份使用，请遵守所在地区法律法规及相关服务条款。

## 许可

采用 [MIT 许可](LICENSE)。
