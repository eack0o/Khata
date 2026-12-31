package com.khata.expensetracker.ui;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.khata.expensetracker.R;
import com.khata.expensetracker.data.BsCalendar;
import com.khata.expensetracker.data.Format;
import com.khata.expensetracker.data.KhataDb;
import com.khata.expensetracker.data.Models;
import com.khata.expensetracker.data.Models.CategoryTotal;
import com.khata.expensetracker.data.Models.ChartBar;
import com.khata.expensetracker.data.Models.Entry;
import com.khata.expensetracker.data.Models.MonthSummary;
import com.khata.expensetracker.data.Prefs;
import com.khata.expensetracker.ui.ChartViews.CategoryBarView;
import com.khata.expensetracker.ui.ChartViews.CategoryDonutView;
import com.khata.expensetracker.ui.ChartViews.PeriodBarView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Dedicated Charts screen with Day / Week / Month / Year views and native Canvas charts. */
public final class ChartsActivity extends Activity {
    private static final int PERIOD_DAY = 0;
    private static final int PERIOD_WEEK = 1;
    private static final int PERIOD_MONTH = 2;
    private static final int PERIOD_YEAR = 3;

    private static final String[] MONTH_LETTERS = {"J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D"};
    private static final String[] WEEK_DAYS = {"M", "T", "W", "T", "F", "S", "S"};

    private String appliedTheme;
    private int period = PERIOD_MONTH;
    private String selectedType = Models.TYPE_EXPENSE;
    private long anchorMs;

    private TextView tvPeriodLabel;
    private ImageButton btnNextPeriod;
    private TextView tvIncome;
    private TextView tvExpense;
    private TextView tvBalance;
    private TextView tvTrendTitle;
    private PeriodBarView periodBars;
    private CategoryDonutView categoryDonut;
    private CategoryBarView categoryBars;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        appliedTheme = ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);

        String monthKey = getIntent().getStringExtra(MainActivity.EXTRA_MONTH_KEY);
        anchorMs = initialAnchor(monthKey);

        buildUi();
        render();
    }

    private long initialAnchor(String monthKey) {
        if (!Format.isEmpty(monthKey) && !monthKey.equals(Format.currentMonthKey())) {
            int y = Integer.parseInt(monthKey.substring(0, 4));
            int m = Integer.parseInt(monthKey.substring(5, 7)) - 1;
            Calendar c = Calendar.getInstance();
            c.clear();
            c.set(y, m, 15, 12, 0, 0);
            return c.getTimeInMillis();
        }
        return System.currentTimeMillis();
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
        AppLock.requireUnlock(this);
    }

    private void buildUi() {
        int bg = ThemeHelper.color(this, R.attr.khataBg);
        int surface = ThemeHelper.color(this, R.attr.khataSurface);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int accent = ThemeHelper.color(this, R.attr.khataAccent);
        int onAccent = ThemeHelper.color(this, R.attr.khataOnAccent);
        int chipBg = ThemeHelper.color(this, R.attr.khataChipBg);
        int incomeColor = ThemeHelper.color(this, R.attr.khataIncome);
        int expenseColor = ThemeHelper.color(this, R.attr.khataExpense);
        int pad = ThemeHelper.dp(this, 16);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);

        // Top bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(ThemeHelper.dp(this, 8), ThemeHelper.dp(this, 10), pad, ThemeHelper.dp(this, 6));

        ImageButton back = iconButton(R.drawable.ic_back, text, "Back");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        topBar.addView(back);

        TextView title = new TextView(this);
        title.setText(R.string.charts);
        title.setTextColor(text);
        title.setTextSize(19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        topBar.addView(title);
        root.addView(topBar);

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, ThemeHelper.dp(this, 2), pad, ThemeHelper.dp(this, 24));

        // Period selector: Day | Week | Month | Year
        Motion.SegmentedBar periodSeg = new Motion.SegmentedBar(
                this,
                new String[]{"Day", "Week", "Month", "Year"},
                period,
                surface, border, 10, accent, 8, 4, onAccent, muted, 13);
        periodSeg.setOnSelectListener(new Motion.SegmentedBar.OnSelectListener() {
            @Override
            public void onSelect(int index, View itemView) {
                period = index;
                clampAnchorToToday();
                render();
            }
        });
        LinearLayout.LayoutParams pSegLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 44));
        pSegLp.setMargins(0, 0, 0, ThemeHelper.dp(this, 6));
        body.addView(periodSeg, pSegLp);

        // Period navigator: <  Label  >
        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setGravity(Gravity.CENTER_VERTICAL);
        navRow.setPadding(0, 0, 0, ThemeHelper.dp(this, 8));

        ImageButton btnPrev = iconButton(R.drawable.ic_chevron_left, text, "Previous");
        btnPrev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shiftAnchor(-1);
                render();
            }
        });
        navRow.addView(btnPrev);

        tvPeriodLabel = new TextView(this);
        tvPeriodLabel.setTextColor(text);
        tvPeriodLabel.setTextSize(15);
        tvPeriodLabel.setTypeface(Typeface.DEFAULT_BOLD);
        tvPeriodLabel.setGravity(Gravity.CENTER);
        tvPeriodLabel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                anchorMs = System.currentTimeMillis();
                render();
            }
        });
        navRow.addView(tvPeriodLabel, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        btnNextPeriod = iconButton(R.drawable.ic_chevron_right, text, "Next");
        btnNextPeriod.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (canGoNext()) {
                    shiftAnchor(1);
                    clampAnchorToToday();
                    render();
                }
            }
        });
        navRow.addView(btnNextPeriod);
        body.addView(navRow);

        // Compact summary row for selected period
        LinearLayout sumCard = new LinearLayout(this);
        sumCard.setOrientation(LinearLayout.HORIZONTAL);
        sumCard.setGravity(Gravity.CENTER_VERTICAL);
        sumCard.setBackground(ThemeHelper.box(this, surface, border, 12));
        sumCard.setPadding(ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 12),
                ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 12));
        tvIncome = addStatCol(sumCard, getString(R.string.income), muted, incomeColor, 14.5f);
        addVerticalDivider(sumCard, border);
        tvExpense = addStatCol(sumCard, getString(R.string.expense), muted, expenseColor, 14.5f);
        addVerticalDivider(sumCard, border);
        tvBalance = addStatCol(sumCard, getString(R.string.balance), muted, text, 15.5f);
        body.addView(sumCard, cardMargin());

        // Trend comparison card (adapts automatically to Day / Week / Month / Year)
        LinearLayout trendCard = card(surface, border, pad);
        tvTrendTitle = sectionTitle("Comparison", text);
        trendCard.addView(tvTrendTitle);
        periodBars = new PeriodBarView(this, text, muted, border, chipBg, incomeColor, expenseColor);
        trendCard.addView(periodBars);
        body.addView(trendCard, cardMargin());

        // Expense / Income toggle for category breakdown charts
        Motion.SegmentedBar typeSeg = new Motion.SegmentedBar(
                this,
                new String[]{getString(R.string.expense), getString(R.string.income)},
                0,
                surface, border, 10, accent, 8, 4, onAccent, muted, 13);
        typeSeg.setOnSelectListener(new Motion.SegmentedBar.OnSelectListener() {
            @Override
            public void onSelect(int index, View itemView) {
                selectedType = index == 0 ? Models.TYPE_EXPENSE : Models.TYPE_INCOME;
                render();
            }
        });
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 42));
        tLp.setMargins(0, 0, 0, ThemeHelper.dp(this, 12));
        body.addView(typeSeg, tLp);

        // Donut chart card
        LinearLayout donutCard = card(surface, border, pad);
        donutCard.addView(sectionTitle("Category Share", text));
        categoryDonut = new CategoryDonutView(this, text, muted, chipBg);
        donutCard.addView(categoryDonut);
        body.addView(donutCard, cardMargin());

        // Horizontal bars card
        LinearLayout catCard = card(surface, border, pad);
        catCard.addView(sectionTitle("By Category", text));
        categoryBars = new CategoryBarView(this, text, muted, chipBg, expenseColor);
        catCard.addView(categoryBars);
        body.addView(catCard);

        scroll.addView(body);
        root.addView(scroll);
        setContentView(root);
    }

    private void render() {
        KhataDb db = KhataDb.get(this);
        int incomeColor = ThemeHelper.color(this, R.attr.khataIncome);
        int expenseColor = ThemeHelper.color(this, R.attr.khataExpense);

        long[] range = periodRange(period, anchorMs);
        long startMs = range[0];
        long endMs = range[1];

        tvPeriodLabel.setText(periodLabel(period, startMs));
        boolean allowNext = canGoNext();
        btnNextPeriod.setEnabled(allowNext);
        btnNextPeriod.setAlpha(allowNext ? 1f : 0.3f);

        MonthSummary s = db.getSummaryInRange(startMs, endMs);
        tvIncome.setText(Format.npr(s.incomePaisa));
        tvExpense.setText(Format.npr(s.expensePaisa));
        tvBalance.setText(Format.npr(s.balancePaisa()));

        periodBars.setData(buildTrendBars(db));

        boolean isExp = Models.TYPE_EXPENSE.equals(selectedType);
        List<CategoryTotal> catTotals = db.getCategoryTotalsInRange(startMs, endMs, selectedType);
        categoryDonut.setData(catTotals);
        categoryBars.setData(catTotals, isExp ? expenseColor : incomeColor, "No entries for this period");
    }

    private List<ChartBar> buildTrendBars(KhataDb db) {
        List<ChartBar> bars = new ArrayList<>();
        Calendar start = Calendar.getInstance();
        Calendar end = Calendar.getInstance();

        if (period == PERIOD_DAY) {
            tvTrendTitle.setText("Last 7 Days");
            start.setTimeInMillis(startOfDay(anchorMs));
            start.add(Calendar.DAY_OF_MONTH, -6);
            end.setTimeInMillis(startOfDay(anchorMs));
            end.add(Calendar.DAY_OF_MONTH, 1);

            SimpleDateFormat dow = new SimpleDateFormat("EEEEE", Locale.US);
            Calendar iter = (Calendar) start.clone();
            String selectedDayKey = Format.dayKey(anchorMs);
            List<String> keys = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                String k = Format.dayKey(iter.getTimeInMillis());
                keys.add(k);
                bars.add(new ChartBar(dow.format(iter.getTime()), k.equals(selectedDayKey)));
                iter.add(Calendar.DAY_OF_MONTH, 1);
            }
            for (Entry e : db.getEntriesInRange(start.getTimeInMillis(), end.getTimeInMillis())) {
                int idx = keys.indexOf(Format.dayKey(e.dateMs));
                if (idx >= 0) addToBar(bars.get(idx), e);
            }
            return bars;
        }

        if (period == PERIOD_WEEK) {
            tvTrendTitle.setText("Daily Breakdown (Mon–Sun)");
            long[] range = periodRange(PERIOD_WEEK, anchorMs);
            start.setTimeInMillis(range[0]);
            String todayKey = Format.dayKey(System.currentTimeMillis());
            List<String> keys = new ArrayList<>();
            Calendar iter = (Calendar) start.clone();
            for (int i = 0; i < 7; i++) {
                String k = Format.dayKey(iter.getTimeInMillis());
                keys.add(k);
                bars.add(new ChartBar(WEEK_DAYS[i], k.equals(todayKey)));
                iter.add(Calendar.DAY_OF_MONTH, 1);
            }
            for (Entry e : db.getEntriesInRange(range[0], range[1])) {
                int idx = keys.indexOf(Format.dayKey(e.dateMs));
                if (idx >= 0) addToBar(bars.get(idx), e);
            }
            return bars;
        }

        if (period == PERIOD_MONTH) {
            tvTrendTitle.setText("Last 6 Months");
            String endMonth = Format.monthKey(anchorMs);
            List<Models.MonthTotal> mts = db.getRecentMonthTotals(endMonth, 6);
            for (int i = 0; i < mts.size(); i++) {
                Models.MonthTotal mt = mts.get(i);
                ChartBar b = new ChartBar(Format.monthShort(this, mt.monthKey), i == mts.size() - 1);
                b.incomePaisa = mt.incomePaisa;
                b.expensePaisa = mt.expensePaisa;
                bars.add(b);
            }
            return bars;
        }

        // PERIOD_YEAR
        tvTrendTitle.setText("Monthly Breakdown");
        long[] range = periodRange(PERIOD_YEAR, anchorMs);
        String curMonth = Format.monthKey(System.currentTimeMillis());
        Calendar yCal = Calendar.getInstance();
        yCal.setTimeInMillis(range[0]);
        int year = yCal.get(Calendar.YEAR);
        for (int m = 0; m < 12; m++) {
            String mk = year + "-" + (m + 1 < 10 ? "0" + (m + 1) : String.valueOf(m + 1));
            bars.add(new ChartBar(MONTH_LETTERS[m], mk.equals(curMonth)));
        }
        Calendar eCal = Calendar.getInstance();
        for (Entry e : db.getEntriesInRange(range[0], range[1])) {
            eCal.setTimeInMillis(e.dateMs);
            int m = eCal.get(Calendar.MONTH);
            if (m >= 0 && m < 12) addToBar(bars.get(m), e);
        }
        return bars;
    }

    private static void addToBar(ChartBar bar, Entry e) {
        if (Models.TYPE_INCOME.equals(e.type)) bar.incomePaisa += e.amountPaisa;
        else bar.expensePaisa += e.amountPaisa;
    }

    private void shiftAnchor(int delta) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(anchorMs);
        if (period == PERIOD_DAY) c.add(Calendar.DAY_OF_MONTH, delta);
        else if (period == PERIOD_WEEK) c.add(Calendar.DAY_OF_MONTH, delta * 7);
        else if (period == PERIOD_MONTH) c.add(Calendar.MONTH, delta);
        else c.add(Calendar.YEAR, delta);
        anchorMs = c.getTimeInMillis();
    }

    private void clampAnchorToToday() {
        long now = System.currentTimeMillis();
        if (anchorMs > now) anchorMs = now;
    }

    private boolean canGoNext() {
        long[] cur = periodRange(period, anchorMs);
        long[] today = periodRange(period, System.currentTimeMillis());
        return cur[0] < today[0];
    }

    private long[] periodRange(int p, long ms) {
        Calendar s = Calendar.getInstance();
        s.setTimeInMillis(ms);
        s.set(Calendar.HOUR_OF_DAY, 0);
        s.set(Calendar.MINUTE, 0);
        s.set(Calendar.SECOND, 0);
        s.set(Calendar.MILLISECOND, 0);

        if (p == PERIOD_DAY) {
            long start = s.getTimeInMillis();
            s.add(Calendar.DAY_OF_MONTH, 1);
            return new long[]{start, s.getTimeInMillis()};
        }
        if (p == PERIOD_WEEK) {
            int dow = s.get(Calendar.DAY_OF_WEEK);
            int daysFromMonday = (dow == Calendar.SUNDAY) ? 6 : (dow - Calendar.MONDAY);
            s.add(Calendar.DAY_OF_MONTH, -daysFromMonday);
            long start = s.getTimeInMillis();
            s.add(Calendar.DAY_OF_MONTH, 7);
            return new long[]{start, s.getTimeInMillis()};
        }
        if (p == PERIOD_MONTH) {
            s.set(Calendar.DAY_OF_MONTH, 1);
            long start = s.getTimeInMillis();
            s.add(Calendar.MONTH, 1);
            return new long[]{start, s.getTimeInMillis()};
        }
        // PERIOD_YEAR
        s.set(Calendar.MONTH, Calendar.JANUARY);
        s.set(Calendar.DAY_OF_MONTH, 1);
        long start = s.getTimeInMillis();
        s.add(Calendar.YEAR, 1);
        return new long[]{start, s.getTimeInMillis()};
    }

    private String periodLabel(int p, long startMs) {
        if (p == PERIOD_DAY) {
            if (Format.dayKey(startMs).equals(Format.dayKey(System.currentTimeMillis()))) {
                return "Today";
            }
            return Format.dayHeader(this, startMs);
        }
        if (p == PERIOD_WEEK) {
            Calendar end = Calendar.getInstance();
            end.setTimeInMillis(startMs);
            end.add(Calendar.DAY_OF_MONTH, 6);
            if (Prefs.useBsCalendar(this)) {
                int[] ebs = BsCalendar.toBs(end.getTimeInMillis());
                String yr = ebs == null ? "" : (" " + ebs[0]);
                return BsCalendar.formatDayMonth(startMs) + " – " + BsCalendar.formatDayMonth(end.getTimeInMillis()) + yr;
            }
            SimpleDateFormat fmt = new SimpleDateFormat("dd MMM", Locale.US);
            SimpleDateFormat yr = new SimpleDateFormat("yyyy", Locale.US);
            return fmt.format(new Date(startMs)) + " – " + fmt.format(end.getTime()) + " " + yr.format(end.getTime());
        }
        if (p == PERIOD_MONTH) {
            return Format.monthLabel(this, Format.monthKey(startMs));
        }
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(startMs);
        return Prefs.useBsCalendar(this)
                ? BsCalendar.yearLabelForAdYear(c.get(Calendar.YEAR))
                : String.valueOf(c.get(Calendar.YEAR));
    }

    private long startOfDay(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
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

    private void addVerticalDivider(LinearLayout parent, int color) {
        View d = new View(this);
        d.setBackgroundColor(color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ThemeHelper.dp(this, 1), ThemeHelper.dp(this, 30));
        lp.setMargins(ThemeHelper.dp(this, 6), 0, ThemeHelper.dp(this, 8), 0);
        parent.addView(d, lp);
    }

    private TextView addStatCol(LinearLayout parent, String label, int labelColor, int valueColor, float sizeSp) {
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
        val.setTextSize(sizeSp);
        val.setTypeface(Typeface.DEFAULT_BOLD);
        val.setPadding(0, ThemeHelper.dp(this, 2), 0, 0);
        val.setSingleLine(true);
        col.addView(val);

        parent.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return val;
    }

    private LinearLayout card(int surface, int border, int pad) {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setBackground(ThemeHelper.box(this, surface, border, 12));
        ll.setPadding(pad, pad, pad, pad);
        return ll;
    }

    private LinearLayout.LayoutParams cardMargin() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, ThemeHelper.dp(this, 12));
        return lp;
    }

    private TextView sectionTitle(String s, int color) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextColor(color);
        tv.setTextSize(14);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(0, 0, 0, ThemeHelper.dp(this, 10));
        return tv;
    }
}
