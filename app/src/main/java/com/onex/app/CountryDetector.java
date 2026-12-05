package com.onex.app;

import android.content.Context;
import android.telephony.TelephonyManager;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Suggests the user's residence country from Android's native telephony/locale APIs.
 * This is only a convenience suggestion; it cannot determine a person's nationality.
 */
public final class CountryDetector {
    private static final Set<String> ISO_COUNTRIES = new HashSet<>(Arrays.asList(Locale.getISOCountries()));

    private CountryDetector() { }

    /**
     * Priority: registered mobile network, SIM provider, then Android's locale region.
     * No location permission is requested. Telephony may be unavailable on Wi-Fi tablets.
     */
    public static String detectResidenceCountryCode(Context context) {
        if (context != null) {
            Object service = context.getSystemService(Context.TELEPHONY_SERVICE);
            if (service instanceof TelephonyManager) {
                TelephonyManager telephony = (TelephonyManager) service;
                String networkCountry = safeCountryCode(telephony, true);
                if (!networkCountry.isEmpty()) return networkCountry;

                String simCountry = safeCountryCode(telephony, false);
                if (!simCountry.isEmpty()) return simCountry;
            }
        }

        Locale deviceLocale = Locale.getDefault();
        return normalizeCountryCode(deviceLocale == null ? null : deviceLocale.getCountry());
    }

    private static String safeCountryCode(TelephonyManager telephony, boolean network) {
        try {
            String value = network
                    ? telephony.getNetworkCountryIso()
                    : telephony.getSimCountryIso();
            return normalizeCountryCode(value);
        } catch (SecurityException | UnsupportedOperationException | IllegalStateException ignored) {
            return "";
        }
    }

    public static String normalizeCountryCode(String value) {
        if (value == null) return "";
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        return normalized.matches("[A-Z]{2}") && ISO_COUNTRIES.contains(normalized) ? normalized : "";
    }

    /** Returns the localized country name for an ISO 3166-1 alpha-2 code. */
    public static String displayCountryName(Context context, String countryCode) {
        String code = normalizeCountryCode(countryCode);
        if (code.isEmpty()) return "";

        Locale displayLocale = Locale.getDefault();
        LocaleListCompat appLocales = AppCompatDelegate.getApplicationLocales();
        if (!appLocales.isEmpty() && appLocales.get(0) != null) {
            displayLocale = appLocales.get(0);
        }
        Locale countryLocale = new Locale.Builder().setRegion(code).build();
        String name = countryLocale.getDisplayCountry(displayLocale);
        if (name == null || name.trim().isEmpty() || code.equalsIgnoreCase(name)) return "";
        return name;
    }
}
