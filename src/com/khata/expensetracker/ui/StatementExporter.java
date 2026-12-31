package com.khata.expensetracker.ui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;

import com.khata.expensetracker.data.Format;
import com.khata.expensetracker.data.Models;
import com.khata.expensetracker.data.Models.Entry;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

/** Zero-dependency PDF and PNG statement exporters using built-in Android APIs and the Khata wordmark. */
public final class StatementExporter {
    private static final int COLOR_BG = 0xFFFFFFFF;
    private static final int COLOR_TEXT = 0xFF161616;
    private static final int COLOR_MUTED = 0xFF6B6B68;
    private static final int COLOR_BORDER = 0xFFE4E4E0;
    private static final int COLOR_INCOME = 0xFF157347;
    private static final int COLOR_EXPENSE = 0xFFB42318;
    private static final int PNG_MAX_ROWS = 60;

    private StatementExporter() {}

    public static void writePdf(OutputStream out, String periodLabel, List<Entry> entries, long exportedAtMs)
            throws IOException {
        final int pageW = 595; // A4 width in pt
        final int pageH = 842; // A4 height in pt
        final float margin = 36f;
        final float contentW = pageW - margin * 2f;
        final float rowH = 22f;
        final float footerH = 82f;

        long[] totals = computeTotals(entries);
        PdfDocument doc = new PdfDocument();
        try {
            int pageNum = 1;
            int idx = 0;
            boolean footerDrawn = false;
            do {
                PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create();
                PdfDocument.Page page = doc.startPage(info);
                Canvas canvas = page.getCanvas();
                canvas.drawColor(COLOR_BG);

                float y = margin;
                if (pageNum == 1) {
                    y = drawHeader(canvas, margin, y, contentW, periodLabel, exportedAtMs, 1f);
                } else {
                    KhataWordmarkView.drawWordmark(canvas, margin, y, 16f, COLOR_TEXT);
                    Paint p = textPaint(9.5f, COLOR_MUTED, false, Paint.Align.RIGHT);
                    canvas.drawText(periodLabel + " · Page " + pageNum, margin + contentW, y + 13f, p);
                    y += 28f;
                }

                if (idx < entries.size() || pageNum == 1) {
                    y = drawTableHeader(canvas, margin, y, contentW, 1f);
                    if (entries.isEmpty()) {
                        Paint empty = textPaint(10f, COLOR_MUTED, false, Paint.Align.CENTER);
                        canvas.drawText("No entries in this period.", pageW / 2f, y + 26f, empty);
                        y += 42f;
                    } else {
                        while (idx < entries.size() && y + rowH <= pageH - margin) {
                            drawEntryRow(canvas, margin, y, contentW, entries.get(idx), rowH, 1f);
                            y += rowH;
                            idx++;
                        }
                    }
                }

                if (idx >= entries.size() && y + footerH <= pageH - margin) {
                    drawSummaryFooter(canvas, margin, y + 10f, contentW, totals, 1f);
                    footerDrawn = true;
                }

                doc.finishPage(page);
                pageNum++;
            } while (idx < entries.size() || !footerDrawn);

            doc.writeTo(out);
            out.flush();
        } finally {
            doc.close();
        }
    }

    public static void writePng(OutputStream out, String periodLabel, List<Entry> entries, long exportedAtMs)
            throws IOException {
        final float s = 1.8f; // 1080px crisp width
        final int width = Math.round(600f * s);
        final float margin = 32f * s;
        final float contentW = width - margin * 2f;
        final float rowH = 26f * s;

        int shown = Math.min(entries.size(), PNG_MAX_ROWS);
        boolean truncated = entries.size() > shown;

        float headerH = 54f * s;
        float tableHdrH = 28f * s;
        float bodyH = entries.isEmpty() ? 48f * s : shown * rowH;
        float truncH = truncated ? 28f * s : 0f;
        float footerH = 86f * s;
        int height = Math.round(margin * 2f + headerH + tableHdrH + bodyH + truncH + footerH);

        Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(bmp);
            canvas.drawColor(COLOR_BG);

            long[] totals = computeTotals(entries);
            float y = margin;
            y = drawHeader(canvas, margin, y, contentW, periodLabel, exportedAtMs, s);
            y = drawTableHeader(canvas, margin, y, contentW, s);

            if (entries.isEmpty()) {
                Paint empty = textPaint(11f * s, COLOR_MUTED, false, Paint.Align.CENTER);
                canvas.drawText("No entries in this period.", width / 2f, y + 28f * s, empty);
                y += 48f * s;
            } else {
                for (int i = 0; i < shown; i++) {
                    drawEntryRow(canvas, margin, y, contentW, entries.get(i), rowH, s);
                    y += rowH;
                }
            }

            if (truncated) {
                Paint more = textPaint(9.5f * s, COLOR_MUTED, false, Paint.Align.CENTER);
                canvas.drawText("+" + (entries.size() - shown) + " more entries (export PDF or Excel for full list)",
                        width / 2f, y + 18f * s, more);
                y += truncH;
            }

            drawSummaryFooter(canvas, margin, y + 12f * s, contentW, totals, s);

            if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                throw new IOException("PNG encode failed");
            }
            out.flush();
        } finally {
            bmp.recycle();
        }
    }

    private static float drawHeader(Canvas canvas, float x, float y, float w,
                                    String periodLabel, long exportedAtMs, float s) {
        KhataWordmarkView.drawWordmark(canvas, x, y + 2f * s, 22f * s, COLOR_TEXT);

        Paint rightTitle = textPaint(12f * s, COLOR_TEXT, true, Paint.Align.RIGHT);
        canvas.drawText(periodLabel, x + w, y + 13f * s, rightTitle);

        Paint rightSub = textPaint(8.5f * s, COLOR_MUTED, false, Paint.Align.RIGHT);
        canvas.drawText("Exported " + Format.dateTimeIso(exportedAtMs), x + w, y + 26f * s, rightSub);

        Paint line = new Paint();
        line.setColor(COLOR_BORDER);
        line.setStrokeWidth(1f * s);
        float ly = y + 38f * s;
        canvas.drawLine(x, ly, x + w, ly, line);
        return ly + 14f * s;
    }

    // Plain accounting-style statement totals at the bottom (no pill, no box).
    private static void drawSummaryFooter(Canvas canvas, float x, float y, float w, long[] totals, float s) {
        Paint strongLine = new Paint();
        strongLine.setColor(COLOR_TEXT);
        strongLine.setStrokeWidth(1.2f * s);
        canvas.drawLine(x, y, x + w, y, strongLine);

        Paint subtleLine = new Paint();
        subtleLine.setColor(COLOR_BORDER);
        subtleLine.setStrokeWidth(0.75f * s);

        float labelX = x + w * 0.50f;
        float valX = x + w;
        float rowStep = 20f * s;

        float ry = y + 18f * s;
        canvas.drawText("Total Income", labelX, ry, textPaint(10f * s, COLOR_MUTED, false, Paint.Align.LEFT));
        canvas.drawText(Format.npr(totals[0]), valX, ry, textPaint(10.5f * s, COLOR_INCOME, true, Paint.Align.RIGHT));

        ry += rowStep;
        canvas.drawText("Total Expense", labelX, ry, textPaint(10f * s, COLOR_MUTED, false, Paint.Align.LEFT));
        canvas.drawText(Format.npr(totals[1]), valX, ry, textPaint(10.5f * s, COLOR_EXPENSE, true, Paint.Align.RIGHT));

        float divY = ry + 8f * s;
        canvas.drawLine(labelX, divY, valX, divY, subtleLine);

        long balance = totals[0] - totals[1];
        ry = divY + 18f * s;
        canvas.drawText("Net Balance", labelX, ry, textPaint(11f * s, COLOR_TEXT, true, Paint.Align.LEFT));
        canvas.drawText(Format.npr(balance), valX, ry,
                textPaint(12f * s, balance < 0 ? COLOR_EXPENSE : COLOR_TEXT, true, Paint.Align.RIGHT));

        Paint note = textPaint(8f * s, COLOR_MUTED, false, Paint.Align.LEFT);
        canvas.drawText("Summary", x, y + 18f * s, textPaint(8.5f * s, COLOR_MUTED, true, Paint.Align.LEFT));
        canvas.drawText("NPR statement · Khata", x, y + 34f * s, note);
    }

    private static float drawTableHeader(Canvas canvas, float x, float y, float w, float s) {
        Paint hdr = textPaint(8.5f * s, COLOR_MUTED, true, Paint.Align.LEFT);
        Paint hdrR = textPaint(8.5f * s, COLOR_MUTED, true, Paint.Align.RIGHT);
        float baseY = y + 12f * s;
        canvas.drawText("DATE", x, baseY, hdr);
        canvas.drawText("CATEGORY", x + w * 0.19f, baseY, hdr);
        canvas.drawText("REMARKS", x + w * 0.42f, baseY, hdr);
        canvas.drawText("AMOUNT", x + w, baseY, hdrR);

        Paint line = new Paint();
        line.setColor(COLOR_TEXT);
        line.setStrokeWidth(1f * s);
        float ly = y + 18f * s;
        canvas.drawLine(x, ly, x + w, ly, line);
        return ly + 2f * s;
    }

    private static void drawEntryRow(Canvas canvas, float x, float y, float w, Entry e, float rowH, float s) {
        float baseY = y + rowH * 0.65f;
        boolean inc = Models.TYPE_INCOME.equals(e.type);

        canvas.drawText(Format.dateIso(e.dateMs), x, baseY,
                textPaint(9f * s, COLOR_MUTED, false, Paint.Align.LEFT));
        canvas.drawText(clip(e.categoryName == null || e.categoryName.isEmpty() ? "Other" : e.categoryName, 16),
                x + w * 0.19f, baseY, textPaint(9.5f * s, COLOR_TEXT, true, Paint.Align.LEFT));
        canvas.drawText(clip(e.remarks == null ? "" : e.remarks, 28),
                x + w * 0.42f, baseY, textPaint(9f * s, COLOR_MUTED, false, Paint.Align.LEFT));
        canvas.drawText((inc ? "+" : "-") + Format.npr(e.amountPaisa), x + w, baseY,
                textPaint(9.5f * s, inc ? COLOR_INCOME : COLOR_EXPENSE, true, Paint.Align.RIGHT));

        Paint div = new Paint();
        div.setColor(COLOR_BORDER);
        div.setStrokeWidth(0.75f * s);
        canvas.drawLine(x, y + rowH, x + w, y + rowH, div);
    }

    private static long[] computeTotals(List<Entry> entries) {
        long inc = 0L;
        long exp = 0L;
        for (Entry e : entries) {
            if (Models.TYPE_INCOME.equals(e.type)) inc += e.amountPaisa;
            else if (Models.TYPE_EXPENSE.equals(e.type)) exp += e.amountPaisa;
        }
        return new long[]{inc, exp};
    }

    private static Paint textPaint(float sizePx, int color, boolean bold, Paint.Align align) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setTextSize(sizePx);
        p.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        p.setTextAlign(align);
        return p;
    }

    private static String clip(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        return s.substring(0, Math.max(0, max - 1)) + "…";
    }
}
