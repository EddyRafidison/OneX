package com.onex.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.snackbar.Snackbar;

import org.json.JSONObject;

public class LegalActivity extends AppCompatActivity {
    public static final String EXTRA_DOCUMENT = "document";
    public static final String EXTRA_DOCUMENT_VERSION = "document_version";
    public static final String EXTRA_DOCUMENT_LANGUAGE = "document_language";
    public static final String EXTRA_REQUIRE_ACCEPTANCE = "require_legal_acceptance";
    public static final String EXTRA_USERNAME = "legal_username";
    public static final String EXTRA_LEGAL_ACCEPTED = "legal_accepted";

    private WebView web;
    private MaterialButton confirmButton;
    private LinearProgressIndicator progress;
    private ApiRequestProgressManager.Subscription requestProgressSubscription;
    private View root;
    private NetworkStatusMonitor networkStatusMonitor;
    private boolean pageLoaded;
    private String documentType;
    private String documentVersion = "";
    private String documentLanguage = "en";
    private boolean requireAcceptance;
    private boolean submittingAcceptance;
    private String accountUsername = "";

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_legal);

        root = findViewById(R.id.legalRoot);
        networkStatusMonitor = new NetworkStatusMonitor(this, root);
        String requestedDocument = getIntent().getStringExtra(EXTRA_DOCUMENT);
        if (!"terms".equals(requestedDocument) && !"privacy".equals(requestedDocument)) {
            finish();
            return;
        }
        documentType = requestedDocument;
        requireAcceptance = getIntent().getBooleanExtra(EXTRA_REQUIRE_ACCEPTANCE, false);
        accountUsername = getIntent().getStringExtra(EXTRA_USERNAME);
        if (accountUsername == null || accountUsername.trim().isEmpty()) {
            accountUsername = getSharedPreferences("onex_app_preferences", MODE_PRIVATE)
                    .getString("last_username", "");
        }

        TextView title = findViewById(R.id.tvLegalTitle);
        title.setText("terms".equals(documentType) ? R.string.terms_title : R.string.privacy_title);
        setTitle("terms".equals(documentType) ? R.string.terms_title : R.string.privacy_title);
        findViewById(R.id.btnLegalBack).setOnClickListener(
                view -> getOnBackPressedDispatcher().onBackPressed());
        web = findViewById(R.id.webLegal);
        progress = findViewById(R.id.legalProgress);
        confirmButton = findViewById(R.id.btnConfirmLegal);
        confirmButton.setEnabled(false);
        confirmButton.setOnClickListener(view -> confirmReadDocument());

        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(false);
        settings.setDomStorageEnabled(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setLoadsImagesAutomatically(true);
        settings.setBlockNetworkLoads(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportMultipleWindows(false);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                // The legal reader is display-only: do not allow the document to navigate away.
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (isFinishing() || isDestroyed() || web == null || view != web) return;
                pageLoaded = true;
                view.post(LegalActivity.this::updateConfirmButton);
            }
        });
        web.setOnScrollChangeListener((view, scrollX, scrollY, oldScrollX, oldScrollY) -> updateConfirmButton());

        documentLanguage = resolveLegalLanguage();
        loadDocument();
    }

    @Override
    protected void onStart() {
        super.onStart();
        requestProgressSubscription = ApiRequestProgressManager.bind(progress);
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
        if (requestProgressSubscription != null) {
            requestProgressSubscription.close();
            requestProgressSubscription = null;
        }
        super.onStop();
    }

    private String resolveLegalLanguage() {
        String language = AppCompatDelegate.getApplicationLocales().isEmpty()
                ? java.util.Locale.getDefault().getLanguage()
                : AppCompatDelegate.getApplicationLocales().get(0).getLanguage();
        return "fr".equalsIgnoreCase(language) ? "fr" : "en";
    }

    private void loadDocument() {
        if (!ApiClient.isConfigured()) {
            showError(getString(R.string.server_not_configured));
            return;
        }
        confirmButton.setEnabled(false);
        String path = "/app/privacy-terms-info?l=" + documentLanguage + "&r=" + documentType;
        new Thread(() -> {
            try {
                ApiClient.LegalDocument result = ApiClient.getLegalDocument(path, documentLanguage);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || web == null) return;
                    documentVersion = result.version;
                    web.loadDataWithBaseURL(
                            BuildConfig.ONEX_API_BASE_URL,
                            result.html,
                            "text/html",
                            "UTF-8",
                            null
                    );
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || web == null) return;
                        pageLoaded = false;
                    if (confirmButton != null) confirmButton.setEnabled(false);
                    if (ApiClient.isNetworkUnavailable(error)) {
                        if (networkStatusMonitor != null) networkStatusMonitor.refresh();
                    } else {
                        FailureLogManager.recordRequestException(getApplicationContext(),
                                "/app/privacy-terms-info", error);
                    }
                });
            }
        }, "onex-legal-loader").start();
    }

    private void updateConfirmButton() {
        if (confirmButton == null || web == null) return;
        boolean reachedEnd = pageLoaded && !web.canScrollVertically(1) && documentVersion.matches("[a-f0-9]{64}");
        confirmButton.setEnabled(reachedEnd);
    }

    private void confirmReadDocument() {
        if (web == null || !pageLoaded || web.canScrollVertically(1)
                || !documentVersion.matches("[a-f0-9]{64}")) {
            showError(getString(R.string.legal_scroll_to_end));
            return;
        }
        if (requireAcceptance) {
            submitLegalAcceptance();
            return;
        }
        completeAndClose(false);
    }

    private void submitLegalAcceptance() {
        if (submittingAcceptance || accountUsername == null || accountUsername.trim().isEmpty()) return;
        submittingAcceptance = true;
        confirmButton.setEnabled(false);
        new Thread(() -> {
            JSONObject response = null;
            Exception failure = null;
            try {
                com.onex.security.OneXDeviceAuth auth =
                        new com.onex.security.OneXDeviceAuth(getApplicationContext(), accountUsername);
                String token = auth.loadSessionToken();
                if (token == null || token.isEmpty()) throw new SecurityException("OneX session expired.");
                JSONObject payload = new JSONObject()
                        .put("user", accountUsername)
                        .put("tkn", token)
                        .put("document_type", documentType)
                        .put("document_language", documentLanguage)
                        .put("document_version", documentVersion)
                        .put("client_version", BuildConfig.VERSION_NAME);
                response = ApiClient.postProtectedWithTimeout(
                        "/app/accept-legal-update", payload, auth, token, 35_000);
            } catch (Exception error) {
                if (!ApiClient.isNetworkUnavailable(error)) {
                    FailureLogManager.recordRequestException(getApplicationContext(),
                            "/app/accept-legal-update", error);
                }
                failure = error;
            }
            JSONObject finalResponse = response;
            Exception finalFailure = failure;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                submittingAcceptance = false;
                    if (finalFailure != null) {
                    confirmButton.setEnabled(pageLoaded && !web.canScrollVertically(1));
                    if (ApiClient.isNetworkUnavailable(finalFailure)) {
                        if (networkStatusMonitor != null) networkStatusMonitor.refresh();
                    }
                    return;
                }
                if (finalResponse != null && "accepted".equals(finalResponse.optString("auth"))) {
                    completeAndClose(true);
                } else if (finalResponse != null && "legal_document_updated".equals(finalResponse.optString("auth"))) {
                    FailureLogManager.recordServerFailure(getApplicationContext(),
                            "/app/accept-legal-update", "The legal document version changed before acceptance.");
                    confirmButton.setEnabled(pageLoaded && !web.canScrollVertically(1));
                    loadDocument();
                } else {
                    confirmButton.setEnabled(pageLoaded && !web.canScrollVertically(1));
                    if (FailureLogManager.extractServerFailureReason("/app/accept-legal-update",
                            finalResponse, finalResponse == null ? 200 : finalResponse.optInt("_http_status", 200)) == null) {
                        FailureLogManager.recordServerFailure(getApplicationContext(),
                                "/app/accept-legal-update", "OneX did not confirm legal document acceptance.");
                    }
                }
            });
        }, "onex-legal-acceptance").start();
    }

    private void completeAndClose(boolean accepted) {
        Intent result = new Intent();
        result.putExtra(EXTRA_DOCUMENT, documentType);
        result.putExtra(EXTRA_DOCUMENT_VERSION, documentVersion);
        result.putExtra(EXTRA_DOCUMENT_LANGUAGE, documentLanguage);
        result.putExtra(EXTRA_LEGAL_ACCEPTED, accepted);
        setResult(RESULT_OK, result);
        finish();
    }

    private void showError(String message) {
        if (root != null && !isFinishing() && !isDestroyed()) {
            Snackbar.make(root, message, Snackbar.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onDestroy() {
        if (networkStatusMonitor != null) networkStatusMonitor.stop();
        if (web != null) {
            try {
                web.stopLoading();
                web.loadUrl("about:blank");
                web.destroy();
            } catch (RuntimeException ignored) {
                // The WebView may already be shutting down with the Activity.
            } finally {
                web = null;
            }
        }
        super.onDestroy();
    }
}
