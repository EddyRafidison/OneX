package com.onex.app;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Exact P2P calculation with display strings normalized to at most 18 decimals. */
final class P2pTransferAmounts {
    static final String DEBUG_PREVIEW_FEE_RATE_PERCENT = "3";
    static final String DEBUG_PREVIEW_INDIVIDUAL_PRICE = "1.145";

    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final int DIVISION_SCALE = 36;
    private static final int INITIAL_ASSET_SCALE = 30;
    private static final int XTU_SCALE = 18;

    private P2pTransferAmounts() { }

    /**
     * Mirrors the server's P2P accounting: the sender's gross XTU request is converted using
     * their individual price; the fee is calculated on that gross initial-asset amount and
     * deducted only from the recipient's credit.
     */
    static Breakdown fromGrossXtu(String grossXtu, String senderIndividualPrice,
                                  String feeRatePercent) {
        BigDecimal gross = parsePositive(grossXtu, "gross XTU amount");
        BigDecimal price = parsePositive(senderIndividualPrice, "sender individual price");
        BigDecimal feeRate = parseNonNegative(feeRatePercent, "P2P fee rate");
        if (feeRate.compareTo(ONE_HUNDRED) >= 0) {
            throw new IllegalArgumentException("P2P fee rate must be below 100 percent");
        }

        BigDecimal grossInitial = gross.divide(price, DIVISION_SCALE, RoundingMode.HALF_UP);
        BigDecimal feeInitial = grossInitial.multiply(feeRate)
                .divide(ONE_HUNDRED, DIVISION_SCALE, RoundingMode.HALF_UP);
        BigDecimal netInitial = grossInitial.subtract(feeInitial);

        // Keep the accounting intermediate at the server's 30-decimal storage precision.
        // The Breakdown below is a display model and is normalized to the public 18-decimal limit.
        // The history API converts stored values back to XTU with the saved sender price.
        BigDecimal storedNetInitial = netInitial.setScale(INITIAL_ASSET_SCALE, RoundingMode.HALF_UP);
        BigDecimal storedFeeInitial = feeInitial.setScale(INITIAL_ASSET_SCALE, RoundingMode.HALF_UP);
        BigDecimal netXtu = storedNetInitial.multiply(price)
                .setScale(XTU_SCALE, RoundingMode.HALF_UP);
        BigDecimal feeXtu = storedFeeInitial.multiply(price)
                .setScale(XTU_SCALE, RoundingMode.HALF_UP);

        if (netInitial.signum() <= 0 || feeInitial.signum() < 0 || netXtu.signum() <= 0) {
            throw new IllegalArgumentException("P2P transfer produces an invalid recipient credit");
        }
        return new Breakdown(
                DecimalAmountFormatter.normalize(gross.toPlainString()),
                DecimalAmountFormatter.normalize(storedNetInitial.toPlainString()),
                DecimalAmountFormatter.normalize(storedFeeInitial.toPlainString()),
                DecimalAmountFormatter.normalize(netXtu.toPlainString()),
                DecimalAmountFormatter.normalize(feeXtu.toPlainString()));
    }

    /** Reconstructs the gross sender debit from the net recipient credit and recipient fee. */
    static String grossSenderDebitXtu(String netRecipientAmountXtu, String recipientFeeXtu) {
        try {
            BigDecimal net = parseNonNegative(netRecipientAmountXtu, "net recipient amount");
            BigDecimal fee = parseNonNegative(recipientFeeXtu, "recipient fee");
            return DecimalAmountFormatter.normalize(
                    net.add(fee).setScale(XTU_SCALE, RoundingMode.HALF_UP).toPlainString());
        } catch (IllegalArgumentException invalidData) {
            return safeAmount(netRecipientAmountXtu);
        }
    }

    private static BigDecimal parsePositive(String value, String field) {
        BigDecimal amount = parseNonNegative(value, field);
        if (amount.signum() <= 0) throw new IllegalArgumentException(field + " must be positive");
        return amount;
    }

    private static BigDecimal parseNonNegative(String value, String field) {
        if (value == null || value.trim().isEmpty() || value.length() > 100) {
            throw new IllegalArgumentException(field + " is missing or too long");
        }
        try {
            BigDecimal amount = new BigDecimal(value.trim());
            if (amount.signum() < 0) throw new IllegalArgumentException(field + " cannot be negative");
            if (amount.stripTrailingZeros().scale() > DecimalAmountFormatter.MAX_DECIMAL_PLACES) {
                throw new IllegalArgumentException(field + " exceeds 18 decimal places");
            }
            return amount;
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException(field + " is not a valid decimal", invalid);
        }
    }

    private static String safeAmount(String value) {
        return value == null || value.trim().isEmpty()
                ? "0" : DecimalAmountFormatter.normalizeOrOriginal(value);
    }

    static final class Breakdown {
        final String grossXtu;
        final String netRecipientInitialAsset;
        final String recipientFeeInitialAsset;
        final String netRecipientXtu;
        final String recipientFeeXtu;

        Breakdown(String grossXtu, String netRecipientInitialAsset, String recipientFeeInitialAsset,
                  String netRecipientXtu, String recipientFeeXtu) {
            this.grossXtu = grossXtu;
            this.netRecipientInitialAsset = netRecipientInitialAsset;
            this.recipientFeeInitialAsset = recipientFeeInitialAsset;
            this.netRecipientXtu = netRecipientXtu;
            this.recipientFeeXtu = recipientFeeXtu;
        }
    }
}
