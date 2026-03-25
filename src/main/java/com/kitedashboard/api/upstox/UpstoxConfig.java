package com.kitedashboard.api.upstox;

import lombok.extern.slf4j.Slf4j;

import java.io.*;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.Properties;

/**
 * Manages Upstox API credentials and the OAuth2 access token.
 *
 * Credentials (set once):  ~/.kite-dashboard/upstox.properties
 *   upstox.apiKey=YOUR_API_KEY
 *   upstox.apiSecret=YOUR_API_SECRET
 *   upstox.redirectUri=http://localhost:8085/callback
 *
 * Access token (refreshed daily): ~/.kite-dashboard/upstox_token.properties
 *   token=<bearer_token>
 *   date=<YYYY-MM-DD>
 */
@Slf4j
public class UpstoxConfig {

    private static final Path CONFIG_DIR   = Path.of(System.getProperty("user.home"), ".kite-dashboard");
    private static final Path CREDS_FILE   = CONFIG_DIR.resolve("upstox.properties");
    private static final Path TOKEN_FILE   = CONFIG_DIR.resolve("upstox_token.properties");

    public static final String AUTH_BASE   = "https://api.upstox.com/v2/login/authorization/dialog";
    public static final String TOKEN_URL   = "https://api.upstox.com/v2/login/authorization/token";
    public static final int    CALLBACK_PORT = 8085;

    private final String apiKey;
    private final String apiSecret;
    private final String redirectUri;
    private volatile String accessToken;

    public UpstoxConfig() {
        try { Files.createDirectories(CONFIG_DIR); } catch (IOException ignored) {}

        Properties creds = load(CREDS_FILE);
        this.apiKey      = creds.getProperty("upstox.apiKey",      "");
        this.apiSecret   = creds.getProperty("upstox.apiSecret",   "");
        this.redirectUri = creds.getProperty("upstox.redirectUri",
                "http://localhost:" + CALLBACK_PORT + "/callback");

        // Load token if it was saved today
        Properties tok = load(TOKEN_FILE);
        String savedDate = tok.getProperty("date", "");
        if (LocalDate.now().toString().equals(savedDate)) {
            this.accessToken = tok.getProperty("token", "");
            log.info("Loaded today's Upstox token from disk");
        }
    }

    public boolean hasCredentials() {
        return !apiKey.isBlank() && !apiSecret.isBlank();
    }

    public boolean hasValidToken() {
        return accessToken != null && !accessToken.isBlank();
    }

    public String getApiKey()      { return apiKey; }
    public String getApiSecret()   { return apiSecret; }
    public String getRedirectUri() { return redirectUri; }
    public String getAccessToken() { return accessToken; }

    public void saveToken(String token) {
        this.accessToken = token;
        Properties p = new Properties();
        p.setProperty("token", token);
        p.setProperty("date", LocalDate.now().toString());
        try (OutputStream out = Files.newOutputStream(TOKEN_FILE)) {
            p.store(out, "Upstox daily token — auto-refreshed at login");
            log.info("Upstox token saved to {}", TOKEN_FILE);
        } catch (IOException e) {
            log.warn("Could not save Upstox token: {}", e.getMessage());
        }
    }

    /** Writes a template credentials file if none exists. */
    public void writeCredentialsTemplate() {
        if (Files.exists(CREDS_FILE)) return;
        Properties p = new Properties();
        p.setProperty("upstox.apiKey",     "PASTE_YOUR_API_KEY_HERE");
        p.setProperty("upstox.apiSecret",  "PASTE_YOUR_API_SECRET_HERE");
        p.setProperty("upstox.redirectUri","http://localhost:8085/callback");
        try (OutputStream out = Files.newOutputStream(CREDS_FILE)) {
            p.store(out, "Upstox API credentials — get from https://developer.upstox.com");
            log.info("Template credentials file created at {}", CREDS_FILE);
        } catch (IOException e) {
            log.warn("Could not write credentials template: {}", e.getMessage());
        }
    }

    public Path getCredsFilePath() { return CREDS_FILE; }

    private static Properties load(Path path) {
        Properties p = new Properties();
        if (Files.exists(path)) {
            try (InputStream in = Files.newInputStream(path)) {
                p.load(in);
            } catch (IOException ignored) {}
        }
        return p;
    }
}
