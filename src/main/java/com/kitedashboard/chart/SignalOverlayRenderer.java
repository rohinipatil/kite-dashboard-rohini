package com.kitedashboard.chart;

import com.kitedashboard.analysis.signals.*;
import com.kitedashboard.ui.theme.KiteTheme;
import org.jfree.chart.annotations.*;
import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.renderer.xy.XYLineAndShapeRenderer;
import org.jfree.data.time.Minute;
import org.jfree.data.time.TimeSeries;
import org.jfree.data.time.TimeSeriesCollection;
import org.jfree.data.xy.XYSeries;
import org.jfree.data.xy.XYSeriesCollection;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.GeneralPath;
import java.util.Date;
import java.util.List;

/**
 * Adds Market Break & Order visual overlays onto a JFreeChart XYPlot:
 *
 *  - ZigZag line (grey dashed, connecting swing highs and lows)
 *  - BUY arrows  (green ▲ below the signal bar)
 *  - SELL arrows (red ▼ above the signal bar)
 *  - BOS/ChoCh labels
 *  - Order Block zones (semi-transparent rectangles)
 */
public class SignalOverlayRenderer {

    private static final Color ZIGZAG_COLOR     = new Color(0x78, 0x90, 0xb0, 200);
    private static final Color BUY_COLOR        = new Color(0x00, 0xc8, 0x53, 255);
    private static final Color SELL_COLOR       = new Color(0xff, 0x17, 0x44, 255);
    private static final Color BULL_OB_COLOR    = new Color(0x00, 0xc8, 0x53, 50);
    private static final Color BEAR_OB_COLOR    = new Color(0xff, 0x17, 0x44, 50);
    private static final Color BULL_OB_BORDER   = new Color(0x00, 0xc8, 0x53, 160);
    private static final Color BEAR_OB_BORDER   = new Color(0xff, 0x17, 0x44, 160);
    private static final Color MITIGATED_COLOR  = new Color(0x60, 0x60, 0x60, 30);

    /**
     * Applies all signal overlays to the main candlestick plot.
     *
     * @param plot        the main XYPlot (candlestick pane)
     * @param result      output from MarketBreakOrderAnalyzer
     * @param nextDataset starting dataset index (after OHLC + indicator datasets)
     */
    public void apply(XYPlot plot, MarketBreakResult result, int nextDataset) {
        if (result == null) return;

        // 1. ZigZag line
        if (!result.zigzag().isEmpty()) {
            addZigZagLine(plot, result.zigzag(), nextDataset++);
        }

        // 2. Buy / Sell signal arrows + labels as chart annotations
        addSignalAnnotations(plot, result.signals());

        // 3. Order block zones as annotations
        addOrderBlockAnnotations(plot, result.orderBlocks());
    }

    // ── ZigZag line ────────────────────────────────────────────────────────

    private void addZigZagLine(XYPlot plot, List<ZigZagPoint> zigzag, int datasetIdx) {
        TimeSeries zigzagSeries = new TimeSeries("ZigZag");

        for (ZigZagPoint pt : zigzag) {
            try {
                Minute minute = new Minute(Date.from(pt.timestamp().toInstant()));
                zigzagSeries.addOrUpdate(minute, pt.price());
            } catch (Exception ignored) {}
        }

        TimeSeriesCollection dataset = new TimeSeriesCollection(zigzagSeries);
        plot.setDataset(datasetIdx, dataset);

        XYLineAndShapeRenderer renderer = new XYLineAndShapeRenderer(true, true);
        renderer.setSeriesPaint(0, ZIGZAG_COLOR);
        renderer.setSeriesStroke(0, new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND,
                0, new float[]{4f, 3f}, 0));

        // Small dots at each pivot
        renderer.setSeriesShape(0, new Ellipse2D.Double(-3, -3, 6, 6));
        renderer.setSeriesShapesFilled(0, true);
        renderer.setSeriesShapesVisible(0, true);

        plot.setRenderer(datasetIdx, renderer);
    }

    // ── Signal arrows ──────────────────────────────────────────────────────

    private void addSignalAnnotations(XYPlot plot, List<SignalPoint> signals) {
        for (SignalPoint sig : signals) {
            long epochMs;
            try {
                epochMs = sig.timestamp().toInstant().toEpochMilli();
            } catch (Exception e) {
                continue;
            }

            if (sig.isBuy()) {
                // Green upward triangle BELOW the bar
                XYPointerAnnotation arrow = new XYPointerAnnotation(
                        sig.label(), epochMs, sig.price() * 0.9985, Math.PI / 2);
                arrow.setBaseRadius(18.0);
                arrow.setTipRadius(2.0);
                arrow.setPaint(BUY_COLOR);
                arrow.setArrowPaint(BUY_COLOR);
                arrow.setArrowWidth(6.0);
                arrow.setArrowLength(8.0);
                arrow.setFont(new Font("Segoe UI", Font.BOLD, 9));
                arrow.setTextAnchor(org.jfree.chart.ui.TextAnchor.TOP_CENTER);
                plot.addAnnotation(arrow);

                // Label
                XYTextAnnotation label = new XYTextAnnotation(
                        "▲ " + sig.label(), epochMs, sig.price() * 0.997);
                styleSignalLabel(label, BUY_COLOR);
                plot.addAnnotation(label);

            } else {
                // Red downward triangle ABOVE the bar
                XYPointerAnnotation arrow = new XYPointerAnnotation(
                        sig.label(), epochMs, sig.price() * 1.0015, -Math.PI / 2);
                arrow.setBaseRadius(18.0);
                arrow.setTipRadius(2.0);
                arrow.setPaint(SELL_COLOR);
                arrow.setArrowPaint(SELL_COLOR);
                arrow.setArrowWidth(6.0);
                arrow.setArrowLength(8.0);
                arrow.setFont(new Font("Segoe UI", Font.BOLD, 9));
                plot.addAnnotation(arrow);

                // Label
                XYTextAnnotation label = new XYTextAnnotation(
                        "▼ " + sig.label(), epochMs, sig.price() * 1.003);
                styleSignalLabel(label, SELL_COLOR);
                plot.addAnnotation(label);
            }
        }
    }

    private void styleSignalLabel(XYTextAnnotation label, Color color) {
        label.setFont(new Font("Segoe UI", Font.BOLD, 9));
        label.setPaint(color);
        label.setTextAnchor(org.jfree.chart.ui.TextAnchor.BOTTOM_CENTER);
        label.setBackgroundPaint(new Color(0x1a, 0x1a, 0x2e, 180));
    }

    // ── Order block boxes ──────────────────────────────────────────────────

    private void addOrderBlockAnnotations(XYPlot plot, List<OrderBlock> orderBlocks) {
        for (OrderBlock ob : orderBlocks) {
            long x1, x2;
            try {
                x1 = ob.timestamp().toInstant().toEpochMilli();
                // Extend box 20 bars to the right (approx)
                x2 = x1 + 20L * 5 * 60_000L;
            } catch (Exception e) {
                continue;
            }

            Color fill   = ob.mitigated() ? MITIGATED_COLOR :
                           ob.isBullish() ? BULL_OB_COLOR   : BEAR_OB_COLOR;
            Color border = ob.mitigated() ? new Color(0x60, 0x60, 0x60, 80) :
                           ob.isBullish() ? BULL_OB_BORDER  : BEAR_OB_BORDER;
            float strokeW = ob.mitigated() ? 0.5f : 1.0f;

            XYBoxAnnotation box = new XYBoxAnnotation(
                    x1, ob.low(), x2, ob.high(),
                    new BasicStroke(strokeW), border, fill);
            plot.addAnnotation(box);

            // Label inside the box
            if (!ob.mitigated()) {
                String txt = ob.isBullish() ? "Demand" : "Supply";
                XYTextAnnotation label = new XYTextAnnotation(
                        txt, x1 + (x2 - x1) / 4.0, ob.midpoint());
                label.setFont(new Font("Segoe UI", Font.BOLD, 8));
                label.setPaint(border);
                label.setTextAnchor(org.jfree.chart.ui.TextAnchor.CENTER);
                plot.addAnnotation(label);
            }
        }
    }
}
