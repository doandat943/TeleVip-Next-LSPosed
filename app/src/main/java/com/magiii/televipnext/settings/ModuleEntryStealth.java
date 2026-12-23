package com.magiii.televipnext.settings;

import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.config.FeatureHookBootstrapper;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.MainThread;

/**
 * Controls stealth hiding of TeleVip Next entry points from Telegram menus (Settings, Classic
 * Settings, Navigation Drawer, Chat List overflow, and Quick Side Menu) and provides a
 * non-invasive 5-tap reopen gesture on Telegram's Settings version footer.
 */
public final class ModuleEntryStealth {

    public static final int SECRET_TAP_COUNT = 5;
    public static final long SECRET_TAP_WINDOW_MS = 1800L;
    public static final long MAX_SINGLE_TAP_MS = 380L;

    private static final int TAG_SECRET_REOPEN_BOUND = 0x5456_5330;

    private static final Object TAP_LOCK = new Object();
    private static int consecutiveTaps = 0;
    private static long lastTapMs = 0L;

    private ModuleEntryStealth() {}

    /**
     * Returns {@code true} when TeleVip Next menu entries should be concealed across Telegram UI.
     * Always returns {@code false} while Safe Mode ({@code PauseTeleVipHooks}) is active so users
     * (especially on standalone builds without a separate launcher app) can never lock themselves out.
     */
    public static boolean isHidden() {
        if (FeatureHookBootstrapper.isTeleVipPaused()) {
            return false;
        }
        ConfigItem item = ConfigManager.hideModuleEntry;
        if (item != null) {
            return item.isEnable();
        }
        return ConfigPreferences.isInitialized()
                && ConfigPreferences.getBoolean(Keys.HideModuleEntry);
    }

    /**
     * Pure-Java consecutive-tap detector for the hidden reopen gesture.
     * Resets automatically if the gap between consecutive taps exceeds {@value #SECRET_TAP_WINDOW_MS}ms.
     *
     * @return {@code true} on the {@value #SECRET_TAP_COUNT}th rapid tap, resetting the counter to 0
     */
    public static boolean recordSecretFooterTap(long nowMs) {
        synchronized (TAP_LOCK) {
            if (consecutiveTaps == 0 || lastTapMs == 0L || (nowMs - lastTapMs) > SECRET_TAP_WINDOW_MS || nowMs < lastTapMs) {
                consecutiveTaps = 1;
            } else {
                consecutiveTaps++;
            }
            lastTapMs = nowMs;
            if (consecutiveTaps >= SECRET_TAP_COUNT) {
                consecutiveTaps = 0;
                lastTapMs = 0L;
                return true;
            }
            return false;
        }
    }

    static void resetTapStateForTests() {
        synchronized (TAP_LOCK) {
            consecutiveTaps = 0;
            lastTapMs = 0L;
        }
    }

    /**
     * Attaches a non-consuming {@link View.OnTouchListener} to Telegram's Settings version footer
     * so 5 rapid taps reopen TeleVip Next Settings when stealth-hidden without interfering with
     * Telegram's native click or long-press Debug Menu.
     */
    public static void attachVersionFooterReopenTrigger(View view, SettingsController controller) {
        if (view == null || controller == null) return;
        if (Boolean.TRUE.equals(view.getTag(TAG_SECRET_REOPEN_BOUND))) return;
        view.setTag(TAG_SECRET_REOPEN_BOUND, Boolean.TRUE);

        final int touchSlop = view.getContext() != null
                ? ViewConfiguration.get(view.getContext()).getScaledTouchSlop()
                : 24;
        final float[] downPos = new float[2];
        final long[] downAt = new long[1];

        view.setOnTouchListener((v, ev) -> {
            if (ev == null || !isHidden()) {
                return false;
            }
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downPos[0] = ev.getX();
                downPos[1] = ev.getY();
                downAt[0] = SystemClock.uptimeMillis();
            } else if (action == MotionEvent.ACTION_UP && downAt[0] > 0L) {
                long now = SystemClock.uptimeMillis();
                long elapsed = now - downAt[0];
                downAt[0] = 0L;
                float dx = Math.abs(ev.getX() - downPos[0]);
                float dy = Math.abs(ev.getY() - downPos[1]);
                if (elapsed <= MAX_SINGLE_TAP_MS && dx <= touchSlop && dy <= touchSlop) {
                    if (recordSecretFooterTap(now)) {
                        try {
                            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                        } catch (Throwable ignored) {}
                        Logger.l("ModuleEntryStealth: opening TeleVip Next Settings via 5-tap version footer");
                        MainThread.post(controller::openView);
                    }
                }
            } else if (action == MotionEvent.ACTION_CANCEL) {
                downAt[0] = 0L;
            }
            return false;
        });
    }
}
