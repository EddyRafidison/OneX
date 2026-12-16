package com.onex.app;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface NotificationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void saveNotification(NotificationEntity notification);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void saveNotifications(List<NotificationEntity> notifications);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void saveSyncState(NotificationSyncStateEntity state);

    @Query("SELECT * FROM onex_notification_sync_state WHERE username=:username LIMIT 1")
    NotificationSyncStateEntity getSyncState(String username);

    @Query("SELECT * FROM onex_notifications WHERE username=:username "
            + "ORDER BY created_at_utc DESC, notification_id_sort DESC LIMIT :limit")
    List<NotificationEntity> getRecent(String username, int limit);

    @Query("SELECT * FROM onex_notifications WHERE username=:username "
            + "ORDER BY created_at_utc DESC, notification_id_sort DESC LIMIT :limit OFFSET :offset")
    List<NotificationEntity> getPage(String username, int limit, int offset);

    @Query("SELECT * FROM onex_notifications WHERE username=:username AND notification_id=:notificationId LIMIT 1")
    NotificationEntity getById(String username, String notificationId);

    @Query("SELECT COUNT(*) FROM onex_notifications WHERE username=:username AND is_read=0")
    int countLocallyUnread(String username);

    @Query("SELECT COUNT(*) FROM onex_notifications WHERE username=:username AND pending_read_sync=1")
    int countPendingReads(String username);

    @Query("SELECT notification_id FROM onex_notifications WHERE username=:username "
            + "AND pending_read_sync=1 ORDER BY created_at_utc ASC, notification_id_sort ASC LIMIT :limit")
    List<String> getPendingReadIds(String username, int limit);

    @Query("UPDATE onex_notifications SET is_read=1, read_at_utc=:readAtUtc, pending_read_sync=1 "
            + "WHERE username=:username AND notification_id=:notificationId AND is_read=0")
    int markReadLocally(String username, String notificationId, String readAtUtc);

    @Query("UPDATE onex_notifications SET is_read=1, read_at_utc=COALESCE(read_at_utc,:readAtUtc), pending_read_sync=1 "
            + "WHERE username=:username AND is_read=0")
    int markAllReadLocally(String username, String readAtUtc);

    @Query("UPDATE onex_notifications SET pending_read_sync=0 WHERE username=:username AND notification_id=:notificationId")
    void markReadSynced(String username, String notificationId);

    @Query("UPDATE onex_notifications SET pending_read_sync=0 WHERE username=:username")
    void clearPendingReads(String username);

    @Query("SELECT * FROM onex_notifications WHERE username=:username "
            + "AND (created_at_utc<:beforeUtc OR (created_at_utc=:beforeUtc AND notification_id_sort<:beforeIdSort)) "
            + "ORDER BY created_at_utc DESC, notification_id_sort DESC LIMIT :limit")
    List<NotificationEntity> getPageBefore(String username, String beforeUtc,
                                           String beforeIdSort, int limit);

    @Query("SELECT COUNT(*) FROM onex_notifications WHERE username=:username")
    int countAll(String username);
}
