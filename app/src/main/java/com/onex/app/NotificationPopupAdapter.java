package com.onex.app;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * ListPopupWindow adapter with complete, variable-height notification content
 * and a conditional See all footer.
 */
final class NotificationPopupAdapter extends BaseAdapter {
    interface Listener {
        void onNotificationClick(@NonNull NotificationEntity notification);
        void onSeeAllClick();
    }

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_NOTIFICATION = 1;
    private static final int TYPE_EMPTY = 2;
    private static final int TYPE_FOOTER = 3;
    private static final int HOME_PREVIEW_LIMIT = 4;
    private final Context context;
    private final Listener listener;
    private final boolean french;
    private final List<NotificationEntity> items = new ArrayList<>();
    private int unreadCount;
    private boolean showSeeAll;
    private boolean unavailable = true;

    NotificationPopupAdapter(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
        String language = AppLocale.primaryLanguage(context);
        french = "fr".equalsIgnoreCase(language);
    }

    void update(List<NotificationEntity> notifications, int unread,
                boolean isUnavailable) {
        items.clear();
        int total = notifications == null ? 0 : notifications.size();
        showSeeAll = total > HOME_PREVIEW_LIMIT;
        if (notifications != null) {
            for (int i = 0; i < total && i < HOME_PREVIEW_LIMIT; i++) {
                items.add(notifications.get(i));
            }
        }
        unreadCount = Math.max(0, unread);
        unavailable = isUnavailable;
        notifyDataSetChanged();
    }

    void dispatchClick(int position) {
        Object item = getItem(position);
        if (item instanceof NotificationEntity) {
            listener.onNotificationClick((NotificationEntity) item);
        } else if (getItemViewType(position) == TYPE_FOOTER) {
            listener.onSeeAllClick();
        }
    }


    @Override public int getCount() {
        int contentCount = items.isEmpty() ? 1 : items.size();
        return 1 + contentCount + (showSeeAll && !items.isEmpty() ? 1 : 0);
    }

    @Override public Object getItem(int position) {
        if (position == 0 || items.isEmpty()
                || (showSeeAll && position == getCount() - 1)) return null;
        int itemIndex = position - 1;
        return itemIndex >= 0 && itemIndex < items.size() ? items.get(itemIndex) : null;
    }

    @Override public long getItemId(int position) {
        Object item = getItem(position);
        return item instanceof NotificationEntity
                ? ((NotificationEntity) item).notificationId.hashCode() : position;
    }

    @Override public int getViewTypeCount() { return 4; }

    @Override public int getItemViewType(int position) {
        if (position == 0) return TYPE_HEADER;
        if (items.isEmpty()) return TYPE_EMPTY;
        if (showSeeAll && position == getCount() - 1) return TYPE_FOOTER;
        return TYPE_NOTIFICATION;
    }

    @Override public boolean isEnabled(int position) {
        int type = getItemViewType(position);
        return type == TYPE_NOTIFICATION || type == TYPE_FOOTER;
    }

    @Override public View getView(int position, View convertView, ViewGroup parent) {
        int type = getItemViewType(position);
        if (type == TYPE_HEADER) {
            View view = convertView;
            if (view == null) view = LayoutInflater.from(context)
                    .inflate(R.layout.item_notification_popup_header, parent, false);
            TextView title = view.findViewById(R.id.tvNotificationPopupHeader);
            TextView count = view.findViewById(R.id.tvNotificationPopupUnreadCount);
            title.setText(R.string.notifications_title);
            count.setText(context.getString(R.string.notifications_unread_count, unreadCount));
            return view;
        }
        if (type == TYPE_EMPTY) {
            View view = convertView;
            if (view == null) view = LayoutInflater.from(context)
                    .inflate(R.layout.item_notification_popup_empty, parent, false);
            TextView empty = view.findViewById(R.id.tvNotificationPopupEmpty);
            int messageRes = unavailable ? R.string.notifications_unavailable
                    : R.string.notifications_empty;
            empty.setText(messageRes);
            return view;
        }
        if (type == TYPE_FOOTER) {
            View view = convertView;
            if (view == null) view = LayoutInflater.from(context)
                    .inflate(R.layout.item_notification_popup_footer, parent, false);
            TextView footer = view.findViewById(R.id.tvNotificationPopupSeeAll);
            footer.setText(R.string.notifications_see_all);
            return view;
        }

        View view = convertView;
        if (view == null) view = LayoutInflater.from(context)
                .inflate(R.layout.row_notification, parent, false);
        NotificationEntity item = items.get(position - 1);
        NotificationRowAdapter.ViewHolder holder = new NotificationRowAdapter.ViewHolder(view);
        holder.title.setText(item.getTitle(french));
        holder.body.setText(item.getBody(french));
        holder.title.setMaxLines(Integer.MAX_VALUE);
        holder.body.setMaxLines(Integer.MAX_VALUE);
        holder.title.setEllipsize(null);
        holder.body.setEllipsize(null);
        holder.time.setText(NotificationDateFormatter.formatLocal(context, item.createdAtUtc));
        holder.unreadDot.setVisibility(item.isRead ? View.INVISIBLE : View.VISIBLE);
        holder.title.setTypeface(null, item.isRead ? android.graphics.Typeface.NORMAL
                : android.graphics.Typeface.BOLD);
        holder.icon.setImageResource(NotificationRowAdapter.iconForCategory(item.category));
        holder.icon.setImageTintList(android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(context,
                        NotificationRowAdapter.colorForCategory(item.category))));
        return view;
    }
}
