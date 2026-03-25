package com.kitedashboard.service;

import com.kitedashboard.model.CandleStick;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Generates synthetic OHLCV candles for demo/offline mode when Yahoo Finance
 * returns no data (e.g., market closed or network unavailable).
 */
public class DemoDataGenerator {

    private static final Random RANDOM = new Random(42);
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    public static List<CandleStick> generate(String symbol, int count) {
        List<CandleStick> candles = new ArrayList<>(count);
        // Start at 9:15 AM IST (NSE market open)
        ZonedDateTime start = ZonedDateTime.now(IST)
                .withHour(9).withMinute(15).withSecond(0).withNano(0);

        double price = seedPrice(symbol);

        for (int i = 0; i < count; i++) {
            ZonedDateTime ts = start.plusMinutes(i * 5L);  // 5-min candles
            double open = price;
            double close = open * (1 + (RANDOM.nextDouble() * 0.02 - 0.01));
            double high = Math.max(open, close) * (1 + RANDOM.nextDouble() * 0.005);
            double low  = Math.min(open, close) * (1 - RANDOM.nextDouble() * 0.005);
            long volume = (long) (50_000 + RANDOM.nextInt(500_000));

            candles.add(CandleStick.builder()
                    .symbol(symbol)
                    .timestamp(ts)
                    .open(round2(open))
                    .high(round2(high))
                    .low(round2(low))
                    .close(round2(close))
                    .volume(volume)
                    .build());

            price = close;
        }

        return candles;
    }

    private static double seedPrice(String symbol) {
        String base = symbol.replace(".NS", "").replace(".BO", "").toUpperCase();
        return switch (base) {
            case "RELIANCE"    -> 2850.0;
            case "TCS"         -> 4100.0;
            case "INFY"        -> 1780.0;
            case "HDFCBANK"    -> 1650.0;
            case "WIPRO"       -> 520.0;
            case "ICICIBANK"   -> 1200.0;
            case "SBIN"        -> 780.0;
            case "BHARTIARTL"  -> 1550.0;
            case "HINDUNILVR"  -> 2600.0;
            case "ITC"         -> 470.0;
            case "AXISBANK"    -> 1100.0;
            case "KOTAKBANK"   -> 1900.0;
            default            -> 500.0 + (base.chars().sum() % 2000);
        };
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
