package com.kitedashboard.analysis.options;

import com.kitedashboard.api.upstox.UpstoxRestClient;
import com.kitedashboard.api.upstox.UpstoxParser;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * Fetches live option chain data via Upstox v2 API.
 *
 * Returns a snapshot of {strike → [callLtp, putLtp]}
 * for the nearest monthly expiry of the given underlying.
 */
@Slf4j
public class OptionChainFetcher {

    private final UpstoxRestClient client;
    private final UpstoxParser     parser;
    private final StrikeCalculator strikeCalc = new StrikeCalculator();

    public OptionChainFetcher(UpstoxRestClient client, UpstoxParser parser) {
        this.client = client;
        this.parser = parser;
    }

    /**
     * @return map of strike (int) → double[2] {callLtp, putLtp}.
     *         Returns empty map on any error.
     */
    public Map<Integer, double[]> fetchChain(String symbol) {
        if (client == null) {
            log.debug("Option chain unavailable — no Upstox client configured");
            return new HashMap<>();
        }
        LocalDate expiry = strikeCalc.nearestMonthlyExpiry();
        try {
            String json = client.fetchOptionChain(symbol, expiry);
            Map<Integer, double[]> chain = parser.parseOptionChain(json);
            log.debug("Option chain for {} (expiry {}): {} strikes", symbol, expiry, chain.size());
            return chain;
        } catch (Exception e) {
            log.warn("Option chain fetch error for {}: {}", symbol, e.getMessage());
            return new HashMap<>();
        }
    }

    /**
     * Fetches only the last price of a specific strike + type.
     *
     * @param optType 0 = call, 1 = put
     * @return last traded price, or 0.0 if not found
     */
    public double fetchPremium(String symbol, int strike, int optType) {
        Map<Integer, double[]> chain = fetchChain(symbol);
        double[] prices = chain.get(strike);
        if (prices == null) {
            log.warn("Strike {} not found in chain for {}", strike, symbol);
            return 0.0;
        }
        return prices[optType];
    }
}
