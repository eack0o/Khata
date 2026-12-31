package com.khata.expensetracker.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.khata.expensetracker.R;
import com.khata.expensetracker.data.Format;
import com.khata.expensetracker.data.KhataDb;
import com.khata.expensetracker.data.Models;
import com.khata.expensetracker.data.Models.Category;
import com.khata.expensetracker.data.Models.CategoryTotal;
import com.khata.expensetracker.data.Models.MonthSummary;
import com.khata.expensetracker.data.Prefs;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Monthly budget overview:
 * - Auto-derived Weekly & Daily allowance via (budget - spent) / days left
 * - Spending Pace indicator (% spent vs % month elapsed)
 * - Category budget ledger lines when splits are configured
 * Add / Edit opens the unified SplitBudgetActivity screen.
 */
public final class BudgetsActivity extends Activity {
    private static final String KEY_MONTHLY = "monthly";

    private String appliedTheme;
    private LinearLayout content;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        appliedTheme = ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);

        buildUi();
        render();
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
    protected void onResume() {
        super.onResume();
        if (!ThemeHelper.appliedKey(this).equals(appliedTheme)) {
            recreate();
            return;
        }
        AppLock.applySecureFlag(this);
        if (AppLock.requireUnlock(this)) return;
        render();
    }

    private void buildUi() {
        int bg = ThemeHelper.color(this, R.attr.khataBg);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int pad = ThemeHelper.dp(this, 16);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(ThemeHelper.dp(this, 8), ThemeHelper.dp(this, 10), pad, ThemeHelper.dp(this, 6));

        ImageButton back = new ImageButton(this);
        back.setImageResource(R.drawable.ic_back);
        back.setColorFilter(text);
        back.setBackgroundColor(0x00000000);
        back.setLayoutParams(new LinearLayout.LayoutParams(ThemeHelper.dp(this, 44), ThemeHelper.dp(this, 44)));
        Motion.pressScale(back);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        topBar.addView(back);

        TextView title = new TextView(this);
        title.setText("Budgets");
        title.setTextColor(text);
        title.setTextSize(19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        topBar.addView(title);
        root.addView(topBar);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, ThemeHelper.dp(this, 8), pad, ThemeHelper.dp(this, 28));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    private void render() {
        content.removeAllViews();

        int surface = ThemeHelper.color(this, R.attr.khataSurface);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int accent = ThemeHelper.color(this, R.attr.khataAccent);
        int onAccent = ThemeHelper.color(this, R.attr.khataOnAccent);
        int chipBg = ThemeHelper.color(this, R.attr.khataChipBg);
        int incomeColor = ThemeHelper.color(this, R.attr.khataIncome);
        int expenseColor = ThemeHelper.color(this, R.attr.khataExpense);

        long budget = Prefs.getBudgetPaisa(this, KEY_MONTHLY);

        if (budget <= 0L) {
            content.setGravity(Gravity.CENTER);
            TextView emptyTitle = new TextView(this);
            emptyTitle.setText("No monthly budget set");
            emptyTitle.setTextColor(text);
            emptyTitle.setTextSize(18);
            emptyTitle.setTypeface(Typeface.DEFAULT_BOLD);
            emptyTitle.setGravity(Gravity.CENTER);
            content.addView(emptyTitle);

            TextView emptySub = new TextView(this);
            emptySub.setText("Set your monthly limit and optional category splits in one place.");
            emptySub.setTextColor(muted);
            emptySub.setTextSize(13);
            emptySub.setGravity(Gravity.CENTER);
            emptySub.setPadding(ThemeHelper.dp(this, 24), ThemeHelper.dp(this, 6),
                    ThemeHelper.dp(this, 24), ThemeHelper.dp(this, 22));
            content.addView(emptySub);

            Button btnAdd = UiKit.flatBtn(this, "Add budget", accent, onAccent, 0, 14, 10);
            btnAdd.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openEditor();
                }
            });
            content.addView(btnAdd, new LinearLayout.LayoutParams(
                    ThemeHelper.dp(this, 180), ThemeHelper.dp(this, 48)));
            return;
        }

        content.setGravity(Gravity.TOP);
        Calendar now = Calendar.getInstance();
        int totalDays = now.getActualMaximum(Calendar.DAY_OF_MONTH);
        int today = now.get(Calendar.DAY_OF_MONTH);
        int daysLeft = Math.max(1, totalDays - today + 1);

        long[] range = currentMonthRange();
        KhataDb db = KhataDb.get(this);
        MonthSummary summary = db.getSummaryInRange(range[0], range[1]);
        long spent = summary.expensePaisa;
        long remaining = budget - spent;
        boolean over = remaining < 0L;
        // Formula: (budget - spent) / days left
        long dailyAllowance = remaining > 0L ? (remaining / daysLeft) : 0L;
        long weeklyAllowance = dailyAllowance * Math.min(7, daysLeft);

        // 1. Monthly status card
        LinearLayout card = UiKit.card(this, surface, border);
        TextView caption = new TextView(this);
        caption.setText(Format.monthLabel(this, Format.currentMonthKey()).toUpperCase(Locale.US)
                + " · " + daysLeft + " DAY" + (daysLeft == 1 ? "" : "S") + " LEFT");
        caption.setTextColor(muted);
        caption.setTextSize(11);
        caption.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(caption);

        TextView hero = new TextView(this);
        hero.setText(over ? "Over by " + Format.npr(-remaining) : Format.npr(remaining) + " left");
        hero.setTextColor(over ? expenseColor : incomeColor);
        hero.setTextSize(26);
        hero.setTypeface(Typeface.DEFAULT_BOLD);
        hero.setPadding(0, ThemeHelper.dp(this, 4), 0, ThemeHelper.dp(this, 2));
        card.addView(hero);

        TextView subLine = new TextView(this);
        subLine.setText("Spent " + Format.npr(spent) + " of " + Format.npr(budget));
        subLine.setTextColor(muted);
        subLine.setTextSize(13);
        subLine.setPadding(0, 0, 0, ThemeHelper.dp(this, 14));
        card.addView(subLine);

        float spentRatio = Math.min(1f, Math.max(0f, spent / (float) budget));
        card.addView(UiKit.progressBar(this, chipBg, over ? expenseColor : incomeColor, spentRatio, 8));

        View div = UiKit.hairline(this, border);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 1));
        dLp.setMargins(0, ThemeHelper.dp(this, 14), 0, ThemeHelper.dp(this, 12));
        card.addView(div, dLp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        addStatCol(row, "Monthly", Format.npr(budget), muted, text);
        addStatCol(row, "Weekly", Format.npr(weeklyAllowance), muted, over ? expenseColor : text);
        addStatCol(row, "Daily", Format.npr(dailyAllowance), muted, over ? expenseColor : incomeColor);
        card.addView(row);
        content.addView(card, UiKit.cardMargin(this, 12));

        // Single unified editor entry point
        Button btnEdit = UiKit.flatBtn(this, "Edit budget", accent, onAccent, 0, 14, 10);
        btnEdit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openEditor();
            }
        });
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 46));
        btnLp.setMargins(0, 0, 0, ThemeHelper.dp(this, 12));
        content.addView(btnEdit, btnLp);

        // 2. Spending Pace card
        LinearLayout paceCard = UiKit.card(this, surface, border);
        paceCard.addView(UiKit.sectionTitle(this, "Spending Pace", text));

        int pctSpent = Math.round((spent * 100f) / budget);
        int pctMonth = Math.round((today * 100f) / totalDays);
        long expectedSpent = (budget * today) / totalDays;
        long paceDiff = spent - expectedSpent;
        boolean fastPace = paceDiff > 0L;

        TextView paceHeadline = new TextView(this);
        if (over) {
            paceHeadline.setText("Over budget · " + pctSpent + "% spent, " + pctMonth + "% of month passed");
            paceHeadline.setTextColor(expenseColor);
        } else if (fastPace) {
            long dailyOver = Math.max(100L, paceDiff / today);
            paceHeadline.setText("Fast pace · ~" + Format.npr(dailyOver) + "/day over target");
            paceHeadline.setTextColor(expenseColor);
        } else {
            paceHeadline.setText("On track · " + Format.npr(-paceDiff) + " under expected pace");
            paceHeadline.setTextColor(incomeColor);
        }
        paceHeadline.setTextSize(13.5f);
        paceHeadline.setTypeface(Typeface.DEFAULT_BOLD);
        paceCard.addView(paceHeadline);

        TextView paceSub = new TextView(this);
        paceSub.setText(pctSpent + "% of budget used · " + pctMonth + "% of month passed (" + today + "/" + totalDays + " days)");
        paceSub.setTextColor(muted);
        paceSub.setTextSize(12);
        paceSub.setPadding(0, ThemeHelper.dp(this, 3), 0, ThemeHelper.dp(this, 12));
        paceCard.addView(paceSub);

        paceCard.addView(labeledMiniBar("Budget used", pctSpent + "%", chipBg,
                fastPace || over ? expenseColor : incomeColor, spentRatio, muted, text));
        paceCard.addView(space(10));
        paceCard.addView(labeledMiniBar("Month elapsed", pctMonth + "%", chipBg,
                muted, Math.min(1f, today / (float) totalDays), muted, text));
        content.addView(paceCard, UiKit.cardMargin(this, 12));

        // 3. Category budget ledger lines (only shown when splits are configured)
        Map<String, Long> splits = loadSplits();
        long savingsTarget = Prefs.getBudgetSavingsPaisa(this);
        if (!splits.isEmpty() || savingsTarget > 0L) {
            List<CategoryTotal> spentByCat = db.getCategoryTotalsInRange(range[0], range[1], Models.TYPE_EXPENSE);
            List<Category> allExpenseCats = db.getCategories(Models.TYPE_EXPENSE);
            Map<String, Long> spentMap = new HashMap<>();
            for (CategoryTotal ct : spentByCat) spentMap.put(ct.categoryId, ct.totalPaisa);

            LinearLayout catCard = UiKit.card(this, surface, border);
            catCard.addView(UiKit.sectionTitle(this, "Category Budgets", text));

            int shown = 0;
            for (Category c : allExpenseCats) {
                Long allocObj = splits.get(c.id);
                long alloc = allocObj == null ? 0L : allocObj;
                if (alloc <= 0L) continue;
                Long cSpentObj = spentMap.get(c.id);
                long cSpent = cSpentObj == null ? 0L : cSpentObj;

                if (shown > 0) catCard.addView(UiKit.hairline(this, border));
                shown++;

                long catLeft = alloc - cSpent;
                boolean catOver = catLeft < 0L;
                float r = Math.min(1f, Math.max(0f, cSpent / (float) alloc));

                LinearLayout line = new LinearLayout(this);
                line.setOrientation(LinearLayout.VERTICAL);
                line.setPadding(0, ThemeHelper.dp(this, 10), 0, ThemeHelper.dp(this, 10));

                LinearLayout top = new LinearLayout(this);
                top.setOrientation(LinearLayout.HORIZONTAL);
                top.setGravity(Gravity.CENTER_VERTICAL);

                LinearLayout leftCol = new LinearLayout(this);
                leftCol.setOrientation(LinearLayout.VERTICAL);
                TextView nameTv = new TextView(this);
                nameTv.setText(c.name);
                nameTv.setTextColor(text);
                nameTv.setTextSize(14);
                nameTv.setTypeface(Typeface.DEFAULT_BOLD);
                leftCol.addView(nameTv);

                TextView spentTv = new TextView(this);
                spentTv.setText("Spent " + Format.npr(cSpent) + " of " + Format.npr(alloc));
                spentTv.setTextColor(muted);
                spentTv.setTextSize(12);
                spentTv.setPadding(0, ThemeHelper.dp(this, 2), 0, 0);
                leftCol.addView(spentTv);
                top.addView(leftCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                TextView leftTv = new TextView(this);
                leftTv.setText(catOver ? "Over " + Format.npr(-catLeft) : Format.npr(catLeft) + " left");
                leftTv.setTextColor(catOver ? expenseColor : incomeColor);
                leftTv.setTextSize(13.5f);
                leftTv.setTypeface(Typeface.DEFAULT_BOLD);
                top.addView(leftTv);

                line.addView(top);
                View lineRule = UiKit.progressBar(this, chipBg, catOver ? expenseColor : incomeColor, r, 3);
                LinearLayout.LayoutParams lrLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 3));
                lrLp.setMargins(0, ThemeHelper.dp(this, 8), 0, 0);
                line.addView(lineRule, lrLp);
                catCard.addView(line);
            }

            if (savingsTarget > 0L) {
                if (shown > 0) catCard.addView(UiKit.hairline(this, border));
                LinearLayout savRow = new LinearLayout(this);
                savRow.setOrientation(LinearLayout.HORIZONTAL);
                savRow.setGravity(Gravity.CENTER_VERTICAL);
                savRow.setPadding(0, ThemeHelper.dp(this, 12), 0, ThemeHelper.dp(this, 4));
                TextView sLbl = new TextView(this);
                sLbl.setText("Savings goal");
                sLbl.setTextColor(text);
                sLbl.setTextSize(14);
                sLbl.setTypeface(Typeface.DEFAULT_BOLD);
                savRow.addView(sLbl, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                TextView sVal = new TextView(this);
                sVal.setText(Format.npr(savingsTarget));
                sVal.setTextColor(incomeColor);
                sVal.setTextSize(13.5f);
                sVal.setTypeface(Typeface.DEFAULT_BOLD);
                savRow.addView(sVal);
                catCard.addView(savRow);
            }
            content.addView(catCard);
        }
    }

    private void openEditor() {
        startActivity(new Intent(this, SplitBudgetActivity.class));
    }

    private Map<String, Long> loadSplits() {
        Map<String, Long> out = new HashMap<>();
        try {
            JSONObject o = new JSONObject(Prefs.getBudgetSplitsJson(this));
            Iterator<String> keys = o.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                long v = o.optLong(k, 0L);
                if (v > 0L) out.put(k, v);
            }
        } catch (Exception ignored) {}
        return out;
    }

    private long[] currentMonthRange() {
        Calendar s = Calendar.getInstance();
        s.set(Calendar.DAY_OF_MONTH, 1);
        s.set(Calendar.HOUR_OF_DAY, 0);
        s.set(Calendar.MINUTE, 0);
        s.set(Calendar.SECOND, 0);
        s.set(Calendar.MILLISECOND, 0);
        long start = s.getTimeInMillis();
        s.add(Calendar.MONTH, 1);
        return new long[]{start, s.getTimeInMillis()};
    }

    private LinearLayout labeledMiniBar(String left, String right, int trackColor, int fillColor,
                                        float ratio, int leftColor, int rightColor) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.HORIZONTAL);
        TextView l = new TextView(this);
        l.setText(left);
        l.setTextColor(leftColor);
        l.setTextSize(12.5f);
        l.setTypeface(Typeface.DEFAULT_BOLD);
        labels.addView(l, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView r = new TextView(this);
        r.setText(right);
        r.setTextColor(rightColor);
        r.setTextSize(12);
        labels.addView(r);

        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lblLp.setMargins(0, 0, 0, ThemeHelper.dp(this, 5));
        wrap.addView(labels, lblLp);
        wrap.addView(UiKit.progressBar(this, trackColor, fillColor, ratio, 6));
        return wrap;
    }

    private View space(int heightDp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, ThemeHelper.dp(this, heightDp)));
        return v;
    }

    private void addStatCol(LinearLayout parent, String label, String value, int labelColor, int valueColor) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView lbl = new TextView(this);
        lbl.setText(label);
        lbl.setTextColor(labelColor);
        lbl.setTextSize(11);
        lbl.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(lbl);

        TextView val = new TextView(this);
        val.setText(value);
        val.setTextColor(valueColor);
        val.setTextSize(15);
        val.setTypeface(Typeface.DEFAULT_BOLD);
        val.setPadding(0, ThemeHelper.dp(this, 3), ThemeHelper.dp(this, 6), 0);
        val.setSingleLine(true);
        col.addView(val);

        parent.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    }
}
