package com.onex.app;

import android.content.Intent;

import androidx.annotation.Nullable;

/** Explicit, build-guarded UI preview mode. It never creates an authenticated session. */
public final class DebugPreview {
    public static final String EXTRA_ENABLED = "com.onex.app.debug_preview_enabled";
    public static final String PREVIEW_USERNAME = "DEBUG-PREVIEW";

    private DebugPreview() { }

    public static boolean isEnabled(@Nullable Intent intent) {
        return BuildConfig.DEBUG && intent != null
                && intent.getBooleanExtra(EXTRA_ENABLED, false);
    }

    public static void propagate(@Nullable Intent source, Intent destination) {
        if (isEnabled(source)) destination.putExtra(EXTRA_ENABLED, true);
    }
}
