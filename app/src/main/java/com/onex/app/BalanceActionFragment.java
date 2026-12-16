package com.onex.app;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.app.Activity;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.method.KeyListener;
import android.text.Spanned;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioGroup;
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
    private View root;
    private TextView heading;
    private TextView rules;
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
    private RadioGroup transferModeGroup;
    private MaterialButton submitButton;
    private MaterialButton copyAddressButton;
    private MaterialButton statusButton;
    private View resultCard;
    private TextView resultTitle;
    private TextView resultText;
    private TextView freeXtuBalanceText;
    private KeyListener recipientEditableKeyListener;
    private String p2pRecipientDraft = "";
    private boolean recipientLockedForSystemMode;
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
        viewModel.getFreeBalanceResult().observe(getViewLifecycleOwner(), this::renderFreeBalance);
    }

    private void bindViews(View view) {
        heading = view.findViewById(R.id.tvBalanceActionHeading);
        rules = view.findViewById(R.id.tvBalanceActionRules);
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
        freeXtuBalanceText = view.findViewById(R.id.tvBalanceActionFreeXtuBalance);
        passwordInput = view.findViewById(R.id.etBalanceActionPassword);
        depositAssetGroup = view.findViewById(R.id.groupDepositAsset);
        transferModeGroup = view.findViewById(R.id.groupBalanceActionTransferMode);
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
        transferModeGroup.setOnCheckedChangeListener((group, checkedId) -> updateTransferModeUi());
    }

    private void configureAction() {
        int titleRes;
        int rulesRes;
        int submitRes;
        switch (action) {
            case BalanceActionActivity.ACTION_DEPOSIT:
                titleRes = R.string.balance_action_title_deposit;
                rulesRes = R.string.balance_action_rules_deposit;
                submitRes = R.string.balance_action_get_instructions;
                depositAssetGroup.setVisibility(View.VISIBLE);
                heading.setText(R.string.balance_action_heading_deposit);
                break;
            case BalanceActionActivity.ACTION_TRANSFER:
                titleRes = R.string.balance_action_title_transfer;
                rulesRes = R.string.balance_action_rules_transfer;
                submitRes = R.string.balance_action_submit_transfer;
                transferModeGroup.setVisibility(View.VISIBLE);
                transferModeGroup.check(R.id.rbBalanceActionTransferP2p);
                amountRow.setVisibility(View.VISIBLE);
                amountLayout.setVisibility(View.VISIBLE);
                heading.setText(R.string.balance_action_heading_transfer);
                break;
            case BalanceActionActivity.ACTION_SELL:
                titleRes = R.string.balance_action_title_sell;
                rulesRes = R.string.balance_action_rules_sell;
                submitRes = R.string.balance_action_submit_sale;
                heading.setText(R.string.balance_action_heading_sell);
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
        rules.setText(rulesRes);
        submitButton.setText(submitRes);
        requireActivity().setTitle(titleRes);
        if (BalanceActionActivity.ACTION_TRANSFER.equals(action)) updateTransferModeUi();
    }

    private String getSelectedTransferMode() {
        return transferModeGroup.getCheckedRadioButtonId() == R.id.rbBalanceActionTransferSystem
                ? BalanceActionActivity.TRANSFER_MODE_SYSTEM_DISBURSEMENT
                : BalanceActionActivity.TRANSFER_MODE_P2P;
    }

    private boolean isSystemDisbursementMode() {
        return BalanceActionActivity.TRANSFER_MODE_SYSTEM_DISBURSEMENT.equals(getSelectedTransferMode());
    }

    private void updateTransferModeUi() {
        if (transferModeGroup == null || recipientLayout == null || amountLayout == null) return;
        boolean systemMode = isSystemDisbursementMode();

        // Keep the destination visible in both modes. System disbursement always targets ONEX;
        // P2P restores the user's previous editable recipient draft.
        if (systemMode) {
            recipientInput.dismissDropDown();
            recipientInput.setAdapter(null);
            scanRecipientButton.setVisibility(View.GONE);
            if (!recipientLockedForSystemMode) {
                p2pRecipientDraft = valueOf(recipientInput);
            }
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
            if (recipientLockedForSystemMode) {
                recipientInput.setText(p2pRecipientDraft);
                if (recipientInput.length() > 0) recipientInput.setSelection(recipientInput.length());
            }
        }
        recipientLockedForSystemMode = systemMode;
        recipientLayout.setError(null);
        amountLayout.setError(null);
        recipientRow.setVisibility(View.VISIBLE);
        recipientLayout.setVisibility(View.VISIBLE);
        recipientLayout.setHint(systemMode
                ? R.string.balance_action_recipient_system_hint
                : R.string.balance_action_recipient);
        amountLayout.setVisibility(View.VISIBLE);
        if (freeXtuBalanceText != null) {
            freeXtuBalanceText.setVisibility(systemMode ? View.VISIBLE : View.GONE);
            if (systemMode) {
                renderCachedFreeXtuBalance();
                if (viewModel != null) viewModel.refreshFreeXtuBalance();
            }
        }
        heading.setText(systemMode
                ? R.string.balance_action_heading_transfer_system
                : R.string.balance_action_heading_transfer);
        rules.setText(systemMode
                ? R.string.balance_action_rules_transfer_system
                : R.string.balance_action_rules_transfer);
        submitButton.setText(systemMode
                ? R.string.balance_action_submit_system_sale
                : R.string.balance_action_submit_transfer);
        resultCard.setVisibility(View.GONE);
        statusButton.setVisibility(View.GONE);
        latestRequestId = "";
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
        String own = viewModel == null || viewModel.getLastUsername() == null
                ? "" : viewModel.getLastUsername().trim().toUpperCase(Locale.ROOT);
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
        String own = viewModel == null ? "" : viewModel.getLastUsername().trim().toUpperCase(Locale.ROOT);
        if (recipient.equals(own) || "ONEX".equals(recipient)) {
            recipientLayout.setError(getString(R.string.balance_action_recipient_same));
            recipientInput.requestFocus();
            return;
        }
        recipientLayout.setError(null);
        recipientInput.setText(recipient, false);
        recipientInput.setSelection(recipientInput.length());
    }

    private boolean renderCachedFreeXtuBalance() {
        if (freeXtuBalanceText == null || viewModel == null || !isAdded()) return false;
        String cached = viewModel.getLatestFreeXtuBalance();
        if (cached == null || cached.isEmpty()) {
            cached = requireActivity() instanceof BalanceActionActivity
                    ? ((BalanceActionActivity) requireActivity()).getLastAvailableXtuFreeBalance() : "";
        }
        if (cached == null || !cached.matches("\\d{1,30}(?:\\.\\d{1,18})?")) {
            freeXtuBalanceText.setText(R.string.balance_action_free_balance_not_loaded);
            return false;
        }
        freeXtuBalanceText.setText(getString(
                R.string.balance_action_free_balance_cached_format, formatXtuAmount(cached)));
        return true;
    }

    private void renderFreeBalance(BalanceActionViewModel.FreeBalanceState state) {
        if (!isAdded() || state == null || !isSystemDisbursementMode()
                || freeXtuBalanceText == null || freeXtuBalanceText.getVisibility() != View.VISIBLE) {
            return;
        }
        if (state.loading) {
            if (state.available == null || state.available.isEmpty()) {
                if (!renderCachedFreeXtuBalance()) {
                    freeXtuBalanceText.setText(R.string.balance_action_free_balance_loading);
                }
            }
            return;
        }
        if (state.success && state.available.matches("\\d{1,30}(?:\\.\\d{1,18})?")) {
            freeXtuBalanceText.setText(getString(
                    R.string.balance_action_free_balance_format, formatXtuAmount(state.available)));
            return;
        }
        if (state.networkUnavailable && requireActivity() instanceof BalanceActionActivity) {
            ((BalanceActionActivity) requireActivity()).refreshNetworkWarning();
        }
        if (state.available != null && state.available.matches("\\d{1,30}(?:\\.\\d{1,18})?")) {
            freeXtuBalanceText.setText(getString(
                    R.string.balance_action_free_balance_cached_format, formatXtuAmount(state.available)));
        } else if (!renderCachedFreeXtuBalance()) {
            freeXtuBalanceText.setText(R.string.balance_action_free_balance_refresh_unavailable);
        }
    }

    private String formatXtuAmount(String rawAmount) {
        try {
            BigDecimal amount = new BigDecimal(rawAmount);
            NumberFormat formatter = NumberFormat.getNumberInstance(
                    requireContext().getResources().getConfiguration().getLocales().isEmpty()
                            ? Locale.ENGLISH
                            : requireContext().getResources().getConfiguration().getLocales().get(0));
            formatter.setGroupingUsed(true);
            formatter.setMinimumFractionDigits(0);
            formatter.setMaximumFractionDigits(Math.min(18,
                    Math.max(0, amount.stripTrailingZeros().scale())));
            formatter.setRoundingMode(RoundingMode.DOWN);
            return formatter.format(amount);
        } catch (NumberFormatException invalid) {
            return "0";
        }
    }

    private void onSubmitClicked() {
        if (viewModel == null || viewModel.isRunning()) return;
        clearFieldErrors();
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
                String ownUsername = viewModel.getLastUsername().trim().toUpperCase(Locale.ROOT);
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
        if (BalanceActionActivity.ACTION_DEPOSIT.equals(action)) {
            startValidatedRequest(asset, password, recipient, amount, operationMode);
            return;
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
            confirmationText = getString(confirmationMessage);
        } else {
            confirmationMessage = R.string.balance_action_confirm_withdrawal;
            confirmationText = getString(confirmationMessage, amount);
        }
        final String requestAsset = asset;
        final String requestPassword = password;
        final String requestRecipient = recipient;
        final String requestAmount = amount;
        final String requestMode = operationMode;
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.balance_action_confirm_title)
                .setMessage(confirmationText)
                .setNegativeButton(R.string.cancel, (dialog, which) -> dialog.dismiss())
                .setPositiveButton(R.string.balance_action_confirm_button,
                        (dialog, which) -> startValidatedRequest(
                                requestAsset, requestPassword, requestRecipient, requestAmount, requestMode))
                .show();
    }

    private void startValidatedRequest(String asset, String password, String recipient,
                                       String amount, String operationMode) {
        if (viewModel == null || viewModel.isRunning()) return;
        resultCard.setVisibility(View.GONE);
        latestRequestId = "";
        latestCopyAddress = "";
        latestOperationMode = operationMode;
        copyAddressButton.setVisibility(View.GONE);
        statusButton.setVisibility(View.GONE);
        viewModel.submit(action, asset, password, recipient, amount, operationMode);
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
        submitButton.setEnabled(!state.loading);
        statusButton.setEnabled(!state.loading);
        amountInput.setEnabled(!state.loading);
        passwordInput.setEnabled(!state.loading);
        if (recipientInput != null) recipientInput.setEnabled(!state.loading);
        if (transferModeGroup != null) {
            transferModeGroup.setEnabled(!state.loading);
            for (int index = 0; index < transferModeGroup.getChildCount(); index++) {
                View child = transferModeGroup.getChildAt(index);
                child.setEnabled(!state.loading);
            }
        }
        if (state.loading) {
            errorText.setVisibility(View.GONE);
            return;
        }
        if (passwordInput != null) passwordInput.setText(null);

        if (!state.success && state.networkUnavailable) {
            if (requireActivity() instanceof BalanceActionActivity) {
                ((BalanceActionActivity) requireActivity()).refreshNetworkWarning();
            }
            showError(R.string.balance_action_network_unavailable);
            return;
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
            } else if (BalanceActionActivity.ACTION_WITHDRAW.equals(action)) {
                renderWithdrawalAccepted(state.response);
            }
            // A deposit-instructions response is not a credited transaction. All accepted
            // financial/account operations are checked incrementally; later deposit credits
            // are detected by HomeActivity when its returned balances actually change.
            if (!BalanceActionActivity.ACTION_DEPOSIT.equals(action)) {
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
                    config.optString("onex_deposit_fee_percent", ""));
            appendLine(details, getString(R.string.balance_action_expiry_days),
                    config.optString("pending_expiration_days", ""));
        } else {
            appendLine(details, getString(R.string.balance_action_expiry_days),
                    config.optString("pending_expiration_days", ""));
        }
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
            showError(R.string.balance_action_server_error);
            return;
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
                if (freeXtuBalanceText != null && isSystemDisbursementMode()) {
                    freeXtuBalanceText.setText(getString(
                            R.string.balance_action_free_balance_format, formatXtuAmount(currentAvailable)));
                }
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
                showError(R.string.balance_action_network_unavailable);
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
            case "balance_too_low":
                showError(R.string.balance_action_seller_balance_too_low);
                return;
            case "campaign_already_used_for_price_cycle":
                showError(R.string.balance_action_seller_campaign_cycle_used);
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
        if (passwordInput != null) passwordInput.setText(null);
        root = null;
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
