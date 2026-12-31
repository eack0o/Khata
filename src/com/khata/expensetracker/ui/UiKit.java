package com.khata.expensetracker.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.khata.expensetracker.R;
import com.khata.expensetracker.data.CategoryIcons;
import com.khata.expensetracker.data.PaymentProviders;
import com.khata.expensetracker.data.PaymentProviders.Provider;

import android.graphics.drawable.GradientDrawable;
import android.widget.ScrollView;

/** Minimal shared flat-UI helpers (zero gradients, zero elevation shadows). */
public final class UiKit {
    private UiKit() {}

    public static LinearLayout card(Context ctx, int surface, int border) {
        LinearLayout ll = new LinearLayout(ctx);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setBackground(ThemeHelper.box(ctx, surface, border, 12));
        int p = ThemeHelper.dp(ctx, 16);
        ll.setPadding(p, p, p, p);
        return ll;
    }

    public static LinearLayout.LayoutParams cardMargin(Context ctx, int bottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, ThemeHelper.dp(ctx, bottomDp));
        return lp;
    }

    public static TextView sectionTitle(Context ctx, String label, int color) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(color);
        tv.setTextSize(14);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(0, 0, 0, ThemeHelper.dp(ctx, 10));
        return tv;
    }

    public static View hairline(Context ctx, int color) {
        View v = new View(ctx);
        v.setBackgroundColor(color);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(ctx, 1)));
        return v;
    }

    public static View progressBar(Context ctx, int trackColor, int fillColor, float ratio, int heightDp) {
        float clamped = Math.max(0f, Math.min(1f, ratio));
        int h = ThemeHelper.dp(ctx, heightDp);
        LinearLayout track = new LinearLayout(ctx);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackgroundColor(trackColor);
        View fill = new View(ctx);
        fill.setBackgroundColor(fillColor);
        track.addView(fill, new LinearLayout.LayoutParams(0, h, clamped));
        track.addView(new View(ctx), new LinearLayout.LayoutParams(0, h, Math.max(0f, 1f - clamped)));
        return track;
    }

    public static Button flatBtn(Context ctx, String text, int bg, int fg, int border,
                                 float textSizeSp, float radiusDp) {
        Button b = new Button(ctx);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(textSizeSp);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(fg);
        b.setBackground(ThemeHelper.box(ctx, bg, border, radiusDp));
        b.setStateListAnimator(null);
        b.setElevation(0f);
        b.setPadding(ThemeHelper.dp(ctx, 12), 0, ThemeHelper.dp(ctx, 12), 0);
        Motion.pressScale(b);
        return b;
    }

    public static void attachBottomSheet(Activity activity, Dialog dialog, View sheet) {
        FrameLayout wrapper = new FrameLayout(activity);
        int side = ThemeHelper.dp(activity, 12);
        wrapper.setPadding(side, 0, side, ThemeHelper.dp(activity, 14));
        wrapper.addView(sheet, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        dialog.setContentView(wrapper);
        dialog.setCanceledOnTouchOutside(true);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.42f);
        }
        dialog.show();
    }

    public static Dialog showConfirmSheet(Activity activity, String title, String message,
                                          String confirmLabel, boolean destructive,
                                          final Runnable onConfirm) {
        int surface = ThemeHelper.color(activity, R.attr.khataSurface);
        int border = ThemeHelper.color(activity, R.attr.khataBorder);
        int text = ThemeHelper.color(activity, R.attr.khataText);
        int muted = ThemeHelper.color(activity, R.attr.khataMuted);
        int chipBg = ThemeHelper.color(activity, R.attr.khataChipBg);
        int accent = ThemeHelper.color(activity, R.attr.khataAccent);
        int onAccent = ThemeHelper.color(activity, R.attr.khataOnAccent);
        int dangerBg = ThemeHelper.color(activity, R.attr.khataDangerBg);
        int expenseColor = ThemeHelper.color(activity, R.attr.khataExpense);
        int pad = ThemeHelper.dp(activity, 20);

        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout sheet = new LinearLayout(activity);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(ThemeHelper.box(activity, surface, border, 16));
        sheet.setPadding(pad, ThemeHelper.dp(activity, 20), pad, ThemeHelper.dp(activity, 18));

        TextView tvTitle = new TextView(activity);
        tvTitle.setText(title);
        tvTitle.setTextColor(text);
        tvTitle.setTextSize(17);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        sheet.addView(tvTitle);

        TextView tvMsg = new TextView(activity);
        tvMsg.setText(message);
        tvMsg.setTextColor(muted);
        tvMsg.setTextSize(13.5f);
        tvMsg.setPadding(0, ThemeHelper.dp(activity, 6), 0, ThemeHelper.dp(activity, 18));
        sheet.addView(tvMsg);

        LinearLayout btns = new LinearLayout(activity);
        btns.setOrientation(LinearLayout.HORIZONTAL);

        Button btnCancel = flatBtn(activity, activity.getString(R.string.cancel), chipBg, text, border, 14, 10);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, ThemeHelper.dp(activity, 46), 1f);
        b1.setMargins(0, 0, ThemeHelper.dp(activity, 6), 0);
        btns.addView(btnCancel, b1);

        int cBg = destructive ? dangerBg : accent;
        int cFg = destructive ? expenseColor : onAccent;
        int cBorder = destructive ? expenseColor : 0;
        Button btnOk = flatBtn(activity, confirmLabel, cBg, cFg, cBorder, 14, 10);
        btnOk.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                if (onConfirm != null) onConfirm.run();
            }
        });
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, ThemeHelper.dp(activity, 46), 1f);
        b2.setMargins(ThemeHelper.dp(activity, 6), 0, 0, 0);
        btns.addView(btnOk, b2);

        sheet.addView(btns);
        attachBottomSheet(activity, dialog, sheet);
        return dialog;
    }

    /** Returns flat color monogram badge for payment providers (no third-party trademarked logos). */
    public static View providerLogo(Context ctx, String providerId, int sizeDp, float cornerDp) {
        int size = ThemeHelper.dp(ctx, sizeDp);
        Provider p = PaymentProviders.byId(providerId);
        TextView badge = new TextView(ctx);
        badge.setText(p.badgeText);
        badge.setTextColor(0xFFFFFFFF);
        badge.setTextSize(sizeDp <= 16 ? 7.5f : (p.badgeText.length() > 1 ? 8.5f : 11f));
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(ThemeHelper.box(ctx, p.badgeColor, 0, cornerDp));
        badge.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return badge;
    }

    public interface OnIconPickedListener {
        void onPicked(String iconKey);
    }

    /** Soft flat tinted circular category icon badge (adapts to Light/Dark automatically). */
    public static View categoryBadge(Context ctx, String iconKey, int sizeDp) {
        String key = CategoryIcons.normalize(iconKey);
        int accent = CategoryIcons.colorOf(key);
        boolean dark = ThemeHelper.resolveDark(ctx);
        int bgColor = (accent & 0x00FFFFFF) | (dark ? 0x38000000 : 0x1F000000);

        int size = ThemeHelper.dp(ctx, sizeDp);
        FrameLayout circle = new FrameLayout(ctx);
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        gd.setColor(bgColor);
        circle.setBackground(gd);

        ImageView iv = new ImageView(ctx);
        iv.setImageResource(categoryIconRes(key));
        iv.setColorFilter(accent);
        int iconSize = Math.max(ThemeHelper.dp(ctx, 12), Math.round(size * 0.54f));
        FrameLayout.LayoutParams iLp = new FrameLayout.LayoutParams(iconSize, iconSize);
        iLp.gravity = Gravity.CENTER;
        circle.addView(iv, iLp);
        circle.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return circle;
    }

    /** Scrollable 6-column flat grid of all 42 category icons. */
    public static View buildIconGrid(final Context ctx, String selectedKey, final OnIconPickedListener onPick) {
        final String selected = CategoryIcons.normalize(selectedKey);
        int border = ThemeHelper.color(ctx, R.attr.khataBorder);
        int cols = 6;
        LinearLayout grid = new LinearLayout(ctx);
        grid.setOrientation(LinearLayout.VERTICAL);

        CategoryIcons.Spec[] specs = CategoryIcons.all();
        for (int i = 0; i < specs.length; i += cols) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            for (int c = 0; c < cols; c++) {
                int idx = i + c;
                if (idx >= specs.length) {
                    row.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
                    continue;
                }
                final String key = specs[idx].key;
                boolean active = key.equals(selected);
                FrameLayout cell = new FrameLayout(ctx);
                cell.setPadding(0, ThemeHelper.dp(ctx, 6), 0, ThemeHelper.dp(ctx, 6));
                if (active) {
                    cell.setBackground(ThemeHelper.box(ctx,
                            (specs[idx].accentColor & 0x00FFFFFF) | 0x22000000,
                            border, 10));
                }
                View badge = categoryBadge(ctx, key, 38);
                FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(
                        ThemeHelper.dp(ctx, 38), ThemeHelper.dp(ctx, 38));
                bLp.gravity = Gravity.CENTER;
                cell.addView(badge, bLp);
                cell.setClickable(true);
                cell.setFocusable(true);
                Motion.pressScale(cell);
                cell.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (onPick != null) onPick.onPicked(key);
                    }
                });
                row.addView(cell, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            }
            grid.addView(row);
        }

        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(grid);
        return scroll;
    }

    public static Dialog showIconPickerSheet(Activity activity, String currentKey, final OnIconPickedListener onPick) {
        int surface = ThemeHelper.color(activity, R.attr.khataSurface);
        int border = ThemeHelper.color(activity, R.attr.khataBorder);
        int text = ThemeHelper.color(activity, R.attr.khataText);
        int pad = ThemeHelper.dp(activity, 18);

        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout sheet = new LinearLayout(activity);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(ThemeHelper.box(activity, surface, border, 16));
        sheet.setPadding(pad, ThemeHelper.dp(activity, 18), pad, ThemeHelper.dp(activity, 16));

        TextView title = new TextView(activity);
        title.setText("Choose icon");
        title.setTextColor(text);
        title.setTextSize(17);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, 0, 0, ThemeHelper.dp(activity, 12));
        sheet.addView(title);

        View grid = buildIconGrid(activity, currentKey, new OnIconPickedListener() {
            @Override
            public void onPicked(String iconKey) {
                dialog.dismiss();
                if (onPick != null) onPick.onPicked(iconKey);
            }
        });
        int maxH = Math.min(ThemeHelper.dp(activity, 340),
                Math.round(activity.getResources().getDisplayMetrics().heightPixels * 0.45f));
        sheet.addView(grid, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxH));

        attachBottomSheet(activity, dialog, sheet);
        return dialog;
    }

    public static int categoryIconRes(String key) {
        String k = CategoryIcons.normalize(key);
        switch (k) {
            case "food": return R.drawable.cat_food;
            case "coffee": return R.drawable.cat_coffee;
            case "grocery": return R.drawable.cat_grocery;
            case "snack": return R.drawable.cat_snack;
            case "pizza": return R.drawable.cat_pizza;
            case "cake": return R.drawable.cat_cake;
            case "icecream": return R.drawable.cat_icecream;
            case "bar": return R.drawable.cat_bar;
            case "kitchen": return R.drawable.cat_kitchen;
            case "lunch": return R.drawable.cat_lunch;
            case "plane": return R.drawable.cat_plane;
            case "car": return R.drawable.cat_car;
            case "bike": return R.drawable.cat_bike;
            case "bus": return R.drawable.cat_bus;
            case "train": return R.drawable.cat_train;
            case "fuel": return R.drawable.cat_fuel;
            case "ev": return R.drawable.cat_ev;
            case "parking": return R.drawable.cat_parking;
            case "pin": return R.drawable.cat_pin;
            case "hotel": return R.drawable.cat_hotel;
            case "luggage": return R.drawable.cat_luggage;
            case "globe": return R.drawable.cat_globe;
            case "bolt": return R.drawable.cat_bolt;
            case "water": return R.drawable.cat_water;
            case "wifi": return R.drawable.cat_wifi;
            case "phone": return R.drawable.cat_phone;
            case "home": return R.drawable.cat_home;
            case "couch": return R.drawable.cat_couch;
            case "lamp": return R.drawable.cat_lamp;
            case "laundry": return R.drawable.cat_laundry;
            case "clean": return R.drawable.cat_clean;
            case "ac": return R.drawable.cat_ac;
            case "flame": return R.drawable.cat_flame;
            case "key": return R.drawable.cat_key;
            case "lock": return R.drawable.cat_lock;
            case "recycle": return R.drawable.cat_recycle;
            case "build": return R.drawable.cat_build;
            case "receipt": return R.drawable.cat_receipt;
            case "health": return R.drawable.cat_health;
            case "hospital": return R.drawable.cat_hospital;
            case "pill": return R.drawable.cat_pill;
            case "blood": return R.drawable.cat_blood;
            case "eye": return R.drawable.cat_eye;
            case "spa": return R.drawable.cat_spa;
            case "accessible": return R.drawable.cat_accessible;
            case "baby": return R.drawable.cat_baby;
            case "fitness": return R.drawable.cat_fitness;
            case "bag": return R.drawable.cat_bag;
            case "shirt": return R.drawable.cat_shirt;
            case "diamond": return R.drawable.cat_diamond;
            case "watch": return R.drawable.cat_watch;
            case "laptop": return R.drawable.cat_laptop;
            case "headset": return R.drawable.cat_headset;
            case "tv": return R.drawable.cat_tv;
            case "speaker": return R.drawable.cat_speaker;
            case "print": return R.drawable.cat_print;
            case "umbrella": return R.drawable.cat_umbrella;
            case "gamepad": return R.drawable.cat_gamepad;
            case "movie": return R.drawable.cat_movie;
            case "music": return R.drawable.cat_music;
            case "mic": return R.drawable.cat_mic;
            case "ticket": return R.drawable.cat_ticket;
            case "palette": return R.drawable.cat_palette;
            case "sports": return R.drawable.cat_sports;
            case "trophy": return R.drawable.cat_trophy;
            case "camera": return R.drawable.cat_camera;
            case "book": return R.drawable.cat_book;
            case "school": return R.drawable.cat_school;
            case "badge": return R.drawable.cat_badge;
            case "family": return R.drawable.cat_family;
            case "gift": return R.drawable.cat_gift;
            case "heart": return R.drawable.cat_heart;
            case "pet": return R.drawable.cat_pet;
            case "leaf": return R.drawable.cat_leaf;
            case "scissors": return R.drawable.cat_scissors;
            case "work": return R.drawable.cat_work;
            case "wallet": return R.drawable.cat_wallet;
            case "card": return R.drawable.cat_card;
            case "calendar": return R.drawable.cat_calendar;
            case "bank": return R.drawable.cat_bank;
            case "savings": return R.drawable.cat_savings;
            case "chart": return R.drawable.cat_chart;
            case "refund": return R.drawable.cat_refund;
            case "percent": return R.drawable.cat_percent;
            default: return R.drawable.cat_tag;
        }
    }
}
