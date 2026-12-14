package com.onex.app;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.onex.security.OneXDeviceAuth;

import org.json.JSONObject;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Executes signed P2P, OneX disbursement, seller-campaign, deposit, and withdrawal requests. */
public final class BalanceActionViewModel extends AndroidViewModel {
    public static final class ResultState {
        public final String action;
        public final boolean loading;
        public final boolean success;
        public final boolean networkUnavailable;
        public final JSONObject response;
        public final boolean statusLookup;
        public final String operationMode;

        ResultState(String action, boolean loading, boolean success,
                    boolean networkUnavailable, JSONObject response, boolean statusLookup) {
            this(action, loading, success, networkUnavailable, response, statusLookup, "");
        }

        ResultState(String action, boolean loading, boolean success,
                    boolean networkUnavailable, JSONObject response, boolean statusLookup,
                    String operationMode) {
            this.action = action;
            this.loading = loading;
            this.success = success;
            this.networkUnavailable = networkUnavailable;
            this.response = response;
            this.statusLookup = statusLookup;
            this.operationMode = operationMode == null ? "" : operationMode;
        }
    }

    public static final class FreeBalanceState {
        public final boolean loading;
        public final boolean success;
        public final boolean networkUnavailable;
        public final String available;
        public final String errorCode;

        FreeBalanceState(boolean loading, boolean success, boolean networkUnavailable,
                         String available, String errorCode) {
            this.loading = loading;
            this.success = success;
            this.networkUnavailable = networkUnavailable;
            this.available = available == null ? "" : available;
            this.errorCode = errorCode == null ? "" : errorCode;
        }
    }

    private static final String PREFS = "onex_app_preferences";
    private static final String PREF_LAST_USERNAME = "last_username";
    private static final int REQUEST_TIMEOUT_MS = 120_000;
    private static final int SNAPSHOT_TIMEOUT_MS = 35_000;
    private static final long FREE_BALANCE_CACHE_MAX_AGE_MS = 15_000L;
    private static final java.util.regex.Pattern FREE_BALANCE_PATTERN =
            java.util.regex.Pattern.compile("\\d{1,30}(?:\\.\\d{1,18})?");

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final MutableLiveData<ResultState> result = new MutableLiveData<>();
    private final MutableLiveData<FreeBalanceState> freeBalanceResult = new MutableLiveData<>();
    private volatile boolean running;
    private volatile boolean freeBalanceLoading;
    private volatile boolean cleared;
    private volatile String latestFreeXtuBalance = "";
    private volatile long latestFreeXtuBalanceAtMs;

    public BalanceActionViewModel(@NonNull Application application) {
        super(application);
    }

    public LiveData<ResultState> getResult() {
        return result;
    }

    public LiveData<FreeBalanceState> getFreeBalanceResult() {
        return freeBalanceResult;
    }

    public String getLatestFreeXtuBalance() {
        return latestFreeXtuBalance;
    }

    /**
     * Refreshes the spendable XTU-free balance only after the user selects system disbursement.
     * It uses the signed session-only snapshot; opening an action screen performs no network call.
     */
    public synchronized void refreshFreeXtuBalance() {
        if (cleared || freeBalanceLoading || running) return;
        long now = android.os.SystemClock.elapsedRealtime();
        if (isValidFreeBalance(latestFreeXtuBalance)
                && now - latestFreeXtuBalanceAtMs < FREE_BALANCE_CACHE_MAX_AGE_MS) {
            publishFreeBalance(new FreeBalanceState(false, true, false, latestFreeXtuBalance, ""));
            return;
        }
        String username = getLastUsername();
        if (username == null || username.trim().isEmpty()) {
            publishFreeBalance(new FreeBalanceState(false, false, false, "", "session_missing"));
            return;
        }
        freeBalanceLoading = true;
        publishFreeBalance(new FreeBalanceState(true, false, false, latestFreeXtuBalance, ""));
        executor.execute(() -> executeFreeBalanceRefresh(username.trim()));
    }

    private void executeFreeBalanceRefresh(String username) {
        try {
            OneXDeviceAuth deviceAuth = new OneXDeviceAuth(getApplication(), username);
            String token = deviceAuth.loadSessionToken();
            if (token == null || token.isEmpty()) {
                publishFreeBalance(new FreeBalanceState(false, false, false, "", "session_missing"));
                return;
            }
            JSONObject payload = new JSONObject()
                    .put("user", username)
                    .put("pswd", "")
                    .put("tkn", token)
                    .put("session_only", true)
                    .put("legal_language", currentLegalLanguage());
            JSONObject snapshot = ApiClient.postProtectedWithTimeout(
                    "/app/user-last-stock", payload, deviceAuth, token, SNAPSHOT_TIMEOUT_MS);
            if (isSnapshotFailure(snapshot, snapshot == null ? "" : snapshot.optString("msg", ""))) {
                publishFreeBalance(new FreeBalanceState(false, false, false, latestFreeXtuBalance,
                        snapshot == null ? "snapshot_unavailable" :
                                snapshot.optString("client_error", snapshot.optString("error", "snapshot_unavailable"))));
                return;
            }
            JSONObject freeBalance = snapshot.optJSONObject("xtu_free");
            String available = freeBalance == null ? "" : freeBalance.optString("available", "").trim();
            if (!isValidFreeBalance(available)) {
                publishFreeBalance(new FreeBalanceState(false, false, false, latestFreeXtuBalance,
                        "snapshot_unavailable"));
                return;
            }
            latestFreeXtuBalance = available;
            latestFreeXtuBalanceAtMs = android.os.SystemClock.elapsedRealtime();
            publishFreeBalance(new FreeBalanceState(false, true, false, available, ""));
        } catch (ApiClient.NetworkUnavailableException unavailable) {
            publishFreeBalance(new FreeBalanceState(false, false, true, latestFreeXtuBalance,
                    "network_unavailable"));
        } catch (Exception exception) {
            publishFreeBalance(new FreeBalanceState(false, false, false, latestFreeXtuBalance,
                    "snapshot_unavailable"));
        } finally {
            synchronized (this) { freeBalanceLoading = false; }
        }
    }

    private boolean isValidFreeBalance(String value) {
        return value != null && FREE_BALANCE_PATTERN.matcher(value.trim()).matches();
    }

    private void publishFreeBalance(FreeBalanceState state) {
        if (cleared) return;
        mainHandler.post(() -> {
            if (!cleared) freeBalanceResult.setValue(state);
        });
    }

    public synchronized boolean isRunning() {
        return running;
    }

    public String getLastUsername() {
        return getApplication().getSharedPreferences(PREFS, Application.MODE_PRIVATE)
                .getString(PREF_LAST_USERNAME, "");
    }

    public synchronized void submit(String action, String asset, String password,
                                    String recipient, String amount) {
        submit(action, asset, password, recipient, amount, BalanceActionActivity.TRANSFER_MODE_P2P);
    }

    public synchronized void submit(String action, String asset, String password,
                                    String recipient, String amount, String operationMode) {
        if (running || cleared || !BalanceActionActivity.isSupportedAction(action)) return;
        String username = getLastUsername();
        String mode = normalizeOperationMode(action, operationMode);
        if (username == null || username.trim().isEmpty()) {
            publish(new ResultState(action, false, false, false,
                    error("session_missing"), false, mode));
            return;
        }
        running = true;
        publish(new ResultState(action, true, false, false, null, false, mode));
        executor.execute(() -> executeSubmit(action, username.trim(), asset,
                password, recipient, amount, mode));
    }

    public synchronized void checkStatus(String action, String password, String requestId) {
        checkStatus(action, BalanceActionActivity.TRANSFER_MODE_P2P, password, requestId);
    }

    public synchronized void checkStatus(String action, String operationMode,
                                         String password, String requestId) {
        if (running || cleared || !BalanceActionActivity.isSupportedAction(action)) return;
        String username = getLastUsername();
        String mode = normalizeOperationMode(action, operationMode);
        if (username == null || username.trim().isEmpty() || requestId == null
                || requestId.trim().isEmpty()) {
            publish(new ResultState(action, false, false, false,
                    error("status_reference_missing"), true, mode));
            return;
        }
        running = true;
        publish(new ResultState(action, true, false, false, null, true, mode));
        executor.execute(() -> executeStatus(action, username.trim(), password, requestId.trim(), mode));
    }

    private void executeSubmit(String action, String username, String asset,
                               String password, String recipient, String amount, String operationMode) {
        OneXDeviceAuth deviceAuth = null;
        try {
            deviceAuth = new OneXDeviceAuth(getApplication(), username);
            String token = deviceAuth.loadSessionToken();
            if (token == null || token.isEmpty()) {
                finish(new ResultState(action, false, false, false,
                        error("session_missing"), false, operationMode));
                return;
            }

            JSONObject response;
            switch (action) {
                case BalanceActionActivity.ACTION_DEPOSIT:
                    response = requestDeposit(username, password, token, deviceAuth, asset);
                    break;
                case BalanceActionActivity.ACTION_TRANSFER:
                    if (BalanceActionActivity.TRANSFER_MODE_SYSTEM_DISBURSEMENT.equals(operationMode)) {
                        response = requestSystemDisbursement(username, password, token, deviceAuth, amount);
                    } else {
                        response = requestP2pTransfer(username, password, token, deviceAuth,
                                recipient, amount);
                    }
                    break;
                case BalanceActionActivity.ACTION_SELL:
                    response = requestSellerCampaignJoin(username, password, token, deviceAuth);
                    break;
                case BalanceActionActivity.ACTION_WITHDRAW:
                    response = requestWithdrawal(username, password, token, deviceAuth, amount);
                    break;
                default:
                    throw new IllegalArgumentException("Unsupported financial action");
            }
            boolean success = isSuccessful(action, operationMode, response);
            finish(new ResultState(action, false, success, false, response, false, operationMode));
        } catch (ApiClient.NetworkUnavailableException unavailable) {
            finish(new ResultState(action, false, false, true, error("network_unavailable"), false, operationMode));
        } catch (Exception exception) {
            finish(new ResultState(action, false, false, false,
                    error("request_failed"), false, operationMode));
        } finally {
            synchronized (this) { running = false; }
        }
    }

    private JSONObject requestDeposit(String username, String password, String token,
                                      OneXDeviceAuth deviceAuth, String requestedAsset) throws Exception {
        String asset = "XTU".equalsIgnoreCase(requestedAsset) ? "XTU" : "BSC-USD";
        JSONObject snapshotBody = authenticatedBody(username, password, token)
                .put("legal_language", currentLegalLanguage());
        JSONObject snapshot = ApiClient.postProtectedWithTimeout(
                "/app/user-last-stock", snapshotBody, deviceAuth, token, REQUEST_TIMEOUT_MS);
        String snapshotMessage = snapshot.optString("msg", "");
        if (isSnapshotFailure(snapshot, snapshotMessage)) {
            return snapshot;
        }

        boolean available;
        String address;
        if ("XTU".equals(asset)) {
            available = snapshot.optBoolean("xtu_deposit_allowed", false);
            address = snapshot.optString("xtu_deposit_addr", "").trim();
        } else {
            available = snapshot.optBoolean("deposit_allowed", false);
            address = snapshot.optString("deposit_addr", "").trim();
        }
        if (!available || address.isEmpty() || "null".equalsIgnoreCase(address)) {
            return error("deposit_unavailable").put("reason",
                    snapshot.optString("deposit_unavailable_reason",
                            snapshot.optString("xtu_deposit_unavailable_reason", "")));
        }

        JSONObject configBody = authenticatedBody(username, password, token)
                .put("asset", asset);
        JSONObject config = ApiClient.postProtectedWithTimeout(
                "/app/deposit", configBody, deviceAuth, token, REQUEST_TIMEOUT_MS);
        if (!"ok".equalsIgnoreCase(config.optString("msg", ""))
                || !config.optBoolean("deposit_allowed", false)) {
            return config;
        }
        return new JSONObject()
                .put("operation", "deposit")
                .put("asset", asset)
                .put("deposit_address", "XTU".equals(asset)
                        ? config.optString("deposit_to_address", address) : address)
                .put("snapshot", snapshot)
                .put("config", config);
    }

    private JSONObject requestP2pTransfer(String username, String password, String token,
                                          OneXDeviceAuth deviceAuth, String recipient,
                                          String amount) throws Exception {
        JSONObject body = new JSONObject()
                .put("sender", username)
                .put("pswd", password)
                .put("dest", recipient)
                .put("amount", amount)
                .put("tkn", token);
        return ApiClient.postProtectedWithTimeout(
                "/app/xtu-transfer", body, deviceAuth, token, REQUEST_TIMEOUT_MS);
    }

    private JSONObject requestSystemDisbursement(String username, String password, String token,
                                                  OneXDeviceAuth deviceAuth, String amount) throws Exception {
        JSONObject snapshot = ApiClient.postProtectedWithTimeout(
                "/app/user-last-stock",
                authenticatedBody(username, password, token).put("legal_language", currentLegalLanguage()),
                deviceAuth, token, REQUEST_TIMEOUT_MS);
        if (isSnapshotFailure(snapshot, snapshot.optString("msg", ""))) return snapshot;
        JSONObject freeBalance = snapshot.optJSONObject("xtu_free");
        if (freeBalance != null) {
            String availableText = freeBalance.optString("available", "0");
            if (new BigDecimal(amount).compareTo(new BigDecimal(availableText)) > 0) {
                return error("sale_insufficient_free_balance").put("available", availableText);
            }
        }
        JSONObject globalDisbursement = snapshot.optJSONObject("global_disbursement");
        if (globalDisbursement != null) {
            boolean allowed = globalDisbursement.optBoolean("individual_sale_to_onex_allowed",
                    globalDisbursement.optBoolean("onex_disbursement_allowed", true));
            if (!allowed) return error("sale_not_open");
            String minimumText = globalDisbursement.optString("individual_sale_minimum_xtu", "").trim();
            if (!minimumText.isEmpty() && !"null".equalsIgnoreCase(minimumText)
                    && new BigDecimal(amount).compareTo(new BigDecimal(minimumText)) < 0) {
                return error("sale_below_current_minimum").put("minimum", minimumText);
            }
        }
        JSONObject body = new JSONObject()
                .put("sender", username)
                .put("pswd", password)
                .put("dest", "ONEX")
                .put("amount", amount)
                .put("tkn", token);
        return ApiClient.postProtectedWithTimeout(
                "/app/xtu-transfer", body, deviceAuth, token, REQUEST_TIMEOUT_MS);
    }

    private JSONObject requestWithdrawal(String username, String password, String token,
                                         OneXDeviceAuth deviceAuth, String amount) throws Exception {
        JSONObject body = authenticatedBody(username, password, token).put("amount", amount);
        return ApiClient.postProtectedWithTimeout(
                "/app/xtu2wallet", body, deviceAuth, token, REQUEST_TIMEOUT_MS);
    }

    /** Explicit user opt-in: the server applies eligibility and reserves seller-campaign assets. */
    private JSONObject requestSellerCampaignJoin(String username, String password, String token,
                                                  OneXDeviceAuth deviceAuth) throws Exception {
        JSONObject body = authenticatedBody(username, password, token);
        return ApiClient.postProtectedWithTimeout(
                "/app/join-system-sellers", body, deviceAuth, token, REQUEST_TIMEOUT_MS);
    }

    private void executeStatus(String action, String username, String password, String requestId,
                               String operationMode) {
        try {
            OneXDeviceAuth deviceAuth = new OneXDeviceAuth(getApplication(), username);
            String token = deviceAuth.loadSessionToken();
            if (token == null || token.isEmpty()) {
                finish(new ResultState(action, false, false, false,
                        error("session_missing"), true, operationMode));
                return;
            }
            JSONObject body = authenticatedBody(username, password, token);
            String path;
            if (BalanceActionActivity.ACTION_TRANSFER.equals(action)
                    && BalanceActionActivity.TRANSFER_MODE_SYSTEM_DISBURSEMENT.equals(operationMode)) {
                path = "/app/disbursement/status";
                body.put("disbursement_id", requestId);
            } else if (BalanceActionActivity.ACTION_WITHDRAW.equals(action)) {
                path = "/app/xtu2wallet/status";
                body.put("reference", requestId);
            } else {
                finish(new ResultState(action, false, false, false,
                        error("status_not_supported"), true, operationMode));
                return;
            }
            JSONObject response = ApiClient.postProtectedWithTimeout(
                    path, body, deviceAuth, token, REQUEST_TIMEOUT_MS);
            finish(new ResultState(action, false, true, false, response, true, operationMode));
        } catch (ApiClient.NetworkUnavailableException unavailable) {
            finish(new ResultState(action, false, false, true, error("network_unavailable"), true, operationMode));
        } catch (Exception exception) {
            finish(new ResultState(action, false, false, false,
                    error("request_failed"), true, operationMode));
        } finally {
            synchronized (this) { running = false; }
        }
    }

    private String currentLegalLanguage() {
        android.os.LocaleList locales = getApplication().getResources().getConfiguration().getLocales();
        String language = locales.isEmpty() ? Locale.getDefault().getLanguage() : locales.get(0).getLanguage();
        return "fr".equalsIgnoreCase(language) ? "fr" : "en";
    }

    private JSONObject authenticatedBody(String username, String password, String token) throws Exception {
        return new JSONObject().put("user", username).put("pswd", password).put("tkn", token);
    }

    private boolean isSuccessful(String action, String operationMode, JSONObject response) {
        if (response == null || isAuthFailure(response)) return false;
        if (BalanceActionActivity.ACTION_DEPOSIT.equals(action)) {
            return "deposit".equals(response.optString("operation"))
                    && !response.optString("deposit_address", "").isEmpty();
        }
        if (BalanceActionActivity.ACTION_TRANSFER.equals(action)) {
            if (BalanceActionActivity.TRANSFER_MODE_SYSTEM_DISBURSEMENT.equals(operationMode)) {
                return "processing".equalsIgnoreCase(response.optString("transf", ""))
                        && !response.optString("disbursement_id", "").trim().isEmpty();
            }
            return "sent".equalsIgnoreCase(response.optString("transf", ""));
        }
        if (BalanceActionActivity.ACTION_SELL.equals(action)) {
            return "ok".equalsIgnoreCase(response.optString("msg", ""))
                    && response.optInt("seller_status", 0) == 1
                    && !response.optString("campaign_id", "").trim().isEmpty();
        }
        if (BalanceActionActivity.ACTION_WITHDRAW.equals(action)) {
            return "processing".equalsIgnoreCase(response.optString("transf", ""))
                    && "queued".equalsIgnoreCase(response.optString("status", ""))
                    && !response.optString("reference", "").trim().isEmpty();
        }
        return false;
    }

    private String normalizeOperationMode(String action, String operationMode) {
        if (!BalanceActionActivity.ACTION_TRANSFER.equals(action)) return "";
        if (BalanceActionActivity.TRANSFER_MODE_SYSTEM_DISBURSEMENT.equals(operationMode)) {
            return BalanceActionActivity.TRANSFER_MODE_SYSTEM_DISBURSEMENT;
        }
        return BalanceActionActivity.TRANSFER_MODE_P2P;
    }

    private boolean isAuthFailure(JSONObject response) {
        String auth = response.optString("auth", "").toLowerCase(Locale.ROOT);
        String auths = response.optString("auths", "").toLowerCase(Locale.ROOT);
        return auth.contains("forbidden") || auth.contains("not allowed")
                || auths.contains("deactivated")
                || "forbidden request".equalsIgnoreCase(response.optString("msg", ""));
    }

    /** Detects an unsuccessful profile snapshot without treating the legacy numeric msg as an error. */
    private boolean isSnapshotFailure(JSONObject response, String message) {
        if (response == null || isAuthFailure(response)) return true;
        String normalized = message == null ? "" : message.trim().toLowerCase(Locale.ROOT);
        String errorText = response.optString("error", "").trim();
        return "error".equals(normalized) || "not allowed".equals(normalized)
                || "forbidden request".equals(normalized)
                || !errorText.isEmpty() && !"null".equalsIgnoreCase(errorText);
    }

    private JSONObject error(String code) {
        JSONObject payload = new JSONObject();
        try {
            payload.put("client_error", code);
        } catch (org.json.JSONException ignored) {
            // A fixed key and string value cannot normally fail; keep a valid empty payload as fallback.
        }
        return payload;
    }

    private void finish(ResultState next) {
        synchronized (this) { running = false; }
        publish(next);
    }

    private void publish(ResultState next) {
        if (cleared) return;
        mainHandler.post(() -> {
            if (!cleared) result.setValue(next);
        });
    }

    @Override
    protected void onCleared() {
        cleared = true;
        executor.shutdownNow();
        mainHandler.removeCallbacksAndMessages(null);
        super.onCleared();
    }
}
