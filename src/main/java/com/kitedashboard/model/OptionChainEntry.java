package com.kitedashboard.model;

import lombok.Builder;
import lombok.Getter;

/**
 * One row from the Upstox option chain response.
 * Holds instrument keys (needed to fetch candles) and market data for both legs.
 */
@Getter
@Builder
public class OptionChainEntry {

    private final int    strike;

    // Instrument keys — "NSE_FO|35001" style, used to fetch candle data
    private final String callInstrumentKey;
    private final String putInstrumentKey;

    // Market data
    private final double callLtp;
    private final double putLtp;
    private final double callIv;
    private final double putIv;
    private final double callDelta;
    private final double putDelta;
    private final long   callOi;
    private final long   putOi;

    /** Display label for the strike dropdown. */
    @Override
    public String toString() {
        return String.valueOf(strike);
    }
}
