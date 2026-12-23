package com.onex.app;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.Nullable;
import java.lang.ref.WeakReference;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.snackbar.Snackbar;

/**
 * Shows one persistent network warning while the default network has no validated Internet.
 * The warning is dismissed only after Android reports validated Internet again.
 */
public final class NetworkStatusMonitor {
    private static WeakReference<NetworkStatusMonitor> foregroundMonitor = new WeakReference<>(null);

    private final AppCompatActivity activity;
    private final View anchor;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ConnectivityManager connectivityManager;
    private Snackbar offlineSnackbar;
    private View temporaryWarningAnchor;
    private TextView inlineOfflineWarning;
    private boolean active;
    private boolean registered;
    private boolean dismissing;
    private boolean openingSettings;
    private boolean hasReportedNetworkState;
    private boolean lastReportedValidatedInternet;
    private Runnable validatedInternetListener;
    private Runnable unavailableInternetListener;

    private final ConnectivityManager.NetworkCallback callback =
            new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(@NonNull Network network) {
                    scheduleRefresh();
                }

                @Override
                public void onCapabilitiesChanged(@NonNull Network network,
                                                  @NonNull NetworkCapabilities capabilities) {
                    // Re-read the current default network instead of trusting a potentially
                    // stale callback while Android is switching between Wi-Fi and mobile data.
                    scheduleRefresh();
                }

                @Override
                public void onLost(@NonNull Network network) {
                    scheduleRefresh();
                }
            };

    public NetworkStatusMonitor(@NonNull AppCompatActivity activity, @NonNull View anchor) {
        this.activity = activity;
        this.anchor = anchor;
        this.connectivityManager = (ConnectivityManager) activity.getSystemService(
                Context.CONNECTIVITY_SERVICE);
    }

    /** Optional callback invoked only when a previously unavailable network becomes validated. */
    public void setOnValidatedInternetListener(Runnable listener) {
        validatedInternetListener = listener;
    }

    /** Optional callback invoked when Android reports that validated Internet is unavailable. */
    public void setOnUnavailableInternetListener(Runnable listener) {
        unavailableInternetListener = listener;
    }

    /**
     * Temporarily anchors the offline warning to a modal Fragment's content (for example, a
     * BottomSheetDialog) instead of displaying it behind that modal in the Activity window.
     */
    public void setTemporaryWarningAnchor(@NonNull View anchorView) {
        mainHandler.post(() -> {
            if (temporaryWarningAnchor == anchorView) {
                refreshOnMainThread();
                return;
            }
            temporaryWarningAnchor = anchorView;
            if (offlineSnackbar != null) {
                // The dismiss callback recreates the persistent warning using the new anchor.
                dismissOfflineSnackbar();
            } else {
                refreshOnMainThread();
            }
        });
    }

    /** Restores the Activity-level warning anchor when the modal Fragment closes. */
    public void clearTemporaryWarningAnchor(@Nullable View anchorView) {
        mainHandler.post(() -> {
            if (anchorView != null && temporaryWarningAnchor != anchorView) return;
            temporaryWarningAnchor = null;
            if (offlineSnackbar != null) {
                // The dismiss callback recreates the warning using the Activity root.
                dismissOfflineSnackbar();
            } else {
                refreshOnMainThread();
            }
        });
    }

    /** Uses an in-layout warning instead of a Snackbar (used by HomeActivity only). */
    public void setInlineOfflineWarning(@NonNull TextView warningView) {
        inlineOfflineWarning = warningView;
        warningView.setVisibility(View.GONE);
        warningView.setClickable(true);
        warningView.setFocusable(true);
        warningView.setOnClickListener(view -> openNetworkSettings());
    }

    /** The entire Home offline TextView opens system network settings. */
    private void openNetworkSettings() {
        if (!active || activity.isFinishing() || activity.isDestroyed()) return;
        openingSettings = true;
        if (inlineOfflineWarning != null) inlineOfflineWarning.setVisibility(View.GONE);
        if (!AppFeedback.openNetworkSettings(activity)) {
            openingSettings = false;
            refresh();
        }
    }

    public void start() {
        if (active) return;
        NetworkStatusMonitor previous = foregroundMonitor.get();
        if (previous != null && previous != this) previous.stop();
        foregroundMonitor = new WeakReference<>(this);
        active = true;
        openingSettings = false;
        if (!registered && connectivityManager != null) {
            try {
                connectivityManager.registerDefaultNetworkCallback(callback);
                registered = true;
            } catch (RuntimeException registrationError) {
                FailureLogManager.recordJavaException(activity.getApplicationContext(),
                        "Registering the Android network status callback", registrationError);
                // The initial validated-network probe below remains available as a fallback.
            }
        }
        refresh();
    }

    public void stop() {
        active = false;
        if (foregroundMonitor.get() == this) foregroundMonitor = new WeakReference<>(null);
        if (registered && connectivityManager != null) {
            try {
                connectivityManager.unregisterNetworkCallback(callback);
            } catch (RuntimeException ignored) {
                // It may already have been unregistered by the system.
            }
            registered = false;
        }
        dismissOfflineSnackbar();
        if (inlineOfflineWarning != null) inlineOfflineWarning.setVisibility(View.GONE);
    }

    /** Called when the owning Activity returns to the foreground, including from Settings. */
    public void onActivityResumed() {
        openingSettings = false;
        refresh();
    }

    /** Rechecks connectivity when a request fails its central preflight check. */
    public void refresh() {
        mainHandler.post(() -> refreshOnMainThread());
    }

    private void scheduleRefresh() {
        mainHandler.post(this::refreshOnMainThread);
    }

    private void refreshOnMainThread() {
        if (!active || activity.isFinishing() || activity.isDestroyed()) return;
        updateConnectivity(ApiClient.hasValidatedInternet(activity));
    }

    private void updateConnectivity(boolean hasInternet) {
        if (!active || activity.isFinishing() || activity.isDestroyed()) return;
        boolean becameUnavailable = !hasReportedNetworkState
                || (lastReportedValidatedInternet && !hasInternet);
        boolean becameValidated = hasReportedNetworkState
                && !lastReportedValidatedInternet && hasInternet;
        hasReportedNetworkState = true;
        lastReportedValidatedInternet = hasInternet;
        if (!hasInternet && becameUnavailable && unavailableInternetListener != null) {
            unavailableInternetListener.run();
        }
        if (hasInternet) {
            openingSettings = false;
            if (inlineOfflineWarning != null) inlineOfflineWarning.setVisibility(View.GONE);
            dismissOfflineSnackbar();
            if (becameValidated && validatedInternetListener != null) {
                validatedInternetListener.run();
            }
        } else if (!openingSettings) {
            if (inlineOfflineWarning != null) {
                inlineOfflineWarning.setVisibility(View.VISIBLE);
                dismissOfflineSnackbar();
            } else {
                showOfflineSnackbar();
            }
        }
    }

    private void showOfflineSnackbar() {
        if (inlineOfflineWarning != null) return;
        if (!active || dismissing || offlineSnackbar != null
                || activity.isFinishing() || activity.isDestroyed()) return;

        View warningAnchor = temporaryWarningAnchor != null
                ? temporaryWarningAnchor : anchor;
        Snackbar snackbar = AppFeedback.createNetworkUnavailableSnackbar(activity, warningAnchor);
        if (snackbar == null) return;
        snackbar.addCallback(new Snackbar.Callback() {
            @Override
            public void onDismissed(Snackbar dismissed, int event) {
                if (offlineSnackbar == dismissed) offlineSnackbar = null;
                dismissing = false;
                if (active && !openingSettings && !ApiClient.hasValidatedInternet(activity)) {
                    // Preserve a single persistent warning even if it is swiped away.
                    mainHandler.post(NetworkStatusMonitor.this::showOfflineSnackbar);
                }
            }
        });
        offlineSnackbar = snackbar;
        snackbar.show();
    }

    private void dismissOfflineSnackbar() {
        if (offlineSnackbar == null || dismissing) return;
        dismissing = true;
        offlineSnackbar.dismiss();
    }


}
