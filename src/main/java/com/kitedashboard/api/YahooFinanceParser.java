package com.kitedashboard.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kitedashboard.model.CandleStick;
import com.kitedashboard.model.StockQuote;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

@Slf4j
public class YahooFinanceParser {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private final ObjectMapper mapper = new ObjectMapper();

    public record YahooChartData(List<CandleStick> candles, StockQuote quote) {}

    /**
     * Parses the Yahoo Finance /v8/finance/chart/ JSON response.
     * Returns both OHLCV candles and the current quote from a single API response.
     */
    public YahooChartData parseChart(String symbol, String json) throws IOException {
        JsonNode root = mapper.readTree(json);
        JsonNode chart = root.path("chart");

        JsonNode error = chart.path("error");
        if (!error.isNull() && !error.isMissingNode()) {
            String msg = error.path("description").asText("unknown error");
            log.warn("Yahoo Finance error for {}: {}", symbol, msg);
        }

        JsonNode result = chart.path("result");
        if (result.isNull() || result.isEmpty() || !result.isArray()) {
            log.warn("No chart result for {}", symbol);
            return new YahooChartData(List.of(), null);
        }

        JsonNode data = result.get(0);
        JsonNode meta = data.path("meta");

        // ── Parse quote from meta ──
        StockQuote quote = parseQuoteFromMeta(symbol, meta);

        // ── Parse candles from timestamps + indicators ──
        JsonNode timestamps = data.path("timestamp");
        JsonNode quoteIndicators = data.path("indicators").path("quote");

        if (timestamps.isMissingNode() || quoteIndicators.isEmpty()) {
            log.debug("No intraday data for {} (market may be closed)", symbol);
            return new YahooChartData(List.of(), quote);
        }

        JsonNode bars = quoteIndicators.get(0);
        JsonNode opens   = bars.path("open");
        JsonNode highs   = bars.path("high");
        JsonNode lows    = bars.path("low");
        JsonNode closes  = bars.path("close");
        JsonNode volumes = bars.path("volume");

        List<CandleStick> candles = new ArrayList<>();
        for (int i = 0; i < timestamps.size(); i++) {
            // Skip bars with null OHLCV (occurs outside trading hours)
            if (closes.get(i).isNull() || opens.get(i).isNull()) continue;

            long epochSec = timestamps.get(i).asLong();
            ZonedDateTime ts = Instant.ofEpochSecond(epochSec).atZone(IST);

            candles.add(CandleStick.builder()
                    .symbol(symbol)
                    .timestamp(ts)
                    .open(opens.get(i).asDouble())
                    .high(highs.get(i).asDouble())
                    .low(lows.get(i).asDouble())
                    .close(closes.get(i).asDouble())
                    .volume(volumes.get(i).asLong())
                    .build());
        }

        log.debug("Parsed {} candles + quote for {}", candles.size(), symbol);
        return new YahooChartData(candles, quote);
    }

    private StockQuote parseQuoteFromMeta(String symbol, JsonNode meta) {
        double price       = meta.path("regularMarketPrice").asDouble();
        double prevClose   = meta.path("chartPreviousClose").asDouble();
        if (prevClose == 0) prevClose = meta.path("previousClose").asDouble();
        double open        = meta.path("regularMarketOpen").asDouble(price);
        double high        = meta.path("regularMarketDayHigh").asDouble(price);
        double low         = meta.path("regularMarketDayLow").asDouble(price);
        long volume        = meta.path("regularMarketVolume").asLong();
        long marketTime    = meta.path("regularMarketTime").asLong(Instant.now().getEpochSecond());

        ZonedDateTime ts = Instant.ofEpochSecond(marketTime).atZone(IST);

        return StockQuote.builder()
                .symbol(symbol)
                .price(price)
                .open(open)
                .high(high)
                .low(low)
                .previousClose(prevClose)
                .volume(volume)
                .timestamp(ts)
                .build();
    }
}
