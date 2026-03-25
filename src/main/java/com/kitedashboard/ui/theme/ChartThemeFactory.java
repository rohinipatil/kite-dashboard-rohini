package com.kitedashboard.ui.theme;

import org.jfree.chart.JFreeChart;
import org.jfree.chart.axis.DateAxis;
import org.jfree.chart.axis.NumberAxis;
import org.jfree.chart.plot.CombinedDomainXYPlot;
import org.jfree.chart.plot.XYPlot;

import java.awt.*;

public final class ChartThemeFactory {

    private ChartThemeFactory() {}

    public static void applyDarkTheme(JFreeChart chart) {
        chart.setBackgroundPaint(KiteTheme.PANEL_BG);
        chart.getLegend().setBackgroundPaint(KiteTheme.PANEL_BG);
        chart.getLegend().setItemPaint(KiteTheme.TEXT_SECONDARY);
        chart.getLegend().setFrame(new org.jfree.chart.block.BlockBorder(KiteTheme.BORDER));

        if (chart.getPlot() instanceof CombinedDomainXYPlot combined) {
            stylePlot(combined);
            for (Object subplot : combined.getSubplots()) {
                if (subplot instanceof XYPlot xy) {
                    stylePlot(xy);
                    styleAxes(xy);
                }
            }
        } else if (chart.getPlot() instanceof XYPlot xy) {
            stylePlot(xy);
            styleAxes(xy);
        }
    }

    private static void stylePlot(org.jfree.chart.plot.Plot plot) {
        plot.setBackgroundPaint(KiteTheme.PANEL_BG);
        plot.setOutlinePaint(KiteTheme.BORDER);
        if (plot instanceof XYPlot xy) {
            xy.setDomainGridlinePaint(KiteTheme.BORDER);
            xy.setRangeGridlinePaint(KiteTheme.BORDER);
            xy.setDomainGridlineStroke(new BasicStroke(0.5f));
            xy.setRangeGridlineStroke(new BasicStroke(0.5f));
            xy.setDomainCrosshairPaint(KiteTheme.ACCENT_BLUE);
            xy.setRangeCrosshairPaint(KiteTheme.ACCENT_BLUE);
        }
    }

    private static void styleAxes(XYPlot xy) {
        if (xy.getDomainAxis() instanceof DateAxis dateAxis) {
            dateAxis.setTickLabelPaint(KiteTheme.TEXT_SECONDARY);
            dateAxis.setLabelPaint(KiteTheme.TEXT_SECONDARY);
            dateAxis.setAxisLinePaint(KiteTheme.BORDER);
            dateAxis.setTickMarkPaint(KiteTheme.BORDER);
        }
        if (xy.getRangeAxis() instanceof NumberAxis numAxis) {
            numAxis.setTickLabelPaint(KiteTheme.TEXT_SECONDARY);
            numAxis.setLabelPaint(KiteTheme.TEXT_SECONDARY);
            numAxis.setAxisLinePaint(KiteTheme.BORDER);
            numAxis.setTickMarkPaint(KiteTheme.BORDER);
            numAxis.setAutoRangeIncludesZero(false);
        }
    }
}
