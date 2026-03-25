package com.kitedashboard.analysis.options;

import java.util.Map;

/**
 * NSE F&O lot sizes as of 2025-26.
 * Source: NSE circular on derivative contract sizes.
 */
public final class NseLotSize {

    // Key = base symbol (no .NS / .BO suffix), value = lot size
    private static final Map<String, Integer> LOT_SIZES = Map.ofEntries(
            Map.entry("SBIN",       1500),
            Map.entry("INDIANB",     800),
            Map.entry("RELIANCE",    250),
            Map.entry("TCS",         150),
            Map.entry("INFY",        300),
            Map.entry("HDFCBANK",    550),
            Map.entry("ICICIBANK",   700),
            Map.entry("AXISBANK",    625),
            Map.entry("KOTAKBANK",   400),
            Map.entry("BHARTIARTL", 475),
            Map.entry("ITC",        1600),
            Map.entry("TATAMOTORS", 1425),
            Map.entry("TATASTEEL",  1575),
            Map.entry("BAJFINANCE",  125),
            Map.entry("WIPRO",       800),
            Map.entry("NIFTY",        25),
            Map.entry("BANKNIFTY",    15),
            Map.entry("FINNIFTY",     40)
    );

    private NseLotSize() {}

    /** Returns the F&O lot size for a symbol. Falls back to 1 for unlisted symbols. */
    public static int get(String symbol) {
        String base = symbol.replace(".NS","").replace(".BO","").toUpperCase();
        return LOT_SIZES.getOrDefault(base, 1);
    }
}
