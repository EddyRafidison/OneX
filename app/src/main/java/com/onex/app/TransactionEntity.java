package com.onex.app;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;

/** Exact OneX transaction values; decimal amounts and unsigned IDs are stored as strings. */
@Entity(
        tableName = "onex_transactions",
        primaryKeys = {"username", "transaction_id"},
        indices = {
                @Index(value = {"username", "recorded_at_utc", "transaction_id_sort"}),
                @Index(value = {"username", "transaction_id_sort"})
        }
)
public class TransactionEntity {
    @NonNull public String username = "";
    @NonNull @ColumnInfo(name = "transaction_id") public String transactionId = "";
    @NonNull @ColumnInfo(name = "transaction_id_sort") public String transactionIdSort = "";
    @NonNull public String sender = "";
    @NonNull public String receiver = "";
    public int type;
    @NonNull @ColumnInfo(name = "amount_xtu") public String amountXtu = "0";
    @NonNull @ColumnInfo(name = "fees_xtu") public String feesXtu = "0";
    @NonNull @ColumnInfo(name = "amount_initial_asset") public String amountInitialAsset = "0";
    @NonNull @ColumnInfo(name = "fees_initial_asset") public String feesInitialAsset = "0";
    @NonNull @ColumnInfo(name = "recipient_fee_rate_percent") public String recipientFeeRatePercent = "";
    @NonNull @ColumnInfo(name = "unit_price") public String unitPrice = "0";
    @NonNull @ColumnInfo(name = "recorded_at_utc") public String recordedAtUtc = "";
    @NonNull @ColumnInfo(name = "record_date") public String recordDate = "";
    @NonNull @ColumnInfo(name = "record_time") public String recordTime = "";
    @NonNull public String reference = "";
}
