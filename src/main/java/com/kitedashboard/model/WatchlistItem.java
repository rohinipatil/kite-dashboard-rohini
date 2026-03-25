package com.kitedashboard.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class WatchlistItem {
    private String symbol;      // Full Yahoo symbol, e.g. "RELIANCE.NS"
    private String displayName; // Short display name, e.g. "RELIANCE"
    private String exchange;    // "NSE" or "BSE"
    private String colorTag;

    public WatchlistItem(String symbol) {
        this.symbol = symbol.toUpperCase();
        if (symbol.endsWith(".NS")) {
            this.displayName = symbol.replace(".NS", "").replace(".ns", "");
            this.exchange = "NSE";
        } else if (symbol.endsWith(".BO")) {
            this.displayName = symbol.replace(".BO", "").replace(".bo", "");
            this.exchange = "BSE";
        } else {
            this.displayName = symbol;
            this.exchange = "NSE";
        }
        this.colorTag = null;
    }

    @Override
    public String toString() {
        return symbol;
    }
}
