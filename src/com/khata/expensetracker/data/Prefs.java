package com.khata.expensetracker.data;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {
    public static final String THEME_SYSTEM = "system";
    public static final String THEME_LIGHT = "light";
    public static final String THEME_DARK = "dark";

    public static final String PALETTE_DEFAULT = "default";
    public static final String PALETTE_FOREST = "forest";
    public static final String PALETTE_TERRACOTTA = "terracotta";
    public static final String PALETTE_COBALT = "cobalt";

    private static final String FILE = "khata_prefs";
    private static final String KEY_THEME = "theme";
    private static final String KEY_PALETTE = "palette";
    private static final String KEY_USE_BS = "use_bs_calendar";

    // Optional BYO Cloudflare D1 backup (no accounts, token encrypted via Android Keystore).
    private static final String KEY_D1_ACCOUNT_ID = "d1_account_id";
    private static final String KEY_D1_DATABASE_ID = "d1_database_id";
    private static final String KEY_D1_TOKEN_ENC = "d1_token_enc";
    private static final String KEY_LAST_SYNC_MS = "last_sync_ms";
    private static final String KEY_LAST_SYNC_STATUS = "last_sync_status";
    private static final String KEY_LAST_EXPORT_MS = "last_export_ms";

    private static final String KEY_LOCK_UNLOCKED = "lock_unlocked";
    private static final String KEY_LOCK_LAST_ELAPSED = "lock_last_elapsed";
    private static final String KEY_LOCK_ENABLED = "lock_enabled";
    private static final String KEY_LOCK_BIOMETRIC = "lock_biometric";
    private static final String KEY_PIN_HASH = "pin_hash";
    private static final String KEY_PIN_SALT = "pin_salt";
    private static final String KEY_PIN_FAIL_COUNT = "pin_fail_count";
    private static final String KEY_PIN_LOCK_UNTIL_MS = "pin_lock_until_ms";
    private static final String KEY_LOCK_PROMPT_AFTER_MS = "lock_prompt_after_ms";
    private static final String KEY_LOCK_REMIND_COUNT = "lock_remind_count";
    private static final String KEY_LOCK_NEVER_ASK = "lock_never_ask";

    private static final String KEY_BUDGET_DAILY = "budget_daily_paisa";
    private static final String KEY_BUDGET_WEEKLY = "budget_weekly_paisa";
    private static final String KEY_BUDGET_MONTHLY = "budget_monthly_paisa";
    private static final String KEY_BUDGET_SPLITS_JSON = "budget_splits_json";
    private static final String KEY_BUDGET_SAVINGS = "budget_savings_paisa";
    private static final String KEY_BUDGET_UPDATED_AT = "budget_updated_at_ms";
    private static final String KEY_BUDGET_SYNC_PENDING = "budget_sync_pending";

    private Prefs() {}

    private static SharedPreferences sp(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static String getTheme(Context ctx) {
        return sp(ctx).getString(KEY_THEME, THEME_SYSTEM);
    }

    public static void setTheme(Context ctx, String theme) {
        sp(ctx).edit().putString(KEY_THEME, theme).apply();
    }

    public static String getPalette(Context ctx) {
        return sp(ctx).getString(KEY_PALETTE, PALETTE_DEFAULT);
    }

    public static void setPalette(Context ctx, String palette) {
        sp(ctx).edit().putString(KEY_PALETTE, palette == null ? PALETTE_DEFAULT : palette).apply();
    }

    public static boolean useBsCalendar(Context ctx) {
        return sp(ctx).getBoolean(KEY_USE_BS, false);
    }

    public static void setUseBsCalendar(Context ctx, boolean useBs) {
        sp(ctx).edit().putBoolean(KEY_USE_BS, useBs).apply();
    }

    public static String getD1AccountId(Context ctx) {
        return sp(ctx).getString(KEY_D1_ACCOUNT_ID, "").trim();
    }

    public static String getD1DatabaseId(Context ctx) {
        return sp(ctx).getString(KEY_D1_DATABASE_ID, "").trim();
    }

    public static String getD1ApiToken(Context ctx) {
        String enc = sp(ctx).getString(KEY_D1_TOKEN_ENC, "");
        return enc.isEmpty() ? "" : SecurePrefs.decrypt(enc).trim();
    }

    public static boolean setCloudConfig(Context ctx, String accountId, String databaseId, String apiToken) {
        String enc = SecurePrefs.encrypt(apiToken == null ? "" : apiToken.trim());
        if (enc.isEmpty()) return false;
        sp(ctx).edit()
                .putString(KEY_D1_ACCOUNT_ID, accountId == null ? "" : accountId.trim())
                .putString(KEY_D1_DATABASE_ID, databaseId == null ? "" : databaseId.trim())
                .putString(KEY_D1_TOKEN_ENC, enc)
                .putLong(KEY_LAST_SYNC_MS, 0L)
                .apply();
        return true;
    }

    public static void clearCloudConfig(Context ctx) {
        sp(ctx).edit()
                .remove(KEY_D1_ACCOUNT_ID)
                .remove(KEY_D1_DATABASE_ID)
                .remove(KEY_D1_TOKEN_ENC)
                .putLong(KEY_LAST_SYNC_MS, 0L)
                .putString(KEY_LAST_SYNC_STATUS, "Not connected")
                .apply();
    }

    public static boolean isCloudConfigured(Context ctx) {
        return !getD1AccountId(ctx).isEmpty()
                && !getD1DatabaseId(ctx).isEmpty()
                && !getD1ApiToken(ctx).isEmpty();
    }

    public static long getLastSyncMs(Context ctx) {
        return sp(ctx).getLong(KEY_LAST_SYNC_MS, 0L);
    }

    public static void setLastSyncMs(Context ctx, long ms) {
        sp(ctx).edit().putLong(KEY_LAST_SYNC_MS, ms).apply();
    }

    public static String getLastSyncStatus(Context ctx) {
        return sp(ctx).getString(KEY_LAST_SYNC_STATUS, "Not connected");
    }

    public static void setLastSyncStatus(Context ctx, String status) {
        sp(ctx).edit().putString(KEY_LAST_SYNC_STATUS, status == null ? "" : status).apply();
    }

    public static long getLastExportMs(Context ctx) {
        return sp(ctx).getLong(KEY_LAST_EXPORT_MS, 0L);
    }

    public static void setLastExportMs(Context ctx, long ms) {
        sp(ctx).edit().putLong(KEY_LAST_EXPORT_MS, ms).apply();
    }

    public static boolean isAppLockUnlocked(Context ctx) {
        return sp(ctx).getBoolean(KEY_LOCK_UNLOCKED, false);
    }

    public static long getLockLastElapsed(Context ctx) {
        return sp(ctx).getLong(KEY_LOCK_LAST_ELAPSED, 0L);
    }

    public static void setLockState(Context ctx, boolean unlocked, long elapsedMs) {
        sp(ctx).edit()
                .putBoolean(KEY_LOCK_UNLOCKED, unlocked)
                .putLong(KEY_LOCK_LAST_ELAPSED, elapsedMs)
                .apply();
    }

    public static boolean isAppLockEnabled(Context ctx) {
        return sp(ctx).getBoolean(KEY_LOCK_ENABLED, false);
    }

    public static void setAppLockEnabled(Context ctx, boolean enabled) {
        sp(ctx).edit().putBoolean(KEY_LOCK_ENABLED, enabled).apply();
    }

    public static boolean isLockBiometricEnabled(Context ctx) {
        return sp(ctx).getBoolean(KEY_LOCK_BIOMETRIC, true);
    }

    public static void setLockBiometricEnabled(Context ctx, boolean enabled) {
        sp(ctx).edit().putBoolean(KEY_LOCK_BIOMETRIC, enabled).apply();
    }

    public static String getPinHash(Context ctx) {
        return sp(ctx).getString(KEY_PIN_HASH, "");
    }

    public static String getPinSalt(Context ctx) {
        return sp(ctx).getString(KEY_PIN_SALT, "");
    }

    public static void setPinCredentials(Context ctx, String hashB64, String saltB64) {
        sp(ctx).edit()
                .putString(KEY_PIN_HASH, hashB64 == null ? "" : hashB64)
                .putString(KEY_PIN_SALT, saltB64 == null ? "" : saltB64)
                .putInt(KEY_PIN_FAIL_COUNT, 0)
                .putLong(KEY_PIN_LOCK_UNTIL_MS, 0L)
                .apply();
    }

    public static void clearPinCredentials(Context ctx) {
        sp(ctx).edit()
                .remove(KEY_PIN_HASH)
                .remove(KEY_PIN_SALT)
                .putInt(KEY_PIN_FAIL_COUNT, 0)
                .putLong(KEY_PIN_LOCK_UNTIL_MS, 0L)
                .apply();
    }

    public static int getPinFailCount(Context ctx) {
        return sp(ctx).getInt(KEY_PIN_FAIL_COUNT, 0);
    }

    public static long getPinLockUntilMs(Context ctx) {
        return sp(ctx).getLong(KEY_PIN_LOCK_UNTIL_MS, 0L);
    }

    public static void setPinFailureState(Context ctx, int failCount, long lockUntilMs) {
        sp(ctx).edit()
                .putInt(KEY_PIN_FAIL_COUNT, Math.max(0, failCount))
                .putLong(KEY_PIN_LOCK_UNTIL_MS, Math.max(0L, lockUntilMs))
                .apply();
    }

    public static long getLockPromptAfterMs(Context ctx) {
        return sp(ctx).getLong(KEY_LOCK_PROMPT_AFTER_MS, 0L);
    }

    public static void setLockPromptAfterMs(Context ctx, long ms) {
        sp(ctx).edit().putLong(KEY_LOCK_PROMPT_AFTER_MS, ms).apply();
    }

    public static int getLockRemindCount(Context ctx) {
        return sp(ctx).getInt(KEY_LOCK_REMIND_COUNT, 0);
    }

    public static void incrementLockRemindCount(Context ctx) {
        sp(ctx).edit().putInt(KEY_LOCK_REMIND_COUNT, getLockRemindCount(ctx) + 1).apply();
    }

    public static boolean isLockNeverAsk(Context ctx) {
        return sp(ctx).getBoolean(KEY_LOCK_NEVER_ASK, false);
    }

    public static void setLockNeverAsk(Context ctx, boolean never) {
        sp(ctx).edit().putBoolean(KEY_LOCK_NEVER_ASK, never).apply();
    }

    public static long getBudgetPaisa(Context ctx, String period) {
        if ("daily".equals(period)) return sp(ctx).getLong(KEY_BUDGET_DAILY, 0L);
        if ("weekly".equals(period)) return sp(ctx).getLong(KEY_BUDGET_WEEKLY, 0L);
        return sp(ctx).getLong(KEY_BUDGET_MONTHLY, 0L);
    }

    public static void setBudgetPaisa(Context ctx, String period, long paisa) {
        String key = "daily".equals(period) ? KEY_BUDGET_DAILY
                : ("weekly".equals(period) ? KEY_BUDGET_WEEKLY : KEY_BUDGET_MONTHLY);
        sp(ctx).edit().putLong(key, Math.max(0L, paisa)).apply();
    }

    public static String getBudgetSplitsJson(Context ctx) {
        return sp(ctx).getString(KEY_BUDGET_SPLITS_JSON, "{}");
    }

    public static void setBudgetSplits(Context ctx, String json, long savingsPaisa) {
        sp(ctx).edit()
                .putString(KEY_BUDGET_SPLITS_JSON, json == null ? "{}" : json)
                .putLong(KEY_BUDGET_SAVINGS, Math.max(0L, savingsPaisa))
                .apply();
    }

    public static long getBudgetSavingsPaisa(Context ctx) {
        return sp(ctx).getLong(KEY_BUDGET_SAVINGS, 0L);
    }

    public static void setBudgetConfig(Context ctx, long monthlyPaisa, String splitsJson) {
        SharedPreferences prefs = sp(ctx);
        long prev = prefs.getLong(KEY_BUDGET_UPDATED_AT, 0L);
        long updatedAt = Math.max(System.currentTimeMillis(), prev + 1L);
        prefs.edit()
                .putLong(KEY_BUDGET_MONTHLY, Math.max(0L, monthlyPaisa))
                .putString(KEY_BUDGET_SPLITS_JSON, splitsJson == null || splitsJson.isEmpty() ? "{}" : splitsJson)
                .putLong(KEY_BUDGET_SAVINGS, 0L)
                .putLong(KEY_BUDGET_UPDATED_AT, updatedAt)
                .putBoolean(KEY_BUDGET_SYNC_PENDING, true)
                .apply();
    }

    public static long getBudgetUpdatedAtMs(Context ctx) {
        return sp(ctx).getLong(KEY_BUDGET_UPDATED_AT, 0L);
    }

    public static boolean isBudgetSyncPending(Context ctx) {
        return sp(ctx).getBoolean(KEY_BUDGET_SYNC_PENDING, false);
    }

    public static void markBudgetSynced(Context ctx, long pushedUpdatedAtMs) {
        SharedPreferences prefs = sp(ctx);
        if (prefs.getLong(KEY_BUDGET_UPDATED_AT, 0L) == pushedUpdatedAtMs) {
            prefs.edit().putBoolean(KEY_BUDGET_SYNC_PENDING, false).apply();
        }
    }

    public static void applyBudgetFromSync(Context ctx, long monthlyPaisa, String splitsJson, long updatedAtMs) {
        SharedPreferences prefs = sp(ctx);
        long current = prefs.getLong(KEY_BUDGET_UPDATED_AT, 0L);
        if (updatedAtMs < current) return;
        prefs.edit()
                .putLong(KEY_BUDGET_MONTHLY, Math.max(0L, monthlyPaisa))
                .putString(KEY_BUDGET_SPLITS_JSON, splitsJson == null || splitsJson.isEmpty() ? "{}" : splitsJson)
                .putLong(KEY_BUDGET_SAVINGS, 0L)
                .putLong(KEY_BUDGET_UPDATED_AT, updatedAtMs)
                .putBoolean(KEY_BUDGET_SYNC_PENDING, false)
                .apply();
    }
}
