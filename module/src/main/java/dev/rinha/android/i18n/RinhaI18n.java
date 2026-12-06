package dev.rinha.android.i18n;

import java.util.Locale;
import java.util.function.Supplier;

/**
 * Zero-dependency runtime localization coordinator shared across standalone UI,
 * injected Apple Music hooks, models, and JVM unit tests.
 *
 * <p>Resolves Simplified Chinese for {@code zh*} locales and English for all other locales
 * when set to {@link AppLanguage#SYSTEM}, or honors an explicit user language override.
 */
public final class RinhaI18n {
    private static volatile AppLanguage configuredLanguage = AppLanguage.SYSTEM;
    private static volatile Supplier<Locale> systemLocaleSupplier = Locale::getDefault;

    private RinhaI18n() {}

    public static void setConfiguredLanguage(AppLanguage language) {
        configuredLanguage = language == null ? AppLanguage.SYSTEM : language;
    }

    public static AppLanguage getConfiguredLanguage() {
        return configuredLanguage;
    }

    public static void setSystemLocaleSupplier(Supplier<Locale> supplier) {
        systemLocaleSupplier = supplier == null ? Locale::getDefault : supplier;
    }

    public static Locale resolveSystemLocale() {
        try {
            Locale supplied = systemLocaleSupplier.get();
            if (supplied != null) {
                return supplied;
            }
        } catch (Throwable ignored) {
        }
        return Locale.getDefault();
    }

    public static boolean isChineseLocale(Locale locale) {
        if (locale == null) {
            return false;
        }
        String lang = locale.getLanguage();
        return lang != null && "zh".equalsIgnoreCase(lang);
    }

    public static boolean isChinese() {
        AppLanguage lang = configuredLanguage;
        if (lang == AppLanguage.CHINESE) {
            return true;
        }
        if (lang == AppLanguage.ENGLISH) {
            return false;
        }
        return isChineseLocale(resolveSystemLocale());
    }

    public static Locale activeLocale() {
        return isChinese() ? Locale.SIMPLIFIED_CHINESE : Locale.US;
    }

    public static String pick(String en, String zh) {
        return isChinese() ? zh : en;
    }

    public static String pick(boolean chinese, String en, String zh) {
        return chinese ? zh : en;
    }

    public static String countTracks(int count) {
        return countTracks(count, isChinese());
    }

    public static String countTracks(int count, boolean chinese) {
        if (chinese) {
            return count + " 首";
        }
        return count == 1 ? "1 track" : (count + " tracks");
    }

    public static String countLines(int count) {
        if (isChinese()) {
            return count + " 行";
        }
        return count == 1 ? "1 line" : (count + " lines");
    }

    public static String quote(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return isChinese() ? ("「" + text + "」") : ("\"" + text + "\"");
    }

    public static String quoteTitle(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return isChinese() ? ("《" + text + "》") : ("\"" + text + "\"");
    }
}
