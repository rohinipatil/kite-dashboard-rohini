package com.kitedashboard.analysis;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class IndicatorConfig {

    private boolean smaEnabled = true;
    private int smaPeriod = 20;

    private boolean emaEnabled = true;
    private int emaPeriod = 9;

    private boolean rsiEnabled = true;
    private int rsiPeriod = 14;

    private boolean macdEnabled = true;
    private int macdFastPeriod = 12;
    private int macdSlowPeriod = 26;
    private int macdSignalPeriod = 9;

    private boolean bollingerEnabled = true;
    private int bollingerPeriod = 20;
    private double bollingerMultiplier = 2.0;

    public static IndicatorConfig defaults() {
        return new IndicatorConfig();
    }

    public static IndicatorConfig none() {
        IndicatorConfig c = new IndicatorConfig();
        c.smaEnabled = false;
        c.emaEnabled = false;
        c.rsiEnabled = false;
        c.macdEnabled = false;
        c.bollingerEnabled = false;
        return c;
    }
}
