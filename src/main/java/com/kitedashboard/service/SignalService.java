package com.kitedashboard.service;

import com.kitedashboard.analysis.signals.MarketBreakConfig;
import com.kitedashboard.analysis.signals.MarketBreakOrderAnalyzer;
import com.kitedashboard.analysis.signals.MarketBreakResult;
import com.kitedashboard.analysis.signals.OpeningRangeAnalyzer;
import com.kitedashboard.analysis.signals.OpeningRangeResult;
import com.kitedashboard.analysis.signals.SignalResult;
import com.kitedashboard.cache.CandleCache;
import com.kitedashboard.model.CandleStick;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@RequiredArgsConstructor
public class SignalService {

    private final MarketBreakOrderAnalyzer analyzer;
    private final OpeningRangeAnalyzer     orbAnalyzer;
    private final CandleCache              candleCache;

    // Per-symbol config — defaults to fig=0.273, showZigZag=true
    private final Map<String, MarketBreakConfig> configMap = new ConcurrentHashMap<>();

    public SignalResult compute(String symbol) {
        List<CandleStick> candles = candleCache.get(symbol);
        if (candles.isEmpty()) {
            log.warn("No candles for signal computation: {}", symbol);
            MarketBreakResult emptyMb = new MarketBreakResult(symbol, List.of(), List.of(), List.of(), null);
            OpeningRangeResult emptyOrb = orbAnalyzer.analyze(symbol, List.of());
            return new SignalResult(emptyMb, emptyOrb);
        }
        MarketBreakConfig config = configMap.getOrDefault(symbol, MarketBreakConfig.defaults());
        MarketBreakResult mb  = analyzer.analyze(symbol, candles, config);
        OpeningRangeResult orb = orbAnalyzer.analyze(symbol, candles);
        return new SignalResult(mb, orb);
    }

    /** Computes signals directly on the supplied candles without touching the cache. */
    public SignalResult compute(String symbol, List<CandleStick> candles) {
        if (candles.isEmpty()) {
            MarketBreakResult emptyMb = new MarketBreakResult(symbol, List.of(), List.of(), List.of(), null);
            OpeningRangeResult emptyOrb = orbAnalyzer.analyze(symbol, List.of());
            return new SignalResult(emptyMb, emptyOrb);
        }
        MarketBreakConfig config = configMap.getOrDefault(symbol, MarketBreakConfig.defaults());
        MarketBreakResult mb  = analyzer.analyze(symbol, candles, config);
        OpeningRangeResult orb = orbAnalyzer.analyze(symbol, candles);
        return new SignalResult(mb, orb);
    }

    public void setConfig(String symbol, MarketBreakConfig config) {
        configMap.put(symbol, config);
    }

    public MarketBreakConfig getConfig(String symbol) {
        return configMap.getOrDefault(symbol, MarketBreakConfig.defaults());
    }
}
