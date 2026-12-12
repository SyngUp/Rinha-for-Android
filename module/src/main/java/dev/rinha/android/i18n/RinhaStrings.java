package dev.rinha.android.i18n;

import dev.rinha.android.model.LyricsEmbedMode;
import dev.rinha.android.model.LyricsFileMode;

/**
 * Centralized bilingual (English & Simplified Chinese) UI copy for Rinha for Android.
 *
 * <p>Uses official Apple Music terminology in both languages so injected Compose rows,
 * bottom sheets, notifications, and the standalone companion Activity feel native.
 */
public final class RinhaStrings {
    private RinhaStrings() {}

    // -------------------------------------------------------------------------
    // Common Actions & Status
    // -------------------------------------------------------------------------

    public static String cancel() { return RinhaI18n.pick("Cancel", "取消"); }
    public static String cancelling() { return RinhaI18n.pick("Cancelling…", "取消中"); }
    public static String close() { return RinhaI18n.pick("Close", "关闭"); }
    public static String back() { return RinhaI18n.pick("Back", "返回"); }
    public static String saveSettings() { return RinhaI18n.pick("Save Changes", "保存更改"); }
    public static String settingsSaved() { return RinhaI18n.pick("Changes saved", "更改已保存"); }
    public static String copiedInline() { return RinhaI18n.pick("Copied", "已复制"); }
    public static String a11yDismissSheet() { return RinhaI18n.pick("Dismiss sheet", "关闭面板"); }
    public static String a11yClearPath() { return RinhaI18n.pick("Reset to default folder", "重置为默认目录"); }
    public static String a11yHostTileHint() { return RinhaI18n.pick("Open Apple Music app info", "打开 Apple Music 应用详情"); }
    public static String a11yQualityFormat(String title, String spec, String desc) {
        return title + ", " + spec + ". " + desc;
    }
    public static String a11yExportProgress(int pct, int index, int total) {
        return RinhaI18n.pick(
            "Export progress " + pct + " percent, track " + index + " of " + Math.max(total, 1),
            "导出进度 " + pct + "%，第 " + index + " 首，共 " + Math.max(total, 1) + " 首"
        );
    }
    public static String a11ySpectrumSummary(int total, String mix) {
        if (total <= 0) {
            return hubNoCacheLine();
        }
        return RinhaI18n.pick(
            RinhaI18n.countTracks(total) + " cached. " + (mix == null ? "" : mix),
            "共 " + total + " 首缓存。" + (mix == null ? "" : mix)
        );
    }
    public static String pathValidationHint() {
        return RinhaI18n.pick(
            "Enter an absolute path starting with /sdcard/ (leave empty for default)",
            "请输入以 /sdcard/ 开头的绝对路径（留空将使用默认目录）"
        );
    }
    public static String hubLibraryTitle() { return RinhaI18n.pick("Offline Library", "离线曲库"); }
    public static String hubReadyStatus(int pending) {
        return pending == 0
            ? RinhaI18n.pick("All Exported", "全部已导出")
            : RinhaI18n.pick(pending + " Pending", pending + " 首待导出");
    }
    public static String hubExportingStatus(int pct) {
        return RinhaI18n.pick("Exporting " + pct + "%", "导出中 " + pct + "%");
    }
    public static String legendHiRes(int n) { return RinhaI18n.pick("Hi-Res " + n, "Hi-Res " + n); }
    public static String legendLossless(int n) { return RinhaI18n.pick("Lossless " + n, "无损 " + n); }
    public static String legendAtmos(int n) { return RinhaI18n.pick("Atmos " + n, "全景声 " + n); }
    public static String legendAac(int n) { return RinhaI18n.pick("AAC " + n, "AAC " + n); }
    public static String rescan() { return RinhaI18n.pick("Rescan", "重新扫描"); }
    public static String refresh() { return RinhaI18n.pick("Refresh", "刷新"); }
    public static String scanning() { return RinhaI18n.pick("Scanning", "扫描中"); }
    public static String configure() { return RinhaI18n.pick("Configure", "配置"); }
    public static String exportVerb() { return RinhaI18n.pick("Export", "导出"); }
    public static String exportedCheck() { return RinhaI18n.pick("Exported ✓", "已导出 ✓"); }
    public static String allExportedCheck() { return RinhaI18n.pick("All Exported ✓", "已全部导出 ✓"); }
    public static String statusOn() { return RinhaI18n.pick("On", "已开启"); }
    public static String statusOff() { return RinhaI18n.pick("Off", "已关闭"); }
    public static String active() { return RinhaI18n.pick("Active", "运行中"); }
    public static String inactive() { return RinhaI18n.pick("Inactive", "未启用"); }
    public static String featureInactive() { return RinhaI18n.pick("Inactive", "未激活"); }
    public static String copyPath() { return RinhaI18n.pick("Copy Path", "复制路径"); }
    public static String pathCopied() { return RinhaI18n.pick("File path copied", "已复制文件路径"); }
    public static String copyLyrics() { return RinhaI18n.pick("Copy Lyrics", "复制歌词"); }
    public static String lyricsCopied() { return RinhaI18n.pick("Lyrics copied", "已复制歌词内容"); }

    // -------------------------------------------------------------------------
    // Standalone Companion Activity (RinhaModuleActivity)
    // -------------------------------------------------------------------------

    public static String statusReady() { return RinhaI18n.pick("Ready", "就绪"); }
    public static String statusCoreError() { return RinhaI18n.pick("Core Error", "内核异常"); }
    public static String statusNoHost() { return RinhaI18n.pick("Not Installed", "未装宿主"); }

    public static String hostNotInstalled() { return RinhaI18n.pick("Not Installed", "未安装"); }
    public static String hostProbeFailed() { return RinhaI18n.pick("Detection Failed", "检测失败"); }
    public static String hostUnknown() { return RinhaI18n.pick("Unknown", "未知"); }

    public static String sectionEnvironment() { return RinhaI18n.pick("Environment", "运行环境"); }
    public static String tileAppleMusic() { return "Apple Music"; }
    public static String tileNativeCore() { return RinhaI18n.pick("Native Core", "原生解密内核"); }
    public static String nativeCoreUnavailable() { return RinhaI18n.pick("Unavailable", "内核不可用"); }
    public static String labelXposedApi() { return RinhaI18n.pick("Xposed API", "Xposed 适配"); }
    public static String valueXposedDualMode() { return RinhaI18n.pick("API 102 + API 82 Dual", "API 102 + API 82 双模式"); }
    public static String labelModuleScope() { return RinhaI18n.pick("Module Scope", "模块作用域"); }
    public static String labelCompatibility() { return RinhaI18n.pick("Coexistence", "兼容模式"); }
    public static String valueAmppSafe() { return RinhaI18n.pick("Conflict-free with AM++", "与 AM++ 零冲突共存"); }

    public static String sectionBuiltInEntries() { return RinhaI18n.pick("Inside Apple Music", "Apple Music 内置入口"); }
    public static String entrySettingsTitle() { return RinhaI18n.pick("Settings → Rinha", "设置 → Rinha 增强"); }
    public static String entrySettingsSub() {
        return RinhaI18n.pick(
            "Control hub, live cache breakdown, audio quality, lyrics & language",
            "总控面板、实时缓存构成、音质、歌词与语言设置"
        );
    }
    public static String entryDownloadTitle() { return RinhaI18n.pick("Download Button & Audio Quality", "下载按钮 & 音频质量"); }
    public static String entryDownloadSub() {
        return RinhaI18n.pick(
            "Hi-Res lease streaming fix, per-download quality picker & Dolby Atmos unlock",
            "流媒体 Hi-Res 租约修复、按次选音质与杜比全景声下载解锁"
        );
    }
    public static String entryDownloadedTitle() { return RinhaI18n.pick("Settings → Downloaded Music", "设置 → 已下载的音乐"); }
    public static String entryDownloadedSub() {
        return RinhaI18n.pick(
            "One-tap lossless M4A export with artwork, tags & decrypted lyrics",
            "一键原样导出 M4A，自动内嵌封面、标签与离线歌词"
        );
    }
    public static String builtInEntriesFooter() {
        return RinhaI18n.pick(
            "All controls run natively inside Apple Music with read-only cache access and zero conflicts with AM++.",
            "所有增强控制均直接运行在 Apple Music 进程内，保持只读沙盒安全且与 AM++ 零冲突共存。"
        );
    }

    public static String sectionActivation() { return RinhaI18n.pick("Setup Guide", "启用步骤"); }
    public static String activationStep1() {
        return RinhaI18n.pick(
            "Enable Rinha in your LSPosed or Vector manager",
            "在 Vector 或 LSPosed 管理器中启用本模块"
        );
    }
    public static String activationStep2() {
        return RinhaI18n.pick(
            "Make sure Apple Music is selected in module scope",
            "确认勾选作用域「Apple Music」"
        );
    }
    public static String activationStep3() {
        return RinhaI18n.pick(
            "Force-stop and relaunch Apple Music to activate",
            "强行停止并重新启动 Apple Music 即刻生效"
        );
    }

    public static String sectionLanguage() { return RinhaI18n.pick("Language", "界面语言"); }
    public static String labelDisplayLanguage() { return RinhaI18n.pick("Display Language", "显示语言"); }
    public static String companionLanguageFooter() {
        return RinhaI18n.pick(
            "Controls this companion app. Apple Music in-app UI automatically follows Apple Music's locale and can also be switched under Settings → Rinha.",
            "控制本伴侣应用语言。Apple Music 内置界面默认跟随系统或 Apple Music 应用语言，也可在「设置 → Rinha 增强」中独立切换。"
        );
    }

    public static String buttonAppInfo() { return RinhaI18n.pick("App Info", "应用详情"); }
    public static String buttonOpenAppleMusic() { return RinhaI18n.pick("Open Apple Music", "打开 Apple Music"); }
    public static String toastAppleMusicNotFound() { return RinhaI18n.pick("Apple Music is not installed", "未找到 Apple Music 应用"); }
    public static String toastLaunchFailed(String reason) { return RinhaI18n.pick("Launch failed: " + reason, "启动失败: " + reason); }
    public static String toastAppInfoFailed(String reason) { return RinhaI18n.pick("Cannot open App Info: " + reason, "无法打开应用详情: " + reason); }

    // -------------------------------------------------------------------------
    // Settings Entry Hook
    // -------------------------------------------------------------------------

    public static String featureSettingsEntryName() { return RinhaI18n.pick("Apple Music Settings Entry", "Apple Music 设置主页面入口"); }
    public static String featureSettingsEntryActive() {
        return RinhaI18n.pick("Injected into Settings (AM++ safe)", "已注入设置主界面（与 AM++ 零冲突）");
    }
    public static String settingsRowTitle() { return RinhaI18n.pick("Rinha", "Rinha 增强"); }
    public static String settingsRowAskTag() { return RinhaI18n.pick("Ask Quality", "下载询问"); }
    public static String errOpenHubNoActivity() {
        return RinhaI18n.pick("Unable to open Rinha: no active screen", "无法打开 Rinha 面板：未获取到当前界面");
    }

    // -------------------------------------------------------------------------
    // Lease Playback Hook (Hi-Res Streaming Fix)
    // -------------------------------------------------------------------------

    public static String featureLeasePlaybackName() {
        return RinhaI18n.pick("Hi-Res Lease Streaming", "流媒体 Hi-Res 租约修复");
    }
    public static String featureLeasePlaybackActive(boolean mediaApiHooked) {
        return mediaApiHooked
            ? RinhaI18n.pick(
                "Bypassing FastPlayback & Media API (Lease Tier 3)",
                "已禁用快速播放与 Media API，强制走租约接口"
            )
            : RinhaI18n.pick(
                "Bypassing FastPlayback cache (Lease Tier 3)",
                "已禁用快速播放缓存，强制走租约接口"
            );
    }
    public static String featureLeasePlaybackDisabled() {
        return RinhaI18n.pick("Disabled in Settings", "已在设置中关闭");
    }
    public static String sectionStreamingPlayback() {
        return RinhaI18n.pick("Streaming Playback", "流媒体播放");
    }
    public static String toggleLeasePlaybackTitle() {
        return RinhaI18n.pick("Hi-Res Lease Streaming", "流媒体 Hi-Res 租约修复");
    }
    public static String toggleLeasePlaybackSubOn() {
        return RinhaI18n.pick(
            "Disable FastPlayback & Media API to always fetch full FairPlay Hi-Res ALAC playlists",
            "禁用快速播放与 Media API，直接通过租约接口获取完整 Hi-Res 无损音轨"
        );
    }
    public static String toggleLeasePlaybackSubOff() {
        return RinhaI18n.pick(
            "Use Apple Music's default streaming path (Hi-Res albums may drop to 48 kHz)",
            "使用 Apple Music 默认流媒体路径（部分 Hi-Res 专辑可能降质至 48 kHz）"
        );
    }
    public static String leasePlaybackFooter() {
        return RinhaI18n.pick(
            "Works around an Apple Music bug where amp-api multi-DRM manifests cap Hi-Res ALAC at 48 kHz. Stale multi-DRM caches refresh automatically when online; offline playback and downloads are untouched.",
            "修复官方客户端通过 amp-api 多 DRM 清单导致 Hi-Res 无损降质至 48 kHz 的问题。联网时自动刷新旧多 DRM 缓存，不影响离线播放与已下载曲目。"
        );
    }
    public static String rowLeasePlayback() {
        return RinhaI18n.pick("Hi-Res Streaming Fix", "流媒体 Hi-Res 修复");
    }
    public static String configLeasePlaybackOn() {
        return RinhaI18n.pick(
            "Lease Tier 3 · FastPlayback & Media API disabled",
            "强制租约接口 · 已禁用快速播放与 Media API"
        );
    }
    public static String configLeasePlaybackOff() {
        return RinhaI18n.pick(
            "Off · Apple Music default streaming",
            "已关闭 · 使用 Apple Music 默认策略"
        );
    }

    // -------------------------------------------------------------------------
    // Download Quality Hook & Picker
    // -------------------------------------------------------------------------

    public static String featureDownloadQualityName() {
        return RinhaI18n.pick("Download Quality & Dolby Atmos Unlock", "下载音质增强与杜比全景声解锁");
    }
    public static String featureDownloadQualityActive(boolean nativeAtmos) {
        return nativeAtmos
            ? RinhaI18n.pick("Active (Native Dolby Atmos device)", "已激活（本机原生支持杜比全景声）")
            : RinhaI18n.pick("Active (Dolby Atmos unlocked for downloads)", "已激活（已为非全景声设备解锁全景声下载）");
    }

    public static String audioQualityCategoryTitle() { return RinhaI18n.pick("Rinha Audio Quality", "Rinha 音质增强"); }
    public static String askQualityTitle() { return RinhaI18n.pick("Ask Quality on Download", "下载时询问音质"); }
    public static String askQualitySubOn() {
        return RinhaI18n.pick(
            "Show quality picker when downloading (works with Lossless off)",
            "点按下载按钮时弹出音质面板，无需开启无损音频开关"
        );
    }
    public static String askQualitySubOff() {
        return RinhaI18n.pick(
            "Download directly using the default quality below",
            "关闭时直接按下方默认音质下载"
        );
    }
    public static String defaultQualityTitle() { return RinhaI18n.pick("Default Download Quality", "默认下载音质"); }
    public static String defaultQualityFollowSub() {
        return RinhaI18n.pick(
            "Use Apple Music's native Audio Quality settings",
            "沿用 Apple Music 原生下载音质设置"
        );
    }
    public static String defaultQualityOverrideSub(String presetDesc) {
        return RinhaI18n.pick(
            presetDesc + " · Works with Lossless off",
            presetDesc + " · 无需开启无损开关"
        );
    }
    public static String defaultQualitySheetSub() {
        return RinhaI18n.pick(
            "Applied when download prompt is off or during background downloads.",
            "关闭下载询问或后台自动下载时生效，无需开启无损开关。"
        );
    }
    public static String defaultQualityCompactSub() {
        return RinhaI18n.pick(
            "Used when prompt is off or for auto-downloads",
            "关闭询问或后台自动下载时生效"
        );
    }
    public static String atmosFallbackTitle() { return RinhaI18n.pick("Dolby Atmos Fallback", "杜比全景声无源回退"); }
    public static String atmosFallbackRowSub(String presetTitle) {
        return RinhaI18n.pick(
            "Use " + presetTitle + " if Atmos is unavailable (tap to cycle)",
            "曲目未提供全景声时自动切换为" + presetTitle + "（点按切换）"
        );
    }
    public static String atmosFallbackSwitched(String presetTitle) {
        return RinhaI18n.pick(
            "Dolby Atmos fallback set to " + presetTitle,
            "全景声无源回退已切换为：" + presetTitle
        );
    }
    public static String atmosNote(boolean nativeAtmos) {
        if (nativeAtmos) {
            return RinhaI18n.pick(
                "This device natively supports Dolby Atmos. Rinha overrides download quality on demand for Atmos, Hi-Res, Lossless, AAC, or HE-AAC.",
                "本机原生支持杜比全景声。Rinha 独立接管下载音质选择，随时可按需下载杜比全景声、Hi-Res 无损、ALAC、AAC 或 HE-AAC。"
            );
        }
        return RinhaI18n.pick(
            "This device doesn't natively play Dolby Atmos. Rinha unlocks Atmos (E-AC-3 JOC) downloads for M4A export without affecting normal playback.",
            "本机原生不支持杜比全景声播放；Rinha 已单独为下载解锁杜比全景声（E-AC-3 JOC），下载后可直接导出 M4A 且不影响正常播放。"
        );
    }
    public static String atmosOptionSubtitle(String fallbackShort, boolean nativeAtmos) {
        if (nativeAtmos) {
            return RinhaI18n.pick(
                "E-AC-3 JOC · Fallback: " + fallbackShort,
                "E-AC-3 JOC · 无源回退至 " + fallbackShort
            );
        }
        return RinhaI18n.pick(
            "E-AC-3 JOC · Fallback: " + fallbackShort + " (exportable)",
            "E-AC-3 JOC · 无源回退至 " + fallbackShort + "（非全景声设备可导出）"
        );
    }

    public static String errOpenSettingsHint() {
        return RinhaI18n.pick(
            "Configure in Settings → Rinha or Downloaded Music",
            "请在「设置 → Rinha 增强」或「已下载的音乐」中配置"
        );
    }

    public static String contentTypeSong() { return RinhaI18n.pick("Song", "单曲"); }
    public static String contentTypeAlbum() { return RinhaI18n.pick("Album", "专辑"); }
    public static String contentTypeArtist() { return RinhaI18n.pick("Artist", "艺人"); }
    public static String contentTypePlaylist() { return RinhaI18n.pick("Playlist", "播放列表"); }
    public static String contentTypeGeneric() { return RinhaI18n.pick("Download", "下载项目"); }

    public static String pickerDefaultBadge() { return RinhaI18n.pick("Quality", "下载音质"); }
    public static String pickerAtmosUnlockedBadge() { return RinhaI18n.pick("Atmos Unlocked", "已解锁全景声"); }
    public static String pickerDefaultTitle() { return RinhaI18n.pick("Choose Download Quality", "选择下载音质"); }
    public static String pickerSubtitle(String artist) {
        if (artist != null && !artist.isEmpty()) {
            return RinhaI18n.pick(artist + " · Tap a format to download", artist + " · 点按音质立即下载");
        }
        return RinhaI18n.pick("Tap a format below to start downloading", "点按下方音质立即开始下载");
    }
    public static String badgeLastUsed() { return RinhaI18n.pick("Last", "上次"); }
    public static String rememberChoiceTitle() { return RinhaI18n.pick("Remember & Stop Asking", "记住选择并停止询问"); }
    public static String rememberChoiceSub() {
        return RinhaI18n.pick(
            "Save tapped format as default (re-enable anytime in Settings)",
            "点按音质将设为默认，可在设置中恢复"
        );
    }
    public static String buttonFollowNative() { return RinhaI18n.pick("Follow Native", "跟随原生设置"); }
    public static String buttonMoreSettings() { return RinhaI18n.pick("Settings", "音质与导出设置"); }

    public static String feedbackContainerDownloadStarted(String presetShort, String title) {
        if (title == null || title.isEmpty()) {
            return RinhaI18n.pick("Downloading in " + presetShort, "已按「" + presetShort + "」开始下载");
        }
        return RinhaI18n.pick(
            "Downloading \"" + title + "\" in " + presetShort,
            "已按「" + presetShort + "」开始下载《" + title + "》"
        );
    }
    public static String feedbackResumeDownloadFailed(String reason) {
        return RinhaI18n.pick("Failed to start download: " + reason, "启动下载失败: " + reason);
    }
    public static String feedbackAtmosFallback(String trackName, String actualSummary) {
        String subject = (trackName == null || trackName.isEmpty())
            ? RinhaI18n.pick("This track", "该曲目")
            : RinhaI18n.quoteTitle(trackName);
        return RinhaI18n.pick(
            subject + " has no Dolby Atmos · using " + actualSummary,
            subject + "暂无杜比全景声，已回退至 " + actualSummary
        );
    }
    public static String feedbackLosslessFallback(String trackName, String actualSummary) {
        String subject = (trackName == null || trackName.isEmpty())
            ? RinhaI18n.pick("This track", "该曲目")
            : RinhaI18n.quoteTitle(trackName);
        return RinhaI18n.pick(
            subject + " has no Lossless · using " + actualSummary,
            subject + "暂无无损音轨，已回退至 " + actualSummary
        );
    }
    public static String feedbackDownloadingFormat(String trackName, String actualSummary) {
        if (trackName == null || trackName.isEmpty()) {
            return RinhaI18n.pick("Downloading " + actualSummary, "正在以 " + actualSummary + " 下载");
        }
        return RinhaI18n.pick(
            "Downloading \"" + trackName + "\" · " + actualSummary,
            "正在以 " + actualSummary + " 下载《" + trackName + "》"
        );
    }

    // -------------------------------------------------------------------------
    // Downloaded Music Hook
    // -------------------------------------------------------------------------

    public static String featureDownloadedMusicName() {
        return RinhaI18n.pick("Downloaded Music M4A Export & Lyrics", "已下载音乐 M4A 原样导出与歌词解密");
    }
    public static String featureDownloadedMusicActive() {
        return RinhaI18n.pick("Integrated into Downloaded Music", "已集成到「已下载的音乐」页面");
    }
    public static String exportCategoryTitle() { return RinhaI18n.pick("Audio Export", "音频导出"); }
    public static String exportingCancellingTitle() { return RinhaI18n.pick("Cancelling Export…", "正在取消导出…"); }
    public static String exportingProgressTitle(int index, int total) {
        return RinhaI18n.pick(
            "Exporting (" + index + "/" + Math.max(total, 1) + ")",
            "正在导出 (" + index + "/" + Math.max(total, 1) + ")"
        );
    }
    public static String exportingDefaultSubtitle() {
        return RinhaI18n.pick("Decrypting audio & writing M4A tags…", "正在解密音轨并写入 M4A 标签…");
    }
    public static String exportingTapToCancel(String trackLabel) {
        return RinhaI18n.pick(trackLabel + "\nTap to cancel export", trackLabel + "\n点按取消导出");
    }
    public static String editExportTitle(int count) {
        if (count <= 0) {
            return RinhaI18n.pick("Export Selected", "导出所选项目");
        }
        return RinhaI18n.pick(
            "Export Selected (" + RinhaI18n.countTracks(count) + ")",
            "导出所选项目（" + count + " 首）"
        );
    }
    public static String editExportEmptySub() {
        return RinhaI18n.pick(
            "Select tracks, albums, artists, or All Downloads below, then tap to export without deleting caches",
            "勾选下方曲目、专辑、艺人或「所有下载」后点按此处导出，不会删除原缓存"
        );
    }
    public static String editExportAllDoneSub(int count) {
        return RinhaI18n.pick(
            "All " + RinhaI18n.countTracks(count) + " exported · Tap to overwrite",
            "所选 " + count + " 首均已导出 · 点按可重新导出覆盖"
        );
    }
    public static String editExportPendingSub(int pending, int exported, String dirLabel) {
        return RinhaI18n.pick(
            pending + " pending · " + exported + " exported · " + dirLabel,
            "待导出 " + pending + " 首，已导出 " + exported + " 首 · 保存至 " + dirLabel
        );
    }
    public static String scopeSelectedLabel(int count) {
        return RinhaI18n.pick(RinhaI18n.countTracks(count) + " selected", "所选 " + count + " 首");
    }
    public static String scanningCacheSub() {
        return RinhaI18n.pick("Scanning Apple Music offline cache…", "正在扫描 Apple Music 离线缓存…");
    }
    public static String noCacheMainSub() {
        return RinhaI18n.pick(
            "No downloaded HLS audio cache found · Tap to rescan",
            "未检测到已下载的 HLS 音频缓存，点按重新扫描"
        );
    }
    public static String noCachePageSub() {
        return RinhaI18n.pick(
            "No cached tracks matched this view · Tap to rescan",
            "未匹配到此页面的离线缓存，点按重新扫描"
        );
    }
    public static String allExportedSub(int total, String dirLabel) {
        return RinhaI18n.pick(
            "All " + RinhaI18n.countTracks(total) + " exported to " + dirLabel + " · Tap to re-export",
            "全部 " + total + " 首已导出至 " + dirLabel + " · 点按可重新导出"
        );
    }
    public static String pendingExportSub(int pending, int exported, int total, String mix, String dirLabel) {
        String mixPart = (mix == null || mix.isEmpty()) ? "" : RinhaI18n.pick(" (" + mix + ")", "（" + mix + "）");
        if (exported > 0) {
            return RinhaI18n.pick(
                pending + " pending · " + exported + "/" + total + " exported" + mixPart,
                "待导出 " + pending + " 首 · 已导出 " + exported + "/" + total + " 首" + mixPart
            );
        }
        return RinhaI18n.pick(
            RinhaI18n.countTracks(total) + " ready" + mixPart + " · " + dirLabel,
            "可导出 " + total + " 首" + mixPart + " · 保存至 " + dirLabel
        );
    }
    public static String rowSettingsTitle() { return RinhaI18n.pick("Quality & Export Settings", "下载音质与导出设置"); }
    public static String folderModeOrganized() { return RinhaI18n.pick("Artist/Album", "分目录"); }
    public static String folderModeFlat() { return RinhaI18n.pick("Flat", "平铺"); }
    public static String overwriteTag() { return RinhaI18n.pick(" · Overwrite", " · 覆盖已有"); }
    public static String exportCategoryFooter() {
        return RinhaI18n.pick(
            "Read-only decryption preserves original audio (ALAC / Atmos / AAC) with tags, artwork & lyrics. Tap Edit to multi-select.",
            "只读解密离线缓存，原样保留原始音质（ALAC / 全景声 / AAC）并内嵌元数据与封面；点按右上角编辑可多选导出。"
        );
    }
    public static String containerExportedPartial(int exported, int total) {
        return RinhaI18n.pick("Exported " + exported + "/" + total, "已导出 " + exported + "/" + total);
    }
    public static String songExportingSuffix() { return RinhaI18n.pick("Exporting…", "导出中…"); }
    public static String songTapToExportSuffix() { return RinhaI18n.pick("Tap to export", "点按导出"); }
    public static String errNoMatchedCache() {
        return RinhaI18n.pick("No matching offline cache files found", "未找到匹配的离线缓存文件");
    }
    public static String scopeActionAll() { return RinhaI18n.pick("Export All Downloaded Music", "导出全部已下载音乐"); }
    public static String scopeActionArtist(String title) {
        if (title != null && !title.isEmpty()) {
            return RinhaI18n.pick("Export All by " + title, "导出「" + title + "」全部歌曲");
        }
        return RinhaI18n.pick("Export All by This Artist", "导出此艺人全部歌曲");
    }
    public static String scopeActionAlbum() { return RinhaI18n.pick("Export This Album", "导出此专辑全部歌曲"); }
    public static String scopeActionPlaylist() { return RinhaI18n.pick("Export This Playlist", "导出此播放列表全部歌曲"); }
    public static String scopeActionPage() { return RinhaI18n.pick("Export All in View", "导出当前页面全部歌曲"); }

    public static String scopeShortAll() { return RinhaI18n.pick("All Downloads", "全部已下载"); }
    public static String scopeShortArtist() { return RinhaI18n.pick("This Artist", "当前艺人"); }
    public static String scopeShortAlbum() { return RinhaI18n.pick("This Album", "当前专辑"); }
    public static String scopeShortPlaylist() { return RinhaI18n.pick("This Playlist", "当前播放列表"); }
    public static String scopeShortPage() { return RinhaI18n.pick("Current View", "当前页面"); }

    // -------------------------------------------------------------------------
    // Module Hub Sheet
    // -------------------------------------------------------------------------

    public static String metricOffline() { return RinhaI18n.pick("Offline", "离线曲目"); }
    public static String metricExported() { return RinhaI18n.pick("Exported", "已导出"); }
    public static String metricPending() { return RinhaI18n.pick("Pending", "待导出"); }
    public static String hubNoCacheLine() {
        return RinhaI18n.pick("No exportable offline HLS caches detected yet", "暂未检测到可导出的离线 HLS 音频缓存");
    }
    public static String hubQualityMixLine(String mix, int total) {
        if (mix == null || mix.isEmpty()) {
            return RinhaI18n.pick(RinhaI18n.countTracks(total) + " ready to export", "共 " + total + " 首可导出曲目");
        }
        return RinhaI18n.pick("Formats: " + mix, "音质构成：" + mix);
    }
    public static String hubExportProgress(int idx, int total, String trackLabel) {
        String label = (trackLabel == null || trackLabel.isEmpty())
            ? exportingDefaultSubtitle()
            : trackLabel;
        return RinhaI18n.pick(
            "Exporting " + idx + "/" + Math.max(total, 1) + " · " + label,
            "导出进度 " + idx + "/" + Math.max(total, 1) + " · " + label
        );
    }
    public static String sectionCurrentConfig() { return RinhaI18n.pick("Configuration", "当前配置"); }
    public static String rowDownloadStrategy() { return RinhaI18n.pick("Download Quality", "下载音质策略"); }
    public static String rowExportDirectory() { return RinhaI18n.pick("Export Folder", "导出目录"); }
    public static String rowExportDirectorySub(String dirLabel, boolean organized) {
        return dirLabel + (organized
            ? RinhaI18n.pick(" · Artist / Album folders", " · 按艺人/专辑分目录")
            : RinhaI18n.pick(" · Flat folder", " · 平铺目录"));
    }
    public static String rowLyricsEmbed() { return RinhaI18n.pick("Lyrics", "歌词导出"); }
    public static String rowLanguage() { return RinhaI18n.pick("Language", "界面语言"); }
    public static String rowLanguageSub() { return RinhaI18n.pick("Tap to switch instantly", "点按即时切换"); }
    public static String sectionModuleStatus() { return RinhaI18n.pick("Module Health", "模块状态"); }
    public static String feedbackRescanning() {
        return RinhaI18n.pick("Rescanning Apple Music offline cache…", "正在重新扫描 Apple Music 离线缓存…");
    }
    public static String buttonCancelExport() { return RinhaI18n.pick("Cancel Export", "取消导出"); }
    public static String buttonCancellingExport() { return RinhaI18n.pick("Cancelling…", "正在取消…"); }
    public static String buttonExportAll(int total) {
        if (total > 0) {
            return RinhaI18n.pick("Export All (" + total + ")", "导出全部 (" + total + " 首)");
        }
        return RinhaI18n.pick("Export All M4A", "导出全部 M4A");
    }

    // -------------------------------------------------------------------------
    // Unified Settings Sheet
    // -------------------------------------------------------------------------

    public static String settingsSheetTitle() { return RinhaI18n.pick("Rinha Settings", "Rinha 设置"); }
    public static String settingsSheetSub(int total, int exported, String versionName) {
        return RinhaI18n.pick(
            total + " cached · " + exported + " exported · v" + versionName,
            "已发现 " + total + " 首缓存 · 已导出 " + exported + " 首 · v" + versionName
        );
    }
    public static String sectionDownloadQuality() { return RinhaI18n.pick("Download Quality", "下载音质"); }
    public static String sectionExportFiles() { return RinhaI18n.pick("Export & Files", "导出路径与文件"); }
    public static String labelSaveDirectory() { return RinhaI18n.pick("Destination Folder", "保存目录"); }
    public static String toggleOrganizeTitle() { return RinhaI18n.pick("Organize by Artist / Album", "按「艺人 / 专辑」分文件夹"); }
    public static String toggleOrganizeSub() {
        return RinhaI18n.pick(
            "Group tracks into Artist/Album subfolders instead of a flat folder",
            "关闭时平铺保存；开启后按艺人/专辑层级整理"
        );
    }
    public static String labelOutputPreview() { return RinhaI18n.pick("Output Path Preview", "输出路径示例"); }
    public static String toggleOverwriteTitle() { return RinhaI18n.pick("Overwrite Existing M4A", "覆盖已存在的 M4A 文件"); }
    public static String toggleOverwriteSub() {
        return RinhaI18n.pick(
            "When off, already exported tracks are skipped automatically",
            "关闭时自动跳过目标目录中已导出的曲目"
        );
    }
    public static String sectionLyricsEmbed() { return RinhaI18n.pick("Lyrics", "歌词导出"); }
    public static String labelLyricsEmbed() { return RinhaI18n.pick("Embed in M4A (©lyr)", "内嵌到 M4A (©lyr)"); }
    public static String labelLyricsFile() { return RinhaI18n.pick("Save Separate Lyrics File", "同时保存独立歌词文件"); }
    public static String toggleSyllableTitle() { return RinhaI18n.pick("Word-Synced Timestamps (ELRC)", "逐字时间轴 (增强 LRC)"); }
    public static String toggleSyllableSub() {
        return RinhaI18n.pick(
            "Emit <mm:ss.xx> per-word tags for Enhanced LRC players",
            "输出 <mm:ss.xx> 逐字时间戳，适合支持增强 LRC 的播放器"
        );
    }
    public static String toggleTranslationTitle() { return RinhaI18n.pick("Include Translation", "附带翻译歌词"); }
    public static String toggleTranslationSub() {
        return RinhaI18n.pick(
            "Append translated lines at matching timestamps when available",
            "离线歌词含翻译时按同时间戳追加译文行"
        );
    }
    public static String togglePronunciationTitle() { return RinhaI18n.pick("Include Romanization", "附带音译 / 罗马音"); }
    public static String togglePronunciationSub() {
        return RinhaI18n.pick(
            "Append transliterated / romanized lines when available",
            "离线歌词含音译时追加音译行"
        );
    }
    public static String lyricsFooter() {
        return RinhaI18n.pick(
            "Automatically decrypts Apple Music offline lyrics and applies Spatial Audio lyric offset for Dolby Atmos; falls back to library plaintext lyrics for uploaded tracks. Separate lyrics files are saved next to each exported M4A.",
            "自动解密 Apple Music 离线歌词，支持内嵌 M4A 与同目录另存独立歌词文件，杜比全景声自动应用空间音频歌词偏移；上传/匹配曲目回退曲库明文歌词。"
        );
    }
    public static String settingsLanguageFooter() {
        return RinhaI18n.pick(
            "Auto follows Apple Music's app language (Chinese for zh locales, English otherwise). Switching takes effect immediately.",
            "跟随系统会自动匹配 Apple Music 应用语言（中文环境显示简体中文，其余显示英文），切换后立即生效。"
        );
    }

    // -------------------------------------------------------------------------
    // Track Detail, Lyrics Preview & Overwrite Confirm Sheets
    // -------------------------------------------------------------------------

    public static String trackExportedFileLabel() { return RinhaI18n.pick("Exported File", "已导出文件"); }
    public static String trackTargetPathLabel() { return RinhaI18n.pick("Export Destination", "目标导出路径"); }
    public static String trackExportedDetail(double sizeMb) {
        return String.format(
            java.util.Locale.US,
            RinhaI18n.pick("%.2f MB · Lossless passthrough (tags, artwork & lyrics)", "%.2f MB · 原样音轨（含标签、封面与歌词）"),
            sizeMb
        );
    }
    public static String trackSourceSize(String formattedSize) {
        return RinhaI18n.pick("Source size: " + formattedSize, "源文件大小：" + formattedSize);
    }
    public static String trackAudioSpecLabel() { return RinhaI18n.pick("Audio Format", "音频规格"); }
    public static String trackLyricsHeader(String lyricsSummary) {
        return RinhaI18n.pick("Offline Lyrics · " + lyricsSummary, "离线歌词 · " + lyricsSummary);
    }
    public static String trackLyricsDecrypting() { return RinhaI18n.pick("Decrypting local lyrics…", "正在解密解析本地歌词…"); }
    public static String trackNoCachedLyrics() { return RinhaI18n.pick("No cached lyrics", "无本地缓存歌词"); }
    public static String chipPreviewLyrics() { return RinhaI18n.pick("Preview", "预览歌词"); }
    public static String buttonReExportOverwrite() { return RinhaI18n.pick("Re-export", "重新导出"); }
    public static String buttonExportNow() { return RinhaI18n.pick("Export M4A", "导出 M4A"); }

    public static String lyricsPreviewDefaultTitle() { return RinhaI18n.pick("Lyrics Preview", "歌词预览"); }

    public static String confirmAlreadyExportedTitle() { return RinhaI18n.pick("Already Exported", "曲目均已导出"); }
    public static String confirmAlreadyExportedMessage(String scopeLabel, int trackCount, String outputDirLabel) {
        if (RinhaI18n.isChinese()) {
            return "「" + scopeLabel + "」中的全部 " + trackCount + " 首曲目已存在于 " + outputDirLabel + "。是否重新导出并覆盖现有文件？";
        }
        String tracksStr = trackCount == 1 ? "The 1 track" : ("All " + trackCount + " tracks");
        return tracksStr + " in \"" + scopeLabel + "\" already exist in " + outputDirLabel + ". Re-export and overwrite?";
    }
    public static String buttonOverwriteReExport(int trackCount) {
        return RinhaI18n.pick("Overwrite (" + trackCount + ")", "覆盖重导 (" + trackCount + " 首)");
    }

    // -------------------------------------------------------------------------
    // Export Coordinator, Scanner, Exporter, Lyrics, Config Summaries
    // -------------------------------------------------------------------------

    public static String scanFailed(String reason) { return RinhaI18n.pick("Scan failed: " + reason, "扫描失败: " + reason); }
    public static String exportFailed(String reason) { return RinhaI18n.pick("Export failed: " + reason, "导出失败: " + reason); }
    public static String noExportableCacheFound() {
        return RinhaI18n.pick("No exportable audio cache files found", "未找到可导出的音频缓存文件");
    }
    public static String preparingDecryption() { return RinhaI18n.pick("Preparing decryption…", "正在准备解密…"); }
    public static String scanningCacheShort() { return RinhaI18n.pick("Scanning cache…", "正在扫描缓存…"); }
    public static String cancellingShort() { return RinhaI18n.pick("Cancelling…", "正在取消…"); }

    public static String exportSummaryLine(
        boolean cancelled,
        int exported,
        int lyricsEmbedded,
        int skipped,
        int errorCount,
        String firstErr,
        String dirLabel
    ) {
        return exportSummaryLine(cancelled, exported, lyricsEmbedded, 0, skipped, errorCount, firstErr, dirLabel);
    }

    public static String exportSummaryLine(
        boolean cancelled,
        int exported,
        int lyricsEmbedded,
        int lyricsFilesSaved,
        int skipped,
        int errorCount,
        String firstErr,
        String dirLabel
    ) {
        StringBuilder sb = new StringBuilder();
        if (RinhaI18n.isChinese()) {
            sb.append(cancelled ? "导出已取消：" : "导出完成：");
            sb.append("成功 ").append(exported).append(" 首");
            if (lyricsEmbedded > 0 && lyricsFilesSaved > 0) {
                sb.append("（含歌词 ").append(lyricsEmbedded).append(" 首，另存 ").append(lyricsFilesSaved).append(" 份）");
            } else if (lyricsEmbedded > 0) {
                sb.append("（含歌词 ").append(lyricsEmbedded).append(" 首）");
            } else if (lyricsFilesSaved > 0) {
                sb.append("（另存歌词 ").append(lyricsFilesSaved).append(" 份）");
            }
            if (skipped > 0) {
                sb.append("，跳过 ").append(skipped).append(" 首");
            }
            if (errorCount > 0) {
                sb.append("，失败 ").append(errorCount).append(" 首");
                if (firstErr != null && !firstErr.isEmpty()) {
                    String compact = firstErr.length() > 72 ? (firstErr.substring(0, 72) + "…") : firstErr;
                    sb.append("（").append(compact).append("）");
                }
            }
            sb.append(" · ").append(dirLabel);
            return sb.toString();
        }
        sb.append(cancelled ? "Export cancelled: " : "Export complete: ");
        sb.append(exported).append(" exported");
        if (lyricsEmbedded > 0 && lyricsFilesSaved > 0) {
            sb.append(" (").append(lyricsEmbedded).append(" with lyrics, ")
                .append(lyricsFilesSaved).append(" saved)");
        } else if (lyricsEmbedded > 0) {
            sb.append(" (").append(lyricsEmbedded).append(" with lyrics)");
        } else if (lyricsFilesSaved > 0) {
            sb.append(" (").append(lyricsFilesSaved)
                .append(lyricsFilesSaved == 1 ? " lyrics file)" : " lyrics files)");
        }
        if (skipped > 0) {
            sb.append(", ").append(skipped).append(" skipped");
        }
        if (errorCount > 0) {
            sb.append(", ").append(errorCount).append(" failed");
            if (firstErr != null && !firstErr.isEmpty()) {
                String compact = firstErr.length() > 72 ? (firstErr.substring(0, 72) + "…") : firstErr;
                sb.append(" (").append(compact).append(")");
            }
        }
        sb.append(" · ").append(dirLabel);
        return sb.toString();
    }

    public static String scannerUnavailable(String dir) {
        return RinhaI18n.pick(
            "Unable to read HLS cache directory: " + dir + "\nPlease download at least one song in Apple Music first.",
            "无法读取 HLS 目录: " + dir + "\n请先在 Apple Music 中下载至少一首歌曲。"
        );
    }
    public static String scannerSummary(String maskedId, String rootPath, int totalFiles, int mediaCount, int exportable, int lyricsCount) {
        if (RinhaI18n.isChinese()) {
            return "android_id: " + maskedId
                + "\n扫描目录: " + rootPath
                + "\n扫描文件: " + totalFiles
                + " | 媒体: " + mediaCount
                + " | 可导出: " + exportable
                + " | 离线歌词: " + lyricsCount;
        }
        return "android_id: " + maskedId
            + "\nDirectory: " + rootPath
            + "\nFiles: " + totalFiles
            + " | Media: " + mediaCount
            + " | Exportable: " + exportable
            + " | Lyrics: " + lyricsCount;
    }
    public static String scannerReadFailed() { return RinhaI18n.pick("read failed", "读取失败"); }
    public static String scannerIdLoaded(int len) { return RinhaI18n.pick("loaded (" + len + " chars)", "已读取 (" + len + " chars)"); }

    public static String errNoDownloadedTracks() { return RinhaI18n.pick("No downloaded tracks to export", "没有可导出的已下载曲目"); }
    public static String errMissingAndroidId() {
        return RinhaI18n.pick(
            "Could not read device identifier from ams_stable_identifier_prefs.xml",
            "未能从 ams_stable_identifier_prefs.xml 读取设备标识"
        );
    }
    public static String errMediaStoreCreate(String path) { return RinhaI18n.pick("MediaStore failed to create file: " + path, "MediaStore 无法创建文件: " + path); }
    public static String errMediaStoreFd() { return RinhaI18n.pick("MediaStore failed to open file descriptor", "MediaStore 无法打开文件描述符"); }
    public static String errMediaStoreStream() { return RinhaI18n.pick("MediaStore failed to open output stream", "MediaStore 无法打开输出流"); }
    public static String errJniNoResult() { return RinhaI18n.pick("rinha JNI returned no result", "rinha JNI 未返回结果"); }
    public static String errEmptyExport() { return RinhaI18n.pick("Exported file is empty", "导出结果为空"); }
    public static String errCreateDir(String path) { return RinhaI18n.pick("Failed to create export folder: " + path, "无法创建导出目录: " + path); }
    public static String errOverwriteFile(String name) { return RinhaI18n.pick("Failed to overwrite existing file: " + name, "无法覆盖已有文件: " + name); }
    public static String errWriteTargetFile(String name) { return RinhaI18n.pick("Failed to finalize target file: " + name, "无法写入目标文件: " + name); }

    public static String lyricsTimingWord() { return RinhaI18n.pick("Word-Synced", "逐字歌词"); }
    public static String lyricsTimingLine() { return RinhaI18n.pick("Line-Synced", "逐行歌词"); }
    public static String lyricsTimingPlain() { return RinhaI18n.pick("Plain Lyrics", "纯文本歌词"); }
    public static String lyricsHasTranslation() { return RinhaI18n.pick(" · Translation", " · 含翻译"); }
    public static String lyricsHasPronunciation() { return RinhaI18n.pick(" · Romanization", " · 含音译"); }
    public static String lyricsOfflinePrefix() { return RinhaI18n.pick("Offline ", "离线"); }
    public static String lyricsSpatialOffset() { return RinhaI18n.pick(" · Spatial Offset", " · 空间偏移"); }
    public static String lyricsDbLrc() { return RinhaI18n.pick("Library LRC Lyrics", "曲库明文 LRC 歌词"); }
    public static String lyricsDbPlain() { return RinhaI18n.pick("Library Plain Lyrics", "曲库明文歌词"); }

    public static String configLyricsOff() { return RinhaI18n.pick("Off", "不嵌入歌词"); }
    public static String configLyricsTtml() { return RinhaI18n.pick("Raw TTML", "TTML 原文"); }
    public static String configLyricsLrc(boolean syllable, boolean translation, boolean pronunciation) {
        StringBuilder sb = new StringBuilder(
            syllable ? RinhaI18n.pick("Word LRC", "逐字 LRC") : RinhaI18n.pick("Line LRC", "逐行 LRC")
        );
        if (translation) {
            sb.append(RinhaI18n.pick(" + Translation", " + 翻译"));
        }
        if (pronunciation) {
            sb.append(RinhaI18n.pick(" + Romanization", " + 音译"));
        }
        return sb.toString();
    }

    public static String configLyricsSummary(
        LyricsEmbedMode embedMode,
        LyricsFileMode fileMode,
        boolean syllable,
        boolean translation,
        boolean pronunciation
    ) {
        LyricsEmbedMode effectiveEmbed = embedMode == null ? LyricsEmbedMode.LRC : embedMode;
        LyricsFileMode effectiveFile = fileMode == null ? LyricsFileMode.OFF : fileMode;
        if (!effectiveFile.isEnabled()) {
            if (effectiveEmbed == LyricsEmbedMode.OFF) {
                return configLyricsOff();
            }
            if (effectiveEmbed == LyricsEmbedMode.TTML) {
                return configLyricsTtml();
            }
            return configLyricsLrc(syllable, translation, pronunciation);
        }
        String saveTag = RinhaI18n.pick("Save " + effectiveFile.extension, "另存 " + effectiveFile.extension);
        if (effectiveEmbed == LyricsEmbedMode.OFF) {
            if (effectiveFile == LyricsFileMode.LRC) {
                String lrcSpec = configLyricsLrc(syllable, translation, pronunciation);
                return RinhaI18n.pick("Save .lrc (" + lrcSpec + ")", "仅另存 .lrc（" + lrcSpec + "）");
            }
            return RinhaI18n.pick("Save .ttml only", "仅另存 .ttml");
        }
        String embedPart = effectiveEmbed == LyricsEmbedMode.TTML
            ? configLyricsTtml()
            : configLyricsLrc(syllable, translation, pronunciation);
        return embedPart + " · " + saveTag;
    }
    public static String configQualityAskSummary(String lastShortLabel) {
        return RinhaI18n.pick(
            "Ask on download (Last: " + lastShortLabel + ")",
            "下载时询问音质（上次：" + lastShortLabel + "）"
        );
    }
    public static String configQualityFollowSummary() {
        return RinhaI18n.pick("Fixed: Follow Apple Music", "固定音质：跟随原生设置");
    }
    public static String configQualityFixedSummary(String shortLabel) {
        return RinhaI18n.pick("Fixed: " + shortLabel, "固定音质：" + shortLabel);
    }

    // -------------------------------------------------------------------------
    // About Sheet & Open Source License
    // -------------------------------------------------------------------------

    public static String aboutTitle() { return RinhaI18n.pick("About", "关于"); }
    public static String aboutEntryTitle() { return RinhaI18n.pick("About Rinha", "关于 Rinha"); }
    public static String aboutEntrySub() {
        return RinhaI18n.pick("Source code, Telegram community & MIT license", "源代码、Telegram 群组与开源许可证");
    }
    public static String aboutTagline() {
        return RinhaI18n.pick(
            "Pure-Rust lossless audio & offline library companion for Apple Music.",
            "基于纯 Rust 内核的 Apple Music 无损音质与离线曲库增强模块。"
        );
    }
    public static String aboutBuildBadge(String versionName, long versionCode) {
        return "v" + versionName + " · Build " + versionCode;
    }
    public static String a11yCopyBuildInfo() {
        return RinhaI18n.pick("Copy version and build information", "复制版本与构建信息");
    }
    public static String aboutBuildInfoCopied() {
        return RinhaI18n.pick("Build info copied", "已复制版本信息");
    }
    public static String aboutLinkCopied(String url) {
        return RinhaI18n.pick("Link copied: " + url, "已复制链接：" + url);
    }

    public static String sectionCommunityAndCode() {
        return RinhaI18n.pick("Links & Community", "代码与社区");
    }
    public static String aboutSourceCodeTitle() { return RinhaI18n.pick("Source Code", "源代码"); }
    public static String aboutTelegramTitle() { return RinhaI18n.pick("Telegram Group", "Telegram 群组"); }
    public static String aboutUpstreamTitle() { return RinhaI18n.pick("Upstream Core", "上游核心项目"); }
    public static String aboutUpstreamSub() {
        return RinhaI18n.pick("SyngUp/Rinha · FairPlay key derivation", "SyngUp/Rinha · FairPlay 密钥派生算法");
    }

    public static String sectionLegalAndCredits() {
        return RinhaI18n.pick("License & Credits", "许可与致谢");
    }
    public static String aboutLicenseTitle() { return RinhaI18n.pick("Open Source License", "开源许可证"); }
    public static String aboutLicenseSub() {
        return RinhaI18n.pick("Permissive open-source terms", "查看完整 MIT 开源许可全文");
    }
    public static String aboutPrivacyTitle() { return RinhaI18n.pick("Local & Offline", "本地离线处理"); }
    public static String aboutPrivacySub() {
        return RinhaI18n.pick("Zero telemetry, zero network requests", "零遥测、零网络请求，只读访问离线缓存");
    }
    public static String aboutOfflineBadge() { return RinhaI18n.pick("Offline", "纯离线"); }
    public static String aboutCreditsTitle() { return RinhaI18n.pick("Credits", "致谢"); }
    public static String aboutCreditsSub() {
        return RinhaI18n.pick(
            "SyngUp! · WorldObservationLog · Named after Kaya Rinha",
            "SyngUp! · WorldObservationLog · 命名源自贺阳燐羽（Kaya Rinha）"
        );
    }
    public static String aboutFooterNote() {
        return RinhaI18n.pick(
            "For personal offline backup of authorized content and technical interoperability research. All audio decryption runs locally on device.",
            "仅供技术研究与合法授权内容的个人离线备份使用。所有解密与转封装均在设备本地完成。"
        );
    }

    public static String licensePageTitle() { return RinhaI18n.pick("MIT License", "MIT 开源许可证"); }
    public static String licensePageSub() {
        return RinhaI18n.pick("Rinha for Android · SyngUp!", "Rinha for Android · SyngUp! 开源许可");
    }
    public static String buttonCopyLicense() { return RinhaI18n.pick("Copy License", "复制许可全文"); }
    public static String licenseCopied() { return RinhaI18n.pick("License text copied", "已复制许可证全文"); }
}
