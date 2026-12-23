package com.onex.app;

import android.app.Application;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.onex.security.OneXDeviceAuth;

import org.json.JSONObject;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Keeps the device-bound sign-in flow alive across HomeActivity configuration changes. */
public final class SignInViewModel extends AndroidViewModel {
    public interface AnnouncementAckCallback {
        void onComplete(boolean acknowledged, boolean networkUnavailable, boolean noLongerAvailable);
    }

    public enum Status {
        IDLE,
        REQUESTING_CHALLENGE,
        WAITING_FOR_SEED,
        SIGNING_IN,
        PASSWORD_CHANGE_REQUIRED,
        PASSWORD_CHANGE_RUNNING,
        PASSWORD_CHANGE_FAILED,
        PASSWORD_CHANGED,
        SUCCESS,
        FAILED
    }

    public static final class UiState {
        public final Status status;
        public final int progress;
        public final JSONObject response;
        public final int messageRes;

        UiState(Status status, int progress, JSONObject response, int messageRes) {
            this.status = status;
            this.progress = progress;
            this.response = response;
            this.messageRes = messageRes;
        }
    }

    private static final int AUTH_REQUEST_TIMEOUT_MS = 120_000;
    private static final String PREFS = "onex_app_preferences";
    private static final String PREF_LAST_USERNAME = "last_username";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final MutableLiveData<UiState> state = new MutableLiveData<>(
            new UiState(Status.IDLE, 10, null, 0));
    private final MutableLiveData<JSONObject> accountSnapshot = new MutableLiveData<>();
    private final MutableLiveData<Boolean> accountSnapshotUnavailable =
            new MutableLiveData<>(false);
    private final Set<String> acknowledgedAdminAnnouncementIds = ConcurrentHashMap.newKeySet();

    private volatile boolean cancelled;
    private volatile boolean seedSubmitted;
    private volatile boolean passwordChangeInProgress;
    private volatile boolean accountRefreshInProgress;
    private boolean started;
    private boolean forceRefreshPending;
    private String forceRefreshPendingLanguage = "en";
    private long lastAccountRefreshElapsedMs;
    private String username = "";
    private String password = "";
    private String challengeId = "";
    private String challengeMessage = "";
    private String sessionToken = "";
    private long authenticationNetworkElapsedMs;
    private OneXDeviceAuth deviceAuth;

    public SignInViewModel(@NonNull Application application) {
        super(application);
    }

    public LiveData<UiState> getState() {
        return state;
    }

    public LiveData<JSONObject> getAccountSnapshot() {
        return accountSnapshot;
    }

    public LiveData<Boolean> getAccountSnapshotUnavailable() {
        return accountSnapshotUnavailable;
    }

    public String getUsername() {
        return username;
    }

    public synchronized void start(OneXApp.PendingSignIn credentials) {
        if (started) return;
        started = true;
        if (credentials == null || credentials.username == null || credentials.password == null
                || credentials.username.trim().isEmpty() || credentials.password.isEmpty()) {
            publish(new UiState(Status.FAILED, 10, null, R.string.network_error));
            return;
        }
        username = credentials.username;
        password = credentials.password;
        publish(new UiState(Status.REQUESTING_CHALLENGE, 10, null, 0));
        executor.execute(this::requestDeviceChallenge);
    }

    private void requestDeviceChallenge() {
        if (cancelled) return;
        try {
            deviceAuth = new OneXDeviceAuth(getApplication(), username);
            JSONObject payload = new JSONObject()
                    .put("user", username)
                    .put("device_id", deviceAuth.getDeviceId())
                    .put("device_public_key", deviceAuth.getPublicKeyBase64());
            JSONObject challenge = postAuthenticationRequest("/app/device/challenge", payload);
            if (!"device challenge created".equals(challenge.optString("auth"))) {
                fail(challenge, 0);
                return;
            }

            challengeId = challenge.optString("challenge_id", "");
            challengeMessage = challenge.optString("challenge_message", "");
            if (challengeId.isEmpty() || challengeMessage.isEmpty()) {
                fail(null, R.string.network_error);
                return;
            }

            boolean seedRequired = challenge.optBoolean("seed_required", false);
            if (seedRequired) {
                publish(new UiState(Status.WAITING_FOR_SEED, 45, null, 0));
            } else {
                performSignIn("");
            }
        } catch (ApiClient.NetworkUnavailableException error) {
            fail(null, R.string.internet_unavailable);
        } catch (Exception error) {
            FailureLogManager.recordRequestException(getApplication(), "/app/device/challenge", error);
            fail(null, 0);
        }
    }

    public synchronized void submitSeed(String seed) {
        if (cancelled || seedSubmitted || seed == null || seed.length() < 10 || seed.length() > 50) return;
        seedSubmitted = true;
        publish(new UiState(Status.SIGNING_IN, 75, null, 0));
        executor.execute(() -> performSignIn(seed));
    }

    public boolean isSeedSubmissionInProgress() {
        return seedSubmitted;
    }

    private void performSignIn(String seed) {
        if (cancelled) return;
        publish(new UiState(Status.SIGNING_IN, 75, null, 0));
        try {
            String signature = deviceAuth.signChallenge(challengeMessage);
            JSONObject payload = new JSONObject()
                    .put("user", username)
                    .put("pswd", password)
                    .put("seed", seed)
                    .put("device_id", deviceAuth.getDeviceId())
                    .put("device_challenge_id", challengeId)
                    .put("device_signature", signature)
                    .put("device_model", getDeviceModel())
                    .put("app_language", "fr".equalsIgnoreCase(
                            AppLocale.primaryLanguage(getApplication())) ? "fr" : "en");
            JSONObject response = postAuthenticationRequest("/app/signin", payload);
            if (response.optInt("msg", 0) != 1) {
                fail(response, 0);
                return;
            }

            sessionToken = response.optString("tkn", "");
            if (sessionToken.isEmpty()) {
                fail(null, R.string.network_error);
                return;
            }
            deviceAuth.saveSessionToken(sessionToken);
            getApplication().getSharedPreferences(PREFS, Application.MODE_PRIVATE)
                    .edit()
                    .putString(PREF_LAST_USERNAME, username)
                    .putBoolean("onex_disbursement_allowed",
                            response.optBoolean("onex_disbursement_allowed", false))
                    .apply();

            if (response.optBoolean("password_change_required", false)) {
                password = "";
                publish(new UiState(Status.PASSWORD_CHANGE_REQUIRED, 100, response, 0));
            } else {
                password = "";
                publish(new UiState(Status.SUCCESS, 100, response, 0));
            }
        } catch (ApiClient.NetworkUnavailableException error) {
            fail(null, R.string.internet_unavailable);
        } catch (Exception error) {
            FailureLogManager.recordRequestException(getApplication(), "/app/signin", error);
            fail(null, 0);
        }
    }

    public synchronized void changePassword(String newPassword) {
        if (cancelled || passwordChangeInProgress || deviceAuth == null
                || sessionToken.isEmpty() || password.isEmpty()) return;
        passwordChangeInProgress = true;
        publish(new UiState(Status.PASSWORD_CHANGE_RUNNING, 100, null, 0));
        executor.execute(() -> {
            try {
                JSONObject payload = new JSONObject()
                        .put("user", username)
                        .put("pswd1", password)
                        .put("pswd2", newPassword)
                        .put("tkn", sessionToken);
                JSONObject response = ApiClient.postProtectedWithTimeout(
                        "/app/modify-pin-or-password", payload, deviceAuth, sessionToken,
                        AUTH_REQUEST_TIMEOUT_MS);
                String auth = response.optString("auth", "");
                if ("updated".equals(auth) || "changed".equals(auth) || "ok".equals(auth)) {
                    deviceAuth.clearSessionToken();
                    sessionToken = "";
                    password = "";
                    passwordChangeInProgress = false;
                    publish(new UiState(Status.PASSWORD_CHANGED, 100, response,
                            R.string.password_changed));
                } else {
                    if (FailureLogManager.extractServerFailureReason("/app/modify-pin-or-password",
                            response, response.optInt("_http_status", 200)) == null) {
                        FailureLogManager.recordServerFailure(getApplication(),
                                "/app/modify-pin-or-password", "OneX rejected the password update.");
                    }
                    passwordChangeInProgress = false;
                    publish(new UiState(Status.PASSWORD_CHANGE_FAILED, 100, response, 0));
                }
            } catch (ApiClient.NetworkUnavailableException error) {
                passwordChangeInProgress = false;
                publish(new UiState(Status.PASSWORD_CHANGE_FAILED, 100, null,
                        R.string.internet_unavailable));
            } catch (Exception error) {
                FailureLogManager.recordRequestException(getApplication(), "/app/modify-pin-or-password", error);
                passwordChangeInProgress = false;
                publish(new UiState(Status.PASSWORD_CHANGE_FAILED, 100, null,
                        R.string.network_error));
            }
        });
    }


    /**
     * Refreshes profile and legal document versions using
     * the active signed device session. No password or recovery secret is stored
     * or replayed for background read-only refreshes.
     */
    public synchronized void refreshAccountSnapshot(String legalLanguage) {
        refreshAccountSnapshot(legalLanguage, false);
    }

    public synchronized void refreshAccountSnapshot(String legalLanguage, boolean force) {
        if (cancelled || !started || username.isEmpty() || sessionToken.isEmpty() || deviceAuth == null) return;
        final String requestedLanguage = "fr".equalsIgnoreCase(legalLanguage) ? "fr" : "en";
        if (accountRefreshInProgress) {
            if (force) {
                forceRefreshPending = true;
                forceRefreshPendingLanguage = requestedLanguage;
            }
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (!force && now - lastAccountRefreshElapsedMs < 15_000L) return;
        lastAccountRefreshElapsedMs = now;
        accountRefreshInProgress = true;
        executor.execute(() -> {
            try {
                JSONObject payload = new JSONObject()
                        .put("user", username)
                        .put("pswd", "")
                        .put("tkn", sessionToken)
                        .put("session_only", true)
                        .put("legal_language", requestedLanguage);
                JSONObject response = ApiClient.postProtectedWithTimeout(
                        "/app/user-last-stock", payload, deviceAuth, sessionToken, 35_000);
                if (response.has("legal_document_updates") && response.has("account_profile")) {
                    accountSnapshotUnavailable.postValue(Boolean.FALSE);
                    accountSnapshot.postValue(response);
                } else {
                    accountSnapshotUnavailable.postValue(Boolean.TRUE);
                }
            } catch (Exception error) {
                accountSnapshotUnavailable.postValue(Boolean.TRUE);
                FailureLogManager.recordRequestException(getApplication(),
                        "/app/user-last-stock (account refresh)", error);
                // A transient refresh error is logged without navigating away from Home.
            } finally {
                boolean runPendingRefresh;
                String pendingLanguage;
                synchronized (SignInViewModel.this) {
                    accountRefreshInProgress = false;
                    runPendingRefresh = forceRefreshPending && !cancelled;
                    pendingLanguage = forceRefreshPendingLanguage;
                    forceRefreshPending = false;
                }
                if (runPendingRefresh) {
                    mainHandler.post(() -> refreshAccountSnapshot(pendingLanguage, true));
                }
            }
        });
    }

    public boolean wasAdminAnnouncementAcknowledged(String announcementId) {
        return announcementId != null && acknowledgedAdminAnnouncementIds.contains(announcementId);
    }

    public void acknowledgeAdminAnnouncement(String announcementId, AnnouncementAckCallback callback) {
        final String id = announcementId == null ? "" : announcementId.trim();
        if (callback == null || !id.matches("[1-9][0-9]{0,19}")) return;
        final String requestUsername;
        final String requestToken;
        final OneXDeviceAuth requestDeviceAuth;
        synchronized (this) {
            if (cancelled || username.isEmpty() || sessionToken.isEmpty() || deviceAuth == null) {
                mainHandler.post(() -> callback.onComplete(false, false, false));
                return;
            }
            requestUsername = username;
            requestToken = sessionToken;
            requestDeviceAuth = deviceAuth;
        }
        try {
            executor.execute(() -> {
                boolean acknowledged = false;
                boolean networkUnavailable = false;
                boolean noLongerAvailable = false;
                try {
                    JSONObject payload = new JSONObject()
                            .put("user", requestUsername)
                            .put("tkn", requestToken)
                            .put("announcement_id", id);
                    JSONObject response = ApiClient.postProtected(
                            "/app/announcement/read", payload, requestDeviceAuth, requestToken);
                    acknowledged = response.optBoolean("acknowledged", false)
                            && id.equals(response.optString("announcement_id", ""));
                    noLongerAvailable = response.optInt("_http_status", 200) == 410
                            && "announcement_not_available".equals(response.optString("error", ""));
                    if (acknowledged) acknowledgedAdminAnnouncementIds.add(id);
                    if (!acknowledged && !noLongerAvailable && FailureLogManager.extractServerFailureReason(
                            "/app/announcement/read", response, response.optInt("_http_status", 200)) == null) {
                        FailureLogManager.recordServerFailure(getApplication(),
                                "/app/announcement/read", "OneX did not confirm the administrative announcement receipt.");
                    }
                } catch (ApiClient.NetworkUnavailableException error) {
                    networkUnavailable = true;
                } catch (Exception error) {
                    networkUnavailable = ApiClient.isNetworkUnavailable(error);
                    FailureLogManager.recordRequestException(getApplication(), "/app/announcement/read", error);
                }
                final boolean finalAcknowledged = acknowledged;
                final boolean finalNetworkUnavailable = networkUnavailable;
                final boolean finalNoLongerAvailable = noLongerAvailable;
                mainHandler.post(() -> {
                    if (!cancelled) callback.onComplete(
                            finalAcknowledged, finalNetworkUnavailable, finalNoLongerAvailable);
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException rejected) {
            mainHandler.post(() -> callback.onComplete(false, false, false));
        }
    }

    private static String getDeviceModel() {
        String manufacturer = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.trim();
        String model = Build.MODEL == null ? "" : Build.MODEL.trim();
        String combined;
        if (model.isEmpty()) {
            combined = manufacturer;
        } else if (!manufacturer.isEmpty() && model.toLowerCase(Locale.ROOT)
                .startsWith(manufacturer.toLowerCase(Locale.ROOT))) {
            combined = model;
        } else {
            combined = manufacturer.isEmpty() ? model : manufacturer + " " + model;
        }
        combined = combined.replaceAll("[\\p{Cntrl}\\s]+", " ").trim()
                .toUpperCase(Locale.ROOT);
        if (combined.isEmpty()) combined = "ANDROID DEVICE";
        return combined.length() > 100 ? combined.substring(0, 100) : combined;
    }

    /** Shares one 120-second OneX-wait budget across the challenge and sign-in calls. */
    private JSONObject postAuthenticationRequest(String path, JSONObject payload) throws Exception {
        long remaining = AUTH_REQUEST_TIMEOUT_MS - authenticationNetworkElapsedMs;
        if (remaining < 1000L) {
            throw new java.net.SocketTimeoutException("OneX sign-in exceeded its two-minute response budget.");
        }
        long requestStartedAt = SystemClock.elapsedRealtime();
        try {
            return ApiClient.postWithTimeout(path, payload, (int) remaining);
        } finally {
            authenticationNetworkElapsedMs += Math.max(
                    0L, SystemClock.elapsedRealtime() - requestStartedAt);
        }
    }

    private void fail(JSONObject response, int messageRes) {
        if (cancelled) return;
        if (response != null) {
            if (FailureLogManager.extractServerFailureReason("/app/signin", response,
                    response.optInt("_http_status", 200)) == null) {
                FailureLogManager.recordServerFailure(getApplication(), "/app/signin",
                        "The authentication response was rejected.");
            }
        } else if (messageRes != 0 && messageRes != R.string.internet_unavailable) {
            FailureLogManager.recordServerFailure(getApplication(), "/app/signin",
                    "The authentication response was incomplete.");
        }
        password = "";
        if (!sessionToken.isEmpty() && deviceAuth != null) {
            deviceAuth.clearSessionToken();
        }
        sessionToken = "";
        publish(new UiState(Status.FAILED, 10, response, messageRes));
    }

    private void publish(UiState next) {
        if (cancelled) return;
        mainHandler.post(() -> {
            if (!cancelled) state.setValue(next);
        });
    }

    public void abandonPasswordChange() {
        if (deviceAuth != null) deviceAuth.clearSessionToken();
        password = "";
        sessionToken = "";
        passwordChangeInProgress = false;
    }

    public void cancel() {
        cancelled = true;
        forceRefreshPending = false;
        executor.shutdownNow();
        password = "";
        sessionToken = "";
        passwordChangeInProgress = false;
    }

    @Override
    protected void onCleared() {
        cancelled = true;
        accountRefreshInProgress = false;
        forceRefreshPending = false;
        executor.shutdownNow();
        password = "";
        sessionToken = "";
        passwordChangeInProgress = false;
        mainHandler.removeCallbacksAndMessages(null);
        super.onCleared();
    }
}
