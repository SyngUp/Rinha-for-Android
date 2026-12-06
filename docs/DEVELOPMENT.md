# Rinha for Android 开发文档

本文档说明 **Rinha for Android**（`dev.rinha.android`）独立 Android Xposed 模块的整体架构、Rust 原生子项目划分、双模式 Xposed 适配、APK 构建流水线与功能扩展规范。

## 1. 模块信息

- **项目与模块名称**：`Rinha for Android`（桌面启动器简称 `Rinha`）
- **模块包名 / Application ID**：`dev.rinha.android`
- **版本配置**：见 `module/module.properties`（构建时自动生成 `ModuleBuildInfo.java`）
- **构建产物**：`module/build/dist/rinha-for-android.apk`
- **原生库**：`module/jniLibs/arm64-v8a/librinha.so`（不提交 Git，由 `native/rinha-jni` 编译生成，未压缩打包 + `zipalign -P 16` 16KB 页对齐）
- **目标宿主**：`com.apple.android.music`
- **数据与缓存目录**：
  - 配置目录：`/data/data/com.apple.android.music/files/rinha-module/data/`（首次启动自动从旧版 AM++ 插件目录迁移）
  - 缓存目录：`/data/data/com.apple.android.music/cache/rinha-module/`
  - 默认导出目录：`/sdcard/Music/Rinha`（通过 Android MediaStore 零权限发布）

## 2. 双模式 Xposed 兼容设计

同一个 APK 同时包含两套声明，兼容所有主流 Android Hook 框架：

| 框架类型 | 入口声明 | 入口类 | Hook 桥接 |
| --- | --- | --- | --- |
| Vector / 现代 LSPosed（libxposed API 102） | `META-INF/xposed/module.prop`、`java_init.list`、`scope.list` | `dev.rinha.android.xposed.ModernXposedEntry` | `XposedModule.hook(Executable).intercept(...)` |
| 传统 LSPosed / LSPatch（Xposed API 82） | `AndroidManifest.xml` (`xposedmodule`) + `assets/xposed_init` | `dev.rinha.android.xposed.LegacyXposedEntry` | `XposedBridge.hookMethod(Member, XC_MethodHook)` |

- 两个入口统一接入 `RinhaModuleRuntime.startOnce(...)`（`AtomicBoolean` 幂等防重入），业务代码只依赖框架无关的 `ModuleContext` 与 `HookBridge`。
- `NativeRinha` 在宿主进程中采用三级加载策略：
  1. 优先直接加载模块 `nativeLibraryDir/librinha.so`；
  2. 回退直接 `dlopen` 未压缩 16KB 对齐的 `<module.apk>!/lib/arm64-v8a/librinha.so`；
  3. 最终兜底解压至宿主私有只读缓存 `cache/rinha-module/librinha-<versionCode>.so`（满足 Android 14–16 Safer DCL）。

## 3. 代码架构与模块化扩展底座

```text
native/                                            Rust Cargo Workspace 子项目
  Cargo.toml                                       Workspace 配置与 release 优化策略
  rinha/                                           纯 Rust 核心算法库与 CLI（移植自 SyngUp/Rinha，无 JNI 依赖）
    src/                                           密钥派生、fMP4 解密、流式导出、MP4 defrag、ALAC 修复
  rinha-jni/                                       Android JNI cdylib 桥接层（编译产出 librinha.so）
    src/lib.rs                                     JNI 导出 (Java_dev_rinha_android_NativeRinha_*)

module/                                            Android Xposed 模块主体（Gradle :module）
  module.properties                                模块包名、版本号、SDK 目标配置
  build.gradle.kts                                 aapt2 + javac + d8 + zipalign(16KB) + apksigner(v1/v2/v3) + verifyModuleApk
  xposed-api-82-stub/                              纯 compileOnly Legacy Xposed API 82 存根（不打入 APK）
  src/main/
    AndroidManifest.xml                            独立模块清单 + RinhaModuleActivity (LAUNCHER + MODULE_SETTINGS)
    assets/xposed_init                             Legacy Xposed API 82 入口声明
    resources/META-INF/xposed/                     libxposed API 102 声明 (module.prop / java_init.list / scope.list)
    res/                                           模块图标、字符串、xposed_scope
    java/dev/rinha/android/
      RinhaModuleRuntime.java                      模块总编排器与 ModuleFeature 注册中心（fail-open 隔离）
      NativeRinha.java                             三级安全加载 + JNI 桥接
      runtime/
        HookBridge.java                            统一 Hook/Observe/Log 抽象接口
        MethodCall.java / MethodHook.java          拦截调用上下文
        MethodObservation.java / MethodObserver.java 只读观察上下文
        HookRegistration.java                      可关闭 Hook 句柄
        ActivityTracker.java                       共享顶层 Activity 追踪器
        ModuleContext.java                         宿主上下文、私有目录与旧版 AM++ 配置自动迁移
        ModuleFeature.java                         可扩展功能模块接口
      xposed/
        ModernXposedEntry.java                     libxposed API 102 入口
        LegacyXposedEntry.java                     Legacy Xposed API 82 入口
      hook/
        SettingsEntryHook.java                     Apple Music「设置」主页面注入「Rinha 增强」（与 AM++ 零冲突）
        DownloadQualityHook.java                   下载选音质、非全景声设备 Atmos 解锁、「音频质量」内嵌分组
        DownloadedMusicHook.java                   「已下载的音乐」原生 M4A 导出与多选体验
      export/
        ExportCoordinator.java                     扫描/导出状态机、异步歌词预览、原生 SnackBar 反馈
      lyrics/
        LyricsCrypto.java / TtmlLyricsParser.java / LyricsResolver.java
      model/
        AudioFormatInfo.java / DownloadQualityPreset.java / HlsVariantSelector.java / ...
      storage/
        ModuleConfigStore.java / AppleMusicScanner.java / TrackExporter.java
      ui/
        AppleMusicTheme.java                       Apple Music 7.0.3 动态主题色与布局令牌（自动同步宿主 key_color）
        AppleMusicViews.java                       自绘组件库（Pill Switch、分段器、Liquid Glass 按钮、矢量图标）
        RinhaModuleActivity.java                   边到边独立模块管理页 Activity
        ExportDialogs.java                         Apple Music 风格底部面板（总控面板、音质选择、设置、曲目详情、歌词预览）
```

### 后续功能扩展推荐模式

1. **Rust 侧能力复用**：在 `native/` Cargo Workspace 下新增 crate（例如 `am-alac`、`joc-core`、`am-media` 等），并由 `native/rinha-jni` 统一暴露 JNI 接口编译进 `librinha.so`，保持 `native/rinha` 与上游 `SyngUp/Rinha` 边界清晰。
2. **Android 侧能力接入**：在 `module/src/main/java/dev/rinha/android/` 下新增实现 `ModuleFeature` 的类并在 `RinhaModuleRuntime` 中注册；状态会自动呈现在「设置 → Rinha 增强」总控面板中，且各功能 fail-open 隔离互不影响。

## 4. 构建与本地开发流程

### 跨平台构建（Linux / macOS / CI）

```bash
# 运行 Rust Workspace 测试
cargo test --manifest-path native/Cargo.toml --workspace

# 编译 arm64-v8a librinha.so -> module/jniLibs/arm64-v8a/librinha.so
bash tools/build-native.sh

# 编译、单测并校验 16KB 对齐签名 APK
./gradlew verifyModuleApk
```

### Windows PowerShell 调试工具（`tools/module-dev.ps1`）

```powershell
# 可选环境变量：
#   $env:RINHA_ADB_SERIAL = "127.0.0.1:16384"   # 指定 ADB 设备（留空时自动识别）
#   $env:MUMU_MANAGER = "path\to\MuMuManager.exe"

.\tools\module-dev.ps1 doctor                # 本地工具链 + 设备 + Vector + 模块状态自检
.\tools\module-dev.ps1 dev -Native           # 重新编译 Rust librinha.so + 打包签名 APK + 安装启用 + 重启 Apple Music
.\tools\module-dev.ps1 dev                   # 增量构建 APK + 安装启用 + 重启 Apple Music
.\tools\module-dev.ps1 cleanup-legacy-ampp   # 清理旧版 AM++ 插件二进制（保留旧配置用于自动迁移）
.\tools\module-dev.ps1 logs -Follow          # 跟踪 RinhaAM 日志
.\tools\module-dev.ps1 push-apk              # 推送独立 APK 到 /sdcard/Download/
.\tools\module-dev.ps1 export-check          # 检查 /sdcard/Music/Rinha 导出文件
.\tools\module-dev.ps1 test                  # 运行 cargo test --workspace + ModuleLogicSelfTest + APK 完整性校验
```

## 5. 发布签名与 GitHub Actions CI

默认开发构建会在 `module/.keystore/rinha-dev.jks`（已 gitignore）自动生成持久化调试证书。
正式发布时可在仓库根目录或 `module/` 下创建 `keystore.properties`（或配置环境变量 / GitHub Actions Secrets）：

| 环境变量 / CI Secret | `keystore.properties` 键 | 说明 |
| --- | --- | --- |
| `RINHA_RELEASE_KEYSTORE_BASE64`（CI 专用） | — | Base64 编码的 `.jks` 发布密钥库 |
| `RINHA_RELEASE_STORE_FILE` | `storeFile` | 本地 `.jks` 路径 |
| `RINHA_RELEASE_STORE_PASSWORD` | `storePassword` | 密钥库密码 |
| `RINHA_RELEASE_KEY_ALIAS` | `keyAlias` | 密钥别名 |
| `RINHA_RELEASE_KEY_PASSWORD` | `keyPassword` | 密钥密码 |

### 发布流程与自动 Release Notes

每次正式发版以根目录 [CHANGELOG.md](../CHANGELOG.md) 与 [module/module.properties](../module/module.properties) 为单一事实源：

1. 使用辅助脚本更新版本号并预览发布说明：
   ```powershell
   .\tools\module-dev.ps1 release 2.2.0
   ```
2. 在 `CHANGELOG.md` 中完善 `## [v2.2.0] - YYYY-MM-DD` 章节（中英双语；若未填写，CI 会自动按 `git log` 兜底归类生成）。
3. 运行完整校验 `.\tools\module-dev.ps1 test`，提交并推送 `main`。
4. 推送版本标签（例如 `git tag -a v2.2.0 -m "Release v2.2.0"; git push origin v2.2.0`）：
   - `.github/workflows/ci.yml` 会先校验 Git tag 与 `module/module.properties` 的 `versionName` 一致；
   - 自动运行全套测试、编译 `librinha.so`、打包校验 16KB 对齐签名 APK 并导出 `build-metadata.properties`；
   - 通过 `tools/generate-release-notes.py` 拼装详尽双语 Release 说明（含版本兼容性表、内联 SHA-256、签名证书指纹、安装升级提示与 `Full Changelog` 对比链接），自动识别预发布标签（`-alpha`/`-beta`/`-rc`），并发布 `rinha-for-android-vX.Y.Z.apk` 与 `.sha256` 校验文件。
