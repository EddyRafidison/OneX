package com.onex.app;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;

import java.lang.ref.WeakReference;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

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
    private boolean active;
    private boolean registered;
    private boolean dismissing;
    private boolean openingSettings;
    private boolean hasReportedNetworkState;
    private boolean lastReportedValidatedInternet;
    private Runnable validatedInternetListener;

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
            } catch (RuntimeException ignored) {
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
        boolean becameValidated = hasReportedNetworkState
                && !lastReportedValidatedInternet && hasInternet;
        hasReportedNetworkState = true;
        lastReportedValidatedInternet = hasInternet;
        if (hasInternet) {
            openingSettings = false;
            dismissOfflineSnackbar();
            if (becameValidated && validatedInternetListener != null) {
                validatedInternetListener.run();
            }
        } else if (!openingSettings) {
            showOfflineSnackbar();
        }
    }

    private void showOfflineSnackbar() {
        if (!active || dismissing || offlineSnackbar != null
                || activity.isFinishing() || activity.isDestroyed()) return;

        Snackbar snackbar = Snackbar.make(anchor,
                R.string.internet_unavailable, Snackbar.LENGTH_INDEFINITE);
        snackbar.setAction(R.string.open_network_settings, view -> openNetworkSettings());
        snackbar.setActionTextColor(ContextCompat.getColor(activity, R.color.onex_secondary));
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

    private void openNetworkSettings() {
        openingSettings = true;
        Intent wirelessSettings = new Intent(Settings.ACTION_WIRELESS_SETTINGS);
        try {
            activity.startActivity(wirelessSettings);
            return;
        } catch (ActivityNotFoundException | SecurityException ignored) {
            // Fall through to Wi-Fi settings on devices without a wireless settings page.
        }

        try {
            activity.startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            openingSettings = false;
            refresh();
        }
    }
}
