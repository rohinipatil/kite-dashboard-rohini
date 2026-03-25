package com.kitedashboard.api.upstox;

import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * Upstox v2 REST API client.
 *
 * All requests require Bearer token (from UpstoxConfig).
 *
 * Key endpoints used:
 *   Historical (5-min): GET /v2/historical-candle/intraday/{key}/5minute
 *   Full quote:         GET /v2/market-quote/quotes?symbol={key}
 *   LTP only:           GET /v2/market-quote/ltp?symbol={key}
 *   Option chain:       GET /v2/option/chain?instrument_key={key}&expiry_date={date}
 */
@Slf4j
public class UpstoxRestClient {

    private static final String BASE = "https://api.upstox.com/v2";
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final OkHttpClient  http;
    private final UpstoxConfig  config;

    public UpstoxRestClient(OkHttpClient http, UpstoxConfig config) {
        this.http   = http;
        this.config = config;
    }

    /** Today's intraday candles (default 5-min). */
    public String fetchIntradayCandles(String yahooSymbol) throws IOException {
        return fetchIntradayCandles(yahooSymbol, "5minute");
    }

    /** Today's intraday candles with a specific interval (e.g. "1minute", "15minute"). */
    public String fetchIntradayCandles(String yahooSymbol, String upstoxInterval) throws IOException {
        String key = UpstoxInstrumentMapper.urlEncode(
                UpstoxInstrumentMapper.toInstrumentKey(yahooSymbol));
        String url = BASE + "/historical-candle/intraday/" + key + "/" + upstoxInterval;
        return get(url);
    }

    /** Historical candles for a specific date range (default 5-min). */
    public String fetchHistoricalCandles(String yahooSymbol,
                                          LocalDate from, LocalDate to) throws IOException {
        return fetchHistoricalCandles(yahooSymbol, from, to, "5minute");
    }

    /** Historical candles for a specific date range + interval (e.g. "1minute", "15minute", "1day"). */
    public String fetchHistoricalCandles(String yahooSymbol,
                                          LocalDate from, LocalDate to,
                                          String upstoxInterval) throws IOException {
        String key  = UpstoxInstrumentMapper.urlEncode(
                UpstoxInstrumentMapper.toInstrumentKey(yahooSymbol));
        String url  = BASE + "/historical-candle/" + key + "/" + upstoxInterval + "/"
                + to.format(DATE_FMT) + "/" + from.format(DATE_FMT);
        return get(url);
    }

    /**
     * Today's intraday candles for an option instrument key (e.g. "NSE_FO|35001").
     * The key is URL-encoded internally — pass the raw pipe-form.
     */
    public String fetchIntradayOptionCandles(String instrumentKey,
                                              String upstoxInterval) throws IOException {
        String encoded = UpstoxInstrumentMapper.urlEncode(instrumentKey);
        String url = BASE + "/historical-candle/intraday/" + encoded + "/" + upstoxInterval;
        return get(url);
    }

    /**
     * Historical candles for an option instrument key over a date range.
     */
    public String fetchHistoricalOptionCandles(String instrumentKey,
                                                LocalDate from, LocalDate to,
                                                String upstoxInterval) throws IOException {
        String encoded = UpstoxInstrumentMapper.urlEncode(instrumentKey);
        String url = BASE + "/historical-candle/" + encoded + "/" + upstoxInterval + "/"
                + to.format(DATE_FMT) + "/" + from.format(DATE_FMT);
        return get(url);
    }

    /** Full OHLC + depth quote for one or more symbols. */
    public String fetchQuotes(String... yahooSymbols) throws IOException {
        String keys = UpstoxInstrumentMapper.urlEncodeMulti(yahooSymbols);
        String url  = BASE + "/market-quote/quotes?symbol=" + keys;
        return get(url);
    }

    /** Lightweight LTP-only quote. */
    public String fetchLtp(String... yahooSymbols) throws IOException {
        String keys = UpstoxInstrumentMapper.urlEncodeMulti(yahooSymbols);
        String url  = BASE + "/market-quote/ltp?symbol=" + keys;
        return get(url);
    }

    /** Option chain for a symbol + expiry date. */
    public String fetchOptionChain(String yahooSymbol, LocalDate expiry) throws IOException {
        String key = UpstoxInstrumentMapper.urlEncode(
                UpstoxInstrumentMapper.toInstrumentKey(yahooSymbol));
        String url = BASE + "/option/chain?instrument_key=" + key
                + "&expiry_date=" + expiry.format(DATE_FMT);
        return get(url);
    }

    private String get(String url) throws IOException {
        Request req = new Request.Builder()
                .url(url)
                .header("Authorization", "Bearer " + config.getAccessToken())
                .header("Accept",        "application/json")
                .build();

        log.debug("Upstox GET {}", url);

        try (Response resp = http.newCall(req).execute()) {
            if (!resp.isSuccessful() || resp.body() == null) {
                throw new IOException("Upstox API error: HTTP " + resp.code() + " for " + url);
            }
            return resp.body().string();
        }
    }
}
