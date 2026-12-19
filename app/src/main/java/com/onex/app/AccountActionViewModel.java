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

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Performs authenticated account actions without persisting any entered secrets. */
public final class AccountActionViewModel extends AndroidViewModel {
    public static final class ResultState {
        public final String action;
        public final boolean loading;
        public final boolean success;
        public final boolean networkUnavailable;
        public final JSONObject response;

        ResultState(String action, boolean loading, boolean success,
                    boolean networkUnavailable, JSONObject response) {
            this.action = action;
            this.loading = loading;
            this.success = success;
            this.networkUnavailable = networkUnavailable;
            this.response = response;
        }
    }

    private static final int REQUEST_TIMEOUT_MS = 120_000;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final MutableLiveData<ResultState> result = new MutableLiveData<>();
    private volatile boolean running;
    private volatile boolean cleared;

    public AccountActionViewModel(@NonNull Application application) {
        super(application);
    }

    public LiveData<ResultState> getResult() {
        return result;
    }

    public synchronized boolean isRunning() {
        return running;
    }

    public synchronized void submit(String action, String username, String currentPassword,
                                    String newValue, String subject, String message) {
        if (running || cleared || !AccountActionActivity.isSupportedAction(action)) return;
        if (username == null || username.trim().isEmpty() || currentPassword == null
                || currentPassword.isEmpty()) return;

        running = true;
        publish(new ResultState(action, true, false, false, null));
        executor.execute(() -> executeAction(action, username, currentPassword,
                newValue, subject, message));
    }

    private void executeAction(String action, String username, String currentPassword,
                               String newValue, String subject, String message) {
        OneXDeviceAuth deviceAuth = null;
        try {
            deviceAuth = new OneXDeviceAuth(getApplication(), username);
            String token = deviceAuth.loadSessionToken();
            if (token == null || token.isEmpty()) {
                finish(new ResultState(action, false, false, false,
                        new JSONObject().put("auth", "session_missing")));
                return;
            }

            JSONObject payload = new JSONObject().put("user", username);
            String path;
            switch (action) {
                case AccountActionActivity.ACTION_PASSWORD:
                case AccountActionActivity.ACTION_TEMP_PASSWORD:
                    path = "/app/modify-pin-or-password";
                    payload.put("pswd1", currentPassword)
                            .put("pswd2", newValue)
                            .put("tkn", token);
                    break;
                case AccountActionActivity.ACTION_SEED:
                    path = "/app/modify-seed";
                    payload.put("pswd", currentPassword)
                            .put("seed", newValue)
                            .put("tkn", token);
                    break;
                case AccountActionActivity.ACTION_CONTACT:
                    path = "/app/contact-onex";
                    payload.put("pswd", currentPassword)
                            .put("subj", subject == null ? "" : subject)
                            .put("msg", message == null ? "" : message)
                            .put("tkn", token);
                    break;
                case AccountActionActivity.ACTION_DELETE:
                    path = "/app/delete-user";
                    payload.put("pswd", currentPassword)
                            .put("tkn", token);
                    break;
                default:
                    throw new IllegalArgumentException("Unsupported account action");
            }

            JSONObject response = ApiClient.postProtectedWithTimeout(
                    path, payload, deviceAuth, token, REQUEST_TIMEOUT_MS);
            boolean success;
            if (AccountActionActivity.ACTION_CONTACT.equals(action)) {
                success = "sent".equals(response.optString("status"));
            } else {
                success = AccountActionActivity.ACTION_DELETE.equals(action)
                        ? "deleted".equals(response.optString("auth"))
                        : "updated".equals(response.optString("auth"));
            }

            if (success && !AccountActionActivity.ACTION_CONTACT.equals(action)) {
                deviceAuth.clearSessionToken();
            }
            if (!success) {
                String endpoint = endpointForAction(action);
                String reason = FailureLogManager.extractServerFailureReason(
                        endpoint, response, response.optInt("_http_status", 200));
                if (reason == null) FailureLogManager.recordServerFailure(getApplication(), endpoint,
                        "OneX rejected the account operation.");
            }
            finish(new ResultState(action, false, success, false, response));
        } catch (ApiClient.NetworkUnavailableException unavailable) {
            finish(new ResultState(action, false, false, true, null));
        } catch (Exception error) {
            FailureLogManager.recordRequestException(getApplication(), "OneX account action", error);
            finish(new ResultState(action, false, false, false, null));
        } finally {
            // Never retain the credentials in the ViewModel after the request finishes.
            running = false;
        }
    }


    private String endpointForAction(String action) {
        switch (action) {
            case AccountActionActivity.ACTION_PASSWORD:
            case AccountActionActivity.ACTION_TEMP_PASSWORD: return "/app/modify-pin-or-password";
            case AccountActionActivity.ACTION_SEED: return "/app/modify-seed";
            case AccountActionActivity.ACTION_CONTACT: return "/app/contact-onex";
            case AccountActionActivity.ACTION_DELETE: return "/app/delete-user";
            default: return "OneX account action";
        }
    }

    private void finish(ResultState next) {
        synchronized (this) {
            running = false;
        }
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
