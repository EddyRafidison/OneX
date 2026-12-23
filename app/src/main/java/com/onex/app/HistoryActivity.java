package com.onex.app;

import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.view.ViewGroup;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.snackbar.Snackbar;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Displays locally stored transaction history and fetches older pages only as the user scrolls. */
public final class HistoryActivity extends AppCompatActivity {
    private static final int LOCAL_PAGE_SIZE = 50;
    private static final String PREFS = "onex_app_preferences";
    private static final String PREF_LAST_USERNAME = "last_username";
    public static final String EXTRA_SEARCH_TERM = "com.onex.app.history.SEARCH_TERM";
    public static final String EXTRA_SEARCH_DIRECTION = "com.onex.app.history.SEARCH_DIRECTION";
    public static final String EXTRA_USERNAME = "com.onex.app.history.USERNAME";
    private boolean debugPreview;

    private final ExecutorService databaseExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "onex-history-ui-db");
        thread.setDaemon(true);
        return thread;
    });

    private View root;
    private RecyclerView recyclerView;
    private ScrollView previewScrollView;
    private LinearLayout previewRows;
    private TextView emptyView;
    private TransactionHistoryAdapter adapter;
    private String username = "";
    private String searchTerm = "";
    private int searchDirection = 0;
    private boolean searchMode = false;
    private int loadedCount;
    private int totalStoredCount;
    private boolean loadingMore;
    private boolean serverOlderExhausted;
    private NetworkStatusMonitor networkStatusMonitor;
    private ApiRequestProgressManager.Subscription progressSubscription;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        debugPreview = DebugPreview.isEnabled(getIntent());
        setContentView(R.layout.activity_history);
        root = findViewById(R.id.historyRoot);
        recyclerView = findViewById(R.id.rvTransactionHistory);
        previewScrollView = findViewById(R.id.svHistoryPreview);
        previewRows = findViewById(R.id.layoutHistoryPreviewRows);
        emptyView = findViewById(R.id.tvHistoryEmpty);
        networkStatusMonitor = new NetworkStatusMonitor(this, root);
        networkStatusMonitor.setOnValidatedInternetListener(() -> {
            if (!searchMode && !debugPreview) syncLatest();
        });

        username = getIntent().getStringExtra(EXTRA_USERNAME);
        if (username == null || username.trim().isEmpty()) {
            username = getSharedPreferences(PREFS, MODE_PRIVATE)
                    .getString(PREF_LAST_USERNAME, "");
        }
        username = username.trim();
        if (debugPreview) {
            username = DebugPreview.PREVIEW_USERNAME;
            ((TextView) findViewById(R.id.tvHistorySyncHint)).setText(
                    getString(R.string.history_items_count, 5));
        }
        if (getIntent() != null) {
            searchTerm = getIntent().getStringExtra(EXTRA_SEARCH_TERM);
            if (searchTerm == null) searchTerm = "";
            searchTerm = searchTerm.trim();
            searchDirection = Math.max(0, Math.min(2,
                    getIntent().getIntExtra(EXTRA_SEARCH_DIRECTION, 0)));
        }
        searchMode = !searchTerm.isEmpty() || searchDirection != 0;
        if (username.isEmpty()) {
            finish();
            return;
        }

        TextView title = findViewById(R.id.tvHistoryTitle);
        title.setText(searchMode ? R.string.history_search_results_title : R.string.history_title);
        setTitle(searchMode ? R.string.history_search_results_title : R.string.history_title);
        ImageButton back = findViewById(R.id.btnHistoryBack);
        back.setOnClickListener(view -> getOnBackPressedDispatcher().onBackPressed());

        adapter = new TransactionHistoryAdapter(username,
                transaction -> TransactionHistoryDetailsDialog.show(
                        HistoryActivity.this, transaction, username));
        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        recyclerView.setLayoutManager(layoutManager);
        recyclerView.setItemViewCacheSize(LOCAL_PAGE_SIZE);
        recyclerView.setAdapter(adapter);
        if (debugPreview) {
            recyclerView.setVisibility(View.GONE);
            previewScrollView.setVisibility(View.VISIBLE);
        } else {
            recyclerView.setVisibility(View.VISIBLE);
            previewScrollView.setVisibility(View.GONE);
        }
        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@androidx.annotation.NonNull RecyclerView recyclerView,
                                   int dx, int dy) {
                if (dy > 0 && layoutManager.findLastVisibleItemPosition()
                        >= adapter.getItemCount() - 6) {
                    loadNextPage();
                }
            }
        });
        findViewById(R.id.btnHistoryRefresh).setOnClickListener(view -> {
            if (debugPreview) loadLocalFirstPage();
            else syncLatest();
        });
        TextView syncHint = findViewById(R.id.tvHistorySyncHint);
        if (searchMode) syncHint.setText(R.string.history_search_local_hint);
        loadLocalFirstPage();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // The History Activity may itself be the foreground screen after returning from
        // another app. Refresh on every foreground return even if network never went offline.
        // A filtered search is a stable snapshot of local Room data. It is refreshed only
        // when the user explicitly taps Refresh, not automatically on foreground return.
        if (!searchMode && !debugPreview) syncLatest();
    }

    @Override
    protected void onStart() {
        super.onStart();
        progressSubscription = ApiRequestProgressManager.bind(
                findViewById(R.id.historyProgress));
        if (!debugPreview && networkStatusMonitor != null) networkStatusMonitor.start();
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

    @Override
    protected void onDestroy() {
        databaseExecutor.shutdown();
        super.onDestroy();
    }

    private void loadLocalFirstPage() {
        if (debugPreview) {
            List<TransactionEntity> samples = HomeActivity.createDebugPreviewTransactions();
            List<TransactionEntity> filtered = new java.util.ArrayList<>();
            String normalizedTerm = searchTerm == null ? "" : searchTerm.toLowerCase(Locale.ROOT);
            for (TransactionEntity item : samples) {
                if (searchDirection == 1 && !TransactionHistoryAdapter.isIncoming(item, username)) continue;
                if (searchDirection == 2 && !TransactionHistoryAdapter.isOutgoing(item, username)) continue;
                if (!normalizedTerm.isEmpty()) {
                    String searchable = ((item.transactionId == null ? "" : item.transactionId) + " "
                            + (item.sender == null ? "" : item.sender) + " "
                            + (item.receiver == null ? "" : item.receiver) + " "
                            + (item.amountXtu == null ? "" : item.amountXtu)).toLowerCase(Locale.ROOT);
                    if (!searchable.contains(normalizedTerm)) continue;
                }
                filtered.add(item);
            }
            loadedCount = filtered.size();
            totalStoredCount = filtered.size();
            adapter.replaceAll(filtered);
            renderDebugPreviewRows(filtered);
            TextView syncHint = findViewById(R.id.tvHistorySyncHint);
            syncHint.setText(getString(R.string.history_items_count, filtered.size()));
            updateEmptyState();
            return;
        }
        databaseExecutor.execute(() -> {
            List<TransactionEntity> page;
            int count;
            if (searchMode) {
                page = TransactionHistoryRepository.searchLocal(getApplicationContext(), username,
                        searchTerm, searchDirection, LOCAL_PAGE_SIZE, 0);
                count = TransactionHistoryRepository.countLocalSearch(getApplicationContext(), username,
                        searchTerm, searchDirection);
            } else {
                page = TransactionHistoryRepository.getStoredPage(
                        getApplicationContext(), username, LOCAL_PAGE_SIZE, 0);
                count = TransactionHistoryDatabase.getInstance(getApplicationContext())
                        .transactionHistoryDao().getStoredCount(username);
            }
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || adapter == null) return;
                loadedCount = page.size();
                totalStoredCount = count;
                adapter.replaceAll(page);
                updateEmptyState();
            });
        });
    }

    /**
     * Renders developer-only sample rows as ordinary ScrollView children. This deliberately
     * avoids RecyclerView measurement/pagination in preview mode so every sample is visible
     * through normal vertical scrolling and never touches Room.
     */
    private void renderDebugPreviewRows(List<TransactionEntity> transactions) {
        if (previewRows == null) return;
        previewRows.removeAllViews();
        if (transactions == null) return;
        for (TransactionEntity transaction : transactions) {
            View row = TransactionHistoryAdapter.createStandaloneRow(
                    previewRows, transaction, username,
                    item -> TransactionHistoryDetailsDialog.show(
                            HistoryActivity.this, item, username));
            ViewGroup.LayoutParams existing = row.getLayoutParams();
            if (existing instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) existing;
                params.width = ViewGroup.LayoutParams.MATCH_PARENT;
                params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                row.setLayoutParams(params);
                previewRows.addView(row, params);
            } else {
                previewRows.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        }
        previewRows.requestLayout();
        if (previewScrollView != null) previewScrollView.requestLayout();
    }

    private void syncLatest() {
        if (debugPreview || isFinishing() || isDestroyed() || username.isEmpty()) return;
        TransactionHistoryRepository.syncLatest(getApplicationContext(), username, result -> {
            if (isFinishing() || isDestroyed()) return;
            if (result != null && result.networkUnavailable) {
                networkStatusMonitor.start();
                networkStatusMonitor.refresh();
                return;
            }
            if (result != null && result.success && !result.skipped) {
                loadLocalFirstPage();
            } else if (result != null && !result.success && !result.networkUnavailable) {
                FailureLogManager.recordServerFailure(getApplicationContext(),
                        "/app/transactions-history", result.errorCode.isEmpty()
                                ? getString(R.string.history_sync_failed) : result.errorCode);
            }
        });
    }

    private void loadNextPage() {
        if (debugPreview || loadingMore || isFinishing() || isDestroyed()) return;
        loadingMore = true;
        if (loadedCount < totalStoredCount) {
            loadNextLocalPage();
            return;
        }
        if (searchMode) {
            loadingMore = false;
            return;
        }
        databaseExecutor.execute(() -> {
            TransactionHistoryStateEntity state = TransactionHistoryRepository.getSyncState(
                    getApplicationContext(), username);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    loadingMore = false;
                    return;
                }
                if (state == null || !state.hasOlder || serverOlderExhausted) {
                    serverOlderExhausted = true;
                    loadingMore = false;
                    return;
                }
                TransactionHistoryRepository.loadOlder(getApplicationContext(), username, result -> {
                    if (isFinishing() || isDestroyed()) {
                        loadingMore = false;
                        return;
                    }
                    if (result != null && result.networkUnavailable) {
                        networkStatusMonitor.start();
                        networkStatusMonitor.refresh();
                        loadingMore = false;
                        return;
                    }
                    if (result != null && result.skipped) {
                        loadingMore = false;
                        recyclerView.postDelayed(this::loadNextPage, 900L);
                        return;
                    }
                    if (result == null || !result.success) {
                        FailureLogManager.recordServerFailure(getApplicationContext(),
                                "/app/transactions-history", getString(R.string.history_older_load_failed));
                        loadingMore = false;
                        return;
                    }
                    if (result.newTransactions == 0 && !result.hasMore) serverOlderExhausted = true;
                    databaseExecutor.execute(() -> {
                        int newCount = TransactionHistoryDatabase.getInstance(getApplicationContext())
                                .transactionHistoryDao().getStoredCount(username);
                        List<TransactionEntity> page = TransactionHistoryRepository.getStoredPage(
                                getApplicationContext(), username, LOCAL_PAGE_SIZE, loadedCount);
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            totalStoredCount = newCount;
                            adapter.append(page);
                            loadedCount += page.size();
                            loadingMore = false;
                            updateEmptyState();
                        });
                    });
                });
            });
        });
    }

    private void loadNextLocalPage() {
        final int offset = loadedCount;
        databaseExecutor.execute(() -> {
            List<TransactionEntity> page;
            int count;
            if (searchMode) {
                page = TransactionHistoryRepository.searchLocal(getApplicationContext(), username,
                        searchTerm, searchDirection, LOCAL_PAGE_SIZE, offset);
                count = TransactionHistoryRepository.countLocalSearch(getApplicationContext(), username,
                        searchTerm, searchDirection);
            } else {
                page = TransactionHistoryRepository.getStoredPage(
                        getApplicationContext(), username, LOCAL_PAGE_SIZE, offset);
                count = TransactionHistoryDatabase.getInstance(getApplicationContext())
                        .transactionHistoryDao().getStoredCount(username);
            }
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    loadingMore = false;
                    return;
                }
                adapter.append(page);
                loadedCount += page.size();
                totalStoredCount = count;
                loadingMore = false;
                updateEmptyState();
            });
        });
    }

    private void updateEmptyState() {
        if (emptyView == null || adapter == null) return;
        boolean empty = adapter.getItemCount() == 0;
        emptyView.setText(searchMode ? R.string.history_search_no_results : R.string.history_empty);
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        if (debugPreview) {
            recyclerView.setVisibility(View.GONE);
            if (previewScrollView != null) {
                previewScrollView.setVisibility(empty ? View.GONE : View.VISIBLE);
            }
        } else {
            if (previewScrollView != null) previewScrollView.setVisibility(View.GONE);
            recyclerView.setVisibility(empty ? View.GONE : View.VISIBLE);
        }
    }
}
