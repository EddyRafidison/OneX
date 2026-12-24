package com.onex.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.onex.security.OneXDeviceAuth;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/**
 * Incremental account-history synchronizer. Each OneX response is capped at 50 rows;
 * every page is saved to Room atomically with its next cursor before another page is requested.
 */
public final class TransactionHistoryRepository {
    public interface Callback {
        void onComplete(SyncResult result);
    }

    public static final class SyncResult {
        public final boolean success;
        public final boolean skipped;
        public final boolean networkUnavailable;
        public final int newTransactions;
        public final boolean hasMore;
        public final String errorCode;

        private SyncResult(boolean success, boolean skipped, boolean networkUnavailable,
                           int newTransactions, boolean hasMore, String errorCode) {
            this.success = success;
            this.skipped = skipped;
            this.networkUnavailable = networkUnavailable;
            this.newTransactions = newTransactions;
            this.hasMore = hasMore;
            this.errorCode = errorCode == null ? "" : errorCode;
        }

        static SyncResult success(int newTransactions, boolean hasMore) {
            return new SyncResult(true, false, false, newTransactions, hasMore, "");
        }

        static SyncResult skipped() {
            return new SyncResult(true, true, false, 0, false, "");
        }

        static SyncResult offline() {
            return new SyncResult(false, false, true, 0, false, "network_unavailable");
        }

        static SyncResult failure(String errorCode) {
            return new SyncResult(false, false, false, 0, false, errorCode);
        }
    }

    private static final String HISTORY_PATH = "/app/transactions-history";
    private static final int PAGE_SIZE = 50;
    // Keep one sync below the OneX's 20 requests/minute history limiter with headroom.
    private static final int MAX_INCREMENTAL_PAGES_PER_SYNC = 15;
    private static final int REQUEST_TIMEOUT_MS = 35_000;
    private static final Pattern UTC_PATTERN = Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z");
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "onex-history-sync");
        thread.setDaemon(true);
        return thread;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Set<String> ACTIVE_USERS = ConcurrentHashMap.newKeySet();
    private static final Object SYNC_LOCK = new Object();
    private static final ConcurrentHashMap<String, List<Callback>> WAITING_SYNC_CALLBACKS = new ConcurrentHashMap<>();

    private TransactionHistoryRepository() { }

    /** Fetches the newest 50 on first use, then only rows newer than the saved UTC/id cursor. */
    public static void syncLatest(Context context, String username, Callback callback) {
        String account = normalizeUsername(username);
        if (context == null || account.isEmpty()) {
            postResult(callback, SyncResult.failure("session_missing"));
            return;
        }
        synchronized (SYNC_LOCK) {
            if (ACTIVE_USERS.contains(account)) {
                if (callback != null) {
                    WAITING_SYNC_CALLBACKS.computeIfAbsent(account,
                            ignored -> new java.util.concurrent.CopyOnWriteArrayList<>()).add(callback);
                }
                return;
            }
            ACTIVE_USERS.add(account);
        }
        Context appContext = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            int inserted = 0;
            boolean hasMore = false;
            SyncResult[] finalResult = {SyncResult.failure("history_sync_failed")};
            try {
                TransactionHistoryDatabase database = TransactionHistoryDatabase.getInstance(appContext);
                TransactionHistoryDao dao = database.transactionHistoryDao();
                TransactionHistoryStateEntity state = dao.getSyncState(account);
                OneXDeviceAuth deviceAuth = new OneXDeviceAuth(appContext, account);
                String token = deviceAuth.loadSessionToken();
                if (token == null || token.trim().isEmpty()) {
                    finalResult[0] = SyncResult.failure("session_missing");
                    return;
                }

                if (state == null || state.newestCursorUtc == null || state.newestCursorUtc.isEmpty()
                        || state.newestCursorId == null || state.newestCursorId.isEmpty()) {
                    JSONObject response = requestPage(appContext, account, deviceAuth, token,
                            "latest", null, null, null, null);
                    JSONArray rows = requireTransactions(response);
                    if (rows.length() > PAGE_SIZE) throw new IOException("History response exceeded 50 transactions.");
                    List<TransactionEntity> entities = parseRows(account, rows);
                    state = state == null ? new TransactionHistoryStateEntity() : state;
                    state.username = account;
                    JSONObject latestCursor = response.optJSONObject("latest_cursor");
                    if (latestCursor != null) {
                        String latestUtc = latestCursor.optString("utc", "");
                        String latestId = latestCursor.optString("id", "");
                        validateAfterCursor(latestUtc, latestId);
                        state.newestCursorUtc = latestUtc;
                        state.newestCursorId = TransactionHistoryIdPolicy.formatIncrementalCursorId(latestId);
                    } else {
                        state.newestCursorUtc = "";
                        state.newestCursorId = "";
                    }
                    JSONObject nextBefore = cursorFromBeforeResponse(response);
                    if (nextBefore != null) {
                        state.oldestCursorUtc = nextBefore.optString("utc", "");
                        state.oldestCursorId = nextBefore.optString("id", "");
                    } else if (!entities.isEmpty()) {
                        TransactionEntity oldest = entities.get(entities.size() - 1);
                        state.oldestCursorUtc = oldest.recordedAtUtc;
                        state.oldestCursorId = oldest.transactionId;
                    }
                    state.hasOlder = response.optBoolean("has_more_older", false);
                    savePageAtomically(database, entities, state);
                    inserted += entities.size();
                    hasMore = state.hasOlder;
                    finalResult[0] = SyncResult.success(inserted, hasMore);
                    return;
                }

                for (int page = 0; page < MAX_INCREMENTAL_PAGES_PER_SYNC; page++) {
                    JSONObject response = requestPage(appContext, account, deviceAuth, token,
                            "incremental", state.newestCursorUtc, state.newestCursorId, null, null);
                    JSONArray rows = requireTransactions(response);
                    if (rows.length() > PAGE_SIZE) throw new IOException("History response exceeded 50 transactions.");
                    if (rows.length() == 0) {
                        hasMore = false;
                        break;
                    }
                    List<TransactionEntity> entities = parseRows(account, rows);
                    JSONObject nextCursor = response.optJSONObject("next_cursor");
                    if (nextCursor == null) throw new IOException("History response did not include the next cursor.");
                    String nextUtc = nextCursor.optString("utc", "");
                    String nextId = nextCursor.optString("id", "");
                    validateCursor(nextUtc, nextId);
                    state.newestCursorUtc = nextUtc;
                    state.newestCursorId = TransactionHistoryIdPolicy.formatTransactionId(nextId);
                    hasMore = response.optBoolean("has_more", false);
                    savePageAtomically(database, entities, state);
                    inserted += entities.size();
                    if (!hasMore) break;
                }
                finalResult[0] = SyncResult.success(inserted, hasMore);
            } catch (ApiClient.NetworkUnavailableException unavailable) {
                finalResult[0] = SyncResult.offline();
            } catch (Exception error) {
                FailureLogManager.recordRequestException(context, HISTORY_PATH, error);
                finalResult[0] = SyncResult.failure("history_sync_failed");
            } finally {
                List<Callback> waiting;
                synchronized (SYNC_LOCK) {
                    ACTIVE_USERS.remove(account);
                    waiting = WAITING_SYNC_CALLBACKS.remove(account);
                }
                postResult(callback, finalResult[0]);
                if (waiting != null) {
                    for (Callback pending : waiting) postResult(pending, finalResult[0]);
                }
            }
        });
    }

    /** Loads one older page when the user reaches the end of the locally stored history. */
    public static void loadOlder(Context context, String username, Callback callback) {
        String account = normalizeUsername(username);
        if (context == null || account.isEmpty()) {
            postResult(callback, SyncResult.failure("session_missing"));
            return;
        }
        synchronized (SYNC_LOCK) {
            if (ACTIVE_USERS.contains(account)) {
                postResult(callback, SyncResult.skipped());
                return;
            }
            ACTIVE_USERS.add(account);
        }
        Context appContext = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            try {
                TransactionHistoryDatabase database = TransactionHistoryDatabase.getInstance(appContext);
                TransactionHistoryDao dao = database.transactionHistoryDao();
                TransactionHistoryStateEntity state = dao.getSyncState(account);
                if (state == null || !state.hasOlder || state.oldestCursorUtc.isEmpty()
                        || state.oldestCursorId.isEmpty()) {
                    postResult(callback, SyncResult.success(0, false));
                    return;
                }
                OneXDeviceAuth deviceAuth = new OneXDeviceAuth(appContext, account);
                String token = deviceAuth.loadSessionToken();
                if (token == null || token.trim().isEmpty()) {
                    postResult(callback, SyncResult.failure("session_missing"));
                    return;
                }
                JSONObject response = requestPage(appContext, account, deviceAuth, token,
                        "older", null, null, state.oldestCursorUtc, state.oldestCursorId);
                JSONArray rows = requireTransactions(response);
                if (rows.length() > PAGE_SIZE) throw new IOException("History response exceeded 50 transactions.");
                List<TransactionEntity> entities = parseRows(account, rows);
                if (!entities.isEmpty()) {
                    TransactionEntity oldest = entities.get(entities.size() - 1);
                    state.oldestCursorUtc = oldest.recordedAtUtc;
                    state.oldestCursorId = oldest.transactionId;
                }
                state.hasOlder = response.optBoolean("has_more_older", false);
                savePageAtomically(database, entities, state);
                postResult(callback, SyncResult.success(entities.size(), state.hasOlder));
            } catch (ApiClient.NetworkUnavailableException unavailable) {
                postResult(callback, SyncResult.offline());
            } catch (Exception error) {
                FailureLogManager.recordRequestException(appContext, HISTORY_PATH, error);
                postResult(callback, SyncResult.failure("history_older_load_failed"));
            } finally {
                List<Callback> waiting;
                synchronized (SYNC_LOCK) {
                    ACTIVE_USERS.remove(account);
                    waiting = WAITING_SYNC_CALLBACKS.remove(account);
                }
                if (waiting != null && !waiting.isEmpty()) {
                    // A Home/profile refresh may have requested an incremental sync while
                    // the user was loading an older page. Run that sync now; do not report
                    // the older-page result as though new transactions had been synchronized.
                    syncLatest(appContext, account, syncResult -> {
                        for (Callback pending : waiting) postResult(pending, syncResult);
                    });
                }
            }
        });
    }

    /** Queries locally stored pages; call from a background thread. */
    public static List<TransactionEntity> getStoredPage(Context context, String username,
                                                        int limit, int offset) {
        if (context == null || limit < 1 || limit > 200 || offset < 0) return new ArrayList<>();
        return TransactionHistoryDatabase.getInstance(context).transactionHistoryDao()
                .getStoredPage(normalizeUsername(username), limit, offset);
    }

    /** Searches only the local Room database; call from a background thread. */
    public static List<TransactionEntity> searchLocal(Context context, String username,
                                                        String counterparty, int direction,
                                                        int limit, int offset) {
        if (context == null || limit < 1 || limit > 500 || offset < 0
                || direction < 0 || direction > 2) return new ArrayList<>();
        String account = normalizeUsername(username);
        if (account.isEmpty()) return new ArrayList<>();
        String term = counterparty == null ? "" : counterparty.trim();
        return TransactionHistoryDatabase.getInstance(context).transactionHistoryDao()
                .searchLocal(account, term, direction, limit, offset);
    }

    /** Counts local matches for the Home preview and History screen; call from a background thread. */
    public static int countLocalSearch(Context context, String username,
                                       String counterparty, int direction) {
        if (context == null || direction < 0 || direction > 2) return 0;
        String account = normalizeUsername(username);
        if (account.isEmpty()) return 0;
        String term = counterparty == null ? "" : counterparty.trim();
        return TransactionHistoryDatabase.getInstance(context).transactionHistoryDao()
                .countLocalSearch(account, term, direction);
    }

    /** Returns the per-account local state; call from a background thread. */
    public static TransactionHistoryStateEntity getSyncState(Context context, String username) {
        if (context == null) return null;
        return TransactionHistoryDatabase.getInstance(context).transactionHistoryDao()
                .getSyncState(normalizeUsername(username));
    }

    private static JSONObject requestPage(Context context, String username, OneXDeviceAuth deviceAuth,
                                          String token, String mode, String afterUtc, String afterId,
                                          String beforeUtc, String beforeId) throws Exception {
        if ("incremental".equals(mode)) {
            validateAfterCursor(afterUtc, afterId);
        } else if ("older".equals(mode)) {
            validateCursor(beforeUtc, beforeId);
        }
        JSONObject payload = new JSONObject()
                .put("user", username)
                .put("pswd", "")
                .put("tkn", token)
                .put("session_only", true)
                .put("mode", mode)
                .put("limit", PAGE_SIZE);
        if (afterUtc != null) payload.put("after_utc", afterUtc);
        if (afterId != null) payload.put("after_id", afterId);
        if (beforeUtc != null) payload.put("before_utc", beforeUtc);
        if (beforeId != null) payload.put("before_id", beforeId);
        return ApiClient.postProtectedWithTimeout(HISTORY_PATH, payload, deviceAuth, token,
                REQUEST_TIMEOUT_MS);
    }

    private static JSONArray requireTransactions(JSONObject response) throws IOException {
        if (response == null) throw new IOException("Empty history response.");
        JSONArray rows = response.optJSONArray("trans");
        if (rows == null) {
            String reason = response.optString("trans", response.optString("auth", "history_unavailable"));
            throw new IOException(reason);
        }
        return rows;
    }

    private static List<TransactionEntity> parseRows(String username, JSONArray rows) throws Exception {
        List<TransactionEntity> entities = new ArrayList<>(rows.length());
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) throw new IOException("Invalid history transaction row.");
            String rawId = row.optString("id", "").trim();
            String recordedAtUtc = row.optString("recorded_at_utc", "").trim();
            validateCursor(recordedAtUtc, rawId);
            String id = TransactionHistoryIdPolicy.formatTransactionId(rawId);
            TransactionEntity entity = new TransactionEntity();
            entity.username = username;
            entity.transactionId = id;
            entity.transactionIdSort = id;
            entity.sender = row.optString("sender", "");
            entity.receiver = row.optString("receiver", "");
            entity.type = row.optInt("type", 0);
            entity.amountXtu = firstNonEmpty(row, "amount_xtu", "amount");
            entity.feesXtu = firstNonEmpty(row, "fees_xtu", "fees");
            entity.amountInitialAsset = row.optString("amount_initial_asset", "0");
            entity.feesInitialAsset = row.optString("fees_initial_asset", "0");
            entity.recipientFeeRatePercent = row.isNull("recipient_fee_rate_percent")
                    ? "" : row.optString("recipient_fee_rate_percent", "").trim();
            entity.unitPrice = row.optString("unit_price", "0");
            entity.recordedAtUtc = recordedAtUtc;
            entity.recordDate = row.optString("record_date", "");
            entity.recordTime = row.optString("record_time", "");
            entity.reference = row.optString("reference", "");
            entities.add(entity);
        }
        return entities;
    }

    private static void savePageAtomically(TransactionHistoryDatabase database,
                                            List<TransactionEntity> transactions,
                                            TransactionHistoryStateEntity state) {
        database.runInTransaction(() -> {
            TransactionHistoryDao dao = database.transactionHistoryDao();
            if (transactions != null && !transactions.isEmpty()) dao.insertIgnoringDuplicates(transactions);
            dao.saveSyncState(state);
        });
    }

    private static JSONObject cursorFromBeforeResponse(JSONObject response) throws Exception {
        String id = response.optString("next_before_id", "");
        String utc = response.optString("next_before_utc", "");
        if (id.isEmpty() || utc.isEmpty()) return null;
        validateCursor(utc, id);
        return new JSONObject().put("id", TransactionHistoryIdPolicy.formatTransactionId(id)).put("utc", utc);
    }

    private static void validateCursor(String utc, String id) throws IOException {
        if (!TransactionHistoryIdPolicy.isValidTransactionId(id)) {
            throw new IOException("Invalid OneX transaction history ID.");
        }
        validateUtcTimestamp(utc);
    }

    /** The server permits zero only as the empty-account incremental cursor sentinel. */
    private static void validateAfterCursor(String utc, String id) throws IOException {
        if (!TransactionHistoryIdPolicy.isValidIncrementalCursorId(id)) {
            throw new IOException("Invalid OneX incremental history cursor ID.");
        }
        validateUtcTimestamp(utc);
    }

    private static void validateUtcTimestamp(String utc) throws IOException {
        if (utc == null || !UTC_PATTERN.matcher(utc).matches()) {
            throw new IOException("Invalid UTC history cursor.");
        }
        SimpleDateFormat parser = new SimpleDateFormat(
                "yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        parser.setLenient(false);
        parser.setTimeZone(TimeZone.getTimeZone("UTC"));
        ParsePosition position = new ParsePosition(0);
        Date parsed = parser.parse(utc, position);
        if (parsed == null || position.getIndex() != utc.length()) {
            throw new IOException("Invalid UTC history timestamp.");
        }
        // A strict round-trip rejects dates normalized by any device-specific parser behavior.
        if (!parser.format(parsed).equals(utc)) {
            throw new IOException("Invalid UTC history timestamp.");
        }
    }

    private static String firstNonEmpty(JSONObject row, String first, String fallback) {
        String value = row.optString(first, "").trim();
        return value.isEmpty() || "null".equalsIgnoreCase(value)
                ? row.optString(fallback, "0") : value;
    }

    private static String normalizeUsername(String username) {
        return username == null ? "" : username.trim().toUpperCase(java.util.Locale.ROOT);
    }

    private static void postResult(Callback callback, SyncResult result) {
        if (callback != null) MAIN.post(() -> callback.onComplete(result));
    }
}
