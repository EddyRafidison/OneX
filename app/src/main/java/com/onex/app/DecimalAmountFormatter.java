package com.onex.app;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Shared decimal presentation policy: maximum 18 fractional digits, no trailing zero padding. */
final class DecimalAmountFormatter {
    static final int MAX_DECIMAL_PLACES = 18;

    private DecimalAmountFormatter() { }

    /**
     * Rounds a numeric value to at most 18 fractional digits and removes insignificant zeros.
     * This is a presentation/transport formatter; callers must keep full-precision values for
     * calculations until the final value is ready to display or serialize.
     */
    static String normalize(String rawValue) {
        if (rawValue == null || rawValue.trim().isEmpty()) {
            throw new IllegalArgumentException("A decimal value is required");
        }
        try {
            BigDecimal value = new BigDecimal(rawValue.trim());
            BigDecimal normalized = value.setScale(MAX_DECIMAL_PLACES, RoundingMode.HALF_UP)
                    .stripTrailingZeros();
            if (normalized.signum() == 0) return "0";
            return normalized.toPlainString();
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Invalid decimal value", invalid);
        }
    }

    /** Normalize a decimal string while preserving non-decimal labels, references and IDs. */
    static String normalizeOrOriginal(String rawValue) {
        if (rawValue == null) return null;
        String trimmed = rawValue.trim();
        if (trimmed.isEmpty() || !trimmed.matches("[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][+-]?\\d+)?")
                || (!trimmed.contains(".") && !trimmed.contains("e") && !trimmed.contains("E"))) {
            return rawValue;
        }
        try {
            return normalize(trimmed);
        } catch (IllegalArgumentException invalid) {
            return rawValue;
        }
    }
}
