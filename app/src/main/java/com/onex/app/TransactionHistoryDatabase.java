package com.onex.app;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

@Database(
        entities = {TransactionEntity.class, TransactionHistoryStateEntity.class,
            NotificationEntity.class, NotificationSyncStateEntity.class},
        version = 4,
        exportSchema = false
)
public abstract class TransactionHistoryDatabase extends RoomDatabase {
    private static volatile TransactionHistoryDatabase INSTANCE;

    /** Adds the in-app inbox without touching transaction history or its existing cursors. */
    private static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `onex_notifications` ("
                    + "`username` TEXT NOT NULL, "
                    + "`notification_id` TEXT NOT NULL, "
                    + "`notification_id_sort` TEXT NOT NULL, "
                    + "`event_key` TEXT NOT NULL, "
                    + "`category` TEXT NOT NULL, "
                    + "`reason_code` TEXT NOT NULL, "
                    + "`title_en` TEXT NOT NULL, "
                    + "`title_fr` TEXT NOT NULL, "
                    + "`body_en` TEXT NOT NULL, "
                    + "`body_fr` TEXT NOT NULL, "
                    + "`payload_json` TEXT, "
                    + "`created_at_utc` TEXT NOT NULL, "
                    + "`read_at_utc` TEXT, "
                    + "`is_read` INTEGER NOT NULL, "
                    + "`pending_read_sync` INTEGER NOT NULL, "
                    + "PRIMARY KEY(`username`, `notification_id`))");
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_onex_notifications_username_created_at_utc_notification_id_sort` "
                    + "ON `onex_notifications` (`username`, `created_at_utc`, `notification_id_sort`)");
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_onex_notifications_username_is_read_pending_read_sync` "
                    + "ON `onex_notifications` (`username`, `is_read`, `pending_read_sync`)");
            db.execSQL("CREATE TABLE IF NOT EXISTS `onex_notification_sync_state` ("
                    + "`username` TEXT NOT NULL, "
                    + "`newest_cursor_utc` TEXT NOT NULL, "
                    + "`newest_cursor_id` TEXT NOT NULL, "
                    + "`oldest_cursor_utc` TEXT NOT NULL, "
                    + "`oldest_cursor_id` TEXT NOT NULL, "
                    + "`has_older` INTEGER NOT NULL, "
                    + "`initial_sync_complete` INTEGER NOT NULL, "
                    + "`notifications_revision` TEXT NOT NULL, "
                    + "`server_unread_count` INTEGER NOT NULL, "
                    + "`pending_read_all_sync` INTEGER NOT NULL, "
                    + "`access_revoked` INTEGER NOT NULL, "
                    + "PRIMARY KEY(`username`))");
        }
    };

    /** Stores every cached activity ID and cursor in the same fixed-width 20-digit form. */
    private static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            final String zeroes = "00000000000000000000";
            db.execSQL("UPDATE onex_transactions SET "
                    + "transaction_id=substr(? || transaction_id,-20,20), "
                    + "transaction_id_sort=substr(? || transaction_id,-20,20) "
                    + "WHERE length(transaction_id) BETWEEN 1 AND 20 "
                    + "AND transaction_id NOT GLOB '*[^0-9]*'", new Object[]{zeroes, zeroes});
            db.execSQL("UPDATE onex_transaction_history_state SET "
                    + "newest_cursor_id=substr(? || newest_cursor_id,-20,20) "
                    + "WHERE length(newest_cursor_id) BETWEEN 1 AND 20 "
                    + "AND newest_cursor_id NOT GLOB '*[^0-9]*'", new Object[]{zeroes});
            db.execSQL("UPDATE onex_transaction_history_state SET "
                    + "oldest_cursor_id=substr(? || oldest_cursor_id,-20,20) "
                    + "WHERE length(oldest_cursor_id) BETWEEN 1 AND 20 "
                    + "AND oldest_cursor_id NOT GLOB '*[^0-9]*'", new Object[]{zeroes});
        }
    };

    /** Stores the transaction-time P2P recipient fee rate returned by the server. */
    private static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE `onex_transactions` ADD COLUMN `recipient_fee_rate_percent` TEXT NOT NULL DEFAULT ''");
        }
    };

    public abstract TransactionHistoryDao transactionHistoryDao();

    public abstract NotificationDao notificationDao();

    @NonNull
    public static TransactionHistoryDatabase getInstance(@NonNull Context context) {
        TransactionHistoryDatabase instance = INSTANCE;
        if (instance == null) {
            synchronized (TransactionHistoryDatabase.class) {
                instance = INSTANCE;
                if (instance == null) {
                    instance = Room.databaseBuilder(
                                    context.getApplicationContext(),
                                    TransactionHistoryDatabase.class,
                                    "onex_transaction_history.db")
                            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                            .build();
                    INSTANCE = instance;
                }
            }
        }
        return instance;
    }
}
