package com.onex.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/** Full-content notification rows shared by the Home popup and full inbox. */
public final class NotificationRowAdapter
        extends RecyclerView.Adapter<NotificationRowAdapter.ViewHolder> {
    public interface OnNotificationClickListener {
        void onNotificationClick(@NonNull NotificationEntity notification);
    }

    private final Context context;
    private final boolean french;
    private final OnNotificationClickListener listener;
    private final List<NotificationEntity> items = new ArrayList<>();

    public NotificationRowAdapter(@NonNull Context context,
                                  @NonNull OnNotificationClickListener listener) {
        this.context = context;
        this.listener = listener;
        String language = AppLocale.primaryLanguage(context);
        french = "fr".equalsIgnoreCase(language);
        setHasStableIds(false);
    }

    public void submitItems(List<NotificationEntity> notifications) {
        items.clear();
        if (notifications != null) items.addAll(notifications);
        notifyDataSetChanged();
    }

    public void appendItems(List<NotificationEntity> notifications) {
        if (notifications == null || notifications.isEmpty()) return;
        int start = items.size();
        items.addAll(notifications);
        notifyItemRangeInserted(start, notifications.size());
    }

    public int getItemCountValue() {
        return items.size();
    }

    public NotificationEntity getItem(int position) {
        return position >= 0 && position < items.size() ? items.get(position) : null;
    }

    public void markRead(@NonNull String notificationId) {
        for (int i = 0; i < items.size(); i++) {
            NotificationEntity item = items.get(i);
            if (notificationId.equals(item.notificationId) && !item.isRead) {
                item.isRead = true;
                notifyItemChanged(i);
                return;
            }
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.row_notification, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        NotificationEntity item = items.get(position);
        holder.title.setText(item.getTitle(french));
        holder.body.setText(item.getBody(french));
        holder.title.setSingleLine(false);
        holder.body.setSingleLine(false);
        holder.title.setMaxLines(Integer.MAX_VALUE);
        holder.body.setMaxLines(Integer.MAX_VALUE);
        holder.title.setEllipsize(null);
        holder.body.setEllipsize(null);
        holder.time.setText(NotificationDateFormatter.formatLocal(context, item.createdAtUtc));
        holder.unreadDot.setVisibility(item.isRead ? View.INVISIBLE : View.VISIBLE);
        holder.title.setTypeface(null, item.isRead ? android.graphics.Typeface.NORMAL
                : android.graphics.Typeface.BOLD);
        String description = item.getTitle(french) + ". " + item.getBody(french);
        if (!item.isRead) {
            description += ". " + context.getString(R.string.notifications_unread_accessibility);
        }
        holder.itemView.setContentDescription(description);
        int iconRes = iconForCategory(item.category);
        holder.icon.setImageResource(iconRes);
        int tint = ContextCompat.getColor(context, colorForCategory(item.category));
        holder.icon.setImageTintList(ColorStateList.valueOf(tint));
        holder.itemView.setOnClickListener(view -> listener.onNotificationClick(item));
    }

    static int iconForCategory(String category) {
        switch (category) {
            case "remuneration": return R.drawable.ic_seed;
            case "transaction": return R.drawable.ic_history;
            case "deposit": return R.drawable.ic_download;
            case "withdrawal": return R.drawable.to_wallet;
            case "seller": return R.drawable.to_store;
            case "security": return R.drawable.ic_password;
            case "legal": return R.drawable.ic_terms;
            default: return R.drawable.ic_account_info;
        }
    }

    static int colorForCategory(String category) {
        switch (category) {
            case "remuneration": return R.color.onex_secondary;
            case "transaction": return R.color.onex_primary;
            case "deposit": return R.color.history_incoming;
            case "withdrawal": return R.color.action_withdraw_end;
            case "seller": return R.color.action_sell_end;
            case "security": return R.color.onex_error;
            case "legal": return R.color.balance_root_badge_text;
            default: return R.color.onex_muted_light;
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView title;
        final TextView body;
        final TextView time;
        final View unreadDot;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            icon = itemView.findViewById(R.id.ivNotificationIcon);
            title = itemView.findViewById(R.id.tvNotificationTitle);
            body = itemView.findViewById(R.id.tvNotificationBody);
            time = itemView.findViewById(R.id.tvNotificationTime);
            unreadDot = itemView.findViewById(R.id.viewNotificationUnreadDot);
        }
    }
}
