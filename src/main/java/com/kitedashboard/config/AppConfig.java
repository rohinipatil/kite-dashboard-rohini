package com.kitedashboard.config;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

@Slf4j
@Getter
public class AppConfig {

    private int pollIntervalSeconds;
    private int maxCandleCache;
    private String defaultInterval;
    private String theme;

    private static AppConfig instance;

    private AppConfig() {
        load();
    }

    public static synchronized AppConfig getInstance() {
        if (instance == null) {
            instance = new AppConfig();
        }
        return instance;
    }

    private void load() {
        Properties props = new Properties();
        try (InputStream is = getClass().getClassLoader().getResourceAsStream("application.properties")) {
            if (is != null) {
                props.load(is);
            } else {
                log.warn("application.properties not found, using defaults");
            }
        } catch (IOException e) {
            log.error("Failed to load application.properties", e);
        }

        pollIntervalSeconds = Integer.parseInt(props.getProperty("poll.intervalSeconds", "15"));
        maxCandleCache      = Integer.parseInt(props.getProperty("candle.maxCache", "500"));
        defaultInterval     = props.getProperty("chart.defaultInterval", "5m");
        theme               = props.getProperty("ui.theme", "dark");

        log.info("Config loaded — pollInterval={}s, maxCache={}, interval={}",
                pollIntervalSeconds, maxCandleCache, defaultInterval);
    }
}
