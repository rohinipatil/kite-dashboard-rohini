package com.kitedashboard.analysis.options;

import com.kitedashboard.analysis.signals.SignalPoint;
import lombok.Value;

import java.time.LocalDate;
import java.util.List;

/**
 * Option strike suggestions generated from a buy/sell signal.
 */
@Value
public class OptionSuggestion {

    String symbol;                  // underlying, e.g. "RELIANCE.NS"
    SignalPoint signal;             // the triggering signal
    double underlyingPrice;         // LTP at the time of signal
    OptionType optionType;          // CE for buy, PE for sell
    int strikeInterval;             // NSE strike interval for this stock
    List<StrikeLevel> strikes;      // ATM, 1-OTM, 2-OTM suggestions
    LocalDate expiryDate;           // nearest monthly expiry (last Thursday)

    public enum OptionType { CE, PE }

    @Value
    public static class StrikeLevel {
        String label;       // "ATM", "1 OTM", "2 OTM"
        int strike;
        double approxDelta; // rough delta estimate
        String riskProfile; // "Conservative", "Moderate", "Aggressive"
        String tradingSymbol; // e.g. "RELIANCE25APR2950CE"
    }

    public boolean isBuy()  { return optionType == OptionType.CE; }
    public boolean isSell() { return optionType == OptionType.PE; }

    public StrikeLevel atmStrike() {
        return strikes.stream()
                .filter(s -> s.getLabel().equals("ATM"))
                .findFirst().orElse(strikes.get(0));
    }
}
