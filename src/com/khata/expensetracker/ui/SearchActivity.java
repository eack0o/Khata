package com.khata.expensetracker.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.khata.expensetracker.R;
import com.khata.expensetracker.data.BsCalendar;
import com.khata.expensetracker.data.Format;
import com.khata.expensetracker.data.KhataDb;
import com.khata.expensetracker.data.Models;
import com.khata.expensetracker.data.Models.Entry;
import com.khata.expensetracker.data.PaymentProviders;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Instant in-memory search across all months (remarks, category, amount, ref no, AD/BS date). */
public final class SearchActivity extends Activity {
    private static final int MAX_VISIBLE_ROWS = 80;

    private static final class SearchItem {
        final Entry entry;
        final String haystack;

        SearchItem(Entry entry, String haystack) {
            this.entry = entry;
            this.haystack = haystack;
        }
    }

    private String appliedTheme;
    private String typeFilter = "all"; // "all", "expense", "income"
    private final List<SearchItem> index = new ArrayList<>();

    private EditText etQuery;
    private TextView btnClear;
    private TextView tvMeta;
    private LinearLayout resultsList;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        appliedTheme = ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);
        buildUi();
        rebuildIndex();
        applyFilter();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        etQuery.requestFocus();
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
        rebuildIndex();
        applyFilter();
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
        int pad = ThemeHelper.dp(this, 16);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);

        // Top search bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(ThemeHelper.dp(this, 6), ThemeHelper.dp(this, 10), pad, ThemeHelper.dp(this, 8));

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

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(ThemeHelper.box(this, surface, border, 10));
        box.setPadding(ThemeHelper.dp(this, 12), 0, ThemeHelper.dp(this, 6), 0);

        etQuery = new EditText(this);
        etQuery.setHint("Search remark, category, amount, ref...");
        etQuery.setHintTextColor(muted);
        etQuery.setTextColor(text);
        etQuery.setTextSize(14.5f);
        etQuery.setSingleLine(true);
        etQuery.setBackgroundColor(0x00000000);
        etQuery.setPadding(0, ThemeHelper.dp(this, 10), ThemeHelper.dp(this, 4), ThemeHelper.dp(this, 10));
        etQuery.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                btnClear.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                applyFilter();
            }
        });
        box.addView(etQuery, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        btnClear = new TextView(this);
        btnClear.setText("×");
        btnClear.setTextColor(muted);
        btnClear.setTextSize(20);
        btnClear.setGravity(Gravity.CENTER);
        btnClear.setVisibility(View.GONE);
        btnClear.setPadding(ThemeHelper.dp(this, 8), ThemeHelper.dp(this, 4),
                ThemeHelper.dp(this, 8), ThemeHelper.dp(this, 4));
        Motion.pressScale(btnClear);
        btnClear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                etQuery.setText("");
            }
        });
        box.addView(btnClear);

        topBar.addView(box, new LinearLayout.LayoutParams(0, ThemeHelper.dp(this, 44), 1f));
        root.addView(topBar);

        // Filter row: All | Expense | Income
        LinearLayout filterWrap = new LinearLayout(this);
        filterWrap.setOrientation(LinearLayout.VERTICAL);
        filterWrap.setPadding(pad, 0, pad, ThemeHelper.dp(this, 8));

        Motion.SegmentedBar typeSeg = new Motion.SegmentedBar(
                this,
                new String[]{"All", getString(R.string.expense), getString(R.string.income)},
                0,
                chipBg, 0, 8, accent, 6, 3, onAccent, muted, 13);
        typeSeg.setOnSelectListener(new Motion.SegmentedBar.OnSelectListener() {
            @Override
            public void onSelect(int index, View itemView) {
                typeFilter = index == 1 ? Models.TYPE_EXPENSE : (index == 2 ? Models.TYPE_INCOME : "all");
                applyFilter();
            }
        });
        filterWrap.addView(typeSeg, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 40)));

        tvMeta = new TextView(this);
        tvMeta.setTextColor(muted);
        tvMeta.setTextSize(12);
        tvMeta.setPadding(ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 8), 0, 0);
        filterWrap.addView(tvMeta);
        root.addView(filterWrap);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        resultsList = new LinearLayout(this);
        resultsList.setOrientation(LinearLayout.VERTICAL);
        resultsList.setPadding(pad, 0, pad, ThemeHelper.dp(this, 24));
        scroll.addView(resultsList);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    // Build pre-lowercased index once so keystroke filtering finishes in under 1ms.
    private void rebuildIndex() {
        index.clear();
        List<Entry> entries = KhataDb.get(this).getAllActiveEntries();
        StringBuilder sb = new StringBuilder(160);
        for (Entry e : entries) {
            sb.setLength(0);
            if (e.categoryName != null) sb.append(e.categoryName).append(' ');
            if (e.remarks != null) sb.append(e.remarks).append(' ');
            sb.append(Format.amountPlain(e.amountPaisa)).append(' ');
            if (e.refNo != null) sb.append(e.refNo).append(' ');
            if (e.source != null) sb.append(e.source).append(' ');
            if (e.provider != null) sb.append(PaymentProviders.nameOf(e.provider)).append(' ');
            sb.append(Format.dateIso(e.dateMs)).append(' ')
              .append(Format.dayHeader(e.dateMs)).append(' ')
              .append(BsCalendar.formatDayHeader(e.dateMs));
            index.add(new SearchItem(e, sb.toString().toLowerCase(Locale.US)));
        }
    }

    private void applyFilter() {
        String raw = etQuery.getText().toString().trim().toLowerCase(Locale.US).replace(",", "");
        String[] tokens = raw.isEmpty() ? new String[0] : raw.split("\\s+");

        List<Entry> matches = new ArrayList<>();
        long incSum = 0L;
        long expSum = 0L;
        for (SearchItem item : index) {
            Entry e = item.entry;
            if (!"all".equals(typeFilter) && !typeFilter.equals(e.type)) continue;
            boolean ok = true;
            for (String tok : tokens) {
                if (!item.haystack.contains(tok)) {
                    ok = false;
                    break;
                }
            }
            if (!ok) continue;
            matches.add(e);
            if (Models.TYPE_INCOME.equals(e.type)) incSum += e.amountPaisa;
            else expSum += e.amountPaisa;
        }

        int totalCount = matches.size();
        String meta = totalCount + (totalCount == 1 ? " entry" : " entries");
        if (totalCount > 0) {
            if ("all".equals(typeFilter)) {
                meta += " · +" + Format.npr(incSum) + " / -" + Format.npr(expSum);
            } else if (Models.TYPE_INCOME.equals(typeFilter)) {
                meta += " · " + Format.npr(incSum);
            } else {
                meta += " · " + Format.npr(expSum);
            }
        }
        tvMeta.setText(meta);

        resultsList.removeAllViews();
        int surface = ThemeHelper.color(this, R.attr.khataSurface);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int chipBg = ThemeHelper.color(this, R.attr.khataChipBg);
        int incomeColor = ThemeHelper.color(this, R.attr.khataIncome);
        int expenseColor = ThemeHelper.color(this, R.attr.khataExpense);

        if (matches.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(raw.isEmpty() ? "No entries yet." : "No matching entries.");
            empty.setTextColor(muted);
            empty.setTextSize(14);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, ThemeHelper.dp(this, 44), 0, 0);
            resultsList.addView(empty);
            return;
        }

        int limit = Math.min(matches.size(), MAX_VISIBLE_ROWS);
        LinearLayout card = UiKit.card(this, surface, border);
        card.setPadding(ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 4),
                ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 4));
        for (int i = 0; i < limit; i++) {
            final Entry e = matches.get(i);
            if (i > 0) card.addView(UiKit.hairline(this, border));

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, ThemeHelper.dp(this, 12), 0, ThemeHelper.dp(this, 12));
            Motion.pressScale(row);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent intent = new Intent(SearchActivity.this, EntryActivity.class);
                    intent.putExtra(EntryActivity.EXTRA_ENTRY_ID, e.id);
                    startActivity(intent);
                }
            });

            View badge = UiKit.categoryBadge(this, e.categoryIcon, 34);
            LinearLayout.LayoutParams bgLp = new LinearLayout.LayoutParams(
                    ThemeHelper.dp(this, 34), ThemeHelper.dp(this, 34));
            bgLp.setMargins(0, 0, ThemeHelper.dp(this, 11), 0);
            row.addView(badge, bgLp);

            LinearLayout left = new LinearLayout(this);
            left.setOrientation(LinearLayout.VERTICAL);

            LinearLayout titleLine = new LinearLayout(this);
            titleLine.setOrientation(LinearLayout.HORIZONTAL);
            titleLine.setGravity(Gravity.CENTER_VERTICAL);

            TextView catTv = new TextView(this);
            catTv.setText(Format.isEmpty(e.categoryName) ? "Other" : e.categoryName);
            catTv.setTextColor(text);
            catTv.setTextSize(14.5f);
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

            String sub = Format.dayHeader(this, e.dateMs);
            if (!Format.isEmpty(e.remarks)) sub = e.remarks + " · " + sub;
            TextView subTv = new TextView(this);
            subTv.setText(sub);
            subTv.setTextColor(muted);
            subTv.setTextSize(12);
            subTv.setSingleLine(true);
            subTv.setPadding(0, ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 8), 0);
            left.addView(subTv);
            row.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            boolean inc = Models.TYPE_INCOME.equals(e.type);
            TextView amtTv = new TextView(this);
            amtTv.setText((inc ? "+" : "-") + Format.npr(e.amountPaisa));
            amtTv.setTextColor(inc ? incomeColor : expenseColor);
            amtTv.setTextSize(14.5f);
            amtTv.setTypeface(Typeface.DEFAULT_BOLD);
            row.addView(amtTv);

            card.addView(row);
        }
        resultsList.addView(card);

        if (totalCount > limit) {
            TextView more = new TextView(this);
            more.setText("Showing first " + limit + " of " + totalCount + " matches — type more to narrow");
            more.setTextColor(muted);
            more.setTextSize(12);
            more.setGravity(Gravity.CENTER);
            more.setPadding(0, ThemeHelper.dp(this, 12), 0, 0);
            resultsList.addView(more);
        }
    }
}
