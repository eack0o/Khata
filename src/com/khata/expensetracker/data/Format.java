package com.khata.expensetracker.data;

import android.content.Context;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Single place for currency and date formatting so more currencies can be added later. */
public final class Format {
    public static final String CURRENCY_CODE = "NPR";
    public static final String CURRENCY_SYMBOL = "Rs.";

    private static final String[] MONTH_NAMES = {
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    };

    private Format() {}

    /** Format integer paisa as Nepali-grouped currency string, e.g. Rs. 1,25,000.50 */
    public static String npr(long paisa) {
        boolean neg = paisa < 0;
        long abs = Math.abs(paisa);
        long rupees = abs / 100L;
        long frac = abs % 100L;
        String grouped = groupSouthAsian(rupees);
        String out = frac == 0 ? grouped : grouped + "." + (frac < 10 ? "0" + frac : String.valueOf(frac));
        return (neg ? "-" : "") + CURRENCY_SYMBOL + " " + out;
    }

    /** Plain decimal amount string for inputs and exports, e.g. 1250.50 */
    public static String amountPlain(long paisa) {
        boolean neg = paisa < 0;
        long abs = Math.abs(paisa);
        long rupees = abs / 100L;
        long frac = abs % 100L;
        String num = frac == 0 ? String.valueOf(rupees)
                : rupees + "." + (frac < 10 ? "0" + frac : String.valueOf(frac));
        return neg ? "-" + num : num;
    }

    /** Plain fixed-2-decimal number for Excel numeric cells. */
    public static String amountExcel(long paisa) {
        DecimalFormat df = new DecimalFormat("0.00", DecimalFormatSymbols.getInstance(Locale.US));
        return df.format(paisa / 100.0);
    }

    private static String groupSouthAsian(long n) {
        String s = Long.toString(n);
        if (s.length() <= 3) return s;
        StringBuilder sb = new StringBuilder();
        int tail = s.length() - 3;
        int i = 0;
        int firstGroup = tail % 2 == 0 ? 2 : 1;
        sb.append(s, 0, firstGroup);
        i = firstGroup;
        while (i < tail) {
            sb.append(',').append(s, i, i + 2);
            i += 2;
        }
        sb.append(',').append(s, tail, s.length());
        return sb.toString();
    }

    /** Parse user/receipt decimal text to paisa. Returns -1 on invalid or negative input. */
    public static long parsePaisa(String raw) {
        if (raw == null) return -1L;
        String s = raw.trim()
                .replace(",", "")
                .replace("NPR", "")
                .replace("npr", "")
                .replace("Rs.", "")
                .replace("RS.", "")
                .replace("Rs", "")
                .replace("rs", "")
                .replace("रु.", "")
                .replace("रु", "")
                .trim();
        if (s.isEmpty() || s.startsWith("-")) return -1L;
        int dot = s.indexOf('.');
        String intPart;
        String fracPart = "";
        if (dot >= 0) {
            if (s.indexOf('.', dot + 1) >= 0) return -1L;
            intPart = s.substring(0, dot);
            fracPart = s.substring(dot + 1);
        } else {
            intPart = s;
        }
        if (intPart.isEmpty()) intPart = "0";
        if (!allDigits(intPart) || !allDigits(fracPart)) return -1L;
        long rupees;
        try {
            rupees = Long.parseLong(intPart);
        } catch (NumberFormatException e) {
            return -1L;
        }
        if (rupees > 1_000_000_000_000L) return -1L;
        long paisa = 0L;
        if (fracPart.length() == 1) {
            paisa = (fracPart.charAt(0) - '0') * 10L;
        } else if (fracPart.length() >= 2) {
            paisa = (fracPart.charAt(0) - '0') * 10L + (fracPart.charAt(1) - '0');
            if (fracPart.length() > 2 && fracPart.charAt(2) >= '5') {
                paisa += 1L;
            }
        }
        return rupees * 100L + paisa;
    }

    private static boolean allDigits(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    public static String monthKey(long timeMs) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(timeMs);
        int y = c.get(Calendar.YEAR);
        int m = c.get(Calendar.MONTH) + 1;
        return y + "-" + (m < 10 ? "0" + m : String.valueOf(m));
    }

    public static String currentMonthKey() {
        return monthKey(System.currentTimeMillis());
    }

    public static String shiftMonth(String monthKey, int deltaMonths) {
        int y = Integer.parseInt(monthKey.substring(0, 4));
        int m = Integer.parseInt(monthKey.substring(5, 7)) - 1;
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, m, 1);
        c.add(Calendar.MONTH, deltaMonths);
        int ny = c.get(Calendar.YEAR);
        int nm = c.get(Calendar.MONTH) + 1;
        return ny + "-" + (nm < 10 ? "0" + nm : String.valueOf(nm));
    }

    public static String monthLabel(String monthKey) {
        int y = Integer.parseInt(monthKey.substring(0, 4));
        int m = Integer.parseInt(monthKey.substring(5, 7));
        if (m < 1 || m > 12) return monthKey;
        return MONTH_NAMES[m - 1] + " " + y;
    }

    public static String monthShort(String monthKey) {
        int m = Integer.parseInt(monthKey.substring(5, 7));
        if (m < 1 || m > 12) return monthKey;
        return MONTH_NAMES[m - 1];
    }

    public static String monthLabel(Context ctx, String monthKey) {
        return Prefs.useBsCalendar(ctx) ? BsCalendar.formatAdMonthLabel(monthKey) : monthLabel(monthKey);
    }

    public static String monthShort(Context ctx, String monthKey) {
        return Prefs.useBsCalendar(ctx) ? BsCalendar.formatAdMonthShort(monthKey) : monthShort(monthKey);
    }

    public static String dayHeader(Context ctx, long timeMs) {
        return Prefs.useBsCalendar(ctx) ? BsCalendar.formatDayHeader(timeMs) : dayHeader(timeMs);
    }

    public static String dayHeader(long timeMs) {
        SimpleDateFormat sdf = new SimpleDateFormat("EEE, dd MMM yyyy", Locale.US);
        return sdf.format(new Date(timeMs));
    }

    public static String dateIso(long timeMs) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        return sdf.format(new Date(timeMs));
    }

    public static String dateTimeIso(long timeMs) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        return sdf.format(new Date(timeMs));
    }

    public static String dayKey(long timeMs) {
        return dateIso(timeMs);
    }

    public static boolean isFutureDay(long timeMs) {
        return dayKey(timeMs).compareTo(dayKey(System.currentTimeMillis())) > 0;
    }

    public static boolean isEmpty(String s) {
        return s == null || s.trim().isEmpty();
    }
}
