package ua.khutir.core;

import java.time.*;
import java.time.temporal.IsoFields;

/** Реальний час сервера: тижні (для ринку, цілей) і дні від старту плагіна. */
public final class Time {
    private static ZoneId zone = ZoneId.of("Europe/Kyiv");
    private static long epochMillis = System.currentTimeMillis();

    private Time() {}

    public static void configure(String zoneId, long epoch) {
        try {
            zone = ZoneId.of(zoneId);
        } catch (Exception e) {
            zone = ZoneId.of("Europe/Kyiv");
        }
        epochMillis = epoch;
    }

    public static ZonedDateTime now() {
        return ZonedDateTime.now(zone);
    }

    /** Напр. "2026-W51" — змінюється щопонеділка о 00:00. */
    public static String weekKey() {
        ZonedDateTime n = now();
        return n.get(IsoFields.WEEK_BASED_YEAR) + "-W" + n.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    public static long weekSeed() {
        return weekKey().hashCode() * 31L + 7;
    }

    /** Скільки повних реальних днів минуло від першого запуску плагіна. */
    public static double daysSinceStart() {
        return (System.currentTimeMillis() - epochMillis) / 86_400_000.0;
    }

    public static int weeksSinceStart() {
        return (int) Math.floor(daysSinceStart() / 7.0);
    }

    public static String date() {
        ZonedDateTime n = now();
        return String.format("%02d.%02d.%d", n.getDayOfMonth(), n.getMonthValue(), n.getYear());
    }

    public static Duration untilNextWeek() {
        ZonedDateTime n = now();
        ZonedDateTime next = n.toLocalDate().with(java.time.temporal.TemporalAdjusters.next(DayOfWeek.MONDAY))
                .atStartOfDay(zone);
        return Duration.between(n, next);
    }
}
