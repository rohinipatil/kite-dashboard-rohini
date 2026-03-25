package com.kitedashboard.cache;

import com.kitedashboard.model.StockQuote;

import java.util.Collection;
import java.util.Collections;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class QuoteCache {

    private final ConcurrentHashMap<String, StockQuote> latest = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, StockQuote> previous = new ConcurrentHashMap<>();

    public void put(String symbol, StockQuote quote) {
        StockQuote existing = latest.put(symbol, quote);
        if (existing != null) {
            previous.put(symbol, existing);
        }
    }

    public Optional<StockQuote> get(String symbol) {
        return Optional.ofNullable(latest.get(symbol));
    }

    public Optional<StockQuote> getPrevious(String symbol) {
        return Optional.ofNullable(previous.get(symbol));
    }

    public Collection<String> symbols() {
        return Collections.unmodifiableSet(latest.keySet());
    }

    public boolean contains(String symbol) {
        return latest.containsKey(symbol);
    }
}
