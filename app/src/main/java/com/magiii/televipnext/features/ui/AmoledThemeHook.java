package com.magiii.televipnext.features.ui;

import com.magiii.televipnext.design.custom.DesignConfig;

/**
 * Compatibility facade for Pure AMOLED Black surface overrides, delegating live hook execution
 * cleanly to the unified {@link TelegramThemeEngine}.
 */
public final class AmoledThemeHook {

    public static final int COLOR_PURE_BLACK = TelegramThemeEngine.COLOR_PURE_BLACK;
    public static final int COLOR_AMOLED_ELEVATED = TelegramThemeEngine.COLOR_AMOLED_ELEVATED;
    public static final int COLOR_AMOLED_DIVIDER = TelegramThemeEngine.COLOR_AMOLED_DIVIDER;

    private AmoledThemeHook() {}

    /**
     * Pure-Java policy deciding whether a Telegram Theme color key name should be overridden
     * in AMOLED Black mode.
     */
    public static Integer resolveAmoledOverride(String keyName, int originalColor) {
        return TelegramThemeEngine.resolveAmoledOnlyOverride(keyName, originalColor);
    }

    public static boolean isEnabled() {
        DesignConfig.State st = DesignConfig.getState();
        return st != null && st.amoledBlackTelegram;
    }

    public static void init() {
        TelegramThemeEngine.init();
    }
}
