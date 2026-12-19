package com.onex.app;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import org.json.JSONObject;

/** Form and validation rules for the four existing protected OneX account endpoints. */
public final class AccountActionFragment extends Fragment {
    private static final String ARG_ACTION = "action";

    private String action;
    private AccountActionViewModel viewModel;
    private View root;
    private TextInputLayout currentLayout;
    private TextInputLayout newLayout;
    private TextInputLayout confirmLayout;
    private TextInputLayout subjectLayout;
    private TextInputLayout messageLayout;
    private TextInputLayout deleteConfirmLayout;
    private TextInputEditText currentPassword;
    private TextInputEditText newValue;
    private TextInputEditText confirmValue;
    private TextInputEditText subject;
    private TextInputEditText message;
    private TextInputEditText deleteConfirmation;
    private TextView errorText;
    private MaterialButton submitButton;
    private boolean handledSuccess;
    private boolean debugPreview;

    public static AccountActionFragment newInstance(String action) {
        AccountActionFragment fragment = new AccountActionFragment();
        Bundle args = new Bundle();
        args.putString(ARG_ACTION, action);
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_account_action, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        root = view;
        debugPreview = requireActivity() instanceof AccountActionActivity
                && ((AccountActionActivity) requireActivity()).isDebugPreview();
        action = getArguments() == null ? null : getArguments().getString(ARG_ACTION);
        if (!AccountActionActivity.isSupportedAction(action)) {
            requireActivity().finish();
            return;
        }

        TextView heading = view.findViewById(R.id.tvActionHeading);
        TextView rules = view.findViewById(R.id.tvActionRules);
        currentLayout = view.findViewById(R.id.tilActionCurrentPassword);
        newLayout = view.findViewById(R.id.tilActionNewValue);
        confirmLayout = view.findViewById(R.id.tilActionConfirmValue);
        subjectLayout = view.findViewById(R.id.tilActionSubject);
        messageLayout = view.findViewById(R.id.tilActionMessage);
        deleteConfirmLayout = view.findViewById(R.id.tilActionDeleteConfirm);
        currentPassword = view.findViewById(R.id.etActionCurrentPassword);
        newValue = view.findViewById(R.id.etActionNewValue);
        confirmValue = view.findViewById(R.id.etActionConfirmValue);
        subject = view.findViewById(R.id.etActionSubject);
        message = view.findViewById(R.id.etActionMessage);
        deleteConfirmation = view.findViewById(R.id.etActionDeleteConfirm);
        errorText = view.findViewById(R.id.tvActionError);
        submitButton = view.findViewById(R.id.btnActionSubmit);

        configureAction(heading, rules);
        currentPassword.setSaveEnabled(false);
        newValue.setSaveEnabled(false);
        confirmValue.setSaveEnabled(false);
        deleteConfirmation.setSaveEnabled(false);
        viewModel = new ViewModelProvider(this).get(AccountActionViewModel.class);
        viewModel.getResult().observe(getViewLifecycleOwner(), this::renderResult);
        requireActivity().getOnBackPressedDispatcher().addCallback(
                getViewLifecycleOwner(), new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        if (viewModel != null && viewModel.isRunning()) {
                            Snackbar.make(root, R.string.account_action_sending, Snackbar.LENGTH_LONG).show();
                            return;
                        }
                        setEnabled(false);
                        requireActivity().getOnBackPressedDispatcher().onBackPressed();
                    }
                });
        submitButton.setOnClickListener(ignored -> submit());
    }

    private void configureAction(TextView heading, TextView rules) {
        boolean temporaryPassword = AccountActionActivity.ACTION_TEMP_PASSWORD.equals(action);
        boolean password = AccountActionActivity.ACTION_PASSWORD.equals(action) || temporaryPassword;
        boolean seed = AccountActionActivity.ACTION_SEED.equals(action);
        boolean contact = AccountActionActivity.ACTION_CONTACT.equals(action);
        boolean delete = AccountActionActivity.ACTION_DELETE.equals(action);
        int title;
        int ruleText;
        if (password) {
            title = R.string.account_action_title_password;
            ruleText = temporaryPassword
                    ? R.string.account_action_temporary_password_rules
                    : R.string.account_action_password_rules;
            currentLayout.setHint(temporaryPassword
                    ? getString(R.string.account_action_temporary_password)
                    : getString(R.string.account_action_current_password));
            newLayout.setHint(getString(R.string.account_action_new_password));
            confirmLayout.setHint(getString(R.string.account_action_confirm_password));
            newValue.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            confirmValue.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            newValue.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(16)});
            confirmValue.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(16)});
        } else if (seed) {
            title = R.string.account_action_title_seed;
            ruleText = R.string.account_action_seed_rules;
            newLayout.setHint(getString(R.string.account_action_new_seed));
            confirmLayout.setHint(getString(R.string.account_action_confirm_seed));
            newValue.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            confirmValue.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            newValue.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(50)});
            confirmValue.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(50)});
        } else if (contact) {
            title = R.string.account_action_title_contact;
            ruleText = R.string.account_action_contact_rules;
        } else {
            title = R.string.account_action_title_delete;
            ruleText = R.string.account_action_delete_rules;
        }
        heading.setText(title);
        rules.setText(ruleText);
        newLayout.setVisibility(password || seed ? View.VISIBLE : View.GONE);
        confirmLayout.setVisibility(password || seed ? View.VISIBLE : View.GONE);
        subjectLayout.setVisibility(contact ? View.VISIBLE : View.GONE);
        messageLayout.setVisibility(contact ? View.VISIBLE : View.GONE);
        deleteConfirmLayout.setVisibility(delete ? View.VISIBLE : View.GONE);
        submitButton.setText(delete ? R.string.menu_delete_account : R.string.account_action_submit);
        submitButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                androidx.core.content.ContextCompat.getColor(requireContext(),
                        delete ? R.color.onex_error : R.color.onex_primary)));
    }

    private void submit() {
        if (viewModel == null || viewModel.isRunning()) return;
        clearErrors();
        String current = valueOf(currentPassword);
        if (AccountActionActivity.ACTION_TEMP_PASSWORD.equals(action)) {
            if (!current.matches("\\d{7}")) {
                currentLayout.setError(getString(R.string.account_action_temporary_current_password_length));
                return;
            }
        } else if (current.length() < 8 || current.length() > 16) {
            currentLayout.setError(getString(R.string.account_action_current_password_length));
            return;
        }

        String next = valueOf(newValue);
        String confirm = valueOf(confirmValue);
        String subjectText = valueOf(subject).trim();
        String messageText = valueOf(message).trim();

        if (AccountActionActivity.ACTION_PASSWORD.equals(action)
                || AccountActionActivity.ACTION_TEMP_PASSWORD.equals(action)) {
            if (next.length() < 8 || next.length() > 16) {
                newLayout.setError(getString(R.string.account_action_password_length));
                return;
            }
            if (!next.equals(confirm)) {
                confirmLayout.setError(getString(R.string.account_action_mismatch));
                return;
            }
            if (next.equals(current)) {
                newLayout.setError(getString(R.string.account_action_password_same));
                return;
            }
        } else if (AccountActionActivity.ACTION_SEED.equals(action)) {
            if (next.length() < 10 || next.length() > 50) {
                newLayout.setError(getString(R.string.account_action_seed_length));
                return;
            }
            if (!next.equals(confirm)) {
                confirmLayout.setError(getString(R.string.account_action_mismatch));
                return;
            }
        } else if (AccountActionActivity.ACTION_CONTACT.equals(action)) {
            if (subjectText.isEmpty() || messageText.isEmpty()) {
                if (subjectText.isEmpty()) subjectLayout.setError(getString(R.string.account_action_required));
                if (messageText.isEmpty()) messageLayout.setError(getString(R.string.account_action_required));
                return;
            }
        } else if (AccountActionActivity.ACTION_DELETE.equals(action)) {
            String expected = "fr".equalsIgnoreCase(AppLocale.primaryLanguage(requireContext()))
                    ? "SUPPRIMER" : "DELETE";
            if (!expected.equals(valueOf(deleteConfirmation).trim())) {
                deleteConfirmLayout.setError(getString(R.string.account_action_delete_keyword));
                return;
            }
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.account_action_title_delete)
                    .setMessage(R.string.account_action_delete_rules)
                    .setNegativeButton(R.string.cancel, (dialog, which) -> dialog.dismiss())
                    .setPositiveButton(R.string.menu_delete_account, (dialog, which) -> send(current, next, subjectText, messageText))
                    .show();
            return;
        }
        send(current, next, subjectText, messageText);
    }

    private void send(String current, String next, String subjectText, String messageText) {
        android.content.SharedPreferences prefs = requireContext().getSharedPreferences(
                "onex_app_preferences", android.content.Context.MODE_PRIVATE);
        String username = prefs.getString("last_username", "");
        if (debugPreview) {
            Snackbar.make(root, R.string.debug_preview_operation_blocked,
                    Snackbar.LENGTH_LONG).show();
            return;
        }
        if (username == null || username.trim().isEmpty()) {
            showError(R.string.account_action_session_missing);
            return;
        }
        submitButton.setEnabled(false);
        submitButton.setText(R.string.account_action_sending);
        errorText.setVisibility(View.GONE);
        viewModel.submit(action, username, current, next, subjectText, messageText);
    }

    private void renderResult(AccountActionViewModel.ResultState state) {
        if (!isAdded() || state == null || !action.equals(state.action)) return;
        submitButton.setEnabled(!state.loading);
        submitButton.setText(AccountActionActivity.ACTION_DELETE.equals(action)
                ? R.string.menu_delete_account : R.string.account_action_submit);
        if (state.loading) return;
        if (state.success && !handledSuccess) {
            handledSuccess = true;
            handleSuccess();
            return;
        }
        if (!state.success) {
            if (state.networkUnavailable && getActivity() instanceof AccountActionActivity) {
                ((AccountActionActivity) requireActivity()).refreshNetworkWarning();
                errorText.setVisibility(View.GONE);
            } else {
                showError(mapActionError(state.response, false));
            }
        }
    }

    private void handleSuccess() {
        if (AccountActionActivity.ACTION_CONTACT.equals(action)) {
            AppFeedback.showSuccessTop(requireActivity(), getString(R.string.account_action_sent));
            subject.setText("");
            message.setText("");
            currentPassword.setText("");
            handledSuccess = false;
            return;
        }
        int notice;
        boolean deleted = AccountActionActivity.ACTION_DELETE.equals(action);
        if (deleted) {
            notice = R.string.account_action_deleted;
        } else if (AccountActionActivity.ACTION_PASSWORD.equals(action)
                || AccountActionActivity.ACTION_TEMP_PASSWORD.equals(action)) {
            notice = R.string.account_action_password_changed;
        } else {
            notice = R.string.account_action_seed_changed;
        }
        String username = requireContext().getSharedPreferences(
                "onex_app_preferences", android.content.Context.MODE_PRIVATE)
                .getString("last_username", "");
        Intent intent = new Intent(requireContext(), MainActivity.class);
        intent.putExtra(MainActivity.EXTRA_LOGIN_ERROR_RES, notice);
        if (!deleted && username != null && !username.trim().isEmpty()) {
            intent.putExtra(MainActivity.EXTRA_PREFILL_USERNAME, username);
        } else {
            requireContext().getSharedPreferences("onex_app_preferences", android.content.Context.MODE_PRIVATE)
                    .edit().remove("last_username").apply();
        }
        if (deleted) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        } else {
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        }
        startActivity(intent);
        requireActivity().finish();
    }

    private int mapActionError(JSONObject response, boolean networkUnavailable) {
        if (networkUnavailable) return R.string.account_action_network_error;
        if (response == null) return R.string.account_action_server_error;
        String key = response.optString("auth", response.optString("auths",
                response.optString("status", ""))).trim();
        if ("session_missing".equals(key) || "forbidden request".equals(key)) {
            return R.string.account_action_session_expired;
        }
        if ("incorrect".equals(key) || "incorrect password".equals(key)) {
            return R.string.account_action_wrong_password;
        }
        if ("deactivated".equals(key)) return R.string.account_action_deactivated;
        if ("not allowed".equals(key)) return R.string.account_action_not_allowed;
        if ("limit reached".equals(key)) return R.string.account_action_limit;
        if ("failed, balance > 2".equals(key) || key.startsWith("failed,")
                || "global_disbursement_in_progress".equals(key)) {
            return R.string.account_action_delete_restricted;
        }
        if ("forbidden request".equals(response.optString("status"))) {
            return R.string.account_action_session_expired;
        }
        return R.string.account_action_server_error;
    }

    @Override
    public void onDestroyView() {
        if (currentPassword != null) currentPassword.setText(null);
        if (newValue != null) newValue.setText(null);
        if (confirmValue != null) confirmValue.setText(null);
        if (deleteConfirmation != null) deleteConfirmation.setText(null);
        root = null;
        super.onDestroyView();
    }

    private void clearErrors() {
        currentLayout.setError(null);
        newLayout.setError(null);
        confirmLayout.setError(null);
        subjectLayout.setError(null);
        messageLayout.setError(null);
        deleteConfirmLayout.setError(null);
        errorText.setVisibility(View.GONE);
    }

    private void showError(int stringRes) {
        if (!isAdded() || errorText == null) return;
        errorText.setText(stringRes);
        errorText.setVisibility(View.VISIBLE);
    }

    private static String valueOf(TextInputEditText field) {
        return field.getText() == null ? "" : field.getText().toString();
    }
}
