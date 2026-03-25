package com.kitedashboard.chart;

import com.kitedashboard.analysis.signals.OpeningRangeResult;
import com.kitedashboard.ui.theme.KiteTheme;
import org.jfree.chart.annotations.*;
import org.jfree.chart.plot.ValueMarker;
import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.ui.TextAnchor;

import java.awt.*;
import java.util.Date;

/**
 * Renders Opening Range Breakout visuals on the main candlestick plot:
 *
 *  ┌──────────────────────────────────────────────────────────┐
 *  │                                      ← ORB High (dashed) │
 *  │ ░░ORB ZONE░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░  │
 *  │                                      ← ORB Low  (dashed) │
 *  └──────────────────────────────────────────────────────────┘
 *
 *  - ORB candles: subtle highlight box over the first 3 candles
 *  - ORB High/Low: full-width horizontal dashed lines
 *  - Breakout bar: coloured vertical marker + "ORB ↑" / "ORB ↓" label
 *  - Target lines: T1 and T2 dotted lines
 *  - Stop loss line: red dotted line
 */
public class ORBOverlayRenderer {

    private static final Color ORB_ZONE_FILL  = new Color(0x90, 0xa4, 0xae, 30);
    private static final Color ORB_HIGH_COLOR = new Color(0x80, 0xcb, 0xc4, 220);
    private static final Color ORB_LOW_COLOR  = new Color(0xef, 0x9a, 0x9a, 220);
    private static final Color TARGET_COLOR   = new Color(0x00, 0xc8, 0x53, 180);
    private static final Color SL_COLOR       = new Color(0xff, 0x17, 0x44, 180);
    private static final Color WAITING_COLOR  = new Color(0xff, 0xd5, 0x40, 180);

    private static final BasicStroke DASHED = new BasicStroke(1.2f,
            BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL,
            0, new float[]{5f, 3f}, 0);
    private static final BasicStroke DOTTED = new BasicStroke(1.0f,
            BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL,
            0, new float[]{2f, 2f}, 0);

    public void apply(XYPlot plot, OpeningRangeResult orb) {
        if (orb == null || orb.getOrbCandles().isEmpty()) return;
        if (orb.getOrbHigh() == 0) return;

        long orbStartMs = orb.getOrbCandles().get(0).getTimestamp().toInstant().toEpochMilli();
        long orbEndMs   = orb.getOrbCandles().get(orb.getOrbCandles().size() - 1)
                .getTimestamp().toInstant().toEpochMilli() + 5 * 60_000L;

        // ── 1. Shade the ORB zone (box over first 3 candles) ─────────────
        XYBoxAnnotation orbZone = new XYBoxAnnotation(
                orbStartMs, orb.getOrbLow(), orbEndMs, orb.getOrbHigh(),
                new BasicStroke(0.5f), new Color(0x90, 0xa4, 0xae, 60), ORB_ZONE_FILL);
        plot.addAnnotation(orbZone);

        // ── 2. ORB High line (full width) ─────────────────────────────────
        ValueMarker highMarker = new ValueMarker(orb.getOrbHigh(), ORB_HIGH_COLOR, DASHED);
        highMarker.setLabel("ORB High  " + String.format("%.2f", orb.getOrbHigh()));
        highMarker.setLabelFont(new Font("Segoe UI", Font.BOLD, 10));
        highMarker.setLabelPaint(ORB_HIGH_COLOR);
        highMarker.setLabelAnchor(org.jfree.chart.ui.RectangleAnchor.TOP_RIGHT);
        highMarker.setLabelTextAnchor(TextAnchor.BOTTOM_RIGHT);
        plot.addRangeMarker(highMarker);

        // ── 3. ORB Low line (full width) ──────────────────────────────────
        ValueMarker lowMarker = new ValueMarker(orb.getOrbLow(), ORB_LOW_COLOR, DASHED);
        lowMarker.setLabel("ORB Low  " + String.format("%.2f", orb.getOrbLow()));
        lowMarker.setLabelFont(new Font("Segoe UI", Font.BOLD, 10));
        lowMarker.setLabelPaint(ORB_LOW_COLOR);
        lowMarker.setLabelAnchor(org.jfree.chart.ui.RectangleAnchor.BOTTOM_RIGHT);
        lowMarker.setLabelTextAnchor(TextAnchor.TOP_RIGHT);
        plot.addRangeMarker(lowMarker);

        // ── 4. "Watching..." label if ORB complete but no breakout ────────
        if (orb.isWaiting()) {
            XYTextAnnotation watching = new XYTextAnnotation(
                    "⏳ Watching for breakout...",
                    orbEndMs + 2 * 60_000L,
                    (orb.getOrbHigh() + orb.getOrbLow()) / 2.0);
            watching.setFont(new Font("Segoe UI", Font.BOLD, 10));
            watching.setPaint(WAITING_COLOR);
            watching.setTextAnchor(TextAnchor.CENTER_LEFT);
            plot.addAnnotation(watching);
        }

        // ── 5. Trade plan lines if signal fired ──────────────────────────
        if (orb.getTradePlan() != null) {
            OpeningRangeResult.TradePlan plan = orb.getTradePlan();
            boolean isBuy = "BUY".equals(plan.getDirection());

            // Entry arrow at breakout bar
            if (orb.getSignal() != null) {
                long sigMs = orb.getSignal().timestamp().toInstant().toEpochMilli();
                double sigPrice = orb.getSignal().price();
                XYPointerAnnotation entry = new XYPointerAnnotation(
                        isBuy ? "▲ ORB BUY" : "▼ ORB SELL",
                        sigMs,
                        isBuy ? sigPrice * 0.998 : sigPrice * 1.002,
                        isBuy ? Math.PI / 2 : -Math.PI / 2);
                entry.setPaint(isBuy ? KiteTheme.BULLISH : KiteTheme.BEARISH);
                entry.setArrowPaint(isBuy ? KiteTheme.BULLISH : KiteTheme.BEARISH);
                entry.setFont(new Font("Segoe UI", Font.BOLD, 10));
                entry.setArrowWidth(6);
                entry.setArrowLength(10);
                entry.setBaseRadius(20);
                entry.setTipRadius(2);
                plot.addAnnotation(entry);
            }

            // Stop Loss line
            ValueMarker slMarker = new ValueMarker(plan.getStopLoss(), SL_COLOR, DOTTED);
            slMarker.setLabel("SL  " + String.format("%.2f", plan.getStopLoss()));
            slMarker.setLabelFont(new Font("Segoe UI", Font.PLAIN, 9));
            slMarker.setLabelPaint(SL_COLOR);
            slMarker.setLabelAnchor(org.jfree.chart.ui.RectangleAnchor.LEFT);
            slMarker.setLabelTextAnchor(TextAnchor.CENTER_LEFT);
            plot.addRangeMarker(slMarker);

            // T1 line
            ValueMarker t1Marker = new ValueMarker(plan.getTarget1(), TARGET_COLOR, DOTTED);
            t1Marker.setLabel("T1  " + String.format("%.2f", plan.getTarget1()));
            t1Marker.setLabelFont(new Font("Segoe UI", Font.PLAIN, 9));
            t1Marker.setLabelPaint(TARGET_COLOR);
            t1Marker.setLabelAnchor(org.jfree.chart.ui.RectangleAnchor.LEFT);
            t1Marker.setLabelTextAnchor(TextAnchor.CENTER_LEFT);
            plot.addRangeMarker(t1Marker);

            // T2 line
            ValueMarker t2Marker = new ValueMarker(plan.getTarget2(), TARGET_COLOR, DOTTED);
            t2Marker.setLabel("T2  " + String.format("%.2f", plan.getTarget2()));
            t2Marker.setLabelFont(new Font("Segoe UI", Font.PLAIN, 9));
            t2Marker.setLabelPaint(TARGET_COLOR);
            t2Marker.setLabelAnchor(org.jfree.chart.ui.RectangleAnchor.LEFT);
            t2Marker.setLabelTextAnchor(TextAnchor.CENTER_LEFT);
            plot.addRangeMarker(t2Marker);
        }
    }
}
