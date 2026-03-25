package com.kitedashboard.ui;

import com.kitedashboard.ui.theme.KiteTheme;

import javax.swing.*;
import java.awt.*;

public class MainFrame extends JFrame {

    public MainFrame(DashboardPanel dashboardPanel) {
        super("Kite Dashboard — Stock Analyzer");

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1400, 850);
        setMinimumSize(new Dimension(900, 600));
        setLocationRelativeTo(null);
        getContentPane().setBackground(KiteTheme.BACKGROUND);

        setContentPane(dashboardPanel);

        // Application icon
        setIconImage(createAppIcon());
    }

    private Image createAppIcon() {
        // Simple programmatic icon — replace with an actual icon file if available
        Image img = new java.awt.image.BufferedImage(32, 32, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = (Graphics2D) img.getGraphics();
        g.setColor(KiteTheme.ACCENT_BLUE);
        g.fillRoundRect(0, 0, 32, 32, 8, 8);
        g.setColor(KiteTheme.BULLISH);
        g.setStroke(new BasicStroke(2.5f));
        // Simple chart line
        int[] xPts = {2, 8, 14, 20, 26, 30};
        int[] yPts = {24, 18, 20, 10, 14, 6};
        g.drawPolyline(xPts, yPts, xPts.length);
        g.dispose();
        return img;
    }
}
