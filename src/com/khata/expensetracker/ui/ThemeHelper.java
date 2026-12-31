package com.khata.expensetracker.ui;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.View;
import android.view.Window;

import com.khata.expensetracker.R;
import com.khata.expensetracker.data.Prefs;

/** Applies System / Light / Dark solid theme without AppCompat. */
public final class ThemeHelper {
    private ThemeHelper() {}

    public static boolean resolveDark(Context ctx) {
        String pref = Prefs.getTheme(ctx);
        if (Prefs.THEME_DARK.equals(pref)) return true;
        if (Prefs.THEME_LIGHT.equals(pref)) return false;
        int mode = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    public static String appliedKey(Context ctx) {
        return Prefs.getTheme(ctx) + ":" + Prefs.getPalette(ctx) + ":" + (resolveDark(ctx) ? "dark" : "light");
    }

    /** Call before super.onCreate(savedInstanceState). */
    public static String apply(Activity activity) {
        boolean dark = resolveDark(activity);
        String palette = Prefs.getPalette(activity);
        activity.setTheme(resolveStyle(palette, dark));
        int bg = color(activity, R.attr.khataBg);
        applySystemBars(activity, dark, bg);
        return appliedKey(activity);
    }

    private static int resolveStyle(String palette, boolean dark) {
        if (Prefs.PALETTE_FOREST.equals(palette)) {
            return dark ? R.style.Theme_Khata_Forest_Dark : R.style.Theme_Khata_Forest_Light;
        }
        if (Prefs.PALETTE_TERRACOTTA.equals(palette)) {
            return dark ? R.style.Theme_Khata_Terracotta_Dark : R.style.Theme_Khata_Terracotta_Light;
        }
        if (Prefs.PALETTE_COBALT.equals(palette)) {
            return dark ? R.style.Theme_Khata_Cobalt_Dark : R.style.Theme_Khata_Cobalt_Light;
        }
        return dark ? R.style.Theme_Khata_Dark : R.style.Theme_Khata_Light;
    }

    private static void applySystemBars(Activity activity, boolean dark, int bg) {
        Window window = activity.getWindow();
        if (window == null) return;
        window.setStatusBarColor(bg);
        window.setNavigationBarColor(bg);
        View decor = window.getDecorView();
        int flags = decor.getSystemUiVisibility();
        if (dark) {
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        } else {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        }
        decor.setSystemUiVisibility(flags);
    }

    public static int color(Context ctx, int attrId) {
        TypedValue tv = new TypedValue();
        ctx.getTheme().resolveAttribute(attrId, tv, true);
        return tv.data;
    }

    public static int dp(Context ctx, float dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    /** Flat solid rectangle with optional 1dp border and rounded corners (no gradient). */
    public static GradientDrawable box(Context ctx, int fillColor, int borderColor, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fillColor);
        gd.setCornerRadius(dp(ctx, radiusDp));
        if (borderColor != 0) {
            gd.setStroke(dp(ctx, 1), borderColor);
        }
        return gd;
    }
}
