package com.khata.expensetracker.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import com.khata.expensetracker.data.Format;
import com.khata.expensetracker.data.Models.CategoryTotal;
import com.khata.expensetracker.data.Models.ChartBar;

import java.util.Collections;
import java.util.List;

/** Flat native Canvas charts with zero third-party chart dependencies. */
public final class ChartViews {
    // Muted flat palette for category slices (reads cleanly on both light and dark surfaces).
    private static final int[] SLICE_COLORS = {
        0xFF2563EB, // blue
        0xFF157347, // green
        0xFFD97706, // amber
        0xFFB42318, // red
        0xFF7C3AED, // violet
        0xFF0D9488, // teal
        0xFF6B7280  // slate
    };

    private ChartViews() {}

    /** Flat donut ring showing category shares with total centered and legend on the right. */
    public static final class CategoryDonutView extends View {
        private List<CategoryTotal> items = Collections.emptyList();
        private final int textColor;
        private final int mutedColor;
        private final int trackColor;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();

        public CategoryDonutView(Context ctx, int textColor, int mutedColor, int trackColor) {
            super(ctx);
            this.textColor = textColor;
            this.mutedColor = mutedColor;
            this.trackColor = trackColor;
        }

        public void setData(List<CategoryTotal> items) {
            this.items = items == null ? Collections.<CategoryTotal>emptyList() : items;
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int h = ThemeHelper.dp(getContext(), 156);
            setMeasuredDimension(w, h);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float dp = getResources().getDisplayMetrics().density;
            int w = getWidth();
            int h = getHeight();

            long total = 0L;
            for (CategoryTotal ct : items) total += ct.totalPaisa;

            float ringSize = Math.min(126 * dp, h - 16 * dp);
            float strokeW = 18 * dp;
            float cx = ringSize / 2f + 4 * dp;
            float cy = h / 2f;
            float r = (ringSize - strokeW) / 2f;
            oval.set(cx - r, cy - r, cx + r, cy + r);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(strokeW);
            paint.setStrokeCap(Paint.Cap.BUTT);

            if (total <= 0L || items.isEmpty()) {
                paint.setColor(trackColor);
                canvas.drawArc(oval, 0f, 360f, false, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(mutedColor);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(12 * dp);
                paint.setTypeface(Typeface.DEFAULT);
                canvas.drawText("No data", cx, cy + 4 * dp, paint);
                return;
            }

            float start = -90f;
            int legendMax = Math.min(items.size(), 5);
            for (int i = 0; i < items.size(); i++) {
                CategoryTotal ct = items.get(i);
                float sweep = (ct.totalPaisa / (float) total) * 360f;
                if (sweep < 0.6f) continue;
                paint.setColor(SLICE_COLORS[i % SLICE_COLORS.length]);
                // Tiny crisp gap between slices when more than one category exists.
                float gap = items.size() > 1 ? Math.min(2f, sweep * 0.15f) : 0f;
                canvas.drawArc(oval, start, Math.max(0.5f, sweep - gap), false, paint);
                start += sweep;
            }

            // Centered total label inside ring
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(mutedColor);
            paint.setTextSize(10 * dp);
            paint.setTypeface(Typeface.DEFAULT);
            canvas.drawText("TOTAL", cx, cy - 4 * dp, paint);
            paint.setColor(textColor);
            paint.setTextSize(12 * dp);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            String shortTotal = Format.npr(total);
            if (shortTotal.length() > 12) {
                shortTotal = shortTotal.replace(".00", "");
            }
            canvas.drawText(shortTotal, cx, cy + 12 * dp, paint);

            // Right-side legend (up to 5 top slices)
            float lx = ringSize + 24 * dp;
            float rowH = 22 * dp;
            float lyStart = cy - ((legendMax - 1) * rowH) / 2f;
            float sw = 9 * dp;
            for (int i = 0; i < legendMax; i++) {
                CategoryTotal ct = items.get(i);
                float ly = lyStart + i * rowH;
                paint.setColor(SLICE_COLORS[i % SLICE_COLORS.length]);
                canvas.drawRoundRect(lx, ly - sw + 1 * dp, lx + sw, ly + 1 * dp, 2 * dp, 2 * dp, paint);

                int pct = Math.round((ct.totalPaisa * 100f) / total);
                paint.setTextAlign(Paint.Align.LEFT);
                paint.setColor(textColor);
                paint.setTextSize(12 * dp);
                paint.setTypeface(Typeface.DEFAULT);
                String name = ct.categoryName.length() > 14
                        ? ct.categoryName.substring(0, 13) + "…"
                        : ct.categoryName;
                canvas.drawText(name, lx + sw + 8 * dp, ly + 1 * dp, paint);

                paint.setTextAlign(Paint.Align.RIGHT);
                paint.setColor(mutedColor);
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                canvas.drawText(pct + "%", w, ly + 1 * dp, paint);
            }
        }
    }

    /** Horizontal proportional bars for category breakdown. */
    public static final class CategoryBarView extends View {
        private List<CategoryTotal> items = Collections.emptyList();
        private final int textColor;
        private final int mutedColor;
        private final int trackColor;
        private int barColor;
        private String emptyText = "No data for this period";
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public CategoryBarView(Context ctx, int textColor, int mutedColor, int trackColor, int barColor) {
            super(ctx);
            this.textColor = textColor;
            this.mutedColor = mutedColor;
            this.trackColor = trackColor;
            this.barColor = barColor;
        }

        public void setData(List<CategoryTotal> items, int barColor, String emptyText) {
            this.items = items == null ? Collections.<CategoryTotal>emptyList() : items;
            this.barColor = barColor;
            if (emptyText != null) this.emptyText = emptyText;
            requestLayout();
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int rowH = ThemeHelper.dp(getContext(), 48);
            int minH = ThemeHelper.dp(getContext(), 56);
            int h = items.isEmpty() ? minH : items.size() * rowH;
            setMeasuredDimension(w, h);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float dp = getResources().getDisplayMetrics().density;
            int w = getWidth();

            if (items.isEmpty()) {
                paint.setColor(mutedColor);
                paint.setTextSize(13 * dp);
                paint.setTypeface(Typeface.DEFAULT);
                paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(emptyText, w / 2f, getHeight() / 2f + 4 * dp, paint);
                return;
            }

            long total = 0L;
            long max = 1L;
            for (CategoryTotal ct : items) {
                total += ct.totalPaisa;
                if (ct.totalPaisa > max) max = ct.totalPaisa;
            }

            float rowH = 48 * dp;
            float barH = 8 * dp;
            float radius = 4 * dp;

            for (int i = 0; i < items.size(); i++) {
                CategoryTotal ct = items.get(i);
                float top = i * rowH + 6 * dp;

                paint.setTextAlign(Paint.Align.LEFT);
                paint.setColor(textColor);
                paint.setTextSize(13 * dp);
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                canvas.drawText(ct.categoryName, 0, top + 14 * dp, paint);

                int pct = total > 0 ? Math.round((ct.totalPaisa * 100f) / total) : 0;
                paint.setTextAlign(Paint.Align.RIGHT);
                paint.setColor(mutedColor);
                paint.setTypeface(Typeface.DEFAULT);
                canvas.drawText(Format.npr(ct.totalPaisa) + " (" + pct + "%)", w, top + 14 * dp, paint);

                float barTop = top + 24 * dp;
                paint.setColor(trackColor);
                canvas.drawRoundRect(0, barTop, w, barTop + barH, radius, radius, paint);

                float fillW = Math.max(barH, w * (ct.totalPaisa / (float) max));
                paint.setColor(barColor);
                canvas.drawRoundRect(0, barTop, fillW, barTop + barH, radius, radius, paint);
            }
        }
    }

    /** Grouped Income vs Expense bars supporting 6, 7, or 12 slots (Day / Week / Month / Year). */
    public static final class PeriodBarView extends View {
        private List<ChartBar> items = Collections.emptyList();
        private final int textColor;
        private final int mutedColor;
        private final int borderColor;
        private final int highlightBg;
        private final int incomeColor;
        private final int expenseColor;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public PeriodBarView(Context ctx, int textColor, int mutedColor, int borderColor,
                             int highlightBg, int incomeColor, int expenseColor) {
            super(ctx);
            this.textColor = textColor;
            this.mutedColor = mutedColor;
            this.borderColor = borderColor;
            this.highlightBg = highlightBg;
            this.incomeColor = incomeColor;
            this.expenseColor = expenseColor;
        }

        public void setData(List<ChartBar> items) {
            this.items = items == null ? Collections.<ChartBar>emptyList() : items;
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int h = ThemeHelper.dp(getContext(), 200);
            setMeasuredDimension(w, h);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (items.isEmpty()) return;

            float dp = getResources().getDisplayMetrics().density;
            int w = getWidth();
            int h = getHeight();
            float topPad = 26 * dp;
            float bottomPad = 28 * dp;
            float baseLine = h - bottomPad;
            float chartH = baseLine - topPad;

            long max = 1L;
            for (ChartBar b : items) {
                if (b.incomePaisa > max) max = b.incomePaisa;
                if (b.expensePaisa > max) max = b.expensePaisa;
            }

            // Legend
            paint.setTextSize(11 * dp);
            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setColor(incomeColor);
            canvas.drawRect(0, 4 * dp, 10 * dp, 14 * dp, paint);
            paint.setColor(mutedColor);
            canvas.drawText("Income", 14 * dp, 13 * dp, paint);
            paint.setColor(expenseColor);
            canvas.drawRect(72 * dp, 4 * dp, 82 * dp, 14 * dp, paint);
            paint.setColor(mutedColor);
            canvas.drawText("Expense", 86 * dp, 13 * dp, paint);

            // Baseline
            paint.setColor(borderColor);
            paint.setStrokeWidth(1 * dp);
            canvas.drawLine(0, baseLine, w, baseLine, paint);

            int count = items.size();
            float slot = w / (float) count;
            float barW = count >= 10
                    ? Math.max(4 * dp, Math.min(9 * dp, slot * 0.30f))
                    : Math.min(16 * dp, slot * 0.28f);
            float gap = count >= 10 ? 1.5f * dp : 3 * dp;

            for (int i = 0; i < count; i++) {
                ChartBar b = items.get(i);
                float cx = slot * i + slot / 2f;

                if (b.highlighted) {
                    paint.setColor(highlightBg);
                    canvas.drawRoundRect(slot * i + 2 * dp, topPad - 4 * dp,
                            slot * (i + 1) - 2 * dp, baseLine, 6 * dp, 6 * dp, paint);
                }

                float incH = (b.incomePaisa / (float) max) * chartH;
                if (b.incomePaisa > 0 && incH < 3 * dp) incH = 3 * dp;
                paint.setColor(incomeColor);
                canvas.drawRect(cx - gap / 2f - barW, baseLine - incH, cx - gap / 2f, baseLine, paint);

                float expH = (b.expensePaisa / (float) max) * chartH;
                if (b.expensePaisa > 0 && expH < 3 * dp) expH = 3 * dp;
                paint.setColor(expenseColor);
                canvas.drawRect(cx + gap / 2f, baseLine - expH, cx + gap / 2f + barW, baseLine, paint);

                paint.setColor(b.highlighted ? textColor : mutedColor);
                paint.setTypeface(b.highlighted ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize((count >= 10 ? 10 : 11) * dp);
                canvas.drawText(b.label, cx, h - 8 * dp, paint);
            }
        }
    }
}
