package com.magiii.televipnext.features.ui.chatlist;

import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.i18n.Keys;

/**
 * Pure-Java configuration for the per-slot Bottom Bar Tab Manager.
 * Slot 1 (Chats) is fixed as the primary page; Slots 2, 3, and 4 are independently configurable.
 */
public final class BottomBarTabsConfig {

    public static final int SLOT2_AUTO = 0;
    public static final int SLOT2_CONTACTS = 1;
    public static final int SLOT2_NEWS = 2;
    public static final int SLOT2_HIDE = 3;

    public static final int SLOT3_AUTO = 0;
    public static final int SLOT3_SETTINGS = 1;
    public static final int SLOT3_CALLS = 2;
    public static final int SLOT3_HIDE = 3;

    private BottomBarTabsConfig() {}

    /**
     * Immutable snapshot of all optional bottom navigation slot states.
     */
    public static final class Config {
        public final int slot2Mode;
        public final int slot3Mode;
        public final boolean hideProfile;
        public final boolean chatsBeforeNews;
        public final boolean compactBottomBar;
        public final boolean swipeSideMenu;

        public Config(int slot2Mode, int slot3Mode, boolean hideProfile, boolean chatsBeforeNews,
                      boolean compactBottomBar, boolean swipeSideMenu) {
            this.slot2Mode = sanitizeSlot2Mode(slot2Mode);
            this.slot3Mode = sanitizeSlot3Mode(slot3Mode);
            this.hideProfile = hideProfile;
            this.chatsBeforeNews = chatsBeforeNews;
            this.compactBottomBar = compactBottomBar;
            this.swipeSideMenu = swipeSideMenu;
        }

        public boolean isSlot2Hidden() {
            return slot2Mode == SLOT2_HIDE;
        }

        public boolean isSlot3Hidden() {
            return slot3Mode == SLOT3_HIDE;
        }

        public boolean isSlot4Hidden() {
            return hideProfile;
        }

        public boolean isAnyTabHidden() {
            return isSlot2Hidden() || isSlot3Hidden() || isSlot4Hidden();
        }

        public boolean isHideEntireBar() {
            return isSlot2Hidden() && isSlot3Hidden() && isSlot4Hidden();
        }

        public boolean shouldEnsureSettingsInOverflow() {
            return slot3Mode == SLOT3_HIDE || slot3Mode == SLOT3_CALLS;
        }

        public boolean isCustomized() {
            return slot2Mode != SLOT2_AUTO || slot3Mode != SLOT3_AUTO
                    || hideProfile || chatsBeforeNews || compactBottomBar || swipeSideMenu;
        }
    }

    public static int sanitizeSlot2Mode(int mode) {
        return (mode >= SLOT2_AUTO && mode <= SLOT2_HIDE) ? mode : SLOT2_AUTO;
    }

    public static int sanitizeSlot3Mode(int mode) {
        return (mode >= SLOT3_AUTO && mode <= SLOT3_HIDE) ? mode : SLOT3_AUTO;
    }

    public static String formatSummaryLabel(
            Config cfg, String defaultLabel, String customLabel, String hiddenLabel) {
        if (cfg == null || !cfg.isCustomized()) {
            return defaultLabel;
        }
        return cfg.isHideEntireBar() ? hiddenLabel : customLabel;
    }

    public static Config load() {
        return new Config(getSlot2Mode(), getSlot3Mode(), isProfileHidden(),
                isChatsBeforeNews(), isCompactBottomBar(), isSwipeSideMenu());
    }

    public static int getSlot2Mode() {
        if (!ConfigPreferences.isInitialized() || !ConfigPreferences.contains(Keys.BottomTabSlot2Mode)) {
            return SLOT2_AUTO;
        }
        return sanitizeSlot2Mode(ConfigPreferences.getInt(Keys.BottomTabSlot2Mode));
    }

    public static void setSlot2Mode(int mode) {
        int sanitized = sanitizeSlot2Mode(mode);
        if (!ConfigPreferences.isInitialized()) return;
        ConfigPreferences.putInt(Keys.BottomTabSlot2Mode, sanitized);
    }

    public static int getSlot3Mode() {
        if (!ConfigPreferences.isInitialized() || !ConfigPreferences.contains(Keys.BottomTabSlot3Mode)) {
            return SLOT3_AUTO;
        }
        return sanitizeSlot3Mode(ConfigPreferences.getInt(Keys.BottomTabSlot3Mode));
    }

    public static void setSlot3Mode(int mode) {
        int sanitized = sanitizeSlot3Mode(mode);
        if (!ConfigPreferences.isInitialized()) return;
        ConfigPreferences.putInt(Keys.BottomTabSlot3Mode, sanitized);
    }

    public static boolean isProfileHidden() {
        return ConfigPreferences.isInitialized()
                && ConfigPreferences.getBoolean(Keys.HideBottomTabProfile);
    }

    public static void setProfileHidden(boolean hidden) {
        if (!ConfigPreferences.isInitialized()) return;
        ConfigPreferences.putBoolean(Keys.HideBottomTabProfile, hidden);
    }

    public static boolean isChatsBeforeNews() {
        return ConfigPreferences.isInitialized()
                && ConfigPreferences.getBoolean(Keys.BottomTabsChatsFirst);
    }

    public static void setChatsBeforeNews(boolean chatsFirst) {
        if (!ConfigPreferences.isInitialized()) return;
        ConfigPreferences.putBoolean(Keys.BottomTabsChatsFirst, chatsFirst);
    }

    public static boolean isCompactBottomBar() {
        return ConfigPreferences.isInitialized()
                && ConfigPreferences.getBoolean(Keys.BottomTabsCompact);
    }

    public static void setCompactBottomBar(boolean compact) {
        if (!ConfigPreferences.isInitialized()) return;
        ConfigPreferences.putBoolean(Keys.BottomTabsCompact, compact);
    }

    public static boolean isSwipeSideMenu() {
        return ConfigPreferences.isInitialized()
                && ConfigPreferences.getBoolean(Keys.BottomTabsSideMenu);
    }

    public static void setSwipeSideMenu(boolean enabled) {
        if (!ConfigPreferences.isInitialized()) return;
        ConfigPreferences.putBoolean(Keys.BottomTabsSideMenu, enabled);
    }

    public static void resetToDefaults() {
        setSlot2Mode(SLOT2_AUTO);
        setSlot3Mode(SLOT3_AUTO);
        setProfileHidden(false);
        setChatsBeforeNews(false);
        setCompactBottomBar(false);
        setSwipeSideMenu(false);
    }

    public static boolean isSlot2Hidden() {
        return getSlot2Mode() == SLOT2_HIDE;
    }

    public static boolean isSlot3Hidden() {
        return getSlot3Mode() == SLOT3_HIDE;
    }

    public static boolean isSlot4Hidden() {
        return isProfileHidden();
    }

    public static boolean isAnyTabHidden() {
        return isSlot2Hidden() || isSlot3Hidden() || isSlot4Hidden();
    }

    public static boolean isHideEntireBar() {
        return isSlot2Hidden() && isSlot3Hidden() && isSlot4Hidden();
    }

    public static boolean shouldEnsureSettingsInOverflow() {
        int slot3 = getSlot3Mode();
        return slot3 == SLOT3_HIDE || slot3 == SLOT3_CALLS;
    }

    public static boolean isCustomized() {
        return getSlot2Mode() != SLOT2_AUTO || getSlot3Mode() != SLOT3_AUTO
                || isProfileHidden() || isChatsBeforeNews()
                || isCompactBottomBar() || isSwipeSideMenu();
    }
}
