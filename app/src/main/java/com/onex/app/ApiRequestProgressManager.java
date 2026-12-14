package com.onex.app;

import android.os.Handler;
import android.os.Looper;
import android.view.View;

import androidx.annotation.NonNull;

import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Shares the same horizontal request indicator across HomeActivity and its child Activities.
 * ApiClient opens/closes one RequestHandle for every actual HTTP request. Concurrent requests
 * are counted, so the indicator is hidden only after the final in-flight request has finished.
 */
public final class ApiRequestProgressManager {
    public interface Subscription extends AutoCloseable {
        @Override
        void close();
    }

    public static final class RequestHandle implements AutoCloseable {
        private final AtomicBoolean closed = new AtomicBoolean(false);

        private RequestHandle() { }

        @Override
        public void close() {
            if (!closed.compareAndSet(false, true)) return;
            synchronized (LOCK) {
                if (activeRequests > 0) activeRequests--;
            }
            publishState();
        }
    }

    private static final Object LOCK = new Object();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final List<WeakReference<LinearProgressIndicator>> INDICATORS = new ArrayList<>();
    private static int activeRequests;

    private ApiRequestProgressManager() { }

    /** Starts one request scope. Always close the returned handle from a finally block. */
    @NonNull
    public static RequestHandle beginRequest() {
        synchronized (LOCK) {
            activeRequests++;
        }
        publishState();
        return new RequestHandle();
    }

    /** Binds an Activity-owned indicator and immediately applies the current process request state. */
    @NonNull
    public static Subscription bind(@NonNull LinearProgressIndicator indicator) {
        WeakReference<LinearProgressIndicator> reference = new WeakReference<>(indicator);
        synchronized (LOCK) {
            pruneDeadReferencesLocked();
            INDICATORS.add(reference);
        }
        applyToIndicator(indicator, isRequestActive());
        return () -> {
            synchronized (LOCK) {
                Iterator<WeakReference<LinearProgressIndicator>> iterator = INDICATORS.iterator();
                while (iterator.hasNext()) {
                    LinearProgressIndicator current = iterator.next().get();
                    if (current == null || current == indicator) iterator.remove();
                }
            }
        };
    }

    public static boolean isRequestActive() {
        synchronized (LOCK) {
            return activeRequests > 0;
        }
    }

    private static void publishState() {
        MAIN.post(() -> {
            final boolean visible = isRequestActive();
            final List<LinearProgressIndicator> snapshot = new ArrayList<>();
            synchronized (LOCK) {
                Iterator<WeakReference<LinearProgressIndicator>> iterator = INDICATORS.iterator();
                while (iterator.hasNext()) {
                    LinearProgressIndicator indicator = iterator.next().get();
                    if (indicator == null) iterator.remove();
                    else snapshot.add(indicator);
                }
            }
            for (LinearProgressIndicator indicator : snapshot) {
                applyToIndicator(indicator, visible);
            }
        });
    }

    private static void applyToIndicator(@NonNull LinearProgressIndicator indicator, boolean visible) {
        if (visible) {
            indicator.setIndeterminate(true);
            indicator.setVisibility(View.VISIBLE);
        } else {
            indicator.setVisibility(View.GONE);
            indicator.setIndeterminate(false);
        }
    }

    private static void pruneDeadReferencesLocked() {
        Iterator<WeakReference<LinearProgressIndicator>> iterator = INDICATORS.iterator();
        while (iterator.hasNext()) {
            if (iterator.next().get() == null) iterator.remove();
        }
    }
}
