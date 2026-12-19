package com.onex.app;

import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import com.google.android.material.button.MaterialButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** RecyclerView adapter for persisted OneX request and Java failure records. */
public final class FailureLogAdapter extends RecyclerView.Adapter<FailureLogAdapter.Holder> {
    public interface CopyListener {
        void onCopy(FailureLogManager.FailureRecord record);
    }

    private final Context context;
    private final CopyListener copyListener;
    private final List<FailureLogManager.FailureRecord> items = new ArrayList<>();

    public FailureLogAdapter(Context context, CopyListener copyListener) {
        this.context = context;
        this.copyListener = copyListener;
    }

    public void submitItems(List<FailureLogManager.FailureRecord> records) {
        items.clear();
        if (records != null) items.addAll(records);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.row_failure, parent, false);
        return new Holder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        FailureLogManager.FailureRecord item = items.get(position);
        boolean server = FailureLogManager.TYPE_SERVER.equals(item.type);
        holder.type.setText(server ? R.string.failure_type_server : R.string.failure_type_java);
        holder.date.setText(DateFormat.getDateTimeInstance(
                DateFormat.MEDIUM, DateFormat.MEDIUM).format(new Date(item.occurredAt)));
        holder.reason.setText(item.reason);
        holder.details.setText(item.details);
        holder.details.setVisibility(TextUtils.isEmpty(item.details) ? View.GONE : View.VISIBLE);
        holder.copy.setText(R.string.failure_copy);
        holder.copy.setOnClickListener(view -> {
            if (copyListener != null) copyListener.onCopy(item);
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final TextView type;
        final TextView date;
        final TextView reason;
        final TextView details;
        final MaterialButton copy;

        Holder(@NonNull View itemView) {
            super(itemView);
            type = itemView.findViewById(R.id.tvFailureType);
            date = itemView.findViewById(R.id.tvFailureDate);
            reason = itemView.findViewById(R.id.tvFailureReason);
            details = itemView.findViewById(R.id.tvFailureDetails);
            copy = itemView.findViewById(R.id.btnFailureCopy);
        }
    }
}
