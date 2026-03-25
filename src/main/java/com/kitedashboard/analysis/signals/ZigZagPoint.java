package com.kitedashboard.analysis.signals;

import java.time.ZonedDateTime;

/**
 * A single zigzag pivot point — either a swing high or swing low.
 */
public record ZigZagPoint(
        int barIndex,
        ZonedDateTime timestamp,
        double price,
        boolean isHigh          // true = swing high, false = swing low
) {
    public boolean isLow() { return !isHigh; }

    @Override
    public String toString() {
        return String.format("%s @ bar=%d price=%.2f", isHigh ? "SwingHigh" : "SwingLow", barIndex, price);
    }
}
