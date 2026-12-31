package com.khata.expensetracker.ui;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.util.Base64;
import android.view.Window;
import android.view.WindowManager;

import com.khata.expensetracker.data.KhataDb;
import com.khata.expensetracker.data.Prefs;

import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Optional app lock supporting both Android biometric/device credential and a local 4-digit Khata PIN.
 * Off by default. Persists the 5-minute unused session using elapsedRealtime() so
 * swiping from Recents does not force a re-unlock within 5 minutes.
 * PIN is stored only on-device as a salted PBKDF2-SHA256 hash (never synced to cloud).
 * Share-sheet receipt entry never touches this state, so it cannot unlock the main app.
 */
public final class AppLock {
    public static final long LOCK_TIMEOUT_MS = 5L * 60L * 1000L;
    public static final long REMIND_COOLDOWN_MS = 24L * 60L * 60L * 1000L;
    public static final int PIN_LENGTH = 4;
    public static final int MAX_PIN_ATTEMPTS = 5;
    public static final long PIN_LOCKOUT_MS = 30L * 1000L;
    private static final int PBKDF2_ITERATIONS = 100_000;

    private static int activeMainActivities = 0;

    private AppLock() {}

    public static boolean isDeviceSecure(Context ctx) {
        KeyguardManager km = (KeyguardManager) ctx.getSystemService(Context.KEYGUARD_SERVICE);
        return km != null && km.isDeviceSecure();
    }

    public static boolean isBiometricEnabled(Context ctx) {
        return Prefs.isLockBiometricEnabled(ctx);
    }

    public static void setBiometricEnabled(Context ctx, boolean enabled) {
        Prefs.setLockBiometricEnabled(ctx, enabled);
    }

    public static boolean canUseBiometric(Context ctx) {
        return isBiometricEnabled(ctx) && isDeviceSecure(ctx);
    }

    public static boolean hasPin(Context ctx) {
        return !Prefs.getPinHash(ctx).isEmpty() && !Prefs.getPinSalt(ctx).isEmpty();
    }

    public static boolean hasAnyMethod(Context ctx) {
        return canUseBiometric(ctx) || hasPin(ctx);
    }

    public static boolean setPin(Context ctx, String pin) {
        if (pin == null || pin.length() != PIN_LENGTH) return false;
        try {
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);
            byte[] hash = hashPin(pin, salt);
            Prefs.setPinCredentials(
                    ctx,
                    Base64.encodeToString(hash, Base64.NO_WRAP),
                    Base64.encodeToString(salt, Base64.NO_WRAP));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static void clearPin(Context ctx) {
        Prefs.clearPinCredentials(ctx);
    }

    public static int getPinLockoutRemainingSec(Context ctx) {
        long until = Prefs.getPinLockUntilMs(ctx);
        long now = System.currentTimeMillis();
        if (until <= now) return 0;
        long clamped = Math.min(until - now, PIN_LOCKOUT_MS);
        return (int) Math.ceil(clamped / 1000.0);
    }

    public static boolean verifyPin(Context ctx, String pin) {
        if (!hasPin(ctx) || pin == null || pin.length() != PIN_LENGTH) return false;
        if (getPinLockoutRemainingSec(ctx) > 0) return false;
        try {
            byte[] salt = Base64.decode(Prefs.getPinSalt(ctx), Base64.NO_WRAP);
            byte[] expected = Base64.decode(Prefs.getPinHash(ctx), Base64.NO_WRAP);
            byte[] actual = hashPin(pin, salt);
            if (MessageDigest.isEqual(expected, actual)) {
                Prefs.setPinFailureState(ctx, 0, 0L);
                return true;
            }
        } catch (Exception ignored) {
            // Fall through and count as failure.
        }
        int fails = Prefs.getPinFailCount(ctx) + 1;
        if (fails >= MAX_PIN_ATTEMPTS) {
            Prefs.setPinFailureState(ctx, 0, System.currentTimeMillis() + PIN_LOCKOUT_MS);
        } else {
            Prefs.setPinFailureState(ctx, fails, 0L);
        }
        return false;
    }

    private static byte[] hashPin(String pin, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, 256);
        try {
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return skf.generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    public static boolean isEnabled(Context ctx) {
        return Prefs.isAppLockEnabled(ctx);
    }

    public static void setEnabled(Context ctx, boolean enabled) {
        Prefs.setAppLockEnabled(ctx, enabled);
        if (enabled) {
            markUnlocked(ctx);
            Prefs.setLockNeverAsk(ctx, true);
        } else {
            Prefs.setLockState(ctx, false, 0L);
        }
    }

    public static void applySecureFlag(Activity activity) {
        Window w = activity.getWindow();
        if (w == null) return;
        if (isEnabled(activity)) {
            w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        } else {
            w.clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    public static boolean shouldShowPrompt(Context ctx) {
        if (isEnabled(ctx)) return false;
        if (Prefs.isLockNeverAsk(ctx)) return false;
        if (!KhataDb.get(ctx).hasAnyActiveEntry()) return false;
        return System.currentTimeMillis() >= Prefs.getLockPromptAfterMs(ctx);
    }

    public static void recordRemindLater(Context ctx) {
        Prefs.incrementLockRemindCount(ctx);
        Prefs.setLockPromptAfterMs(ctx, System.currentTimeMillis() + REMIND_COOLDOWN_MS);
    }

    public static void recordNeverAsk(Context ctx) {
        Prefs.setLockNeverAsk(ctx, true);
    }

    public static boolean isUnlocked(Context ctx) {
        if (!isEnabled(ctx)) return true;
        if (!hasAnyMethod(ctx)) return true;
        if (!Prefs.isAppLockUnlocked(ctx)) return false;
        long lastElapsed = Prefs.getLockLastElapsed(ctx);
        long nowElapsed = SystemClock.elapsedRealtime();
        // Device rebooted (monotonic clock reset) or idle timeout expired.
        if (lastElapsed <= 0L || nowElapsed < lastElapsed || nowElapsed - lastElapsed >= LOCK_TIMEOUT_MS) {
            Prefs.setLockState(ctx, false, 0L);
            return false;
        }
        return true;
    }

    public static void markUnlocked(Context ctx) {
        Prefs.setLockState(ctx, true, SystemClock.elapsedRealtime());
    }

    public static void onMainActivityStarted(Context ctx) {
        activeMainActivities++;
        if (isEnabled(ctx)) {
            isUnlocked(ctx);
        }
    }

    public static void onMainActivityStopped(Activity activity) {
        if (activeMainActivities > 0) activeMainActivities--;
        if (activeMainActivities == 0 && !activity.isChangingConfigurations()) {
            if (isEnabled(activity) && Prefs.isAppLockUnlocked(activity)) {
                Prefs.setLockState(activity, true, SystemClock.elapsedRealtime());
            }
        }
    }

    /** Returns true if LockActivity was launched and caller should skip rendering sensitive data. */
    public static boolean requireUnlock(Activity activity) {
        if (isUnlocked(activity)) return false;
        Intent i = new Intent(activity, LockActivity.class);
        activity.startActivity(i);
        activity.overridePendingTransition(0, 0);
        return true;
    }
}
