package com.kitedashboard.ui.notification;

import com.kitedashboard.analysis.options.OptionSuggestion;
import com.kitedashboard.analysis.options.StrikeCalculator;
import com.kitedashboard.analysis.signals.MarketBreakResult;
import com.kitedashboard.analysis.signals.OpeningRangeResult;
import com.kitedashboard.analysis.signals.SignalPoint;
import com.kitedashboard.cache.QuoteCache;
import lombok.extern.slf4j.Slf4j;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages signal pop-up toasts.
 *
 * - Tracks the last signal seen per symbol to avoid duplicate popups.
 * - Stacks toasts from bottom-right; repositions when one is dismissed.
 * - Maximum 4 toasts visible at a time.
 */
@Slf4j
public class NotificationManager {

    private static final int MARGIN        = 16;
    private static final int TOAST_HEIGHT  = 265;
    private static final int MAX_TOASTS    = 4;

    private final StrikeCalculator strikeCalculator = new StrikeCalculator();
    private final QuoteCache quoteCache;

    // Last signal timestamp per symbol — prevents re-popping for the same signal
    private final Map<String, Long> lastSignalTime = new ConcurrentHashMap<>();

    // Active toasts in stack order (bottom = index 0)
    private final List<DismissibleToast> activeToasts = new ArrayList<>();

    public NotificationManager(QuoteCache quoteCache) {
        this.quoteCache = quoteCache;
    }

    /**
     * Called after each signal computation cycle.
     * Shows a popup if a new signal was detected since last check.
     */
    public void onSignalResult(MarketBreakResult result) {
        if (result == null || result.latestSignal() == null) return;

        SignalPoint latest = result.latestSignal();
        long latestEpoch   = latest.timestamp().toInstant().toEpochMilli();

        Long lastSeen = lastSignalTime.get(result.symbol());
        if (lastSeen != null && lastSeen >= latestEpoch) return; // already shown
        lastSignalTime.put(result.symbol(), latestEpoch);

        // Get current price
        double ltp = quoteCache.get(result.symbol())
                .map(q -> q.getPrice())
                .orElse(latest.price());

        OptionSuggestion suggestion = strikeCalculator.suggest(latest, result.symbol(), ltp);
        SwingUtilities.invokeLater(() -> showToast(suggestion));
    }

    /**
     * Called after each ORB computation cycle.
     * Shows an ORB trade plan popup when a fresh breakout signal fires.
     */
    public void onOrbResult(String symbol, OpeningRangeResult orb) {
        if (orb == null || !orb.isBreakoutFired() || orb.getTradePlan() == null) return;
        if (orb.getSignal() == null) return;

        long latestEpoch = orb.getSignal().timestamp().toInstant().toEpochMilli();
        String orbKey    = symbol + "_ORB";
        Long lastSeen    = lastSignalTime.get(orbKey);
        if (lastSeen != null && lastSeen >= latestEpoch) return;
        lastSignalTime.put(orbKey, latestEpoch);

        log.info("ORB popup: {} {} entry={} SL={} T1={} T2={}",
                symbol, orb.getTradePlan().getDirection(),
                orb.getTradePlan().getEntry(), orb.getTradePlan().getStopLoss(),
                orb.getTradePlan().getTarget1(), orb.getTradePlan().getTarget2());

        SwingUtilities.invokeLater(() -> showOrbToast(symbol, orb));
    }

    private void showOrbToast(String symbol, OpeningRangeResult orb) {
        if (activeToasts.size() >= MAX_TOASTS) return;

        OrbToast toast = new OrbToast(symbol, orb);
        toast.setOnDismiss(() -> SwingUtilities.invokeLater(() -> {
            activeToasts.remove(toast);
            repositionAll();
        }));

        activeToasts.add(toast);
        positionToast(toast, activeToasts.size() - 1);
        toast.setVisible(true);
        toast.startAutoDismiss();
    }

    private void showToast(OptionSuggestion suggestion) {
        if (activeToasts.size() >= MAX_TOASTS) {
            log.debug("Max toasts reached, skipping notification for {}", suggestion.getSymbol());
            return;
        }

        SignalToast toast = new SignalToast(suggestion);
        toast.setOnDismiss(() -> SwingUtilities.invokeLater(() -> {
            activeToasts.remove(toast);
            repositionAll();
        }));

        activeToasts.add(toast);
        positionToast(toast, activeToasts.size() - 1);
        toast.setVisible(true);
        toast.startAutoDismiss();

        log.info("Signal popup: {} {} {} — suggested strike {}",
                suggestion.getSymbol(),
                suggestion.getSignal().label(),
                suggestion.getOptionType(),
                suggestion.atmStrike().getStrike());
    }

    private void positionToast(DismissibleToast toast, int stackIndex) {
        Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
        Insets insets    = Toolkit.getDefaultToolkit().getScreenInsets(
                GraphicsEnvironment.getLocalGraphicsEnvironment()
                        .getDefaultScreenDevice().getDefaultConfiguration());

        int x = screen.width - toast.getWidth() - MARGIN - insets.right;
        int y = screen.height - insets.bottom - MARGIN
                - (stackIndex + 1) * (TOAST_HEIGHT + MARGIN);

        toast.setLocation(x, Math.max(y, MARGIN));
    }

    private void repositionAll() {
        for (int i = 0; i < activeToasts.size(); i++) {
            positionToast(activeToasts.get(i), i);
        }
    }

    /** Dismiss all active toasts (e.g. on app shutdown). */
    public void dismissAll() {
        new ArrayList<>(activeToasts).forEach(DismissibleToast::dismiss);
    }
}
