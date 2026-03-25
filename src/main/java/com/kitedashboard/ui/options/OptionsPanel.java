package com.kitedashboard.ui.options;

import com.kitedashboard.analysis.options.StrikeCalculator;
import com.kitedashboard.analysis.signals.SignalResult;
import com.kitedashboard.api.nse.NseClient;
import com.kitedashboard.api.nse.NseParser;
import com.kitedashboard.api.upstox.UpstoxParser;
import com.kitedashboard.api.upstox.UpstoxRestClient;
import com.kitedashboard.cache.QuoteCache;
import com.kitedashboard.chart.CandlestickChartBuilder;
import com.kitedashboard.model.CandleStick;
import com.kitedashboard.model.OptionChainEntry;
import com.kitedashboard.service.SignalService;
import com.kitedashboard.ui.theme.KiteTheme;
import com.kitedashboard.util.NumberFormatUtil;
import lombok.extern.slf4j.Slf4j;
import org.jfree.chart.ChartPanel;
import org.jfree.chart.JFreeChart;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * "Options" tab — view intraday candles + buy/sell signals for a CE or PE option.
 *
 * Data modes:
 *   Upstox mode  : full option chain (with instrument keys) + intraday candle chart
 *   Free mode    : NSE India option chain (strikes, LTP, IV, OI) + candle placeholder
 *
 * Layout:
 *   TOP    : symbol label + expiry + strike dropdown + CE/PE toggle + interval buttons
 *   CENTER : JFreeChart (candles + signals) OR placeholder when no Upstox
 *   BOTTOM : option info footer (LTP, IV, Delta, OI)
 */
@Slf4j
public class OptionsPanel extends JPanel {

    private static final String[] INTERVALS = {"1min", "3min", "5min", "15min"};
    private static final DateTimeFormatter EXPIRY_DISPLAY =
            DateTimeFormatter.ofPattern("dd-MMM-yyyy");

    // Upstox (null in free mode)
    private final UpstoxRestClient       upstoxClient;
    private final UpstoxParser           upstoxParser;

    // NSE (always available)
    private final NseClient              nseClient;
    private final NseParser              nseParser;

    private final SignalService          signalService;
    private final QuoteCache             quoteCache;
    private final StrikeCalculator       strikeCalc   = new StrikeCalculator();
    private final CandlestickChartBuilder chartBuilder = new CandlestickChartBuilder();

    private String    currentSymbol   = "";
    private String    currentInterval = "5min";
    private String    selectedType    = "CE";
    private LocalDate currentExpiry;

    // ── Header controls ───────────────────────────────────────────────────────
    private final JLabel       symbolLabel  = label("—", KiteTheme.TEXT_PRIMARY,
                                                    KiteTheme.FONT_MEDIUM.deriveFont(Font.BOLD));
    private final JLabel       expiryLabel  = label("Expiry: —", KiteTheme.TEXT_SECONDARY,
                                                    KiteTheme.FONT_SMALL);
    private final JComboBox<OptionChainEntry> strikeCombo = new JComboBox<>();
    private final JToggleButton ceBtn        = toggleBtn("CE", KiteTheme.BULLISH);
    private final JToggleButton peBtn        = toggleBtn("PE", KiteTheme.BEARISH);
    private final ButtonGroup   typeGroup    = new ButtonGroup();
    private final JLabel        statusLabel  = label("Select a stock from the watchlist",
                                                    KiteTheme.TEXT_SECONDARY, KiteTheme.FONT_SMALL);

    // ── Footer info labels ────────────────────────────────────────────────────
    private final JLabel ltpLbl   = val("—");
    private final JLabel ivLbl    = val("—");
    private final JLabel deltaLbl = val("—");
    private final JLabel oiLbl    = val("—");

    // ── Chart ─────────────────────────────────────────────────────────────────
    private JPanel chartArea;   // either ChartPanel or a placeholder JPanel

    /** True while the strike combo is being repopulated — suppresses spurious action events. */
    private boolean populating = false;

    public OptionsPanel(UpstoxRestClient upstoxClient,
                        UpstoxParser upstoxParser,
                        NseClient nseClient,
                        NseParser nseParser,
                        SignalService signalService,
                        QuoteCache quoteCache) {
        this.upstoxClient  = upstoxClient;
        this.upstoxParser  = upstoxParser;
        this.nseClient     = nseClient;
        this.nseParser     = nseParser;
        this.signalService = signalService;
        this.quoteCache    = quoteCache;

        setLayout(new BorderLayout(0, 0));
        setBackground(KiteTheme.BACKGROUND);

        typeGroup.add(ceBtn);
        typeGroup.add(peBtn);
        ceBtn.setSelected(true);

        chartArea = candlePlaceholder("Select a stock to load the option chain");
        add(buildHeader(), BorderLayout.NORTH);
        add(chartArea,     BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);

        // Wire events — guard against spurious fires during population
        strikeCombo.addActionListener(e -> { if (!populating) onStrikeOrTypeChanged(); });
        ceBtn.addActionListener(e -> { selectedType = "CE"; onStrikeOrTypeChanged(); });
        peBtn.addActionListener(e -> { selectedType = "PE"; onStrikeOrTypeChanged(); });
    }

    // ── Public API ────────────────────────────────────────────────────────────

    public void setSymbol(String symbol) {
        this.currentSymbol = symbol;
        symbolLabel.setText(symbol);
        currentExpiry = strikeCalc.nearestMonthlyExpiry();
        expiryLabel.setText("Expiry: " + currentExpiry.format(EXPIRY_DISPLAY));
        strikeCombo.removeAllItems();
        status("Loading option chain for " + symbol + "…", KiteTheme.TEXT_SECONDARY);
        loadOptionChain();
    }

    public void setInterval(String interval) {
        if (!List.of(INTERVALS).contains(interval)) return;
        this.currentInterval = interval;
        loadOptionCandles();
    }

    // ── Option chain loading ──────────────────────────────────────────────────

    private void loadOptionChain() {
        final String symbol  = currentSymbol;
        final LocalDate expiry = currentExpiry;

        SwingWorker<List<OptionChainEntry>, Void> worker = new SwingWorker<>() {
            @Override
            protected List<OptionChainEntry> doInBackground() throws Exception {
                if (upstoxClient != null) {
                    // Upstox: full chain with instrument keys
                    String json = upstoxClient.fetchOptionChain(symbol, expiry);
                    return upstoxParser.parseOptionChainFull(json);
                } else {
                    // Free mode: NSE India (no instrument keys, no candles)
                    String json = nseClient.fetchOptionChainEquity(symbol);
                    return nseParser.parseOptionChain(json);
                }
            }

            @Override
            protected void done() {
                try {
                    List<OptionChainEntry> entries = get();

                    // Suppress action events while repopulating the combo
                    populating = true;
                    strikeCombo.removeAllItems();
                    for (OptionChainEntry e : entries) strikeCombo.addItem(e);
                    populating = false;

                    // Pick ATM without firing listener (populating still guards selectAtm internals)
                    selectAtm();

                    String mode = upstoxClient != null ? "" : " (NSE — candles require Upstox)";
                    status(entries.size() + " strikes loaded" + mode + ". Select a strike.",
                            KiteTheme.TEXT_SECONDARY);

                    // Trigger a single explicit update for the initially selected strike
                    onStrikeOrTypeChanged();

                } catch (Exception ex) {
                    log.warn("Option chain load failed for {}: {}", symbol, ex.getMessage());
                    status("Could not load option chain: " + ex.getMessage(), KiteTheme.BEARISH);
                }
            }
        };
        worker.execute();
    }

    private void selectAtm() {
        if (strikeCombo.getItemCount() == 0) return;
        // Keep populating=true so setSelectedIndex doesn't trigger the action listener;
        // the caller will fire onStrikeOrTypeChanged() explicitly once after this.
        populating = true;
        try {
            quoteCache.get(currentSymbol).ifPresent(q -> {
                int interval = strikeCalc.getStrikeInterval(currentSymbol, q.getPrice());
                int atm      = strikeCalc.roundToNearest(q.getPrice(), interval);
                for (int i = 0; i < strikeCombo.getItemCount(); i++) {
                    if (strikeCombo.getItemAt(i).getStrike() == atm) {
                        strikeCombo.setSelectedIndex(i);
                        return;
                    }
                }
            });
            if (strikeCombo.getSelectedIndex() < 0) {
                strikeCombo.setSelectedIndex(0);
            }
        } finally {
            populating = false;
        }
    }

    // ── Strike / type change ──────────────────────────────────────────────────

    private void onStrikeOrTypeChanged() {
        OptionChainEntry entry = (OptionChainEntry) strikeCombo.getSelectedItem();
        if (entry == null || currentSymbol.isBlank()) return;
        log.debug("Strike selected: {} {} (key={})", entry.getStrike(), selectedType,
                "CE".equals(selectedType) ? entry.getCallInstrumentKey() : entry.getPutInstrumentKey());
        updateFooter(entry);
        loadOptionCandles();
    }

    // ── Option candle loading ─────────────────────────────────────────────────

    private void loadOptionCandles() {
        OptionChainEntry entry = (OptionChainEntry) strikeCombo.getSelectedItem();
        if (entry == null || currentSymbol.isBlank()) return;

        String instrKey = "CE".equals(selectedType)
                ? entry.getCallInstrumentKey()
                : entry.getPutInstrumentKey();

        // Free mode — instrument keys are empty, show informative placeholder
        if (instrKey == null || instrKey.isBlank()) {
            replaceChartArea(noCandlesPlaceholder());
            return;
        }

        final String interval    = currentInterval;
        final String upstoxIv    = toUpstoxInterval(interval);
        final String label       = currentSymbol + " " + entry.getStrike() + selectedType;

        status("Loading " + interval + " candles for " + label + "…", KiteTheme.TEXT_SECONDARY);

        SwingWorker<JFreeChart, Void> worker = new SwingWorker<>() {
            @Override
            protected JFreeChart doInBackground() throws Exception {
                String json = upstoxClient.fetchIntradayOptionCandles(instrKey, upstoxIv);
                List<CandleStick> candles = upstoxParser.parseCandles(label, json);
                SignalResult signals = signalService.compute(label, candles);
                return chartBuilder.build(label, candles, null,
                        signals.marketBreak(), signals.orb());
            }

            @Override
            protected void done() {
                try {
                    JFreeChart chart = get();
                    ChartPanel cp = new ChartPanel(chart);
                    cp.setBackground(KiteTheme.PANEL_BG);
                    cp.setDomainZoomable(true);
                    cp.setRangeZoomable(true);
                    cp.setMouseWheelEnabled(true);
                    replaceChartArea(cp);
                    status("Showing " + interval + " candles for " + label,
                            KiteTheme.TEXT_SECONDARY);
                } catch (Exception ex) {
                    log.warn("Option candle load failed: {}", ex.getMessage());
                    status("Failed to load candles: " + ex.getMessage(), KiteTheme.BEARISH);
                }
            }
        };
        worker.execute();
    }

    private void updateFooter(OptionChainEntry entry) {
        double ltp;
        double iv;
        double delta;
        long   oi;
        if ("CE".equals(selectedType)) {
            ltp   = entry.getCallLtp();
            iv    = entry.getCallIv();
            delta = entry.getCallDelta();
            oi    = entry.getCallOi();
        } else {
            ltp   = entry.getPutLtp();
            iv    = entry.getPutIv();
            delta = entry.getPutDelta();
            oi    = entry.getPutOi();
        }
        ltpLbl.setText(ltp   > 0 ? NumberFormatUtil.formatPrice(ltp)        : "—");
        ivLbl.setText(iv      > 0 ? String.format("%.1f%%", iv)             : "—");
        deltaLbl.setText(delta != 0 ? String.format("%.3f", delta)          : "—");
        oiLbl.setText(oi      > 0 ? NumberFormatUtil.formatVolume(oi)       : "—");
    }

    private void replaceChartArea(JPanel newArea) {
        remove(chartArea);
        chartArea = newArea;
        add(chartArea, BorderLayout.CENTER);
        revalidate();
        repaint();
    }

    // ── Layout builders ───────────────────────────────────────────────────────

    private JPanel buildHeader() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        p.setBackground(KiteTheme.HEADER_BG);
        p.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, KiteTheme.BORDER));

        p.add(symbolLabel);
        p.add(Box.createHorizontalStrut(4));
        p.add(expiryLabel);
        p.add(Box.createHorizontalStrut(8));

        strikeCombo.setFont(KiteTheme.FONT_SMALL);
        strikeCombo.setBackground(KiteTheme.CARD_BG);
        strikeCombo.setForeground(KiteTheme.TEXT_PRIMARY);
        strikeCombo.setPreferredSize(new Dimension(100, 26));
        JLabel strikeHdr = new JLabel("Strike:");
        strikeHdr.setFont(KiteTheme.FONT_SMALL);
        strikeHdr.setForeground(KiteTheme.TEXT_SECONDARY);
        p.add(strikeHdr);
        p.add(strikeCombo);
        p.add(Box.createHorizontalStrut(8));

        p.add(ceBtn);
        p.add(peBtn);
        p.add(Box.createHorizontalStrut(12));

        ButtonGroup intGroup = new ButtonGroup();
        for (String iv : INTERVALS) {
            JToggleButton btn = intervalBtn(iv);
            intGroup.add(btn);
            if (iv.equals(currentInterval)) btn.setSelected(true);
            final String ivCopy = iv;
            btn.addActionListener(e -> {
                currentInterval = ivCopy;
                loadOptionCandles();
            });
            p.add(btn);
        }

        p.add(Box.createHorizontalStrut(12));
        p.add(statusLabel);
        return p;
    }

    private JPanel buildFooter() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        p.setBackground(KiteTheme.CARD_BG);
        p.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, KiteTheme.BORDER));
        p.add(group("LTP",   ltpLbl));
        p.add(vsep());
        p.add(group("IV",    ivLbl));
        p.add(vsep());
        p.add(group("Delta", deltaLbl));
        p.add(vsep());
        p.add(group("OI",    oiLbl));
        return p;
    }

    // ── Placeholder panels ────────────────────────────────────────────────────

    private JPanel candlePlaceholder(String title) {
        JFreeChart empty = org.jfree.chart.ChartFactory.createTimeSeriesChart(
                title, "Time", "Price", null, false, false, false);
        empty.setBackgroundPaint(KiteTheme.PANEL_BG);
        empty.getTitle().setPaint(KiteTheme.TEXT_SECONDARY);
        ChartPanel cp = new ChartPanel(empty);
        cp.setBackground(KiteTheme.PANEL_BG);
        return cp;
    }

    private JPanel noCandlesPlaceholder() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBackground(KiteTheme.PANEL_BG);
        JLabel msg = new JLabel(
                "<html><center>"
                + "<b>Intraday option candles require Upstox API</b><br><br>"
                + "Strike data (LTP, IV, OI) is shown below using NSE India data.<br>"
                + "To view option candle charts, configure Upstox credentials."
                + "</center></html>",
                SwingConstants.CENTER);
        msg.setFont(KiteTheme.FONT_MEDIUM);
        msg.setForeground(KiteTheme.TEXT_SECONDARY);
        p.add(msg);
        return p;
    }

    // ── Small UI helpers ──────────────────────────────────────────────────────

    private void status(String msg, Color color) {
        statusLabel.setText(msg);
        statusLabel.setForeground(color);
    }

    private static String toUpstoxInterval(String toolbar) {
        return switch (toolbar) {
            case "1min"  -> "1minute";
            case "3min"  -> "3minute";
            case "15min" -> "15minute";
            default      -> "5minute";
        };
    }

    private static JLabel label(String text, Color fg, Font font) {
        JLabel l = new JLabel(text);
        l.setFont(font);
        l.setForeground(fg);
        return l;
    }

    private static JLabel val(String text) {
        JLabel l = new JLabel(text);
        l.setFont(KiteTheme.FONT_SMALL.deriveFont(Font.BOLD));
        l.setForeground(KiteTheme.TEXT_PRIMARY);
        return l;
    }

    private static JToggleButton toggleBtn(String text, Color activeColor) {
        JToggleButton b = new JToggleButton(text);
        b.setFont(KiteTheme.FONT_SMALL.deriveFont(Font.BOLD));
        b.setForeground(KiteTheme.TEXT_SECONDARY);
        b.setBackground(KiteTheme.CARD_BG);
        b.setFocusPainted(false);
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(KiteTheme.BORDER),
                new EmptyBorder(3, 10, 3, 10)));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addChangeListener(e -> {
            Color fg   = b.isSelected() ? activeColor : KiteTheme.TEXT_SECONDARY;
            Color edge = b.isSelected() ? activeColor : KiteTheme.BORDER;
            b.setForeground(fg);
            b.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(edge),
                    new EmptyBorder(3, 10, 3, 10)));
        });
        return b;
    }

    private static JToggleButton intervalBtn(String text) {
        JToggleButton b = new JToggleButton(text);
        b.setFont(KiteTheme.FONT_SMALL);
        b.setForeground(KiteTheme.TEXT_SECONDARY);
        b.setBackground(KiteTheme.CARD_BG);
        b.setFocusPainted(false);
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(KiteTheme.BORDER),
                new EmptyBorder(3, 8, 3, 8)));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addChangeListener(e -> {
            Color fg   = b.isSelected() ? KiteTheme.ACCENT_BLUE : KiteTheme.TEXT_SECONDARY;
            Color edge = b.isSelected() ? KiteTheme.ACCENT_BLUE : KiteTheme.BORDER;
            b.setForeground(fg);
            b.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(edge),
                    new EmptyBorder(3, 8, 3, 8)));
        });
        return b;
    }

    private static JPanel group(String labelText, JLabel valueLabel) {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBackground(KiteTheme.CARD_BG);
        p.setBorder(new EmptyBorder(5, 12, 5, 12));
        JLabel k = new JLabel(labelText);
        k.setFont(KiteTheme.FONT_SMALL);
        k.setForeground(KiteTheme.TEXT_SECONDARY);
        k.setAlignmentX(Component.LEFT_ALIGNMENT);
        valueLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(k);
        p.add(valueLabel);
        return p;
    }

    private static JSeparator vsep() {
        JSeparator s = new JSeparator(SwingConstants.VERTICAL);
        s.setPreferredSize(new Dimension(1, 36));
        s.setForeground(KiteTheme.BORDER);
        return s;
    }
}
