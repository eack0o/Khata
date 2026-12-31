import com.khata.expensetracker.data.CategoryBuckets;
import com.khata.expensetracker.data.Format;
import com.khata.expensetracker.data.Models;
import com.khata.expensetracker.data.Models.Category;
import com.khata.expensetracker.data.Models.Entry;
import com.khata.expensetracker.export.Exporter;
import com.khata.expensetracker.pdf.PdfTextExtractor;
import com.khata.expensetracker.pdf.ReceiptParser;
import com.khata.expensetracker.pdf.ReceiptParser.ParsedReceipt;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Host-side self-checks for pure-Java core logic (no Android SDK required). */
public final class HostTests {
    private static int passed = 0;

    public static void main(String[] args) throws Exception {
        testFormat();
        testCategoryBuckets();
        testReceiptParser();
        testPdfTextExtractorPlain();
        testPdfTextExtractorFlateAndCMap();
        testExporterJsonAndXlsx();
        System.out.println("PASS: " + passed + " checks");
    }

    private static void testCategoryBuckets() {
        eq(Models.BUCKET_NEEDS, CategoryBuckets.classify("Food"), "food -> needs");
        eq(Models.BUCKET_NEEDS, CategoryBuckets.classify("Kirana"), "kirana -> needs");
        eq(Models.BUCKET_NEEDS, CategoryBuckets.classify("Room Rent"), "room rent -> needs");
        eq(Models.BUCKET_NEEDS, CategoryBuckets.classify("Health Insurance"), "health insurance -> needs");
        eq(Models.BUCKET_WANTS, CategoryBuckets.classify("Snacks"), "snacks -> wants");
        eq(Models.BUCKET_WANTS, CategoryBuckets.classify("Khaja"), "khaja -> wants");
        eq(Models.BUCKET_WANTS, CategoryBuckets.classify("Chiya"), "chiya -> wants");
        eq(Models.BUCKET_WANTS, CategoryBuckets.classify("Momo"), "momo -> wants");
        eq(Models.BUCKET_WANTS, CategoryBuckets.classify("Gaming"), "gaming -> wants");
        eq(Models.BUCKET_WANTS, CategoryBuckets.classify("Unknown Custom"), "unknown -> wants");
        eq(Models.BUCKET_SAVINGS, CategoryBuckets.classify("Savings"), "savings -> savings");
        eq(Models.BUCKET_SAVINGS, CategoryBuckets.classify("SIP"), "sip -> savings");
        eq(Models.BUCKET_SAVINGS, CategoryBuckets.classify("Life Insurance"), "life insurance -> savings");
        eq(Models.BUCKET_SAVINGS, CategoryBuckets.classify("Bachat"), "bachat -> savings");
        eq(Models.BUCKET_SAVINGS, CategoryBuckets.classify("NEPSE"), "nepse -> savings");
    }

    private static void testFormat() {
        eq("Rs. 500", Format.npr(50000L), "npr whole");
        eq("Rs. 1,25,000.50", Format.npr(12500050L), "npr south asian grouping");
        eq("-Rs. 42.05", Format.npr(-4205L), "npr negative");
        eq(125050L, Format.parsePaisa("NPR 1,250.50"), "parse NPR");
        eq(50000L, Format.parsePaisa("Rs. 500"), "parse Rs.");
        eq(1234L, Format.parsePaisa("12.34"), "parse decimal");
        eq(1235L, Format.parsePaisa("12.346"), "parse rounding");
        eq(-1L, Format.parsePaisa("-50"), "reject negative");
        eq(-1L, Format.parsePaisa("abc"), "reject text");
        eq("2026-11", Format.shiftMonth("2026-12", -1), "shift prev month");
        eq("2027-01", Format.shiftMonth("2026-12", 1), "shift next year");
        eq("Dec 2026", Format.monthLabel("2026-12"), "month label");
        long now = System.currentTimeMillis();
        assertTrue(!Format.isFutureDay(now), "today not future");
        assertTrue(!Format.isFutureDay(now - 86_400_000L), "yesterday not future");
        assertTrue(Format.isFutureDay(now + 2L * 86_400_000L), "2 days ahead is future");
    }

    private static void testReceiptParser() {
        // 1. Khalti expense receipt with fee & BS/AD date
        String khalti = "Khalti Payment Receipt\n"
                + "Status: Payment Successful\n"
                + "Paid To: WorldLink Communications\n"
                + "Transaction ID: KH7890123\n"
                + "Amount: NPR 1,500.00\n"
                + "Service Charge: NPR 0.00\n"
                + "Date: 2083-09-15 / 2026-12-30\n";
        ParsedReceipt r1 = ReceiptParser.parse(khalti);
        assertTrue(r1.hasText, "khalti hasText");
        eq("Khalti", r1.provider, "khalti provider");
        eq(Models.TYPE_EXPENSE, r1.type, "khalti type");
        eq(150000L, r1.amountPaisa, "khalti amount");
        eq("KH7890123", r1.refNo, "khalti ref");
        eq("Bills", r1.suggestedCategory, "khalti category");
        eq("2026-12-30", Format.dateIso(r1.dateMs), "khalti skips BS date, picks AD");

        // 2. eSewa income receipt
        String esewa = "eSewa Money Received\n"
                + "Received From: Sita Sharma\n"
                + "Reference Code: ESW556677\n"
                + "Total Amount: Rs. 2,500.75\n"
                + "Cashback: Rs. 10.00\n"
                + "Date: 30 Dec 2026\n";
        ParsedReceipt r2 = ReceiptParser.parse(esewa);
        eq("eSewa", r2.provider, "esewa provider");
        eq(Models.TYPE_INCOME, r2.type, "esewa type");
        eq(250075L, r2.amountPaisa, "esewa amount skips cashback");
        eq("ESW556677", r2.refNo, "esewa ref");
        eq("2026-12-30", Format.dateIso(r2.dateMs), "esewa text date");

        // 3. Real eSewa Received PDF extracted text (multi-line label / ": value")
        String esewaRealInc = "eSewa load from Jyoti\nBikas Bank\nPAYMENT RECEIPT\n"
                + "Reference Code\n: 1YYCEF9\nDate\n: 2026-12-29 08:14 PM NPT\n"
                + "Amount\n: 2000.00\nChannel\n: THIRDPARTY\nStatus\n: COMPLETE\n"
                + "Purpose Of Transaction\n: Utility Payment\nReceiver\n: 9743327066\n"
                + "Sender Name\n: ANUBHAV ADVERTISING\nSource Bank Name\n: JYOTI BIKAS BANK LTD.\n";
        ParsedReceipt rRealInc = ReceiptParser.parse(esewaRealInc);
        eq("eSewa", rRealInc.provider, "real esewa inc provider");
        eq(Models.TYPE_INCOME, rRealInc.type, "real esewa inc type");
        eq(200000L, rRealInc.principalPaisa, "real esewa inc principal");
        eq(0L, rRealInc.chargePaisa, "real esewa inc charge");
        eq(200000L, rRealInc.amountPaisa, "real esewa inc total");
        eq("1YYCEF9", rRealInc.refNo, "real esewa inc ref");
        eq("2026-12-29", Format.dateIso(rRealInc.dateMs), "real esewa inc date");
        eq("ANUBHAV ADVERTISING", rRealInc.counterparty, "real esewa inc sender");

        // 4. Real eSewa Sent PDF extracted text with Service Charge 10.0
        String esewaRealSent = "eSewa to Nabil bank\nPAYMENT RECEIPT\n"
                + "Reference Code\n: 1YZ89VS\nDate\n: 2026-12-30 11:19 AM NPT\n"
                + "Amount\n: 500.00\nChannel\n: App\nStatus\n: COMPLETE\n"
                + "Service Charge\n: 10.0\nDestination Account\nNumber\n: 05810017518447\n"
                + "Destination Bank Name\n: NABIL BANK LTD.\nRemarks\n: Safe money\n";
        ParsedReceipt rRealSent = ReceiptParser.parse(esewaRealSent);
        eq("eSewa", rRealSent.provider, "real esewa sent provider");
        eq(Models.TYPE_EXPENSE, rRealSent.type, "real esewa sent type");
        eq(50000L, rRealSent.principalPaisa, "real esewa sent principal");
        eq(1000L, rRealSent.chargePaisa, "real esewa sent charge");
        eq(51000L, rRealSent.amountPaisa, "real esewa sent total (500 + 10)");
        eq("1YZ89VS", rRealSent.refNo, "real esewa sent ref");
        eq("2026-12-30", Format.dateIso(rRealSent.dateMs), "real esewa sent date");
        assertTrue(rRealSent.remarks.contains("Safe money"), "real esewa sent remarks: " + rRealSent.remarks);

        // 5. Real Nabil Bank / NepalPay PNG OCR text (space-separated, no colons)
        String nabilOcr = "NEPALPAY Payment For SHRISTI HARDWARE AND BIJU\n"
                + "Reference Code 356111779\n"
                + "Txn Amount NPR 1,020.00\n"
                + "Date/Time 24 Dec 2026,06:45 PM\n"
                + "Channel Online\n"
                + "Service Name NQR Merchant\n"
                + "Initiator 9767913308\n"
                + "Qr Merchant Name SHRISTI HARDWARE AND BIJU\n"
                + "Remarks pay\n"
                + "Status SUCCESS\n";
        ParsedReceipt rNabil = ReceiptParser.parse(nabilOcr);
        eq("NepalPay", rNabil.provider, "nabil provider");
        eq(Models.TYPE_EXPENSE, rNabil.type, "nabil type");
        eq(102000L, rNabil.amountPaisa, "nabil amount");
        eq(0L, rNabil.chargePaisa, "nabil charge");
        eq("356111779", rNabil.refNo, "nabil ref");
        eq("2026-12-24", Format.dateIso(rNabil.dateMs), "nabil date");
        eq("SHRISTI HARDWARE AND BIJU", rNabil.counterparty, "nabil merchant");
        eq("Shopping", rNabil.suggestedCategory, "nabil category");

        // 6. Image-only PDF empty text
        ParsedReceipt r3 = ReceiptParser.parse("   \n\t ");
        assertTrue(!r3.hasText, "empty text flagged");
    }

    private static void testPdfTextExtractorPlain() {
        String content = "BT /F1 12 Tf 50 700 Td (eSewa Payment Receipt) Tj 0 -20 Td [(Amount: ) -150 (NPR 450.00)] TJ ET";
        byte[] pdf = buildPdf(false, null, content.getBytes(StandardCharsets.ISO_8859_1));
        String text = PdfTextExtractor.extract(pdf);
        assertTrue(text.contains("eSewa Payment Receipt"), "plain PDF line 1: " + text);
        assertTrue(text.contains("NPR 450.00"), "plain PDF TJ amount: " + text);
    }

    private static void testPdfTextExtractorFlateAndCMap() {
        String cmap = "/CIDInit /ProcSet findresource begin\n"
                + "begincmap\n"
                + "1 beginbfchar\n<0001> <0041>\nendbfchar\n"
                + "1 beginbfrange\n<0002> <0004> <0031>\nendbfrange\n"
                + "endcmap\n";
        // <0001><0002><0003><0004> => "A123"
        String content = "BT /F1 12 Tf 10 10 Td <0001000200030004> Tj ET";
        byte[] pdf = buildPdf(true, cmap.getBytes(StandardCharsets.ISO_8859_1),
                content.getBytes(StandardCharsets.ISO_8859_1));
        String text = PdfTextExtractor.extract(pdf);
        eq("A123", text, "flate + ToUnicode CMap extraction");
    }

    private static void testExporterJsonAndXlsx() throws Exception {
        Category c = new Category();
        c.id = "cat-exp-food";
        c.name = "Food & Tea";
        c.type = Models.TYPE_EXPENSE;
        c.sortOrder = 0;

        Entry e = new Entry();
        e.id = "e-1";
        e.type = Models.TYPE_EXPENSE;
        e.amountPaisa = 35050L;
        e.categoryId = c.id;
        e.categoryName = c.name;
        e.dateMs = 1798611300000L; // 2026-12-30
        e.monthKey = "2026-12";
        e.source = Models.SOURCE_PDF;
        e.refNo = "REF<1>&\"2\"";
        e.remarks = "Momo & \"chiya\"\nline2";

        String json = Exporter.toJson(Collections.singletonList(c), Collections.singletonList(e), 1798611300000L);
        assertTrue(json.contains("\"currency\": \"NPR\""), "json currency");
        assertTrue(json.contains("\"amount\": 350.50"), "json amount");
        assertTrue(json.contains("\\\"chiya\\\"\\nline2"), "json escapes");

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        Exporter.writeXlsx(bos, Collections.singletonList(e));
        byte[] xlsx = bos.toByteArray();

        Set<String> entryNames = new HashSet<>();
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setNamespaceAware(true);
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry ze;
            while ((ze = zis.getNextEntry()) != null) {
                entryNames.add(ze.getName());
                ByteArrayOutputStream xmlOut = new ByteArrayOutputStream();
                byte[] buf = new byte[1024];
                int n;
                while ((n = zis.read(buf)) >= 0) xmlOut.write(buf, 0, n);
                // Every XML part inside .xlsx must parse cleanly.
                dbf.newDocumentBuilder().parse(new ByteArrayInputStream(xmlOut.toByteArray()));
                if ("xl/worksheets/sheet1.xml".equals(ze.getName())) {
                    String sheet = xmlOut.toString("UTF-8");
                    assertTrue(sheet.contains("<v>350.50</v>"), "xlsx numeric amount");
                    assertTrue(sheet.contains("Food &amp; Tea"), "xlsx xml escape");
                }
            }
        }
        assertTrue(entryNames.contains("[Content_Types].xml"), "xlsx content types");
        assertTrue(entryNames.contains("xl/workbook.xml"), "xlsx workbook");
        assertTrue(entryNames.contains("xl/worksheets/sheet1.xml"), "xlsx sheet1");
    }

    private static byte[] buildPdf(boolean flate, byte[] cmapStream, byte[] contentStream) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeAscii(out, "%PDF-1.4\n");
        if (cmapStream != null) {
            byte[] payload = flate ? deflate(cmapStream) : cmapStream;
            writeAscii(out, "1 0 obj\n<< /Length " + payload.length + (flate ? " /Filter /FlateDecode" : "") + " >>\nstream\n");
            out.write(payload, 0, payload.length);
            writeAscii(out, "\nendstream\nendobj\n");
        }
        byte[] payload = flate ? deflate(contentStream) : contentStream;
        writeAscii(out, "2 0 obj\n<< /Length " + payload.length + (flate ? " /Filter /FlateDecode" : "") + " >>\nstream\n");
        out.write(payload, 0, payload.length);
        writeAscii(out, "\nendstream\nendobj\n%%EOF\n");
        return out.toByteArray();
    }

    private static byte[] deflate(byte[] raw) {
        Deflater d = new Deflater();
        d.setInput(raw);
        d.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        while (!d.finished()) {
            int n = d.deflate(buf);
            out.write(buf, 0, n);
        }
        d.end();
        return out.toByteArray();
    }

    private static void writeAscii(ByteArrayOutputStream out, String s) {
        byte[] b = s.getBytes(StandardCharsets.ISO_8859_1);
        out.write(b, 0, b.length);
    }

    private static void eq(Object expected, Object actual, String label) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(label + ": expected <" + expected + "> but got <" + actual + ">");
        }
        passed++;
    }

    private static void assertTrue(boolean cond, String label) {
        if (!cond) throw new AssertionError("Failed: " + label);
        passed++;
    }
}
