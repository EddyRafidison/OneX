package com.onex.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads the bundled countries.json asset. The asset is the single source of truth
 * for ISO alpha-2 codes and English/French country names.
 */
public final class CountryCatalog {
    private static final String ASSET_FILE = "countries.json";
    private static final int MAX_COUNTRIES = 300;

    private final List<Country> countries;
    private final Map<String, Country> byCode;
    private final Map<String, Country> byEnglishName;
    private final Map<String, Country> byFrenchName;

    private CountryCatalog(List<Country> source) {
        countries = Collections.unmodifiableList(new ArrayList<>(source));
        byCode = new HashMap<>();
        byEnglishName = new HashMap<>();
        byFrenchName = new HashMap<>();
        for (Country country : source) {
            byCode.put(country.code, country);
            byEnglishName.put(normalizeName(country.nameEn), country);
            byFrenchName.put(normalizeName(country.nameFr), country);
        }
    }

    public static CountryCatalog load(Context context) throws IOException, JSONException {
        if (context == null) throw new IllegalArgumentException("Context is required");
        StringBuilder json = new StringBuilder();
        try (InputStream input = context.getAssets().open(ASSET_FILE);
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(input, StandardCharsets.UTF_8))) {
            char[] buffer = new char[4096];
            int count;
            while ((count = reader.read(buffer)) != -1) {
                json.append(buffer, 0, count);
                // The bundled list is small; reject unexpected oversized replacements.
                if (json.length() > 256 * 1024) {
                    throw new IOException("countries.json is unexpectedly large");
                }
            }
        }

        JSONArray array = new JSONArray(json.toString());
        if (array.length() == 0 || array.length() > MAX_COUNTRIES) {
            throw new JSONException("Invalid country list size");
        }

        List<Country> result = new ArrayList<>(array.length());
        Map<String, Boolean> seenCodes = new HashMap<>();
        Map<String, Boolean> seenEn = new HashMap<>();
        Map<String, Boolean> seenFr = new HashMap<>();

        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) throw new JSONException("Invalid country entry at index " + i);

            String code = item.optString("code", "").trim().toUpperCase(Locale.ROOT);
            String nameFr = item.optString("name_fr", "").trim();
            String nameEn = item.optString("name_en", "").trim();

            if (!code.matches("[A-Z]{2}") || nameFr.isEmpty() || nameEn.isEmpty()) {
                throw new JSONException("Incomplete country entry at index " + i);
            }
            String normalizedFr = normalizeName(nameFr);
            String normalizedEn = normalizeName(nameEn);
            if (seenCodes.put(code, Boolean.TRUE) != null
                    || seenFr.put(normalizedFr, Boolean.TRUE) != null
                    || seenEn.put(normalizedEn, Boolean.TRUE) != null) {
                throw new JSONException("Duplicate country code or name at index " + i);
            }
            result.add(new Country(code, nameFr, nameEn));
        }
        return new CountryCatalog(result);
    }

    public Country findByCode(String value) {
        if (value == null) return null;
        return byCode.get(value.trim().toUpperCase(Locale.ROOT));
    }

    /** Accepts either the English or French name, independent of app language. */
    public Country findByName(String value) {
        if (value == null) return null;
        String key = normalizeName(value);
        Country country = byEnglishName.get(key);
        return country != null ? country : byFrenchName.get(key);
    }

    public List<String> getNames(String languageTag) {
        final boolean french = "fr".equalsIgnoreCase(languageTag);
        List<String> names = new ArrayList<>(countries.size());
        for (Country country : countries) names.add(country.getName(french ? "fr" : "en"));
        final Collator collator = Collator.getInstance(french ? Locale.FRENCH : Locale.ENGLISH);
        Collections.sort(names, collator::compare);
        return names;
    }

    public List<String> getCodes() {
        List<String> codes = new ArrayList<>(countries.size());
        for (Country country : countries) codes.add(country.code);
        Collections.sort(codes);
        return codes;
    }

    private static String normalizeName(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    public static final class Country {
        private final String code;
        private final String nameFr;
        private final String nameEn;

        private Country(String code, String nameFr, String nameEn) {
            this.code = code;
            this.nameFr = nameFr;
            this.nameEn = nameEn;
        }

        public String getCode() { return code; }
        public String getName(String languageTag) {
            return "fr".equalsIgnoreCase(languageTag) ? nameFr : nameEn;
        }
        public String getFrenchName() { return nameFr; }
        public String getEnglishName() { return nameEn; }
    }
}
