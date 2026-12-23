package com.onex.app;

import android.content.Intent;

import androidx.annotation.Nullable;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Explicit, build-guarded UI preview mode. It never creates an authenticated session. */
public final class DebugPreview {
    public static final String EXTRA_ENABLED = "com.onex.app.debug_preview_enabled";
    public static final String PREVIEW_USERNAME = "EDDY-123456";
    private static final Set<String> READ_PREVIEW_NOTIFICATION_IDS = ConcurrentHashMap.newKeySet();

    private DebugPreview() { }

    public static boolean isEnabled(@Nullable Intent intent) {
        return BuildConfig.DEBUG && intent != null
                && intent.getBooleanExtra(EXTRA_ENABLED, false);
    }

    public static void propagate(@Nullable Intent source, Intent destination) {
        if (isEnabled(source)) destination.putExtra(EXTRA_ENABLED, true);
    }

    public static boolean isPreviewNotificationRead(String notificationId) {
        return BuildConfig.DEBUG && notificationId != null
                && READ_PREVIEW_NOTIFICATION_IDS.contains(notificationId);
    }

    public static void markPreviewNotificationRead(String notificationId) {
        if (BuildConfig.DEBUG && notificationId != null
                && notificationId.matches("[0-9]{1,20}")) {
            READ_PREVIEW_NOTIFICATION_IDS.add(notificationId);
        }
    }
}
