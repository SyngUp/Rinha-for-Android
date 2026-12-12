package dev.rinha.android;

import dev.rinha.android.i18n.AppLanguage;
import dev.rinha.android.i18n.RinhaI18n;
import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.lyrics.LyricsCrypto;
import dev.rinha.android.lyrics.LyricsResolver;
import dev.rinha.android.lyrics.TtmlLyricsParser;
import dev.rinha.android.model.AudioFormatInfo;
import dev.rinha.android.model.DownloadQualityPreset;
import dev.rinha.android.model.HlsManifestInspector;
import dev.rinha.android.model.HlsVariantSelector;
import dev.rinha.android.model.LyricsEmbedMode;
import dev.rinha.android.model.LyricsFileMode;
import dev.rinha.android.model.TrackEntry;
import dev.rinha.android.model.TrackMetadata;
import dev.rinha.android.ui.AppleMusicTheme;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Zero-dependency JVM self-test suite for plugin naming, fMP4 audio format probing,
 * HLS download variant selection, offline lyrics decryption, and TTML-to-LRC conversion.
 */
public final class ModuleLogicSelfTest {
    public static void main(String[] args) throws Exception {
        testFlatNaming();
        testOrganizedNaming();
        testPreviewPaths();
        testContainerProbingSynthetic();
        testFilenameHeuristics();
        testQualityMixSummary();
        testHlsVariantSelection();
        testHlsManifestInspector();
        testLyricsCryptoAndAccountParsing();
        testTtmlToLrcConversion();
        testLyricsResolverEndToEnd();
        testNativeResultBytesParsing();
        testLocalizationEnAndZh();
        testUiThemeContrastAa();
        testRealSampleIfPresent();
        System.out.println("ModuleLogicSelfTest: ALL PASSED");
    }

    private static void testNativeResultBytesParsing() {
        assertEq(36276831L, NativeRinha.parseExportedBytes("entries=2 samples=3450 bytes=36276831 mode=fd ms=42"), "parse fd bytes");
        assertEq(12345L, NativeRinha.parseExportedBytes("entries=1 samples=10 bytes=12345"), "parse legacy bytes");
        assertEq(0L, NativeRinha.parseExportedBytes("error: failed"), "parse error returns 0");
        assertEq(0L, NativeRinha.parseExportedBytes(null), "parse null returns 0");
    }

    private static void testFlatNaming() {
        TrackMetadata singleDisc = meta("月冷", "宫阁", "", "专辑", 2, 10, 1, 1);
        assertEq("1-02. 月冷 - 宫阁", singleDisc.outputBaseName("fallback.mp4"), "flat 1-02");

        TrackMetadata zeroDisc = meta("月冷", "宫阁", "", "专辑", 1, 10, 0, 0);
        assertEq("1-01. 月冷 - 宫阁", zeroDisc.outputBaseName("fallback.mp4"), "flat default disc=1");

        TrackMetadata disc2 = meta("Intro", "Artist", "", "Album", 11, 15, 2, 2);
        assertEq("2-11. Intro - Artist", disc2.outputBaseName("fallback.mp4"), "flat disc 2");

        TrackMetadata albumArtistFallback = meta("Song", "", "Album Artist", "Album", 3, 8, 1, 1);
        assertEq("1-03. Song - Album Artist", albumArtistFallback.outputBaseName("fallback.mp4"), "albumArtist fallback");

        TrackMetadata noTrackNum = meta("Bonus", "Artist", "", "Album", 0, 0, 0, 0);
        assertEq("Bonus - Artist", noTrackNum.outputBaseName("fallback.mp4"), "no track number");

        TrackMetadata illegalChars = meta("A:B/C?", "Art*ist", "", "Alb/um", 5, 10, 1, 1);
        assertEq("1-05. A_B_C_ - Art_ist", illegalChars.outputBaseName("fallback.mp4"), "sanitize illegal chars");
    }

    private static void testOrganizedNaming() {
        TrackMetadata singleDisc = meta("月冷", "宫阁", "宫阁", "专辑A", 2, 10, 1, 1);
        assertEq("02. 月冷", singleDisc.organizedTrackFileName("fallback.mp4"), "organized single disc");

        TrackMetadata multiDisc = meta("月冷", "宫阁", "宫阁", "专辑A", 2, 10, 2, 2);
        assertEq("2-02. 月冷", multiDisc.organizedTrackFileName("fallback.mp4"), "organized multi disc");
    }

    private static void testPreviewPaths() {
        TrackMetadata m = meta("月冷", "宫阁", "宫阁", "专辑A", 2, 10, 1, 1);
        assertEq(
            "Music/Rinha/1-02. 月冷 - 宫阁.m4a",
            m.previewPath("Music/Rinha", false, "x.mp4"),
            "preview flat"
        );
        assertEq(
            "Music/Rinha/宫阁/专辑A/02. 月冷.m4a",
            m.previewPath("Music/Rinha", true, "x.mp4"),
            "preview folder"
        );
        assertEq(
            "Music/Rinha/1-02. 月冷 - 宫阁.m4a\nMusic/Rinha/1-02. 月冷 - 宫阁.lrc",
            m.previewPath("Music/Rinha", false, "x.mp4", LyricsFileMode.LRC),
            "preview flat with .lrc sidecar"
        );
        assertEq(
            "Music/Rinha/宫阁/专辑A/02. 月冷.m4a\nMusic/Rinha/宫阁/专辑A/02. 月冷.ttml",
            m.previewPath("Music/Rinha", true, "x.mp4", LyricsFileMode.TTML),
            "preview folder with .ttml sidecar"
        );
        File m4a = m.resolveOutputFile(new File("/sdcard/Music/Rinha"), "x.mp4", false);
        assertEq(
            "1-02. 月冷 - 宫阁.lrc",
            TrackMetadata.resolveSidecarLyricsFile(m4a, LyricsFileMode.LRC).getName(),
            "sidecar .lrc filename"
        );
        assertEq(
            "1-02. 月冷 - 宫阁.ttml",
            TrackMetadata.resolveSidecarLyricsFile(m4a, LyricsFileMode.TTML).getName(),
            "sidecar .ttml filename"
        );
        if (TrackMetadata.resolveSidecarLyricsFile(m4a, LyricsFileMode.OFF) != null) {
            throw new AssertionError("OFF sidecar mode must resolve to null");
        }
    }

    private static void testContainerProbingSynthetic() throws Exception {
        // 1. Encrypted ALAC 16-bit / 44.1 kHz (verify live language switching on same instance!)
        byte[] alac16 = buildSyntheticEncryptedFmp4("alac", 44100, buildAlacBox(16, 2, 44100));
        AudioFormatInfo info16 = AudioFormatInfo.probeBytes(alac16, "random_name.mp4");
        RinhaI18n.setConfiguredLanguage(AppLanguage.CHINESE);
        assertEq("ALAC 无损", info16.shortLabel(), "alac 16 short zh");
        assertEq("ALAC 16/44.1kHz", info16.compactBadge(), "alac 16 compact zh");
        assertEq("ALAC 无损 · 16-bit / 44.1 kHz", info16.detailLabel(), "alac 16 detail zh");
        RinhaI18n.setConfiguredLanguage(AppLanguage.ENGLISH);
        assertEq("ALAC Lossless", info16.shortLabel(), "alac 16 short en");
        assertEq("ALAC 16/44.1kHz", info16.compactBadge(), "alac 16 compact en");
        assertEq("ALAC Lossless · 16-bit / 44.1 kHz", info16.detailLabel(), "alac 16 detail en");
        assertEq(16, info16.bitDepth, "alac 16 bits");
        assertEq(44100, info16.sampleRate, "alac 16 sr");

        // 2. Encrypted Hi-Res ALAC 24-bit / 96 kHz
        byte[] alacHiRes = buildSyntheticEncryptedFmp4("alac", 48000, buildAlacBox(24, 2, 96000));
        AudioFormatInfo infoHiRes = AudioFormatInfo.probeBytes(alacHiRes, "random_name.mp4");
        assertEq("Hi-Res ALAC", infoHiRes.shortLabel(), "hires short");
        assertEq("Hi-Res 24/96kHz", infoHiRes.compactBadge(), "hires compact");
        assertEq("Hi-Res ALAC · 24-bit / 96 kHz", infoHiRes.detailLabel(), "hires detail");
        assertEq(AudioFormatInfo.CATEGORY_HIRES_ALAC, infoHiRes.category, "hires category");

        // 3. Encrypted Dolby Atmos (ec-3 + dec3 with JOC)
        byte[] dec3Joc = box("dec3", new byte[] {0x00, 0x00, 0x00, 0x00, 0x00, 0x01, 0x10});
        byte[] atmos = buildSyntheticEncryptedFmp4("ec-3", 48000, dec3Joc);
        AudioFormatInfo infoAtmos = AudioFormatInfo.probeBytes(atmos, "track_unknown.mp4");
        RinhaI18n.setConfiguredLanguage(AppLanguage.CHINESE);
        assertEq("杜比全景声", infoAtmos.shortLabel(), "atmos short zh");
        assertEq("杜比全景声", infoAtmos.compactBadge(), "atmos compact zh");
        assertEq("杜比全景声 · E-AC-3 JOC · 48 kHz", infoAtmos.detailLabel(), "atmos detail zh");
        RinhaI18n.setConfiguredLanguage(AppLanguage.ENGLISH);
        assertEq("Dolby Atmos", infoAtmos.shortLabel(), "atmos short en");
        assertEq("Dolby Atmos", infoAtmos.compactBadge(), "atmos compact en");
        assertEq("Dolby Atmos · E-AC-3 JOC · 48 kHz", infoAtmos.detailLabel(), "atmos detail en");
        assertEq(AudioFormatInfo.CATEGORY_ATMOS, infoAtmos.category, "atmos category");

        // 4. Encrypted AAC (mp4a 44.1 kHz)
        byte[] aac = buildSyntheticEncryptedFmp4("mp4a", 44100, new byte[0]);
        AudioFormatInfo infoAac = AudioFormatInfo.probeBytes(aac, "track_unknown.mp4");
        assertEq("AAC", infoAac.shortLabel(), "aac short");
        assertEq("AAC · 44.1 kHz", infoAac.detailLabel(), "aac detail");
        assertEq(AudioFormatInfo.CATEGORY_AAC, infoAac.category, "aac category");

        RinhaI18n.setConfiguredLanguage(AppLanguage.SYSTEM);
    }

    private static void testFilenameHeuristics() {
        RinhaI18n.setConfiguredLanguage(AppLanguage.CHINESE);
        assertEq("杜比全景声", AudioFormatInfo.fromFileName("P1_A2_ec-3_joc.mp4").shortLabel(), "fn ec-3 zh");
        assertEq("HE-AAC", AudioFormatInfo.fromFileName("P1_A2_aach_64.mp4").shortLabel(), "fn he-aac zh");
        assertEq("AAC", AudioFormatInfo.fromFileName("P1_A2_gr256_aac.mp4").shortLabel(), "fn aac zh");
        assertEq("M4A 音频", AudioFormatInfo.fromFileName("opaque_file.mp4").shortLabel(), "fn fallback zh");

        RinhaI18n.setConfiguredLanguage(AppLanguage.ENGLISH);
        assertEq("Dolby Atmos", AudioFormatInfo.fromFileName("P1_A2_ec-3_joc.mp4").shortLabel(), "fn ec-3 en");
        assertEq("M4A Audio", AudioFormatInfo.fromFileName("opaque_file.mp4").shortLabel(), "fn fallback en");

        RinhaI18n.setConfiguredLanguage(AppLanguage.SYSTEM);
    }

    private static void testQualityMixSummary() {
        TrackEntry t1 = new TrackEntry(new File("a_gr4608_alac.mp4"), new File("k"), TrackMetadata.EMPTY);
        TrackEntry t2 = new TrackEntry(new File("b_gr1411_alac.mp4"), new File("k"), TrackMetadata.EMPTY);
        TrackEntry t3 = new TrackEntry(new File("c_atmos_ec3.mp4"), new File("k"), TrackMetadata.EMPTY);
        TrackEntry t4 = new TrackEntry(new File("d_gr256_aac.mp4"), new File("k"), TrackMetadata.EMPTY);
        List<TrackEntry> mixTracks = Arrays.asList(t1, t2, t3, t4);

        AudioFormatInfo.QualityCounts counts = AudioFormatInfo.countByCategory(mixTracks);
        assertEq(4, counts.total, "quality counts total");
        assertEq(1, counts.hiRes, "quality counts hiRes");
        assertEq(1, counts.alac, "quality counts alac");
        assertEq(1, counts.atmos, "quality counts atmos");
        assertEq(1, counts.aac, "quality counts aac");

        RinhaI18n.setConfiguredLanguage(AppLanguage.CHINESE);
        assertEq(
            "1 Hi-Res · 1 ALAC · 1 全景声 · 1 AAC",
            AudioFormatInfo.formatQualityMix(mixTracks),
            "quality mix zh"
        );
        RinhaI18n.setConfiguredLanguage(AppLanguage.ENGLISH);
        assertEq(
            "1 Hi-Res · 1 ALAC · 1 Atmos · 1 AAC",
            AudioFormatInfo.formatQualityMix(mixTracks),
            "quality mix en"
        );
        RinhaI18n.setConfiguredLanguage(AppLanguage.SYSTEM);
    }

    private static void testHlsVariantSelection() {
        List<HlsVariantSelector.VariantCandidate<String>> fullCatalog = Arrays.asList(
            new HlsVariantSelector.VariantCandidate<>("he_aac_64", "audio-stereo-64", "mp4a.40.5", 64000, 44100),
            new HlsVariantSelector.VariantCandidate<>("aac_128", "audio-stereo-128", "mp4a.40.2", 128000, 44100),
            new HlsVariantSelector.VariantCandidate<>("aac_256", "audio-stereo-256", "mp4a.40.2", 256000, 44100),
            new HlsVariantSelector.VariantCandidate<>("aac_256_binaural", "audio-binaural-256", "mp4a.40.2", 320000, 48000),
            new HlsVariantSelector.VariantCandidate<>("aac_256_downmix", "audio-downmix-256", "mp4a.40.2", 320000, 48000),
            new HlsVariantSelector.VariantCandidate<>("alac_44", "audio-alac-stereo-44100-16", "alac", 900000, 44100),
            new HlsVariantSelector.VariantCandidate<>("alac_48", "audio-alac-stereo-48000-24", "alac", 1800000, 48000),
            new HlsVariantSelector.VariantCandidate<>("alac_96", "audio-alac-stereo-96000-24", "alac", 3400000, 96000),
            new HlsVariantSelector.VariantCandidate<>("alac_192", "audio-alac-stereo-192000-24", "alac", 6400000, 192000),
            new HlsVariantSelector.VariantCandidate<>("atmos_448", "audio-atmos-2448", "ec+3", 448000, 48000),
            new HlsVariantSelector.VariantCandidate<>("atmos_768", "audio-atmos-2768", "ec+3", 768000, 48000)
        );

        // 1. Dolby Atmos picks highest bitrate ec+3 JOC
        HlsVariantSelector.SelectionResult<String> atmos = HlsVariantSelector.select(
            DownloadQualityPreset.DOLBY_ATMOS, DownloadQualityPreset.LOSSLESS, fullCatalog
        );
        assertEq("atmos_768", atmos.chosen.key, "atmos picks 768k ec+3");
        assertEq(HlsVariantSelector.AUDIO_QUALITY_DOLBY_ATMOS, atmos.audioQualityCode, "atmos code 4");
        assertEq(false, atmos.fellBackFromAtmos, "atmos no fallback");

        // 2. Hi-Res Lossless picks highest sampleRate ALAC >48kHz
        HlsVariantSelector.SelectionResult<String> hiRes = HlsVariantSelector.select(
            DownloadQualityPreset.HI_RES_LOSSLESS, DownloadQualityPreset.LOSSLESS, fullCatalog
        );
        assertEq("alac_192", hiRes.chosen.key, "hires picks 192kHz");
        assertEq(HlsVariantSelector.AUDIO_QUALITY_HI_RES_LOSSLESS, hiRes.audioQualityCode, "hires code 3");

        // 3. Lossless picks max sampleRate <=48kHz (excludes 96/192kHz)
        HlsVariantSelector.SelectionResult<String> lossless = HlsVariantSelector.select(
            DownloadQualityPreset.LOSSLESS, DownloadQualityPreset.LOSSLESS, fullCatalog
        );
        assertEq("alac_48", lossless.chosen.key, "lossless picks 48kHz");
        assertEq(HlsVariantSelector.AUDIO_QUALITY_LOSSLESS, lossless.audioQualityCode, "lossless code 2");

        // 4. High Quality AAC picks 256k stereo, excluding higher-bitrate binaural/downmix
        HlsVariantSelector.SelectionResult<String> aac = HlsVariantSelector.select(
            DownloadQualityPreset.HIGH_QUALITY, DownloadQualityPreset.LOSSLESS, fullCatalog
        );
        assertEq("aac_256", aac.chosen.key, "aac excludes binaural/downmix");
        assertEq(HlsVariantSelector.AUDIO_QUALITY_HIGH_QUALITY, aac.audioQualityCode, "aac code 1");

        // 5. High Efficiency picks HE-AAC 64k
        HlsVariantSelector.SelectionResult<String> heAac = HlsVariantSelector.select(
            DownloadQualityPreset.HIGH_EFFICIENCY, DownloadQualityPreset.LOSSLESS, fullCatalog
        );
        assertEq("he_aac_64", heAac.chosen.key, "he-aac picks mp4a.40.5");
        assertEq(HlsVariantSelector.AUDIO_QUALITY_HIGH_EFFICIENCY, heAac.audioQualityCode, "he-aac code 0");

        // 6. FOLLOW_APP returns null (hands-off)
        HlsVariantSelector.SelectionResult<String> follow = HlsVariantSelector.select(
            DownloadQualityPreset.FOLLOW_APP, DownloadQualityPreset.LOSSLESS, fullCatalog
        );
        if (follow != null) {
            throw new AssertionError("FOLLOW_APP should return null");
        }

        // 7. Dolby Atmos fallback when track has NO Atmos
        List<HlsVariantSelector.VariantCandidate<String>> noAtmos = Arrays.asList(
            new HlsVariantSelector.VariantCandidate<>("aac_256", "audio-stereo-256", "mp4a.40.2", 256000, 44100),
            new HlsVariantSelector.VariantCandidate<>("alac_48", "audio-alac-48", "alac", 1800000, 48000),
            new HlsVariantSelector.VariantCandidate<>("alac_96", "audio-alac-96", "alac", 3400000, 96000)
        );
        HlsVariantSelector.SelectionResult<String> fbHiRes = HlsVariantSelector.select(
            DownloadQualityPreset.DOLBY_ATMOS, DownloadQualityPreset.HI_RES_LOSSLESS, noAtmos
        );
        assertEq("alac_96", fbHiRes.chosen.key, "atmos fallback -> Hi-Res");
        assertEq(true, fbHiRes.fellBackFromAtmos, "atmos fallback flag true");

        HlsVariantSelector.SelectionResult<String> fbLossless = HlsVariantSelector.select(
            DownloadQualityPreset.DOLBY_ATMOS, DownloadQualityPreset.LOSSLESS, noAtmos
        );
        assertEq("alac_48", fbLossless.chosen.key, "atmos fallback -> Lossless");
        assertEq(true, fbLossless.fellBackFromAtmos, "atmos fallback lossless flag");

        HlsVariantSelector.SelectionResult<String> fbAac = HlsVariantSelector.select(
            DownloadQualityPreset.DOLBY_ATMOS, DownloadQualityPreset.HIGH_QUALITY, noAtmos
        );
        assertEq("aac_256", fbAac.chosen.key, "atmos fallback -> AAC");
        assertEq(true, fbAac.fellBackFromAtmos, "atmos fallback aac flag");

        // 8. Preset ID parsing & fallback cycle
        assertEq(DownloadQualityPreset.DOLBY_ATMOS, DownloadQualityPreset.fromId("dolby_atmos", DownloadQualityPreset.LOSSLESS), "preset fromId");
        assertEq(DownloadQualityPreset.LOSSLESS, DownloadQualityPreset.HI_RES_LOSSLESS.nextAtmosFallback(), "cycle hires->lossless");
        assertEq(DownloadQualityPreset.HIGH_QUALITY, DownloadQualityPreset.LOSSLESS.nextAtmosFallback(), "cycle lossless->aac");
        assertEq(DownloadQualityPreset.HI_RES_LOSSLESS, DownloadQualityPreset.HIGH_QUALITY.nextAtmosFallback(), "cycle aac->hires");
    }

    private static void testHlsManifestInspector() throws Exception {
        String fairPlayOnly = "#EXTM3U\n"
            + "#EXT-X-SESSION-KEY:METHOD=SAMPLE-AES,URI=\"skd://itunes.apple.com/P1262985903/s1/e1\","
            + "KEYFORMAT=\"com.apple.streamingkeydelivery\",KEYFORMATVERSIONS=\"1\"\n"
            + "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"audio-alac-stereo-96000-24\",URI=\"gr4608_alac.m3u8\"\n";
        assertEq(false, HlsManifestInspector.containsMultiDrmKeyFormat(fairPlayOnly), "fairplay-only not multi-drm");
        assertEq(true, HlsManifestInspector.isFairPlayOnlyManifest(fairPlayOnly), "fairplay-only detected");

        String multiDrmEnhancedHls = "#EXTM3U\n"
            + "#EXT-X-SESSION-KEY:METHOD=SAMPLE-AES,URI=\"skd://itunes.apple.com/P1262985901/s1/e1\","
            + "KEYFORMAT=\"com.apple.streamingkeydelivery\",KEYFORMATVERSIONS=\"1\"\n"
            + "#EXT-X-SESSION-KEY:METHOD=SAMPLE-AES-CTR,URI=\"data:text/plain;base64,AAA\","
            + "KEYFORMAT=\"com.microsoft.playready\",KEYFORMATVERSIONS=\"1\"\n"
            + "#EXT-X-SESSION-KEY:METHOD=SAMPLE-AES-CTR,URI=\"data:text/plain;base64,BBB\","
            + "KEYFORMAT=\"urn:uuid:edef8ba9-79d6-4ace-a3c8-27dcd51d21ed\",KEYFORMATVERSIONS=\"1\"\n"
            + "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"audio-alac-stereo-48000-24\",URI=\"gr2304_alac.m3u8\"\n";
        assertEq(true, HlsManifestInspector.containsMultiDrmKeyFormat(multiDrmEnhancedHls), "3-drm detected");
        assertEq(false, HlsManifestInspector.isFairPlayOnlyManifest(multiDrmEnhancedHls), "3-drm not fairplay-only");

        String widevineUpper = "#EXT-X-SESSION-KEY:KEYFORMAT=\"urn:uuid:EDEF8BA9-79D6-4ACE-A3C8-27DCD51D21ED\"";
        assertEq(true, HlsManifestInspector.containsMultiDrmKeyFormat(widevineUpper), "widevine case-insensitive");

        String playReadyMixed = "#EXT-X-SESSION-KEY:KEYFORMAT=\"Com.Microsoft.PlayReady\"";
        assertEq(true, HlsManifestInspector.containsMultiDrmKeyFormat(playReadyMixed), "playready case-insensitive");

        assertEq(false, HlsManifestInspector.containsMultiDrmKeyFormat(null), "null manifest safe");
        assertEq(false, HlsManifestInspector.containsMultiDrmKeyFormat(""), "empty manifest safe");
        assertEq(false, HlsManifestInspector.isDegradedMultiDrmManifest(null), "null file safe");
        assertEq(false, HlsManifestInspector.isDegradedMultiDrmManifest(new File("nonexistent_rinha.m3u8")), "missing file safe");

        File tmpMulti = File.createTempFile("rinha_multi_", ".m3u8");
        File tmpFairPlay = File.createTempFile("rinha_fp_", ".m3u8");
        try {
            try (FileOutputStream out = new FileOutputStream(tmpMulti)) {
                out.write(multiDrmEnhancedHls.getBytes(StandardCharsets.UTF_8));
            }
            try (FileOutputStream out = new FileOutputStream(tmpFairPlay)) {
                out.write(fairPlayOnly.getBytes(StandardCharsets.UTF_8));
            }
            assertEq(true, HlsManifestInspector.isDegradedMultiDrmManifest(tmpMulti), "disk 3-drm detected");
            assertEq(false, HlsManifestInspector.isDegradedMultiDrmManifest(tmpFairPlay), "disk fairplay-only clean");
        } finally {
            tmpMulti.delete();
            tmpFairPlay.delete();
        }
    }

    private static void testLyricsCryptoAndAccountParsing() throws Exception {
        // 1. Key derivation must be first 16 ASCII bytes of lowercase SHA-256 hex("123456789")
        // SHA-256("123456789") = 15e2b0d3c33891ebb0f1ef609ec419420c20e320ce94c65fbc8c3312448eb225
        byte[] key = LyricsCrypto.deriveAesKey("123456789");
        assertEq("15e2b0d3c33891eb", new String(key, StandardCharsets.UTF_8), "aes key first 16 ascii hex chars");

        // 2. Round-trip encrypt / decrypt with trailing newline
        String sampleJson = "{\"_type\":\"syllable-lyrics\",\"attributes\":{\"ttmlLocalizations\":\"<tt xml:lang=\\\"en\\\">hello\\nworld \\u4f60\\u597d</tt>\"}}";
        String enc = LyricsCrypto.encryptOfflineLyrics(sampleJson, "123456789") + "\n";
        String dec = LyricsCrypto.decryptOfflineLyrics(enc, "123456789");
        assertEq(sampleJson, dec, "offline lyrics aes-cbc round-trip");

        // 3. Multi-DSID candidate list skips 0 and wrong DSID
        String multiDec = LyricsCrypto.decryptOfflineLyrics(enc, Arrays.asList("0", "999999999", "123456789"));
        assertEq(sampleJson, multiDec, "multi-dsid fallback decrypt");

        // 4. JSON TTML extraction handles escapes and unicode
        String ttml = LyricsCrypto.extractTtmlFromPayload(dec);
        assertEq("<tt xml:lang=\"en\">hello\nworld 你好</tt>", ttml, "extract ttmlLocalizations");
        assertEq("<tt>raw</tt>", LyricsCrypto.extractTtmlFromPayload("  <tt>raw</tt>  "), "extract raw xml");

        // 5. AccountTable.json DSID parsing prioritizes active account and excludes 0
        String accountJson = "{\"accounts\":["
            + "{\"active\":false,\"dsid\":0,\"id\":\"local\"},"
            + "{\"active\":false,\"dsid\":111111,\"id\":\"old\"},"
            + "{\"active\":true,\"dsid\":222222,\"id\":\"current\"}"
            + "]}";
        assertEq(Arrays.asList("222222", "111111"), LyricsCrypto.parseAccountTableDsids(accountJson), "account table active first");
    }

    private static void testTtmlToLrcConversion() throws Exception {
        String wordTtml = "<tt xmlns=\"http://www.w3.org/ns/ttml\" "
            + "xmlns:itunes=\"http://music.apple.com/lyric-ttml-internal\" "
            + "xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\" "
            + "itunes:timing=\"Word\" xml:lang=\"en\">"
            + "<head><metadata><iTunesMetadata xmlns=\"http://music.apple.com/lyric-ttml-internal\">"
            + "<audio lyricOffset=\"1.115\" role=\"spatial\"/>"
            + "<translations><translation type=\"subtitle\" xml:lang=\"zh-Hans\">"
            + "<text for=\"L1\">我曾沉溺 <span xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\" ttm:role=\"x-bg\">(在黑夜中)</span></text>"
            + "</translation></translations>"
            + "<transliterations><transliteration xml:lang=\"en-Latn\">"
            + "<text for=\"L1\"><span begin=\"27.395\" end=\"27.549\">a</span> <span begin=\"27.549\" end=\"27.900\">b</span></text>"
            + "</transliteration></transliterations>"
            + "</iTunesMetadata></metadata></head>"
            + "<body dur=\"3:20.000\"><div begin=\"27.395\" end=\"30.000\">"
            + "<p begin=\"27.395\" end=\"28.960\" itunes:key=\"L1\" ttm:agent=\"v1\">"
            + "<span begin=\"27.395\" end=\"27.549\">I</span> "
            + "<span begin=\"27.549\" end=\"27.900\">been</span>"
            + "<span ttm:role=\"x-bg\"><span begin=\"28.000\" end=\"28.500\">(ooh)</span></span>"
            + "</p></div></body></tt>";

        TtmlLyricsParser.TtmlDocument doc = TtmlLyricsParser.parse(wordTtml);
        assertEq("Word", doc.timing, "ttml timing");
        assertEq(1115L, doc.spatialOffsetMs, "ttml spatial offset");
        assertEq(true, doc.hasTranslation, "ttml hasTranslation");
        assertEq(true, doc.hasPronunciation, "ttml hasPronunciation");

        // Line LRC with translation (default settings, stereo)
        String lineLrc = TtmlLyricsParser.toLrc(doc, new TtmlLyricsParser.LrcOptions(false, true, false, false));
        assertEq(
            "[00:27.39]I been (ooh)\n[00:27.39]我曾沉溺 (在黑夜中)",
            lineLrc,
            "line LRC with translation and non-doubled bg parens"
        );

        // Syllable Enhanced LRC + pronunciation + translation
        String sylLrc = TtmlLyricsParser.toLrc(doc, new TtmlLyricsParser.LrcOptions(true, true, true, false));
        assertEq(
            "[00:27.39]<00:27.39>I <00:27.54>been<00:27.90> <00:28.00>(ooh)<00:28.50>\n"
                + "[00:27.39]<00:27.39>a <00:27.54>b<00:27.90>\n"
                + "[00:27.39]我曾沉溺 (在黑夜中)",
            sylLrc,
            "syllable enhanced LRC"
        );

        // Spatial audio offset shifts timestamps by +1115ms (27395 + 1115 = 28510 -> 00:28.51)
        String spatialLrc = TtmlLyricsParser.toLrc(doc, new TtmlLyricsParser.LrcOptions(false, false, false, true));
        assertEq("[00:28.51]I been (ooh)", spatialLrc, "spatial audio lyricOffset shift");

        // Replacement translation replaces original lyrics
        String replTtml = "<tt xmlns=\"http://www.w3.org/ns/ttml\" "
            + "xmlns:itunes=\"http://music.apple.com/lyric-ttml-internal\" itunes:timing=\"Line\" xml:lang=\"zh-Hant\">"
            + "<head><metadata><iTunesMetadata xmlns=\"http://music.apple.com/lyric-ttml-internal\">"
            + "<translations><translation type=\"replacement\" xml:lang=\"zh-Hans\">"
            + "<text for=\"L1\">当黄叶飘着</text></translation></translations>"
            + "</iTunesMetadata></metadata></head>"
            + "<body><div><p begin=\"1.234\" end=\"5.000\" itunes:key=\"L1\">當黃葉飄著</p></div></body></tt>";
        String replLrc = TtmlLyricsParser.convertForEmbed(replTtml, LyricsEmbedMode.LRC, false, true, false, false);
        assertEq("[00:01.23]当黄叶飘着", replLrc, "replacement translation supersedes original");

        // Timing=None produces plain text lines without timestamps
        String plainTtml = "<tt xmlns=\"http://www.w3.org/ns/ttml\" "
            + "xmlns:itunes=\"http://music.apple.com/lyric-ttml-internal\" itunes:timing=\"None\">"
            + "<body><div><p>Line one</p><p>Line two</p></div></body></tt>";
        assertEq(
            "Line one\nLine two",
            TtmlLyricsParser.convertForEmbed(plainTtml, LyricsEmbedMode.LRC, true, true, true, false),
            "unsynced plain text"
        );
        assertEq(
            plainTtml,
            TtmlLyricsParser.convertForEmbed(plainTtml, LyricsEmbedMode.TTML, false, false, false, false),
            "raw TTML mode"
        );
        assertEq(
            "",
            TtmlLyricsParser.convertForEmbed(plainTtml, LyricsEmbedMode.OFF, false, false, false, false),
            "OFF mode returns empty"
        );
    }

    private static void testLyricsResolverEndToEnd() throws Exception {
        String ttml = "<tt xmlns=\"http://www.w3.org/ns/ttml\" "
            + "xmlns:itunes=\"http://music.apple.com/lyric-ttml-internal\" itunes:timing=\"Line\" xml:lang=\"en\">"
            + "<head><metadata><iTunesMetadata xmlns=\"http://music.apple.com/lyric-ttml-internal\">"
            + "<audio lyricOffset=\"2.0\" role=\"spatial\"/>"
            + "</iTunesMetadata></metadata></head>"
            + "<body><div><p begin=\"10.000\" end=\"12.000\" itunes:key=\"L1\">Hello Atmos</p></div></body></tt>";
        String payload = "{\"attributes\":{\"ttmlLocalizations\":\"" + ttml.replace("\"", "\\\"") + "\"}}";
        String encrypted = LyricsCrypto.encryptOfflineLyrics(payload, "777888999") + "\n";

        File tmpLyrics = File.createTempFile("rinha_lyrics_test_", "_lyrics.txt");
        try {
            try (FileOutputStream out = new FileOutputStream(tmpLyrics)) {
                out.write(encrypted.getBytes(StandardCharsets.UTF_8));
            }
            TrackMetadata metaWithFile = new TrackMetadata(
                1L, 2L, 3L, 4L, "Hello", "Alb", "Art", "Art",
                1, 1, 1, 1, 2026, "Pop", "", Collections.emptySet(),
                tmpLyrics.getAbsolutePath(), ""
            );
            // Stereo ALAC -> no spatial offset
            TrackEntry alacTrack = new TrackEntry(new File("a_gr1411_alac.mp4"), new File("k"), metaWithFile);
            LyricsResolver.ResolvedLyrics rAlac = LyricsResolver.resolve(
                alacTrack, Collections.singletonList("777888999"), LyricsEmbedMode.LRC, false, true, false
            );
            assertEq("[00:10.00]Hello Atmos", rAlac.formattedText, "resolver stereo no offset");
            assertEq(false, rAlac.spatialOffsetApplied, "resolver stereo spatial flag false");

            // Dolby Atmos -> applies +2.0s offset
            TrackEntry atmosTrack = new TrackEntry(new File("a_atmos_ec3.mp4"), new File("k"), metaWithFile);
            LyricsResolver.ResolvedLyrics rAtmos = LyricsResolver.resolve(
                atmosTrack, Collections.singletonList("777888999"), LyricsEmbedMode.LRC, false, true, false
            );
            assertEq("[00:12.00]Hello Atmos", rAtmos.formattedText, "resolver atmos applies offset");
            assertEq(true, rAtmos.spatialOffsetApplied, "resolver atmos spatial flag true");

            // Dual mode: embed LRC + separate .ttml file in one pass
            LyricsResolver.ResolvedLyrics rEmbedLrcFileTtml = LyricsResolver.resolve(
                atmosTrack,
                Collections.singletonList("777888999"),
                LyricsEmbedMode.LRC,
                LyricsFileMode.TTML,
                false,
                true,
                false
            );
            assertEq("[00:12.00]Hello Atmos", rEmbedLrcFileTtml.formattedText, "dual embed LRC");
            assertEq(ttml, rEmbedLrcFileTtml.fileText, "dual sidecar raw TTML");
            assertEq(true, rEmbedLrcFileTtml.hasFileText(), "dual sidecar hasFileText");

            // Sidecar only: embed OFF + separate .lrc file
            LyricsResolver.ResolvedLyrics rFileOnlyLrc = LyricsResolver.resolve(
                alacTrack,
                Collections.singletonList("777888999"),
                LyricsEmbedMode.OFF,
                LyricsFileMode.LRC,
                false,
                true,
                false
            );
            assertEq("", rFileOnlyLrc.formattedText, "sidecar-only embed empty");
            assertEq("[00:10.00]Hello Atmos", rFileOnlyLrc.fileText, "sidecar-only .lrc populated");

            // Plaintext DB fallback when no encrypted file
            TrackMetadata metaInline = new TrackMetadata(
                1L, 2L, 3L, 4L, "DBSong", "Alb", "Art", "Art",
                1, 1, 1, 1, 2026, "Pop", "", Collections.emptySet(),
                "", "[00:31.12]又站在你家的门口"
            );
            TrackEntry dbTrack = new TrackEntry(new File("a_gr256_aac.mp4"), new File("k"), metaInline);
            LyricsResolver.ResolvedLyrics rInline = LyricsResolver.resolve(
                dbTrack, Collections.emptyList(), LyricsEmbedMode.LRC, LyricsFileMode.LRC, false, true, false
            );
            assertEq("[00:31.12]又站在你家的门口", rInline.formattedText, "resolver db plaintext fallback");
            assertEq("[00:31.12]又站在你家的门口", rInline.fileText, "resolver db plaintext sidecar .lrc");
            LyricsResolver.ResolvedLyrics rInlineTtml = LyricsResolver.resolve(
                dbTrack, Collections.emptyList(), LyricsEmbedMode.OFF, LyricsFileMode.TTML, false, true, false
            );
            assertEq("", rInlineTtml.fileText, "resolver db plaintext does not write bogus .ttml");
        } finally {
            tmpLyrics.delete();
        }
    }

    private static void testLocalizationEnAndZh() {
        try {
            // System locale detection: zh* -> Chinese, all non-zh -> English
            RinhaI18n.setConfiguredLanguage(AppLanguage.SYSTEM);
            RinhaI18n.setSystemLocaleSupplier(() -> java.util.Locale.US);
            assertEq(false, RinhaI18n.isChinese(), "system en_US -> English");
            RinhaI18n.setSystemLocaleSupplier(() -> java.util.Locale.JAPAN);
            assertEq(false, RinhaI18n.isChinese(), "system ja_JP -> English fallback");
            RinhaI18n.setSystemLocaleSupplier(() -> java.util.Locale.SIMPLIFIED_CHINESE);
            assertEq(true, RinhaI18n.isChinese(), "system zh_CN -> Chinese");
            RinhaI18n.setSystemLocaleSupplier(() -> java.util.Locale.TRADITIONAL_CHINESE);
            assertEq(true, RinhaI18n.isChinese(), "system zh_TW -> Chinese");

            // Explicit overrides ignore system locale
            RinhaI18n.setConfiguredLanguage(AppLanguage.ENGLISH);
            assertEq(false, RinhaI18n.isChinese(), "explicit ENGLISH overrides zh system");
            assertEq("Dolby Atmos", DownloadQualityPreset.DOLBY_ATMOS.title(), "preset atmos title en");
            assertEq("Hi-Res", DownloadQualityPreset.HI_RES_LOSSLESS.pillLabel(), "preset hires pill en");
            assertEq("Raw TTML", LyricsEmbedMode.TTML.label(), "lyrics ttml en");
            assertEq("1 track", RinhaI18n.countTracks(1), "singular track en");
            assertEq("3 tracks", RinhaI18n.countTracks(3), "plural tracks en");
            assertEq("Artist", TrackMetadata.samplePreview().artist, "sample preview en");
            assertEq(
                "Dolby Atmos (768 kbps)",
                HlsVariantSelector.formatSummary(
                    new HlsVariantSelector.VariantCandidate<>("x", "g", "ec+3", 768000, 48000),
                    HlsVariantSelector.AUDIO_QUALITY_DOLBY_ATMOS
                ),
                "hls summary atmos en"
            );
            assertEq(
                "Export complete: 2 exported (1 with lyrics), 1 skipped · Music/Rinha",
                RinhaStrings.exportSummaryLine(false, 2, 1, 1, 0, null, "Music/Rinha"),
                "export summary en"
            );
            assertEq(
                "Export complete: 2 exported (2 with lyrics, 2 saved) · Music/Rinha",
                RinhaStrings.exportSummaryLine(false, 2, 2, 2, 0, 0, null, "Music/Rinha"),
                "export summary with sidecar en"
            );
            assertEq(
                "Export complete: 1 exported (1 lyrics file) · Music/Rinha",
                RinhaStrings.exportSummaryLine(false, 1, 0, 1, 0, 0, null, "Music/Rinha"),
                "export summary sidecar-only en"
            );
            assertEq(
                "Line LRC + Translation · Save .lrc",
                RinhaStrings.configLyricsSummary(LyricsEmbedMode.LRC, LyricsFileMode.LRC, false, true, false),
                "config lyrics summary embed+file en"
            );
            assertEq(
                "Save .ttml only",
                RinhaStrings.configLyricsSummary(LyricsEmbedMode.OFF, LyricsFileMode.TTML, false, true, false),
                "config lyrics summary file-only ttml en"
            );
            assertEq(".lrc File", LyricsFileMode.LRC.label(), "lyrics file mode lrc en");
            assertEq(LyricsFileMode.TTML, LyricsFileMode.fromId("ttml", LyricsFileMode.OFF), "lyrics file mode fromId");
            assertEq("Hi-Res Lease Streaming", RinhaStrings.featureLeasePlaybackName(), "lease feature name en");
            assertEq("Hi-Res Lease Streaming", RinhaStrings.toggleLeasePlaybackTitle(), "lease toggle title en");

            RinhaI18n.setSystemLocaleSupplier(() -> java.util.Locale.US);
            RinhaI18n.setConfiguredLanguage(AppLanguage.CHINESE);
            assertEq(true, RinhaI18n.isChinese(), "explicit CHINESE overrides en system");
            assertEq("杜比全景声", DownloadQualityPreset.DOLBY_ATMOS.title(), "preset atmos title zh");
            assertEq("TTML 原文", LyricsEmbedMode.TTML.label(), "lyrics ttml zh");
            assertEq("1 首", RinhaI18n.countTracks(1), "track count zh");
            assertEq("艺术家", TrackMetadata.samplePreview().artist, "sample preview zh");
            assertEq(
                "杜比全景声 (768 kbps)",
                HlsVariantSelector.formatSummary(
                    new HlsVariantSelector.VariantCandidate<>("x", "g", "ec+3", 768000, 48000),
                    HlsVariantSelector.AUDIO_QUALITY_DOLBY_ATMOS
                ),
                "hls summary atmos zh"
            );
            assertEq(
                "导出完成：成功 2 首（含歌词 1 首），跳过 1 首 · Music/Rinha",
                RinhaStrings.exportSummaryLine(false, 2, 1, 1, 0, null, "Music/Rinha"),
                "export summary zh"
            );
            assertEq(
                "导出完成：成功 2 首（含歌词 2 首，另存 2 份） · Music/Rinha",
                RinhaStrings.exportSummaryLine(false, 2, 2, 2, 0, 0, null, "Music/Rinha"),
                "export summary with sidecar zh"
            );
            assertEq(
                "导出完成：成功 1 首（另存歌词 1 份） · Music/Rinha",
                RinhaStrings.exportSummaryLine(false, 1, 0, 1, 0, 0, null, "Music/Rinha"),
                "export summary sidecar-only zh"
            );
            assertEq(
                "逐行 LRC + 翻译 · 另存 .lrc",
                RinhaStrings.configLyricsSummary(LyricsEmbedMode.LRC, LyricsFileMode.LRC, false, true, false),
                "config lyrics summary embed+file zh"
            );
            assertEq(
                "仅另存 .ttml",
                RinhaStrings.configLyricsSummary(LyricsEmbedMode.OFF, LyricsFileMode.TTML, false, true, false),
                "config lyrics summary file-only ttml zh"
            );
            assertEq(".lrc 文件", LyricsFileMode.LRC.label(), "lyrics file mode lrc zh");
            assertEq("流媒体 Hi-Res 租约修复", RinhaStrings.featureLeasePlaybackName(), "lease feature name zh");
            assertEq("流媒体 Hi-Res 租约修复", RinhaStrings.toggleLeasePlaybackTitle(), "lease toggle title zh");

            // Language enum round-trip & cycle
            assertEq(AppLanguage.ENGLISH, AppLanguage.fromId("en", AppLanguage.SYSTEM), "lang fromId en");
            assertEq(AppLanguage.CHINESE, AppLanguage.fromId("zh-CN", AppLanguage.SYSTEM), "lang fromId zh-CN");
            assertEq(AppLanguage.ENGLISH, AppLanguage.SYSTEM.next(), "lang cycle system->en");
            assertEq(AppLanguage.CHINESE, AppLanguage.ENGLISH.next(), "lang cycle en->zh");
            assertEq(AppLanguage.SYSTEM, AppLanguage.CHINESE.next(), "lang cycle zh->system");
        } finally {
            RinhaI18n.setConfiguredLanguage(AppLanguage.SYSTEM);
            RinhaI18n.setSystemLocaleSupplier(java.util.Locale::getDefault);
        }
    }

    private static void testUiThemeContrastAa() {
        int lightCanvas = 0xFFF2F2F7;
        int lightCard = 0xFFFFFFFF;
        int darkSheet = 0xFF141417;
        int darkCard = 0xFF1E1E22;

        // Verify all Light Mode typography & signal tokens pass WCAG AA >= 4.5:1
        assertMinContrast(0xFF111114, lightCard, 15.0, "light primary on card");
        assertMinContrast(0xFF55555D, lightCard, 7.0, "light secondary on card");
        assertMinContrast(0xFF55555D, lightCanvas, 6.0, "light secondary on canvas");
        assertMinContrast(0xFF6B6B74, lightCard, 4.5, "light tertiary on card");
        assertMinContrast(0xFFFFFFFF, AppleMusicTheme.BRAND_RED, 4.5, "white on light brand crimson");
        assertMinContrast(AppleMusicTheme.BRAND_RED, lightCard, 4.5, "light brand crimson on card");
        assertMinContrast(
            AppleMusicTheme.BRAND_RED,
            AppleMusicTheme.compositeOver(AppleMusicTheme.withAlpha(AppleMusicTheme.BRAND_RED, 0x15), lightCard),
            4.5,
            "light brand crimson on soft tint"
        );
        assertMinContrast(AppleMusicTheme.SYSTEM_GREEN_LIGHT, lightCard, 4.5, "light green on card");
        assertMinContrast(AppleMusicTheme.ATMOS_BLUE_LIGHT, lightCard, 4.5, "light atmos blue on card");
        assertMinContrast(AppleMusicTheme.HIRES_GOLD_LIGHT, lightCard, 4.5, "light hires gold on card");
        assertMinContrast(0xFFFFFFFF, AppleMusicTheme.DESTRUCTIVE_LIGHT, 4.5, "white on light destructive");

        // Verify all Dark Mode typography & signal tokens pass WCAG AA >= 4.5:1
        assertMinContrast(0xFFF5F5F7, darkCard, 14.0, "dark primary on sheet card");
        assertMinContrast(0xFFA1A1AA, darkCard, 6.0, "dark secondary on sheet card");
        assertMinContrast(0xFFA1A1AA, darkSheet, 6.5, "dark secondary on sheet");
        assertMinContrast(0xFF8E8E98, darkCard, 4.5, "dark tertiary on sheet card");
        assertMinContrast(0xFFFFFFFF, AppleMusicTheme.BRAND_RED_DARK_FILL, 4.5, "white on dark brand button");
        assertMinContrast(AppleMusicTheme.BRAND_RED_DARK_INK, darkCard, 4.5, "dark brand ink on card");
        assertMinContrast(
            AppleMusicTheme.BRAND_RED_DARK_INK,
            AppleMusicTheme.compositeOver(AppleMusicTheme.withAlpha(AppleMusicTheme.BRAND_RED_DARK_INK, 0x22), darkCard),
            4.5,
            "dark brand ink on soft tint"
        );
        assertMinContrast(AppleMusicTheme.SYSTEM_GREEN_DARK, darkCard, 4.5, "dark green on card");
        assertMinContrast(AppleMusicTheme.ATMOS_BLUE_DARK, darkCard, 4.5, "dark atmos blue on card");
        assertMinContrast(AppleMusicTheme.HIRES_GOLD_DARK, darkCard, 4.5, "dark hires gold on card");
        assertMinContrast(0xFFFFFFFF, AppleMusicTheme.DESTRUCTIVE_DARK_FILL, 4.5, "white on dark destructive");
        assertMinContrast(AppleMusicTheme.DESTRUCTIVE_DARK_INK, darkCard, 4.5, "dark destructive ink on card");

        // Verify runtime host key_color guarantor enforces >= 4.6:1 even on legacy #FA233B / #0088FF
        int fixedLightFill = AppleMusicTheme.ensureContrast(0xFFFA233B, 0xFFFFFFFF, 4.6, false);
        assertMinContrast(0xFFFFFFFF, fixedLightFill, 4.6, "guaranteed white on legacy #FA233B");
        int fixedBlueFill = AppleMusicTheme.ensureContrast(0xFF0088FF, 0xFFFFFFFF, 4.6, false);
        assertMinContrast(0xFFFFFFFF, fixedBlueFill, 4.6, "guaranteed white on legacy #0088FF");
        int fixedDarkInk = AppleMusicTheme.ensureContrast(0xFFFA233B, darkCard, 4.6, true);
        assertMinContrast(fixedDarkInk, darkCard, 4.6, "guaranteed dark ink from #FA233B");
    }

    private static void assertMinContrast(int fg, int bg, double minRatio, String label) {
        double actual = AppleMusicTheme.contrastRatio(fg, bg);
        if (actual < minRatio) {
            throw new AssertionError(label + ": contrast " + String.format(java.util.Locale.US, "%.2f", actual)
                + ":1 < required " + String.format(java.util.Locale.US, "%.2f", minRatio) + ":1");
        }
    }

    private static void testRealSampleIfPresent() {
        File sample = new File("../tests/data/sample_enc.mp4");
        if (!sample.isFile()) {
            return;
        }
        AudioFormatInfo info = AudioFormatInfo.probe(sample);
        if (!"alac".equals(info.codec) || info.bitDepth <= 0 || info.sampleRate <= 0) {
            throw new AssertionError("Expected real ALAC sample metadata from sample_enc.mp4, got: "
                + info.codec + " / " + info.detailLabel());
        }
        System.out.println("Probed real sample_enc.mp4 -> " + info.detailLabel());
    }

    private static TrackMetadata meta(
        String title,
        String artist,
        String albumArtist,
        String album,
        int trackNum,
        int trackCount,
        int discNum,
        int discCount
    ) {
        return new TrackMetadata(
            1L, 2L, 3L, 4L,
            title, album, artist, albumArtist,
            trackNum, trackCount, discNum, discCount,
            2026, "Pop", "", Collections.emptySet()
        );
    }

    private static byte[] buildSyntheticEncryptedFmp4(String origFourcc, int entrySampleRate, byte[] extraChild)
        throws Exception {
        byte[] frma = box("frma", origFourcc.getBytes(StandardCharsets.ISO_8859_1));
        byte[] sinf = box("sinf", frma);

        ByteArrayOutputStream entryBody = new ByteArrayOutputStream();
        byte[] audioHead = new byte[28];
        audioHead[16] = 0;
        audioHead[17] = 2; // channels
        audioHead[18] = 0;
        audioHead[19] = 16; // sampleSize
        audioHead[24] = (byte) ((entrySampleRate >> 8) & 0xFF);
        audioHead[25] = (byte) (entrySampleRate & 0xFF);
        entryBody.write(audioHead);
        entryBody.write(sinf);
        if (extraChild != null && extraChild.length > 0) {
            entryBody.write(extraChild);
        }
        byte[] enca = box("enca", entryBody.toByteArray());

        ByteArrayOutputStream stsdBody = new ByteArrayOutputStream();
        stsdBody.write(new byte[] {0, 0, 0, 0, 0, 0, 0, 1}); // version/flags + count=1
        stsdBody.write(enca);
        byte[] stsd = box("stsd", stsdBody.toByteArray());
        byte[] stbl = box("stbl", stsd);
        byte[] minf = box("minf", stbl);
        byte[] mdia = box("mdia", minf);
        byte[] trak = box("trak", mdia);
        byte[] moov = box("moov", trak);
        byte[] ftyp = box("ftyp", "isom\0\0\0\0".getBytes(StandardCharsets.ISO_8859_1));

        ByteArrayOutputStream file = new ByteArrayOutputStream();
        file.write(ftyp);
        file.write(moov);
        return file.toByteArray();
    }

    private static byte[] buildAlacBox(int bits, int channels, int sampleRate) throws Exception {
        byte[] payload = new byte[28]; // 4B version/flags + 24B cookie
        payload[4 + 5] = (byte) bits;
        payload[4 + 9] = (byte) channels;
        payload[4 + 20] = (byte) ((sampleRate >> 24) & 0xFF);
        payload[4 + 21] = (byte) ((sampleRate >> 16) & 0xFF);
        payload[4 + 22] = (byte) ((sampleRate >> 8) & 0xFF);
        payload[4 + 23] = (byte) (sampleRate & 0xFF);
        return box("alac", payload);
    }

    private static byte[] box(String type, byte[] payload) throws Exception {
        int size = 8 + payload.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream(size);
        out.write((size >> 24) & 0xFF);
        out.write((size >> 16) & 0xFF);
        out.write((size >> 8) & 0xFF);
        out.write(size & 0xFF);
        out.write(type.getBytes(StandardCharsets.ISO_8859_1));
        out.write(payload);
        return out.toByteArray();
    }

    private static void assertEq(Object expected, Object actual, String label) {
        if (!expected.equals(actual)) {
            throw new AssertionError(label + ": expected <" + expected + "> but got <" + actual + ">");
        }
    }
}
