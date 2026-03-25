package com.kitedashboard.chart;

import com.kitedashboard.analysis.signals.MarketBreakResult;
import com.kitedashboard.analysis.signals.OpeningRangeResult;
import com.kitedashboard.analysis.signals.SignalResult;
import com.kitedashboard.event.StockUpdateEvent;
import com.kitedashboard.model.CandleStick;
import com.kitedashboard.model.IndicatorResult;
import com.kitedashboard.service.IndicatorService;
import com.kitedashboard.service.SignalService;
import com.kitedashboard.service.StockDataService;
import lombok.extern.slf4j.Slf4j;

import javax.swing.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;

@Slf4j
public class ChartUpdateManager {

    private final StockDataService stockDataService;
    private final IndicatorService indicatorService;
    private final SignalService signalService;
    private final CandlestickChartBuilder chartBuilder;

    private volatile BiConsumer<String, JFreeChartWrapper> chartUpdateCallback;

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "chart-update-coalescer");
        t.setDaemon(true);
        return t;
    });

    private final ConcurrentHashMap<String, AtomicReference<StockUpdateEvent>> pendingEvents  = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ScheduledFuture<?>>                pendingFutures = new ConcurrentHashMap<>();

    private static final long COALESCE_MS = 200;

    public ChartUpdateManager(StockDataService stockDataService,
                               IndicatorService indicatorService,
                               SignalService signalService,
                               CandlestickChartBuilder chartBuilder) {
        this.stockDataService = stockDataService;
        this.indicatorService = indicatorService;
        this.signalService    = signalService;
        this.chartBuilder     = chartBuilder;
    }

    public void setChartUpdateCallback(BiConsumer<String, JFreeChartWrapper> callback) {
        this.chartUpdateCallback = callback;
    }

    public void onUpdate(StockUpdateEvent event) {
        String symbol = event.getSymbol();
        pendingEvents.computeIfAbsent(symbol, k -> new AtomicReference<>()).set(event);

        ScheduledFuture<?> existing = pendingFutures.remove(symbol);
        if (existing != null) existing.cancel(false);

        ScheduledFuture<?> future = scheduler.schedule(
                () -> flush(symbol), COALESCE_MS, TimeUnit.MILLISECONDS);
        pendingFutures.put(symbol, future);
    }

    private void flush(String symbol) {
        AtomicReference<StockUpdateEvent> ref = pendingEvents.get(symbol);
        if (ref == null) return;
        StockUpdateEvent event = ref.getAndSet(null);
        if (event == null) return;

        List<CandleStick>  candles    = stockDataService.getCandles(symbol);
        IndicatorResult    indicators = indicatorService.compute(symbol);
        SignalResult       result     = signalService.compute(symbol);
        MarketBreakResult  signals    = result.marketBreak();
        OpeningRangeResult orb        = result.orb();

        JFreeChartWrapper wrapper = new JFreeChartWrapper(
                chartBuilder.build(symbol, candles, indicators, signals, orb));

        SwingUtilities.invokeLater(() -> {
            if (chartUpdateCallback != null) {
                chartUpdateCallback.accept(symbol, wrapper);
            }
        });
    }

    public void shutdown() {
        scheduler.shutdown();
    }

    public static class JFreeChartWrapper {
        private final org.jfree.chart.JFreeChart chart;
        public JFreeChartWrapper(org.jfree.chart.JFreeChart chart) { this.chart = chart; }
        public org.jfree.chart.JFreeChart getChart() { return chart; }
    }
}
