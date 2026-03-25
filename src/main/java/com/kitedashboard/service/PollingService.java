package com.kitedashboard.service;

import com.kitedashboard.event.EventBus;
import com.kitedashboard.event.StockUpdateEvent;
import com.kitedashboard.model.StockQuote;
import com.kitedashboard.util.DateTimeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.*;

@Slf4j
@RequiredArgsConstructor
public class PollingService {

    private final StockDataService stockDataService;
    private final WatchlistService watchlistService;
    private final EventBus eventBus;
    private final int intervalSeconds;

    private ScheduledExecutorService scheduler;

    public void start() {
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "polling-service");
            t.setDaemon(true);
            return t;
        });

        // Stagger initial polls by 2s each to avoid hitting rate limit in burst
        List<String> symbols = watchlistService.getSymbols();
        for (int i = 0; i < symbols.size(); i++) {
            final String symbol = symbols.get(i);
            scheduler.schedule(() -> pollSymbol(symbol), i * 2L, TimeUnit.SECONDS);
        }

        // Recurring polls
        scheduler.scheduleAtFixedRate(this::pollAll, intervalSeconds, intervalSeconds, TimeUnit.SECONDS);
        log.info("Polling service started: interval={}s, symbols={}", intervalSeconds, symbols);
    }

    private void pollAll() {
        if (!DateTimeUtil.isMarketOpen(ZonedDateTime.now(DateTimeUtil.IST))) {
            log.debug("Market closed — skipping poll");
            return;
        }
        List<String> symbols = watchlistService.getSymbols();
        for (String symbol : symbols) {
            pollSymbol(symbol);
        }
    }

    private void pollSymbol(String symbol) {
        try {
            Optional<StockQuote> quoteOpt = stockDataService.refreshQuote(symbol);
            quoteOpt.ifPresent(quote ->
                    eventBus.publish(StockUpdateEvent.tick(symbol, quote)));
        } catch (Exception e) {
            log.warn("Polling failed for {}: {}", symbol, e.getMessage());
        }
    }

    public void stop() {
        if (scheduler != null) {
            scheduler.shutdown();
        }
    }
}
