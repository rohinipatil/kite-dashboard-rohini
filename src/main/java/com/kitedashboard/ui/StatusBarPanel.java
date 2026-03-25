package com.kitedashboard.ui;

import com.kitedashboard.ui.theme.KiteTheme;

import com.kitedashboard.util.DateTimeUtil;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class StatusBarPanel extends JPanel {

    private final JLabel statusLabel = new JLabel("Ready");
    private final JLabel clockLabel  = new JLabel();
    private final JLabel apiKeyLabel;

    public StatusBarPanel(boolean isDemoKey) {
        setBackground(KiteTheme.HEADER_BG);
        setPreferredSize(new Dimension(0, 24));
        setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, KiteTheme.BORDER));
        setLayout(new BorderLayout());

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 2));
        left.setOpaque(false);
        statusLabel.setFont(KiteTheme.FONT_SMALL);
        statusLabel.setForeground(KiteTheme.TEXT_MUTED);
        left.add(statusLabel);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 2));
        right.setOpaque(false);

        if (isDemoKey) {
            apiKeyLabel = new JLabel("● Demo mode — offline data");
            apiKeyLabel.setFont(KiteTheme.FONT_SMALL);
            apiKeyLabel.setForeground(new Color(0xffab40));
            right.add(apiKeyLabel);
        } else {
            apiKeyLabel = null;
        }

        clockLabel.setFont(KiteTheme.FONT_MONO);
        clockLabel.setForeground(KiteTheme.TEXT_MUTED);
        right.add(clockLabel);

        add(left, BorderLayout.WEST);
        add(right, BorderLayout.EAST);

        startClock();
    }

    private void startClock() {
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm:ss z");
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "clock");
            t.setDaemon(true);
            return t;
        });
        scheduler.scheduleAtFixedRate(() -> SwingUtilities.invokeLater(() -> {
            ZonedDateTime now = ZonedDateTime.now(DateTimeUtil.IST);
            clockLabel.setText(now.format(fmt));
            if (DateTimeUtil.isMarketOpen(now)) {
                statusLabel.setText("● NSE/BSE Market Open");
                statusLabel.setForeground(new Color(0x00c853));
            } else {
                statusLabel.setText("● Market Closed  (Mon–Fri 9:15–15:30 IST)");
                statusLabel.setForeground(new Color(0x9e9e9e));
            }
        }), 0, 1, TimeUnit.SECONDS);
    }

    public void setStatus(String msg) {
        SwingUtilities.invokeLater(() -> statusLabel.setText(msg));
    }
}
