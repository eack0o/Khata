package com.khata.expensetracker.pdf;

import com.khata.expensetracker.data.Format;
import com.khata.expensetracker.data.Models;

import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Extracts payment fields from Nepali wallet/bank receipt text (eSewa, Khalti, Nabil/NepalPay, Fonepay, banks). */
public final class ReceiptParser {
    private static final Pattern AMOUNT_LABELED = Pattern.compile(
        "(?i)(?:total\\s+amount|paid\\s+amount|net\\s+amount|txn\\s+amount|transferred\\s+amount|transaction\\s+amount|amount)(?:\\s*(?:\\([^)]*\\)|NPR|Rs\\.?|रु\\.?))?\\s*[:\\-]?\\s*(?:NPR|Rs\\.?|रु\\.?)?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)"
    );
    private static final Pattern CHARGE_LABELED = Pattern.compile(
        "(?i)(?:service\\s+charge|transaction\\s+charge|txn\\s+charge|transfer\\s+fee|bank\\s+charge|convenience\\s+fee|charge)\\s*[:\\-]?\\s*(?:NPR|Rs\\.?|रु\\.?)?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)"
    );
    private static final Pattern AMOUNT_CURRENCY = Pattern.compile(
        "(?i)(?:NPR|Rs\\.?|रु\\.?)\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)"
    );
    private static final Pattern REF_PATTERN = Pattern.compile(
        "(?i)(?:transaction\\s*(?:id|no|code|ref)|txn\\s*(?:id|no|ref)|reference\\s*(?:code|id|no)|ref\\s*(?:id|no|code)|trace\\s*id|receipt\\s*(?:no|id)|payment\\s*id|rrn)\\s*[:\\-#]?\\s*([A-Za-z0-9\\-]{5,40})"
    );
    private static final Pattern SENDER_PATTERN = Pattern.compile(
        "(?i)(?:received\\s+from|sender(?:\\s+name)?|source\\s+bank(?:\\s+name)?)\\s*[:\\-]?\\s*([^\\n]{2,60})"
    );
    private static final Pattern RECEIVER_PATTERN = Pattern.compile(
        "(?i)(?:qr\\s+merchant(?:\\s+name)?|merchant(?:\\s+name)?|payment\\s+for|paid\\s+to|sent\\s+to|transfer(?:red)?\\s+to|destination\\s+bank(?:\\s+name)?|receiver(?:\\s+name)?|recipient|beneficiary)\\s*[:\\-]?\\s*([^\\n]{2,60})"
    );
    private static final Pattern REMARKS_PATTERN = Pattern.compile(
        "(?i)^\\s*remarks?\\s*[:\\-]\\s*([^\\n]{1,60})\\s*$", Pattern.MULTILINE
    );
    private static final Pattern REMARKS_SPACE_PATTERN = Pattern.compile(
        "(?i)^\\s*remarks?\\s+([^\\n]{1,60})\\s*$", Pattern.MULTILINE
    );
    private static final Pattern ISO_DATE = Pattern.compile(
        "\\b(20[0-3][0-9])[-/](0?[1-9]|1[0-2])[-/](0?[1-9]|[12][0-9]|3[01])\\b"
    );
    private static final Pattern DMY_DATE = Pattern.compile(
        "\\b(0?[1-9]|[12][0-9]|3[01])[-/](0?[1-9]|1[0-2])[-/](20[0-3][0-9])\\b"
    );
    private static final Pattern TEXT_DATE_DMY = Pattern.compile(
        "(?i)\\b(0?[1-9]|[12][0-9]|3[01])[\\s\\-]+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*[\\s,\\-]+(20[0-3][0-9])\\b"
    );
    private static final Pattern TEXT_DATE_MDY = Pattern.compile(
        "(?i)\\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*[\\s\\-]+(0?[1-9]|[12][0-9]|3[01])[\\s,\\-]+(20[0-3][0-9])\\b"
    );

    private ReceiptParser() {}

    public static final class ParsedReceipt {
        public boolean hasText;
        public String type; // "expense", "income", or null if ambiguous
        public long principalPaisa = -1L; // base amount before charge
        public long chargePaisa = 0L;     // automatic service/txn charge (0 if none)
        public long amountPaisa = -1L;    // total shown/saved (principal + charge)
        public long dateMs = -1L;
        public String refNo;
        public String counterparty;
        public String provider;
        public String suggestedCategory;
        public String remarks;
    }

    public static ParsedReceipt parse(String rawText) {
        ParsedReceipt r = new ParsedReceipt();
        if (Format.isEmpty(rawText)) {
            r.hasText = false;
            return r;
        }
        r.hasText = true;
        String text = normalizeKeyValueLines(rawText);
        String lower = text.toLowerCase(Locale.US);

        r.provider = detectProvider(lower);
        r.type = detectType(lower);

        AmountMatch amt = detectAmount(text);
        r.principalPaisa = amt.paisa;
        r.chargePaisa = detectCharge(text);
        if (r.principalPaisa > 0) {
            if (!amt.isTotal && r.chargePaisa > 0 && r.chargePaisa < r.principalPaisa) {
                r.amountPaisa = r.principalPaisa + r.chargePaisa;
            } else {
                r.amountPaisa = r.principalPaisa;
                if (amt.isTotal) r.chargePaisa = 0L;
            }
        } else {
            r.chargePaisa = 0L;
        }

        r.dateMs = detectDate(text);
        r.refNo = detectFirst(REF_PATTERN, text);
        r.counterparty = detectCounterparty(text, r.type);
        String receiptRemark = detectReceiptRemark(text);
        r.suggestedCategory = suggestCategory(lower, r.type);
        r.remarks = buildRemarks(r.provider, r.counterparty, receiptRemark);
        return r;
    }

    /**
     * Merges PDF table lines where labels and colon-prefixed values are split across lines,
     * e.g. "Amount\n: 2000.00" -> "Amount: 2000.00".
     */
    private static String normalizeKeyValueLines(String raw) {
        String[] lines = raw.split("\\r?\\n");
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < lines.length; i++) {
            String cur = lines[i].trim();
            if (cur.isEmpty()) continue;
            if (cur.startsWith(":") && sb.length() > 0) {
                // Attach ": value" directly to the preceding label line.
                sb.append(": ").append(cur.substring(1).trim());
            } else {
                if (sb.length() > 0) sb.append('\n');
                sb.append(cur);
            }
        }
        return sb.toString();
    }

    private static String detectProvider(String lower) {
        if (lower.contains("khalti")) return "Khalti";
        if (lower.contains("esewa") || lower.contains("e-sewa")) return "eSewa";
        if (lower.contains("fonepay")) return "Fonepay";
        if (lower.contains("nepalpay") || lower.contains("nqr merchant") || lower.contains("nepalqr")) return "NepalPay";
        if (lower.contains("connectips") || lower.contains("connect ips")) return "connectIPS";
        if (lower.contains("ime pay") || lower.contains("imepay")) return "IME Pay";
        if (lower.contains("prabhu pay")) return "Prabhu Pay";
        if (lower.contains("nabil")) return "Nabil Bank";
        if (containsAny(lower, "global ime", "nic asia", "sanima", "siddhartha", "everest bank",
                "kumari bank", "citizens bank", "machhapuchchhre", "himalayan bank", "laxmi sunrise",
                "nmb bank", "nepal bank", "rastriya banijya", "standard chartered", "mobile banking",
                "bank")) {
            return "Mobile Banking";
        }
        return "";
    }

    private static String detectType(String lower) {
        int incomeScore = 0;
        int expenseScore = 0;

        String[] incomeCues = {
            "received from", "money received", "amount received", "fund received",
            "esewa load from", "load from", "source bank name", "source bank",
            "sender name", "credited to", "credited", "deposited", "deposit",
            "refund", "cashback", "incoming", "salary", "credit advice"
        };
        String[] expenseCues = {
            "paid to", "sent to", "payment for", "payment to", "payment successful",
            "bill payment", "merchant payment", "nqr merchant", "qr merchant",
            "esewa to ", "destination bank name", "destination bank",
            "destination account", "debited from", "debited", "transfer to",
            "transferred to", "withdrawal", "withdrawn", "purchase",
            "topup", "top-up", "recharge", "qr payment", "paid amount"
        };

        for (String cue : incomeCues) {
            if (lower.contains(cue)) incomeScore += cue.contains(" ") ? 2 : 1;
        }
        for (String cue : expenseCues) {
            if (lower.contains(cue)) expenseScore += cue.contains(" ") ? 2 : 1;
        }
        if (lower.contains("credit") && !lower.contains("credit card")) incomeScore += 1;

        if (incomeScore > expenseScore) return Models.TYPE_INCOME;
        if (expenseScore > incomeScore) return Models.TYPE_EXPENSE;
        return null;
    }

    private static final class AmountMatch {
        final long paisa;
        final boolean isTotal;

        AmountMatch(long paisa, boolean isTotal) {
            this.paisa = paisa;
            this.isTotal = isTotal;
        }
    }

    private static AmountMatch detectAmount(String text) {
        String[] lines = text.split("\\r?\\n");
        long best = -1L;
        for (String line : lines) {
            String l = line.toLowerCase(Locale.US);
            if (l.contains("balance") || l.contains("cashback") || l.contains("service charge")
                    || l.contains("charge") || l.contains("fee") || l.contains("commission")
                    || l.contains("discount")) {
                continue;
            }
            Matcher m = AMOUNT_LABELED.matcher(line);
            if (m.find()) {
                long paisa = Format.parsePaisa(m.group(1));
                if (paisa > 0) {
                    boolean isTotal = l.contains("total");
                    if (isTotal) return new AmountMatch(paisa, true);
                    if (best < 0) best = paisa;
                }
            }
        }
        if (best > 0) return new AmountMatch(best, false);

        for (String line : lines) {
            String l = line.toLowerCase(Locale.US);
            if (l.contains("balance") || l.contains("cashback") || l.contains("fee") || l.contains("charge")) {
                continue;
            }
            Matcher m = AMOUNT_CURRENCY.matcher(line);
            if (m.find()) {
                long paisa = Format.parsePaisa(m.group(1));
                if (paisa > 0) return new AmountMatch(paisa, false);
            }
        }

        Matcher m = AMOUNT_CURRENCY.matcher(text);
        if (m.find()) {
            long paisa = Format.parsePaisa(m.group(1));
            if (paisa > 0) return new AmountMatch(paisa, false);
        }
        return new AmountMatch(-1L, false);
    }

    private static long detectCharge(String text) {
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String l = line.toLowerCase(Locale.US);
            if (l.contains("cashback") || l.contains("discount")) continue;
            Matcher m = CHARGE_LABELED.matcher(line);
            if (m.find()) {
                long paisa = Format.parsePaisa(m.group(1));
                if (paisa > 0) return paisa;
            }
        }
        return 0L;
    }

    private static long detectDate(String text) {
        Matcher m = ISO_DATE.matcher(text);
        if (m.find()) {
            return makeDateMs(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
        }
        m = TEXT_DATE_DMY.matcher(text);
        if (m.find()) {
            int mon = monthFromName(m.group(2));
            if (mon > 0) return makeDateMs(Integer.parseInt(m.group(3)), mon, Integer.parseInt(m.group(1)));
        }
        m = TEXT_DATE_MDY.matcher(text);
        if (m.find()) {
            int mon = monthFromName(m.group(1));
            if (mon > 0) return makeDateMs(Integer.parseInt(m.group(3)), mon, Integer.parseInt(m.group(2)));
        }
        m = DMY_DATE.matcher(text);
        if (m.find()) {
            return makeDateMs(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)));
        }
        return -1L;
    }

    private static long makeDateMs(int year, int month1Based, int day) {
        // Keep AD range; avoids mistaking Bikram Sambat years (2070-2099) for AD.
        if (year < 2000 || year > 2040 || month1Based < 1 || month1Based > 12 || day < 1 || day > 31) {
            return -1L;
        }
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month1Based - 1, day, 12, 0, 0);
        return c.getTimeInMillis();
    }

    private static int monthFromName(String name) {
        String s = name.toLowerCase(Locale.US);
        if (s.startsWith("jan")) return 1;
        if (s.startsWith("feb")) return 2;
        if (s.startsWith("mar")) return 3;
        if (s.startsWith("apr")) return 4;
        if (s.startsWith("may")) return 5;
        if (s.startsWith("jun")) return 6;
        if (s.startsWith("jul")) return 7;
        if (s.startsWith("aug")) return 8;
        if (s.startsWith("sep")) return 9;
        if (s.startsWith("oct")) return 10;
        if (s.startsWith("nov")) return 11;
        if (s.startsWith("dec")) return 12;
        return -1;
    }

    private static String detectCounterparty(String text, String type) {
        Pattern primary = Models.TYPE_INCOME.equals(type) ? SENDER_PATTERN : RECEIVER_PATTERN;
        Pattern fallback = Models.TYPE_INCOME.equals(type) ? RECEIVER_PATTERN : SENDER_PATTERN;

        String found = cleanCounterparty(detectFirstNonNumeric(primary, text));
        if (found != null) return found;
        return cleanCounterparty(detectFirstNonNumeric(fallback, text));
    }

    private static String detectFirstNonNumeric(Pattern p, String text) {
        Matcher m = p.matcher(text);
        while (m.find()) {
            String v = m.group(1).trim();
            if (v.isEmpty()) continue;
            // Skip plain phone/account numbers if a real name is present elsewhere.
            String digitsOnly = v.replaceAll("[\\s\\-+()]", "");
            if (digitsOnly.matches("\\d{7,}")) continue;
            // Skip OCR artifacts where label leaked onto next blank value.
            if (v.equalsIgnoreCase("online") || v.equalsIgnoreCase("success")
                    || v.equalsIgnoreCase("complete") || v.equalsIgnoreCase("nqr merchant")) {
                continue;
            }
            return v;
        }
        return null;
    }

    private static String detectReceiptRemark(String text) {
        String r = detectFirst(REMARKS_PATTERN, text);
        if (r == null) r = detectFirst(REMARKS_SPACE_PATTERN, text);
        if (r == null) return null;
        String cleaned = r.replaceAll("\\s+", " ").trim();
        // Skip generic placeholder remarks like "pay".
        if (cleaned.isEmpty() || cleaned.equalsIgnoreCase("pay") || cleaned.equalsIgnoreCase("payment")
                || cleaned.equalsIgnoreCase("n/a") || cleaned.equalsIgnoreCase("-")) {
            return null;
        }
        if (cleaned.length() > 40) cleaned = cleaned.substring(0, 40).trim();
        return cleaned;
    }

    private static String suggestCategory(String lower, String type) {
        if (Models.TYPE_INCOME.equals(type)) {
            if (containsAny(lower, "salary", "payroll")) return "Salary";
            if (containsAny(lower, "refund", "cashback", "reversal")) return "Refund";
            if (containsAny(lower, "freelance", "client", "invoice")) return "Freelance";
            return null;
        }
        if (containsAny(lower, "nea", "electricity", "water", "khanepani", "worldlink", "vianet",
                "subisu", "classic tech", "ntc", "ncell", "smart cell", "topup", "top-up",
                "recharge", "internet", "dishhome", "broadband")) {
            return "Bills";
        }
        if (containsAny(lower, "pathao", "indrive", "tootle", "yango", "fuel", "petrol", "diesel",
                "bus", "flight", "buddha air", "yeti air", "shree air", "taxi", "ticket", "yatayat")) {
            return "Travel";
        }
        if (containsAny(lower, "food", "foodmandu", "bhoj", "cafe", "coffee", "restaurant", "bakery",
                "kitchen", "pizza", "burger", "momo", "hotel", "bistro")) {
            return "Food";
        }
        if (containsAny(lower, "hospital", "clinic", "pharmacy", "medical", "health", "lab")) {
            return "Health";
        }
        if (containsAny(lower, "daraz", "mart", "bhatbhateni", "supermarket", "store", "shop", "fashion",
                "hardware")) {
            return "Shopping";
        }
        if (containsAny(lower, "movie", "cinema", "qfx", "game", "steam", "netflix", "spotify")) {
            return "Hobbies";
        }
        return null;
    }

    private static boolean containsAny(String text, String... terms) {
        for (String t : terms) {
            if (text.contains(t)) return true;
        }
        return false;
    }

    private static String detectFirst(Pattern p, String text) {
        Matcher m = p.matcher(text);
        return m.find() ? m.group(1).trim() : null;
    }

    private static String cleanCounterparty(String raw) {
        if (raw == null) return null;
        String s = raw.replaceAll("\\s+", " ").trim();
        if (s.endsWith(":")) s = s.substring(0, s.length() - 1).trim();
        if (s.length() > 50) s = s.substring(0, 50).trim();
        return s.isEmpty() ? null : s;
    }

    private static String buildRemarks(String provider, String counterparty, String receiptRemark) {
        StringBuilder sb = new StringBuilder();
        if (!Format.isEmpty(provider)) sb.append(provider);
        if (!Format.isEmpty(counterparty)) {
            if (sb.length() > 0) sb.append(" - ");
            sb.append(counterparty);
        }
        if (!Format.isEmpty(receiptRemark)) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(receiptRemark);
        }
        return sb.toString();
    }
}
