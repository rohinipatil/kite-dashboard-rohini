package com.kitedashboard.ui;

import com.kitedashboard.analysis.options.OptionChainFetcher;
import com.kitedashboard.analysis.signals.SignalResult;
import com.kitedashboard.service.BacktestService;
import com.kitedashboard.ui.backtest.BacktestPanel;
import com.kitedashboard.ui.options.OptionsPanel;
import com.kitedashboard.api.upstox.UpstoxWebSocketClient;
import com.kitedashboard.cache.QuoteCache;
import com.kitedashboard.event.EventBus;
import com.kitedashboard.service.IndicatorService;
import com.kitedashboard.service.SignalService;
import com.kitedashboard.service.StockDataService;
import com.kitedashboard.service.WatchlistService;
import com.kitedashboard.ui.notification.NotificationManager;
import com.kitedashboard.ui.theme.KiteTheme;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

public class DashboardPanel extends JPanel {

    private final WatchlistPanel      watchlistPanel;
    private final StockChartPanel     chartPanel;
    private final QuoteHeaderPanel    quoteHeaderPanel;
    private final ToolbarPanel        toolbarPanel;
    private final StatusBarPanel      statusBarPanel;
    private final SignalHistoryPanel  signalHistoryPanel;
    private final PositionsPanel        positionsPanel;
    private final BacktestPanel       backtestPanel;
    private final OptionsPanel        optionsPanel;
    private final UpstoxWebSocketClient wsClient;
    private final NotificationManager   notificationManager;
    private final SignalService       signalService;
    private final JTabbedPane         centerTabs;

    public DashboardPanel(StockDataService stockDataService,
                          IndicatorService indicatorService,
                          SignalService signalService,
                          WatchlistService watchlistService,
                          QuoteCache quoteCache,
                          EventBus eventBus,
                          UpstoxWebSocketClient wsClient,
                          OptionChainFetcher chainFetcher,
                          BacktestService backtestService,
                          OptionsPanel optionsPanel,
                          boolean isDemoKey) {
        this.wsClient            = wsClient;
        this.signalService       = signalService;
        this.optionsPanel        = optionsPanel;
        this.notificationManager = new NotificationManager(quoteCache);

        setLayout(new BorderLayout());
        setBackground(KiteTheme.BACKGROUND);

        quoteHeaderPanel   = new QuoteHeaderPanel();
        toolbarPanel       = new ToolbarPanel();
        chartPanel         = new StockChartPanel(stockDataService, indicatorService, signalService, eventBus);
        watchlistPanel     = new WatchlistPanel(watchlistService);
        statusBarPanel     = new StatusBarPanel(isDemoKey);
        signalHistoryPanel = new SignalHistoryPanel(quoteCache);
        positionsPanel     = new PositionsPanel(quoteCache, chainFetcher);
        backtestPanel      = new BacktestPanel(backtestService);
        // optionsPanel is constructed externally (needs upstoxClient reference)

        // ── Top bar ──────────────────────────────────────────────────────────
        JPanel topPanel = new JPanel(new BorderLayout());
        topPanel.setBackground(KiteTheme.BACKGROUND);
        topPanel.add(quoteHeaderPanel, BorderLayout.NORTH);
        topPanel.add(toolbarPanel, BorderLayout.SOUTH);

        // ── Tab 1: Chart view (chart + signal history) ────────────────────────
        JPanel chartView = new JPanel(new BorderLayout());
        chartView.setBackground(KiteTheme.BACKGROUND);
        chartView.add(chartPanel, BorderLayout.CENTER);
        chartView.add(signalHistoryPanel, BorderLayout.SOUTH);

        // ── Tabbed center ─────────────────────────────────────────────────────
        centerTabs = new JTabbedPane(JTabbedPane.TOP);
        styleTabPane(centerTabs);
        centerTabs.addTab("  Chart  ", chartView);
        centerTabs.addTab("  Positions  ", positionsPanel);
        centerTabs.addTab("  Backtest  ", backtestPanel);
        centerTabs.addTab("  Options  ", optionsPanel);

        add(topPanel, BorderLayout.NORTH);
        add(watchlistPanel, BorderLayout.WEST);
        add(centerTabs, BorderLayout.CENTER);
        add(statusBarPanel, BorderLayout.SOUTH);

        // ── Event wiring ──────────────────────────────────────────────────────
        watchlistPanel.setOnSymbolSelected(this::onSymbolSelected);

        // Interval buttons → reload live chart AND re-run backtest if one is showing
        toolbarPanel.setOnIntervalChanged((symbol, interval) -> {
            chartPanel.loadSymbol(symbol, interval);
            backtestPanel.setInterval(interval);
        });

        eventBus.subscribe(event -> {
            watchlistPanel.onQuoteUpdate(event);
            quoteHeaderPanel.update(event);
            positionsPanel.onMarketTick(event);
        });

        // Auto-select first symbol
        SwingUtilities.invokeLater(() -> {
            if (!watchlistService.getSymbols().isEmpty()) {
                onSymbolSelected(watchlistService.getSymbols().get(0));
            }
        });
    }

    private void onSymbolSelected(String symbol) {
        quoteHeaderPanel.setSymbol(symbol);
        toolbarPanel.setCurrentSymbol(symbol);
        chartPanel.loadSymbol(symbol);
        if (wsClient != null) wsClient.subscribe(symbol);
        backtestPanel.setSymbol(symbol);
        optionsPanel.setSymbol(symbol);
        statusBarPanel.setStatus("Loaded " + symbol);

        // Compute signals → update chart history + positions + notifications
        SwingWorker<Void, Void> worker = new SwingWorker<>() {
            @Override
            protected Void doInBackground() {
                SignalResult result = signalService.compute(symbol);
                signalHistoryPanel.updateSignals(symbol, result.marketBreak());
                positionsPanel.onOrbResult(symbol, result.orb());
                notificationManager.onSignalResult(result.marketBreak());
                notificationManager.onOrbResult(symbol, result.orb());
                return null;
            }
        };
        worker.execute();
    }

    // ── Tab styling ───────────────────────────────────────────────────────────

    private void styleTabPane(JTabbedPane tabs) {
        tabs.setBackground(KiteTheme.BACKGROUND);
        tabs.setForeground(KiteTheme.TEXT_SECONDARY);
        tabs.setFont(new Font("Segoe UI", Font.BOLD, 12));
        tabs.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, KiteTheme.BORDER));

        UIManager.put("TabbedPane.selected",          KiteTheme.CARD_BG);
        UIManager.put("TabbedPane.background",        KiteTheme.BACKGROUND);
        UIManager.put("TabbedPane.foreground",        KiteTheme.TEXT_SECONDARY);
        UIManager.put("TabbedPane.selectedForeground",KiteTheme.ACCENT_BLUE);
        UIManager.put("TabbedPane.tabAreaBackground", KiteTheme.HEADER_BG);
        UIManager.put("TabbedPane.contentBorderInsets", new Insets(0, 0, 0, 0));
        UIManager.put("TabbedPane.tabInsets",         new Insets(6, 12, 6, 12));
        UIManager.put("TabbedPane.focus",             new Color(0, 0, 0, 0));

        // Badge listener: when a new ORB position arrives, highlight the Positions tab
        tabs.addChangeListener(e -> {
            for (int i = 0; i < tabs.getTabCount(); i++) {
                tabs.setForegroundAt(i, i == tabs.getSelectedIndex()
                        ? KiteTheme.ACCENT_BLUE : KiteTheme.TEXT_SECONDARY);
            }
        });
    }
}
