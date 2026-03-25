package com.kitedashboard.ui;

import com.kitedashboard.event.StockUpdateEvent;
import com.kitedashboard.model.StockQuote;
import com.kitedashboard.ui.theme.KiteTheme;
import com.kitedashboard.util.DateTimeUtil;
import com.kitedashboard.util.NumberFormatUtil;
import com.kitedashboard.util.SwingUtil;

import java.time.ZonedDateTime;

import javax.swing.*;
import java.awt.*;

public class QuoteHeaderPanel extends JPanel {

    private final JLabel symbolLabel    = new JLabel("---");
    private final JLabel priceLabel     = new JLabel("$0.00");
    private final JLabel changeLabel    = new JLabel("+0.00");
    private final JLabel pctLabel       = new JLabel("(+0.00%)");
    private final JLabel openLabel      = new JLabel("O: --");
    private final JLabel highLabel      = new JLabel("H: --");
    private final JLabel lowLabel       = new JLabel("L: --");
    private final JLabel volumeLabel    = new JLabel("V: --");
    private final JLabel statusLabel    = new JLabel("● LIVE");

    public QuoteHeaderPanel() {
        setBackground(KiteTheme.HEADER_BG);
        setPreferredSize(new Dimension(0, 70));
        setLayout(new FlowLayout(FlowLayout.LEFT, 20, 10));
        setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, KiteTheme.BORDER));

        symbolLabel.setFont(KiteTheme.FONT_SYMBOL);
        symbolLabel.setForeground(KiteTheme.ACCENT_BLUE);

        priceLabel.setFont(KiteTheme.FONT_PRICE);
        priceLabel.setForeground(KiteTheme.TEXT_PRIMARY);

        changeLabel.setFont(KiteTheme.FONT_MEDIUM);
        changeLabel.setForeground(KiteTheme.BULLISH);

        pctLabel.setFont(KiteTheme.FONT_MEDIUM);
        pctLabel.setForeground(KiteTheme.BULLISH);

        openLabel.setFont(KiteTheme.FONT_SMALL);
        openLabel.setForeground(KiteTheme.TEXT_SECONDARY);
        highLabel.setFont(KiteTheme.FONT_SMALL);
        highLabel.setForeground(KiteTheme.BULLISH_LIGHT);
        lowLabel.setFont(KiteTheme.FONT_SMALL);
        lowLabel.setForeground(KiteTheme.BEARISH_LIGHT);
        volumeLabel.setFont(KiteTheme.FONT_SMALL);
        volumeLabel.setForeground(KiteTheme.TEXT_SECONDARY);

        statusLabel.setFont(KiteTheme.FONT_SMALL);
        boolean open = DateTimeUtil.isMarketOpen(ZonedDateTime.now(DateTimeUtil.IST));
        statusLabel.setText(open ? "● LIVE" : "● CLOSED");
        statusLabel.setForeground(open ? KiteTheme.BULLISH : KiteTheme.TEXT_MUTED);

        add(symbolLabel);
        add(priceLabel);
        add(changeLabel);
        add(pctLabel);
        add(Box.createHorizontalStrut(10));
        add(openLabel);
        add(highLabel);
        add(lowLabel);
        add(volumeLabel);
        add(Box.createHorizontalStrut(20));
        add(statusLabel);
    }

    public void update(StockUpdateEvent event) {
        SwingUtil.runOnEDT(() -> applyQuote(event.getSymbol(), event.getQuote()));
    }

    private void applyQuote(String symbol, StockQuote q) {
        symbolLabel.setText(symbol);
        priceLabel.setText(NumberFormatUtil.formatPrice(q.getPrice()));

        double change = q.change();
        double pct = q.changePercent();
        Color color = change >= 0 ? KiteTheme.BULLISH : KiteTheme.BEARISH;

        changeLabel.setText(NumberFormatUtil.formatChange(change));
        changeLabel.setForeground(color);
        pctLabel.setText("(" + NumberFormatUtil.formatChangePercent(pct) + ")");
        pctLabel.setForeground(color);
        priceLabel.setForeground(color);

        openLabel.setText("O: " + NumberFormatUtil.formatPrice(q.getOpen()));
        highLabel.setText("H: " + NumberFormatUtil.formatPrice(q.getHigh()));
        lowLabel.setText("L: " + NumberFormatUtil.formatPrice(q.getLow()));
        volumeLabel.setText("V: " + NumberFormatUtil.formatVolume(q.getVolume()));

        repaint();
    }

    public void setSymbol(String symbol) {
        symbolLabel.setText(symbol);
        priceLabel.setText("Loading...");
        priceLabel.setForeground(KiteTheme.TEXT_SECONDARY);
        changeLabel.setText("");
        pctLabel.setText("");
    }
}
