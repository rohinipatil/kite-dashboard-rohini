package com.kitedashboard.event;

@FunctionalInterface
public interface StockUpdateListener {
    void onUpdate(StockUpdateEvent event);
}
