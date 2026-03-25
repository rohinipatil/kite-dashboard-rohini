package com.kitedashboard.ui.notification;

import com.kitedashboard.analysis.signals.OpeningRangeResult;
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
 * Pop-up toast for Opening Range Breakout signals.
 *
 * Shows:
 *  - Direction (BUY/SELL) + symbol
 *  - ORB range (High / Low)
 *  - Trade plan: Entry, Stop Loss, Target 1, Target 2
 *  - Risk % per trade
 *  - Auto-dismisses after 25 seconds
 */
public class OrbToast extends JWindow implements DismissibleToast {

    private static final int WIDTH            = 320;
    private static final int HEIGHT           = 220;
    private static final int AUTO_DISMISS_SEC = 25;
    private static final int TIMER_BAR_HEIGHT = 4;

    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "orb-toast-dismiss");
                t.setDaemon(true);
                return t;
            });

    private ScheduledFuture<?> dismissFuture;
    private Runnable onDismiss;
    private int remainingSec = AUTO_DISMISS_SEC;
    private final JProgressBar timerBar;

    public OrbToast(String symbol, OpeningRangeResult orb) {
        setSize(WIDTH, HEIGHT);
        setAlwaysOnTop(true);

        OpeningRangeResult.TradePlan plan = orb.getTradePlan();
        boolean isBuy = plan != null && "BUY".equals(plan.getDirection());
        Color signalColor = isBuy ? KiteTheme.BULLISH : KiteTheme.BEARISH;

        JPanel root = new JPanel(new BorderLayout(0, 0));
        root.setBackground(KiteTheme.CARD_BG);
        root.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(signalColor, 2),
                new EmptyBorder(0, 0, 0, 0)));
        setContentPane(root);

        // ── Header ──
        root.add(buildHeader(symbol, orb, isBuy, signalColor), BorderLayout.NORTH);

        // ── Trade plan body ──
        if (plan != null) {
            root.add(buildPlanPanel(plan, signalColor), BorderLayout.CENTER);
        }

        // ── Timer bar ──
        timerBar = new JProgressBar(0, AUTO_DISMISS_SEC);
        timerBar.setValue(AUTO_DISMISS_SEC);
        timerBar.setForeground(signalColor);
        timerBar.setBackground(KiteTheme.PANEL_BG);
        timerBar.setBorderPainted(false);
        timerBar.setPreferredSize(new Dimension(WIDTH, TIMER_BAR_HEIGHT));
        root.add(timerBar, BorderLayout.SOUTH);

        // Click anywhere to dismiss
        root.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { dismiss(); }
        });
    }

    private JPanel buildHeader(String symbol, OpeningRangeResult orb,
                               boolean isBuy, Color signalColor) {
        JPanel header = new JPanel(new BorderLayout(8, 0));
        header.setBackground(signalColor.darker().darker());
        header.setBorder(new EmptyBorder(10, 14, 10, 12));

        // Direction label
        JLabel dirLabel = new JLabel(isBuy ? "▲  ORB BUY SIGNAL" : "▼  ORB SELL SIGNAL");
        dirLabel.setFont(new Font("Segoe UI", Font.BOLD, 13));
        dirLabel.setForeground(Color.WHITE);
        header.add(dirLabel, BorderLayout.WEST);

        // Symbol + close button on right
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);

        String cleanSym = symbol.replace(".NS", "").replace(".BO", "");
        JLabel symLabel = new JLabel(cleanSym);
        symLabel.setFont(new Font("Segoe UI", Font.BOLD, 12));
        symLabel.setForeground(Color.WHITE);

        JLabel badge = new JLabel("ORB");
        badge.setFont(new Font("Segoe UI", Font.PLAIN, 9));
        badge.setForeground(new Color(0xFF, 0xFF, 0xFF, 180));
        badge.setBorder(BorderFactory.createCompoundBorder(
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

        right.add(symLabel);
        right.add(badge);
        right.add(closeBtn);
        header.add(right, BorderLayout.EAST);

        // ORB range sub-row
        JPanel rangeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        rangeRow.setOpaque(false);
        rangeRow.add(makeLabel("ORB High: " + NumberFormatUtil.formatPrice(orb.getOrbHigh()),
                new Color(0x80, 0xcb, 0xc4)));
        rangeRow.add(makeLabel("  ·  ", new Color(0xFF,0xFF,0xFF,80)));
        rangeRow.add(makeLabel("ORB Low: " + NumberFormatUtil.formatPrice(orb.getOrbLow()),
                new Color(0xef, 0x9a, 0x9a)));

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBackground(signalColor.darker().darker());
        wrapper.add(header, BorderLayout.NORTH);
        wrapper.add(rangeRow, BorderLayout.SOUTH);
        wrapper.setBorder(new EmptyBorder(0, 0, 4, 0));
        return wrapper;
    }

    private JPanel buildPlanPanel(OpeningRangeResult.TradePlan plan, Color signalColor) {
        JPanel panel = new JPanel();
        panel.setBackground(KiteTheme.CARD_BG);
        panel.setLayout(new GridLayout(4, 2, 8, 6));
        panel.setBorder(new EmptyBorder(10, 16, 10, 16));

        Color entryColor  = signalColor;
        Color slColor     = new Color(0xff, 0x17, 0x44, 220);
        Color targetColor = new Color(0x00, 0xc8, 0x53, 220);
        Color riskColor   = new Color(0xff, 0xd5, 0x40, 200);

        panel.add(makeLabel("Entry:", KiteTheme.TEXT_MUTED));
        panel.add(makeLabel(NumberFormatUtil.formatPrice(plan.getEntry()), entryColor, Font.BOLD, 12));

        panel.add(makeLabel("Stop Loss:", KiteTheme.TEXT_MUTED));
        panel.add(makeLabel(NumberFormatUtil.formatPrice(plan.getStopLoss()), slColor, Font.BOLD, 12));

        panel.add(makeLabel("Target 1 (1.5R):", KiteTheme.TEXT_MUTED));
        panel.add(makeLabel(NumberFormatUtil.formatPrice(plan.getTarget1()), targetColor, Font.BOLD, 12));

        panel.add(makeLabel("Target 2 (2R):", KiteTheme.TEXT_MUTED));
        panel.add(makeLabel(NumberFormatUtil.formatPrice(plan.getTarget2()), targetColor, Font.BOLD, 12));

        JPanel outer = new JPanel(new BorderLayout());
        outer.setBackground(KiteTheme.CARD_BG);
        outer.add(panel, BorderLayout.CENTER);

        // Risk % footer
        JLabel riskLbl = new JLabel("  Risk: " + String.format("%.2f", plan.getRisk())
                + "  (" + String.format("%.2f", plan.getRiskPercent()) + "%)");
        riskLbl.setFont(new Font("Segoe UI", Font.PLAIN, 10));
        riskLbl.setForeground(riskColor);
        riskLbl.setBorder(new EmptyBorder(0, 0, 6, 0));
        outer.add(riskLbl, BorderLayout.SOUTH);

        return outer;
    }

    private JLabel makeLabel(String text, Color color) {
        return makeLabel(text, color, Font.PLAIN, 11);
    }

    private JLabel makeLabel(String text, Color color, int style, int size) {
        JLabel lbl = new JLabel(text);
        lbl.setFont(new Font("Segoe UI", style, size));
        lbl.setForeground(color);
        return lbl;
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    public void setOnDismiss(Runnable r) {
        this.onDismiss = r;
    }

    public void startAutoDismiss() {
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
