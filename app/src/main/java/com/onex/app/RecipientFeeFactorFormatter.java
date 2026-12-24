package com.onex.app;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Formats the P2P recipient fee percentage as its decimal multiplier for compact history rows. */
final class RecipientFeeFactorFormatter {
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final int CALCULATION_SCALE = 36;

    private RecipientFeeFactorFormatter() { }

    /**
     * Prefer the transaction-time rate sent by the server. For cached records created before
     * this field existed, reconstruct it from the exact stored net credit and fee amounts.
     * Returns the multiplier only (for example, "×0.03"); the detail dialog keeps real amounts.
     */
    static String forP2pTransaction(String feeRatePercent,
                                    String netInitialAsset,
                                    String feeInitialAsset) {
        BigDecimal percent = parsePercent(feeRatePercent);
        if (percent == null) {
            percent = derivePercent(netInitialAsset, feeInitialAsset);
        }
        if (percent == null) return "—";

        try {
            // OneX applies whole-number fee percentages. Round the reconstructed factor
            // itself to two fractional digits so historical precision noise (2.97%)
            // is displayed as the applicable 3% factor (×0.03).
            BigDecimal factor = percent.movePointLeft(2)
                    .setScale(2, RoundingMode.HALF_UP)
                    .stripTrailingZeros();
            return "×" + factor.toPlainString();
        } catch (IllegalArgumentException invalid) {
            return "—";
        }
    }

    private static BigDecimal parsePercent(String raw) {
        if (raw == null || raw.trim().isEmpty() || raw.length() > 100) return null;
        try {
            BigDecimal value = new BigDecimal(raw.trim());
            if (value.signum() < 0 || value.compareTo(ONE_HUNDRED) >= 0) return null;
            if (value.stripTrailingZeros().scale() > DecimalAmountFormatter.MAX_DECIMAL_PLACES) return null;
            return value;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    private static BigDecimal derivePercent(String netValue, String feeValue) {
        try {
            if (netValue == null || feeValue == null || netValue.length() > 100 || feeValue.length() > 100) {
                return null;
            }
            BigDecimal net = new BigDecimal(netValue.trim());
            BigDecimal fee = new BigDecimal(feeValue.trim());
            if (net.signum() < 0 || fee.signum() < 0) return null;
            BigDecimal gross = net.add(fee);
            if (gross.signum() <= 0) return null;
            BigDecimal percent = fee.multiply(ONE_HUNDRED)
                    .divide(gross, CALCULATION_SCALE, RoundingMode.HALF_UP);
            return parsePercent(percent.toPlainString());
        } catch (NumberFormatException | ArithmeticException invalid) {
            return null;
        }
    }
}
