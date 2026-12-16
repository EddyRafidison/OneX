package com.onex.app;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** Per-account notification cursors and server unread state. */
@Entity(tableName = "onex_notification_sync_state")
public class NotificationSyncStateEntity {
    @PrimaryKey @NonNull public String username = "";
    @NonNull @ColumnInfo(name = "newest_cursor_utc") public String newestCursorUtc = "";
    @NonNull @ColumnInfo(name = "newest_cursor_id") public String newestCursorId = "";
    @NonNull @ColumnInfo(name = "oldest_cursor_utc") public String oldestCursorUtc = "";
    @NonNull @ColumnInfo(name = "oldest_cursor_id") public String oldestCursorId = "";
    @ColumnInfo(name = "has_older") public boolean hasOlder;
    @ColumnInfo(name = "initial_sync_complete") public boolean initialSyncComplete;
    @NonNull @ColumnInfo(name = "notifications_revision") public String notificationsRevision = "0";
    @ColumnInfo(name = "server_unread_count") public int serverUnreadCount;
    @ColumnInfo(name = "pending_read_all_sync") public boolean pendingReadAllSync;
    @ColumnInfo(name = "access_revoked") public boolean accessRevoked;
}
