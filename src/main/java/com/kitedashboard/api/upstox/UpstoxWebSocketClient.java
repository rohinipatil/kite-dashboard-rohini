package com.kitedashboard.api.upstox;

import com.kitedashboard.cache.QuoteCache;
import com.kitedashboard.event.EventBus;
import com.kitedashboard.event.StockUpdateEvent;
import com.kitedashboard.model.StockQuote;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import okio.ByteString;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.concurrent.*;

/**
 * Real-time market data feed via Upstox WebSocket.
 *
 * Protocol:
 *   1. Connect to wss://api.upstox.com/v2/feed/market-data-feed
 *      with Authorization: Bearer <token>
 *   2. Send JSON subscription message for LTPC mode
 *   3. Receive binary protobuf frames → decode via UpstoxProtoDecoder
 *   4. Publish StockUpdateEvent per tick
 *
 * Reconnects automatically on disconnect with exponential back-off.
 */
@Slf4j
public class UpstoxWebSocketClient {

    private static final String WS_URL = "wss://api.upstox.com/v2/feed/market-data-feed";
    private static final ZoneId IST    = ZoneId.of("Asia/Kolkata");

    private final OkHttpClient          http;
    private final UpstoxConfig          config;
    private final EventBus              eventBus;
    private final QuoteCache            quoteCache;
    private final UpstoxProtoDecoder    decoder     = new UpstoxProtoDecoder();
    private final Set<String>           subscribed  = ConcurrentHashMap.newKeySet();
    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "upstox-ws-reconnect");
                t.setDaemon(true);
                return t;
            });

    private volatile WebSocket     ws;
    private volatile boolean       running    = false;
    private volatile int           retryDelay = 2; // seconds

    public UpstoxWebSocketClient(OkHttpClient http, UpstoxConfig config,
                                  EventBus eventBus, QuoteCache quoteCache) {
        this.http       = http;
        this.config     = config;
        this.eventBus   = eventBus;
        this.quoteCache = quoteCache;
    }

    /** Subscribe to real-time feed for a symbol. Connects if not already connected. */
    public void subscribe(String yahooSymbol) {
        String key = UpstoxInstrumentMapper.toInstrumentKey(yahooSymbol);
        subscribed.add(key);
        if (!running) connect();
        else          sendSubscription();
    }

    public void subscribeAll(Collection<String> yahooSymbols) {
        yahooSymbols.forEach(this::subscribe);
    }

    public void shutdown() {
        running = false;
        scheduler.shutdown();
        if (ws != null) ws.close(1000, "App shutdown");
    }

    // ── Connection ────────────────────────────────────────────────────────────

    private void connect() {
        if (!config.hasValidToken()) {
            log.warn("No Upstox token — WebSocket will not connect");
            return;
        }
        running = true;

        Request req = new Request.Builder()
                .url(WS_URL)
                .header("Authorization", "Bearer " + config.getAccessToken())
                .build();

        ws = http.newWebSocket(req, new WebSocketListener() {

            @Override
            public void onOpen(WebSocket socket, Response resp) {
                log.info("Upstox WebSocket connected");
                retryDelay = 2;
                ws = socket;
                sendSubscription();
            }

            @Override
            public void onMessage(WebSocket socket, ByteString bytes) {
                handleBinaryFrame(bytes.toByteArray());
            }

            @Override
            public void onMessage(WebSocket socket, String text) {
                log.debug("WS text: {}", text);
            }

            @Override
            public void onFailure(WebSocket socket, Throwable t, Response resp) {
                log.warn("Upstox WS failure: {} — reconnecting in {}s", t.getMessage(), retryDelay);
                scheduleReconnect();
            }

            @Override
            public void onClosed(WebSocket socket, int code, String reason) {
                if (running) {
                    log.warn("Upstox WS closed ({}) — reconnecting", reason);
                    scheduleReconnect();
                }
            }
        });
    }

    private void sendSubscription() {
        if (ws == null || subscribed.isEmpty()) return;
        String keys = String.join("\",\"", subscribed);
        String msg  = "{\"guid\":\"" + UUID.randomUUID() + "\","
                + "\"method\":\"sub\","
                + "\"data\":{\"mode\":\"ltpc\","
                + "\"instrumentKeys\":[\"" + keys + "\"]}}";
        ws.send(msg);
        log.info("Upstox WS subscribed (LTPC): {}", subscribed);
    }

    private void scheduleReconnect() {
        if (!running) return;
        scheduler.schedule(() -> {
            log.info("Reconnecting Upstox WebSocket...");
            connect();
            retryDelay = Math.min(retryDelay * 2, 60);
        }, retryDelay, TimeUnit.SECONDS);
    }

    // ── Message handling ──────────────────────────────────────────────────────

    private void handleBinaryFrame(byte[] bytes) {
        Map<String, double[]> ticks = decoder.decode(bytes);
        if (ticks.isEmpty()) return;

        ZonedDateTime now = ZonedDateTime.now(IST);

        for (Map.Entry<String, double[]> entry : ticks.entrySet()) {
            String     instrKey    = entry.getKey();   // e.g. "NSE_EQ|SBIN"
            String     yahooSymbol = UpstoxInstrumentMapper.toYahooSymbol(instrKey);
            double     ltp         = entry.getValue()[0];
            double     prevClose   = entry.getValue()[1];

            if (ltp <= 0) continue;

            // Build or merge with existing cached quote
            StockQuote existing = quoteCache.get(yahooSymbol).orElse(null);
            StockQuote updated  = StockQuote.builder()
                    .symbol(yahooSymbol)
                    .price(ltp)
                    .open(existing  != null ? existing.getOpen()  : ltp)
                    .high(existing  != null ? Math.max(existing.getHigh(), ltp) : ltp)
                    .low(existing   != null ? Math.min(existing.getLow(),  ltp) : ltp)
                    .previousClose(prevClose > 0 ? prevClose
                            : (existing != null ? existing.getPreviousClose() : ltp))
                    .volume(existing != null ? existing.getVolume() : 0)
                    .timestamp(now)
                    .build();

            quoteCache.put(yahooSymbol, updated);
            eventBus.publish(StockUpdateEvent.tick(yahooSymbol, updated));

            log.debug("Tick: {} LTP={}", yahooSymbol, ltp);
        }
    }
}
