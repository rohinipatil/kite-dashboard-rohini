package com.kitedashboard.api.upstox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;

import java.awt.Desktop;
import java.io.*;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.*;

/**
 * Handles Upstox OAuth2 flow.
 *
 * 1. Opens Upstox login page in the default browser.
 * 2. Starts a local HTTP server on port 8085 to capture the callback.
 * 3. Exchanges the authorization code for an access token.
 * 4. Saves the token via UpstoxConfig.saveToken().
 *
 * Token is valid for the current trading day (until 3:30 AM next day IST).
 */
@Slf4j
public class UpstoxAuthManager {

    private final UpstoxConfig config;
    private final OkHttpClient http;
    private final ObjectMapper mapper = new ObjectMapper();

    public UpstoxAuthManager(UpstoxConfig config, OkHttpClient http) {
        this.config = config;
        this.http   = http;
    }

    /**
     * Full OAuth flow: opens browser, waits for callback, exchanges code, saves token.
     * Blocks until complete or timeout (60 seconds).
     *
     * @throws Exception if auth fails or times out
     */
    public void authenticate() throws Exception {
        String state       = UUID.randomUUID().toString().substring(0, 8);
        String authUrl     = buildAuthUrl(state);

        log.info("Opening Upstox login: {}", authUrl);
        openBrowser(authUrl);

        // Listen for the OAuth callback on localhost
        String code = waitForAuthCode(60);
        if (code == null) throw new Exception("Timed out waiting for Upstox auth callback");

        String token = exchangeCodeForToken(code);
        config.saveToken(token);
        log.info("Upstox authenticated successfully");
    }

    private String buildAuthUrl(String state) {
        return UpstoxConfig.AUTH_BASE
                + "?response_type=code"
                + "&client_id=" + config.getApiKey()
                + "&redirect_uri=" + config.getRedirectUri()
                + "&state=" + state;
    }

    private void openBrowser(String url) {
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().browse(new URI(url));
            } else {
                log.warn("Desktop not supported — open manually: {}", url);
            }
        } catch (Exception e) {
            log.warn("Could not open browser: {} — open manually: {}", e.getMessage(), url);
        }
    }

    /**
     * Starts a minimal HTTP server on CALLBACK_PORT, waits for GET /callback?code=...
     * Returns the code or null on timeout.
     */
    private String waitForAuthCode(int timeoutSeconds) {
        CompletableFuture<String> codeFuture = new CompletableFuture<>();

        Thread serverThread = new Thread(() -> {
            try (ServerSocket server = new ServerSocket(UpstoxConfig.CALLBACK_PORT)) {
                server.setSoTimeout(timeoutSeconds * 1000);
                log.info("Waiting for Upstox callback on port {}", UpstoxConfig.CALLBACK_PORT);

                try (Socket client = server.accept()) {
                    BufferedReader reader = new BufferedReader(
                            new InputStreamReader(client.getInputStream()));
                    String requestLine = reader.readLine(); // "GET /callback?code=xxx HTTP/1.1"

                    // Send a success response to the browser
                    PrintWriter writer = new PrintWriter(client.getOutputStream());
                    writer.println("HTTP/1.1 200 OK");
                    writer.println("Content-Type: text/html");
                    writer.println();
                    writer.println("<html><body style='font-family:sans-serif;text-align:center;margin-top:80px'>"
                            + "<h2 style='color:#00c853'>&#10003; Login successful!</h2>"
                            + "<p>You can close this tab and return to Kite Dashboard.</p>"
                            + "</body></html>");
                    writer.flush();

                    String code = extractCode(requestLine);
                    if (code != null) codeFuture.complete(code);
                    else              codeFuture.completeExceptionally(new Exception("No code in callback"));
                }
            } catch (Exception e) {
                codeFuture.completeExceptionally(e);
            }
        }, "upstox-auth-server");
        serverThread.setDaemon(true);
        serverThread.start();

        try {
            return codeFuture.get(timeoutSeconds, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.error("Auth callback failed: {}", e.getMessage());
            return null;
        }
    }

    private String extractCode(String requestLine) {
        if (requestLine == null) return null;
        // "GET /callback?code=ABC123&state=xyz HTTP/1.1"
        int codeIdx = requestLine.indexOf("code=");
        if (codeIdx < 0) return null;
        String rest = requestLine.substring(codeIdx + 5);
        int end = rest.indexOf('&');
        if (end < 0) end = rest.indexOf(' ');
        return end < 0 ? rest : rest.substring(0, end);
    }

    private String exchangeCodeForToken(String code) throws Exception {
        RequestBody body = new FormBody.Builder()
                .add("code",          code)
                .add("client_id",     config.getApiKey())
                .add("client_secret", config.getApiSecret())
                .add("redirect_uri",  config.getRedirectUri())
                .add("grant_type",    "authorization_code")
                .build();

        Request req = new Request.Builder()
                .url(UpstoxConfig.TOKEN_URL)
                .post(body)
                .header("Accept", "application/json")
                .build();

        try (Response resp = http.newCall(req).execute()) {
            if (!resp.isSuccessful() || resp.body() == null) {
                throw new Exception("Token exchange failed: HTTP " + resp.code());
            }
            JsonNode json = mapper.readTree(resp.body().string());
            String token  = json.path("access_token").asText("");
            if (token.isBlank()) throw new Exception("Empty access_token in response");
            return token;
        }
    }
}
