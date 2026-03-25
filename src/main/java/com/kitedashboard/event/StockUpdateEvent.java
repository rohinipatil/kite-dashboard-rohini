package com.kitedashboard.event;

import com.kitedashboard.model.CandleStick;
import com.kitedashboard.model.StockQuote;
import lombok.Value;

@Value
public class StockUpdateEvent {
    String symbol;
    StockQuote quote;
    CandleStick newCandle;   // non-null only when a new candle period closes
    boolean isTick;          // true = intra-candle synthetic tick

    public static StockUpdateEvent tick(String symbol, StockQuote quote) {
        return new StockUpdateEvent(symbol, quote, null, true);
    }

    public static StockUpdateEvent newCandle(String symbol, StockQuote quote, CandleStick candle) {
        return new StockUpdateEvent(symbol, quote, candle, false);
    }
}
