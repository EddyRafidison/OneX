package com.onex.app;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** Shows the complete locally stored transaction; opening details never calls the OneX. */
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
        content.setPadding(dp(context, 2), dp(context, 4), dp(context, 2), dp(context, 4));

        TextView amount = new TextView(context);
        amount.setText(TransactionHistoryAdapter.signedAmount(item.amountXtu, outgoing, incoming) + " XTU");
        amount.setTextColor(directionColor);
        amount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        amount.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        amount.setPadding(0, 0, 0, dp(context, 12));
        content.addView(amount);

        addRow(context, content, R.string.history_detail_direction,
                context.getString(TransactionHistoryAdapter.directionLabel(item, username)), directionColor);
        addRow(context, content, R.string.history_detail_type,
                context.getString(TransactionHistoryAdapter.operationLabel(item.type)), 0);
        addRow(context, content, R.string.history_detail_id, item.transactionId, 0);
        addRow(context, content, R.string.history_detail_sender, item.sender, 0);
        addRow(context, content, R.string.history_detail_receiver, item.receiver, 0);
        addRow(context, content, R.string.history_detail_amount_xtu, item.amountXtu, 0);
        addRow(context, content, R.string.history_detail_amount_initial, item.amountInitialAsset, 0);
        addRow(context, content, R.string.history_detail_fees_xtu, item.feesXtu, 0);
        addRow(context, content, R.string.history_detail_fees_initial, item.feesInitialAsset, 0);
        addRow(context, content, R.string.history_detail_unit_price, item.unitPrice, 0);
        addRow(context, content, R.string.history_detail_date,
                TransactionHistoryAdapter.formatDate(context, item.recordedAtUtc), 0);
        addRow(context, content, R.string.history_detail_reference, item.reference, 0);

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, dp(context, 2), 0);
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new MaterialAlertDialogBuilder(context)
                .setTitle(context.getString(R.string.history_detail_title, item.transactionId))
                .setView(scroll)
                .setPositiveButton(R.string.close, (dialog, which) -> dialog.dismiss())
                .show();
    }

    private static void addRow(Context context, LinearLayout parent, int labelRes,
                               String rawValue, int valueColor) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(context, 7), 0, dp(context, 7));

        TextView label = new TextView(context);
        label.setText(labelRes);
        label.setTextColor(ContextCompat.getColor(context, R.color.onex_muted_light));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));

        TextView value = new TextView(context);
        value.setText(TransactionHistoryAdapter.safe(rawValue));
        value.setTextColor(valueColor != 0 ? valueColor
                : resolvePrimaryTextColor(context));
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        value.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_HIGH_QUALITY);
        value.setTextIsSelectable(false);
        row.addView(label, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(value, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        android.view.View divider = new android.view.View(context);
        divider.setBackgroundColor(ContextCompat.getColor(context, R.color.history_detail_divider));
        parent.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 1)));
    }

    private static int resolvePrimaryTextColor(Context context) {
        TypedValue value = new TypedValue();
        if (context.getTheme().resolveAttribute(android.R.attr.textColorPrimary, value, true)) {
            if (value.resourceId != 0) {
                try {
                    return ContextCompat.getColor(context, value.resourceId);
                } catch (RuntimeException colorError) {
                    FailureLogManager.recordJavaException(context.getApplicationContext(),
                            "Resolving a transaction detail text color", colorError);
                }
            }
            return value.data;
        }
        return ContextCompat.getColor(context, R.color.onex_text_light);
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
