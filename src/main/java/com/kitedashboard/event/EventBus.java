package com.kitedashboard.event;

import lombok.extern.slf4j.Slf4j;

import java.util.concurrent.CopyOnWriteArrayList;

@Slf4j
public class EventBus {

    private final CopyOnWriteArrayList<StockUpdateListener> listeners = new CopyOnWriteArrayList<>();

    public void subscribe(StockUpdateListener listener) {
        listeners.add(listener);
    }

    public void unsubscribe(StockUpdateListener listener) {
        listeners.remove(listener);
    }

    public void publish(StockUpdateEvent event) {
        for (StockUpdateListener listener : listeners) {
            try {
                listener.onUpdate(event);
            } catch (Exception e) {
                log.error("Listener threw exception for event symbol={}", event.getSymbol(), e);
            }
        }
    }
}
