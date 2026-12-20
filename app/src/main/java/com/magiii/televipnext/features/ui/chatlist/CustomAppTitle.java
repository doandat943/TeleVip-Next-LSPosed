package com.magiii.televipnext.features.ui.chatlist;

import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

/**
 * Standalone preference helper for customizing the top-bar "Telegram" app header title
 * with a single unified text/emoji string (independent of Chat List settings).
 */
public final class CustomAppTitle {

    public static final int MAX_LENGTH = 32;

    private static volatile boolean legacyMigrationChecked = false;

    private CustomAppTitle() {}

    /**
     * Trims whitespace, collapses line breaks to single spaces, and caps length to
     * {@value #MAX_LENGTH} chars without splitting UTF-16 surrogate pairs.
     */
    public static String sanitize(String raw) {
        if (raw == null) return "";
        String cleaned = raw.replace('\r', ' ').replace('\n', ' ').trim();
        if (cleaned.length() <= MAX_LENGTH) {
            return cleaned;
        }
        int cut = MAX_LENGTH;
        if (Character.isLowSurrogate(cleaned.charAt(cut))
                && Character.isHighSurrogate(cleaned.charAt(cut - 1))) {
            cut--;
        }
        return cleaned.substring(0, cut).trim();
    }

    public static boolean isTransientHeaderTitle(CharSequence title) {
        if (title == null || title.length() == 0) return false;
        String s = title.toString();
        return s.contains("...") || s.contains("\u2026");
    }

    public static String resolveDisplayTitle(String customTitle, String originalTitle) {
        String orig = originalTitle != null ? originalTitle : "Telegram";
        String sanitized = sanitize(customTitle);
        return !sanitized.isEmpty() ? sanitized : orig;
    }

    /**
     * One-shot migration preserving any custom title/emoji previously configured inside
     * {@link Keys#ChatListData} into the standalone {@link Keys#CustomAppTitle} preference.
     */
    public static void migrateLegacyFromChatListIfNeeded() {
        if (legacyMigrationChecked || !ConfigPreferences.isInitialized()) return;
        legacyMigrationChecked = true;
        if (ConfigPreferences.contains(Keys.CustomAppTitle)) return;
        String legacyJson = ConfigPreferences.getString(Keys.ChatListData);
        if (legacyJson == null || legacyJson.isEmpty()) return;
        String migrated = extractLegacyTitleFromChatListJson(legacyJson);
        if (!migrated.isEmpty()) {
            ConfigPreferences.putString(Keys.CustomAppTitle, migrated);
        }
    }

    static String extractLegacyTitleFromChatListJson(String chatListJson) {
        JsonObject o = JsonConfigStore.parseObject(chatListJson);
        if (o == null || !JsonConfigStore.optBool(o, "enabled", false)) {
            return "";
        }
        String legacyTitle = sanitize(JsonConfigStore.optString(o, "customTitle", ""));
        String legacyEmoji = sanitize(JsonConfigStore.optString(o, "titleEmoji", ""));
        if (legacyTitle.isEmpty() && legacyEmoji.isEmpty()) {
            return "";
        }
        if (legacyTitle.isEmpty()) {
            return sanitize("Telegram " + legacyEmoji);
        }
        if (legacyEmoji.isEmpty()) {
            return legacyTitle;
        }
        return sanitize(legacyTitle + " " + legacyEmoji);
    }

    public static String get() {
        migrateLegacyFromChatListIfNeeded();
        if (!ConfigPreferences.isInitialized()) return "";
        return sanitize(ConfigPreferences.getString(Keys.CustomAppTitle));
    }

    public static void set(String raw) {
        if (!ConfigPreferences.isInitialized()) return;
        legacyMigrationChecked = true;
        ConfigPreferences.putString(Keys.CustomAppTitle, sanitize(raw));
    }

    public static boolean isCustomized() {
        return !get().isEmpty();
    }

    static void resetMigrationFlagForTests() {
        legacyMigrationChecked = false;
    }
}
