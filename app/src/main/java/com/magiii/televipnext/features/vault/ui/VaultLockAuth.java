package com.magiii.televipnext.features.vault.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.biometrics.BiometricPrompt;
import android.os.CancellationSignal;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.features.vault.VaultLockConfig;
import com.magiii.televipnext.features.vault.VaultLockSession;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Self-contained PIN pad &amp; Biometric authentication dialogs for optional Vault Lock.
 * <p>
 * Uses framework {@link BiometricPrompt} (without device-credential bypass) and a custom
 * {@code FLAG_SECURE} 4x3 numeric keypad so third-party IME keyboards never observe Vault PIN input.
 */
public final class VaultLockAuth {

    public interface PinCreatedCallback {
        void onPinCreated(String pin);
    }

    private VaultLockAuth() {}

    /**
     * Ensures Vault Lock is unlocked before invoking {@code onUnlocked}. Immediately runs
     * {@code onUnlocked} if Vault Lock is disabled or still within the configured grace timeout.
     */
    public static void promptUnlock(Activity activity, Runnable onUnlocked) {
        if (activity == null || activity.isFinishing() || onUnlocked == null) return;
        VaultLockConfig.State st = VaultLockConfig.load(activity);
        if (!st.enabled || !st.hasPinConfigured()
                || VaultLockSession.isUnlocked(st, System.currentTimeMillis())) {
            onUnlocked.run();
            return;
        }
        promptVerifyInternal(activity, Translator.get(Keys.VaultLockEnterPin), true, () -> {
            VaultLockSession.markUnlocked();
            onUnlocked.run();
        });
    }

    /**
     * Prompts the user to re-verify their current Vault PIN (or Biometric) before changing PIN or
     * disabling Vault Lock.
     */
    public static void promptVerifyCurrentPin(Activity activity, Runnable onVerified) {
        if (activity == null || activity.isFinishing() || onVerified == null) return;
        VaultLockConfig.State st = VaultLockConfig.load(activity);
        if (!st.hasPinConfigured()) {
            onVerified.run();
            return;
        }
        promptVerifyInternal(activity, Translator.get(Keys.VaultLockEnterPin), false, onVerified);
    }

    /**
     * Interactive 2-step PIN creation flow (Enter new PIN -&gt; Confirm PIN).
     */
    public static void promptCreatePin(Activity activity, String title, PinCreatedCallback callback) {
        if (activity == null || activity.isFinishing() || callback == null) return;
        showPinPadDialog(activity, title, false, null, firstPin ->
                showPinPadDialog(activity, Translator.get(Keys.HiddenChatsConfirmPin),
                        false, null, confirmPin -> {
                            if (firstPin.equals(confirmPin)) {
                                callback.onPinCreated(firstPin);
                            } else {
                                showPinPadDialog(activity, Translator.get(Keys.HiddenChatsPinMismatch),
                                        false, null, retry -> promptCreatePin(activity, title, callback));
                            }
                        }));
    }

    private static void promptVerifyInternal(
            Activity activity,
            String pinTitle,
            boolean markSessionOnBiometric,
            Runnable onVerified) {
        VaultLockConfig.State st = VaultLockConfig.load(activity);
        long remain = VaultLockConfig.getRemainingLockoutMs(st, System.currentTimeMillis());
        if (remain > 0L) {
            showPinPadDialog(activity, pinTitle, true, onVerified, null);
            return;
        }
        if (st.biometricEnabled) {
            if (tryBiometricUnlock(activity, () -> {
                if (markSessionOnBiometric) {
                    VaultLockSession.markUnlocked();
                }
                onVerified.run();
            }, () -> showPinPadDialog(activity, pinTitle, true, onVerified, null))) {
                return;
            }
        }
        showPinPadDialog(activity, pinTitle, true, onVerified, null);
    }

    private static boolean tryBiometricUnlock(Activity activity, Runnable onSuccess, Runnable onFallbackToPin) {
        try {
            CancellationSignal cancel = new CancellationSignal();
            BiometricPrompt prompt = new BiometricPrompt.Builder(activity)
                    .setTitle(Translator.get(Keys.Vault))
                    .setSubtitle(Translator.get(Keys.VaultLockBiometricSubtitle))
                    .setNegativeButton(Translator.get(Keys.HiddenChatsUsePin), activity.getMainExecutor(),
                            (d, w) -> onFallbackToPin.run())
                    .build();
            prompt.authenticate(cancel, activity.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    onSuccess.run();
                }

                @Override
                public void onAuthenticationError(int errorCode, CharSequence errString) {
                    if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED) {
                        onFallbackToPin.run();
                    }
                }
            });
            return true;
        } catch (Throwable t) {
            Logger.w("VaultLockAuth: BiometricPrompt unavailable: " + t.getMessage());
            return false;
        }
    }

    private static void showPinPadDialog(
            Activity activity,
            String title,
            boolean verifyMode,
            Runnable onVerified,
            PinCreatedCallback onCreated) {
        boolean light = Theme.isLight();
        UiDesign.Palette p = UiDesign.Palette.of(light);
        Typeface mediumTf = AndroidHelpers.mediumTypeface();
        final StringBuilder entered = new StringBuilder();
        final Dialog[] dlgRef = new Dialog[1];

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView dotsTv = new TextView(activity);
        dotsTv.setTextColor(p.textPrimary);
        dotsTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f);
        dotsTv.setTypeface(mediumTf);
        dotsTv.setGravity(Gravity.CENTER);
        dotsTv.setLetterSpacing(0.35f);
        dotsTv.setMinHeight(AndroidHelpers.dp(activity, 44));
        dotsTv.setText("\u25CB \u25CB \u25CB \u25CB");
        root.addView(dotsTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView statusTv = new TextView(activity);
        statusTv.setTextColor(p.textSecondary);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        statusTv.setGravity(Gravity.CENTER);
        statusTv.setPadding(0, AndroidHelpers.dp(activity, 2), 0, AndroidHelpers.dp(activity, 12));
        statusTv.setText(Translator.get(Keys.HiddenChatsPinLengthHint));
        if (verifyMode) {
            VaultLockConfig.State initSt = VaultLockConfig.load(activity);
            long initRem = VaultLockConfig.getRemainingLockoutMs(initSt, System.currentTimeMillis());
            if (initRem > 0L) {
                long secs = Math.max(1L, (initRem + 999L) / 1000L);
                statusTv.setTextColor(Color.rgb(229, 72, 77));
                statusTv.setText(Translator.get(Keys.HiddenChatsLockedOut, secs));
            }
        }
        root.addView(statusTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Runnable refreshDots = () -> {
            int len = entered.length();
            if (len == 0) {
                dotsTv.setText("\u25CB \u25CB \u25CB \u25CB");
                dotsTv.setTextColor(p.textSecondary);
            } else {
                StringBuilder sb = new StringBuilder();
                int displaySlots = Math.max(4, len);
                for (int i = 0; i < displaySlots; i++) {
                    if (i > 0) sb.append(' ');
                    sb.append(i < len ? '\u25CF' : '\u25CB');
                }
                dotsTv.setText(sb.toString());
                dotsTv.setTextColor(p.textPrimary);
            }
        };

        final AtomicBoolean verifying = new AtomicBoolean(false);
        Runnable submit = () -> {
            if (verifying.get()) return;
            String pin = entered.toString();
            if (!VaultLockConfig.isValidPinFormat(pin)) {
                statusTv.setTextColor(Color.rgb(229, 72, 77));
                statusTv.setText(Translator.get(Keys.HiddenChatsPinLengthHint));
                return;
            }
            if (!verifyMode) {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                if (onCreated != null) onCreated.onPinCreated(pin);
                return;
            }
            if (!verifying.compareAndSet(false, true)) return;
            final VaultLockConfig.State st = VaultLockConfig.load(activity).copy();
            final long now = System.currentTimeMillis();
            statusTv.setTextColor(p.textSecondary);
            statusTv.setText("\u2026");

            ModuleStorage.ioPool().execute(() -> {
                final int res;
                try {
                    res = VaultLockConfig.evaluatePinAttempt(st, pin, now);
                    VaultLockConfig.save(activity, st);
                } catch (Throwable t) {
                    Logger.e(t);
                    verifying.set(false);
                    MainThread.post(() -> {
                        if (!activity.isFinishing()) {
                            entered.setLength(0);
                            refreshDots.run();
                            statusTv.setTextColor(Color.rgb(229, 72, 77));
                            statusTv.setText(Translator.get(Keys.HiddenChatsWrongPin));
                        }
                    });
                    return;
                }
                MainThread.post(() -> {
                    verifying.set(false);
                    if (activity.isFinishing()) return;
                    if (res == VaultLockConfig.AUTH_OK) {
                        if (dlgRef[0] != null) dlgRef[0].dismiss();
                        if (onVerified != null) onVerified.run();
                    } else if (res == VaultLockConfig.AUTH_LOCKED_OUT) {
                        long secs = Math.max(1L, (VaultLockConfig.getRemainingLockoutMs(st, now) + 999L) / 1000L);
                        entered.setLength(0);
                        refreshDots.run();
                        statusTv.setTextColor(Color.rgb(229, 72, 77));
                        statusTv.setText(Translator.get(Keys.HiddenChatsLockedOut, secs));
                    } else {
                        entered.setLength(0);
                        refreshDots.run();
                        statusTv.setTextColor(Color.rgb(229, 72, 77));
                        long rem = VaultLockConfig.getRemainingLockoutMs(st, now);
                        if (rem > 0L) {
                            long secs = Math.max(1L, (rem + 999L) / 1000L);
                            statusTv.setText(Translator.get(Keys.HiddenChatsLockedOut, secs));
                        } else {
                            statusTv.setText(Translator.get(Keys.HiddenChatsWrongPin));
                        }
                    }
                });
            });
        };

        String[][] rows = {
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {"\u232B", "0", "\u2713"}
        };
        for (int r = 0; r < rows.length; r++) {
            LinearLayout rowLayout = new LinearLayout(activity);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            rowLayout.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            rowLayout.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (r > 0) rlp.topMargin = AndroidHelpers.dp(activity, 8);

            for (int c = 0; c < 3; c++) {
                final String label = rows[r][c];
                boolean isOk = "\u2713".equals(label);
                boolean isDel = "\u232B".equals(label);

                TextView keyBtn = new TextView(activity);
                keyBtn.setText(label);
                keyBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, isOk || isDel ? 19f : 20f);
                keyBtn.setTypeface(mediumTf);
                keyBtn.setGravity(Gravity.CENTER);
                keyBtn.setTextColor(isOk ? Color.WHITE : p.textPrimary);

                GradientDrawable kbg = new GradientDrawable();
                kbg.setCornerRadius(AndroidHelpers.dp(activity, 14));
                kbg.setColor(isOk ? p.accentBlue : p.accentSoft);
                keyBtn.setBackground(kbg);
                keyBtn.setForeground(UiDesign.createPillRippleOverlay(
                        isOk ? Color.argb(48, 255, 255, 255) : p.ripple, AndroidHelpers.dp(activity, 14)));
                UiDesign.attachPressScale(keyBtn);

                keyBtn.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    if (isDel) {
                        if (entered.length() > 0) {
                            entered.deleteCharAt(entered.length() - 1);
                            refreshDots.run();
                        }
                    } else if (isOk) {
                        submit.run();
                    } else if (entered.length() < VaultLockConfig.MAX_PIN_LENGTH) {
                        entered.append(label);
                        refreshDots.run();
                    }
                });

                LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(0, AndroidHelpers.dp(activity, 50), 1f);
                if (c > 0) klp.leftMargin = AndroidHelpers.dp(activity, 8);
                rowLayout.addView(keyBtn, klp);
            }
            root.addView(rowLayout, rlp);
        }

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Dialog dlg = new UiDialog.Builder(activity)
                .setTitle(title)
                .setScrollableView(scroll)
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
        dlgRef[0] = dlg;
        if (dlg != null && dlg.getWindow() != null) {
            VaultLockConfig.State cur = VaultLockConfig.load(activity);
            if (!verifyMode || cur.flagSecureEnabled) {
                dlg.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            }
        }
    }
}
