package com.kitedashboard.ui;

import com.kitedashboard.analysis.options.OptionChainFetcher;
import com.kitedashboard.analysis.options.OptionPositionEntry;
import com.kitedashboard.analysis.signals.OpeningRangeResult;
import com.kitedashboard.cache.QuoteCache;
import com.kitedashboard.event.StockUpdateEvent;
import com.kitedashboard.ui.theme.KiteTheme;
import com.kitedashboard.util.DateTimeUtil;
import com.kitedashboard.util.NumberFormatUtil;
import com.kitedashboard.util.SwingUtil;
import lombok.extern.slf4j.Slf4j;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * "Positions" tab — tracks ORB option positions (CE for BUY, PE for SELL).
 *
 * ┌──────────────────────────────────────────────────────────────────────────────┐
 * │  Time │ Symbol │ Dir │ Option │ Expiry │ Entry₍opt₎ │ Lots │ T1₍opt₎ │      │
 * │  T2₍opt₎ │ SL₍opt₎ │ CMP₍u₎ │ Est. Premium │ P&L ₹ │ P&L % │ Status  │
 * ├──────────────────────────────────────────────────────────────────────────────┤
 * │  [rows...]                                                                   │
 * ├──────────────────────────────────────────────────────────────────────────────┤
 * │  Open P&L │ Realized P&L │ Total P&L                                        │
 * └──────────────────────────────────────────────────────────────────────────────┘
 *
 * P&L calculation:
 *   Est. Premium ≈ entryPremium + ATM_delta × (CMP_underlying − entry_underlying)
 *   P&L per lot  = (estPremium − entryPremium) × lotSize
 *
 * Option targets:
 *   T1₍opt₎ = entry_premium + delta × (T1_underlying − entry_underlying)
 *   T2₍opt₎ = entry_premium + delta × (T2_underlying − entry_underlying)
 *   SL₍opt₎ = 50% of entry premium
 */
@Slf4j
public class PositionsPanel extends JPanel {

    // ── Columns ───────────────────────────────────────────────────────────────
    private static final String[] COLUMNS = {
            "Time", "Symbol", "Signal", "Option", "Expiry",
            "Entry₍opt₎", "Lots", "T1₍opt₎", "T2₍opt₎", "SL₍opt₎",
            "Underlying", "Est. Premium", "P&L ₹", "P&L %", "Status"
    };
    private static final int COL_SIG     = 2;
    private static final int COL_OPT     = 3;
    private static final int COL_EOPT    = 5;
    private static final int COL_T1      = 7;
    private static final int COL_T2      = 8;
    private static final int COL_SL      = 9;
    private static final int COL_CMP     = 10;
    private static final int COL_EST     = 11;
    private static final int COL_PNL     = 12;
    private static final int COL_PNLPCT  = 13;
    private static final int COL_STATUS  = 14;

    // ── State ─────────────────────────────────────────────────────────────────
    private final QuoteCache                      quoteCache;
    private final OptionChainFetcher              chainFetcher;
    private final ExecutorService                 fetchPool    =
            Executors.newCachedThreadPool(r -> { Thread t = new Thread(r,"opt-fetch"); t.setDaemon(true); return t; });
    private final Map<String, OptionPositionEntry> positions   = new LinkedHashMap<>();

    // ── Summary labels ────────────────────────────────────────────────────────
    private final JLabel openValLabel  = new JLabel("₹0.00");
    private final JLabel realValLabel  = new JLabel("₹0.00");
    private final JLabel totalValLabel = new JLabel("₹0.00");
    private final JLabel posCountLabel = new JLabel("0 positions");
    private final JLabel statusLabel   = new JLabel("Waiting for ORB signals...");

    // ── Table ─────────────────────────────────────────────────────────────────
    private final DefaultTableModel tableModel;

    // ── Constructor ───────────────────────────────────────────────────────────
    public PositionsPanel(QuoteCache quoteCache, OptionChainFetcher chainFetcher) {
        this.quoteCache   = quoteCache;
        this.chainFetcher = chainFetcher;
        setLayout(new BorderLayout(0, 0));
        setBackground(KiteTheme.BACKGROUND);

        add(buildHeader(), BorderLayout.NORTH);

        tableModel = new DefaultTableModel(COLUMNS, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JScrollPane scroll = new JScrollPane(buildTable());
        SwingUtil.applyDarkStyle(scroll, KiteTheme.PANEL_BG);
        scroll.setBorder(BorderFactory.createMatteBorder(1, 0, 1, 0, KiteTheme.BORDER));
        add(scroll, BorderLayout.CENTER);

        add(buildFooter(), BorderLayout.SOUTH);

        // Refresh P&L every second
        new Timer(1000, e -> refreshLive()).start();
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /** Called when ORB breakout fires for a symbol. Fetches option chain asynchronously. */
    public void onOrbResult(String symbol, OpeningRangeResult orb) {
        if (orb == null || !orb.isBreakoutFired() || orb.getTradePlan() == null) return;
        if (orb.getSignal() == null) return;

        // Deduplicate by signal timestamp
        OptionPositionEntry existing = positions.get(symbol);
        long newTs = orb.getSignal().timestamp().toInstant().toEpochMilli();
        if (existing != null && existing.signalEpochMs == newTs) return;

        String time = orb.getSignal().timestamp()
                .withZoneSameInstant(DateTimeUtil.IST)
                .format(DateTimeFormatter.ofPattern("HH:mm"));

        // Show placeholder row immediately, then fill premium asynchronously
        OptionPositionEntry placeholder = new OptionPositionEntry(symbol, orb, 0, time);
        positions.put(symbol, placeholder);
        SwingUtil.runOnEDT(this::rebuildTable);

        // Fetch actual option premium in background
        fetchPool.submit(() -> {
            int    strike  = placeholder.atmStrike;
            int    optType = placeholder.isBuy ? 0 : 1;   // 0=call, 1=put
            double premium = chainFetcher.fetchPremium(symbol, strike, optType);

            log.info("Option premium fetched: {} {} strike={} premium={}",
                    symbol, placeholder.optType, strike, premium);

            OptionPositionEntry full = new OptionPositionEntry(symbol, orb, premium, time);
            positions.put(symbol, full);
            SwingUtil.runOnEDT(this::rebuildTable);
        });
    }

    /** Called on every market tick — refreshes CMP and estimated premium. */
    public void onMarketTick(StockUpdateEvent event) {
        if (positions.containsKey(event.getSymbol())) {
            SwingUtil.runOnEDT(this::refreshLive);
        }
    }

    // ── Table management ──────────────────────────────────────────────────────

    private void rebuildTable() {
        tableModel.setRowCount(0);
        for (OptionPositionEntry p : new ArrayList<>(positions.values())) {
            tableModel.addRow(toRow(p));
        }
        int n = positions.size();
        posCountLabel.setText(n + " position" + (n == 1 ? "" : "s"));
        if (n > 0) statusLabel.setText("ORB option positions active");
        updateSummary();
    }

    private void refreshLive() {
        List<OptionPositionEntry> all = new ArrayList<>(positions.values());
        for (int row = 0; row < Math.min(tableModel.getRowCount(), all.size()); row++) {
            OptionPositionEntry p   = all.get(row);
            double              cmp = cmp(p.symbol);

            tableModel.setValueAt(fmt(cmp),                         row, COL_CMP);
            tableModel.setValueAt(fmtPremium(p.estimatedPremium(cmp)), row, COL_EST);
            tableModel.setValueAt(fmtPnl(p.pnlPerLot(cmp)),         row, COL_PNL);
            tableModel.setValueAt(String.format("%+.1f%%", p.pnlPct(cmp)), row, COL_PNLPCT);
            tableModel.setValueAt(p.status(cmp),                    row, COL_STATUS);
        }
        updateSummary();
    }

    private Object[] toRow(OptionPositionEntry p) {
        double cmp = cmp(p.symbol);
        String sym  = p.symbol.replace(".NS","").replace(".BO","");
        String sig  = p.isBuy ? "▲ ORB BUY" : "▼ ORB SELL";
        String opt  = p.optionLabel();           // e.g. "1080 CE"
        String lots = p.lotSize + " qty";

        return new Object[]{
                p.signalTime,
                sym,
                sig,
                opt,
                p.expiryStr(),
                fmtPremium(p.entryPremium),
                lots,
                fmtPremium(p.optT1),
                fmtPremium(p.optT2),
                fmtPremium(p.optSL),
                fmt(cmp),
                fmtPremium(p.estimatedPremium(cmp)),
                fmtPnl(p.pnlPerLot(cmp)),
                String.format("%+.1f%%", p.pnlPct(cmp)),
                p.status(cmp)
        };
    }

    // ── Summary ───────────────────────────────────────────────────────────────

    private void updateSummary() {
        double open = 0, realized = 0;
        for (OptionPositionEntry p : positions.values()) {
            double cmp = cmp(p.symbol);
            String st  = p.status(cmp);
            double pnl = p.pnlPerLot(cmp);
            if ("Active".equals(st)) open     += pnl;
            else                     realized += pnl;
        }
        double total = open + realized;
        setLabelPnl(openValLabel,  open);
        setLabelPnl(realValLabel,  realized);
        setLabelPnl(totalValLabel, total);
    }

    private void setLabelPnl(JLabel lbl, double v) {
        lbl.setText(fmtPnl(v));
        lbl.setForeground(v >= 0 ? KiteTheme.BULLISH : KiteTheme.BEARISH);
    }

    // ── UI builders ───────────────────────────────────────────────────────────

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(KiteTheme.HEADER_BG);
        header.setBorder(new EmptyBorder(8, 14, 8, 14));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        left.setOpaque(false);
        JLabel title = new JLabel("  POSITIONS  ·  ORB Options (ATM CE/PE, 1 lot)");
        title.setFont(new Font("Segoe UI", Font.BOLD, 13));
        title.setForeground(KiteTheme.ACCENT_BLUE);
        statusLabel.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        statusLabel.setForeground(KiteTheme.TEXT_MUTED);
        left.add(title);
        left.add(statusLabel);
        header.add(left, BorderLayout.WEST);

        posCountLabel.setFont(KiteTheme.FONT_SMALL);
        posCountLabel.setForeground(KiteTheme.TEXT_MUTED);
        header.add(posCountLabel, BorderLayout.EAST);
        return header;
    }

    private JTable buildTable() {
        JTable table = new JTable(tableModel);
        table.setBackground(KiteTheme.PANEL_BG);
        table.setForeground(KiteTheme.TEXT_PRIMARY);
        table.setGridColor(KiteTheme.BORDER);
        table.setRowHeight(28);
        table.setFont(KiteTheme.FONT_SMALL);
        table.setSelectionBackground(KiteTheme.SELECTED_BG);
        table.setFillsViewportHeight(true);
        table.setShowVerticalLines(true);
        table.setIntercellSpacing(new Dimension(1, 1));
        table.getTableHeader().setBackground(KiteTheme.HEADER_BG);
        table.getTableHeader().setForeground(KiteTheme.TEXT_MUTED);
        table.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 11));
        table.getTableHeader().setPreferredSize(new Dimension(0, 28));
        table.setDefaultRenderer(Object.class, new OptCellRenderer());

        // Column widths
        int[] w = {55, 75, 95, 85, 82, 90, 65, 80, 80, 80, 90, 100, 90, 68, 90};
        for (int i = 0; i < Math.min(w.length, table.getColumnCount()); i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(w[i]);
        }
        return table;
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(KiteTheme.HEADER_BG);
        footer.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, KiteTheme.BORDER));

        JPanel cards = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        cards.setBackground(KiteTheme.HEADER_BG);
        cards.add(summaryCard("Open P&L (options)",     openValLabel,  new Color(0x4f,0xc3,0xf7)));
        cards.add(summaryCard("Realized P&L (options)", realValLabel,  new Color(0xb3,0x9d,0xdb)));
        cards.add(summaryCard("Total P&L",              totalValLabel, Color.WHITE));
        footer.add(cards, BorderLayout.WEST);

        JLabel note = new JLabel(
                "P&L = (Est. Premium − Entry Premium) × Lot Size  ·  Est. Premium uses ATM delta ≈ 0.50   ");
        note.setFont(new Font("Segoe UI", Font.PLAIN, 10));
        note.setForeground(KiteTheme.TEXT_MUTED);
        footer.add(note, BorderLayout.EAST);
        return footer;
    }

    private JPanel summaryCard(String title, JLabel valLabel, Color titleColor) {
        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(KiteTheme.HEADER_BG);
        card.setBorder(new EmptyBorder(8, 24, 8, 24));

        JLabel lbl = new JLabel(title);
        lbl.setFont(new Font("Segoe UI", Font.PLAIN, 10));
        lbl.setForeground(titleColor);
        lbl.setAlignmentX(Component.LEFT_ALIGNMENT);

        valLabel.setFont(new Font("Segoe UI", Font.BOLD, 16));
        valLabel.setForeground(KiteTheme.TEXT_PRIMARY);
        valLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        card.add(lbl);
        card.add(valLabel);

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBackground(KiteTheme.HEADER_BG);
        wrapper.add(card, BorderLayout.CENTER);
        JPanel sep = new JPanel();
        sep.setPreferredSize(new Dimension(1, 50));
        sep.setBackground(KiteTheme.BORDER);
        wrapper.add(sep, BorderLayout.EAST);
        return wrapper;
    }

    // ── Cell renderer ─────────────────────────────────────────────────────────

    private class OptCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object value,
                boolean sel, boolean focus, int row, int col) {
            super.getTableCellRendererComponent(t, value, sel, focus, row, col);
            setBorder(new EmptyBorder(0, 8, 0, 8));
            setBackground(sel ? KiteTheme.SELECTED_BG
                    : (row % 2 == 0 ? KiteTheme.PANEL_BG : KiteTheme.CARD_BG));
            String text = value == null ? "" : value.toString();

            switch (col) {
                case COL_SIG    -> { setForeground(text.contains("BUY") ? KiteTheme.BULLISH : KiteTheme.BEARISH);
                                     setFont(getFont().deriveFont(Font.BOLD)); }
                case COL_OPT    -> { setForeground(Color.WHITE); setFont(getFont().deriveFont(Font.BOLD)); }
                case COL_EOPT   -> { setForeground(KiteTheme.ACCENT_BLUE); setFont(getFont().deriveFont(Font.BOLD)); }
                case COL_T1, COL_T2 -> setForeground(new Color(0x69, 0xf0, 0xae));
                case COL_SL     -> setForeground(new Color(0xff, 0x5c, 0x5c));
                case COL_CMP    -> { setForeground(KiteTheme.ACCENT_BLUE); setFont(getFont().deriveFont(Font.BOLD)); }
                case COL_EST    -> { setForeground(Color.WHITE); setFont(getFont().deriveFont(Font.BOLD)); }
                case COL_PNL, COL_PNLPCT -> {
                    boolean profit = false;
                    try {
                        String num = text.replace("₹","").replace(",","")
                                        .replace("+","").replace("%","").trim();
                        profit = Double.parseDouble(num) >= 0;
                    } catch (NumberFormatException ignored) {}
                    setForeground(profit ? KiteTheme.BULLISH : KiteTheme.BEARISH);
                    setFont(getFont().deriveFont(Font.BOLD));
                }
                case COL_STATUS -> {
                    if      (text.contains("T2"))  setForeground(new Color(0x00,0xc8,0x53));
                    else if (text.contains("T1"))  setForeground(new Color(0x69,0xf0,0xae));
                    else if (text.contains("SL"))  setForeground(KiteTheme.BEARISH);
                    else if (text.contains("EOD")) setForeground(KiteTheme.TEXT_MUTED);
                    else                           setForeground(KiteTheme.ACCENT_BLUE);
                    setFont(getFont().deriveFont(Font.BOLD));
                }
                default -> setForeground(KiteTheme.TEXT_SECONDARY);
            }
            return this;
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private double cmp(String symbol) {
        return quoteCache.get(symbol).map(q -> q.getPrice()).orElse(0.0);
    }

    private String fmt(double v) {
        return v == 0 ? "-" : NumberFormatUtil.formatPrice(v);
    }

    private String fmtPremium(double v) {
        if (v <= 0) return "Fetching...";
        return "₹" + String.format("%.2f", v);
    }

    private String fmtPnl(double v) {
        if (v == 0) return "-";
        return (v >= 0 ? "+" : "") + NumberFormatUtil.formatPrice(v);
    }
}
