package com.kitedashboard.service;

import com.kitedashboard.analysis.options.NseLotSize;
import com.kitedashboard.analysis.signals.OpeningRangeAnalyzer;
import com.kitedashboard.analysis.signals.OpeningRangeResult;
import com.kitedashboard.api.YahooFinanceClient;
import com.kitedashboard.api.YahooFinanceParser;
import com.kitedashboard.api.upstox.UpstoxParser;
import com.kitedashboard.api.upstox.UpstoxRestClient;
import com.kitedashboard.model.BacktestResult;
import com.kitedashboard.model.BacktestResult.Outcome;
import com.kitedashboard.model.CandleStick;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Runs the ORB strategy on a historical date and calculates actual P&L.
 *
 * Data chain: Upstox historical candles → Yahoo Finance → empty list
 *
 * Outcome logic (per candle, conservative – SL checked before targets):
 *   BUY:  low  ≤ SL → SL_HIT,  else high ≥ T2 → T2_HIT,  else high ≥ T1 → T1_HIT
 *   SELL: high ≥ SL → SL_HIT,  else low  ≤ T2 → T2_HIT,  else low  ≤ T1 → T1_HIT
 */
@Slf4j
public class BacktestService {

    private final UpstoxRestClient   upstoxClient;   // nullable
    private final UpstoxParser       upstoxParser;
    private final YahooFinanceClient yahooClient;
    private final YahooFinanceParser yahooParser;
    private final OpeningRangeAnalyzer orbAnalyzer = new OpeningRangeAnalyzer();

    public BacktestService(UpstoxRestClient upstoxClient, UpstoxParser upstoxParser,
                           YahooFinanceClient yahooClient, YahooFinanceParser yahooParser) {
        this.upstoxClient = upstoxClient;
        this.upstoxParser = upstoxParser;
        this.yahooClient  = yahooClient;
        this.yahooParser  = yahooParser;
    }

    public BacktestResult run(String symbol, LocalDate date) {
        return run(symbol, date, "5min");
    }

    public BacktestResult run(String symbol, LocalDate date, String toolbarInterval) {
        // 1. Fetch historical candles
        List<CandleStick> candles = fetchCandles(symbol, date, toolbarInterval);
        if (candles.isEmpty()) {
            return new BacktestResult(symbol, date, candles, null,
                    Outcome.NO_DATA, null, 0, 0, NseLotSize.get(symbol));
        }

        // 2. Run ORB strategy on that specific date
        OpeningRangeResult orb = orbAnalyzer.analyzeForDate(symbol, candles, date);
        int lotSize = NseLotSize.get(symbol);

        if (orb == null || orb.getSignal() == null || !orb.isBreakoutFired()) {
            return new BacktestResult(symbol, date, candles, orb,
                    Outcome.NO_SIGNAL, null, 0, 0, lotSize);
        }

        // 3. Collect candles strictly after the signal candle
        ZonedDateTime signalTime = orb.getSignal().timestamp();
        List<CandleStick> afterSignal = candles.stream()
                .filter(c -> c.getTimestamp().isAfter(signalTime))
                .collect(Collectors.toList());

        if (afterSignal.isEmpty()) {
            // Signal was on the last candle — EOD exit at signal price
            double entry = orb.getTradePlan().getEntry();
            return new BacktestResult(symbol, date, candles, orb,
                    Outcome.EOD_EXIT, signalTime, entry, 0, lotSize);
        }

        // 4. Simulate trade
        return simulate(symbol, date, candles, orb, afterSignal, lotSize);
    }

    // ── Simulation ────────────────────────────────────────────────────────────

    private BacktestResult simulate(String symbol, LocalDate date,
                                    List<CandleStick> candles,
                                    OpeningRangeResult orb,
                                    List<CandleStick> afterSignal,
                                    int lotSize) {
        OpeningRangeResult.TradePlan plan = orb.getTradePlan();
        boolean isBuy  = "BUY".equals(plan.getDirection());
        double  entry  = plan.getEntry();
        double  sl     = plan.getStopLoss();
        double  t1     = plan.getTarget1();
        double  t2     = plan.getTarget2();

        for (CandleStick c : afterSignal) {
            if (isBuy) {
                // SL first (conservative — assume worst intra-bar order)
                if (c.getLow()  <= sl) return outcome(symbol, date, candles, orb, lotSize, Outcome.SL_HIT,  sl,  entry, c);
                if (c.getHigh() >= t2) return outcome(symbol, date, candles, orb, lotSize, Outcome.T2_HIT,  t2,  entry, c);
                if (c.getHigh() >= t1) return outcome(symbol, date, candles, orb, lotSize, Outcome.T1_HIT,  t1,  entry, c);
            } else {
                if (c.getHigh() >= sl) return outcome(symbol, date, candles, orb, lotSize, Outcome.SL_HIT,  sl,  entry, c);
                if (c.getLow()  <= t2) return outcome(symbol, date, candles, orb, lotSize, Outcome.T2_HIT,  t2,  entry, c);
                if (c.getLow()  <= t1) return outcome(symbol, date, candles, orb, lotSize, Outcome.T1_HIT,  t1,  entry, c);
            }
        }

        // No target/SL hit — EOD exit at last candle close
        CandleStick last = afterSignal.get(afterSignal.size() - 1);
        double eodPrice = last.getClose();
        double pnl      = isBuy ? eodPrice - entry : entry - eodPrice;
        return new BacktestResult(symbol, date, candles, orb,
                Outcome.EOD_EXIT, last.getTimestamp(),
                eodPrice, round2(pnl), lotSize);
    }

    private BacktestResult outcome(String symbol, LocalDate date,
                                   List<CandleStick> candles, OpeningRangeResult orb,
                                   int lotSize, Outcome outcome,
                                   double exitPrice, double entry, CandleStick candle) {
        boolean isBuy = "BUY".equals(orb.getTradePlan().getDirection());
        double pnl = isBuy ? exitPrice - entry : entry - exitPrice;
        return new BacktestResult(symbol, date, candles, orb,
                outcome, candle.getTimestamp(),
                exitPrice, round2(pnl), lotSize);
    }

    // ── Data fetching ─────────────────────────────────────────────────────────

    private List<CandleStick> fetchCandles(String symbol, LocalDate date, String toolbarInterval) {
        String yahooInterval  = StockDataService.toYahooInterval(toolbarInterval);
        String upstoxInterval = StockDataService.toUpstoxInterval(toolbarInterval);

        // Try Upstox historical candles
        if (upstoxClient != null) {
            try {
                String json = upstoxClient.fetchHistoricalCandles(symbol, date, date, upstoxInterval);
                List<CandleStick> candles = upstoxParser.parseCandles(symbol, json);
                if (!candles.isEmpty()) {
                    log.info("Backtest: {} candles for {} on {} [{}] via Upstox",
                            candles.size(), symbol, date, upstoxInterval);
                    return candles;
                }
                log.warn("Upstox returned 0 candles for {} on {} — trying Yahoo", symbol, date);
            } catch (IOException e) {
                log.warn("Upstox historical candles failed for {} on {}: {}", symbol, date, e.getMessage());
            }
        }

        // Fallback: Yahoo Finance
        try {
            String json = yahooClient.fetchChartByDate(symbol, yahooInterval, date);
            List<CandleStick> candles = yahooParser.parseChart(symbol, json).candles();
            if (!candles.isEmpty()) {
                log.info("Backtest: {} candles for {} on {} [{}] via Yahoo",
                        candles.size(), symbol, date, yahooInterval);
                return candles;
            }
        } catch (IOException e) {
            log.warn("Yahoo candles failed for {} on {}: {}", symbol, date, e.getMessage());
        }

        log.warn("Backtest: no candles found for {} on {}", symbol, date);
        return List.of();
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
