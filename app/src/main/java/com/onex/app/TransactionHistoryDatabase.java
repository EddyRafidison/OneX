package com.onex.app;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

@Database(
        entities = {TransactionEntity.class, TransactionHistoryStateEntity.class},
        version = 1,
        exportSchema = false
)
public abstract class TransactionHistoryDatabase extends RoomDatabase {
    private static volatile TransactionHistoryDatabase INSTANCE;

    public abstract TransactionHistoryDao transactionHistoryDao();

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
                            .build();
                    INSTANCE = instance;
                }
            }
        }
        return instance;
    }
}
