package com.kitedashboard.model;

import com.kitedashboard.analysis.signals.OpeningRangeResult;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Result of running the ORB strategy on a specific historical date.
 */
public class BacktestResult {

    public enum Outcome {
        NO_DATA,       // No candles found for the date
        NO_SIGNAL,     // ORB formed but no breakout fired
        SL_HIT,        // Stop-loss was reached
        T1_HIT,        // First target was reached
        T2_HIT,        // Second target was reached
        EOD_EXIT       // Position held until close
    }

    public final String            symbol;
    public final LocalDate         date;
    public final List<CandleStick> candles;
    public final OpeningRangeResult orb;       // null when outcome is NO_DATA or NO_SIGNAL

    public final Outcome      outcome;
    public final ZonedDateTime outcomeTime;    // when outcome was reached (null for NO_DATA/NO_SIGNAL)
    public final double        exitPrice;
    public final double        pnlPerShare;
    public final int           lotSize;

    public BacktestResult(String symbol, LocalDate date,
                          List<CandleStick> candles, OpeningRangeResult orb,
                          Outcome outcome, ZonedDateTime outcomeTime,
                          double exitPrice, double pnlPerShare, int lotSize) {
        this.symbol      = symbol;
        this.date        = date;
        this.candles     = candles;
        this.orb         = orb;
        this.outcome     = outcome;
        this.outcomeTime = outcomeTime;
        this.exitPrice   = exitPrice;
        this.pnlPerShare = pnlPerShare;
        this.lotSize     = lotSize;
    }

    public double pnlPerLot() {
        return Math.round(pnlPerShare * lotSize * 100.0) / 100.0;
    }

    public boolean isProfit() { return pnlPerShare > 0; }

    public String outcomeTimeStr() {
        if (outcomeTime == null) return "—";
        return outcomeTime.format(DateTimeFormatter.ofPattern("h:mm a"));
    }

    public String pnlSign() { return pnlPerShare >= 0 ? "+" : ""; }
}
