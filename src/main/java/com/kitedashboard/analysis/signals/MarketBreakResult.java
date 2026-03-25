package com.kitedashboard.analysis.signals;

import java.util.List;

/**
 * Full output of the Market Break & Order analysis for one symbol.
 */
public record MarketBreakResult(
        String symbol,
        List<ZigZagPoint>  zigzag,         // ordered oldest → newest
        List<SignalPoint>  signals,         // all BOS/ChoCh buy+sell signals
        List<OrderBlock>   orderBlocks,     // active (unmitigated) order blocks
        SignalPoint        latestSignal     // most recent signal (may be null)
) {
    public List<SignalPoint> buySignals() {
        return signals.stream()
                .filter(SignalPoint::isBuy)
                .toList();
    }

    public List<SignalPoint> sellSignals() {
        return signals.stream()
                .filter(SignalPoint::isSell)
                .toList();
    }

    public List<OrderBlock> bullishOrderBlocks() {
        return orderBlocks.stream().filter(OrderBlock::isBullish).toList();
    }

    public List<OrderBlock> bearishOrderBlocks() {
        return orderBlocks.stream().filter(o -> !o.isBullish()).toList();
    }
}
