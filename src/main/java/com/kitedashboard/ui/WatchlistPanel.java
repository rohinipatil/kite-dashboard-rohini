package com.kitedashboard.ui;

import com.kitedashboard.event.StockUpdateEvent;
import com.kitedashboard.model.StockQuote;
import com.kitedashboard.model.WatchlistItem;
import com.kitedashboard.service.WatchlistService;
import com.kitedashboard.ui.theme.KiteTheme;
import com.kitedashboard.util.NumberFormatUtil;
import com.kitedashboard.util.SwingUtil;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class WatchlistPanel extends JPanel {

    private final WatchlistService watchlistService;
    private final DefaultListModel<WatchlistItem> listModel = new DefaultListModel<>();
    private final JList<WatchlistItem> list = new JList<>(listModel);
    private final Map<String, StockQuote> latestQuotes = new ConcurrentHashMap<>();
    private Consumer<String> onSymbolSelected;

    public WatchlistPanel(WatchlistService watchlistService) {
        this.watchlistService = watchlistService;
        setLayout(new BorderLayout());
        setBackground(KiteTheme.SIDEBAR_BG);
        setPreferredSize(new Dimension(220, 0));
        setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, KiteTheme.BORDER));

        buildHeader();
        buildList();
        buildAddField();
        refresh();
    }

    private void buildHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(KiteTheme.HEADER_BG);
        header.setBorder(new EmptyBorder(10, 10, 10, 10));

        JLabel title = new JLabel("WATCHLIST");
        title.setFont(KiteTheme.FONT_SMALL);
        title.setForeground(KiteTheme.TEXT_MUTED);
        header.add(title, BorderLayout.WEST);

        add(header, BorderLayout.NORTH);
    }

    private void buildList() {
        list.setBackground(KiteTheme.SIDEBAR_BG);
        list.setForeground(KiteTheme.TEXT_PRIMARY);
        list.setSelectionBackground(KiteTheme.SELECTED_BG);
        list.setSelectionForeground(KiteTheme.TEXT_PRIMARY);
        list.setFixedCellHeight(56);
        list.setCellRenderer(new WatchlistCellRenderer());
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                WatchlistItem item = list.getSelectedValue();
                if (item != null && onSymbolSelected != null) {
                    onSymbolSelected.accept(item.getSymbol());
                }
            }
        });

        // Right-click context menu
        JPopupMenu popupMenu = new JPopupMenu();
        popupMenu.setBackground(KiteTheme.CARD_BG);
        JMenuItem removeItem = new JMenuItem("Remove from watchlist");
        removeItem.setBackground(KiteTheme.CARD_BG);
        removeItem.setForeground(KiteTheme.BEARISH_LIGHT);
        removeItem.addActionListener(e -> {
            WatchlistItem selected = list.getSelectedValue();
            if (selected != null) {
                watchlistService.remove(selected.getSymbol());
                refresh();
            }
        });
        popupMenu.add(removeItem);
        list.setComponentPopupMenu(popupMenu);

        JScrollPane scroll = new JScrollPane(list);
        SwingUtil.applyDarkStyle(scroll, KiteTheme.SIDEBAR_BG);
        add(scroll, BorderLayout.CENTER);
    }

    private void buildAddField() {
        JPanel addPanel = new JPanel(new BorderLayout(4, 0));
        addPanel.setBackground(KiteTheme.HEADER_BG);
        addPanel.setBorder(new EmptyBorder(8, 8, 8, 8));

        JTextField symbolField = new JTextField();
        symbolField.setBackground(KiteTheme.CARD_BG);
        symbolField.setForeground(KiteTheme.TEXT_PRIMARY);
        symbolField.setCaretColor(KiteTheme.ACCENT_BLUE);
        symbolField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(KiteTheme.BORDER),
                new EmptyBorder(4, 6, 4, 6)));
        symbolField.setFont(KiteTheme.FONT_SMALL);
        symbolField.putClientProperty("JTextField.placeholderText", "Add symbol...");

        JButton addBtn = new JButton("+");
        addBtn.setBackground(KiteTheme.ACCENT_BLUE.darker());
        addBtn.setForeground(KiteTheme.TEXT_PRIMARY);
        addBtn.setBorder(new EmptyBorder(4, 10, 4, 10));
        addBtn.setFocusPainted(false);
        addBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        Runnable addAction = () -> {
            String sym = symbolField.getText().trim().toUpperCase();
            if (!sym.isEmpty()) {
                watchlistService.add(sym);
                symbolField.setText("");
                refresh();
            }
        };

        addBtn.addActionListener(e -> addAction.run());
        symbolField.addActionListener(e -> addAction.run());

        addPanel.add(symbolField, BorderLayout.CENTER);
        addPanel.add(addBtn, BorderLayout.EAST);
        add(addPanel, BorderLayout.SOUTH);
    }

    public void refresh() {
        SwingUtil.runOnEDT(() -> {
            List<WatchlistItem> items = watchlistService.getItems();
            listModel.clear();
            for (WatchlistItem item : items) {
                listModel.addElement(item);
            }
        });
    }

    public void onQuoteUpdate(StockUpdateEvent event) {
        latestQuotes.put(event.getSymbol(), event.getQuote());
        SwingUtil.runOnEDT(() -> list.repaint());
    }

    public void setOnSymbolSelected(Consumer<String> consumer) {
        this.onSymbolSelected = consumer;
    }

    // ---- Cell Renderer ----
    private class WatchlistCellRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value,
                int index, boolean isSelected, boolean cellHasFocus) {
            JPanel cell = new JPanel(new BorderLayout(8, 2));
            cell.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, KiteTheme.BORDER),
                    new EmptyBorder(6, 12, 6, 12)));
            cell.setBackground(isSelected ? KiteTheme.SELECTED_BG : KiteTheme.SIDEBAR_BG);

            WatchlistItem item = (WatchlistItem) value;
            StockQuote quote = latestQuotes.get(item.getSymbol());

            JLabel symbolLbl = new JLabel(item.getSymbol());
            symbolLbl.setFont(KiteTheme.FONT_SYMBOL);
            symbolLbl.setForeground(KiteTheme.TEXT_PRIMARY);

            JLabel exchangeLbl = new JLabel(item.getExchange());
            exchangeLbl.setFont(KiteTheme.FONT_SMALL);
            exchangeLbl.setForeground(KiteTheme.TEXT_MUTED);

            JPanel leftPanel = new JPanel(new GridLayout(2, 1));
            leftPanel.setOpaque(false);
            leftPanel.add(symbolLbl);
            leftPanel.add(exchangeLbl);
            cell.add(leftPanel, BorderLayout.WEST);

            if (quote != null) {
                JPanel rightPanel = new JPanel(new GridLayout(2, 1));
                rightPanel.setOpaque(false);

                JLabel priceLbl = new JLabel(NumberFormatUtil.formatPrice(quote.getPrice()), SwingConstants.RIGHT);
                priceLbl.setFont(KiteTheme.FONT_MEDIUM);
                Color priceColor = quote.isUp() ? KiteTheme.BULLISH : KiteTheme.BEARISH;
                priceLbl.setForeground(priceColor);

                JLabel changeLbl = new JLabel(NumberFormatUtil.formatChangePercent(quote.changePercent()), SwingConstants.RIGHT);
                changeLbl.setFont(KiteTheme.FONT_SMALL);
                changeLbl.setForeground(priceColor);

                rightPanel.add(priceLbl);
                rightPanel.add(changeLbl);
                cell.add(rightPanel, BorderLayout.EAST);
            }

            return cell;
        }
    }
}
