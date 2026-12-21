package com.magiii.televipnext.features.ui.chatlist;

import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.i18n.Keys;

/**
 * Standalone preference helper for customizing the top-bar "Telegram" app header title
 * with a single unified text/emoji string (independent of Chat List settings).
 */
public final class CustomAppTitle {

    public static final int MAX_LENGTH = 32;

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

    public static String get() {
        if (!ConfigPreferences.isInitialized()) return "";
        return sanitize(ConfigPreferences.getString(Keys.CustomAppTitle));
    }

    public static void set(String raw) {
        if (!ConfigPreferences.isInitialized()) return;
        ConfigPreferences.putString(Keys.CustomAppTitle, sanitize(raw));
    }

    public static boolean isCustomized() {
        return !get().isEmpty();
    }
}
