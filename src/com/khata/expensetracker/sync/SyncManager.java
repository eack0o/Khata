package com.khata.expensetracker.sync;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;

import com.khata.expensetracker.data.CategoryIcons;
import com.khata.expensetracker.data.Format;
import com.khata.expensetracker.data.KhataDb;
import com.khata.expensetracker.data.Models;
import com.khata.expensetracker.data.Models.Category;
import com.khata.expensetracker.data.Models.Entry;
import com.khata.expensetracker.data.Models.Loan;
import com.khata.expensetracker.data.PaymentProviders;
import com.khata.expensetracker.data.Prefs;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/**
 * Direct bring-your-own Cloudflare D1 backup sync (no accounts, no Worker server).
 * Uses parameterized D1 REST API queries and encrypts the API token via Android Keystore.
 */
public final class SyncManager {
    private static final int JOB_ID = 4101;
    private static final int TIMEOUT_MS = 15000;
    private static final int MAX_RESPONSE_BYTES = 4 * 1024 * 1024;
    // Stay strictly under Cloudflare D1's 100 bound parameters per query limit.
    private static final int CAT_BATCH = 10;   // 8 params/row = 80
    private static final int ENTRY_BATCH = 7;  // 13 params/row = 91
    private static final int LOAN_BATCH = 10;  // 9 params/row = 90

    private static final Pattern ACCOUNT_ID_RE = Pattern.compile("^[a-fA-F0-9]{32}$");
    private static final Pattern DATABASE_ID_RE = Pattern.compile("^[a-fA-F0-9]{8}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{12}$");

    private static final Object LOCK = new Object();
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static String schemaReadyForKey = "";

    private static final String[] SCHEMA_SQL = {
            "CREATE TABLE IF NOT EXISTS categories ("
                    + "id TEXT PRIMARY KEY, name TEXT NOT NULL, type TEXT NOT NULL CHECK (type IN ('expense','income')), "
                    + "bucket TEXT NOT NULL DEFAULT 'wants' CHECK (bucket IN ('needs','wants','savings')), "
                    + "icon TEXT NOT NULL DEFAULT 'tag', sort_order INTEGER NOT NULL DEFAULT 0, "
                    + "updated_at_ms INTEGER NOT NULL, deleted_at_ms INTEGER)",
            "CREATE TABLE IF NOT EXISTS entries ("
                    + "id TEXT PRIMARY KEY, type TEXT NOT NULL CHECK (type IN ('expense','income')), "
                    + "amount_paisa INTEGER NOT NULL CHECK (amount_paisa >= 0), "
                    + "charge_paisa INTEGER NOT NULL DEFAULT 0 CHECK (charge_paisa >= 0), "
                    + "category_id TEXT NOT NULL, date_ms INTEGER NOT NULL, month_key TEXT NOT NULL, "
                    + "remarks TEXT NOT NULL DEFAULT '', source TEXT NOT NULL DEFAULT 'manual' CHECK (source IN ('manual','pdf')), "
                    + "provider TEXT NOT NULL DEFAULT 'cash', ref_no TEXT, "
                    + "updated_at_ms INTEGER NOT NULL, deleted_at_ms INTEGER)",
            "CREATE TABLE IF NOT EXISTS loans ("
                    + "id TEXT PRIMARY KEY, direction TEXT NOT NULL CHECK (direction IN ('lent','borrowed')), "
                    + "person TEXT NOT NULL, amount_paisa INTEGER NOT NULL CHECK (amount_paisa > 0), "
                    + "date_ms INTEGER NOT NULL, note TEXT NOT NULL DEFAULT '', settled_at_ms INTEGER, "
                    + "updated_at_ms INTEGER NOT NULL, deleted_at_ms INTEGER)",
            "CREATE TABLE IF NOT EXISTS user_budgets ("
                    + "id INTEGER PRIMARY KEY CHECK (id = 1), "
                    + "monthly_paisa INTEGER NOT NULL DEFAULT 0 CHECK (monthly_paisa >= 0), "
                    + "splits_json TEXT NOT NULL DEFAULT '{}', updated_at_ms INTEGER NOT NULL)",
            "CREATE INDEX IF NOT EXISTS idx_categories_updated ON categories(updated_at_ms)",
            "CREATE INDEX IF NOT EXISTS idx_entries_updated ON entries(updated_at_ms)",
            "CREATE INDEX IF NOT EXISTS idx_entries_month ON entries(month_key)",
            "CREATE INDEX IF NOT EXISTS idx_loans_updated ON loans(updated_at_ms)"
    };

    public interface Callback {
        void onComplete(boolean ok, String message);
    }

    private SyncManager() {}

    public static boolean canSync(Context ctx) {
        return Prefs.isCloudConfigured(ctx);
    }

    public static String validateConfig(String accountId, String databaseId, String token) {
        String a = accountId == null ? "" : accountId.trim();
        String d = databaseId == null ? "" : databaseId.trim();
        String t = token == null ? "" : token.trim();
        if (!ACCOUNT_ID_RE.matcher(a).matches()) {
            return "Account ID must be a 32-character hex string";
        }
        if (!DATABASE_ID_RE.matcher(d).matches()) {
            return "Database ID must be a valid UUID";
        }
        if (t.length() < 16 || t.contains(" ") || t.contains("\n") || t.contains("\r")) {
            return "Enter a valid Cloudflare D1 API Token";
        }
        return "";
    }

    public static void connectAsync(final Context ctx, final String accountId, final String databaseId,
                                    final String apiToken, final Callback callback) {
        final Context app = ctx.getApplicationContext();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                final SyncResult res = connectBlocking(app, accountId, databaseId, apiToken);
                if (callback != null) {
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onComplete(res.ok, res.message);
                        }
                    });
                }
            }
        });
    }

    private static SyncResult connectBlocking(Context app, String rawAccount, String rawDb, String rawToken) {
        String err = validateConfig(rawAccount, rawDb, rawToken);
        if (!err.isEmpty()) return new SyncResult(false, err);
        if (!isOnline(app)) return new SyncResult(false, "No internet connection");

        String accountId = rawAccount.trim();
        String databaseId = rawDb.trim();
        String token = rawToken.trim();

        synchronized (LOCK) {
            try {
                ensureSchema(accountId, databaseId, token);
                if (!Prefs.setCloudConfig(app, accountId, databaseId, token)) {
                    return new SyncResult(false, "Could not encrypt token on device");
                }
                schemaReadyForKey = accountId + ":" + databaseId;
            } catch (Exception e) {
                return new SyncResult(false, friendlyError(e));
            }
        }

        SyncResult syncRes = syncNowBlocking(app);
        if (!syncRes.ok) {
            return new SyncResult(true, "Connected (initial sync pending: " + syncRes.message + ")");
        }
        return new SyncResult(true, "Connected & synced");
    }

    public static void disconnect(Context ctx) {
        Context app = ctx.getApplicationContext();
        Prefs.clearCloudConfig(app);
        schemaReadyForKey = "";
        cancelRetry(app);
    }

    public static void syncAsync(final Context ctx, final Callback callback) {
        final Context app = ctx.getApplicationContext();
        if (!canSync(app)) {
            if (callback != null) {
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        callback.onComplete(false, "Not connected");
                    }
                });
            }
            return;
        }
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                final SyncResult res = syncNowBlocking(app);
                if (callback != null) {
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onComplete(res.ok, res.message);
                        }
                    });
                }
            }
        });
    }

    public static SyncResult syncNowBlocking(Context ctx) {
        Context app = ctx.getApplicationContext();
        if (!Prefs.isCloudConfigured(app)) {
            return new SyncResult(false, "Not connected");
        }
        String accountId = Prefs.getD1AccountId(app);
        String databaseId = Prefs.getD1DatabaseId(app);
        String token = Prefs.getD1ApiToken(app);
        if (!validateConfig(accountId, databaseId, token).isEmpty()) {
            String msg = "Invalid D1 configuration";
            Prefs.setLastSyncStatus(app, msg);
            return new SyncResult(false, msg);
        }
        if (!isOnline(app)) {
            int pending = KhataDb.get(app).countPendingChanges() + (Prefs.isBudgetSyncPending(app) ? 1 : 0);
            String msg = "Offline (" + pending + " pending)";
            Prefs.setLastSyncStatus(app, msg);
            scheduleRetry(app);
            return new SyncResult(false, msg);
        }

        synchronized (LOCK) {
            try {
                String key = accountId + ":" + databaseId;
                if (!key.equals(schemaReadyForKey)) {
                    ensureSchema(accountId, databaseId, token);
                    schemaReadyForKey = key;
                }

                KhataDb db = KhataDb.get(app);

                // 1. Push pending local changes using batched, parameterized SQL.
                List<Category> pendingCats = db.getPendingCategories();
                List<Entry> pendingEntries = db.getPendingEntries();
                List<Loan> pendingLoans = db.getPendingLoans();
                boolean budgetPending = Prefs.isBudgetSyncPending(app);
                long budgetUpdatedAt = Prefs.getBudgetUpdatedAtMs(app);

                if (!pendingCats.isEmpty()) {
                    pushCategories(accountId, databaseId, token, pendingCats);
                    db.markSynced(pendingCats, java.util.Collections.<Entry>emptyList());
                }
                if (!pendingEntries.isEmpty()) {
                    pushEntries(accountId, databaseId, token, pendingEntries);
                    db.markSynced(java.util.Collections.<Category>emptyList(), pendingEntries);
                }
                if (!pendingLoans.isEmpty()) {
                    pushLoans(accountId, databaseId, token, pendingLoans);
                    db.markLoansSynced(pendingLoans);
                }
                if (budgetPending) {
                    pushBudget(accountId, databaseId, token,
                            Prefs.getBudgetPaisa(app, "monthly"),
                            Prefs.getBudgetSplitsJson(app),
                            budgetUpdatedAt);
                    Prefs.markBudgetSynced(app, budgetUpdatedAt);
                }

                // 2. Pull remote changes with 2s overlap for clock skew.
                long syncStartMs = System.currentTimeMillis();
                long since = Math.max(0L, Prefs.getLastSyncMs(app) - 2000L);

                JSONArray cats = queryResults(accountId, databaseId, token,
                        "SELECT id, name, type, bucket, icon, sort_order, updated_at_ms, deleted_at_ms "
                                + "FROM categories WHERE updated_at_ms >= ?",
                        new JSONArray().put(since));
                for (int i = 0; i < cats.length(); i++) {
                    db.upsertCategoryFromSync(categoryFromRow(cats.getJSONObject(i)));
                }

                JSONArray entries = queryResults(accountId, databaseId, token,
                        "SELECT id, type, amount_paisa, charge_paisa, category_id, date_ms, month_key, "
                                + "remarks, source, provider, ref_no, updated_at_ms, deleted_at_ms "
                                + "FROM entries WHERE updated_at_ms >= ?",
                        new JSONArray().put(since));
                for (int i = 0; i < entries.length(); i++) {
                    db.upsertEntryFromSync(entryFromRow(entries.getJSONObject(i)));
                }

                JSONArray loans = queryResults(accountId, databaseId, token,
                        "SELECT id, direction, person, amount_paisa, date_ms, note, settled_at_ms, "
                                + "updated_at_ms, deleted_at_ms FROM loans WHERE updated_at_ms >= ?",
                        new JSONArray().put(since));
                for (int i = 0; i < loans.length(); i++) {
                    db.upsertLoanFromSync(loanFromRow(loans.getJSONObject(i)));
                }

                JSONArray budgets = queryResults(accountId, databaseId, token,
                        "SELECT monthly_paisa, splits_json, updated_at_ms FROM user_budgets WHERE id = 1",
                        new JSONArray());
                if (budgets.length() > 0) {
                    JSONObject b = budgets.getJSONObject(0);
                    Prefs.applyBudgetFromSync(app,
                            b.optLong("monthly_paisa", 0L),
                            b.optString("splits_json", "{}"),
                            b.optLong("updated_at_ms", 0L));
                }

                Prefs.setLastSyncMs(app, syncStartMs);
                cancelRetry(app);
                String okMsg = "Synced " + Format.dateTimeIso(System.currentTimeMillis());
                Prefs.setLastSyncStatus(app, okMsg);
                return new SyncResult(true, okMsg);
            } catch (HttpException he) {
                if (he.code == 401 || he.code == 403) {
                    cancelRetry(app);
                    String msg = "Invalid or expired D1 token (" + he.code + ")";
                    Prefs.setLastSyncStatus(app, msg);
                    return new SyncResult(false, msg);
                }
                scheduleRetry(app);
                String err = friendlyError(he);
                Prefs.setLastSyncStatus(app, "Failed: " + err);
                return new SyncResult(false, err);
            } catch (Exception e) {
                scheduleRetry(app);
                String err = friendlyError(e);
                Prefs.setLastSyncStatus(app, "Failed: " + err);
                return new SyncResult(false, err);
            }
        }
    }

    private static void ensureSchema(String accountId, String databaseId, String token) throws IOException {
        for (String stmt : SCHEMA_SQL) {
            queryResults(accountId, databaseId, token, stmt, new JSONArray());
        }
    }

    private static void pushCategories(String accountId, String databaseId, String token, List<Category> list)
            throws IOException {
        for (int i = 0; i < list.size(); i += CAT_BATCH) {
            int end = Math.min(list.size(), i + CAT_BATCH);
            StringBuilder sql = new StringBuilder(
                    "INSERT INTO categories (id, name, type, bucket, icon, sort_order, updated_at_ms, deleted_at_ms) VALUES ");
            JSONArray params = new JSONArray();
            for (int j = i; j < end; j++) {
                if (j > i) sql.append(',');
                sql.append("(?,?,?,?,?,?,?,?)");
                Category c = list.get(j);
                String type = Models.TYPE_INCOME.equals(c.type) ? Models.TYPE_INCOME : Models.TYPE_EXPENSE;
                String bucket = Models.BUCKET_NEEDS.equals(c.bucket) ? Models.BUCKET_NEEDS
                        : (Models.BUCKET_SAVINGS.equals(c.bucket) ? Models.BUCKET_SAVINGS : Models.BUCKET_WANTS);
                params.put(c.id == null ? "" : c.id);
                params.put(c.name == null ? "" : c.name);
                params.put(type);
                params.put(bucket);
                params.put(CategoryIcons.normalize(c.icon));
                params.put(c.sortOrder);
                params.put(c.updatedAtMs);
                params.put(c.deletedAtMs == null ? JSONObject.NULL : c.deletedAtMs);
            }
            sql.append(" ON CONFLICT(id) DO UPDATE SET ")
                    .append("name=excluded.name, type=excluded.type, bucket=excluded.bucket, ")
                    .append("icon=excluded.icon, sort_order=excluded.sort_order, ")
                    .append("updated_at_ms=excluded.updated_at_ms, deleted_at_ms=excluded.deleted_at_ms ")
                    .append("WHERE excluded.updated_at_ms >= categories.updated_at_ms");
            queryResults(accountId, databaseId, token, sql.toString(), params);
        }
    }

    private static void pushEntries(String accountId, String databaseId, String token, List<Entry> list)
            throws IOException {
        for (int i = 0; i < list.size(); i += ENTRY_BATCH) {
            int end = Math.min(list.size(), i + ENTRY_BATCH);
            StringBuilder sql = new StringBuilder(
                    "INSERT INTO entries (id, type, amount_paisa, charge_paisa, category_id, date_ms, month_key, "
                            + "remarks, source, provider, ref_no, updated_at_ms, deleted_at_ms) VALUES ");
            JSONArray params = new JSONArray();
            for (int j = i; j < end; j++) {
                if (j > i) sql.append(',');
                sql.append("(?,?,?,?,?,?,?,?,?,?,?,?,?)");
                Entry e = list.get(j);
                String type = Models.TYPE_INCOME.equals(e.type) ? Models.TYPE_INCOME : Models.TYPE_EXPENSE;
                String src = Models.SOURCE_PDF.equals(e.source) ? Models.SOURCE_PDF : Models.SOURCE_MANUAL;
                params.put(e.id == null ? "" : e.id);
                params.put(type);
                params.put(Math.max(0L, e.amountPaisa));
                params.put(Math.max(0L, e.chargePaisa));
                params.put(e.categoryId == null ? "" : e.categoryId);
                params.put(e.dateMs);
                params.put(e.monthKey == null ? "" : e.monthKey);
                params.put(e.remarks == null ? "" : e.remarks);
                params.put(src);
                params.put(PaymentProviders.normalize(e.provider));
                params.put(e.refNo == null || e.refNo.isEmpty() ? JSONObject.NULL : e.refNo);
                params.put(e.updatedAtMs);
                params.put(e.deletedAtMs == null ? JSONObject.NULL : e.deletedAtMs);
            }
            sql.append(" ON CONFLICT(id) DO UPDATE SET ")
                    .append("type=excluded.type, amount_paisa=excluded.amount_paisa, ")
                    .append("charge_paisa=excluded.charge_paisa, category_id=excluded.category_id, ")
                    .append("date_ms=excluded.date_ms, month_key=excluded.month_key, ")
                    .append("remarks=excluded.remarks, source=excluded.source, provider=excluded.provider, ")
                    .append("ref_no=excluded.ref_no, updated_at_ms=excluded.updated_at_ms, ")
                    .append("deleted_at_ms=excluded.deleted_at_ms ")
                    .append("WHERE excluded.updated_at_ms >= entries.updated_at_ms");
            queryResults(accountId, databaseId, token, sql.toString(), params);
        }
    }

    private static void pushLoans(String accountId, String databaseId, String token, List<Loan> list)
            throws IOException {
        for (int i = 0; i < list.size(); i += LOAN_BATCH) {
            int end = Math.min(list.size(), i + LOAN_BATCH);
            StringBuilder sql = new StringBuilder(
                    "INSERT INTO loans (id, direction, person, amount_paisa, date_ms, note, settled_at_ms, "
                            + "updated_at_ms, deleted_at_ms) VALUES ");
            JSONArray params = new JSONArray();
            for (int j = i; j < end; j++) {
                if (j > i) sql.append(',');
                sql.append("(?,?,?,?,?,?,?,?,?)");
                Loan l = list.get(j);
                String dir = Models.DIRECTION_BORROWED.equals(l.direction)
                        ? Models.DIRECTION_BORROWED : Models.DIRECTION_LENT;
                params.put(l.id == null ? "" : l.id);
                params.put(dir);
                params.put(l.person == null ? "" : l.person);
                params.put(Math.max(1L, l.amountPaisa));
                params.put(l.dateMs);
                params.put(l.note == null ? "" : l.note);
                params.put(l.settledAtMs == null ? JSONObject.NULL : l.settledAtMs);
                params.put(l.updatedAtMs);
                params.put(l.deletedAtMs == null ? JSONObject.NULL : l.deletedAtMs);
            }
            sql.append(" ON CONFLICT(id) DO UPDATE SET ")
                    .append("direction=excluded.direction, person=excluded.person, ")
                    .append("amount_paisa=excluded.amount_paisa, date_ms=excluded.date_ms, ")
                    .append("note=excluded.note, settled_at_ms=excluded.settled_at_ms, ")
                    .append("updated_at_ms=excluded.updated_at_ms, deleted_at_ms=excluded.deleted_at_ms ")
                    .append("WHERE excluded.updated_at_ms >= loans.updated_at_ms");
            queryResults(accountId, databaseId, token, sql.toString(), params);
        }
    }

    private static void pushBudget(String accountId, String databaseId, String token,
                                   long monthlyPaisa, String splitsJson, long updatedAtMs) throws IOException {
        JSONArray params = new JSONArray()
                .put(1)
                .put(Math.max(0L, monthlyPaisa))
                .put(splitsJson == null || splitsJson.isEmpty() ? "{}" : splitsJson)
                .put(updatedAtMs);
        String sql = "INSERT INTO user_budgets (id, monthly_paisa, splits_json, updated_at_ms) VALUES (?,?,?,?) "
                + "ON CONFLICT(id) DO UPDATE SET monthly_paisa=excluded.monthly_paisa, "
                + "splits_json=excluded.splits_json, updated_at_ms=excluded.updated_at_ms "
                + "WHERE excluded.updated_at_ms >= user_budgets.updated_at_ms";
        queryResults(accountId, databaseId, token, sql, params);
    }

    private static Category categoryFromRow(JSONObject o) throws Exception {
        Category c = new Category();
        c.id = o.getString("id");
        c.name = o.getString("name");
        c.type = o.getString("type");
        c.bucket = o.isNull("bucket") ? Models.BUCKET_WANTS : o.optString("bucket", Models.BUCKET_WANTS);
        c.icon = o.isNull("icon")
                ? CategoryIcons.guessIcon(c.name, c.type)
                : CategoryIcons.normalize(o.optString("icon", CategoryIcons.DEFAULT_ICON));
        c.sortOrder = o.optInt("sort_order", 0);
        c.updatedAtMs = o.getLong("updated_at_ms");
        c.deletedAtMs = o.isNull("deleted_at_ms") ? null : o.getLong("deleted_at_ms");
        return c;
    }

    private static Entry entryFromRow(JSONObject o) throws Exception {
        Entry e = new Entry();
        e.id = o.getString("id");
        e.type = o.getString("type");
        e.amountPaisa = o.getLong("amount_paisa");
        e.chargePaisa = o.optLong("charge_paisa", 0L);
        e.categoryId = o.getString("category_id");
        e.dateMs = o.getLong("date_ms");
        e.monthKey = o.getString("month_key");
        e.remarks = o.isNull("remarks") ? "" : o.optString("remarks", "");
        e.source = o.optString("source", Models.SOURCE_MANUAL);
        e.provider = PaymentProviders.normalize(o.isNull("provider") ? PaymentProviders.CASH : o.optString("provider", PaymentProviders.CASH));
        e.refNo = o.isNull("ref_no") ? null : o.optString("ref_no", null);
        e.updatedAtMs = o.getLong("updated_at_ms");
        e.deletedAtMs = o.isNull("deleted_at_ms") ? null : o.getLong("deleted_at_ms");
        return e;
    }

    private static Loan loanFromRow(JSONObject o) throws Exception {
        Loan l = new Loan();
        l.id = o.getString("id");
        l.direction = o.getString("direction");
        l.person = o.getString("person");
        l.amountPaisa = o.getLong("amount_paisa");
        l.dateMs = o.getLong("date_ms");
        l.note = o.isNull("note") ? "" : o.optString("note", "");
        l.settledAtMs = o.isNull("settled_at_ms") ? null : o.getLong("settled_at_ms");
        l.updatedAtMs = o.getLong("updated_at_ms");
        l.deletedAtMs = o.isNull("deleted_at_ms") ? null : o.getLong("deleted_at_ms");
        return l;
    }

    private static JSONArray queryResults(String accountId, String databaseId, String token,
                                          String sql, JSONArray params) throws IOException {
        String urlStr = "https://api.cloudflare.com/client/v4/accounts/"
                + accountId + "/d1/database/" + databaseId + "/query";
        try {
            JSONObject body = new JSONObject();
            body.put("sql", sql);
            if (params != null && params.length() > 0) {
                body.put("params", params);
            }
            String resp = httpPost(urlStr, token, body.toString());
            JSONObject root = new JSONObject(resp);
            if (!root.optBoolean("success", false)) {
                throw new HttpException(400, resp);
            }
            JSONArray resultArr = root.optJSONArray("result");
            if (resultArr == null || resultArr.length() == 0) {
                return new JSONArray();
            }
            JSONObject first = resultArr.getJSONObject(0);
            if (!first.optBoolean("success", true)) {
                throw new HttpException(400, first.toString());
            }
            JSONArray rows = first.optJSONArray("results");
            return rows == null ? new JSONArray() : rows;
        } catch (IOException ioe) {
            throw ioe;
        } catch (Exception e) {
            throw new IOException(e.getMessage() == null ? "Invalid D1 response" : e.getMessage());
        }
    }

    public static void scheduleRetry(Context ctx) {
        if (!canSync(ctx)) return;
        JobScheduler js = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        JobInfo info = new JobInfo.Builder(JOB_ID, new ComponentName(ctx, SyncJobService.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .setMinimumLatency(15_000L)
                .build();
        js.schedule(info);
    }

    public static void cancelRetry(Context ctx) {
        JobScheduler js = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js != null) js.cancel(JOB_ID);
    }

    private static String friendlyError(Exception e) {
        if (e instanceof HttpException) {
            HttpException he = (HttpException) e;
            try {
                JSONObject o = new JSONObject(he.body);
                JSONArray errs = o.optJSONArray("errors");
                if (errs != null && errs.length() > 0) {
                    String msg = errs.getJSONObject(0).optString("message", "");
                    if (!msg.isEmpty()) return msg;
                }
                String err = o.optString("error", "");
                if (!err.isEmpty()) return err;
            } catch (Exception ignored) {}
            return "Cloudflare error (" + he.code + ")";
        }
        String msg = e.getMessage() == null ? "Network error" : e.getMessage();
        return msg.length() > 100 ? msg.substring(0, 100) : msg;
    }

    private static boolean isOnline(Context ctx) {
        ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        Network net = cm.getActiveNetwork();
        if (net == null) return false;
        NetworkCapabilities caps = cm.getNetworkCapabilities(net);
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    private static String httpPost(String urlStr, String token, String jsonBody) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(TIMEOUT_MS);
        conn.setReadTimeout(TIMEOUT_MS);
        // Never follow redirects so the Bearer API token cannot leak to another host.
        conn.setInstanceFollowRedirects(false);
        conn.setDoOutput(true);
        conn.setRequestProperty("Authorization", "Bearer " + token);
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        conn.setRequestProperty("Accept", "application/json");
        try {
            byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
            }
            int code = conn.getResponseCode();
            InputStream in = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String body = in == null ? "" : readStream(in);
            if (code < 200 || code >= 300) {
                throw new HttpException(code, body);
            }
            return body;
        } finally {
            conn.disconnect();
        }
    }

    private static String readStream(InputStream in) throws IOException {
        try (InputStream stream = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int total = 0;
            int n;
            while ((n = stream.read(buf)) >= 0) {
                total += n;
                if (total > MAX_RESPONSE_BYTES) {
                    throw new IOException("Cloudflare response too large");
                }
                out.write(buf, 0, n);
            }
            return out.toString("UTF-8");
        }
    }

    private static final class HttpException extends IOException {
        final int code;
        final String body;

        HttpException(int code, String body) {
            super("HTTP " + code);
            this.code = code;
            this.body = body == null ? "" : body;
        }
    }

    public static final class SyncResult {
        public final boolean ok;
        public final String message;

        public SyncResult(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }
    }
}
