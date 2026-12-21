package com.onex.app;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.text.TextUtils;

import com.onex.security.OneXDeviceAuth;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

/** HTTPS-only client for the public OneX application routes. */
public final class ApiClient {
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 20000;
    private static final int EMAIL_DELIVERY_READ_TIMEOUT_MS = 70000;
    private static final int MAX_SIGNUP_BODY_BYTES = 9 * 1024 * 1024;
    private static final int MAX_LEGAL_DOCUMENT_BYTES = 2 * 1024 * 1024;
    private static final int MAX_JSON_RESPONSE_BYTES = 2 * 1024 * 1024;
    private static final Pattern LEGAL_VERSION_PATTERN = Pattern.compile("^[a-f0-9]{64}$");
    private static volatile Context applicationContext;

    private ApiClient() { }

    /** Keeps only the process Application context for preflight checks before every HTTP request. */
    static void initialize(Context context) {
        applicationContext = context == null ? null : context.getApplicationContext();
    }

    public static final class NetworkUnavailableException extends IOException {
        public NetworkUnavailableException() {
            super("OneX requires a validated Internet connection.");
        }
    }

    private static void requireValidatedInternet() throws NetworkUnavailableException {
        Context context = applicationContext;
        if (context == null || !hasValidatedInternet(context)) {
            throw new NetworkUnavailableException();
        }
    }

    public static boolean isNetworkUnavailable(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof NetworkUnavailableException) return true;
            current = current.getCause();
        }
        return false;
    }

    public static final class LegalDocument {
        public final String html;
        public final String version;
        public final String language;

        private LegalDocument(String html, String version, String language) {
            this.html = html;
            this.version = version;
            this.language = language;
        }
    }

    /** Returns true only when Android reports an active network with validated Internet access. */
    public static boolean hasValidatedInternet(Context context) {
        if (context == null) return false;
        try {
            ConnectivityManager manager = (ConnectivityManager)
                    context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (manager == null) return false;
            Network activeNetwork = manager.getActiveNetwork();
            if (activeNetwork == null) return false;
            NetworkCapabilities capabilities = manager.getNetworkCapabilities(activeNetwork);
            return capabilities != null
                    && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (RuntimeException unavailable) {
            FailureLogManager.recordJavaException(context,
                    "Checking validated Internet connectivity", unavailable);
            return false;
        }
    }

    public static boolean isConfigured() {
        String base = normalizedBaseUrl();
        if (base.isEmpty() || base.contains("YOUR-ONEX-DOMAIN")
                || base.contains("VOTRE-DOMAINE-ONEX")) return false;
        try {
            URL url = URI.create(base).toURL();
            return "https".equalsIgnoreCase(url.getProtocol())
                    && url.getHost() != null && !url.getHost().trim().isEmpty()
                    && (url.getPath().isEmpty() || "/".equals(url.getPath()))
                    && url.getQuery() == null && url.getRef() == null
                    && url.getUserInfo() == null;
        } catch (Exception invalidUrl) {
            FailureLogManager.recordJavaException(applicationContext,
                    "Validating the OneX API address", invalidUrl);
            return false;
        }
    }

    public static JSONObject post(String path, JSONObject body) throws Exception {
        return post(path, body, null);
    }

    /**
     * Sends an authentication request with a bounded total connection/read wait.
     * The connect and response-read timeouts are allocated from the same budget.
     */
    public static JSONObject postWithTimeout(String path, JSONObject body, int totalTimeoutMs) throws Exception {
        if (totalTimeoutMs < 1000 || totalTimeoutMs > 120_000) {
            throw new IllegalArgumentException("The OneX request timeout must be between 1 and 120 seconds.");
        }
        JSONObject safeBody = body == null ? new JSONObject() : body;
        byte[] bytes = safeBody.toString().getBytes(StandardCharsets.UTF_8);
        return postBytes(path, bytes, null, totalTimeoutMs);
    }

    public static JSONObject postProtected(String path, JSONObject body, OneXDeviceAuth deviceAuth, String token) throws Exception {
        JSONObject localizedBody = withApplicationLanguage(body);
        byte[] exactBody = localizedBody.toString().getBytes(StandardCharsets.UTF_8);
        Map<String, String> signedHeaders = deviceAuth.createRequestHeaders("POST", path, exactBody, token);
        return postBytes(path, exactBody, signedHeaders);
    }

    /** Sends a signed request with a maximum total wait of two minutes. */
    public static JSONObject postProtectedWithTimeout(String path, JSONObject body,
                                                      OneXDeviceAuth deviceAuth, String token,
                                                      int totalTimeoutMs) throws Exception {
        if (totalTimeoutMs < 1000 || totalTimeoutMs > 120_000) {
            throw new IllegalArgumentException("The OneX request timeout must be between 1 and 120 seconds.");
        }
        JSONObject localizedBody = withApplicationLanguage(body);
        byte[] exactBody = localizedBody.toString().getBytes(StandardCharsets.UTF_8);
        Map<String, String> signedHeaders = deviceAuth.createRequestHeaders("POST", path, exactBody, token);
        return postBytes(path, exactBody, signedHeaders, totalTimeoutMs);
    }


    /** Adds the active OneX language to every signed API route before request signing. */
    private static JSONObject withApplicationLanguage(JSONObject body) throws org.json.JSONException {
        JSONObject localized = body == null ? new JSONObject() : new JSONObject(body.toString());
        Context context = applicationContext;
        String language = context == null ? "en" : AppLocale.primaryLanguage(context);
        localized.put("app_language", "fr".equalsIgnoreCase(language) ? "fr" : "en");
        return localized;
    }

    public static JSONObject post(String path, JSONObject body, Map<String, String> headers) throws Exception {
        if (body == null) body = new JSONObject();
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        return postBytes(path, bytes, headers);
    }

    /** Fetches a legal page and its OneX-computed SHA-256 version header. */
    public static LegalDocument getLegalDocument(String path, String language) throws Exception {
        requireValidatedInternet();
        if (!isConfigured()) throw new SecurityException("OneX HTTPS URL is not configured.");
        if (!"en".equals(language) && !"fr".equals(language)) {
            throw new IllegalArgumentException("Unsupported legal document language.");
        }
        String expectedPathPattern = "^/app/privacy-terms-info\\?l=" + language + "&r=(terms|privacy)$";
        if (path == null || !path.matches(expectedPathPattern)) {
            throw new IllegalArgumentException("Unsupported OneX legal document path.");
        }
        URL url = URI.create(normalizedBaseUrl() + path).toURL();
        if (!"https".equalsIgnoreCase(url.getProtocol())) {
            throw new SecurityException("OneX legal documents require HTTPS.");
        }

        HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setInstanceFollowRedirects(false);
        connection.setUseCaches(false);
        connection.setRequestProperty("Accept", "text/html");
        connection.setRequestProperty("Cache-Control", "no-cache, no-store");

        ApiRequestProgressManager.RequestHandle progressHandle = ApiRequestProgressManager.beginRequest();
        try {
            int status = connection.getResponseCode();
            if (status != HttpsURLConnection.HTTP_OK) {
                throw new IOException("OneX legal page returned HTTP " + status + ".");
            }
            String contentType = connection.getContentType();
            if (contentType == null || !contentType.toLowerCase(java.util.Locale.ROOT).startsWith("text/html")) {
                throw new IOException("OneX legal page did not return HTML content.");
            }
            String version = connection.getHeaderField("X-OneX-Legal-Version");
            if (version == null || !LEGAL_VERSION_PATTERN.matcher(version.trim()).matches()) {
                throw new IOException("OneX legal page did not return a valid document version.");
            }
            byte[] htmlBytes;
            try (InputStream input = connection.getInputStream()) {
                htmlBytes = readFullyLimited(input, MAX_LEGAL_DOCUMENT_BYTES);
            }
            String html = new String(htmlBytes, StandardCharsets.UTF_8);
            // The OneX legal files are HTML fragments (for example, <h2> and <p>),
            // not complete <html>/<body> documents. Validate non-empty text, not a wrapper tag.
            if (TextUtils.isEmpty(html) || html.trim().isEmpty() || html.indexOf('\u0000') >= 0) {
                throw new IOException("OneX legal page content is empty or invalid.");
            }
            return new LegalDocument(html, version.trim(), language);
        } catch (IOException requestFailure) {
            FailureLogManager.recordRequestException(applicationContext, path, requestFailure);
            throw requestFailure;
        } catch (RuntimeException unexpected) {
            FailureLogManager.recordRequestException(applicationContext,
                    "ApiClient GET legal document", unexpected);
            throw unexpected;
        } finally {
            try {
                connection.disconnect();
            } finally {
                // Never leave the process-wide progress counter active, even if cleanup fails.
                progressHandle.close();
            }
        }
    }

    private static JSONObject postBytes(String path, byte[] bytes, Map<String, String> headers) throws Exception {
        return postBytes(path, bytes, headers, 0);
    }

    private static JSONObject postBytes(String path, byte[] bytes, Map<String, String> headers,
                                        int totalTimeoutMs) throws Exception {
        if ("/app/signup".equals(path) && bytes.length > MAX_SIGNUP_BODY_BYTES) {
            throw new IllegalArgumentException("Registration payload is too large. Choose smaller front/back identity photos.");
        }

        if (!isConfigured()) throw new SecurityException("OneX HTTPS URL is not configured.");
        requireValidatedInternet();
        if (path == null || !path.startsWith("/") || path.startsWith("//") || path.contains("\\") || path.contains("..")) {
            throw new IllegalArgumentException("Invalid OneX API path.");
        }
        URL url = URI.create(normalizedBaseUrl() + path).toURL();
        if (!"https".equalsIgnoreCase(url.getProtocol())) {
            throw new SecurityException("OneX API requires HTTPS.");
        }

        long requestStartedAtNanos = totalTimeoutMs > 0 ? System.nanoTime() : 0L;
        HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
        connection.setRequestMethod("POST");
        int connectTimeoutMs = totalTimeoutMs > 0
                ? Math.min(CONNECT_TIMEOUT_MS, Math.max(1, totalTimeoutMs / 8))
                : CONNECT_TIMEOUT_MS;
        int readTimeoutMs = ("/app/signup".equals(path) || "/app/recover-account".equals(path))
                ? EMAIL_DELIVERY_READ_TIMEOUT_MS : READ_TIMEOUT_MS;
        if (totalTimeoutMs > 0) readTimeoutMs = totalTimeoutMs;
        connection.setConnectTimeout(connectTimeoutMs);
        connection.setReadTimeout(readTimeoutMs);
        connection.setDoOutput(true);
        connection.setInstanceFollowRedirects(false);
        connection.setUseCaches(false);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        connection.setRequestProperty("Cache-Control", "no-store");
        if (headers != null) {
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                connection.setRequestProperty(entry.getKey(), entry.getValue());
            }
        }

        // Preflight has already confirmed validated Internet. The shared bar is shown only
        // for an actual HTTP exchange, never for an offline preflight failure.
        ApiRequestProgressManager.RequestHandle progressHandle = ApiRequestProgressManager.beginRequest();
        try {
            connection.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(bytes);
                output.flush();
            }

            if (totalTimeoutMs > 0) {
                long elapsedMs = Math.max(0L,
                        (System.nanoTime() - requestStartedAtNanos) / 1_000_000L);
                long remainingMs = totalTimeoutMs - elapsedMs;
                if (remainingMs < 1L) {
                    throw new java.net.SocketTimeoutException("OneX authentication request timed out.");
                }
                connection.setReadTimeout((int) Math.min(Integer.MAX_VALUE, remainingMs));
            }

            int status = connection.getResponseCode();
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            byte[] responseBytes;
            if (stream == null) {
                responseBytes = new byte[0];
            } else if (totalTimeoutMs > 0) {
                responseBytes = readFullyLimitedWithDeadline(
                        connection, stream, MAX_JSON_RESPONSE_BYTES,
                        requestStartedAtNanos, totalTimeoutMs);
            } else {
                responseBytes = readFullyLimited(stream, MAX_JSON_RESPONSE_BYTES);
            }
            String responseText = new String(responseBytes, StandardCharsets.UTF_8);
            JSONObject response;
            try {
                response = TextUtils.isEmpty(responseText) ? new JSONObject() : new JSONObject(responseText);
            } catch (Exception notJson) {
                response = new JSONObject();
                response.put("raw_response", responseText.length() > 2000
                        ? responseText.substring(0, 2000) : responseText);
            }
            response.put("_http_status", status);
            FailureLogManager.recordServerResponse(applicationContext, path, response);
            return response;
        } catch (IOException requestFailure) {
            FailureLogManager.recordRequestException(applicationContext, path, requestFailure);
            throw requestFailure;
        } catch (RuntimeException unexpected) {
            FailureLogManager.recordRequestException(applicationContext,
                    "ApiClient POST " + path, unexpected);
            throw unexpected;
        } finally {
            try {
                connection.disconnect();
            } finally {
                // Never leave the process-wide progress counter active, even if cleanup fails.
                progressHandle.close();
            }
        }
    }

    private static String normalizedBaseUrl() {
        String base = BuildConfig.ONEX_API_BASE_URL == null ? "" : BuildConfig.ONEX_API_BASE_URL.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base;
    }

    /** Reads a timed authentication response against one absolute request deadline. */
    private static byte[] readFullyLimitedWithDeadline(HttpsURLConnection connection,
                                                       InputStream input,
                                                       int limit,
                                                       long requestStartedAtNanos,
                                                       int totalTimeoutMs) throws IOException {
        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            while (true) {
                long elapsedMs = Math.max(0L,
                        (System.nanoTime() - requestStartedAtNanos) / 1_000_000L);
                long remainingMs = totalTimeoutMs - elapsedMs;
                if (remainingMs < 1L) {
                    throw new java.net.SocketTimeoutException("OneX authentication response timed out.");
                }
                connection.setReadTimeout((int) Math.min(Integer.MAX_VALUE, remainingMs));
                int read = stream.read(buffer);
                if (read == -1) break;
                total += read;
                if (total > limit) {
                    throw new IOException("OneX API response exceeds the allowed size.");
                }
                output.write(buffer, 0, read);
            }
            return output.toByteArray();
        }
    }

    private static byte[] readFullyLimited(InputStream input, int limit) throws IOException {
        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int read;
            while ((read = stream.read(buffer)) != -1) {
                total += read;
                if (total > limit) throw new IOException("OneX legal document exceeds the allowed size.");
                output.write(buffer, 0, read);
            }
            return output.toByteArray();
        }
    }
}
