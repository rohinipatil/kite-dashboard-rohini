package com.kitedashboard.api.nse;

import lombok.extern.slf4j.Slf4j;
import okhttp3.*;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fetches live market data from NSE India (nseindia.com).
 *
 * No API key required — uses the same session-cookie mechanism as the NSE website.
 *
 * Protocol:
 *   1. GET https://www.nseindia.com/ to establish a session (sets nsit, nseappid cookies)
 *   2. Reuse those cookies for subsequent API calls
 *   3. Auto-refresh session after SESSION_TTL_MS milliseconds
 *
 * Endpoints:
 *   Equity quote : GET /api/quote-equity?symbol=SBIN
 *   Index  quote : GET /api/quote-index?index=NIFTY%2050
 */
@Slf4j
public class NseClient {

    private static final String BASE              = "https://www.nseindia.com";
    private static final String EQUITY_QUOTE     = BASE + "/api/quote-equity?symbol=";
    private static final String INDEX_QUOTE      = BASE + "/api/quote-index?index=";
    private static final String OC_EQUITY        = BASE + "/api/option-chain-equities?symbol=";
    private static final String OC_INDEX         = BASE + "/api/option-chain-indices?symbol=";
    private static final long   SESSION_TTL  = 4 * 60 * 1000L;   // 4 minutes

    private final OkHttpClient http;

    /** Simple in-memory cookie store keyed by host. */
    private final Map<String, List<Cookie>> cookieStore = new ConcurrentHashMap<>();
    private volatile long lastSessionMs = 0;

    public NseClient(OkHttpClient baseHttp) {
        this.http = baseHttp.newBuilder()
                .cookieJar(new CookieJar() {
                    @Override
                    public void saveFromResponse(HttpUrl url, List<Cookie> cookies) {
                        cookieStore.put(url.host(), cookies);
                    }
                    @Override
                    public List<Cookie> loadForRequest(HttpUrl url) {
                        List<Cookie> cookies = cookieStore.get(url.host());
                        return cookies != null ? cookies : Collections.emptyList();
                    }
                })
                .build();
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /** Fetch live quote JSON for a single equity (e.g. "SBIN.NS" → "SBIN"). */
    public String fetchEquityQuote(String yahooSymbol) throws IOException {
        ensureSession();
        return get(EQUITY_QUOTE + toNseSymbol(yahooSymbol));
    }

    /** Option chain for an equity (e.g. "SBIN.NS"). */
    public String fetchOptionChainEquity(String yahooSymbol) throws IOException {
        ensureSession();
        return get(OC_EQUITY + toNseSymbol(yahooSymbol));
    }

    /** Option chain for an index (e.g. "NIFTY", "BANKNIFTY"). */
    public String fetchOptionChainIndex(String indexSymbol) throws IOException {
        ensureSession();
        return get(OC_INDEX + indexSymbol.toUpperCase());
    }

    /** Fetch live quote JSON for an index (e.g. "NIFTY 50"). */
    public String fetchIndexQuote(String indexName) throws IOException {
        ensureSession();
        return get(INDEX_QUOTE + indexName.replace(" ", "%20"));
    }

    // ── Session management ────────────────────────────────────────────────────

    private synchronized void ensureSession() throws IOException {
        if (System.currentTimeMillis() - lastSessionMs < SESSION_TTL) return;

        log.debug("Refreshing NSE session...");
        Request req = browserRequest(BASE);
        try (Response resp = http.newCall(req).execute()) {
            if (resp.isSuccessful()) {
                lastSessionMs = System.currentTimeMillis();
                log.debug("NSE session established (cookies: {})",
                        cookieStore.getOrDefault("www.nseindia.com", List.of()).size());
            } else {
                log.warn("NSE homepage returned HTTP {}", resp.code());
            }
        }
    }

    // ── HTTP ──────────────────────────────────────────────────────────────────

    private String get(String url) throws IOException {
        Request req = new Request.Builder()
                .url(url)
                .header("User-Agent",
                        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) "
                        + "AppleWebKit/537.36 (KHTML, like Gecko) "
                        + "Chrome/124.0.0.0 Safari/537.36")
                .header("Accept", "application/json, text/plain, */*")
                .header("Accept-Language", "en-US,en;q=0.9")
                .header("Referer", BASE + "/")
                .header("X-Requested-With", "XMLHttpRequest")
                .build();

        log.debug("NSE GET {}", url);
        try (Response resp = http.newCall(req).execute()) {
            if (resp.code() == 401 || resp.code() == 403) {
                // Session expired — refresh once and retry
                lastSessionMs = 0;
                ensureSession();
                try (Response retry = http.newCall(req).execute()) {
                    if (!retry.isSuccessful() || retry.body() == null)
                        throw new IOException("NSE HTTP " + retry.code() + ": " + url);
                    return retry.body().string();
                }
            }
            if (!resp.isSuccessful() || resp.body() == null)
                throw new IOException("NSE HTTP " + resp.code() + ": " + url);
            return resp.body().string();
        }
    }

    private static Request browserRequest(String url) {
        return new Request.Builder()
                .url(url)
                .header("User-Agent",
                        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) "
                        + "AppleWebKit/537.36 (KHTML, like Gecko) "
                        + "Chrome/124.0.0.0 Safari/537.36")
                .header("Accept",
                        "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** "SBIN.NS" → "SBIN",  "RELIANCE.BO" → "RELIANCE" */
    public static String toNseSymbol(String yahooSymbol) {
        return yahooSymbol.replace(".NS", "").replace(".BO", "").toUpperCase();
    }
}
