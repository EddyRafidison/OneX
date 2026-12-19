package com.onex.app;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.os.LocaleListCompat;
import androidx.core.splashscreen.SplashScreen;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.play.core.appupdate.AppUpdateManager;
import com.google.android.play.core.appupdate.AppUpdateManagerFactory;
import com.google.android.play.core.install.model.UpdateAvailability;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * OneX entry point. The Android system splash is deliberately brand-neutral;
 * this activity paints the full splash using the theme stored by the app,
 * then performs local device-integrity checks before opening the login screen.
 */
public final class SplashActivity extends AppCompatActivity {
    private static final String PREFS = "onex_app_preferences";
    private static final String PREF_LANGUAGE = "language";
    private static final String PREF_NIGHT_MODE = "night_mode";
    private static final long MIN_SPLASH_DURATION_MS = 2_650L;
    private static final long PLAY_UPDATE_CHECK_TIMEOUT_MS = 8_000L;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService integrityExecutor = Executors.newSingleThreadExecutor();
    private long splashStartedAt;
    private boolean navigationHandled;
    private boolean integrityCheckCompleted;
    private boolean deviceContinuationApproved;
    private boolean playUpdateCheckCompleted;
    private boolean playUpdateAvailable;
    private Runnable playUpdateTimeout;
    private TextView statusView;
    private ProgressBar progressView;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        SharedPreferences preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        String language = preferences.getString(PREF_LANGUAGE, "en");
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language));
        // Must be called immediately before super.onCreate() for AndroidX SplashScreen.
        SplashScreen.installSplashScreen(this);
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_splash);
        splashStartedAt = SystemClock.elapsedRealtime();
        applyStoredThemeToSplash(preferences);

        statusView = findViewById(R.id.splashStatus);
        progressView = findViewById(R.id.splashProgress);
        statusView.setText(R.string.splash_status_checking);

        beginPlayStoreUpdateCheck();
        integrityExecutor.execute(() -> {
            DeviceIntegrityChecker.Result result = DeviceIntegrityChecker.inspect();
            long elapsed = SystemClock.elapsedRealtime() - splashStartedAt;
            long delay = Math.max(0L, MIN_SPLASH_DURATION_MS - elapsed);
            mainHandler.postDelayed(() -> handleIntegrityResult(result), delay);
        });
    }

    /**
     * Checks Play availability during startup. Failures are deliberately silent: debug APKs,
     * sideloaded installs and apps not yet published to Play commonly cannot use this API.
     * The login screen opens only after this check completes or its bounded timeout expires.
     */
    private void beginPlayStoreUpdateCheck() {
        if (!ApiClient.hasValidatedInternet(this)) {
            completePlayStoreUpdateCheck(false);
            return;
        }

        playUpdateTimeout = () -> completePlayStoreUpdateCheck(false);
        mainHandler.postDelayed(playUpdateTimeout, PLAY_UPDATE_CHECK_TIMEOUT_MS);

        try {
            AppUpdateManager updateManager = AppUpdateManagerFactory.create(getApplicationContext());
            updateManager.getAppUpdateInfo()
                    .addOnSuccessListener(info -> {
                        boolean available = info.updateAvailability()
                                == UpdateAvailability.UPDATE_AVAILABLE;
                        completePlayStoreUpdateCheck(available);
                    })
                    .addOnFailureListener(error -> completePlayStoreUpdateCheck(false));
        } catch (RuntimeException unavailable) {
            FailureLogManager.recordJavaException(getApplicationContext(),
                    "Checking Play Store update availability", unavailable);
            completePlayStoreUpdateCheck(false);
        }
    }

    private void completePlayStoreUpdateCheck(boolean available) {
        if (playUpdateCheckCompleted || isFinishing() || isDestroyed() || navigationHandled) return;
        playUpdateCheckCompleted = true;
        if (playUpdateTimeout != null) {
            mainHandler.removeCallbacks(playUpdateTimeout);
            playUpdateTimeout = null;
        }
        playUpdateAvailable = available;
        maybeOpenLogin();
    }

    private void maybeOpenLogin() {
        if (!integrityCheckCompleted || !deviceContinuationApproved || !playUpdateCheckCompleted
                || navigationHandled || isFinishing() || isDestroyed()) return;
        openLogin();
    }

    private void applyStoredThemeToSplash(SharedPreferences preferences) {
        int selectedMode = preferences.getInt(
                PREF_NIGHT_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        boolean dark;
        if (selectedMode == AppCompatDelegate.MODE_NIGHT_YES) {
            dark = true;
        } else if (selectedMode == AppCompatDelegate.MODE_NIGHT_NO) {
            dark = false;
        } else {
            int currentNightMode = getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK;
            dark = currentNightMode == Configuration.UI_MODE_NIGHT_YES;
        }

        View root = findViewById(R.id.splashRoot);
        TextView title = findViewById(R.id.splashTitle);
        TextView tagline = findViewById(R.id.splashTagline);
        TextView status = findViewById(R.id.splashStatus);

        root.setBackgroundColor(ContextCompat.getColor(this,
                dark ? R.color.splash_dark_background : R.color.splash_light_background));
        int primaryText = ContextCompat.getColor(this,
                dark ? R.color.splash_dark_text : R.color.splash_light_text);
        int secondaryText = ContextCompat.getColor(this,
                dark ? R.color.splash_dark_secondary_text : R.color.splash_light_secondary_text);
        title.setTextColor(primaryText);
        tagline.setTextColor(secondaryText);
        status.setTextColor(secondaryText);

        // System-bar backgrounds and icon contrast are declared in Theme.OneX
        // (styles.xml). Do not call Window.setStatusBarColor() or
        // Window.setNavigationBarColor(): both are deprecated on recent Android.
        // OneXApp applies the saved AppCompat night mode before this Activity starts,
        // so the DayNight theme resolves these bar attributes using OneX's choice.
    }

    private void handleIntegrityResult(DeviceIntegrityChecker.Result result) {
        if (isFinishing() || isDestroyed() || navigationHandled) return;

        integrityCheckCompleted = true;
        if (result.isCompromised()) {
            if (statusView != null) statusView.setText(R.string.splash_status_warning);
            if (progressView != null) progressView.setVisibility(View.GONE);
            showDeviceRiskDialog(result.getSignals());
        } else {
            if (statusView != null) statusView.setText(R.string.splash_status_ready);
            deviceContinuationApproved = true;
            maybeOpenLogin();
        }
    }

    private void showDeviceRiskDialog(List<DeviceIntegrityChecker.Signal> signals) {
        StringBuilder message = new StringBuilder(getString(R.string.device_security_warning_message));
        message.append("\n\n").append(getString(R.string.device_security_warning_signals));
        for (DeviceIntegrityChecker.Signal signal : signals) {
            message.append("\n• ").append(getString(signal.getLabelRes()));
        }
        message.append("\n\n").append(getString(R.string.device_security_warning_disclaimer));

        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.device_security_warning_title)
                .setMessage(message.toString())
                .setPositiveButton(R.string.device_security_continue, (d, which) -> {
                    deviceContinuationApproved = true;
                    maybeOpenLogin();
                })
                .setNegativeButton(R.string.device_security_exit, (d, which) -> exitApplication())
                .setCancelable(false)
                .create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
    }

    private void openLogin() {
        if (navigationHandled || isFinishing() || isDestroyed()) return;
        navigationHandled = true;
        Intent intent = new Intent(this, MainActivity.class);
        if (playUpdateAvailable) {
            intent.putExtra(MainActivity.EXTRA_PLAY_UPDATE_AVAILABLE, true);
        }
        startActivity(intent);
        finish();
    }

    private void exitApplication() {
        navigationHandled = true;
        finishAffinity();
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null);
        playUpdateTimeout = null;
        integrityExecutor.shutdownNow();
        super.onDestroy();
    }
}
