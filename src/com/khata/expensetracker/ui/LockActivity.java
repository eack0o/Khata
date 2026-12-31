package com.khata.expensetracker.ui;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.khata.expensetracker.R;
import com.khata.expensetracker.data.Prefs;

/**
 * Lock, verify, and 4-digit Khata PIN setup screen.
 * Supports both Android fingerprint/device credential and an offline local Khata PIN fallback.
 */
public final class LockActivity extends Activity {
    public static final String EXTRA_VERIFY_ONLY = "verify_only";
    public static final String EXTRA_TITLE = "prompt_title";
    public static final String EXTRA_SUBTITLE = "prompt_subtitle";
    public static final String EXTRA_MODE = "mode";
    public static final String EXTRA_FORCE_BIOMETRIC = "force_biometric";

    public static final String MODE_UNLOCK = "unlock";
    public static final String MODE_SET_PIN = "set_pin";

    private static final int REQ_DEVICE_CREDENTIAL = 301;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private String mode = MODE_UNLOCK;
    private boolean verifyOnly;
    private boolean forceBiometric;
    private String promptTitle;
    private String promptSubtitle;

    private boolean canBiometric;
    private boolean hasPin;
    private boolean showingPinView;
    private boolean promptActive;
    private boolean enablingFingerprintFromPin;
    private CancellationSignal cancelSignal;

    // PIN input state
    private final StringBuilder pinBuf = new StringBuilder(AppLock.PIN_LENGTH);
    private String firstPin;
    private boolean checkingPin;
    private TextView titleTv;
    private TextView subtitleTv;
    private LinearLayout dotsRow;
    private final View[] dots = new View[AppLock.PIN_LENGTH];

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);

        Intent intent = getIntent();
        if (intent != null) {
            String m = intent.getStringExtra(EXTRA_MODE);
            if (m != null && !m.isEmpty()) mode = m;
            verifyOnly = intent.getBooleanExtra(EXTRA_VERIFY_ONLY, false);
            forceBiometric = intent.getBooleanExtra(EXTRA_FORCE_BIOMETRIC, false);
            promptTitle = intent.getStringExtra(EXTRA_TITLE);
            promptSubtitle = intent.getStringExtra(EXTRA_SUBTITLE);
        }

        if (MODE_SET_PIN.equals(mode)) {
            if (promptTitle == null || promptTitle.isEmpty()) promptTitle = "Set Khata PIN";
            if (promptSubtitle == null || promptSubtitle.isEmpty()) promptSubtitle = "Choose a 4-digit PIN";
            buildPinUi(false);
            return;
        }

        canBiometric = forceBiometric ? AppLock.isDeviceSecure(this) : AppLock.canUseBiometric(this);
        hasPin = !forceBiometric && AppLock.hasPin(this);

        if (promptTitle == null || promptTitle.isEmpty()) promptTitle = "Unlock Khata";
        if (promptSubtitle == null || promptSubtitle.isEmpty()) {
            promptSubtitle = canBiometric
                    ? "Use fingerprint or your device lock"
                    : "Enter your 4-digit Khata PIN";
        }

        if (!canBiometric && !hasPin) {
            if (verifyOnly) {
                setResult(RESULT_CANCELED);
            } else {
                AppLock.markUnlocked(this);
            }
            finish();
            return;
        }

        if (canBiometric) {
            showBiometricUi();
            startAuthPrompt();
        } else {
            buildPinUi(false);
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        cancelPrompt();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (verifyOnly || MODE_SET_PIN.equals(mode)) {
            setResult(RESULT_CANCELED);
            finish();
            overridePendingTransition(0, 0);
            return;
        }
        // Never allow Back to reveal locked app screens.
        moveTaskToBack(true);
    }

    private void showBiometricUi() {
        showingPinView = false;
        int bg = ThemeHelper.color(this, R.attr.khataBg);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int border = ThemeHelper.color(this, R.attr.khataBorder);
        int accent = ThemeHelper.color(this, R.attr.khataAccent);
        int onAccent = ThemeHelper.color(this, R.attr.khataOnAccent);
        int chipBg = ThemeHelper.color(this, R.attr.khataChipBg);
        int pad = ThemeHelper.dp(this, 24);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(bg);
        root.setPadding(pad, pad, pad, pad);

        if (verifyOnly) {
            titleTv = new TextView(this);
            titleTv.setText(promptTitle);
            titleTv.setTextColor(text);
            titleTv.setTextSize(24);
            titleTv.setTypeface(Typeface.DEFAULT_BOLD);
            titleTv.setGravity(Gravity.CENTER);
            root.addView(titleTv);
        } else {
            KhataWordmarkView wordmark = new KhataWordmarkView(this, 30f, text);
            root.addView(wordmark, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        subtitleTv = new TextView(this);
        subtitleTv.setText(promptSubtitle);
        subtitleTv.setTextColor(muted);
        subtitleTv.setTextSize(14);
        subtitleTv.setGravity(Gravity.CENTER);
        subtitleTv.setPadding(0, ThemeHelper.dp(this, 8), 0, ThemeHelper.dp(this, 32));
        root.addView(subtitleTv);

        Button btnUnlock = UiKit.flatBtn(this, verifyOnly ? "Verify" : "Unlock", accent, onAccent, 0, 15, 12);
        btnUnlock.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startAuthPrompt();
            }
        });
        root.addView(btnUnlock, new LinearLayout.LayoutParams(
                ThemeHelper.dp(this, 200), ThemeHelper.dp(this, 50)));

        if (hasPin) {
            Button btnPin = UiKit.flatBtn(this, "Use Khata PIN", chipBg, text, border, 14, 12);
            btnPin.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    cancelPrompt();
                    buildPinUi(true);
                }
            });
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                    ThemeHelper.dp(this, 200), ThemeHelper.dp(this, 46));
            pLp.setMargins(0, ThemeHelper.dp(this, 10), 0, 0);
            root.addView(btnPin, pLp);
        }

        setContentView(root);
    }

    private void buildPinUi(boolean allowSwitchToBiometric) {
        showingPinView = true;
        pinBuf.setLength(0);
        int bg = ThemeHelper.color(this, R.attr.khataBg);
        int text = ThemeHelper.color(this, R.attr.khataText);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int pad = ThemeHelper.dp(this, 24);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(bg);
        root.setPadding(pad, ThemeHelper.dp(this, 56), pad, ThemeHelper.dp(this, 28));

        if (!MODE_SET_PIN.equals(mode) && !verifyOnly) {
            KhataWordmarkView wordmark = new KhataWordmarkView(this, 28f, text);
            LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            wLp.setMargins(0, 0, 0, ThemeHelper.dp(this, 10));
            root.addView(wordmark, wLp);
        } else {
            titleTv = new TextView(this);
            titleTv.setText(MODE_SET_PIN.equals(mode) ? "Set Khata PIN" : promptTitle);
            titleTv.setTextColor(text);
            titleTv.setTextSize(22);
            titleTv.setTypeface(Typeface.DEFAULT_BOLD);
            titleTv.setGravity(Gravity.CENTER);
            root.addView(titleTv);
        }

        subtitleTv = new TextView(this);
        subtitleTv.setText(MODE_SET_PIN.equals(mode) ? "Choose a 4-digit PIN" : "Enter your 4-digit Khata PIN");
        subtitleTv.setTextColor(muted);
        subtitleTv.setTextSize(13.5f);
        subtitleTv.setGravity(Gravity.CENTER);
        subtitleTv.setPadding(0, ThemeHelper.dp(this, 6), 0, ThemeHelper.dp(this, 26));
        root.addView(subtitleTv);

        // 4 flat dot indicators
        dotsRow = new LinearLayout(this);
        dotsRow.setOrientation(LinearLayout.HORIZONTAL);
        dotsRow.setGravity(Gravity.CENTER);
        int dotSize = ThemeHelper.dp(this, 13);
        int gap = ThemeHelper.dp(this, 10);
        for (int i = 0; i < AppLock.PIN_LENGTH; i++) {
            View d = new View(this);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dotSize, dotSize);
            dLp.setMargins(gap, 0, gap, 0);
            dots[i] = d;
            dotsRow.addView(d, dLp);
        }
        updateDots();
        root.addView(dotsRow);

        // Flexible spacer pushes keypad comfortably to thumb zone
        root.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        String[][] keys = {
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {"", "0", "⌫"}
        };
        LinearLayout padWrap = new LinearLayout(this);
        padWrap.setOrientation(LinearLayout.VERTICAL);
        padWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        for (String[] rowKeys : keys) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER);
            for (final String k : rowKeys) {
                TextView cell = new TextView(this);
                cell.setText(k);
                cell.setTextColor(text);
                cell.setTextSize("⌫".equals(k) ? 20 : 25);
                cell.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                cell.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                        ThemeHelper.dp(this, 84), ThemeHelper.dp(this, 64));
                if (!k.isEmpty()) {
                    cell.setClickable(true);
                    cell.setFocusable(true);
                    Motion.pressScale(cell);
                    cell.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            onKeyPress(k);
                        }
                    });
                }
                row.addView(cell, cLp);
            }
            padWrap.addView(row);
        }
        root.addView(padWrap);

        if (allowSwitchToBiometric && canBiometric) {
            TextView switchBio = new TextView(this);
            switchBio.setText("Use fingerprint / device lock");
            switchBio.setTextColor(muted);
            switchBio.setTextSize(13.5f);
            switchBio.setTypeface(Typeface.DEFAULT_BOLD);
            switchBio.setGravity(Gravity.CENTER);
            switchBio.setPadding(ThemeHelper.dp(this, 16), ThemeHelper.dp(this, 14),
                    ThemeHelper.dp(this, 16), ThemeHelper.dp(this, 4));
            Motion.pressScale(switchBio);
            switchBio.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showBiometricUi();
                    startAuthPrompt();
                }
            });
            root.addView(switchBio);
        } else if (!MODE_SET_PIN.equals(mode) && !verifyOnly && !canBiometric && AppLock.isDeviceSecure(this)) {
            TextView enableBio = new TextView(this);
            enableBio.setText("Use fingerprint instead?");
            enableBio.setTextColor(muted);
            enableBio.setTextSize(13.5f);
            enableBio.setTypeface(Typeface.DEFAULT_BOLD);
            enableBio.setGravity(Gravity.CENTER);
            enableBio.setPadding(ThemeHelper.dp(this, 16), ThemeHelper.dp(this, 14),
                    ThemeHelper.dp(this, 16), ThemeHelper.dp(this, 4));
            Motion.pressScale(enableBio);
            enableBio.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    promptSubtitle = "Confirm fingerprint or device lock";
                    enablingFingerprintFromPin = true;
                    showingPinView = false;
                    startAuthPrompt();
                }
            });
            root.addView(enableBio);
        } else if (MODE_SET_PIN.equals(mode)) {
            TextView cancelTv = new TextView(this);
            cancelTv.setText(R.string.cancel);
            cancelTv.setTextColor(muted);
            cancelTv.setTextSize(13.5f);
            cancelTv.setGravity(Gravity.CENTER);
            cancelTv.setPadding(ThemeHelper.dp(this, 16), ThemeHelper.dp(this, 14),
                    ThemeHelper.dp(this, 16), ThemeHelper.dp(this, 4));
            Motion.pressScale(cancelTv);
            cancelTv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    setResult(RESULT_CANCELED);
                    finish();
                    overridePendingTransition(0, 0);
                }
            });
            root.addView(cancelTv);
        }

        setContentView(root);
        if (!MODE_SET_PIN.equals(mode)) {
            int wait = AppLock.getPinLockoutRemainingSec(this);
            if (wait > 0) {
                showPinError("Too many tries. Wait " + wait + "s");
            }
        }
    }

    private void onKeyPress(String k) {
        if (checkingPin) return;
        if ("⌫".equals(k)) {
            if (pinBuf.length() > 0) {
                pinBuf.deleteCharAt(pinBuf.length() - 1);
                updateDots();
            }
            return;
        }
        if (pinBuf.length() >= AppLock.PIN_LENGTH) return;
        if (!MODE_SET_PIN.equals(mode)) {
            int wait = AppLock.getPinLockoutRemainingSec(this);
            if (wait > 0) {
                showPinError("Too many tries. Wait " + wait + "s");
                return;
            }
        }
        pinBuf.append(k);
        updateDots();
        if (pinBuf.length() == AppLock.PIN_LENGTH) {
            final String entered = pinBuf.toString();
            checkingPin = true;
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    handleCompletePin(entered);
                }
            }, 90);
        }
    }

    private void handleCompletePin(String entered) {
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        if (MODE_SET_PIN.equals(mode)) {
            if (firstPin == null) {
                firstPin = entered;
                pinBuf.setLength(0);
                updateDots();
                if (titleTv != null) titleTv.setText("Confirm PIN");
                subtitleTv.setTextColor(muted);
                subtitleTv.setText("Re-enter your 4-digit PIN");
                checkingPin = false;
                return;
            }
            if (!firstPin.equals(entered)) {
                firstPin = null;
                pinBuf.setLength(0);
                updateDots();
                if (titleTv != null) titleTv.setText("Set Khata PIN");
                showPinError("PINs didn't match. Try again");
                shakeDots();
                checkingPin = false;
                return;
            }
            boolean saved = AppLock.setPin(this, entered);
            checkingPin = false;
            if (!saved) {
                Toast.makeText(this, "Could not save PIN", Toast.LENGTH_SHORT).show();
                setResult(RESULT_CANCELED);
            } else {
                setResult(RESULT_OK);
            }
            finish();
            overridePendingTransition(0, 0);
            return;
        }

        // Verify or unlock mode (PBKDF2 runs off the main thread).
        new Thread(new Runnable() {
            @Override
            public void run() {
                final boolean ok = AppLock.verifyPin(LockActivity.this, entered);
                final int wait = ok ? 0 : AppLock.getPinLockoutRemainingSec(LockActivity.this);
                final int left = ok ? 0 : Math.max(0, AppLock.MAX_PIN_ATTEMPTS - Prefs.getPinFailCount(LockActivity.this));
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        checkingPin = false;
                        if (ok) {
                            onAuthSuccess();
                            return;
                        }
                        pinBuf.setLength(0);
                        updateDots();
                        shakeDots();
                        if (wait > 0) {
                            showPinError("Too many tries. Wait " + wait + "s");
                        } else {
                            showPinError("Wrong PIN (" + left + " left)");
                        }
                    }
                });
            }
        }).start();
    }

    private void showPinError(String msg) {
        if (subtitleTv == null) return;
        subtitleTv.setTextColor(ThemeHelper.color(this, R.attr.khataExpense));
        subtitleTv.setText(msg);
    }

    private void shakeDots() {
        if (dotsRow == null) return;
        final float d = ThemeHelper.dp(this, 10);
        dotsRow.animate().cancel();
        dotsRow.setTranslationX(-d);
        dotsRow.animate().translationX(d).setDuration(55).withEndAction(new Runnable() {
            @Override
            public void run() {
                dotsRow.animate().translationX(-d * 0.6f).setDuration(55).withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        dotsRow.animate().translationX(0f).setDuration(55).start();
                    }
                }).start();
            }
        }).start();
    }

    private void updateDots() {
        int accent = ThemeHelper.color(this, R.attr.khataAccent);
        int muted = ThemeHelper.color(this, R.attr.khataMuted);
        int stroke = Math.max(2, ThemeHelper.dp(this, 1.5f));
        for (int i = 0; i < AppLock.PIN_LENGTH; i++) {
            View d = dots[i];
            if (d == null) continue;
            GradientDrawable gd = new GradientDrawable();
            gd.setShape(GradientDrawable.OVAL);
            if (i < pinBuf.length()) {
                gd.setColor(accent);
            } else {
                gd.setColor(0x00000000);
                gd.setStroke(stroke, muted);
            }
            d.setBackground(gd);
        }
    }

    private void startAuthPrompt() {
        if (promptActive || showingPinView) return;
        promptActive = true;

        if (Build.VERSION.SDK_INT >= 29) {
            try {
                cancelSignal = new CancellationSignal();
                BiometricPrompt.Builder builder = new BiometricPrompt.Builder(this)
                        .setTitle(promptTitle)
                        .setSubtitle(promptSubtitle);
                if (Build.VERSION.SDK_INT >= 30) {
                    builder.setAllowedAuthenticators(
                            BiometricManager.Authenticators.BIOMETRIC_STRONG
                                    | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
                } else {
                    builder.setDeviceCredentialAllowed(true);
                }
                BiometricPrompt prompt = builder.build();
                prompt.authenticate(cancelSignal, getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        promptActive = false;
                        onAuthSuccess();
                    }

                    @Override
                    public void onAuthenticationError(int errorCode, CharSequence errString) {
                        promptActive = false;
                        if (enablingFingerprintFromPin) {
                            enablingFingerprintFromPin = false;
                            showingPinView = true;
                            return;
                        }
                        if (showingPinView) return;
                        if (verifyOnly && !hasPin) {
                            setResult(RESULT_CANCELED);
                            finish();
                            overridePendingTransition(0, 0);
                            return;
                        }
                        if (subtitleTv != null) {
                            subtitleTv.setText(hasPin
                                    ? "Tap Unlock to retry, or use your Khata PIN."
                                    : "Locked. Tap Unlock to try again.");
                        }
                    }

                    @Override
                    public void onAuthenticationFailed() {
                        // System prompt shows retry hint automatically.
                    }
                });
                return;
            } catch (Exception ignored) {
                promptActive = false;
            }
        }

        // API 26–28 fallback: system PIN / pattern / password / fingerprint confirm screen.
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        Intent intent = km == null ? null : km.createConfirmDeviceCredentialIntent(promptTitle, promptSubtitle);
        if (intent == null) {
            promptActive = false;
            if (hasPin) {
                buildPinUi(false);
            } else if (verifyOnly) {
                setResult(RESULT_CANCELED);
                finish();
            } else {
                onAuthSuccess();
            }
            return;
        }
        startActivityForResult(intent, REQ_DEVICE_CREDENTIAL);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_DEVICE_CREDENTIAL) {
            promptActive = false;
            if (resultCode == RESULT_OK) {
                onAuthSuccess();
            } else if (enablingFingerprintFromPin) {
                enablingFingerprintFromPin = false;
                showingPinView = true;
            } else if (verifyOnly && !hasPin) {
                setResult(RESULT_CANCELED);
                finish();
                overridePendingTransition(0, 0);
            } else if (subtitleTv != null) {
                subtitleTv.setText(hasPin
                        ? "Tap Unlock to retry, or use your Khata PIN."
                        : "Locked. Tap Unlock to try again.");
            }
        }
    }

    private void onAuthSuccess() {
        if (verifyOnly) {
            setResult(RESULT_OK);
        } else {
            if (enablingFingerprintFromPin) {
                enablingFingerprintFromPin = false;
                AppLock.setBiometricEnabled(this, true);
                Toast.makeText(this, "Fingerprint enabled", Toast.LENGTH_SHORT).show();
            }
            AppLock.markUnlocked(this);
        }
        finish();
        overridePendingTransition(0, 0);
    }

    private void cancelPrompt() {
        if (cancelSignal != null) {
            cancelSignal.cancel();
            cancelSignal = null;
        }
        promptActive = false;
    }
}
