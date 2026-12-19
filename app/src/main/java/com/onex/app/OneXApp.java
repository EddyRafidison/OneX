package com.onex.app;

import android.app.Application;
import android.app.UiModeManager;
import android.content.Context;
import android.os.Build;

import androidx.appcompat.app.AppCompatDelegate;

/**
 * Applies the theme selected in OneX before the first Activity is created.
 * SplashActivity also paints its app-owned splash from the same saved choice.
 */
public class OneXApp extends Application {
    private static final Object PENDING_SIGN_IN_LOCK = new Object();
    private static PendingSignIn pendingSignIn;

    /** Credentials are held in memory only while the login flow moves to HomeActivity. */
    public static final class PendingSignIn {
        public final String username;
        public final String password;

        private PendingSignIn(String username, String password) {
            this.username = username;
            this.password = password;
        }
    }

    public static void setPendingSignIn(String username, String password) {
        synchronized (PENDING_SIGN_IN_LOCK) {
            pendingSignIn = new PendingSignIn(username, password);
        }
    }

    public static PendingSignIn consumePendingSignIn() {
        synchronized (PENDING_SIGN_IN_LOCK) {
            PendingSignIn value = pendingSignIn;
            pendingSignIn = null;
            return value;
        }
    }

    public static void clearPendingSignIn() {
        synchronized (PENDING_SIGN_IN_LOCK) {
            pendingSignIn = null;
        }
    }
    // Keep these values in sync with MainActivity.
    static final String PREFS = "onex_app_preferences";
    static final String PREF_NIGHT_MODE = "night_mode";

    @Override
    public void onCreate() {
        super.onCreate();
        ApiClient.initialize(getApplicationContext());
        FailureLogManager.initialize(getApplicationContext());
        FailureBannerController.register(this);
        installUncaughtExceptionRecorder();
        int mode = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getInt(PREF_NIGHT_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        applyNightMode(this, mode);
    }


    private void installUncaughtExceptionRecorder() {
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        if (previous instanceof OneXUncaughtExceptionHandler) return;
        Thread.setDefaultUncaughtExceptionHandler(
                new OneXUncaughtExceptionHandler(getApplicationContext(), previous));
    }

    private static final class OneXUncaughtExceptionHandler implements Thread.UncaughtExceptionHandler {
        private final Context context;
        private final Thread.UncaughtExceptionHandler delegate;

        OneXUncaughtExceptionHandler(Context context, Thread.UncaughtExceptionHandler delegate) {
            this.context = context.getApplicationContext();
            this.delegate = delegate;
        }

        @Override
        public void uncaughtException(Thread thread, Throwable error) {
            try {
                FailureLogManager.recordFatalJavaException(context, thread, error);
            } catch (Throwable ignored) {
                // Failure recording must never replace Android's normal crash handling.
            }
            if (delegate != null) {
                delegate.uncaughtException(thread, error);
            }
        }
    }

    static void applyNightMode(Context context, int mode) {
        AppCompatDelegate.setDefaultNightMode(mode);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            UiModeManager manager = (UiModeManager) context.getSystemService(Context.UI_MODE_SERVICE);
            if (manager != null) {
                int uiMode;
                if (mode == AppCompatDelegate.MODE_NIGHT_YES) {
                    uiMode = UiModeManager.MODE_NIGHT_YES;
                } else if (mode == AppCompatDelegate.MODE_NIGHT_NO) {
                    uiMode = UiModeManager.MODE_NIGHT_NO;
                } else {
                    // AppCompat's FOLLOW_SYSTEM fallback; explicit light/dark choices
                    // above always take precedence when OneX has a saved preference.
                    uiMode = UiModeManager.MODE_NIGHT_AUTO;
                }
                manager.setApplicationNightMode(uiMode);
            }
        }
    }
}
