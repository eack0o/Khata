package com.khata.expensetracker.ui;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.DatePicker;
import android.widget.EditText;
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
import com.khata.expensetracker.data.Models.Loan;
import com.khata.expensetracker.sync.SyncManager;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** Separate Loans ledger (Lent / Borrowed) so loans never distort Income, Expense, or Budgets. */
public final class LoansActivity extends Activity {
    private String appliedTheme;
    private String direction = Models.DIRECTION_LENT;

    private TextView tvOwedToYou;
    private TextView tvYouOwe;
    private Motion.SegmentedBar segBar;
    private LinearLayout listContainer;
    private Dialog activeSheet;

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

    @Override
    protected void onDestroy() {
        dismissSheet();
        super.onDestroy();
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

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(bg);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);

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
        title.setText("Loans");
        title.setTextColor(text);
        title.setTextSize(19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        topBar.addView(title);
        column.addView(topBar);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, ThemeHelper.dp(this, 6), pad, ThemeHelper.dp(this, 96));

        // 2-column summary card (open loans only)
        LinearLayout sumCard = new LinearLayout(this);
        sumCard.setOrientation(LinearLayout.HORIZONTAL);
        sumCard.setGravity(Gravity.CENTER_VERTICAL);
        sumCard.setBackground(ThemeHelper.box(this, surface, border, 12));
        sumCard.setPadding(ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 14),
                ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 14));

        tvOwedToYou = addStatCol(sumCard, "Owed to you", muted, incomeColor);
        View vDiv = new View(this);
        vDiv.setBackgroundColor(border);
        LinearLayout.LayoutParams vdLp = new LinearLayout.LayoutParams(
                ThemeHelper.dp(this, 1), ThemeHelper.dp(this, 32));
        vdLp.setMargins(ThemeHelper.dp(this, 10), 0, ThemeHelper.dp(this, 12), 0);
        sumCard.addView(vDiv, vdLp);
        tvYouOwe = addStatCol(sumCard, "You owe", muted, expenseColor);
        body.addView(sumCard, UiKit.cardMargin(this, 12));

        // Lent | Borrowed switcher
        segBar = new Motion.SegmentedBar(
                this,
                new String[]{"Lent", "Borrowed"},
                0,
                chipBg, 0, 8, accent, 6, 3, onAccent, muted, 13.5f);
        segBar.setOnSelectListener(new Motion.SegmentedBar.OnSelectListener() {
            @Override
            public void onSelect(int index, View itemView) {
                direction = index == 0 ? Models.DIRECTION_LENT : Models.DIRECTION_BORROWED;
                render();
            }
        });
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 42));
        sLp.setMargins(0, 0, 0, ThemeHelper.dp(this, 14));
        body.addView(segBar, sLp);

        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        body.addView(listContainer);

        scroll.addView(body);
        column.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(column, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Flat + button matching MainActivity
        ImageButton fab = new ImageButton(this);
        fab.setImageResource(R.drawable.ic_add);
        fab.setColorFilter(onAccent);
        fab.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        fab.setBackground(ThemeHelper.box(this, accent, 0, 28));
        fab.setContentDescription("Add loan");
        Motion.pressScale(fab);
        fab.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showLoanEditor(null);
            }
        });
        FrameLayout.LayoutParams fabLp = new FrameLayout.LayoutParams(
                ThemeHelper.dp(this, 56), ThemeHelper.dp(this, 56));
        fabLp.gravity = Gravity.BOTTOM | Gravity.END;
        fabLp.setMargins(0, 0, ThemeHelper.dp(this, 20), ThemeHelper.dp(this, 20));
        root.addView(fab, fabLp);

        setContentView(root);
    }

    private TextView addStatCol(LinearLayout parent, String label, int labelColor, int valueColor) {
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
        val.setTextSize(17);
        val.setTypeface(Typeface.DEFAULT_BOLD);
        val.setPadding(0, ThemeHelper.dp(this, 3), 0, 0);
        val.setSingleLine(true);
        col.addView(val);
        parent.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return val;
    }

    private void render() {
        KhataDb db = KhataDb.get(this);
        tvOwedToYou.setText(Format.npr(db.getOpenLoanTotal(Models.DIRECTION_LENT)));
        tvYouOwe.setText(Format.npr(db.getOpenLoanTotal(Models.DIRECTION_BORROWED)));
        segBar.select(Models.DIRECTION_LENT.equals(direction) ? 0 : 1, true, false);

        listContainer.removeAllViews();
        int surface = ThemeHelper.color(this, R.attr.khataSurface);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int incomeColor = ThemeHelper.color(this, R.attr.khataIncome);
        int expenseColor = ThemeHelper.color(this, R.attr.khataExpense);

        List<Loan> all = db.getLoans(direction);
        List<Loan> open = new ArrayList<>();
        List<Loan> settled = new ArrayList<>();
        for (Loan l : all) {
            if (l.settledAtMs == null) open.add(l);
            else settled.add(l);
        }

        if (all.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(Models.DIRECTION_LENT.equals(direction)
                    ? "No lent records yet.\nTap + to track money someone owes you."
                    : "No borrowed records yet.\nTap + to track money you owe someone.");
            empty.setTextColor(muted);
            empty.setTextSize(13.5f);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(ThemeHelper.dp(this, 24), ThemeHelper.dp(this, 44),
                    ThemeHelper.dp(this, 24), ThemeHelper.dp(this, 24));
            listContainer.addView(empty);
            return;
        }

        int amtColor = Models.DIRECTION_LENT.equals(direction) ? incomeColor : expenseColor;

        if (!open.isEmpty()) {
            LinearLayout card = UiKit.card(this, surface, border);
            card.setPadding(ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 4),
                    ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 4));
            for (int i = 0; i < open.size(); i++) {
                if (i > 0) card.addView(UiKit.hairline(this, border));
                card.addView(loanRow(open.get(i), text, muted, amtColor, false));
            }
            listContainer.addView(card, UiKit.cardMargin(this, 14));
        }

        if (!settled.isEmpty()) {
            TextView hdr = new TextView(this);
            hdr.setText("SETTLED");
            hdr.setTextColor(muted);
            hdr.setTextSize(11);
            hdr.setTypeface(Typeface.DEFAULT_BOLD);
            hdr.setPadding(ThemeHelper.dp(this, 4), ThemeHelper.dp(this, 4), 0, ThemeHelper.dp(this, 6));
            listContainer.addView(hdr);

            LinearLayout card = UiKit.card(this, surface, border);
            card.setPadding(ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 4),
                    ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 4));
            for (int i = 0; i < settled.size(); i++) {
                if (i > 0) card.addView(UiKit.hairline(this, border));
                card.addView(loanRow(settled.get(i), muted, muted, muted, true));
            }
            listContainer.addView(card);
        }
    }

    private View loanRow(final Loan loan, int titleColor, int muted, int amtColor, boolean isSettled) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, ThemeHelper.dp(this, 13), 0, ThemeHelper.dp(this, 13));
        Motion.pressScale(row);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showLoanActions(loan);
            }
        });

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        TextView nameTv = new TextView(this);
        nameTv.setText(loan.person);
        nameTv.setTextColor(titleColor);
        nameTv.setTextSize(15);
        nameTv.setTypeface(Typeface.DEFAULT_BOLD);
        if (isSettled) nameTv.setPaintFlags(nameTv.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        left.addView(nameTv);

        String sub = Format.dayHeader(this, loan.dateMs);
        if (!Format.isEmpty(loan.note)) {
            sub = loan.note + " · " + sub;
        }
        TextView subTv = new TextView(this);
        subTv.setText(sub);
        subTv.setTextColor(muted);
        subTv.setTextSize(12);
        subTv.setSingleLine(true);
        subTv.setPadding(0, ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 10), 0);
        left.addView(subTv);
        row.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView amtTv = new TextView(this);
        amtTv.setText(Format.npr(loan.amountPaisa));
        amtTv.setTextColor(amtColor);
        amtTv.setTextSize(15);
        amtTv.setTypeface(Typeface.DEFAULT_BOLD);
        if (isSettled) amtTv.setPaintFlags(amtTv.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        row.addView(amtTv);

        return row;
    }

    private void showLoanActions(final Loan loan) {
        dismissSheet();
        int surface = ThemeHelper.color(this, R.attr.khataSurface);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int incomeColor = ThemeHelper.color(this, R.attr.khataIncome);
        int expenseColor = ThemeHelper.color(this, R.attr.khataExpense);
        int pad = ThemeHelper.dp(this, 20);

        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        activeSheet = dialog;

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(ThemeHelper.box(this, surface, border, 16));
        sheet.setPadding(pad, ThemeHelper.dp(this, 18), pad, ThemeHelper.dp(this, 14));

        TextView hdr = new TextView(this);
        hdr.setText(loan.person + " · " + Format.npr(loan.amountPaisa));
        hdr.setTextColor(text);
        hdr.setTextSize(16.5f);
        hdr.setTypeface(Typeface.DEFAULT_BOLD);
        sheet.addView(hdr);

        if (!Format.isEmpty(loan.note)) {
            TextView n = new TextView(this);
            n.setText(loan.note);
            n.setTextColor(muted);
            n.setTextSize(12.5f);
            n.setPadding(0, ThemeHelper.dp(this, 2), 0, ThemeHelper.dp(this, 6));
            sheet.addView(n);
        }

        final boolean settled = loan.settledAtMs != null;
        TextView actSettle = sheetOption(settled ? "Mark as unpaid" : "Mark as settled", settled ? text : incomeColor);
        actSettle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissSheet();
                KhataDb.get(LoansActivity.this).setLoanSettled(loan.id, !settled);
                SyncManager.syncAsync(LoansActivity.this, null);
                render();
            }
        });
        sheet.addView(actSettle);
        sheet.addView(UiKit.hairline(this, border));

        TextView actEdit = sheetOption("Edit", text);
        actEdit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissSheet();
                showLoanEditor(loan);
            }
        });
        sheet.addView(actEdit);
        sheet.addView(UiKit.hairline(this, border));

        TextView actDel = sheetOption("Delete", expenseColor);
        actDel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissSheet();
                activeSheet = UiKit.showConfirmSheet(
                        LoansActivity.this,
                        "Delete loan record?",
                        "This removes the record for " + loan.person + ".",
                        "Delete",
                        true,
                        new Runnable() {
                            @Override
                            public void run() {
                                KhataDb.get(LoansActivity.this).deleteLoan(loan.id);
                                SyncManager.syncAsync(LoansActivity.this, null);
                                render();
                            }
                        });
            }
        });
        sheet.addView(actDel);

        UiKit.attachBottomSheet(this, dialog, sheet);
    }

    private void showLoanEditor(final Loan existing) {
        dismissSheet();
        int bg = ThemeHelper.color(this, R.attr.khataBg);
        int surface = ThemeHelper.color(this, R.attr.khataSurface);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int accent = ThemeHelper.color(this, R.attr.khataAccent);
        int onAccent = ThemeHelper.color(this, R.attr.khataOnAccent);
        int chipBg = ThemeHelper.color(this, R.attr.khataChipBg);
        int pad = ThemeHelper.dp(this, 20);

        final String[] selDir = {existing == null ? direction : existing.direction};
        final long[] selDate = {existing == null ? System.currentTimeMillis() : existing.dateMs};

        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        activeSheet = dialog;

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(ThemeHelper.box(this, surface, border, 16));
        sheet.setPadding(pad, ThemeHelper.dp(this, 20), pad, ThemeHelper.dp(this, 18));

        TextView title = new TextView(this);
        title.setText(existing == null ? "Add loan" : "Edit loan");
        title.setTextColor(text);
        title.setTextSize(17);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, 0, 0, ThemeHelper.dp(this, 12));
        sheet.addView(title);

        Motion.SegmentedBar dirSeg = new Motion.SegmentedBar(
                this,
                new String[]{"Lent", "Borrowed"},
                Models.DIRECTION_LENT.equals(selDir[0]) ? 0 : 1,
                chipBg, 0, 8, accent, 6, 3, onAccent, muted, 13);
        dirSeg.setOnSelectListener(new Motion.SegmentedBar.OnSelectListener() {
            @Override
            public void onSelect(int index, View itemView) {
                selDir[0] = index == 0 ? Models.DIRECTION_LENT : Models.DIRECTION_BORROWED;
            }
        });
        LinearLayout.LayoutParams dsLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 42));
        dsLp.setMargins(0, 0, 0, ThemeHelper.dp(this, 12));
        sheet.addView(dirSeg, dsLp);

        final EditText etPerson = input("Person name", bg, border, text, muted, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        if (existing != null) etPerson.setText(existing.person);
        sheet.addView(etPerson, fieldMargin(10));

        final EditText etAmount = input("Amount in " + Format.CURRENCY_CODE, bg, border, text, muted,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (existing != null) etAmount.setText(Format.amountPlain(existing.amountPaisa));
        sheet.addView(etAmount, fieldMargin(10));

        final EditText etNote = input("Note (optional)", bg, border, text, muted, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        if (existing != null && !Format.isEmpty(existing.note)) etNote.setText(existing.note);
        sheet.addView(etNote, fieldMargin(10));

        final TextView tvDate = new TextView(this);
        tvDate.setText(Format.dayHeader(this, selDate[0]));
        tvDate.setTextColor(text);
        tvDate.setTextSize(14);
        tvDate.setBackground(ThemeHelper.box(this, bg, border, 10));
        tvDate.setPadding(ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 12),
                ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 12));
        Motion.pressScale(tvDate);
        tvDate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Calendar cal = Calendar.getInstance();
                cal.setTimeInMillis(selDate[0]);
                DatePickerDialog dp = new DatePickerDialog(LoansActivity.this, new DatePickerDialog.OnDateSetListener() {
                    @Override
                    public void onDateSet(DatePicker view, int y, int m, int d) {
                        Calendar c = Calendar.getInstance();
                        c.set(y, m, d, 12, 0, 0);
                        c.set(Calendar.MILLISECOND, 0);
                        if (Format.isFutureDay(c.getTimeInMillis())) return;
                        selDate[0] = c.getTimeInMillis();
                        tvDate.setText(Format.dayHeader(LoansActivity.this, selDate[0]));
                    }
                }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH));
                dp.getDatePicker().setMaxDate(System.currentTimeMillis());
                dp.show();
            }
        });
        sheet.addView(tvDate, fieldMargin(16));

        Button btnSave = UiKit.flatBtn(this, getString(R.string.save), accent, onAccent, 0, 14.5f, 10);
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String person = etPerson.getText().toString().trim();
                long paisa = Format.parsePaisa(etAmount.getText().toString());
                if (person.isEmpty()) {
                    Toast.makeText(LoansActivity.this, "Enter a person's name", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (paisa <= 0L) {
                    Toast.makeText(LoansActivity.this, "Enter a valid amount", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (Format.isFutureDay(selDate[0])) {
                    Toast.makeText(LoansActivity.this, "Future dates are not allowed", Toast.LENGTH_SHORT).show();
                    return;
                }
                Loan l = existing == null ? new Loan() : existing;
                l.direction = selDir[0];
                l.person = person;
                l.amountPaisa = paisa;
                l.dateMs = selDate[0];
                l.note = etNote.getText().toString().trim();
                KhataDb.get(LoansActivity.this).saveLoan(l);
                direction = l.direction;
                SyncManager.syncAsync(LoansActivity.this, null);
                dismissSheet();
                render();
            }
        });
        sheet.addView(btnSave, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 48)));

        UiKit.attachBottomSheet(this, dialog, sheet);
    }

    private EditText input(String hint, int bg, int border, int text, int muted, int inputType) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(muted);
        et.setTextColor(text);
        et.setTextSize(14.5f);
        et.setInputType(inputType);
        et.setSingleLine(true);
        et.setBackground(ThemeHelper.box(this, bg, border, 10));
        et.setPadding(ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 11),
                ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 11));
        return et;
    }

    private LinearLayout.LayoutParams fieldMargin(int bottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, ThemeHelper.dp(this, bottomDp));
        return lp;
    }

    private TextView sheetOption(String label, int color) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(color);
        tv.setTextSize(15);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(0, ThemeHelper.dp(this, 13), 0, ThemeHelper.dp(this, 13));
        Motion.pressScale(tv);
        return tv;
    }

    private void dismissSheet() {
        if (activeSheet != null) {
            if (activeSheet.isShowing()) activeSheet.dismiss();
            activeSheet = null;
        }
    }
}
