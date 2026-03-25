package com.kitedashboard.model;

import lombok.Builder;
import lombok.Value;

import java.time.ZonedDateTime;

@Value
@Builder
public class CandleStick implements Comparable<CandleStick> {
    String symbol;
    ZonedDateTime timestamp;
    double open;
    double high;
    double low;
    double close;
    long volume;

    public boolean isBullish() {
        return close >= open;
    }

    public double bodySize() {
        return Math.abs(close - open);
    }

    public double range() {
        return high - low;
    }

    @Override
    public int compareTo(CandleStick other) {
        return this.timestamp.compareTo(other.timestamp);
    }
}
