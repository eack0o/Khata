package com.khata.expensetracker.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.khata.expensetracker.R;
import com.khata.expensetracker.data.CategoryIcons;
import com.khata.expensetracker.data.Format;
import com.khata.expensetracker.data.KhataDb;
import com.khata.expensetracker.data.Models;
import com.khata.expensetracker.data.Models.Category;
import com.khata.expensetracker.data.Models.Entry;
import com.khata.expensetracker.data.PaymentProviders;
import com.khata.expensetracker.data.PaymentProviders.Provider;
import com.khata.expensetracker.pdf.PdfTextExtractor;
import com.khata.expensetracker.pdf.ReceiptParser;
import com.khata.expensetracker.pdf.ReceiptParser.ParsedReceipt;
import com.khata.expensetracker.pdf.TessOcr;
import com.khata.expensetracker.sync.SyncManager;

import java.io.InputStream;
import java.util.Calendar;
import java.util.List;

/** Unified Add / Edit / PDF-Share-Review entry screen. */
public final class EntryActivity extends Activity {
    public static final String EXTRA_ENTRY_ID = "entry_id";

    private String appliedTheme;
    private String editingId;
    private String source = Models.SOURCE_MANUAL;
    private String refNo;
    private long chargePaisa = 0L;
    private long loadedAmountPaisa = -1L;
    private String selectedType = Models.TYPE_EXPENSE;
    private String selectedCategoryId;
    private String selectedProviderId = PaymentProviders.CASH;
    private long selectedDateMs = System.currentTimeMillis();
    private boolean fromReceipt;

    private Motion.SegmentedBar typeSeg;
    private EditText etAmount;
    private LinearLayout chipContainer;
    private LinearLayout providerContainer;
    private TextView tvDate;
    private EditText etRemarks;
    private TextView bannerTv;
    private TextView dupWarningTv;
    private ImageView pdfPreview;
    private Bitmap previewBitmap;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        appliedTheme = ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);
        AppLock.applySecureFlag(this);

        Intent intent = getIntent();
        String action = intent == null ? null : intent.getAction();
        Uri sharedUri = extractSharedUri(intent, action);
        boolean isImage = sharedUri != null && isImageUri(intent, sharedUri);

        // Guard exported EntryActivity so external intents cannot load existing entry data while locked.
        if (sharedUri == null && !AppLock.isUnlocked(this)) {
            AppLock.requireUnlock(this);
            finish();
            return;
        }

        buildUi(sharedUri != null, intent != null && intent.hasExtra(EXTRA_ENTRY_ID));

        if (sharedUri != null) {
            fromReceipt = true;
            source = Models.SOURCE_PDF;
            if (isImage) {
                loadFromImage(sharedUri);
            } else {
                loadFromPdf(sharedUri);
            }
        } else if (intent != null && intent.hasExtra(EXTRA_ENTRY_ID)) {
            editingId = intent.getStringExtra(EXTRA_ENTRY_ID);
            loadExisting(editingId);
        } else {
            refreshTypeToggle();
            refreshCategories(null);
            refreshProviders();
            updateDateLabel();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!fromReceipt) {
            AppLock.onMainActivityStarted(this);
        }
    }

    @Override
    protected void onStop() {
        if (!fromReceipt) {
            AppLock.onMainActivityStopped(this);
        }
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!fromReceipt) {
            AppLock.applySecureFlag(this);
            AppLock.requireUnlock(this);
        }
    }

    @Override
    protected void onDestroy() {
        if (previewBitmap != null && !previewBitmap.isRecycled()) {
            previewBitmap.recycle();
            previewBitmap = null;
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (fromReceipt) {
            closeScreen();
            return;
        }
        super.onBackPressed();
    }

    private Uri extractSharedUri(Intent intent, String action) {
        if (intent == null || action == null) return null;
        if (Intent.ACTION_SEND.equals(action)) {
            Uri stream = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (stream != null) return stream;
            if (intent.getClipData() != null && intent.getClipData().getItemCount() > 0) {
                return intent.getClipData().getItemAt(0).getUri();
            }
            return null;
        }
        if (Intent.ACTION_VIEW.equals(action)) {
            return intent.getData();
        }
        return null;
    }

    private boolean isImageUri(Intent intent, Uri uri) {
        String type = intent == null ? null : intent.getType();
        if (type == null) type = getContentResolver().getType(uri);
        if (type != null && type.startsWith("image/")) return true;
        String s = uri.toString().toLowerCase();
        return s.endsWith(".png") || s.endsWith(".jpg") || s.endsWith(".jpeg") || s.endsWith(".webp");
    }

    private void buildUi(boolean isPdfMode, boolean isEditMode) {
        int bg = ThemeHelper.color(this, R.attr.khataBg);
        int surface = ThemeHelper.color(this, R.attr.khataSurface);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int accent = ThemeHelper.color(this, R.attr.khataAccent);
        int onAccent = ThemeHelper.color(this, R.attr.khataOnAccent);
        int expenseColor = ThemeHelper.color(this, R.attr.khataExpense);
        int dangerBg = ThemeHelper.color(this, R.attr.khataDangerBg);
        int pad = ThemeHelper.dp(this, 16);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);

        // Top bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(ThemeHelper.dp(this, 8), ThemeHelper.dp(this, 10), pad, ThemeHelper.dp(this, 8));

        ImageButton back = new ImageButton(this);
        back.setImageResource(R.drawable.ic_back);
        back.setColorFilter(text);
        back.setBackgroundColor(0x00000000);
        back.setLayoutParams(new LinearLayout.LayoutParams(ThemeHelper.dp(this, 44), ThemeHelper.dp(this, 44)));
        Motion.pressScale(back);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeScreen();
            }
        });
        topBar.addView(back);

        TextView title = new TextView(this);
        title.setText(isPdfMode ? "Review Receipt" : (isEditMode ? "Edit Entry" : "Add Entry"));
        title.setTextColor(text);
        title.setTextSize(19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(ThemeHelper.dp(this, 4), 0, 0, 0);
        topBar.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (isEditMode) {
            TextView del = new TextView(this);
            del.setText(R.string.delete);
            del.setTextColor(expenseColor);
            del.setTextSize(14);
            del.setTypeface(Typeface.DEFAULT_BOLD);
            del.setPadding(ThemeHelper.dp(this, 12), ThemeHelper.dp(this, 8), ThemeHelper.dp(this, 4), ThemeHelper.dp(this, 8));
            del.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    confirmDelete();
                }
            });
            topBar.addView(del);
        }
        root.addView(topBar);

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, ThemeHelper.dp(this, 4), pad, pad);

        // PDF status & duplicate banners
        bannerTv = new TextView(this);
        bannerTv.setTextColor(text);
        bannerTv.setTextSize(13);
        bannerTv.setPadding(ThemeHelper.dp(this, 12), ThemeHelper.dp(this, 10),
                ThemeHelper.dp(this, 12), ThemeHelper.dp(this, 10));
        bannerTv.setBackground(ThemeHelper.box(this, surface, border, 8));
        bannerTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams banLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        banLp.setMargins(0, 0, 0, ThemeHelper.dp(this, 10));
        body.addView(bannerTv, banLp);

        dupWarningTv = new TextView(this);
        dupWarningTv.setTextColor(expenseColor);
        dupWarningTv.setTextSize(13);
        dupWarningTv.setPadding(ThemeHelper.dp(this, 12), ThemeHelper.dp(this, 10),
                ThemeHelper.dp(this, 12), ThemeHelper.dp(this, 10));
        dupWarningTv.setBackground(ThemeHelper.box(this, dangerBg, expenseColor, 8));
        dupWarningTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams dupLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dupLp.setMargins(0, 0, 0, ThemeHelper.dp(this, 10));
        body.addView(dupWarningTv, dupLp);

        // Segmented Expense / Income toggle on top (Apple-style stretch & slide)
        typeSeg = new Motion.SegmentedBar(
                this,
                new String[]{getString(R.string.expense), getString(R.string.income)},
                Models.TYPE_EXPENSE.equals(selectedType) ? 0 : 1,
                surface, border, 10, accent, 8, 4, onAccent, muted, 14);
        typeSeg.setOnSelectListener(new Motion.SegmentedBar.OnSelectListener() {
            @Override
            public void onSelect(int index, View itemView) {
                selectedType = index == 0 ? Models.TYPE_EXPENSE : Models.TYPE_INCOME;
                refreshCategories(null);
            }
        });
        LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 50));
        segLp.setMargins(0, 0, 0, ThemeHelper.dp(this, 16));
        body.addView(typeSeg, segLp);

        // Amount input right under toggle
        TextView amtLabel = label("Amount (" + Format.CURRENCY_CODE + ")", muted);
        body.addView(amtLabel);

        LinearLayout amtRow = new LinearLayout(this);
        amtRow.setOrientation(LinearLayout.HORIZONTAL);
        amtRow.setGravity(Gravity.CENTER_VERTICAL);
        amtRow.setBackground(ThemeHelper.box(this, surface, border, 10));
        amtRow.setPadding(ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 6),
                ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 6));

        TextView prefix = new TextView(this);
        prefix.setText(Format.CURRENCY_SYMBOL);
        prefix.setTextColor(muted);
        prefix.setTextSize(22);
        prefix.setTypeface(Typeface.DEFAULT_BOLD);
        amtRow.addView(prefix);

        etAmount = new EditText(this);
        etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etAmount.setHint("0");
        etAmount.setHintTextColor(muted);
        etAmount.setTextColor(text);
        etAmount.setTextSize(28);
        etAmount.setTypeface(Typeface.DEFAULT_BOLD);
        etAmount.setBackgroundColor(0x00000000);
        etAmount.setSingleLine(true);
        etAmount.setPadding(ThemeHelper.dp(this, 10), ThemeHelper.dp(this, 8), 0, ThemeHelper.dp(this, 8));
        amtRow.addView(etAmount, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams amtLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        amtLp.setMargins(0, ThemeHelper.dp(this, 6), 0, ThemeHelper.dp(this, 18));
        body.addView(amtRow, amtLp);

        // Categories
        body.addView(label("Category", muted));
        chipContainer = new LinearLayout(this);
        chipContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        chipLp.setMargins(0, ThemeHelper.dp(this, 8), 0, ThemeHelper.dp(this, 18));
        body.addView(chipContainer, chipLp);

        // Payment service provider (with brand monogram logo badges)
        body.addView(label("Payment Method", muted));
        providerContainer = new LinearLayout(this);
        providerContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams provLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        provLp.setMargins(0, ThemeHelper.dp(this, 8), 0, ThemeHelper.dp(this, 18));
        body.addView(providerContainer, provLp);

        // Date
        body.addView(label("Date", muted));
        tvDate = new TextView(this);
        tvDate.setTextColor(text);
        tvDate.setTextSize(15);
        tvDate.setBackground(ThemeHelper.box(this, surface, border, 10));
        tvDate.setPadding(ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 12),
                ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 12));
        tvDate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickDate();
            }
        });
        LinearLayout.LayoutParams dateLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dateLp.setMargins(0, ThemeHelper.dp(this, 6), 0, ThemeHelper.dp(this, 18));
        body.addView(tvDate, dateLp);

        // Remarks at bottom
        body.addView(label("Remarks", muted));
        etRemarks = new EditText(this);
        etRemarks.setHint(R.string.remarks_hint);
        etRemarks.setHintTextColor(muted);
        etRemarks.setTextColor(text);
        etRemarks.setTextSize(15);
        etRemarks.setBackground(ThemeHelper.box(this, surface, border, 10));
        etRemarks.setPadding(ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 12),
                ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 12));
        LinearLayout.LayoutParams remLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        remLp.setMargins(0, ThemeHelper.dp(this, 6), 0, ThemeHelper.dp(this, 16));
        body.addView(etRemarks, remLp);

        // Fallback PDF thumbnail (only shown when PDF has no embedded text)
        pdfPreview = new ImageView(this);
        pdfPreview.setAdjustViewBounds(true);
        pdfPreview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pdfPreview.setBackground(ThemeHelper.box(this, surface, border, 8));
        pdfPreview.setVisibility(View.GONE);
        LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 240));
        prevLp.setMargins(0, 0, 0, ThemeHelper.dp(this, 12));
        body.addView(pdfPreview, prevLp);

        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Bottom OK button
        LinearLayout footer = new LinearLayout(this);
        footer.setPadding(pad, ThemeHelper.dp(this, 8), pad, ThemeHelper.dp(this, 14));
        Button btnSave = new Button(this);
        btnSave.setText(R.string.save);
        btnSave.setAllCaps(false);
        btnSave.setTextSize(16);
        btnSave.setTypeface(Typeface.DEFAULT_BOLD);
        btnSave.setTextColor(onAccent);
        btnSave.setBackground(ThemeHelper.box(this, accent, 0, 10));
        Motion.pressScale(btnSave);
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

    private TextView label(String text, int color) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(12);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private void refreshTypeToggle() {
        typeSeg.select(Models.TYPE_EXPENSE.equals(selectedType) ? 0 : 1, true, false);
    }

    private void refreshCategories(String preferCategoryId) {
        chipContainer.removeAllViews();
        List<Category> cats = KhataDb.get(this).getCategories(selectedType);
        if (preferCategoryId != null) {
            selectedCategoryId = preferCategoryId;
        } else {
            boolean stillValid = false;
            for (Category c : cats) {
                if (c.id.equals(selectedCategoryId)) {
                    stillValid = true;
                    break;
                }
            }
            if (!stillValid && !cats.isEmpty()) selectedCategoryId = cats.get(0).id;
        }

        int screenWidth = getResources().getDisplayMetrics().widthPixels - ThemeHelper.dp(this, 32);
        int gap = ThemeHelper.dp(this, 8);
        LinearLayout currentRow = newChipRow(gap);
        int usedWidth = 0;

        for (final Category c : cats) {
            TextView chip = makeChip(c.name, c.id.equals(selectedCategoryId));
            chip.measure(0, 0);
            int w = chip.getMeasuredWidth() + gap;
            if (usedWidth > 0 && usedWidth + w > screenWidth) {
                chipContainer.addView(currentRow);
                currentRow = newChipRow(gap);
                usedWidth = 0;
            }
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectedCategoryId = c.id;
                    refreshCategories(c.id);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, gap, 0);
            currentRow.addView(chip, lp);
            usedWidth += w;
        }

        TextView addChip = makeChip("+ Add", false);
        addChip.measure(0, 0);
        int aw = addChip.getMeasuredWidth() + gap;
        if (usedWidth > 0 && usedWidth + aw > screenWidth) {
            chipContainer.addView(currentRow);
            currentRow = newChipRow(gap);
        }
        addChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                promptAddCategory();
            }
        });
        currentRow.addView(addChip);
        chipContainer.addView(currentRow);
    }

    private void refreshProviders() {
        providerContainer.removeAllViews();
        int screenWidth = getResources().getDisplayMetrics().widthPixels - ThemeHelper.dp(this, 32);
        int gap = ThemeHelper.dp(this, 8);
        LinearLayout currentRow = newChipRow(gap);
        int usedWidth = 0;

        for (final Provider p : PaymentProviders.all()) {
            View chip = makeProviderChip(p, p.id.equals(selectedProviderId));
            chip.measure(0, 0);
            int w = chip.getMeasuredWidth() + gap;
            if (usedWidth > 0 && usedWidth + w > screenWidth) {
                providerContainer.addView(currentRow);
                currentRow = newChipRow(gap);
                usedWidth = 0;
            }
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectedProviderId = p.id;
                    refreshProviders();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, gap, 0);
            currentRow.addView(chip, lp);
            usedWidth += w;
        }
        providerContainer.addView(currentRow);
    }

    private View makeProviderChip(Provider p, boolean selected) {
        int accent = ThemeHelper.color(this, R.attr.khataAccent);
        int onAccent = ThemeHelper.color(this, R.attr.khataOnAccent);
        int chipBg = ThemeHelper.color(this, R.attr.khataChipBg);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int textColor = ThemeHelper.color(this, R.attr.khataText);

        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setBackground(ThemeHelper.box(this, selected ? accent : chipBg, selected ? 0 : border, 18));
        chip.setPadding(ThemeHelper.dp(this, 8), ThemeHelper.dp(this, 6),
                ThemeHelper.dp(this, 12), ThemeHelper.dp(this, 6));
        Motion.pressScale(chip);

        View badge = UiKit.providerLogo(this, p.id, 20, 5);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ThemeHelper.dp(this, 20), ThemeHelper.dp(this, 20));
        bLp.setMargins(0, 0, ThemeHelper.dp(this, 7), 0);
        chip.addView(badge, bLp);

        TextView name = new TextView(this);
        name.setText(p.name);
        name.setTextSize(12.5f);
        name.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        name.setTextColor(selected ? onAccent : textColor);
        name.setSingleLine(true);
        chip.addView(name);
        return chip;
    }

    private LinearLayout newChipRow(int bottomMargin) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, bottomMargin);
        row.setLayoutParams(lp);
        return row;
    }

    private TextView makeChip(String text, boolean selected) {
        int accent = ThemeHelper.color(this, R.attr.khataAccent);
        int onAccent = ThemeHelper.color(this, R.attr.khataOnAccent);
        int chipBg = ThemeHelper.color(this, R.attr.khataChipBg);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int textColor = ThemeHelper.color(this, R.attr.khataText);

        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        tv.setTextColor(selected ? onAccent : textColor);
        tv.setBackground(ThemeHelper.box(this, selected ? accent : chipBg, selected ? 0 : border, 18));
        tv.setPadding(ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 8),
                ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 8));
        Motion.pressScale(tv);
        return tv;
    }

    private void promptAddCategory() {
        int bg = ThemeHelper.color(this, R.attr.khataBg);
        int surface = ThemeHelper.color(this, R.attr.khataSurface);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int accent = ThemeHelper.color(this, R.attr.khataAccent);
        int onAccent = ThemeHelper.color(this, R.attr.khataOnAccent);
        int pad = ThemeHelper.dp(this, 20);

        final String[] pickedIcon = {CategoryIcons.guessIcon("", selectedType)};
        final boolean[] manualPick = {false};

        final android.app.Dialog dialog = new android.app.Dialog(this);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(ThemeHelper.box(this, surface, border, 16));
        sheet.setPadding(pad, ThemeHelper.dp(this, 18), pad, ThemeHelper.dp(this, 16));

        TextView title = new TextView(this);
        title.setText("New " + selectedType + " category");
        title.setTextColor(text);
        title.setTextSize(17);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, 0, 0, ThemeHelper.dp(this, 12));
        sheet.addView(title);

        final LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);

        final android.widget.FrameLayout previewWrap = new android.widget.FrameLayout(this);
        previewWrap.addView(UiKit.categoryBadge(this, pickedIcon[0], 42));
        LinearLayout.LayoutParams pwLp = new LinearLayout.LayoutParams(
                ThemeHelper.dp(this, 42), ThemeHelper.dp(this, 42));
        pwLp.setMargins(0, 0, ThemeHelper.dp(this, 10), 0);
        nameRow.addView(previewWrap, pwLp);

        final EditText input = new EditText(this);
        input.setHint("Category name");
        input.setHintTextColor(muted);
        input.setTextColor(text);
        input.setTextSize(15);
        input.setSingleLine(true);
        input.setBackground(ThemeHelper.box(this, bg, border, 10));
        input.setPadding(ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 11),
                ThemeHelper.dp(this, 14), ThemeHelper.dp(this, 11));
        nameRow.addView(input, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        sheet.addView(nameRow);

        final android.widget.FrameLayout gridHolder = new android.widget.FrameLayout(this);
        LinearLayout.LayoutParams ghLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Math.min(ThemeHelper.dp(this, 240), Math.round(getResources().getDisplayMetrics().heightPixels * 0.34f)));
        ghLp.setMargins(0, ThemeHelper.dp(this, 12), 0, ThemeHelper.dp(this, 12));

        final Runnable[] refreshGrid = new Runnable[1];
        refreshGrid[0] = new Runnable() {
            @Override
            public void run() {
                previewWrap.removeAllViews();
                previewWrap.addView(UiKit.categoryBadge(EntryActivity.this, pickedIcon[0], 42));
                gridHolder.removeAllViews();
                gridHolder.addView(UiKit.buildIconGrid(EntryActivity.this, pickedIcon[0],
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

        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(android.text.Editable s) {
                if (manualPick[0]) return;
                String guessed = CategoryIcons.guessIcon(s.toString(), selectedType);
                if (!guessed.equals(pickedIcon[0])) {
                    pickedIcon[0] = guessed;
                    refreshGrid[0].run();
                }
            }
        });

        Button btnAdd = UiKit.flatBtn(this, getString(R.string.add_category), accent, onAccent, 0, 14.5f, 10);
        btnAdd.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String name = input.getText().toString().trim();
                if (name.isEmpty()) return;
                Category added = KhataDb.get(EntryActivity.this).addCategory(name, selectedType, pickedIcon[0]);
                if (added != null) {
                    refreshCategories(added.id);
                    SyncManager.syncAsync(EntryActivity.this, null);
                }
                dialog.dismiss();
            }
        });
        sheet.addView(btnAdd, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 46)));

        UiKit.attachBottomSheet(this, dialog, sheet);
    }

    private void loadExisting(String id) {
        Entry e = KhataDb.get(this).getEntry(id);
        if (e == null) {
            Toast.makeText(this, "Entry not found", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        selectedType = e.type;
        source = e.source;
        selectedProviderId = PaymentProviders.normalize(e.provider);
        refNo = e.refNo;
        chargePaisa = e.chargePaisa;
        loadedAmountPaisa = e.amountPaisa;
        selectedDateMs = e.dateMs;
        etAmount.setText(Format.amountPlain(e.amountPaisa));
        etRemarks.setText(e.remarks == null ? "" : e.remarks);
        if (e.chargePaisa > 0 && e.amountPaisa > e.chargePaisa) {
            bannerTv.setText(formatChargeBreakdown(e.amountPaisa, e.chargePaisa));
            bannerTv.setVisibility(View.VISIBLE);
        }
        refreshTypeToggle();
        refreshCategories(e.categoryId);
        refreshProviders();
        updateDateLabel();
    }

    private String formatChargeBreakdown(long totalPaisa, long chargePaisa) {
        long principal = totalPaisa - chargePaisa;
        return "Includes " + Format.npr(chargePaisa) + " charge (Amount " + Format.npr(principal) + ")";
    }

    private void loadFromImage(final Uri uri) {
        bannerTv.setText("Reading receipt image locally...");
        bannerTv.setVisibility(View.VISIBLE);
        refreshTypeToggle();
        refreshCategories(null);
        refreshProviders();
        updateDateLabel();

        new Thread(new Runnable() {
            @Override
            public void run() {
                String text = "";
                String error = null;
                Bitmap bmp = null;
                try {
                    bmp = decodeScaledBitmap(uri, 1600);
                    if (bmp == null) {
                        error = "Cannot decode shared image";
                    } else {
                        text = TessOcr.extractText(EntryActivity.this, bmp);
                    }
                } catch (Exception e) {
                    error = e.getMessage() == null ? "Failed to read image" : e.getMessage();
                }

                final ParsedReceipt parsed = ReceiptParser.parse(text);
                final Bitmap preview = (parsed.amountPaisa <= 0) ? bmp : null;
                if (preview == null && bmp != null && !bmp.isRecycled()) {
                    bmp.recycle();
                }
                final String finalErr = error;
                final Entry dup = (parsed.refNo != null) ? KhataDb.get(EntryActivity.this).findByRefNo(parsed.refNo) : null;
                applyParsedOnUi(parsed, preview, dup, finalErr, true);
            }
        }).start();
    }

    private void loadFromPdf(final Uri uri) {
        bannerTv.setText("Reading receipt PDF...");
        bannerTv.setVisibility(View.VISIBLE);
        refreshTypeToggle();
        refreshCategories(null);
        refreshProviders();
        updateDateLabel();

        new Thread(new Runnable() {
            @Override
            public void run() {
                String text = "";
                String error = null;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) {
                        error = "Cannot open shared PDF";
                    } else {
                        text = PdfTextExtractor.extract(in);
                    }
                } catch (Exception e) {
                    error = e.getMessage() == null ? "Failed to read PDF" : e.getMessage();
                }

                ParsedReceipt parsed = ReceiptParser.parse(text);
                Bitmap bmp = null;
                if (error == null && !parsed.hasText) {
                    // Image-only PDF fallback: render page 1 and run offline Tesseract OCR.
                    bmp = renderFirstPageThumbnail(uri, 1200);
                    if (bmp != null) {
                        try {
                            String ocrText = TessOcr.extractText(EntryActivity.this, bmp);
                            parsed = ReceiptParser.parse(ocrText);
                        } catch (Exception ignored) {
                            // Keep preview thumbnail for manual entry fallback.
                        }
                    }
                } else if (error == null && parsed.amountPaisa <= 0) {
                    bmp = renderFirstPageThumbnail(uri, 720);
                }

                final ParsedReceipt finalParsed = parsed;
                final Bitmap preview = (finalParsed.amountPaisa <= 0) ? bmp : null;
                if (preview == null && bmp != null && !bmp.isRecycled()) {
                    bmp.recycle();
                }
                final String finalErr = error;
                final Entry dup = (finalParsed.refNo != null)
                        ? KhataDb.get(EntryActivity.this).findByRefNo(finalParsed.refNo) : null;
                applyParsedOnUi(finalParsed, preview, dup, finalErr, false);
            }
        }).start();
    }

    private void applyParsedOnUi(final ParsedReceipt parsed, final Bitmap finalBmp,
                                 final Entry dup, final String finalErr, final boolean isImage) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (isFinishing() || isDestroyed()) {
                    if (finalBmp != null && !finalBmp.isRecycled()) finalBmp.recycle();
                    return;
                }
                if (finalErr != null) {
                    bannerTv.setText("Could not read receipt: " + finalErr);
                    return;
                }
                if (parsed.type != null) selectedType = parsed.type;
                if (!Format.isEmpty(parsed.provider)) {
                    selectedProviderId = PaymentProviders.fromReceiptLabel(parsed.provider);
                }
                if (parsed.amountPaisa > 0) {
                    etAmount.setText(Format.amountPlain(parsed.amountPaisa));
                    loadedAmountPaisa = parsed.amountPaisa;
                    chargePaisa = parsed.chargePaisa;
                }
                if (parsed.dateMs > 0 && !Format.isFutureDay(parsed.dateMs)) selectedDateMs = parsed.dateMs;
                if (!Format.isEmpty(parsed.refNo)) refNo = parsed.refNo;
                if (!Format.isEmpty(parsed.remarks)) etRemarks.setText(parsed.remarks);

                String catId = null;
                if (parsed.suggestedCategory != null) {
                    catId = KhataDb.get(EntryActivity.this).findCategoryIdByName(parsed.suggestedCategory, selectedType);
                }
                refreshTypeToggle();
                refreshCategories(catId);
                refreshProviders();
                updateDateLabel();

                if (!parsed.hasText) {
                    bannerTv.setText(isImage
                            ? "Could not detect text from image. Enter details using the preview below."
                            : "No embedded text found. Enter details manually using the preview below.");
                } else if (parsed.amountPaisa <= 0) {
                    bannerTv.setText("Receipt read, but amount was not detected. Verify fields and tap OK.");
                } else {
                    StringBuilder info = new StringBuilder();
                    if (!Format.isEmpty(parsed.provider)) info.append(parsed.provider).append(" · ");
                    if (!Format.isEmpty(parsed.refNo)) info.append("Ref ").append(parsed.refNo).append(" · ");
                    if (parsed.chargePaisa > 0 && parsed.amountPaisa > parsed.chargePaisa) {
                        info.append(formatChargeBreakdown(parsed.amountPaisa, parsed.chargePaisa)).append(" · ");
                    }
                    info.append("Auto-filled. Review and tap OK.");
                    bannerTv.setText(info.toString());
                }

                if (dup != null) {
                    dupWarningTv.setText("Possible duplicate: " + Format.npr(dup.amountPaisa)
                            + " saved on " + Format.dateIso(dup.dateMs) + " (same ref " + dup.refNo + ").");
                    dupWarningTv.setVisibility(View.VISIBLE);
                }

                if (finalBmp != null) {
                    previewBitmap = finalBmp;
                    pdfPreview.setImageBitmap(finalBmp);
                    pdfPreview.setVisibility(View.VISIBLE);
                }
            }
        });
    }

    private Bitmap decodeScaledBitmap(Uri uri, int maxDim) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            BitmapFactory.decodeStream(in, null, bounds);
        } catch (Exception e) {
            return null;
        }
        int sample = 1;
        int largest = Math.max(bounds.outWidth, bounds.outHeight);
        while (largest / sample > maxDim * 2) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            return BitmapFactory.decodeStream(in, null, opts);
        } catch (Exception e) {
            return null;
        }
    }

    private Bitmap renderFirstPageThumbnail(Uri uri, int targetW) {
        ParcelFileDescriptor pfd = null;
        PdfRenderer renderer = null;
        PdfRenderer.Page page = null;
        try {
            pfd = getContentResolver().openFileDescriptor(uri, "r");
            if (pfd == null) return null;
            renderer = new PdfRenderer(pfd);
            if (renderer.getPageCount() == 0) return null;
            page = renderer.openPage(0);
            int targetH = Math.max(1, Math.round(page.getHeight() * (targetW / (float) page.getWidth())));
            if (targetH > 2200) targetH = 2200;
            Bitmap bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
            bmp.eraseColor(0xFFFFFFFF);
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            return bmp;
        } catch (Exception e) {
            return null;
        } finally {
            try { if (page != null) page.close(); } catch (Exception ignored) {}
            try { if (renderer != null) renderer.close(); } catch (Exception ignored) {}
            try { if (pfd != null) pfd.close(); } catch (Exception ignored) {}
        }
    }

    private void pickDate() {
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(selectedDateMs);
        DatePickerDialog dpd = new DatePickerDialog(this, new DatePickerDialog.OnDateSetListener() {
            @Override
            public void onDateSet(DatePicker view, int year, int month, int dayOfMonth) {
                Calendar picked = Calendar.getInstance();
                picked.setTimeInMillis(selectedDateMs);
                picked.set(year, month, dayOfMonth);
                long pickedMs = picked.getTimeInMillis();
                if (Format.isFutureDay(pickedMs)) {
                    Toast.makeText(EntryActivity.this, "Future dates are not allowed", Toast.LENGTH_SHORT).show();
                    return;
                }
                selectedDateMs = pickedMs;
                updateDateLabel();
            }
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
        dpd.getDatePicker().setMaxDate(System.currentTimeMillis());
        dpd.show();
    }

    private void updateDateLabel() {
        tvDate.setText(Format.dayHeader(this, selectedDateMs));
    }

    private void save() {
        long paisa = Format.parsePaisa(etAmount.getText().toString());
        if (paisa <= 0) {
            Toast.makeText(this, "Enter a valid amount", Toast.LENGTH_SHORT).show();
            etAmount.requestFocus();
            return;
        }
        if (Format.isEmpty(selectedCategoryId)) {
            Toast.makeText(this, "Pick a category", Toast.LENGTH_SHORT).show();
            return;
        }
        if (Format.isFutureDay(selectedDateMs)) {
            Toast.makeText(this, "Future dates are not allowed", Toast.LENGTH_SHORT).show();
            return;
        }
        String remarks = etRemarks.getText().toString().trim();
        if (remarks.isEmpty()) {
            Toast.makeText(this, "Enter remarks", Toast.LENGTH_SHORT).show();
            etRemarks.requestFocus();
            return;
        }

        Entry e = new Entry();
        e.id = editingId;
        e.type = selectedType;
        e.amountPaisa = paisa;
        e.chargePaisa = (chargePaisa > 0 && paisa == loadedAmountPaisa) ? chargePaisa : 0L;
        e.categoryId = selectedCategoryId;
        e.dateMs = selectedDateMs;
        e.remarks = remarks;
        e.source = source;
        e.provider = PaymentProviders.normalize(selectedProviderId);
        e.refNo = refNo;

        KhataDb.get(this).saveEntry(e);
        SyncManager.syncAsync(this, null);
        if (fromReceipt) {
            Toast.makeText(this, "Saved to Khata", Toast.LENGTH_SHORT).show();
        }
        closeScreen();
    }

    private void closeScreen() {
        if (fromReceipt) {
            // Return directly to the sharing app with no backdoor into MainActivity.
            finishAndRemoveTask();
        } else {
            finish();
        }
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this)
                .setTitle("Delete entry?")
                .setMessage("This entry will be removed from Khata and cloud backup on next sync.")
                .setPositiveButton(R.string.delete, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (editingId != null) {
                            KhataDb.get(EntryActivity.this).deleteEntry(editingId);
                            SyncManager.syncAsync(EntryActivity.this, null);
                        }
                        finish();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
