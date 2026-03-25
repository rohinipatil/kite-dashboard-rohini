package com.kitedashboard.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kitedashboard.model.WatchlistItem;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

@Slf4j
public class WatchlistService {

    private final CopyOnWriteArrayList<WatchlistItem> watchlist = new CopyOnWriteArrayList<>();
    private final List<Runnable> changeListeners = new CopyOnWriteArrayList<>();
    private final ObjectMapper mapper = new ObjectMapper();

    public WatchlistService() {
        loadDefault();
    }

    private void loadDefault() {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream("watchlist-default.json")) {
            if (is != null) {
                List<String> symbols = mapper.readValue(is, new TypeReference<>() {});
                for (String s : symbols) {
                    watchlist.add(new WatchlistItem(s));
                }
                log.info("Loaded {} symbols from watchlist-default.json", watchlist.size());
            }
        } catch (IOException e) {
            log.error("Failed to load default watchlist", e);
            // Seed with IBM (works with demo key)
            watchlist.add(new WatchlistItem("IBM"));
        }
    }

    public List<WatchlistItem> getItems() {
        return Collections.unmodifiableList(new ArrayList<>(watchlist));
    }

    public List<String> getSymbols() {
        List<String> symbols = new ArrayList<>();
        for (WatchlistItem item : watchlist) {
            symbols.add(item.getSymbol());
        }
        return symbols;
    }

    public void add(String symbol) {
        boolean exists = watchlist.stream().anyMatch(i -> i.getSymbol().equalsIgnoreCase(symbol));
        if (!exists) {
            watchlist.add(new WatchlistItem(symbol.toUpperCase()));
            notifyListeners();
        }
    }

    public void remove(String symbol) {
        watchlist.removeIf(i -> i.getSymbol().equalsIgnoreCase(symbol));
        notifyListeners();
    }

    public void onChanged(Runnable listener) {
        changeListeners.add(listener);
    }

    private void notifyListeners() {
        for (Runnable r : changeListeners) {
            try { r.run(); } catch (Exception e) { log.warn("Watchlist listener error", e); }
        }
    }
}
