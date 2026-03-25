package com.kitedashboard.analysis.options;

import com.kitedashboard.analysis.signals.SignalPoint;
import lombok.extern.slf4j.Slf4j;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Calculates NSE option strike suggestions from a Market Break signal.
 *
 * Strike interval rules (NSE F&O):
 *   Indices  : NIFTY=50, BANKNIFTY=100, FINNIFTY=50, MIDCPNIFTY=25
 *   Stocks   : price-band based (see getStockStrikeInterval)
 *
 * Suggestion logic:
 *   BUY  signal → CE options: ATM, 1-OTM (higher), 2-OTM (higher)
 *   SELL signal → PE options: ATM, 1-OTM (lower),  2-OTM (lower)
 *
 *   ChoCh (reversal) → recommend ATM for stronger delta
 *   BOS   (continuation) → 1-OTM is fine, momentum already established
 */
@Slf4j
public class StrikeCalculator {

    private static final Map<String, Integer> INDEX_INTERVALS = Map.of(
            "NIFTY",      50,
            "BANKNIFTY",  100,
            "FINNIFTY",   50,
            "MIDCPNIFTY", 25,
            "SENSEX",     100
    );

    private static final DateTimeFormatter EXPIRY_FMT =
            DateTimeFormatter.ofPattern("ddMMMyyyy").withLocale(java.util.Locale.ENGLISH);

    public OptionSuggestion suggest(SignalPoint signal, String symbol, double ltp) {
        boolean isBuy = signal.isBuy();
        OptionSuggestion.OptionType optType = isBuy
                ? OptionSuggestion.OptionType.CE
                : OptionSuggestion.OptionType.PE;

        int interval    = getStrikeInterval(symbol, ltp);
        int atmStrike   = roundToNearest(ltp, interval);
        LocalDate expiry = nearestMonthlyExpiry();

        List<OptionSuggestion.StrikeLevel> levels = new ArrayList<>();

        // ATM
        levels.add(level("ATM", atmStrike, 0.50, "Conservative",
                buildTradingSymbol(symbol, expiry, atmStrike, optType)));

        // 1-OTM
        int otm1 = isBuy ? atmStrike + interval : atmStrike - interval;
        levels.add(level("1 OTM", otm1, isBuy ? 0.35 : 0.35, "Moderate",
                buildTradingSymbol(symbol, expiry, otm1, optType)));

        // 2-OTM
        int otm2 = isBuy ? atmStrike + 2 * interval : atmStrike - 2 * interval;
        levels.add(level("2 OTM", otm2, isBuy ? 0.22 : 0.22, "Aggressive",
                buildTradingSymbol(symbol, expiry, otm2, optType)));

        // For ChoCh (reversal), prepend an ITM option for stronger delta
        if (signal.structureType() == SignalPoint.StructureType.CHOCH) {
            int itm = isBuy ? atmStrike - interval : atmStrike + interval;
            levels.add(0, level("1 ITM (ChoCh)", itm, isBuy ? 0.65 : 0.65, "High Delta",
                    buildTradingSymbol(symbol, expiry, itm, optType)));
        }

        return new OptionSuggestion(symbol, signal, ltp, optType,
                interval, levels, expiry);
    }

    // ── Strike interval ───────────────────────────────────────────────────

    public int getStrikeInterval(String symbol, double price) {
        String base = symbol.replace(".NS", "").replace(".BO", "").toUpperCase();

        if (INDEX_INTERVALS.containsKey(base)) {
            return INDEX_INTERVALS.get(base);
        }

        // NSE stock F&O strike intervals by price band
        if (price < 250)       return 5;
        if (price < 500)       return 10;
        if (price < 1000)      return 20;
        if (price < 2500)      return 50;
        return 100;
    }

    // ── ATM rounding ──────────────────────────────────────────────────────

    public int roundToNearest(double price, int interval) {
        return (int) (Math.round(price / interval) * interval);
    }

    // ── Nearest monthly expiry (last Thursday of current/next month) ──────

    public LocalDate nearestMonthlyExpiry() {
        LocalDate today  = LocalDate.now();
        LocalDate expiry = lastThursdayOfMonth(today.getYear(), today.getMonth());

        // If today is past this month's expiry, use next month's
        if (!today.isBefore(expiry)) {
            Month next = today.getMonth().plus(1);
            int year   = next == Month.JANUARY ? today.getYear() + 1 : today.getYear();
            expiry = lastThursdayOfMonth(year, next);
        }
        return expiry;
    }

    private LocalDate lastThursdayOfMonth(int year, Month month) {
        LocalDate lastDay = LocalDate.of(year, month, month.length(java.time.Year.isLeap(year)));
        while (lastDay.getDayOfWeek() != DayOfWeek.THURSDAY) {
            lastDay = lastDay.minusDays(1);
        }
        return lastDay;
    }

    // ── Trading symbol format (NSE F&O) ───────────────────────────────────
    // Format: SYMBOL + DDMMMYYYY + STRIKE + CE/PE  e.g. RELIANCE29MAY20252950CE

    private String buildTradingSymbol(String symbol, LocalDate expiry,
                                       int strike, OptionSuggestion.OptionType type) {
        String base   = symbol.replace(".NS", "").replace(".BO", "").toUpperCase();
        String expStr = expiry.format(EXPIRY_FMT).toUpperCase();
        return base + expStr + strike + type.name();
    }

    private OptionSuggestion.StrikeLevel level(String label, int strike,
                                                double delta, String risk,
                                                String tradingSymbol) {
        return new OptionSuggestion.StrikeLevel(label, strike, delta, risk, tradingSymbol);
    }
}
