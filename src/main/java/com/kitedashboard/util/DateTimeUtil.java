package com.kitedashboard.util;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

public final class DateTimeUtil {

    public static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter DISPLAY_FMT = DateTimeFormatter.ofPattern("dd-MMM HH:mm");
    private static final DateTimeFormatter DATE_FMT    = DateTimeFormatter.ofPattern("dd-MMM-yyyy");

    private DateTimeUtil() {}

    public static String formatDisplay(ZonedDateTime zdt) {
        return zdt.withZoneSameInstant(IST).format(DISPLAY_FMT);
    }

    public static String formatDateDisplay(ZonedDateTime zdt) {
        return zdt.withZoneSameInstant(IST).format(DATE_FMT);
    }

    /** Returns true if the given time is within NSE market hours (Mon-Fri, 9:15-15:30 IST). */
    public static boolean isMarketOpen(ZonedDateTime zdt) {
        ZonedDateTime ist = zdt.withZoneSameInstant(IST);
        int dow = ist.getDayOfWeek().getValue();  // 1=Mon, 7=Sun
        if (dow >= 6) return false;  // weekend
        int hour = ist.getHour();
        int min  = ist.getMinute();
        int timeMin = hour * 60 + min;
        return timeMin >= (9 * 60 + 15) && timeMin < (15 * 60 + 30);
    }
}
