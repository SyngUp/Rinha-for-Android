package dev.rinha.android.i18n;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.os.LocaleList;
import java.util.Locale;

/**
 * Android-side bridge that feeds the active {@link Configuration} locale (respecting
 * Android 13+ per-app language settings on Apple Music or Rinha) into {@link RinhaI18n}.
 */
public final class AndroidLocaleBridge {
    private AndroidLocaleBridge() {}

    public static void bindContext(Context context) {
        if (context == null) {
            return;
        }
        final Context appContext = context.getApplicationContext() != null
            ? context.getApplicationContext()
            : context;
        RinhaI18n.setSystemLocaleSupplier(() -> readConfigLocale(appContext));
    }

    public static Locale readConfigLocale(Context context) {
        if (context != null) {
            try {
                Configuration config = context.getResources().getConfiguration();
                if (config != null) {
                    if (Build.VERSION.SDK_INT >= 24) {
                        LocaleList list = config.getLocales();
                        if (list != null && !list.isEmpty()) {
                            Locale first = list.get(0);
                            if (first != null) {
                                return first;
                            }
                        }
                    } else if (config.locale != null) {
                        return config.locale;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return Locale.getDefault();
    }
}
