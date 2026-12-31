package com.khata.expensetracker.data;

import java.util.Locale;

/** Built-in Nepali payment service providers with flat monogram brand badge specs (pure Java). */
public final class PaymentProviders {
    public static final String CASH = "cash";
    public static final String ESEWA = "esewa";
    public static final String KHALTI = "khalti";
    public static final String NABIL = "nabil";
    public static final String IMEPAY = "imepay";
    public static final String FONEPAY = "fonepay";
    public static final String CONNECTIPS = "connectips";
    public static final String NEPALPAY = "nepalpay";
    public static final String PRABHUPAY = "prabhupay";
    public static final String BANK = "bank";

    public static final class Provider {
        public final String id;
        public final String name;
        public final String badgeText;
        public final int badgeColor;

        Provider(String id, String name, String badgeText, int badgeColor) {
            this.id = id;
            this.name = name;
            this.badgeText = badgeText;
            this.badgeColor = badgeColor;
        }
    }

    private static final Provider[] ALL = {
        new Provider(CASH, "Cash", "Rs", 0xFF2E7D32),
        new Provider(ESEWA, "eSewa", "e", 0xFF60BB46),
        new Provider(KHALTI, "Khalti", "K", 0xFF5C2D91),
        new Provider(NABIL, "Nabil Bank", "N", 0xFFD32F2F),
        new Provider(IMEPAY, "IME Pay", "I", 0xFFC62828),
        new Provider(FONEPAY, "Fonepay", "F", 0xFFE53935),
        new Provider(CONNECTIPS, "connectIPS", "c", 0xFF1565C0),
        new Provider(NEPALPAY, "NepalPay", "NP", 0xFF1A237E),
        new Provider(PRABHUPAY, "Prabhu Pay", "P", 0xFF0277BD),
        new Provider(BANK, "Mobile Banking", "B", 0xFF455A64)
    };

    private PaymentProviders() {}

    public static Provider[] all() {
        return ALL;
    }

    public static String normalize(String id) {
        if (id == null) return CASH;
        String clean = id.trim().toLowerCase(Locale.US);
        for (Provider p : ALL) {
            if (p.id.equals(clean)) return p.id;
        }
        return CASH;
    }

    public static Provider byId(String id) {
        String norm = normalize(id);
        for (Provider p : ALL) {
            if (p.id.equals(norm)) return p;
        }
        return ALL[0];
    }

    public static String nameOf(String id) {
        return byId(id).name;
    }

    /** Maps ReceiptParser.ParsedReceipt.provider label to canonical provider id. */
    public static String fromReceiptLabel(String label) {
        if (label == null || label.trim().isEmpty()) return CASH;
        String l = label.trim().toLowerCase(Locale.US);
        if (l.contains("esewa") || l.contains("e-sewa")) return ESEWA;
        if (l.contains("khalti")) return KHALTI;
        if (l.contains("nabil")) return NABIL;
        if (l.contains("ime pay") || l.contains("imepay")) return IMEPAY;
        if (l.contains("fonepay")) return FONEPAY;
        if (l.contains("connectips") || l.contains("connect ips")) return CONNECTIPS;
        if (l.contains("nepalpay") || l.contains("nepalqr") || l.contains("nqr")) return NEPALPAY;
        if (l.contains("prabhu")) return PRABHUPAY;
        if (l.contains("bank")) return BANK;
        return CASH;
    }
}
