package com.kitedashboard.api.upstox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kitedashboard.model.CandleStick;
import com.kitedashboard.model.OptionChainEntry;
import com.kitedashboard.model.StockQuote;
import lombok.extern.slf4j.Slf4j;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Parses Upstox v2 JSON responses into domain model objects.
 *
 * Candle array format: [timestamp, open, high, low, close, volume, oi]
 *   timestamp is ISO-8601 with offset, e.g. "2026-03-20T09:15:00+05:30"
 *
 * Quote format: {"data": {"NSE_EQ:SBIN": {"last_price": 1058.40, "ohlc": {...}, ...}}}
 */
@Slf4j
public class UpstoxParser {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter TS_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

    private final ObjectMapper mapper = new ObjectMapper();

    // ── Candles ───────────────────────────────────────────────────────────────

    public List<CandleStick> parseCandles(String symbol, String json) {
        List<CandleStick> result = new ArrayList<>();
        try {
            JsonNode root    = mapper.readTree(json);
            JsonNode candles = root.path("data").path("candles");
            if (!candles.isArray()) return result;

            for (JsonNode row : candles) {
                try {
                    // [timestamp, open, high, low, close, volume, oi]
                    ZonedDateTime ts     = ZonedDateTime.parse(row.get(0).asText(), TS_FMT)
                                                        .withZoneSameInstant(IST);
                    double open   = row.get(1).asDouble();
                    double high   = row.get(2).asDouble();
                    double low    = row.get(3).asDouble();
                    double close  = row.get(4).asDouble();
                    long   volume = row.get(5).asLong();

                    if (open == 0 || close == 0) continue;

                    result.add(CandleStick.builder()
                            .symbol(symbol)
                            .timestamp(ts)
                            .open(open).high(high).low(low).close(close)
                            .volume(volume)
                            .build());
                } catch (Exception ignored) {}
            }

            // Upstox returns newest first — reverse to oldest-first for charts
            java.util.Collections.reverse(result);
            log.debug("Parsed {} candles for {}", result.size(), symbol);

        } catch (Exception e) {
            log.warn("Failed to parse candles for {}: {}", symbol, e.getMessage());
        }
        return result;
    }

    // ── Full quote ────────────────────────────────────────────────────────────

    public Optional<StockQuote> parseQuote(String yahooSymbol, String json) {
        try {
            JsonNode root = mapper.readTree(json);
            JsonNode data = root.path("data");

            // Key can be "NSE_EQ:SBIN" or "NSE_EQ|SBIN" — try both formats
            String instKey  = UpstoxInstrumentMapper.toInstrumentKey(yahooSymbol);
            String colonKey = instKey.replace("|", ":");
            String pipeKey  = instKey;

            JsonNode q = data.has(colonKey) ? data.get(colonKey) : data.get(pipeKey);
            if (q == null || q.isMissingNode()) {
                // Try first value in the data object
                if (data.isObject() && data.fields().hasNext()) {
                    q = data.fields().next().getValue();
                } else {
                    return Optional.empty();
                }
            }

            double ltp   = q.path("last_price").asDouble();
            double open  = q.path("ohlc").path("open").asDouble();
            double high  = q.path("ohlc").path("high").asDouble();
            double low   = q.path("ohlc").path("low").asDouble();
            double close = q.path("ohlc").path("close").asDouble(); // previous close
            long   vol   = q.path("volume").asLong();

            if (ltp == 0) return Optional.empty();

            return Optional.of(StockQuote.builder()
                    .symbol(yahooSymbol)
                    .price(ltp)
                    .open(open).high(high).low(low)
                    .previousClose(close)
                    .volume(vol)
                    .timestamp(ZonedDateTime.now(IST))
                    .build());

        } catch (Exception e) {
            log.warn("Failed to parse quote for {}: {}", yahooSymbol, e.getMessage());
            return Optional.empty();
        }
    }

    // ── LTP-only quote ────────────────────────────────────────────────────────

    public Optional<Double> parseLtp(String yahooSymbol, String json) {
        try {
            JsonNode root = mapper.readTree(json);
            JsonNode data = root.path("data");
            String instKey  = UpstoxInstrumentMapper.toInstrumentKey(yahooSymbol);
            String colonKey = instKey.replace("|", ":");

            JsonNode entry = data.has(colonKey) ? data.get(colonKey) : data.get(instKey);
            if (entry == null && data.isObject() && data.fields().hasNext()) {
                entry = data.fields().next().getValue();
            }
            if (entry == null) return Optional.empty();

            double ltp = entry.path("last_price").asDouble(0);
            return ltp > 0 ? Optional.of(ltp) : Optional.empty();

        } catch (Exception e) {
            log.warn("Failed to parse LTP for {}: {}", yahooSymbol, e.getMessage());
            return Optional.empty();
        }
    }

    // ── Option chain ──────────────────────────────────────────────────────────

    /**
     * Full option chain parse — returns one {@link OptionChainEntry} per strike.
     * Includes instrument keys (required to fetch candle data for that option).
     */
    public List<OptionChainEntry> parseOptionChainFull(String json) {
        List<OptionChainEntry> result = new ArrayList<>();
        try {
            JsonNode root = mapper.readTree(json);
            JsonNode data = root.path("data");
            if (!data.isArray()) return result;

            for (JsonNode entry : data) {
                int strike = (int) Math.round(entry.path("strike_price").asDouble());

                JsonNode call = entry.path("call_options");
                JsonNode put  = entry.path("put_options");

                String callKey = call.path("instrument_key").asText("");
                String putKey  = put.path("instrument_key").asText("");

                JsonNode callMkt  = call.path("market_data");
                JsonNode putMkt   = put.path("market_data");
                JsonNode callGreek = call.path("option_greeks");
                JsonNode putGreek  = put.path("option_greeks");

                result.add(OptionChainEntry.builder()
                        .strike(strike)
                        .callInstrumentKey(callKey)
                        .putInstrumentKey(putKey)
                        .callLtp(callMkt.path("ltp").asDouble(0))
                        .putLtp(putMkt.path("ltp").asDouble(0))
                        .callIv(callGreek.path("iv").asDouble(0))
                        .putIv(putGreek.path("iv").asDouble(0))
                        .callDelta(callGreek.path("delta").asDouble(0))
                        .putDelta(putGreek.path("delta").asDouble(0))
                        .callOi((long) callMkt.path("oi").asDouble(0))
                        .putOi((long) putMkt.path("oi").asDouble(0))
                        .build());
            }
            log.debug("Parsed full option chain: {} strikes", result.size());

        } catch (Exception e) {
            log.warn("Failed to parse full option chain: {}", e.getMessage());
        }
        return result;
    }

    /** Returns map of strike → double[]{callLtp, putLtp} */
    public java.util.Map<Integer, double[]> parseOptionChain(String json) {
        java.util.Map<Integer, double[]> result = new java.util.TreeMap<>();
        try {
            JsonNode root = mapper.readTree(json);
            JsonNode data = root.path("data");
            if (!data.isArray()) return result;

            for (JsonNode entry : data) {
                int strike = (int) Math.round(entry.path("strike_price").asDouble());
                double callLtp = entry.path("call_options").path("market_data").path("ltp").asDouble(0);
                double putLtp  = entry.path("put_options").path("market_data").path("ltp").asDouble(0);
                result.put(strike, new double[]{callLtp, putLtp});
            }
            log.debug("Parsed option chain: {} strikes", result.size());

        } catch (Exception e) {
            log.warn("Failed to parse option chain: {}", e.getMessage());
        }
        return result;
    }
}
