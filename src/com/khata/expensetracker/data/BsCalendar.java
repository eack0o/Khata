package com.khata.expensetracker.data;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.TimeZone;

/**
 * Pure-Java AD -> Bikram Sambat (BS) converter using verified BS 2070-2099 month lengths.
 * Anchor: BS 2070-01-01 = AD 2013-04-14 (verified against 2083-01-01 = 2026-04-14).
 * Zero external dependencies.
 */
public final class BsCalendar {
    public static final int MIN_YEAR = 2070;
    public static final int MAX_YEAR = 2099;
    private static final long START_AD_EPOCH_DAY = toEpochDay(2013, 4, 14);

    private static final String[] MONTHS = {
        "Baisakh", "Jestha", "Ashadh", "Shrawan",
        "Bhadra", "Ashwin", "Kartik", "Mangsir",
        "Poush", "Magh", "Falgun", "Chaitra"
    };
    private static final String[] MONTHS_SHORT = {
        "Bai", "Jes", "Asr", "Shr", "Bha", "Ash",
        "Kar", "Man", "Pou", "Mag", "Fal", "Cha"
    };
    private static final String[] DOW_SHORT = {
        "", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"
    };

    // Month day counts (Baisakh..Chaitra) for BS years 2070..2099 (source: sbmdkl/nepali-date-converter).
    private static final int[][] MONTH_DAYS = {
        {31, 31, 31, 32, 31, 31, 29, 30, 30, 29, 30, 30}, // 2070
        {31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30}, // 2071
        {31, 32, 31, 32, 31, 30, 30, 29, 30, 29, 30, 30}, // 2072
        {31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31}, // 2073
        {31, 31, 31, 32, 31, 31, 30, 29, 30, 29, 30, 30}, // 2074
        {31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30}, // 2075
        {31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 30}, // 2076
        {31, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31}, // 2077
        {31, 31, 31, 32, 31, 31, 30, 29, 30, 29, 30, 30}, // 2078
        {31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30}, // 2079
        {31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 30}, // 2080
        {31, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31}, // 2081
        {31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30}, // 2082
        {31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30}, // 2083
        {31, 31, 32, 31, 31, 30, 30, 30, 29, 30, 30, 30}, // 2084
        {31, 32, 31, 32, 30, 31, 30, 30, 29, 30, 30, 30}, // 2085
        {30, 32, 31, 32, 31, 30, 30, 30, 29, 30, 30, 30}, // 2086
        {31, 31, 32, 31, 31, 31, 30, 30, 29, 30, 30, 30}, // 2087
        {30, 31, 32, 32, 30, 31, 30, 30, 29, 30, 30, 30}, // 2088
        {30, 32, 31, 32, 31, 30, 30, 30, 29, 30, 30, 30}, // 2089
        {30, 32, 31, 32, 31, 30, 30, 30, 29, 30, 30, 30}, // 2090
        {31, 31, 32, 31, 31, 31, 30, 30, 29, 30, 30, 30}, // 2091
        {30, 31, 32, 32, 31, 30, 30, 30, 29, 30, 30, 30}, // 2092
        {30, 32, 31, 32, 31, 30, 30, 30, 29, 30, 30, 30}, // 2093
        {31, 31, 32, 31, 31, 30, 30, 30, 29, 30, 30, 30}, // 2094
        {31, 31, 32, 31, 31, 31, 30, 29, 30, 30, 30, 30}, // 2095
        {30, 31, 32, 32, 31, 30, 30, 29, 30, 29, 30, 30}, // 2096
        {31, 32, 31, 32, 31, 30, 30, 30, 29, 30, 30, 30}, // 2097
        {31, 31, 32, 31, 31, 31, 29, 30, 29, 30, 29, 31}, // 2098
        {31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31}  // 2099
    };

    private BsCalendar() {}

    /** Returns {bsYear, bsMonth(1..12), bsDay(1..32)} or null if outside 2070-2099 BS. */
    public static int[] toBs(long timeMs) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(timeMs);
        return adToBs(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    public static int[] adToBs(int adYear, int adMonth1, int adDay) {
        long diff = toEpochDay(adYear, adMonth1, adDay) - START_AD_EPOCH_DAY;
        if (diff < 0L) return null;
        for (int yi = 0; yi < MONTH_DAYS.length; yi++) {
            int[] row = MONTH_DAYS[yi];
            for (int m = 0; m < 12; m++) {
                int len = row[m];
                if (diff < len) {
                    return new int[]{MIN_YEAR + yi, m + 1, (int) diff + 1};
                }
                diff -= len;
            }
        }
        return null;
    }

    public static String monthName(int bsMonth1) {
        return (bsMonth1 >= 1 && bsMonth1 <= 12) ? MONTHS[bsMonth1 - 1] : "";
    }

    public static String monthShort(int bsMonth1) {
        return (bsMonth1 >= 1 && bsMonth1 <= 12) ? MONTHS_SHORT[bsMonth1 - 1] : "";
    }

    /** Formats e.g. "Thu, 16 Poush 2083", falling back to AD if out of table range. */
    public static String formatDayHeader(long timeMs) {
        int[] bs = toBs(timeMs);
        if (bs == null) return Format.dayHeader(timeMs);
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(timeMs);
        String dow = DOW_SHORT[c.get(Calendar.DAY_OF_WEEK)];
        return dow + ", " + bs[2] + " " + MONTHS[bs[1] - 1] + " " + bs[0];
    }

    /** Formats e.g. "16 Poush" for compact ranges/charts. */
    public static String formatDayMonth(long timeMs) {
        int[] bs = toBs(timeMs);
        if (bs == null) return Format.dateIso(timeMs);
        return bs[2] + " " + MONTHS_SHORT[bs[1] - 1];
    }

    /** Formats an AD month key (YYYY-MM) as its corresponding BS month span, e.g. "Mangsir–Poush 2083". */
    public static String formatAdMonthLabel(String adMonthKey) {
        try {
            int y = Integer.parseInt(adMonthKey.substring(0, 4));
            int m = Integer.parseInt(adMonthKey.substring(5, 7));
            int[] start = adToBs(y, m, 1);
            Calendar c = Calendar.getInstance();
            c.clear();
            c.set(y, m - 1, 1);
            int lastDay = c.getActualMaximum(Calendar.DAY_OF_MONTH);
            int[] end = adToBs(y, m, lastDay);
            if (start == null || end == null) return Format.monthLabel(adMonthKey);
            if (start[0] == end[0] && start[1] == end[1]) {
                return MONTHS[start[1] - 1] + " " + start[0];
            }
            if (start[0] == end[0]) {
                return MONTHS[start[1] - 1] + "–" + MONTHS[end[1] - 1] + " " + start[0];
            }
            return MONTHS_SHORT[start[1] - 1] + " " + start[0] + "–" + MONTHS_SHORT[end[1] - 1] + " " + end[0];
        } catch (Exception e) {
            return Format.monthLabel(adMonthKey);
        }
    }

    /** Short BS month label (mid-month) for compact bar charts. */
    public static String formatAdMonthShort(String adMonthKey) {
        try {
            int y = Integer.parseInt(adMonthKey.substring(0, 4));
            int m = Integer.parseInt(adMonthKey.substring(5, 7));
            int[] mid = adToBs(y, m, 15);
            if (mid == null) return Format.monthShort(adMonthKey);
            return MONTHS_SHORT[mid[1] - 1];
        } catch (Exception e) {
            return Format.monthShort(adMonthKey);
        }
    }

    public static String yearLabelForAdYear(int adYear) {
        int[] start = adToBs(adYear, 1, 1);
        int[] end = adToBs(adYear, 12, 31);
        if (start == null || end == null) return String.valueOf(adYear);
        return start[0] == end[0] ? String.valueOf(start[0]) : (start[0] + "–" + end[0]);
    }

    private static long toEpochDay(int year, int month1, int day) {
        GregorianCalendar cal = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        cal.clear();
        cal.set(year, month1 - 1, day, 0, 0, 0);
        return Math.floorDiv(cal.getTimeInMillis(), 86_400_000L);
    }
}
