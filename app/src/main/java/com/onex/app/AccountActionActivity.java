package com.onex.app;

import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

/** Hosts one authenticated account action inside an AndroidX Fragment. */
public final class AccountActionActivity extends AppCompatActivity {
    public static final String EXTRA_ACTION = "com.onex.app.account_action";
    public static final String ACTION_PASSWORD = "password";
    public static final String ACTION_TEMP_PASSWORD = "temporary_password";
    public static final String ACTION_SEED = "seed";
    public static final String ACTION_CONTACT = "contact";
    public static final String ACTION_DELETE = "delete";

    private NetworkStatusMonitor networkStatusMonitor;
    private ApiRequestProgressManager.Subscription requestProgressSubscription;
    private boolean networkMonitorRequested;
    private boolean debugPreview;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        debugPreview = DebugPreview.isEnabled(getIntent());
        setContentView(R.layout.activity_account_action);
        networkStatusMonitor = new NetworkStatusMonitor(this, findViewById(R.id.accountActionRoot));

        String action = getIntent().getStringExtra(EXTRA_ACTION);
        if (!isSupportedAction(action)) {
            finish();
            return;
        }

        TextView title = findViewById(R.id.tvActionToolbarTitle);
        title.setText(getActionTitle(action));
        setTitle(getActionTitle(action)); // Preserve the action title for recent apps and screen readers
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
                    .replace(R.id.actionFragmentContainer, AccountActionFragment.newInstance(action))
                    .commit();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        requestProgressSubscription = ApiRequestProgressManager.bind(
                findViewById(R.id.apiRequestProgress));
        if (networkMonitorRequested && networkStatusMonitor != null) networkStatusMonitor.start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (networkMonitorRequested && networkStatusMonitor != null) networkStatusMonitor.onActivityResumed();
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

    public void refreshNetworkWarning() {
        networkMonitorRequested = true;
        if (networkStatusMonitor != null) {
            networkStatusMonitor.start();
            networkStatusMonitor.refresh();
        }
    }

    boolean isDebugPreview() {
        return debugPreview;
    }

    static boolean isSupportedAction(String action) {
        return ACTION_PASSWORD.equals(action) || ACTION_TEMP_PASSWORD.equals(action)
                || ACTION_SEED.equals(action) || ACTION_CONTACT.equals(action)
                || ACTION_DELETE.equals(action);
    }

    private int getActionTitle(String action) {
        switch (action) {
            case ACTION_PASSWORD:
            case ACTION_TEMP_PASSWORD: return R.string.account_action_title_password;
            case ACTION_SEED: return R.string.account_action_title_seed;
            case ACTION_CONTACT: return R.string.account_action_title_contact;
            case ACTION_DELETE: return R.string.account_action_title_delete;
            default: return R.string.account_action_title_contact;
        }
    }
}
