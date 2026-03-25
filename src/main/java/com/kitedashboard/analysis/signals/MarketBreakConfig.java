package com.kitedashboard.analysis.signals;

import lombok.Getter;

/**
 * Configuration for the Market Break & Order indicator (emrekb).
 *
 * figFactor  : Breakout confirmation multiplier. The closing price must exceed
 *              the broken pivot by at least (swing_range * figFactor) to confirm
 *              a real Break of Structure vs a false break.
 *              Default: 0.273 (as specified)
 *
 * zigzagDepth: Number of bars to look left AND right when detecting a swing
 *              high/low pivot. Higher = fewer but stronger pivots.
 *              Default: 5
 *
 * showZigZag : Whether to draw the zigzag line on the chart.
 *              Default: true (as specified)
 */
@Getter
public class MarketBreakConfig {

    private final double figFactor;
    private final int zigzagDepth;
    private final boolean showZigZag;

    private MarketBreakConfig(Builder b) {
        this.figFactor   = b.figFactor;
        this.zigzagDepth = b.zigzagDepth;
        this.showZigZag  = b.showZigZag;
    }

    /** Exact settings requested: figFactor=0.273, showZigZag=true */
    public static MarketBreakConfig defaults() {
        return new Builder().build();
    }

    public static class Builder {
        private double  figFactor   = 0.273;
        private int     zigzagDepth = 5;
        private boolean showZigZag  = true;

        public Builder figFactor(double v)   { this.figFactor   = v; return this; }
        public Builder zigzagDepth(int v)    { this.zigzagDepth = v; return this; }
        public Builder showZigZag(boolean v) { this.showZigZag  = v; return this; }
        public MarketBreakConfig build()     { return new MarketBreakConfig(this); }
    }
}
