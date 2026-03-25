package com.kitedashboard.api.nse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kitedashboard.model.OptionChainEntry;
import com.kitedashboard.model.StockQuote;
import lombok.extern.slf4j.Slf4j;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Parses NSE India JSON responses into domain model objects.
 *
 * Equity quote response shape (abridged):
 * {
 *   "priceInfo": {
 *     "lastPrice": 803.60,
 *     "open": 798.00,
 *     "intraDayHighLow": { "min": 795.20, "max": 810.50 },
 *     "previousClose": 801.40
 *   },
 *   "marketDeptOrderBook": {
 *     "tradeInfo": { "totalTradedVolume": 12345678 }
 *   }
 * }
 */
@Slf4j
public class NseParser {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final ObjectMapper mapper = new ObjectMapper();

    /**
     * Parses an equity quote response.
     *
     * @param yahooSymbol The Yahoo-format symbol (e.g. "SBIN.NS"), used to tag the result.
     * @param json        Raw JSON from NseClient.fetchEquityQuote()
     */
    public Optional<StockQuote> parseEquityQuote(String yahooSymbol, String json) {
        try {
            JsonNode root  = mapper.readTree(json);
            JsonNode price = root.path("priceInfo");

            double ltp   = price.path("lastPrice").asDouble(0);
            double open  = price.path("open").asDouble(0);
            double high  = price.path("intraDayHighLow").path("max").asDouble(0);
            double low   = price.path("intraDayHighLow").path("min").asDouble(0);
            double prev  = price.path("previousClose").asDouble(0);
            long   vol   = root.path("marketDeptOrderBook")
                               .path("tradeInfo")
                               .path("totalTradedVolume").asLong(0);

            if (ltp <= 0) return Optional.empty();

            // Fallback: if high/low are 0 (pre-market or weekend), use LTP
            if (high <= 0) high = ltp;
            if (low  <= 0) low  = ltp;

            return Optional.of(StockQuote.builder()
                    .symbol(yahooSymbol)
                    .price(ltp)
                    .open(open > 0 ? open : ltp)
                    .high(high)
                    .low(low)
                    .previousClose(prev > 0 ? prev : ltp)
                    .volume(vol)
                    .timestamp(ZonedDateTime.now(IST))
                    .build());

        } catch (Exception e) {
            log.warn("Failed to parse NSE equity quote for {}: {}", yahooSymbol, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Parses NSE option chain response into OptionChainEntry list.
     *
     * NSE response shape: {"records": {"data": [{"strikePrice":550, "expiryDate":"28-Nov-2024",
     *   "CE": {"lastPrice":12.5, "impliedVolatility":28.5, "openInterest":50000, ...},
     *   "PE": { ... }}, ...], "expiryDates": ["28-Nov-2024", ...]}}
     *
     * Note: instrument keys are NOT available from NSE — left empty so candle fetch is skipped.
     * Delta is also not provided by NSE — left as 0.
     */
    public List<OptionChainEntry> parseOptionChain(String json) {
        List<OptionChainEntry> result = new ArrayList<>();
        try {
            JsonNode root = mapper.readTree(json);
            JsonNode data = root.path("records").path("data");
            if (!data.isArray()) return result;

            // Collect the nearest expiry (first entry's expiryDate)
            String targetExpiry = null;
            JsonNode expiryDates = root.path("records").path("expiryDates");
            if (expiryDates.isArray() && expiryDates.size() > 0) {
                targetExpiry = expiryDates.get(0).asText();
            }

            for (JsonNode row : data) {
                // Filter to nearest expiry only
                if (targetExpiry != null) {
                    String rowExpiry = row.path("expiryDate").asText("");
                    if (!rowExpiry.equals(targetExpiry)) continue;
                }

                int strike = (int) Math.round(row.path("strikePrice").asDouble());
                JsonNode ce = row.path("CE");
                JsonNode pe = row.path("PE");

                result.add(OptionChainEntry.builder()
                        .strike(strike)
                        .callInstrumentKey("")   // not available from NSE
                        .putInstrumentKey("")    // not available from NSE
                        .callLtp(ce.path("lastPrice").asDouble(0))
                        .putLtp(pe.path("lastPrice").asDouble(0))
                        .callIv(ce.path("impliedVolatility").asDouble(0))
                        .putIv(pe.path("impliedVolatility").asDouble(0))
                        .callDelta(0)   // NSE doesn't provide greeks
                        .putDelta(0)
                        .callOi(ce.path("openInterest").asLong(0))
                        .putOi(pe.path("openInterest").asLong(0))
                        .build());
            }
            log.debug("Parsed NSE option chain: {} strikes", result.size());

        } catch (Exception e) {
            log.warn("Failed to parse NSE option chain: {}", e.getMessage());
        }
        return result;
    }

    /**
     * Parses an index quote response.
     * Index response uses "last" instead of "lastPrice" and a different structure.
     */
    public Optional<StockQuote> parseIndexQuote(String symbol, String json) {
        try {
            JsonNode root = mapper.readTree(json);
            // Index quote has: {"last": 22400.85, "open": 22300.0, "high": 22480.0, ...}
            double ltp  = root.path("last").asDouble(0);
            double open = root.path("open").asDouble(0);
            double high = root.path("high").asDouble(0);
            double low  = root.path("low").asDouble(0);
            double prev = root.path("previousClose").asDouble(0);

            if (ltp <= 0) return Optional.empty();

            return Optional.of(StockQuote.builder()
                    .symbol(symbol)
                    .price(ltp)
                    .open(open > 0 ? open : ltp)
                    .high(high > 0 ? high : ltp)
                    .low(low   > 0 ? low  : ltp)
                    .previousClose(prev > 0 ? prev : ltp)
                    .volume(0)
                    .timestamp(ZonedDateTime.now(IST))
                    .build());

        } catch (Exception e) {
            log.warn("Failed to parse NSE index quote for {}: {}", symbol, e.getMessage());
            return Optional.empty();
        }
    }
}
