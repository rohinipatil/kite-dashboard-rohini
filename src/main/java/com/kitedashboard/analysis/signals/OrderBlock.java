package com.kitedashboard.analysis.signals;

import java.time.ZonedDateTime;

/**
 * An Order Block — the last opposing candle before an impulse move
 * that caused a Break of Structure.
 *
 * Bullish OB : last bearish (red) candle before a bullish BOS impulse.
 *              Price returning to this zone = potential buy entry.
 *
 * Bearish OB : last bullish (green) candle before a bearish BOS impulse.
 *              Price returning to this zone = potential sell entry.
 */
public record OrderBlock(
        int barIndex,
        ZonedDateTime timestamp,
        double high,
        double low,
        boolean isBullish,   // true = bullish OB (buy zone), false = bearish OB (sell zone)
        boolean mitigated    // true once price has revisited this zone
) {
    public double midpoint() {
        return (high + low) / 2.0;
    }

    public boolean contains(double price) {
        return price >= low && price <= high;
    }
}
