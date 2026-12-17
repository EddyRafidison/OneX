package com.onex.app;

import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

/** Hosts a financial action form. Network access is deliberately deferred until submission. */
public final class BalanceActionActivity extends AppCompatActivity {
    public static final String EXTRA_ACTION = "com.onex.app.balance_action";
    public static final String EXTRA_LAST_FREE_XTU_BALANCE = "com.onex.app.last_free_xtu_balance";
    public static final String ACTION_DEPOSIT = "deposit";
    public static final String ACTION_TRANSFER = "transfer";
    /** Home action "Vendre" activates the priority seller campaign; it is not a disbursement. */
    public static final String ACTION_SELL = "seller_campaign";
    public static final String TRANSFER_MODE_P2P = "p2p";
    public static final String TRANSFER_MODE_SYSTEM_DISBURSEMENT = "system_disbursement";
    public static final String ACTION_WITHDRAW = "withdraw";

    private NetworkStatusMonitor networkStatusMonitor;
    private ApiRequestProgressManager.Subscription requestProgressSubscription;
    private boolean networkMonitorRequested;
    private boolean debugPreview;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        debugPreview = DebugPreview.isEnabled(getIntent());
        setContentView(R.layout.activity_account_action);
        networkStatusMonitor = new NetworkStatusMonitor(
                this, findViewById(R.id.accountActionRoot));

        String action = getIntent().getStringExtra(EXTRA_ACTION);
        if (!isSupportedAction(action)) {
            finish();
            return;
        }

        int titleRes = getActionTitle(action);
        TextView title = findViewById(R.id.tvActionToolbarTitle);
        title.setText(titleRes);
        setTitle(titleRes);
        ImageButton back = findViewById(R.id.btnActionBack);
        back.setOnClickListener(view -> getOnBackPressedDispatcher().onBackPressed());
        if (debugPreview) {
            View previewBanner = findViewById(R.id.tvActionDebugPreviewBanner);
            if (previewBanner != null) previewBanner.setVisibility(View.VISIBLE);
            com.google.android.material.snackbar.Snackbar.make(
                    findViewById(R.id.accountActionRoot), R.string.debug_preview_data_notice,
                    com.google.android.material.snackbar.Snackbar.LENGTH_LONG).show();
        }

        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.actionFragmentContainer, BalanceActionFragment.newInstance(action))
                    .commit();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        requestProgressSubscription = ApiRequestProgressManager.bind(
                findViewById(R.id.apiRequestProgress));
        if (networkMonitorRequested && networkStatusMonitor != null) {
            networkStatusMonitor.start();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (networkMonitorRequested && networkStatusMonitor != null) {
            networkStatusMonitor.onActivityResumed();
        }
    }

    @Override
    protected void onStop() {
        if (networkStatusMonitor != null) networkStatusMonitor.stop();
        if (requestProgressSubscription != null) {
            requestProgressSubscription.close();
            requestProgressSubscription = null;
        }
        super.onStop();
    }

    /** Starts the persistent offline warning only after a real request failed its preflight. */
    public void refreshNetworkWarning() {
        networkMonitorRequested = true;
        if (networkStatusMonitor != null) {
            networkStatusMonitor.start();
            networkStatusMonitor.refresh();
        }
    }

    public boolean isDebugPreview() {
        return debugPreview;
    }

    public String getLastAvailableXtuFreeBalance() {
        String value = getIntent().getStringExtra(EXTRA_LAST_FREE_XTU_BALANCE);
        return value == null ? "" : value.trim();
    }

    public static boolean isSupportedAction(String action) {
        return ACTION_DEPOSIT.equals(action) || ACTION_TRANSFER.equals(action)
                || ACTION_SELL.equals(action) || ACTION_WITHDRAW.equals(action);
    }

    private int getActionTitle(String action) {
        switch (action) {
            case ACTION_DEPOSIT: return R.string.balance_action_title_deposit;
            case ACTION_TRANSFER: return R.string.balance_action_title_transfer;
            case ACTION_SELL: return R.string.balance_action_title_sell;
            case ACTION_WITHDRAW: return R.string.balance_action_title_withdraw;
            default: return R.string.balance_action_title_deposit;
        }
    }
}
