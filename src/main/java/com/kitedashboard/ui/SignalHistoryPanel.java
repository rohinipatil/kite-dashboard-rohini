package com.kitedashboard.ui;

import com.kitedashboard.analysis.options.OptionSuggestion;
import com.kitedashboard.analysis.options.StrikeCalculator;
import com.kitedashboard.analysis.signals.MarketBreakResult;
import com.kitedashboard.analysis.signals.SignalPoint;
import com.kitedashboard.cache.QuoteCache;
import com.kitedashboard.ui.theme.KiteTheme;
import com.kitedashboard.util.DateTimeUtil;
import com.kitedashboard.util.NumberFormatUtil;
import com.kitedashboard.util.SwingUtil;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.List;

/**
 * Bottom panel showing the last N signals with their option strike suggestions.
 */
public class SignalHistoryPanel extends JPanel {

    private static final String[] COLUMNS =
            {"Time", "Symbol", "Signal", "Direction", "ATM Strike", "1-OTM", "LTP"};
    private static final int MAX_ROWS = 50;

    private final DefaultTableModel tableModel;
    private final StrikeCalculator  strikeCalc = new StrikeCalculator();
    private final QuoteCache        quoteCache;

    public SignalHistoryPanel(QuoteCache quoteCache) {
        this.quoteCache = quoteCache;
        setLayout(new BorderLayout());
        setBackground(KiteTheme.PANEL_BG);
        setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, KiteTheme.BORDER));
        setPreferredSize(new Dimension(0, 170));

        // ── Header ──
        JLabel title = new JLabel("  SIGNAL HISTORY  (Market Break & Order — figFactor 0.273)");
        title.setFont(KiteTheme.FONT_SMALL);
        title.setForeground(KiteTheme.TEXT_MUTED);
        title.setOpaque(true);
        title.setBackground(KiteTheme.HEADER_BG);
        title.setBorder(new EmptyBorder(4, 4, 4, 4));
        add(title, BorderLayout.NORTH);

        // ── Table ──
        tableModel = new DefaultTableModel(COLUMNS, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };

        JTable table = new JTable(tableModel);
        table.setBackground(KiteTheme.PANEL_BG);
        table.setForeground(KiteTheme.TEXT_PRIMARY);
        table.setGridColor(KiteTheme.BORDER);
        table.setRowHeight(22);
        table.setFont(KiteTheme.FONT_SMALL);
        table.getTableHeader().setBackground(KiteTheme.HEADER_BG);
        table.getTableHeader().setForeground(KiteTheme.TEXT_MUTED);
        table.getTableHeader().setFont(KiteTheme.FONT_SMALL);
        table.setSelectionBackground(KiteTheme.SELECTED_BG);
        table.setFillsViewportHeight(true);
        table.setShowVerticalLines(true);

        // Colour buy/sell rows
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value,
                    boolean sel, boolean focus, int row, int col) {
                super.getTableCellRendererComponent(t, value, sel, focus, row, col);
                setBackground(sel ? KiteTheme.SELECTED_BG : KiteTheme.PANEL_BG);
                if (col == 3) { // Direction column
                    String v = value == null ? "" : value.toString();
                    setForeground(v.contains("BUY") ? KiteTheme.BULLISH : KiteTheme.BEARISH);
                    setFont(getFont().deriveFont(Font.BOLD));
                } else if (col == 2) { // Signal type
                    setForeground(KiteTheme.ACCENT_BLUE);
                } else {
                    setForeground(KiteTheme.TEXT_PRIMARY);
                }
                setBorder(new EmptyBorder(0, 6, 0, 6));
                return this;
            }
        });

        // Column widths
        int[] widths = {80, 100, 90, 100, 100, 100, 90};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }

        JScrollPane scroll = new JScrollPane(table);
        SwingUtil.applyDarkStyle(scroll, KiteTheme.PANEL_BG);
        add(scroll, BorderLayout.CENTER);
    }

    /**
     * Called when a new MarketBreakResult is computed for a symbol.
     * Adds only signals that are new (not already in the table).
     */
    public void updateSignals(String symbol, MarketBreakResult result) {
        if (result == null || result.signals().isEmpty()) return;

        double ltp = quoteCache.get(symbol)
                .map(q -> q.getPrice())
                .orElse(0.0);

        List<SignalPoint> signals = result.signals();

        SwingUtil.runOnEDT(() -> {
            // Only add the most recent signal to avoid flooding on reload
            SignalPoint sig = signals.get(signals.size() - 1);
            OptionSuggestion opt = strikeCalc.suggest(sig, symbol, ltp);

            String timeStr = DateTimeUtil.formatDisplay(sig.timestamp());
            String sym     = symbol.replace(".NS","").replace(".BO","");
            String dir     = sig.isBuy() ? "▲ BUY (CE)" : "▼ SELL (PE)";
            String atm     = opt.atmStrike().getStrike() + " " + opt.getOptionType().name();
            String otm1    = opt.getStrikes().size() > 1
                    ? opt.getStrikes().get(1).getStrike() + " " + opt.getOptionType().name()
                    : "-";
            String sigLabel = sig.label();
            String ltpStr  = ltp > 0 ? NumberFormatUtil.formatPrice(ltp) : "-";

            tableModel.insertRow(0, new Object[]{
                    timeStr, sym, sigLabel, dir, atm, otm1, ltpStr
            });

            // Keep max rows
            while (tableModel.getRowCount() > MAX_ROWS) {
                tableModel.removeRow(tableModel.getRowCount() - 1);
            }
        });
    }
}
