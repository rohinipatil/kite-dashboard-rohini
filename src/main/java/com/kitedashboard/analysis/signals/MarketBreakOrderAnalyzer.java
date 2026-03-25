package com.kitedashboard.analysis.signals;

import com.kitedashboard.model.CandleStick;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;

/**
 * Java implementation of the "Market Break & Order" indicator by emrekb.
 *
 * Algorithm overview:
 * ──────────────────
 * 1. ZIGZAG  — find swing highs and lows using a pivot-depth window.
 *              A swing high at bar[i]: bar[i].high is the maximum of all bars
 *              in the range [i-depth .. i+depth].
 *
 * 2. BOS/CHOCH — scan bars after each pivot for a confirmed breakout.
 *              Bullish BOS: close > last_swing_high + confirmation_amount
 *              Bearish BOS: close < last_swing_low  - confirmation_amount
 *              confirmation_amount = (last_swing_high - last_swing_low) * figFactor
 *
 *              The first break AGAINST the prevailing trend = ChoCh (reversal signal).
 *              Subsequent breaks WITH the new trend      = BOS   (continuation signal).
 *
 * 3. ORDER BLOCKS — for each confirmed BOS, find the last candle of the
 *              opposite type immediately before the impulse move began.
 *              Bullish BOS → last bearish candle before the up-move  = bullish OB
 *              Bearish BOS → last bullish candle before the down-move = bearish OB
 *
 * 4. OB MITIGATION — once price revisits an order block zone, mark it mitigated.
 */
@Slf4j
public class MarketBreakOrderAnalyzer {

    public MarketBreakResult analyze(String symbol,
                                     List<CandleStick> candles,
                                     MarketBreakConfig config) {
        if (candles == null || candles.size() < config.getZigzagDepth() * 2 + 2) {
            return empty(symbol);
        }

        int n     = candles.size();
        int depth = config.getZigzagDepth();

        // ── Step 1: Zigzag pivots ──────────────────────────────────────────
        List<ZigZagPoint> zigzag = computeZigZag(candles, depth);
        if (zigzag.size() < 2) return empty(symbol);

        // ── Step 2 + 3: BOS / ChoCh + Order Blocks ────────────────────────
        List<SignalPoint>  signals     = new ArrayList<>();
        List<OrderBlock>   orderBlocks = new ArrayList<>();

        // Trend state: +1 = bullish (last BOS was up), -1 = bearish, 0 = undecided
        int trend = 0;

        // Iterate through consecutive pivot pairs to track structure
        for (int pi = 1; pi < zigzag.size(); pi++) {
            ZigZagPoint prev = zigzag.get(pi - 1);
            ZigZagPoint curr = zigzag.get(pi);

            // Only process high→? or low→? pairs
            // last swing high and last swing low from all pivots up to pi
            double lastSwingHigh = Double.NEGATIVE_INFINITY;
            double lastSwingLow  = Double.POSITIVE_INFINITY;
            int    lastHighBar   = -1;
            int    lastLowBar    = -1;

            for (int k = 0; k < pi; k++) {
                ZigZagPoint z = zigzag.get(k);
                if (z.isHigh() && z.price() > lastSwingHigh) {
                    lastSwingHigh = z.price();
                    lastHighBar   = z.barIndex();
                }
                if (z.isLow() && z.price() < lastSwingLow) {
                    lastSwingLow = z.price();
                    lastLowBar   = z.barIndex();
                }
            }

            if (lastHighBar < 0 || lastLowBar < 0) continue;

            double swingRange   = lastSwingHigh - lastSwingLow;
            if (swingRange <= 0) continue;
            double confirmation = swingRange * config.getFigFactor();

            // Scan bars between this pivot and the next for a BOS confirmation
            int scanStart = curr.barIndex() + 1;
            int scanEnd   = (pi + 1 < zigzag.size())
                    ? zigzag.get(pi + 1).barIndex()
                    : n;

            for (int i = scanStart; i < scanEnd; i++) {
                CandleStick bar = candles.get(i);

                // ── Bullish BOS / ChoCh ──
                if (bar.getClose() > lastSwingHigh + confirmation) {
                    SignalPoint.StructureType stype = (trend <= 0)
                            ? SignalPoint.StructureType.CHOCH   // first up-break in downtrend = ChoCh
                            : SignalPoint.StructureType.BOS;    // continuation up-break = BOS
                    trend = 1;

                    SignalPoint signal = new SignalPoint(
                            i, bar.getTimestamp(), bar.getClose(),
                            SignalPoint.SignalType.BUY, stype,
                            stype == SignalPoint.StructureType.CHOCH ? "ChoCh ↑" : "BOS ↑");
                    signals.add(signal);

                    // Bullish Order Block: last bearish candle before the up-impulse
                    OrderBlock ob = findBullishOrderBlock(candles, lastHighBar, i);
                    if (ob != null) orderBlocks.add(ob);

                    break; // one BOS per pivot segment
                }

                // ── Bearish BOS / ChoCh ──
                if (bar.getClose() < lastSwingLow - confirmation) {
                    SignalPoint.StructureType stype = (trend >= 0)
                            ? SignalPoint.StructureType.CHOCH   // first down-break in uptrend = ChoCh
                            : SignalPoint.StructureType.BOS;    // continuation down-break = BOS
                    trend = -1;

                    SignalPoint signal = new SignalPoint(
                            i, bar.getTimestamp(), bar.getClose(),
                            SignalPoint.SignalType.SELL, stype,
                            stype == SignalPoint.StructureType.CHOCH ? "ChoCh ↓" : "BOS ↓");
                    signals.add(signal);

                    // Bearish Order Block: last bullish candle before the down-impulse
                    OrderBlock ob = findBearishOrderBlock(candles, lastLowBar, i);
                    if (ob != null) orderBlocks.add(ob);

                    break;
                }
            }
        }

        // ── Step 4: Mark mitigated order blocks ───────────────────────────
        List<OrderBlock> processedOBs = mitigateOrderBlocks(orderBlocks, candles);

        SignalPoint latest = signals.isEmpty() ? null : signals.get(signals.size() - 1);

        log.debug("{}: {} zigzag pivots, {} signals, {} OBs",
                symbol, zigzag.size(), signals.size(), processedOBs.size());

        return new MarketBreakResult(symbol, zigzag, signals, processedOBs, latest);
    }

    // ── Zigzag: pivot-depth method ─────────────────────────────────────────

    private List<ZigZagPoint> computeZigZag(List<CandleStick> candles, int depth) {
        int n = candles.size();
        List<ZigZagPoint> raw = new ArrayList<>();

        for (int i = depth; i < n - depth; i++) {
            double barHigh = candles.get(i).getHigh();
            double barLow  = candles.get(i).getLow();

            boolean isSwingHigh = true;
            boolean isSwingLow  = true;

            for (int j = i - depth; j <= i + depth; j++) {
                if (j == i) continue;
                if (candles.get(j).getHigh() >= barHigh) isSwingHigh = false;
                if (candles.get(j).getLow()  <= barLow)  isSwingLow  = false;
                if (!isSwingHigh && !isSwingLow) break;
            }

            if (isSwingHigh) {
                raw.add(new ZigZagPoint(i, candles.get(i).getTimestamp(), barHigh, true));
            }
            if (isSwingLow) {
                raw.add(new ZigZagPoint(i, candles.get(i).getTimestamp(), barLow, false));
            }
        }

        // Sort by bar index and remove consecutive same-type duplicates
        // (keep only the more extreme one when two highs or two lows are adjacent)
        raw.sort((a, b) -> Integer.compare(a.barIndex(), b.barIndex()));
        return deduplicateZigZag(raw);
    }

    /**
     * Ensures the zigzag alternates strictly HIGH → LOW → HIGH → LOW.
     * When two consecutive highs appear, keep the higher one.
     * When two consecutive lows appear, keep the lower one.
     */
    private List<ZigZagPoint> deduplicateZigZag(List<ZigZagPoint> raw) {
        List<ZigZagPoint> result = new ArrayList<>();
        for (ZigZagPoint pt : raw) {
            if (result.isEmpty()) {
                result.add(pt);
                continue;
            }
            ZigZagPoint last = result.get(result.size() - 1);
            if (last.isHigh() == pt.isHigh()) {
                // Same type — keep the more extreme
                if (pt.isHigh() && pt.price() > last.price()) {
                    result.set(result.size() - 1, pt);
                } else if (pt.isLow() && pt.price() < last.price()) {
                    result.set(result.size() - 1, pt);
                }
            } else {
                result.add(pt);
            }
        }
        return result;
    }

    // ── Order block detection ──────────────────────────────────────────────

    /**
     * Finds the last bearish (red) candle before the bullish impulse that
     * caused a break above the swing high. This is the bullish order block.
     */
    private OrderBlock findBullishOrderBlock(List<CandleStick> candles,
                                              int swingHighBar, int bosBar) {
        // Scan backwards from the BOS bar to find the last bearish candle
        for (int i = bosBar - 1; i > Math.max(0, swingHighBar - 1); i--) {
            CandleStick c = candles.get(i);
            if (c.getClose() < c.getOpen()) { // bearish candle
                return new OrderBlock(i, c.getTimestamp(),
                        c.getOpen(), c.getClose(), // OB body: open (top) to close (bottom) for bearish candle
                        true, false);
            }
        }
        return null;
    }

    /**
     * Finds the last bullish (green) candle before the bearish impulse that
     * caused a break below the swing low. This is the bearish order block.
     */
    private OrderBlock findBearishOrderBlock(List<CandleStick> candles,
                                              int swingLowBar, int bosBar) {
        for (int i = bosBar - 1; i > Math.max(0, swingLowBar - 1); i--) {
            CandleStick c = candles.get(i);
            if (c.getClose() > c.getOpen()) { // bullish candle
                return new OrderBlock(i, c.getTimestamp(),
                        c.getClose(), c.getOpen(), // OB body: close (top) to open (bottom) for bullish candle
                        false, false);
            }
        }
        return null;
    }

    /**
     * Mark order blocks as mitigated once price has traded through them.
     * A bullish OB is mitigated when a later candle's low passes below the OB low.
     * A bearish OB is mitigated when a later candle's high passes above the OB high.
     */
    private List<OrderBlock> mitigateOrderBlocks(List<OrderBlock> obs,
                                                  List<CandleStick> candles) {
        List<OrderBlock> result = new ArrayList<>();
        for (OrderBlock ob : obs) {
            boolean mitigated = false;
            for (int i = ob.barIndex() + 1; i < candles.size(); i++) {
                CandleStick c = candles.get(i);
                if (ob.isBullish() && c.getLow() < ob.low()) { mitigated = true; break; }
                if (!ob.isBullish() && c.getHigh() > ob.high()) { mitigated = true; break; }
            }
            result.add(new OrderBlock(ob.barIndex(), ob.timestamp(),
                    ob.high(), ob.low(), ob.isBullish(), mitigated));
        }
        return result;
    }

    private MarketBreakResult empty(String symbol) {
        return new MarketBreakResult(symbol, List.of(), List.of(), List.of(), null);
    }
}
