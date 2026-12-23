package com.onex.app;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.res.ColorStateList;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.InputType;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.view.LayoutInflater;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.WindowManager;
import android.widget.HorizontalScrollView;
import android.widget.ArrayAdapter;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Spinner;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListPopupWindow;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.view.inputmethod.InputMethodManager;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.text.HtmlCompat;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import com.onex.security.OneXDeviceAuth;

import org.json.JSONObject;
import org.json.JSONArray;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;

import java.text.DateFormat;
import java.text.NumberFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Home shell opens immediately; authentication continues securely in the background. */
public final class HomeActivity extends AppCompatActivity {
    private SignInViewModel viewModel;
    private DrawerLayout drawerLayout;
    private ImageButton accountInfoButton;
    private ImageButton notificationButton;
    private TextView notificationBadge;
    private View xtuFreeDepositBadge;
    private TextView sellerCampaignBadge;
    private static final int DEBUG_PREVIEW_NOTIFICATION_BADGE_COUNT = 3;
    private boolean sellerCampaignStateKnown;
    private boolean sellerCampaignActive;
    private boolean sellerNavigationPending;
    private final Runnable sellerNavigationTimeoutRunnable = () -> {
        if (!sellerNavigationPending || sellerCampaignStateKnown || isFinishing() || isDestroyed()) return;
        sellerNavigationPending = false;
        showMessage(getString(R.string.home_seller_status_unavailable));
    };
    private TextView transferDialogBalanceText;
    private ImageButton transferDialogVisibilityButton;
    private androidx.appcompat.app.AlertDialog transferOptionsDialog;
    private androidx.appcompat.app.AlertDialog zeroBalancePromptDialog;
    private boolean zeroBalancePromptPending;
    private boolean zeroBalancePromptShownThisSession;
    private boolean hasReceivedValidXtuBalance;
    private JSONObject deferredLegalDocumentUpdates;
    private boolean transferDialogBalanceVisible;
    private String latestXtuFreeDepositCreditId = "0";
    private String acknowledgedXtuFreeDepositCreditId = "0";
    private String xtuFreeDepositAckInProgressId = "";
    private ListPopupWindow notificationPopup;
    private NotificationPopupAdapter notificationPopupAdapter;
    private String notificationUsername = "";
    private String latestNotificationsRevision = "0";
    private int latestNotificationsUnreadCount;
    private boolean notificationSyncUnavailable = true;
    private boolean notificationSyncOffline;
    private LinearProgressIndicator authProgress;
    private ImageButton balanceVisibilityButton;
    private TextView balanceXtuValue;
    private TextView balanceInitialAssetValue;
    private HorizontalScrollView balanceXtuScroll;
    private HorizontalScrollView balanceInitialAssetScroll;
    private ImageButton pendingXtuWarningButton;
    private TextView profitStateValue;
    private TextView profitStartPriceValue;
    private TextView profitCurrentPriceValue;
    private TextView profitTargetPriceValue;
    private TextView profitSellerHoldNoticeValue;
    private androidx.appcompat.app.AlertDialog adminAnnouncementDialog;
    private JSONObject pendingAdminAnnouncement;
    private long pendingAdminAnnouncementReceivedElapsedRealtimeMs;
    private String deferredAdminAnnouncementIdThisSession = "";
    private String acknowledgedAdminAnnouncementId = "";
    private static final String STATE_DEFERRED_ADMIN_ANNOUNCEMENT = "deferred_admin_announcement_id";
    private static final String STATE_ZERO_BALANCE_PROMPT_SHOWN = "zero_balance_prompt_shown";
    private Snackbar pendingXtuSnackbar;
    private String pendingXtuAlertMessage = "";
    private String pendingXtuFingerprint = "";
    private String acknowledgedPendingXtuFingerprint = "";
    private boolean balancesVisible = false;
    private String latestBalanceXtu = "0";
    private String latestBalanceInitialAsset = "0";
    private String latestFreeXtuBalance = "";
    private boolean hasReceivedAccountBalances;
    private TextView drawerSessionStatus;
    private TextView drawerQrUsername;
    private ImageView drawerQrCode;
    private ImageButton saveQrButton;
    private String currentQrValue = "";
    private OnBackPressedCallback backCallback;
    private ActivityResultLauncher<String> createQrDocumentLauncher;
    private String pendingQrDocumentUsername = "";
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private TextView drawerFullName;
    private TextView drawerBirthdate;
    private TextView drawerNationality;
    private TextView drawerEmail;
    private TextView drawerBscAddress;
    private TextView drawerDeviceCount;
    private TextView passwordDialogError;
    private View root;
    private NetworkStatusMonitor networkStatusMonitor;
    private ApiRequestProgressManager.Subscription requestProgressSubscription;
    private static final int HOME_HISTORY_PREVIEW_LIMIT = 3;
    private View homeHistorySection;
    private View homeHistoryHeader;
    private View homeHistoryEmptyContainer;
    private LinearLayout homeHistoryRows;
    private TextView homeHistoryEmpty;
    private TextView homeHistoryTitle;
    private TextView homeHistorySeeAll;
    private EditText homeHistorySearchInput;
    private Spinner homeHistoryFilterSpinner;
    private ImageButton homeHistorySearchButton;
    private String homeHistoryUsername = "";
    private String homeHistorySearchTerm = "";
    private int homeHistorySearchDirection = 0;
    private int homeHistorySearchGeneration = 0;
    private boolean homeHistorySearchActive = false;
    private boolean homeHistorySearchPending = false;
    private final ExecutorService historyUiExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "onex-home-history-ui-db");
        thread.setDaemon(true);
        return thread;
    });
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable zeroBalancePromptRunnable = this::maybeShowPendingZeroBalancePrompt;
    private Runnable failureNavigationRunnable;
    private boolean failureReturnPending;
    private int pendingFailureMessageRes;

    private boolean authenticated;
    private boolean debugPreview;
    private boolean navigationHandled;
    private boolean seedDialogShowing;
    private boolean passwordDialogShowing;
    private boolean forcedPasswordActivityLaunched;
    private boolean refreshOnNextResume;
    private boolean legalUpdateDialogShowing;
    private ActivityResultLauncher<Intent> legalDocumentLauncher;
    private final Set<String> promptedLegalVersions = new HashSet<>();
    private final Runnable accountRefreshRunnable = new Runnable() {
        @Override public void run() {
            if (!authenticated || isFinishing() || isDestroyed()) return;
            requestAccountSnapshot(false);
            mainHandler.postDelayed(this, 65_000L);
        }
    };
    private androidx.appcompat.app.AlertDialog seedDialog;
    private androidx.appcompat.app.AlertDialog passwordDialog;

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putString(STATE_DEFERRED_ADMIN_ANNOUNCEMENT, deferredAdminAnnouncementIdThisSession);
        outState.putBoolean(STATE_ZERO_BALANCE_PROMPT_SHOWN,
                zeroBalancePromptShownThisSession
                        && (zeroBalancePromptDialog == null || !zeroBalancePromptDialog.isShowing()));
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            deferredAdminAnnouncementIdThisSession = savedInstanceState.getString(
                    STATE_DEFERRED_ADMIN_ANNOUNCEMENT, "");
            zeroBalancePromptShownThisSession = savedInstanceState.getBoolean(
                    STATE_ZERO_BALANCE_PROMPT_SHOWN, false);
        }
        debugPreview = DebugPreview.isEnabled(getIntent());
        legalDocumentLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null
                            && result.getData().getBooleanExtra(LegalActivity.EXTRA_LEGAL_ACCEPTED, false)) {
                        requestAccountSnapshot(true);
                    }
                });
        createQrDocumentLauncher = registerForActivityResult(
                new ActivityResultContracts.CreateDocument("image/png"), this::saveQrCodeToDocument);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
        setContentView(R.layout.activity_home);

        root = findViewById(R.id.homeRoot);
        configureHomeHistoryPreview();
        networkStatusMonitor = new NetworkStatusMonitor(this, root);
        TextView homeNetworkWarning = findViewById(R.id.tvHomeNetworkSettings);
        if (homeNetworkWarning != null) {
            homeNetworkWarning.setText(R.string.internet_unavailable);
            // The complete warning surface is clickable and already has a ripple background.
            networkStatusMonitor.setInlineOfflineWarning(homeNetworkWarning);
        }
        networkStatusMonitor.setOnValidatedInternetListener(() -> {
            if (authenticated && !isFinishing() && !isDestroyed()) {
                requestAccountSnapshot(true);
                syncTransactionHistory();
                syncNotifications(true);
            }
        });
        networkStatusMonitor.setOnUnavailableInternetListener(() -> {
            if (authenticated && !isFinishing() && !isDestroyed()) {
                updateSellerCampaignBadge(null);
            }
        });
        drawerLayout = findViewById(R.id.homeDrawerLayout);
        accountInfoButton = findViewById(R.id.btnAccountInfo);
        ImageButton faqButton = findViewById(R.id.btnHomeFaq);
        faqButton.setOnClickListener(v -> {
            Intent faqIntent = new Intent(this, FaqActivity.class);
            DebugPreview.propagate(getIntent(), faqIntent);
            startActivity(faqIntent);
        });
        notificationButton = findViewById(R.id.btnHomeNotifications);
        initializeNotificationBadge();
        notificationButton.setOnClickListener(v -> toggleNotificationsPopup());
        notificationButton.setClickable(true);
        notificationButton.setFocusable(true);
        notificationButton.setEnabled(true);
        notificationButton.setAlpha(1f);
        authProgress = findViewById(R.id.homeAuthProgress);
        balanceVisibilityButton = findViewById(R.id.btnToggleBalances);
        balanceXtuValue = findViewById(R.id.tvBalanceXtu);
        balanceInitialAssetValue = findViewById(R.id.tvBalanceInitialAsset);
        balanceXtuScroll = findViewById(R.id.scrollBalanceXtu);
        balanceInitialAssetScroll = findViewById(R.id.scrollBalanceInitialAsset);
        pendingXtuWarningButton = findViewById(R.id.btnPendingXtuWarning);
        profitStateValue = findViewById(R.id.tvProfitState);
        profitStartPriceValue = findViewById(R.id.tvProfitStartPrice);
        profitCurrentPriceValue = findViewById(R.id.tvProfitCurrentPrice);
        profitTargetPriceValue = findViewById(R.id.tvProfitTargetPrice);
        profitSellerHoldNoticeValue = findViewById(R.id.tvProfitSellerHoldNotice);
        pendingXtuWarningButton.setOnClickListener(v -> showPendingXtuSnackbar());
        renderProfitDetails(null, null, null, null);
        balanceVisibilityButton.setOnClickListener(v -> {
            balancesVisible = !balancesVisible;
            renderBalanceValues();
        });
        // Refit the balance text whenever its available width changes (rotation or multi-window).
        View.OnLayoutChangeListener balanceWidthListener = (v, left, top, right, bottom,
                                                           oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft) fitBalanceTexts();
        };
        balanceXtuScroll.addOnLayoutChangeListener(balanceWidthListener);
        balanceInitialAssetScroll.addOnLayoutChangeListener(balanceWidthListener);
        bindBalanceActions();
        initializeXtuFreeDepositBadge();
        initializeSellerCampaignBadge();
        renderBalanceValues();
        drawerSessionStatus = findViewById(R.id.tvDrawerSessionStatus);
        drawerQrUsername = findViewById(R.id.tvDrawerQrUsername);
        drawerQrCode = findViewById(R.id.ivDrawerQrCode);
        saveQrButton = findViewById(R.id.btnSaveQrCode);
        saveQrButton.setOnClickListener(v -> onSaveQrClicked());
        drawerFullName = findViewById(R.id.tvDrawerFullName);
        drawerBirthdate = findViewById(R.id.tvDrawerBirthdate);
        drawerNationality = findViewById(R.id.tvDrawerNationality);
        drawerEmail = findViewById(R.id.tvDrawerEmail);
        drawerBscAddress = findViewById(R.id.tvDrawerBscAddress);
        drawerDeviceCount = findViewById(R.id.tvDrawerDeviceCount);

        TextView drawerTerms = findViewById(R.id.tvDrawerTerms);
        TextView drawerPrivacy = findViewById(R.id.tvDrawerPrivacy);
        drawerTerms.setPaintFlags(drawerTerms.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        drawerPrivacy.setPaintFlags(drawerPrivacy.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);

        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED, GravityCompat.END);
        drawerLayout.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override
            public void onDrawerOpened(View drawerView) {
                updateDrawerToggle(true);
            }

            @Override
            public void onDrawerClosed(View drawerView) {
                updateDrawerToggle(false);
                mainHandler.post(HomeActivity.this::resumeDeferredHomeDialogs);
            }
        });
        accountInfoButton.setOnClickListener(v -> toggleAccountDrawer());
        ImageButton backButton = findViewById(R.id.btnHomeBack);
        backButton.setOnClickListener(v -> handleBackNavigation());
        bindDrawerMenuActions();
        makeAccountDrawerFullWidth();

        if (debugPreview) {
            setupDebugPreview();
        } else {
            viewModel = new ViewModelProvider(this).get(SignInViewModel.class);
            viewModel.getState().observe(this, this::renderState);
            viewModel.getAccountSnapshot().observe(this, this::renderAccountSnapshot);
            viewModel.getAccountSnapshotUnavailable().observe(this, unavailable -> {
                if (Boolean.TRUE.equals(unavailable)) {
                    updateSellerCampaignBadge(null);
                }
            });
            viewModel.start(OneXApp.consumePendingSignIn());
            String initialUsername = viewModel.getUsername().isEmpty()
                    ? "XUSER-000000" : viewModel.getUsername();
            updateDrawerQrCode(initialUsername);
        }

        backCallback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBackNavigation();
            }
        };
        getOnBackPressedDispatcher().addCallback(this, backCallback);
    }

    private boolean canBrowseFeatures() {
        return authenticated || debugPreview;
    }

    private void setupDebugPreview() {
        if (!BuildConfig.DEBUG || !debugPreview) return;
        // Preview mode is deliberately not an authenticated session and must never reuse
        // account or balance values that may have been present in an earlier login.
        authenticated = false;
        latestBalanceXtu = "";
        latestBalanceInitialAsset = "";
        latestFreeXtuBalance = "";
        hasReceivedValidXtuBalance = false;
        zeroBalancePromptPending = false;
        if (pendingXtuWarningButton != null) pendingXtuWarningButton.setVisibility(View.GONE);
        if (authProgress != null) authProgress.setVisibility(View.GONE);

        // All values below are fictional and held in memory for the development-only UI state.
        // Never send them to OneX or persist them into Room.
        latestBalanceXtu = "1245.750000000000000000";
        latestBalanceInitialAsset = "825.500000000000000000";
        latestFreeXtuBalance = "45.000000000000000000";
        hasReceivedValidXtuBalance = true;
        hasReceivedAccountBalances = true;
        balancesVisible = true;
        renderBalanceValues();
        notificationUsername = DebugPreview.PREVIEW_USERNAME;
        notificationSyncUnavailable = false;
        notificationSyncOffline = false;
        latestNotificationsUnreadCount = DEBUG_PREVIEW_NOTIFICATION_BADGE_COUNT;
        notificationButton.setEnabled(true);
        notificationButton.setAlpha(1f);

        try {
            JSONObject previewSellerState = new JSONObject();
            previewSellerState.put("seller_campaign_state_known", true);
            previewSellerState.put("seller_campaign_active", false);
            previewSellerState.put("seller_campaign_status", "inactive");
            updateSellerCampaignBadge(previewSellerState);
        } catch (org.json.JSONException previewError) {
            FailureLogManager.recordJavaException(getApplicationContext(),
                    "Preparing the fictitious Seller state", previewError);
            updateSellerCampaignBadge(null);
        }

        // Profit is deliberately ON in this development-only state. base_price represents the
        // individual unit_price captured when this cycle began; Current price is
        // the current system price.
        renderProfitDetails(Boolean.TRUE,
                "1.100000000000000000000000000000",
                "1.145000000000000000000000000000",
                "1.199000000000000000000000000000");
        if (profitSellerHoldNoticeValue != null) {
            profitSellerHoldNoticeValue.setVisibility(View.GONE);
        }

        // This red dot is visual only; no XTU-Free deposit is fabricated.
        if (xtuFreeDepositBadge != null) {
            xtuFreeDepositBadge.setVisibility(View.VISIBLE);
            ImageButton transferButton = findViewById(R.id.btnTransfer);
            if (transferButton != null) {
                transferButton.setContentDescription(
                        getString(R.string.debug_preview_transfer_badge_desc));
            }
        }

        drawerSessionStatus.setText(R.string.debug_preview_status);
        drawerFullName.setText(R.string.debug_preview_full_name);
        drawerBirthdate.setText(R.string.debug_preview_birthdate);
        drawerNationality.setText(R.string.debug_preview_nationality);
        drawerEmail.setText(R.string.debug_preview_email);
        drawerBscAddress.setText(R.string.debug_preview_bsc_address);
        drawerDeviceCount.setText(getString(R.string.account_device_count_model,
                1, getString(R.string.debug_preview_device_model)));
        updateDrawerQrCode(DebugPreview.PREVIEW_USERNAME);

        homeHistoryUsername = DebugPreview.PREVIEW_USERNAME;
        homeHistorySearchButton.setEnabled(true);
        homeHistorySearchButton.setAlpha(1f);
        homeHistorySection.setVisibility(View.VISIBLE);
        loadHomeHistoryPreview();
        refreshNotificationPreview();
    }

    private void configureHomeHistoryPreview() {
        homeHistorySection = findViewById(R.id.sectionHomeHistory);
        homeHistoryHeader = findViewById(R.id.homeHistoryHeader);
        homeHistoryEmptyContainer = findViewById(R.id.homeHistoryEmptyContainer);
        homeHistoryRows = findViewById(R.id.layoutHomeTransactionHistoryRows);
        homeHistoryEmpty = findViewById(R.id.tvHomeHistoryEmpty);
        homeHistoryTitle = findViewById(R.id.tvHomeHistoryTitle);
        homeHistorySeeAll = findViewById(R.id.tvHomeHistorySeeAll);
        homeHistorySearchInput = findViewById(R.id.etHomeHistorySearchUsername);
        homeHistoryFilterSpinner = findViewById(R.id.spHomeHistoryFilter);
        homeHistorySearchButton = findViewById(R.id.btnHomeHistorySearch);

        // A simple vertical container is intentional here. This section lives inside the
        // Home ScrollView and contains at most three rows. A nested RecyclerView can be
        // measured as a single row by some Android view hierarchies, hiding the other items.
        // The outer ScrollView now measures all three transaction cards as normal children.
        homeHistoryHeader.setVisibility(View.GONE);
        homeHistorySeeAll.setVisibility(View.GONE);
        homeHistoryEmptyContainer.setVisibility(View.VISIBLE);
        homeHistoryRows.setVisibility(View.GONE);
        homeHistorySection.setVisibility(View.VISIBLE);

        ArrayAdapter<CharSequence> filterAdapter = ArrayAdapter.createFromResource(
                this, R.array.home_history_filter_options, R.layout.item_history_filter_selected);
        filterAdapter.setDropDownViewResource(R.layout.item_history_filter_dropdown);
        homeHistoryFilterSpinner.setAdapter(filterAdapter);
        homeHistoryFilterSpinner.setSelection(0);
        homeHistorySearchButton.setEnabled(true);
        homeHistorySearchButton.setAlpha(1f);
        homeHistorySearchButton.setOnClickListener(view -> applyHomeHistorySearch());
        homeHistorySearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                updateHomeHistorySearchPendingState();
            }
            @Override public void afterTextChanged(Editable editable) { }
        });
        homeHistoryFilterSpinner.setOnItemSelectedListener(
                new AdapterView.OnItemSelectedListener() {
                    @Override public void onItemSelected(AdapterView<?> parent, View view,
                                                         int position, long id) {
                        updateHomeHistorySearchPendingState();
                    }
                    @Override public void onNothingSelected(AdapterView<?> parent) { }
                });
        homeHistorySearchInput.setOnEditorActionListener((textView, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH
                    || actionId == EditorInfo.IME_ACTION_DONE) {
                applyHomeHistorySearch();
                return true;
            }
            return false;
        });
        homeHistorySeeAll.setOnClickListener(view -> openHistoryActivity());
    }

    private void initializeHomeHistoryPreview() {
        if (!authenticated || viewModel == null || isFinishing() || isDestroyed()) return;
        String username = viewModel.getUsername();
        if (username == null || username.trim().isEmpty()) return;
        username = username.trim().toUpperCase(Locale.ROOT);
        if (!username.equals(homeHistoryUsername)) {
            homeHistoryUsername = username;
            homeHistorySearchTerm = "";
            homeHistorySearchDirection = 0;
            homeHistorySearchActive = false;
            homeHistorySearchPending = false;
            homeHistorySearchGeneration++;
            if (homeHistorySearchInput != null) homeHistorySearchInput.setText("");
            if (homeHistoryFilterSpinner != null) homeHistoryFilterSpinner.setSelection(0);
        }
        homeHistorySearchButton.setEnabled(true);
        homeHistorySearchButton.setAlpha(1f);
        homeHistorySection.setVisibility(View.VISIBLE);
        loadHomeHistoryPreview();
    }

    /** Opens the dedicated History screen with the currently selected local-search criteria. */
    private void applyHomeHistorySearch() {
        if (isFinishing() || isDestroyed()) return;
        if (!canBrowseFeatures() || homeHistoryUsername == null || homeHistoryUsername.isEmpty()) {
            showHistorySearchMessage(R.string.history_search_not_ready);
            return;
        }

        String term = homeHistorySearchInput == null || homeHistorySearchInput.getText() == null
                ? "" : homeHistorySearchInput.getText().toString().trim();
        int direction = homeHistoryFilterSpinner == null ? 0
                : Math.max(0, Math.min(2, homeHistoryFilterSpinner.getSelectedItemPosition()));

        homeHistorySearchTerm = term;
        homeHistorySearchDirection = direction;
        homeHistorySearchActive = !term.isEmpty() || direction != 0;
        homeHistorySearchPending = false;
        // Invalidate any previous local preview callback before navigating away.
        homeHistorySearchGeneration++;
        if (homeHistorySearchButton != null) {
            homeHistorySearchButton.setEnabled(true);
            homeHistorySearchButton.setAlpha(1f);
        }
        if (homeHistorySeeAll != null) {
            homeHistorySeeAll.setEnabled(true);
            homeHistorySeeAll.setAlpha(1f);
        }
        dismissHistorySearchKeyboard();
        openHistoryActivity();
    }

    private void updateHomeHistorySearchPendingState() {
        String typed = homeHistorySearchInput == null || homeHistorySearchInput.getText() == null
                ? "" : homeHistorySearchInput.getText().toString().trim();
        int selectedDirection = homeHistoryFilterSpinner == null
                ? 0 : homeHistoryFilterSpinner.getSelectedItemPosition();
        homeHistorySearchPending = !typed.equalsIgnoreCase(homeHistorySearchTerm)
                || selectedDirection != homeHistorySearchDirection;
        if (homeHistorySearchButton != null) {
            homeHistorySearchButton.setEnabled(true);
            homeHistorySearchButton.setAlpha(1f);
        }
        if (homeHistorySeeAll != null) {
            homeHistorySeeAll.setEnabled(!homeHistorySearchPending);
            homeHistorySeeAll.setAlpha(homeHistorySearchPending ? 0.5f : 1f);
        }
    }

    private void dismissHistorySearchKeyboard() {
        if (homeHistorySearchInput == null) return;
        InputMethodManager inputManager = (InputMethodManager)
                getSystemService(INPUT_METHOD_SERVICE);
        if (inputManager != null) {
            inputManager.hideSoftInputFromWindow(homeHistorySearchInput.getWindowToken(), 0);
        }
    }

    private void loadHomeHistoryPreview() {
        if (debugPreview) {
            if (!homeHistorySearchPending && homeHistoryRows != null) {
                List<TransactionEntity> allTransactions = createDebugPreviewTransactions();
                int previewSize = Math.min(HOME_HISTORY_PREVIEW_LIMIT, allTransactions.size());
                List<TransactionEntity> recentTransactions = new java.util.ArrayList<>(
                        allTransactions.subList(0, previewSize));
                // Home shows the three latest operations; "View all" opens the complete list.
                renderHomeHistoryRows(recentTransactions, allTransactions.size());
            }
            return;
        }
        if (homeHistorySearchPending) {
            return; // Keep the current preview stable while the user edits search criteria.
        }
        if (!canBrowseFeatures() || homeHistoryRows == null || homeHistoryUsername.isEmpty()
                || isFinishing() || isDestroyed()) return;
        final String requestedUsername = homeHistoryUsername;
        final int generation = homeHistorySearchGeneration;
        try {
            historyUiExecutor.execute(() -> {
                List<TransactionEntity> records;
                int count;
                try {
                    records = TransactionHistoryRepository.getStoredPage(
                            getApplicationContext(), requestedUsername, HOME_HISTORY_PREVIEW_LIMIT, 0);
                    count = TransactionHistoryDatabase.getInstance(getApplicationContext())
                            .transactionHistoryDao().getStoredCount(requestedUsername);
                } catch (RuntimeException databaseError) {
                    FailureLogManager.recordJavaException(getApplicationContext(),
                            "Loading the local Home transaction preview", databaseError);
                    records = new java.util.ArrayList<>();
                    count = 0;
                }
                final List<TransactionEntity> result = records;
                final int resultCount = count;
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed() || !canBrowseFeatures()
                            || homeHistorySearchPending
                            || generation != homeHistorySearchGeneration
                            || !requestedUsername.equals(homeHistoryUsername)
                            || homeHistoryRows == null) return;
                    renderHomeHistoryRows(result, resultCount);
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // Activity is being destroyed; the next Home instance will reload Room data.
        }
    }

    static List<TransactionEntity> createDebugPreviewTransactions() {
        List<TransactionEntity> records = new java.util.ArrayList<>();
        records.add(createDebugPreviewTransaction("ONX-20261223-084005", DebugPreview.PREVIEW_USERNAME,
                "MIRA-204811", 1, "35.500000", "0.250000", "2026-12-23T08:40:00Z"));
        records.add(createDebugPreviewTransaction("ONX-20261222-142004", "LINA-880214",
                DebugPreview.PREVIEW_USERNAME, 1, "80.000000", "0.500000", "2026-12-22T14:20:00Z"));
        records.add(createDebugPreviewTransaction("ONX-20261221-100503", "NOAH-774201",
                DebugPreview.PREVIEW_USERNAME, 1, "120.000000", "0.600000", "2026-12-21T10:05:00Z"));
        records.add(createDebugPreviewTransaction("ONX-20261220-165502", DebugPreview.PREVIEW_USERNAME,
                "NORA-553190", 1, "12.750000", "0.100000", "2026-12-20T16:55:00Z"));
        records.add(createDebugPreviewTransaction("ONX-20261219-091501", "IVAN-519330",
                DebugPreview.PREVIEW_USERNAME, 1, "5.000000", "0.050000", "2026-12-19T09:15:00Z"));
        return records;
    }

    private static TransactionEntity createDebugPreviewTransaction(String id, String sender,
            String receiver, int type, String amount, String fee, String recordedAtUtc) {
        TransactionEntity item = new TransactionEntity();
        item.username = DebugPreview.PREVIEW_USERNAME;
        item.transactionId = id;
        item.transactionIdSort = id;
        item.sender = sender;
        item.receiver = receiver;
        item.type = type;
        item.amountXtu = amount;
        item.feesXtu = fee;
        item.amountInitialAsset = "0.000000000000000000";
        item.feesInitialAsset = "0.000000000000000000";
        item.unitPrice = "1.145000000000000000000000000000";
        item.recordedAtUtc = recordedAtUtc;
        item.recordDate = recordedAtUtc.substring(0, 10);
        item.recordTime = recordedAtUtc.substring(11, 19);
        item.reference = "REF-" + id.replace("ONX-", "");
        return item;
    }

    private void renderHomeHistoryRows(List<TransactionEntity> records, int count) {
        homeHistoryRows.removeAllViews();
        if (records != null) {
            for (TransactionEntity transaction : records) {
                View row = TransactionHistoryAdapter.createStandaloneRow(
                        homeHistoryRows, transaction, homeHistoryUsername,
                        item -> TransactionHistoryDetailsDialog.show(
                                HomeActivity.this, item, homeHistoryUsername));
                // Do not rely on an inherited/cached item height: every transaction card must
                // take its full measured height inside the Home NestedScrollView.
                ViewGroup.LayoutParams currentParams = row.getLayoutParams();
                if (currentParams instanceof LinearLayout.LayoutParams) {
                    LinearLayout.LayoutParams rowParams = (LinearLayout.LayoutParams) currentParams;
                    rowParams.width = ViewGroup.LayoutParams.MATCH_PARENT;
                    rowParams.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    homeHistoryRows.addView(row, rowParams);
                } else {
                    homeHistoryRows.addView(row, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                }
            }
        }
        boolean empty = records == null || records.isEmpty();
        homeHistoryTitle.setText(R.string.home_recent_transactions);
        homeHistoryEmpty.setText(R.string.home_history_empty_my_transactions);
        // Keep the "Recent transactions" section title visible even when the account is empty.
        homeHistoryHeader.setVisibility(View.VISIBLE);
        boolean hasMoreHistory = count > HOME_HISTORY_PREVIEW_LIMIT;
        homeHistorySeeAll.setVisibility(!empty && hasMoreHistory ? View.VISIBLE : View.GONE);
        homeHistorySeeAll.setEnabled(true);
        homeHistorySeeAll.setAlpha(1f);
        homeHistoryEmptyContainer.setVisibility(empty ? View.VISIBLE : View.GONE);
        homeHistoryRows.setVisibility(empty ? View.GONE : View.VISIBLE);
        homeHistoryRows.requestLayout();
        homeHistorySection.requestLayout();
    }

    private void openHistoryActivity() {
        if (!canBrowseFeatures() || navigationHandled) {
            showMessage(getString(R.string.home_auth_in_progress_back_blocked));
            return;
        }
        if (drawerLayout != null && drawerLayout.isDrawerVisible(GravityCompat.END)) {
            drawerLayout.closeDrawer(GravityCompat.END);
        }
        Intent intent = new Intent(this, HistoryActivity.class);
        String historyAccount = debugPreview ? DebugPreview.PREVIEW_USERNAME : homeHistoryUsername;
        if (historyAccount != null && !historyAccount.trim().isEmpty()) {
            intent.putExtra(HistoryActivity.EXTRA_USERNAME, historyAccount.trim());
        }
        if (debugPreview) {
            intent.putExtra(DebugPreview.EXTRA_ENABLED, true);
        }
        if (homeHistorySearchActive) {
            intent.putExtra(HistoryActivity.EXTRA_SEARCH_TERM, homeHistorySearchTerm);
            intent.putExtra(HistoryActivity.EXTRA_SEARCH_DIRECTION, homeHistorySearchDirection);
        }
        startActivity(intent);
    }

    /** Handles the Toolbar back arrow and the system back gesture through one entry point. */
    private void handleBackNavigation() {
        if (notificationPopup != null && notificationPopup.isShowing()) {
            notificationPopup.dismiss();
            return;
        }
        if (drawerLayout.isDrawerVisible(GravityCompat.END)) {
            drawerLayout.closeDrawer(GravityCompat.END);
            return;
        }
        if (!canBrowseFeatures()) {
            showMessage(getString(R.string.home_auth_in_progress_back_blocked));
            return;
        }
        backCallback.setEnabled(false);
        getOnBackPressedDispatcher().onBackPressed();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (authProgress != null) {
            requestProgressSubscription = ApiRequestProgressManager.bind(authProgress);
        }
        if (networkStatusMonitor != null) networkStatusMonitor.start();
        if (authenticated) startAccountPolling();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (networkStatusMonitor != null) networkStatusMonitor.onActivityResumed();
        if (debugPreview) loadHomeHistoryPreview();
        if (failureReturnPending && BuildConfig.DEBUG) scheduleFailureReturn();
        if (authenticated) {
            boolean forceRefresh = refreshOnNextResume;
            refreshOnNextResume = false;
            requestAccountSnapshot(forceRefresh);
            syncTransactionHistory();
            syncNotifications(false);
            if (!pendingXtuFingerprint.isEmpty()
                    && !pendingXtuFingerprint.equals(acknowledgedPendingXtuFingerprint)) {
                mainHandler.post(this::showPendingXtuSnackbar);
            }
            mainHandler.post(this::resumeDeferredHomeDialogs);
        }
    }

    @Override
    protected void onStop() {
        if (notificationPopup != null && notificationPopup.isShowing()) notificationPopup.dismiss();
        mainHandler.removeCallbacks(accountRefreshRunnable);
        mainHandler.removeCallbacks(zeroBalancePromptRunnable);
        if (authenticated && !isFinishing()) refreshOnNextResume = true;
        if (failureNavigationRunnable != null) {
            mainHandler.removeCallbacks(failureNavigationRunnable);
            failureNavigationRunnable = null;
        }
        if (networkStatusMonitor != null) networkStatusMonitor.stop();
        if (requestProgressSubscription != null) {
            requestProgressSubscription.close();
            requestProgressSubscription = null;
        }
        super.onStop();
    }

    private void renderState(SignInViewModel.UiState state) {
        if (state == null || navigationHandled) return;
        switch (state.status) {
            case IDLE:
            case REQUESTING_CHALLENGE:
            case SIGNING_IN:
                // The horizontal toolbar progress indicator is the sole sign-in status UI.
                break;
            case WAITING_FOR_SEED:
                if (!viewModel.isSeedSubmissionInProgress()) showSeedPrompt();
                break;
            case PASSWORD_CHANGE_REQUIRED:
                launchTemporaryPasswordChangeActivity();
                break;
            case PASSWORD_CHANGE_RUNNING:
                if (!passwordDialogShowing) showPasswordChangePrompt(true);
                setPasswordDialogButtonsEnabled(false);
                break;
            case PASSWORD_CHANGE_FAILED:
                int passwordErrorRes = state.messageRes != 0
                        ? state.messageRes : mapServerError(state.response);
                if (!passwordDialogShowing || passwordDialog == null || !passwordDialog.isShowing()) {
                    passwordDialogShowing = false;
                    showPasswordChangePrompt(false);
                }
                if (passwordDialog != null && passwordDialog.isShowing() && passwordDialogError != null) {
                    passwordDialogError.setText(passwordErrorRes);
                    passwordDialogError.setVisibility(View.VISIBLE);
                    setPasswordDialogButtonsEnabled(true);
                }
                break;
            case PASSWORD_CHANGED:
                returnToLogin(R.string.password_changed);
                break;
            case SUCCESS:
                authenticated = true;
                initializeHomeHistoryPreview();
                updateAccountProfile(state.response);
                updateSellerCampaignBadge(state.response);
                updatePendingXtuWarning(state.response, true);
                updateAdminAnnouncement(state.response);
                long expiresAt = state.response == null
                        ? 0L : state.response.optLong("device_session_expires_at_ms", 0L);
                if (expiresAt > System.currentTimeMillis()) {
                    String expiryLabel = DateFormat.getDateTimeInstance(
                            DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(expiresAt));
                    drawerSessionStatus.setText(getString(
                            R.string.account_session_active_until, expiryLabel));
                } else {
                    drawerSessionStatus.setText(R.string.account_session_active);
                }
                String authenticatedUsername = viewModel.getUsername();
                notificationUsername = authenticatedUsername == null ? ""
                        : authenticatedUsername.trim().toUpperCase(Locale.ROOT);
                if (notificationButton != null) {
                    notificationButton.setEnabled(true);
                    notificationButton.setAlpha(1f);
                }
                if (state.response != null) updateNotificationMarker(state.response, true);
                refreshNotificationPreview();
                startAccountPolling();
                syncTransactionHistory();
                break;
            case FAILED:
                int messageRes = state.messageRes != 0
                        ? state.messageRes : mapServerError(state.response);
                handleSignInFailure(messageRes);
                break;
            default:
                break;
        }
    }

    private void handleSignInFailure(int messageRes) {
        if (messageRes == R.string.internet_unavailable && networkStatusMonitor != null) {
            networkStatusMonitor.refresh();
        }

        // A short inspection window is deliberately debug-only. Release builds navigate back
        // immediately after an authentication failure.
        if (!BuildConfig.DEBUG) {
            returnToLogin(messageRes);
            return;
        }
        failureReturnPending = true;
        pendingFailureMessageRes = messageRes;
        scheduleFailureReturn();
    }

    private void scheduleFailureReturn() {
        if (!failureReturnPending || !BuildConfig.DEBUG || isFinishing() || isDestroyed()) return;
        if (failureNavigationRunnable != null) mainHandler.removeCallbacks(failureNavigationRunnable);
        failureNavigationRunnable = () -> {
            failureNavigationRunnable = null;
            failureReturnPending = false;
            returnToLogin(pendingFailureMessageRes);
        };
        mainHandler.postDelayed(failureNavigationRunnable, 12_000L);
    }

    private void bindDrawerMenuActions() {
        findViewById(R.id.menuChangePassword).setOnClickListener(v -> openAccountAction(
                AccountActionActivity.ACTION_PASSWORD));
        findViewById(R.id.menuChangeSeed).setOnClickListener(v -> openAccountAction(
                AccountActionActivity.ACTION_SEED));
        findViewById(R.id.menuDeleteAccount).setOnClickListener(v -> openAccountAction(
                AccountActionActivity.ACTION_DELETE));
        findViewById(R.id.menuTerms).setOnClickListener(v -> openLegalDocument("terms"));
        findViewById(R.id.menuPrivacy).setOnClickListener(v -> openLegalDocument("privacy"));
    }

    private void openAccountAction(String action) {
        if (!canBrowseFeatures() || navigationHandled) {
            showMessage(getString(R.string.home_auth_in_progress_back_blocked));
            return;
        }
        drawerLayout.closeDrawer(GravityCompat.END);
        Intent intent = new Intent(this, AccountActionActivity.class);
        intent.putExtra(AccountActionActivity.EXTRA_ACTION, action);
        DebugPreview.propagate(getIntent(), intent);
        startActivity(intent);
    }

    private void openLegalDocument(String type) {
        openLegalDocument(type, false);
    }

    private void openLegalDocument(String type, boolean requireAcceptance) {
        if (drawerLayout != null && drawerLayout.isDrawerVisible(GravityCompat.END)) {
            drawerLayout.closeDrawer(GravityCompat.END);
        }
        Intent intent = new Intent(this, LegalActivity.class);
        intent.putExtra(LegalActivity.EXTRA_DOCUMENT, type);
        if (requireAcceptance) {
            intent.putExtra(LegalActivity.EXTRA_REQUIRE_ACCEPTANCE, true);
            intent.putExtra(LegalActivity.EXTRA_USERNAME, viewModel == null ? "" : viewModel.getUsername());
            legalDocumentLauncher.launch(intent);
        } else {
            startActivity(intent);
        }
    }

    private void updateAccountProfile(JSONObject response) {
        String unavailable = getString(R.string.account_unavailable);
        if (response == null) {
            drawerFullName.setText(unavailable);
            drawerBirthdate.setText(unavailable);
            drawerNationality.setText(unavailable);
            drawerEmail.setText(unavailable);
            drawerBscAddress.setText(unavailable);
            drawerDeviceCount.setText(getString(R.string.account_device_count_model, 0, unavailable));
            return;
        }

        drawerFullName.setText(displayOrUnavailable(response.optString("full_name", ""), unavailable));
        drawerBirthdate.setText(displayOrUnavailable(response.optString("birthdate", ""), unavailable));
        drawerEmail.setText(displayOrUnavailable(response.optString("email", ""), unavailable));
        drawerBscAddress.setText(displayOrUnavailable(response.optString("wallet_address", ""), unavailable));

        String nationalityCode = response.optString("nationality", "").trim().toUpperCase(Locale.ROOT);
        String nationalityLabel = unavailable;
        if (nationalityCode.matches("[A-Z]{2}")) {
            try {
                CountryCatalog.Country country = CountryCatalog.load(this).findByCode(nationalityCode);
                if (country != null) {
                    String language = AppLocale.primaryLanguage(this);
                    nationalityLabel = country.getName(language) + " (" + nationalityCode + ")";
                } else {
                    nationalityLabel = nationalityCode;
                }
            } catch (Exception catalogError) {
                FailureLogManager.recordJavaException(getApplicationContext(),
                        "Loading the nationality label in the account drawer", catalogError);
                nationalityLabel = nationalityCode;
            }
        }
        drawerNationality.setText(nationalityLabel);

        int count = Math.max(0, Math.min(1, response.optInt("registered_device_count", 0)));
        String model = displayOrUnavailable(response.optString("current_device_model", ""), unavailable);
        drawerDeviceCount.setText(getString(R.string.account_device_count_model, count, model));
    }

    private void startAccountPolling() {
        mainHandler.removeCallbacks(accountRefreshRunnable);
        if (!authenticated || isFinishing() || isDestroyed()) return;
        requestAccountSnapshot(false);
        mainHandler.postDelayed(accountRefreshRunnable, 65_000L);
    }

    private void syncTransactionHistory() {
        if (!authenticated || viewModel == null || isFinishing() || isDestroyed()) return;
        String username = viewModel.getUsername();
        if (username == null || username.trim().isEmpty()) return;
        // Render locally cached records immediately; replace the preview when the incremental
        // sync has durably committed its page and cursor to Room.
        loadHomeHistoryPreview();
        TransactionHistoryRepository.syncLatest(getApplicationContext(), username, result -> {
            if (isFinishing() || isDestroyed()) return;
            if (result != null && result.networkUnavailable && networkStatusMonitor != null) {
                networkStatusMonitor.refresh();
                return;
            }
            if (result != null && result.success) loadHomeHistoryPreview();
        });
    }

    private void updateNotificationMarker(JSONObject response, boolean force) {
        if (response == null || !authenticated || viewModel == null) return;
        String revision = response.optString("notifications_revision",
                response.optString("latest_notification_id", latestNotificationsRevision));
        if (revision == null || !revision.matches("\\d{1,20}")) revision = latestNotificationsRevision;
        latestNotificationsRevision = revision;
        latestNotificationsUnreadCount = Math.max(0,
                response.optInt("unread_count", latestNotificationsUnreadCount));
        syncNotifications(force);
    }

    private void syncNotifications(boolean force) {
        if (!authenticated || viewModel == null || isFinishing() || isDestroyed()) return;
        String username = viewModel.getUsername();
        if (username == null || username.trim().isEmpty()) return;
        notificationUsername = username.trim().toUpperCase(Locale.ROOT);
        final String account = notificationUsername;
        // Render the local Room copy immediately; do not make the toolbar badge wait for
        // a potentially slow network request to finish.
        refreshNotificationPreview();
        NotificationRepository.syncIfChanged(getApplicationContext(), account,
                latestNotificationsRevision, latestNotificationsUnreadCount, force, result -> {
                    if (isFinishing() || isDestroyed()
                            || !account.equals(notificationUsername)) return;
                    notificationSyncOffline = result != null && result.networkUnavailable;
                    notificationSyncUnavailable = result == null
                            || result.accessRevoked
                            || (!result.success && !result.networkUnavailable);
                    if (result != null && result.networkUnavailable && networkStatusMonitor != null) {
                        networkStatusMonitor.refresh();
                    }
                    refreshNotificationPreview();
                });
    }

    private void refreshNotificationPreview() {
        if (debugPreview) {
            latestNotificationsUnreadCount = DEBUG_PREVIEW_NOTIFICATION_BADGE_COUNT;
            updateNotificationBadge(DEBUG_PREVIEW_NOTIFICATION_BADGE_COUNT);
            if (notificationPopupAdapter != null) {
                notificationPopupAdapter.update(createDebugPreviewNotifications(),
                        DEBUG_PREVIEW_NOTIFICATION_BADGE_COUNT, false);
            }
            return;
        }
        if (notificationUsername == null || notificationUsername.isEmpty()) {
            updateNotificationBadge(0);
            if (notificationPopupAdapter != null) {
                notificationPopupAdapter.update(java.util.Collections.emptyList(), 0, true);
            }
            return;
        }
        final String account = notificationUsername;
        NotificationRepository.loadRecent(getApplicationContext(), account, 5,
                (items, unreadCount, state) -> {
                    if (isFinishing() || isDestroyed()
                            || !account.equals(notificationUsername)) return;
                    updateNotificationBadge(unreadCount);
                    if (notificationPopupAdapter != null) {
                        boolean noConnection = notificationSyncOffline
                                || !ApiClient.hasValidatedInternet(getApplicationContext());
                        boolean accessUnavailable = (!authenticated && !debugPreview)
                                || (state != null && state.accessRevoked);
                        // Show the temporary-unavailable message only when no saved item can
                        // be displayed. Cached notifications remain useful without a banner.
                        boolean unavailable = accessUnavailable
                                || (items.isEmpty() && (noConnection || notificationSyncUnavailable));
                        notificationPopupAdapter.update(items, unreadCount, unavailable);
                    }
                });
    }

    static List<NotificationEntity> createDebugPreviewNotifications() {
        List<NotificationEntity> notifications = new java.util.ArrayList<>();
        notifications.add(createDebugPreviewNotification("ONX-NOT-20261223-003", "security",
                "Protection du compte", "Votre compte est actif. Vérifiez régulièrement les informations de sécurité.",
                "Account security", "Your account is active. Review your security information regularly.",
                "2026-12-23T08:30:00Z"));
        notifications.add(createDebugPreviewNotification("ONX-NOT-20261222-002", "transaction",
                "Transfert reçu", "LINA-880214 vous a envoyé 80,000000 XTU.",
                "Transfer received", "LINA-880214 sent you 80.000000 XTU.",
                "2026-12-22T14:20:00Z"));
        notifications.add(createDebugPreviewNotification("ONX-NOT-20261221-001", "remuneration",
                "Profit est actif", "Votre cycle Profit est actif. La rémunération évolue selon le prix individuel.",
                "Profit is active", "Your Profit cycle is active. Remuneration changes with your individual price.",
                "2026-12-21T10:05:00Z"));
        notifications.add(createDebugPreviewNotification("ONX-NOT-20261220-004", "deposit",
                "Recharge confirmée", "Votre recharge de 150,000000 XTU a été créditée.",
                "Deposit confirmed", "Your 150.000000 XTU deposit has been credited.",
                "2026-12-20T16:55:00Z", true));
        notifications.add(createDebugPreviewNotification("ONX-NOT-20261219-005", "withdrawal",
                "Retrait traité", "Votre demande de retrait a été traitée avec succès.",
                "Withdrawal processed", "Your withdrawal request has been processed successfully.",
                "2026-12-19T09:15:00Z", true));
        return notifications;
    }

    private static NotificationEntity createDebugPreviewNotification(String id, String category,
            String titleFr, String bodyFr, String titleEn, String bodyEn, String createdAtUtc) {
        return createDebugPreviewNotification(id, category, titleFr, bodyFr,
                titleEn, bodyEn, createdAtUtc, false);
    }

    private static NotificationEntity createDebugPreviewNotification(String id, String category,
            String titleFr, String bodyFr, String titleEn, String bodyEn, String createdAtUtc,
            boolean isRead) {
        NotificationEntity item = new NotificationEntity();
        item.username = DebugPreview.PREVIEW_USERNAME;
        item.notificationId = id;
        item.notificationIdSort = id;
        item.eventKey = "notification:" + id;
        item.category = category;
        item.reasonCode = category;
        item.titleFr = titleFr;
        item.bodyFr = bodyFr;
        item.titleEn = titleEn;
        item.bodyEn = bodyEn;
        item.payloadJson = "{\"screen\":\"home\"}";
        item.createdAtUtc = createdAtUtc;
        item.isRead = isRead;
        item.pendingReadSync = false;
        return item;
    }

    /**
     * Creates the notification badge as a real child of its FrameLayout host.
     * A child view stays inside the measured layout and is not clipped by the
     * ImageButton's ViewOverlay when the badge extends beyond the icon bounds.
     */
    private void initializeNotificationBadge() {
        if (notificationButton == null || notificationBadge != null) return;
        FrameLayout badgeHost = findViewById(R.id.notificationButtonContainer);
        if (badgeHost == null) return;
        notificationBadge = createBadgeLabel(badgeHost, 18, 18, 9f, 3,
                ContextCompat.getColor(this, R.color.notification_badge_background));
        notificationBadge.setVisibility(View.GONE);
    }

    private void updateNotificationBadge(int unreadCount) {
        if (notificationBadge == null || notificationButton == null) return;
        int count = debugPreview
                ? DEBUG_PREVIEW_NOTIFICATION_BADGE_COUNT : Math.max(0, unreadCount);
        if (count == 0) {
            notificationBadge.setText("");
            notificationBadge.setVisibility(View.GONE);
            notificationButton.setContentDescription(getString(R.string.notifications_open));
            return;
        }
        notificationBadge.setText(count > 99 ? "99+" : String.valueOf(count));
        notificationBadge.setVisibility(View.VISIBLE);
        notificationButton.setContentDescription(getString(debugPreview
                ? R.string.debug_preview_notification_badge_desc
                : R.string.notifications_badge_content_description, count));
    }

    private TextView createBadgeLabel(FrameLayout host, int minWidthDp, int heightDp,
                                      float textSizeSp, int horizontalPaddingDp, int color) {
        TextView badge = new TextView(this);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(heightDp), Gravity.TOP | Gravity.END);
        params.topMargin = dp(1);
        params.setMarginEnd(dp(1));
        badge.setLayoutParams(params);
        badge.setMinWidth(dp(minWidthDp));
        badge.setGravity(Gravity.CENTER);
        badge.setTextColor(Color.WHITE);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp);
        badge.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        badge.setIncludeFontPadding(false);
        badge.setPadding(dp(horizontalPaddingDp), 0, dp(horizontalPaddingDp), 0);
        badge.setBackground(createBadgeBackground(color, dp(heightDp) / 2f));
        badge.setElevation(dp(12));
        badge.setClickable(false);
        badge.setFocusable(false);
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        host.addView(badge);
        return badge;
    }

    private View createBadgeDot(FrameLayout host) {
        View dot = new View(this);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                dp(10), dp(10), Gravity.TOP | Gravity.END);
        params.topMargin = dp(2);
        params.setMarginEnd(dp(2));
        dot.setLayoutParams(params);
        GradientDrawable background = createBadgeBackground(Color.rgb(211, 47, 47), dp(5));
        background.setStroke(dp(1), Color.WHITE);
        dot.setBackground(background);
        dot.setElevation(dp(12));
        dot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        host.addView(dot);
        dot.setVisibility(View.GONE);
        return dot;
    }

    private GradientDrawable createBadgeBackground(int color, float cornerRadiusPx) {
        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.RECTANGLE);
        background.setColor(color);
        background.setCornerRadius(cornerRadiusPx);
        return background;
    }

    private void toggleNotificationsPopup() {
        if (notificationPopup != null && notificationPopup.isShowing()) {
            notificationPopup.dismiss();
            return;
        }
        if (notificationPopup == null) {
            notificationPopupAdapter = new NotificationPopupAdapter(this,
                    new NotificationPopupAdapter.Listener() {
                        @Override
                        public void onNotificationClick(NotificationEntity notification) {
                            if (notificationPopup != null) notificationPopup.dismiss();
                            if (debugPreview) {
                                openNotificationFromHome(notification);
                                return;
                            }
                            NotificationRepository.markRead(getApplicationContext(), notificationUsername,
                                    notification.notificationId, saved -> {
                                        if (isFinishing() || isDestroyed()) return;
                                        refreshNotificationPreview();
                                        openNotificationFromHome(notification);
                                    });
                        }

                        @Override
                        public void onSeeAllClick() {
                            openNotificationsActivity();
                        }
                    });
            notificationPopup = new ListPopupWindow(this);
            notificationPopup.setAnchorView(findViewById(R.id.homeToolbar));
            notificationPopup.setAdapter(notificationPopupAdapter);
            notificationPopup.setOnItemClickListener((parent, view, position, id) ->
                    notificationPopupAdapter.dispatchClick(position));
            notificationPopup.setOnDismissListener(() ->
                    mainHandler.post(this::resumeDeferredHomeDialogs));
            notificationPopup.setModal(true);
            notificationPopup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
            notificationPopup.setDropDownGravity(Gravity.START);
            notificationPopup.setHorizontalOffset(0);
            notificationPopup.setVerticalOffset(dp(7));
            // MATCH_PARENT makes the notification surface use the full app window width,
            // instead of a narrow card constrained to the former 440dp maximum.
            notificationPopup.setWidth(ViewGroup.LayoutParams.MATCH_PARENT);
            notificationPopup.setHeight(ViewGroup.LayoutParams.WRAP_CONTENT);
            GradientDrawable popupBackground = new GradientDrawable();
            popupBackground.setColor(MaterialColors.getColor(root,
                    com.google.android.material.R.attr.colorSurface));
            popupBackground.setCornerRadius(dp(18));
            popupBackground.setStroke(dp(1), MaterialColors.getColor(root,
                    com.google.android.material.R.attr.colorOutlineVariant));
            notificationPopup.setBackgroundDrawable(popupBackground);
        }
        refreshNotificationPreview();
        notificationPopup.show();
        // Explicitly opening the inbox is a synchronization trigger, but Room remains visible
        // immediately while the signed request runs in the background.
        if (authenticated && notificationUsername != null && !notificationUsername.isEmpty()) {
            syncNotifications(true);
        } else {
            refreshNotificationPreview();
        }
    }

    private void openNotificationsActivity() {
        if (!canBrowseFeatures() || notificationUsername.isEmpty()) {
            showMessage(getString(R.string.home_auth_in_progress_back_blocked));
            return;
        }
        if (notificationPopup != null && notificationPopup.isShowing()) notificationPopup.dismiss();
        if (drawerLayout != null && drawerLayout.isDrawerVisible(GravityCompat.END)) {
            drawerLayout.closeDrawer(GravityCompat.END);
        }
        Intent intent = new Intent(this, NotificationsActivity.class);
        DebugPreview.propagate(getIntent(), intent);
        intent.putExtra(NotificationsActivity.EXTRA_USERNAME, notificationUsername);
        intent.putExtra(NotificationsActivity.EXTRA_REVISION, latestNotificationsRevision);
        intent.putExtra(NotificationsActivity.EXTRA_UNREAD_COUNT, latestNotificationsUnreadCount);
        startActivity(intent);
    }

    private void openNotificationFromHome(NotificationEntity notification) {
        String screen = safeNotificationScreen(notification);
        switch (screen) {
            case "history":
                openHistoryActivity();
                break;
            case "seller":
                openBalanceActionFromNotification(BalanceActionActivity.ACTION_SELL);
                break;
            case "security":
                openAccountAction(AccountActionActivity.ACTION_PASSWORD);
                break;
            case "legal":
                openLegalDocument(notification.reasonCode.toLowerCase(Locale.ROOT).contains("privacy")
                        ? "privacy" : "terms");
                break;
            case "account":
                toggleAccountDrawer();
                break;
            case "notifications":
                openNotificationsActivity();
                break;
            case "home":
            default:
                if (drawerLayout != null && drawerLayout.isDrawerVisible(GravityCompat.END)) {
                    drawerLayout.closeDrawer(GravityCompat.END);
                }
                break;
        }
    }

    private String safeNotificationScreen(NotificationEntity notification) {
        String requested = "";
        try {
            JSONObject payload = notification.payloadJson == null
                    ? null : new JSONObject(notification.payloadJson);
            if (payload != null) requested = payload.optString("screen", "");
        } catch (Exception payloadError) {
            FailureLogManager.recordJavaException(getApplicationContext(),
                    "Reading a Home notification navigation payload", payloadError);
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
                    case "remuneration": return "home";
                    default: return "account";
                }
        }
    }

    private void openBalanceActionFromNotification(String action) {
        if (!canBrowseFeatures()) return;
        Intent intent = new Intent(this, BalanceActionActivity.class);
        intent.putExtra(BalanceActionActivity.EXTRA_ACTION, action);
        DebugPreview.propagate(getIntent(), intent);
        startActivity(intent);
    }

    private void requestAccountSnapshot(boolean force) {
        if (!authenticated || viewModel == null || isFinishing() || isDestroyed()) return;
        if (!force && !getLifecycle().getCurrentState().isAtLeast(
                androidx.lifecycle.Lifecycle.State.STARTED)) return;
        String language = AppLocale.primaryLanguage(this);
        viewModel.refreshAccountSnapshot("fr".equalsIgnoreCase(language) ? "fr" : "en", force);
    }

    private void renderAccountSnapshot(JSONObject response) {
        if (response == null || !authenticated || isFinishing() || isDestroyed()) return;
        renderBalances(response);
        updateSellerCampaignBadge(response);
        updatePendingXtuWarning(response, true);
        Boolean profitActive = readProfitActiveState(response);
        // When Profit is ON, show the cycle's saved base_price. Otherwise, keep
        // showing the user's current individual unit_price (including paused/capped).
        String startPrice = readFirstNonEmptyValue(response, "profit_start_price");
        if (startPrice == null) {
            startPrice = Boolean.TRUE.equals(profitActive)
                    ? readFirstNonEmptyValue(response, "base_price")
                    : readFirstNonEmptyValue(response, "unit_price");
        }
        // Current price is always the current system price, never the user's individual price.
        String currentPrice = readFirstNonEmptyValue(response,
                "profit_current_price", "global_unit_price");
        String targetPrice = readFirstNonEmptyValue(response, "profit_target_price", "target_price");
        renderProfitDetails(profitActive, startPrice, currentPrice, targetPrice);
        Boolean sellerHold = readNullableBoolean(response, "profit_cycle_restart_blocked_by_seller");
        if (sellerHold == null && sellerCampaignStateKnown) sellerHold = sellerCampaignActive;
        if (profitSellerHoldNoticeValue != null) {
            profitSellerHoldNoticeValue.setVisibility(Boolean.TRUE.equals(sellerHold) ? View.VISIBLE : View.GONE);
        }
        JSONObject profile = response.optJSONObject("account_profile");
        if (profile == null) profile = response;
        updateAccountProfile(profile);
        updateNotificationMarker(response, false);
        handleLegalDocumentUpdates(response.optJSONObject("legal_document_updates"));
        updateAdminAnnouncement(response);
    }

    /** Reads exact decimal strings from /app/user-last-stock without converting balances to double. */
    private void renderBalances(JSONObject response) {
        if (response != null) {
            String previousXtu = latestBalanceXtu;
            String previousInitialAsset = latestBalanceInitialAsset;
            String xtu = response.optString("balance_xtu", "").trim();
            if (xtu.isEmpty() || "null".equalsIgnoreCase(xtu)) {
                // Compatibility with older servers that only returned the legacy numeric msg.
                xtu = response.optString("msg", "").trim();
            }
            String initial = response.optString("balance_initial_asset", "").trim();
            if (isValidXtuBalanceAmount(xtu)) {
                latestBalanceXtu = xtu;
                hasReceivedValidXtuBalance = true;
            }
            if (!initial.isEmpty() && !"null".equalsIgnoreCase(initial)) {
                latestBalanceInitialAsset = initial;
            }

            // Keep the latest spendable XTU-free amount in memory only. It can be passed to
            // the action screen for immediate display without persisting financial data or
            // making a network request on screen entry. The OneX revalidates it at submission.
            JSONObject freeBalance = response.optJSONObject("xtu_free");
            if (freeBalance != null) {
                String available = freeBalance.optString("available", "").trim();
                if (available.matches("\\d{1,30}(?:\\.\\d{1,18})?")) {
                    latestFreeXtuBalance = available;
                }
                updateXtuFreeDepositBadge(freeBalance);
            }
            boolean balanceChanged = hasReceivedAccountBalances
                    && (!latestBalanceXtu.equals(previousXtu)
                    || !latestBalanceInitialAsset.equals(previousInitialAsset));
            hasReceivedAccountBalances = true;
            // A credited deposit or a finalized external operation can land later than the
            // initiating request. Synchronize history only when OneX reports a balance
            // change, not on every periodic /app/user-last-stock poll.
            if (balanceChanged) syncTransactionHistory();
        }
        renderBalanceValues();
        updateZeroBalancePromptState();
    }

    private boolean isValidXtuBalanceAmount(String value) {
        if (value == null || value.trim().isEmpty() || value.length() > 80) return false;
        try {
            // The legacy server field `msg` is numeric and may be serialized in exponent form.
            // BigDecimal parses that representation exactly; no double comparison is used here.
            BigDecimal amount = new BigDecimal(value.trim());
            return amount.signum() >= 0;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    private boolean isMainXtuBalanceZero() {
        if (!hasReceivedValidXtuBalance || !isValidXtuBalanceAmount(latestBalanceXtu)) return false;
        try {
            return new BigDecimal(latestBalanceXtu).compareTo(BigDecimal.ZERO) == 0;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    private void updateZeroBalancePromptState() {
        if (!authenticated || debugPreview || !hasReceivedValidXtuBalance) return;
        if (!isMainXtuBalanceZero()) {
            zeroBalancePromptPending = false;
            mainHandler.removeCallbacks(zeroBalancePromptRunnable);
            if (zeroBalancePromptDialog != null && zeroBalancePromptDialog.isShowing()) {
                zeroBalancePromptDialog.dismiss();
            }
            return;
        }
        if (zeroBalancePromptShownThisSession) return;
        zeroBalancePromptPending = true;
        scheduleZeroBalancePrompt();
    }

    private void scheduleZeroBalancePrompt() {
        if (!zeroBalancePromptPending || zeroBalancePromptShownThisSession
                || isFinishing() || isDestroyed()) return;
        mainHandler.removeCallbacks(zeroBalancePromptRunnable);
        mainHandler.postDelayed(zeroBalancePromptRunnable, 900L);
    }

    private boolean isHomeDialogQueueReady() {
        if (!authenticated || debugPreview || navigationHandled || isFinishing() || isDestroyed()
                || !getLifecycle().getCurrentState().isAtLeast(
                        androidx.lifecycle.Lifecycle.State.RESUMED)) return false;
        if (seedDialogShowing || passwordDialogShowing || legalUpdateDialogShowing) return false;
        if (hasPendingLegalDocumentUpdate() || hasPendingAdminAnnouncementToShow()) return false;
        if (transferOptionsDialog != null && transferOptionsDialog.isShowing()) return false;
        if (adminAnnouncementDialog != null && adminAnnouncementDialog.isShowing()) return false;
        if (zeroBalancePromptDialog != null && zeroBalancePromptDialog.isShowing()) return false;
        if (notificationPopup != null && notificationPopup.isShowing()) return false;
        if (drawerLayout != null && (drawerLayout.isDrawerVisible(GravityCompat.START)
                || drawerLayout.isDrawerVisible(GravityCompat.END))) return false;
        return !hasVisibleDialogFragment(getSupportFragmentManager());
    }

    private boolean hasPendingLegalDocumentUpdate() {
        if (deferredLegalDocumentUpdates == null) return false;
        for (String documentType : new String[]{"terms", "privacy"}) {
            JSONObject status = deferredLegalDocumentUpdates.optJSONObject(documentType);
            if (status == null || !status.optBoolean("updated", false)) continue;
            String version = status.optString("current_version", "").trim();
            if (version.matches("[a-f0-9]{64}")
                    && !promptedLegalVersions.contains(documentType + ":" + version)) return true;
        }
        return false;
    }

    private boolean hasPendingAdminAnnouncementToShow() {
        if (pendingAdminAnnouncement == null || !isPendingAdminAnnouncementValidNow()) return false;
        String id = pendingAdminAnnouncement.optString("announcement_id", "").trim();
        return !id.isEmpty() && !id.equals(deferredAdminAnnouncementIdThisSession)
                && !id.equals(acknowledgedAdminAnnouncementId);
    }

    private boolean hasVisibleDialogFragment(androidx.fragment.app.FragmentManager manager) {
        for (androidx.fragment.app.Fragment fragment : manager.getFragments()) {
            if (fragment instanceof androidx.fragment.app.DialogFragment) {
                android.app.Dialog dialog = ((androidx.fragment.app.DialogFragment) fragment).getDialog();
                if (dialog != null && dialog.isShowing()) return true;
            }
            if (fragment.isAdded() && hasVisibleDialogFragment(fragment.getChildFragmentManager())) {
                return true;
            }
        }
        return false;
    }

    /** Serializes HomeActivity dialogs: legal updates, admin announcements, then balance guidance. */
    private void resumeDeferredHomeDialogs() {
        if (!authenticated || debugPreview || isFinishing() || isDestroyed()
                || !getLifecycle().getCurrentState().isAtLeast(
                        androidx.lifecycle.Lifecycle.State.RESUMED)) return;
        if (notificationPopup != null && notificationPopup.isShowing()) return;
        if (drawerLayout != null && (drawerLayout.isDrawerVisible(GravityCompat.START)
                || drawerLayout.isDrawerVisible(GravityCompat.END))) return;
        if (seedDialogShowing || passwordDialogShowing || legalUpdateDialogShowing) return;
        if (transferOptionsDialog != null && transferOptionsDialog.isShowing()) return;
        if (adminAnnouncementDialog != null && adminAnnouncementDialog.isShowing()) return;
        if (zeroBalancePromptDialog != null && zeroBalancePromptDialog.isShowing()) return;
        if (hasVisibleDialogFragment(getSupportFragmentManager())) return;

        if (showNextDeferredLegalDocumentUpdate()) return;
        maybeShowPendingAdminAnnouncement();
        if (adminAnnouncementDialog != null && adminAnnouncementDialog.isShowing()) return;
        scheduleZeroBalancePrompt();
        if (zeroBalancePromptPending && !zeroBalancePromptShownThisSession) return;
        if (sellerNavigationPending && sellerCampaignStateKnown) {
            mainHandler.removeCallbacks(sellerNavigationTimeoutRunnable);
            sellerNavigationPending = false;
            openSellerCampaignPageForCurrentState();
        }
    }

    private boolean showNextDeferredLegalDocumentUpdate() {
        if (deferredLegalDocumentUpdates == null || legalUpdateDialogShowing
                || isFinishing() || isDestroyed()) return false;
        for (String documentType : new String[]{"terms", "privacy"}) {
            JSONObject status = deferredLegalDocumentUpdates.optJSONObject(documentType);
            if (status == null || !status.optBoolean("updated", false)) continue;
            String version = status.optString("current_version", "").trim();
            if (!version.matches("[a-f0-9]{64}")) continue;
            String promptKey = documentType + ":" + version;
            if (promptedLegalVersions.contains(promptKey)) continue;
            promptedLegalVersions.add(promptKey);
            legalUpdateDialogShowing = true;
            int documentTitle = "terms".equals(documentType)
                    ? R.string.terms_title : R.string.privacy_title;
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.legal_update_available_title)
                    .setMessage(getString(R.string.legal_update_available_message,
                            getString(documentTitle)))
                    .setPositiveButton(R.string.legal_review_now, (dialog, which) ->
                            openLegalDocument(documentType, true))
                    .setNegativeButton(R.string.later, (dialog, which) -> dialog.dismiss())
                    .setOnDismissListener(dialog -> {
                        legalUpdateDialogShowing = false;
                        mainHandler.post(this::resumeDeferredHomeDialogs);
                    })
                    .show();
            return true;
        }
        deferredLegalDocumentUpdates = null;
        return false;
    }

    private void maybeShowPendingZeroBalancePrompt() {
        if (!zeroBalancePromptPending || zeroBalancePromptShownThisSession
                || !isMainXtuBalanceZero()) return;
        if (hasPendingLegalDocumentUpdate() || hasPendingAdminAnnouncementToShow()) {
            mainHandler.post(this::resumeDeferredHomeDialogs);
            return;
        }
        if (!isHomeDialogQueueReady()) {
            scheduleZeroBalancePrompt();
            return;
        }
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_zero_xtu_balance, null, false);
        TextView title = dialogView.findViewById(R.id.tvZeroXtuPromptTitle);
        TextView message = dialogView.findViewById(R.id.tvZeroXtuPromptMessage);
        MaterialButton buyButton = dialogView.findViewById(R.id.btnZeroXtuPromptBuy);
        MaterialButton receiveButton = dialogView.findViewById(R.id.btnZeroXtuPromptReceive);
        MaterialButton ignoreButton = dialogView.findViewById(R.id.btnZeroXtuPromptIgnore);
        title.setText(R.string.zero_xtu_prompt_title);
        message.setText(R.string.zero_xtu_prompt_message);

        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setView(dialogView)
                .create();
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        zeroBalancePromptDialog = dialog;
        zeroBalancePromptShownThisSession = true;
        zeroBalancePromptPending = false;
        buyButton.setOnClickListener(view -> {
            dialog.dismiss();
            openBalanceActionPage(BalanceActionActivity.ACTION_DEPOSIT);
        });
        receiveButton.setOnClickListener(view -> {
            dialog.dismiss();
            // Open the account drawer so the sender can scan this user's OneX QR code
            // and read the matching username. Do not open the outgoing P2P form here.
            openAccountDrawerForReceiving();
        });
        ignoreButton.setOnClickListener(view -> dialog.dismiss());
        dialog.setOnDismissListener(ignored -> {
            if (zeroBalancePromptDialog == dialog) zeroBalancePromptDialog = null;
            mainHandler.post(this::resumeDeferredHomeDialogs);
        });
        dialog.setOnShowListener(ignored -> {
            android.view.Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawableResource(android.R.color.transparent);
                int screenWidth = getResources().getDisplayMetrics().widthPixels;
                int width = Math.max(dp(220), Math.min(screenWidth - dp(32), dp(460)));
                window.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
            }
        });
        dialog.show();
    }

    private void openAccountDrawerForReceiving() {
        if (!canBrowseFeatures() || navigationHandled || drawerLayout == null) {
            showMessage(getString(R.string.home_auth_in_progress_back_blocked));
            return;
        }
        if (viewModel != null) {
            String username = viewModel.getUsername();
            if (username != null && !username.trim().isEmpty()) {
                updateDrawerQrCode(username.trim());
            }
        }
        if (!drawerLayout.isDrawerVisible(GravityCompat.END)) {
            drawerLayout.openDrawer(GravityCompat.END);
        }
    }

    private void openBalanceActionPage(String action) {
        if (!canBrowseFeatures() || navigationHandled) {
            showMessage(getString(R.string.home_auth_in_progress_back_blocked));
            return;
        }
        Intent intent = new Intent(this, BalanceActionActivity.class);
        intent.putExtra(BalanceActionActivity.EXTRA_ACTION, action);
        DebugPreview.propagate(getIntent(), intent);
        startActivity(intent);
    }

    private void initializeSellerCampaignBadge() {
        ImageButton sellerButton = findViewById(R.id.btnSellDirect);
        FrameLayout badgeHost = findViewById(R.id.sellerButtonBadgeContainer);
        if (sellerButton == null || badgeHost == null) return;
        sellerCampaignBadge = createBadgeLabel(badgeHost, 27, 18, 8f, 4,
                ContextCompat.getColor(this, R.color.profit_unknown));
        sellerCampaignBadge.setText("?");
        sellerCampaignBadge.setVisibility(View.VISIBLE);
        sellerButton.setContentDescription(getString(R.string.home_action_seller_unknown_desc));
    }

    private void updateSellerCampaignBadge(JSONObject response) {
        Boolean stateKnownFlag = response == null
                ? Boolean.FALSE : readNullableBoolean(response, "seller_campaign_state_known");
        Boolean serverState = null;
        if (Boolean.TRUE.equals(stateKnownFlag)) {
            serverState = readNullableBoolean(response, "seller_campaign_active");
            if (serverState == null && !response.isNull("seller_campaign_unresolved")) {
                serverState = readNullableBoolean(response, "seller_campaign_unresolved");
            }
            if (serverState == null && response.has("seller_status") && !response.isNull("seller_status")) {
                Object rawStatus = response.opt("seller_status");
                Integer status = null;
                if (rawStatus instanceof Number) {
                    status = ((Number) rawStatus).intValue();
                } else if (rawStatus instanceof String) {
                    try { status = Integer.parseInt(((String) rawStatus).trim()); }
                    catch (NumberFormatException ignored) { status = null; }
                }
                if (status != null && (status == 0 || status == 1 || status == 2)) {
                    serverState = status != 0;
                }
            }
            if (serverState == null) {
                String statusText = response.optString("seller_campaign_status", "").trim();
                if ("active".equalsIgnoreCase(statusText) || "cancel_requested".equalsIgnoreCase(statusText)) {
                    serverState = Boolean.TRUE;
                } else if ("expired".equalsIgnoreCase(statusText)
                        || "cancelled".equalsIgnoreCase(statusText)
                        || "completed".equalsIgnoreCase(statusText)) {
                    serverState = Boolean.FALSE;
                }
            }
        }

        sellerCampaignStateKnown = Boolean.TRUE.equals(stateKnownFlag) && serverState != null;
        sellerCampaignActive = Boolean.TRUE.equals(serverState);
        if (sellerCampaignBadge != null) {
            String badgeText = !sellerCampaignStateKnown ? "?" : (sellerCampaignActive ? "ON" : "OFF");
            int badgeColor = !sellerCampaignStateKnown
                    ? ContextCompat.getColor(this, R.color.profit_unknown)
                    : (sellerCampaignActive ? Color.rgb(6, 118, 71) : Color.rgb(71, 84, 103));
            sellerCampaignBadge.setText(badgeText);
            sellerCampaignBadge.setBackground(createBadgeBackground(badgeColor, dp(9)));
            sellerCampaignBadge.setVisibility(View.VISIBLE);
            ImageButton sellerButton = findViewById(R.id.btnSellDirect);
            if (sellerButton != null) {
                int description = !sellerCampaignStateKnown
                        ? R.string.home_action_seller_unknown_desc
                        : (sellerCampaignActive ? R.string.home_action_seller_on_desc
                                : R.string.home_action_seller_off_desc);
                sellerButton.setContentDescription(getString(description));
            }
        }
        if (sellerNavigationPending && sellerCampaignStateKnown) {
            mainHandler.post(this::resumeDeferredHomeDialogs);
        }
    }

    private Boolean readNullableBoolean(JSONObject source, String key) {
        if (source == null || !source.has(key) || source.isNull(key)) return null;
        Object value = source.opt(key);
        if (value instanceof Boolean) return (Boolean) value;
        if (value instanceof Number) {
            double number = ((Number) value).doubleValue();
            if (number == 1d) return Boolean.TRUE;
            if (number == 0d) return Boolean.FALSE;
            return null;
        }
        if (value instanceof String) {
            String text = ((String) value).trim();
            if ("true".equalsIgnoreCase(text) || "1".equals(text)) return Boolean.TRUE;
            if ("false".equalsIgnoreCase(text) || "0".equals(text)) return Boolean.FALSE;
        }
        return null;
    }

    private Boolean readProfitActiveState(JSONObject response) {
        if (response == null) return null;
        // A confirmed active Seller campaign is an authoritative safety guard:
        // the UI must display Profit OFF even if the Profit state itself is
        // unavailable or an older server response contains stale `watching`.
        if (Boolean.TRUE.equals(readNullableBoolean(response, "seller_campaign_active"))) {
            return Boolean.FALSE;
        }
        Boolean stateKnown = readNullableBoolean(response, "profit_state_known");
        if (!Boolean.TRUE.equals(stateKnown)) return null;
        String status = response.optString("profit_status",
                response.optString("remuneration_status",
                        response.optString("accumulator_status", ""))).trim().toLowerCase(Locale.ROOT);
        if ("paused".equals(status) || "capped".equals(status) || "off".equals(status)) {
            return Boolean.FALSE;
        }
        if ("watching".equals(status) || "active".equals(status)) return Boolean.TRUE;
        Boolean active = readNullableBoolean(response, "profit_active");
        if (active == null) active = readNullableBoolean(response, "accumulator_active");
        if (active != null) return active;
        return null;
    }

    private String readFirstNonEmptyValue(JSONObject response, String... keys) {
        if (response == null || keys == null) return null;
        for (String key : keys) {
            if (key == null || !response.has(key) || response.isNull(key)) continue;
            String value = response.optString(key, "").trim();
            if (!value.isEmpty() && !"null".equalsIgnoreCase(value)) return value;
        }
        return null;
    }

    /** The Seller button opens the page matching the last server-confirmed campaign state. */
    private void openSellerCampaignPage() {
        if (!canBrowseFeatures() || navigationHandled) {
            showMessage(getString(R.string.home_auth_in_progress_back_blocked));
            return;
        }
        if (sellerCampaignStateKnown) {
            openSellerCampaignPageForCurrentState();
            return;
        }
        sellerNavigationPending = true;
        showMessage(getString(R.string.home_seller_status_loading));
        mainHandler.removeCallbacks(sellerNavigationTimeoutRunnable);
        mainHandler.postDelayed(sellerNavigationTimeoutRunnable, 36_000L);
        requestAccountSnapshot(true);
    }

    private void openSellerCampaignPageForCurrentState() {
        if (!sellerCampaignStateKnown || !canBrowseFeatures() || navigationHandled) return;
        String action = sellerCampaignActive
                ? BalanceActionActivity.ACTION_SELL_CANCEL
                : BalanceActionActivity.ACTION_SELL;
        openBalanceActionPage(action);
    }

    private void renderBalanceValues() {
        if (balanceXtuValue == null || balanceInitialAssetValue == null
                || balanceVisibilityButton == null) return;
        if (balancesVisible) {
            balanceXtuValue.setText(formatBalance(latestBalanceXtu));
            balanceInitialAssetValue.setText(formatBalance(latestBalanceInitialAsset));
            balanceVisibilityButton.setImageResource(R.drawable.ic_visibility);
            balanceVisibilityButton.setContentDescription(getString(R.string.balance_hide));
        } else {
            String masked = "••••••••";
            balanceXtuValue.setText(masked);
            balanceInitialAssetValue.setText(masked);
            balanceVisibilityButton.setImageResource(R.drawable.ic_visibility_off);
            balanceVisibilityButton.setContentDescription(getString(R.string.balance_show));
        }
        fitBalanceTexts();
    }

    /**
     * Balances use the largest possible left-aligned single-line text size.
     * Very long values shrink to a readable minimum; the HorizontalScrollView handles overflow.
     */
    private void fitBalanceTexts() {
        if (balanceXtuScroll == null || balanceInitialAssetScroll == null) return;
        balanceXtuScroll.post(() -> fitBalanceText(balanceXtuValue, balanceXtuScroll, 32f, 16f));
        balanceInitialAssetScroll.post(() ->
                fitBalanceText(balanceInitialAssetValue, balanceInitialAssetScroll, 20f, 12f));
    }

    private void fitBalanceText(TextView view, HorizontalScrollView holder, float maxSp, float minSp) {
        if (view == null || holder == null) return;
        int available = holder.getWidth() - holder.getPaddingLeft() - holder.getPaddingRight()
                - view.getPaddingLeft() - view.getPaddingRight();
        if (available <= 0) return;
        CharSequence text = view.getText();
        float size = maxSp;
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        while (size > minSp && view.getPaint().measureText(text, 0, text.length()) > available) {
            size -= 1f;
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        }
        holder.scrollTo(0, 0);
    }

    // ---- Action buttons below the balances ----

    private void bindBalanceActions() {
        int[] actionIds = {
                R.id.btnRecharge,        // Top up
                R.id.btnTransfer,        // Transfer
                R.id.btnSellDirect,      // Open the page matching the Seller campaign state
                R.id.btnWithdrawToWallet // Withdraw to the wallet
        };
        for (int id : actionIds) {
            findViewById(id).setOnClickListener(v -> onBalanceActionClicked(v.getId()));
        }
    }

    /** Opens the dedicated financial FragmentActivity without probing the network on entry. */
    private void onBalanceActionClicked(int actionId) {
        if (!canBrowseFeatures() || navigationHandled) {
            showMessage(getString(R.string.home_auth_in_progress_back_blocked));
            return;
        }
        final String action;
        if (actionId == R.id.btnRecharge) {
            action = BalanceActionActivity.ACTION_DEPOSIT;
        } else if (actionId == R.id.btnTransfer) {
            showTransferOptionsDialog();
            return;
        } else if (actionId == R.id.btnSellDirect) {
            openSellerCampaignPage();
            return;
        } else if (actionId == R.id.btnWithdrawToWallet) {
            action = BalanceActionActivity.ACTION_WITHDRAW;
        } else {
            return;
        }
        openBalanceActionPage(action);
    }

    private void initializeXtuFreeDepositBadge() {
        ImageButton transferButton = findViewById(R.id.btnTransfer);
        FrameLayout badgeHost = findViewById(R.id.transferButtonBadgeContainer);
        if (transferButton == null || badgeHost == null) return;
        xtuFreeDepositBadge = createBadgeDot(badgeHost);
    }

    private void updateXtuFreeDepositBadge(JSONObject freeBalance) {
        if (freeBalance == null || !authenticated || debugPreview || xtuFreeDepositBadge == null) return;
        String latestId = freeBalance.optString("latest_deposit_credit_id", "0").trim();
        if (!latestId.matches("\\d{1,20}")) latestId = "0";
        latestXtuFreeDepositCreditId = latestId;
        acknowledgedXtuFreeDepositCreditId = freeBalance.optString(
                "seen_deposit_credit_id", acknowledgedXtuFreeDepositCreditId).trim();
        if (!acknowledgedXtuFreeDepositCreditId.matches("\\d{1,20}")) {
            acknowledgedXtuFreeDepositCreditId = "0";
        }
        boolean unseen = freeBalance.optBoolean("has_unseen_deposit", false)
                && compareNumericIds(latestId, acknowledgedXtuFreeDepositCreditId) > 0;
        xtuFreeDepositBadge.setVisibility(unseen ? View.VISIBLE : View.GONE);
        ImageButton transferButton = findViewById(R.id.btnTransfer);
        if (transferButton != null) {
            transferButton.setContentDescription(getString(unseen
                    ? R.string.home_transfer_new_deposit_content_description
                    : R.string.home_action_transfer_desc));
        }
        updateTransferDialogBalanceText();
        // If the balance was revealed before this fresh snapshot arrived, acknowledge the
        // now-known latest confirmed deposit as part of that same user consultation.
        if (transferDialogBalanceVisible) acknowledgeLatestXtuFreeDeposit();
    }

    private void acknowledgeLatestXtuFreeDeposit() {
        if (!transferDialogBalanceVisible || latestFreeXtuBalance == null
                || !latestFreeXtuBalance.matches("\\d{1,30}(?:\\.\\d{1,18})?")
                || latestXtuFreeDepositCreditId == null
                || !latestXtuFreeDepositCreditId.matches("\\d{1,20}")
                || "0".equals(latestXtuFreeDepositCreditId)
                || !authenticated || debugPreview || viewModel == null) return;
        String username = viewModel.getUsername();
        if (username == null || username.trim().isEmpty()) return;
        final String requestedCreditId = latestXtuFreeDepositCreditId;
        if (requestedCreditId.equals(xtuFreeDepositAckInProgressId)
                || compareNumericIds(requestedCreditId, acknowledgedXtuFreeDepositCreditId) <= 0) return;
        xtuFreeDepositAckInProgressId = requestedCreditId;
        ioExecutor.execute(() -> {
            JSONObject response = null;
            Exception requestError = null;
            try {
                OneXDeviceAuth deviceAuth = new OneXDeviceAuth(getApplication(), username);
                String token = deviceAuth.loadSessionToken();
                if (token == null || token.isEmpty()) {
                    throw new IllegalStateException("The signed OneX session is unavailable.");
                }
                JSONObject payload = new JSONObject()
                        .put("user", username)
                        .put("pswd", "")
                        .put("tkn", token)
                        .put("session_only", true)
                        .put("latest_deposit_credit_id", requestedCreditId);
                response = ApiClient.postProtectedWithTimeout("/app/xtu-free-deposit-seen",
                        payload, deviceAuth, token, 15_000);
                if (response == null || !"ok".equalsIgnoreCase(response.optString("status", ""))) {
                    throw new IllegalStateException(response == null
                            ? "Empty XTU-Free deposit acknowledgement response."
                            : response.optString("xtu_free_deposit", "XTU-Free deposit acknowledgement failed."));
                }
            } catch (Exception error) {
                requestError = error;
            }
            final JSONObject finalResponse = response;
            final Exception finalError = requestError;
            runOnUiThread(() -> {
                if (requestedCreditId.equals(xtuFreeDepositAckInProgressId)) {
                    xtuFreeDepositAckInProgressId = "";
                }
                if (isFinishing() || isDestroyed()) return;
                if (finalError != null) {
                    FailureLogManager.recordRequestException(getApplicationContext(),
                            "/app/xtu-free-deposit-seen", finalError);
                    return;
                }
                acknowledgedXtuFreeDepositCreditId = finalResponse.optString(
                        "seen_credit_id", requestedCreditId).trim();
                if (!acknowledgedXtuFreeDepositCreditId.matches("\\d{1,20}")) {
                    acknowledgedXtuFreeDepositCreditId = requestedCreditId;
                }
                String latestId = finalResponse.optString(
                        "latest_deposit_credit_id", latestXtuFreeDepositCreditId).trim();
                if (latestId.matches("\\d{1,20}")) latestXtuFreeDepositCreditId = latestId;
                boolean stillUnseen = finalResponse.optBoolean("has_unseen_deposit", false)
                        && compareNumericIds(latestXtuFreeDepositCreditId,
                        acknowledgedXtuFreeDepositCreditId) > 0;
                if (xtuFreeDepositBadge != null) {
                    xtuFreeDepositBadge.setVisibility(stillUnseen ? View.VISIBLE : View.GONE);
                }
                ImageButton transferButton = findViewById(R.id.btnTransfer);
                if (transferButton != null) {
                    transferButton.setContentDescription(getString(stillUnseen
                            ? R.string.home_transfer_new_deposit_content_description
                            : R.string.home_action_transfer_desc));
                }
            });
        });
    }

    private int compareNumericIds(String left, String right) {
        String a = left == null || !left.matches("\\d{1,20}") ? "0" : left;
        String b = right == null || !right.matches("\\d{1,20}") ? "0" : right;
        if (a.length() != b.length()) return Integer.compare(a.length(), b.length());
        return a.compareTo(b);
    }

    private void showTransferOptionsDialog() {
        if (!canBrowseFeatures() || navigationHandled || isFinishing() || isDestroyed()) return;
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_transfer_options, null, false);
        transferDialogBalanceText = dialogView.findViewById(R.id.tvTransferDialogFreeBalance);
        transferDialogVisibilityButton = dialogView.findViewById(R.id.btnTransferDialogToggleBalance);
        com.google.android.material.button.MaterialButton p2pButton =
                dialogView.findViewById(R.id.btnTransferDialogP2p);
        com.google.android.material.button.MaterialButton disbursementButton =
                dialogView.findViewById(R.id.btnTransferDialogDisbursement);
        transferDialogBalanceVisible = false;
        updateTransferDialogBalanceText();
        transferDialogVisibilityButton.setImageResource(R.drawable.ic_visibility_off);
        transferDialogVisibilityButton.setContentDescription(getString(R.string.balance_show));
        transferDialogVisibilityButton.setOnClickListener(view -> {
            transferDialogBalanceVisible = !transferDialogBalanceVisible;
            transferDialogVisibilityButton.setImageResource(transferDialogBalanceVisible
                    ? R.drawable.ic_visibility : R.drawable.ic_visibility_off);
            transferDialogVisibilityButton.setContentDescription(getString(
                    transferDialogBalanceVisible ? R.string.balance_hide : R.string.balance_show));
            updateTransferDialogBalanceText();
            if (transferDialogBalanceVisible) acknowledgeLatestXtuFreeDeposit();
        });

        ImageButton closeButton = dialogView.findViewById(R.id.btnTransferDialogClose);

        transferOptionsDialog = new MaterialAlertDialogBuilder(this)
                .setView(dialogView)
                .create();
        transferOptionsDialog.setCancelable(true);
        transferOptionsDialog.setCanceledOnTouchOutside(false);
        closeButton.setOnClickListener(view -> transferOptionsDialog.dismiss());
        p2pButton.setOnClickListener(view -> {
            if (transferOptionsDialog != null) transferOptionsDialog.dismiss();
            openTransferPage(BalanceActionActivity.TRANSFER_MODE_P2P);
        });
        disbursementButton.setOnClickListener(view -> {
            if (transferOptionsDialog != null) transferOptionsDialog.dismiss();
            openTransferPage(BalanceActionActivity.TRANSFER_MODE_SYSTEM_DISBURSEMENT);
        });
        transferOptionsDialog.setOnDismissListener(dialog -> {
            transferDialogBalanceText = null;
            transferDialogVisibilityButton = null;
            transferDialogBalanceVisible = false;
            mainHandler.post(this::resumeDeferredHomeDialogs);
        });
        transferOptionsDialog.setOnShowListener(dialog -> {
            android.view.Window window = transferOptionsDialog.getWindow();
            if (window != null) {
                GradientDrawable background = new GradientDrawable();
                background.setColor(MaterialColors.getColor(this,
                        com.google.android.material.R.attr.colorSurface, Color.WHITE));
                background.setCornerRadius(dp(24));
                background.setStroke(dp(1), MaterialColors.getColor(this,
                        com.google.android.material.R.attr.colorOutlineVariant, Color.GRAY));
                window.setBackgroundDrawable(background);
                int width = Math.min(getResources().getDisplayMetrics().widthPixels - dp(40), dp(440));
                window.setLayout(Math.max(dp(280), width), WindowManager.LayoutParams.WRAP_CONTENT);
            }
        });
        transferOptionsDialog.show();
        requestAccountSnapshot(true);
    }

    private void updateTransferDialogBalanceText() {
        if (transferDialogBalanceText == null) return;
        if (!transferDialogBalanceVisible) {
            transferDialogBalanceText.setText(R.string.home_transfer_free_balance_masked);
            return;
        }
        if (latestFreeXtuBalance == null || !latestFreeXtuBalance.matches("\\d{1,30}(?:\\.\\d{1,18})?")) {
            transferDialogBalanceText.setText(R.string.home_transfer_free_balance_unavailable);
        } else {
            transferDialogBalanceText.setText(getString(R.string.home_transfer_free_balance_visible,
                    formatBalance(latestFreeXtuBalance)));
        }
    }

    private void openTransferPage(String mode) {
        if (!canBrowseFeatures() || navigationHandled) return;
        Intent intent = new Intent(this, BalanceActionActivity.class);
        intent.putExtra(BalanceActionActivity.EXTRA_ACTION, BalanceActionActivity.ACTION_TRANSFER);
        intent.putExtra(BalanceActionActivity.EXTRA_TRANSFER_MODE, mode);
        DebugPreview.propagate(getIntent(), intent);
        startActivity(intent);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private String formatBalance(String rawValue) {
        if (rawValue == null || rawValue.trim().isEmpty()) {
            return "0";
        }
        try {
            BigDecimal amount = new BigDecimal(rawValue.trim());
            if (amount.signum() < 0) return "0";
            Locale locale = AppLocale.primaryLocale(this);
            NumberFormat formatter = NumberFormat.getNumberInstance(locale);
            formatter.setGroupingUsed(true);
            formatter.setMinimumFractionDigits(0);
            int fractionDigits = Math.max(0, amount.stripTrailingZeros().scale());
            formatter.setMaximumFractionDigits(Math.min(340, fractionDigits));
            formatter.setRoundingMode(RoundingMode.DOWN);
            return formatter.format(amount);
        } catch (NumberFormatException error) {
            FailureLogManager.recordJavaException(getApplicationContext(),
                    "Formatting a OneX balance returned by the system", error);
            return "0";
        }
    }

    private void renderProfitDetails(@Nullable Boolean active, String startPrice, String currentPrice,
                                     String targetPrice) {
        if (profitStateValue != null) {
            int stateText = active == null ? R.string.profit_unknown
                    : (active ? R.string.profit_on : R.string.profit_off);
            int stateColor = active == null ? R.color.profit_unknown
                    : (active ? R.color.profit_on : R.color.profit_off);
            profitStateValue.setText(stateText);
            profitStateValue.setTextColor(ContextCompat.getColor(this, stateColor));
        }
        if (profitStartPriceValue != null) {
            profitStartPriceValue.setText(formatProfitPrice(startPrice));
        }
        if (profitCurrentPriceValue != null) {
            profitCurrentPriceValue.setText(formatProfitPrice(currentPrice));
        }
        if (profitTargetPriceValue != null) {
            // Keep the actual server target visible after Profit stops; missing data stays unknown.
            profitTargetPriceValue.setText(formatProfitPrice(targetPrice));
        }
    }

    private String formatProfitPrice(String value) {
        if (value == null) return "—";
        String normalized = value.trim();
        if (normalized.isEmpty() || "null".equalsIgnoreCase(normalized) || "—".equals(normalized)) return "—";
        try {
            BigDecimal amount = new BigDecimal(normalized);
            if (amount.signum() < 0) return "—";
            return formatBalance(normalized);
        } catch (NumberFormatException ignored) {
            return "—";
        }
    }

    private void updateAdminAnnouncement(JSONObject response) {
        if (response == null) return;
        JSONObject announcement = response.optJSONObject("admin_announcement");
        if (announcement == null) {
            if (adminAnnouncementDialog == null || !adminAnnouncementDialog.isShowing()) {
                pendingAdminAnnouncement = null;
                pendingAdminAnnouncementReceivedElapsedRealtimeMs = 0L;
            }
            return;
        }
        String id = announcement.optString("announcement_id", "").trim();
        String title = announcement.optString("title", "").trim();
        String html = announcement.optString("html", "").trim();
        long publishedAtMs = announcement.optLong("published_at_ms", 0L);
        long expiresAtMs = announcement.optLong("expires_at_ms", 0L);
        long serverNowMs = announcement.optLong("server_now_ms", 0L);
        if (!id.matches("[1-9][0-9]{0,19}") || title.isEmpty() || html.isEmpty()
                || publishedAtMs <= 0L || expiresAtMs <= publishedAtMs
                || serverNowMs <= 0L || expiresAtMs <= serverNowMs) {
            FailureLogManager.recordServerFailure(getApplicationContext(),
                    "/app/signin or /app/user-last-stock", "The administrative announcement payload was incomplete or expired.");
            if (adminAnnouncementDialog == null || !adminAnnouncementDialog.isShowing()) {
                pendingAdminAnnouncement = null;
                pendingAdminAnnouncementReceivedElapsedRealtimeMs = 0L;
            }
            return;
        }
        if (viewModel != null && viewModel.wasAdminAnnouncementAcknowledged(id)) {
            pendingAdminAnnouncement = null;
            pendingAdminAnnouncementReceivedElapsedRealtimeMs = 0L;
            acknowledgedAdminAnnouncementId = id;
            return;
        }
        pendingAdminAnnouncement = announcement;
        pendingAdminAnnouncementReceivedElapsedRealtimeMs = SystemClock.elapsedRealtime();
        maybeShowPendingAdminAnnouncement();
    }

    private boolean isPendingAdminAnnouncementValidNow() {
        if (pendingAdminAnnouncement == null || pendingAdminAnnouncementReceivedElapsedRealtimeMs <= 0L) {
            return false;
        }
        long expiresAtMs = pendingAdminAnnouncement.optLong("expires_at_ms", 0L);
        long serverNowMs = pendingAdminAnnouncement.optLong("server_now_ms", 0L);
        long elapsedSinceResponse = Math.max(0L,
                SystemClock.elapsedRealtime() - pendingAdminAnnouncementReceivedElapsedRealtimeMs);
        return expiresAtMs > 0L && serverNowMs > 0L
                && expiresAtMs > serverNowMs + elapsedSinceResponse;
    }

    private void maybeShowPendingAdminAnnouncement() {
        if (pendingAdminAnnouncement == null || !authenticated || viewModel == null
                || isFinishing() || isDestroyed() || adminAnnouncementDialog != null
                || legalUpdateDialogShowing || seedDialogShowing || passwordDialogShowing
                || (transferOptionsDialog != null && transferOptionsDialog.isShowing())
                || (zeroBalancePromptDialog != null && zeroBalancePromptDialog.isShowing())
                || (notificationPopup != null && notificationPopup.isShowing())
                || (drawerLayout != null && (drawerLayout.isDrawerVisible(GravityCompat.START)
                    || drawerLayout.isDrawerVisible(GravityCompat.END)))
                || hasVisibleDialogFragment(getSupportFragmentManager())
                || !getLifecycle().getCurrentState().isAtLeast(
                        androidx.lifecycle.Lifecycle.State.RESUMED)) return;

        if (!isPendingAdminAnnouncementValidNow()) {
            pendingAdminAnnouncement = null;
            pendingAdminAnnouncementReceivedElapsedRealtimeMs = 0L;
            return;
        }
        String id = pendingAdminAnnouncement.optString("announcement_id", "");
        if (id.isEmpty() || id.equals(deferredAdminAnnouncementIdThisSession)
                || id.equals(acknowledgedAdminAnnouncementId)) return;

        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_admin_announcement, null, false);
        TextView titleView = dialogView.findViewById(R.id.tvAdminAnnouncementTitle);
        TextView publishedAtView = dialogView.findViewById(R.id.tvAdminAnnouncementPublishedAt);
        TextView bodyView = dialogView.findViewById(R.id.tvAdminAnnouncementBody);
        MaterialButton laterButton = dialogView.findViewById(R.id.btnAdminAnnouncementLater);
        MaterialButton acknowledgeButton = dialogView.findViewById(R.id.btnAdminAnnouncementAcknowledge);

        titleView.setText(pendingAdminAnnouncement.optString("title", ""));
        long publishedAtMs = pendingAdminAnnouncement.optLong("published_at_ms", 0L);
        if (publishedAtMs > 0L) {
            String formattedPublishedAt = TransactionHistoryAdapter.formatDate(this, publishedAtMs);
            publishedAtView.setText(getString(R.string.admin_announcement_published_at, formattedPublishedAt));
            publishedAtView.setVisibility(View.VISIBLE);
        } else {
            publishedAtView.setVisibility(View.GONE);
        }
        String safeHtml = pendingAdminAnnouncement.optString("html", "");
        bodyView.setText(HtmlCompat.fromHtml(safeHtml, HtmlCompat.FROM_HTML_MODE_COMPACT));

        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setView(dialogView)
                .create();
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);
        adminAnnouncementDialog = dialog;
        laterButton.setOnClickListener(view -> {
            deferredAdminAnnouncementIdThisSession = id;
            dialog.dismiss();
        });
        acknowledgeButton.setOnClickListener(view -> {
            if (!acknowledgeButton.isEnabled() || viewModel == null) return;
            laterButton.setEnabled(false);
            acknowledgeButton.setEnabled(false);
            if (!isPendingAdminAnnouncementValidNow()) {
                pendingAdminAnnouncement = null;
                pendingAdminAnnouncementReceivedElapsedRealtimeMs = 0L;
                dialog.dismiss();
                if (viewModel != null) {
                    viewModel.refreshAccountSnapshot(AppLocale.primaryLanguage(this), true);
                }
                return;
            }
            viewModel.acknowledgeAdminAnnouncement(id, (acknowledged, networkUnavailable, noLongerAvailable) -> {
                if (isFinishing() || isDestroyed() || adminAnnouncementDialog != dialog || !dialog.isShowing()) return;
                if (noLongerAvailable) {
                    pendingAdminAnnouncement = null;
                    pendingAdminAnnouncementReceivedElapsedRealtimeMs = 0L;
                    dialog.dismiss();
                    if (viewModel != null) {
                        viewModel.refreshAccountSnapshot(AppLocale.primaryLanguage(this), true);
                    }
                    return;
                }
                if (acknowledged) {
                    acknowledgedAdminAnnouncementId = id;
                    if (pendingAdminAnnouncement != null && id.equals(
                            pendingAdminAnnouncement.optString("announcement_id", ""))) {
                        pendingAdminAnnouncement = null;
                        pendingAdminAnnouncementReceivedElapsedRealtimeMs = 0L;
                    }
                    dialog.dismiss();
                } else {
                    laterButton.setEnabled(true);
                    acknowledgeButton.setEnabled(true);
                    showMessage(getString(networkUnavailable
                            ? R.string.internet_unavailable : R.string.admin_announcement_ack_failed));
                }
            });
        });
        dialog.setOnDismissListener(ignored -> {
            if (adminAnnouncementDialog == dialog) adminAnnouncementDialog = null;
            mainHandler.post(this::resumeDeferredHomeDialogs);
        });
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            int width = Math.max(dp(280), getResources().getDisplayMetrics().widthPixels - dp(32));
            dialog.getWindow().setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    /**
     * Reads OneX's pending XTU recharge summary. OneX remains authoritative; this
     * method only renders the pending information and never starts or repeats a deposit.
     */
    private void updatePendingXtuWarning(JSONObject response, boolean notifyWhenChanged) {
        if (response == null || pendingXtuWarningButton == null) return;
        JSONObject summary = response.optJSONObject("pending_xtu_recharge");
        if (summary == null || !summary.optBoolean("available", false)) return;

        JSONArray batches = summary.optJSONArray("batches");
        boolean hasPending = summary.optBoolean("has_pending", false);
        if (batches != null && batches.length() > 0) hasPending = true;
        String total = summary.optString("total_pending_amount", "0");
        try {
            hasPending = hasPending || new BigDecimal(total).compareTo(BigDecimal.ZERO) > 0;
        } catch (NumberFormatException malformedAmount) {
            FailureLogManager.recordJavaException(getApplicationContext(),
                    "Reading the pending XTU recharge total", malformedAmount);
            // The server-provided has_pending flag remains authoritative.
        }

        if (!hasPending) {
            pendingXtuWarningButton.setVisibility(View.GONE);
            if (pendingXtuSnackbar != null) {
                pendingXtuSnackbar.dismiss();
                pendingXtuSnackbar = null;
            }
            pendingXtuAlertMessage = "";
            pendingXtuFingerprint = "";
            acknowledgedPendingXtuFingerprint = "";
            return;
        }

        pendingXtuWarningButton.setVisibility(View.VISIBLE);
        StringBuilder fingerprintBuilder = new StringBuilder(total);
        if (batches != null) {
            for (int i = 0; i < batches.length(); i++) {
                JSONObject batch = batches.optJSONObject(i);
                if (batch != null) {
                    // Exclude remaining_ms/expiry countdown fields: they change on every poll
                    // and must not cause the persistent alert to reopen every 65 seconds.
                    fingerprintBuilder.append('|')
                            .append(batch.optString("batch_id", ""))
                            .append(':').append(batch.optString("pending_amount", ""))
                            .append(':').append(batch.optString("status", ""))
                            .append(':').append(batch.optString("reason", ""))
                            .append(':').append(batch.optString("minimum_remaining", ""))
                            .append(':').append(batch.optJSONArray("reason_codes"));
                }
            }
        }
        String newFingerprint = fingerprintBuilder.toString();
        boolean changed = !newFingerprint.equals(pendingXtuFingerprint);
        if (changed) {
            pendingXtuFingerprint = newFingerprint;
            acknowledgedPendingXtuFingerprint = "";
            if (pendingXtuSnackbar != null) {
                pendingXtuSnackbar.dismiss();
                pendingXtuSnackbar = null;
            }
        }
        pendingXtuAlertMessage = buildPendingXtuAlertMessage(total, batches, summary);
        if (notifyWhenChanged && changed
                && !pendingXtuFingerprint.equals(acknowledgedPendingXtuFingerprint)) {
            showPendingXtuSnackbar();
        }
    }

    private String buildPendingXtuAlertMessage(String total, JSONArray batches, JSONObject summary) {
        String displayAmount = formatBalance(total);
        String reasonMessage = getString(R.string.pending_xtu_reason_generic);
        String requiredMore = "";
        if (batches != null) {
            for (int i = 0; i < batches.length(); i++) {
                JSONObject batch = batches.optJSONObject(i);
                if (batch == null) continue;
                JSONArray codes = batch.optJSONArray("reason_codes");
                if (codes == null || codes.length() == 0) {
                    String single = batch.optString("reason", "");
                    if (!single.isEmpty()) {
                        String[] reasonParts = single.split(";");
                        String primaryCode = reasonParts.length == 0 ? "" : reasonParts[0].trim();
                        reasonMessage = localizedPendingReason(primaryCode);
                        // Ask for an additional transfer only when the primary OneX reason
                        // is the unmet minimum. A secondary minimum code must not override a
                        // scanner, account, reserve or service hold.
                        if ("minimum_not_reached".equals(primaryCode)) {
                            requiredMore = formatBalance(batch.optString("minimum_remaining", "0"));
                        }
                    }
                } else {
                    // The first reason is the primary blocking reason emitted by OneX.
                    String primaryCode = codes.optString(0, "").trim();
                    reasonMessage = localizedPendingReason(primaryCode);
                    if (reasonMessage.equals(getString(R.string.pending_xtu_reason_generic))) {
                        JSONArray serverReasonTexts = batch.optJSONArray("reason_texts");
                        if (serverReasonTexts != null && serverReasonTexts.length() > 0) {
                            String serverText = serverReasonTexts.optString(0, "");
                            if (!serverText.trim().isEmpty()) reasonMessage = serverText;
                        }
                    }
                    if ("minimum_not_reached".equals(primaryCode)) {
                        requiredMore = formatBalance(batch.optString("minimum_remaining", "0"));
                    }
                }
                break;
            }
        }
        if (!requiredMore.isEmpty() && !"0".equals(requiredMore)) {
            String minimumAmount = formatBalance(summary.optString("minimum_amount", "20"));
            reasonMessage = getString(R.string.pending_xtu_reason_minimum,
                    requiredMore, minimumAmount);
        }
        return getString(R.string.pending_xtu_alert_message, displayAmount, reasonMessage);
    }

    private String localizedPendingReason(String code) {
        if (code == null) return getString(R.string.pending_xtu_reason_generic);
        String[] parts = code.split("[;,]");
        for (String rawPart : parts) {
            switch (rawPart.trim()) {
                case "minimum_not_reached": return getString(R.string.pending_xtu_reason_minimum_generic);
                case "maximum_user_balance": return getString(R.string.pending_xtu_reason_capacity);
                case "system_funding_cooldown": return getString(R.string.pending_xtu_reason_cooldown);
                case "manual_deposit_suspended": return getString(R.string.pending_xtu_reason_suspended);
                case "payment_service_unavailable": return getString(R.string.pending_xtu_reason_service);
                case "account_deactivated": return getString(R.string.pending_xtu_reason_deactivated);
                case "account_unavailable": return getString(R.string.pending_xtu_reason_account);
                case "system_reserve": return getString(R.string.pending_xtu_reason_reserve);
                case "previous_batch_unresolved": return getString(R.string.pending_xtu_reason_previous_batch);
                case "received_after_global_disbursement_cutoff": return getString(R.string.pending_xtu_reason_cutoff);
                case "disbursement_pending": return getString(R.string.pending_xtu_reason_disbursement);
                case "scanner_reconciliation_review": return getString(R.string.pending_xtu_reason_scanner);
                case "first_credit_tranche_completed":
                case "remaining_credit_pending": return getString(R.string.pending_xtu_reason_tranche);
                default: break;
            }
        }
        return getString(R.string.pending_xtu_reason_generic);
    }

    private void showPendingXtuSnackbar() {
        if (!authenticated || isFinishing() || isDestroyed() || root == null
                || pendingXtuAlertMessage.isEmpty()) return;
        if (pendingXtuSnackbar != null && pendingXtuSnackbar.isShown()) return;
        Snackbar snackbar = Snackbar.make(root, pendingXtuAlertMessage, Snackbar.LENGTH_INDEFINITE);
        snackbar.setAction(R.string.pending_xtu_alert_ok, view -> {
            acknowledgedPendingXtuFingerprint = pendingXtuFingerprint;
            snackbar.dismiss();
        });
        snackbar.setBackgroundTintList(ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.pending_alert_background)));
        View snackbarView = snackbar.getView();
        snackbarView.setElevation(dp(12));
        TextView messageView = snackbarView.findViewById(com.google.android.material.R.id.snackbar_text);
        if (messageView != null) {
            messageView.setTextColor(ContextCompat.getColor(this, R.color.pending_alert_text));
            messageView.setMaxLines(6);
            messageView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        }
        TextView actionView = snackbarView.findViewById(com.google.android.material.R.id.snackbar_action);
        if (actionView != null) {
            actionView.setTextColor(ContextCompat.getColor(this, R.color.pending_alert_action));
            actionView.setAllCaps(false);
            actionView.setTypeface(actionView.getTypeface(), android.graphics.Typeface.BOLD);
        }
        snackbar.addCallback(new Snackbar.Callback() {
            @Override public void onDismissed(Snackbar transientBottomBar, int event) {
                if (pendingXtuSnackbar == snackbar) pendingXtuSnackbar = null;
            }
        });
        pendingXtuSnackbar = snackbar;
        snackbar.show();
    }

    private void handleLegalDocumentUpdates(JSONObject updates) {
        if (updates != null && !isFinishing() && !isDestroyed()) {
            try {
                deferredLegalDocumentUpdates = new JSONObject(updates.toString());
            } catch (org.json.JSONException error) {
                FailureLogManager.recordJavaException(getApplicationContext(),
                        "Copying pending legal document update status", error);
            }
        }
        mainHandler.post(this::resumeDeferredHomeDialogs);
    }

    private void launchTemporaryPasswordChangeActivity() {
        if (forcedPasswordActivityLaunched || isFinishing() || isDestroyed()) return;
        forcedPasswordActivityLaunched = true;
        Intent intent = new Intent(this, AccountActionActivity.class);
        intent.putExtra(AccountActionActivity.EXTRA_ACTION, AccountActionActivity.ACTION_TEMP_PASSWORD);
        startActivity(intent);
        // The forced change flow must not leave the authenticated HomeActivity behind the form.
        finish();
    }

    private String displayOrUnavailable(String value, String fallback) {
        if (value == null) return fallback;
        String normalized = value.trim();
        return normalized.isEmpty() || "null".equalsIgnoreCase(normalized) ? fallback : normalized;
    }

    private static final String QR_PLACEHOLDER = "XUSER-000000";

    private void updateDrawerQrCode(String username) {
        if (drawerQrCode == null || drawerQrUsername == null) return;
        boolean knownUsername = username != null && !username.trim().isEmpty()
                && !QR_PLACEHOLDER.equals(username.trim());
        String qrValue = username == null || username.trim().isEmpty()
                ? QR_PLACEHOLDER : username.trim();
        currentQrValue = knownUsername ? qrValue : "";
        drawerQrUsername.setText(qrValue);
        drawerQrCode.setContentDescription(getString(R.string.account_qr_code_description, qrValue));
        try {
            drawerQrCode.setImageBitmap(buildQrBitmap(qrValue, 360, 1));
            drawerQrCode.setVisibility(View.VISIBLE);
            saveQrButton.setVisibility(View.VISIBLE);
            saveQrButton.setEnabled(knownUsername);
            saveQrButton.setAlpha(knownUsername ? 1f : 0.4f);
        } catch (WriterException | RuntimeException generationError) {
            FailureLogManager.recordJavaException(getApplicationContext(),
                    "Generating the account QR code", generationError);
            drawerQrCode.setImageDrawable(null);
            drawerQrCode.setVisibility(View.GONE);
            saveQrButton.setVisibility(View.GONE);
        }
    }

    private Bitmap buildQrBitmap(String value, int size, int marginModules) throws WriterException {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        hints.put(EncodeHintType.MARGIN, marginModules);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        BitMatrix matrix = new QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, size, size, hints);
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        int[] pixels = new int[size * size];
        for (int y = 0; y < size; y++) {
            int rowOffset = y * size;
            for (int x = 0; x < size; x++) {
                pixels[rowOffset + x] = matrix.get(x, y) ? Color.BLACK : Color.WHITE;
            }
        }
        bitmap.setPixels(pixels, 0, size, 0, 0, size, size);
        return bitmap;
    }

    // ---- Save the QR code to the device gallery or a user-selected location ----

    private void onSaveQrClicked() {
        if (currentQrValue.isEmpty()) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveQrCodeToGallery();
        } else {
            pendingQrDocumentUsername = currentQrValue;
            showMessage(getString(R.string.account_qr_choose_destination));
            createQrDocumentLauncher.launch(safeFileName(pendingQrDocumentUsername) + ".png");
        }
    }

    private void saveQrCodeToDocument(@Nullable Uri destination) {
        String username = pendingQrDocumentUsername;
        pendingQrDocumentUsername = "";
        if (destination == null || username.isEmpty()) return;
        final String fileName = safeFileName(username) + ".png";
        ioExecutor.execute(() -> {
            boolean saved = false;
            Bitmap bitmap = null;
            try {
                bitmap = buildQrBitmap(username, 1024, 4);
                try (OutputStream output = getContentResolver().openOutputStream(destination)) {
                    if (output == null || !bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                        throw new IOException("PNG write failed");
                    }
                }
                saved = true;
            } catch (WriterException | IOException | RuntimeException error) {
                saved = false;
                FailureLogManager.recordJavaException(getApplicationContext(),
                        "Saving the account QR code to a selected location", error);
            } finally {
                if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
            }
            final boolean result = saved;
            if (result) {
                mainHandler.post(() -> showMessage(getString(R.string.account_qr_saved_to_location, fileName)));
            }
        });
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private void saveQrCodeToGallery() {
        final String username = currentQrValue;
        if (username.isEmpty()) return;
        final String fileName = safeFileName(username) + ".png";
        ioExecutor.execute(() -> {
            boolean saved;
            Bitmap bitmap = null;
            try {
                bitmap = buildQrBitmap(username, 1024, 4);
                writePngToGallery(bitmap, fileName);
                saved = true;
            } catch (WriterException | IOException | RuntimeException error) {
                saved = false;
                FailureLogManager.recordJavaException(getApplicationContext(),
                        "Saving the account QR code to the device gallery", error);
            } finally {
                if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
            }
            final boolean result = saved;
            if (result) {
                mainHandler.post(() -> showMessage(getString(R.string.account_qr_saved, fileName)));
            }
        });
    }

    private static String safeFileName(String value) {
        String clean = value.replaceAll("[\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (clean.length() > 80) clean = clean.substring(0, 80);
        return clean.isEmpty() ? "onex-qr" : clean;
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private void writePngToGallery(Bitmap bitmap, String fileName) throws IOException {
        ContentResolver resolver = getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, fileName);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/OneX");
        values.put(MediaStore.Images.Media.IS_PENDING, 1);
        Uri uri = resolver.insert(
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
        if (uri == null) throw new IOException("MediaStore insert failed");
        try (OutputStream output = resolver.openOutputStream(uri)) {
            if (output == null || !bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                throw new IOException("PNG write failed");
            }
        } catch (IOException | RuntimeException error) {
            resolver.delete(uri, null, null);
            throw error;
        }
        values.clear();
        values.put(MediaStore.Images.Media.IS_PENDING, 0);
        resolver.update(uri, values, null, null);
    }


    private void showSeedPrompt() {
        if (seedDialogShowing || navigationHandled || isFinishing() || isDestroyed()) return;
        seedDialogShowing = true;

        TextInputLayout wrapper = new TextInputLayout(this);
        wrapper.setHint(getString(R.string.recovery_seed_label));
        wrapper.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        TextInputEditText input = new TextInputEditText(wrapper.getContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(50)});
        wrapper.addView(input);

        LinearLayout container = new LinearLayout(this);
        int padding = (int) (20 * getResources().getDisplayMetrics().density + 0.5f);
        container.setPadding(padding, padding, padding, 0);
        container.addView(wrapper, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        seedDialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.new_device_seed_required)
                .setMessage(R.string.home_seed_explanation)
                .setView(container)
                .setNegativeButton(R.string.cancel, (dialog, which) -> {
                    seedDialogShowing = false;
                    returnToLogin(R.string.device_auth_cancelled);
                })
                .setPositiveButton(R.string.continue_label, null)
                .setCancelable(false)
                .create();
        seedDialog.setOnDismissListener(ignored -> {
            seedDialogShowing = false;
            mainHandler.post(this::resumeDeferredHomeDialogs);
        });
        seedDialog.setOnShowListener(ignored -> seedDialog.getButton(
                androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String seed = input.getText() == null ? "" : input.getText().toString();
            if (seed.trim().isEmpty()) {
                wrapper.setError(getString(R.string.required_field));
                return;
            }
            if (seed.length() < 10 || seed.length() > 50) {
                wrapper.setError(getString(R.string.invalid_seed_length));
                return;
            }
            seedDialogShowing = false;
            seedDialog.dismiss();
            viewModel.submitSeed(seed);
        }));
        seedDialog.show();
    }

    private void showPasswordChangePrompt(boolean saving) {
        if (passwordDialogShowing || navigationHandled || isFinishing() || isDestroyed()) return;
        passwordDialogShowing = true;

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (20 * getResources().getDisplayMetrics().density + 0.5f);
        form.setPadding(padding, padding, padding, 0);

        passwordDialogError = new TextView(this);
        passwordDialogError.setTextColor(androidx.core.content.ContextCompat.getColor(
                this, R.color.onex_error));
        passwordDialogError.setTextSize(13);
        passwordDialogError.setVisibility(View.GONE);
        LinearLayout.LayoutParams errorParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        errorParams.bottomMargin = (int) (10 * getResources().getDisplayMetrics().density + 0.5f);
        form.addView(passwordDialogError, errorParams);

        TextInputLayout newWrapper = new TextInputLayout(this);
        newWrapper.setHint(getString(R.string.new_password));
        newWrapper.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        TextInputEditText newPassword = new TextInputEditText(newWrapper.getContext());
        newPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        newPassword.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(16)});
        newWrapper.addView(newPassword);
        form.addView(newWrapper);

        TextInputLayout confirmWrapper = new TextInputLayout(this);
        confirmWrapper.setHint(getString(R.string.confirm_password));
        confirmWrapper.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        TextInputEditText confirmPassword = new TextInputEditText(confirmWrapper.getContext());
        confirmPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        confirmPassword.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(16)});
        confirmWrapper.addView(confirmPassword);
        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        second.topMargin = (int) (12 * getResources().getDisplayMetrics().density + 0.5f);
        form.addView(confirmWrapper, second);

        passwordDialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.password_change_required)
                .setMessage(R.string.home_password_change_explanation)
                .setView(form)
                .setNegativeButton(R.string.cancel, (dialog, which) -> {
                    passwordDialogShowing = false;
                    viewModel.abandonPasswordChange();
                    returnToLogin(R.string.password_change_required);
                })
                .setPositiveButton(R.string.save_password, null)
                .setCancelable(false)
                .create();
        passwordDialog.setOnDismissListener(ignored -> {
            passwordDialogShowing = false;
            mainHandler.post(this::resumeDeferredHomeDialogs);
        });
        passwordDialog.setOnShowListener(ignored -> passwordDialog.getButton(
                androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String next = newPassword.getText() == null ? "" : newPassword.getText().toString();
            String confirm = confirmPassword.getText() == null ? "" : confirmPassword.getText().toString();
            if (next.length() < 8 || next.length() > 16) {
                newWrapper.setError(getString(R.string.invalid_password_length));
                return;
            }
            if (!next.equals(confirm)) {
                confirmWrapper.setError(getString(R.string.passwords_do_not_match));
                return;
            }
            newWrapper.setError(null);
            confirmWrapper.setError(null);
            if (passwordDialogError != null) passwordDialogError.setVisibility(View.GONE);
            passwordDialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            passwordDialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
            viewModel.changePassword(confirmPassword.getText().toString());
        }));
        passwordDialog.show();
        if (saving) setPasswordDialogButtonsEnabled(false);
    }

    private void setPasswordDialogButtonsEnabled(boolean enabled) {
        if (passwordDialog == null || !passwordDialog.isShowing()) return;
        android.widget.Button positive = passwordDialog.getButton(
                androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE);
        android.widget.Button negative = passwordDialog.getButton(
                androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE);
        if (positive != null) positive.setEnabled(enabled);
        if (negative != null) negative.setEnabled(enabled);
    }

    /**
     * DrawerLayout leaves approximately 64 dp unused when a drawer uses match_parent.
     * Set the drawer width to the exact DrawerLayout width and update it when dimensions change
     * (rotation or multi-window).
     */
    private void makeAccountDrawerFullWidth() {
        final View drawer = findViewById(R.id.accountInfoDrawer);
        drawerLayout.addOnLayoutChangeListener((v, left, top, right, bottom,
                                                oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = right - left;
            ViewGroup.LayoutParams params = drawer.getLayoutParams();
            if (width > 0 && params.width != width) {
                params.width = width;
                drawer.setLayoutParams(params);
            }
        });
    }

    private void toggleAccountDrawer() {
        if (drawerLayout.isDrawerVisible(GravityCompat.END)) {
            drawerLayout.closeDrawer(GravityCompat.END);
        } else {
            drawerLayout.openDrawer(GravityCompat.END);
        }
    }

    private void updateDrawerToggle(boolean opened) {
        accountInfoButton.setImageResource(opened ? R.drawable.ic_close : R.drawable.ic_account_info);
        accountInfoButton.setContentDescription(getString(
                opened ? R.string.account_drawer_close : R.string.account_drawer_open));
    }

    private int mapServerError(JSONObject response) {
        if (response == null) return R.string.network_error;
        String key = response.optString("auth",
                response.optString("auths", response.optString("msg", ""))).trim();
        switch (key) {
            case "incorrect":
            case "incorrect password":
                return R.string.wrong_credentials;
            case "deactivated":
                return R.string.account_deactivated;
            case "account recovery required":
                return R.string.account_recovery_required;
            case "device challenge expired":
                return R.string.device_challenge_expired;
            case "invalid device proof":
            case "invalid device key or request":
            case "invalid device request":
                return R.string.device_auth_failed;
            case "incorrect seed":
                return R.string.incorrect_seed;
            case "device registration limit reached":
                return R.string.device_registration_limit_reached;
            case "limit reached":
                return R.string.api_rate_limited;
            case "device registration requires a 10-to-50-character seed":
                return R.string.new_device_seed_required;
            case "temporary password expired":
                return R.string.account_recovery_required;
            case "invalid_password":
                return R.string.invalid_password_length;
            case "invalid device sign-in request":
            case "invalid request":
            case "forbidden request":
                return R.string.device_auth_failed;
            case "new password must be different":
                return R.string.password_must_be_different;
            case "not allowed":
                return R.string.password_change_not_allowed;
            case "temporarily unavailable":
            case "failed":
            case "error":
                return R.string.network_error;
            default:
                return R.string.network_error;
        }
    }

    private void returnToLogin(int messageRes) {
        if (navigationHandled || isFinishing() || isDestroyed()) return;
        navigationHandled = true;
        failureReturnPending = false;
        if (failureNavigationRunnable != null) {
            mainHandler.removeCallbacks(failureNavigationRunnable);
            failureNavigationRunnable = null;
        }
        OneXApp.clearPendingSignIn();
        if (seedDialog != null && seedDialog.isShowing()) seedDialog.dismiss();
        if (passwordDialog != null && passwordDialog.isShowing()) passwordDialog.dismiss();

        Intent intent = new Intent(this, MainActivity.class);
        intent.putExtra(MainActivity.EXTRA_LOGIN_ERROR_RES, messageRes);
        if (viewModel != null && viewModel.getUsername() != null) {
            intent.putExtra(MainActivity.EXTRA_PREFILL_USERNAME, viewModel.getUsername());
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    private void showHistorySearchMessage(int messageRes) {
        showMessage(getString(messageRes));
    }

    private void showMessage(String message) {
        if (isFinishing() || isDestroyed() || root == null) return;
        if (getString(R.string.internet_unavailable).equals(message) && networkStatusMonitor != null) {
            networkStatusMonitor.refresh();
            return;
        }
        View snackbarHost = findViewById(android.R.id.content);
        if (snackbarHost == null) snackbarHost = root;
        Snackbar.make(snackbarHost, message, Snackbar.LENGTH_LONG).show();
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacks(zeroBalancePromptRunnable);
        mainHandler.removeCallbacks(sellerNavigationTimeoutRunnable);
        sellerNavigationPending = false;
        if (zeroBalancePromptDialog != null) {
            zeroBalancePromptDialog.dismiss();
            zeroBalancePromptDialog = null;
        }
        if (adminAnnouncementDialog != null) {
            adminAnnouncementDialog.dismiss();
            adminAnnouncementDialog = null;
        }
        if (notificationPopup != null) {
            notificationPopup.dismiss();
            notificationPopup = null;
        }
        if (notificationBadge != null) {
            FrameLayout badgeHost = findViewById(R.id.notificationButtonContainer);
            if (badgeHost != null) badgeHost.removeView(notificationBadge);
            notificationBadge = null;
        }
        if (failureNavigationRunnable != null) {
            mainHandler.removeCallbacks(failureNavigationRunnable);
            failureNavigationRunnable = null;
        }
        if (networkStatusMonitor != null) networkStatusMonitor.stop();
        if (pendingXtuSnackbar != null) {
            pendingXtuSnackbar.dismiss();
            pendingXtuSnackbar = null;
        }
        ioExecutor.shutdown();
        historyUiExecutor.shutdown();
        super.onDestroy();
    }
}
