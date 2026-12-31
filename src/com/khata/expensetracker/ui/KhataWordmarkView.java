package com.khata.expensetracker.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Geometric vector wordmark "Khata" (capital K + lowercase hata) matching the launcher logo. */
public final class KhataWordmarkView extends View {
    private static final float TOTAL_W = 432f;
    private static final float TOTAL_H = 100f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float heightPx;

    public KhataWordmarkView(Context ctx, float heightDp, int color) {
        super(ctx);
        this.heightPx = ThemeHelper.dp(ctx, heightDp);
        this.paint.setColor(color);
        this.paint.setStyle(Paint.Style.FILL);
        setContentDescription("Khata");
        buildWordmarkPath();
    }

    public static void drawWordmark(Canvas canvas, float left, float top, float heightPx, int color) {
        Path p = new Path();
        appendWordmarkPath(p);
        Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        pt.setColor(color);
        pt.setStyle(Paint.Style.FILL);
        float scale = heightPx / TOTAL_H;
        canvas.save();
        canvas.translate(left, top);
        canvas.scale(scale, scale);
        canvas.drawPath(p, pt);
        canvas.restore();
    }

    private void buildWordmarkPath() {
        appendWordmarkPath(path);
    }

    private static void appendWordmarkPath(Path path) {
        path.reset();
        path.setFillType(Path.FillType.EVEN_ODD);

        // K (capital, x: 0..96, y: 0..100) — exact same geometry as ic_launcher_foreground.xml
        path.addRect(0f, 0f, 24f, 100f, Path.Direction.CW);
        path.moveTo(29f, 50f);
        path.lineTo(79f, 0f);
        path.lineTo(96f, 0f);
        path.lineTo(96f, 14f);
        path.lineTo(60f, 50f);
        path.lineTo(96f, 86f);
        path.lineTo(96f, 100f);
        path.lineTo(79f, 100f);
        path.close();

        // h (lowercase, x: 116..186, ascender y: 0..100, shoulder y: 30..100)
        float hx = 116f;
        path.addRect(hx, 0f, hx + 20f, 100f, Path.Direction.CW);
        path.moveTo(hx + 20f, 30f);
        path.lineTo(hx + 56f, 30f);
        path.lineTo(hx + 70f, 44f);
        path.lineTo(hx + 70f, 100f);
        path.lineTo(hx + 50f, 100f);
        path.lineTo(hx + 50f, 50f);
        path.lineTo(hx + 20f, 50f);
        path.close();

        // a (lowercase, x: 204..272, y: 30..100)
        addLowercaseA(path, 204f);

        // t (lowercase, x: 288..346, y: 8..100)
        float tx = 288f;
        path.moveTo(tx + 16f, 8f);
        path.lineTo(tx + 36f, 8f);
        path.lineTo(tx + 36f, 30f);
        path.lineTo(tx + 56f, 30f);
        path.lineTo(tx + 56f, 48f);
        path.lineTo(tx + 36f, 48f);
        path.lineTo(tx + 36f, 82f);
        path.lineTo(tx + 56f, 82f);
        path.lineTo(tx + 56f, 100f);
        path.lineTo(tx + 30f, 100f);
        path.lineTo(tx + 16f, 86f);
        path.lineTo(tx + 16f, 48f);
        path.lineTo(tx, 48f);
        path.lineTo(tx, 30f);
        path.lineTo(tx + 16f, 30f);
        path.close();

        // a (lowercase, x: 362..430, y: 30..100)
        addLowercaseA(path, 362f);
    }

    private static void addLowercaseA(Path path, float ox) {
        // Single-story geometric lowercase a with 45-degree corner cuts matching K.
        path.moveTo(ox + 14f, 30f);
        path.lineTo(ox + 68f, 30f);
        path.lineTo(ox + 68f, 100f);
        path.lineTo(ox + 14f, 100f);
        path.lineTo(ox, 86f);
        path.lineTo(ox, 44f);
        path.close();

        // Inner counter cutout (EVEN_ODD carves crisp hole).
        path.moveTo(ox + 20f, 49f);
        path.lineTo(ox + 48f, 49f);
        path.lineTo(ox + 48f, 81f);
        path.lineTo(ox + 20f, 81f);
        path.close();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int h = Math.round(heightPx);
        int w = Math.round(heightPx * (TOTAL_W / TOTAL_H));
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float scale = getHeight() / TOTAL_H;
        canvas.save();
        canvas.scale(scale, scale);
        canvas.drawPath(path, paint);
        canvas.restore();
    }
}
