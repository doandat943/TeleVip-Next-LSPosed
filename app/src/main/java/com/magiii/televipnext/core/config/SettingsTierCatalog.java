package com.magiii.televipnext.core.config;

import com.magiii.televipnext.language.Keys;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Classifies TeleVip Next settings items into essential ("Simple") vs power-user ("Advanced")
 * display tiers without hiding any item from search or disabling any underlying feature.
 */
public final class SettingsTierCatalog {

    private static final Set<String> ESSENTIAL_KEYS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            // Privacy
            Keys.HideSeen,
            Keys.HideTyping,
            Keys.HideStoryView,
            Keys.HideOnline,
            Keys.GhostOptionsAndExceptions,
            Keys.PrivacyShield,
            Keys.HiddenChatsVault,
            Keys.HidePhone,
            Keys.BlockAdsGroup,

            // Chats
            Keys.ShowDeletedMessages,
            Keys.SaveEditsHistory,
            Keys.MessageFilters,
            Keys.TranslatorProvider,
            Keys.ConfirmBeforeSending,
            Keys.ChatUxPack,
            Keys.RevealSpoilers,
            Keys.SecretMediaGroup,
            Keys.RemovesContentSaving,
            Keys.ExtraMediaSavingGroup,
            Keys.PlaybackPack,

            // Appearance
            Keys.LiquidGlassSettings,
            Keys.LiquidGlass,
            Keys.CustomAppFont,
            Keys.ShowUserID,
            Keys.ChatListUx,
            Keys.HideBottomBarTabs,
            Keys.HideStoriesGroup,

            // Tools
            Keys.DownloadSpeed,
            Keys.UploadSpeed,
            Keys.ProxyScraper,
            Keys.LocalPremiumStatus,
            Keys.LocalPremiumServerGuard,
            Keys.PauseTeleVipHooks,
            Keys.HideUpdateApp
    )));

    private SettingsTierCatalog() {}

    public static Set<String> getEssentialKeys() {
        return ESSENTIAL_KEYS;
    }

    public static boolean isEssentialKey(String key) {
        return key != null && ESSENTIAL_KEYS.contains(key);
    }

    public static List<ConfigItem> filterVisibleItems(List<ConfigItem> items, boolean simpleMode) {
        if (items == null || items.isEmpty()) {
            return Collections.emptyList();
        }
        if (!simpleMode) {
            return new ArrayList<>(items);
        }
        List<ConfigItem> visible = new ArrayList<>();
        for (ConfigItem item : items) {
            if (item != null && isEssentialKey(item.getKey())) {
                visible.add(item);
            }
        }
        return visible;
    }

    public static List<ConfigItem> collectHiddenItems(List<ConfigItem> items, boolean simpleMode) {
        if (!simpleMode || items == null || items.isEmpty()) {
            return Collections.emptyList();
        }
        List<ConfigItem> hidden = new ArrayList<>();
        for (ConfigItem item : items) {
            if (item != null && !isEssentialKey(item.getKey())) {
                hidden.add(item);
            }
        }
        return hidden;
    }

    public static int countHiddenItems(List<ConfigItem> items, boolean simpleMode) {
        return collectHiddenItems(items, simpleMode).size();
    }

    public static boolean isSimpleModeEnabled() {
        return ConfigPreferences.isInitialized() && ConfigPreferences.getBoolean(Keys.SettingsSimpleMode);
    }

    public static void setSimpleModeEnabled(boolean enabled) {
        if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putBoolean(Keys.SettingsSimpleMode, enabled);
        }
    }
}
