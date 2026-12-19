package com.onex.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.provider.Settings;
import android.widget.TextView;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.core.content.ContextCompat;
import androidx.coordinatorlayout.widget.CoordinatorLayout;

import com.google.android.material.snackbar.Snackbar;

/** Consistent transient messages: ordinary feedback at the bottom, server success at the top. */
public final class AppFeedback {
    private AppFeedback() { }

    public static void showBottom(Activity activity, String message) {
        if (!isAvailable(activity) || message == null || message.trim().isEmpty()) return;
        View host = activity.findViewById(android.R.id.content);
        if (host == null) return;
        Snackbar snackbar = Snackbar.make(host, message, Snackbar.LENGTH_LONG);
        snackbar.setActionTextColor(ContextCompat.getColor(activity, R.color.onex_secondary));
        snackbar.show();
    }


    /** Builds the standard offline Snackbar. Its entire surface opens Android network settings. */
    public static Snackbar createNetworkUnavailableSnackbar(Activity activity, View anchor) {
        if (!isAvailable(activity)) return null;
        View host = anchor != null ? anchor : activity.findViewById(android.R.id.content);
        if (host == null) return null;

        Snackbar snackbar = Snackbar.make(host, R.string.internet_unavailable,
                Snackbar.LENGTH_INDEFINITE);
        View surface = snackbar.getView();
        surface.setClickable(true);
        surface.setFocusable(true);
        surface.setOnClickListener(view -> openNetworkSettings(activity));
        applyNetworkSnackbarRipple(activity, surface);
        TextView message = surface.findViewById(com.google.android.material.R.id.snackbar_text);
        if (message != null) {
            message.setMaxLines(2);
            message.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
        return snackbar;
    }

    /** Shows the same clickable offline notice when a Fragment has no persistent host monitor. */
    public static void showNetworkUnavailableSnackbar(Activity activity, View anchor) {
        Snackbar snackbar = createNetworkUnavailableSnackbar(activity, anchor);
        if (snackbar != null) snackbar.show();
    }

    /** Adds a visible theme-aware ripple over the full clickable Snackbar surface. */
    private static void applyNetworkSnackbarRipple(Activity activity, View surface) {
        if (activity == null || surface == null) return;
        ColorStateList rippleColors = ContextCompat.getColorStateList(
                activity, R.color.onex_interaction_ripple);
        if (rippleColors == null) return;

        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.RECTANGLE);
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(dp(activity, 8));
        // A transparent content layer preserves Snackbar's Material background. The mask
        // clips the ripple to the same compact rounded shape without recoloring the text.
        RippleDrawable foreground = new RippleDrawable(rippleColors, null, mask);
        surface.setForeground(foreground);
    }

    /** Opens Android network settings and reports whether an Activity was launched. */
    public static boolean openNetworkSettings(Activity activity) {
        if (!isAvailable(activity)) return false;
        try {
            activity.startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
            return true;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            try {
                activity.startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
                return true;
            } catch (ActivityNotFoundException | SecurityException fallbackUnavailable) {
                FailureLogManager.recordJavaException(activity.getApplicationContext(),
                        "Opening Android network settings", fallbackUnavailable);
                return false;
            }
        }
    }

    public static void showSuccessTop(Activity activity, String message) {
        if (!isAvailable(activity) || message == null || message.trim().isEmpty()) return;
        View host = activity.findViewById(android.R.id.content);
        if (host == null) return;
        Snackbar snackbar = Snackbar.make(host, message, Snackbar.LENGTH_LONG);
        snackbar.setActionTextColor(ContextCompat.getColor(activity, R.color.onex_secondary));
        // Position before the first frame to avoid a bottom-to-top jump, then reapply once
        // attached because some CoordinatorLayout parents generate their params on addView.
        applyTopPosition(activity, snackbar.getView());
        snackbar.addCallback(new Snackbar.Callback() {
            @Override
            public void onShown(Snackbar shown) {
                applyTopPosition(activity, shown.getView());
            }
        });
        snackbar.show();
    }

    private static void applyTopPosition(Activity activity, View snackbarView) {
        if (!isAvailable(activity) || snackbarView == null) return;
        ViewGroup.LayoutParams raw = snackbarView.getLayoutParams();
        if (raw instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) raw;
            params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            applyTopMargins(activity, params);
            snackbarView.setLayoutParams(params);
        } else if (raw instanceof CoordinatorLayout.LayoutParams) {
            CoordinatorLayout.LayoutParams params = (CoordinatorLayout.LayoutParams) raw;
            params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            applyTopMargins(activity, params);
            snackbarView.setLayoutParams(params);
        }
    }

    private static void applyTopMargins(Activity activity, ViewGroup.MarginLayoutParams params) {
        params.topMargin = dp(activity, 8);
        params.leftMargin = dp(activity, 12);
        params.rightMargin = dp(activity, 12);
    }

    private static boolean isAvailable(Activity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }

    private static int dp(Activity activity, float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
