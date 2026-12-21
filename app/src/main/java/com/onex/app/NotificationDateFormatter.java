package com.onex.app;

import android.content.Context;

/** Uses the same localized, device-timezone formatting as the transaction history. */
final class NotificationDateFormatter {
    private NotificationDateFormatter() { }

    static String formatLocal(Context context, String utc) {
        return TransactionHistoryAdapter.formatDate(context, utc);
    }
}
