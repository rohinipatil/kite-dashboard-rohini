package com.kitedashboard.ui;

import com.kitedashboard.chart.CandlestickChartBuilder;
import com.kitedashboard.chart.ChartUpdateManager;
import com.kitedashboard.event.EventBus;
import com.kitedashboard.model.CandleStick;
import com.kitedashboard.model.IndicatorResult;
import com.kitedashboard.analysis.signals.MarketBreakResult;
import com.kitedashboard.analysis.signals.OpeningRangeResult;
import com.kitedashboard.analysis.signals.SignalResult;
import com.kitedashboard.service.IndicatorService;
import com.kitedashboard.service.SignalService;
import com.kitedashboard.service.StockDataService;
import com.kitedashboard.ui.theme.KiteTheme;
import lombok.extern.slf4j.Slf4j;
import org.jfree.chart.JFreeChart;

import javax.swing.*;
import java.awt.*;
import java.util.List;

@Slf4j
public class StockChartPanel extends JPanel {

    private final StockDataService stockDataService;
    private final IndicatorService indicatorService;
    private final SignalService signalService;
    private final CandlestickChartBuilder chartBuilder;
    private final ChartUpdateManager updateManager;

    private org.jfree.chart.ChartPanel jfreeChartPanel;
    private String currentSymbol;

    public StockChartPanel(StockDataService stockDataService,
                           IndicatorService indicatorService,
                           SignalService signalService,
                           EventBus eventBus) {
        this.stockDataService = stockDataService;
        this.indicatorService = indicatorService;
        this.signalService    = signalService;
        this.chartBuilder     = new CandlestickChartBuilder();
        this.updateManager    = new ChartUpdateManager(
                stockDataService, indicatorService, signalService, chartBuilder);

        setLayout(new BorderLayout());
        setBackground(KiteTheme.PANEL_BG);

        showPlaceholder();

        updateManager.setChartUpdateCallback((symbol, wrapper) -> {
            if (symbol.equals(currentSymbol)) {
                replaceChart(wrapper.getChart());
            }
        });

        eventBus.subscribe(event -> {
            if (event.getSymbol().equals(currentSymbol)) {
                updateManager.onUpdate(event);
            }
        });
    }

    public void loadSymbol(String symbol) {
        loadSymbol(symbol, "5min");
    }

    public void loadSymbol(String symbol, String interval) {
        this.currentSymbol = symbol;
        showLoadingPlaceholder(symbol);

        SwingWorker<Void, Void> worker = new SwingWorker<>() {
            @Override
            protected Void doInBackground() {
                List<CandleStick>  candles    = stockDataService.loadSymbol(symbol, interval);
                IndicatorResult    indicators = indicatorService.compute(symbol);
                SignalResult       result     = signalService.compute(symbol);
                MarketBreakResult  signals    = result.marketBreak();
                OpeningRangeResult orb        = result.orb();
                JFreeChart chart = chartBuilder.build(symbol, candles, indicators, signals, orb);
                SwingUtilities.invokeLater(() -> replaceChart(chart));
                return null;
            }
        };
        worker.execute();
    }

    private void replaceChart(JFreeChart chart) {
        if (jfreeChartPanel != null) {
            remove(jfreeChartPanel);
        }
        jfreeChartPanel = new org.jfree.chart.ChartPanel(chart);
        jfreeChartPanel.setBackground(KiteTheme.PANEL_BG);
        jfreeChartPanel.setDomainZoomable(true);
        jfreeChartPanel.setRangeZoomable(true);
        jfreeChartPanel.setMouseWheelEnabled(true);
        add(jfreeChartPanel, BorderLayout.CENTER);
        revalidate();
        repaint();
    }

    private void showPlaceholder() {
        JLabel placeholder = new JLabel("Select a symbol from the watchlist to view its chart",
                SwingConstants.CENTER);
        placeholder.setFont(KiteTheme.FONT_MEDIUM);
        placeholder.setForeground(KiteTheme.TEXT_MUTED);
        add(placeholder, BorderLayout.CENTER);
    }

    private void showLoadingPlaceholder(String symbol) {
        removeAll();
        JLabel loading = new JLabel("Loading " + symbol + "...", SwingConstants.CENTER);
        loading.setFont(KiteTheme.FONT_MEDIUM);
        loading.setForeground(KiteTheme.TEXT_SECONDARY);
        add(loading, BorderLayout.CENTER);
        revalidate();
        repaint();
    }
}
