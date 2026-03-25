package com.kitedashboard.service;

import com.kitedashboard.api.YahooFinanceClient;
import com.kitedashboard.api.YahooFinanceParser;
import com.kitedashboard.api.nse.NseClient;
import com.kitedashboard.api.nse.NseParser;
import com.kitedashboard.api.upstox.UpstoxParser;
import com.kitedashboard.api.upstox.UpstoxRestClient;
import com.kitedashboard.cache.CandleCache;
import com.kitedashboard.cache.QuoteCache;
import com.kitedashboard.model.CandleStick;
import com.kitedashboard.model.StockQuote;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Fetches candles and quotes with a 3-tier fallback:
 *
 *   Candles : Upstox (intraday 5-min)  →  Yahoo Finance  →  Demo data
 *   Quotes  : Upstox (LTP)             →  NSE India      →  Cached value
 *
 * Upstox clients may be null when running without credentials (free-data mode).
 * NSE and Yahoo are always available (no auth required).
 */
@Slf4j
public class StockDataService {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    // ── Primary (Upstox) — nullable when not configured ───────────────────────
    private final UpstoxRestClient upstoxClient;
    private final UpstoxParser     upstoxParser;

    // ── Candle fallback (Yahoo Finance) ───────────────────────────────────────
    private final YahooFinanceClient yahooClient;
    private final YahooFinanceParser yahooParser;

    // ── Quote fallback (NSE India) ────────────────────────────────────────────
    private final NseClient nseClient;
    private final NseParser nseParser;

    // ── Cache ─────────────────────────────────────────────────────────────────
    private final CandleCache candleCache;
    private final QuoteCache  quoteCache;

    public StockDataService(UpstoxRestClient upstoxClient,
                            UpstoxParser     upstoxParser,
                            YahooFinanceClient yahooClient,
                            YahooFinanceParser yahooParser,
                            NseClient        nseClient,
                            NseParser        nseParser,
                            CandleCache      candleCache,
                            QuoteCache       quoteCache) {
        this.upstoxClient = upstoxClient;
        this.upstoxParser = upstoxParser;
        this.yahooClient  = yahooClient;
        this.yahooParser  = yahooParser;
        this.nseClient    = nseClient;
        this.nseParser    = nseParser;
        this.candleCache  = candleCache;
        this.quoteCache   = quoteCache;
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Loads today's intraday 5-min candles + initial quote into cache.
     * Candle chain: Upstox → Yahoo Finance → Demo data
     * Quote chain : Upstox → NSE
     */
    public List<CandleStick> loadSymbol(String symbol) {
        return loadSymbol(symbol, "5min");
    }

    /**
     * Loads today's intraday candles at the requested interval.
     * toolbarInterval: "1min", "5min", "15min", "30min", "60min", "1D"
     */
    public List<CandleStick> loadSymbol(String symbol, String toolbarInterval) {
        List<CandleStick> candles = loadCandles(symbol, toolbarInterval);
        loadInitialQuote(symbol);
        return candles;
    }

    /**
     * Refreshes the latest price for a symbol (called by PollingService).
     * Quote chain: Upstox LTP → NSE equity quote → empty
     */
    public Optional<StockQuote> refreshQuote(String symbol) {
        // Try Upstox LTP first
        if (upstoxClient != null) {
            try {
                String json = upstoxClient.fetchLtp(symbol);
                Optional<Double> ltpOpt = upstoxParser.parseLtp(symbol, json);
                if (ltpOpt.isPresent()) {
                    return Optional.of(buildMergedQuote(symbol, ltpOpt.get()));
                }
            } catch (IOException e) {
                log.warn("Upstox LTP failed for {} — trying NSE: {}", symbol, e.getMessage());
            }
        }

        // Fallback: NSE quote
        return refreshFromNse(symbol);
    }

    public List<CandleStick> getCandles(String symbol) {
        if (!candleCache.contains(symbol)) return loadSymbol(symbol, "5min");
        return candleCache.get(symbol);
    }

    public Optional<StockQuote> getQuote(String symbol) {
        return quoteCache.get(symbol);
    }

    // ── Candle loading ────────────────────────────────────────────────────────

    private List<CandleStick> loadCandles(String symbol, String toolbarInterval) {
        String yahooInterval  = toYahooInterval(toolbarInterval);
        String upstoxInterval = toUpstoxInterval(toolbarInterval);

        // 1. Try Upstox
        if (upstoxClient != null) {
            try {
                String json = upstoxClient.fetchIntradayCandles(symbol, upstoxInterval);
                List<CandleStick> candles = upstoxParser.parseCandles(symbol, json);
                if (!candles.isEmpty()) {
                    candleCache.put(symbol, candles);
                    log.info("Loaded {} candles for {} [{}] via Upstox", candles.size(), symbol, upstoxInterval);
                    return candles;
                }
                log.warn("Upstox returned 0 candles for {} [{}] — trying Yahoo", symbol, upstoxInterval);
            } catch (IOException e) {
                log.warn("Upstox candles failed for {} — trying Yahoo: {}", symbol, e.getMessage());
            }
        }

        // 2. Try Yahoo Finance
        try {
            String json = yahooClient.fetchChart(symbol, yahooInterval, "1d");
            YahooFinanceParser.YahooChartData data = yahooParser.parseChart(symbol, json);
            if (!data.candles().isEmpty()) {
                candleCache.put(symbol, data.candles());
                if (data.quote() != null) quoteCache.put(symbol, data.quote());
                log.info("Loaded {} candles for {} [{}] via Yahoo", data.candles().size(), symbol, yahooInterval);
                return data.candles();
            }
            log.warn("Yahoo returned 0 candles for {} — using demo data", symbol);
        } catch (IOException e) {
            log.warn("Yahoo candles failed for {} — using demo data: {}", symbol, e.getMessage());
        }

        // 3. Demo data
        log.warn("All candle sources failed for {} — using demo data", symbol);
        List<CandleStick> demo = DemoDataGenerator.generate(symbol, 100);
        candleCache.put(symbol, demo);
        return demo;
    }

    // ── Interval conversion ───────────────────────────────────────────────────

    /** Toolbar label → Yahoo Finance interval string. */
    public static String toYahooInterval(String toolbarInterval) {
        return switch (toolbarInterval) {
            case "1min"  -> "1m";
            case "15min" -> "15m";
            case "30min" -> "30m";
            case "60min" -> "60m";
            case "1D"    -> "1d";
            default      -> "5m";   // "5min" and unknown → 5m
        };
    }

    /** Toolbar label → Upstox interval string. */
    public static String toUpstoxInterval(String toolbarInterval) {
        return switch (toolbarInterval) {
            case "1min"  -> "1minute";
            case "15min" -> "15minute";
            case "30min" -> "30minute";
            case "60min" -> "60minute";
            case "1D"    -> "1day";
            default      -> "5minute";
        };
    }

    // ── Quote loading ─────────────────────────────────────────────────────────

    private void loadInitialQuote(String symbol) {
        // Try Upstox full quote
        if (upstoxClient != null) {
            try {
                String json = upstoxClient.fetchQuotes(symbol);
                Optional<StockQuote> q = upstoxParser.parseQuote(symbol, json);
                if (q.isPresent()) {
                    quoteCache.put(symbol, q.get());
                    return;
                }
            } catch (IOException e) {
                log.warn("Upstox quote failed for {} — trying NSE: {}", symbol, e.getMessage());
            }
        }

        // Fallback: NSE
        refreshFromNse(symbol).ifPresent(q -> quoteCache.put(symbol, q));
    }

    private Optional<StockQuote> refreshFromNse(String symbol) {
        try {
            String json = nseClient.fetchEquityQuote(symbol);
            Optional<StockQuote> q = nseParser.parseEquityQuote(symbol, json);
            if (q.isPresent()) {
                quoteCache.put(symbol, q.get());
                log.debug("Refreshed quote for {} via NSE: ₹{}", symbol, q.get().getPrice());
            }
            return q;
        } catch (IOException e) {
            log.warn("NSE quote failed for {}: {}", symbol, e.getMessage());
            return Optional.empty();
        }
    }

    /** Builds an updated quote using the new price merged with existing OHLC from cache. */
    private StockQuote buildMergedQuote(String symbol, double price) {
        StockQuote existing = quoteCache.get(symbol).orElse(null);
        StockQuote updated  = StockQuote.builder()
                .symbol(symbol)
                .price(price)
                .open(existing  != null ? existing.getOpen()             : price)
                .high(existing  != null ? Math.max(existing.getHigh(), price) : price)
                .low(existing   != null ? Math.min(existing.getLow(),  price) : price)
                .previousClose(existing != null ? existing.getPreviousClose() : price)
                .volume(existing != null ? existing.getVolume() : 0)
                .timestamp(ZonedDateTime.now(IST))
                .build();
        quoteCache.put(symbol, updated);
        log.debug("Refreshed quote for {}: ₹{}", symbol, price);
        return updated;
    }
}
