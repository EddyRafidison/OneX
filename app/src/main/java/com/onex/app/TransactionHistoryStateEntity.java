package com.onex.app;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** Per-account sync cursors for new transactions and lazy older-history pagination. */
@Entity(tableName = "onex_transaction_history_state")
public class TransactionHistoryStateEntity {
    @PrimaryKey @NonNull public String username = "";
    @NonNull public String newestCursorUtc = "";
    @NonNull public String newestCursorId = "";
    @NonNull public String oldestCursorUtc = "";
    @NonNull public String oldestCursorId = "";
    public boolean hasOlder;
}
