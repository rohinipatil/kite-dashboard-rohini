package com.kitedashboard.cache;

import com.kitedashboard.model.CandleStick;
import lombok.extern.slf4j.Slf4j;

import java.util.*;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

@Slf4j
public class CandleCache {

    private final int maxSize;
    private final Map<String, ArrayDeque<CandleStick>> cache = new HashMap<>();
    private final ReadWriteLock lock = new ReentrantReadWriteLock();

    public CandleCache(int maxSize) {
        this.maxSize = maxSize;
    }

    public void put(String symbol, List<CandleStick> candles) {
        lock.writeLock().lock();
        try {
            ArrayDeque<CandleStick> deque = new ArrayDeque<>(candles.size());
            // Sort chronologically
            List<CandleStick> sorted = new ArrayList<>(candles);
            Collections.sort(sorted);
            for (CandleStick c : sorted) {
                deque.addLast(c);
            }
            // Trim to maxSize
            while (deque.size() > maxSize) {
                deque.pollFirst();
            }
            cache.put(symbol, deque);
            log.debug("Cached {} candles for {}", deque.size(), symbol);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Adds or updates the latest candle (intra-candle tick support).
     * If the tail candle has the same minute-period as the new candle, it is replaced.
     * Otherwise the new candle is appended.
     */
    public void addOrUpdate(String symbol, CandleStick candle) {
        lock.writeLock().lock();
        try {
            ArrayDeque<CandleStick> deque = cache.computeIfAbsent(symbol, k -> new ArrayDeque<>());
            if (!deque.isEmpty()) {
                CandleStick tail = deque.peekLast();
                // Same minute => update tail
                if (tail.getTimestamp().truncatedTo(java.time.temporal.ChronoUnit.MINUTES)
                        .equals(candle.getTimestamp().truncatedTo(java.time.temporal.ChronoUnit.MINUTES))) {
                    deque.pollLast();
                }
            }
            deque.addLast(candle);
            while (deque.size() > maxSize) {
                deque.pollFirst();
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    public List<CandleStick> get(String symbol) {
        lock.readLock().lock();
        try {
            ArrayDeque<CandleStick> deque = cache.get(symbol);
            if (deque == null) return Collections.emptyList();
            return new ArrayList<>(deque);
        } finally {
            lock.readLock().unlock();
        }
    }

    public boolean contains(String symbol) {
        lock.readLock().lock();
        try {
            return cache.containsKey(symbol) && !cache.get(symbol).isEmpty();
        } finally {
            lock.readLock().unlock();
        }
    }

    public void clear(String symbol) {
        lock.writeLock().lock();
        try {
            cache.remove(symbol);
        } finally {
            lock.writeLock().unlock();
        }
    }
}
