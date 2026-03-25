package com.kitedashboard.api;

import com.kitedashboard.cache.CandleCache;
import com.kitedashboard.cache.QuoteCache;
import com.kitedashboard.event.EventBus;
import com.kitedashboard.event.StockUpdateEvent;
import com.kitedashboard.model.CandleStick;
import com.kitedashboard.model.StockQuote;
import lombok.extern.slf4j.Slf4j;

import com.kitedashboard.util.DateTimeUtil;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.concurrent.*;

/**
 * Simulates a WebSocket real-time tick feed by generating synthetic price
 * movements based on the last known candle. Fires intra-second ticks to
 * make the UI feel live between API poll cycles.
 *
 * Replace this class with a real WebSocket client (e.g., Alpaca, Finnhub)
 * by implementing the same EventBus.publish() contract.
 */
@Slf4j
public class WebSocketSimulator {

    private final EventBus eventBus;
    private final QuoteCache quoteCache;
    private final CandleCache candleCache;
    private final ScheduledExecutorService scheduler;
    private final Random random = new Random();
    private final Map<String, ScheduledFuture<?>> activeSubs = new ConcurrentHashMap<>();

    // Volatility factor: max ±0.15% per tick
    private static final double VOLATILITY = 0.0015;

    public WebSocketSimulator(EventBus eventBus, QuoteCache quoteCache, CandleCache candleCache) {
        this.eventBus = eventBus;
        this.quoteCache = quoteCache;
        this.candleCache = candleCache;
        this.scheduler = Executors.newScheduledThreadPool(2, r -> {
            Thread t = new Thread(r, "ws-simulator");
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * Starts emitting synthetic ticks for the given symbol every 500ms.
     */
    public void subscribe(String symbol) {
        if (activeSubs.containsKey(symbol)) return;
        ScheduledFuture<?> future = scheduler.scheduleAtFixedRate(
                () -> emitTick(symbol), 500, 500, TimeUnit.MILLISECONDS);
        activeSubs.put(symbol, future);
        log.info("WebSocket simulator subscribed to {}", symbol);
    }

    public void unsubscribe(String symbol) {
        ScheduledFuture<?> future = activeSubs.remove(symbol);
        if (future != null) future.cancel(false);
    }

    public void subscribeAll(Collection<String> symbols) {
        symbols.forEach(this::subscribe);
    }

    private void emitTick(String symbol) {
        if (!DateTimeUtil.isMarketOpen(ZonedDateTime.now(DateTimeUtil.IST))) return;

        Optional<StockQuote> quoteOpt = quoteCache.get(symbol);
        if (quoteOpt.isEmpty()) return;

        StockQuote last = quoteOpt.get();
        double newPrice = last.getPrice() * (1 + (random.nextDouble() * 2 - 1) * VOLATILITY);
        newPrice = Math.round(newPrice * 100.0) / 100.0;

        // Build updated quote with simulated price
        StockQuote simulatedQuote = StockQuote.builder()
                .symbol(symbol)
                .price(newPrice)
                .open(last.getOpen())
                .high(Math.max(last.getHigh(), newPrice))
                .low(Math.min(last.getLow(), newPrice))
                .previousClose(last.getPreviousClose())
                .volume(last.getVolume() + random.nextInt(100))
                .timestamp(ZonedDateTime.now(DateTimeUtil.IST))
                .build();

        quoteCache.put(symbol, simulatedQuote);
        eventBus.publish(StockUpdateEvent.tick(symbol, simulatedQuote));
    }

    public void shutdown() {
        scheduler.shutdown();
    }
}
