package com.onex.app;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.TextPaint;
import android.util.Patterns;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.onex.security.OneXDeviceAuth;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {
    private static final String PREFS = "onex_app_preferences";
    private static final String PREF_LANGUAGE = "language";
    private static final String PREF_NIGHT_MODE = "night_mode";
    private static final String PREF_LAST_USERNAME = "last_username";
    private static final String GMAIL_PACKAGE = "com.google.android.gm";

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private TextInputEditText etUsername;
    private TextInputEditText etPassword;
    private MaterialButton btnSignIn;
    private View root;
    private View loginProgressOverlay;
    private boolean busy;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        SharedPreferences preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        String language = preferences.getString(PREF_LANGUAGE, "en");
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language));
        super.onCreate(savedInstanceState);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
        setContentView(R.layout.activity_main);

        TextView appVersion = findViewById(R.id.tvAppVersion);
        appVersion.setText(getString(R.string.app_version_format, BuildConfig.VERSION_NAME));

        root = findViewById(R.id.mainRoot);
        etUsername = findViewById(R.id.etUsername);
        etPassword = findViewById(R.id.etPassword);
        btnSignIn = findViewById(R.id.btnSignIn);
        loginProgressOverlay = findViewById(R.id.loginProgressOverlay);
        String lastUsername = preferences.getString(PREF_LAST_USERNAME, "");
        if (!lastUsername.isEmpty()) etUsername.setText(lastUsername);

        TextView forgot = findViewById(R.id.tvForgotPassword);
        TextView create = findViewById(R.id.tvCreateAccount);
        MaterialButton languageButton = findViewById(R.id.btnLanguage);
        MaterialButton themeButton = findViewById(R.id.btnTheme);

        String currentLanguage = preferences.getString(PREF_LANGUAGE, "en");
        languageButton.setText("en".equals(currentLanguage) ? "FR" : "EN");
        themeButton.setText(isDarkMode() ? "☀" : "☾");

        btnSignIn.setOnClickListener(v -> signIn());
        forgot.setOnClickListener(v -> new RecoverBottomSheet().show(getSupportFragmentManager(), "recover"));
        create.setOnClickListener(v -> new RegisterBottomSheet().show(getSupportFragmentManager(), "register"));
        languageButton.setOnClickListener(v -> toggleLanguage());
        themeButton.setOnClickListener(v -> toggleTheme());

        if (!ApiClient.isConfigured()) {
            showMessage(getString(R.string.server_not_configured));
        }
    }

    private boolean isDarkMode() {
        int nightMode = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getInt(PREF_NIGHT_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        if (nightMode == AppCompatDelegate.MODE_NIGHT_YES) return true;
        if (nightMode == AppCompatDelegate.MODE_NIGHT_NO) return false;
        int current = getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return current == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    private void toggleTheme() {
        int next = isDarkMode() ? AppCompatDelegate.MODE_NIGHT_NO : AppCompatDelegate.MODE_NIGHT_YES;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt(PREF_NIGHT_MODE, next).apply();
        OneXApp.applyNightMode(getApplicationContext(), next);
    }

    private void toggleLanguage() {
        SharedPreferences preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        String oldLanguage = preferences.getString(PREF_LANGUAGE, "en");
        String nextLanguage = "en".equals(oldLanguage) ? "fr" : "en";
        preferences.edit().putString(PREF_LANGUAGE, nextLanguage).apply();
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(nextLanguage));
    }

    private void signIn() {
        if (busy) return;
        final String username = textOf(etUsername).trim().toUpperCase(java.util.Locale.ROOT);
        final String password = textOf(etPassword);
        if (username.isEmpty() || password.isEmpty()) {
            showMessage(getString(R.string.required_field));
            return;
        }
        if (!ApiClient.isConfigured()) {
            showMessage(getString(R.string.server_not_configured));
            return;
        }
        if (!ApiClient.hasValidatedInternet(this)) {
            showMessage(getString(R.string.network_error));
            return;
        }

        setBusy(true);
        io.execute(() -> {
            try {
                OneXDeviceAuth deviceAuth = new OneXDeviceAuth(getApplicationContext(), username);
                JSONObject challengePayload = new JSONObject()
                        .put("user", username)
                        .put("device_id", deviceAuth.getDeviceId())
                        .put("device_public_key", deviceAuth.getPublicKeyBase64());
                JSONObject challenge = ApiClient.post("/app/device/challenge", challengePayload);
                if (!"device challenge created".equals(challenge.optString("auth"))) {
                    runOnUiThreadSafely(() -> {
                        setBusy(false);
                        showApiError(challenge, false);
                    });
                    return;
                }

                String challengeId = challenge.optString("challenge_id", "");
                String challengeMessage = challenge.optString("challenge_message", "");
                boolean seedRequired = challenge.optBoolean("seed_required", false);
                if (challengeId.isEmpty() || challengeMessage.isEmpty()) {
                    runOnUiThreadSafely(() -> {
                        setBusy(false);
                        showMessage(getString(R.string.network_error));
                    });
                    return;
                }

                runOnUiThreadSafely(() -> {
                    if (seedRequired) {
                        setBusy(false);
                        promptForSeed(seed -> completeSignIn(username, password, seed,
                                deviceAuth, challengeId, challengeMessage));
                    } else {
                        completeSignIn(username, password, "", deviceAuth, challengeId, challengeMessage);
                    }
                });
            } catch (Exception error) {
                runOnUiThreadSafely(() -> {
                    setBusy(false);
                    showMessage(error instanceof IllegalArgumentException
                            ? error.getMessage() : getString(R.string.network_error));
                });
            }
        });
    }

    private interface SeedCallback { void onSeed(String seed); }

    private void promptForSeed(SeedCallback callback) {
        if (!isActivityAvailable()) return;
        TextInputLayout wrapper = new TextInputLayout(this);
        wrapper.setHint(getString(R.string.recovery_seed_label));
        wrapper.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        TextInputEditText input = new TextInputEditText(wrapper.getContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(50)});
        wrapper.addView(input);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(this);
        container.setPadding(pad, pad, pad, 0);
        container.addView(wrapper, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.new_device_seed_required))
                .setView(container)
                .setNegativeButton(getString(R.string.cancel), null)
                .setPositiveButton(getString(R.string.continue_label), null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String seed = textOf(input);
                    if (seed.trim().isEmpty()) {
                        wrapper.setError(getString(R.string.required_field));
                        return;
                    }
                    if (seed.length() < 10 || seed.length() > 50) {
                        wrapper.setError(getString(R.string.invalid_seed_length));
                        return;
                    }
                    dialog.dismiss();
                    callback.onSeed(seed);
                }));
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
        }
    }

    private void completeSignIn(String username, String password, String seed,
                                OneXDeviceAuth deviceAuth, String challengeId, String challengeMessage) {
        if (!isActivityAvailable()) return;
        setBusy(true);
        io.execute(() -> {
            try {
                String signature = deviceAuth.signChallenge(challengeMessage);
                JSONObject payload = new JSONObject()
                        .put("user", username)
                        .put("pswd", password)
                        .put("seed", seed)
                        .put("device_id", deviceAuth.getDeviceId())
                        .put("device_challenge_id", challengeId)
                        .put("device_signature", signature);
                JSONObject response = ApiClient.post("/app/signin", payload);
                if (response.optInt("msg", 0) == 1) {
                    String token = response.optString("tkn", "");
                    if (token.isEmpty()) throw new IllegalStateException("OneX did not return a session token.");
                    deviceAuth.saveSessionToken(token);
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                            .putString(PREF_LAST_USERNAME, username).apply();
                    boolean changeRequired = response.optBoolean("password_change_required", false);
                    runOnUiThreadSafely(() -> {
                        setBusy(false);
                        if (changeRequired) {
                            showMessage(getString(R.string.password_change_required));
                            promptForNewPassword(username, password, token, deviceAuth);
                        } else {
                            showMessage(getString(R.string.login_success));
                        }
                    });
                } else {
                    runOnUiThreadSafely(() -> {
                        setBusy(false);
                        if (response.optBoolean("device_registration_required", false)) {
                            showMessage(getString(R.string.new_device_seed_required));
                        } else if (response.optBoolean("recovery_required", false)) {
                            showMessage(getString(R.string.recovery_title));
                        } else {
                            showApiError(response, false);
                        }
                    });
                }
            } catch (Exception error) {
                runOnUiThreadSafely(() -> {
                    setBusy(false);
                    showMessage(getString(R.string.network_error));
                });
            }
        });
    }

    private void promptForNewPassword(String username, String temporaryPassword, String token,
                                      OneXDeviceAuth deviceAuth) {
        if (!isActivityAvailable()) return;
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int horizontal = (int) (20 * getResources().getDisplayMetrics().density);
        form.setPadding(horizontal, horizontal, horizontal, 0);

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
        second.topMargin = (int) (12 * getResources().getDisplayMetrics().density);
        form.addView(confirmWrapper, second);

        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.password_change_required))
                .setView(form)
                .setNegativeButton(getString(R.string.cancel), null)
                .setPositiveButton(getString(R.string.save_password), null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String next = textOf(newPassword);
                    String confirm = textOf(confirmPassword);
                    if (next.length() < 8 || next.length() > 16) {
                        newWrapper.setError(getString(R.string.invalid_password_length));
                        return;
                    }
                    if (!next.equals(confirm) || next.equals(temporaryPassword)) {
                        confirmWrapper.setError(getString(R.string.required_field));
                        return;
                    }
                    dialog.dismiss();
                    changePassword(username, temporaryPassword, next, token, deviceAuth);
                }));
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
        }
    }

    private void changePassword(String username, String oldPassword, String newPassword,
                                String token, OneXDeviceAuth deviceAuth) {
        if (!isActivityAvailable()) return;
        setBusy(true);
        io.execute(() -> {
            try {
                String path = "/app/modify-pin-or-password";
                JSONObject payload = new JSONObject()
                        .put("user", username)
                        .put("pswd1", oldPassword)
                        .put("pswd2", newPassword)
                        .put("tkn", token);
                JSONObject response = ApiClient.postProtected(path, payload, deviceAuth, token);
                String auth = response.optString("auth", "");
                runOnUiThreadSafely(() -> {
                    setBusy(false);
                    if ("updated".equals(auth) || "changed".equals(auth) || "ok".equals(auth)) {
                        deviceAuth.clearSessionToken();
                        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                                .putString(PREF_LAST_USERNAME, username).apply();
                        etUsername.setText(username);
                        etPassword.setText("");
                        showMessage(getString(R.string.password_changed));
                    } else {
                        showApiError(response, false);
                    }
                });
            } catch (Exception error) {
                runOnUiThreadSafely(() -> {
                    setBusy(false);
                    showMessage(getString(R.string.network_error));
                });
            }
        });
    }

    public void showMessage(String message) {
        if (!isActivityAvailable() || root == null) return;
        Snackbar snackbar = Snackbar.make(root, message, Snackbar.LENGTH_LONG);
        snackbar.setActionTextColor(ContextCompat.getColor(this, R.color.onex_secondary));
        snackbar.show();
    }

    public void showApiError(JSONObject response, boolean registration) {
        if (!isActivityAvailable() || response == null) return;
        String key = response.optString("auth", response.optString("auths", response.optString("msg", "")));
        String message;
        switch (key) {
            case "incorrect":
            case "incorrect password":
                message = getString(R.string.wrong_credentials);
                break;
            case "deactivated":
                message = getString(R.string.network_error);
                break;
            case "account recovery required":
                message = getString(R.string.recovery_title);
                break;
            case "temporary password expired":
                message = getString(R.string.network_error);
                break;
            case "limit reached":
                message = getString(R.string.network_error);
                break;
            case "email already registered":
                message = getString(R.string.email_exists);
                break;
            case "account_created_email_failed":
                showSignupEmailFailureDialog(response);
                return;
            case "invalid_email":
                message = getString(R.string.invalid_email);
                break;
            case "invalid_password":
                message = getString(R.string.invalid_password_length);
                break;
            case "invalid_seed":
                message = getString(R.string.invalid_seed_length);
                break;
            case "addr used":
                message = getString(R.string.wallet_exists);
                break;
            case "refund_pending":
                message = getString(R.string.registration_locked_refund);
                break;
            case "refund_check_unavailable":
                message = getString(R.string.registration_unavailable);
                break;
            case "age_restriction":
                message = getString(R.string.minors_notice);
                break;
            case "legal_consent_required":
            case "invalid_legal_language":
            case "invalid_legal_version":
                message = getString(R.string.legal_required);
                break;
            case "legal_documents_unavailable":
                message = getString(R.string.legal_load_failed);
                break;
            case "identity_storage_unavailable":
                message = getString(R.string.identity_storage_unavailable);
                break;
            case "country_selection_invalid":
                message = localizedServerMessage(response);
                if (message.isEmpty()) message = getString(R.string.country_pair_invalid);
                break;
            case "recovery email sent":
                message = getString(R.string.recovery_success);
                break;
            case "invalid device request":
            case "invalid device key or request":
            case "temporarily unavailable":
            case "failed":
            case "error":
                message = getString(R.string.network_error);
                break;
            default:
                message = key.isEmpty() ? getString(R.string.network_error) : key;
                break;
        }
        showMessage(message);
    }

    private void showSignupEmailFailureDialog(JSONObject response) {
        String maskedEmail = response == null ? "" : response.optString("masked_email", "").trim();
        String supportEmail = response == null ? "" : response.optString("support_email", "").trim();
        if (!Patterns.EMAIL_ADDRESS.matcher(supportEmail).matches()) {
            supportEmail = getString(R.string.support_email);
        }

        String message = maskedEmail.isEmpty()
                ? getString(R.string.signup_email_failed_support, supportEmail)
                : getString(R.string.signup_email_failed_support_to, maskedEmail, supportEmail);
        SpannableString clickableMessage = new SpannableString(message);
        int linkStart = message.lastIndexOf(supportEmail);
        if (linkStart >= 0) {
            final String destination = supportEmail;
            clickableMessage.setSpan(new ClickableSpan() {
                @Override
                public void onClick(View widget) {
                    openSupportEmail(destination);
                }

                @Override
                public void updateDrawState(TextPaint paint) {
                    super.updateDrawState(paint);
                    paint.setColor(ContextCompat.getColor(MainActivity.this, R.color.onex_secondary));
                    paint.setUnderlineText(true);
                }
            }, linkStart, linkStart + supportEmail.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        TextView messageView = new TextView(this);
        messageView.setText(clickableMessage);
        messageView.setTextSize(16);
        messageView.setMovementMethod(LinkMovementMethod.getInstance());
        messageView.setLinkTextColor(ContextCompat.getColor(this, R.color.onex_secondary));
        int horizontalPadding = (int) (24 * getResources().getDisplayMetrics().density + 0.5f);
        int verticalPadding = (int) (8 * getResources().getDisplayMetrics().density + 0.5f);
        messageView.setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.signup_email_failed_title)
                .setView(messageView)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private void openSupportEmail(String supportEmail) {
        String recipient = supportEmail == null || supportEmail.trim().isEmpty()
                ? getString(R.string.support_email)
                : supportEmail.trim();
        Uri mailUri = Uri.parse("mailto:" + recipient
                + "?subject=" + Uri.encode("OneX registration email delivery issue"));
        Intent gmailIntent = new Intent(Intent.ACTION_SENDTO, mailUri);
        gmailIntent.setPackage(GMAIL_PACKAGE);
        try {
            if (gmailIntent.resolveActivity(getPackageManager()) != null) {
                startActivity(gmailIntent);
                return;
            }
        } catch (ActivityNotFoundException | SecurityException ignored) {
            // Gmail is unavailable; copy the official support address instead.
        }
        copySupportEmailToClipboard(recipient);
    }

    private void copySupportEmailToClipboard(String supportEmail) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("OneX support email", supportEmail));
            showMessage(getString(R.string.support_email_copied));
        } else {
            showMessage(supportEmail);
        }
    }

    /** Selects the server's bilingual reason using the language configured in OneX. */
    private String localizedServerMessage(JSONObject response) {
        if (response == null) return "";
        String language = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(PREF_LANGUAGE, "en");
        String field = "fr".equalsIgnoreCase(language) ? "message_fr" : "message_en";
        String message = response.optString(field, "");
        return message == null ? "" : message.trim();
    }

    private void setBusy(boolean value) {
        busy = value;
        if (btnSignIn != null) {
            btnSignIn.setEnabled(!value);
            btnSignIn.setText(value ? R.string.signing_in : R.string.sign_in);
        }
        if (loginProgressOverlay != null) {
            loginProgressOverlay.setVisibility(value ? View.VISIBLE : View.GONE);
        }
    }

    private static String textOf(TextInputEditText input) {
        return input.getText() == null ? "" : input.getText().toString();
    }

    public void openLegal(String document) {
        if (!isActivityAvailable()) return;
        android.content.Intent intent = new android.content.Intent(this, LegalActivity.class);
        intent.putExtra(LegalActivity.EXTRA_DOCUMENT, document);
        startActivity(intent);
    }

    private boolean isActivityAvailable() {
        return !isFinishing() && !isDestroyed();
    }

    /** Post async completions only while this Activity can safely update its views/dialogs. */
    private void runOnUiThreadSafely(Runnable action) {
        if (action == null || !isActivityAvailable()) return;
        super.runOnUiThread(() -> {
            if (isActivityAvailable()) action.run();
        });
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }
}
