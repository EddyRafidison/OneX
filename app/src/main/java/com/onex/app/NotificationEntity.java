package com.onex.app;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;

/** Persisted inbox item. username is part of the key to isolate multiple OneX accounts. */
@Entity(
        tableName = "onex_notifications",
        primaryKeys = {"username", "notification_id"},
        indices = {
                @Index(value = {"username", "created_at_utc", "notification_id_sort"}),
                @Index(value = {"username", "is_read", "pending_read_sync"})
        }
)
public class NotificationEntity {
    @NonNull public String username = "";
    @NonNull @ColumnInfo(name = "notification_id") public String notificationId = "";
    @NonNull @ColumnInfo(name = "notification_id_sort") public String notificationIdSort = "";
    @NonNull @ColumnInfo(name = "event_key") public String eventKey = "";
    @NonNull public String category = "account";
    @NonNull @ColumnInfo(name = "reason_code") public String reasonCode = "account_event";
    @NonNull @ColumnInfo(name = "title_en") public String titleEn = "OneX Account Update";
    @NonNull @ColumnInfo(name = "title_fr") public String titleFr = "Information sur votre compte OneX";
    @NonNull @ColumnInfo(name = "body_en") public String bodyEn = "Open OneX to view this update.";
    @NonNull @ColumnInfo(name = "body_fr") public String bodyFr = "Ouvrez OneX pour consulter cette information.";
    @ColumnInfo(name = "payload_json") public String payloadJson;
    @NonNull @ColumnInfo(name = "created_at_utc") public String createdAtUtc = "";
    @ColumnInfo(name = "read_at_utc") public String readAtUtc;
    @ColumnInfo(name = "is_read") public boolean isRead;
    @ColumnInfo(name = "pending_read_sync") public boolean pendingReadSync;

    public String getTitle(boolean french) {
        return french ? titleFr : titleEn;
    }

    public String getBody(boolean french) {
        return french ? bodyFr : bodyEn;
    }
}
