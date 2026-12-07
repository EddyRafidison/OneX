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
    // Mêmes valeurs que dans MainActivity
    static final String PREFS = "onex_app_preferences";
    static final String PREF_NIGHT_MODE = "night_mode";

    @Override
    public void onCreate() {
        super.onCreate();
        int mode = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getInt(PREF_NIGHT_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        applyNightMode(this, mode);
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
