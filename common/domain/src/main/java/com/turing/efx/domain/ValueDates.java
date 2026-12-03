package com.turing.efx.domain;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Trade and spot value dates. FX trade date rolls at 17:00 New York. Spot is
 * T+2 business days (T+1 for USDCAD), weekends skipped.
 * TODO holiday calendars per currency, they come with reference data later
 */
public final class ValueDates {

    public static final DateTimeFormatter BASIC = DateTimeFormatter.BASIC_ISO_DATE;
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final LocalTime ROLL = LocalTime.of(17, 0);

    private ValueDates() {
    }

    public static LocalDate tradeDate(long epochNanos) {
        ZonedDateTime ny = Instant.ofEpochSecond(0, epochNanos).atZone(NEW_YORK);
        LocalDate d = ny.toLocalDate();
        if (!ny.toLocalTime().isBefore(ROLL)) {
            d = d.plusDays(1);
        }
        while (isWeekend(d)) {
            d = d.plusDays(1);
        }
        return d;
    }

    public static LocalDate spot(String pair, LocalDate tradeDate) {
        int lag = "USDCAD".equals(pair) ? 1 : 2;
        LocalDate d = tradeDate;
        for (int i = 0; i < lag; ) {
            d = d.plusDays(1);
            if (!isWeekend(d)) {
                i++;
            }
        }
        return d;
    }

    public static boolean isWeekend(LocalDate d) {
        return d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY;
    }

    public static String basic(LocalDate d) {
        return d.format(BASIC);
    }
}
