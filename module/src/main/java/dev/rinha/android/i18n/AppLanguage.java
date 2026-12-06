package dev.rinha.android.i18n;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Supported UI language modes for Rinha for Android.
 */
public enum AppLanguage {
    SYSTEM("system"),
    ENGLISH("en"),
    CHINESE("zh");

    private static final List<AppLanguage> ALL = Collections.unmodifiableList(
        Arrays.asList(SYSTEM, ENGLISH, CHINESE)
    );

    public final String id;

    AppLanguage(String id) {
        this.id = id;
    }

    public static List<AppLanguage> allOptions() {
        return ALL;
    }

    public static AppLanguage fromId(String id, AppLanguage fallback) {
        if (id != null) {
            String normalized = id.trim().toLowerCase(Locale.ROOT);
            for (AppLanguage lang : values()) {
                if (lang.id.equals(normalized) || lang.name().equalsIgnoreCase(normalized)) {
                    return lang;
                }
            }
            if (normalized.startsWith("zh")) {
                return CHINESE;
            }
            if (normalized.startsWith("en")) {
                return ENGLISH;
            }
        }
        return fallback == null ? SYSTEM : fallback;
    }

    /**
     * Compact label for segmented controls.
     */
    public String segmentLabel() {
        switch (this) {
            case ENGLISH:
                return "English";
            case CHINESE:
                return "简体中文";
            case SYSTEM:
            default:
                return RinhaI18n.isChinese() ? "跟随系统" : "Auto";
        }
    }

    /**
     * Full descriptive label for rows and summaries.
     */
    public String displayLabel() {
        switch (this) {
            case ENGLISH:
                return "English";
            case CHINESE:
                return "简体中文";
            case SYSTEM:
            default:
                return RinhaI18n.isChinese() ? "跟随系统" : "Follow System";
        }
    }

    public AppLanguage next() {
        switch (this) {
            case SYSTEM:
                return ENGLISH;
            case ENGLISH:
                return CHINESE;
            case CHINESE:
            default:
                return SYSTEM;
        }
    }
}
