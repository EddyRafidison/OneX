package com.onex.app;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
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
    private final List<TransactionEntity> items = new ArrayList<>();
    private final String username;

    TransactionHistoryAdapter(String username) {
        this.username = username == null ? "" : username;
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
        TransactionEntity item = items.get(position);
        holder.title.setText(holder.itemView.getContext().getString(
                R.string.history_transaction_number, item.transactionId));
        holder.amount.setText(holder.itemView.getContext().getString(
                R.string.history_amount_xtu, item.amountXtu));
        String counterparty;
        if (item.sender.equalsIgnoreCase(username)) {
            counterparty = holder.itemView.getContext().getString(
                    R.string.history_to_account, item.receiver);
        } else {
            counterparty = holder.itemView.getContext().getString(
                    R.string.history_from_account, item.sender);
        }
        holder.counterparty.setText(counterparty);
        holder.fees.setText(holder.itemView.getContext().getString(
                R.string.history_fees_xtu, item.feesXtu));
        holder.date.setText(formatDate(holder.itemView.getContext(), item.recordedAtUtc));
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

    private String formatDate(Context context, String utc) {
        if (utc == null || utc.trim().isEmpty()) return "";
        try {
            // Server timestamps are persisted and compared as UTC. Parse them explicitly in
            // UTC, then format with the device's current system timezone. This is display-only:
            // Room data and synchronization cursors remain unchanged.
            SimpleDateFormat parser = new SimpleDateFormat(
                    "yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            parser.setLenient(false);
            parser.setTimeZone(TimeZone.getTimeZone("UTC"));
            ParsePosition position = new ParsePosition(0);
            Date parsed = parser.parse(utc, position);
            if (parsed == null || position.getIndex() != utc.length()
                    || !parser.format(parsed).equals(utc)) return utc;

            Locale appLocale = Locale.getDefault();
            if (context != null && context.getResources() != null
                    && !context.getResources().getConfiguration().getLocales().isEmpty()) {
                appLocale = context.getResources().getConfiguration().getLocales().get(0);
            }
            DateFormat display = DateFormat.getDateTimeInstance(
                    DateFormat.MEDIUM, DateFormat.SHORT, appLocale);
            display.setTimeZone(TimeZone.getDefault());
            return display.format(parsed);
        } catch (RuntimeException invalidTimestamp) {
            return utc;
        }
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final TextView title;
        final TextView amount;
        final TextView counterparty;
        final TextView fees;
        final TextView date;

        Holder(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.tvHistoryTransactionTitle);
            amount = itemView.findViewById(R.id.tvHistoryAmount);
            counterparty = itemView.findViewById(R.id.tvHistoryCounterparty);
            fees = itemView.findViewById(R.id.tvHistoryFees);
            date = itemView.findViewById(R.id.tvHistoryDate);
        }
    }
}
