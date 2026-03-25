package com.kitedashboard.util;

import javax.swing.*;
import java.awt.*;

public final class SwingUtil {

    private SwingUtil() {}

    public static void runOnEDT(Runnable r) {
        if (SwingUtilities.isEventDispatchThread()) {
            r.run();
        } else {
            SwingUtilities.invokeLater(r);
        }
    }

    public static void setBackground(Component c, Color color) {
        c.setBackground(color);
        if (c instanceof JComponent jc) {
            jc.setOpaque(true);
        }
    }

    public static JLabel makeBold(JLabel label) {
        label.setFont(label.getFont().deriveFont(Font.BOLD));
        return label;
    }

    public static JLabel makeLabel(String text, int fontSize, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(new Font("Segoe UI", Font.PLAIN, fontSize));
        label.setForeground(color);
        return label;
    }

    public static JLabel makeBoldLabel(String text, int fontSize, Color color) {
        JLabel label = makeLabel(text, fontSize, color);
        label.setFont(label.getFont().deriveFont(Font.BOLD));
        return label;
    }

    public static void applyDarkStyle(JScrollPane scrollPane, Color bg) {
        scrollPane.getViewport().setBackground(bg);
        scrollPane.setBackground(bg);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.getVerticalScrollBar().setBackground(bg);
    }
}
