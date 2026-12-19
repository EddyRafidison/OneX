package com.onex.app;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.TextPaint;
import android.util.Patterns;
import android.view.View;
import android.view.WindowManager;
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

import org.json.JSONObject;


public class MainActivity extends AppCompatActivity {
    private static final String PREFS = "onex_app_preferences";
    private static final String PREF_LANGUAGE = "language";
    private static final String PREF_NIGHT_MODE = "night_mode";
    private static final String PREF_LAST_USERNAME = "last_username";
    private static final String GMAIL_PACKAGE = "com.google.android.gm";
    public static final String EXTRA_LOGIN_ERROR_RES = "onex.login.error.resource";
    public static final String EXTRA_PREFILL_USERNAME = "onex.login.prefill.username";
    public static final String EXTRA_PLAY_UPDATE_AVAILABLE = "onex.startup.play_update_available";
    private TextInputEditText etUsername;
    private TextInputEditText etPassword;
    private MaterialButton btnSignIn;
    private View root;
    private NetworkStatusMonitor networkStatusMonitor;
    private boolean updateDialogShown;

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
        networkStatusMonitor = new NetworkStatusMonitor(this, root);
        etUsername = findViewById(R.id.etUsername);
        etPassword = findViewById(R.id.etPassword);
        btnSignIn = findViewById(R.id.btnSignIn);
        String lastUsername = preferences.getString(PREF_LAST_USERNAME, "");
        String returnedUsername = getIntent().getStringExtra(EXTRA_PREFILL_USERNAME);
        String initialUsername = returnedUsername == null || returnedUsername.trim().isEmpty()
                ? lastUsername : returnedUsername;
        if (!initialUsername.isEmpty()) etUsername.setText(initialUsername);

        TextView forgot = findViewById(R.id.tvForgotPassword);
        TextView create = findViewById(R.id.tvCreateAccount);
        MaterialButton languageButton = findViewById(R.id.btnLanguage);
        MaterialButton themeButton = findViewById(R.id.btnTheme);

        String currentLanguage = preferences.getString(PREF_LANGUAGE, "en");
        languageButton.setText("en".equals(currentLanguage) ? "FR" : "EN");
        themeButton.setText(isDarkMode() ? "☀" : "☾");

        btnSignIn.setOnClickListener(v -> signIn());
        MaterialButton debugPreviewButton = findViewById(R.id.btnDebugPreview);
        MaterialButton debugFailureTestButton = findViewById(R.id.btnDebugFailureTest);
        if (BuildConfig.DEBUG) {
            debugPreviewButton.setVisibility(View.VISIBLE);
            debugPreviewButton.setOnClickListener(v -> {
                Intent previewIntent = new Intent(this, HomeActivity.class);
                previewIntent.putExtra(DebugPreview.EXTRA_ENABLED, true);
                startActivity(previewIntent);
                finish();
            });
            if (debugFailureTestButton != null) {
                debugFailureTestButton.setVisibility(View.VISIBLE);
                debugFailureTestButton.setOnClickListener(v -> triggerDebugFailureBannerTest());
            }
        } else {
            debugPreviewButton.setVisibility(View.GONE);
            if (debugFailureTestButton != null) debugFailureTestButton.setVisibility(View.GONE);
        }
        forgot.setOnClickListener(v -> new RecoverBottomSheet().show(getSupportFragmentManager(), "recover"));
        create.setOnClickListener(v -> new RegisterBottomSheet().show(getSupportFragmentManager(), "register"));
        languageButton.setOnClickListener(v -> toggleLanguage());
        themeButton.setOnClickListener(v -> toggleTheme());

        if (!ApiClient.isConfigured()) {
            showMessage(getString(R.string.server_not_configured));
        }
        handleLoginReturn(getIntent());
        handlePlayStoreUpdateIntent(getIntent());
    }


    /** Deliberately raises and catches a test exception in Debug to verify the diagnostic banner. */
    private void triggerDebugFailureBannerTest() {
        if (!BuildConfig.DEBUG || isFinishing() || isDestroyed()) return;
        try {
            throw new IllegalStateException(
                    "Intentional Debug exception used to verify the OneX diagnostic banner.");
        } catch (IllegalStateException testException) {
            FailureLogManager.recordJavaException(getApplicationContext(),
                    "Debug-only diagnostic banner verification", testException);
        }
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
    }

    @Override
    protected void onStop() {
        if (networkStatusMonitor != null) networkStatusMonitor.stop();
        super.onStop();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleLoginReturn(intent);
        handlePlayStoreUpdateIntent(intent);
    }

    private void handlePlayStoreUpdateIntent(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(EXTRA_PLAY_UPDATE_AVAILABLE, false)) return;
        intent.removeExtra(EXTRA_PLAY_UPDATE_AVAILABLE);
        if (updateDialogShown || root == null) return;
        updateDialogShown = true;
        root.post(() -> {
            if (!isActivityAvailable()) return;
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.play_update_title)
                    .setMessage(R.string.play_update_message)
                    .setNegativeButton(R.string.play_update_ignore, (dialog, which) -> dialog.dismiss())
                    .setPositiveButton(R.string.play_update_open_store,
                            (dialog, which) -> openPlayStoreListing())
                    .setCancelable(true)
                    .show();
        });
    }

    private void openPlayStoreListing() {
        String appId = getPackageName();
        Uri marketUri = Uri.parse("market://details?id=" + Uri.encode(appId));
        Intent marketIntent = new Intent(Intent.ACTION_VIEW, marketUri);
        marketIntent.setPackage("com.android.vending");
        try {
            startActivity(marketIntent);
            return;
        } catch (ActivityNotFoundException | SecurityException ignored) {
            // Use the public Play Store URL when the Play Store app is unavailable.
        }

        Uri webUri = Uri.parse("https://play.google.com/store/apps/details?id=" + Uri.encode(appId));
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, webUri));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            FailureLogManager.recordJavaException(getApplicationContext(),
                    "Opening the Play Store listing", unavailable);
        }
    }

    public void showNetworkUnavailable() {
        showNetworkUnavailable(null);
    }

    /** Routes an offline warning into a modal Fragment while it covers this Activity. */
    public void showNetworkUnavailable(@Nullable View modalAnchor) {
        if (!isActivityAvailable()) return;
        if (networkStatusMonitor != null) {
            if (modalAnchor != null) {
                networkStatusMonitor.setTemporaryWarningAnchor(modalAnchor);
            } else {
                networkStatusMonitor.refresh();
            }
        } else {
            AppFeedback.showNetworkUnavailableSnackbar(this,
                    modalAnchor != null ? modalAnchor : root);
        }
    }

    /** Called by modal BottomSheets to restore the normal Activity warning position. */
    public void clearNetworkUnavailableAnchor(@Nullable View modalAnchor) {
        if (networkStatusMonitor != null) {
            networkStatusMonitor.clearTemporaryWarningAnchor(modalAnchor);
        }
    }

    private void handleLoginReturn(Intent intent) {
        if (intent == null) return;
        String prefillUsername = intent.getStringExtra(EXTRA_PREFILL_USERNAME);
        if (prefillUsername != null && !prefillUsername.trim().isEmpty() && etUsername != null) {
            etUsername.setText(prefillUsername);
        }
        int messageRes = intent.getIntExtra(EXTRA_LOGIN_ERROR_RES, 0);
        if (messageRes != 0) {
            if (etPassword != null) etPassword.setText("");
            if (messageRes == R.string.internet_unavailable) {
                showNetworkUnavailable();
            } else if (isPositiveServerNotice(messageRes)) {
                root.post(() -> {
                    if (isActivityAvailable()) {
                        AppFeedback.showSuccessTop(this, getString(messageRes));
                    }
                });
            }
            intent.removeExtra(EXTRA_LOGIN_ERROR_RES);
        }
        intent.removeExtra(EXTRA_PREFILL_USERNAME);
    }

    private boolean isPositiveServerNotice(int messageRes) {
        return messageRes == R.string.password_changed
                || messageRes == R.string.account_action_password_changed
                || messageRes == R.string.account_action_seed_changed
                || messageRes == R.string.account_action_deleted;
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

        // Do not wait for a network probe or OneX response before showing the home screen.
        // Credentials remain in process memory only and are consumed by SignInViewModel.
        OneXApp.setPendingSignIn(username, password);
        btnSignIn.setEnabled(false);
        try {
            startActivity(new Intent(this, HomeActivity.class));
            finish();
        } catch (RuntimeException navigationError) {
            OneXApp.clearPendingSignIn();
            btnSignIn.setEnabled(true);
            FailureLogManager.recordJavaException(getApplicationContext(),
                    "Opening the authenticated Home screen", navigationError);
        }
    }

    public void showMessage(String message) {
        if (!isActivityAvailable() || root == null) return;
        if (getString(R.string.internet_unavailable).equals(message)) {
            showNetworkUnavailable();
            return;
        }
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
                message = getString(R.string.account_deactivated);
                break;
            case "account recovery required":
                message = getString(R.string.account_recovery_required);
                break;
            case "device challenge expired":
                message = getString(R.string.device_challenge_expired);
                break;
            case "invalid device proof":
            case "invalid device key or request":
            case "invalid device request":
                message = getString(R.string.device_auth_failed);
                break;
            case "incorrect seed":
                message = getString(R.string.incorrect_seed);
                break;
            case "device registration limit reached":
                message = getString(R.string.device_registration_limit_reached);
                break;
            case "device registration requires a 10-to-50-character seed":
                message = getString(R.string.new_device_seed_required);
                break;
            case "temporary password expired":
                message = getString(R.string.network_error);
                break;
            case "limit reached":
                message = getString(R.string.api_rate_limited);
                break;
            case "email already registered":
                message = getString(R.string.email_exists);
                break;
            case "account_created_email_failed":
                FailureLogManager.recordServerFailure(getApplicationContext(), "/app/signup",
                        "The account was created, but the confirmation email could not be delivered.");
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
                AppFeedback.showSuccessTop(this, getString(R.string.recovery_success));
                return;
            case "no_internet":
                showNetworkUnavailable();
                return;
            case "temporarily unavailable":
            case "failed":
            case "error":
                message = getString(R.string.network_error);
                break;
            default:
                message = key.isEmpty() ? getString(R.string.network_error) : key;
                break;
        }
        // ApiClient has already recorded recognized failures. This fallback covers only
        // negative business responses whose server token is not in the generic classifier.
        String failureReason = FailureLogManager.extractServerFailureReason(
                "OneX request", response, response.optInt("_http_status", 200));
        if (failureReason == null) {
            FailureLogManager.recordServerFailure(getApplicationContext(), "OneX request", message);
        }
    }

    public void showSuccessMessage(String message) {
        AppFeedback.showSuccessTop(this, message);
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

    /** Selects the OneX's bilingual reason using the language configured in OneX. */
    private String localizedServerMessage(JSONObject response) {
        if (response == null) return "";
        String language = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(PREF_LANGUAGE, "en");
        String field = "fr".equalsIgnoreCase(language) ? "message_fr" : "message_en";
        String message = response.optString(field, "");
        return message == null ? "" : message.trim();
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

}
