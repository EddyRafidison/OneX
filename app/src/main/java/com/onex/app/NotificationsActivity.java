package com.onex.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.snackbar.Snackbar;

import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/** Full, paginated in-app inbox backed by the account-scoped Room cache. */
public final class NotificationsActivity extends AppCompatActivity {
    public static final String EXTRA_USERNAME = "com.onex.app.notifications.username";
    public static final String EXTRA_REVISION = "com.onex.app.notifications.revision";
    public static final String EXTRA_UNREAD_COUNT = "com.onex.app.notifications.unread_count";

    private String username = "";
    private String revision = "0";
    private int unreadCount;
    private View root;
    private RecyclerView recycler;
    private View emptyState;
    private TextView syncStatus;
    private TextView emptyMessage;
    private TextView markAllRead;
    private LinearProgressIndicator progress;
    private NotificationRowAdapter adapter;
    private LinearLayoutManager layoutManager;
    private NetworkStatusMonitor networkStatusMonitor;
    private ApiRequestProgressManager.Subscription progressSubscription;
    private boolean hasOlder;
    private boolean loadingOlder;
    private int loadedCount;
    private boolean debugPreview;
    private boolean notificationsUnavailable;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        debugPreview = DebugPreview.isEnabled(getIntent());
        setContentView(R.layout.activity_notifications);
        root = findViewById(R.id.notificationsRoot);
        recycler = findViewById(R.id.rvNotifications);
        emptyState = findViewById(R.id.notificationsEmptyState);
        emptyMessage = findViewById(R.id.tvNotificationsEmptyMessage);
        syncStatus = findViewById(R.id.tvNotificationsSyncStatus);
        markAllRead = findViewById(R.id.btnNotificationsMarkAllRead);
        progress = findViewById(R.id.notificationsProgress);

        username = getIntent().getStringExtra(EXTRA_USERNAME);
        if (username == null || username.trim().isEmpty()) {
            username = getSharedPreferences("onex_app_preferences", MODE_PRIVATE)
                    .getString("last_username", "");
        }
        username = normalizeUsername(username);
        if (debugPreview) {
            username = DebugPreview.PREVIEW_USERNAME;
            syncStatus.setVisibility(View.GONE);
            markAllRead.setEnabled(false);
            markAllRead.setAlpha(0.45f);
        }
        revision = getIntent().getStringExtra(EXTRA_REVISION);
        if (revision == null || !revision.matches("\\d{1,20}")) revision = "0";
        unreadCount = Math.max(0, getIntent().getIntExtra(EXTRA_UNREAD_COUNT, 0));
        if (username.isEmpty()) {
            finish();
            return;
        }

        ImageButton back = findViewById(R.id.btnNotificationsBack);
        back.setOnClickListener(view -> getOnBackPressedDispatcher().onBackPressed());
        markAllRead.setOnClickListener(view -> markEverythingRead());

        layoutManager = new LinearLayoutManager(this);
        recycler.setLayoutManager(layoutManager);
        recycler.setItemAnimator(null);
        adapter = new NotificationRowAdapter(this, this::onNotificationClicked);
        recycler.setAdapter(adapter);
        recycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView view, int dx, int dy) {
                super.onScrolled(view, dx, dy);
                if (dy > 0 && !loadingOlder && hasOlder
                        && layoutManager.findLastVisibleItemPosition() >= adapter.getItemCount() - 4) {
                    loadNextPage();
                }
            }
        });

        networkStatusMonitor = new NetworkStatusMonitor(this, root);
        networkStatusMonitor.setOnValidatedInternetListener(() -> {
            if (!debugPreview) refreshInbox(true);
        });
        loadFirstLocalPage();
    }

    @Override
    protected void onStart() {
        super.onStart();
        progressSubscription = ApiRequestProgressManager.bind(progress);
        if (!debugPreview && networkStatusMonitor != null) networkStatusMonitor.start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!debugPreview) {
            if (networkStatusMonitor != null) networkStatusMonitor.onActivityResumed();
            refreshInbox(false);
        }
    }

    @Override
    protected void onStop() {
        if (networkStatusMonitor != null) networkStatusMonitor.stop();
        if (progressSubscription != null) {
            progressSubscription.close();
            progressSubscription = null;
        }
        super.onStop();
    }

    private void refreshInbox(boolean force) {
        if (debugPreview || isFinishing() || isDestroyed() || username.isEmpty()) return;
        if (ApiClient.hasValidatedInternet(this)) {
            syncStatus.setText(R.string.notifications_syncing);
            syncStatus.setVisibility(View.VISIBLE);
        } else {
            syncStatus.setVisibility(View.GONE);
        }
        NotificationRepository.syncIfChanged(getApplicationContext(), username,
                revision, unreadCount, force, result -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (result != null && result.accessRevoked) {
                        syncStatus.setText(R.string.notifications_access_revoked);
                        syncStatus.setVisibility(View.VISIBLE);
                    } else if (result != null && result.networkUnavailable) {
                        notificationsUnavailable = true;
                        // Keep already saved notifications visible without an offline banner.
                        syncStatus.setVisibility(View.GONE);
                    } else if (result != null && result.success) {
                        notificationsUnavailable = false;
                        syncStatus.setVisibility(View.GONE);
                    } else {
                        notificationsUnavailable = true;
                        syncStatus.setVisibility(View.GONE);
                    }
                    loadFirstLocalPage();
                });
    }

    private void loadFirstLocalPage() {
        if (debugPreview) {
            List<NotificationEntity> samples = HomeActivity.createDebugPreviewNotifications();
            loadedCount = samples.size();
            unreadCount = 0;
            for (NotificationEntity sample : samples) {
                if (!sample.isRead) unreadCount++;
            }
            hasOlder = false;
            adapter.submitItems(samples);
            renderEmptyState(samples.isEmpty());
            updateMarkAllButton();
            return;
        }
        NotificationRepository.loadPage(getApplicationContext(), username, 50, 0,
                (items, unread, state) -> {
                    if (isFinishing() || isDestroyed()) return;
                    loadedCount = items.size();
                    unreadCount = unread;
                    hasOlder = state != null && state.hasOlder;
                    adapter.submitItems(items);
                    renderEmptyState(items.isEmpty());
                    updateMarkAllButton();
                });
    }

    private void loadNextPage() {
        if (debugPreview || loadingOlder || isFinishing() || isDestroyed()) return;
        loadingOlder = true;
        // First reveal any older items already cached locally. Only then ask the OneX.
        int offset = loadedCount;
        NotificationRepository.loadPage(getApplicationContext(), username, 50, offset,
                (cached, unread, state) -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (!cached.isEmpty()) {
                        adapter.appendItems(cached);
                        loadedCount += cached.size();
                        hasOlder = state != null && state.hasOlder;
                        loadingOlder = false;
                        return;
                    }
                    hasOlder = state != null && state.hasOlder;
                    if (!hasOlder) {
                        loadingOlder = false;
                        return;
                    }
                    NotificationRepository.loadOlder(getApplicationContext(), username, result -> {
                        if (isFinishing() || isDestroyed()) return;
                        if (result != null && result.success) {
                            NotificationRepository.loadPage(getApplicationContext(), username, 50,
                                    loadedCount, (items, newUnread, newState) -> {
                                        if (isFinishing() || isDestroyed()) return;
                                        adapter.appendItems(items);
                                        loadedCount += items.size();
                                        hasOlder = newState != null && newState.hasOlder;
                                        unreadCount = newUnread;
                                        loadingOlder = false;
                                    });
                        } else {
                            loadingOlder = false;
                            syncStatus.setText(R.string.notifications_older_failed);
                            syncStatus.setVisibility(View.VISIBLE);
                            if (result == null || !result.networkUnavailable) {
                                FailureLogManager.recordServerFailure(getApplicationContext(),
                                        "/app/notifications", getString(R.string.notifications_older_failed));
                            }
                        }
                    });
                });
    }

    private void updateMarkAllButton() {
        if (debugPreview) {
            markAllRead.setEnabled(false);
            markAllRead.setAlpha(0.45f);
            return;
        }
        boolean enabled = unreadCount > 0 && ApiClient.hasValidatedInternet(this);
        markAllRead.setEnabled(enabled);
        markAllRead.setAlpha(enabled ? 1f : 0.48f);
    }

    private void markEverythingRead() {
        if (debugPreview || unreadCount <= 0 || !ApiClient.hasValidatedInternet(this)) return;
        NotificationRepository.markAllRead(getApplicationContext(), username, saved -> {
            if (isFinishing() || isDestroyed()) return;
            if (saved) {
                unreadCount = 0;
                loadFirstLocalPage();
                // Re-read the authoritative count after the OneX read-all attempt. If the
                // request lost connectivity, the repository downgrades to individual IDs.
                refreshInbox(false);
            }
        });
    }

    private void onNotificationClicked(NotificationEntity notification) {
        if (notification == null) return;
        if (debugPreview) {
            navigateFromNotification(notification);
            return;
        }
        NotificationRepository.markRead(getApplicationContext(), username,
                notification.notificationId, saved -> {
                    if (isFinishing() || isDestroyed()) return;
                    loadFirstLocalPage();
                    navigateFromNotification(notification);
                });
    }

    private void navigateFromNotification(NotificationEntity notification) {
        String screen = safeScreen(notification);
        Intent intent = null;
        switch (screen) {
            case "history":
                intent = new Intent(this, HistoryActivity.class);
                break;
            case "seller":
                intent = new Intent(this, BalanceActionActivity.class)
                        .putExtra(BalanceActionActivity.EXTRA_ACTION, BalanceActionActivity.ACTION_SELL);
                break;
            case "security":
                intent = new Intent(this, AccountActionActivity.class)
                        .putExtra(AccountActionActivity.EXTRA_ACTION, AccountActionActivity.ACTION_PASSWORD);
                break;
            case "legal":
                String document = notification.reasonCode.toLowerCase(Locale.ROOT).contains("privacy")
                        ? "privacy" : "terms";
                intent = new Intent(this, LegalActivity.class)
                        .putExtra(LegalActivity.EXTRA_DOCUMENT, document);
                break;
            case "home":
            case "account":
            case "notifications":
            default:
                finish();
                return;
        }
        if (intent != null) {
            DebugPreview.propagate(getIntent(), intent);
            if (debugPreview && intent.getComponent() != null
                    && HistoryActivity.class.getName().equals(intent.getComponent().getClassName())) {
                intent.putExtra(HistoryActivity.EXTRA_USERNAME, DebugPreview.PREVIEW_USERNAME);
            }
            startActivity(intent);
        }
        finish();
    }

    private String safeScreen(NotificationEntity notification) {
        String requested = "";
        try {
            JSONObject payload = notification.payloadJson == null
                    ? null : new JSONObject(notification.payloadJson);
            if (payload != null) requested = payload.optString("screen", "");
        } catch (Exception error) {
            FailureLogManager.recordJavaException(getApplicationContext(),
                    "Reading a OneX notification navigation payload", error);
            requested = "";
        }
        switch (requested) {
            case "home":
            case "history":
            case "seller":
            case "security":
            case "legal":
            case "account":
            case "notifications":
                return requested;
            default:
                switch (notification.category) {
                    case "transaction":
                    case "deposit":
                    case "withdrawal": return "history";
                    case "seller": return "seller";
                    case "security": return "security";
                    case "legal": return "legal";
                    default: return "home";
                }
        }
    }

    private void renderEmptyState(boolean empty) {
        emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        recycler.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (emptyMessage != null) {
            emptyMessage.setText(notificationsUnavailable
                    ? R.string.notifications_unavailable : R.string.notifications_empty);
        }
    }

    private static String normalizeUsername(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }
}
