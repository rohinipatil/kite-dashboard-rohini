package com.kitedashboard.api;

import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * Fetches stock data from Yahoo Finance (no API key required).
 *
 * Symbol format:
 *   NSE stocks: RELIANCE.NS, TCS.NS, INFY.NS
 *   BSE stocks: RELIANCE.BO, TCS.BO, INFY.BO
 *
 * Endpoint: https://query1.finance.yahoo.com/v8/finance/chart/{symbol}
 */
@Slf4j
public class YahooFinanceClient {

    private static final String BASE_URL = "https://query1.finance.yahoo.com/v8/finance/chart/";

    private final OkHttpClient httpClient;

    public YahooFinanceClient() {
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build();
    }

    /**
     * Fetches intraday OHLCV candles + current quote for a symbol.
     *
     * @param symbol   e.g. "RELIANCE.NS" or "TCS.BO"
     * @param interval e.g. "1m", "2m", "5m", "15m", "30m", "60m"
     * @param range    e.g. "1d", "5d"
     */
    public String fetchChart(String symbol, String interval, String range) throws IOException {
        String url = BASE_URL + symbol
                + "?interval=" + interval
                + "&range=" + range;
        log.debug("Fetching chart: {}", url);
        return execute(url);
    }

    /**
     * Quick quote refresh — fetches only the last 1-day daily bar to extract current price.
     * Much faster than a full intraday fetch.
     */
    public String fetchQuickQuote(String symbol) throws IOException {
        String url = BASE_URL + symbol + "?interval=1d&range=5d";
        log.debug("Fetching quick quote: {}", url);
        return execute(url);
    }

    /**
     * Fetches 5-min intraday candles for a specific trading date.
     * Uses Unix epoch timestamps (period1/period2) to target a single day.
     *
     * @param date The trading date (e.g. 2026-03-20). Returns empty candles for weekends/holidays.
     */
    public String fetchChartByDate(String symbol, String interval, java.time.LocalDate date) throws IOException {
        java.time.ZoneId IST = java.time.ZoneId.of("Asia/Kolkata");
        // 8:00 AM IST start (before market open) to 4:00 PM IST end
        long period1 = date.atTime(8, 0).atZone(IST).toEpochSecond();
        long period2 = date.atTime(16, 0).atZone(IST).toEpochSecond();
        String url = BASE_URL + symbol
                + "?interval=" + interval
                + "&period1=" + period1
                + "&period2=" + period2;
        log.debug("Fetching chart by date: {}", url);
        return execute(url);
    }

    private String execute(String url) throws IOException {
        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent",
                        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) "
                        + "AppleWebKit/537.36 (KHTML, like Gecko) "
                        + "Chrome/120.0.0.0 Safari/537.36")
                .header("Accept", "application/json, */*")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("HTTP " + response.code() + " for: " + url);
            }
            return response.body().string();
        }
    }
}
