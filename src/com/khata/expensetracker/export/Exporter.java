package com.khata.expensetracker.export;

import com.khata.expensetracker.data.Format;
import com.khata.expensetracker.data.Models.Category;
import com.khata.expensetracker.data.Models.Entry;
import com.khata.expensetracker.data.PaymentProviders;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Pure-Java JSON and minimal OOXML (.xlsx) exporter with zero external dependencies. */
public final class Exporter {
    private Exporter() {}

    public static String toJson(List<Category> categories, List<Entry> entries, long exportedAtMs) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        sb.append("  \"currency\": ").append(q(Format.CURRENCY_CODE)).append(",\n");
        sb.append("  \"exportedAt\": ").append(q(Format.dateTimeIso(exportedAtMs))).append(",\n");
        sb.append("  \"exportedAtMs\": ").append(exportedAtMs).append(",\n");

        sb.append("  \"categories\": [\n");
        for (int i = 0; i < categories.size(); i++) {
            Category c = categories.get(i);
            sb.append("    {")
              .append("\"id\": ").append(q(c.id)).append(", ")
              .append("\"name\": ").append(q(c.name)).append(", ")
              .append("\"type\": ").append(q(c.type)).append(", ")
              .append("\"bucket\": ").append(q(c.bucket == null ? "wants" : c.bucket)).append(", ")
              .append("\"sortOrder\": ").append(c.sortOrder)
              .append("}");
            if (i < categories.size() - 1) sb.append(',');
            sb.append('\n');
        }
        sb.append("  ],\n");

        sb.append("  \"entries\": [\n");
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            sb.append("    {")
              .append("\"id\": ").append(q(e.id)).append(", ")
              .append("\"type\": ").append(q(e.type)).append(", ")
              .append("\"amount\": ").append(Format.amountExcel(e.amountPaisa)).append(", ")
              .append("\"amountPaisa\": ").append(e.amountPaisa).append(", ")
              .append("\"charge\": ").append(Format.amountExcel(e.chargePaisa)).append(", ")
              .append("\"chargePaisa\": ").append(e.chargePaisa).append(", ")
              .append("\"currency\": ").append(q(Format.CURRENCY_CODE)).append(", ")
              .append("\"categoryId\": ").append(q(e.categoryId)).append(", ")
              .append("\"category\": ").append(q(e.categoryName == null ? "" : e.categoryName)).append(", ")
              .append("\"date\": ").append(q(Format.dateIso(e.dateMs))).append(", ")
              .append("\"dateMs\": ").append(e.dateMs).append(", ")
              .append("\"monthKey\": ").append(q(e.monthKey)).append(", ")
              .append("\"source\": ").append(q(e.source)).append(", ")
              .append("\"provider\": ").append(q(PaymentProviders.normalize(e.provider))).append(", ")
              .append("\"refNo\": ").append(e.refNo == null ? "null" : q(e.refNo)).append(", ")
              .append("\"remarks\": ").append(q(e.remarks == null ? "" : e.remarks))
              .append("}");
            if (i < entries.size() - 1) sb.append(',');
            sb.append('\n');
        }
        sb.append("  ]\n");
        sb.append("}\n");
        return sb.toString();
    }

    public static void writeJson(OutputStream out, List<Category> categories, List<Entry> entries, long exportedAtMs)
            throws IOException {
        byte[] bytes = toJson(categories, entries, exportedAtMs).getBytes(StandardCharsets.UTF_8);
        out.write(bytes);
        out.flush();
    }

    public static void writeCsv(OutputStream out, List<Entry> entries) throws IOException {
        StringBuilder sb = new StringBuilder(256 + entries.size() * 96);
        sb.append("Date,Type,Amount (NPR),Charge (NPR),Category,Provider,Source,Ref No,Remarks\n");
        for (Entry e : entries) {
            sb.append(csvCell(Format.dateIso(e.dateMs))).append(',')
              .append(csvCell(e.type)).append(',')
              .append(Format.amountExcel(e.amountPaisa)).append(',')
              .append(Format.amountExcel(e.chargePaisa)).append(',')
              .append(csvCell(e.categoryName)).append(',')
              .append(csvCell(PaymentProviders.nameOf(e.provider))).append(',')
              .append(csvCell(e.source)).append(',')
              .append(csvCell(e.refNo)).append(',')
              .append(csvCell(e.remarks))
              .append('\n');
        }
        out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private static String csvCell(String s) {
        if (s == null || s.isEmpty()) return "";
        // Neutralize spreadsheet formula injection (CWE-1236) on untrusted receipt/remark text.
        char first = s.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            s = "'" + s;
        }
        boolean quote = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == ',' || c == '"' || c == '\n' || c == '\r') {
                quote = true;
                break;
            }
        }
        if (!quote) return s;
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    public static void writeXlsx(OutputStream out, List<Entry> entries) throws IOException {
        ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8);
        try {
            putEntry(zip, "[Content_Types].xml", CONTENT_TYPES_XML);
            putEntry(zip, "_rels/.rels", ROOT_RELS_XML);
            putEntry(zip, "xl/workbook.xml", WORKBOOK_XML);
            putEntry(zip, "xl/_rels/workbook.xml.rels", WORKBOOK_RELS_XML);
            putEntry(zip, "xl/styles.xml", STYLES_XML);
            putEntry(zip, "xl/worksheets/sheet1.xml", buildSheetXml(entries));
            zip.finish();
        } finally {
            zip.flush();
        }
    }

    private static String buildSheetXml(List<Entry> entries) {
        StringBuilder sb = new StringBuilder(1024 + entries.size() * 256);
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">");
        sb.append("<cols>")
          .append("<col min=\"1\" max=\"1\" width=\"13\" customWidth=\"1\"/>")
          .append("<col min=\"2\" max=\"2\" width=\"10\" customWidth=\"1\"/>")
          .append("<col min=\"3\" max=\"3\" width=\"14\" customWidth=\"1\"/>")
          .append("<col min=\"4\" max=\"4\" width=\"18\" customWidth=\"1\"/>")
          .append("<col min=\"5\" max=\"5\" width=\"9\" customWidth=\"1\"/>")
          .append("<col min=\"6\" max=\"6\" width=\"20\" customWidth=\"1\"/>")
          .append("<col min=\"7\" max=\"7\" width=\"34\" customWidth=\"1\"/>")
          .append("</cols>");
        sb.append("<sheetData>");

        // Header row (style index 1 = bold)
        sb.append("<row r=\"1\">");
        String[] headers = {"Date", "Type", "Amount (NPR)", "Category", "Source", "Ref No", "Remarks"};
        for (int c = 0; c < headers.length; c++) {
            appendInlineStr(sb, colLetter(c) + "1", headers[c], 1);
        }
        sb.append("</row>");

        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            int r = i + 2;
            sb.append("<row r=\"").append(r).append("\">");
            appendInlineStr(sb, "A" + r, Format.dateIso(e.dateMs), 0);
            appendInlineStr(sb, "B" + r, e.type == null ? "" : e.type, 0);
            // Numeric cell with 0.00 number format (style index 2)
            sb.append("<c r=\"C").append(r).append("\" s=\"2\"><v>")
              .append(Format.amountExcel(e.amountPaisa))
              .append("</v></c>");
            appendInlineStr(sb, "D" + r, e.categoryName == null ? "" : e.categoryName, 0);
            appendInlineStr(sb, "E" + r, e.source == null ? "" : e.source, 0);
            appendInlineStr(sb, "F" + r, e.refNo == null ? "" : e.refNo, 0);
            appendInlineStr(sb, "G" + r, e.remarks == null ? "" : e.remarks, 0);
            sb.append("</row>");
        }

        sb.append("</sheetData></worksheet>");
        return sb.toString();
    }

    private static void appendInlineStr(StringBuilder sb, String ref, String text, int styleIdx) {
        sb.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"");
        if (styleIdx > 0) sb.append(" s=\"").append(styleIdx).append('"');
        sb.append("><is><t xml:space=\"preserve\">").append(xmlEscape(text)).append("</t></is></c>");
    }

    private static String colLetter(int idx) {
        return String.valueOf((char) ('A' + idx));
    }

    private static void putEntry(ZipOutputStream zip, String name, String content) throws IOException {
        ZipEntry ze = new ZipEntry(name);
        zip.putNextEntry(ze);
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String q(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder(s.length() + 2);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    private static String xmlEscape(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            // Strip XML 1.0 illegal control characters so Excel never complains.
            if (c < 0x20 && c != '\t' && c != '\n' && c != '\r') continue;
            switch (c) {
                case '&': sb.append("&amp;"); break;
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '"': sb.append("&quot;"); break;
                case '\'': sb.append("&apos;"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }

    private static final String CONTENT_TYPES_XML =
        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
        + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
        + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
        + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
        + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
        + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
        + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
        + "</Types>";

    private static final String ROOT_RELS_XML =
        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
        + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
        + "</Relationships>";

    private static final String WORKBOOK_XML =
        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
        + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\""
        + " xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
        + "<sheets><sheet name=\"Khata\" sheetId=\"1\" r:id=\"rId1\"/></sheets>"
        + "</workbook>";

    private static final String WORKBOOK_RELS_XML =
        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
        + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
        + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
        + "</Relationships>";

    private static final String STYLES_XML =
        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
        + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
        + "<numFmts count=\"1\"><numFmt numFmtId=\"164\" formatCode=\"0.00\"/></numFmts>"
        + "<fonts count=\"2\">"
        + "<font><sz val=\"11\"/><name val=\"Calibri\"/></font>"
        + "<font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font>"
        + "</fonts>"
        + "<fills count=\"2\">"
        + "<fill><patternFill patternType=\"none\"/></fill>"
        + "<fill><patternFill patternType=\"gray125\"/></fill>"
        + "</fills>"
        + "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>"
        + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
        + "<cellXfs count=\"3\">"
        + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>"
        + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/>"
        + "<xf numFmtId=\"164\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>"
        + "</cellXfs>"
        + "</styleSheet>";
}
