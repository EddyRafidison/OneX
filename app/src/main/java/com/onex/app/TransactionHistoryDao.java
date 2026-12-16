package com.onex.app;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface TransactionHistoryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertIgnoringDuplicates(List<TransactionEntity> transactions);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void saveSyncState(TransactionHistoryStateEntity state);

    @Query("SELECT * FROM onex_transaction_history_state WHERE username=:username LIMIT 1")
    TransactionHistoryStateEntity getSyncState(String username);

    @Query("SELECT * FROM onex_transactions WHERE username=:username ORDER BY recorded_at_utc DESC, transaction_id_sort DESC LIMIT :limit OFFSET :offset")
    List<TransactionEntity> getStoredPage(String username, int limit, int offset);

    @Query("SELECT COUNT(*) FROM onex_transactions WHERE username=:username")
    int getStoredCount(String username);

    @Query("SELECT * FROM onex_transactions WHERE username=:username AND (recorded_at_utc<:beforeUtc OR (recorded_at_utc=:beforeUtc AND transaction_id_sort<:beforeIdSort)) ORDER BY recorded_at_utc DESC, transaction_id_sort DESC LIMIT :limit")
    List<TransactionEntity> getStoredPageBefore(String username, String beforeUtc,
                                                String beforeIdSort, int limit);

    /**
     * Local search. direction: 0=all, 1=incoming, 2=outgoing.
     * For directional searches, the username term is matched against the counterparty.
     */
    @Query("SELECT * FROM onex_transactions WHERE username=:account " +
            "AND (:direction=0 OR (:direction=1 AND LOWER(receiver)=LOWER(:account)) " +
            "OR (:direction=2 AND LOWER(sender)=LOWER(:account))) " +
            "AND (:counterparty='' OR " +
            "(:direction=0 AND (instr(LOWER(sender), LOWER(:counterparty))>0 " +
            "OR instr(LOWER(receiver), LOWER(:counterparty))>0)) OR " +
            "(:direction=1 AND instr(LOWER(sender), LOWER(:counterparty))>0) OR " +
            "(:direction=2 AND instr(LOWER(receiver), LOWER(:counterparty))>0)) " +
            "ORDER BY recorded_at_utc DESC, transaction_id_sort DESC LIMIT :limit OFFSET :offset")
    List<TransactionEntity> searchLocal(String account, String counterparty, int direction,
                                       int limit, int offset);

    @Query("SELECT COUNT(*) FROM onex_transactions WHERE username=:account " +
            "AND (:direction=0 OR (:direction=1 AND LOWER(receiver)=LOWER(:account)) " +
            "OR (:direction=2 AND LOWER(sender)=LOWER(:account))) " +
            "AND (:counterparty='' OR " +
            "(:direction=0 AND (instr(LOWER(sender), LOWER(:counterparty))>0 " +
            "OR instr(LOWER(receiver), LOWER(:counterparty))>0)) OR " +
            "(:direction=1 AND instr(LOWER(sender), LOWER(:counterparty))>0) OR " +
            "(:direction=2 AND instr(LOWER(receiver), LOWER(:counterparty))>0))")
    int countLocalSearch(String account, String counterparty, int direction);
}
