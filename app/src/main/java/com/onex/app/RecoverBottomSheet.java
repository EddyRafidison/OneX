package com.onex.app;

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

    @NonNull
    @Override
    public android.app.Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext(), R.style.ThemeOverlay_OneX_BottomSheetDialog);
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.sheet_recover, null, false);
        dialog.setContentView(view);
        username = view.findViewById(R.id.etRecoveryUsername);
        seed = view.findViewById(R.id.etRecoverySeed);
        send = view.findViewById(R.id.btnSendRecovery);
        send.setOnClickListener(v -> requestRecovery());
        dialog.setOnShowListener(ignored -> expandSheet(dialog));
        return dialog;
    }

    private void requestRecovery() {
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

        send.setEnabled(false);
        send.setText("…");
        new Thread(() -> {
            JSONObject response;
            try {
                response = ApiClient.post("/app/recover-account", new JSONObject()
                        .put("user", user)
                        .put("seed", recoverySeed));
            } catch (Exception error) {
                response = new JSONObject();
                try { response.put("auth", "error"); } catch (Exception ignored) { }
            }
            JSONObject result = response;
            if (!isAdded()) return;
            requireActivity().runOnUiThread(() -> {
                send.setEnabled(true);
                send.setText(getString(R.string.send_recovery));
                if ("recovery email sent".equals(result.optString("auth"))) {
                    ((MainActivity) requireActivity()).showMessage(getString(R.string.recovery_success));
                    dismissAllowingStateLoss();
                } else {
                    ((MainActivity) requireActivity()).showApiError(result, false);
                }
            });
        }).start();
    }

    private void showMessage(String message) {
        View view = getView();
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
        if (getDialog() instanceof BottomSheetDialog) expandSheet((BottomSheetDialog) getDialog());
    }
}
