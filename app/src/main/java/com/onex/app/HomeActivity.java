package com.onex.app;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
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

import org.json.JSONObject;

import java.util.EnumMap;
import java.util.Map;

import java.text.DateFormat;
import java.util.Date;

/** Home shell opens immediately; authentication continues securely in the background. */
public final class HomeActivity extends AppCompatActivity {
    private SignInViewModel viewModel;
    private DrawerLayout drawerLayout;
    private ImageButton accountInfoButton;
    private LinearProgressIndicator authProgress;
    private TextView authStatus;
    private TextView homeUsername;
    private TextView drawerUsername;
    private TextView drawerDeviceStatus;
    private TextView drawerSessionStatus;
    private TextView drawerQrUsername;
    private ImageView drawerQrCode;
    private TextView passwordDialogError;
    private View root;
    private NetworkStatusMonitor networkStatusMonitor;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable failureNavigationRunnable;
    private boolean failureReturnPending;
    private int pendingFailureMessageRes;

    private boolean authenticated;
    private boolean navigationHandled;
    private boolean seedDialogShowing;
    private boolean passwordDialogShowing;
    private androidx.appcompat.app.AlertDialog seedDialog;
    private androidx.appcompat.app.AlertDialog passwordDialog;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
        setContentView(R.layout.activity_home);

        root = findViewById(R.id.homeRoot);
        networkStatusMonitor = new NetworkStatusMonitor(this, root);
        drawerLayout = findViewById(R.id.homeDrawerLayout);
        accountInfoButton = findViewById(R.id.btnAccountInfo);
        authProgress = findViewById(R.id.homeAuthProgress);
        authStatus = findViewById(R.id.tvHomeAuthStatus);
        homeUsername = findViewById(R.id.tvHomeUsername);
        drawerUsername = findViewById(R.id.tvDrawerUsername);
        drawerDeviceStatus = findViewById(R.id.tvDrawerDeviceStatus);
        drawerSessionStatus = findViewById(R.id.tvDrawerSessionStatus);
        drawerQrUsername = findViewById(R.id.tvDrawerQrUsername);
        drawerQrCode = findViewById(R.id.ivDrawerQrCode);

        authProgress.setProgress(10);
        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED, GravityCompat.END);
        drawerLayout.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override
            public void onDrawerOpened(View drawerView) {
                updateDrawerToggle(true);
            }

            @Override
            public void onDrawerClosed(View drawerView) {
                updateDrawerToggle(false);
            }
        });
        accountInfoButton.setOnClickListener(v -> toggleAccountDrawer());
        makeAccountDrawerFullWidth();

        viewModel = new ViewModelProvider(this).get(SignInViewModel.class);
        viewModel.getState().observe(this, this::renderState);
        viewModel.start(OneXApp.consumePendingSignIn());
        String initialUsername = viewModel.getUsername().isEmpty()
                ? "XUSER-000000" : viewModel.getUsername();
        homeUsername.setText(viewModel.getUsername().isEmpty() ? "—" : viewModel.getUsername());
        drawerUsername.setText(viewModel.getUsername().isEmpty() ? "XUSER-000000" : viewModel.getUsername());
        updateDrawerQrCode(initialUsername);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (drawerLayout.isDrawerVisible(GravityCompat.END)) {
                    drawerLayout.closeDrawer(GravityCompat.END);
                    return;
                }
                if (!authenticated) {
                    showMessage(getString(R.string.home_auth_in_progress_back_blocked));
                    return;
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (networkStatusMonitor != null) networkStatusMonitor.start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (networkStatusMonitor != null) networkStatusMonitor.onActivityResumed();
        if (failureReturnPending && BuildConfig.DEBUG) scheduleFailureReturn();
    }

    @Override
    protected void onStop() {
        if (failureNavigationRunnable != null) {
            mainHandler.removeCallbacks(failureNavigationRunnable);
            failureNavigationRunnable = null;
        }
        if (networkStatusMonitor != null) networkStatusMonitor.stop();
        super.onStop();
    }

    private void renderState(SignInViewModel.UiState state) {
        if (state == null || navigationHandled) return;
        authProgress.setProgress(state.progress);
        switch (state.status) {
            case IDLE:
                authStatus.setText(R.string.home_auth_starting);
                break;
            case REQUESTING_CHALLENGE:
                authStatus.setText(R.string.home_auth_requesting);
                break;
            case WAITING_FOR_SEED:
                if (viewModel.isSeedSubmissionInProgress()) {
                    authStatus.setText(R.string.home_auth_verifying);
                } else {
                    authStatus.setText(R.string.home_auth_waiting_seed);
                    showSeedPrompt();
                }
                break;
            case SIGNING_IN:
                authStatus.setText(R.string.home_auth_verifying);
                break;
            case PASSWORD_CHANGE_REQUIRED:
                authStatus.setText(R.string.home_auth_password_change);
                showPasswordChangePrompt(false);
                break;
            case PASSWORD_CHANGE_RUNNING:
                authStatus.setText(R.string.home_auth_password_saving);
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
                } else {
                    showMessage(getString(passwordErrorRes));
                }
                authStatus.setText(R.string.home_auth_password_change);
                break;
            case PASSWORD_CHANGED:
                returnToLogin(R.string.password_changed);
                break;
            case SUCCESS:
                authenticated = true;
                authProgress.setProgress(100);
                authStatus.setText(R.string.home_auth_ready);
                drawerDeviceStatus.setText(state.response != null
                        && state.response.optBoolean("device_replaced", false)
                        ? R.string.account_device_replaced : R.string.account_device_active);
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
        authStatus.setText(messageRes);
        authProgress.setProgress(10);
        if (messageRes == R.string.internet_unavailable && networkStatusMonitor != null) {
            networkStatusMonitor.refresh();
        } else {
            showMessage(getString(messageRes));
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

    private void updateDrawerQrCode(String username) {
        if (drawerQrCode == null || drawerQrUsername == null) return;
        String qrValue = username == null || username.trim().isEmpty()
                ? "XUSER-000000" : username.trim();
        drawerQrUsername.setText(qrValue);
        drawerQrCode.setContentDescription(getString(R.string.account_qr_code_description, qrValue));
        try {
            int size = 360;
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            hints.put(EncodeHintType.MARGIN, 1);
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            BitMatrix matrix = new QRCodeWriter().encode(
                    qrValue, BarcodeFormat.QR_CODE, size, size, hints);
            Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            int[] pixels = new int[size * size];
            for (int y = 0; y < size; y++) {
                int rowOffset = y * size;
                for (int x = 0; x < size; x++) {
                    pixels[rowOffset + x] = matrix.get(x, y) ? Color.BLACK : Color.WHITE;
                }
            }
            bitmap.setPixels(pixels, 0, size, 0, 0, size, size);
            drawerQrCode.setImageBitmap(bitmap);
            drawerQrCode.setVisibility(View.VISIBLE);
        } catch (WriterException | RuntimeException generationError) {
            drawerQrCode.setImageDrawable(null);
            drawerQrCode.setVisibility(View.GONE);
        }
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
     * DrawerLayout retire toujours ~64 dp à la largeur d'un tiroir "match_parent".
     * On impose donc la largeur exacte du DrawerLayout, et on la met à jour si elle change
     * (rotation, multi-fenêtre).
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

    private void showMessage(String message) {
        if (isFinishing() || isDestroyed() || root == null) return;
        Snackbar.make(root, message, Snackbar.LENGTH_LONG).show();
    }

    @Override
    protected void onDestroy() {
        if (failureNavigationRunnable != null) {
            mainHandler.removeCallbacks(failureNavigationRunnable);
            failureNavigationRunnable = null;
        }
        if (networkStatusMonitor != null) networkStatusMonitor.stop();
        super.onDestroy();
    }
}
