package com.khata.expensetracker.export;

import com.khata.expensetracker.data.CategoryBuckets;
import com.khata.expensetracker.data.Format;
import com.khata.expensetracker.data.KhataDb;
import com.khata.expensetracker.data.Models;
import com.khata.expensetracker.data.Models.Category;
import com.khata.expensetracker.data.Models.Entry;
import com.khata.expensetracker.data.PaymentProviders;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Safe, deduplicating JSON & CSV importer for Khata backups. */
public final class Importer {
    private static final int MAX_BYTES = 5 * 1024 * 1024; // 5 MB safety limit

    public static final class Result {
        public int addedCategories;
        public int addedEntries;
        public int skippedEntries;

        public String summary() {
            StringBuilder sb = new StringBuilder();
            sb.append("Imported ").append(addedEntries)
              .append(addedEntries == 1 ? " entry" : " entries");
            if (addedCategories > 0) {
                sb.append(", ").append(addedCategories)
                  .append(addedCategories == 1 ? " category" : " categories");
            }
            if (skippedEntries > 0) {
                sb.append(" (").append(skippedEntries).append(" duplicate")
                  .append(skippedEntries == 1 ? "" : "s").append(" skipped)");
            }
            return sb.toString();
        }
    }

    private Importer() {}

    public static Result importStream(InputStream in, KhataDb db) throws Exception {
        String raw = readLimited(in);
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) throw new IOException("Selected file is empty");
        if (trimmed.startsWith("{")) {
            return importJson(trimmed, db);
        }
        return importCsv(raw, db);
    }

    private static Result importJson(String text, KhataDb db) throws Exception {
        JSONObject root = new JSONObject(text);
        Result res = new Result();
        Map<String, String> catIdMap = new HashMap<>();

        JSONArray cats = root.optJSONArray("categories");
        if (cats != null) {
            for (int i = 0; i < cats.length(); i++) {
                JSONObject o = cats.optJSONObject(i);
                if (o == null) continue;
                String origId = o.optString("id", "").trim();
                String name = o.optString("name", "").trim();
                String type = o.optString("type", Models.TYPE_EXPENSE).trim().toLowerCase(Locale.US);
                if (name.isEmpty() || (!Models.TYPE_EXPENSE.equals(type) && !Models.TYPE_INCOME.equals(type))) {
                    continue;
                }
                String existingId = db.findCategoryIdByName(name, type);
                if (existingId != null) {
                    if (!origId.isEmpty()) catIdMap.put(origId, existingId);
                    continue;
                }
                Category c = new Category();
                c.id = origId;
                c.name = name;
                c.type = type;
                c.bucket = o.optString("bucket", CategoryBuckets.classify(name));
                c.sortOrder = o.optInt("sortOrder", i);
                c.updatedAtMs = System.currentTimeMillis();
                if (db.insertImportedCategory(c)) {
                    res.addedCategories++;
                    if (!origId.isEmpty()) catIdMap.put(origId, c.id);
                } else if (!origId.isEmpty()) {
                    catIdMap.put(origId, origId);
                }
            }
        }

        JSONArray entries = root.optJSONArray("entries");
        if (entries == null) throw new IOException("JSON backup has no entries array");

        for (int i = 0; i < entries.length(); i++) {
            JSONObject o = entries.optJSONObject(i);
            if (o == null) continue;
            String id = o.optString("id", "").trim();
            String type = o.optString("type", Models.TYPE_EXPENSE).trim().toLowerCase(Locale.US);
            if (!Models.TYPE_EXPENSE.equals(type) && !Models.TYPE_INCOME.equals(type)) continue;

            long amountPaisa = o.has("amountPaisa")
                    ? o.optLong("amountPaisa", -1L)
                    : Format.parsePaisa(o.optString("amount", ""));
            if (amountPaisa <= 0L) continue;

            long chargePaisa = o.has("chargePaisa")
                    ? Math.max(0L, o.optLong("chargePaisa", 0L))
                    : Math.max(0L, Format.parsePaisa(o.optString("charge", "0")));

            String refNo = o.isNull("refNo") ? null : o.optString("refNo", "").trim();
            if (refNo != null && refNo.isEmpty()) refNo = null;

            if ((!id.isEmpty() && db.entryIdExists(id)) || (refNo != null && db.findByRefNo(refNo) != null)) {
                res.skippedEntries++;
                continue;
            }

            long dateMs = o.has("dateMs") ? o.optLong("dateMs", 0L) : 0L;
            if (dateMs <= 0L) dateMs = parseIsoDateMs(o.optString("date", ""));
            if (dateMs <= 0L || Format.isFutureDay(dateMs)) {
                res.skippedEntries++;
                continue;
            }

            String catId = resolveCategory(db, catIdMap, o.optString("categoryId", ""), o.optString("category", ""), type, res);
            String remarks = o.optString("remarks", "").trim();
            if (remarks.isEmpty()) remarks = o.optString("category", "Imported").trim();
            String source = Models.SOURCE_PDF.equalsIgnoreCase(o.optString("source", ""))
                    ? Models.SOURCE_PDF : Models.SOURCE_MANUAL;
            String provider = PaymentProviders.normalize(o.optString("provider", PaymentProviders.CASH));

            Entry e = new Entry();
            e.id = id;
            e.type = type;
            e.amountPaisa = amountPaisa;
            e.chargePaisa = chargePaisa;
            e.categoryId = catId;
            e.dateMs = dateMs;
            e.monthKey = Format.monthKey(dateMs);
            e.remarks = remarks;
            e.source = source;
            e.provider = provider;
            e.refNo = refNo;
            e.updatedAtMs = System.currentTimeMillis();

            if (db.insertImportedEntry(e)) res.addedEntries++;
            else res.skippedEntries++;
        }
        return res;
    }

    private static Result importCsv(String text, KhataDb db) throws Exception {
        List<List<String>> rows = parseCsvRows(text);
        if (rows.size() < 2) throw new IOException("CSV file has no entry rows");

        List<String> hdr = rows.get(0);
        int colDate = findCol(hdr, "date");
        int colType = findCol(hdr, "type");
        int colAmt = findCol(hdr, "amount");
        int colChg = findCol(hdr, "charge");
        int colCat = findCol(hdr, "category");
        int colProv = findCol(hdr, "provider");
        int colSrc = findCol(hdr, "source");
        int colRef = findCol(hdr, "ref");
        int colRem = findCol(hdr, "remark");
        if (colDate < 0 || colType < 0 || colAmt < 0) {
            throw new IOException("CSV must have Date, Type, and Amount columns");
        }

        Result res = new Result();
        for (int r = 1; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            String dateStr = getCell(row, colDate);
            long dateMs = parseIsoDateMs(dateStr);
            if (dateMs <= 0L || Format.isFutureDay(dateMs)) {
                res.skippedEntries++;
                continue;
            }
            String type = getCell(row, colType).trim().toLowerCase(Locale.US);
            if (!Models.TYPE_EXPENSE.equals(type) && !Models.TYPE_INCOME.equals(type)) continue;

            long amountPaisa = Format.parsePaisa(getCell(row, colAmt));
            if (amountPaisa <= 0L) continue;

            long chargePaisa = colChg >= 0 ? Math.max(0L, Format.parsePaisa(getCell(row, colChg))) : 0L;
            String catName = colCat >= 0 ? getCell(row, colCat).trim() : "Other";
            if (catName.isEmpty()) catName = "Other";
            String provRaw = colProv >= 0 ? getCell(row, colProv).trim() : "";
            String provider = provRaw.isEmpty()
                    ? PaymentProviders.CASH
                    : PaymentProviders.fromReceiptLabel(provRaw);
            String source = (colSrc >= 0 && Models.SOURCE_PDF.equalsIgnoreCase(getCell(row, colSrc).trim()))
                    ? Models.SOURCE_PDF : Models.SOURCE_MANUAL;
            String refNo = colRef >= 0 ? getCell(row, colRef).trim() : "";
            if (refNo.isEmpty()) refNo = null;
            String remarks = colRem >= 0 ? getCell(row, colRem).trim() : "";
            if (remarks.isEmpty()) remarks = catName;

            String monthKey = Format.monthKey(dateMs);
            if ((refNo != null && db.findByRefNo(refNo) != null)
                    || db.hasMatchingEntry(monthKey, type, amountPaisa, remarks, dateMs)) {
                res.skippedEntries++;
                continue;
            }

            String catId = resolveCategory(db, new HashMap<String, String>(), "", catName, type, res);
            Entry e = new Entry();
            e.type = type;
            e.amountPaisa = amountPaisa;
            e.chargePaisa = chargePaisa;
            e.categoryId = catId;
            e.dateMs = dateMs;
            e.monthKey = monthKey;
            e.remarks = remarks;
            e.source = source;
            e.provider = provider;
            e.refNo = refNo;
            e.updatedAtMs = System.currentTimeMillis();

            if (db.insertImportedEntry(e)) res.addedEntries++;
            else res.skippedEntries++;
        }
        return res;
    }

    private static String resolveCategory(KhataDb db, Map<String, String> catIdMap,
                                          String origId, String catName, String type, Result res) {
        if (!origId.isEmpty() && catIdMap.containsKey(origId)) return catIdMap.get(origId);
        String name = catName == null ? "" : catName.trim();
        if (!name.isEmpty()) {
            String found = db.findCategoryIdByName(name, type);
            if (found != null) return found;
            Category created = db.addCategory(name, type);
            if (created != null) {
                res.addedCategories++;
                return created.id;
            }
        }
        List<Category> fallback = db.getCategories(type);
        return fallback.isEmpty() ? "cat-exp-other" : fallback.get(0).id;
    }

    private static int findCol(List<String> header, String needle) {
        for (int i = 0; i < header.size(); i++) {
            String h = header.get(i).trim().toLowerCase(Locale.US);
            if (h.contains(needle)) return i;
        }
        return -1;
    }

    private static String getCell(List<String> row, int idx) {
        return (idx >= 0 && idx < row.size()) ? row.get(idx).trim() : "";
    }

    private static long parseIsoDateMs(String s) {
        if (s == null) return -1L;
        String clean = s.trim();
        if (clean.length() < 10) return -1L;
        try {
            String[] p = clean.substring(0, 10).replace('/', '-').split("-");
            if (p.length != 3) return -1L;
            int y = Integer.parseInt(p[0]);
            int m = Integer.parseInt(p[1]);
            int d = Integer.parseInt(p[2]);
            if (y < 2000 || y > 2040 || m < 1 || m > 12 || d < 1 || d > 31) return -1L;
            Calendar c = Calendar.getInstance();
            c.clear();
            c.set(y, m - 1, d, 12, 0, 0);
            return c.getTimeInMillis();
        } catch (Exception e) {
            return -1L;
        }
    }

    private static List<List<String>> parseCsvRows(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean inQuotes = false;

        int i = 0;
        if (!text.isEmpty() && text.charAt(0) == '\uFEFF') i = 1; // strip UTF-8 BOM
        for (; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cell.append(c);
                }
            } else {
                if (c == '"') {
                    inQuotes = true;
                } else if (c == ',') {
                    row.add(cell.toString());
                    cell.setLength(0);
                } else if (c == '\r') {
                    // Wait for \n or treat bare \r as row break.
                    row.add(cell.toString());
                    cell.setLength(0);
                    if (!isEmptyRow(row)) rows.add(row);
                    row = new ArrayList<>();
                    if (i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                } else if (c == '\n') {
                    row.add(cell.toString());
                    cell.setLength(0);
                    if (!isEmptyRow(row)) rows.add(row);
                    row = new ArrayList<>();
                } else {
                    cell.append(c);
                }
            }
        }
        row.add(cell.toString());
        if (!isEmptyRow(row)) rows.add(row);
        return rows;
    }

    private static boolean isEmptyRow(List<String> row) {
        for (String s : row) {
            if (!s.trim().isEmpty()) return false;
        }
        return true;
    }

    private static String readLimited(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int total = 0;
        int n;
        while ((n = in.read(buf)) >= 0) {
            total += n;
            if (total > MAX_BYTES) throw new IOException("File is too large (max 5 MB)");
            out.write(buf, 0, n);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
