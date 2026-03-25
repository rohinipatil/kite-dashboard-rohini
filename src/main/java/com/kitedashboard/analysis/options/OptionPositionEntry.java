package com.kitedashboard.analysis.options;

import com.kitedashboard.analysis.signals.OpeningRangeResult;

import java.time.LocalDate;

/**
 * A single ORB option position — underlying trade plan + option leg.
 *
 * P&L tracking:
 *   Live option premium is estimated using:
 *     currentPremium ≈ entryPremium + delta × (currentUnderlying − entryUnderlying)
 *
 * Option targets (derived from underlying plan):
 *   optT1 = entryPremium + delta × (underlying T1 − entry)
 *   optT2 = entryPremium + delta × (underlying T2 − entry)
 *
 * Option SL: 50% of premium paid (standard option buying stop).
 */
public final class OptionPositionEntry {

    // ── Underlying context ─────────────────────────────────────────────────
    public final String     symbol;
    public final boolean    isBuy;
    public final double     entryUnderlying;
    public final double     slUnderlying;
    public final double     t1Underlying;
    public final double     t2Underlying;
    public final double     orbHigh;
    public final double     orbLow;
    public final double     orbRange;

    // ── Option leg ─────────────────────────────────────────────────────────
    public final OptionSuggestion.OptionType optType;    // CE or PE
    public final int    atmStrike;
    public final int    strikeInterval;
    public final double delta;          // ATM delta (≈ 0.50)
    public final double entryPremium;   // premium fetched at signal time (0 = unavailable)
    public final int    lotSize;
    public final LocalDate expiry;

    // ── Derived option levels ──────────────────────────────────────────────
    public final double optT1;          // option price if underlying reaches T1
    public final double optT2;          // option price if underlying reaches T2
    public final double optSL;          // stop at 50% of premium

    // ── Signal metadata ────────────────────────────────────────────────────
    public final String signalTime;     // "HH:mm" formatted
    public final long   signalEpochMs;

    public OptionPositionEntry(String symbol,
                               OpeningRangeResult orb,
                               double entryPremium,
                               String signalTime) {
        OpeningRangeResult.TradePlan plan = orb.getTradePlan();

        this.symbol           = symbol;
        this.isBuy            = "BUY".equals(plan.getDirection());
        this.entryUnderlying  = plan.getEntry();
        this.slUnderlying     = plan.getStopLoss();
        this.t1Underlying     = plan.getTarget1();
        this.t2Underlying     = plan.getTarget2();
        this.orbHigh          = orb.getOrbHigh();
        this.orbLow           = orb.getOrbLow();
        this.orbRange         = orb.getOrbRange();
        this.signalTime       = signalTime;
        this.signalEpochMs    = orb.getSignal().timestamp().toInstant().toEpochMilli();

        StrikeCalculator calc  = new StrikeCalculator();
        this.strikeInterval    = calc.getStrikeInterval(symbol, entryUnderlying);
        this.atmStrike         = calc.roundToNearest(entryUnderlying, strikeInterval);
        this.expiry            = calc.nearestMonthlyExpiry();
        this.optType           = isBuy ? OptionSuggestion.OptionType.CE
                                       : OptionSuggestion.OptionType.PE;
        this.delta             = 0.50;  // ATM delta
        this.lotSize           = NseLotSize.get(symbol);
        this.entryPremium      = entryPremium;

        // Derived option levels
        double riskUnderlying = isBuy
                ? (t1Underlying - entryUnderlying) / 1.5   // = 1R
                : (entryUnderlying - t1Underlying) / 1.5;

        this.optT1 = entryPremium > 0
                ? round2(entryPremium + delta * (t1Underlying - entryUnderlying) * (isBuy ? 1 : -1))
                : 0;
        this.optT2 = entryPremium > 0
                ? round2(entryPremium + delta * (t2Underlying - entryUnderlying) * (isBuy ? 1 : -1))
                : 0;
        this.optSL = entryPremium > 0
                ? round2(entryPremium * 0.50)   // 50% of premium
                : 0;
    }

    /** Estimated current option premium given current underlying price. */
    public double estimatedPremium(double currentUnderlying) {
        if (entryPremium <= 0) return 0;
        double move = isBuy
                ? (currentUnderlying - entryUnderlying)
                : (entryUnderlying  - currentUnderlying);
        return Math.max(0.05, round2(entryPremium + delta * move));
    }

    /** Per-lot P&L (1 lot). */
    public double pnlPerLot(double currentUnderlying) {
        double current = estimatedPremium(currentUnderlying);
        return round2((current - entryPremium) * lotSize);
    }

    public double pnlPct(double currentUnderlying) {
        if (entryPremium <= 0) return 0;
        double current = estimatedPremium(currentUnderlying);
        return round2((current - entryPremium) / entryPremium * 100);
    }

    public String optionLabel() {
        return atmStrike + " " + optType.name();
    }

    public String expiryStr() {
        return expiry.format(java.time.format.DateTimeFormatter.ofPattern("dd-MMM-yy"));
    }

    /** Status based on current underlying price vs option levels. */
    public String status(double cmp) {
        if (!com.kitedashboard.util.DateTimeUtil.isMarketOpen(
                java.time.ZonedDateTime.now(com.kitedashboard.util.DateTimeUtil.IST))) {
            return "EOD Exit";
        }
        double est = estimatedPremium(cmp);
        if (entryPremium > 0) {
            if (isBuy) {
                if (cmp >= t2Underlying)  return "T2 Hit ✓";
                if (cmp >= t1Underlying)  return "T1 Hit ✓";
                if (est <= optSL)         return "SL Hit ✗";
            } else {
                if (cmp <= t2Underlying)  return "T2 Hit ✓";
                if (cmp <= t1Underlying)  return "T1 Hit ✓";
                if (est <= optSL)         return "SL Hit ✗";
            }
        }
        return "Active";
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
