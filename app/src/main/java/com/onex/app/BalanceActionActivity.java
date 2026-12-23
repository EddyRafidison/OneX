package com.onex.app;

import android.os.Bundle;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

/** Hosts a financial action form. Network access is deliberately deferred until submission. */
public final class BalanceActionActivity extends AppCompatActivity {
    public static final String EXTRA_ACTION = "com.onex.app.balance_action";
    public static final String EXTRA_TRANSFER_MODE = "com.onex.app.transfer_mode";
    public static final String ACTION_DEPOSIT = "deposit";
    public static final String ACTION_TRANSFER = "transfer";
    /** Home action "Vendre" activates the priority seller campaign; it is not a disbursement. */
    public static final String ACTION_SELL = "seller_campaign";
    public static final String ACTION_SELL_CANCEL = "seller_campaign_cancel";
    public static final String TRANSFER_MODE_P2P = "p2p";
    public static final String TRANSFER_MODE_SYSTEM_DISBURSEMENT = "system_disbursement";
    public static final String ACTION_WITHDRAW = "withdraw";

    private NetworkStatusMonitor networkStatusMonitor;
    private ApiRequestProgressManager.Subscription requestProgressSubscription;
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

        String transferMode = getTransferMode();
        int titleRes = getActionTitle(action, transferMode);
        TextView title = findViewById(R.id.tvActionToolbarTitle);
        title.setText(titleRes);
        setTitle(titleRes);
        ImageButton back = findViewById(R.id.btnActionBack);
        back.setOnClickListener(view -> getOnBackPressedDispatcher().onBackPressed());
        if (debugPreview) {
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
        if (networkStatusMonitor != null) networkStatusMonitor.start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (networkStatusMonitor != null) networkStatusMonitor.onActivityResumed();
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

    /** Rechecks the persistent offline warning after an action reports a network failure. */
    public void refreshNetworkWarning() {
        if (networkStatusMonitor != null) {
            networkStatusMonitor.start();
            networkStatusMonitor.refresh();
        }
    }

    public boolean isDebugPreview() {
        return debugPreview;
    }


    public String getTransferMode() {
        String mode = getIntent().getStringExtra(EXTRA_TRANSFER_MODE);
        return TRANSFER_MODE_SYSTEM_DISBURSEMENT.equals(mode)
                ? TRANSFER_MODE_SYSTEM_DISBURSEMENT : TRANSFER_MODE_P2P;
    }

    public static boolean isSupportedAction(String action) {
        return ACTION_DEPOSIT.equals(action) || ACTION_TRANSFER.equals(action)
                || ACTION_SELL.equals(action) || ACTION_SELL_CANCEL.equals(action)
                || ACTION_WITHDRAW.equals(action);
    }

    private int getActionTitle(String action, String transferMode) {
        switch (action) {
            case ACTION_DEPOSIT: return R.string.balance_action_title_deposit;
            case ACTION_TRANSFER:
                return TRANSFER_MODE_SYSTEM_DISBURSEMENT.equals(transferMode)
                        ? R.string.balance_action_title_disbursement
                        : R.string.balance_action_title_transfer;
            case ACTION_SELL: return R.string.balance_action_title_sell;
            case ACTION_SELL_CANCEL: return R.string.balance_action_title_seller_cancel;
            case ACTION_WITHDRAW: return R.string.balance_action_title_withdraw;
            default: return R.string.balance_action_title_deposit;
        }
    }
}
