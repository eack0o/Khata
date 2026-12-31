package com.khata.expensetracker.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;

/** Lightweight, zero-dependency UI motion helpers (RenderThread / GPU Canvas, no extra libs). */
public final class Motion {
    private static final DecelerateInterpolator PRESS_OUT = new DecelerateInterpolator(2.0f);
    private static final PathInterpolator REVEAL_EASE = new PathInterpolator(0.16f, 1.0f, 0.3f, 1.0f);
    private static final long RECREATE_GUARD_MS = 450L;

    // Holds at most one transient RGB_565 snapshot during a theme reveal.
    // Never call Bitmap.recycle() after handing it to a HW-accelerated Canvas; let GC reclaim it.
    private static Bitmap pendingRevealBmp;
    private static float pendingCx;
    private static float pendingCy;
    private static long pendingTimestamp;
    private static long lastRecreateUptimeMs;
    private static WeakReference<RevealOverlay> activeOverlayRef;

    private Motion() {}

    /** Tactile micro-scale on press/release using RenderThread ViewPropertyAnimator. */
    public static void pressScale(final View view) {
        view.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    v.animate().cancel();
                    v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(75).setInterpolator(PRESS_OUT).start();
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    v.animate().cancel();
                    v.animate().scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(PRESS_OUT).start();
                }
                return false;
            }
        });
    }

    /** Captures current screen into a single RGB_565 bitmap and recreates the Activity with no flash. */
    public static void revealThemeChange(Activity activity, View anchor) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        long nowUptime = SystemClock.uptimeMillis();
        // Prevent overlapping recreate() calls on the same Activity instance during rapid taps.
        if (lastRecreateUptimeMs > 0L && nowUptime - lastRecreateUptimeMs < RECREATE_GUARD_MS) {
            return;
        }
        dismissActiveOverlay();
        clearPendingReveal();

        View decor = activity.getWindow() == null ? null : activity.getWindow().getDecorView();
        if (decor != null && decor.getWidth() > 0 && decor.getHeight() > 0) {
            try {
                Bitmap bmp = Bitmap.createBitmap(decor.getWidth(), decor.getHeight(), Bitmap.Config.RGB_565);
                Canvas canvas = new Canvas(bmp);
                decor.draw(canvas);
                int[] loc = new int[2];
                if (anchor != null) {
                    anchor.getLocationInWindow(loc);
                    pendingCx = loc[0] + anchor.getWidth() / 2f;
                    pendingCy = loc[1] + anchor.getHeight() / 2f;
                } else {
                    pendingCx = decor.getWidth() / 2f;
                    pendingCy = decor.getHeight() / 2f;
                }
                pendingRevealBmp = bmp;
                pendingTimestamp = SystemClock.uptimeMillis();
            } catch (Throwable ignored) {
                // OutOfMemory or software edge case: fall back cleanly to instant theme switch.
                clearPendingReveal();
            }
        }
        lastRecreateUptimeMs = nowUptime;
        activity.recreate();
        activity.overridePendingTransition(0, 0);
    }

    /** Plays the circular reveal overlay if a theme change snapshot is pending, then drops it for GC. */
    public static void playPendingReveal(Activity activity) {
        lastRecreateUptimeMs = 0L;
        if (pendingRevealBmp == null) return;
        final Bitmap bmp = pendingRevealBmp;
        final float cx = pendingCx;
        final float cy = pendingCy;
        final long ts = pendingTimestamp;
        pendingRevealBmp = null;

        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (bmp.isRecycled() || SystemClock.uptimeMillis() - ts > 2500L) return;

        View decor = activity.getWindow() == null ? null : activity.getWindow().getDecorView();
        if (!(decor instanceof ViewGroup)) return;

        dismissActiveOverlay();
        final ViewGroup root = (ViewGroup) decor;
        final RevealOverlay overlay = new RevealOverlay(activity, bmp, cx, cy);
        activeOverlayRef = new WeakReference<>(overlay);
        root.addView(overlay, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlay.start();
    }

    private static void dismissActiveOverlay() {
        if (activeOverlayRef == null) return;
        RevealOverlay prev = activeOverlayRef.get();
        activeOverlayRef = null;
        if (prev != null) {
            prev.cleanup(true);
        }
    }

    private static void clearPendingReveal() {
        pendingRevealBmp = null;
    }

    /** GPU-clipped expanding circular reveal over the old-theme snapshot (zero saveLayer overhead). */
    private static final class RevealOverlay extends View {
        private Bitmap snapshot;
        private final float cx;
        private final float cy;
        private final Path clipPath = new Path();
        private ValueAnimator animator;
        private float radius = 0f;
        private boolean cleaned;

        RevealOverlay(Context ctx, Bitmap snapshot, float cx, float cy) {
            super(ctx);
            this.snapshot = snapshot;
            this.cx = cx;
            this.cy = cy;
            setClickable(false);
            setFocusable(false);
        }

        void start() {
            post(new Runnable() {
                @Override
                public void run() {
                    if (cleaned || snapshot == null || snapshot.isRecycled()) {
                        cleanup(true);
                        return;
                    }
                    int w = getWidth();
                    int h = getHeight();
                    if (w <= 0 || h <= 0) {
                        cleanup(true);
                        return;
                    }
                    float dx = Math.max(cx, w - cx);
                    float dy = Math.max(cy, h - cy);
                    float maxRadius = (float) Math.hypot(dx, dy);

                    animator = ValueAnimator.ofFloat(0f, maxRadius);
                    animator.setDuration(720);
                    animator.setInterpolator(REVEAL_EASE);
                    animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                        @Override
                        public void onAnimationUpdate(ValueAnimator a) {
                            if (cleaned) return;
                            radius = (Float) a.getAnimatedValue();
                            invalidate();
                        }
                    });
                    animator.addListener(new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationEnd(Animator a) {
                            cleanup(true);
                        }

                        @Override
                        public void onAnimationCancel(Animator a) {
                            cleanup(true);
                        }
                    });
                    animator.start();
                }
            });
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (cleaned || snapshot == null || snapshot.isRecycled()) return;
            canvas.save();
            clipPath.rewind();
            clipPath.addCircle(cx, cy, radius, Path.Direction.CW);
            // API 26+ hardware-accelerated cutout: shows newly themed screen growing from button.
            canvas.clipOutPath(clipPath);
            canvas.drawBitmap(snapshot, 0f, 0f, null);
            canvas.restore();
        }

        @Override
        protected void onDetachedFromWindow() {
            // Never call parent.removeView(this) inside onDetachedFromWindow.
            cleanup(false);
            super.onDetachedFromWindow();
        }

        void cleanup(boolean detachFromParent) {
            if (cleaned) return;
            cleaned = true;
            if (activeOverlayRef != null && activeOverlayRef.get() == this) {
                activeOverlayRef = null;
            }
            if (animator != null) {
                ValueAnimator a = animator;
                animator = null;
                a.removeAllUpdateListeners();
                a.removeAllListeners();
                a.cancel();
            }
            if (detachFromParent && getParent() instanceof ViewGroup) {
                ((ViewGroup) getParent()).removeView(this);
            }
            // Drop reference without calling recycle() so RenderThread never hits a recycled bitmap.
            snapshot = null;
        }
    }

    /**
     * Segmented control with Apple-style fluid stretch-then-slide pill indicator.
     * Draws one solid rounded rect on Canvas with zero per-frame allocations.
     */
    public static final class SegmentedBar extends FrameLayout {
        public interface OnSelectListener {
            void onSelect(int index, View itemView);
        }

        private final LinearLayout row;
        private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF pillRect = new RectF();
        private final int insetPx;
        private final float pillRadiusPx;
        private final int activeTextColor;
        private final int inactiveTextColor;
        private final float textSizeSp;

        private TextView[] labels = new TextView[0];
        private int selectedIndex = 0;
        private float curLeft = -1f;
        private float curRight = -1f;
        private float startLeft;
        private float startRight;
        private float targetLeft;
        private float targetRight;
        private ValueAnimator animator;
        private OnSelectListener listener;

        public SegmentedBar(Context ctx, String[] items, int initialIndex,
                            int trackColor, int trackBorderColor, float trackRadiusDp,
                            int pillColor, float pillRadiusDp, int insetDp,
                            int activeTextColor, int inactiveTextColor, float textSizeSp) {
            super(ctx);
            this.insetPx = ThemeHelper.dp(ctx, insetDp);
            this.pillRadiusPx = ThemeHelper.dp(ctx, pillRadiusDp);
            this.activeTextColor = activeTextColor;
            this.inactiveTextColor = inactiveTextColor;
            this.textSizeSp = textSizeSp;
            this.pillPaint.setColor(pillColor);
            this.pillPaint.setStyle(Paint.Style.FILL);
            this.selectedIndex = Math.max(0, Math.min(initialIndex, items.length - 1));

            setWillNotDraw(false);
            setBackground(ThemeHelper.box(ctx, trackColor, trackBorderColor, trackRadiusDp));

            row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(insetPx, insetPx, insetPx, insetPx);
            addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

            setItems(items);
        }

        public void setOnSelectListener(OnSelectListener listener) {
            this.listener = listener;
        }

        public TextView getLabelAt(int index) {
            return labels[index];
        }

        public void setItemText(int index, String text) {
            if (index >= 0 && index < labels.length) {
                labels[index].setText(text);
            }
        }

        private void setItems(String[] items) {
            row.removeAllViews();
            labels = new TextView[items.length];
            for (int i = 0; i < items.length; i++) {
                final int idx = i;
                final TextView tv = new TextView(getContext());
                tv.setText(items[i]);
                tv.setTextSize(textSizeSp);
                tv.setTypeface(Typeface.DEFAULT_BOLD);
                tv.setGravity(Gravity.CENTER);
                tv.setTextColor(i == selectedIndex ? activeTextColor : inactiveTextColor);
                tv.setSingleLine(true);
                tv.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        select(idx, true, true);
                    }
                });
                labels[i] = tv;
                row.addView(tv, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
            }
        }

        public void select(int index, boolean animate, boolean notify) {
            if (index < 0 || index >= labels.length) return;
            boolean changed = index != selectedIndex;
            selectedIndex = index;

            if (getWidth() > 0 && labels.length > 0) {
                float slotW = (getWidth() - insetPx * 2f) / labels.length;
                float tLeft = insetPx + index * slotW;
                float tRight = tLeft + slotW;
                if (!animate || curLeft < 0f) {
                    cancelAnim();
                    curLeft = tLeft;
                    curRight = tRight;
                    updateTextColors(1f);
                    invalidate();
                } else if (changed || Math.abs(curLeft - tLeft) > 0.5f) {
                    animatePill(tLeft, tRight);
                }
            } else {
                updateTextColors(1f);
                invalidate();
            }

            if (notify && listener != null) {
                listener.onSelect(index, labels[index]);
            }
        }

        private void animatePill(float newLeft, float newRight) {
            cancelAnim();
            startLeft = curLeft;
            startRight = curRight;
            targetLeft = newLeft;
            targetRight = newRight;
            final boolean movingRight = newLeft >= startLeft;

            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(290);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    float t = (Float) a.getAnimatedValue();
                    // Leading edge races ahead; trailing edge eases after a short lag (fluid stretch).
                    float lead = easeOutQuart(t);
                    float trail = easeOutCubic(Math.max(0f, (t - 0.14f) / 0.86f));
                    if (movingRight) {
                        curRight = lerp(startRight, targetRight, lead);
                        curLeft = lerp(startLeft, targetLeft, trail);
                    } else {
                        curLeft = lerp(startLeft, targetLeft, lead);
                        curRight = lerp(startRight, targetRight, trail);
                    }
                    updateTextColors(t);
                    invalidate();
                }
            });
            animator.start();
        }

        private void updateTextColors(float progress) {
            for (int i = 0; i < labels.length; i++) {
                boolean active = i == selectedIndex;
                labels[i].setTextColor(active
                        ? (progress >= 0.35f ? activeTextColor : blendColor(inactiveTextColor, activeTextColor, progress / 0.35f))
                        : inactiveTextColor);
            }
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            if (labels.length == 0) return;
            int w = right - left;
            if (w <= 0) return;
            if (animator == null || !animator.isRunning()) {
                float slotW = (w - insetPx * 2f) / labels.length;
                curLeft = insetPx + selectedIndex * slotW;
                curRight = curLeft + slotW;
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (curLeft >= 0f && curRight > curLeft) {
                pillRect.set(curLeft, insetPx, curRight, getHeight() - insetPx);
                canvas.drawRoundRect(pillRect, pillRadiusPx, pillRadiusPx, pillPaint);
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            cancelAnim();
            super.onDetachedFromWindow();
        }

        private void cancelAnim() {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
        }

        private static float easeOutQuart(float t) {
            float inv = 1f - t;
            return 1f - inv * inv * inv * inv;
        }

        private static float easeOutCubic(float t) {
            float inv = 1f - t;
            return 1f - inv * inv * inv;
        }

        private static float lerp(float a, float b, float t) {
            return a + (b - a) * t;
        }

        private static int blendColor(int from, int to, float f) {
            float c = Math.max(0f, Math.min(1f, f));
            int a = Math.round(Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * c);
            int r = Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * c);
            int g = Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * c);
            int b = Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * c);
            return Color.argb(a, r, g, b);
        }
    }

    /**
     * Flat pill toggle with fluid stretch-then-slide thumb matching SegmentedBar.
     * Clicks invoke OnToggleListener without flipping state automatically, so callers can
     * confirm or verify (e.g. biometrics) before calling setChecked(next, true).
     */
    public static final class FlatToggle extends View {
        public interface OnToggleListener {
            void onToggle(boolean nextChecked);
        }

        private final int trackW;
        private final int trackH;
        private final int insetPx;
        private final int strokePx;
        private final int offTrackColor;
        private final int onTrackColor;
        private final int offBorderColor;
        private final int offThumbColor;
        private final int onThumbColor;

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        private boolean checked;
        private float thumbLeft;
        private float thumbRight;
        private float startLeft;
        private float startRight;
        private float targetLeft;
        private float targetRight;
        private float colorProgress;
        private ValueAnimator animator;
        private OnToggleListener listener;

        public FlatToggle(Context ctx, boolean initialChecked,
                          int offTrackColor, int onTrackColor, int offBorderColor,
                          int offThumbColor, int onThumbColor) {
            super(ctx);
            this.trackW = ThemeHelper.dp(ctx, 46);
            this.trackH = ThemeHelper.dp(ctx, 26);
            this.insetPx = ThemeHelper.dp(ctx, 3);
            this.strokePx = Math.max(1, ThemeHelper.dp(ctx, 1));
            this.offTrackColor = offTrackColor;
            this.onTrackColor = onTrackColor;
            this.offBorderColor = offBorderColor;
            this.offThumbColor = offThumbColor;
            this.onThumbColor = onThumbColor;
            this.checked = initialChecked;
            this.colorProgress = initialChecked ? 1f : 0f;
            float thumbSize = trackH - insetPx * 2f;
            this.thumbLeft = initialChecked ? (trackW - insetPx - thumbSize) : insetPx;
            this.thumbRight = thumbLeft + thumbSize;

            setClickable(true);
            setFocusable(true);
            Motion.pressScale(this);
            setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (listener != null) {
                        listener.onToggle(!checked);
                    } else {
                        setChecked(!checked, true);
                    }
                }
            });
        }

        public void setOnToggleListener(OnToggleListener listener) {
            this.listener = listener;
        }

        public boolean isChecked() {
            return checked;
        }

        public void setChecked(boolean next, boolean animate) {
            boolean changed = next != checked;
            checked = next;
            float thumbSize = trackH - insetPx * 2f;
            float newLeft = next ? (trackW - insetPx - thumbSize) : insetPx;
            float newRight = newLeft + thumbSize;

            if (!animate || !changed) {
                cancelAnim();
                thumbLeft = newLeft;
                thumbRight = newRight;
                colorProgress = next ? 1f : 0f;
                invalidate();
                return;
            }

            cancelAnim();
            startLeft = thumbLeft;
            startRight = thumbRight;
            targetLeft = newLeft;
            targetRight = newRight;
            final float startColor = colorProgress;
            final float endColor = next ? 1f : 0f;
            final boolean movingRight = next;

            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(240);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    float t = (Float) a.getAnimatedValue();
                    float lead = SegmentedBar.easeOutQuart(t);
                    float trail = SegmentedBar.easeOutCubic(Math.max(0f, (t - 0.16f) / 0.84f));
                    if (movingRight) {
                        thumbRight = SegmentedBar.lerp(startRight, targetRight, lead);
                        thumbLeft = SegmentedBar.lerp(startLeft, targetLeft, trail);
                    } else {
                        thumbLeft = SegmentedBar.lerp(startLeft, targetLeft, lead);
                        thumbRight = SegmentedBar.lerp(startRight, targetRight, trail);
                    }
                    colorProgress = SegmentedBar.lerp(startColor, endColor, lead);
                    invalidate();
                }
            });
            animator.start();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = Math.max(trackW + ThemeHelper.dp(getContext(), 4), getSuggestedMinimumWidth());
            int h = Math.max(ThemeHelper.dp(getContext(), 36), getSuggestedMinimumHeight());
            setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float left = (getWidth() - trackW) / 2f;
            float top = (getHeight() - trackH) / 2f;
            float r = trackH / 2f;

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(SegmentedBar.blendColor(offTrackColor, onTrackColor, colorProgress));
            rect.set(left, top, left + trackW, top + trackH);
            canvas.drawRoundRect(rect, r, r, paint);

            if (colorProgress < 1f) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(strokePx);
                paint.setColor(SegmentedBar.blendColor(offBorderColor, onTrackColor, colorProgress));
                float half = strokePx / 2f;
                rect.set(left + half, top + half, left + trackW - half, top + trackH - half);
                canvas.drawRoundRect(rect, r - half, r - half, paint);
            }

            float tr = (trackH - insetPx * 2f) / 2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(SegmentedBar.blendColor(offThumbColor, onThumbColor, colorProgress));
            rect.set(left + thumbLeft, top + insetPx, left + thumbRight, top + trackH - insetPx);
            canvas.drawRoundRect(rect, tr, tr, paint);
        }

        @Override
        protected void onDetachedFromWindow() {
            cancelAnim();
            super.onDetachedFromWindow();
        }

        private void cancelAnim() {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
        }
    }
}
