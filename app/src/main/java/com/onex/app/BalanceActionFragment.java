package com.onex.app;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.method.KeyListener;
import android.text.Spanned;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioGroup;
import android.widget.ImageButton;
import android.widget.ArrayAdapter;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.activity.OnBackPressedCallback;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import org.json.JSONObject;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.regex.Pattern;

/** Four home financial actions: deposit, transfer (P2P or OneX disbursement), seller campaign, and withdrawal. */
public final class BalanceActionFragment extends Fragment {
    private static final String ARG_ACTION = "balance_action";
    private static final Pattern AMOUNT_PATTERN = Pattern.compile("^\\d{1,30}(?:\\.\\d{1,18})?$");

    private String action;
    private BalanceActionViewModel viewModel;
    private boolean debugPreview;
    private View root;
    private TextView heading;
    private TextView rules;
    private View feeDisclosureCard;
    private TextView feeDisclosureText;
    private BalanceActionViewModel.FeeDisclosureState feeDisclosureState;
    private TextView depositAssetLabel;
    private TextView errorText;
    private TextInputLayout recipientLayout;
    private View recipientRow;
    private TextInputLayout amountLayout;
    private TextInputLayout passwordLayout;
    private MaterialAutoCompleteTextView recipientInput;
    private View amountRow;
    private android.widget.ImageButton scanRecipientButton;
    private ArrayAdapter<String> recipientSuggestionsAdapter;
    private ActivityResultLauncher<Intent> qrScannerLauncher;
    private static final String RECENT_RECIPIENTS_KEY_PREFIX = "recent_p2p_recipients_v1_";
    private static final Pattern QR_USERNAME_PATTERN = Pattern.compile("^[A-Z0-9._-]{1,30}$");
    private TextInputEditText amountInput;
    private TextInputEditText passwordInput;
    private RadioGroup depositAssetGroup;
    private MaterialButton submitButton;
    private MaterialButton copyAddressButton;
    private MaterialButton statusButton;
    private View resultCard;
    private TextView resultTitle;
    private TextView resultText;
    private TextView faqHint;
    private View depositPrivacyCard;
    private View depositReserveCard;
    private View depositAddressCard;
    private View depositRulesCard;
    private TextView depositReserveValue;
    private TextView depositReserveStatus;
    private TextView depositAddressStatus;
    private TextView depositAddressValue;
    private TextView depositAddressDetails;
    private TextView depositRulesText;
    private TextView depositModesHint;
    private ImageButton depositCopyIcon;
    private TextView disbursementStatusText;
    private View sellerResCard;
    private MaterialButtonToggleGroup sellerResFirstRow;
    private MaterialButtonToggleGroup sellerResSecondRow;
    private TextView sellerResPreview;
    private TextView sellerMarketInfo;
    private int selectedSellerRes = 50;
    private boolean updatingSellerResButtons;
    private boolean sellerResSelectionTouched;
    private BalanceActionViewModel.SellerCampaignPreferenceState sellerPreferenceState;
    private final Handler depositRefreshHandler = new Handler(Looper.getMainLooper());
    private final Handler sellerCancellationHandler = new Handler(Looper.getMainLooper());
    private final Runnable sellerCancellationEligibilityRefreshRunnable = () -> {
        if (!isAdded() || !isResumed() || !BalanceActionActivity.ACTION_SELL_CANCEL.equals(action)
                || viewModel == null || debugPreview) return;
        viewModel.refreshSellerCampaignPreference();
    };
    private final Runnable depositRefreshRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isAdded() || !isResumed() || !BalanceActionActivity.ACTION_DEPOSIT.equals(action)
                    || viewModel == null || debugPreview) return;
            viewModel.refreshDepositOverview(false);
            depositRefreshHandler.postDelayed(this, 60_000L);
        }
    };
    private KeyListener recipientEditableKeyListener;
    private String latestRequestId = "";
    private String latestCopyAddress = "";
    private String latestOperationMode = BalanceActionActivity.TRANSFER_MODE_P2P;

    public static BalanceActionFragment newInstance(String action) {
        BalanceActionFragment fragment = new BalanceActionFragment();
        Bundle arguments = new Bundle();
        arguments.putString(ARG_ACTION, action);
        fragment.setArguments(arguments);
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        qrScannerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null
                            || !isAdded() || recipientInput == null) return;
                    String qrValue = result.getData().getStringExtra(QrScannerActivity.EXTRA_QR_VALUE);
                    applyScannedRecipient(qrValue);
                });
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_balance_action, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        root = view;
        debugPreview = requireActivity() instanceof BalanceActionActivity
                && ((BalanceActionActivity) requireActivity()).isDebugPreview();
        action = getArguments() == null ? null : getArguments().getString(ARG_ACTION);
        if (!BalanceActionActivity.isSupportedAction(action)) {
            requireActivity().finish();
            return;
        }
        viewModel = new ViewModelProvider(this).get(BalanceActionViewModel.class);
        bindViews(view);
        configureAction();
        requireActivity().getOnBackPressedDispatcher().addCallback(
                getViewLifecycleOwner(), new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        if (viewModel != null && viewModel.isRunning()) {
                            Snackbar.make(root, R.string.balance_action_sending, Snackbar.LENGTH_LONG).show();
                            return;
                        }
                        setEnabled(false);
                        requireActivity().getOnBackPressedDispatcher().onBackPressed();
                    }
                });
        viewModel.getResult().observe(getViewLifecycleOwner(), this::renderResult);
        viewModel.getDepositOverviewResult().observe(getViewLifecycleOwner(), this::renderDepositOverview);
        viewModel.getFeeDisclosureResult().observe(getViewLifecycleOwner(), this::renderFeeDisclosure);
        viewModel.getDisbursementStatusResult().observe(
                getViewLifecycleOwner(), this::renderDisbursementStatus);
        viewModel.getSellerCampaignPreferenceResult().observe(
                getViewLifecycleOwner(), this::renderSellerCampaignPreference);
        if (BalanceActionActivity.ACTION_SELL.equals(action)) {
            selectSellerRes(debugPreview ? 50 : viewModel.getCachedSellerResPercentage());
            if (!debugPreview) viewModel.refreshSellerCampaignPreference();
        } else if (BalanceActionActivity.ACTION_SELL_CANCEL.equals(action)) {
            submitButton.setEnabled(false);
            if (!debugPreview) viewModel.refreshSellerCampaignPreference();
        }
    }

    private void bindViews(View view) {
        heading = view.findViewById(R.id.tvBalanceActionHeading);
        rules = view.findViewById(R.id.tvBalanceActionRules);
        feeDisclosureCard = view.findViewById(R.id.cardBalanceActionFees);
        feeDisclosureText = view.findViewById(R.id.tvBalanceActionFees);
        depositAssetLabel = view.findViewById(R.id.tvDepositAssetLabel);
        errorText = view.findViewById(R.id.tvBalanceActionError);
        recipientLayout = view.findViewById(R.id.tilBalanceActionRecipient);
        recipientRow = view.findViewById(R.id.layoutBalanceActionRecipientRow);
        amountLayout = view.findViewById(R.id.tilBalanceActionAmount);
        passwordLayout = view.findViewById(R.id.tilBalanceActionPassword);
        recipientInput = view.findViewById(R.id.etBalanceActionRecipient);
        amountRow = view.findViewById(R.id.layoutBalanceActionAmountRow);
        scanRecipientButton = view.findViewById(R.id.btnBalanceActionScanRecipient);
        recipientEditableKeyListener = recipientInput.getKeyListener();
        amountInput = view.findViewById(R.id.etBalanceActionAmount);
        faqHint = view.findViewById(R.id.tvBalanceActionFaqHint);
        faqHint.setOnClickListener(v -> openFaq());
        depositPrivacyCard = view.findViewById(R.id.cardDepositPrivacy);
        depositReserveCard = view.findViewById(R.id.cardDepositReserve);
        depositAddressCard = view.findViewById(R.id.cardDepositAddress);
        depositRulesCard = view.findViewById(R.id.cardDepositRules);
        depositReserveValue = view.findViewById(R.id.tvDepositReserveValue);
        depositReserveStatus = view.findViewById(R.id.tvDepositReserveStatus);
        depositAddressStatus = view.findViewById(R.id.tvDepositAddressStatus);
        depositAddressValue = view.findViewById(R.id.tvDepositAddressValue);
        depositAddressDetails = view.findViewById(R.id.tvDepositAddressDetails);
        depositRulesText = view.findViewById(R.id.tvDepositRulesText);
        
        depositModesHint = view.findViewById(R.id.tvDepositModesHint);
        depositCopyIcon = view.findViewById(R.id.btnDepositCopyIcon);
        disbursementStatusText = view.findViewById(R.id.tvBalanceActionDisbursementStatus);
        sellerResCard = view.findViewById(R.id.cardSellerResSelection);
        sellerResFirstRow = view.findViewById(R.id.groupSellerResFirstRow);
        sellerResSecondRow = view.findViewById(R.id.groupSellerResSecondRow);
        sellerResPreview = view.findViewById(R.id.tvSellerResPreview);
        sellerMarketInfo = view.findViewById(R.id.tvSellerMarketInfo);
        passwordInput = view.findViewById(R.id.etBalanceActionPassword);
        depositAssetGroup = view.findViewById(R.id.groupDepositAsset);
        submitButton = view.findViewById(R.id.btnBalanceActionSubmit);
        copyAddressButton = view.findViewById(R.id.btnBalanceActionCopyAddress);
        statusButton = view.findViewById(R.id.btnBalanceActionStatus);
        resultCard = view.findViewById(R.id.cardBalanceActionResult);
        resultTitle = view.findViewById(R.id.tvBalanceActionResultTitle);
        resultText = view.findViewById(R.id.tvBalanceActionResult);

        amountInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(49),
                new DecimalAmountInputFilter()});
        passwordInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16)});
        passwordInput.setSaveEnabled(false);
        recipientInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(30)});
        setupRecipientAutocomplete();
        scanRecipientButton.setOnClickListener(v -> openRecipientQrScanner());
        submitButton.setOnClickListener(v -> onSubmitClicked());
        statusButton.setOnClickListener(v -> onStatusClicked());
        copyAddressButton.setOnClickListener(v -> copyDepositAddress());
        depositCopyIcon.setOnClickListener(v -> copyDepositAddress());
        depositAssetGroup.setOnCheckedChangeListener((group, checkedId) -> {
            BalanceActionViewModel.DepositOverviewState state = viewModel == null
                    ? null : viewModel.getDepositOverviewResult().getValue();
            renderDepositRules(state);
            renderDepositOverview(state);
            renderFeeDisclosure(feeDisclosureState);
        });
        sellerResFirstRow.addOnButtonCheckedListener((group, checkedId, isChecked) ->
                onSellerResButtonChecked(group, checkedId, isChecked));
        sellerResSecondRow.addOnButtonCheckedListener((group, checkedId, isChecked) ->
                onSellerResButtonChecked(group, checkedId, isChecked));
    }

    private void configureAction() {
        int titleRes;
        int rulesRes;
        int submitRes;
        switch (action) {
            case BalanceActionActivity.ACTION_DEPOSIT:
                titleRes = R.string.balance_action_title_deposit;
                rulesRes = R.string.balance_action_rules_deposit;
                submitRes = R.string.balance_action_refresh_deposit_overview;
                depositPrivacyCard.setVisibility(View.VISIBLE);
                depositAssetLabel.setVisibility(View.VISIBLE);
                depositAssetGroup.setVisibility(View.VISIBLE);
                if (depositModesHint != null) depositModesHint.setVisibility(View.VISIBLE);
                depositReserveCard.setVisibility(View.VISIBLE);
                depositAddressCard.setVisibility(View.VISIBLE);
                depositRulesCard.setVisibility(View.VISIBLE);
                viewRulesCardVisibility(false);
                passwordLayout.setVisibility(View.GONE);
                resultCard.setVisibility(View.GONE);
                copyAddressButton.setVisibility(View.GONE);
                statusButton.setVisibility(View.GONE);
                heading.setText(R.string.balance_action_heading_deposit);
                depositReserveValue.setText(R.string.balance_action_deposit_reserve_loading);
                depositReserveStatus.setText(R.string.balance_action_deposit_reserve_note);
                depositAddressStatus.setText(R.string.balance_action_deposit_address_loading);
                depositAddressStatus.setBackgroundResource(R.drawable.bg_disbursement_unavailable);
                depositAddressValue.setVisibility(View.GONE);
                depositCopyIcon.setVisibility(View.GONE);
                renderDepositRules(null);
                renderDepositOverview(viewModel.getDepositOverviewResult().getValue());
                break;
            case BalanceActionActivity.ACTION_TRANSFER:
                boolean systemMode = isSystemDisbursementMode();
                titleRes = systemMode ? R.string.balance_action_title_disbursement
                        : R.string.balance_action_title_transfer;
                rulesRes = systemMode ? R.string.balance_action_rules_transfer_system
                        : R.string.balance_action_rules_transfer;
                submitRes = systemMode ? R.string.balance_action_submit_system_sale
                        : R.string.balance_action_submit_transfer;
                amountRow.setVisibility(View.VISIBLE);
                amountLayout.setVisibility(View.VISIBLE);
                heading.setText(systemMode ? R.string.balance_action_heading_transfer_system
                        : R.string.balance_action_heading_transfer);
                break;
            case BalanceActionActivity.ACTION_SELL:
                titleRes = R.string.balance_action_title_sell;
                rulesRes = R.string.balance_action_rules_sell;
                submitRes = R.string.balance_action_submit_sale;
                heading.setText(R.string.balance_action_heading_sell);
                sellerResCard.setVisibility(View.VISIBLE);
                if (sellerMarketInfo != null) {
                    sellerMarketInfo.setText(R.string.balance_action_seller_market_intro);
                }
                break;
            case BalanceActionActivity.ACTION_SELL_CANCEL:
                titleRes = R.string.balance_action_title_seller_cancel;
                rulesRes = R.string.balance_action_rules_seller_cancel;
                submitRes = R.string.balance_action_submit_seller_cancel;
                heading.setText(R.string.balance_action_heading_seller_cancel);
                sellerResCard.setVisibility(View.GONE);
                feeDisclosureCard.setVisibility(View.GONE);
                submitButton.setEnabled(false);
                break;
            case BalanceActionActivity.ACTION_WITHDRAW:
                titleRes = R.string.balance_action_title_withdraw;
                rulesRes = R.string.balance_action_rules_withdraw;
                submitRes = R.string.balance_action_submit_withdraw;
                amountRow.setVisibility(View.VISIBLE);
                amountLayout.setVisibility(View.VISIBLE);
                scanRecipientButton.setVisibility(View.GONE);
                heading.setText(R.string.balance_action_heading_withdraw);
                break;
            default:
                requireActivity().finish();
                return;
        }
        if (!BalanceActionActivity.ACTION_DEPOSIT.equals(action)) {
            depositPrivacyCard.setVisibility(View.GONE);
            depositAssetLabel.setVisibility(View.GONE);
            depositAssetGroup.setVisibility(View.GONE);
            if (depositModesHint != null) depositModesHint.setVisibility(View.GONE);
            depositReserveCard.setVisibility(View.GONE);
            depositAddressCard.setVisibility(View.GONE);
            depositRulesCard.setVisibility(View.GONE);
            viewRulesCardVisibility(true);
            passwordLayout.setVisibility(View.VISIBLE);
        }
        if (BalanceActionActivity.ACTION_TRANSFER.equals(action)) {
            boolean systemMode = isSystemDisbursementMode();
            disbursementStatusText.setVisibility(systemMode ? View.VISIBLE : View.GONE);
            if (systemMode) {
                renderDisbursementStatus(new BalanceActionViewModel.DisbursementStatusState(
                        !debugPreview, !debugPreview && viewModel.getCachedDisbursementAvailability(), false));
            }
        } else {
            disbursementStatusText.setVisibility(View.GONE);
        }
        rules.setText(rulesRes);
        submitButton.setText(submitRes);
        if (debugPreview && BalanceActionActivity.ACTION_DEPOSIT.equals(action)) {
            depositReserveValue.setText(R.string.debug_preview_not_available);
            depositAddressStatus.setText(R.string.debug_preview_not_available);
            depositAddressValue.setVisibility(View.GONE);
            depositCopyIcon.setVisibility(View.GONE);
        }
        requireActivity().setTitle(titleRes);
        if (BalanceActionActivity.ACTION_TRANSFER.equals(action)) updateTransferModeUi();
        if (!BalanceActionActivity.ACTION_SELL_CANCEL.equals(action)) {
            renderFeeDisclosure(viewModel.getFeeDisclosureResult().getValue());
        }
    }

    private void openFaq() {
        if (!isAdded()) return;
        Intent faqIntent = new Intent(requireContext(), FaqActivity.class);
        if (requireActivity() instanceof BalanceActionActivity) {
            DebugPreview.propagate(requireActivity().getIntent(), faqIntent);
        }
        startActivity(faqIntent);
    }

    private void viewRulesCardVisibility(boolean visible) {
        View card = root == null ? null : root.findViewById(R.id.cardBalanceActionRules);
        if (card != null) card.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void onSellerResButtonChecked(MaterialButtonToggleGroup source, int checkedId,
                                          boolean isChecked) {
        if (updatingSellerResButtons) return;
        if (!isChecked) {
            // Recheck only if both rows remain empty after the toggle-group finishes its update.
            source.post(() -> {
                if (!isAdded() || getView() == null || sellerResFirstRow == null
                        || sellerResSecondRow == null || updatingSellerResButtons) return;
                if (sellerResFirstRow.getCheckedButtonId() == View.NO_ID
                        && sellerResSecondRow.getCheckedButtonId() == View.NO_ID) {
                    selectSellerRes(selectedSellerRes);
                }
            });
            return;
        }
        updatingSellerResButtons = true;
        MaterialButtonToggleGroup other = source == sellerResFirstRow
                ? sellerResSecondRow : sellerResFirstRow;
        other.clearChecked();
        updatingSellerResButtons = false;
        int percentage = sellerResForButtonId(checkedId);
        if (!BalanceActionViewModel.isAllowedSellerRes(percentage)) return;
        selectedSellerRes = percentage;
        sellerResSelectionTouched = true;
        updateSellerResPreview();
    }

    private int sellerResForButtonId(int buttonId) {
        if (buttonId == R.id.btnSellerRes50) return 50;
        if (buttonId == R.id.btnSellerRes60) return 60;
        if (buttonId == R.id.btnSellerRes70) return 70;
        if (buttonId == R.id.btnSellerRes80) return 80;
        if (buttonId == R.id.btnSellerRes90) return 90;
        if (buttonId == R.id.btnSellerRes100) return 100;
        return -1;
    }

    private int sellerResButtonId(int percentage) {
        switch (percentage) {
            case 50: return R.id.btnSellerRes50;
            case 60: return R.id.btnSellerRes60;
            case 70: return R.id.btnSellerRes70;
            case 80: return R.id.btnSellerRes80;
            case 90: return R.id.btnSellerRes90;
            case 100: return R.id.btnSellerRes100;
            default: return R.id.btnSellerRes50;
        }
    }

    private void selectSellerRes(int percentage) {
        if (!BalanceActionViewModel.isAllowedSellerRes(percentage)) percentage = 50;
        selectedSellerRes = percentage;
        updatingSellerResButtons = true;
        sellerResFirstRow.clearChecked();
        sellerResSecondRow.clearChecked();
        int buttonId = sellerResButtonId(percentage);
        if (percentage <= 70) sellerResFirstRow.check(buttonId);
        else sellerResSecondRow.check(buttonId);
        updatingSellerResButtons = false;
        updateSellerResPreview();
    }

    private void renderSellerCampaignPreference(
            BalanceActionViewModel.SellerCampaignPreferenceState state) {
        if (!isAdded() || state == null) return;
        sellerPreferenceState = state;
        if (BalanceActionActivity.ACTION_SELL_CANCEL.equals(action)) {
            renderSellerCancellationAvailability(state);
            return;
        }
        if (!BalanceActionActivity.ACTION_SELL.equals(action)) return;
        if (!sellerResSelectionTouched && state.serverConfirmed) {
            selectSellerRes(state.selectedPercentage);
        } else {
            updateSellerResPreview();
        }
        setSellerResButtonsEnabled(!state.loading && !state.campaignActive
                && !(state.sellerMarketStatusKnown && state.sellerMarketSuspended));
    }

    private void renderSellerCancellationAvailability(
            BalanceActionViewModel.SellerCampaignPreferenceState state) {
        if (submitButton == null || rules == null) return;
        if (!state.campaignActive || state.sellerReserveConsumed || state.sellerCancellationEligible
                || !state.sellerCancellationKnown || state.loading || !state.serverConfirmed) {
            sellerCancellationHandler.removeCallbacks(sellerCancellationEligibilityRefreshRunnable);
        }
        boolean enabled = state.serverConfirmed && !state.loading && state.campaignActive
                && state.sellerCancellationKnown && state.sellerCancellationEligible;
        submitButton.setEnabled(enabled);
        if (state.loading || !state.serverConfirmed) {
            rules.setText(R.string.balance_action_seller_cancel_status_checking);
        } else if (!state.campaignActive) {
            rules.setText(R.string.balance_action_seller_cancel_not_active);
        } else if (!state.sellerCancellationKnown) {
            rules.setText(R.string.balance_action_seller_cancel_status_unavailable);
        } else if (state.sellerReserveConsumed) {
            sellerCancellationHandler.removeCallbacks(sellerCancellationEligibilityRefreshRunnable);
            rules.setText(R.string.balance_action_seller_cancel_reserve_used);
        } else if (state.getSellerCancellationRemainingMsNow() > 0L) {
            long remainingMs = state.getSellerCancellationRemainingMsNow();
            long remainingMinutes = (remainingMs + 59_999L) / 60_000L;
            rules.setText(getString(R.string.balance_action_seller_cancel_wait,
                    Math.max(1L, remainingMinutes)));
            sellerCancellationHandler.removeCallbacks(sellerCancellationEligibilityRefreshRunnable);
            sellerCancellationHandler.postDelayed(sellerCancellationEligibilityRefreshRunnable,
                    remainingMs + 300L);
        } else if (state.sellerCancellationEligible) {
            sellerCancellationHandler.removeCallbacks(sellerCancellationEligibilityRefreshRunnable);
            rules.setText(R.string.balance_action_rules_seller_cancel);
        } else {
            rules.setText(R.string.balance_action_seller_cancel_status_unavailable);
        }
    }

    private void updateSellerResPreview() {
        if (sellerResPreview == null || !isAdded()) return;
        if (sellerPreferenceState != null && sellerPreferenceState.campaignActive) {
            sellerResPreview.setText(R.string.balance_action_seller_campaign_selection_locked);
            return;
        }
        if (sellerPreferenceState != null && sellerPreferenceState.sellerMarketSuspended
                && sellerPreferenceState.getSellerMarketRemainingMsNow() > 0L) {
            sellerResPreview.setText(R.string.balance_action_seller_market_temporarily_suspended);
            return;
        }
        BalanceActionViewModel.SellerReservePreview preview = sellerPreferenceState == null
                ? null : sellerPreferenceState.previews.get(selectedSellerRes);
        if (preview != null && !preview.reservedInitialAsset.isEmpty()
                && !preview.reservedValueXtu.isEmpty()) {
            sellerResPreview.setText(getString(R.string.balance_action_seller_preview_format,
                    selectedSellerRes,
                    formatXtuAmount(preview.reservedInitialAsset),
                    formatXtuAmount(preview.reservedValueXtu)));
        } else if (sellerPreferenceState != null && sellerPreferenceState.loading) {
            sellerResPreview.setText(R.string.balance_action_seller_preview_loading);
        } else if (sellerPreferenceState != null && sellerPreferenceState.networkUnavailable) {
            sellerResPreview.setText(R.string.balance_action_seller_preview_offline);
        } else {
            sellerResPreview.setText(R.string.balance_action_seller_preview_unavailable);
        }
    }

    private void setSellerResButtonsEnabled(boolean enabled) {
        if (sellerResFirstRow == null || sellerResSecondRow == null) return;
        sellerResFirstRow.setEnabled(enabled);
        sellerResSecondRow.setEnabled(enabled);
        for (int index = 0; index < sellerResFirstRow.getChildCount(); index++) {
            sellerResFirstRow.getChildAt(index).setEnabled(enabled);
        }
        for (int index = 0; index < sellerResSecondRow.getChildCount(); index++) {
            sellerResSecondRow.getChildAt(index).setEnabled(enabled);
        }
    }

    private String getSellerResConfirmationText(int percentage) {
        BalanceActionViewModel.SellerReservePreview preview = sellerPreferenceState == null
                ? null : sellerPreferenceState.previews.get(percentage);
        if (preview == null || preview.reservedValueXtu.isEmpty()) {
            return getString(R.string.balance_action_confirm_seller_campaign_no_preview, percentage);
        }
        return getString(R.string.balance_action_confirm_seller_campaign, percentage,
                formatXtuAmount(preview.reservedValueXtu));
    }

    private String getSelectedTransferMode() {
        if (!(requireActivity() instanceof BalanceActionActivity)) {
            return BalanceActionActivity.TRANSFER_MODE_P2P;
        }
        return ((BalanceActionActivity) requireActivity()).getTransferMode();
    }

    private boolean isSystemDisbursementMode() {
        return BalanceActionActivity.TRANSFER_MODE_SYSTEM_DISBURSEMENT.equals(getSelectedTransferMode());
    }

    private void updateTransferModeUi() {
        if (recipientLayout == null || amountLayout == null || !isAdded()) return;
        boolean systemMode = isSystemDisbursementMode();

        if (systemMode) {
            recipientInput.dismissDropDown();
            recipientInput.setAdapter(null);
            scanRecipientButton.setVisibility(View.GONE);
            if (recipientInput.getKeyListener() != null) {
                recipientEditableKeyListener = recipientInput.getKeyListener();
                recipientInput.setKeyListener(null);
            }
            recipientInput.setText("ONEX");
            recipientInput.setFocusable(false);
            recipientInput.setFocusableInTouchMode(false);
            recipientInput.setClickable(false);
            recipientInput.setLongClickable(false);
            recipientInput.setCursorVisible(false);
        } else {
            recipientInput.setAdapter(recipientSuggestionsAdapter);
            scanRecipientButton.setVisibility(View.VISIBLE);
            if (recipientInput.getKeyListener() == null && recipientEditableKeyListener != null) {
                recipientInput.setKeyListener(recipientEditableKeyListener);
            }
            recipientInput.setFocusable(true);
            recipientInput.setFocusableInTouchMode(true);
            recipientInput.setClickable(true);
            recipientInput.setLongClickable(true);
            recipientInput.setCursorVisible(true);
        }
        recipientLayout.setError(null);
        amountLayout.setError(null);
        recipientRow.setVisibility(View.VISIBLE);
        recipientLayout.setVisibility(View.VISIBLE);
        recipientLayout.setHint(systemMode
                ? R.string.balance_action_recipient_system_hint
                : R.string.balance_action_recipient);
        amountLayout.setVisibility(View.VISIBLE);
        disbursementStatusText.setVisibility(systemMode ? View.VISIBLE : View.GONE);
        heading.setText(systemMode
                ? R.string.balance_action_heading_transfer_system
                : R.string.balance_action_heading_transfer);
        rules.setText(systemMode
                ? R.string.balance_action_rules_transfer_system
                : R.string.balance_action_rules_transfer);
        submitButton.setText(systemMode
                ? R.string.balance_action_submit_system_sale
                : R.string.balance_action_submit_transfer);
        submitButton.setEnabled(!systemMode);
        if (systemMode) {
            renderDisbursementStatus(new BalanceActionViewModel.DisbursementStatusState(
                    !debugPreview, !debugPreview && viewModel.getCachedDisbursementAvailability(), false));
        }
        resultCard.setVisibility(View.GONE);
        statusButton.setVisibility(View.GONE);
        latestRequestId = "";
        renderFeeDisclosure(feeDisclosureState);
    }

    private void setupRecipientAutocomplete() {
        if (!isAdded() || recipientInput == null) return;
        recipientSuggestionsAdapter = new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_dropdown_item_1line, readRecentRecipients());
        recipientInput.setThreshold(1);
        recipientInput.setAdapter(recipientSuggestionsAdapter);
        recipientInput.setOnFocusChangeListener((view, hasFocus) -> {
            if (hasFocus && !isSystemDisbursementMode() && recipientInput.length() > 0) {
                recipientInput.showDropDown();
            }
        });
    }

    private java.util.List<String> readRecentRecipients() {
        java.util.ArrayList<String> recipients = new java.util.ArrayList<>();
        if (!isAdded()) return recipients;
        String own = debugPreview ? DebugPreview.PREVIEW_USERNAME
                : (viewModel == null || viewModel.getLastUsername() == null
                ? "" : viewModel.getLastUsername().trim().toUpperCase(Locale.ROOT));
        String key = RECENT_RECIPIENTS_KEY_PREFIX + own;
        android.content.SharedPreferences preferences = requireContext().getSharedPreferences(
                "onex_app_preferences", Context.MODE_PRIVATE);
        String saved = preferences.getString(key, "");
        if (saved == null || saved.isEmpty()) return recipients;

        // Sanitize old preferences as well: ONEX is a system destination, never a P2P contact.
        for (String item : saved.split("\n")) {
            String value = item.trim().toUpperCase(Locale.ROOT);
            if (value.isEmpty() || "ONEX".equals(value) || value.equals(own)
                    || value.length() > 30 || !QR_USERNAME_PATTERN.matcher(value).matches()) {
                continue;
            }
            if (!recipients.contains(value)) recipients.add(value);
        }

        StringBuilder cleaned = new StringBuilder();
        for (String value : recipients) {
            if (cleaned.length() > 0) cleaned.append('\n');
            cleaned.append(value);
        }
        String sanitized = cleaned.toString();
        if (!sanitized.equals(saved)) {
            preferences.edit().putString(key, sanitized).apply();
        }
        return recipients;
    }

    private void rememberSuccessfulP2pRecipient() {
        if (!isAdded() || recipientInput == null || viewModel == null) return;
        String recipient = valueOf(recipientInput).trim().toUpperCase(Locale.ROOT);
        String lastUsername = viewModel.getLastUsername();
        String own = lastUsername == null ? "" : lastUsername.trim().toUpperCase(Locale.ROOT);
        if (recipient.isEmpty() || recipient.length() > 30 || recipient.equals(own)
                || "ONEX".equals(recipient)
                || !QR_USERNAME_PATTERN.matcher(recipient).matches()) return;
        java.util.LinkedHashSet<String> unique = new java.util.LinkedHashSet<>();
        unique.add(recipient);
        unique.addAll(readRecentRecipients());
        StringBuilder encoded = new StringBuilder();
        for (String value : unique) {
            if (encoded.length() > 0) encoded.append('\n');
            encoded.append(value);
        }
        String key = RECENT_RECIPIENTS_KEY_PREFIX + own;
        requireContext().getSharedPreferences("onex_app_preferences", Context.MODE_PRIVATE)
                .edit().putString(key, encoded.toString()).apply();
        if (recipientSuggestionsAdapter != null) {
            recipientSuggestionsAdapter.clear();
            recipientSuggestionsAdapter.addAll(readRecentRecipients());
            recipientSuggestionsAdapter.notifyDataSetChanged();
        }
    }

    private void openRecipientQrScanner() {
        if (!isAdded() || !BalanceActionActivity.ACTION_TRANSFER.equals(action)
                || isSystemDisbursementMode()) return;
        qrScannerLauncher.launch(new Intent(requireContext(), QrScannerActivity.class));
    }

    private void applyScannedRecipient(String rawValue) {
        if (!isAdded() || recipientInput == null || isSystemDisbursementMode()) return;
        String recipient = rawValue == null ? "" : rawValue.trim().toUpperCase(Locale.ROOT);
        if (recipient.isEmpty() || !QR_USERNAME_PATTERN.matcher(recipient).matches()) {
            Snackbar.make(root, R.string.qr_scan_invalid_username, Snackbar.LENGTH_LONG).show();
            return;
        }
        String own = debugPreview ? DebugPreview.PREVIEW_USERNAME
                : (viewModel == null ? ""
                : viewModel.getLastUsername().trim().toUpperCase(Locale.ROOT));
        if (recipient.equals(own) || "ONEX".equals(recipient)) {
            recipientLayout.setError(getString(R.string.balance_action_recipient_same));
            recipientInput.requestFocus();
            return;
        }
        recipientLayout.setError(null);
        recipientInput.setText(recipient, false);
        recipientInput.setSelection(recipientInput.length());
    }

    @Override
    public void onResume() {
        super.onResume();
        if (viewModel == null || debugPreview) {
            renderFeeDisclosure(feeDisclosureState);
            return;
        }
        if (BalanceActionActivity.ACTION_SELL_CANCEL.equals(action)) {
            viewModel.refreshSellerCampaignPreference();
        } else {
            viewModel.refreshFeeDisclosure(false);
        }
        if (BalanceActionActivity.ACTION_DEPOSIT.equals(action)) {
            viewModel.refreshDepositOverview(true);
            depositRefreshHandler.removeCallbacks(depositRefreshRunnable);
            depositRefreshHandler.postDelayed(depositRefreshRunnable, 60_000L);
        } else if (BalanceActionActivity.ACTION_TRANSFER.equals(action)
                && isSystemDisbursementMode()) {
            viewModel.refreshDisbursementAvailability();
        }
    }

    @Override
    public void onPause() {
        depositRefreshHandler.removeCallbacks(depositRefreshRunnable);
        sellerCancellationHandler.removeCallbacks(sellerCancellationEligibilityRefreshRunnable);
        super.onPause();
    }

    private void renderDepositOverview(BalanceActionViewModel.DepositOverviewState state) {
        if (!isAdded() || state == null || !BalanceActionActivity.ACTION_DEPOSIT.equals(action)
                || depositReserveValue == null) return;

        String reserve = state.availableReserveXtu;
        if (reserve.matches("\\d{1,30}(?:\\.\\d{1,18})?")) {
            depositReserveValue.setText(getString(R.string.balance_action_deposit_reserve_value,
                    formatXtuAmount(reserve)));
            String note = getString(R.string.balance_action_deposit_reserve_note);
            if (state.lastUpdatedAtMs > 0L) {
                java.text.DateFormat timeFormat = android.text.format.DateFormat.getTimeFormat(requireContext());
                note += "\n" + getString(R.string.balance_action_deposit_reserve_last_sync,
                        timeFormat.format(new java.util.Date(state.lastUpdatedAtMs)));
            }
            depositReserveStatus.setText(note);
        } else if (state.loading) {
            depositReserveValue.setText(R.string.balance_action_deposit_reserve_loading);
            depositReserveStatus.setText(R.string.balance_action_deposit_reserve_note);
        } else {
            depositReserveValue.setText(R.string.balance_action_deposit_reserve_unavailable);
            depositReserveStatus.setText(R.string.balance_action_deposit_reserve_note);
        }

        if (state.loading && !state.snapshotAvailable) {
            depositAddressStatus.setText(R.string.balance_action_deposit_address_loading);
            depositAddressStatus.setBackgroundResource(R.drawable.bg_disbursement_unavailable);
            depositAddressValue.setVisibility(View.GONE);
            depositCopyIcon.setVisibility(View.GONE);
            depositAddressDetails.setText("");
            latestCopyAddress = "";
            renderDepositRules(null);
            return;
        }
        if (!state.snapshotAvailable) {
            int message = state.networkUnavailable
                    ? R.string.balance_action_deposit_address_offline
                    : R.string.balance_action_deposit_address_unavailable;
            depositAddressStatus.setText(message);
            depositAddressStatus.setBackgroundResource(R.drawable.bg_disbursement_unavailable);
            depositAddressValue.setVisibility(View.GONE);
            depositCopyIcon.setVisibility(View.GONE);
            depositAddressDetails.setText(R.string.balance_action_deposit_address_missing);
            latestCopyAddress = "";
            renderDepositRules(null);
            return;
        }

        if (state.networkUnavailable) {
            depositAddressStatus.setText(R.string.balance_action_deposit_address_offline);
            depositAddressStatus.setBackgroundResource(R.drawable.bg_disbursement_unavailable);
            depositAddressValue.setVisibility(View.GONE);
            depositCopyIcon.setVisibility(View.GONE);
            depositAddressDetails.setText(R.string.balance_action_deposit_address_missing);
            latestCopyAddress = "";
            renderDepositRules(state);
            return;
        }

        boolean xtu = depositAssetGroup.getCheckedRadioButtonId() == R.id.rbDepositXtu;
        boolean allowed = xtu ? state.xtuAllowed : state.bscUsdAllowed;
        String address = xtu ? state.xtuAddress : state.bscUsdAddress;
        String network = xtu ? state.xtuNetwork : state.depositNetwork;
        String token = xtu ? "XTU" : (state.depositToken.isEmpty() ? "Binance-Peg BSC-USD" : state.depositToken);
        String contract = xtu ? state.xtuTokenContract : state.depositTokenContract;
        String chainId = xtu ? "56" : (state.depositChainId.isEmpty() ? "56" : state.depositChainId);

        if (allowed && isValidDepositAddress(address)) {
            depositAddressStatus.setText(R.string.balance_action_deposit_address_available);
            depositAddressStatus.setBackgroundResource(R.drawable.bg_disbursement_enabled);
            depositAddressValue.setText(address);
            depositAddressValue.setVisibility(View.VISIBLE);
            depositCopyIcon.setVisibility(View.VISIBLE);
            latestCopyAddress = address;
        } else {
            depositAddressStatus.setText(state.networkUnavailable
                    ? R.string.balance_action_deposit_address_offline
                    : R.string.balance_action_deposit_address_unavailable);
            depositAddressStatus.setBackgroundResource(R.drawable.bg_disbursement_unavailable);
            depositAddressValue.setVisibility(View.GONE);
            depositCopyIcon.setVisibility(View.GONE);
            latestCopyAddress = "";
        }

        StringBuilder details = new StringBuilder();
        details.append(getString(R.string.balance_action_deposit_network_format, network, chainId));
        details.append("\n").append(getString(R.string.balance_action_asset)).append(": ").append(token);
        if (!contract.isEmpty()) {
            details.append("\n").append(getString(R.string.balance_action_deposit_contract_format, contract));
        }
        if (xtu && !state.xtuSenderWallet.isEmpty()) {
            details.append("\n").append(getString(R.string.balance_action_deposit_sender_wallet_format,
                    state.xtuSenderWallet));
        }
        if (!allowed) {
            String reason = xtu ? state.xtuUnavailableReason : state.depositUnavailableReason;
            details.append("\n").append(reason != null && reason.toLowerCase(Locale.ROOT).contains("scanner")
                    ? getString(R.string.balance_action_deposit_unavailable_reason_scanner)
                    : getString(R.string.balance_action_deposit_address_missing));
        }
        depositAddressDetails.setText(details.toString());
        renderDepositRules(state);
    }

    private void renderDepositRules(@Nullable BalanceActionViewModel.DepositOverviewState state) {
        boolean xtu = depositAssetGroup.getCheckedRadioButtonId() == R.id.rbDepositXtu;
        if (state == null || !state.snapshotAvailable) {
            depositRulesText.setText(R.string.balance_action_deposit_rules_unavailable);
            return;
        }
        if (xtu) {
            String depositMinimum = state.xtuDepositMinimum.isEmpty() ? "20" : state.xtuDepositMinimum;
            String depositMaximum = state.xtuDepositMaximum.isEmpty() ? "100" : state.xtuDepositMaximum;
            String qualificationMinimum = state.xtuFreeMinimumNet.isEmpty() ? "1" : state.xtuFreeMinimumNet;
            depositRulesText.setText(getString(R.string.balance_action_deposit_rules_xtu,
                    formatXtuAmount(depositMinimum), formatXtuAmount(depositMaximum),
                    formatXtuAmount(qualificationMinimum)));
        } else {
            String minimum = state.depositMinimum.isEmpty() ? "20" : state.depositMinimum;
            String maximum = state.depositMaximum.isEmpty() ? "100" : state.depositMaximum;
            depositRulesText.setText(getString(R.string.balance_action_deposit_rules_bsc_usd,
                    formatXtuAmount(minimum), formatXtuAmount(maximum)));
        }
    }

    private boolean isValidDepositAddress(String address) {
        return address != null && address.matches("(?i)^0x[0-9a-f]{40}$");
    }

    private boolean isFeeDisclosureReady() {
        if (feeDisclosureState == null || !feeDisclosureState.available || feeDisclosureState.loading
                || feeDisclosureState.lastUpdatedAtMs <= 0L) return false;
        long ageMs = Math.max(0L, android.os.SystemClock.elapsedRealtime()
                - feeDisclosureState.lastUpdatedAtMs);
        return ageMs < 60_000L;
    }

    private void renderFeeDisclosure(@Nullable BalanceActionViewModel.FeeDisclosureState state) {
        if (!isAdded() || feeDisclosureText == null || feeDisclosureCard == null
                || BalanceActionActivity.ACTION_SELL_CANCEL.equals(action)) return;
        feeDisclosureState = state;
        feeDisclosureCard.setVisibility(View.VISIBLE);
        if (debugPreview) {
            String previewDisclosure = buildDebugPreviewFeeDisclosureMessage();
            if (previewDisclosure == null || previewDisclosure.isEmpty()) {
                feeDisclosureText.setText(R.string.balance_action_fee_preview);
            } else {
                feeDisclosureText.setText(previewDisclosure);
            }
            return;
        }
        if (state == null || state.loading) {
            feeDisclosureText.setText(R.string.balance_action_fee_loading);
            return;
        }
        if (!state.available) {
            feeDisclosureText.setText(R.string.balance_action_fee_unavailable);
            if (state.networkUnavailable && getActivity() instanceof BalanceActionActivity) {
                ((BalanceActionActivity) requireActivity()).refreshNetworkWarning();
            }
            return;
        }
        feeDisclosureText.setText(buildFeeDisclosureMessage(state));
    }

    @Nullable
    private String buildFeeDisclosureMessage(@Nullable BalanceActionViewModel.FeeDisclosureState state) {
        if (debugPreview) return buildDebugPreviewFeeDisclosureMessage();
        if (state == null || !state.available) return null;
        if (BalanceActionActivity.ACTION_DEPOSIT.equals(action)) {
            boolean xtuReturn = depositAssetGroup != null
                    && depositAssetGroup.getCheckedRadioButtonId() == R.id.rbDepositXtu;
            if (xtuReturn) {
                return getString(R.string.balance_action_fee_deposit_xtu,
                        state.xtuDepositFeeRatePercent,
                        state.xtuBlockchainTransferFeeRatePercent,
                        state.xtuDepositGasFeeDeducted
                                ? getString(R.string.balance_action_fee_gas_deducted)
                                : getString(R.string.balance_action_fee_gas_not_deducted));
            }
            return getString(R.string.balance_action_fee_deposit_bsc_usd, state.tfeesRatePercent);
        }
        if (BalanceActionActivity.ACTION_TRANSFER.equals(action)) {
            if (isSystemDisbursementMode()) {
                return getString(R.string.balance_action_fee_system_disbursement);
            }
            return getString(R.string.balance_action_fee_p2p, state.tfeesRatePercent);
        }
        if (BalanceActionActivity.ACTION_SELL.equals(action)) {
            return getString(R.string.balance_action_fee_seller);
        }
        if (BalanceActionActivity.ACTION_WITHDRAW.equals(action)) {
            return getString(R.string.balance_action_fee_withdrawal,
                    state.xtuBlockchainTransferFeeRatePercent);
        }
        return "";
    }


    @Nullable
    private String buildDebugPreviewFeeDisclosureMessage() {
        if (BalanceActionActivity.ACTION_TRANSFER.equals(action)) {
            if (isSystemDisbursementMode()) {
                return getString(R.string.balance_action_fee_system_disbursement);
            }
            return getString(R.string.balance_action_fee_p2p,
                    P2pTransferAmounts.DEBUG_PREVIEW_FEE_RATE_PERCENT);
        }
        if (BalanceActionActivity.ACTION_SELL.equals(action)) {
            return getString(R.string.balance_action_fee_seller);
        }
        return getString(R.string.balance_action_fee_preview);
    }

    private void renderDisbursementStatus(BalanceActionViewModel.DisbursementStatusState state) {
        if (!isAdded() || state == null || disbursementStatusText == null
                || !BalanceActionActivity.ACTION_TRANSFER.equals(action) || !isSystemDisbursementMode()) return;
        boolean allowed = !state.loading && !state.networkUnavailable && state.available;
        if (state.loading) {
            disbursementStatusText.setText(R.string.balance_action_disbursement_status_checking);
            disbursementStatusText.setBackgroundResource(R.drawable.bg_disbursement_unavailable);
        } else if (allowed) {
            disbursementStatusText.setText(R.string.balance_action_disbursement_status_enabled);
            disbursementStatusText.setBackgroundResource(R.drawable.bg_disbursement_enabled);
        } else {
            disbursementStatusText.setText(R.string.balance_action_disbursement_status_unavailable);
            disbursementStatusText.setBackgroundResource(R.drawable.bg_disbursement_unavailable);
        }
        if (submitButton != null && (state.loading || !allowed)) submitButton.setEnabled(false);
        else if (submitButton != null && !viewModel.isRunning()) submitButton.setEnabled(true);
    }

    private String formatXtuAmount(String rawAmount) {
        try {
            BigDecimal amount = new BigDecimal(DecimalAmountFormatter.normalize(rawAmount));
            NumberFormat formatter = NumberFormat.getNumberInstance(
                    AppLocale.primaryLocale(requireContext()));
            formatter.setGroupingUsed(true);
            formatter.setMinimumFractionDigits(0);
            formatter.setMaximumFractionDigits(Math.min(18,
                    Math.max(0, amount.stripTrailingZeros().scale())));
            formatter.setRoundingMode(RoundingMode.HALF_UP);
            return formatter.format(amount);
        } catch (IllegalArgumentException invalid) {
            return "0";
        }
    }

    private void onSubmitClicked() {
        if (viewModel == null || viewModel.isRunning()) return;
        clearFieldErrors();
        if (!BalanceActionActivity.ACTION_SELL_CANCEL.equals(action)
                && !debugPreview && !isFeeDisclosureReady()) {
            viewModel.refreshFeeDisclosure(true);
            Snackbar.make(root, R.string.balance_action_fee_unavailable,
                    Snackbar.LENGTH_LONG).show();
            return;
        }
        if (BalanceActionActivity.ACTION_DEPOSIT.equals(action)) {
            if (debugPreview) {
                Snackbar.make(root, R.string.debug_preview_operation_blocked,
                        Snackbar.LENGTH_LONG).show();
                return;
            }
            viewModel.refreshDepositOverview(true);
            Snackbar.make(root, R.string.balance_action_deposit_refresh_requested,
                    Snackbar.LENGTH_SHORT).show();
            return;
        }
        if (BalanceActionActivity.ACTION_SELL.equals(action) && sellerPreferenceState != null
                && sellerPreferenceState.sellerMarketStatusKnown
                && sellerPreferenceState.sellerMarketSuspended) {
            restoreSellerSelection(sellerPreferenceState.selectedPercentage);
            showSellerMarketSuspensionDialog(sellerPreferenceState.getSellerMarketRemainingMsNow());
            return;
        }
        String password = valueOf(passwordInput);
        if (password.length() < 8 || password.length() > 16) {
            passwordLayout.setError(getString(R.string.balance_action_password_length));
            passwordInput.requestFocus();
            return;
        }

        String recipient = "";
        String amount = "";
        String operationMode = BalanceActionActivity.TRANSFER_MODE_P2P;
        if (BalanceActionActivity.ACTION_TRANSFER.equals(action)) {
            operationMode = getSelectedTransferMode();
            if (BalanceActionActivity.TRANSFER_MODE_P2P.equals(operationMode)) {
                recipient = valueOf(recipientInput).trim().toUpperCase(Locale.ROOT);
                if (recipient.isEmpty() || recipient.length() > 30) {
                    recipientLayout.setError(getString(R.string.balance_action_recipient_invalid));
                    recipientInput.requestFocus();
                    return;
                }
                String ownUsername = (debugPreview ? DebugPreview.PREVIEW_USERNAME
                        : viewModel.getLastUsername()).trim().toUpperCase(Locale.ROOT);
                if (recipient.equals("ONEX")) {
                    recipientLayout.setError(getString(R.string.balance_action_recipient_onex_reserved));
                    recipientInput.requestFocus();
                    return;
                }
                if (recipient.equals(ownUsername)) {
                    recipientLayout.setError(getString(R.string.balance_action_recipient_same));
                    recipientInput.requestFocus();
                    return;
                }
            }
            amount = validateAmount();
            if (amount == null) return;
            if (BalanceActionActivity.TRANSFER_MODE_P2P.equals(operationMode)
                    && new BigDecimal(amount).compareTo(BigDecimal.ONE) < 0) {
                amountLayout.setError(getString(R.string.balance_action_minimum_one));
                amountInput.requestFocus();
                return;
            }
        } else if (BalanceActionActivity.ACTION_WITHDRAW.equals(action)) {
            amount = validateAmount();
            if (amount == null) return;
            if (new BigDecimal(amount).compareTo(BigDecimal.ONE) < 0) {
                amountLayout.setError(getString(R.string.balance_action_minimum_one));
                amountInput.requestFocus();
                return;
            }
        }

        String asset = "BSC-USD";
        if (BalanceActionActivity.ACTION_DEPOSIT.equals(action)
                && depositAssetGroup.getCheckedRadioButtonId() == R.id.rbDepositXtu) {
            asset = "XTU";
        }
        int confirmationMessage;
        String confirmationText;
        if (BalanceActionActivity.ACTION_TRANSFER.equals(action)) {
            if (BalanceActionActivity.TRANSFER_MODE_SYSTEM_DISBURSEMENT.equals(operationMode)) {
                confirmationMessage = R.string.balance_action_confirm_system_sale;
                confirmationText = getString(confirmationMessage, amount);
            } else {
                confirmationMessage = R.string.balance_action_confirm_transfer;
                confirmationText = getString(confirmationMessage, amount, recipient);
            }
        } else if (BalanceActionActivity.ACTION_SELL.equals(action)) {
            confirmationMessage = R.string.balance_action_confirm_seller_campaign;
            confirmationText = getSellerResConfirmationText(selectedSellerRes);
        } else if (BalanceActionActivity.ACTION_SELL_CANCEL.equals(action)) {
            confirmationMessage = R.string.balance_action_confirm_seller_cancel;
            confirmationText = getString(confirmationMessage);
        } else {
            confirmationMessage = R.string.balance_action_confirm_withdrawal;
            confirmationText = getString(confirmationMessage, amount);
        }
        if (!BalanceActionActivity.ACTION_SELL_CANCEL.equals(action)
                && !debugPreview && !isFeeDisclosureReady()) {
            viewModel.refreshFeeDisclosure(true);
            Snackbar.make(root, R.string.balance_action_fee_unavailable,
                    Snackbar.LENGTH_LONG).show();
            return;
        }
        String feeDisclosure = BalanceActionActivity.ACTION_SELL_CANCEL.equals(action)
                ? "" : buildFeeDisclosureMessage(feeDisclosureState);
        if (feeDisclosure != null && !feeDisclosure.isEmpty()) {
            confirmationText += "\n\n" + getString(R.string.balance_action_fee_confirmation_title)
                    + "\n" + feeDisclosure;
        }
        final String requestAsset = asset;
        final String requestPassword = password;
        final String requestRecipient = recipient;
        final String requestAmount = amount;
        final String requestMode = operationMode;
        final int requestSellerRes = selectedSellerRes;
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.balance_action_confirm_title)
                .setMessage(confirmationText)
                .setNegativeButton(R.string.cancel, (dialog, which) -> dialog.dismiss())
                .setPositiveButton(R.string.balance_action_confirm_button,
                        (dialog, which) -> startValidatedRequest(
                                requestAsset, requestPassword, requestRecipient, requestAmount,
                                requestMode, requestSellerRes))
                .show();
    }

    private void startValidatedRequest(String asset, String password, String recipient,
                                       String amount, String operationMode, int sellerResPercentage) {
        if (viewModel == null || viewModel.isRunning()) return;
        resultCard.setVisibility(View.GONE);
        latestRequestId = "";
        latestCopyAddress = "";
        latestOperationMode = operationMode;
        copyAddressButton.setVisibility(View.GONE);
        statusButton.setVisibility(View.GONE);
        if (debugPreview) {
            Snackbar.make(root, R.string.debug_preview_operation_blocked,
                    Snackbar.LENGTH_LONG).show();
            return;
        }
        viewModel.submit(action, asset, password, recipient, amount,
                operationMode, sellerResPercentage);
    }

    private void showSellerMarketSuspensionDialog(long remainingMs) {
        if (!isAdded()) return;
        if (remainingMs <= 0L) {
            if (viewModel != null && !debugPreview) viewModel.refreshSellerCampaignPreference();
            Snackbar.make(root, R.string.balance_action_seller_market_checking,
                    Snackbar.LENGTH_SHORT).show();
            return;
        }
        long totalMinutes = (remainingMs + 59_999L) / 60_000L;
        long hours = totalMinutes / 60L;
        long minutes = totalMinutes % 60L;
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.balance_action_seller_market_suspended_title)
                .setMessage(getString(R.string.balance_action_seller_market_suspended_message,
                        hours, minutes))
                .setPositiveButton(R.string.close, (dialog, which) -> dialog.dismiss())
                .show();
    }

    private long getSellerMarketRemainingMs(JSONObject response) {
        if (response == null) return 0L;
        long remaining = response.optLong("seller_market_remaining_ms", 0L);
        if (remaining > 0L) return remaining;
        long deadline = response.optLong("seller_market_suspended_until_ms", 0L);
        long serverTime = response.optLong("server_time_ms", 0L);
        if (deadline > 0L && serverTime > 0L) return Math.max(0L, deadline - serverTime);
        return 0L;
    }

    private void restoreSellerSelection(int serverPercentage) {
        if (!BalanceActionViewModel.isAllowedSellerRes(serverPercentage)) {
            serverPercentage = sellerPreferenceState != null
                    ? sellerPreferenceState.selectedPercentage
                    : (viewModel == null ? 50 : viewModel.getCachedSellerResPercentage());
        }
        sellerResSelectionTouched = false;
        selectSellerRes(serverPercentage);
    }

    @Nullable
    private String validateAmount() {
        String value = valueOf(amountInput).trim();
        if (!AMOUNT_PATTERN.matcher(value).matches()) {
            amountLayout.setError(getString(R.string.balance_action_amount_format));
            amountInput.requestFocus();
            return null;
        }
        try {
            if (new BigDecimal(value).signum() <= 0) {
                amountLayout.setError(getString(R.string.balance_action_amount_positive));
                amountInput.requestFocus();
                return null;
            }
        } catch (NumberFormatException invalid) {
            amountLayout.setError(getString(R.string.balance_action_amount_format));
            amountInput.requestFocus();
            return null;
        }
        return value;
    }

    private void onStatusClicked() {
        if (viewModel == null || viewModel.isRunning()) return;
        clearFieldErrors();
        if (debugPreview) {
            Snackbar.make(root, R.string.debug_preview_operation_blocked,
                    Snackbar.LENGTH_LONG).show();
            return;
        }
        String password = valueOf(passwordInput);
        if (password.length() < 8 || password.length() > 16) {
            passwordLayout.setError(getString(R.string.balance_action_password_length));
            passwordInput.requestFocus();
            return;
        }
        if (latestRequestId.isEmpty()) return;
        viewModel.checkStatus(action, latestOperationMode, password, latestRequestId);
    }

    private void renderResult(BalanceActionViewModel.ResultState state) {
        if (!isAdded() || state == null || !action.equals(state.action)) return;
        if (BalanceActionActivity.ACTION_SELL_CANCEL.equals(action)) {
            submitButton.setEnabled(!state.loading && sellerPreferenceState != null
                    && sellerPreferenceState.serverConfirmed
                    && sellerPreferenceState.sellerCancellationEligible
                    && sellerPreferenceState.campaignActive && !state.success);
        } else {
            submitButton.setEnabled(!state.loading && (!isSystemDisbursementMode()
                    || (viewModel != null && viewModel.getDisbursementStatusResult().getValue() != null
                    && viewModel.getDisbursementStatusResult().getValue().available
                    && !viewModel.getDisbursementStatusResult().getValue().loading
                    && !viewModel.getDisbursementStatusResult().getValue().networkUnavailable)));
        }
        boolean sellerCampaignLocked = BalanceActionActivity.ACTION_SELL.equals(action)
                && (state.success || (state.response != null
                && "seller_status_active".equals(state.response.optString("reason", "")))
                || (sellerPreferenceState != null && sellerPreferenceState.campaignActive));
        setSellerResButtonsEnabled(!state.loading && !sellerCampaignLocked);
        if (BalanceActionActivity.ACTION_SELL.equals(action) && sellerCampaignLocked
                && sellerResPreview != null) {
            sellerResPreview.setText(R.string.balance_action_seller_campaign_selection_locked);
        }
        statusButton.setEnabled(!state.loading);
        amountInput.setEnabled(!state.loading);
        passwordInput.setEnabled(!state.loading);
        if (recipientInput != null) recipientInput.setEnabled(!state.loading);
        if (state.loading) {
            errorText.setVisibility(View.GONE);
            return;
        }
        if (passwordInput != null) passwordInput.setText(null);

        if (!state.success && state.networkUnavailable) {
            if (BalanceActionActivity.ACTION_SELL.equals(action)) {
                restoreSellerSelection(-1);
            }
            if ((BalanceActionActivity.ACTION_SELL.equals(action)
                    || BalanceActionActivity.ACTION_SELL_CANCEL.equals(action))
                    && viewModel != null && !debugPreview) viewModel.refreshSellerCampaignPreference();
            if (requireActivity() instanceof BalanceActionActivity) {
                ((BalanceActionActivity) requireActivity()).refreshNetworkWarning();
            }
            return; // NetworkStatusMonitor owns the single bottom offline warning.
        }
        if (BalanceActionActivity.ACTION_SELL.equals(action) && !state.success && state.response != null) {
            restoreSellerSelection(state.response.optInt("seller_res", -1));
        }
        if (state.statusLookup) {
            if (state.response != null) {
                if (hasResponseError(state.response)) {
                    showServerError(state.response);
                } else {
                    renderStatusResponse(state.response);
                    requestHistorySyncAfterFinancialAction();
                }
            } else {
                showError(R.string.balance_action_server_error);
            }
            return;
        }
        if (state.success) {
            errorText.setVisibility(View.GONE);
            resultCard.setVisibility(View.VISIBLE);
            if (BalanceActionActivity.ACTION_DEPOSIT.equals(action)) {
                renderDepositInstructions(state.response);
            } else if (BalanceActionActivity.ACTION_TRANSFER.equals(action)) {
                if (BalanceActionActivity.TRANSFER_MODE_P2P.equals(state.operationMode)) {
                    rememberSuccessfulP2pRecipient();
                }
                if (BalanceActionActivity.TRANSFER_MODE_SYSTEM_DISBURSEMENT.equals(state.operationMode)) {
                    renderDisbursementAccepted(state.response);
                } else {
                    resultTitle.setText(R.string.balance_action_transfer_sent_title);
                    resultText.setText(R.string.balance_action_transfer_sent_message);
                    statusButton.setVisibility(View.GONE);
                }
            } else if (BalanceActionActivity.ACTION_SELL.equals(action)) {
                renderSellerCampaignActivated(state.response);
            } else if (BalanceActionActivity.ACTION_SELL_CANCEL.equals(action)) {
                resultTitle.setText(R.string.balance_action_seller_cancel_success_title);
                resultText.setText(R.string.balance_action_seller_cancel_success_message);
                statusButton.setVisibility(View.GONE);
                requireActivity().setResult(Activity.RESULT_OK);
            } else if (BalanceActionActivity.ACTION_WITHDRAW.equals(action)) {
                renderWithdrawalAccepted(state.response);
            }
            // A deposit-instructions response is not a credited transaction. All accepted
            // financial/account operations are checked incrementally; later deposit credits
            // are detected by HomeActivity when its returned balances actually change.
            if (!BalanceActionActivity.ACTION_DEPOSIT.equals(action)
                    && !BalanceActionActivity.ACTION_SELL_CANCEL.equals(action)) {
                requestHistorySyncAfterFinancialAction();
            }
            return;
        }
        showServerError(state.response);
    }

    private void requestHistorySyncAfterFinancialAction() {
        if (!isAdded()) return;
        android.app.Activity host = getActivity();
        if (!(host instanceof BalanceActionActivity) || host.isFinishing()) return;
        String username = requireContext().getSharedPreferences(
                "onex_app_preferences", android.content.Context.MODE_PRIVATE)
                .getString("last_username", "");
        if (username == null || username.trim().isEmpty()) return;
        android.content.Context appContext = requireContext().getApplicationContext();
        TransactionHistoryRepository.syncLatest(appContext, username, result -> {
            if (host.isFinishing() || host.isDestroyed()) return;
            if (result != null && result.networkUnavailable) {
                ((BalanceActionActivity) host).refreshNetworkWarning();
            }
        });
    }

    private void renderDepositInstructions(JSONObject response) {
        JSONObject config = response.optJSONObject("config");
        JSONObject snapshot = response.optJSONObject("snapshot");
        if (config == null || snapshot == null) {
            showError(R.string.balance_action_server_error);
            return;
        }
        String asset = response.optString("asset", "BSC-USD");
        String address = response.optString("deposit_address", "").trim();
        latestCopyAddress = address;
        resultTitle.setText(R.string.balance_action_deposit_ready_title);
        StringBuilder details = new StringBuilder();
        appendLine(details, getString(R.string.balance_action_network), config.optString("network", ""));
        appendLine(details, getString(R.string.balance_action_chain_id), config.optString("chain_id", ""));
        appendLine(details, getString(R.string.balance_action_asset), config.optString("token", asset));
        appendLine(details, getString(R.string.balance_action_contract), config.optString("token_contract", ""));
        appendLine(details, getString(R.string.balance_action_deposit_address), address);
        appendLine(details, getString(R.string.balance_action_minimum), config.optString("minimum_amount", ""));
        appendLine(details, getString(R.string.balance_action_maximum), config.optString("maximum_amount", ""));
        if ("XTU".equals(asset)) {
            appendLine(details, getString(R.string.balance_action_registered_sender_wallet),
                    config.optString("registered_sender_wallet", snapshot.optString("xtu_sender_wallet", "")));
            appendLine(details, getString(R.string.balance_action_deposit_fee),
                    feeDisclosureState == null ? "" : feeDisclosureState.xtuDepositFeeRatePercent);
            appendLine(details, getString(R.string.balance_action_blockchain_transfer_fee),
                    feeDisclosureState == null ? "" : feeDisclosureState.xtuBlockchainTransferFeeRatePercent);
        } else {
            appendLine(details, getString(R.string.balance_action_deposit_fee),
                    feeDisclosureState == null ? "" : feeDisclosureState.tfeesRatePercent);
        }
        appendLine(details, getString(R.string.balance_action_expiry_days),
                config.optString("pending_expiration_days", ""));
        details.append("\n").append(getString(R.string.balance_action_deposit_instructions_footer));
        resultText.setText(details.toString());
        copyAddressButton.setVisibility(address.isEmpty() ? View.GONE : View.VISIBLE);
        statusButton.setVisibility(View.GONE);
    }

    private void renderDisbursementAccepted(JSONObject response) {
        resultTitle.setText(R.string.balance_action_sale_queued_title);
        StringBuilder details = new StringBuilder();
        appendLine(details, getString(R.string.balance_action_reference), response.optString("reference", ""));
        String mode = response.optString("disbursement_mode", "");
        if ("global".equalsIgnoreCase(mode)) {
            appendLine(details, getString(R.string.balance_action_sale_mode),
                    getString(R.string.balance_action_sale_mode_global));
        } else if ("individual".equalsIgnoreCase(mode)) {
            appendLine(details, getString(R.string.balance_action_sale_mode),
                    getString(R.string.balance_action_sale_mode_individual));
        }
        appendLine(details, getString(R.string.balance_action_amount), response.optString("gross_amount", ""));
        appendLine(details, getString(R.string.balance_action_sale_bonus), response.optString("bonus_amount", ""));
        appendLine(details, getString(R.string.balance_action_estimated_payout),
                response.optString("payout_amount_estimated", ""));
        appendLine(details, getString(R.string.balance_action_payout_address),
                response.optString("payout_address", ""));
        details.append("\n").append(getString(R.string.balance_action_sale_pending_note));
        resultText.setText(details.toString());
        latestRequestId = response.optString("disbursement_id", "").trim();
        statusButton.setVisibility(latestRequestId.isEmpty() ? View.GONE : View.VISIBLE);
        copyAddressButton.setVisibility(View.GONE);
    }

    private void renderSellerCampaignActivated(JSONObject response) {
        resultTitle.setText(R.string.balance_action_seller_campaign_activated_title);
        StringBuilder details = new StringBuilder();
        appendLine(details, getString(R.string.balance_action_campaign_id), response.optString("campaign_id", ""));
        appendLine(details, getString(R.string.balance_action_seller_res_selected),
                response.optString("seller_res", String.valueOf(selectedSellerRes)) + "%");
        appendLine(details, getString(R.string.balance_action_campaign_principal), response.optString("run_balance", ""));
        appendLine(details, getString(R.string.balance_action_campaign_reserved), response.optString("reserved_units", ""));
        appendLine(details, getString(R.string.balance_action_campaign_locked_root), response.optString("reserved_initial_asset", ""));
        appendLine(details, getString(R.string.balance_action_campaign_locked_price), response.optString("unit_price", ""));
        long expiresAt = response.optLong("expires_at_ms", 0L);
        if (expiresAt > 0L) {
            java.text.DateFormat dateFormat = java.text.DateFormat.getDateTimeInstance(
                    java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, Locale.getDefault());
            appendLine(details, getString(R.string.balance_action_campaign_expires),
                    dateFormat.format(new java.util.Date(expiresAt)));
        }
        details.append("\n").append(getString(R.string.balance_action_seller_campaign_pending_note));
        resultText.setText(details.toString());
        latestRequestId = "";
        statusButton.setVisibility(View.GONE);
        copyAddressButton.setVisibility(View.GONE);
    }

    private void renderWithdrawalAccepted(JSONObject response) {
        resultTitle.setText(R.string.balance_action_withdrawal_queued_title);
        StringBuilder details = new StringBuilder();
        appendLine(details, getString(R.string.balance_action_reference), response.optString("reference", ""));
        appendLine(details, getString(R.string.balance_action_gross_amount), response.optString("grossAmount", ""));
        appendLine(details, getString(R.string.balance_action_estimated_net), response.optString("estimatedNetAmount", ""));
        appendLine(details, getString(R.string.balance_action_estimated_gas), response.optString("estimatedGasFeeXtu", ""));
        appendLine(details, getString(R.string.balance_action_fixed_wallet), response.optString("payoutAddress", ""));
        details.append("\n").append(getString(R.string.balance_action_withdrawal_pending_note));
        resultText.setText(details.toString());
        latestRequestId = response.optString("reference", "").trim();
        statusButton.setVisibility(latestRequestId.isEmpty() ? View.GONE : View.VISIBLE);
        copyAddressButton.setVisibility(View.GONE);
    }

    private void renderStatusResponse(JSONObject response) {
        resultCard.setVisibility(View.VISIBLE);
        resultTitle.setText(R.string.balance_action_status_title);
        String status = response.optString("status", response.optString("transf", "unknown"));
        StringBuilder details = new StringBuilder();
        appendLine(details, getString(R.string.balance_action_status), status);
        String reference = response.optString("reference", "");
        if (!reference.isEmpty()) appendLine(details, getString(R.string.balance_action_reference), reference);
        String txHash = response.optString("tx_hash", "");
        if (!txHash.isEmpty() && !"null".equalsIgnoreCase(txHash)) {
            appendLine(details, getString(R.string.balance_action_transaction_hash), txHash);
        }
        String payout = response.optString("payout_address", "");
        if (!payout.isEmpty() && !"null".equalsIgnoreCase(payout)) {
            appendLine(details, getString(R.string.balance_action_payout_address), payout);
        }
        String message = response.optString("message", response.optString("last_error", ""));
        if (!message.isEmpty() && !"null".equalsIgnoreCase(message)) details.append("\n").append(message);
        resultText.setText(details.toString());
        statusButton.setVisibility(View.VISIBLE);
    }

    private boolean hasResponseError(JSONObject response) {
        if (response == null) return true;
        if (response.has("error") || response.has("auth") || response.has("auths")) return true;
        String transfer = response.optString("transf", "");
        return "forbidden request".equalsIgnoreCase(transfer)
                || "invalid request".equalsIgnoreCase(transfer)
                || "not found".equalsIgnoreCase(transfer);
    }

    private void showServerError(JSONObject response) {
        if (response == null) {
            FailureLogManager.recordServerFailure(requireContext().getApplicationContext(),
                    "OneX financial action", "The request returned no response.");
            showError(R.string.balance_action_server_error);
            return;
        }
        String endpoint = BalanceActionActivity.ACTION_DEPOSIT.equals(action) ? "/app/deposit"
                : BalanceActionActivity.ACTION_TRANSFER.equals(action) ? "/app/xtu-transfer"
                : BalanceActionActivity.ACTION_SELL.equals(action) ? "/app/join-system-sellers"
                : BalanceActionActivity.ACTION_SELL_CANCEL.equals(action) ? "/app/cancel-system-sellers"
                : "/app/xtu2wallet";
        if (FailureLogManager.extractServerFailureReason(endpoint, response,
                response.optInt("_http_status", 200)) == null) {
            FailureLogManager.recordServerFailure(requireContext().getApplicationContext(), endpoint,
                    response.optString("reason", response.optString("status", "OneX rejected the operation.")));
        }
        String clientError = response.optString("client_error", "");
        switch (clientError) {
            case "session_missing":
                showError(R.string.balance_action_session_missing);
                return;
            case "deposit_unavailable":
                showError(R.string.balance_action_deposit_unavailable);
                return;
            case "sale_insufficient_free_balance":
                String currentAvailable = response.optString("available", "0");
                showError(getString(R.string.balance_action_sale_insufficient_free_balance,
                        currentAvailable));
                return;
            case "sale_not_open":
                showError(R.string.balance_action_sale_not_open);
                return;
            case "sale_below_current_minimum":
                showError(getString(R.string.balance_action_sale_minimum,
                        response.optString("minimum", "")));
                return;
            case "network_unavailable":
                if (requireActivity() instanceof BalanceActionActivity) {
                    ((BalanceActionActivity) requireActivity()).refreshNetworkWarning();
                }
                return;
            case "status_reference_missing":
                showError(R.string.balance_action_status_reference_missing);
                return;
            case "request_failed":
                showError(R.string.balance_action_server_error);
                return;
            default:
                break;
        }
        String reason = response.optString("reason", "").trim().toLowerCase(Locale.ROOT);
        switch (reason) {
            case "seller_market_suspended":
                restoreSellerSelection(response.optInt("seller_res", -1));
                showSellerMarketSuspensionDialog(getSellerMarketRemainingMs(response));
                if (viewModel != null && !debugPreview) viewModel.refreshSellerCampaignPreference();
                return;
            case "seller_campaign_unresolved":
                restoreSellerSelection(response.optInt("seller_res", -1));
                showError(R.string.balance_action_seller_campaign_already_active);
                if (viewModel != null && !debugPreview) viewModel.refreshSellerCampaignPreference();
                return;
            case "seller_cancellation_too_early": {
                long remainingMs = Math.max(0L, response.optLong("seller_campaign_cancel_remaining_ms", 0L));
                long minutes = Math.max(1L, (remainingMs + 59_999L) / 60_000L);
                showError(getString(R.string.balance_action_seller_cancel_wait, minutes));
                if (viewModel != null && !debugPreview) viewModel.refreshSellerCampaignPreference();
                return;
            }
            case "seller_reserve_already_consumed":
                showError(R.string.balance_action_seller_cancel_reserve_used);
                if (viewModel != null && !debugPreview) viewModel.refreshSellerCampaignPreference();
                return;
            case "seller_campaign_not_active":
                showError(R.string.balance_action_seller_cancel_not_active);
                if (viewModel != null && !debugPreview) viewModel.refreshSellerCampaignPreference();
                return;
            case "seller_campaign_pending_review":
                showError(R.string.balance_action_seller_cancel_pending_review);
                if (viewModel != null && !debugPreview) viewModel.refreshSellerCampaignPreference();
                return;
            case "global_disbursement_in_progress":
                showError(R.string.balance_action_seller_global_campaign_active);
                return;
            case "seller_status_active":
                showError(R.string.balance_action_seller_campaign_already_active);
                return;
            case "disbursement_pending":
            case "xtu_withdrawal_pending":
                showError(R.string.balance_action_pending_operation);
                return;
            case "price_threshold_not_reached":
                showError(R.string.balance_action_seller_price_threshold_not_reached);
                return;
            case "individual_remuneration_below_minimum":
                showError(R.string.balance_action_seller_individual_rate_below_minimum);
                return;
            case "balance_too_low":
                showError(R.string.balance_action_seller_balance_too_low);
                return;
            case "campaign_already_used_for_price_cycle":
                showError(R.string.balance_action_seller_campaign_cycle_used);
                return;
            case "invalid_seller_res":
                showError(R.string.balance_action_seller_res_invalid);
                return;
            case "payout_wallet_required":
                showError(R.string.balance_action_payout_wallet_missing);
                return;
            default:
                break;
        }
        String statusCode = response.optString("status", "").trim().toLowerCase(Locale.ROOT);
        switch (statusCode) {
            case "closed":
                showError(R.string.balance_action_withdrawal_closed);
                return;
            case "account_changed":
                showError(R.string.balance_action_session_expired);
                return;
            case "withdrawal_pending":
            case "other_disbursement_pending":
                showError(R.string.balance_action_pending_operation);
                return;
            case "seller_campaign_active":
                showError(R.string.balance_action_withdrawal_seller_campaign);
                return;
            case "distribution_balance_reserved":
            case "protected_reserve":
            case "system_reserve":
                showError(R.string.balance_action_withdrawal_reserve_unavailable);
                return;
            case "insufficient_balance":
                showError(R.string.balance_action_insufficient_balance);
                return;
            case "stock_missing":
                showError(R.string.balance_action_server_error);
                return;
            default:
                break;
        }
        String auth = response.optString("auth", "");
        String auths = response.optString("auths", "");
        if (auth.toLowerCase(Locale.ROOT).contains("forbidden")) {
            showError(R.string.balance_action_session_expired);
            return;
        }
        if ("incorrect".equalsIgnoreCase(auth)) {
            showError(R.string.balance_action_wrong_password);
            return;
        }
        if ("deactivated".equalsIgnoreCase(auths)) {
            showError(R.string.balance_action_account_deactivated);
            return;
        }
        if ("not allowed".equalsIgnoreCase(auth)) {
            showError(R.string.balance_action_not_allowed);
            return;
        }
        String messageCode = response.optString("msg", "");
        if ("deposit unavailable".equalsIgnoreCase(messageCode)) {
            showError(R.string.balance_action_deposit_unavailable);
            return;
        }
        String transfer = response.optString("transf", "");
        String error = response.optString("error", response.optString("message", ""));
        if (!error.isEmpty() && !"null".equalsIgnoreCase(error)) {
            showError(mapKnownServerError(error));
        } else if (!transfer.isEmpty()) {
            showError(mapTransferError(transfer));
        } else if (!response.optString("warning", "").isEmpty()) {
            showError(R.string.balance_action_amount_rejected);
        } else if ("not allowed".equalsIgnoreCase(response.optString("msg", ""))) {
            showError(R.string.balance_action_not_allowed);
        } else {
            showError(R.string.balance_action_server_error);
        }
    }

    private int mapTransferError(String transfer) {
        switch (transfer.toLowerCase(Locale.ROOT)) {
            case "not yet allowed":
            case "global disbursement in progress": return R.string.balance_action_transfer_unavailable;
            case "insufficient balance": return R.string.balance_action_insufficient_balance;
            case "refund obligation pending":
            case "disbursement pending":
            case "xtu withdrawal pending": return R.string.balance_action_pending_operation;
            case "individual disbursement unavailable":
            case "disbursement unavailable": return R.string.balance_action_disbursement_temporarily_unavailable;
            case "global bonus reserve exhausted": return R.string.balance_action_bonus_reserve_unavailable;
            case "global participant not eligible for requested xtu": return R.string.balance_action_sale_not_eligible;
            case "payout wallet not registered": return R.string.balance_action_payout_wallet_missing;
            case "limit reached": return R.string.balance_action_transfer_campaign_locked;
            case "invalid amount":
            case "invalid disbursement amount":
            case "invalid request": return R.string.balance_action_amount_rejected;
            case "forbidden request": return R.string.balance_action_session_expired;
            case "failed": return R.string.balance_action_transfer_failed;
            case "not found": return R.string.balance_action_status_not_found;
            default: return R.string.balance_action_server_error;
        }
    }

    private int mapKnownServerError(String error) {
        String normalized = error == null ? "" : error.trim().toLowerCase(Locale.ROOT);
        if (normalized.contains("registered bsc wallet")
                || normalized.contains("registered xtu wallet address")
                || normalized.contains("payout wallet")) {
            return R.string.balance_action_payout_wallet_missing;
        }
        if (normalized.contains("withdrawals are currently closed")
                || normalized.contains("withdrawals are not enabled")) {
            return R.string.balance_action_withdrawal_closed;
        }
        if (normalized.contains("insufficient xtu balance")) {
            return R.string.balance_action_insufficient_balance;
        }
        if (normalized.contains("gas fee") || normalized.contains("network fee")) {
            return R.string.balance_action_disbursement_temporarily_unavailable;
        }
        return R.string.balance_action_server_error;
    }

    private void copyDepositAddress() {
        if (latestCopyAddress.isEmpty() || !isAdded()) return;
        ClipboardManager clipboard = (ClipboardManager) requireContext()
                .getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        clipboard.setPrimaryClip(ClipData.newPlainText("OneX deposit address", latestCopyAddress));
        Snackbar.make(root, R.string.balance_action_address_copied, Snackbar.LENGTH_LONG).show();
    }

    private void showError(int messageRes) {
        if (errorText == null) return;
        errorText.setText(messageRes);
        errorText.setVisibility(View.VISIBLE);
    }

    private void showError(String message) {
        if (errorText == null) return;
        errorText.setText(message == null || message.trim().isEmpty()
                ? getString(R.string.balance_action_server_error) : message);
        errorText.setVisibility(View.VISIBLE);
    }

    private void clearFieldErrors() {
        recipientLayout.setError(null);
        amountLayout.setError(null);
        passwordLayout.setError(null);
        errorText.setVisibility(View.GONE);
    }

    private static String valueOf(TextView input) {
        return input.getText() == null ? "" : input.getText().toString();
    }

    private static void appendLine(StringBuilder builder, String label, String value) {
        if (value == null || value.trim().isEmpty() || "null".equalsIgnoreCase(value.trim())) return;
        if (builder.length() > 0) builder.append('\n');
        builder.append(label).append(": ").append(value.trim());
    }

    @Override
    public void onDestroyView() {
        depositRefreshHandler.removeCallbacks(depositRefreshRunnable);
        latestCopyAddress = "";
        if (passwordInput != null) passwordInput.setText(null);
        root = null;
        sellerResCard = null;
        sellerResFirstRow = null;
        sellerResSecondRow = null;
        sellerResPreview = null;
        super.onDestroyView();
    }

    private static final class DecimalAmountInputFilter implements InputFilter {
        private static final Pattern PARTIAL = Pattern.compile("^\\d{0,30}(?:\\.\\d{0,18})?$");

        @Override
        public CharSequence filter(CharSequence source, int start, int end, Spanned dest,
                                   int dstart, int dend) {
            String candidate = dest.subSequence(0, dstart).toString()
                    + source.subSequence(start, end)
                    + dest.subSequence(dend, dest.length());
            return PARTIAL.matcher(candidate).matches() ? null : "";
        }
    }
}
