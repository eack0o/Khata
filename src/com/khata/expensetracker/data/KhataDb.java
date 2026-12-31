package com.khata.expensetracker.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.khata.expensetracker.data.Models.Category;
import com.khata.expensetracker.data.Models.CategoryTotal;
import com.khata.expensetracker.data.Models.Entry;
import com.khata.expensetracker.data.Models.Loan;
import com.khata.expensetracker.data.Models.MonthSummary;
import com.khata.expensetracker.data.Models.MonthTotal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Local SQLite store. Source of truth on disk; syncs changes asynchronously to Cloudflare D1. */
public final class KhataDb extends SQLiteOpenHelper {
    private static final String DB_NAME = "khata.db";
    private static final int DB_VERSION = 6;

    private static volatile KhataDb instance;

    public static KhataDb get(Context ctx) {
        if (instance == null) {
            synchronized (KhataDb.class) {
                if (instance == null) {
                    instance = new KhataDb(ctx.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private KhataDb(Context ctx) {
        super(ctx, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(
            "CREATE TABLE categories ("
            + "id TEXT PRIMARY KEY,"
            + "name TEXT NOT NULL,"
            + "type TEXT NOT NULL CHECK (type IN ('expense','income')),"
            + "bucket TEXT NOT NULL DEFAULT 'wants',"
            + "icon TEXT NOT NULL DEFAULT 'tag',"
            + "sort_order INTEGER NOT NULL DEFAULT 0,"
            + "updated_at_ms INTEGER NOT NULL,"
            + "deleted_at_ms INTEGER,"
            + "sync_state TEXT NOT NULL DEFAULT 'pending'"
            + ")"
        );
        db.execSQL(
            "CREATE TABLE entries ("
            + "id TEXT PRIMARY KEY,"
            + "type TEXT NOT NULL CHECK (type IN ('expense','income')),"
            + "amount_paisa INTEGER NOT NULL CHECK (amount_paisa >= 0),"
            + "charge_paisa INTEGER NOT NULL DEFAULT 0 CHECK (charge_paisa >= 0),"
            + "category_id TEXT NOT NULL,"
            + "date_ms INTEGER NOT NULL,"
            + "month_key TEXT NOT NULL,"
            + "remarks TEXT NOT NULL DEFAULT '',"
            + "source TEXT NOT NULL DEFAULT 'manual' CHECK (source IN ('manual','pdf')),"
            + "provider TEXT NOT NULL DEFAULT 'cash',"
            + "ref_no TEXT,"
            + "updated_at_ms INTEGER NOT NULL,"
            + "deleted_at_ms INTEGER,"
            + "sync_state TEXT NOT NULL DEFAULT 'pending'"
            + ")"
        );
        db.execSQL("CREATE INDEX idx_entries_month ON entries(month_key)");
        db.execSQL("CREATE INDEX idx_entries_ref ON entries(ref_no)");
        db.execSQL("CREATE INDEX idx_entries_sync ON entries(sync_state)");
        db.execSQL("CREATE INDEX idx_categories_sync ON categories(sync_state)");
        createLoansTable(db);

        seedDefaults(db);
    }

    private void createLoansTable(SQLiteDatabase db) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS loans ("
            + "id TEXT PRIMARY KEY,"
            + "direction TEXT NOT NULL CHECK (direction IN ('lent','borrowed')),"
            + "person TEXT NOT NULL,"
            + "amount_paisa INTEGER NOT NULL CHECK (amount_paisa > 0),"
            + "date_ms INTEGER NOT NULL,"
            + "note TEXT NOT NULL DEFAULT '',"
            + "settled_at_ms INTEGER,"
            + "updated_at_ms INTEGER NOT NULL,"
            + "deleted_at_ms INTEGER,"
            + "sync_state TEXT NOT NULL DEFAULT 'pending'"
            + ")"
        );
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_loans_sync ON loans(sync_state)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE entries ADD COLUMN charge_paisa INTEGER NOT NULL DEFAULT 0");
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE categories ADD COLUMN bucket TEXT NOT NULL DEFAULT 'wants'");
            backfillCategoryBuckets(db);
            insertSeedCategory(db, "cat-exp-savings", "Savings", Models.TYPE_EXPENSE,
                    Models.BUCKET_SAVINGS, 6, 1700000000000L);
        }
        if (oldVersion < 4) {
            createLoansTable(db);
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE entries ADD COLUMN provider TEXT NOT NULL DEFAULT 'cash'");
        }
        if (oldVersion < 6) {
            db.execSQL("ALTER TABLE categories ADD COLUMN icon TEXT NOT NULL DEFAULT 'tag'");
            backfillCategoryIcons(db);
        }
    }

    private void backfillCategoryIcons(SQLiteDatabase db) {
        try (Cursor c = db.rawQuery("SELECT id, name, type FROM categories", null)) {
            while (c.moveToNext()) {
                String id = c.getString(0);
                String name = c.getString(1);
                String type = c.getString(2);
                ContentValues cv = new ContentValues();
                cv.put("icon", CategoryIcons.guessIcon(name, type));
                db.update("categories", cv, "id=?", new String[]{id});
            }
        }
    }

    private void backfillCategoryBuckets(SQLiteDatabase db) {
        try (Cursor c = db.rawQuery("SELECT id, name, type FROM categories", null)) {
            while (c.moveToNext()) {
                String id = c.getString(0);
                String name = c.getString(1);
                String type = c.getString(2);
                String bucket = Models.TYPE_EXPENSE.equals(type)
                        ? CategoryBuckets.classify(name)
                        : Models.BUCKET_WANTS;
                ContentValues cv = new ContentValues();
                cv.put("bucket", bucket);
                db.update("categories", cv, "id=?", new String[]{id});
            }
        }
    }

    private void seedDefaults(SQLiteDatabase db) {
        // Fixed IDs prevent duplicates when syncing across fresh installs.
        long base = 1700000000000L;
        String[][] exp = {
            {"cat-exp-food", "Food", Models.BUCKET_NEEDS},
            {"cat-exp-travel", "Travel", Models.BUCKET_NEEDS},
            {"cat-exp-bills", "Bills", Models.BUCKET_NEEDS},
            {"cat-exp-health", "Health", Models.BUCKET_NEEDS},
            {"cat-exp-shopping", "Shopping", Models.BUCKET_WANTS},
            {"cat-exp-hobbies", "Hobbies", Models.BUCKET_WANTS},
            {"cat-exp-savings", "Savings", Models.BUCKET_SAVINGS},
            {"cat-exp-other", "Other", Models.BUCKET_WANTS}
        };
        String[][] inc = {
            {"cat-inc-salary", "Salary"},
            {"cat-inc-freelance", "Freelance"},
            {"cat-inc-refund", "Refund"},
            {"cat-inc-other", "Other"}
        };
        for (int i = 0; i < exp.length; i++) {
            insertSeedCategory(db, exp[i][0], exp[i][1], Models.TYPE_EXPENSE, exp[i][2], i, base);
        }
        for (int i = 0; i < inc.length; i++) {
            insertSeedCategory(db, inc[i][0], inc[i][1], Models.TYPE_INCOME, Models.BUCKET_WANTS, i, base);
        }
    }

    private void insertSeedCategory(SQLiteDatabase db, String id, String name, String type, String bucket, int order, long updatedAt) {
        ContentValues cv = new ContentValues();
        cv.put("id", id);
        cv.put("name", name);
        cv.put("type", type);
        cv.put("bucket", bucket);
        cv.put("icon", CategoryIcons.guessIcon(name, type));
        cv.put("sort_order", order);
        cv.put("updated_at_ms", updatedAt);
        cv.put("sync_state", Models.SYNC_PENDING);
        db.insertWithOnConflict("categories", null, cv, SQLiteDatabase.CONFLICT_IGNORE);
    }

    // --- Categories ---

    public List<Category> getCategories(String type) {
        List<Category> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        String sql = type == null
                ? "SELECT * FROM categories WHERE deleted_at_ms IS NULL ORDER BY type, sort_order, name"
                : "SELECT * FROM categories WHERE deleted_at_ms IS NULL AND type=? ORDER BY sort_order, name";
        String[] args = type == null ? null : new String[]{type};
        try (Cursor c = db.rawQuery(sql, args)) {
            while (c.moveToNext()) out.add(readCategory(c));
        }
        return out;
    }

    public Category addCategory(String name, String type) {
        return addCategory(name, type, null);
    }

    public Category addCategory(String name, String type, String icon) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty()) return null;
        if (!Models.TYPE_EXPENSE.equals(type) && !Models.TYPE_INCOME.equals(type)) return null;

        SQLiteDatabase db = getWritableDatabase();
        int nextOrder = 0;
        try (Cursor c = db.rawQuery("SELECT COALESCE(MAX(sort_order), -1) + 1 FROM categories WHERE type=?", new String[]{type})) {
            if (c.moveToFirst()) nextOrder = c.getInt(0);
        }
        Category cat = new Category();
        cat.id = "cat-" + UUID.randomUUID().toString();
        cat.name = clean;
        cat.type = type;
        cat.bucket = Models.TYPE_EXPENSE.equals(type) ? CategoryBuckets.classify(clean) : Models.BUCKET_WANTS;
        cat.icon = Format.isEmpty(icon) ? CategoryIcons.guessIcon(clean, type) : CategoryIcons.normalize(icon);
        cat.sortOrder = nextOrder;
        cat.updatedAtMs = System.currentTimeMillis();
        cat.deletedAtMs = null;
        cat.syncState = Models.SYNC_PENDING;

        ContentValues cv = categoryValues(cat);
        db.insertOrThrow("categories", null, cv);
        return cat;
    }

    public boolean updateCategoryIcon(String id, String icon) {
        SQLiteDatabase db = getWritableDatabase();
        long prev = getRowUpdatedAt(db, "categories", id);
        long now = Math.max(System.currentTimeMillis(), prev + 1L);
        ContentValues cv = new ContentValues();
        cv.put("icon", CategoryIcons.normalize(icon));
        cv.put("updated_at_ms", now);
        cv.put("sync_state", Models.SYNC_PENDING);
        return db.update("categories", cv, "id=?", new String[]{id}) > 0;
    }

    public boolean deleteCategory(String id) {
        SQLiteDatabase db = getWritableDatabase();
        String type = null;
        try (Cursor c = db.rawQuery("SELECT type FROM categories WHERE id=? AND deleted_at_ms IS NULL", new String[]{id})) {
            if (c.moveToFirst()) type = c.getString(0);
        }
        if (type == null) return false;
        int remaining = 0;
        try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM categories WHERE type=? AND deleted_at_ms IS NULL", new String[]{type})) {
            if (c.moveToFirst()) remaining = c.getInt(0);
        }
        if (remaining <= 1) return false;

        long prev = getRowUpdatedAt(db, "categories", id);
        long now = Math.max(System.currentTimeMillis(), prev + 1L);
        ContentValues cv = new ContentValues();
        cv.put("deleted_at_ms", now);
        cv.put("updated_at_ms", now);
        cv.put("sync_state", Models.SYNC_PENDING);
        return db.update("categories", cv, "id=?", new String[]{id}) > 0;
    }

    public String findCategoryIdByName(String name, String type) {
        if (Format.isEmpty(name)) return null;
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT id FROM categories WHERE LOWER(name)=LOWER(?) AND type=? AND deleted_at_ms IS NULL LIMIT 1",
                new String[]{name.trim(), type})) {
            if (c.moveToFirst()) return c.getString(0);
        }
        return null;
    }

    // --- Entries ---

    public boolean insertImportedCategory(Category cat) {
        SQLiteDatabase db = getWritableDatabase();
        if (Format.isEmpty(cat.id)) cat.id = "cat-" + UUID.randomUUID().toString();
        if (cat.updatedAtMs <= 0L) cat.updatedAtMs = System.currentTimeMillis();
        cat.bucket = Models.TYPE_EXPENSE.equals(cat.type)
                ? CategoryBuckets.normalizeBucket(cat.bucket, cat.name)
                : Models.BUCKET_WANTS;
        cat.deletedAtMs = null;
        cat.syncState = Models.SYNC_PENDING;
        return db.insertWithOnConflict("categories", null, categoryValues(cat),
                SQLiteDatabase.CONFLICT_IGNORE) != -1L;
    }

    public boolean entryIdExists(String id) {
        if (Format.isEmpty(id)) return false;
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT 1 FROM entries WHERE id=? LIMIT 1", new String[]{id})) {
            return c.moveToFirst();
        }
    }

    public boolean hasMatchingEntry(String monthKey, String type, long amountPaisa, String remarks, long dateMs) {
        SQLiteDatabase db = getReadableDatabase();
        String day = Format.dateIso(dateMs);
        try (Cursor c = db.rawQuery(
                "SELECT date_ms, remarks FROM entries WHERE month_key=? AND type=? AND amount_paisa=? AND deleted_at_ms IS NULL",
                new String[]{monthKey, type, String.valueOf(amountPaisa)})) {
            String targetRem = remarks == null ? "" : remarks.trim();
            while (c.moveToNext()) {
                String existingDay = Format.dateIso(c.getLong(0));
                String existingRem = c.getString(1) == null ? "" : c.getString(1).trim();
                if (existingDay.equals(day) && existingRem.equals(targetRem)) return true;
            }
        }
        return false;
    }

    public boolean insertImportedEntry(Entry e) {
        SQLiteDatabase db = getWritableDatabase();
        if (Format.isEmpty(e.id)) e.id = UUID.randomUUID().toString();
        if (Format.isEmpty(e.source)) e.source = Models.SOURCE_MANUAL;
        e.provider = PaymentProviders.normalize(e.provider);
        if (e.remarks == null) e.remarks = "";
        e.monthKey = Format.monthKey(e.dateMs);
        if (e.updatedAtMs <= 0L) e.updatedAtMs = System.currentTimeMillis();
        e.deletedAtMs = null;
        e.syncState = Models.SYNC_PENDING;
        return db.insertWithOnConflict("entries", null, entryValues(e),
                SQLiteDatabase.CONFLICT_IGNORE) != -1L;
    }

    public Entry saveEntry(Entry e) {
        SQLiteDatabase db = getWritableDatabase();
        long now = System.currentTimeMillis();
        boolean isNew = Format.isEmpty(e.id);
        if (isNew) {
            e.id = UUID.randomUUID().toString();
            e.updatedAtMs = now;
        } else {
            long prev = getRowUpdatedAt(db, "entries", e.id);
            e.updatedAtMs = Math.max(now, prev + 1L);
        }
        if (Format.isEmpty(e.source)) e.source = Models.SOURCE_MANUAL;
        e.provider = PaymentProviders.normalize(e.provider);
        if (e.remarks == null) e.remarks = "";
        e.monthKey = Format.monthKey(e.dateMs);
        e.deletedAtMs = null;
        e.syncState = Models.SYNC_PENDING;

        db.insertWithOnConflict("entries", null, entryValues(e), SQLiteDatabase.CONFLICT_REPLACE);
        return e;
    }

    public boolean deleteEntry(String id) {
        SQLiteDatabase db = getWritableDatabase();
        long prev = getRowUpdatedAt(db, "entries", id);
        long now = Math.max(System.currentTimeMillis(), prev + 1L);
        ContentValues cv = new ContentValues();
        cv.put("deleted_at_ms", now);
        cv.put("updated_at_ms", now);
        cv.put("sync_state", Models.SYNC_PENDING);
        return db.update("entries", cv, "id=?", new String[]{id}) > 0;
    }

    public Entry getEntry(String id) {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT e.*, COALESCE(c.name, 'Other') AS category_name, COALESCE(c.icon, 'tag') AS category_icon FROM entries e "
                + "LEFT JOIN categories c ON e.category_id = c.id "
                + "WHERE e.id=? AND e.deleted_at_ms IS NULL LIMIT 1",
                new String[]{id})) {
            if (c.moveToFirst()) return readEntry(c);
        }
        return null;
    }

    public Entry findByRefNo(String refNo) {
        if (Format.isEmpty(refNo)) return null;
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT e.*, COALESCE(c.name, 'Other') AS category_name, COALESCE(c.icon, 'tag') AS category_icon FROM entries e "
                + "LEFT JOIN categories c ON e.category_id = c.id "
                + "WHERE e.ref_no=? AND e.deleted_at_ms IS NULL LIMIT 1",
                new String[]{refNo.trim()})) {
            if (c.moveToFirst()) return readEntry(c);
        }
        return null;
    }

    public List<Entry> getEntriesForMonth(String monthKey) {
        List<Entry> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT e.*, COALESCE(c.name, 'Other') AS category_name, COALESCE(c.icon, 'tag') AS category_icon FROM entries e "
                + "LEFT JOIN categories c ON e.category_id = c.id "
                + "WHERE e.month_key=? AND e.deleted_at_ms IS NULL "
                + "ORDER BY e.date_ms DESC, e.updated_at_ms DESC",
                new String[]{monthKey})) {
            while (c.moveToNext()) out.add(readEntry(c));
        }
        return out;
    }

    public boolean hasAnyActiveEntry() {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT 1 FROM entries WHERE deleted_at_ms IS NULL LIMIT 1", null)) {
            return c.moveToFirst();
        }
    }

    public List<Entry> getAllActiveEntries() {
        List<Entry> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT e.*, COALESCE(c.name, 'Other') AS category_name, COALESCE(c.icon, 'tag') AS category_icon FROM entries e "
                + "LEFT JOIN categories c ON e.category_id = c.id "
                + "WHERE e.deleted_at_ms IS NULL "
                + "ORDER BY e.date_ms DESC, e.updated_at_ms DESC",
                null)) {
            while (c.moveToNext()) out.add(readEntry(c));
        }
        return out;
    }

    public MonthSummary getMonthSummary(String monthKey) {
        MonthSummary s = new MonthSummary();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT type, COALESCE(SUM(amount_paisa), 0) FROM entries "
                + "WHERE month_key=? AND deleted_at_ms IS NULL GROUP BY type",
                new String[]{monthKey})) {
            while (c.moveToNext()) {
                String t = c.getString(0);
                long sum = c.getLong(1);
                if (Models.TYPE_INCOME.equals(t)) s.incomePaisa = sum;
                else if (Models.TYPE_EXPENSE.equals(t)) s.expensePaisa = sum;
            }
        }
        return s;
    }

    public List<CategoryTotal> getCategoryTotals(String monthKey, String type) {
        List<CategoryTotal> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT e.category_id, COALESCE(c.name, 'Other') AS cname, SUM(e.amount_paisa) AS total "
                + "FROM entries e LEFT JOIN categories c ON e.category_id = c.id "
                + "WHERE e.month_key=? AND e.type=? AND e.deleted_at_ms IS NULL "
                + "GROUP BY e.category_id, cname ORDER BY total DESC",
                new String[]{monthKey, type})) {
            while (c.moveToNext()) {
                CategoryTotal ct = new CategoryTotal();
                ct.categoryId = c.getString(0);
                ct.categoryName = c.getString(1);
                ct.totalPaisa = c.getLong(2);
                out.add(ct);
            }
        }
        return out;
    }

    public MonthSummary getSummaryInRange(long startMs, long endMsExclusive) {
        MonthSummary s = new MonthSummary();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT type, COALESCE(SUM(amount_paisa), 0) FROM entries "
                + "WHERE date_ms>=? AND date_ms<? AND deleted_at_ms IS NULL GROUP BY type",
                new String[]{String.valueOf(startMs), String.valueOf(endMsExclusive)})) {
            while (c.moveToNext()) {
                String t = c.getString(0);
                long sum = c.getLong(1);
                if (Models.TYPE_INCOME.equals(t)) s.incomePaisa = sum;
                else if (Models.TYPE_EXPENSE.equals(t)) s.expensePaisa = sum;
            }
        }
        return s;
    }

    public List<CategoryTotal> getCategoryTotalsInRange(long startMs, long endMsExclusive, String type) {
        List<CategoryTotal> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT e.category_id, COALESCE(c.name, 'Other') AS cname, SUM(e.amount_paisa) AS total "
                + "FROM entries e LEFT JOIN categories c ON e.category_id = c.id "
                + "WHERE e.date_ms>=? AND e.date_ms<? AND e.type=? AND e.deleted_at_ms IS NULL "
                + "GROUP BY e.category_id, cname ORDER BY total DESC",
                new String[]{String.valueOf(startMs), String.valueOf(endMsExclusive), type})) {
            while (c.moveToNext()) {
                CategoryTotal ct = new CategoryTotal();
                ct.categoryId = c.getString(0);
                ct.categoryName = c.getString(1);
                ct.totalPaisa = c.getLong(2);
                out.add(ct);
            }
        }
        return out;
    }

    public List<Entry> getEntriesInRange(long startMs, long endMsExclusive) {
        List<Entry> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT e.*, COALESCE(c.name, 'Other') AS category_name, COALESCE(c.icon, 'tag') AS category_icon FROM entries e "
                + "LEFT JOIN categories c ON e.category_id = c.id "
                + "WHERE e.date_ms>=? AND e.date_ms<? AND e.deleted_at_ms IS NULL "
                + "ORDER BY e.date_ms DESC, e.updated_at_ms DESC",
                new String[]{String.valueOf(startMs), String.valueOf(endMsExclusive)})) {
            while (c.moveToNext()) out.add(readEntry(c));
        }
        return out;
    }

    public List<MonthTotal> getRecentMonthTotals(String endMonthKey, int count) {
        List<String> keys = new ArrayList<>();
        for (int i = count - 1; i >= 0; i--) {
            keys.add(Format.shiftMonth(endMonthKey, -i));
        }
        Map<String, MonthTotal> byKey = new HashMap<>();
        for (String k : keys) {
            MonthTotal mt = new MonthTotal();
            mt.monthKey = k;
            byKey.put(k, mt);
        }
        String startKey = keys.get(0);
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT month_key, type, COALESCE(SUM(amount_paisa), 0) FROM entries "
                + "WHERE month_key>=? AND month_key<=? AND deleted_at_ms IS NULL "
                + "GROUP BY month_key, type",
                new String[]{startKey, endMonthKey})) {
            while (c.moveToNext()) {
                MonthTotal mt = byKey.get(c.getString(0));
                if (mt == null) continue;
                String t = c.getString(1);
                long sum = c.getLong(2);
                if (Models.TYPE_INCOME.equals(t)) mt.incomePaisa = sum;
                else if (Models.TYPE_EXPENSE.equals(t)) mt.expensePaisa = sum;
            }
        }
        List<MonthTotal> out = new ArrayList<>();
        for (String k : keys) out.add(byKey.get(k));
        return out;
    }

    // --- Loans (Lent / Borrowed — kept separate from entries & budgets) ---

    public List<Loan> getLoans(String direction) {
        List<Loan> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT * FROM loans WHERE direction=? AND deleted_at_ms IS NULL "
                + "ORDER BY (settled_at_ms IS NOT NULL) ASC, date_ms DESC, updated_at_ms DESC",
                new String[]{direction})) {
            while (c.moveToNext()) out.add(readLoan(c));
        }
        return out;
    }

    public long getOpenLoanTotal(String direction) {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT COALESCE(SUM(amount_paisa), 0) FROM loans "
                + "WHERE direction=? AND settled_at_ms IS NULL AND deleted_at_ms IS NULL",
                new String[]{direction})) {
            if (c.moveToFirst()) return c.getLong(0);
        }
        return 0L;
    }

    public Loan saveLoan(Loan l) {
        SQLiteDatabase db = getWritableDatabase();
        long now = System.currentTimeMillis();
        if (Format.isEmpty(l.id)) {
            l.id = "ln-" + UUID.randomUUID().toString();
            l.updatedAtMs = now;
        } else {
            long prev = getRowUpdatedAt(db, "loans", l.id);
            l.updatedAtMs = Math.max(now, prev + 1L);
        }
        if (!Models.DIRECTION_BORROWED.equals(l.direction)) {
            l.direction = Models.DIRECTION_LENT;
        }
        if (l.person == null) l.person = "";
        if (l.note == null) l.note = "";
        l.deletedAtMs = null;
        l.syncState = Models.SYNC_PENDING;
        db.insertWithOnConflict("loans", null, loanValues(l), SQLiteDatabase.CONFLICT_REPLACE);
        return l;
    }

    public boolean setLoanSettled(String id, boolean settled) {
        SQLiteDatabase db = getWritableDatabase();
        long prev = getRowUpdatedAt(db, "loans", id);
        long now = Math.max(System.currentTimeMillis(), prev + 1L);
        ContentValues cv = new ContentValues();
        if (settled) cv.put("settled_at_ms", now);
        else cv.putNull("settled_at_ms");
        cv.put("updated_at_ms", now);
        cv.put("sync_state", Models.SYNC_PENDING);
        return db.update("loans", cv, "id=?", new String[]{id}) > 0;
    }

    public boolean deleteLoan(String id) {
        SQLiteDatabase db = getWritableDatabase();
        long prev = getRowUpdatedAt(db, "loans", id);
        long now = Math.max(System.currentTimeMillis(), prev + 1L);
        ContentValues cv = new ContentValues();
        cv.put("deleted_at_ms", now);
        cv.put("updated_at_ms", now);
        cv.put("sync_state", Models.SYNC_PENDING);
        return db.update("loans", cv, "id=?", new String[]{id}) > 0;
    }

    // --- Sync queue helpers ---

    public List<Category> getPendingCategories() {
        List<Category> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT * FROM categories WHERE sync_state=?", new String[]{Models.SYNC_PENDING})) {
            while (c.moveToNext()) out.add(readCategory(c));
        }
        return out;
    }

    public List<Entry> getPendingEntries() {
        List<Entry> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT *, '' AS category_name FROM entries WHERE sync_state=?", new String[]{Models.SYNC_PENDING})) {
            while (c.moveToNext()) out.add(readEntry(c));
        }
        return out;
    }

    public int countPendingChanges() {
        SQLiteDatabase db = getReadableDatabase();
        int total = 0;
        try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM categories WHERE sync_state=?", new String[]{Models.SYNC_PENDING})) {
            if (c.moveToFirst()) total += c.getInt(0);
        }
        try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM entries WHERE sync_state=?", new String[]{Models.SYNC_PENDING})) {
            if (c.moveToFirst()) total += c.getInt(0);
        }
        try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM loans WHERE sync_state=?", new String[]{Models.SYNC_PENDING})) {
            if (c.moveToFirst()) total += c.getInt(0);
        }
        return total;
    }

    public List<Loan> getPendingLoans() {
        List<Loan> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT * FROM loans WHERE sync_state=?", new String[]{Models.SYNC_PENDING})) {
            while (c.moveToNext()) out.add(readLoan(c));
        }
        return out;
    }

    public void markLoansSynced(List<Loan> pushedLoans) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues cv = new ContentValues();
            cv.put("sync_state", Models.SYNC_SYNCED);
            for (Loan l : pushedLoans) {
                db.update("loans", cv, "id=? AND updated_at_ms=?",
                        new String[]{l.id, String.valueOf(l.updatedAtMs)});
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public void upsertLoanFromSync(Loan incoming) {
        SQLiteDatabase db = getWritableDatabase();
        long existingUpdated = getRowUpdatedAt(db, "loans", incoming.id);
        if (existingUpdated > incoming.updatedAtMs) return;
        incoming.syncState = Models.SYNC_SYNCED;
        db.insertWithOnConflict("loans", null, loanValues(incoming), SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void markSynced(List<Category> pushedCats, List<Entry> pushedEntries) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues cv = new ContentValues();
            cv.put("sync_state", Models.SYNC_SYNCED);
            for (Category c : pushedCats) {
                db.update("categories", cv, "id=? AND updated_at_ms=?",
                        new String[]{c.id, String.valueOf(c.updatedAtMs)});
            }
            for (Entry e : pushedEntries) {
                db.update("entries", cv, "id=? AND updated_at_ms=?",
                        new String[]{e.id, String.valueOf(e.updatedAtMs)});
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public void upsertCategoryFromSync(Category incoming) {
        SQLiteDatabase db = getWritableDatabase();
        long existingUpdated = getRowUpdatedAt(db, "categories", incoming.id);
        if (existingUpdated > incoming.updatedAtMs) return;
        incoming.syncState = Models.SYNC_SYNCED;
        db.insertWithOnConflict("categories", null, categoryValues(incoming), SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void upsertEntryFromSync(Entry incoming) {
        SQLiteDatabase db = getWritableDatabase();
        long existingUpdated = getRowUpdatedAt(db, "entries", incoming.id);
        if (existingUpdated > incoming.updatedAtMs) return;
        incoming.syncState = Models.SYNC_SYNCED;
        db.insertWithOnConflict("entries", null, entryValues(incoming), SQLiteDatabase.CONFLICT_REPLACE);
    }

    private long getRowUpdatedAt(SQLiteDatabase db, String table, String id) {
        try (Cursor c = db.rawQuery("SELECT updated_at_ms FROM " + table + " WHERE id=? LIMIT 1", new String[]{id})) {
            if (c.moveToFirst()) return c.getLong(0);
        }
        return -1L;
    }

    private static ContentValues categoryValues(Category c) {
        ContentValues cv = new ContentValues();
        cv.put("id", c.id);
        cv.put("name", c.name);
        cv.put("type", c.type);
        cv.put("bucket", CategoryBuckets.normalizeBucket(c.bucket, c.name));
        cv.put("icon", Format.isEmpty(c.icon) ? CategoryIcons.guessIcon(c.name, c.type) : CategoryIcons.normalize(c.icon));
        cv.put("sort_order", c.sortOrder);
        cv.put("updated_at_ms", c.updatedAtMs);
        if (c.deletedAtMs == null) cv.putNull("deleted_at_ms");
        else cv.put("deleted_at_ms", c.deletedAtMs);
        cv.put("sync_state", c.syncState);
        return cv;
    }

    private static ContentValues entryValues(Entry e) {
        ContentValues cv = new ContentValues();
        cv.put("id", e.id);
        cv.put("type", e.type);
        cv.put("amount_paisa", e.amountPaisa);
        cv.put("charge_paisa", Math.max(0L, e.chargePaisa));
        cv.put("category_id", e.categoryId);
        cv.put("date_ms", e.dateMs);
        cv.put("month_key", e.monthKey);
        cv.put("remarks", e.remarks == null ? "" : e.remarks);
        cv.put("source", e.source == null ? Models.SOURCE_MANUAL : e.source);
        cv.put("provider", PaymentProviders.normalize(e.provider));
        if (Format.isEmpty(e.refNo)) cv.putNull("ref_no");
        else cv.put("ref_no", e.refNo.trim());
        cv.put("updated_at_ms", e.updatedAtMs);
        if (e.deletedAtMs == null) cv.putNull("deleted_at_ms");
        else cv.put("deleted_at_ms", e.deletedAtMs);
        cv.put("sync_state", e.syncState);
        return cv;
    }

    private static Category readCategory(Cursor c) {
        Category cat = new Category();
        cat.id = c.getString(c.getColumnIndexOrThrow("id"));
        cat.name = c.getString(c.getColumnIndexOrThrow("name"));
        cat.type = c.getString(c.getColumnIndexOrThrow("type"));
        int bucketIdx = c.getColumnIndex("bucket");
        cat.bucket = bucketIdx >= 0 && !c.isNull(bucketIdx)
                ? CategoryBuckets.normalizeBucket(c.getString(bucketIdx), cat.name)
                : CategoryBuckets.classify(cat.name);
        int iconIdx = c.getColumnIndex("icon");
        cat.icon = iconIdx >= 0 && !c.isNull(iconIdx)
                ? CategoryIcons.normalize(c.getString(iconIdx))
                : CategoryIcons.guessIcon(cat.name, cat.type);
        cat.sortOrder = c.getInt(c.getColumnIndexOrThrow("sort_order"));
        cat.updatedAtMs = c.getLong(c.getColumnIndexOrThrow("updated_at_ms"));
        int delIdx = c.getColumnIndexOrThrow("deleted_at_ms");
        cat.deletedAtMs = c.isNull(delIdx) ? null : c.getLong(delIdx);
        cat.syncState = c.getString(c.getColumnIndexOrThrow("sync_state"));
        return cat;
    }

    private static Entry readEntry(Cursor c) {
        Entry e = new Entry();
        e.id = c.getString(c.getColumnIndexOrThrow("id"));
        e.type = c.getString(c.getColumnIndexOrThrow("type"));
        e.amountPaisa = c.getLong(c.getColumnIndexOrThrow("amount_paisa"));
        int chargeIdx = c.getColumnIndex("charge_paisa");
        e.chargePaisa = chargeIdx >= 0 ? c.getLong(chargeIdx) : 0L;
        e.categoryId = c.getString(c.getColumnIndexOrThrow("category_id"));
        int cnameIdx = c.getColumnIndex("category_name");
        e.categoryName = cnameIdx >= 0 ? c.getString(cnameIdx) : "";
        int ciconIdx = c.getColumnIndex("category_icon");
        e.categoryIcon = ciconIdx >= 0 && !c.isNull(ciconIdx)
                ? CategoryIcons.normalize(c.getString(ciconIdx))
                : CategoryIcons.guessIcon(e.categoryName, e.type);
        e.dateMs = c.getLong(c.getColumnIndexOrThrow("date_ms"));
        e.monthKey = c.getString(c.getColumnIndexOrThrow("month_key"));
        e.remarks = c.getString(c.getColumnIndexOrThrow("remarks"));
        e.source = c.getString(c.getColumnIndexOrThrow("source"));
        int provIdx = c.getColumnIndex("provider");
        e.provider = provIdx >= 0 && !c.isNull(provIdx)
                ? PaymentProviders.normalize(c.getString(provIdx))
                : PaymentProviders.CASH;
        int refIdx = c.getColumnIndexOrThrow("ref_no");
        e.refNo = c.isNull(refIdx) ? null : c.getString(refIdx);
        e.updatedAtMs = c.getLong(c.getColumnIndexOrThrow("updated_at_ms"));
        int delIdx = c.getColumnIndexOrThrow("deleted_at_ms");
        e.deletedAtMs = c.isNull(delIdx) ? null : c.getLong(delIdx);
        e.syncState = c.getString(c.getColumnIndexOrThrow("sync_state"));
        return e;
    }

    private static ContentValues loanValues(Loan l) {
        ContentValues cv = new ContentValues();
        cv.put("id", l.id);
        cv.put("direction", Models.DIRECTION_BORROWED.equals(l.direction) ? Models.DIRECTION_BORROWED : Models.DIRECTION_LENT);
        cv.put("person", l.person == null ? "" : l.person);
        cv.put("amount_paisa", l.amountPaisa);
        cv.put("date_ms", l.dateMs);
        cv.put("note", l.note == null ? "" : l.note);
        if (l.settledAtMs == null) cv.putNull("settled_at_ms");
        else cv.put("settled_at_ms", l.settledAtMs);
        cv.put("updated_at_ms", l.updatedAtMs);
        if (l.deletedAtMs == null) cv.putNull("deleted_at_ms");
        else cv.put("deleted_at_ms", l.deletedAtMs);
        cv.put("sync_state", l.syncState);
        return cv;
    }

    private static Loan readLoan(Cursor c) {
        Loan l = new Loan();
        l.id = c.getString(c.getColumnIndexOrThrow("id"));
        l.direction = c.getString(c.getColumnIndexOrThrow("direction"));
        l.person = c.getString(c.getColumnIndexOrThrow("person"));
        l.amountPaisa = c.getLong(c.getColumnIndexOrThrow("amount_paisa"));
        l.dateMs = c.getLong(c.getColumnIndexOrThrow("date_ms"));
        l.note = c.getString(c.getColumnIndexOrThrow("note"));
        int setIdx = c.getColumnIndexOrThrow("settled_at_ms");
        l.settledAtMs = c.isNull(setIdx) ? null : c.getLong(setIdx);
        l.updatedAtMs = c.getLong(c.getColumnIndexOrThrow("updated_at_ms"));
        int delIdx = c.getColumnIndexOrThrow("deleted_at_ms");
        l.deletedAtMs = c.isNull(delIdx) ? null : c.getLong(delIdx);
        l.syncState = c.getString(c.getColumnIndexOrThrow("sync_state"));
        return l;
    }
}
