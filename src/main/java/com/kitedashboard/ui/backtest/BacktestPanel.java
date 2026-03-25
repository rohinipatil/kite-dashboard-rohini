package com.kitedashboard.ui.backtest;

import com.kitedashboard.analysis.signals.OpeningRangeResult;
import com.kitedashboard.chart.CandlestickChartBuilder;
import com.kitedashboard.model.BacktestResult;
import com.kitedashboard.service.BacktestService;
import com.kitedashboard.ui.theme.KiteTheme;
import com.kitedashboard.util.NumberFormatUtil;
import lombok.extern.slf4j.Slf4j;
import org.jfree.chart.ChartPanel;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.plot.ValueMarker;
import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.plot.CombinedDomainXYPlot;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

/**
 * "Backtest" tab — runs the ORB strategy on a selected historical date.
 *
 * Layout:
 *   TOP    : symbol label + date spinner + Run button
 *   CENTER : JFreeChart of that day's candles with ORB overlay + outcome marker
 *   BOTTOM : results grid (ORB levels, signal, outcome, P&L)
 */
@Slf4j
public class BacktestPanel extends JPanel {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final BacktestService          service;
    private final CandlestickChartBuilder  chartBuilder = new CandlestickChartBuilder();

    private String     currentSymbol   = "";
    private String     currentInterval = "5min";
    private LocalDate  lastRunDate     = null;   // non-null when a result is currently displayed
    private ChartPanel chartHolder;

    // ── Header controls ───────────────────────────────────────────────────────
    private final JLabel         symbolLabel  = new JLabel("—");
    private final JSpinner       dateSpinner;
    private final JButton        runBtn       = createBtn("▶  Run Backtest", KiteTheme.ACCENT_BLUE);
    private final JLabel         statusLabel  = new JLabel("Select a date and click Run Backtest");

    // ── Results labels ────────────────────────────────────────────────────────
    private final JLabel orbHighLbl   = val("—");
    private final JLabel orbLowLbl    = val("—");
    private final JLabel orbRangeLbl  = val("—");
    private final JLabel signalLbl    = val("—");
    private final JLabel entryLbl     = val("—");
    private final JLabel slLbl        = val("—");
    private final JLabel t1Lbl        = val("—");
    private final JLabel t2Lbl        = val("—");
    private final JLabel outcomeLbl   = val("—");
    private final JLabel exitTimeLbl  = val("—");
    private final JLabel exitPriceLbl = val("—");
    private final JLabel pnlShareLbl  = val("—");
    private final JLabel pnlLotLbl    = val("—");

    public BacktestPanel(BacktestService service) {
        this.service = service;

        setLayout(new BorderLayout(0, 0));
        setBackground(KiteTheme.BACKGROUND);

        // Date spinner — defaults to yesterday, can't go past yesterday
        SpinnerDateModel dateModel = new SpinnerDateModel(
                yesterday(), null, yesterday(), Calendar.DAY_OF_MONTH);
        dateSpinner = new JSpinner(dateModel);
        JSpinner.DateEditor dateEditor = new JSpinner.DateEditor(dateSpinner, "dd-MMM-yyyy");
        dateSpinner.setEditor(dateEditor);
        styleSpinner(dateSpinner);

        add(buildHeader(), BorderLayout.NORTH);

        // Chart placeholder
        chartHolder = emptyChartHolder();
        add(chartHolder, BorderLayout.CENTER);

        add(buildResults(), BorderLayout.SOUTH);

        runBtn.addActionListener(this::onRun);
    }

    public void setSymbol(String symbol) {
        this.currentSymbol = symbol;
        symbolLabel.setText(symbol);
        lastRunDate = null;
        clearResults();
    }

    /**
     * Called by the toolbar interval buttons.
     * If a backtest result is currently displayed, re-runs it with the new interval.
     */
    public void setInterval(String interval) {
        this.currentInterval = interval;
        if (lastRunDate != null && !currentSymbol.isBlank()) {
            runBacktest(lastRunDate);
        }
    }

    // ── Event handler ─────────────────────────────────────────────────────────

    private void onRun(ActionEvent e) {
        if (currentSymbol.isBlank()) {
            status("Select a stock from the watchlist first.", KiteTheme.TEXT_SECONDARY);
            return;
        }
        Date selectedDate = (Date) dateSpinner.getValue();
        LocalDate date = selectedDate.toInstant().atZone(IST).toLocalDate();
        if (!date.isBefore(LocalDate.now(IST))) {
            status("Please select a past date.", KiteTheme.BEARISH);
            return;
        }
        runBacktest(date);
    }

    private void runBacktest(LocalDate date) {
        runBtn.setEnabled(false);
        status("Fetching " + currentInterval + " data for " + currentSymbol + " on " + date + "…",
                KiteTheme.TEXT_SECONDARY);

        final String symbol   = currentSymbol;
        final String interval = currentInterval;

        SwingWorker<BacktestResult, Void> worker = new SwingWorker<>() {
            @Override
            protected BacktestResult doInBackground() {
                return service.run(symbol, date, interval);
            }

            @Override
            protected void done() {
                runBtn.setEnabled(true);
                try {
                    BacktestResult result = get();
                    lastRunDate = date;
                    showResult(result);
                } catch (Exception ex) {
                    status("Error: " + ex.getMessage(), KiteTheme.BEARISH);
                    log.error("Backtest failed", ex);
                }
            }
        };
        worker.execute();
    }

    // ── Result rendering ──────────────────────────────────────────────────────

    private void showResult(BacktestResult r) {
        if (r.outcome == BacktestResult.Outcome.NO_DATA) {
            status("No market data found for " + r.date
                    + " — market may have been closed (holiday/weekend).", KiteTheme.TEXT_SECONDARY);
            clearResults();
            return;
        }

        // Rebuild chart with historical candles + ORB overlay
        JFreeChart chart = chartBuilder.build(
                r.symbol, r.candles, null, null, r.orb);

        // Add outcome marker on the time axis
        if (r.outcomeTime != null) {
            addOutcomeMarker(chart, r);
        }

        // Swap chart panel
        remove(chartHolder);
        chartHolder = new ChartPanel(chart);
        chartHolder.setBackground(KiteTheme.PANEL_BG);
        chartHolder.setPreferredSize(new Dimension(0, 0));
        add(chartHolder, BorderLayout.CENTER);
        revalidate();
        repaint();

        if (r.outcome == BacktestResult.Outcome.NO_SIGNAL) {
            status("ORB formed but no breakout signal fired on " + r.date + ".", KiteTheme.TEXT_SECONDARY);
            if (r.orb != null) fillOrbLabels(r.orb);
            clearSignalLabels();
            return;
        }

        // Fill all result labels
        fillOrbLabels(r.orb);
        fillSignalLabels(r);

        status("Backtest complete for " + r.symbol + " on " + r.date, KiteTheme.TEXT_SECONDARY);
    }

    private void addOutcomeMarker(JFreeChart chart, BacktestResult r) {
        try {
            CombinedDomainXYPlot combined = (CombinedDomainXYPlot) chart.getPlot();
            @SuppressWarnings("unchecked")
            List<XYPlot> subplots = combined.getSubplots();
            if (subplots.isEmpty()) return;

            long ts = r.outcomeTime.toInstant().toEpochMilli();
            Color markerColor = r.isProfit() ? KiteTheme.BULLISH : KiteTheme.BEARISH;

            ValueMarker marker = new ValueMarker(ts);
            marker.setPaint(markerColor);
            marker.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL,
                    0, new float[]{5, 3}, 0));
            marker.setLabel(r.outcome.name().replace("_", " "));
            marker.setLabelFont(KiteTheme.FONT_SMALL);
            marker.setLabelPaint(markerColor);
            marker.setLabelOffset(new org.jfree.chart.ui.RectangleInsets(4, 4, 4, 4));

            subplots.get(0).addDomainMarker(marker);
        } catch (Exception e) {
            log.debug("Could not add outcome marker: {}", e.getMessage());
        }
    }

    private void fillOrbLabels(OpeningRangeResult orb) {
        orbHighLbl.setText(NumberFormatUtil.formatPrice(orb.getOrbHigh()));
        orbLowLbl.setText(NumberFormatUtil.formatPrice(orb.getOrbLow()));
        orbRangeLbl.setText(NumberFormatUtil.formatPrice(orb.getOrbRange()));
    }

    private void fillSignalLabels(BacktestResult r) {
        OpeningRangeResult.TradePlan plan = r.orb.getTradePlan();
        boolean isBuy = "BUY".equals(plan.getDirection());

        signalLbl.setText((isBuy ? "▲ BUY" : "▼ SELL")
                + "  @  " + r.orb.getSignal().timestamp()
                        .withZoneSameInstant(IST)
                        .format(java.time.format.DateTimeFormatter.ofPattern("h:mm a")));
        signalLbl.setForeground(isBuy ? KiteTheme.BULLISH : KiteTheme.BEARISH);

        entryLbl.setText(NumberFormatUtil.formatPrice(plan.getEntry()));
        slLbl.setText(NumberFormatUtil.formatPrice(plan.getStopLoss()));
        t1Lbl.setText(NumberFormatUtil.formatPrice(plan.getTarget1()));
        t2Lbl.setText(NumberFormatUtil.formatPrice(plan.getTarget2()));

        // Outcome
        Color oc = switch (r.outcome) {
            case T1_HIT, T2_HIT -> KiteTheme.BULLISH;
            case SL_HIT         -> KiteTheme.BEARISH;
            default             -> KiteTheme.TEXT_SECONDARY;
        };
        String outcomeIcon = switch (r.outcome) {
            case T1_HIT  -> "✓ T1 Hit";
            case T2_HIT  -> "✓✓ T2 Hit";
            case SL_HIT  -> "✗ SL Hit";
            case EOD_EXIT -> "⊘ EOD Exit";
            default      -> "—";
        };
        outcomeLbl.setText(outcomeIcon);
        outcomeLbl.setForeground(oc);

        exitTimeLbl.setText(r.outcomeTimeStr());
        exitPriceLbl.setText(NumberFormatUtil.formatPrice(r.exitPrice));

        String pnlSign = r.pnlSign();
        pnlShareLbl.setText(pnlSign + NumberFormatUtil.formatPrice(Math.abs(r.pnlPerShare)) + " / share");
        pnlShareLbl.setForeground(r.isProfit() ? KiteTheme.BULLISH : KiteTheme.BEARISH);

        pnlLotLbl.setText(pnlSign + "₹" + String.format("%.2f", Math.abs(r.pnlPerLot()))
                + "  (" + r.lotSize + " units/lot)");
        pnlLotLbl.setForeground(r.isProfit() ? KiteTheme.BULLISH : KiteTheme.BEARISH);
    }

    private void clearResults() {
        clearOrbLabels();
        clearSignalLabels();
    }

    private void clearOrbLabels() {
        for (JLabel l : new JLabel[]{orbHighLbl, orbLowLbl, orbRangeLbl}) l.setText("—");
    }

    private void clearSignalLabels() {
        for (JLabel l : new JLabel[]{signalLbl, entryLbl, slLbl, t1Lbl, t2Lbl,
                outcomeLbl, exitTimeLbl, exitPriceLbl, pnlShareLbl, pnlLotLbl}) {
            l.setText("—");
            l.setForeground(KiteTheme.TEXT_PRIMARY);
        }
    }

    private void status(String msg, Color color) {
        statusLabel.setText(msg);
        statusLabel.setForeground(color);
    }

    // ── Layout builders ───────────────────────────────────────────────────────

    private JPanel buildHeader() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 6));
        p.setBackground(KiteTheme.HEADER_BG);
        p.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, KiteTheme.BORDER));

        symbolLabel.setFont(KiteTheme.FONT_MEDIUM.deriveFont(Font.BOLD));
        symbolLabel.setForeground(KiteTheme.TEXT_PRIMARY);

        JLabel dateLabel = new JLabel("Date:");
        dateLabel.setFont(KiteTheme.FONT_SMALL);
        dateLabel.setForeground(KiteTheme.TEXT_SECONDARY);

        p.add(symbolLabel);
        p.add(Box.createHorizontalStrut(10));
        p.add(dateLabel);
        p.add(dateSpinner);
        p.add(runBtn);

        statusLabel.setFont(KiteTheme.FONT_SMALL);
        statusLabel.setForeground(KiteTheme.TEXT_SECONDARY);
        p.add(Box.createHorizontalStrut(16));
        p.add(statusLabel);

        return p;
    }

    private JPanel buildResults() {
        JPanel outer = new JPanel(new BorderLayout());
        outer.setBackground(KiteTheme.CARD_BG);
        outer.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, KiteTheme.BORDER));

        // Row 1: ORB info
        JPanel row1 = row();
        row1.add(group("ORB High",  orbHighLbl));
        row1.add(sep());
        row1.add(group("ORB Low",   orbLowLbl));
        row1.add(sep());
        row1.add(group("Range",     orbRangeLbl));
        row1.add(sep());
        row1.add(group("Signal",    signalLbl));
        row1.add(sep());
        row1.add(group("Entry",     entryLbl));
        row1.add(sep());
        row1.add(group("SL",        slLbl));
        row1.add(sep());
        row1.add(group("T1",        t1Lbl));
        row1.add(sep());
        row1.add(group("T2",        t2Lbl));

        // Row 2: Outcome
        JPanel row2 = row();
        row2.add(group("Outcome",    outcomeLbl));
        row2.add(sep());
        row2.add(group("Time",       exitTimeLbl));
        row2.add(sep());
        row2.add(group("Exit Price", exitPriceLbl));
        row2.add(sep());
        row2.add(group("P&L / share", pnlShareLbl));
        row2.add(sep());
        row2.add(group("P&L / lot",  pnlLotLbl));

        JPanel rows = new JPanel();
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        rows.setBackground(KiteTheme.CARD_BG);
        rows.add(row1);
        rows.add(sep2());
        rows.add(row2);

        outer.add(rows, BorderLayout.CENTER);
        return outer;
    }

    // ── Small UI helpers ──────────────────────────────────────────────────────

    private static JLabel val(String text) {
        JLabel l = new JLabel(text);
        l.setFont(KiteTheme.FONT_SMALL.deriveFont(Font.BOLD));
        l.setForeground(KiteTheme.TEXT_PRIMARY);
        return l;
    }

    private static JLabel key(String text) {
        JLabel l = new JLabel(text);
        l.setFont(KiteTheme.FONT_SMALL);
        l.setForeground(KiteTheme.TEXT_SECONDARY);
        return l;
    }

    private static JPanel group(String label, JLabel valueLabel) {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBackground(KiteTheme.CARD_BG);
        p.setBorder(new EmptyBorder(6, 12, 6, 12));
        JLabel k = key(label);
        k.setAlignmentX(Component.LEFT_ALIGNMENT);
        valueLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(k);
        p.add(valueLabel);
        return p;
    }

    private static JPanel row() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        p.setBackground(KiteTheme.CARD_BG);
        return p;
    }

    private static JSeparator sep() {
        JSeparator s = new JSeparator(SwingConstants.VERTICAL);
        s.setPreferredSize(new Dimension(1, 40));
        s.setForeground(KiteTheme.BORDER);
        return s;
    }

    private static JSeparator sep2() {
        JSeparator s = new JSeparator(SwingConstants.HORIZONTAL);
        s.setForeground(KiteTheme.BORDER);
        return s;
    }

    private static JButton createBtn(String text, Color fg) {
        JButton b = new JButton(text);
        b.setFont(KiteTheme.FONT_SMALL.deriveFont(Font.BOLD));
        b.setForeground(fg);
        b.setBackground(KiteTheme.CARD_BG);
        b.setFocusPainted(false);
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(fg.darker()),
                new EmptyBorder(4, 12, 4, 12)));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    private static void styleSpinner(JSpinner s) {
        s.setFont(KiteTheme.FONT_SMALL);
        s.setBackground(KiteTheme.CARD_BG);
        s.getEditor().setBackground(KiteTheme.CARD_BG);
        ((JSpinner.DefaultEditor) s.getEditor()).getTextField()
                .setBackground(KiteTheme.CARD_BG);
        ((JSpinner.DefaultEditor) s.getEditor()).getTextField()
                .setForeground(KiteTheme.TEXT_PRIMARY);
        ((JSpinner.DefaultEditor) s.getEditor()).getTextField()
                .setCaretColor(KiteTheme.TEXT_PRIMARY);
    }

    private ChartPanel emptyChartHolder() {
        JFreeChart empty = org.jfree.chart.ChartFactory.createTimeSeriesChart(
                "No data — run backtest to load chart",
                "Time", "Price", null, false, false, false);
        empty.setBackgroundPaint(KiteTheme.PANEL_BG);
        empty.getTitle().setPaint(KiteTheme.TEXT_SECONDARY);
        ChartPanel cp = new ChartPanel(empty);
        cp.setBackground(KiteTheme.PANEL_BG);
        return cp;
    }

    private static Date yesterday() {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DATE, -1);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTime();
    }
}
