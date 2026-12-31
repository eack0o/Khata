package com.khata.expensetracker.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.khata.expensetracker.R;
import com.khata.expensetracker.data.BsCalendar;
import com.khata.expensetracker.data.CategoryIcons;
import com.khata.expensetracker.data.Format;
import com.khata.expensetracker.data.KhataDb;
import com.khata.expensetracker.data.Models;
import com.khata.expensetracker.data.Models.Category;
import com.khata.expensetracker.data.Models.Entry;
import com.khata.expensetracker.data.Prefs;
import com.khata.expensetracker.export.Exporter;
import com.khata.expensetracker.export.Importer;
import com.khata.expensetracker.sync.SyncManager;

import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Categorized Settings screen:
 * - No EXTRA_SECTION: clean text-only index (no icons, no pills, invisible flat rows)
 * - With EXTRA_SECTION: dedicated page for Appearance, Security, Export, Account, or Categories
 */
public final class SettingsActivity extends Activity {
    public static final String EXTRA_SECTION = "section";
    public static final String SECTION_APPEARANCE = "appearance";
    public static final String SECTION_SECURITY = "security";
    public static final String SECTION_EXPORT = "export";
    public static final String SECTION_ACCOUNT = "account";
    public static final String SECTION_CATEGORIES = "categories";

    private static final int REQ_EXPORT_JSON = 201;
    private static final int REQ_EXPORT_XLSX = 202;
    private static final int REQ_EXPORT_CSV = 203;
    private static final int REQ_EXPORT_PDF = 204;
    private static final int REQ_EXPORT_PNG = 205;
    private static final int REQ_IMPORT_FILE = 206;
    private static final int REQ_ENABLE_LOCK = 501;
    private static final int REQ_DISABLE_LOCK = 502;
    private static final int REQ_SET_PIN = 503;
    private static final int REQ_VERIFY_CHANGE_PIN = 504;
    private static final int REQ_VERIFY_REMOVE_PIN = 505;
    private static final int REQ_ENABLE_BIO = 506;
    private static final int REQ_DISABLE_BIO = 507;
    private static final int REQ_SETUP_PIN_ENABLE_LOCK = 508;

    private static final int EXPORT_DAY = 0;
    private static final int EXPORT_WEEK = 1;
    private static final int EXPORT_MONTH = 2;
    private static final int EXPORT_YEAR = 3;
    private static final int EXPORT_ALL = 4;
    private static final int EXPORT_CUSTOM = 5;

    private String appliedTheme;
    private String section;
    private String monthKey;
    private int exportMode = EXPORT_MONTH;
    private long exportAnchorMs;
    private long exportCustomStartMs;
    private long exportCustomEndMs;
    private String catType = Models.TYPE_EXPENSE;

    private LinearLayout navRangeRow;
    private TextView tvExportLabel;
    private ImageButton btnExportNext;
    private TextView tvDayBox;
    private TextView tvExportCount;
    private LinearLayout customRangeRow;
    private TextView tvCustomFrom;
    private TextView tvCustomTo;
    private TextView btnToggleCustom;

    private LinearLayout indexList;
    private Motion.FlatToggle appLockToggle;
    private Motion.FlatToggle bioToggle;
    private TextView pinStatusTv;
    private Dialog activeSheet;
    private LinearLayout accountContainer;
    private Motion.SegmentedBar catSeg;
    private LinearLayout catList;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        appliedTheme = ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);

        section = getIntent().getStringExtra(EXTRA_SECTION);
        monthKey = getIntent().getStringExtra(MainActivity.EXTRA_MONTH_KEY);
        if (Format.isEmpty(monthKey)) monthKey = Format.currentMonthKey();
        exportAnchorMs = initExportAnchor(monthKey);
        exportCustomStartMs = exportRangeBounds(EXPORT_MONTH, exportAnchorMs)[0];
        exportCustomEndMs = startOfDayMs(System.currentTimeMillis());

        buildUi();
        if (section == null) {
            renderIndex();
        } else if (SECTION_ACCOUNT.equals(section)) {
            renderAccountCard();
        } else if (SECTION_CATEGORIES.equals(section)) {
            renderCategories();
        }
        Motion.playPendingReveal(this);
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
        if (AppLock.requireUnlock(this)) {
            return;
        }
        if (section == null && indexList != null) {
            renderIndex();
        }
        syncLockControls();
        if (accountContainer != null) {
            renderAccountCard();
        }
    }

    @Override
    protected void onDestroy() {
        dismissSheet();
        super.onDestroy();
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
        title.setText(pageTitle());
        title.setTextColor(text);
        title.setTextSize(19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        topBar.addView(title);
        root.addView(topBar);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, ThemeHelper.dp(this, 6), pad, ThemeHelper.dp(this, 28));

        if (section == null) {
            buildIndexPage(body);
        } else if (SECTION_APPEARANCE.equals(section)) {
            buildAppearancePage(body);
        } else if (SECTION_SECURITY.equals(section)) {
            buildSecurityPage(body);
        } else if (SECTION_EXPORT.equals(section)) {
            buildExportPage(body);
        } else if (SECTION_ACCOUNT.equals(section)) {
            buildAccountPage(body);
        } else if (SECTION_CATEGORIES.equals(section)) {
            buildCategoriesPage(body);
        }

        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private String pageTitle() {
        if (SECTION_APPEARANCE.equals(section)) return "Appearance";
        if (SECTION_SECURITY.equals(section)) return "Security";
        if (SECTION_EXPORT.equals(section)) return "Import & Export";
        if (SECTION_ACCOUNT.equals(section)) return "Cloud & Backup";
        if (SECTION_CATEGORIES.equals(section)) return "Categories";
        return getString(R.string.settings);
    }

    private void buildIndexPage(LinearLayout body) {
        int muted = ThemeHelper.color(this, R.attr.khataMuted);

        indexList = new LinearLayout(this);
        indexList.setOrientation(LinearLayout.VERTICAL);
        body.addView(indexList, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView curNote = new TextView(this);
        curNote.setText("Currency: " + Format.CURRENCY_CODE + " (" + Format.CURRENCY_SYMBOL
                + ") · com.khata.expensetracker");
        curNote.setTextColor(muted);
        curNote.setTextSize(11);
        curNote.setGravity(Gravity.CENTER);
        curNote.setPadding(0, ThemeHelper.dp(this, 20), 0, 0);
        body.addView(curNote);
    }

    private void renderIndex() {
        indexList.removeAllViews();
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int faintLine = (border & 0x00FFFFFF) | 0x66000000;

        String[][] rows = {
                {SECTION_APPEARANCE, "Appearance"},
                {SECTION_SECURITY, "Security"},
                {SECTION_EXPORT, "Import & Export"},
                {SECTION_ACCOUNT, "Cloud & Backup"},
                {SECTION_CATEGORIES, "Categories"}
        };

        for (int i = 0; i < rows.length; i++) {
            if (i > 0) {
                View line = new View(this);
                line.setBackgroundColor(faintLine);
                indexList.addView(line, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 1));
            }
            indexList.addView(settingRow(rows[i][0], rows[i][1]));
        }
    }

    // Invisible flat row directly on khataBg (no card, no border box, no pill, no icon, no subtitle).
    private View settingRow(final String targetSection, String title) {
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(0x00000000);
        row.setPadding(ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 13),
                ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 13));
        row.setClickable(true);
        row.setFocusable(true);
        Motion.pressScale(row);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(SettingsActivity.this, SettingsActivity.class);
                i.putExtra(EXTRA_SECTION, targetSection);
                i.putExtra(MainActivity.EXTRA_MONTH_KEY, monthKey);
                startActivity(i);
            }
        });

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextColor(text);
        tvTitle.setTextSize(15.5f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(tvTitle, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextColor(muted);
        arrow.setTextSize(20);
        arrow.setPadding(ThemeHelper.dp(this, 10), 0, 0, 0);
        row.addView(arrow);

        return row;
    }

    private void buildAppearancePage(LinearLayout body) {
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int accent = ThemeHelper.color(this, R.attr.khataAccent);
        int onAccent = ThemeHelper.color(this, R.attr.khataOnAccent);
        int chipBg = ThemeHelper.color(this, R.attr.khataChipBg);

        String curTheme = Prefs.getTheme(this);
        int themeIdx = Prefs.THEME_LIGHT.equals(curTheme) ? 1 : (Prefs.THEME_DARK.equals(curTheme) ? 2 : 0);
        final String[] themeValues = {Prefs.THEME_SYSTEM, Prefs.THEME_LIGHT, Prefs.THEME_DARK};
        Motion.SegmentedBar themeSeg = new Motion.SegmentedBar(
                this,
                new String[]{"System", "Light", "Dark"},
                themeIdx,
                chipBg, 0, 8, accent, 6, 3, onAccent, muted, 13);
        themeSeg.setOnSelectListener(new Motion.SegmentedBar.OnSelectListener() {
            @Override
            public void onSelect(int index, View itemView) {
                boolean wasDark = ThemeHelper.resolveDark(SettingsActivity.this);
                Prefs.setTheme(SettingsActivity.this, themeValues[index]);
                boolean nowDark = ThemeHelper.resolveDark(SettingsActivity.this);
                if (nowDark != wasDark) {
                    Motion.revealThemeChange(SettingsActivity.this, itemView);
                } else {
                    appliedTheme = ThemeHelper.appliedKey(SettingsActivity.this);
                }
            }
        });
        body.addView(themeSeg, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 44)));

        TextView note = noteText("System follows your Android dark mode setting automatically.", muted);
        body.addView(note);

        // Color theme selector (keeps Default monochrome alongside Forest, Terracotta, Cobalt)
        int text = ThemeHelper.color(this, R.attr.khataText);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int faintLine = (border & 0x00FFFFFF) | 0x66000000;
        boolean isDark = ThemeHelper.resolveDark(this);
        String activePalette = Prefs.getPalette(this);

        TextView palLbl = new TextView(this);
        palLbl.setText("Theme");
        palLbl.setTextColor(text);
        palLbl.setTextSize(14);
        palLbl.setTypeface(Typeface.DEFAULT_BOLD);
        palLbl.setPadding(ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 22), 0, ThemeHelper.dp(this, 6));
        body.addView(palLbl);

        Object[][] palettes = {
                {Prefs.PALETTE_DEFAULT, "Default", "Monochrome",
                        isDark ? 0xFF0F0F10 : 0xFFF6F6F4, isDark ? 0xFF18181A : 0xFFFFFFFF, isDark ? 0xFFF1F1F0 : 0xFF161616},
                {Prefs.PALETTE_FOREST, "Forest", "Deep pine & sage",
                        isDark ? 0xFF0E1512 : 0xFFF3F5F0, isDark ? 0xFF15201B : 0xFFFCFDFA, isDark ? 0xFF4AA97B : 0xFF1D5B42},
                {Prefs.PALETTE_TERRACOTTA, "Terracotta", "Warm clay & sand",
                        isDark ? 0xFF16100D : 0xFFF7F1EB, isDark ? 0xFF211814 : 0xFFFFFDF9, isDark ? 0xFFE07A54 : 0xFFB24A2B},
                {Prefs.PALETTE_COBALT, "Cobalt", "Cool slate & blue",
                        isDark ? 0xFF0D121B : 0xFFF1F4F9, isDark ? 0xFF141C2B : 0xFFFFFFFF, isDark ? 0xFF6495ED : 0xFF1E4E9E}
        };

        for (int i = 0; i < palettes.length; i++) {
            if (i > 0) body.addView(faintDivider(faintLine));
            final String pKey = (String) palettes[i][0];
            String pName = (String) palettes[i][1];
            String pDesc = (String) palettes[i][2];
            int swBg = (Integer) palettes[i][3];
            int swSurf = (Integer) palettes[i][4];
            int swAcc = (Integer) palettes[i][5];
            boolean selected = pKey.equals(activePalette);

            final LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundColor(0x00000000);
            row.setPadding(ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 12),
                    ThemeHelper.dp(this, 4), ThemeHelper.dp(this, 12));
            row.setClickable(true);
            row.setFocusable(true);
            Motion.pressScale(row);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (pKey.equals(Prefs.getPalette(SettingsActivity.this))) return;
                    Prefs.setPalette(SettingsActivity.this, pKey);
                    Motion.revealThemeChange(SettingsActivity.this, row);
                }
            });

            // Minimal 3-strip flat palette swatch (bg | surface | accent)
            LinearLayout swatch = new LinearLayout(this);
            swatch.setOrientation(LinearLayout.HORIZONTAL);
            swatch.setBackground(ThemeHelper.box(this, swBg, border, 5));
            int swPad = ThemeHelper.dp(this, 2);
            swatch.setPadding(swPad, swPad, swPad, swPad);
            View s1 = new View(this);
            s1.setBackgroundColor(swBg);
            View s2 = new View(this);
            s2.setBackgroundColor(swSurf);
            View s3 = new View(this);
            s3.setBackgroundColor(swAcc);
            swatch.addView(s1, new LinearLayout.LayoutParams(ThemeHelper.dp(this, 9), ThemeHelper.dp(this, 16)));
            swatch.addView(s2, new LinearLayout.LayoutParams(ThemeHelper.dp(this, 9), ThemeHelper.dp(this, 16)));
            swatch.addView(s3, new LinearLayout.LayoutParams(ThemeHelper.dp(this, 12), ThemeHelper.dp(this, 16)));
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            swLp.setMargins(0, 0, ThemeHelper.dp(this, 12), 0);
            row.addView(swatch, swLp);

            LinearLayout labels = new LinearLayout(this);
            labels.setOrientation(LinearLayout.VERTICAL);
            TextView tvName = new TextView(this);
            tvName.setText(pName);
            tvName.setTextColor(text);
            tvName.setTextSize(15);
            tvName.setTypeface(Typeface.DEFAULT_BOLD);
            labels.addView(tvName);

            TextView tvDesc = new TextView(this);
            tvDesc.setText(pDesc);
            tvDesc.setTextColor(muted);
            tvDesc.setTextSize(12);
            labels.addView(tvDesc);
            row.addView(labels, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            if (selected) {
                TextView check = new TextView(this);
                check.setText("✓");
                check.setTextColor(accent);
                check.setTextSize(17);
                check.setTypeface(Typeface.DEFAULT_BOLD);
                row.addView(check);
            }
            body.addView(row);
        }

        // Calendar system (AD / Bikram Sambat)
        TextView calLbl = new TextView(this);
        calLbl.setText("Calendar");
        calLbl.setTextColor(text);
        calLbl.setTextSize(14);
        calLbl.setTypeface(Typeface.DEFAULT_BOLD);
        calLbl.setPadding(ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 22), 0, ThemeHelper.dp(this, 10));
        body.addView(calLbl);

        Motion.SegmentedBar calSeg = new Motion.SegmentedBar(
                this,
                new String[]{"AD", "BS (Nepali)"},
                Prefs.useBsCalendar(this) ? 1 : 0,
                chipBg, 0, 8, accent, 6, 3, onAccent, muted, 13);
        calSeg.setOnSelectListener(new Motion.SegmentedBar.OnSelectListener() {
            @Override
            public void onSelect(int index, View itemView) {
                Prefs.setUseBsCalendar(SettingsActivity.this, index == 1);
            }
        });
        body.addView(calSeg, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 44)));
        body.addView(noteText("Shows Baisakh–Chaitra dates across Home, Charts, Entry, Budgets, Loans, and Search.", muted));
    }

    private void buildSecurityPage(LinearLayout body) {
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int faintLine = (border & 0x00FFFFFF) | 0x66000000;
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int accent = ThemeHelper.color(this, R.attr.khataAccent);
        int onAccent = ThemeHelper.color(this, R.attr.khataOnAccent);
        int chipBg = ThemeHelper.color(this, R.attr.khataChipBg);

        // 1. Master App lock toggle
        LinearLayout lockRow = new LinearLayout(this);
        lockRow.setOrientation(LinearLayout.HORIZONTAL);
        lockRow.setGravity(Gravity.CENTER_VERTICAL);
        lockRow.setPadding(ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 10),
                ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 12));

        LinearLayout lockText = new LinearLayout(this);
        lockText.setOrientation(LinearLayout.VERTICAL);
        TextView lockTitle = new TextView(this);
        lockTitle.setText("App lock");
        lockTitle.setTextColor(text);
        lockTitle.setTextSize(15.5f);
        lockTitle.setTypeface(Typeface.DEFAULT_BOLD);
        lockText.addView(lockTitle);
        TextView lockSub = new TextView(this);
        lockSub.setText("Require unlock after 5 minutes inactive");
        lockSub.setTextColor(muted);
        lockSub.setTextSize(12);
        lockSub.setPadding(0, ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 12), 0);
        lockText.addView(lockSub);
        lockRow.addView(lockText, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        appLockToggle = new Motion.FlatToggle(
                this,
                AppLock.isEnabled(this),
                chipBg, accent, border, muted, onAccent);
        appLockToggle.setContentDescription("App lock");
        appLockToggle.setOnToggleListener(new Motion.FlatToggle.OnToggleListener() {
            @Override
            public void onToggle(boolean nextChecked) {
                if (nextChecked) {
                    if (!AppLock.isDeviceSecure(SettingsActivity.this) && !AppLock.hasPin(SettingsActivity.this)) {
                        Intent i = new Intent(SettingsActivity.this, LockActivity.class);
                        i.putExtra(LockActivity.EXTRA_MODE, LockActivity.MODE_SET_PIN);
                        startActivityForResult(i, REQ_SETUP_PIN_ENABLE_LOCK);
                        return;
                    }
                    Intent i = new Intent(SettingsActivity.this, LockActivity.class);
                    i.putExtra(LockActivity.EXTRA_VERIFY_ONLY, true);
                    i.putExtra(LockActivity.EXTRA_TITLE, "Enable app lock");
                    i.putExtra(LockActivity.EXTRA_SUBTITLE, AppLock.canUseBiometric(SettingsActivity.this)
                            ? "Confirm fingerprint or device lock"
                            : "Enter your Khata PIN");
                    startActivityForResult(i, REQ_ENABLE_LOCK);
                } else {
                    new AlertDialog.Builder(SettingsActivity.this)
                            .setTitle("Disable app lock?")
                            .setMessage("Anyone with your unlocked phone will be able to view your balance and entries.")
                            .setNegativeButton(R.string.cancel, null)
                            .setPositiveButton("Disable anyway", new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int which) {
                                    Intent i = new Intent(SettingsActivity.this, LockActivity.class);
                                    i.putExtra(LockActivity.EXTRA_VERIFY_ONLY, true);
                                    i.putExtra(LockActivity.EXTRA_TITLE, "Disable app lock");
                                    i.putExtra(LockActivity.EXTRA_SUBTITLE, "Verify to turn off app lock");
                                    startActivityForResult(i, REQ_DISABLE_LOCK);
                                }
                            })
                            .show();
                }
            }
        });
        lockRow.addView(appLockToggle);
        body.addView(lockRow);
        body.addView(faintDivider(faintLine));

        // 2. Fingerprint / Android device lock toggle
        LinearLayout bioRow = new LinearLayout(this);
        bioRow.setOrientation(LinearLayout.HORIZONTAL);
        bioRow.setGravity(Gravity.CENTER_VERTICAL);
        bioRow.setPadding(ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 12),
                ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 12));

        LinearLayout bioText = new LinearLayout(this);
        bioText.setOrientation(LinearLayout.VERTICAL);
        TextView bioTitle = new TextView(this);
        bioTitle.setText("Fingerprint / device lock");
        bioTitle.setTextColor(text);
        bioTitle.setTextSize(15.5f);
        bioTitle.setTypeface(Typeface.DEFAULT_BOLD);
        bioText.addView(bioTitle);
        TextView bioSub = new TextView(this);
        bioSub.setText(AppLock.isDeviceSecure(this)
                ? "Uses Android fingerprint or screen lock"
                : "No screen lock set on this phone");
        bioSub.setTextColor(muted);
        bioSub.setTextSize(12);
        bioSub.setPadding(0, ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 12), 0);
        bioText.addView(bioSub);
        bioRow.addView(bioText, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        bioToggle = new Motion.FlatToggle(
                this,
                AppLock.canUseBiometric(this),
                chipBg, accent, border, muted, onAccent);
        bioToggle.setContentDescription("Fingerprint or device lock");
        bioToggle.setOnToggleListener(new Motion.FlatToggle.OnToggleListener() {
            @Override
            public void onToggle(boolean nextChecked) {
                if (nextChecked) {
                    if (!AppLock.isDeviceSecure(SettingsActivity.this)) {
                        Toast.makeText(SettingsActivity.this,
                                "Set up a screen lock in Android Settings first", Toast.LENGTH_LONG).show();
                        return;
                    }
                    Intent i = new Intent(SettingsActivity.this, LockActivity.class);
                    i.putExtra(LockActivity.EXTRA_VERIFY_ONLY, true);
                    i.putExtra(LockActivity.EXTRA_FORCE_BIOMETRIC, true);
                    i.putExtra(LockActivity.EXTRA_TITLE, "Enable fingerprint lock");
                    i.putExtra(LockActivity.EXTRA_SUBTITLE, "Confirm fingerprint or device lock");
                    startActivityForResult(i, REQ_ENABLE_BIO);
                } else {
                    if (AppLock.isEnabled(SettingsActivity.this) && !AppLock.hasPin(SettingsActivity.this)) {
                        Toast.makeText(SettingsActivity.this,
                                "Set a Khata PIN first or turn off App lock", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Intent i = new Intent(SettingsActivity.this, LockActivity.class);
                    i.putExtra(LockActivity.EXTRA_VERIFY_ONLY, true);
                    i.putExtra(LockActivity.EXTRA_TITLE, "Turn off fingerprint");
                    i.putExtra(LockActivity.EXTRA_SUBTITLE, "Verify to switch off fingerprint lock");
                    startActivityForResult(i, REQ_DISABLE_BIO);
                }
            }
        });
        bioRow.addView(bioToggle);
        body.addView(bioRow);
        body.addView(faintDivider(faintLine));

        // 3. Khata 4-digit PIN (flat invisible row)
        LinearLayout pinRow = new LinearLayout(this);
        pinRow.setOrientation(LinearLayout.HORIZONTAL);
        pinRow.setGravity(Gravity.CENTER_VERTICAL);
        pinRow.setPadding(ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 14),
                ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 14));
        pinRow.setClickable(true);
        pinRow.setFocusable(true);
        Motion.pressScale(pinRow);
        pinRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!AppLock.hasPin(SettingsActivity.this)) {
                    Intent i = new Intent(SettingsActivity.this, LockActivity.class);
                    i.putExtra(LockActivity.EXTRA_MODE, LockActivity.MODE_SET_PIN);
                    startActivityForResult(i, REQ_SET_PIN);
                } else {
                    showPinOptionsSheet();
                }
            }
        });

        TextView pinTitle = new TextView(this);
        pinTitle.setText("Khata PIN");
        pinTitle.setTextColor(text);
        pinTitle.setTextSize(15.5f);
        pinTitle.setTypeface(Typeface.DEFAULT_BOLD);
        pinRow.addView(pinTitle, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        pinStatusTv = new TextView(this);
        pinStatusTv.setText(AppLock.hasPin(this) ? "On" : "Set up");
        pinStatusTv.setTextColor(muted);
        pinStatusTv.setTextSize(13);
        pinStatusTv.setPadding(0, 0, ThemeHelper.dp(this, 8), 0);
        pinRow.addView(pinStatusTv);

        TextView pinArrow = new TextView(this);
        pinArrow.setText("›");
        pinArrow.setTextColor(muted);
        pinArrow.setTextSize(20);
        pinRow.addView(pinArrow);
        body.addView(pinRow);
        body.addView(faintDivider(faintLine));

        body.addView(noteText("PIN stays on this device only and works as a backup when fingerprint fails. Shared receipts still open without a lock.", muted));
    }

    private void showPinOptionsSheet() {
        dismissSheet();
        int surface = ThemeHelper.color(this, R.attr.khataSurface);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int expenseColor = ThemeHelper.color(this, R.attr.khataExpense);
        int pad = ThemeHelper.dp(this, 20);

        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        activeSheet = dialog;

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(ThemeHelper.box(this, surface, border, 16));
        sheet.setPadding(pad, ThemeHelper.dp(this, 18), pad, ThemeHelper.dp(this, 14));

        TextView title = new TextView(this);
        title.setText("Khata PIN");
        title.setTextColor(text);
        title.setTextSize(17);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, 0, 0, ThemeHelper.dp(this, 8));
        sheet.addView(title);

        TextView changeRow = sheetOption("Change PIN", text);
        changeRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissSheet();
                Intent i = new Intent(SettingsActivity.this, LockActivity.class);
                i.putExtra(LockActivity.EXTRA_VERIFY_ONLY, true);
                i.putExtra(LockActivity.EXTRA_TITLE, "Change PIN");
                i.putExtra(LockActivity.EXTRA_SUBTITLE, "Verify before setting a new PIN");
                startActivityForResult(i, REQ_VERIFY_CHANGE_PIN);
            }
        });
        sheet.addView(changeRow);

        sheet.addView(UiKit.hairline(this, border));

        TextView removeRow = sheetOption("Remove PIN", expenseColor);
        removeRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissSheet();
                if (AppLock.isEnabled(SettingsActivity.this) && !AppLock.canUseBiometric(SettingsActivity.this)) {
                    Toast.makeText(SettingsActivity.this,
                            "Enable fingerprint lock or turn off App lock first", Toast.LENGTH_SHORT).show();
                    return;
                }
                Intent i = new Intent(SettingsActivity.this, LockActivity.class);
                i.putExtra(LockActivity.EXTRA_VERIFY_ONLY, true);
                i.putExtra(LockActivity.EXTRA_TITLE, "Remove PIN");
                i.putExtra(LockActivity.EXTRA_SUBTITLE, "Verify to remove your Khata PIN");
                startActivityForResult(i, REQ_VERIFY_REMOVE_PIN);
            }
        });
        sheet.addView(removeRow);

        UiKit.attachBottomSheet(this, dialog, sheet);
    }

    private TextView sheetOption(String label, int color) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(color);
        tv.setTextSize(15);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(0, ThemeHelper.dp(this, 14), 0, ThemeHelper.dp(this, 14));
        Motion.pressScale(tv);
        return tv;
    }

    private View faintDivider(int color) {
        View line = new View(this);
        line.setBackgroundColor(color);
        line.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1));
        return line;
    }

    private void dismissSheet() {
        if (activeSheet != null) {
            if (activeSheet.isShowing()) activeSheet.dismiss();
            activeSheet = null;
        }
    }

    private void buildExportPage(LinearLayout body) {
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int faintLine = (border & 0x00FFFFFF) | 0x66000000;
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int accent = ThemeHelper.color(this, R.attr.khataAccent);
        int onAccent = ThemeHelper.color(this, R.attr.khataOnAccent);
        int chipBg = ThemeHelper.color(this, R.attr.khataChipBg);

        // Import section (JSON or CSV backup)
        TextView impTitle = new TextView(this);
        impTitle.setText("Import");
        impTitle.setTextColor(text);
        impTitle.setTextSize(14);
        impTitle.setTypeface(Typeface.DEFAULT_BOLD);
        impTitle.setPadding(ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 4), 0, ThemeHelper.dp(this, 8));
        body.addView(impTitle);

        Button btnImport = flatBtn("Import JSON or CSV", chipBg, text, border);
        btnImport.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                        "application/json", "text/csv", "text/comma-separated-values", "text/plain", "application/octet-stream"
                });
                startActivityForResult(i, REQ_IMPORT_FILE);
            }
        });
        body.addView(btnImport, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 46)));
        body.addView(noteText("Restores Khata JSON or CSV exports without duplicating existing entries.", muted));

        View sep = faintDivider(faintLine);
        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1);
        sepLp.setMargins(0, ThemeHelper.dp(this, 20), 0, ThemeHelper.dp(this, 16));
        body.addView(sep, sepLp);

        // Export section
        TextView expTitle = new TextView(this);
        expTitle.setText("Export");
        expTitle.setTextColor(text);
        expTitle.setTextSize(14);
        expTitle.setTypeface(Typeface.DEFAULT_BOLD);
        expTitle.setPadding(ThemeHelper.dp(this, 2), 0, 0, ThemeHelper.dp(this, 8));
        body.addView(expTitle);

        Motion.SegmentedBar rangeSeg = new Motion.SegmentedBar(
                this,
                new String[]{"Day", "Week", "Month", "Year", "All"},
                exportMode == EXPORT_CUSTOM ? EXPORT_MONTH : exportMode,
                chipBg, 0, 8, accent, 6, 3, onAccent, muted, 12);
        rangeSeg.setOnSelectListener(new Motion.SegmentedBar.OnSelectListener() {
            @Override
            public void onSelect(int index, View itemView) {
                exportMode = index;
                clampExportAnchor();
                refreshExportRangeUi();
            }
        });
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 42));
        rLp.setMargins(0, 0, 0, ThemeHelper.dp(this, 8));
        body.addView(rangeSeg, rLp);

        // Period navigator (< Label >)
        navRangeRow = new LinearLayout(this);
        navRangeRow.setOrientation(LinearLayout.HORIZONTAL);
        navRangeRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton btnPrev = new ImageButton(this);
        btnPrev.setImageResource(R.drawable.ic_chevron_left);
        btnPrev.setColorFilter(text);
        btnPrev.setBackgroundColor(0x00000000);
        btnPrev.setLayoutParams(new LinearLayout.LayoutParams(ThemeHelper.dp(this, 40), ThemeHelper.dp(this, 40)));
        Motion.pressScale(btnPrev);
        btnPrev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shiftExportAnchor(-1);
                refreshExportRangeUi();
            }
        });
        navRangeRow.addView(btnPrev);

        tvExportLabel = new TextView(this);
        tvExportLabel.setTextColor(text);
        tvExportLabel.setTextSize(14);
        tvExportLabel.setTypeface(Typeface.DEFAULT_BOLD);
        tvExportLabel.setGravity(Gravity.CENTER);
        tvExportLabel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exportAnchorMs = System.currentTimeMillis();
                refreshExportRangeUi();
            }
        });
        navRangeRow.addView(tvExportLabel, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        btnExportNext = new ImageButton(this);
        btnExportNext.setImageResource(R.drawable.ic_chevron_right);
        btnExportNext.setColorFilter(text);
        btnExportNext.setBackgroundColor(0x00000000);
        btnExportNext.setLayoutParams(new LinearLayout.LayoutParams(ThemeHelper.dp(this, 40), ThemeHelper.dp(this, 40)));
        Motion.pressScale(btnExportNext);
        btnExportNext.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (canExportGoNext()) {
                    shiftExportAnchor(1);
                    clampExportAnchor();
                    refreshExportRangeUi();
                }
            }
        });
        navRangeRow.addView(btnExportNext);
        body.addView(navRangeRow);

        // Day picker box (opens calendar dialog instead of forcing arrow clicks)
        tvDayBox = dateBox(text, border, ThemeHelper.color(this, R.attr.khataSurface));
        tvDayBox.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickSingleExportDay();
            }
        });
        LinearLayout.LayoutParams dayLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dayLp.setMargins(0, ThemeHelper.dp(this, 4), 0, ThemeHelper.dp(this, 4));
        body.addView(tvDayBox, dayLp);

        // Custom From / To date pickers
        customRangeRow = new LinearLayout(this);
        customRangeRow.setOrientation(LinearLayout.HORIZONTAL);
        customRangeRow.setPadding(0, ThemeHelper.dp(this, 4), 0, ThemeHelper.dp(this, 4));
        tvCustomFrom = dateBox(text, border, ThemeHelper.color(this, R.attr.khataSurface));
        tvCustomFrom.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickCustomExportDate(true);
            }
        });
        tvCustomTo = dateBox(text, border, ThemeHelper.color(this, R.attr.khataSurface));
        tvCustomTo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickCustomExportDate(false);
            }
        });
        LinearLayout.LayoutParams cfLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        cfLp.setMargins(0, 0, ThemeHelper.dp(this, 6), 0);
        LinearLayout.LayoutParams ctLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ctLp.setMargins(ThemeHelper.dp(this, 6), 0, 0, 0);
        customRangeRow.addView(tvCustomFrom, cfLp);
        customRangeRow.addView(tvCustomTo, ctLp);
        body.addView(customRangeRow);

        LinearLayout metaRow = new LinearLayout(this);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        metaRow.setPadding(ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 4),
                ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 14));

        tvExportCount = new TextView(this);
        tvExportCount.setTextSize(12);
        metaRow.addView(tvExportCount, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        btnToggleCustom = new TextView(this);
        btnToggleCustom.setTextColor(accent);
        btnToggleCustom.setTextSize(12.5f);
        btnToggleCustom.setTypeface(Typeface.DEFAULT_BOLD);
        Motion.pressScale(btnToggleCustom);
        btnToggleCustom.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (exportMode == EXPORT_CUSTOM) {
                    exportMode = EXPORT_MONTH;
                } else {
                    exportMode = EXPORT_CUSTOM;
                }
                refreshExportRangeUi();
            }
        });
        metaRow.addView(btnToggleCustom);
        body.addView(metaRow);
        refreshExportRangeUi();

        // All 5 format buttons keep equal neutral styling (no format singled out).
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        Button btnJson = flatBtn("JSON", chipBg, text, border);
        btnJson.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startExport("application/json", ".json", REQ_EXPORT_JSON);
            }
        });
        Button btnXlsx = flatBtn("Excel", chipBg, text, border);
        btnXlsx.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startExport("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", ".xlsx", REQ_EXPORT_XLSX);
            }
        });
        Button btnCsv = flatBtn("CSV", chipBg, text, border);
        btnCsv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startExport("text/csv", ".csv", REQ_EXPORT_CSV);
            }
        });
        LinearLayout.LayoutParams e1 = new LinearLayout.LayoutParams(0, ThemeHelper.dp(this, 44), 1f);
        e1.setMargins(0, 0, ThemeHelper.dp(this, 5), 0);
        LinearLayout.LayoutParams e2 = new LinearLayout.LayoutParams(0, ThemeHelper.dp(this, 44), 1f);
        e2.setMargins(ThemeHelper.dp(this, 5), 0, ThemeHelper.dp(this, 5), 0);
        LinearLayout.LayoutParams e3 = new LinearLayout.LayoutParams(0, ThemeHelper.dp(this, 44), 1f);
        e3.setMargins(ThemeHelper.dp(this, 5), 0, 0, 0);
        row1.addView(btnJson, e1);
        row1.addView(btnXlsx, e2);
        row1.addView(btnCsv, e3);
        LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        r1Lp.setMargins(0, 0, 0, ThemeHelper.dp(this, 10));
        body.addView(row1, r1Lp);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        Button btnPdf = flatBtn("PDF", chipBg, text, border);
        btnPdf.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startExport("application/pdf", ".pdf", REQ_EXPORT_PDF);
            }
        });
        Button btnPng = flatBtn("PNG", chipBg, text, border);
        btnPng.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startExport("image/png", ".png", REQ_EXPORT_PNG);
            }
        });
        LinearLayout.LayoutParams b3 = new LinearLayout.LayoutParams(0, ThemeHelper.dp(this, 44), 1f);
        b3.setMargins(0, 0, ThemeHelper.dp(this, 5), 0);
        LinearLayout.LayoutParams b4 = new LinearLayout.LayoutParams(0, ThemeHelper.dp(this, 44), 1f);
        b4.setMargins(ThemeHelper.dp(this, 5), 0, 0, 0);
        row2.addView(btnPdf, b3);
        row2.addView(btnPng, b4);
        body.addView(row2);
        body.addView(noteText("PDF and PNG include the Khata logo and list totals at the bottom.", muted));
    }

    private TextView dateBox(int text, int border, int surface) {
        TextView tv = new TextView(this);
        tv.setTextColor(text);
        tv.setTextSize(13);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(ThemeHelper.box(this, surface, border, 8));
        tv.setPadding(ThemeHelper.dp(this, 10), ThemeHelper.dp(this, 11),
                ThemeHelper.dp(this, 10), ThemeHelper.dp(this, 11));
        Motion.pressScale(tv);
        return tv;
    }

    private int currentExportEntryCount() {
        KhataDb db = KhataDb.get(this);
        if (exportMode == EXPORT_ALL) {
            return db.getAllActiveEntries().size();
        }
        long[] r = exportRangeBounds(exportMode, exportAnchorMs);
        return db.getEntriesInRange(r[0], r[1]).size();
    }

    private void startExport(String mimeType, String ext, int reqCode) {
        if (exportMode != EXPORT_ALL) {
            long[] r = exportRangeBounds(exportMode, exportAnchorMs);
            if (Format.isFutureDay(r[0])) {
                Toast.makeText(this, "Future dates cannot be exported", Toast.LENGTH_SHORT).show();
                return;
            }
        }
        if (currentExportEntryCount() == 0) {
            Toast.makeText(this, "No entries found for " + exportPeriodLabel(), Toast.LENGTH_SHORT).show();
            return;
        }
        launchCreateDoc(mimeType, exportFileStem() + ext, reqCode);
    }

    private void refreshExportRangeUi() {
        if (exportMode == EXPORT_ALL) {
            navRangeRow.setVisibility(View.GONE);
            tvDayBox.setVisibility(View.GONE);
            customRangeRow.setVisibility(View.GONE);
            btnToggleCustom.setText("Custom range");
        } else if (exportMode == EXPORT_DAY) {
            navRangeRow.setVisibility(View.GONE);
            customRangeRow.setVisibility(View.GONE);
            tvDayBox.setVisibility(View.VISIBLE);
            tvDayBox.setText(exportPeriodLabel() + "  ▾");
            btnToggleCustom.setText("Custom range");
        } else if (exportMode == EXPORT_CUSTOM) {
            navRangeRow.setVisibility(View.GONE);
            tvDayBox.setVisibility(View.GONE);
            customRangeRow.setVisibility(View.VISIBLE);
            tvCustomFrom.setText("From: " + Format.dayHeader(this, exportCustomStartMs));
            tvCustomTo.setText("To: " + Format.dayHeader(this, exportCustomEndMs));
            btnToggleCustom.setText("Presets");
        } else {
            tvDayBox.setVisibility(View.GONE);
            customRangeRow.setVisibility(View.GONE);
            navRangeRow.setVisibility(View.VISIBLE);
            tvExportLabel.setText(exportPeriodLabel());
            boolean allowNext = canExportGoNext();
            btnExportNext.setEnabled(allowNext);
            btnExportNext.setAlpha(allowNext ? 1f : 0.3f);
            btnToggleCustom.setText("Custom range");
        }
        int count = currentExportEntryCount();
        if (count == 0) {
            tvExportCount.setText("No entries in this range");
            tvExportCount.setTextColor(ThemeHelper.color(this, R.attr.khataExpense));
        } else {
            tvExportCount.setText(count + (count == 1 ? " entry selected" : " entries selected"));
            tvExportCount.setTextColor(ThemeHelper.color(this, R.attr.khataMuted));
        }
    }

    private void pickSingleExportDay() {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(exportAnchorMs);
        DatePickerDialog dpd = new DatePickerDialog(this, new DatePickerDialog.OnDateSetListener() {
            @Override
            public void onDateSet(DatePicker view, int year, int month, int dayOfMonth) {
                Calendar c = Calendar.getInstance();
                c.set(year, month, dayOfMonth, 12, 0, 0);
                c.set(Calendar.MILLISECOND, 0);
                long picked = c.getTimeInMillis();
                if (Format.isFutureDay(picked)) {
                    Toast.makeText(SettingsActivity.this, "Future dates are not allowed", Toast.LENGTH_SHORT).show();
                    return;
                }
                exportAnchorMs = picked;
                refreshExportRangeUi();
            }
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH));
        dpd.getDatePicker().setMaxDate(System.currentTimeMillis());
        dpd.show();
    }

    private void pickCustomExportDate(final boolean isFrom) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(isFrom ? exportCustomStartMs : exportCustomEndMs);
        DatePickerDialog dpd = new DatePickerDialog(this, new DatePickerDialog.OnDateSetListener() {
            @Override
            public void onDateSet(DatePicker view, int year, int month, int dayOfMonth) {
                Calendar c = Calendar.getInstance();
                c.set(year, month, dayOfMonth, 0, 0, 0);
                c.set(Calendar.MILLISECOND, 0);
                long picked = c.getTimeInMillis();
                if (Format.isFutureDay(picked)) {
                    Toast.makeText(SettingsActivity.this, "Future dates are not allowed", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (isFrom) {
                    exportCustomStartMs = picked;
                    if (exportCustomStartMs > exportCustomEndMs) exportCustomEndMs = picked;
                } else {
                    exportCustomEndMs = picked;
                    if (exportCustomEndMs < exportCustomStartMs) exportCustomStartMs = picked;
                }
                refreshExportRangeUi();
            }
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH));
        dpd.getDatePicker().setMaxDate(System.currentTimeMillis());
        dpd.show();
    }

    private long initExportAnchor(String mk) {
        if (!Format.isEmpty(mk) && !mk.equals(Format.currentMonthKey())) {
            int y = Integer.parseInt(mk.substring(0, 4));
            int m = Integer.parseInt(mk.substring(5, 7)) - 1;
            Calendar c = Calendar.getInstance();
            c.clear();
            c.set(y, m, 15, 12, 0, 0);
            return c.getTimeInMillis();
        }
        return System.currentTimeMillis();
    }

    private long startOfDayMs(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private long[] exportRangeBounds(int mode, long anchor) {
        Calendar s = Calendar.getInstance();
        s.setTimeInMillis(startOfDayMs(anchor));
        if (mode == EXPORT_DAY) {
            long start = s.getTimeInMillis();
            s.add(Calendar.DAY_OF_MONTH, 1);
            return new long[]{start, s.getTimeInMillis()};
        }
        if (mode == EXPORT_WEEK) {
            int dow = s.get(Calendar.DAY_OF_WEEK);
            int daysFromMon = (dow == Calendar.SUNDAY) ? 6 : (dow - Calendar.MONDAY);
            s.add(Calendar.DAY_OF_MONTH, -daysFromMon);
            long start = s.getTimeInMillis();
            s.add(Calendar.DAY_OF_MONTH, 7);
            return new long[]{start, s.getTimeInMillis()};
        }
        if (mode == EXPORT_YEAR) {
            s.set(Calendar.MONTH, Calendar.JANUARY);
            s.set(Calendar.DAY_OF_MONTH, 1);
            long start = s.getTimeInMillis();
            s.add(Calendar.YEAR, 1);
            return new long[]{start, s.getTimeInMillis()};
        }
        if (mode == EXPORT_CUSTOM) {
            long start = startOfDayMs(exportCustomStartMs);
            Calendar end = Calendar.getInstance();
            end.setTimeInMillis(startOfDayMs(exportCustomEndMs));
            end.add(Calendar.DAY_OF_MONTH, 1);
            return new long[]{start, end.getTimeInMillis()};
        }
        s.set(Calendar.DAY_OF_MONTH, 1);
        long start = s.getTimeInMillis();
        s.add(Calendar.MONTH, 1);
        return new long[]{start, s.getTimeInMillis()};
    }

    private void shiftExportAnchor(int delta) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(exportAnchorMs);
        if (exportMode == EXPORT_DAY) c.add(Calendar.DAY_OF_MONTH, delta);
        else if (exportMode == EXPORT_WEEK) c.add(Calendar.DAY_OF_MONTH, delta * 7);
        else if (exportMode == EXPORT_YEAR) c.add(Calendar.YEAR, delta);
        else c.add(Calendar.MONTH, delta);
        exportAnchorMs = c.getTimeInMillis();
    }

    private void clampExportAnchor() {
        long now = System.currentTimeMillis();
        if (exportAnchorMs > now) exportAnchorMs = now;
    }

    private boolean canExportGoNext() {
        long[] cur = exportRangeBounds(exportMode, exportAnchorMs);
        long[] today = exportRangeBounds(exportMode, System.currentTimeMillis());
        return cur[0] < today[0];
    }

    private String exportPeriodLabel() {
        if (exportMode == EXPORT_ALL) return "All Data";
        long[] r = exportRangeBounds(exportMode, exportAnchorMs);
        if (exportMode == EXPORT_DAY) {
            return Format.dayKey(r[0]).equals(Format.dayKey(System.currentTimeMillis()))
                    ? "Today (" + Format.dayHeader(this, r[0]) + ")"
                    : Format.dayHeader(this, r[0]);
        }
        if (exportMode == EXPORT_WEEK) {
            Calendar end = Calendar.getInstance();
            end.setTimeInMillis(r[0]);
            end.add(Calendar.DAY_OF_MONTH, 6);
            if (Prefs.useBsCalendar(this)) {
                int[] ebs = BsCalendar.toBs(end.getTimeInMillis());
                String yr = ebs == null ? "" : (" " + ebs[0]);
                return BsCalendar.formatDayMonth(r[0]) + " – " + BsCalendar.formatDayMonth(end.getTimeInMillis()) + yr;
            }
            SimpleDateFormat fmt = new SimpleDateFormat("dd MMM", Locale.US);
            SimpleDateFormat yr = new SimpleDateFormat("yyyy", Locale.US);
            return fmt.format(new Date(r[0])) + " – " + fmt.format(end.getTime()) + " " + yr.format(end.getTime());
        }
        if (exportMode == EXPORT_YEAR) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(r[0]);
            return Prefs.useBsCalendar(this)
                    ? BsCalendar.yearLabelForAdYear(c.get(Calendar.YEAR))
                    : String.valueOf(c.get(Calendar.YEAR));
        }
        if (exportMode == EXPORT_CUSTOM) {
            return Format.dateIso(exportCustomStartMs) + " to " + Format.dateIso(exportCustomEndMs);
        }
        return Format.monthLabel(this, Format.monthKey(r[0]));
    }

    private String exportFileStem() {
        if (exportMode == EXPORT_ALL) return "khata-all";
        long[] r = exportRangeBounds(exportMode, exportAnchorMs);
        if (exportMode == EXPORT_DAY) return "khata-" + Format.dateIso(r[0]);
        if (exportMode == EXPORT_WEEK) return "khata-week-" + Format.dateIso(r[0]);
        if (exportMode == EXPORT_YEAR) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(r[0]);
            return "khata-" + c.get(Calendar.YEAR);
        }
        if (exportMode == EXPORT_CUSTOM) {
            return "khata-" + Format.dateIso(exportCustomStartMs) + "_" + Format.dateIso(exportCustomEndMs);
        }
        return "khata-" + Format.monthKey(r[0]);
    }

    private void buildAccountPage(LinearLayout body) {
        accountContainer = new LinearLayout(this);
        accountContainer.setOrientation(LinearLayout.VERTICAL);
        body.addView(accountContainer);
    }

    private void buildCategoriesPage(LinearLayout body) {
        int bg = ThemeHelper.color(this, R.attr.khataBg);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int accent = ThemeHelper.color(this, R.attr.khataAccent);
        int onAccent = ThemeHelper.color(this, R.attr.khataOnAccent);
        int chipBg = ThemeHelper.color(this, R.attr.khataChipBg);

        catSeg = new Motion.SegmentedBar(
                this,
                new String[]{getString(R.string.expense), getString(R.string.income)},
                Models.TYPE_EXPENSE.equals(catType) ? 0 : 1,
                chipBg, 0, 8, accent, 6, 3, onAccent, muted, 13);
        catSeg.setOnSelectListener(new Motion.SegmentedBar.OnSelectListener() {
            @Override
            public void onSelect(int index, View itemView) {
                catType = index == 0 ? Models.TYPE_EXPENSE : Models.TYPE_INCOME;
                renderCategories();
            }
        });
        LinearLayout.LayoutParams cSegLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 44));
        cSegLp.setMargins(0, 0, 0, ThemeHelper.dp(this, 10));
        body.addView(catSeg, cSegLp);

        final String[] newCatIcon = {CategoryIcons.guessIcon("", catType)};
        final boolean[] manualCatIcon = {false};

        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        addRow.setPadding(0, ThemeHelper.dp(this, 2), 0, ThemeHelper.dp(this, 12));

        final android.widget.FrameLayout iconPreview = new android.widget.FrameLayout(this);
        iconPreview.addView(UiKit.categoryBadge(this, newCatIcon[0], 40));
        Motion.pressScale(iconPreview);
        iconPreview.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissSheet();
                activeSheet = UiKit.showIconPickerSheet(SettingsActivity.this, newCatIcon[0],
                        new UiKit.OnIconPickedListener() {
                            @Override
                            public void onPicked(String iconKey) {
                                manualCatIcon[0] = true;
                                newCatIcon[0] = iconKey;
                                iconPreview.removeAllViews();
                                iconPreview.addView(UiKit.categoryBadge(SettingsActivity.this, iconKey, 40));
                            }
                        });
            }
        });
        LinearLayout.LayoutParams ipLp = new LinearLayout.LayoutParams(
                ThemeHelper.dp(this, 40), ThemeHelper.dp(this, 40));
        ipLp.setMargins(0, 0, ThemeHelper.dp(this, 8), 0);
        addRow.addView(iconPreview, ipLp);

        final EditText etNewCat = inputField("New category name", bg, border, text, muted);
        etNewCat.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(android.text.Editable s) {
                if (manualCatIcon[0]) return;
                String guessed = CategoryIcons.guessIcon(s.toString(), catType);
                if (!guessed.equals(newCatIcon[0])) {
                    newCatIcon[0] = guessed;
                    iconPreview.removeAllViews();
                    iconPreview.addView(UiKit.categoryBadge(SettingsActivity.this, guessed, 40));
                }
            }
        });
        addRow.addView(etNewCat, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button btnAddCat = flatBtn("Add", accent, onAccent, 0);
        btnAddCat.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String name = etNewCat.getText().toString().trim();
                if (name.isEmpty()) return;
                KhataDb.get(SettingsActivity.this).addCategory(name, catType, newCatIcon[0]);
                etNewCat.setText("");
                manualCatIcon[0] = false;
                newCatIcon[0] = CategoryIcons.guessIcon("", catType);
                iconPreview.removeAllViews();
                iconPreview.addView(UiKit.categoryBadge(SettingsActivity.this, newCatIcon[0], 40));
                renderCategories();
                SyncManager.syncAsync(SettingsActivity.this, null);
            }
        });
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                ThemeHelper.dp(this, 76), ThemeHelper.dp(this, 44));
        aLp.setMargins(ThemeHelper.dp(this, 8), 0, 0, 0);
        addRow.addView(btnAddCat, aLp);
        body.addView(addRow);

        catList = new LinearLayout(this);
        catList.setOrientation(LinearLayout.VERTICAL);
        body.addView(catList);
    }

    private void renderAccountCard() {
        accountContainer.removeAllViews();
        int bg = ThemeHelper.color(this, R.attr.khataBg);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int accent = ThemeHelper.color(this, R.attr.khataAccent);
        int onAccent = ThemeHelper.color(this, R.attr.khataOnAccent);
        int chipBg = ThemeHelper.color(this, R.attr.khataChipBg);

        int pending = KhataDb.get(this).countPendingChanges() + (Prefs.isBudgetSyncPending(this) ? 1 : 0);
        String pendingLabel = pending + " pending local change" + (pending == 1 ? "" : "s");
        long lastExport = Prefs.getLastExportMs(this);
        String exportHint = lastExport > 0L
                ? "Last local export: " + Format.dateTimeIso(lastExport)
                : "No local export yet — export JSON in Import & Export as a backup.";

        if (Prefs.isCloudConfigured(this)) {
            String dbId = Prefs.getD1DatabaseId(this);
            String shortDb = dbId.length() > 13 ? dbId.substring(0, 8) + "…" + dbId.substring(dbId.length() - 4) : dbId;

            TextView titleTv = new TextView(this);
            titleTv.setText("Cloudflare D1 connected");
            titleTv.setTextColor(text);
            titleTv.setTextSize(16);
            titleTv.setTypeface(Typeface.DEFAULT_BOLD);
            titleTv.setPadding(ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 8), 0, 0);
            accountContainer.addView(titleTv);

            TextView idTv = new TextView(this);
            idTv.setText("Database: " + shortDb);
            idTv.setTextColor(muted);
            idTv.setTextSize(12.5f);
            idTv.setPadding(ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 3), 0, 0);
            accountContainer.addView(idTv);

            final TextView statusTv = new TextView(this);
            statusTv.setText(Prefs.getLastSyncStatus(this) + " · " + pendingLabel);
            statusTv.setTextColor(muted);
            statusTv.setTextSize(12.5f);
            statusTv.setPadding(ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 3), 0, ThemeHelper.dp(this, 18));
            accountContainer.addView(statusTv);

            LinearLayout btns = new LinearLayout(this);
            btns.setOrientation(LinearLayout.HORIZONTAL);
            Button btnDisconnect = flatBtn("Disconnect", chipBg, text, border);
            btnDisconnect.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dismissSheet();
                    activeSheet = UiKit.showConfirmSheet(
                            SettingsActivity.this,
                            "Disconnect Cloudflare D1?",
                            "Removes saved D1 credentials from this device. Your local entries and remote database stay intact.",
                            "Disconnect",
                            false,
                            new Runnable() {
                                @Override
                                public void run() {
                                    SyncManager.disconnect(SettingsActivity.this);
                                    renderAccountCard();
                                    Toast.makeText(SettingsActivity.this, "Disconnected. Local data kept.", Toast.LENGTH_SHORT).show();
                                }
                            });
                }
            });
            Button btnSyncNow = flatBtn("Sync now", accent, onAccent, 0);
            btnSyncNow.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    statusTv.setText("Syncing...");
                    SyncManager.syncAsync(SettingsActivity.this, new SyncManager.Callback() {
                        @Override
                        public void onComplete(boolean ok, String message) {
                            if (isFinishing() || isDestroyed()) return;
                            renderAccountCard();
                            Toast.makeText(SettingsActivity.this, ok ? "Synced" : message, Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            });
            LinearLayout.LayoutParams s1 = new LinearLayout.LayoutParams(0, ThemeHelper.dp(this, 46), 1f);
            s1.setMargins(0, 0, ThemeHelper.dp(this, 6), 0);
            LinearLayout.LayoutParams s2 = new LinearLayout.LayoutParams(0, ThemeHelper.dp(this, 46), 1f);
            s2.setMargins(ThemeHelper.dp(this, 6), 0, 0, 0);
            btns.addView(btnDisconnect, s1);
            btns.addView(btnSyncNow, s2);
            accountContainer.addView(btns);
            accountContainer.addView(noteText("Token is encrypted with Android Keystore. Entries, categories, budgets, and loans sync automatically when online.", muted));
            accountContainer.addView(noteText(exportHint, muted));
            return;
        }

        TextView headTv = new TextView(this);
        headTv.setText("Local storage only · " + pendingLabel);
        headTv.setTextColor(muted);
        headTv.setTextSize(13);
        headTv.setPadding(ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 8), 0, ThemeHelper.dp(this, 10));
        accountContainer.addView(headTv);

        accountContainer.addView(noteText("Connect your own Cloudflare D1 database (no account needed). Tables are created automatically.", muted));

        final EditText etAccountId = inputField("Cloudflare Account ID (32-char hex)", bg, border, text, muted);
        etAccountId.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        LinearLayout.LayoutParams f1 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        f1.setMargins(0, ThemeHelper.dp(this, 12), 0, ThemeHelper.dp(this, 8));
        accountContainer.addView(etAccountId, f1);

        final EditText etDbId = inputField("D1 Database ID (UUID)", bg, border, text, muted);
        etDbId.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        LinearLayout.LayoutParams f2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        f2.setMargins(0, 0, 0, ThemeHelper.dp(this, 8));
        accountContainer.addView(etDbId, f2);

        final EditText etToken = inputField("API Token (Account -> D1 -> Edit)", bg, border, text, muted);
        etToken.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout.LayoutParams f3 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        f3.setMargins(0, 0, 0, ThemeHelper.dp(this, 12));
        accountContainer.addView(etToken, f3);

        final Button btnConnect = flatBtn("Test & Save", accent, onAccent, 0);
        btnConnect.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final String acc = etAccountId.getText().toString().trim();
                final String dbId = etDbId.getText().toString().trim();
                final String tok = etToken.getText().toString().trim();
                String err = SyncManager.validateConfig(acc, dbId, tok);
                if (!err.isEmpty()) {
                    Toast.makeText(SettingsActivity.this, err, Toast.LENGTH_SHORT).show();
                    return;
                }
                btnConnect.setEnabled(false);
                btnConnect.setText("Connecting...");
                SyncManager.connectAsync(SettingsActivity.this, acc, dbId, tok, new SyncManager.Callback() {
                    @Override
                    public void onComplete(boolean ok, String message) {
                        if (isFinishing() || isDestroyed()) return;
                        btnConnect.setEnabled(true);
                        btnConnect.setText("Test & Save");
                        Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
                        if (ok) {
                            etToken.setText("");
                            renderAccountCard();
                        }
                    }
                });
            }
        });
        accountContainer.addView(btnConnect, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ThemeHelper.dp(this, 46)));
        accountContainer.addView(noteText("Use a custom API token scoped to D1: Edit only — never a Global API Key. Stored encrypted via Android Keystore.", muted));
        accountContainer.addView(noteText(exportHint, muted));
    }

    private void renderCategories() {
        int text = ThemeHelper.color(this, R.attr.khataText);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int expenseColor = ThemeHelper.color(this, R.attr.khataExpense);

        catSeg.select(Models.TYPE_EXPENSE.equals(catType) ? 0 : 1, true, false);

        catList.removeAllViews();
        final List<Category> cats = KhataDb.get(this).getCategories(catType);
        for (int i = 0; i < cats.size(); i++) {
            final Category c = cats.get(i);
            if (i > 0) catList.addView(UiKit.hairline(this, border));
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 11),
                    ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 11));

            View badge = UiKit.categoryBadge(this, c.icon, 34);
            Motion.pressScale(badge);
            badge.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dismissSheet();
                    activeSheet = UiKit.showIconPickerSheet(SettingsActivity.this, c.icon,
                            new UiKit.OnIconPickedListener() {
                                @Override
                                public void onPicked(String iconKey) {
                                    KhataDb.get(SettingsActivity.this).updateCategoryIcon(c.id, iconKey);
                                    renderCategories();
                                    SyncManager.syncAsync(SettingsActivity.this, null);
                                }
                            });
                }
            });
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ThemeHelper.dp(this, 34), ThemeHelper.dp(this, 34));
            bLp.setMargins(0, 0, ThemeHelper.dp(this, 12), 0);
            row.addView(badge, bLp);

            TextView name = new TextView(this);
            name.setText(c.name);
            name.setTextColor(text);
            name.setTextSize(15);
            row.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            if (cats.size() > 1) {
                TextView del = new TextView(this);
                del.setText("Remove");
                del.setTextColor(expenseColor);
                del.setTextSize(12.5f);
                del.setPadding(ThemeHelper.dp(this, 8), ThemeHelper.dp(this, 4),
                        ThemeHelper.dp(this, 4), ThemeHelper.dp(this, 4));
                Motion.pressScale(del);
                del.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        KhataDb.get(SettingsActivity.this).deleteCategory(c.id);
                        renderCategories();
                        SyncManager.syncAsync(SettingsActivity.this, null);
                    }
                });
                row.addView(del);
            }
            catList.addView(row);
        }
    }

    private void launchCreateDoc(String mimeType, String fileName, int reqCode) {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mimeType);
        i.putExtra(Intent.EXTRA_TITLE, fileName);
        startActivityForResult(i, reqCode);
    }

    private void syncLockControls() {
        if (appLockToggle != null) {
            appLockToggle.setChecked(AppLock.isEnabled(this), true);
        }
        if (bioToggle != null) {
            bioToggle.setChecked(AppLock.canUseBiometric(this), true);
        }
        if (pinStatusTv != null) {
            pinStatusTv.setText(AppLock.hasPin(this) ? "On" : "Set up");
        }
    }

    @Override
    protected void onActivityResult(final int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_ENABLE_LOCK || requestCode == REQ_SETUP_PIN_ENABLE_LOCK) {
            if (resultCode == RESULT_OK) {
                AppLock.setEnabled(this, true);
                AppLock.applySecureFlag(this);
                Toast.makeText(this, "App lock enabled", Toast.LENGTH_SHORT).show();
            }
            syncLockControls();
            return;
        }
        if (requestCode == REQ_DISABLE_LOCK) {
            if (resultCode == RESULT_OK) {
                AppLock.setEnabled(this, false);
                AppLock.applySecureFlag(this);
                Toast.makeText(this, "App lock disabled", Toast.LENGTH_SHORT).show();
            }
            syncLockControls();
            return;
        }
        if (requestCode == REQ_ENABLE_BIO) {
            if (resultCode == RESULT_OK) {
                AppLock.setBiometricEnabled(this, true);
                Toast.makeText(this, "Fingerprint / device lock enabled", Toast.LENGTH_SHORT).show();
            }
            syncLockControls();
            return;
        }
        if (requestCode == REQ_DISABLE_BIO) {
            if (resultCode == RESULT_OK) {
                AppLock.setBiometricEnabled(this, false);
                Toast.makeText(this, "Fingerprint / device lock turned off", Toast.LENGTH_SHORT).show();
            }
            syncLockControls();
            return;
        }
        if (requestCode == REQ_SET_PIN) {
            if (resultCode == RESULT_OK) {
                Toast.makeText(this, "Khata PIN saved", Toast.LENGTH_SHORT).show();
            }
            syncLockControls();
            return;
        }
        if (requestCode == REQ_VERIFY_CHANGE_PIN) {
            if (resultCode == RESULT_OK) {
                Intent i = new Intent(this, LockActivity.class);
                i.putExtra(LockActivity.EXTRA_MODE, LockActivity.MODE_SET_PIN);
                startActivityForResult(i, REQ_SET_PIN);
            }
            return;
        }
        if (requestCode == REQ_VERIFY_REMOVE_PIN) {
            if (resultCode == RESULT_OK) {
                AppLock.clearPin(this);
                Toast.makeText(this, "Khata PIN removed", Toast.LENGTH_SHORT).show();
            }
            syncLockControls();
            return;
        }
        if (requestCode == REQ_IMPORT_FILE) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
            final Uri importUri = data.getData();
            new Thread(new Runnable() {
                @Override
                public void run() {
                    String msg;
                    try (InputStream in = getContentResolver().openInputStream(importUri)) {
                        if (in == null) throw new IllegalStateException("Cannot open selected file");
                        Importer.Result res = Importer.importStream(in, KhataDb.get(SettingsActivity.this));
                        SyncManager.syncAsync(SettingsActivity.this, null);
                        msg = res.summary();
                    } catch (Exception e) {
                        msg = "Import failed: " + (e.getMessage() == null ? "error" : e.getMessage());
                    }
                    final String finalMsg = msg;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(SettingsActivity.this, finalMsg, Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }).start();
            return;
        }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        final int mode = exportMode;
        final long[] bounds = exportRangeBounds(mode, exportAnchorMs);
        final String periodLabel = exportPeriodLabel();

        new Thread(new Runnable() {
            @Override
            public void run() {
                String msg;
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) throw new IllegalStateException("Cannot open output file");
                    KhataDb db = KhataDb.get(SettingsActivity.this);
                    List<Entry> entries = (mode == EXPORT_ALL)
                            ? db.getAllActiveEntries()
                            : db.getEntriesInRange(bounds[0], bounds[1]);
                    long now = System.currentTimeMillis();
                    if (requestCode == REQ_EXPORT_JSON) {
                        Exporter.writeJson(out, db.getCategories(null), entries, now);
                        msg = "Exported " + entries.size() + " entries as JSON";
                    } else if (requestCode == REQ_EXPORT_XLSX) {
                        Exporter.writeXlsx(out, entries);
                        msg = "Exported " + entries.size() + " entries as Excel (.xlsx)";
                    } else if (requestCode == REQ_EXPORT_CSV) {
                        Exporter.writeCsv(out, entries);
                        msg = "Exported " + entries.size() + " entries as CSV";
                    } else if (requestCode == REQ_EXPORT_PDF) {
                        StatementExporter.writePdf(out, periodLabel, entries, now);
                        msg = "Exported " + entries.size() + " entries as PDF";
                    } else {
                        StatementExporter.writePng(out, periodLabel, entries, now);
                        msg = "Exported " + entries.size() + " entries as PNG";
                    }
                    Prefs.setLastExportMs(SettingsActivity.this, now);
                } catch (Exception e) {
                    msg = "Export failed: " + (e.getMessage() == null ? "error" : e.getMessage());
                }
                final String finalMsg = msg;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(SettingsActivity.this, finalMsg, Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }).start();
    }

    private TextView noteText(String text, int color) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(12);
        tv.setPadding(ThemeHelper.dp(this, 2), ThemeHelper.dp(this, 12), ThemeHelper.dp(this, 2), 0);
        return tv;
    }

    private Button flatBtn(String text, int bg, int fg, int border) {
        return UiKit.flatBtn(this, text, bg, fg, border, 13, 8);
    }

    private EditText inputField(String hint, int bg, int border, int text, int muted) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(muted);
        et.setTextColor(text);
        et.setTextSize(14);
        et.setSingleLine(true);
        et.setBackground(ThemeHelper.box(this, bg, border, 8));
        et.setPadding(ThemeHelper.dp(this, 12), ThemeHelper.dp(this, 11),
                ThemeHelper.dp(this, 12), ThemeHelper.dp(this, 11));
        return et;
    }
}
