package com.onex.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.onex.security.OneXDeviceAuth;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.math.BigInteger;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Durable in-app notification synchronizer. The OneX remains authoritative; Room stores
 * an account-scoped offline copy and local read intents until they are acknowledged.
 */
public final class NotificationRepository {
    public interface SyncCallback {
        void onComplete(SyncResult result);
    }

    public interface ItemsCallback {
        void onLoaded(List<NotificationEntity> items, int unreadCount,
                      NotificationSyncStateEntity state);
    }

    public interface ActionCallback {
        void onComplete(boolean savedLocally);
    }

    public static final class SyncResult {
        public final boolean success;
        public final boolean skipped;
        public final boolean networkUnavailable;
        public final boolean accessRevoked;
        public final boolean hasOlder;
        public final String errorCode;

        private SyncResult(boolean success, boolean skipped, boolean networkUnavailable,
                           boolean accessRevoked, boolean hasOlder, String errorCode) {
            this.success = success;
            this.skipped = skipped;
            this.networkUnavailable = networkUnavailable;
            this.accessRevoked = accessRevoked;
            this.hasOlder = hasOlder;
            this.errorCode = errorCode == null ? "" : errorCode;
        }

        static SyncResult success(boolean hasOlder) {
            return new SyncResult(true, false, false, false, hasOlder, "");
        }

        static SyncResult skipped(boolean hasOlder) {
            return new SyncResult(true, true, false, false, hasOlder, "");
        }

        static SyncResult offline() {
            return new SyncResult(false, false, true, false, false, "network_unavailable");
        }

        static SyncResult revoked() {
            return new SyncResult(false, false, false, true, false, "session_revoked");
        }

        static SyncResult failure(String code) {
            return new SyncResult(false, false, false, false, false, code);
        }
    }

    private static final String NOTIFICATIONS_PATH = "/app/notifications";
    private static final String READ_PATH = "/app/notifications/read";
    private static final String READ_ALL_PATH = "/app/notifications/read-all";
    private static final int PAGE_SIZE = 50;
    private static final int MAX_INCREMENTAL_PAGES = 10;
    // The OneX limits each notification action to 30 requests/minute.
    private static final int MAX_PENDING_SINGLE_READS_PER_SYNC = 20;
    private static final int REQUEST_TIMEOUT_MS = 35_000;
    private static final String UTC_PATTERN = "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'";

    private static final ExecutorService NETWORK_EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "onex-notification-sync");
        thread.setDaemon(true);
        return thread;
    });
    // Local Room reads must not wait behind a slow/offline HTTP request.
    private static final ExecutorService LOCAL_EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "onex-notification-local");
        thread.setDaemon(true);
        return thread;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Object SYNC_LOCK = new Object();
    private static final ConcurrentHashMap<String, SyncRequest> ACTIVE_SYNCS = new ConcurrentHashMap<>();

    private NotificationRepository() { }

    private static final class NotificationAccessRevokedException extends IOException {
        NotificationAccessRevokedException() {
            super("The OneX notification session is no longer authorized.");
        }
    }

    private static final class SyncRequest {
        final Context context;
        final String username;
        final List<SyncCallback> callbacks = new ArrayList<>();
        String serverRevision;
        int serverUnreadCount;
        boolean force;
        boolean inFlightForce;
        boolean runAgain;

        SyncRequest(Context context, String username, String revision, int unreadCount,
                    boolean force, SyncCallback callback) {
            this.context = context.getApplicationContext();
            this.username = username;
            this.serverRevision = revision;
            this.serverUnreadCount = Math.max(0, unreadCount);
            this.force = force;
            if (callback != null) callbacks.add(callback);
        }
    }

    /**
     * Checks the lightweight revision returned by sign-in/user-last-stock. A detailed request
     * is skipped when the OneX revision is already persisted locally, unless force is true.
     */
    public static void syncIfChanged(@NonNull Context context, @NonNull String username,
                                     @Nullable String serverRevision, int unreadCount,
                                     boolean force, @Nullable SyncCallback callback) {
        String account = normalizeUsername(username);
        if (account.isEmpty()) {
            post(callback, SyncResult.failure("session_missing"));
            return;
        }
        String revision = normalizeId(serverRevision);
        SyncRequest created = new SyncRequest(context, account, revision,
                Math.max(0, unreadCount), force, callback);
        synchronized (SYNC_LOCK) {
            SyncRequest active = ACTIVE_SYNCS.get(account);
            if (active != null) {
                if (callback != null) active.callbacks.add(callback);
                boolean markerAdvanced = compareIds(revision, active.serverRevision) > 0;
                if (markerAdvanced) {
                    active.serverRevision = revision;
                    active.serverUnreadCount = Math.max(0, unreadCount);
                    active.runAgain = true;
                }
                if (force && !active.force && !active.inFlightForce) {
                    active.force = true;
                    active.runAgain = true;
                }
                return;
            }
            ACTIVE_SYNCS.put(account, created);
        }
        NETWORK_EXECUTOR.execute(() -> runSyncRequest(created));
    }

    private static void runSyncRequest(SyncRequest request) {
        SyncResult result;
        List<SyncCallback> callbacks;
        while (true) {
            try {
                String revision;
                int unread;
                boolean force;
                synchronized (SYNC_LOCK) {
                    revision = request.serverRevision;
                    unread = request.serverUnreadCount;
                    force = request.force;
                    request.force = false;
                    request.inFlightForce = force;
                    request.runAgain = false;
                }
                result = syncOnce(request.context, request.username, revision, unread, force);
            } catch (ApiClient.NetworkUnavailableException offline) {
                result = SyncResult.offline();
            } catch (NotificationAccessRevokedException revoked) {
                markAccessRevoked(request.context, request.username);
                result = SyncResult.revoked();
            } catch (Exception error) {
                FailureLogManager.recordRequestException(request.context, "/app/notifications", error);
                result = SyncResult.failure("notification_sync_failed");
            }

            synchronized (SYNC_LOCK) {
                request.inFlightForce = false;
                // Decide to repeat or detach the request under the same lock used by
                // syncIfChanged(). This prevents a revision arriving at completion from
                // being attached to a request that has already decided to exit.
                if (result.success && request.runAgain) {
                    request.runAgain = false;
                    continue;
                }
                ACTIVE_SYNCS.remove(request.username);
                callbacks = new ArrayList<>(request.callbacks);
            }
            break;
        }

        SyncResult finalResult = result;
        for (SyncCallback callback : callbacks) post(callback, finalResult);
    }

    private static SyncResult syncOnce(Context context, String username, String serverRevision,
                                       int serverUnreadCount, boolean force) throws Exception {
        TransactionHistoryDatabase database = TransactionHistoryDatabase.getInstance(context);
        NotificationDao dao = database.notificationDao();
        NotificationSyncStateEntity state = dao.getSyncState(username);
        if (state == null) {
            state = new NotificationSyncStateEntity();
            state.username = username;
        }

        // Keep the OneX-reported unread count from the last detailed/read response. A
        // HomeActivity marker can be stale for a short interval after a local read action,
        // while its revision is unchanged. Only accept the marker count before the first
        // detailed sync or when its revision proves that the OneX has advanced.
        boolean markerAdvanced = compareIds(serverRevision, state.notificationsRevision) > 0;
        if (!state.initialSyncComplete || markerAdvanced) {
            state.serverUnreadCount = state.pendingReadAllSync ? 0 : Math.max(0, serverUnreadCount);
        }
        final NotificationSyncStateEntity markerState = state;
        database.runInTransaction(() -> dao.saveSyncState(markerState));

        OneXDeviceAuth deviceAuth = new OneXDeviceAuth(context, username);
        String token = deviceAuth.loadSessionToken();
        if (token == null || token.trim().isEmpty()) {
            markAccessRevoked(context, username);
            return SyncResult.revoked();
        }

        state = dao.getSyncState(username);
        if (state == null) throw new IOException("Missing notification sync state.");
        processPendingReads(context, database, state, deviceAuth, token);
        state = dao.getSyncState(username);
        if (state == null) throw new IOException("Missing notification sync state.");

        boolean hasCursor = isValidCursor(state.newestCursorUtc, state.newestCursorId);
        boolean shouldFetch = force || state.accessRevoked
                || !state.initialSyncComplete || markerAdvanced;
        if (!shouldFetch) return SyncResult.skipped(state.hasOlder);

        String mode = hasCursor ? "incremental" : "latest";
        boolean hasMore = false;
        int pages = 0;
        String processedRevision = state.notificationsRevision;
        do {
            JSONObject response = requestPage(context, username, deviceAuth, token, mode,
                    state.newestCursorUtc, state.newestCursorId, null, null);
            JSONArray rows = requireNotifications(response);
            if (rows.length() > PAGE_SIZE) {
                throw new IOException("OneX returned more than 50 notifications in one response.");
            }
            List<NotificationEntity> notifications = parseRows(username, rows);
            state.accessRevoked = false;
            JSONObject nextCursor = response.optJSONObject("next_cursor");
            JSONObject oldestCursor = response.optJSONObject("oldest_cursor");
            String nextUtc = nextCursor == null ? "" : nextCursor.optString("after_utc", "");
            String nextId = nextCursor == null ? "" : nextCursor.optString("after_id", "");
            hasMore = response.optBoolean("has_more", false);

            boolean incrementalHasMore = "incremental".equals(mode) && hasMore;
            if ("latest".equals(mode)) {
                state.initialSyncComplete = true;
                if (nextCursor != null && isValidCursor(nextUtc, nextId)) {
                    state.newestCursorUtc = nextUtc;
                    state.newestCursorId = nextId;
                    processedRevision = nextId;
                }
                if (oldestCursor != null) {
                    state.oldestCursorUtc = oldestCursor.optString("before_utc", "");
                    state.oldestCursorId = oldestCursor.optString("before_id", "");
                }
                state.hasOlder = hasMore;
            } else {
                if (nextCursor != null && isValidCursor(nextUtc, nextId)) {
                    state.newestCursorUtc = nextUtc;
                    state.newestCursorId = nextId;
                    processedRevision = nextId;
                }
            }

            int responseUnread = response.optInt("unread_count", state.serverUnreadCount);
            state.serverUnreadCount = state.pendingReadAllSync ? 0 : Math.max(0, responseUnread);
            if (!hasMore || notifications.isEmpty()) {
                if (!serverRevision.isEmpty() && !hasMore
                        && compareIds(serverRevision, processedRevision) > 0) {
                    processedRevision = response.optString("latest_notification_id", serverRevision);
                }
            }
            state.notificationsRevision = normalizeId(processedRevision);
            final NotificationSyncStateEntity committedState = state;
            database.runInTransaction(() -> {
                for (NotificationEntity fetched : notifications) {
                    NotificationEntity existing = dao.getById(username, fetched.notificationId);
                    if (existing != null && existing.pendingReadSync) {
                        fetched.isRead = true;
                        fetched.readAtUtc = existing.readAtUtc;
                        fetched.pendingReadSync = true;
                    }
                    dao.saveNotification(fetched);
                }
                dao.saveSyncState(committedState);
            });
            pages++;
            mode = "incremental";
            // In latest mode has_more means older history exists, not that a newer
            // incremental page is pending. Older pages are loaded only on user request.
            if (!incrementalHasMore) hasMore = false;
        } while (hasMore && pages < MAX_INCREMENTAL_PAGES);

        NotificationSyncStateEntity saved = dao.getSyncState(username);
        return SyncResult.success(saved != null && saved.hasOlder);
    }

    private static void processPendingReads(Context context, TransactionHistoryDatabase database,
                                            NotificationSyncStateEntity state,
                                            OneXDeviceAuth deviceAuth, String token) throws Exception {
        NotificationDao dao = database.notificationDao();
        if (state.pendingReadAllSync) {
            try {
                JSONObject response = requestReadAll(context, state.username, deviceAuth, token);
                if (!"ok".equals(response.optString("status"))) {
                    throw new IOException("The OneX did not acknowledge read-all.");
                }
                int unread = response.optInt("unread_count", 0);
                database.runInTransaction(() -> {
                    dao.clearPendingReads(state.username);
                    NotificationSyncStateEntity updated = dao.getSyncState(state.username);
                    if (updated != null) {
                        updated.pendingReadAllSync = false;
                        updated.serverUnreadCount = Math.max(0, unread);
                        dao.saveSyncState(updated);
                    }
                });
            } catch (NotificationAccessRevokedException revoked) {
                throw revoked;
            } catch (Exception failure) {
                // A delayed offline read-all must not mark notifications created after the
                // user's action as read. Fall back to the cached item IDs marked locally.
                downgradePendingReadAll(database, dao, state.username);
                throw failure;
            }
        }

        List<String> pendingIds = dao.getPendingReadIds(state.username,
                MAX_PENDING_SINGLE_READS_PER_SYNC);
        for (String notificationId : pendingIds) {
            JSONObject response = requestRead(context, state.username, notificationId, deviceAuth, token);
            if (!"ok".equals(response.optString("status"))) {
                throw new IOException("The OneX did not acknowledge a notification read.");
            }
            int unread = response.optInt("unread_count", -1);
            database.runInTransaction(() -> {
                dao.markReadSynced(state.username, notificationId);
                NotificationSyncStateEntity updated = dao.getSyncState(state.username);
                if (updated != null && unread >= 0) {
                    updated.serverUnreadCount = Math.max(0, unread);
                    dao.saveSyncState(updated);
                }
            });
        }
    }

    /** Locally marks one row read first; a failed request never restores it to unread. */
    public static void markRead(@NonNull Context context, @NonNull String username,
                                @NonNull String notificationId, @Nullable ActionCallback callback) {
        String account = normalizeUsername(username);
        String id = normalizeId(notificationId);
        if (account.isEmpty() || id.equals("0")) {
            post(callback, false);
            return;
        }
        LOCAL_EXECUTOR.execute(() -> {
            boolean saved = false;
            try {
                TransactionHistoryDatabase database = TransactionHistoryDatabase.getInstance(context);
                NotificationDao dao = database.notificationDao();
                NotificationSyncStateEntity state = dao.getSyncState(account);
                final long now = System.currentTimeMillis();
                final String readAtUtc = formatUtc(now);
                final boolean[] changed = {false};
                database.runInTransaction(() -> {
                    changed[0] = dao.markReadLocally(account, id, readAtUtc) > 0;
                    if (state != null && changed[0]) {
                        // The pending_read_sync row is subtracted by getEffectiveUnreadCount().
                        dao.saveSyncState(state);
                    }
                });
                saved = true;
                if (callback != null) post(callback, true);
                if (changed[0]) syncIfChanged(context, account,
                        state == null ? "0" : state.notificationsRevision,
                        state == null ? 0 : state.serverUnreadCount, false, null);
            } catch (RuntimeException error) {
                FailureLogManager.recordJavaException(context,
                        "Marking a OneX notification as read locally", error);
                saved = false;
            }
            if (!saved && callback != null) post(callback, false);
        });
    }

    /** Locally marks every cached unread item and queues one idempotent OneX read-all call. */
    public static void markAllRead(@NonNull Context context, @NonNull String username,
                                   @Nullable ActionCallback callback) {
        String account = normalizeUsername(username);
        if (account.isEmpty()) {
            post(callback, false);
            return;
        }
        LOCAL_EXECUTOR.execute(() -> {
            try {
                TransactionHistoryDatabase database = TransactionHistoryDatabase.getInstance(context);
                NotificationDao dao = database.notificationDao();
                String readAtUtc = formatUtc(System.currentTimeMillis());
                boolean mayUseReadAll = ApiClient.hasValidatedInternet(context);
                database.runInTransaction(() -> {
                    NotificationSyncStateEntity state = dao.getSyncState(account);
                    if (state == null) {
                        state = new NotificationSyncStateEntity();
                        state.username = account;
                    }
                    dao.markAllReadLocally(account, readAtUtc);
                    // When online we can issue one OneX read-all operation. If offline,
                    // individual cached IDs remain queued so future notifications are not
                    // accidentally marked read when connectivity returns.
                    state.pendingReadAllSync = mayUseReadAll;
                    dao.saveSyncState(state);
                });
                post(callback, true);
                syncIfChanged(context, account, "0", 0, false, null);
            } catch (RuntimeException error) {
                FailureLogManager.recordJavaException(context,
                        "Marking all OneX notifications as read locally", error);
                post(callback, false);
            }
        });
    }

    public static void loadRecent(@NonNull Context context, @NonNull String username,
                                  int limit, @NonNull ItemsCallback callback) {
        loadPage(context, username, limit, 0, callback);
    }

    public static void loadPage(@NonNull Context context, @NonNull String username,
                                int limit, int offset, @NonNull ItemsCallback callback) {
        String account = normalizeUsername(username);
        LOCAL_EXECUTOR.execute(() -> {
            List<NotificationEntity> items = new ArrayList<>();
            int unread = 0;
            NotificationSyncStateEntity state = null;
            try {
                TransactionHistoryDatabase database = TransactionHistoryDatabase.getInstance(context);
                NotificationDao dao = database.notificationDao();
                state = dao.getSyncState(account);
                if (state == null || !state.accessRevoked) {
                    items = dao.getPage(account, Math.max(1, Math.min(50, limit)), Math.max(0, offset));
                }
                unread = getEffectiveUnreadCount(dao, account, state);
            } catch (RuntimeException error) {
                FailureLogManager.recordJavaException(context,
                        "Loading the local OneX notifications page", error);
            }
            List<NotificationEntity> resultItems = items;
            int resultUnread = unread;
            NotificationSyncStateEntity resultState = state;
            MAIN.post(() -> callback.onLoaded(resultItems, resultUnread, resultState));
        });
    }

    public static void loadOlder(@NonNull Context context, @NonNull String username,
                                 @Nullable SyncCallback callback) {
        String account = normalizeUsername(username);
        if (account.isEmpty()) {
            post(callback, SyncResult.failure("session_missing"));
            return;
        }
        NETWORK_EXECUTOR.execute(() -> {
            SyncResult result;
            try {
                TransactionHistoryDatabase database = TransactionHistoryDatabase.getInstance(context);
                NotificationDao dao = database.notificationDao();
                NotificationSyncStateEntity state = dao.getSyncState(account);
                if (state == null || !state.hasOlder
                        || !isValidCursor(state.oldestCursorUtc, state.oldestCursorId)) {
                    result = SyncResult.skipped(false);
                } else {
                    OneXDeviceAuth deviceAuth = new OneXDeviceAuth(context, account);
                    String token = deviceAuth.loadSessionToken();
                    if (token == null || token.trim().isEmpty()) {
                        markAccessRevoked(context, account);
                        result = SyncResult.revoked();
                    } else {
                        JSONObject response = requestPage(context, account, deviceAuth, token,
                                "older", null, null, state.oldestCursorUtc, state.oldestCursorId);
                        JSONArray rows = requireNotifications(response);
                        if (rows.length() > PAGE_SIZE) {
                            throw new IOException("OneX returned more than 50 notifications in one page.");
                        }
                        List<NotificationEntity> notifications = parseRows(account, rows);
                        state.accessRevoked = false;
                        JSONObject next = response.optJSONObject("next_cursor");
                        String nextUtc = next == null ? "" : next.optString("before_utc", "");
                        String nextId = next == null ? "" : next.optString("before_id", "");
                        state.hasOlder = response.optBoolean("has_more", false);
                        if (!notifications.isEmpty() && isValidCursor(nextUtc, nextId)) {
                            state.oldestCursorUtc = nextUtc;
                            state.oldestCursorId = nextId;
                        } else if (notifications.isEmpty()) {
                            state.hasOlder = false;
                        }
                        state.serverUnreadCount = Math.max(0,
                                response.optInt("unread_count", state.serverUnreadCount));
                        final NotificationSyncStateEntity committedState = state;
                        database.runInTransaction(() -> {
                            for (NotificationEntity fetched : notifications) {
                                NotificationEntity existing = dao.getById(account, fetched.notificationId);
                                if (existing != null && existing.pendingReadSync) {
                                    fetched.isRead = true;
                                    fetched.readAtUtc = existing.readAtUtc;
                                    fetched.pendingReadSync = true;
                                }
                                dao.saveNotification(fetched);
                            }
                            dao.saveSyncState(committedState);
                        });
                        result = SyncResult.success(state.hasOlder);
                    }
                }
            } catch (ApiClient.NetworkUnavailableException offline) {
                result = SyncResult.offline();
            } catch (NotificationAccessRevokedException revoked) {
                markAccessRevoked(context, account);
                result = SyncResult.revoked();
            } catch (Exception error) {
                FailureLogManager.recordRequestException(context, "/app/notifications", error);
                result = SyncResult.failure("notification_older_load_failed");
            }
            post(callback, result);
        });
    }

    private static JSONObject requestPage(Context context, String username,
                                          OneXDeviceAuth deviceAuth, String token, String mode,
                                          String afterUtc, String afterId,
                                          String beforeUtc, String beforeId) throws Exception {
        JSONObject payload = sessionPayload(username, token)
                .put("mode", mode)
                .put("limit", PAGE_SIZE);
        if (afterUtc != null && !afterUtc.isEmpty()) payload.put("after_utc", afterUtc);
        if (afterId != null && !afterId.isEmpty()) payload.put("after_id", afterId);
        if (beforeUtc != null && !beforeUtc.isEmpty()) payload.put("before_utc", beforeUtc);
        if (beforeId != null && !beforeId.isEmpty()) payload.put("before_id", beforeId);
        JSONObject response = ApiClient.postProtectedWithTimeout(NOTIFICATIONS_PATH, payload,
                deviceAuth, token, REQUEST_TIMEOUT_MS);
        throwIfAccessRevoked(response);
        return response;
    }

    private static JSONObject requestRead(Context context, String username, String id,
                                           OneXDeviceAuth deviceAuth, String token) throws Exception {
        JSONObject payload = sessionPayload(username, token).put("notification_id", id);
        JSONObject response = ApiClient.postProtectedWithTimeout(READ_PATH, payload,
                deviceAuth, token, REQUEST_TIMEOUT_MS);
        throwIfAccessRevoked(response);
        return response;
    }

    private static JSONObject requestReadAll(Context context, String username,
                                              OneXDeviceAuth deviceAuth, String token) throws Exception {
        JSONObject response = ApiClient.postProtectedWithTimeout(READ_ALL_PATH,
                sessionPayload(username, token), deviceAuth, token, REQUEST_TIMEOUT_MS);
        throwIfAccessRevoked(response);
        return response;
    }

    private static JSONObject sessionPayload(String username, String token) throws JSONException {
        return new JSONObject().put("user", username).put("pswd", "")
                .put("tkn", token).put("session_only", true);
    }

    private static void throwIfAccessRevoked(JSONObject response)
            throws NotificationAccessRevokedException {
        if (response == null) return;
        String notificationsError = response.optString("notifications", "").trim();
        String auth = response.optString("auth", "").trim();
        String auths = response.optString("auths", "").trim();
        if ("forbidden_request".equalsIgnoreCase(notificationsError)
                || "error".equalsIgnoreCase(notificationsError)
                || "not allowed".equalsIgnoreCase(auth)
                || "deactivated".equalsIgnoreCase(auths)) {
            throw new NotificationAccessRevokedException();
        }
    }

    private static void downgradePendingReadAll(TransactionHistoryDatabase database,
                                                 NotificationDao dao, String username) {
        database.runInTransaction(() -> {
            NotificationSyncStateEntity state = dao.getSyncState(username);
            if (state != null) {
                state.pendingReadAllSync = false;
                dao.saveSyncState(state);
            }
        });
    }

    private static void markAccessRevoked(Context context, String username) {
        try {
            TransactionHistoryDatabase database = TransactionHistoryDatabase.getInstance(context);
            NotificationDao dao = database.notificationDao();
            database.runInTransaction(() -> {
                NotificationSyncStateEntity state = dao.getSyncState(username);
                if (state == null) {
                    state = new NotificationSyncStateEntity();
                    state.username = username;
                }
                state.accessRevoked = true;
                state.pendingReadAllSync = false;
                dao.saveSyncState(state);
            });
        } catch (RuntimeException error) {
            FailureLogManager.recordJavaException(context,
                    "Updating local OneX notification access state", error);
        }
    }

    private static JSONArray requireNotifications(JSONObject response) throws IOException {
        if (response == null) throw new IOException("Empty notifications response.");
        throwIfAccessRevoked(response);
        JSONArray notifications = response.optJSONArray("notifications");
        if (notifications == null) {
            String reason = response.optString("notifications", response.optString("auth", "notifications_unavailable"));
            throw new IOException(reason);
        }
        return notifications;
    }

    private static List<NotificationEntity> parseRows(String username, JSONArray rows) throws Exception {
        List<NotificationEntity> result = new ArrayList<>(rows.length());
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) throw new IOException("Invalid notification row.");
            String id = normalizeId(row.optString("notification_id", ""));
            String createdAt = row.optString("created_at_utc", "").trim();
            if ("0".equals(id) || !isValidUtc(createdAt)) {
                throw new IOException("Invalid notification ID or UTC timestamp.");
            }
            NotificationEntity item = new NotificationEntity();
            item.username = username;
            item.notificationId = id;
            item.notificationIdSort = leftPadId(id);
            item.eventKey = bounded(row.optString("event_key", ""), 191);
            item.category = validCategory(row.optString("category", "account"));
            item.reasonCode = bounded(row.optString("reason_code", "account_event"), 64);
            item.titleEn = fallback(bounded(row.optString("title_en", ""), 191), "OneX Account Update");
            item.titleFr = fallback(bounded(row.optString("title_fr", ""), 191), "Information sur votre compte OneX");
            item.bodyEn = fallback(bounded(row.optString("body_en", ""), 4000), "A new account update has been recorded.");
            item.bodyFr = fallback(bounded(row.optString("body_fr", ""), 4000), "Une nouvelle information concernant votre compte a été enregistrée.");
            JSONObject payload = row.optJSONObject("payload");
            item.payloadJson = payload == null ? null : payload.toString();
            String readAt = row.isNull("read_at_utc") ? null : row.optString("read_at_utc", null);
            if (readAt != null && !readAt.isEmpty() && !isValidUtc(readAt)) readAt = null;
            item.readAtUtc = readAt;
            item.isRead = row.optBoolean("is_read", readAt != null) || readAt != null;
            item.pendingReadSync = false;
            item.createdAtUtc = createdAt;
            result.add(item);
        }
        return result;
    }

    private static int getEffectiveUnreadCount(NotificationDao dao, String username,
                                               NotificationSyncStateEntity state) {
        if (state == null) return dao.countLocallyUnread(username);
        if (state.accessRevoked || state.pendingReadAllSync) return 0;
        return Math.max(0, state.serverUnreadCount - dao.countPendingReads(username));
    }

    private static boolean isValidCursor(String utc, String id) {
        return isValidUtc(utc) && normalizeId(id).matches("[1-9][0-9]{0,19}");
    }

    private static boolean isValidUtc(String value) {
        if (value == null || !value.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z")) return false;
        SimpleDateFormat parser = new SimpleDateFormat(UTC_PATTERN, Locale.US);
        parser.setLenient(false);
        parser.setTimeZone(TimeZone.getTimeZone("UTC"));
        ParsePosition position = new ParsePosition(0);
        Date date = parser.parse(value, position);
        return date != null && position.getIndex() == value.length()
                && parser.format(date).equals(value);
    }

    private static String formatUtc(long timestamp) {
        SimpleDateFormat format = new SimpleDateFormat(UTC_PATTERN, Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date(timestamp));
    }

    private static String leftPadId(String id) {
        StringBuilder padded = new StringBuilder(20);
        for (int i = id.length(); i < 20; i++) padded.append('0');
        return padded.append(id).toString();
    }

    private static String normalizeUsername(String username) {
        return username == null ? "" : username.trim().toUpperCase(Locale.ROOT);
    }

    private static String normalizeId(String value) {
        if (value == null) return "0";
        String candidate = value.trim();
        if (!candidate.matches("\\d{1,20}")) return "0";
        try {
            BigInteger number = new BigInteger(candidate);
            if (number.signum() < 0 || number.compareTo(new BigInteger("18446744073709551615")) > 0) return "0";
            return number.toString();
        } catch (NumberFormatException error) {
            return "0";
        }
    }

    private static int compareIds(String first, String second) {
        String a = normalizeId(first);
        String b = normalizeId(second);
        return new BigInteger(a).compareTo(new BigInteger(b));
    }

    private static String bounded(String value, int maxLength) {
        if (value == null) return "";
        String clean = value.replace("\u0000", "").trim();
        return clean.length() > maxLength ? clean.substring(0, maxLength) : clean;
    }

    private static String fallback(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value;
    }

    private static String validCategory(String value) {
        switch (value) {
            case "remuneration":
            case "transaction":
            case "deposit":
            case "withdrawal":
            case "seller":
            case "security":
            case "legal":
            case "account":
                return value;
            default:
                return "account";
        }
    }

    private static void post(@Nullable SyncCallback callback, SyncResult result) {
        if (callback != null) MAIN.post(() -> callback.onComplete(result));
    }

    private static void post(@Nullable ActionCallback callback, boolean saved) {
        if (callback != null) MAIN.post(() -> callback.onComplete(saved));
    }
}
