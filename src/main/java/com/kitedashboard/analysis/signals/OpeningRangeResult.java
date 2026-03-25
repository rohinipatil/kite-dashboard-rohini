package com.kitedashboard.analysis.signals;

import com.kitedashboard.model.CandleStick;
import lombok.Value;

import java.time.LocalDate;
import java.util.List;

/**
 * Result of Opening Range Breakout (ORB) analysis.
 *
 * Opening Range = first 3 five-minute candles after 9:15 AM IST
 *   Candle 1: 9:15 – 9:20
 *   Candle 2: 9:20 – 9:25
 *   Candle 3: 9:25 – 9:30
 *
 * Breakout rules (checked from 9:30 onward, once per day):
 *   Close > orbHigh → BUY  (stop = orbLow,  target = entry + range * 1.5 / 2.0)
 *   Close < orbLow  → SELL (stop = orbHigh, target = entry - range * 1.5 / 2.0)
 */
@Value
public class OpeningRangeResult {

    String symbol;
    LocalDate date;

    // The 3 ORB candles (may be fewer if market just opened)
    List<CandleStick> orbCandles;

    double orbHigh;
    double orbLow;
    double orbRange;         // orbHigh - orbLow

    // Status
    boolean orbComplete;     // true once all 3 candles have formed (time >= 9:30)
    boolean breakoutFired;   // true once a signal has been issued today

    // Signal (null if no breakout yet)
    SignalPoint signal;

    // Trade plan (populated only when signal != null)
    TradePlan tradePlan;

    @Value
    public static class TradePlan {
        double entry;
        double stopLoss;
        double target1;       // 1.5 × risk
        double target2;       // 2.0 × risk
        double risk;          // entry - stopLoss  (absolute)
        double riskPercent;   // risk / entry * 100
        String direction;     // "BUY" or "SELL"
    }

    public boolean hasBuySignal()  { return signal != null && signal.isBuy(); }
    public boolean hasSellSignal() { return signal != null && signal.isSell(); }
    public boolean isWaiting()     { return orbComplete && !breakoutFired; }
}
