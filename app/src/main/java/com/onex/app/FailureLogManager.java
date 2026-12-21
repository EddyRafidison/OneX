package com.onex.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/** Persists safe diagnostics for OneX request failures and Java exceptions. */
public final class FailureLogManager {
    public static final String TYPE_SERVER = "SERVER";
    public static final String TYPE_JAVA = "JAVA";

    private static final String PREFS = "onex_failure_log";
    private static final String KEY_RECORDS = "records";
    private static final String KEY_FATAL_PENDING = "fatal_pending";
    private static final String KEY_PENDING_DISPLAY = "pending_display";
    private static final int MAX_RECORDS = 100;
    private static final int MAX_REASON_LENGTH = 700;
    private static final int MAX_DETAILS_LENGTH = 8_000;
    private static final Object LOCK = new Object();
    private static final CopyOnWriteArraySet<Listener> LISTENERS = new CopyOnWriteArraySet<>();
    private static final Map<Throwable, Boolean> REPORTED_EXCEPTIONS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile Context appContext;

    private FailureLogManager() { }

    public interface Listener {
        void onFailureLogChanged(List<FailureRecord> records, FailureRecord newest);
    }

    public static final class FailureRecord {
        public final String id;
        public final String type;
        public final String reason;
        public final String details;
        public final long occurredAt;
        public final boolean fatal;

        FailureRecord(String id, String type, String reason, String details,
                      long occurredAt, boolean fatal) {
            this.id = id;
            this.type = type;
            this.reason = reason;
            this.details = details;
            this.occurredAt = occurredAt;
            this.fatal = fatal;
        }
    }

    public static void initialize(Context context) {
        if (context == null) return;
        Context safe = context.getApplicationContext();
        appContext = safe;
        // Remove any overflow from an older installation immediately at startup.
        synchronized (LOCK) {
            readStoredArray(safe);
        }
    }

    public static void addListener(Listener listener) {
        if (listener == null) return;
        LISTENERS.add(listener);
        Context context = appContext;
        if (context != null) {
            List<FailureRecord> records = getRecords(context);
            FailureRecord newest = records.isEmpty() ? null : records.get(0);
            MAIN.post(() -> listener.onFailureLogChanged(records, newest));
        }
    }

    public static void removeListener(Listener listener) {
        if (listener != null) LISTENERS.remove(listener);
    }

    public static List<FailureRecord> getRecords(Context context) {
        Context safe = resolveContext(context);
        if (safe == null) return Collections.emptyList();
        synchronized (LOCK) {
            JSONArray stored = readStoredArray(safe);
            List<FailureRecord> records = new ArrayList<>(stored.length());
            for (int i = 0; i < stored.length(); i++) {
                JSONObject item = stored.optJSONObject(i);
                if (item == null) continue;
                String id = item.optString("id", "");
                String type = item.optString("type", TYPE_SERVER);
                String reason = item.optString("reason", "");
                if (id.isEmpty() || reason.isEmpty()) continue;
                records.add(new FailureRecord(id, type, reason,
                        item.optString("details", ""), item.optLong("occurred_at", 0L),
                        item.optBoolean("fatal", false)));
            }
            return Collections.unmodifiableList(records);
        }
    }

    public static void recordServerFailure(Context context, String endpoint, String reason) {
        Context safe = resolveContext(context);
        if (safe == null) return;
        String cleanEndpoint = clean(endpoint, 150);
        String cleanReason = clean(reason, MAX_REASON_LENGTH);
        if (cleanReason.isEmpty()) cleanReason = "The OneX request was not completed.";
        String displayReason = cleanEndpoint.isEmpty()
                ? cleanReason : cleanEndpoint + " — " + cleanReason;
        append(safe, TYPE_SERVER, displayReason, "", false, false);
    }

    public static void recordServerResponse(Context context, String endpoint, JSONObject response) {
        if (response == null) return;
        int httpStatus = response.optInt("_http_status", 200);
        String reason = extractServerFailureReason(endpoint, response, httpStatus);
        if (reason != null) recordServerFailure(context, endpoint, reason);
    }

    /** Records a request exception without misclassifying an offline preflight as a failure. */
    public static void recordRequestException(Context context, String endpoint, Throwable error) {
        if (error == null || ApiClient.isNetworkUnavailable(error) || !markExceptionReported(error)) return;
        if (error instanceof java.io.IOException) {
            recordServerFailure(context, endpoint,
                    error.getClass().getSimpleName() + ": " + error.getMessage());
        } else {
            recordJavaExceptionInternal(context, endpoint, error);
        }
    }

    /** Records an unexpected exception caught by normal application code. */
    public static void recordJavaException(Context context, String origin, Throwable error) {
        if (error == null || !markExceptionReported(error)) return;
        recordJavaExceptionInternal(context, origin, error);
    }

    private static void recordJavaExceptionInternal(Context context, String origin, Throwable error) {
        String type = error.getClass().getSimpleName();
        String message = clean(error.getMessage(), 350);
        String reason = type + (message.isEmpty() ? "" : ": " + message);
        String details = buildStackTrace(error);
        String safeOrigin = clean(origin, 120);
        if (!safeOrigin.isEmpty()) details = safeOrigin + "\n" + details;
        append(resolveContext(context), TYPE_JAVA, reason, details, false, false);
    }

    /** Persists a fatal uncaught exception synchronously before the Android process terminates. */
    static void recordFatalJavaException(Context context, Thread thread, Throwable error) {
        if (error == null) return;
        String threadName = thread == null ? "unknown" : clean(thread.getName(), 80);
        String reason = error.getClass().getSimpleName();
        String message = clean(error.getMessage(), 350);
        if (!message.isEmpty()) reason += ": " + message;
        append(resolveContext(context), TYPE_JAVA, reason,
                "Uncaught exception on thread " + threadName + "\n" + buildStackTrace(error),
                true, true);
    }

    /**
     * Consumed when a diagnostic is actually shown on a normal screen. Errors captured while
     * SplashActivity is visible remain pending until MainActivity (the login page) is resumed.
     */
    public static boolean consumePendingDisplay(Context context) {
        Context safe = resolveContext(context);
        if (safe == null) return false;
        SharedPreferences preferences = safe.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        synchronized (LOCK) {
            boolean pending = preferences.getBoolean(KEY_PENDING_DISPLAY, false);
            if (pending) preferences.edit().putBoolean(KEY_PENDING_DISPLAY, false).commit();
            return pending;
        }
    }

    /** Consumed once on the first normal screen after an uncaught exception/restart. */
    public static boolean consumeFatalPending(Context context) {
        Context safe = resolveContext(context);
        if (safe == null) return false;
        SharedPreferences preferences = safe.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        synchronized (LOCK) {
            boolean pending = preferences.getBoolean(KEY_FATAL_PENDING, false);
            if (pending) preferences.edit().putBoolean(KEY_FATAL_PENDING, false).commit();
            return pending;
        }
    }

    static String extractServerFailureReason(String endpoint, JSONObject response, int httpStatus) {
        if (response == null) return "The OneX response was empty.";
        // An announcement can expire or be replaced while its dialog is open. HTTP 410 is an
        // expected stale-content outcome, not a server diagnostic that should be shown to users.
        if ("/app/announcement/read".equals(endpoint) && httpStatus == 410
                && "announcement_not_available".equals(response.optString("error", ""))) {
            return null;
        }
        if (httpStatus < 200 || httpStatus >= 300) {
            String detail = firstNonEmpty(response, "error", "client_error", "auth", "auths", "status", "msg");
            return "HTTP " + httpStatus + (detail.isEmpty() ? "" : " — " + detail);
        }
        String error = response.optString("error", "").trim();
        if (!error.isEmpty() && !"null".equalsIgnoreCase(error)) return error;
        String clientError = response.optString("client_error", "").trim();
        if (!clientError.isEmpty() && !"null".equalsIgnoreCase(clientError)) return clientError;
        if (response.has("success") && !response.optBoolean("success", true)) {
            return firstNonEmpty(response, "message", "reason", "status", "auth", "msg").isEmpty()
                    ? "The request was rejected." : firstNonEmpty(response,
                    "message", "reason", "status", "auth", "msg");
        }
        if ("/app/signin".equals(endpoint) && response.optInt("msg", 0) != 1) {
            String signInReason = response.optString("auth", response.optString("auths", "")).trim();
            return signInReason.isEmpty() ? "OneX sign-in was rejected." : signInReason;
        }
        String auth = response.optString("auth", response.optString("auths", "")).trim();
        if (!auth.isEmpty()) {
            String normalized = auth.toLowerCase(java.util.Locale.ROOT);
            if (isFailureToken(normalized)) return auth;
            if ("/app/device/challenge".equals(endpoint)
                    && !"device challenge created".equals(normalized)) return auth;
            if ("/app/signin".equals(endpoint) && response.optInt("msg", 0) != 1) return auth;
        }
        String status = response.optString("status", "").trim();
        if (isFailureToken(status.toLowerCase(java.util.Locale.ROOT))) return status;
        String msg = response.optString("msg", "").trim();
        if (isFailureToken(msg.toLowerCase(java.util.Locale.ROOT))) return msg;
        if (response.has("raw_response")) return "The OneX response was not valid JSON.";
        return null;
    }

    private static boolean isFailureToken(String value) {
        if (value == null || value.isEmpty()) return false;
        return value.equals("error") || value.equals("failed") || value.equals("failure")
                || value.equals("rejected") || value.equals("denied") || value.equals("incorrect")
                || value.contains("incorrect password") || value.equals("deactivated")
                || value.contains("not allowed") || value.contains("unavailable")
                || value.contains("expired") || value.contains("invalid")
                || value.contains("limit reached") || value.contains("no_internet")
                || value.contains("forbidden") || value.contains("session_missing")
                || value.contains("refund_pending") || value.contains("refund_check_unavailable")
                || value.contains("account recovery required") || value.contains("device challenge expired")
                || value.contains("identity_storage_unavailable") || value.contains("legal_documents_unavailable");
    }

    private static String firstNonEmpty(JSONObject object, String... keys) {
        for (String key : keys) {
            String value = object.optString(key, "").trim();
            if (!value.isEmpty() && !"null".equalsIgnoreCase(value)) return value;
        }
        return "";
    }

    private static boolean markExceptionReported(Throwable error) {
        synchronized (REPORTED_EXCEPTIONS) {
            if (REPORTED_EXCEPTIONS.containsKey(error)) return false;
            REPORTED_EXCEPTIONS.put(error, Boolean.TRUE);
            return true;
        }
    }

    private static void append(Context context, String type, String reason,
                               String details, boolean fatal, boolean pendingFatal) {
        if (context == null || TextUtils.isEmpty(reason)) return;
        String safeReason = clean(reason, MAX_REASON_LENGTH);
        String safeDetails = clean(details, MAX_DETAILS_LENGTH);
        long now = System.currentTimeMillis();
        List<FailureRecord> records;
        FailureRecord newest;
        synchronized (LOCK) {
            SharedPreferences preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            JSONArray current = readStoredArray(context);
            JSONArray updated = new JSONArray();
            String id = now + "-" + Long.toHexString(System.nanoTime());
            JSONObject item = new JSONObject();
            try {
                item.put("id", id);
                item.put("type", type);
                item.put("reason", safeReason);
                item.put("details", safeDetails);
                item.put("occurred_at", now);
                item.put("fatal", fatal);
                updated.put(item);
                for (int i = 0; i < current.length() && updated.length() < MAX_RECORDS; i++) {
                    JSONObject existing = current.optJSONObject(i);
                    if (existing != null) updated.put(existing);
                }
            } catch (JSONException ignored) {
                return;
            }
            SharedPreferences.Editor editor = preferences.edit()
                    .putString(KEY_RECORDS, updated.toString())
                    .putBoolean(KEY_PENDING_DISPLAY, true);
            if (pendingFatal) editor.putBoolean(KEY_FATAL_PENDING, true);
            // Fatal crashes must reach disk before Android terminates the process.
            // Normal incidents update the in-memory preference snapshot immediately and
            // finish the disk write asynchronously to keep the UI responsive.
            if (pendingFatal) editor.commit();
            else editor.apply();
            records = readRecords(updated);
            newest = records.isEmpty() ? null : records.get(0);
        }
        if (!fatal) notifyListeners(records, newest);
    }

    private static List<FailureRecord> readRecords(JSONArray array) {
        List<FailureRecord> records = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            String id = item.optString("id", "");
            String reason = item.optString("reason", "");
            if (id.isEmpty() || reason.isEmpty()) continue;
            records.add(new FailureRecord(id, item.optString("type", TYPE_SERVER), reason,
                    item.optString("details", ""), item.optLong("occurred_at", 0L),
                    item.optBoolean("fatal", false)));
        }
        return Collections.unmodifiableList(records);
    }

    private static JSONArray readStoredArray(Context context) {
        SharedPreferences preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = preferences.getString(KEY_RECORDS, "[]");
        JSONArray stored;
        try {
            stored = new JSONArray(raw == null ? "[]" : raw);
        } catch (JSONException malformed) {
            stored = new JSONArray();
        }

        if (stored.length() <= MAX_RECORDS) return stored;

        // Older installations or interrupted migrations may contain more than the limit.
        // Keep the 100 most recent valid records, newest first, and persist the cleanup.
        List<JSONObject> validRecords = new ArrayList<>(stored.length());
        for (int i = 0; i < stored.length(); i++) {
            JSONObject item = stored.optJSONObject(i);
            if (item == null) continue;
            if (TextUtils.isEmpty(item.optString("id", ""))
                    || TextUtils.isEmpty(item.optString("reason", ""))) continue;
            validRecords.add(item);
        }
        validRecords.sort((left, right) -> Long.compare(
                right.optLong("occurred_at", 0L), left.optLong("occurred_at", 0L)));

        JSONArray trimmed = new JSONArray();
        for (int i = 0; i < validRecords.size() && i < MAX_RECORDS; i++) {
            trimmed.put(validRecords.get(i));
        }
        preferences.edit().putString(KEY_RECORDS, trimmed.toString()).apply();
        return trimmed;
    }

    private static void notifyListeners(List<FailureRecord> records, FailureRecord newest) {
        MAIN.post(() -> {
            for (Listener listener : LISTENERS) {
                try {
                    listener.onFailureLogChanged(records, newest);
                } catch (RuntimeException ignored) {
                    // A diagnostic listener must never crash the application.
                }
            }
        });
    }

    private static Context resolveContext(Context context) {
        if (context != null) return context.getApplicationContext();
        return appContext;
    }

    private static String clean(String value, int limit) {
        if (value == null) return "";
        String result = value.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", " ")
                .replaceAll("[\\t ]+", " ").trim();
        if (result.length() > limit) result = result.substring(0, limit);
        return result;
    }

    private static String buildStackTrace(Throwable error) {
        try (StringWriter writer = new StringWriter(); PrintWriter printWriter = new PrintWriter(writer)) {
            error.printStackTrace(printWriter);
            printWriter.flush();
            return clean(writer.toString(), MAX_DETAILS_LENGTH);
        } catch (Exception ignored) {
            return error.getClass().getName();
        }
    }
}
