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

    private ApiClient() { }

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
            return false;
        }
    }

    public static JSONObject post(String path, JSONObject body) throws Exception {
        return post(path, body, null);
    }

    public static JSONObject postProtected(String path, JSONObject body, OneXDeviceAuth deviceAuth, String token) throws Exception {
        byte[] exactBody = body.toString().getBytes(StandardCharsets.UTF_8);
        Map<String, String> signedHeaders = deviceAuth.createRequestHeaders("POST", path, exactBody, token);
        return postBytes(path, exactBody, signedHeaders);
    }

    public static JSONObject post(String path, JSONObject body, Map<String, String> headers) throws Exception {
        if (body == null) body = new JSONObject();
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        return postBytes(path, bytes, headers);
    }

    /** Fetches a legal page and its server-computed SHA-256 version header. */
    public static LegalDocument getLegalDocument(String path, String language) throws Exception {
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
        } finally {
            connection.disconnect();
        }
    }

    private static JSONObject postBytes(String path, byte[] bytes, Map<String, String> headers) throws Exception {
        if ("/app/signup".equals(path) && bytes.length > MAX_SIGNUP_BODY_BYTES) {
            throw new IllegalArgumentException("Registration payload is too large. Choose smaller front/back identity photos.");
        }

        if (!isConfigured()) throw new SecurityException("OneX HTTPS URL is not configured.");
        if (path == null || !path.startsWith("/") || path.startsWith("//") || path.contains("\\") || path.contains("..")) {
            throw new IllegalArgumentException("Invalid OneX API path.");
        }
        URL url = URI.create(normalizedBaseUrl() + path).toURL();
        if (!"https".equalsIgnoreCase(url.getProtocol())) {
            throw new SecurityException("OneX API requires HTTPS.");
        }

        HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        int readTimeoutMs = ("/app/signup".equals(path) || "/app/recover-account".equals(path))
                ? EMAIL_DELIVERY_READ_TIMEOUT_MS : READ_TIMEOUT_MS;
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

        try {
            connection.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(bytes);
                output.flush();
            }

            int status = connection.getResponseCode();
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String responseText = stream == null ? "" : new String(
                    readFullyLimited(stream, MAX_JSON_RESPONSE_BYTES), StandardCharsets.UTF_8);
            JSONObject response;
            try {
                response = TextUtils.isEmpty(responseText) ? new JSONObject() : new JSONObject(responseText);
            } catch (Exception notJson) {
                response = new JSONObject();
                response.put("raw_response", responseText.length() > 2000
                        ? responseText.substring(0, 2000) : responseText);
            }
            response.put("_http_status", status);
            return response;
        } finally {
            connection.disconnect();
        }
    }

    private static String normalizedBaseUrl() {
        String base = BuildConfig.ONEX_API_BASE_URL == null ? "" : BuildConfig.ONEX_API_BASE_URL.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base;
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
