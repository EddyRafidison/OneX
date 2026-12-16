package com.onex.app;

import android.content.Context;

import androidx.core.os.ConfigurationCompat;
import androidx.core.os.LocaleListCompat;

import java.util.Locale;

/** Resolves the active app locale without calling API 24-only Configuration methods. */
final class AppLocale {
    private AppLocale() {
    }

    static Locale primaryLocale(Context context) {
        if (context == null) return Locale.getDefault();
        LocaleListCompat locales = ConfigurationCompat.getLocales(
                context.getResources().getConfiguration());
        if (locales.isEmpty() || locales.get(0) == null) return Locale.getDefault();
        return locales.get(0);
    }

    static String primaryLanguage(Context context) {
        return primaryLocale(context).getLanguage();
    }
}
