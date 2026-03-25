package com.kitedashboard.model;

import lombok.Builder;
import lombok.Value;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

@Value
@Builder
public class IndicatorResult {
    String symbol;
    List<ZonedDateTime> timestamps;
    Map<String, double[]> series;  // key = "SMA_20", "EMA_9", "RSI_14", "MACD", "MACD_SIGNAL", "MACD_HIST", "BB_UPPER", "BB_MID", "BB_LOWER"

    public double[] get(String indicatorName) {
        return series.getOrDefault(indicatorName, new double[0]);
    }

    public boolean has(String indicatorName) {
        return series.containsKey(indicatorName);
    }
}
