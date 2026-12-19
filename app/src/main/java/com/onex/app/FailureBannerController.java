package com.onex.app;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import java.lang.ref.WeakReference;
import java.util.List;

/**
 * Owns the short-lived bottom diagnostic banner for all normal OneX screens.
 * SplashActivity never receives a banner; pending diagnostics are displayed on MainActivity.
 */
public final class FailureBannerController implements Application.ActivityLifecycleCallbacks,
        FailureLogManager.Listener {
    private static final long DISPLAY_DURATION_MS = 3_000L;
    private static final long ENTER_DURATION_MS = 320L;
    private static final long EXIT_DURATION_MS = 260L;
    private static final int HORIZONTAL_MARGIN_DP = 12;
    private static final int BOTTOM_MARGIN_DP = 12;

    private static FailureBannerController instance;

    private final Application application;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private WeakReference<Activity> foregroundActivity = new WeakReference<>(null);
    private WeakReference<Activity> dialogOwnerActivity = new WeakReference<>(null);
    private WeakReference<Dialog> dialogHost = new WeakReference<>(null);
    private FrameLayout content;
    private boolean contentIsDialogHost;
    private View banner;
    private View cardView;
    private TextView detailView;
    private TextView viewAllView;
    private Runnable hideRunnable;
    private FailureLogManager.FailureRecord activeRecord;
    private String dismissedFailureId = "";
    private long hideAtUptimeMs;

    private FailureBannerController(Application application) {
        this.application = application;
    }

    public static synchronized void register(Application application) {
        if (instance != null) return;
        instance = new FailureBannerController(application);
        application.registerActivityLifecycleCallbacks(instance);
        FailureLogManager.addListener(instance);
    }

    /** Makes a visible modal bottom sheet the diagnostic overlay host while it is open. */
    public static void registerDialogHost(@Nullable Activity owner, @Nullable Dialog dialog) {
        FailureBannerController controller = instance;
        if (controller != null) controller.attachDialogHost(owner, dialog);
    }

    /** Restores the Activity content as the overlay host when a modal bottom sheet closes. */
    public static void unregisterDialogHost(@Nullable Dialog dialog) {
        FailureBannerController controller = instance;
        if (controller != null) controller.detachDialogHost(dialog);
    }

    private void attachDialogHost(@Nullable Activity owner, @Nullable Dialog dialog) {
        if (!isDisplayHost(owner) || dialog == null || !dialog.isShowing()) return;
        dialogOwnerActivity = new WeakReference<>(owner);
        dialogHost = new WeakReference<>(dialog);
        if (foregroundActivity.get() != owner) return;

        FailureLogManager.FailureRecord record = activeRecord;
        long remaining = Math.max(0L, hideAtUptimeMs - SystemClock.uptimeMillis());
        detachViews();
        ensureBanner(owner);
        if (record != null && remaining > 0L) showRecord(owner, record, remaining, true);
    }

    private void detachDialogHost(@Nullable Dialog dialog) {
        if (dialog == null || dialogHost.get() != dialog) return;
        Activity owner = dialogOwnerActivity.get();
        dialogHost.clear();
        dialogOwnerActivity.clear();
        if (contentIsDialogHost) detachViews();
        if (owner != null && foregroundActivity.get() == owner && isDisplayHost(owner)) {
            ensureBanner(owner);
            long remaining = Math.max(0L, hideAtUptimeMs - SystemClock.uptimeMillis());
            if (activeRecord != null && remaining > 0L) {
                showRecord(owner, activeRecord, remaining, true);
            }
        }
    }

    @Override
    public void onFailureLogChanged(List<FailureLogManager.FailureRecord> records,
                                    FailureLogManager.FailureRecord newest) {
        if (newest == null) return;
        Activity activity = foregroundActivity.get();
        if (!isDisplayHost(activity)) {
            // Splash errors remain pending until MainActivity is resumed. The full list page
            // already refreshes itself from this same listener and does not need an overlay.
            if (activity instanceof FailureActivity) {
                FailureLogManager.consumePendingDisplay(application);
            }
            return;
        }
        boolean pending = FailureLogManager.consumePendingDisplay(application);
        if (!pending) {
            // addListener() emits an initial snapshot of the stored log. It is not a new
            // incident and must never resurrect an old, already-dismissed banner.
            return;
        }
        if (activeRecord != null && activeRecord.id.equals(newest.id)
                && banner != null && banner.getVisibility() == View.VISIBLE
                && cardView != null && cardView.getVisibility() == View.VISIBLE) {
            // Ignore the duplicate listener delivery if onActivityResumed() already displayed
            // the same pending record; its three-second window must not restart twice.
            return;
        }
        showRecord(activity, newest, DISPLAY_DURATION_MS, true);
    }

    @Override public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) { }
    @Override public void onActivityStarted(@NonNull Activity activity) { }

    @Override
    public void onActivityResumed(@NonNull Activity activity) {
        if (activity instanceof SplashActivity) {
            detachViews();
            foregroundActivity = new WeakReference<>(null);
            return;
        }

        if (!(activity instanceof AppCompatActivity) || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }

        foregroundActivity = new WeakReference<>(activity);
        if (activity instanceof FailureActivity) {
            detachViews();
            // FailureActivity displays and refreshes the complete list itself.
            FailureLogManager.consumePendingDisplay(application);
            return;
        }

        ensureBanner(activity);
        boolean pending = FailureLogManager.consumePendingDisplay(application);
        boolean fatalPending = FailureLogManager.consumeFatalPending(application);
        List<FailureLogManager.FailureRecord> records = FailureLogManager.getRecords(application);
        if (records.isEmpty()) return;

        FailureLogManager.FailureRecord newest = records.get(0);
        if (pending || fatalPending) {
            showRecord(activity, newest, DISPLAY_DURATION_MS, true);
            return;
        }

        long remaining = hideAtUptimeMs - SystemClock.uptimeMillis();
        if (activeRecord != null && remaining > 0L
                && activeRecord.id.equals(newest.id)
                && !activeRecord.id.equals(dismissedFailureId)) {
            showRecord(activity, activeRecord, remaining, true);
        }
        // With no pending flag and no banner already active, the latest stored record belongs
        // to the history only. This prevents old entries from reappearing on every login.
    }

    @Override
    public void onActivityPaused(@NonNull Activity activity) {
        if (foregroundActivity.get() == activity) {
            detachViews();
            foregroundActivity = new WeakReference<>(null);
        }
    }

    @Override public void onActivityStopped(@NonNull Activity activity) { }
    @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) { }

    @Override
    public void onActivityDestroyed(@NonNull Activity activity) {
        if (foregroundActivity.get() == activity) {
            detachViews();
            foregroundActivity = new WeakReference<>(null);
        }
        if (dialogOwnerActivity.get() == activity) {
            dialogHost.clear();
            dialogOwnerActivity.clear();
        }
    }

    private boolean isDisplayHost(@Nullable Activity activity) {
        return activity instanceof AppCompatActivity
                && !(activity instanceof SplashActivity)
                && !(activity instanceof FailureActivity)
                && !activity.isFinishing()
                && !activity.isDestroyed();
    }

    private void ensureBanner(Activity activity) {
        FrameLayout target = resolveOverlayHost(activity);
        if (target == null) return;
        if (content == target && banner != null) return;
        detachViews();
        content = target;

        banner = LayoutInflater.from(content.getContext())
                .inflate(R.layout.view_failure_banner, content, false);
        detailView = banner.findViewById(R.id.tvFailureBannerDetail);
        viewAllView = banner.findViewById(R.id.tvFailureBannerViewAll);
        cardView = banner.findViewById(R.id.failureBannerRoot);
        banner.setVisibility(View.GONE);
        // Keep the overlay itself fixed and touch-consuming while its child card animates.
        // This prevents taps from passing through to content beneath the banner, including
        // during the exit animation. The overlay is GONE once the animation has completed.
        banner.setClickable(true);
        banner.setFocusable(false);
        if (cardView != null) {
            cardView.setVisibility(View.GONE);
            cardView.setClipToOutline(true);
        }

        viewAllView.setOnClickListener(view -> openFailureList(activity));

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        params.leftMargin = dp(activity, HORIZONTAL_MARGIN_DP);
        params.rightMargin = dp(activity, HORIZONTAL_MARGIN_DP);
        params.bottomMargin = dp(activity, BOTTOM_MARGIN_DP);
        content.addView(banner, params);
        contentIsDialogHost = isDialogOverlayHost(activity, content);
    }

    @Nullable
    private FrameLayout resolveOverlayHost(Activity activity) {
        Dialog dialog = dialogHost.get();
        if (dialog != null && dialogOwnerActivity.get() == activity && dialog.isShowing()) {
            View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet instanceof FrameLayout) return (FrameLayout) sheet;
            View dialogContent = dialog.findViewById(android.R.id.content);
            if (dialogContent instanceof FrameLayout) return (FrameLayout) dialogContent;
            if (dialog.getWindow() != null
                    && dialog.getWindow().getDecorView() instanceof FrameLayout) {
                return (FrameLayout) dialog.getWindow().getDecorView();
            }
        }
        View rawContent = activity.findViewById(android.R.id.content);
        return rawContent instanceof FrameLayout ? (FrameLayout) rawContent : null;
    }

    private boolean isDialogOverlayHost(Activity activity, FrameLayout host) {
        Dialog dialog = dialogHost.get();
        if (dialog == null || dialogOwnerActivity.get() != activity || !dialog.isShowing()) return false;
        View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        View dialogContent = dialog.findViewById(android.R.id.content);
        return host == sheet || host == dialogContent
                || (dialog.getWindow() != null && host == dialog.getWindow().getDecorView());
    }

    private void showRecord(Activity activity, FailureLogManager.FailureRecord record,
                            long durationMs, boolean animateIn) {
        if (!isDisplayHost(activity) || record == null || durationMs <= 0L) return;
        ensureBanner(activity);
        if (banner == null || cardView == null || detailView == null || viewAllView == null) return;

        boolean alreadyVisible = banner.getVisibility() == View.VISIBLE
                && cardView != null && cardView.getVisibility() == View.VISIBLE;
        activeRecord = record;
        dismissedFailureId = "";
        detailView.setText(record.reason);
        if (cardView != null) cardView.setVisibility(View.VISIBLE);

        if (hideRunnable != null) handler.removeCallbacks(hideRunnable);
        hideAtUptimeMs = SystemClock.uptimeMillis() + durationMs;
        String scheduledId = record.id;
        hideRunnable = () -> closeBanner(scheduledId);
        handler.postDelayed(hideRunnable, durationMs);

        if (cardView != null) cardView.animate().cancel();
        if (alreadyVisible) {
            // A later incident replaces the single visible detail and restarts the timeout.
            // If the exit animation had started, return the card to its resting position.
            cardView.setTranslationX(0f);
            banner.setVisibility(View.VISIBLE);
            return;
        }

        banner.setVisibility(View.VISIBLE);
        banner.bringToFront();
        if (cardView != null) cardView.setVisibility(View.VISIBLE);
        final View targetBanner = banner;
        final View targetCard = cardView;
        cardView.post(() -> {
            if (banner != targetBanner || cardView != targetCard
                    || targetBanner.getVisibility() != View.VISIBLE
                    || targetCard.getVisibility() != View.VISIBLE) return;
            int width = targetCard.getWidth();
            if (width <= 0) width = content == null ? dp(activity, 320) : content.getWidth();
            if (animateIn) targetCard.setTranslationX(-width);
            else targetCard.setTranslationX(0f);
            if (animateIn) {
                targetCard.animate().translationX(0f).setDuration(ENTER_DURATION_MS)
                        .setInterpolator(new DecelerateInterpolator()).start();
            }
        });
    }

    private void closeBanner(String recordId) {
        if (activeRecord == null || !activeRecord.id.equals(recordId)) return;
        hideRunnable = null;
        dismissedFailureId = recordId;
        hideAtUptimeMs = 0L;
        if (banner == null) {
            activeRecord = null;
            return;
        }
        if (cardView == null) {
            banner.setVisibility(View.GONE);
            activeRecord = null;
            return;
        }
        cardView.animate().cancel();
        int width = cardView.getWidth();
        if (width <= 0 && content != null) width = content.getWidth();
        final int travel = Math.max(width, dp(banner.getContext(), 280));
        final View targetBanner = banner;
        final View targetCard = cardView;
        // Animate only the card. The stationary parent continues consuming touches in the
        // banner area until the card has fully exited and the parent is set to GONE.
        targetCard.animate().translationX(travel + dp(targetBanner.getContext(), 24))
                .setDuration(EXIT_DURATION_MS)
                .setInterpolator(new AccelerateInterpolator())
                .withEndAction(() -> {
                    if (banner != targetBanner || cardView != targetCard || activeRecord == null
                            || !activeRecord.id.equals(recordId)) return;
                    targetCard.setVisibility(View.GONE);
                    targetCard.setTranslationX(0f);
                    targetBanner.setVisibility(View.GONE);
                    activeRecord = null;
                }).start();
    }

    private void openFailureList(Activity activity) {
        String currentId = activeRecord == null ? "" : activeRecord.id;
        if (!currentId.isEmpty()) dismissedFailureId = currentId;
        activeRecord = null;
        hideAtUptimeMs = 0L;
        if (hideRunnable != null) handler.removeCallbacks(hideRunnable);
        hideRunnable = null;
        if (banner != null) {
            if (cardView != null) {
                cardView.animate().cancel();
                cardView.setTranslationX(0f);
                cardView.setVisibility(View.GONE);
            }
            banner.setVisibility(View.GONE);
        }
        try {
            activity.startActivity(new Intent(activity, FailureActivity.class));
        } catch (RuntimeException navigationFailure) {
            FailureLogManager.recordJavaException(application,
                    "Opening the diagnostics page", navigationFailure);
        }
    }

    private void detachViews() {
        if (banner != null) {
            if (cardView != null) cardView.animate().cancel();
            if (banner.getParent() instanceof ViewGroup) {
                ((ViewGroup) banner.getParent()).removeView(banner);
            }
        }
        banner = null;
        cardView = null;
        detailView = null;
        viewAllView = null;
        content = null;
        contentIsDialogHost = false;
    }

    private static int dp(Activity activity, float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private static int dp(android.content.Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
