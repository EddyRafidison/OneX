package com.onex.app;

import android.app.Activity;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;

import org.json.JSONObject;

public class RecoverBottomSheet extends DialogFragment {
    private TextInputEditText username;
    private TextInputEditText seed;
    private MaterialButton send;
    private View recoveryProgressOverlay;
    private View sheetRoot;
    private boolean recoveryBusy;

    @NonNull
    @Override
    public android.app.Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext(), R.style.ThemeOverlay_OneX_BottomSheetDialog);
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.sheet_recover, null, false);
        dialog.setContentView(view);
        sheetRoot = view;
        username = view.findViewById(R.id.etRecoveryUsername);
        seed = view.findViewById(R.id.etRecoverySeed);
        send = view.findViewById(R.id.btnSendRecovery);
        recoveryProgressOverlay = view.findViewById(R.id.recoveryProgressOverlay);
        send.setOnClickListener(v -> requestRecovery());
        dialog.setOnShowListener(ignored -> expandSheet(dialog));
        return dialog;
    }

    private void requestRecovery() {
        if (recoveryBusy) return;
        String user = username.getText() == null ? "" : username.getText().toString().trim().toUpperCase(java.util.Locale.ROOT);
        String recoverySeed = seed.getText() == null ? "" : seed.getText().toString();
        if (user.isEmpty() || recoverySeed.trim().isEmpty()) {
            showMessage(getString(R.string.required_field));
            return;
        }
        if (recoverySeed.length() < 10 || recoverySeed.length() > 50) {
            showMessage(getString(R.string.invalid_seed_length));
            return;
        }
        if (!ApiClient.isConfigured()) {
            showMessage(getString(R.string.server_not_configured));
            return;
        }
        if (!ApiClient.hasValidatedInternet(requireContext())) {
            Activity host = getActivity();
            showNetworkUnavailableOnSheet(host);
            return;
        }

        final Activity hostActivity = getActivity();
        if (hostActivity == null || hostActivity.isFinishing() || hostActivity.isDestroyed()) return;
        setRecoveryBusy(true);
        new Thread(() -> {
            JSONObject response;
            try {
                response = ApiClient.post("/app/recover-account", new JSONObject()
                        .put("user", user)
                        .put("seed", recoverySeed));
            } catch (Exception error) {
                if (!ApiClient.isNetworkUnavailable(error)) {
                    FailureLogManager.recordRequestException(hostActivity.getApplicationContext(),
                            "/app/recover-account", error);
                }
                response = new JSONObject();
                try {
                    response.put("auth", ApiClient.isNetworkUnavailable(error) ? "no_internet" : "error");
                } catch (Exception payloadError) {
                    FailureLogManager.recordJavaException(hostActivity.getApplicationContext(),
                            "Building the recovery failure response", payloadError);
                }
            }
            JSONObject result = response;
            hostActivity.runOnUiThread(() -> {
                Activity currentActivity = getActivity();
                if (!isAdded() || currentActivity == null
                        || currentActivity.isFinishing() || currentActivity.isDestroyed()) return;
                setRecoveryBusy(false);
                if ("recovery email sent".equals(result.optString("auth"))) {
                    String maskedEmail = result.optString("masked_email", "").trim();
                    String successMessage = maskedEmail.isEmpty()
                            ? getString(R.string.recovery_success)
                            : getString(R.string.recovery_success_to, maskedEmail);
                    if (currentActivity instanceof MainActivity) {
                        ((MainActivity) currentActivity).showSuccessMessage(successMessage);
                    }
                    dismissAllowingStateLoss();
                } else {
                    if (currentActivity instanceof MainActivity) {
                        ((MainActivity) currentActivity).showApiError(result, false);
                    }
                }
            });
        }).start();
    }

    private void setRecoveryBusy(boolean value) {
        recoveryBusy = value;
        if (send != null) send.setEnabled(!value);
        if (recoveryProgressOverlay != null) {
            recoveryProgressOverlay.setVisibility(value ? View.VISIBLE : View.GONE);
        }
        setCancelable(!value);
        if (getDialog() != null) getDialog().setCanceledOnTouchOutside(!value);
    }

    private void showNetworkUnavailableOnSheet(@Nullable Activity host) {
        if (host == null || host.isFinishing() || host.isDestroyed()) return;
        View anchor = sheetRoot != null ? sheetRoot : getView();
        if (host instanceof MainActivity && anchor != null) {
            ((MainActivity) host).showNetworkUnavailable(anchor);
        } else {
            AppFeedback.showNetworkUnavailableSnackbar(host, anchor);
        }
    }

    private void showMessage(String message) {
        if (getString(R.string.internet_unavailable).equals(message)) {
            Activity host = getActivity();
            showNetworkUnavailableOnSheet(host);
            return;
        }
        View view = sheetRoot != null ? sheetRoot : getView();
        if (view != null) Snackbar.make(view, message, Snackbar.LENGTH_LONG).show();
    }

    private void expandSheet(BottomSheetDialog dialog) {
        FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet != null) {
            ViewGroup.LayoutParams params = sheet.getLayoutParams();
            params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            sheet.setLayoutParams(params);
            BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
        if (dialog.getWindow() != null) dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() instanceof BottomSheetDialog) {
            expandSheet((BottomSheetDialog) getDialog());
            FailureBannerController.registerDialogHost(getActivity(), getDialog());
            Activity host = getActivity();
            View anchor = sheetRoot != null ? sheetRoot : getView();
            if (host instanceof MainActivity && anchor != null) {
                ((MainActivity) host).showNetworkUnavailable(anchor);
            }
        }
    }

    @Override
    public void onStop() {
        Activity host = getActivity();
        View anchor = sheetRoot != null ? sheetRoot : getView();
        if (host instanceof MainActivity) {
            ((MainActivity) host).clearNetworkUnavailableAnchor(anchor);
        }
        FailureBannerController.unregisterDialogHost(getDialog());
        super.onStop();
    }
}
