package com.kitedashboard.model;

import lombok.Builder;
import lombok.Value;

import java.time.ZonedDateTime;

@Value
@Builder
public class StockQuote {
    String symbol;
    double price;
    double open;
    double high;
    double low;
    double previousClose;
    long volume;
    ZonedDateTime timestamp;

    public double change() {
        return price - previousClose;
    }

    public double changePercent() {
        if (previousClose == 0) return 0;
        return (change() / previousClose) * 100.0;
    }

    public boolean isUp() {
        return price >= previousClose;
    }
}
