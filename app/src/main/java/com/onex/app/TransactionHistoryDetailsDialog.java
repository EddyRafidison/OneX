package com.onex.app;

import android.content.Context;
import android.graphics.Typeface;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** Shows the complete locally stored transaction; opening details never calls OneX. */
final class TransactionHistoryDetailsDialog {
    private TransactionHistoryDetailsDialog() { }

    static void show(@NonNull Context context, @NonNull TransactionEntity item,
                     @NonNull String username) {
        boolean outgoing = TransactionHistoryAdapter.isOutgoing(item, username);
        boolean incoming = TransactionHistoryAdapter.isIncoming(item, username);
        int directionColor = ContextCompat.getColor(context,
                outgoing ? R.color.history_outgoing : incoming ? R.color.history_incoming
                        : R.color.history_direction_unknown);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(context, 4), 0, dp(context, 8));
        content.setClipToPadding(false);

        MaterialCardView amountCard = new MaterialCardView(context);
        amountCard.setCardBackgroundColor(resolveThemeColor(context,
                com.google.android.material.R.attr.colorSurfaceContainerLow,
                ContextCompat.getColor(context, R.color.onex_surface_light)));
        amountCard.setStrokeColor(resolveThemeColor(context,
                com.google.android.material.R.attr.colorOutlineVariant,
                ContextCompat.getColor(context, R.color.onex_outline_light)));
        amountCard.setStrokeWidth(dp(context, 1));
        amountCard.setRadius(dp(context, 14));
        amountCard.setCardElevation(0f);
        amountCard.setUseCompatPadding(false);

        LinearLayout amountContent = new LinearLayout(context);
        amountContent.setOrientation(LinearLayout.VERTICAL);
        amountContent.setPadding(dp(context, 16), dp(context, 14),
                dp(context, 16), dp(context, 14));

        TextView amountLabel = new TextView(context);
        int amountLabelRes = item.type == 1
                ? (outgoing ? R.string.history_detail_p2p_gross_amount_xtu
                : R.string.history_detail_p2p_net_amount_xtu)
                : R.string.history_detail_amount_xtu;
        amountLabel.setText(amountLabelRes);
        amountLabel.setTextColor(resolveThemeColor(context,
                com.google.android.material.R.attr.colorOnSurfaceVariant,
                ContextCompat.getColor(context, R.color.onex_muted_light)));
        amountLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        amountLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));

        TextView amount = new TextView(context);
        String detailAmount = item.type == 1 && outgoing
                ? P2pTransferAmounts.grossSenderDebitXtu(item.amountXtu, item.feesXtu)
                : TransactionHistoryAdapter.safe(item.amountXtu);
        amount.setText(TransactionHistoryAdapter.signedAmount(
                DecimalAmountFormatter.normalizeOrOriginal(detailAmount), outgoing, incoming) + " XTU");
        amount.setTextColor(directionColor);
        amount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 25);
        amount.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        amount.setLetterSpacing(0.01f);
        amount.setPadding(0, dp(context, 4), 0, 0);
        amountContent.addView(amountLabel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        amountContent.addView(amount, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        amountCard.addView(amountContent, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams amountCardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        amountCardParams.bottomMargin = dp(context, 12);
        content.addView(amountCard, amountCardParams);

        addRow(context, content, R.string.history_detail_direction,
                context.getString(TransactionHistoryAdapter.directionLabel(item, username)), directionColor);
        addRow(context, content, R.string.history_detail_type,
                context.getString(TransactionHistoryAdapter.operationLabel(item.type)), 0);
        addRow(context, content, R.string.history_detail_id, item.transactionId, 0);
        addRow(context, content, R.string.history_detail_sender, item.sender, 0);
        addRow(context, content, R.string.history_detail_receiver, item.receiver, 0);
        int initialAmountLabel = item.type == 1
                ? R.string.history_detail_p2p_net_initial
                : R.string.history_detail_amount_initial;
        int xtuFeeLabel = item.type == 1
                ? R.string.history_detail_p2p_recipient_fee_xtu
                : R.string.history_detail_fees_xtu;
        int initialFeeLabel = item.type == 1
                ? R.string.history_detail_p2p_recipient_fee_initial
                : R.string.history_detail_fees_initial;
        addRow(context, content, initialAmountLabel, item.amountInitialAsset, 0);
        addRow(context, content, xtuFeeLabel, item.feesXtu, 0);
        addRow(context, content, initialFeeLabel, item.feesInitialAsset, 0);
        addRow(context, content, R.string.history_detail_unit_price, item.unitPrice, 0);
        addRow(context, content, R.string.history_detail_date,
                TransactionHistoryAdapter.formatDate(context, item.recordedAtUtc), 0);
        addRow(context, content, R.string.history_detail_reference, item.reference, 0);

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(false);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setPadding(0, 0, dp(context, 2), dp(context, 4));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // The four-argument Builder.setView overload is deprecated on current Android APIs.
        // Keep the same visual inset with a normal container and the non-deprecated setView.
        FrameLayout dialogContent = new FrameLayout(context);
        dialogContent.setPadding(dp(context, 22), dp(context, 8),
                dp(context, 22), dp(context, 4));
        dialogContent.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(context.getString(R.string.history_detail_title, item.transactionId))
                .setView(dialogContent)
                .setPositiveButton(R.string.close, (dialogInterface, which) -> dialogInterface.dismiss())
                .create();
        dialog.show();

        Window window = dialog.getWindow();
        if (window != null) {
            DisplayMetrics metrics = context.getResources().getDisplayMetrics();
            int desiredWidth = metrics.widthPixels - dp(context, 40);
            int maxWidth = dp(context, 520);
            int width = Math.max(dp(context, 280), Math.min(desiredWidth, maxWidth));
            window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private static void addRow(Context context, LinearLayout parent, int labelRes,
                               String rawValue, int valueColor) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(context, 2), dp(context, 9), dp(context, 2), dp(context, 9));

        TextView label = new TextView(context);
        label.setText(labelRes);
        label.setTextColor(resolveThemeColor(context,
                com.google.android.material.R.attr.colorOnSurfaceVariant,
                ContextCompat.getColor(context, R.color.onex_muted_light)));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        label.setLetterSpacing(0.015f);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));

        TextView value = new TextView(context);
        value.setText(TransactionHistoryAdapter.safe(rawValue));
        value.setTextColor(valueColor != 0 ? valueColor
                : resolveThemeColor(context, com.google.android.material.R.attr.colorOnSurface,
                        resolvePrimaryTextColor(context)));
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        value.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        value.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_HIGH_QUALITY);
        value.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NORMAL);
        value.setTextIsSelectable(false);
        value.setPadding(0, dp(context, 3), 0, 0);
        row.addView(label, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(value, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View divider = new View(context);
        divider.setBackgroundColor(ContextCompat.getColor(context, R.color.history_detail_divider));
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 1));
        dividerParams.leftMargin = dp(context, 2);
        dividerParams.rightMargin = dp(context, 2);
        parent.addView(divider, dividerParams);
    }

    private static int resolvePrimaryTextColor(Context context) {
        return resolveThemeColor(context, android.R.attr.textColorPrimary,
                ContextCompat.getColor(context, R.color.onex_text_light));
    }

    private static int resolveThemeColor(Context context, int attribute, int fallback) {
        TypedValue value = new TypedValue();
        if (!context.getTheme().resolveAttribute(attribute, value, true)) return fallback;
        if (value.resourceId != 0) {
            try {
                return ContextCompat.getColor(context, value.resourceId);
            } catch (RuntimeException invalidColorResource) {
                FailureLogManager.recordJavaException(context.getApplicationContext(),
                        "Resolving a transaction detail theme color", invalidColorResource);
            }
        }
        return value.data != 0 ? value.data : fallback;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
