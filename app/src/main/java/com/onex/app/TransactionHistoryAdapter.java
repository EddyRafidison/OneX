package com.onex.app;

import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.text.DateFormat;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

final class TransactionHistoryAdapter extends RecyclerView.Adapter<TransactionHistoryAdapter.Holder> {
    interface OnTransactionClickListener {
        void onTransactionClick(@NonNull TransactionEntity transaction);
    }

    private final List<TransactionEntity> items = new ArrayList<>();
    private final String username;
    private final OnTransactionClickListener clickListener;

    TransactionHistoryAdapter(String username, OnTransactionClickListener clickListener) {
        this.username = username == null ? "" : username.trim();
        this.clickListener = clickListener;
        setHasStableIds(false);
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.row_transaction_history, parent, false);
        return new Holder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        bindHolder(holder, items.get(position), username, clickListener);
    }

    /** Creates one fully bound row for the short Home preview inside its parent ScrollView. */
    static View createStandaloneRow(@NonNull ViewGroup parent,
                                    @NonNull TransactionEntity transaction,
                                    @NonNull String username,
                                    @Nullable OnTransactionClickListener clickListener) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.row_transaction_history, parent, false);
        bindHolder(new Holder(view), transaction, username, clickListener);
        return view;
    }

    private static void bindHolder(@NonNull Holder holder, @NonNull TransactionEntity item,
                                   @NonNull String username,
                                   @Nullable OnTransactionClickListener clickListener) {
        Context context = holder.itemView.getContext();
        boolean outgoing = isOutgoing(item, username);
        boolean incoming = isIncoming(item, username);

        holder.title.setText(context.getString(R.string.history_transaction_number, item.transactionId));
        holder.direction.setText(context.getString(directionLabel(item, username)));
        int directionColor = ContextCompat.getColor(context,
                outgoing ? R.color.history_outgoing : incoming ? R.color.history_incoming
                        : R.color.history_direction_unknown);
        holder.direction.setTextColor(directionColor);
        String displayAmount = item.type == 1 && outgoing
                ? P2pTransferAmounts.grossSenderDebitXtu(item.amountXtu, item.feesXtu)
                : safe(item.amountXtu);
        holder.amount.setText(signedAmount(
                DecimalAmountFormatter.normalizeOrOriginal(displayAmount), outgoing, incoming) + " XTU");
        holder.amount.setTextColor(directionColor);

        if (outgoing) {
            holder.counterparty.setText(context.getString(R.string.history_to_account, safe(item.receiver)));
        } else if (incoming) {
            holder.counterparty.setText(context.getString(R.string.history_from_account, safe(item.sender)));
        } else {
            holder.counterparty.setText(context.getString(R.string.history_counterparty_unknown));
        }
        if (item.type == 1) {
            String feeFactor = RecipientFeeFactorFormatter.forP2pTransaction(
                    item.recipientFeeRatePercent, item.amountInitialAsset, item.feesInitialAsset);
            holder.fees.setText(context.getString(R.string.history_recipient_fee_factor, feeFactor));
        } else {
            holder.fees.setText(context.getString(R.string.history_fees_xtu, safe(item.feesXtu)));
        }
        holder.date.setText(formatDate(context, item.recordedAtUtc));
        holder.itemView.setOnClickListener(view -> {
            if (clickListener != null) clickListener.onTransactionClick(item);
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    void replaceAll(List<TransactionEntity> transactions) {
        items.clear();
        if (transactions != null) items.addAll(transactions);
        notifyDataSetChanged();
    }

    void append(List<TransactionEntity> transactions) {
        if (transactions == null || transactions.isEmpty()) return;
        int start = items.size();
        items.addAll(transactions);
        notifyItemRangeInserted(start, transactions.size());
    }

    static boolean isOutgoing(TransactionEntity item, String username) {
        return item != null && !TextUtils.isEmpty(username)
                && username.equalsIgnoreCase(safe(item.sender));
    }

    static boolean isIncoming(TransactionEntity item, String username) {
        return item != null && !TextUtils.isEmpty(username)
                && username.equalsIgnoreCase(safe(item.receiver));
    }

    static int directionLabel(TransactionEntity item, String username) {
        if (isOutgoing(item, username)) return R.string.history_direction_outgoing;
        if (isIncoming(item, username)) return R.string.history_direction_incoming;
        return R.string.history_direction_unknown;
    }

    static int operationLabel(int type) {
        switch (type) {
            case 1: return R.string.history_type_p2p;
            case 2: return R.string.history_type_deposit;
            case 3: return R.string.history_type_seller;
            case 4: return R.string.history_type_welcome_bonus;
            case 5: return R.string.history_type_wallet_withdrawal;
            case 6: return R.string.history_type_reserve_expense;
            case 7: return R.string.history_type_reserve_recovery;
            default: return R.string.history_type_other;
        }
    }

    static String signedAmount(String amount, boolean outgoing, boolean incoming) {
        String value = safe(amount);
        if (value.isEmpty()) value = "0";
        // Remove an existing sign before applying the direction-specific sign.
        // Manual checks avoid regex escaping issues in Java string literals.
        if (value.startsWith("+") || value.startsWith("-") || value.startsWith("−")) {
            value = value.substring(1);
        }
        if (outgoing) return "−" + value;
        if (incoming) return "+" + value;
        return value;
    }

    static String safe(String value) {
        return value == null || value.trim().isEmpty() || "null".equalsIgnoreCase(value.trim())
                ? "—" : DecimalAmountFormatter.normalizeOrOriginal(value.trim());
    }

    static String formatDate(Context context, long epochMillis) {
        if (epochMillis <= 0L) return "—";
        try {
            Locale appLocale = Locale.getDefault();
            if (context != null && context.getResources() != null) {
                appLocale = AppLocale.primaryLocale(context);
            }
            DateFormat display = DateFormat.getDateTimeInstance(
                    DateFormat.MEDIUM, DateFormat.SHORT, appLocale);
            display.setTimeZone(TimeZone.getDefault());
            return display.format(new Date(epochMillis));
        } catch (RuntimeException invalidTimestamp) {
            if (context != null) {
                FailureLogManager.recordJavaException(context.getApplicationContext(),
                        "Formatting an administrative announcement timestamp", invalidTimestamp);
            }
            return "—";
        }
    }

    static String formatDate(Context context, String utc) {
        if (utc == null || utc.trim().isEmpty()) return "—";
        try {
            Date parsed = parseUtcDate(utc.trim());
            if (parsed == null) return utc;

            Locale appLocale = Locale.getDefault();
            if (context != null && context.getResources() != null) {
                appLocale = AppLocale.primaryLocale(context);
            }
            DateFormat display = DateFormat.getDateTimeInstance(
                    DateFormat.MEDIUM, DateFormat.SHORT, appLocale);
            display.setTimeZone(TimeZone.getDefault());
            return display.format(parsed);
        } catch (RuntimeException invalidTimestamp) {
            if (context != null) {
                FailureLogManager.recordJavaException(context.getApplicationContext(),
                        "Formatting a transaction history timestamp", invalidTimestamp);
            }
            return utc;
        }
    }

    private static Date parseUtcDate(String value) {
        String[] patterns = {
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'"
        };
        for (String pattern : patterns) {
            SimpleDateFormat parser = new SimpleDateFormat(pattern, Locale.US);
            parser.setLenient(false);
            parser.setTimeZone(TimeZone.getTimeZone("UTC"));
            ParsePosition position = new ParsePosition(0);
            Date parsed = parser.parse(value, position);
            if (parsed != null && position.getIndex() == value.length()
                    && parser.format(parsed).equals(value)) return parsed;
        }
        return null;
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final TextView title;
        final TextView direction;
        final TextView amount;
        final TextView counterparty;
        final TextView fees;
        final TextView date;

        Holder(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.tvHistoryTransactionTitle);
            direction = itemView.findViewById(R.id.tvHistoryDirection);
            amount = itemView.findViewById(R.id.tvHistoryAmount);
            counterparty = itemView.findViewById(R.id.tvHistoryCounterparty);
            fees = itemView.findViewById(R.id.tvHistoryFees);
            date = itemView.findViewById(R.id.tvHistoryDate);
        }
    }
}
