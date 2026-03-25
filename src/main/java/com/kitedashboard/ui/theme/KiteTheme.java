package com.kitedashboard.ui.theme;

import java.awt.*;

public final class KiteTheme {

    // Background colors
    public static final Color BACKGROUND       = new Color(0x1a1a2e);
    public static final Color PANEL_BG         = new Color(0x16213e);
    public static final Color SIDEBAR_BG       = new Color(0x0f3460);
    public static final Color HEADER_BG        = new Color(0x0d0d1a);
    public static final Color CARD_BG          = new Color(0x1e2a4a);
    public static final Color HOVER_BG         = new Color(0x233566);
    public static final Color SELECTED_BG      = new Color(0x2d4a8a);

    // Text colors
    public static final Color TEXT_PRIMARY     = new Color(0xe0e0e0);
    public static final Color TEXT_SECONDARY   = new Color(0x9e9e9e);
    public static final Color TEXT_MUTED       = new Color(0x666680);

    // Accent colors
    public static final Color ACCENT_BLUE      = new Color(0x4fc3f7);
    public static final Color ACCENT_PURPLE    = new Color(0xb39ddb);

    // Market colors
    public static final Color BULLISH          = new Color(0x00c853);   // Green
    public static final Color BEARISH          = new Color(0xff1744);   // Red
    public static final Color BULLISH_LIGHT    = new Color(0x69f0ae);
    public static final Color BEARISH_LIGHT    = new Color(0xff5252);
    public static final Color VOLUME_UP        = new Color(0x00, 0xc8, 0x53, 180);
    public static final Color VOLUME_DOWN      = new Color(0xff, 0x17, 0x44, 180);

    // Indicator colors
    public static final Color SMA_COLOR        = new Color(0xffeb3b);   // Yellow
    public static final Color EMA_COLOR        = new Color(0xff9800);   // Orange
    public static final Color BB_UPPER_COLOR   = new Color(0x4dd0e1);
    public static final Color BB_MID_COLOR     = new Color(0x7986cb);
    public static final Color BB_LOWER_COLOR   = new Color(0x4dd0e1);
    public static final Color MACD_COLOR       = new Color(0x4fc3f7);
    public static final Color MACD_SIGNAL_COLOR = new Color(0xff9800);
    public static final Color RSI_COLOR        = new Color(0xce93d8);

    // Border
    public static final Color BORDER           = new Color(0x2a3a5c);

    // Fonts
    public static final Font FONT_LARGE   = new Font("Segoe UI", Font.BOLD, 22);
    public static final Font FONT_MEDIUM  = new Font("Segoe UI", Font.PLAIN, 14);
    public static final Font FONT_SMALL   = new Font("Segoe UI", Font.PLAIN, 12);
    public static final Font FONT_MONO    = new Font("Consolas", Font.PLAIN, 12);
    public static final Font FONT_SYMBOL  = new Font("Segoe UI", Font.BOLD, 14);
    public static final Font FONT_PRICE   = new Font("Segoe UI", Font.BOLD, 26);

    private KiteTheme() {}

    public static void applyGlobalDefaults() {
        javax.swing.UIManager.put("Panel.background", BACKGROUND);
        javax.swing.UIManager.put("Label.foreground", TEXT_PRIMARY);
        javax.swing.UIManager.put("Button.background", CARD_BG);
        javax.swing.UIManager.put("Button.foreground", TEXT_PRIMARY);
        javax.swing.UIManager.put("TextField.background", CARD_BG);
        javax.swing.UIManager.put("TextField.foreground", TEXT_PRIMARY);
        javax.swing.UIManager.put("TextField.caretForeground", ACCENT_BLUE);
        javax.swing.UIManager.put("ComboBox.background", CARD_BG);
        javax.swing.UIManager.put("ComboBox.foreground", TEXT_PRIMARY);
        javax.swing.UIManager.put("ScrollBar.background", PANEL_BG);
        javax.swing.UIManager.put("ScrollBar.thumb", CARD_BG);
        javax.swing.UIManager.put("List.background", SIDEBAR_BG);
        javax.swing.UIManager.put("List.foreground", TEXT_PRIMARY);
        javax.swing.UIManager.put("List.selectionBackground", SELECTED_BG);
        javax.swing.UIManager.put("List.selectionForeground", TEXT_PRIMARY);
        javax.swing.UIManager.put("ToolTip.background", CARD_BG);
        javax.swing.UIManager.put("ToolTip.foreground", TEXT_PRIMARY);
    }
}
