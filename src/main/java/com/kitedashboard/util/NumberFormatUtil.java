package com.kitedashboard.util;

import java.text.NumberFormat;
import java.util.Locale;

public final class NumberFormatUtil {

    private static final NumberFormat PRICE_FORMAT = NumberFormat.getNumberInstance(new Locale("en", "IN"));
    private static final NumberFormat VOLUME_FORMAT = NumberFormat.getNumberInstance(new Locale("en", "IN"));

    static {
        PRICE_FORMAT.setMinimumFractionDigits(2);
        PRICE_FORMAT.setMaximumFractionDigits(2);
        VOLUME_FORMAT.setGroupingUsed(true);
    }

    private NumberFormatUtil() {}

    public static String formatPrice(double price) {
        return "₹" + PRICE_FORMAT.format(price);
    }

    public static String formatChange(double change) {
        String sign = change >= 0 ? "+" : "";
        return sign + PRICE_FORMAT.format(change);
    }

    public static String formatChangePercent(double pct) {
        String sign = pct >= 0 ? "+" : "";
        return sign + String.format("%.2f%%", pct);
    }

    public static String formatVolume(long volume) {
        if (volume >= 10_000_000) {
            return String.format("%.2f Cr", volume / 10_000_000.0);
        } else if (volume >= 100_000) {
            return String.format("%.2f L", volume / 100_000.0);
        } else if (volume >= 1_000) {
            return String.format("%.1fK", volume / 1_000.0);
        }
        return VOLUME_FORMAT.format(volume);
    }

    public static String formatIndicatorValue(double value) {
        return String.format("%.2f", value);
    }
}
