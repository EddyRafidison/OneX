package com.onex.app;

import java.math.BigInteger;
import java.util.regex.Pattern;

/**
 * The Android representation of activities.id from the OneX history API.
 * MySQL stores the field as BIGINT UNSIGNED; the API sends an exact 20-digit
 * decimal string so values above JavaScript's safe-integer range are not rounded.
 */
public final class TransactionHistoryIdPolicy {
    private static final Pattern DECIMAL_ID_PATTERN = Pattern.compile("[0-9]{1,20}");
    private static final BigInteger MAX_UNSIGNED_BIGINT = new BigInteger("18446744073709551615");

    private TransactionHistoryIdPolicy() {
        throw new AssertionError("No instances");
    }

    /** A real transaction ID is a positive unsigned 64-bit decimal string. */
    public static boolean isValidTransactionId(String value) {
        if (value == null || !DECIMAL_ID_PATTERN.matcher(value).matches()) return false;
        try {
            BigInteger parsed = new BigInteger(value);
            return parsed.signum() > 0 && parsed.compareTo(MAX_UNSIGNED_BIGINT) <= 0;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    /** The first incremental cursor may use zero; it is never a transaction ID. */
    public static boolean isValidIncrementalCursorId(String value) {
        if (value == null || !DECIMAL_ID_PATTERN.matcher(value).matches()) return false;
        try {
            BigInteger parsed = new BigInteger(value);
            return parsed.signum() >= 0 && parsed.compareTo(MAX_UNSIGNED_BIGINT) <= 0;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    /** Formats a real transaction ID as exactly 20 decimal digits. */
    public static String formatTransactionId(String transactionId) {
        if (!isValidTransactionId(transactionId)) {
            throw new IllegalArgumentException("Invalid OneX transaction history ID");
        }
        return padToTwentyDigits(new BigInteger(transactionId).toString());
    }

    /** Formats the incremental cursor; zero is reserved for the empty-history sentinel. */
    public static String formatIncrementalCursorId(String cursorId) {
        if (!isValidIncrementalCursorId(cursorId)) {
            throw new IllegalArgumentException("Invalid OneX incremental history cursor ID");
        }
        return padToTwentyDigits(new BigInteger(cursorId).toString());
    }

    private static String padToTwentyDigits(String decimal) {
        StringBuilder padded = new StringBuilder(20);
        for (int i = decimal.length(); i < 20; i++) padded.append('0');
        return padded.append(decimal).toString();
    }

    /** The Room sort key is the same fixed-width identifier shown to the user. */
    public static String leftPadForSort(String transactionId) {
        return formatTransactionId(transactionId);
    }

}
