package com.kitedashboard.analysis.signals;

/**
 * Combined result from one signal computation cycle:
 * - MarketBreakResult  (ZigZag / BOS / ChoCh / Order Block signals)
 * - OpeningRangeResult (ORB high/low, breakout signal, trade plan)
 */
public record SignalResult(
        MarketBreakResult marketBreak,
        OpeningRangeResult orb
) {}
