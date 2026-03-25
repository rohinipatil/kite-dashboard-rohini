package com.kitedashboard.ui;

import com.kitedashboard.ui.theme.KiteTheme;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.function.BiConsumer;

public class ToolbarPanel extends JPanel {

    private final JComboBox<String> intervalCombo;
    private BiConsumer<String, String> onIntervalChanged;   // (symbol, interval)
    private String currentSymbol = "";

    public ToolbarPanel() {
        setBackground(KiteTheme.PANEL_BG);
        setBorder(new EmptyBorder(6, 10, 6, 10));
        setLayout(new FlowLayout(FlowLayout.LEFT, 8, 2));
        setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, KiteTheme.BORDER));

        // Timeframe buttons
        String[] intervals = {"1min", "5min", "15min", "30min", "60min", "1D"};
        ButtonGroup btnGroup = new ButtonGroup();
        for (String interval : intervals) {
            JToggleButton btn = createIntervalButton(interval);
            btnGroup.add(btn);
            add(btn);
            if (interval.equals("5min")) btn.setSelected(true);
        }

        add(Box.createHorizontalStrut(20));

        // Indicator config button
        JButton indBtn = createFlatButton("Indicators");
        indBtn.addActionListener(e -> showIndicatorConfig());
        add(indBtn);

        // Label for current symbol
        intervalCombo = null;  // unused, kept for future
    }

    private JToggleButton createIntervalButton(String text) {
        JToggleButton btn = new JToggleButton(text);
        btn.setFont(KiteTheme.FONT_SMALL);
        btn.setForeground(KiteTheme.TEXT_SECONDARY);
        btn.setBackground(KiteTheme.CARD_BG);
        btn.setFocusPainted(false);
        btn.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(KiteTheme.BORDER),
                new EmptyBorder(3, 8, 3, 8)));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        btn.addActionListener(e -> {
            if (btn.isSelected() && onIntervalChanged != null) {
                onIntervalChanged.accept(currentSymbol, text);
            }
        });

        // Style selected state
        btn.addChangeListener(e -> {
            if (btn.isSelected()) {
                btn.setBackground(KiteTheme.SELECTED_BG);
                btn.setForeground(KiteTheme.TEXT_PRIMARY);
            } else {
                btn.setBackground(KiteTheme.CARD_BG);
                btn.setForeground(KiteTheme.TEXT_SECONDARY);
            }
        });

        return btn;
    }

    private JButton createFlatButton(String text) {
        JButton btn = new JButton(text);
        btn.setFont(KiteTheme.FONT_SMALL);
        btn.setForeground(KiteTheme.ACCENT_BLUE);
        btn.setBackground(KiteTheme.CARD_BG);
        btn.setFocusPainted(false);
        btn.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(KiteTheme.BORDER),
                new EmptyBorder(3, 8, 3, 8)));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    private void showIndicatorConfig() {
        JOptionPane.showMessageDialog(this,
                "Indicator configuration dialog coming soon.\n" +
                "Edit IndicatorConfig in IndicatorConfigDialog.java",
                "Indicators", JOptionPane.INFORMATION_MESSAGE);
    }

    public void setCurrentSymbol(String symbol) {
        this.currentSymbol = symbol;
    }

    public void setOnIntervalChanged(BiConsumer<String, String> consumer) {
        this.onIntervalChanged = consumer;
    }
}
