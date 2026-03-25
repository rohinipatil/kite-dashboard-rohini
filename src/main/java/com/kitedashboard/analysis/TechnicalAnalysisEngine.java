package com.kitedashboard.analysis;

import com.kitedashboard.model.CandleStick;
import com.kitedashboard.model.IndicatorResult;
import lombok.extern.slf4j.Slf4j;
import org.ta4j.core.*;
import org.ta4j.core.indicators.*;
import org.ta4j.core.indicators.bollinger.*;
import org.ta4j.core.indicators.helpers.ClosePriceIndicator;
import org.ta4j.core.indicators.statistics.StandardDeviationIndicator;
import org.ta4j.core.num.DecimalNum;
import org.ta4j.core.num.Num;

import java.time.ZonedDateTime;
import java.util.*;

@Slf4j
public class TechnicalAnalysisEngine {

    /**
     * Converts a list of CandleStick objects to a ta4j BarSeries.
     * Input is sorted chronologically (oldest first) inside this method.
     */
    public BarSeries buildSeries(String symbol, List<CandleStick> candles) {
        BaseBarSeries series = new BaseBarSeries(symbol);
        series.setMaximumBarCount(500);

        List<CandleStick> sorted = new ArrayList<>(candles);
        Collections.sort(sorted);

        for (CandleStick c : sorted) {
            try {
                // addBar(endTime, open, high, low, close, volume)
                series.addBar(
                        c.getTimestamp(),
                        DecimalNum.valueOf(c.getOpen()),
                        DecimalNum.valueOf(c.getHigh()),
                        DecimalNum.valueOf(c.getLow()),
                        DecimalNum.valueOf(c.getClose()),
                        DecimalNum.valueOf(c.getVolume())
                );
            } catch (IllegalArgumentException e) {
                // Duplicate or out-of-order bar — skip silently
                log.trace("Skipped bar at {}: {}", c.getTimestamp(), e.getMessage());
            }
        }

        return series;
    }

    /**
     * Computes all active indicators and returns an IndicatorResult.
     */
    public IndicatorResult compute(String symbol, BarSeries series, IndicatorConfig config) {
        if (series.isEmpty()) {
            return IndicatorResult.builder()
                    .symbol(symbol)
                    .timestamps(Collections.emptyList())
                    .series(Collections.emptyMap())
                    .build();
        }

        int barCount = series.getBarCount();
        List<ZonedDateTime> timestamps = new ArrayList<>(barCount);
        for (int i = 0; i < barCount; i++) {
            timestamps.add(series.getBar(i).getEndTime());
        }

        Map<String, double[]> resultSeries = new LinkedHashMap<>();
        ClosePriceIndicator closePrice = new ClosePriceIndicator(series);

        if (config.isSmaEnabled()) {
            SMAIndicator sma = new SMAIndicator(closePrice, config.getSmaPeriod());
            resultSeries.put("SMA_" + config.getSmaPeriod(), extractValues(sma, barCount));
        }

        if (config.isEmaEnabled()) {
            EMAIndicator ema = new EMAIndicator(closePrice, config.getEmaPeriod());
            resultSeries.put("EMA_" + config.getEmaPeriod(), extractValues(ema, barCount));
        }

        if (config.isRsiEnabled()) {
            RSIIndicator rsi = new RSIIndicator(closePrice, config.getRsiPeriod());
            resultSeries.put("RSI_" + config.getRsiPeriod(), extractValues(rsi, barCount));
        }

        if (config.isMacdEnabled()) {
            MACDIndicator macd = new MACDIndicator(closePrice,
                    config.getMacdFastPeriod(), config.getMacdSlowPeriod());
            EMAIndicator signal = new EMAIndicator(macd, config.getMacdSignalPeriod());

            double[] macdVals = extractValues(macd, barCount);
            double[] signalVals = extractValues(signal, barCount);
            double[] histogram = new double[barCount];
            for (int i = 0; i < barCount; i++) {
                histogram[i] = Double.isNaN(macdVals[i]) || Double.isNaN(signalVals[i])
                        ? Double.NaN : macdVals[i] - signalVals[i];
            }

            resultSeries.put("MACD", macdVals);
            resultSeries.put("MACD_SIGNAL", signalVals);
            resultSeries.put("MACD_HIST", histogram);
        }

        if (config.isBollingerEnabled()) {
            SMAIndicator smaBB = new SMAIndicator(closePrice, config.getBollingerPeriod());
            StandardDeviationIndicator stdDev =
                    new StandardDeviationIndicator(closePrice, config.getBollingerPeriod());
            BollingerBandsMiddleIndicator bbMid = new BollingerBandsMiddleIndicator(smaBB);
            BollingerBandsUpperIndicator bbUpper = new BollingerBandsUpperIndicator(
                    bbMid, stdDev, DecimalNum.valueOf(config.getBollingerMultiplier()));
            BollingerBandsLowerIndicator bbLower = new BollingerBandsLowerIndicator(
                    bbMid, stdDev, DecimalNum.valueOf(config.getBollingerMultiplier()));

            resultSeries.put("BB_UPPER", extractValues(bbUpper, barCount));
            resultSeries.put("BB_MID", extractValues(bbMid, barCount));
            resultSeries.put("BB_LOWER", extractValues(bbLower, barCount));
        }

        return IndicatorResult.builder()
                .symbol(symbol)
                .timestamps(timestamps)
                .series(resultSeries)
                .build();
    }

    private double[] extractValues(Indicator<Num> indicator, int barCount) {
        double[] values = new double[barCount];
        for (int i = 0; i < barCount; i++) {
            try {
                Num val = indicator.getValue(i);
                values[i] = val.isNaN() ? Double.NaN : val.doubleValue();
            } catch (Exception e) {
                values[i] = Double.NaN;
            }
        }
        return values;
    }
}
