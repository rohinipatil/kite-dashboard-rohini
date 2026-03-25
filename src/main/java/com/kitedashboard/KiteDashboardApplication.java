package com.kitedashboard;

import com.kitedashboard.analysis.TechnicalAnalysisEngine;
import com.kitedashboard.service.BacktestService;
import com.kitedashboard.analysis.options.OptionChainFetcher;
import com.kitedashboard.analysis.signals.MarketBreakOrderAnalyzer;
import com.kitedashboard.analysis.signals.OpeningRangeAnalyzer;
import com.kitedashboard.api.YahooFinanceClient;
import com.kitedashboard.api.YahooFinanceParser;
import com.kitedashboard.api.nse.NseClient;
import com.kitedashboard.api.nse.NseParser;
import com.kitedashboard.api.upstox.*;
import com.kitedashboard.cache.CandleCache;
import com.kitedashboard.cache.QuoteCache;
import com.kitedashboard.config.AppConfig;
import com.kitedashboard.event.EventBus;
import com.kitedashboard.service.*;
import com.kitedashboard.ui.DashboardPanel;
import com.kitedashboard.ui.MainFrame;
import com.kitedashboard.ui.options.OptionsPanel;
import com.kitedashboard.ui.theme.KiteTheme;
import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;

import javax.swing.*;
import java.util.concurrent.TimeUnit;

/**
 * Application entry point.
 *
 * Data source modes:
 *
 *   Upstox mode (when ~/.kite-dashboard/upstox.properties is configured):
 *     • Candles  : Upstox  →  Yahoo Finance  →  Demo
 *     • Quotes   : Upstox  →  NSE India      →  cached
 *     • Real-time: Upstox WebSocket (LTPC feed)
 *
 *   Free mode (no Upstox credentials):
 *     • Candles  : Yahoo Finance  →  Demo
 *     • Quotes   : NSE India      →  cached
 *     • Real-time: Polling every 15s (NSE quotes)
 */
@Slf4j
public class KiteDashboardApplication {

    public static void main(String[] args) {
        AppConfig config = AppConfig.getInstance();

        OkHttpClient http = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build();

        // ── Free data sources (always available, no auth) ─────────────────────
        YahooFinanceClient yahooClient = new YahooFinanceClient();
        YahooFinanceParser yahooParser = new YahooFinanceParser();
        NseClient          nseClient   = new NseClient(http);
        NseParser          nseParser   = new NseParser();

        // ── Upstox (optional) ─────────────────────────────────────────────────
        UpstoxConfig     upstoxConfig = new UpstoxConfig();
        upstoxConfig.writeCredentialsTemplate();

        UpstoxRestClient     upstoxClient = null;
        UpstoxParser         upstoxParser = new UpstoxParser();
        UpstoxWebSocketClient wsClient    = null;

        if (upstoxConfig.hasCredentials()) {
            if (!upstoxConfig.hasValidToken()) {
                boolean authed = runAuthFlow(upstoxConfig, http);
                if (!authed) {
                    log.warn("Upstox auth skipped — starting in free-data mode (Yahoo + NSE)");
                }
            }
            if (upstoxConfig.hasValidToken()) {
                upstoxClient = new UpstoxRestClient(http, upstoxConfig);
                wsClient     = new UpstoxWebSocketClient(http, upstoxConfig,
                                       /* eventBus set below */ null, null);
                log.info("Upstox mode active");
            }
        } else {
            log.info("No Upstox credentials — running in free-data mode (Yahoo Finance + NSE India)");
            showFreeDataModeInfo(upstoxConfig);
        }

        // ── Cache ─────────────────────────────────────────────────────────────
        CandleCache candleCache = new CandleCache(config.getMaxCandleCache());
        QuoteCache  quoteCache  = new QuoteCache();

        // ── Services ──────────────────────────────────────────────────────────
        StockDataService stockDataService = new StockDataService(
                upstoxClient, upstoxParser,
                yahooClient, yahooParser,
                nseClient, nseParser,
                candleCache, quoteCache);

        WatchlistService        watchlistService = new WatchlistService();
        TechnicalAnalysisEngine analysisEngine   = new TechnicalAnalysisEngine();
        IndicatorService        indicatorService = new IndicatorService(analysisEngine, candleCache);
        MarketBreakOrderAnalyzer mbAnalyzer      = new MarketBreakOrderAnalyzer();
        OpeningRangeAnalyzer     orbAnalyzer     = new OpeningRangeAnalyzer();
        SignalService           signalService    = new SignalService(mbAnalyzer, orbAnalyzer, candleCache);

        // ── Event bus + wire WebSocket now that we have quoteCache ────────────
        EventBus eventBus = new EventBus();

        final UpstoxWebSocketClient finalWsClient;
        if (wsClient != null) {
            // Re-create with the real eventBus and quoteCache references
            finalWsClient = new UpstoxWebSocketClient(http, upstoxConfig, eventBus, quoteCache);
        } else {
            finalWsClient = null;
        }

        // ── Option chain fetcher ──────────────────────────────────────────────
        // Uses Upstox option chain API when available; OptionChainFetcher already
        // handles errors gracefully (returns empty map), so passing null clients is safe.
        OptionChainFetcher chainFetcher = (upstoxClient != null)
                ? new OptionChainFetcher(upstoxClient, upstoxParser)
                : new OptionChainFetcher(null, null);   // returns empty chains in free mode

        // ── Backtest service ──────────────────────────────────────────────────
        BacktestService backtestService = new BacktestService(
                upstoxClient, upstoxParser, yahooClient, yahooParser);

        // ── Options panel ─────────────────────────────────────────────────────
        // In free mode upstoxClient is null — option chain loads from NSE India,
        // but intraday candle chart is only available with Upstox.
        final OptionsPanel optionsPanel = new OptionsPanel(
                upstoxClient, upstoxParser, nseClient, nseParser, signalService, quoteCache);

        // ── Polling (quote refresh fallback) ──────────────────────────────────
        int pollInterval = (finalWsClient != null)
                ? config.getPollIntervalSeconds()    // 30s — backup behind WebSocket
                : 15;                                // 15s — primary feed in free mode
        PollingService pollingService = new PollingService(
                stockDataService, watchlistService, eventBus, pollInterval);

        // ── UI ────────────────────────────────────────────────────────────────
        KiteTheme.applyGlobalDefaults();
        final UpstoxWebSocketClient wsRef = finalWsClient;
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {}
            KiteTheme.applyGlobalDefaults();

            DashboardPanel dashboard = new DashboardPanel(
                    stockDataService, indicatorService, signalService,
                    watchlistService, quoteCache, eventBus,
                    wsRef, chainFetcher, backtestService, optionsPanel, false);

            MainFrame frame = new MainFrame(dashboard);
            frame.setVisible(true);

            pollingService.start();
            if (wsRef != null) wsRef.subscribeAll(watchlistService.getSymbols());

            String mode = wsRef != null ? "Upstox real-time" : "Yahoo+NSE polling";
            log.info("Kite Dashboard started [{}]. NSE: 9:15 AM – 3:30 PM IST", mode);
        });

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            pollingService.stop();
            if (finalWsClient != null) finalWsClient.shutdown();
        }, "shutdown-hook"));
    }

    // ── First-run dialogs ─────────────────────────────────────────────────────

    private static void showFreeDataModeInfo(UpstoxConfig config) {
        SwingUtilities.invokeLater(() -> {
            String msg = "<html><body style='width:380px'>"
                    + "<b>Running in free-data mode.</b><br><br>"
                    + "Candles are from <b>Yahoo Finance</b>, live prices from <b>NSE India</b>.<br>"
                    + "Quotes refresh every 15 seconds via polling.<br><br>"
                    + "To enable real-time WebSocket feed, configure Upstox:<br>"
                    + "<code>" + config.getCredsFilePath() + "</code><br><br>"
                    + "Get a free API key at <b>developer.upstox.com</b>."
                    + "</body></html>";
            JOptionPane.showMessageDialog(null, msg,
                    "Kite Dashboard — Free Mode", JOptionPane.INFORMATION_MESSAGE);
        });
    }

    private static boolean runAuthFlow(UpstoxConfig upstoxConfig, OkHttpClient http) {
        String[] options = {"Login with Upstox", "Skip (use free mode)"};
        int choice = JOptionPane.showOptionDialog(null,
                "<html><body style='width:340px'>"
                + "<b>Upstox login required for real-time data.</b><br><br>"
                + "Your browser will open the Upstox login page.<br>"
                + "After logging in, the app captures the token automatically.<br><br>"
                + "Or skip to use Yahoo Finance + NSE India (free, ~15s delay)."
                + "</body></html>",
                "Upstox Authentication",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.INFORMATION_MESSAGE,
                null, options, options[0]);

        if (choice != 0) return false;

        try {
            UpstoxAuthManager authManager = new UpstoxAuthManager(upstoxConfig, http);
            authManager.authenticate();
            JOptionPane.showMessageDialog(null,
                    "Login successful! Starting with real-time feed.",
                    "Upstox", JOptionPane.INFORMATION_MESSAGE);
            return true;
        } catch (Exception e) {
            log.error("Upstox auth failed: {}", e.getMessage());
            JOptionPane.showMessageDialog(null,
                    "<html>Login failed: " + e.getMessage()
                    + "<br><br>Starting in free-data mode instead.</html>",
                    "Authentication Error", JOptionPane.WARNING_MESSAGE);
            return false;
        }
    }
}
