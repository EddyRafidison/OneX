package com.onex.app;

import android.app.Application;
import android.app.UiModeManager;
import android.content.Context;
import android.os.Build;

import androidx.appcompat.app.AppCompatDelegate;

/**
 * Applique le thème choisi dans l'appli dès le démarrage du processus,
 * pour que le splash screen suive ce thème et non celui du système.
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
                    uiMode = UiModeManager.MODE_NIGHT_AUTO; // suivre le système
                }
                manager.setApplicationNightMode(uiMode);
            }
        }
    }
}
