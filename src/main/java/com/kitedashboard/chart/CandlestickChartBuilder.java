package com.kitedashboard.chart;

import com.kitedashboard.analysis.signals.MarketBreakResult;
import com.kitedashboard.analysis.signals.OpeningRangeResult;
import com.kitedashboard.model.CandleStick;
import com.kitedashboard.model.IndicatorResult;
import com.kitedashboard.ui.theme.ChartThemeFactory;
import com.kitedashboard.ui.theme.KiteTheme;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.axis.DateAxis;
import org.jfree.chart.axis.NumberAxis;
import org.jfree.chart.plot.CombinedDomainXYPlot;
import org.jfree.chart.plot.PlotOrientation;
import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.renderer.xy.CandlestickRenderer;
import org.jfree.chart.renderer.xy.XYBarRenderer;
import org.jfree.chart.renderer.xy.XYLineAndShapeRenderer;
import org.jfree.data.time.Minute;
import org.jfree.data.time.TimeSeries;
import org.jfree.data.time.TimeSeriesCollection;
import org.jfree.data.xy.DefaultHighLowDataset;
import org.jfree.data.xy.OHLCDataset;

import java.awt.*;
import java.util.Date;
import java.util.List;

public class CandlestickChartBuilder {

    private final SignalOverlayRenderer signalRenderer = new SignalOverlayRenderer();
    private final ORBOverlayRenderer    orbRenderer    = new ORBOverlayRenderer();

    /**
     * Builds a full JFreeChart with:
     * - Main candlestick pane
     * - Volume pane below
     * - Optional indicator overlays (SMA, EMA, Bollinger)
     * - Optional sub-panes (RSI, MACD)
     */
    public JFreeChart build(String symbol, List<CandleStick> candles,
                            IndicatorResult indicators, MarketBreakResult signals,
                            OpeningRangeResult orb) {
        DateAxis dateAxis = new DateAxis("Time");
        dateAxis.setTickLabelFont(KiteTheme.FONT_SMALL);
        dateAxis.setTickLabelPaint(KiteTheme.TEXT_SECONDARY);

        // --- Main Candlestick Plot ---
        OHLCDataset ohlcDataset = buildOHLCDataset(symbol, candles);
        XYPlot mainPlot = buildMainPlot(ohlcDataset, dateAxis, indicators);

        // --- Volume Plot ---
        XYPlot volumePlot = buildVolumePlot(candles, dateAxis);

        // Combine
        CombinedDomainXYPlot combined = new CombinedDomainXYPlot(dateAxis);
        combined.setGap(5.0);
        combined.add(mainPlot, 4);      // 4:1 weight ratio main vs volume
        combined.add(volumePlot, 1);

        // RSI sub-pane
        if (indicators != null && indicators.has("RSI_14")) {
            XYPlot rsiPlot = buildRSIPlot(indicators, dateAxis);
            combined.add(rsiPlot, 1);
        }

        // MACD sub-pane
        if (indicators != null && indicators.has("MACD")) {
            XYPlot macdPlot = buildMACDPlot(indicators, dateAxis);
            combined.add(macdPlot, 1);
        }

        // --- Signal overlays (ZigZag, BOS/ChoCh arrows, Order Blocks) ---
        if (signals != null) {
            int nextDataset = 10; // safe offset after indicator datasets (1-9)
            signalRenderer.apply(mainPlot, signals, nextDataset);
        }

        // --- ORB overlay (zone, high/low lines, trade plan levels) ---
        if (orb != null) {
            orbRenderer.apply(mainPlot, orb);
        }

        combined.setOrientation(PlotOrientation.VERTICAL);
        combined.setBackgroundPaint(KiteTheme.PANEL_BG);

        JFreeChart chart = new JFreeChart(symbol, JFreeChart.DEFAULT_TITLE_FONT, combined, true);
        chart.getTitle().setPaint(KiteTheme.TEXT_PRIMARY);
        chart.getTitle().setFont(KiteTheme.FONT_MEDIUM);
        ChartThemeFactory.applyDarkTheme(chart);

        return chart;
    }

    private XYPlot buildMainPlot(OHLCDataset ohlcDataset, DateAxis dateAxis, IndicatorResult indicators) {
        NumberAxis priceAxis = new NumberAxis("Price");
        priceAxis.setAutoRangeIncludesZero(false);

        CandlestickRenderer candleRenderer = new CandlestickRenderer();
        candleRenderer.setUpPaint(KiteTheme.BULLISH);
        candleRenderer.setDownPaint(KiteTheme.BEARISH);
        candleRenderer.setUseOutlinePaint(false);
        candleRenderer.setAutoWidthGap(1.0);

        XYPlot mainPlot = new XYPlot(ohlcDataset, dateAxis, priceAxis, candleRenderer);

        // Add indicator overlays
        if (indicators != null) {
            int datasetIdx = 1;
            if (indicators.has("SMA_20")) {
                addLineOverlay(mainPlot, datasetIdx++, indicators, "SMA_20",
                        "SMA 20", KiteTheme.SMA_COLOR, 1.5f);
            }
            if (indicators.has("EMA_9")) {
                addLineOverlay(mainPlot, datasetIdx++, indicators, "EMA_9",
                        "EMA 9", KiteTheme.EMA_COLOR, 1.5f);
            }
            if (indicators.has("BB_UPPER")) {
                addBollingerOverlay(mainPlot, datasetIdx++, indicators);
            }
        }

        return mainPlot;
    }

    private XYPlot buildVolumePlot(List<CandleStick> candles, DateAxis dateAxis) {
        TimeSeries volSeries = new TimeSeries("Volume");
        for (CandleStick c : candles) {
            try {
                Minute minute = new Minute(Date.from(c.getTimestamp().toInstant()));
                volSeries.addOrUpdate(minute, c.getVolume());
            } catch (Exception ignored) {}
        }
        TimeSeriesCollection volDataset = new TimeSeriesCollection(volSeries);

        NumberAxis volAxis = new NumberAxis("Volume");
        volAxis.setAutoRangeIncludesZero(true);

        XYBarRenderer barRenderer = new XYBarRenderer(0.2);
        barRenderer.setShadowVisible(false);
        barRenderer.setSeriesPaint(0, KiteTheme.ACCENT_BLUE.darker());

        return new XYPlot(volDataset, dateAxis, volAxis, barRenderer);
    }

    private XYPlot buildRSIPlot(IndicatorResult indicators, DateAxis dateAxis) {
        double[] rsiVals = indicators.get("RSI_14");
        List<java.time.ZonedDateTime> timestamps = indicators.getTimestamps();

        TimeSeries rsiSeries = new TimeSeries("RSI(14)");
        for (int i = 0; i < Math.min(rsiVals.length, timestamps.size()); i++) {
            if (!Double.isNaN(rsiVals[i])) {
                try {
                    Minute minute = new Minute(Date.from(timestamps.get(i).toInstant()));
                    rsiSeries.addOrUpdate(minute, rsiVals[i]);
                } catch (Exception ignored) {}
            }
        }

        TimeSeriesCollection rsiDataset = new TimeSeriesCollection(rsiSeries);
        NumberAxis rsiAxis = new NumberAxis("RSI");
        rsiAxis.setRange(0, 100);

        XYLineAndShapeRenderer rsiRenderer = new XYLineAndShapeRenderer(true, false);
        rsiRenderer.setSeriesPaint(0, KiteTheme.RSI_COLOR);
        rsiRenderer.setSeriesStroke(0, new BasicStroke(1.5f));

        XYPlot rsiPlot = new XYPlot(rsiDataset, dateAxis, rsiAxis, rsiRenderer);
        // Overbought / oversold lines via annotations
        rsiPlot.addRangeMarker(new org.jfree.chart.plot.ValueMarker(70,
                new Color(255, 100, 100, 80), new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL, 0, new float[]{3, 3}, 0)));
        rsiPlot.addRangeMarker(new org.jfree.chart.plot.ValueMarker(30,
                new Color(100, 255, 100, 80), new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL, 0, new float[]{3, 3}, 0)));

        return rsiPlot;
    }

    private XYPlot buildMACDPlot(IndicatorResult indicators, DateAxis dateAxis) {
        double[] macdVals = indicators.get("MACD");
        double[] signalVals = indicators.get("MACD_SIGNAL");
        double[] histVals = indicators.get("MACD_HIST");
        List<java.time.ZonedDateTime> timestamps = indicators.getTimestamps();

        TimeSeries macdSeries = new TimeSeries("MACD");
        TimeSeries signalSeries = new TimeSeries("Signal");
        TimeSeries histSeries = new TimeSeries("Histogram");

        for (int i = 0; i < Math.min(macdVals.length, timestamps.size()); i++) {
            try {
                Minute minute = new Minute(Date.from(timestamps.get(i).toInstant()));
                if (!Double.isNaN(macdVals[i])) macdSeries.addOrUpdate(minute, macdVals[i]);
                if (!Double.isNaN(signalVals[i])) signalSeries.addOrUpdate(minute, signalVals[i]);
                if (!Double.isNaN(histVals[i])) histSeries.addOrUpdate(minute, histVals[i]);
            } catch (Exception ignored) {}
        }

        TimeSeriesCollection macdDataset = new TimeSeriesCollection();
        macdDataset.addSeries(macdSeries);
        macdDataset.addSeries(signalSeries);
        macdDataset.addSeries(histSeries);

        NumberAxis macdAxis = new NumberAxis("MACD");
        macdAxis.setAutoRangeIncludesZero(true);

        XYLineAndShapeRenderer macdRenderer = new XYLineAndShapeRenderer(true, false);
        macdRenderer.setSeriesPaint(0, KiteTheme.MACD_COLOR);
        macdRenderer.setSeriesPaint(1, KiteTheme.MACD_SIGNAL_COLOR);
        macdRenderer.setSeriesPaint(2, KiteTheme.ACCENT_PURPLE);
        macdRenderer.setSeriesStroke(0, new BasicStroke(1.5f));
        macdRenderer.setSeriesStroke(1, new BasicStroke(1.5f));
        macdRenderer.setSeriesStroke(2, new BasicStroke(1.0f));

        return new XYPlot(macdDataset, dateAxis, macdAxis, macdRenderer);
    }

    private void addLineOverlay(XYPlot plot, int datasetIdx, IndicatorResult indicators,
                                 String key, String seriesName, Color color, float strokeWidth) {
        double[] vals = indicators.get(key);
        List<java.time.ZonedDateTime> timestamps = indicators.getTimestamps();

        TimeSeries series = new TimeSeries(seriesName);
        for (int i = 0; i < Math.min(vals.length, timestamps.size()); i++) {
            if (!Double.isNaN(vals[i])) {
                try {
                    Minute minute = new Minute(Date.from(timestamps.get(i).toInstant()));
                    series.addOrUpdate(minute, vals[i]);
                } catch (Exception ignored) {}
            }
        }

        TimeSeriesCollection dataset = new TimeSeriesCollection(series);
        plot.setDataset(datasetIdx, dataset);

        XYLineAndShapeRenderer renderer = new XYLineAndShapeRenderer(true, false);
        renderer.setSeriesPaint(0, color);
        renderer.setSeriesStroke(0, new BasicStroke(strokeWidth));
        plot.setRenderer(datasetIdx, renderer);
    }

    private void addBollingerOverlay(XYPlot plot, int datasetIdx, IndicatorResult indicators) {
        double[] upper = indicators.get("BB_UPPER");
        double[] mid = indicators.get("BB_MID");
        double[] lower = indicators.get("BB_LOWER");
        List<java.time.ZonedDateTime> timestamps = indicators.getTimestamps();

        TimeSeries upSeries = new TimeSeries("BB Upper");
        TimeSeries midSeries = new TimeSeries("BB Mid");
        TimeSeries lowSeries = new TimeSeries("BB Lower");

        for (int i = 0; i < Math.min(upper.length, timestamps.size()); i++) {
            try {
                Minute minute = new Minute(Date.from(timestamps.get(i).toInstant()));
                if (!Double.isNaN(upper[i])) upSeries.addOrUpdate(minute, upper[i]);
                if (!Double.isNaN(mid[i])) midSeries.addOrUpdate(minute, mid[i]);
                if (!Double.isNaN(lower[i])) lowSeries.addOrUpdate(minute, lower[i]);
            } catch (Exception ignored) {}
        }

        TimeSeriesCollection bbDataset = new TimeSeriesCollection();
        bbDataset.addSeries(upSeries);
        bbDataset.addSeries(midSeries);
        bbDataset.addSeries(lowSeries);

        plot.setDataset(datasetIdx, bbDataset);

        XYLineAndShapeRenderer bbRenderer = new XYLineAndShapeRenderer(true, false);
        bbRenderer.setSeriesPaint(0, KiteTheme.BB_UPPER_COLOR);
        bbRenderer.setSeriesPaint(1, KiteTheme.BB_MID_COLOR);
        bbRenderer.setSeriesPaint(2, KiteTheme.BB_LOWER_COLOR);
        BasicStroke dashed = new BasicStroke(1.0f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL,
                0, new float[]{4, 2}, 0);
        bbRenderer.setSeriesStroke(0, dashed);
        bbRenderer.setSeriesStroke(1, new BasicStroke(1.0f));
        bbRenderer.setSeriesStroke(2, dashed);
        plot.setRenderer(datasetIdx, bbRenderer);
    }

    private OHLCDataset buildOHLCDataset(String symbol, List<CandleStick> candles) {
        int size = candles.size();
        Date[] dates = new Date[size];
        double[] opens = new double[size];
        double[] highs = new double[size];
        double[] lows = new double[size];
        double[] closes = new double[size];
        double[] volumes = new double[size];

        for (int i = 0; i < size; i++) {
            CandleStick c = candles.get(i);
            dates[i] = Date.from(c.getTimestamp().toInstant());
            opens[i] = c.getOpen();
            highs[i] = c.getHigh();
            lows[i] = c.getLow();
            closes[i] = c.getClose();
            volumes[i] = c.getVolume();
        }

        return new DefaultHighLowDataset(symbol, dates, highs, lows, opens, closes, volumes);
    }
}
