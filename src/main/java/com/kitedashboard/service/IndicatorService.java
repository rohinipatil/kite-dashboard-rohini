package com.kitedashboard.service;

import com.kitedashboard.analysis.IndicatorConfig;
import com.kitedashboard.analysis.TechnicalAnalysisEngine;
import com.kitedashboard.cache.CandleCache;
import com.kitedashboard.model.CandleStick;
import com.kitedashboard.model.IndicatorResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ta4j.core.BarSeries;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@RequiredArgsConstructor
public class IndicatorService {

    private final TechnicalAnalysisEngine engine;
    private final CandleCache candleCache;
    // Per-symbol indicator config; defaults to IndicatorConfig.defaults()
    private final Map<String, IndicatorConfig> configMap = new ConcurrentHashMap<>();

    public IndicatorResult compute(String symbol) {
        List<CandleStick> candles = candleCache.get(symbol);
        if (candles.isEmpty()) {
            log.warn("No candles in cache for {} — skipping indicator computation", symbol);
            return IndicatorResult.builder()
                    .symbol(symbol)
                    .timestamps(List.of())
                    .series(Map.of())
                    .build();
        }

        IndicatorConfig config = configMap.getOrDefault(symbol, IndicatorConfig.defaults());
        BarSeries series = engine.buildSeries(symbol, candles);
        return engine.compute(symbol, series, config);
    }

    public void setConfig(String symbol, IndicatorConfig config) {
        configMap.put(symbol, config);
    }

    public IndicatorConfig getConfig(String symbol) {
        return configMap.getOrDefault(symbol, IndicatorConfig.defaults());
    }
}
