package com.onex.app;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.onex.security.OneXDeviceAuth;

import org.json.JSONArray;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Executes signed P2P, OneX disbursement, seller-campaign, deposit, and withdrawal requests. */
public final class BalanceActionViewModel extends AndroidViewModel {
    public static final class ResultState {
        public final String action;
        public final boolean loading;
        public final boolean success;
        public final boolean networkUnavailable;
        public final JSONObject response;
        public final boolean statusLookup;
        public final String operationMode;

        ResultState(String action, boolean loading, boolean success,
                    boolean networkUnavailable, JSONObject response, boolean statusLookup) {
            this(action, loading, success, networkUnavailable, response, statusLookup, "");
        }

        ResultState(String action, boolean loading, boolean success,
                    boolean networkUnavailable, JSONObject response, boolean statusLookup,
                    String operationMode) {
            this.action = action;
            this.loading = loading;
            this.success = success;
            this.networkUnavailable = networkUnavailable;
            this.response = response;
            this.statusLookup = statusLookup;
            this.operationMode = operationMode == null ? "" : operationMode;
        }
    }

    public static final class FreeBalanceState {
        public final boolean loading;
        public final boolean success;
        public final boolean networkUnavailable;
        public final String available;
        public final String errorCode;

        FreeBalanceState(boolean loading, boolean success, boolean networkUnavailable,
                         String available, String errorCode) {
            this.loading = loading;
            this.success = success;
            this.networkUnavailable = networkUnavailable;
            this.available = available == null ? "" : available;
            this.errorCode = errorCode == null ? "" : errorCode;
        }
    }

    /** Current fee rates delivered by the authenticated OneX account snapshot. */
    public static final class FeeDisclosureState {
        public final boolean loading;
        public final boolean available;
        public final boolean networkUnavailable;
        public final String tfeesRatePercent;
        public final String xtuDepositFeeRatePercent;
        public final String xtuBlockchainTransferFeeRatePercent;
        public final boolean xtuDepositGasFeeDeducted;
        public final boolean globalDisbursementActive;
        public final long lastUpdatedAtMs;

        FeeDisclosureState(boolean loading, boolean available, boolean networkUnavailable,
                           String tfeesRatePercent, String xtuDepositFeeRatePercent,
                           String xtuBlockchainTransferFeeRatePercent,
                           boolean xtuDepositGasFeeDeducted,
                           boolean globalDisbursementActive, long lastUpdatedAtMs) {
            this.loading = loading;
            this.available = available;
            this.networkUnavailable = networkUnavailable;
            this.tfeesRatePercent = safeFeeRate(tfeesRatePercent);
            this.xtuDepositFeeRatePercent = safeFeeRate(xtuDepositFeeRatePercent);
            this.xtuBlockchainTransferFeeRatePercent = safeFeeRate(xtuBlockchainTransferFeeRatePercent);
            this.xtuDepositGasFeeDeducted = xtuDepositGasFeeDeducted;
            this.globalDisbursementActive = globalDisbursementActive;
            this.lastUpdatedAtMs = lastUpdatedAtMs;
        }

        private static String safeFeeRate(String value) {
            return value == null || "null".equalsIgnoreCase(value) ? "" : value.trim();
        }

        FeeDisclosureState withLoading(boolean nextLoading) {
            return new FeeDisclosureState(nextLoading, available, networkUnavailable,
                    tfeesRatePercent, xtuDepositFeeRatePercent,
                    xtuBlockchainTransferFeeRatePercent, xtuDepositGasFeeDeducted,
                    globalDisbursementActive, lastUpdatedAtMs);
        }
    }

    public static final class DepositOverviewState {
        public final boolean loading;
        public final boolean snapshotAvailable;
        public final boolean reserveAvailable;
        public final boolean networkUnavailable;
        public final boolean bscUsdAllowed;
        public final boolean xtuAllowed;
        public final String bscUsdAddress;
        public final String xtuAddress;
        public final String depositNetwork;
        public final String depositToken;
        public final String depositTokenContract;
        public final String depositChainId;
        public final String depositMinimum;
        public final String depositMaximum;
        public final String maximumSemantics;
        public final String xtuDepositMinimum;
        public final String xtuDepositMaximum;
        public final String xtuNetwork;
        public final String xtuTokenContract;
        public final String xtuSenderWallet;
        public final String xtuFreeMinimumNet;
        public final String depositUnavailableReason;
        public final String xtuUnavailableReason;
        public final String availableReserveXtu;
        public final long lastUpdatedAtMs;

        DepositOverviewState(boolean loading, boolean snapshotAvailable, boolean reserveAvailable,
                             boolean networkUnavailable, boolean bscUsdAllowed, boolean xtuAllowed,
                             String bscUsdAddress, String xtuAddress, String depositNetwork,
                             String depositToken, String depositTokenContract, String depositChainId,
                             String depositMinimum, String depositMaximum, String maximumSemantics,
                             String xtuDepositMinimum, String xtuDepositMaximum,
                             String xtuNetwork, String xtuTokenContract, String xtuSenderWallet,
                             String xtuFreeMinimumNet, String depositUnavailableReason,
                             String xtuUnavailableReason, String availableReserveXtu,
                             long lastUpdatedAtMs) {
            this.loading = loading;
            this.snapshotAvailable = snapshotAvailable;
            this.reserveAvailable = reserveAvailable;
            this.networkUnavailable = networkUnavailable;
            this.bscUsdAllowed = bscUsdAllowed;
            this.xtuAllowed = xtuAllowed;
            this.bscUsdAddress = safe(bscUsdAddress);
            this.xtuAddress = safe(xtuAddress);
            this.depositNetwork = safe(depositNetwork);
            this.depositToken = safe(depositToken);
            this.depositTokenContract = safe(depositTokenContract);
            this.depositChainId = safe(depositChainId);
            this.depositMinimum = safe(depositMinimum);
            this.depositMaximum = safe(depositMaximum);
            this.maximumSemantics = safe(maximumSemantics);
            this.xtuDepositMinimum = safe(xtuDepositMinimum);
            this.xtuDepositMaximum = safe(xtuDepositMaximum);
            this.xtuNetwork = safe(xtuNetwork);
            this.xtuTokenContract = safe(xtuTokenContract);
            this.xtuSenderWallet = safe(xtuSenderWallet);
            this.xtuFreeMinimumNet = safe(xtuFreeMinimumNet);
            this.depositUnavailableReason = safe(depositUnavailableReason);
            this.xtuUnavailableReason = safe(xtuUnavailableReason);
            this.availableReserveXtu = safe(availableReserveXtu);
            this.lastUpdatedAtMs = lastUpdatedAtMs;
        }

        private static String safe(String value) {
            return value == null || "null".equalsIgnoreCase(value) ? "" : value.trim();
        }

        DepositOverviewState withLoading(boolean nextLoading, boolean nextNetworkUnavailable) {
            return new DepositOverviewState(nextLoading, snapshotAvailable, reserveAvailable,
                    nextNetworkUnavailable, bscUsdAllowed, xtuAllowed, bscUsdAddress, xtuAddress,
                    depositNetwork, depositToken, depositTokenContract, depositChainId,
                    depositMinimum, depositMaximum, maximumSemantics,
                    xtuDepositMinimum, xtuDepositMaximum, xtuNetwork,
                    xtuTokenContract, xtuSenderWallet, xtuFreeMinimumNet,
                    depositUnavailableReason, xtuUnavailableReason, availableReserveXtu,
                    lastUpdatedAtMs);
        }

        DepositOverviewState withSnapshotLoading() {
            return new DepositOverviewState(true, false, reserveAvailable, false,
                    false, false, "", "", depositNetwork, depositToken,
                    depositTokenContract, depositChainId, depositMinimum, depositMaximum,
                    maximumSemantics, xtuDepositMinimum, xtuDepositMaximum, xtuNetwork,
                    xtuTokenContract, "", xtuFreeMinimumNet, depositUnavailableReason,
                    xtuUnavailableReason, availableReserveXtu, lastUpdatedAtMs);
        }
    }

    public static final class DisbursementStatusState {
        public final boolean loading;
        public final boolean available;
        public final boolean networkUnavailable;

        DisbursementStatusState(boolean loading, boolean available, boolean networkUnavailable) {
            this.loading = loading;
            this.available = available;
            this.networkUnavailable = networkUnavailable;
        }
    }

    public static final class SellerReservePreview {
        public final String reservedInitialAsset;
        public final String reservedValueXtu;

        SellerReservePreview(String reservedInitialAsset, String reservedValueXtu) {
            this.reservedInitialAsset = safeValue(reservedInitialAsset);
            this.reservedValueXtu = safeValue(reservedValueXtu);
        }

        private static String safeValue(String value) {
            return value == null || "null".equalsIgnoreCase(value) ? "" : value.trim();
        }
    }

    public static final class SellerCampaignPreferenceState {
        public final boolean loading;
        public final boolean serverConfirmed;
        public final boolean networkUnavailable;
        public final boolean campaignActive;
        public final int selectedPercentage;
        public final String principalInitialAsset;
        public final Map<Integer, SellerReservePreview> previews;
        public final boolean sellerMarketStatusKnown;
        public final boolean sellerMarketSuspended;
        public final long sellerMarketSuspendedUntilMs;
        public final long sellerMarketRemainingMs;
        public final long sellerMarketSampledAtElapsedMs;

        SellerCampaignPreferenceState(boolean loading, boolean serverConfirmed,
                                      boolean networkUnavailable, boolean campaignActive,
                                      int selectedPercentage, String principalInitialAsset,
                                      Map<Integer, SellerReservePreview> previews) {
            this(loading, serverConfirmed, networkUnavailable, campaignActive, selectedPercentage,
                    principalInitialAsset, previews, false, false, 0L, 0L, 0L);
        }

        SellerCampaignPreferenceState(boolean loading, boolean serverConfirmed,
                                      boolean networkUnavailable, boolean campaignActive,
                                      int selectedPercentage, String principalInitialAsset,
                                      Map<Integer, SellerReservePreview> previews,
                                      boolean sellerMarketStatusKnown, boolean sellerMarketSuspended,
                                      long sellerMarketSuspendedUntilMs) {
            this(loading, serverConfirmed, networkUnavailable, campaignActive, selectedPercentage,
                    principalInitialAsset, previews, sellerMarketStatusKnown, sellerMarketSuspended,
                    sellerMarketSuspendedUntilMs, 0L, 0L);
        }

        SellerCampaignPreferenceState(boolean loading, boolean serverConfirmed,
                                      boolean networkUnavailable, boolean campaignActive,
                                      int selectedPercentage, String principalInitialAsset,
                                      Map<Integer, SellerReservePreview> previews,
                                      boolean sellerMarketStatusKnown, boolean sellerMarketSuspended,
                                      long sellerMarketSuspendedUntilMs, long sellerMarketRemainingMs,
                                      long sellerMarketSampledAtElapsedMs) {
            this.loading = loading;
            this.serverConfirmed = serverConfirmed;
            this.networkUnavailable = networkUnavailable;
            this.campaignActive = campaignActive;
            this.selectedPercentage = isAllowedSellerRes(selectedPercentage)
                    ? selectedPercentage : 50;
            this.principalInitialAsset = safeValue(principalInitialAsset);
            this.previews = Collections.unmodifiableMap(new HashMap<>(previews));
            this.sellerMarketStatusKnown = sellerMarketStatusKnown;
            this.sellerMarketSuspended = sellerMarketStatusKnown && sellerMarketSuspended;
            this.sellerMarketSuspendedUntilMs = sellerMarketSuspendedUntilMs > 0L
                    ? sellerMarketSuspendedUntilMs : 0L;
            this.sellerMarketRemainingMs = Math.max(0L, sellerMarketRemainingMs);
            this.sellerMarketSampledAtElapsedMs = sellerMarketSampledAtElapsedMs > 0L
                    ? sellerMarketSampledAtElapsedMs : android.os.SystemClock.elapsedRealtime();
        }

        public long getSellerMarketRemainingMsNow() {
            if (!sellerMarketSuspended || sellerMarketRemainingMs <= 0L) return 0L;
            long elapsed = Math.max(0L,
                    android.os.SystemClock.elapsedRealtime() - sellerMarketSampledAtElapsedMs);
            return Math.max(0L, sellerMarketRemainingMs - elapsed);
        }

        private static String safeValue(String value) {
            return value == null || "null".equalsIgnoreCase(value) ? "" : value.trim();
        }

        SellerCampaignPreferenceState withLoading(boolean nextLoading) {
            return new SellerCampaignPreferenceState(nextLoading, serverConfirmed,
                    networkUnavailable, campaignActive, selectedPercentage, principalInitialAsset, previews,
                    sellerMarketStatusKnown, sellerMarketSuspended, sellerMarketSuspendedUntilMs,
                    sellerMarketRemainingMs, sellerMarketSampledAtElapsedMs);
        }

        SellerCampaignPreferenceState withSelection(int percentage) {
            return new SellerCampaignPreferenceState(loading, serverConfirmed,
                    networkUnavailable, campaignActive, percentage, principalInitialAsset, previews,
                    sellerMarketStatusKnown, sellerMarketSuspended, sellerMarketSuspendedUntilMs,
                    sellerMarketRemainingMs, sellerMarketSampledAtElapsedMs);
        }
    }

    private static final String PREFS = "onex_app_preferences";
    private static final String PREF_LAST_USERNAME = "last_username";
    private static final int REQUEST_TIMEOUT_MS = 120_000;
    private static final int SNAPSHOT_TIMEOUT_MS = 35_000;
    private static final long FREE_BALANCE_CACHE_MAX_AGE_MS = 15_000L;
    private static final long DEPOSIT_SNAPSHOT_REFRESH_INTERVAL_MS = 300_000L;
    private static final long DEPOSIT_RESERVE_REFRESH_INTERVAL_MS = 60_000L;
    private static final String PREF_DISBURSEMENT_ALLOWED = "onex_disbursement_allowed";
    private static final String PREF_SELLER_RES_PREFIX = "seller_res_";
    private static final long SELLER_PREFERENCE_CACHE_MAX_AGE_MS = 60_000L;
    private static final long FEE_DISCLOSURE_CACHE_MAX_AGE_MS = 60_000L;
    private static final int[] SELLER_RES_OPTIONS = {50, 60, 70, 80, 90, 100};
    private static final java.util.regex.Pattern FREE_BALANCE_PATTERN =
            java.util.regex.Pattern.compile("\\d{1,30}(?:\\.\\d{1,18})?");

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final MutableLiveData<ResultState> result = new MutableLiveData<>();
    private final MutableLiveData<FreeBalanceState> freeBalanceResult = new MutableLiveData<>();
    private final MutableLiveData<DepositOverviewState> depositOverviewResult = new MutableLiveData<>();
    private final MutableLiveData<FeeDisclosureState> feeDisclosureResult = new MutableLiveData<>();
    private final MutableLiveData<DisbursementStatusState> disbursementStatusResult = new MutableLiveData<>();
    private final MutableLiveData<SellerCampaignPreferenceState> sellerCampaignPreferenceResult = new MutableLiveData<>();
    private volatile boolean running;
    private volatile boolean freeBalanceLoading;
    private volatile boolean depositOverviewLoading;
    private volatile boolean feeDisclosureLoading;
    private volatile boolean disbursementStatusLoading;
    private volatile boolean sellerCampaignPreferenceLoading;
    private volatile boolean cleared;
    private volatile DepositOverviewState latestDepositOverview;
    private volatile FeeDisclosureState latestFeeDisclosure;
    private volatile long latestFeeDisclosureAtMs;
    private volatile String latestFeeDisclosureUsername = "";
    private volatile long latestDepositOverviewAtMs;
    private volatile long latestDepositSnapshotAtMs;
    private volatile String latestDepositOverviewUsername = "";
    private volatile String latestFreeXtuBalance = "";
    private volatile long latestFreeXtuBalanceAtMs;
    private volatile long sellerCampaignPreferenceAtMs;
    private volatile String sellerCampaignPreferenceUsername = "";
    private volatile SellerCampaignPreferenceState latestSellerCampaignPreference;

    public BalanceActionViewModel(@NonNull Application application) {
        super(application);
    }

    public LiveData<ResultState> getResult() {
        return result;
    }

    public LiveData<FreeBalanceState> getFreeBalanceResult() {
        return freeBalanceResult;
    }

    public LiveData<DepositOverviewState> getDepositOverviewResult() {
        return depositOverviewResult;
    }

    public LiveData<FeeDisclosureState> getFeeDisclosureResult() {
        return feeDisclosureResult;
    }

    public LiveData<DisbursementStatusState> getDisbursementStatusResult() {
        return disbursementStatusResult;
    }

    public LiveData<SellerCampaignPreferenceState> getSellerCampaignPreferenceResult() {
        return sellerCampaignPreferenceResult;
    }

    public boolean getCachedDisbursementAvailability() {
        return getApplication().getSharedPreferences(PREFS, Application.MODE_PRIVATE)
                .getBoolean(PREF_DISBURSEMENT_ALLOWED, false);
    }

    /**
     * Loads the authoritative transaction-fee rates from POST /app/user-last-stock.
     * The API exposes the normal tfees rate as `fees` and the XTU receiving rate as
     * `xtu_deposit_fee_percent`; the latter is already adjusted by OneX for the
     * current global-campaign state and must not be recalculated on Android.
     */
    public synchronized void refreshFeeDisclosure(boolean force) {
        if (cleared || feeDisclosureLoading) return;
        String storedUsername = getLastUsername();
        if (storedUsername == null || storedUsername.trim().isEmpty()) {
            FeeDisclosureState unavailable = new FeeDisclosureState(false, false, false,
                    "", "", "", false, false, 0L);
            latestFeeDisclosure = unavailable;
            latestFeeDisclosureUsername = "";
            latestFeeDisclosureAtMs = 0L;
            publishFeeDisclosure(unavailable);
            return;
        }
        final String username = storedUsername.trim();
        long now = android.os.SystemClock.elapsedRealtime();
        if (!force && username.equalsIgnoreCase(latestFeeDisclosureUsername)
                && latestFeeDisclosure != null && latestFeeDisclosure.available
                && now - latestFeeDisclosureAtMs < FEE_DISCLOSURE_CACHE_MAX_AGE_MS) {
            publishFeeDisclosure(latestFeeDisclosure);
            return;
        }
        feeDisclosureLoading = true;
        FeeDisclosureState previous = latestFeeDisclosure;
        if (previous != null && username.equalsIgnoreCase(latestFeeDisclosureUsername)) {
            publishFeeDisclosure(previous.withLoading(true));
        } else {
            publishFeeDisclosure(new FeeDisclosureState(true, false, false,
                    "", "", "", false, false, 0L));
        }
        executor.execute(() -> executeFeeDisclosureRefresh(username));
    }

    private void executeFeeDisclosureRefresh(String username) {
        try {
            OneXDeviceAuth deviceAuth = new OneXDeviceAuth(getApplication(), username);
            String token = deviceAuth.loadSessionToken();
            if (token == null || token.isEmpty()) {
                FeeDisclosureState unavailable = new FeeDisclosureState(false, false, false,
                        "", "", "", false, false, 0L);
                latestFeeDisclosure = unavailable;
                latestFeeDisclosureUsername = username;
                latestFeeDisclosureAtMs = 0L;
                publishFeeDisclosure(unavailable);
                return;
            }
            JSONObject body = authenticatedBody(username, "", token)
                    .put("session_only", true)
                    .put("legal_language", currentLegalLanguage());
            JSONObject snapshot = ApiClient.postProtectedWithTimeout(
                    "/app/user-last-stock", body, deviceAuth, token, SNAPSHOT_TIMEOUT_MS);
            if (isSnapshotFailure(snapshot, snapshot == null ? "" : snapshot.optString("msg", ""))) {
                FeeDisclosureState unavailable = new FeeDisclosureState(false, false, false,
                        "", "", "", false, false, 0L);
                latestFeeDisclosure = unavailable;
                latestFeeDisclosureUsername = username;
                latestFeeDisclosureAtMs = 0L;
                publishFeeDisclosure(unavailable);
                return;
            }

            String tfees = normalizePercent(snapshot, "fees");
            String xtuDepositFee = normalizePercent(snapshot, "xtu_deposit_fee_percent");
            String xtuBlockchainTransferFee = normalizePercent(
                    snapshot, "xtu_blockchain_transfer_fee_percent");
            if (tfees.isEmpty() || xtuDepositFee.isEmpty() || xtuBlockchainTransferFee.isEmpty()
                    || !snapshot.has("xtu_deposit_gas_fee_deducted")) {
                throw new IllegalStateException(
                        "The OneX account snapshot did not include the complete fee disclosure (fees, XTU deposit fee, contract fee and gas flag).");
            }
            FeeDisclosureState state = new FeeDisclosureState(false, true, false,
                    tfees, xtuDepositFee, xtuBlockchainTransferFee,
                    snapshot.optBoolean("xtu_deposit_gas_fee_deducted", false),
                    snapshot.optBoolean("xtu_global_disbursement_active", false),
                    android.os.SystemClock.elapsedRealtime());
            latestFeeDisclosure = state;
            latestFeeDisclosureUsername = username;
            latestFeeDisclosureAtMs = android.os.SystemClock.elapsedRealtime();
            publishFeeDisclosure(state);
        } catch (ApiClient.NetworkUnavailableException unavailable) {
            FeeDisclosureState state = new FeeDisclosureState(false, false, true,
                    "", "", "", false, false, 0L);
            latestFeeDisclosure = state;
            latestFeeDisclosureUsername = username;
            latestFeeDisclosureAtMs = 0L;
            publishFeeDisclosure(state);
        } catch (Exception exception) {
            FailureLogManager.recordRequestException(getApplication(),
                    "/app/user-last-stock (financial fee disclosure)", exception);
            FeeDisclosureState state = new FeeDisclosureState(false, false, false,
                    "", "", "", false, false, 0L);
            latestFeeDisclosure = state;
            latestFeeDisclosureUsername = username;
            latestFeeDisclosureAtMs = 0L;
            publishFeeDisclosure(state);
        } finally {
            synchronized (this) { feeDisclosureLoading = false; }
        }
    }

    private static String normalizePercent(JSONObject object, String key) {
        if (object == null || !object.has(key) || object.isNull(key)) return "";
        String raw = object.optString(key, "").trim();
        if (!raw.matches("\\d{1,3}(?:\\.\\d{1,12})?")) return "";
        try {
            BigDecimal value = new BigDecimal(raw);
            if (value.signum() < 0 || value.compareTo(new BigDecimal("100")) >= 0) return "";
            return value.stripTrailingZeros().toPlainString();
        } catch (NumberFormatException invalid) {
            return "";
        }
    }

    private void publishFeeDisclosure(FeeDisclosureState state) {
        if (cleared) return;
        mainHandler.post(() -> {
            if (!cleared) feeDisclosureResult.setValue(state);
        });
    }

    /** Refreshes deposit addresses and reserve only while the deposit screen is resumed. */
    public synchronized void refreshDepositOverview(boolean force) {
        if (cleared || depositOverviewLoading || running) return;
        String storedUsername = getLastUsername();
        if (storedUsername == null || storedUsername.trim().isEmpty()) {
            latestDepositOverview = null;
            latestDepositOverviewUsername = "";
            latestDepositOverviewAtMs = 0L;
            latestDepositSnapshotAtMs = 0L;
            publishDepositOverview(emptyDepositOverview(false, false));
            return;
        }
        final String username = storedUsername.trim();
        if (!username.equalsIgnoreCase(latestDepositOverviewUsername)) {
            latestDepositOverview = null;
            latestDepositOverviewAtMs = 0L;
            latestDepositSnapshotAtMs = 0L;
            latestDepositOverviewUsername = username;
        }
        long now = android.os.SystemClock.elapsedRealtime();
        boolean refreshSnapshot = force || latestDepositOverview == null
                || now - latestDepositSnapshotAtMs >= DEPOSIT_SNAPSHOT_REFRESH_INTERVAL_MS;
        boolean refreshReserve = force || latestDepositOverview == null
                || !latestDepositOverview.reserveAvailable
                || now - latestDepositOverviewAtMs >= DEPOSIT_RESERVE_REFRESH_INTERVAL_MS;
        if (!refreshSnapshot && !refreshReserve) {
            publishDepositOverview(latestDepositOverview);
            return;
        }
        depositOverviewLoading = true;
        if (latestDepositOverview != null) {
            publishDepositOverview(refreshSnapshot
                    ? latestDepositOverview.withSnapshotLoading()
                    : latestDepositOverview.withLoading(true, false));
        } else {
            publishDepositOverview(emptyDepositOverview(true, false));
        }
        executor.execute(() -> executeDepositOverviewRefresh(
                username, refreshSnapshot, refreshReserve));
    }

    private void executeDepositOverviewRefresh(String username, boolean refreshSnapshot,
                                               boolean refreshReserve) {
        DepositOverviewState current = latestDepositOverview;
        boolean snapshotFresh = current != null && !current.networkUnavailable && !refreshSnapshot;
        boolean networkUnavailable = current != null && current.networkUnavailable;
        try {
            OneXDeviceAuth deviceAuth = new OneXDeviceAuth(getApplication(), username);
            String token = deviceAuth.loadSessionToken();
            if (token == null || token.isEmpty()) {
                DepositOverviewState unavailable = current == null
                        ? emptyDepositOverview(false, true)
                        : current.withLoading(false, true);
                latestDepositOverview = unavailable;
                publishDepositOverview(unavailable);
                return;
            }

            if (refreshSnapshot || current == null) {
                JSONObject snapshotBody = authenticatedBody(username, "", token)
                        .put("session_only", true)
                        .put("legal_language", currentLegalLanguage());
                JSONObject snapshot = ApiClient.postProtectedWithTimeout(
                        "/app/user-last-stock", snapshotBody, deviceAuth, token, SNAPSHOT_TIMEOUT_MS);
                if (isSnapshotFailure(snapshot, snapshot == null ? "" : snapshot.optString("msg", ""))) {
                    networkUnavailable = true;
                    snapshotFresh = false;
                } else {
                    networkUnavailable = false;
                    snapshotFresh = true;
                    String bscAddress = cleanServerValue(snapshot.optString("deposit_addr", ""));
                    String xtuAddress = cleanServerValue(snapshot.optString("xtu_deposit_addr", ""));
                    boolean bscAllowed = snapshot.optBoolean("deposit_allowed", false)
                            && isEvmAddress(bscAddress);
                    boolean xtuAllowed = snapshot.optBoolean("xtu_deposit_allowed", false)
                            && isEvmAddress(xtuAddress);
                    current = new DepositOverviewState(false, true,
                            current != null && current.reserveAvailable, false,
                            bscAllowed, xtuAllowed, bscAddress, xtuAddress,
                            snapshot.optString("deposit_network", "BNB Smart Chain Mainnet (BEP-20)"),
                            snapshot.optString("deposit_token", "Binance-Peg BSC-USD"),
                            snapshot.optString("deposit_token_contract", ""),
                            snapshot.optString("deposit_chain_id", "56"),
                            snapshot.optString("deposit_minimum_amount", "20"),
                            snapshot.optString("deposit_maximum_amount", "100"),
                            snapshot.optString("deposit_maximum_amount_semantics", "maximum_per_credit_tranche"),
                            snapshot.optString("xtu_deposit_minimum", snapshot.optString("deposit_minimum_amount", "20")),
                            snapshot.optString("xtu_deposit_maximum", snapshot.optString("deposit_maximum_amount", "100")),
                            snapshot.optString("xtu_deposit_network", "BNB Smart Chain Mainnet (BEP-20)"),
                            snapshot.optString("xtu_token_contract", ""),
                            snapshot.optString("xtu_sender_wallet", ""),
                            snapshot.optString("xtu_free_minimum_net_amount", "1"),
                            snapshot.optString("deposit_unavailable_reason", ""),
                            snapshot.optString("xtu_deposit_unavailable_reason", ""),
                            current == null ? "" : current.availableReserveXtu,
                            current == null ? 0L : current.lastUpdatedAtMs);
                    latestDepositSnapshotAtMs = android.os.SystemClock.elapsedRealtime();
                }
            }

            if (refreshReserve || current == null || !current.reserveAvailable) {
                JSONObject availabilityBody = authenticatedBody(username, "", token)
                        .put("asset", "BSC-USD");
                JSONObject availability = ApiClient.postProtectedWithTimeout(
                        "/app/deposit/availability", availabilityBody,
                        deviceAuth, token, SNAPSHOT_TIMEOUT_MS);
                String reserve = availability == null ? ""
                        : availability.optString("available_reserve_xtu", "").trim();
                if (isValidFreeBalance(reserve)) {
                    current = withDepositReserve(current, reserve, true, networkUnavailable);
                    latestDepositOverviewAtMs = android.os.SystemClock.elapsedRealtime();
                }
            }

            if (current == null) current = emptyDepositOverview(false, networkUnavailable);
            current = current.withLoading(false, networkUnavailable);
            latestDepositOverview = current;
            publishDepositOverview(current);
        } catch (ApiClient.NetworkUnavailableException unavailable) {
            networkUnavailable = !snapshotFresh;
            DepositOverviewState fallback = current == null
                    ? emptyDepositOverview(false, true)
                    : current.withLoading(false, networkUnavailable);
            latestDepositOverview = fallback;
            publishDepositOverview(fallback);
        } catch (Exception exception) {
            FailureLogManager.recordRequestException(getApplication(),
                    "Refreshing OneX deposit availability", exception);
            DepositOverviewState fallback = current == null
                    ? emptyDepositOverview(false, !snapshotFresh)
                    : current.withLoading(false, !snapshotFresh);
            latestDepositOverview = fallback;
            publishDepositOverview(fallback);
        } finally {
            synchronized (this) { depositOverviewLoading = false; }
        }
    }

    private DepositOverviewState withDepositReserve(DepositOverviewState state, String reserve,
                                                    boolean available, boolean networkUnavailable) {
        DepositOverviewState base = state == null ? emptyDepositOverview(false, networkUnavailable) : state;
        return new DepositOverviewState(false, base.snapshotAvailable, available,
                networkUnavailable, base.bscUsdAllowed, base.xtuAllowed,
                base.bscUsdAddress, base.xtuAddress, base.depositNetwork, base.depositToken,
                base.depositTokenContract, base.depositChainId, base.depositMinimum,
                base.depositMaximum, base.maximumSemantics,
                base.xtuDepositMinimum, base.xtuDepositMaximum, base.xtuNetwork,
                base.xtuTokenContract, base.xtuSenderWallet, base.xtuFreeMinimumNet,
                base.depositUnavailableReason, base.xtuUnavailableReason, reserve,
                System.currentTimeMillis());
    }

    private DepositOverviewState emptyDepositOverview(boolean loading, boolean networkUnavailable) {
        return new DepositOverviewState(loading, false, false, networkUnavailable,
                false, false,
                "", "", "", "", "", "", "", "", "",
                "", "", "", "", "", "", "", "", "", 0L);
    }

    private String cleanServerValue(String value) {
        return value == null || "null".equalsIgnoreCase(value.trim()) ? "" : value.trim();
    }

    private boolean isEvmAddress(String address) {
        return address != null && address.matches("(?i)^0x[0-9a-f]{40}$");
    }

    private void publishDepositOverview(DepositOverviewState state) {
        if (cleared) return;
        mainHandler.post(() -> {
            if (!cleared) depositOverviewResult.setValue(state);
        });
    }

    /** Reads the service-level disbursement switch from the signed profile snapshot. */
    public synchronized void refreshDisbursementAvailability() {
        if (cleared || disbursementStatusLoading || running) return;
        String username = getLastUsername();
        boolean cached = getCachedDisbursementAvailability();
        if (username == null || username.trim().isEmpty()) {
            publishDisbursementStatus(new DisbursementStatusState(false, cached, false));
            return;
        }
        disbursementStatusLoading = true;
        publishDisbursementStatus(new DisbursementStatusState(true, cached, false));
        executor.execute(() -> executeDisbursementAvailabilityRefresh(username.trim(), cached));
    }

    private void executeDisbursementAvailabilityRefresh(String username, boolean cached) {
        try {
            OneXDeviceAuth deviceAuth = new OneXDeviceAuth(getApplication(), username);
            String token = deviceAuth.loadSessionToken();
            if (token == null || token.isEmpty()) {
                publishDisbursementStatus(new DisbursementStatusState(false, cached, false));
                return;
            }
            JSONObject body = authenticatedBody(username, "", token)
                    .put("session_only", true)
                    .put("legal_language", currentLegalLanguage());
            JSONObject snapshot = ApiClient.postProtectedWithTimeout(
                    "/app/user-last-stock", body, deviceAuth, token, SNAPSHOT_TIMEOUT_MS);
            if (isSnapshotFailure(snapshot, snapshot == null ? "" : snapshot.optString("msg", ""))) {
                publishDisbursementStatus(new DisbursementStatusState(false, cached, false));
                return;
            }
            boolean available = snapshot.optBoolean("onex_disbursement_allowed", false);
            getApplication().getSharedPreferences(PREFS, Application.MODE_PRIVATE)
                    .edit().putBoolean(PREF_DISBURSEMENT_ALLOWED, available).apply();
            publishDisbursementStatus(new DisbursementStatusState(false, available, false));
        } catch (ApiClient.NetworkUnavailableException unavailable) {
            publishDisbursementStatus(new DisbursementStatusState(false, cached, true));
        } catch (Exception exception) {
            FailureLogManager.recordRequestException(getApplication(),
                    "/app/user-last-stock (disbursement availability)", exception);
            publishDisbursementStatus(new DisbursementStatusState(false, cached, false));
        } finally {
            synchronized (this) { disbursementStatusLoading = false; }
        }
    }

    private void publishDisbursementStatus(DisbursementStatusState state) {
        if (cleared) return;
        mainHandler.post(() -> {
            if (!cleared) disbursementStatusResult.setValue(state);
        });
    }

    public static boolean isAllowedSellerRes(int percentage) {
        for (int allowed : SELLER_RES_OPTIONS) {
            if (allowed == percentage) return true;
        }
        return false;
    }

    private String sellerPreferenceKey(String username) {
        return PREF_SELLER_RES_PREFIX + (username == null ? "" : username.trim().toUpperCase(Locale.ROOT));
    }

    public int getCachedSellerResPercentage() {
        String username = getLastUsername();
        int cached = getApplication().getSharedPreferences(PREFS, Application.MODE_PRIVATE)
                .getInt(sellerPreferenceKey(username), 50);
        return isAllowedSellerRes(cached) ? cached : 50;
    }

    public void rememberSellerResPercentage(int percentage) {
        if (!isAllowedSellerRes(percentage)) return;
        String username = getLastUsername();
        getApplication().getSharedPreferences(PREFS, Application.MODE_PRIVATE)
                .edit().putInt(sellerPreferenceKey(username), percentage).apply();
        SellerCampaignPreferenceState current = latestSellerCampaignPreference;
        if (current != null) {
            SellerCampaignPreferenceState updated = current.withSelection(percentage);
            latestSellerCampaignPreference = updated;
            publishSellerCampaignPreference(updated);
        }
    }

    /** Loads the account's saved seller reservation percentage from its signed OneX snapshot. */
    public synchronized void refreshSellerCampaignPreference() {
        if (cleared || sellerCampaignPreferenceLoading || running) return;
        String storedUsername = getLastUsername();
        if (storedUsername == null || storedUsername.trim().isEmpty()) {
            publishSellerCampaignPreference(new SellerCampaignPreferenceState(
                    false, false, false, false, 50, "", Collections.emptyMap()));
            return;
        }
        String username = storedUsername.trim();
        long now = android.os.SystemClock.elapsedRealtime();
        if (username.equalsIgnoreCase(sellerCampaignPreferenceUsername)
                && latestSellerCampaignPreference != null
                && latestSellerCampaignPreference.serverConfirmed
                && now - sellerCampaignPreferenceAtMs < SELLER_PREFERENCE_CACHE_MAX_AGE_MS) {
            publishSellerCampaignPreference(latestSellerCampaignPreference);
            return;
        }
        int cached = getCachedSellerResPercentage();
        sellerCampaignPreferenceLoading = true;
        publishSellerCampaignPreference(new SellerCampaignPreferenceState(
                true, false, false, false, cached, "", Collections.emptyMap()));
        executor.execute(() -> executeSellerCampaignPreferenceRefresh(username, cached));
    }

    private void executeSellerCampaignPreferenceRefresh(String username, int cachedPercentage) {
        boolean networkUnavailable = false;
        try {
            OneXDeviceAuth deviceAuth = new OneXDeviceAuth(getApplication(), username);
            String token = deviceAuth.loadSessionToken();
            if (token == null || token.isEmpty()) {
                publishSellerCampaignPreference(new SellerCampaignPreferenceState(
                        false, false, false, false, cachedPercentage, "", Collections.emptyMap()));
                return;
            }
            JSONObject body = authenticatedBody(username, "", token)
                    .put("session_only", true)
                    .put("legal_language", currentLegalLanguage());
            JSONObject snapshot = ApiClient.postProtectedWithTimeout(
                    "/app/user-last-stock", body, deviceAuth, token, SNAPSHOT_TIMEOUT_MS);
            if (isSnapshotFailure(snapshot, snapshot == null ? "" : snapshot.optString("msg", ""))) {
                publishSellerCampaignPreference(new SellerCampaignPreferenceState(
                        false, false, false, false, cachedPercentage, "", Collections.emptyMap()));
                return;
            }
            int savedPercentage = snapshot.optInt("seller_res", cachedPercentage);
            if (!isAllowedSellerRes(savedPercentage)) savedPercentage = 50;
            Map<Integer, SellerReservePreview> previews = new HashMap<>();
            JSONArray previewRows = snapshot.optJSONArray("seller_res_previews");
            if (previewRows != null) {
                for (int index = 0; index < previewRows.length(); index++) {
                    JSONObject row = previewRows.optJSONObject(index);
                    if (row == null) continue;
                    int percentage = row.optInt("seller_res", -1);
                    if (!isAllowedSellerRes(percentage)) continue;
                    previews.put(percentage, new SellerReservePreview(
                            row.optString("reserved_initial_asset", ""),
                            row.optString("reserved_value_xtu", "")));
                }
            }
            JSONObject stateBalance = snapshot.optJSONObject("balance");
            String principal = snapshot.optString("balance_initial_asset", "");
            if (principal.isEmpty() && stateBalance != null) {
                principal = stateBalance.optString("principal_initial_asset", "");
            }
            boolean campaignActive = snapshot.optInt("seller_status", 0) != 0
                    || snapshot.optBoolean("seller_campaign_unresolved", false);
            boolean sellerMarketStatusKnown = snapshot.optBoolean("seller_market_status_available",
                    snapshot.has("seller_market_suspended"));
            boolean sellerMarketSuspended = snapshot.optBoolean("seller_market_suspended", false);
            long sellerMarketSuspendedUntilMs = snapshot.optLong("seller_market_suspended_until_ms", 0L);
            long sellerMarketRemainingMs = snapshot.optLong("seller_market_remaining_ms", 0L);
            long serverTimeMs = snapshot.optLong("server_time_ms", 0L);
            if (sellerMarketRemainingMs <= 0L && sellerMarketSuspendedUntilMs > serverTimeMs && serverTimeMs > 0L) {
                sellerMarketRemainingMs = sellerMarketSuspendedUntilMs - serverTimeMs;
            }
            long sampledAtElapsedMs = android.os.SystemClock.elapsedRealtime();
            SellerCampaignPreferenceState state = new SellerCampaignPreferenceState(
                    false, true, false, campaignActive, savedPercentage, principal, previews,
                    sellerMarketStatusKnown, sellerMarketSuspended, sellerMarketSuspendedUntilMs,
                    sellerMarketRemainingMs, sampledAtElapsedMs);
            latestSellerCampaignPreference = state;
            sellerCampaignPreferenceUsername = username;
            sellerCampaignPreferenceAtMs = android.os.SystemClock.elapsedRealtime();
            getApplication().getSharedPreferences(PREFS, Application.MODE_PRIVATE)
                    .edit().putInt(sellerPreferenceKey(username), savedPercentage).apply();
            publishSellerCampaignPreference(state);
        } catch (ApiClient.NetworkUnavailableException unavailable) {
            networkUnavailable = true;
            publishSellerCampaignPreference(new SellerCampaignPreferenceState(
                    false, false, true, false, cachedPercentage, "", Collections.emptyMap()));
        } catch (Exception exception) {
            FailureLogManager.recordRequestException(getApplication(),
                    "/app/user-last-stock (seller campaign preference)", exception);
            publishSellerCampaignPreference(new SellerCampaignPreferenceState(
                    false, false, networkUnavailable, false, cachedPercentage, "", Collections.emptyMap()));
        } finally {
            synchronized (this) { sellerCampaignPreferenceLoading = false; }
        }
    }

    private void publishSellerCampaignPreference(SellerCampaignPreferenceState state) {
        if (cleared) return;
        mainHandler.post(() -> {
            if (!cleared) sellerCampaignPreferenceResult.setValue(state);
        });
    }

    public String getLatestFreeXtuBalance() {
        return latestFreeXtuBalance;
    }

    /**
     * Refreshes the spendable XTU-free balance only after the user selects system disbursement.
     * It uses the signed session-only snapshot; opening an action screen performs no network call.
     */
    public synchronized void refreshFreeXtuBalance() {
        if (cleared || freeBalanceLoading || running) return;
        long now = android.os.SystemClock.elapsedRealtime();
        if (isValidFreeBalance(latestFreeXtuBalance)
                && now - latestFreeXtuBalanceAtMs < FREE_BALANCE_CACHE_MAX_AGE_MS) {
            publishFreeBalance(new FreeBalanceState(false, true, false, latestFreeXtuBalance, ""));
            return;
        }
        String username = getLastUsername();
        if (username == null || username.trim().isEmpty()) {
            publishFreeBalance(new FreeBalanceState(false, false, false, "", "session_missing"));
            return;
        }
        freeBalanceLoading = true;
        publishFreeBalance(new FreeBalanceState(true, false, false, latestFreeXtuBalance, ""));
        executor.execute(() -> executeFreeBalanceRefresh(username.trim()));
    }

    private void executeFreeBalanceRefresh(String username) {
        try {
            OneXDeviceAuth deviceAuth = new OneXDeviceAuth(getApplication(), username);
            String token = deviceAuth.loadSessionToken();
            if (token == null || token.isEmpty()) {
                publishFreeBalance(new FreeBalanceState(false, false, false, "", "session_missing"));
                return;
            }
            JSONObject payload = new JSONObject()
                    .put("user", username)
                    .put("pswd", "")
                    .put("tkn", token)
                    .put("session_only", true)
                    .put("legal_language", currentLegalLanguage());
            JSONObject snapshot = ApiClient.postProtectedWithTimeout(
                    "/app/user-last-stock", payload, deviceAuth, token, SNAPSHOT_TIMEOUT_MS);
            if (isSnapshotFailure(snapshot, snapshot == null ? "" : snapshot.optString("msg", ""))) {
                publishFreeBalance(new FreeBalanceState(false, false, false, latestFreeXtuBalance,
                        snapshot == null ? "snapshot_unavailable" :
                                snapshot.optString("client_error", snapshot.optString("error", "snapshot_unavailable"))));
                return;
            }
            JSONObject freeBalance = snapshot.optJSONObject("xtu_free");
            String available = freeBalance == null ? "" : freeBalance.optString("available", "").trim();
            if (!isValidFreeBalance(available)) {
                publishFreeBalance(new FreeBalanceState(false, false, false, latestFreeXtuBalance,
                        "snapshot_unavailable"));
                return;
            }
            latestFreeXtuBalance = available;
            latestFreeXtuBalanceAtMs = android.os.SystemClock.elapsedRealtime();
            publishFreeBalance(new FreeBalanceState(false, true, false, available, ""));
        } catch (ApiClient.NetworkUnavailableException unavailable) {
            publishFreeBalance(new FreeBalanceState(false, false, true, latestFreeXtuBalance,
                    "network_unavailable"));
        } catch (Exception exception) {
            FailureLogManager.recordRequestException(getApplication(),
                    "/app/user-last-stock (XTU-Free balance)", exception);
            publishFreeBalance(new FreeBalanceState(false, false, false, latestFreeXtuBalance,
                    "snapshot_unavailable"));
        } finally {
            synchronized (this) { freeBalanceLoading = false; }
        }
    }

    private boolean isValidFreeBalance(String value) {
        return value != null && FREE_BALANCE_PATTERN.matcher(value.trim()).matches();
    }

    private void publishFreeBalance(FreeBalanceState state) {
        if (cleared) return;
        mainHandler.post(() -> {
            if (!cleared) freeBalanceResult.setValue(state);
        });
    }

    public synchronized boolean isRunning() {
        return running;
    }

    public String getLastUsername() {
        return getApplication().getSharedPreferences(PREFS, Application.MODE_PRIVATE)
                .getString(PREF_LAST_USERNAME, "");
    }

    public synchronized void submit(String action, String asset, String password,
                                    String recipient, String amount) {
        submit(action, asset, password, recipient, amount, BalanceActionActivity.TRANSFER_MODE_P2P, 50);
    }

    public synchronized void submit(String action, String asset, String password,
                                    String recipient, String amount, String operationMode) {
        submit(action, asset, password, recipient, amount, operationMode, 50);
    }

    public synchronized void submit(String action, String asset, String password,
                                    String recipient, String amount, String operationMode,
                                    int sellerResPercentage) {
        if (running || cleared || !BalanceActionActivity.isSupportedAction(action)) return;
        if (BalanceActionActivity.ACTION_SELL.equals(action)
                && !isAllowedSellerRes(sellerResPercentage)) {
            publish(new ResultState(action, false, false, false,
                    error("invalid_seller_res"), false, operationMode));
            return;
        }
        String username = getLastUsername();
        String mode = normalizeOperationMode(action, operationMode);
        if (username == null || username.trim().isEmpty()) {
            publish(new ResultState(action, false, false, false,
                    error("session_missing"), false, mode));
            return;
        }
        running = true;
        publish(new ResultState(action, true, false, false, null, false, mode));
        executor.execute(() -> executeSubmit(action, username.trim(), asset,
                password, recipient, amount, mode, sellerResPercentage));
    }

    public synchronized void checkStatus(String action, String password, String requestId) {
        checkStatus(action, BalanceActionActivity.TRANSFER_MODE_P2P, password, requestId);
    }

    public synchronized void checkStatus(String action, String operationMode,
                                         String password, String requestId) {
        if (running || cleared || !BalanceActionActivity.isSupportedAction(action)) return;
        String username = getLastUsername();
        String mode = normalizeOperationMode(action, operationMode);
        if (username == null || username.trim().isEmpty() || requestId == null
                || requestId.trim().isEmpty()) {
            publish(new ResultState(action, false, false, false,
                    error("status_reference_missing"), true, mode));
            return;
        }
        running = true;
        publish(new ResultState(action, true, false, false, null, true, mode));
        executor.execute(() -> executeStatus(action, username.trim(), password, requestId.trim(), mode));
    }

    private void executeSubmit(String action, String username, String asset,
                               String password, String recipient, String amount,
                               String operationMode, int sellerResPercentage) {
        OneXDeviceAuth deviceAuth = null;
        try {
            deviceAuth = new OneXDeviceAuth(getApplication(), username);
            String token = deviceAuth.loadSessionToken();
            if (token == null || token.isEmpty()) {
                finish(new ResultState(action, false, false, false,
                        error("session_missing"), false, operationMode));
                return;
            }

            JSONObject response;
            switch (action) {
                case BalanceActionActivity.ACTION_DEPOSIT:
                    response = requestDeposit(username, password, token, deviceAuth, asset);
                    break;
                case BalanceActionActivity.ACTION_TRANSFER:
                    if (BalanceActionActivity.TRANSFER_MODE_SYSTEM_DISBURSEMENT.equals(operationMode)) {
                        response = requestSystemDisbursement(username, password, token, deviceAuth, amount);
                    } else {
                        response = requestP2pTransfer(username, password, token, deviceAuth,
                                recipient, amount);
                    }
                    break;
                case BalanceActionActivity.ACTION_SELL:
                    response = requestSellerCampaignJoin(
                            username, password, token, deviceAuth, sellerResPercentage);
                    break;
                case BalanceActionActivity.ACTION_WITHDRAW:
                    response = requestWithdrawal(username, password, token, deviceAuth, amount);
                    break;
                default:
                    throw new IllegalArgumentException("Unsupported financial action");
            }
            boolean success = isSuccessful(action, operationMode, response);
            if (!success && response != null) {
                String endpoint = endpointForAction(action, operationMode);
                String reason = FailureLogManager.extractServerFailureReason(
                        endpoint, response, response.optInt("_http_status", 200));
                if (reason == null) FailureLogManager.recordServerFailure(getApplication(), endpoint,
                        "OneX rejected the financial operation.");
            }
            if (BalanceActionActivity.ACTION_SELL.equals(action) && success && response != null) {
                int acceptedPercentage = response.optInt("seller_res", -1);
                if (isAllowedSellerRes(acceptedPercentage)) rememberSellerResPercentage(acceptedPercentage);
            }
            finish(new ResultState(action, false, success, false, response, false, operationMode));
        } catch (ApiClient.NetworkUnavailableException unavailable) {
            finish(new ResultState(action, false, false, true, error("network_unavailable"), false, operationMode));
        } catch (Exception exception) {
            FailureLogManager.recordRequestException(getApplication(), "OneX financial action", exception);
            finish(new ResultState(action, false, false, false,
                    error("request_failed"), false, operationMode));
        } finally {
            synchronized (this) { running = false; }
        }
    }

    private JSONObject requestDeposit(String username, String password, String token,
                                      OneXDeviceAuth deviceAuth, String requestedAsset) throws Exception {
        String asset = "XTU".equalsIgnoreCase(requestedAsset) ? "XTU" : "BSC-USD";
        JSONObject snapshotBody = authenticatedBody(username, password, token)
                .put("legal_language", currentLegalLanguage());
        JSONObject snapshot = ApiClient.postProtectedWithTimeout(
                "/app/user-last-stock", snapshotBody, deviceAuth, token, REQUEST_TIMEOUT_MS);
        String snapshotMessage = snapshot.optString("msg", "");
        if (isSnapshotFailure(snapshot, snapshotMessage)) {
            return snapshot;
        }

        boolean available;
        String address;
        if ("XTU".equals(asset)) {
            available = snapshot.optBoolean("xtu_deposit_allowed", false);
            address = snapshot.optString("xtu_deposit_addr", "").trim();
        } else {
            available = snapshot.optBoolean("deposit_allowed", false);
            address = snapshot.optString("deposit_addr", "").trim();
        }
        if (!available || address.isEmpty() || "null".equalsIgnoreCase(address)) {
            return error("deposit_unavailable").put("reason",
                    snapshot.optString("deposit_unavailable_reason",
                            snapshot.optString("xtu_deposit_unavailable_reason", "")));
        }

        JSONObject configBody = authenticatedBody(username, password, token)
                .put("asset", asset);
        JSONObject config = ApiClient.postProtectedWithTimeout(
                "/app/deposit", configBody, deviceAuth, token, REQUEST_TIMEOUT_MS);
        if (!"ok".equalsIgnoreCase(config.optString("msg", ""))
                || !config.optBoolean("deposit_allowed", false)) {
            return config;
        }
        return new JSONObject()
                .put("operation", "deposit")
                .put("asset", asset)
                .put("deposit_address", "XTU".equals(asset)
                        ? config.optString("deposit_to_address", address) : address)
                .put("snapshot", snapshot)
                .put("config", config);
    }

    private JSONObject requestP2pTransfer(String username, String password, String token,
                                          OneXDeviceAuth deviceAuth, String recipient,
                                          String amount) throws Exception {
        JSONObject body = new JSONObject()
                .put("sender", username)
                .put("pswd", password)
                .put("dest", recipient)
                .put("amount", amount)
                .put("tkn", token);
        return ApiClient.postProtectedWithTimeout(
                "/app/xtu-transfer", body, deviceAuth, token, REQUEST_TIMEOUT_MS);
    }

    private JSONObject requestSystemDisbursement(String username, String password, String token,
                                                  OneXDeviceAuth deviceAuth, String amount) throws Exception {
        JSONObject snapshot = ApiClient.postProtectedWithTimeout(
                "/app/user-last-stock",
                authenticatedBody(username, password, token).put("legal_language", currentLegalLanguage()),
                deviceAuth, token, REQUEST_TIMEOUT_MS);
        if (isSnapshotFailure(snapshot, snapshot.optString("msg", ""))) return snapshot;
        JSONObject freeBalance = snapshot.optJSONObject("xtu_free");
        if (freeBalance != null) {
            String availableText = freeBalance.optString("available", "0");
            if (new BigDecimal(amount).compareTo(new BigDecimal(availableText)) > 0) {
                return error("sale_insufficient_free_balance").put("available", availableText);
            }
        }
        JSONObject globalDisbursement = snapshot.optJSONObject("global_disbursement");
        if (globalDisbursement != null) {
            boolean allowed = globalDisbursement.optBoolean("individual_sale_to_onex_allowed",
                    globalDisbursement.optBoolean("onex_disbursement_allowed", true));
            if (!allowed) return error("sale_not_open");
            String minimumText = globalDisbursement.optString("individual_sale_minimum_xtu", "").trim();
            if (!minimumText.isEmpty() && !"null".equalsIgnoreCase(minimumText)
                    && new BigDecimal(amount).compareTo(new BigDecimal(minimumText)) < 0) {
                return error("sale_below_current_minimum").put("minimum", minimumText);
            }
        }
        JSONObject body = new JSONObject()
                .put("sender", username)
                .put("pswd", password)
                .put("dest", "ONEX")
                .put("amount", amount)
                .put("tkn", token);
        return ApiClient.postProtectedWithTimeout(
                "/app/xtu-transfer", body, deviceAuth, token, REQUEST_TIMEOUT_MS);
    }

    private JSONObject requestWithdrawal(String username, String password, String token,
                                         OneXDeviceAuth deviceAuth, String amount) throws Exception {
        JSONObject body = authenticatedBody(username, password, token).put("amount", amount);
        return ApiClient.postProtectedWithTimeout(
                "/app/xtu2wallet", body, deviceAuth, token, REQUEST_TIMEOUT_MS);
    }

    /** Explicit user opt-in: OneX applies eligibility and reserves seller-campaign assets. */
    private JSONObject requestSellerCampaignJoin(String username, String password, String token,
                                                  OneXDeviceAuth deviceAuth,
                                                  int sellerResPercentage) throws Exception {
        JSONObject body = authenticatedBody(username, password, token)
                .put("seller_res", sellerResPercentage);
        return ApiClient.postProtectedWithTimeout(
                "/app/join-system-sellers", body, deviceAuth, token, REQUEST_TIMEOUT_MS);
    }

    private void executeStatus(String action, String username, String password, String requestId,
                               String operationMode) {
        try {
            OneXDeviceAuth deviceAuth = new OneXDeviceAuth(getApplication(), username);
            String token = deviceAuth.loadSessionToken();
            if (token == null || token.isEmpty()) {
                finish(new ResultState(action, false, false, false,
                        error("session_missing"), true, operationMode));
                return;
            }
            JSONObject body = authenticatedBody(username, password, token);
            String path;
            if (BalanceActionActivity.ACTION_TRANSFER.equals(action)
                    && BalanceActionActivity.TRANSFER_MODE_SYSTEM_DISBURSEMENT.equals(operationMode)) {
                path = "/app/disbursement/status";
                body.put("disbursement_id", requestId);
            } else if (BalanceActionActivity.ACTION_WITHDRAW.equals(action)) {
                path = "/app/xtu2wallet/status";
                body.put("reference", requestId);
            } else {
                finish(new ResultState(action, false, false, false,
                        error("status_not_supported"), true, operationMode));
                return;
            }
            JSONObject response = ApiClient.postProtectedWithTimeout(
                    path, body, deviceAuth, token, REQUEST_TIMEOUT_MS);
            finish(new ResultState(action, false, true, false, response, true, operationMode));
        } catch (ApiClient.NetworkUnavailableException unavailable) {
            finish(new ResultState(action, false, false, true, error("network_unavailable"), true, operationMode));
        } catch (Exception exception) {
            FailureLogManager.recordRequestException(getApplication(), "OneX financial action", exception);
            finish(new ResultState(action, false, false, false,
                    error("request_failed"), true, operationMode));
        } finally {
            synchronized (this) { running = false; }
        }
    }

    private String currentLegalLanguage() {
        String language = AppLocale.primaryLanguage(getApplication());
        return "fr".equalsIgnoreCase(language) ? "fr" : "en";
    }

    private JSONObject authenticatedBody(String username, String password, String token) throws Exception {
        return new JSONObject().put("user", username).put("pswd", password).put("tkn", token);
    }

    private boolean isSuccessful(String action, String operationMode, JSONObject response) {
        if (response == null || isAuthFailure(response)) return false;
        if (BalanceActionActivity.ACTION_DEPOSIT.equals(action)) {
            return "deposit".equals(response.optString("operation"))
                    && !response.optString("deposit_address", "").isEmpty();
        }
        if (BalanceActionActivity.ACTION_TRANSFER.equals(action)) {
            if (BalanceActionActivity.TRANSFER_MODE_SYSTEM_DISBURSEMENT.equals(operationMode)) {
                return "processing".equalsIgnoreCase(response.optString("transf", ""))
                        && !response.optString("disbursement_id", "").trim().isEmpty();
            }
            return "sent".equalsIgnoreCase(response.optString("transf", ""));
        }
        if (BalanceActionActivity.ACTION_SELL.equals(action)) {
            return "ok".equalsIgnoreCase(response.optString("msg", ""))
                    && response.optInt("seller_status", 0) == 1
                    && !response.optString("campaign_id", "").trim().isEmpty();
        }
        if (BalanceActionActivity.ACTION_WITHDRAW.equals(action)) {
            return "processing".equalsIgnoreCase(response.optString("transf", ""))
                    && "queued".equalsIgnoreCase(response.optString("status", ""))
                    && !response.optString("reference", "").trim().isEmpty();
        }
        return false;
    }

    private String normalizeOperationMode(String action, String operationMode) {
        if (!BalanceActionActivity.ACTION_TRANSFER.equals(action)) return "";
        if (BalanceActionActivity.TRANSFER_MODE_SYSTEM_DISBURSEMENT.equals(operationMode)) {
            return BalanceActionActivity.TRANSFER_MODE_SYSTEM_DISBURSEMENT;
        }
        return BalanceActionActivity.TRANSFER_MODE_P2P;
    }

    private boolean isAuthFailure(JSONObject response) {
        String auth = response.optString("auth", "").toLowerCase(Locale.ROOT);
        String auths = response.optString("auths", "").toLowerCase(Locale.ROOT);
        return auth.contains("forbidden") || auth.contains("not allowed")
                || auths.contains("deactivated")
                || "forbidden request".equalsIgnoreCase(response.optString("msg", ""));
    }

    /** Detects an unsuccessful profile snapshot without treating the legacy numeric msg as an error. */
    private String endpointForAction(String action, String operationMode) {
        if (BalanceActionActivity.ACTION_DEPOSIT.equals(action)) return "/app/deposit-address";
        if (BalanceActionActivity.ACTION_TRANSFER.equals(action)) {
            return BalanceActionActivity.TRANSFER_MODE_SYSTEM_DISBURSEMENT.equals(operationMode)
                    ? "/app/disbursement" : "/app/transfer-xtu";
        }
        if (BalanceActionActivity.ACTION_SELL.equals(action)) return "/app/join-system-sellers";
        if (BalanceActionActivity.ACTION_WITHDRAW.equals(action)) return "/app/withdraw-xtu";
        return "OneX financial action";
    }

    private boolean isSnapshotFailure(JSONObject response, String message) {
        if (response == null || isAuthFailure(response)) return true;
        String normalized = message == null ? "" : message.trim().toLowerCase(Locale.ROOT);
        String errorText = response.optString("error", "").trim();
        return "error".equals(normalized) || "not allowed".equals(normalized)
                || "forbidden request".equals(normalized)
                || !errorText.isEmpty() && !"null".equalsIgnoreCase(errorText);
    }

    private JSONObject error(String code) {
        JSONObject payload = new JSONObject();
        try {
            payload.put("client_error", code);
        } catch (org.json.JSONException payloadError) {
            FailureLogManager.recordJavaException(getApplication(),
                    "Building the financial request payload", payloadError);
        }
        return payload;
    }

    private void finish(ResultState next) {
        synchronized (this) { running = false; }
        publish(next);
    }

    private void publish(ResultState next) {
        if (cleared) return;
        mainHandler.post(() -> {
            if (!cleared) result.setValue(next);
        });
    }

    @Override
    protected void onCleared() {
        cleared = true;
        executor.shutdownNow();
        mainHandler.removeCallbacksAndMessages(null);
        super.onCleared();
    }
}
