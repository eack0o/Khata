package com.khata.expensetracker.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.khata.expensetracker.R;
import com.khata.expensetracker.data.CategoryBuckets;
import com.khata.expensetracker.data.CategoryIcons;
import com.khata.expensetracker.data.Format;
import com.khata.expensetracker.data.KhataDb;
import com.khata.expensetracker.data.Models;
import com.khata.expensetracker.data.Models.Category;
import com.khata.expensetracker.data.Prefs;
import com.khata.expensetracker.sync.SyncManager;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Unified Monthly Budget & Split Categories editor matching Khata's clean flat design. */
public final class SplitBudgetActivity extends Activity {
    private static final String KEY_MONTHLY = "monthly";

    private static final class SplitItem {
        final Category category;
        long amountPaisa;

        SplitItem(Category category, long amountPaisa) {
            this.category = category;
            this.amountPaisa = amountPaisa;
        }
    }

    private String appliedTheme;
    private long initialBudget;
    private long monthlyBudget;
    private final List<SplitItem> selected = new ArrayList<>();

    private LinearLayout monthlyBox;
    private EditText etMonthly;
    private TextView tvAllocated;
    private TextView tvRemaining;
    private View barFill;
    private View barSpace;
    private LinearLayout listCard;
    private TextView emptyHint;
    private Dialog activeSheet;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        appliedTheme = ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);

        initialBudget = Prefs.getBudgetPaisa(this, KEY_MONTHLY);
        monthlyBudget = initialBudget;

        Map<String, Long> existing = loadSplits();
        for (Category c : KhataDb.get(this).getCategories(Models.TYPE_EXPENSE)) {
            Long v = existing.get(c.id);
            if (v != null && v > 0L) {
                selected.add(new SplitItem(c, v));
            }
        }

        buildUi();
        rebuildRows();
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

    @Override
    protected void onDestroy() {
        dismissSheet();
        super.onDestroy();
    }

    private void buildUi() {
        final int bg = ThemeHelper.color(this, R.attr.khataBg);
        int surface = ThemeHelper.color(this, R.attr.khataSurface);
        final int border = ThemeHelper.color(this, R.attr.khataBorder);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int accent = ThemeHelper.color(this, R.attr.khataAccent);
        int onAccent = ThemeHelper.color(this, R.attr.khataOnAccent);
        int chipBg = ThemeHelper.color(this, R.attr.khataChipBg);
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
        title.setText(initialBudget > 0L ? "Edit Budget" : "Set Budget");
        title.setTextColor(text);
        title.setTextSize(19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        topBar.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (initialBudget > 0L) {
            TextView btnRemove = new TextView(this);
            btnRemove.setText("Remove");
            btnRemove.setTextColor(expenseColor);
            btnRemove.setTextSize(13.5f);
            btnRemove.setTypeface(Typeface.DEFAULT_BOLD);
            btnRemove.setPadding(ThemeHelper.dp(this, 10), ThemeHelper.dp(this, 8),
                    ThemeHelper.dp(this, 4), ThemeHelper.dp(this, 8));
            Motion.pressScale(btnRemove);
            btnRemove.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    confirmRemove();
                }
            });
            topBar.addView(btnRemove);
        }
        root.addView(topBar);

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, ThemeHelper.dp(this, 6), pad, ThemeHelper.dp(this, 20));

        // Card 1: Monthly Budget + Live Allocation Summary
        LinearLayout budgetCard = UiKit.card(this, surface, border);

        TextView cap = new TextView(this);
        cap.setText("MONTHLY BUDGET");
        cap.setTextColor(muted);
        cap.setTextSize(11);
        cap.setTypeface(Typeface.DEFAULT_BOLD);
        budgetCard.addView(cap);

        monthlyBox = new LinearLayout(this);
        monthlyBox.setOrientation(LinearLayout.HORIZONTAL);
        monthlyBox.setGravity(Gravity.CENTER_VERTICAL);
        monthlyBox.setBackground(ThemeHelper.box(this, bg, border, 10));
        monthlyBox.setPadding(ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 10),
                ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 10));

        TextView prefix = new TextView(this);
        prefix.setText(Format.CURRENCY_SYMBOL);
        prefix.setTextColor(muted);
        prefix.setTextSize(16);
        prefix.setTypeface(Typeface.DEFAULT_BOLD);
        monthlyBox.addView(prefix);

        etMonthly = new EditText(this);
        etMonthly.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etMonthly.setHint("0");
        etMonthly.setHintTextColor(muted);
        etMonthly.setTextColor(text);
        etMonthly.setTextSize(24);
        etMonthly.setTypeface(Typeface.DEFAULT_BOLD);
        etMonthly.setSingleLine(true);
        etMonthly.setBackgroundColor(0x00000000);
        etMonthly.setPadding(ThemeHelper.dp(this, 8), ThemeHelper.dp(this, 2), 0, ThemeHelper.dp(this, 2));
        if (monthlyBudget > 0L) {
            String plain = Format.amountPlain(monthlyBudget);
            etMonthly.setText(plain);
            etMonthly.setSelection(plain.length());
        }
        etMonthly.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                long parsed = Format.parsePaisa(s.toString());
                monthlyBudget = Math.max(0L, parsed);
                if (monthlyBudget > 0L) {
                    monthlyBox.setBackground(ThemeHelper.box(SplitBudgetActivity.this, bg, border, 10));
                }
                updateTotals();
            }
        });
        monthlyBox.addView(etMonthly, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams mBoxLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mBoxLp.setMargins(0, ThemeHelper.dp(this, 8), 0, ThemeHelper.dp(this, 14));
        budgetCard.addView(monthlyBox, mBoxLp);

        budgetCard.addView(UiKit.hairline(this, border));

        LinearLayout allocRow = new LinearLayout(this);
        allocRow.setOrientation(LinearLayout.HORIZONTAL);
        allocRow.setGravity(Gravity.CENTER_VERTICAL);
        allocRow.setPadding(0, ThemeHelper.dp(this, 12), 0, 0);

        tvAllocated = new TextView(this);
        tvAllocated.setTextSize(13.5f);
        tvAllocated.setTypeface(Typeface.DEFAULT_BOLD);
        allocRow.addView(tvAllocated, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        tvRemaining = new TextView(this);
        tvRemaining.setTextSize(12.5f);
        tvRemaining.setTypeface(Typeface.DEFAULT_BOLD);
        allocRow.addView(tvRemaining);
        budgetCard.addView(allocRow);

        // Flat square-ended allocation rule
        LinearLayout track = new LinearLayout(this);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackgroundColor(chipBg);
        barFill = new View(this);
        track.addView(barFill, new LinearLayout.LayoutParams(0, ThemeHelper.dp(this, 4), 0f));
        barSpace = new View(this);
        track.addView(barSpace, new LinearLayout.LayoutParams(0, ThemeHelper.dp(this, 4), 1f));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 4));
        barLp.setMargins(0, ThemeHelper.dp(this, 10), 0, ThemeHelper.dp(this, 10));
        budgetCard.addView(track, barLp);

        TextView note = new TextView(this);
        note.setText("Weekly and daily allowances calculate automatically. Recommended splits 50% Needs, 30% Wants, 20% Savings.");
        note.setTextColor(muted);
        note.setTextSize(12);
        budgetCard.addView(note);

        body.addView(budgetCard, UiKit.cardMargin(this, 12));

        // Action row: + Add category | Recommended
        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);

        Button btnAdd = UiKit.flatBtn(this, "+ Add category", chipBg, text, border, 13, 10);
        btnAdd.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showCategorySheet();
            }
        });
        LinearLayout.LayoutParams a1 = new LinearLayout.LayoutParams(0, ThemeHelper.dp(this, 44), 1f);
        a1.setMargins(0, 0, ThemeHelper.dp(this, 6), 0);
        actRow.addView(btnAdd, a1);

        Button btnRec = UiKit.flatBtn(this, "Recommended", surface, text, border, 13, 10);
        btnRec.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                applyRecommended();
            }
        });
        LinearLayout.LayoutParams a2 = new LinearLayout.LayoutParams(0, ThemeHelper.dp(this, 44), 1f);
        a2.setMargins(ThemeHelper.dp(this, 6), 0, 0, 0);
        actRow.addView(btnRec, a2);

        body.addView(actRow, UiKit.cardMargin(this, 12));

        // Card 2: Category splits
        listCard = UiKit.card(this, surface, border);
        listCard.setPadding(pad, ThemeHelper.dp(this, 4), pad, ThemeHelper.dp(this, 4));
        body.addView(listCard);

        emptyHint = new TextView(this);
        emptyHint.setText("Category splits are optional.\nTap + Add category to divide your monthly limit.");
        emptyHint.setTextColor(muted);
        emptyHint.setTextSize(13);
        emptyHint.setGravity(Gravity.CENTER);
        emptyHint.setPadding(ThemeHelper.dp(this, 24), ThemeHelper.dp(this, 28),
                ThemeHelper.dp(this, 24), ThemeHelper.dp(this, 28));
        body.addView(emptyHint);

        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Pinned Save footer
        LinearLayout footer = new LinearLayout(this);
        footer.setPadding(pad, ThemeHelper.dp(this, 8), pad, ThemeHelper.dp(this, 14));
        Button btnSave = UiKit.flatBtn(this, getString(R.string.save), accent, onAccent, 0, 15, 10);
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save();
            }
        });
        footer.addView(btnSave, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 48)));
        root.addView(footer);

        setContentView(root);
    }

    private void rebuildRows() {
        int bg = ThemeHelper.color(this, R.attr.khataBg);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);

        listCard.removeAllViews();
        if (selected.isEmpty()) {
            listCard.setVisibility(View.GONE);
            emptyHint.setVisibility(View.VISIBLE);
            updateTotals();
            return;
        }
        listCard.setVisibility(View.VISIBLE);
        emptyHint.setVisibility(View.GONE);

        for (int i = 0; i < selected.size(); i++) {
            final SplitItem item = selected.get(i);
            if (i > 0) listCard.addView(UiKit.hairline(this, border));

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, ThemeHelper.dp(this, 11), 0, ThemeHelper.dp(this, 11));

            TextView name = new TextView(this);
            name.setText(item.category.name);
            name.setTextColor(text);
            name.setTextSize(14.5f);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            row.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout amtBox = new LinearLayout(this);
            amtBox.setOrientation(LinearLayout.HORIZONTAL);
            amtBox.setGravity(Gravity.CENTER_VERTICAL);
            amtBox.setBackground(ThemeHelper.box(this, bg, border, 8));
            amtBox.setPadding(ThemeHelper.dp(this, 10), ThemeHelper.dp(this, 6),
                    ThemeHelper.dp(this, 10), ThemeHelper.dp(this, 6));

            TextView prefix = new TextView(this);
            prefix.setText(Format.CURRENCY_SYMBOL);
            prefix.setTextColor(muted);
            prefix.setTextSize(12);
            amtBox.addView(prefix);

            final EditText et = new EditText(this);
            et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            et.setHint("0");
            et.setHintTextColor(muted);
            et.setTextColor(text);
            et.setTextSize(14);
            et.setTypeface(Typeface.DEFAULT_BOLD);
            et.setGravity(Gravity.END);
            et.setSingleLine(true);
            et.setBackgroundColor(0x00000000);
            et.setPadding(ThemeHelper.dp(this, 4), ThemeHelper.dp(this, 2), 0, ThemeHelper.dp(this, 2));
            if (item.amountPaisa > 0L) {
                et.setText(Format.amountPlain(item.amountPaisa));
            }
            et.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {}

                @Override
                public void afterTextChanged(Editable s) {
                    long parsed = Format.parsePaisa(s.toString());
                    item.amountPaisa = Math.max(0L, parsed);
                    updateTotals();
                }
            });
            amtBox.addView(et, new LinearLayout.LayoutParams(
                    ThemeHelper.dp(this, 88), LinearLayout.LayoutParams.WRAP_CONTENT));
            row.addView(amtBox);

            TextView remove = new TextView(this);
            remove.setText("×");
            remove.setTextColor(muted);
            remove.setTextSize(20);
            remove.setGravity(Gravity.CENTER);
            remove.setPadding(ThemeHelper.dp(this, 12), ThemeHelper.dp(this, 4),
                    ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 4));
            Motion.pressScale(remove);
            remove.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selected.remove(item);
                    rebuildRows();
                }
            });
            row.addView(remove);

            listCard.addView(row);
        }
        updateTotals();
    }

    private void updateTotals() {
        int text = ThemeHelper.color(this, R.attr.khataText);
        int incomeColor = ThemeHelper.color(this, R.attr.khataIncome);
        int expenseColor = ThemeHelper.color(this, R.attr.khataExpense);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);

        long sum = 0L;
        for (SplitItem item : selected) {
            if (item.amountPaisa > 0L) sum += item.amountPaisa;
        }
        tvAllocated.setText("Allocated " + Format.npr(sum));

        if (monthlyBudget <= 0L) {
            tvAllocated.setTextColor(muted);
            tvRemaining.setText(sum > 0L ? "Set monthly limit" : "Not split");
            tvRemaining.setTextColor(muted);
            setBar(0f, incomeColor);
            return;
        }

        long diff = monthlyBudget - sum;
        boolean over = diff < 0L;
        tvAllocated.setTextColor(over ? expenseColor : (diff == 0L && sum > 0L ? incomeColor : text));
        if (over) {
            tvRemaining.setText("Over " + Format.npr(-diff));
            tvRemaining.setTextColor(expenseColor);
        } else if (diff == 0L && sum > 0L) {
            tvRemaining.setText("Balanced");
            tvRemaining.setTextColor(incomeColor);
        } else {
            tvRemaining.setText(Format.npr(diff) + " left");
            tvRemaining.setTextColor(muted);
        }
        setBar(Math.min(1f, Math.max(0f, sum / (float) monthlyBudget)), over ? expenseColor : incomeColor);
    }

    private void setBar(float ratio, int color) {
        LinearLayout.LayoutParams fLp = (LinearLayout.LayoutParams) barFill.getLayoutParams();
        fLp.weight = ratio;
        barFill.setLayoutParams(fLp);
        barFill.setBackgroundColor(color);
        LinearLayout.LayoutParams sLp = (LinearLayout.LayoutParams) barSpace.getLayoutParams();
        sLp.weight = Math.max(0f, 1f - ratio);
        barSpace.setLayoutParams(sLp);
    }

    private void applyRecommended() {
        if (monthlyBudget <= 0L) {
            highlightMonthlyError();
            Toast.makeText(this, "Enter a monthly budget first", Toast.LENGTH_SHORT).show();
            return;
        }
        if (selected.isEmpty()) {
            Toast.makeText(this, "Add at least one category first", Toast.LENGTH_SHORT).show();
            return;
        }
        List<SplitItem> needs = new ArrayList<>();
        List<SplitItem> wants = new ArrayList<>();
        List<SplitItem> savings = new ArrayList<>();
        for (SplitItem item : selected) {
            String b = CategoryBuckets.normalizeBucket(item.category.bucket, item.category.name);
            if (Models.BUCKET_NEEDS.equals(b)) needs.add(item);
            else if (Models.BUCKET_SAVINGS.equals(b)) savings.add(item);
            else wants.add(item);
        }
        int wNeeds = needs.isEmpty() ? 0 : 50;
        int wWants = wants.isEmpty() ? 0 : 30;
        int wSavings = savings.isEmpty() ? 0 : 20;
        int totalW = wNeeds + wWants + wSavings;
        if (totalW == 0) return;

        long nTotal = wNeeds > 0 ? (monthlyBudget * wNeeds) / totalW : 0L;
        long waTotal = wWants > 0 ? (monthlyBudget * wWants) / totalW : 0L;
        long sTotal = wSavings > 0 ? (monthlyBudget * wSavings) / totalW : 0L;
        long rem = monthlyBudget - nTotal - waTotal - sTotal;
        if (wNeeds > 0) nTotal += rem;
        else if (wWants > 0) waTotal += rem;
        else sTotal += rem;

        spread(nTotal, needs);
        spread(waTotal, wants);
        spread(sTotal, savings);
        rebuildRows();
    }

    private void spread(long total, List<SplitItem> items) {
        if (items.isEmpty() || total <= 0L) return;
        long each = total / items.size();
        long rem = total - each * items.size();
        for (int i = 0; i < items.size(); i++) {
            items.get(i).amountPaisa = i == 0 ? each + rem : each;
        }
    }

    private void confirmRemove() {
        dismissSheet();
        activeSheet = UiKit.showConfirmSheet(
                this,
                "Remove budget?",
                "This clears your monthly limit and all category splits.",
                "Remove",
                true,
                new Runnable() {
                    @Override
                    public void run() {
                        Prefs.setBudgetConfig(SplitBudgetActivity.this, 0L, "{}");
                        SyncManager.syncAsync(SplitBudgetActivity.this, null);
                        finish();
                    }
                });
    }

    private void showCategorySheet() {
        dismissSheet();
        int surface = ThemeHelper.color(this, R.attr.khataSurface);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int pad = ThemeHelper.dp(this, 20);

        List<Category> all = KhataDb.get(this).getCategories(Models.TYPE_EXPENSE);
        final List<Category> available = new ArrayList<>();
        for (Category c : all) {
            boolean already = false;
            for (SplitItem s : selected) {
                if (s.category.id.equals(c.id)) {
                    already = true;
                    break;
                }
            }
            if (!already) available.add(c);
        }

        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        activeSheet = dialog;

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(ThemeHelper.box(this, surface, border, 16));
        sheet.setPadding(pad, ThemeHelper.dp(this, 20), pad, ThemeHelper.dp(this, 16));

        TextView title = new TextView(this);
        title.setText("Add category");
        title.setTextColor(text);
        title.setTextSize(17);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, 0, 0, ThemeHelper.dp(this, 10));
        sheet.addView(title);

        ScrollView sc = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        TextView newRow = sheetRow("+ New custom category", text, true);
        newRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissSheet();
                showNewCategorySheet();
            }
        });
        list.addView(newRow);

        for (final Category c : available) {
            list.addView(UiKit.hairline(this, border));
            TextView r = sheetRow(c.name, text, false);
            r.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selected.add(new SplitItem(c, 0L));
                    dismissSheet();
                    rebuildRows();
                }
            });
            list.addView(r);
        }

        if (available.isEmpty()) {
            TextView done = new TextView(this);
            done.setText("All existing categories are already added.");
            done.setTextColor(muted);
            done.setTextSize(12.5f);
            done.setPadding(0, ThemeHelper.dp(this, 10), 0, ThemeHelper.dp(this, 6));
            list.addView(done);
        }

        sc.addView(list);
        int maxH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.45f);
        sheet.addView(sc, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                maxH < 420 ? LinearLayout.LayoutParams.WRAP_CONTENT : Math.min(maxH, ThemeHelper.dp(this, 360))));

        UiKit.attachBottomSheet(this, dialog, sheet);
    }

    private void showNewCategorySheet() {
        dismissSheet();
        int bg = ThemeHelper.color(this, R.attr.khataBg);
        int surface = ThemeHelper.color(this, R.attr.khataSurface);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int accent = ThemeHelper.color(this, R.attr.khataAccent);
        int onAccent = ThemeHelper.color(this, R.attr.khataOnAccent);
        int pad = ThemeHelper.dp(this, 20);

        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        activeSheet = dialog;

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(ThemeHelper.box(this, surface, border, 16));
        sheet.setPadding(pad, ThemeHelper.dp(this, 20), pad, ThemeHelper.dp(this, 18));

        TextView title = new TextView(this);
        title.setText("New custom category");
        title.setTextColor(text);
        title.setTextSize(17);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, 0, 0, ThemeHelper.dp(this, 12));
        sheet.addView(title);

        final String[] pickedIcon = {CategoryIcons.guessIcon("", Models.TYPE_EXPENSE)};
        final boolean[] manualPick = {false};

        final android.widget.FrameLayout previewWrap = new android.widget.FrameLayout(this);
        previewWrap.addView(UiKit.categoryBadge(this, pickedIcon[0], 42));

        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams pwLp = new LinearLayout.LayoutParams(
                ThemeHelper.dp(this, 42), ThemeHelper.dp(this, 42));
        pwLp.setMargins(0, 0, ThemeHelper.dp(this, 10), 0);
        nameRow.addView(previewWrap, pwLp);

        final EditText input = new EditText(this);
        input.setHint("e.g. Kirana, Gym, SIP");
        input.setHintTextColor(muted);
        input.setTextColor(text);
        input.setTextSize(15);
        input.setSingleLine(true);
        input.setBackground(ThemeHelper.box(this, bg, border, 10));
        input.setPadding(ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 12),
                ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 12));
        nameRow.addView(input, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        sheet.addView(nameRow);

        final android.widget.FrameLayout gridHolder = new android.widget.FrameLayout(this);
        LinearLayout.LayoutParams ghLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Math.min(ThemeHelper.dp(this, 220), Math.round(getResources().getDisplayMetrics().heightPixels * 0.32f)));
        ghLp.setMargins(0, ThemeHelper.dp(this, 12), 0, ThemeHelper.dp(this, 12));

        final Runnable[] refreshGrid = new Runnable[1];
        refreshGrid[0] = new Runnable() {
            @Override
            public void run() {
                previewWrap.removeAllViews();
                previewWrap.addView(UiKit.categoryBadge(SplitBudgetActivity.this, pickedIcon[0], 42));
                gridHolder.removeAllViews();
                gridHolder.addView(UiKit.buildIconGrid(SplitBudgetActivity.this, pickedIcon[0],
                        new UiKit.OnIconPickedListener() {
                            @Override
                            public void onPicked(String iconKey) {
                                manualPick[0] = true;
                                pickedIcon[0] = iconKey;
                                refreshGrid[0].run();
                            }
                        }));
            }
        };
        refreshGrid[0].run();
        sheet.addView(gridHolder, ghLp);

        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (manualPick[0]) return;
                String guessed = CategoryIcons.guessIcon(s.toString(), Models.TYPE_EXPENSE);
                if (!guessed.equals(pickedIcon[0])) {
                    pickedIcon[0] = guessed;
                    refreshGrid[0].run();
                }
            }
        });

        Button btnCreate = UiKit.flatBtn(this, "Add", accent, onAccent, 0, 14, 10);
        btnCreate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String name = input.getText().toString().trim();
                if (name.isEmpty()) return;
                Category created = KhataDb.get(SplitBudgetActivity.this).addCategory(name, Models.TYPE_EXPENSE, pickedIcon[0]);
                if (created != null) {
                    SyncManager.syncAsync(SplitBudgetActivity.this, null);
                    selected.add(new SplitItem(created, 0L));
                    dismissSheet();
                    rebuildRows();
                }
            }
        });
        sheet.addView(btnCreate, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 46)));

        UiKit.attachBottomSheet(this, dialog, sheet);
    }

    private TextView sheetRow(String label, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(color);
        tv.setTextSize(15);
        tv.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        tv.setPadding(0, ThemeHelper.dp(this, 13), 0, ThemeHelper.dp(this, 13));
        Motion.pressScale(tv);
        return tv;
    }

    private void highlightMonthlyError() {
        int bg = ThemeHelper.color(this, R.attr.khataBg);
        int expenseColor = ThemeHelper.color(this, R.attr.khataExpense);
        monthlyBox.setBackground(ThemeHelper.box(this, bg, expenseColor, 10));
        etMonthly.requestFocus();
    }

    private void dismissSheet() {
        if (activeSheet != null) {
            if (activeSheet.isShowing()) activeSheet.dismiss();
            activeSheet = null;
        }
    }

    private void save() {
        if (monthlyBudget <= 0L) {
            highlightMonthlyError();
            Toast.makeText(this, "Enter a monthly budget amount", Toast.LENGTH_SHORT).show();
            return;
        }
        JSONObject json = new JSONObject();
        long sum = 0L;
        try {
            for (SplitItem item : selected) {
                if (item.amountPaisa > 0L) {
                    json.put(item.category.id, item.amountPaisa);
                    sum += item.amountPaisa;
                }
            }
        } catch (Exception ignored) {}
        if (sum > monthlyBudget) {
            Toast.makeText(this, "Total exceeds monthly budget by " + Format.npr(sum - monthlyBudget),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        Prefs.setBudgetConfig(this, monthlyBudget, json.toString());
        SyncManager.syncAsync(this, null);
        finish();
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
}
