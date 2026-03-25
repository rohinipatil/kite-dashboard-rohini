package com.kitedashboard.ui.notification;

import com.kitedashboard.analysis.options.OptionSuggestion;
import com.kitedashboard.analysis.signals.SignalPoint;
import com.kitedashboard.ui.theme.KiteTheme;
import com.kitedashboard.util.NumberFormatUtil;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * A non-blocking pop-up toast that shows a buy/sell signal
 * with option strike suggestions.
 *
 * Appears in the bottom-right corner of the screen.
 * Auto-dismisses after AUTO_DISMISS_SECONDS.
 * Stacks with other toasts from NotificationManager.
 */
public class SignalToast extends JWindow implements DismissibleToast {

    private static final int WIDTH              = 340;
    private static final int HEIGHT             = 260;
    private static final int AUTO_DISMISS_SEC   = 20;
    private static final int TIMER_BAR_HEIGHT   = 4;

    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "toast-dismiss");
                t.setDaemon(true);
                return t;
            });

    private ScheduledFuture<?> dismissFuture;
    private Runnable onDismiss;
    private int remainingSec = AUTO_DISMISS_SEC;
    private final JProgressBar timerBar;

    public SignalToast(OptionSuggestion suggestion) {
        setSize(WIDTH, HEIGHT);
        setAlwaysOnTop(true);

        // ── Root panel ──
        JPanel root = new JPanel(new BorderLayout(0, 0));
        root.setBackground(KiteTheme.CARD_BG);
        root.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(signalColor(suggestion), 1),
                new EmptyBorder(0, 0, 0, 0)));
        setContentPane(root);

        // ── Header bar ──
        root.add(buildHeader(suggestion), BorderLayout.NORTH);

        // ── Strike table ──
        root.add(buildStrikePanel(suggestion), BorderLayout.CENTER);

        // ── Bottom: timer bar + close button ──
        timerBar = new JProgressBar(0, AUTO_DISMISS_SEC);
        timerBar.setValue(AUTO_DISMISS_SEC);
        timerBar.setForeground(signalColor(suggestion));
        timerBar.setBackground(KiteTheme.PANEL_BG);
        timerBar.setBorderPainted(false);
        timerBar.setPreferredSize(new Dimension(WIDTH, TIMER_BAR_HEIGHT));

        JPanel bottomPanel = new JPanel(new BorderLayout());
        bottomPanel.setBackground(KiteTheme.CARD_BG);
        bottomPanel.add(timerBar, BorderLayout.CENTER);
        root.add(bottomPanel, BorderLayout.SOUTH);

        // Click anywhere to dismiss
        root.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { dismiss(); }
        });
    }

    private JPanel buildHeader(OptionSuggestion s) {
        SignalPoint sig = s.getSignal();
        boolean isBuy   = sig.isBuy();
        Color   color   = signalColor(s);

        JPanel header = new JPanel(new BorderLayout(8, 0));
        header.setBackground(color.darker().darker());
        header.setBorder(new EmptyBorder(10, 14, 10, 10));

        // Icon + direction
        JLabel iconLabel = new JLabel(isBuy ? "▲  BUY SIGNAL" : "▼  SELL SIGNAL");
        iconLabel.setFont(new Font("Segoe UI", Font.BOLD, 14));
        iconLabel.setForeground(Color.WHITE);
        header.add(iconLabel, BorderLayout.WEST);

        // Symbol + type badge
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        right.setOpaque(false);

        JLabel symbolLbl = new JLabel(s.getSymbol().replace(".NS","").replace(".BO",""));
        symbolLbl.setFont(new Font("Segoe UI", Font.BOLD, 12));
        symbolLbl.setForeground(Color.WHITE);

        JLabel typeLbl = new JLabel(sig.label());
        typeLbl.setFont(new Font("Segoe UI", Font.PLAIN, 10));
        typeLbl.setForeground(new Color(0xFF, 0xFF, 0xFF, 180));
        typeLbl.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0xFF, 0xFF, 0xFF, 100)),
                new EmptyBorder(1, 5, 1, 5)));

        JButton closeBtn = new JButton("✕");
        closeBtn.setFont(new Font("Segoe UI", Font.PLAIN, 10));
        closeBtn.setForeground(new Color(0xFF, 0xFF, 0xFF, 160));
        closeBtn.setBackground(new Color(0, 0, 0, 0));
        closeBtn.setBorderPainted(false);
        closeBtn.setFocusPainted(false);
        closeBtn.setContentAreaFilled(false);
        closeBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        closeBtn.addActionListener(e -> dismiss());

        right.add(symbolLbl);
        right.add(typeLbl);
        right.add(closeBtn);
        header.add(right, BorderLayout.EAST);

        // Price line
        JPanel priceRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        priceRow.setOpaque(false);
        JLabel priceLbl = new JLabel("LTP: " + NumberFormatUtil.formatPrice(s.getUnderlyingPrice()));
        priceLbl.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        priceLbl.setForeground(new Color(0xFF, 0xFF, 0xFF, 200));
        JLabel expiryLbl = new JLabel("Expiry: " + s.getExpiryDate());
        expiryLbl.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        expiryLbl.setForeground(new Color(0xFF, 0xFF, 0xFF, 200));
        priceRow.add(priceLbl);
        priceRow.add(new JLabel("  ·  ") {{ setForeground(new Color(0xFF,0xFF,0xFF,100)); }});
        priceRow.add(expiryLbl);

        JPanel headerWrapper = new JPanel(new BorderLayout());
        headerWrapper.setBackground(color.darker().darker());
        headerWrapper.add(header, BorderLayout.NORTH);
        headerWrapper.add(priceRow, BorderLayout.SOUTH);
        headerWrapper.setBorder(new EmptyBorder(0, 0, 6, 0));
        return headerWrapper;
    }

    private JPanel buildStrikePanel(OptionSuggestion s) {
        JPanel panel = new JPanel();
        panel.setBackground(KiteTheme.CARD_BG);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBorder(new EmptyBorder(8, 14, 8, 14));

        // Column headers
        JPanel colHeader = makeRow(
                makeCell("Strike", KiteTheme.TEXT_MUTED, Font.BOLD, 10),
                makeCell(s.getOptionType().name(), signalColor(s), Font.BOLD, 10),
                makeCell("Δ Delta", KiteTheme.TEXT_MUTED, Font.BOLD, 10),
                makeCell("Risk", KiteTheme.TEXT_MUTED, Font.BOLD, 10));
        panel.add(colHeader);
        panel.add(Box.createVerticalStrut(4));

        JSeparator sep = new JSeparator();
        sep.setForeground(KiteTheme.BORDER);
        sep.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        panel.add(sep);
        panel.add(Box.createVerticalStrut(6));

        // Strike rows
        for (OptionSuggestion.StrikeLevel level : s.getStrikes()) {
            Color labelColor = level.getLabel().contains("ATM")
                    ? Color.WHITE : KiteTheme.TEXT_SECONDARY;
            Font  labelFont  = level.getLabel().contains("ATM")
                    ? new Font("Segoe UI", Font.BOLD, 12)
                    : new Font("Segoe UI", Font.PLAIN, 11);

            JPanel row = makeRow(
                    makeCell(level.getLabel(), labelColor, level.getLabel().contains("ATM") ? Font.BOLD : Font.PLAIN, 11),
                    makeStrikeCell(level.getStrike(), s.getOptionType(), signalColor(s)),
                    makeCell(String.format("%.2f", level.getApproxDelta()), KiteTheme.TEXT_SECONDARY, Font.PLAIN, 11),
                    makeCell(level.getRiskProfile(), riskColor(level.getRiskProfile()), Font.PLAIN, 10));
            panel.add(row);
            panel.add(Box.createVerticalStrut(5));

            // Show trading symbol under ATM row
            if (level.getLabel().equals("ATM") || level.getLabel().contains("ITM")) {
                JLabel tradingSymbol = new JLabel("  " + level.getTradingSymbol());
                tradingSymbol.setFont(new Font("Consolas", Font.PLAIN, 9));
                tradingSymbol.setForeground(KiteTheme.TEXT_MUTED);
                panel.add(tradingSymbol);
                panel.add(Box.createVerticalStrut(4));
            }
        }

        return panel;
    }

    private JPanel makeRow(JComponent... cells) {
        JPanel row = new JPanel(new GridLayout(1, cells.length, 8, 0));
        row.setOpaque(false);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
        for (JComponent c : cells) row.add(c);
        return row;
    }

    private JLabel makeCell(String text, Color color, int style, int size) {
        JLabel lbl = new JLabel(text);
        lbl.setFont(new Font("Segoe UI", style, size));
        lbl.setForeground(color);
        return lbl;
    }

    private JLabel makeStrikeCell(int strike, OptionSuggestion.OptionType type, Color color) {
        JLabel lbl = new JLabel(strike + " " + type.name());
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lbl.setForeground(color);
        return lbl;
    }

    private Color riskColor(String risk) {
        return switch (risk) {
            case "Conservative", "High Delta" -> new Color(0x80, 0xcb, 0xc4);
            case "Moderate"    -> new Color(0xff, 0xd5, 0x40);
            case "Aggressive"  -> new Color(0xff, 0x80, 0x40);
            default            -> KiteTheme.TEXT_SECONDARY;
        };
    }

    private Color signalColor(OptionSuggestion s) {
        return s.isBuy() ? KiteTheme.BULLISH : KiteTheme.BEARISH;
    }

    // ── Lifecycle ──────────────────────────────────────────────────────────

    public void setOnDismiss(Runnable r) {
        this.onDismiss = r;
    }

    public void startAutoDismiss() {
        // Tick every second, decrement timer bar
        dismissFuture = scheduler.scheduleAtFixedRate(() -> {
            remainingSec--;
            SwingUtilities.invokeLater(() -> timerBar.setValue(remainingSec));
            if (remainingSec <= 0) dismiss();
        }, 1, 1, TimeUnit.SECONDS);
    }

    public void dismiss() {
        if (dismissFuture != null) dismissFuture.cancel(false);
        scheduler.shutdown();
        SwingUtilities.invokeLater(() -> {
            setVisible(false);
            dispose();
            if (onDismiss != null) onDismiss.run();
        });
    }
}
