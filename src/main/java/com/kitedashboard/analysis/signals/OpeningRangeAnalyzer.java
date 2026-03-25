package com.kitedashboard.analysis.signals;

import com.kitedashboard.model.CandleStick;
import com.kitedashboard.util.DateTimeUtil;
import lombok.extern.slf4j.Slf4j;

import java.time.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Opening Range Breakout (ORB) analyzer.
 *
 * Algorithm:
 * 1. Collect the first 3 five-minute candles of today's session (9:15–9:30 IST).
 * 2. ORB High = max high of these 3 candles.
 *    ORB Low  = min low  of these 3 candles.
 * 3. After 9:30, scan subsequent candles for a confirmed breakout:
 *    - Close > ORB High → BUY
 *    - Close < ORB Low  → SELL
 * 4. Fire at most ONE signal per day (first breakout wins).
 * 5. Build a TradePlan with entry, SL, T1 (1.5R), T2 (2R).
 */
@Slf4j
public class OpeningRangeAnalyzer {

    // Market open: 9:15 IST
    private static final int OPEN_HOUR   = 9;
    private static final int OPEN_MIN    = 15;
    // ORB ends after the 3rd 5-min candle: 9:30 IST
    private static final int ORB_END_MIN = 30;
    // Number of 5-min candles in the opening range
    private static final int ORB_CANDLES = 3;

    public OpeningRangeResult analyze(String symbol, List<CandleStick> candles) {
        LocalDate today = LocalDate.now(DateTimeUtil.IST);
        return analyzeForDate(symbol, candles, today);
    }

    public OpeningRangeResult analyzeForDate(String symbol,
                                              List<CandleStick> candles,
                                              LocalDate date) {
        // ── Step 1: Filter today's candles ───────────────────────────────
        List<CandleStick> todayCandles = new ArrayList<>();
        for (CandleStick c : candles) {
            LocalDate cDate = c.getTimestamp().withZoneSameInstant(DateTimeUtil.IST).toLocalDate();
            if (cDate.equals(date)) todayCandles.add(c);
        }

        if (todayCandles.isEmpty()) {
            log.debug("{}: no candles for {} — using last available session", symbol, date);
            // Fall back to last available trading day's candles
            todayCandles = lastSessionCandles(candles);
            if (!todayCandles.isEmpty()) {
                date = todayCandles.get(0).getTimestamp()
                        .withZoneSameInstant(DateTimeUtil.IST).toLocalDate();
            }
        }

        if (todayCandles.isEmpty()) {
            return noData(symbol, date);
        }

        // ── Step 2: Extract ORB candles (9:15–9:30) ──────────────────────
        List<CandleStick> orbCandles = new ArrayList<>();
        for (CandleStick c : todayCandles) {
            ZonedDateTime ist = c.getTimestamp().withZoneSameInstant(DateTimeUtil.IST);
            int h = ist.getHour(), m = ist.getMinute();
            boolean afterOpen  = (h == OPEN_HOUR && m >= OPEN_MIN) || h > OPEN_HOUR;
            boolean beforeOrbEnd = (h == OPEN_HOUR && m < ORB_END_MIN) ||
                                   (h == OPEN_HOUR && m == OPEN_MIN);
            // Candles at 9:15, 9:20, 9:25 belong to the ORB window
            if (afterOpen && (h < OPEN_HOUR || m < ORB_END_MIN) && orbCandles.size() < ORB_CANDLES) {
                orbCandles.add(c);
            }
        }

        // Simpler: grab first ORB_CANDLES candles that start at or after 9:15
        if (orbCandles.isEmpty()) {
            for (CandleStick c : todayCandles) {
                if (orbCandles.size() >= ORB_CANDLES) break;
                ZonedDateTime ist = c.getTimestamp().withZoneSameInstant(DateTimeUtil.IST);
                if (ist.getHour() > OPEN_HOUR || (ist.getHour() == OPEN_HOUR && ist.getMinute() >= OPEN_MIN)) {
                    orbCandles.add(c);
                }
            }
        }

        if (orbCandles.isEmpty()) return noData(symbol, date);

        // ── Step 3: Calculate ORB high/low ───────────────────────────────
        double orbHigh = orbCandles.stream().mapToDouble(CandleStick::getHigh).max().orElse(0);
        double orbLow  = orbCandles.stream().mapToDouble(CandleStick::getLow).min().orElse(0);
        double orbRange = orbHigh - orbLow;

        boolean orbComplete = orbCandles.size() >= ORB_CANDLES;

        if (!orbComplete) {
            log.debug("{}: ORB not complete yet ({}/3 candles)", symbol, orbCandles.size());
            return new OpeningRangeResult(symbol, date, orbCandles,
                    orbHigh, orbLow, orbRange, false, false, null, null);
        }

        log.debug("{}: ORB complete — High={}, Low={}, Range={}", symbol, orbHigh, orbLow, orbRange);

        // ── Step 4: Scan for breakout after ORB ──────────────────────────
        // Candles after the ORB window
        int orbLastIndex = todayCandles.indexOf(orbCandles.get(orbCandles.size() - 1));
        List<CandleStick> postOrb = (orbLastIndex >= 0 && orbLastIndex + 1 < todayCandles.size())
                ? todayCandles.subList(orbLastIndex + 1, todayCandles.size())
                : List.of();

        for (CandleStick bar : postOrb) {
            // BUY breakout
            if (bar.getClose() > orbHigh) {
                double entry = bar.getClose();
                double sl    = orbLow;
                double risk  = entry - sl;
                OpeningRangeResult.TradePlan plan = new OpeningRangeResult.TradePlan(
                        entry, sl,
                        round2(entry + risk * 1.5),
                        round2(entry + risk * 2.0),
                        round2(risk),
                        round2(risk / entry * 100),
                        "BUY");

                SignalPoint sig = new SignalPoint(
                        todayCandles.indexOf(bar),
                        bar.getTimestamp(),
                        bar.getClose(),
                        SignalPoint.SignalType.BUY,
                        SignalPoint.StructureType.BOS,
                        "ORB ↑");

                log.info("{}: ORB BUY signal @ {} | SL={} T1={} T2={}",
                        symbol, entry, sl, plan.getTarget1(), plan.getTarget2());

                return new OpeningRangeResult(symbol, date, orbCandles,
                        orbHigh, orbLow, orbRange, true, true, sig, plan);
            }

            // SELL breakout
            if (bar.getClose() < orbLow) {
                double entry = bar.getClose();
                double sl    = orbHigh;
                double risk  = sl - entry;
                OpeningRangeResult.TradePlan plan = new OpeningRangeResult.TradePlan(
                        entry, sl,
                        round2(entry - risk * 1.5),
                        round2(entry - risk * 2.0),
                        round2(risk),
                        round2(risk / entry * 100),
                        "SELL");

                SignalPoint sig = new SignalPoint(
                        todayCandles.indexOf(bar),
                        bar.getTimestamp(),
                        bar.getClose(),
                        SignalPoint.SignalType.SELL,
                        SignalPoint.StructureType.BOS,
                        "ORB ↓");

                log.info("{}: ORB SELL signal @ {} | SL={} T1={} T2={}",
                        symbol, entry, sl, plan.getTarget1(), plan.getTarget2());

                return new OpeningRangeResult(symbol, date, orbCandles,
                        orbHigh, orbLow, orbRange, true, true, sig, plan);
            }
        }

        // ORB complete but no breakout yet — waiting
        log.debug("{}: ORB complete, waiting for breakout (inside range)", symbol);
        return new OpeningRangeResult(symbol, date, orbCandles,
                orbHigh, orbLow, orbRange, true, false, null, null);
    }

    /**
     * Finds candles from the last available trading session
     * (used as fallback when market is closed / weekend).
     */
    private List<CandleStick> lastSessionCandles(List<CandleStick> all) {
        if (all.isEmpty()) return List.of();
        LocalDate lastDate = all.stream()
                .map(c -> c.getTimestamp().withZoneSameInstant(DateTimeUtil.IST).toLocalDate())
                .max(LocalDate::compareTo).orElseThrow();
        List<CandleStick> result = new ArrayList<>();
        for (CandleStick c : all) {
            if (c.getTimestamp().withZoneSameInstant(DateTimeUtil.IST)
                    .toLocalDate().equals(lastDate)) {
                result.add(c);
            }
        }
        return result;
    }

    private OpeningRangeResult noData(String symbol, LocalDate date) {
        return new OpeningRangeResult(symbol, date, List.of(),
                0, 0, 0, false, false, null, null);
    }

    private double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
