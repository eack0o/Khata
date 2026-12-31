package com.khata.expensetracker.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.khata.expensetracker.R;
import com.khata.expensetracker.data.Format;
import com.khata.expensetracker.data.KhataDb;
import com.khata.expensetracker.data.Models;
import com.khata.expensetracker.data.Models.Entry;
import com.khata.expensetracker.data.Models.MonthSummary;
import com.khata.expensetracker.data.PaymentProviders;
import com.khata.expensetracker.data.Prefs;
import com.khata.expensetracker.sync.SyncManager;

import java.util.List;

/** Home screen: monthly totals, month switcher, grouped entry list, and + button. */
public final class MainActivity extends Activity {
    public static final String EXTRA_MONTH_KEY = "month_key";
    private static final int REQ_SET_INITIAL_PIN = 402;
    private static final long PROMPT_DELAY_MS = 400L;

    private String appliedTheme;
    private String currentMonth;
    private Dialog lockPromptDialog;
    private Runnable pendingLockPrompt;
    private boolean promptShownThisResume;
    private TextView tvMonth;
    private ImageButton btnNextMonth;
    private TextView tvIncome;
    private TextView tvExpense;
    private TextView tvBalance;
    private LinearLayout listContainer;
    private View drawerScrim;
    private LinearLayout drawerPanel;
    private int drawerWidthPx;
    private boolean drawerOpen;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        appliedTheme = ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);

        if (savedInstanceState != null) {
            currentMonth = savedInstanceState.getString(EXTRA_MONTH_KEY, Format.currentMonthKey());
        } else {
            currentMonth = Format.currentMonthKey();
        }
        buildUi();
        if (AppLock.isUnlocked(this)) {
            render();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        AppLock.onMainActivityStarted(this);
    }

    @Override
    protected void onStop() {
        AppLock.onMainActivityStopped(this);
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(EXTRA_MONTH_KEY, currentMonth);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!ThemeHelper.appliedKey(this).equals(appliedTheme)) {
            recreate();
            return;
        }
        AppLock.applySecureFlag(this);
        if (AppLock.requireUnlock(this)) {
            listContainer.removeAllViews();
            return;
        }
        render();
        scheduleLockPromptIfNeeded();
        if (SyncManager.canSync(this)) {
            SyncManager.syncAsync(this, new SyncManager.Callback() {
                @Override
                public void onComplete(boolean ok, String message) {
                    if (ok && !isFinishing() && !isDestroyed()) {
                        render();
                        scheduleLockPromptIfNeeded();
                    }
                }
            });
        }
    }

    @Override
    protected void onPause() {
        cancelPendingLockPrompt();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        cancelPendingLockPrompt();
        dismissLockPrompt();
        super.onDestroy();
    }

    private void scheduleLockPromptIfNeeded() {
        if (promptShownThisResume || pendingLockPrompt != null) return;
        if (!AppLock.shouldShowPrompt(this)) return;
        pendingLockPrompt = new Runnable() {
            @Override
            public void run() {
                pendingLockPrompt = null;
                if (isFinishing() || isDestroyed() || promptShownThisResume) return;
                if (!AppLock.shouldShowPrompt(MainActivity.this)) return;
                promptShownThisResume = true;
                showLockPrompt();
            }
        };
        listContainer.postDelayed(pendingLockPrompt, PROMPT_DELAY_MS);
    }

    private void cancelPendingLockPrompt() {
        if (pendingLockPrompt != null && listContainer != null) {
            listContainer.removeCallbacks(pendingLockPrompt);
        }
        pendingLockPrompt = null;
    }

    @Override
    public void onBackPressed() {
        if (drawerOpen) {
            closeDrawer(true);
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SET_INITIAL_PIN && resultCode == RESULT_OK) {
            AppLock.setBiometricEnabled(this, false);
            AppLock.setEnabled(this, true);
            AppLock.applySecureFlag(this);
            Toast.makeText(this, "PIN lock enabled", Toast.LENGTH_SHORT).show();
        }
    }

    private void showLockPrompt() {
        dismissLockPrompt();
        int surface = ThemeHelper.color(this, R.attr.khataSurface);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int accent = ThemeHelper.color(this, R.attr.khataAccent);
        int onAccent = ThemeHelper.color(this, R.attr.khataOnAccent);
        int chipBg = ThemeHelper.color(this, R.attr.khataChipBg);
        int pad = ThemeHelper.dp(this, 20);

        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        lockPromptDialog = dialog;

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(ThemeHelper.box(this, surface, border, 16));
        sheet.setPadding(pad, ThemeHelper.dp(this, 22), pad, ThemeHelper.dp(this, 18));

        TextView title = new TextView(this);
        title.setText("Protect your entries");
        title.setTextColor(text);
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        sheet.addView(title);

        TextView body = new TextView(this);
        body.setText("Set a 4-digit PIN so only you can open Khata.");
        body.setTextColor(muted);
        body.setTextSize(13.5f);
        body.setPadding(0, ThemeHelper.dp(this, 6), 0, ThemeHelper.dp(this, 18));
        sheet.addView(body);

        Button btnSetPin = UiKit.flatBtn(this, "Set PIN", accent, onAccent, 0, 14, 10);
        btnSetPin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissLockPrompt();
                Intent i = new Intent(MainActivity.this, LockActivity.class);
                i.putExtra(LockActivity.EXTRA_MODE, LockActivity.MODE_SET_PIN);
                startActivityForResult(i, REQ_SET_INITIAL_PIN);
            }
        });
        sheet.addView(btnSetPin, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 48)));

        Button btnLater = UiKit.flatBtn(this, "Remind me later", chipBg, text, border, 14, 10);
        btnLater.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AppLock.recordRemindLater(MainActivity.this);
                dismissLockPrompt();
            }
        });
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 44));
        lLp.setMargins(0, ThemeHelper.dp(this, 8), 0, 0);
        sheet.addView(btnLater, lLp);

        if (Prefs.getLockRemindCount(this) >= 1) {
            TextView neverTv = new TextView(this);
            neverTv.setText("Don't ask again");
            neverTv.setTextColor(muted);
            neverTv.setTextSize(13);
            neverTv.setGravity(Gravity.CENTER);
            neverTv.setPadding(0, ThemeHelper.dp(this, 12), 0, ThemeHelper.dp(this, 2));
            Motion.pressScale(neverTv);
            neverTv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    AppLock.recordNeverAsk(MainActivity.this);
                    dismissLockPrompt();
                }
            });
            sheet.addView(neverTv);
        }

        dialog.setOnCancelListener(new DialogInterface.OnCancelListener() {
            @Override
            public void onCancel(DialogInterface d) {
                AppLock.recordRemindLater(MainActivity.this);
            }
        });
        UiKit.attachBottomSheet(this, dialog, sheet);
    }

    private void dismissLockPrompt() {
        if (lockPromptDialog != null) {
            if (lockPromptDialog.isShowing()) {
                lockPromptDialog.dismiss();
            }
            lockPromptDialog = null;
        }
    }

    private void buildUi() {
        int bg = ThemeHelper.color(this, R.attr.khataBg);
        int surface = ThemeHelper.color(this, R.attr.khataSurface);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int accent = ThemeHelper.color(this, R.attr.khataAccent);
        int onAccent = ThemeHelper.color(this, R.attr.khataOnAccent);
        int incomeColor = ThemeHelper.color(this, R.attr.khataIncome);
        int expenseColor = ThemeHelper.color(this, R.attr.khataExpense);
        int pad = ThemeHelper.dp(this, 16);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(bg);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);

        // Top bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(ThemeHelper.dp(this, 6), ThemeHelper.dp(this, 10), ThemeHelper.dp(this, 8), ThemeHelper.dp(this, 8));

        ImageButton btnMenu = iconButton(R.drawable.ic_menu, text, "Menu");
        btnMenu.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openDrawer();
            }
        });
        topBar.addView(btnMenu);

        KhataWordmarkView title = new KhataWordmarkView(this, 21f, text);
        LinearLayout.LayoutParams titleWrap = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        titleWrap.setMargins(ThemeHelper.dp(this, 6), 0, 0, 0);
        View spacer = new View(this);
        topBar.addView(title, titleWrap);
        topBar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        ImageButton btnSearch = iconButton(R.drawable.ic_search, text, "Search");
        btnSearch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SearchActivity.class));
            }
        });
        topBar.addView(btnSearch);

        ImageButton btnCharts = iconButton(R.drawable.ic_chart, text, "Charts");
        btnCharts.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(MainActivity.this, ChartsActivity.class);
                i.putExtra(EXTRA_MONTH_KEY, currentMonth);
                startActivity(i);
            }
        });
        topBar.addView(btnCharts);

        column.addView(topBar);

        // Month switcher
        LinearLayout monthRow = new LinearLayout(this);
        monthRow.setOrientation(LinearLayout.HORIZONTAL);
        monthRow.setGravity(Gravity.CENTER_VERTICAL);
        monthRow.setPadding(ThemeHelper.dp(this, 8), 0, ThemeHelper.dp(this, 8), ThemeHelper.dp(this, 8));

        ImageButton btnPrev = iconButton(R.drawable.ic_chevron_left, text, "Previous month");
        btnPrev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                currentMonth = Format.shiftMonth(currentMonth, -1);
                render();
            }
        });
        monthRow.addView(btnPrev);

        tvMonth = new TextView(this);
        tvMonth.setTextColor(text);
        tvMonth.setTextSize(16);
        tvMonth.setTypeface(Typeface.DEFAULT_BOLD);
        tvMonth.setGravity(Gravity.CENTER);
        tvMonth.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                currentMonth = Format.currentMonthKey();
                render();
            }
        });
        monthRow.addView(tvMonth, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        btnNextMonth = iconButton(R.drawable.ic_chevron_right, text, "Next month");
        btnNextMonth.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String next = Format.shiftMonth(currentMonth, 1);
                if (next.compareTo(Format.currentMonthKey()) <= 0) {
                    currentMonth = next;
                    render();
                }
            }
        });
        monthRow.addView(btnNextMonth);
        column.addView(monthRow);

        // Compact summary card with clear focus (single row, thin dividers, larger figures)
        LinearLayout summaryCard = new LinearLayout(this);
        summaryCard.setOrientation(LinearLayout.HORIZONTAL);
        summaryCard.setGravity(Gravity.CENTER_VERTICAL);
        summaryCard.setBackground(ThemeHelper.box(this, surface, border, 12));
        summaryCard.setPadding(ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 13),
                ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 13));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLp.setMargins(pad, 0, pad, ThemeHelper.dp(this, 12));

        tvIncome = addStatCol(summaryCard, getString(R.string.income), muted, incomeColor, 15.5f);
        addVerticalDivider(summaryCard, border);
        tvExpense = addStatCol(summaryCard, getString(R.string.expense), muted, expenseColor, 15.5f);
        addVerticalDivider(summaryCard, border);
        tvBalance = addStatCol(summaryCard, getString(R.string.balance), muted, text, 17f);
        column.addView(summaryCard, cardLp);

        // Entries list
        ScrollView scroll = new ScrollView(this);
        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(pad, 0, pad, ThemeHelper.dp(this, 96));
        scroll.addView(listContainer);
        column.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(column, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Flat + button
        ImageButton fab = new ImageButton(this);
        fab.setImageResource(R.drawable.ic_add);
        fab.setColorFilter(onAccent);
        fab.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        fab.setBackground(ThemeHelper.box(this, accent, 0, 28));
        fab.setContentDescription("Add entry");
        Motion.pressScale(fab);
        fab.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, EntryActivity.class));
            }
        });
        FrameLayout.LayoutParams fabLp = new FrameLayout.LayoutParams(
                ThemeHelper.dp(this, 56), ThemeHelper.dp(this, 56));
        fabLp.gravity = Gravity.BOTTOM | Gravity.END;
        fabLp.setMargins(0, 0, ThemeHelper.dp(this, 20), ThemeHelper.dp(this, 20));
        root.addView(fab, fabLp);

        // Lightweight left slide-over drawer (zero AndroidX bloat)
        drawerWidthPx = Math.min(ThemeHelper.dp(this, 272),
                Math.round(getResources().getDisplayMetrics().widthPixels * 0.76f));

        drawerScrim = new View(this);
        drawerScrim.setBackgroundColor(0x66000000);
        drawerScrim.setAlpha(0f);
        drawerScrim.setVisibility(View.GONE);
        drawerScrim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeDrawer(true);
            }
        });
        root.addView(drawerScrim, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        drawerPanel = new LinearLayout(this);
        drawerPanel.setOrientation(LinearLayout.VERTICAL);
        drawerPanel.setBackgroundColor(surface);
        drawerPanel.setPadding(ThemeHelper.dp(this, 16), ThemeHelper.dp(this, 28),
                ThemeHelper.dp(this, 16), ThemeHelper.dp(this, 20));
        drawerPanel.setClickable(true);
        drawerPanel.setTranslationX(-drawerWidthPx);
        drawerPanel.setVisibility(View.GONE);

        KhataWordmarkView drawerBrand = new KhataWordmarkView(this, 22f, text);
        LinearLayout.LayoutParams dbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dbLp.setMargins(ThemeHelper.dp(this, 8), 0, 0, ThemeHelper.dp(this, 20));
        drawerPanel.addView(drawerBrand, dbLp);

        View drawerDiv = new View(this);
        drawerDiv.setBackgroundColor(border);
        LinearLayout.LayoutParams ddLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 1));
        ddLp.setMargins(0, 0, 0, ThemeHelper.dp(this, 12));
        drawerPanel.addView(drawerDiv, ddLp);

        drawerPanel.addView(drawerItem(R.drawable.ic_budget, "Budgets", text, new Runnable() {
            @Override
            public void run() {
                startActivity(new Intent(MainActivity.this, BudgetsActivity.class));
            }
        }), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        drawerPanel.addView(drawerItem(R.drawable.ic_loans, "Loans", text, new Runnable() {
            @Override
            public void run() {
                startActivity(new Intent(MainActivity.this, LoansActivity.class));
            }
        }), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        drawerPanel.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        View bottomDiv = new View(this);
        bottomDiv.setBackgroundColor(border);
        LinearLayout.LayoutParams bdLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 1));
        bdLp.setMargins(0, 0, 0, ThemeHelper.dp(this, 8));
        drawerPanel.addView(bottomDiv, bdLp);

        drawerPanel.addView(drawerItem(R.drawable.ic_settings, "Settings", text, new Runnable() {
            @Override
            public void run() {
                Intent i = new Intent(MainActivity.this, SettingsActivity.class);
                i.putExtra(EXTRA_MONTH_KEY, currentMonth);
                startActivity(i);
            }
        }), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        root.addView(drawerPanel, new FrameLayout.LayoutParams(
                drawerWidthPx, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START));

        setContentView(root);
    }

    private View drawerItem(int iconRes, String label, int textColor, final Runnable onClick) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(ThemeHelper.dp(this, 8), ThemeHelper.dp(this, 12),
                ThemeHelper.dp(this, 8), ThemeHelper.dp(this, 12));
        Motion.pressScale(item);

        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(textColor);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(
                ThemeHelper.dp(this, 20), ThemeHelper.dp(this, 20));
        iLp.setMargins(0, 0, ThemeHelper.dp(this, 12), 0);
        item.addView(icon, iLp);

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(textColor);
        tv.setTextSize(15);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        item.addView(tv);

        item.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeDrawer(false);
                onClick.run();
            }
        });
        return item;
    }

    private void openDrawer() {
        if (drawerOpen) return;
        drawerOpen = true;
        drawerScrim.setVisibility(View.VISIBLE);
        drawerPanel.setVisibility(View.VISIBLE);
        drawerScrim.animate().cancel();
        drawerPanel.animate().cancel();
        drawerScrim.animate().alpha(1f).setDuration(220).start();
        drawerPanel.animate().translationX(0f).setDuration(260)
                .setInterpolator(new DecelerateInterpolator(2.2f)).start();
    }

    private void closeDrawer(boolean animate) {
        if (!drawerOpen) return;
        drawerOpen = false;
        drawerScrim.animate().cancel();
        drawerPanel.animate().cancel();
        if (!animate) {
            drawerScrim.setAlpha(0f);
            drawerScrim.setVisibility(View.GONE);
            drawerPanel.setTranslationX(-drawerWidthPx);
            drawerPanel.setVisibility(View.GONE);
            return;
        }
        drawerScrim.animate().alpha(0f).setDuration(180).withEndAction(new Runnable() {
            @Override
            public void run() {
                if (!drawerOpen) drawerScrim.setVisibility(View.GONE);
            }
        }).start();
        drawerPanel.animate().translationX(-drawerWidthPx).setDuration(200)
                .setInterpolator(new DecelerateInterpolator(2.0f)).withEndAction(new Runnable() {
            @Override
            public void run() {
                if (!drawerOpen) drawerPanel.setVisibility(View.GONE);
            }
        }).start();
    }

    private LinearLayout.LayoutParams iconGapLp(int rightDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ThemeHelper.dp(this, 36), ThemeHelper.dp(this, 36));
        lp.setMargins(0, 0, ThemeHelper.dp(this, rightDp), 0);
        return lp;
    }

    private void addVerticalDivider(LinearLayout parent, int color) {
        View d = new View(this);
        d.setBackgroundColor(color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ThemeHelper.dp(this, 1), ThemeHelper.dp(this, 32));
        lp.setMargins(ThemeHelper.dp(this, 8), 0, ThemeHelper.dp(this, 10), 0);
        parent.addView(d, lp);
    }

    private TextView addStatCol(LinearLayout parent, String label, int labelColor, int valueColor, float valueSizeSp) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView lbl = new TextView(this);
        lbl.setText(label);
        lbl.setTextColor(labelColor);
        lbl.setTextSize(11);
        lbl.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(lbl);

        TextView val = new TextView(this);
        val.setTextColor(valueColor);
        val.setTextSize(valueSizeSp);
        val.setTypeface(Typeface.DEFAULT_BOLD);
        val.setPadding(0, ThemeHelper.dp(this, 3), 0, 0);
        val.setSingleLine(true);
        col.addView(val);

        parent.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return val;
    }

    private ImageButton iconButton(int drawableRes, int tint, String desc) {
        ImageButton btn = new ImageButton(this);
        btn.setImageResource(drawableRes);
        btn.setColorFilter(tint);
        btn.setBackgroundColor(0x00000000);
        btn.setContentDescription(desc);
        int size = ThemeHelper.dp(this, 44);
        btn.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        Motion.pressScale(btn);
        return btn;
    }

    private void render() {
        KhataDb db = KhataDb.get(this);
        tvMonth.setText(Format.monthLabel(this, currentMonth));
        boolean canGoNext = currentMonth.compareTo(Format.currentMonthKey()) < 0;
        btnNextMonth.setEnabled(canGoNext);
        btnNextMonth.setAlpha(canGoNext ? 1f : 0.3f);

        MonthSummary s = db.getMonthSummary(currentMonth);
        tvIncome.setText(Format.npr(s.incomePaisa));
        tvExpense.setText(Format.npr(s.expensePaisa));
        tvBalance.setText(Format.npr(s.balancePaisa()));

        listContainer.removeAllViews();
        List<Entry> entries = db.getEntriesForMonth(currentMonth);
        int surface = ThemeHelper.color(this, R.attr.khataSurface);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int chipBg = ThemeHelper.color(this, R.attr.khataChipBg);
        int incomeColor = ThemeHelper.color(this, R.attr.khataIncome);
        int expenseColor = ThemeHelper.color(this, R.attr.khataExpense);

        if (entries.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(R.string.no_entries);
            empty.setTextColor(muted);
            empty.setTextSize(14);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, ThemeHelper.dp(this, 48), 0, 0);
            listContainer.addView(empty);
            return;
        }

        String lastDay = null;
        LinearLayout dayCard = null;
        for (final Entry e : entries) {
            String day = Format.dayKey(e.dateMs);
            if (!day.equals(lastDay)) {
                lastDay = day;
                TextView header = new TextView(this);
                header.setText(Format.dayHeader(this, e.dateMs));
                header.setTextColor(muted);
                header.setTextSize(12);
                header.setTypeface(Typeface.DEFAULT_BOLD);
                header.setPadding(ThemeHelper.dp(this, 4), ThemeHelper.dp(this, 10), 0, ThemeHelper.dp(this, 6));
                listContainer.addView(header);

                dayCard = new LinearLayout(this);
                dayCard.setOrientation(LinearLayout.VERTICAL);
                dayCard.setBackground(ThemeHelper.box(this, surface, border, 10));
                listContainer.addView(dayCard);
            } else {
                View divider = new View(this);
                divider.setBackgroundColor(border);
                LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 1));
                dLp.setMargins(ThemeHelper.dp(this, 14), 0, ThemeHelper.dp(this, 14), 0);
                dayCard.addView(divider, dLp);
            }

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 12),
                    ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 12));
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent i = new Intent(MainActivity.this, EntryActivity.class);
                    i.putExtra(EntryActivity.EXTRA_ENTRY_ID, e.id);
                    startActivity(i);
                }
            });

            row.addView(UiKit.categoryBadge(this, e.categoryIcon, 36), iconGapLp(12));

            LinearLayout left = new LinearLayout(this);
            left.setOrientation(LinearLayout.VERTICAL);

            LinearLayout titleLine = new LinearLayout(this);
            titleLine.setOrientation(LinearLayout.HORIZONTAL);
            titleLine.setGravity(Gravity.CENTER_VERTICAL);

            TextView catTv = new TextView(this);
            catTv.setText(Format.isEmpty(e.categoryName) ? "Other" : e.categoryName);
            catTv.setTextColor(text);
            catTv.setTextSize(15);
            catTv.setTypeface(Typeface.DEFAULT_BOLD);
            titleLine.addView(catTv);

            if (e.provider != null && !PaymentProviders.CASH.equals(e.provider)) {
                View pLogo = UiKit.providerLogo(this, e.provider, 14, 3);
                LinearLayout.LayoutParams plLp = new LinearLayout.LayoutParams(
                        ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 14));
                plLp.setMargins(ThemeHelper.dp(this, 6), 0, 0, 0);
                titleLine.addView(pLogo, plLp);
            } else if (Models.SOURCE_PDF.equals(e.source)) {
                TextView tag = new TextView(this);
                tag.setText("PDF");
                tag.setTextColor(muted);
                tag.setTextSize(10);
                tag.setPadding(ThemeHelper.dp(this, 5), ThemeHelper.dp(this, 1),
                        ThemeHelper.dp(this, 5), ThemeHelper.dp(this, 1));
                tag.setBackground(ThemeHelper.box(this, chipBg, 0, 4));
                LinearLayout.LayoutParams tagLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                tagLp.setMargins(ThemeHelper.dp(this, 6), 0, 0, 0);
                titleLine.addView(tag, tagLp);
            }
            left.addView(titleLine);

            if (!Format.isEmpty(e.remarks)) {
                TextView rem = new TextView(this);
                rem.setText(e.remarks);
                rem.setTextColor(muted);
                rem.setTextSize(12);
                rem.setSingleLine(true);
                rem.setPadding(0, ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 8), 0);
                left.addView(rem);
            }

            row.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView amt = new TextView(this);
            boolean isInc = Models.TYPE_INCOME.equals(e.type);
            amt.setText((isInc ? "+" : "-") + Format.npr(e.amountPaisa));
            amt.setTextColor(isInc ? incomeColor : expenseColor);
            amt.setTextSize(15);
            amt.setTypeface(Typeface.DEFAULT_BOLD);
            row.addView(amt);

            dayCard.addView(row);
        }
    }
}
