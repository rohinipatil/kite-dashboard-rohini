package com.kitedashboard.api.upstox;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Maps Yahoo-Finance-style symbols to Upstox instrument keys.
 *
 * Yahoo Finance → Upstox:
 *   SBIN.NS     → NSE_EQ|SBIN
 *   INDIANB.NS  → NSE_EQ|INDIANB
 *   RELIANCE.BO → BSE_EQ|RELIANCE
 *
 * F&O options: NSE_FO|SBIN26MAR26C1080  (from StrikeCalculator trading symbol)
 */
public final class UpstoxInstrumentMapper {

    // Override map for symbols with different base names on Upstox
    private static final Map<String, String> OVERRIDES = Map.of(
            "INDIANB", "INDIANB"   // same; extend as needed
    );

    private UpstoxInstrumentMapper() {}

    /**
     * Converts "SBIN.NS" → "NSE_EQ|SBIN"
     * Converts "SBIN.BO" → "BSE_EQ|SBIN"
     */
    public static String toInstrumentKey(String yahooSymbol) {
        if (yahooSymbol.endsWith(".NS")) {
            String base = yahooSymbol.replace(".NS", "").toUpperCase();
            base = OVERRIDES.getOrDefault(base, base);
            return "NSE_EQ|" + base;
        } else if (yahooSymbol.endsWith(".BO")) {
            String base = yahooSymbol.replace(".BO", "").toUpperCase();
            return "BSE_EQ|" + base;
        }
        // Already an instrument key or index
        return yahooSymbol;
    }

    /** URL-encodes the pipe character: "NSE_EQ|SBIN" → "NSE_EQ%7CSBIN" */
    public static String urlEncode(String instrumentKey) {
        return URLEncoder.encode(instrumentKey, StandardCharsets.UTF_8);
    }

    /** Comma-separated URL-encoded keys for multi-symbol queries */
    public static String urlEncodeMulti(String... yahooSymbols) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < yahooSymbols.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(urlEncode(toInstrumentKey(yahooSymbols[i])));
        }
        return sb.toString();
    }

    /** Reverse: "NSE_EQ|SBIN" → "SBIN.NS" */
    public static String toYahooSymbol(String instrumentKey) {
        if (instrumentKey.startsWith("NSE_EQ|")) {
            return instrumentKey.replace("NSE_EQ|", "") + ".NS";
        } else if (instrumentKey.startsWith("BSE_EQ|")) {
            return instrumentKey.replace("BSE_EQ|", "") + ".BO";
        }
        return instrumentKey;
    }
}
