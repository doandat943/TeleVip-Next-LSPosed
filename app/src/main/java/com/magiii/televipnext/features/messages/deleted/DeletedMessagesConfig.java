package com.magiii.televipnext.features.messages.deleted;

import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.i18n.Translator;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Configuration, badge formatting, TTL expiration, and per-chat exclusion helpers
 * for the upgraded {@link ShowDeletedMessages} suite.
 */
public final class DeletedMessagesConfig {

    public static final int PART_ICON = 1 << 0;       // Vector trash icon
    public static final int PART_TEXT = 1 << 1;       // Localized "deleted" text
    public static final int PART_TIME = 1 << 2;       // Deletion timestamp (HH:mm)
    public static final int ALL_BADGE_PARTS = PART_ICON | PART_TEXT | PART_TIME;
    public static final int DEFAULT_BADGE_PARTS = PART_TEXT;

    public static final int COLOR_RED = 0;
    public static final int COLOR_BLUE = 3;

    public static final int FILTER_MODE_EXCLUDE = 0;
    public static final int FILTER_MODE_ALLOWLIST = 1;

    public static final int[] COLOR_PRESETS = {
            0xFFFF453A, // Classic Red
            0xFFFF9F0A, // Amber
            0xFFBF5AF2, // Purple
            0xFF2AABEE, // Telegram Blue
            0xFF8E8E93  // Neutral Gray
    };

    public static final int[] TTL_PRESET_DAYS = {0, 1, 7, 30, 90};

    private static final String PREF_IGNORE_BOTS = "showDeletedIgnoreBots";
    private static final String PREF_IGNORE_OWN = "showDeletedIgnoreOwn";
    private static final String PREF_HIGHLIGHT_BUBBLE = "showDeletedHighlightBubble";
    private static final String PREF_BADGE_PARTS = "showDeletedBadgePartsMask";
    private static final String PREF_COLOR_PRESET = "showDeletedColorPresetInt";
    private static final String PREF_TTL_DAYS = "showDeletedTtlDaysInt";
    private static final String PREF_EXCLUDED_CHATS = "showDeletedExcludedChats";
    private static final String PREF_FILTER_MODE = "showDeletedFilterModeInt";
    private static final String PREF_ALLOWED_CHATS = "showDeletedAllowedChats";

    private static volatile Snapshot cached;

    private DeletedMessagesConfig() {}

    public static final class Snapshot {
        public final boolean ignoreBots;
        public final boolean ignoreOwnMessages;
        public final boolean highlightBubble;
        public final int badgeParts;
        public final int colorPreset;
        public final int ttlDays;
        public final Map<Long, String> excludedDialogs;
        public final int filterMode;
        public final Map<String, String> excludedTargets;
        public final Map<String, String> allowedTargets;

        public Snapshot(
                boolean ignoreBots,
                boolean ignoreOwnMessages,
                boolean highlightBubble,
                int badgeParts,
                int colorPreset,
                int ttlDays,
                Map<Long, String> excludedDialogs) {
            this(ignoreBots, ignoreOwnMessages, highlightBubble, badgeParts, colorPreset, ttlDays,
                    FILTER_MODE_EXCLUDE, toTargetMapFromDialogs(excludedDialogs), null);
        }

        public Snapshot(
                boolean ignoreBots,
                boolean ignoreOwnMessages,
                boolean highlightBubble,
                int badgeParts,
                int colorPreset,
                int ttlDays,
                int filterMode,
                Map<String, String> excludedTargets,
                Map<String, String> allowedTargets) {
            this.ignoreBots = ignoreBots;
            this.ignoreOwnMessages = ignoreOwnMessages;
            this.highlightBubble = highlightBubble;
            this.badgeParts = normalizeBadgeParts(badgeParts);
            this.colorPreset = clampColorPreset(colorPreset);
            this.ttlDays = normalizeTtlDays(ttlDays);
            this.filterMode = normalizeFilterMode(filterMode);
            this.excludedTargets = excludedTargets != null
                    ? new LinkedHashMap<>(excludedTargets)
                    : new LinkedHashMap<>();
            this.allowedTargets = allowedTargets != null
                    ? new LinkedHashMap<>(allowedTargets)
                    : new LinkedHashMap<>();
            this.excludedDialogs = extractWholeDialogs(this.excludedTargets);
        }

        public boolean isAllowlistMode() {
            return filterMode == FILTER_MODE_ALLOWLIST;
        }

        public Map<String, String> getActiveTargets() {
            return isAllowlistMode() ? allowedTargets : excludedTargets;
        }

        public boolean hasTopicRulesForDialog(long dialogId) {
            return DeletedMessagesConfig.hasTopicRulesForDialog(getActiveTargets(), dialogId);
        }

        public boolean canDialogEverBeProtected(long dialogId) {
            return DeletedMessagesConfig.canDialogEverBeProtected(
                    filterMode, excludedTargets, allowedTargets, dialogId);
        }

        public boolean isTargetProtected(long dialogId, long topicId) {
            return DeletedMessagesConfig.isTargetProtected(
                    filterMode, excludedTargets, allowedTargets, dialogId, topicId);
        }

        public boolean isDialogExcluded(long dialogId) {
            return !canDialogEverBeProtected(dialogId);
        }
    }

    public static Snapshot load() {
        Snapshot snap = cached;
        if (snap != null) return snap;
        snap = readFromPrefs();
        cached = snap;
        return snap;
    }

    public static void invalidateCache() {
        cached = null;
    }

    private static Snapshot readFromPrefs() {
        boolean ignoreBots = ConfigPreferences.getBoolean(PREF_IGNORE_BOTS);
        boolean ignoreOwn = ConfigPreferences.getBoolean(PREF_IGNORE_OWN);
        boolean highlightBubble = ConfigPreferences.getBoolean(PREF_HIGHLIGHT_BUBBLE);
        int badgeParts = ConfigPreferences.contains(PREF_BADGE_PARTS)
                ? normalizeBadgeParts(ConfigPreferences.getInt(PREF_BADGE_PARTS))
                : DEFAULT_BADGE_PARTS;
        int color = ConfigPreferences.getInt(PREF_COLOR_PRESET);
        int ttl = ConfigPreferences.getInt(PREF_TTL_DAYS);
        int filterMode = normalizeFilterMode(ConfigPreferences.getInt(PREF_FILTER_MODE));
        String rawExcluded = ConfigPreferences.getString(PREF_EXCLUDED_CHATS);
        String rawAllowed = ConfigPreferences.getString(PREF_ALLOWED_CHATS);
        return new Snapshot(ignoreBots, ignoreOwn, highlightBubble,
                badgeParts, color, ttl, filterMode,
                parseTargetMap(rawExcluded), parseTargetMap(rawAllowed));
    }

    public static boolean isIgnoreBots() {
        return load().ignoreBots;
    }

    public static void setIgnoreBots(boolean value) {
        ConfigPreferences.putBoolean(PREF_IGNORE_BOTS, value);
        invalidateCache();
    }

    public static boolean isIgnoreOwnMessages() {
        return load().ignoreOwnMessages;
    }

    public static void setIgnoreOwnMessages(boolean value) {
        ConfigPreferences.putBoolean(PREF_IGNORE_OWN, value);
        invalidateCache();
    }

    public static boolean isHighlightBubble() {
        return load().highlightBubble;
    }

    public static void setHighlightBubble(boolean value) {
        ConfigPreferences.putBoolean(PREF_HIGHLIGHT_BUBBLE, value);
        invalidateCache();
    }

    public static int getBadgeParts() {
        return load().badgeParts;
    }

    public static void setBadgeParts(int partsMask) {
        ConfigPreferences.putInt(PREF_BADGE_PARTS, normalizeBadgeParts(partsMask));
        invalidateCache();
    }

    /**
     * Enables or disables a single badge component ({@link #PART_ICON}, {@link #PART_TEXT},
     * or {@link #PART_TIME}). Refuses to disable the last remaining enabled component so
     * deleted messages always remain visually distinguishable.
     *
     * @return {@code true} if the mask changed, {@code false} if blocked because it was the last part.
     */
    public static boolean setBadgePartEnabled(int partBit, boolean enabled) {
        int cur = getBadgeParts();
        int next = togglePartBit(cur, partBit, enabled);
        if (next == cur) return false;
        setBadgeParts(next);
        return true;
    }

    public static boolean isBadgePartEnabled(int partBit) {
        return hasBadgePart(getBadgeParts(), partBit);
    }

    public static int getColorPreset() {
        return load().colorPreset;
    }

    public static void setColorPreset(int preset) {
        ConfigPreferences.putInt(PREF_COLOR_PRESET, clampColorPreset(preset));
        invalidateCache();
    }

    public static int getTtlDays() {
        return load().ttlDays;
    }

    public static void setTtlDays(int days) {
        ConfigPreferences.putInt(PREF_TTL_DAYS, normalizeTtlDays(days));
        invalidateCache();
    }

    public static int getFilterMode() {
        return load().filterMode;
    }

    public static boolean isAllowlistMode() {
        return load().isAllowlistMode();
    }

    public static void setFilterMode(int mode) {
        ConfigPreferences.putInt(PREF_FILTER_MODE, normalizeFilterMode(mode));
        invalidateCache();
    }

    public static int normalizeFilterMode(int mode) {
        return mode == FILTER_MODE_ALLOWLIST ? FILTER_MODE_ALLOWLIST : FILTER_MODE_EXCLUDE;
    }

    public static String targetKey(long dialogId, long topicId) {
        if (dialogId == 0L) return "";
        return topicId > 0L ? (dialogId + "#" + topicId) : String.valueOf(dialogId);
    }

    public static long parseTargetDialogId(String key) {
        if (key == null || key.isEmpty()) return 0L;
        int hash = key.indexOf('#');
        String part = hash >= 0 ? key.substring(0, hash) : key;
        try {
            return Long.parseLong(part.trim());
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    public static long parseTargetTopicId(String key) {
        if (key == null || key.isEmpty()) return 0L;
        int hash = key.indexOf('#');
        if (hash < 0 || hash + 1 >= key.length()) return 0L;
        try {
            long tid = Long.parseLong(key.substring(hash + 1).trim());
            return tid > 0L ? tid : 0L;
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    public static Map<String, String> getActiveTargets() {
        return new LinkedHashMap<>(load().getActiveTargets());
    }

    public static Map<Long, String> getActiveWholeDialogs() {
        return extractWholeDialogs(load().getActiveTargets());
    }

    public static boolean isWholeDialogInActiveList(long dialogId) {
        if (dialogId == 0L) return false;
        return load().getActiveTargets().containsKey(String.valueOf(dialogId));
    }

    public static boolean isTopicInActiveList(long dialogId, long topicId) {
        if (dialogId == 0L || topicId <= 0L) return false;
        return load().getActiveTargets().containsKey(targetKey(dialogId, topicId));
    }

    public static void addActiveTarget(long dialogId, long topicId, String label) {
        if (dialogId == 0L) return;
        String key = targetKey(dialogId, topicId);
        if (key.isEmpty()) return;
        String safeTitle = (label != null && !label.trim().isEmpty()) ? label.trim() : key;
        if (isAllowlistMode()) {
            Map<String, String> map = new LinkedHashMap<>(load().allowedTargets);
            map.put(key, safeTitle);
            saveAllowedTargets(map);
        } else {
            Map<String, String> map = new LinkedHashMap<>(load().excludedTargets);
            map.put(key, safeTitle);
            saveExcludedTargets(map);
        }
    }

    public static void removeActiveTarget(String targetKey) {
        if (targetKey == null || targetKey.isEmpty()) return;
        if (isAllowlistMode()) {
            Map<String, String> map = new LinkedHashMap<>(load().allowedTargets);
            if (map.remove(targetKey) != null) {
                saveAllowedTargets(map);
            }
        } else {
            Map<String, String> map = new LinkedHashMap<>(load().excludedTargets);
            if (map.remove(targetKey) != null) {
                saveExcludedTargets(map);
            }
        }
    }

    public static void saveExcludedTargets(Map<String, String> targets) {
        ConfigPreferences.putString(PREF_EXCLUDED_CHATS, encodeTargetMap(targets));
        invalidateCache();
    }

    public static void saveAllowedTargets(Map<String, String> targets) {
        ConfigPreferences.putString(PREF_ALLOWED_CHATS, encodeTargetMap(targets));
        invalidateCache();
    }

    public static Map<Long, String> getExcludedDialogs() {
        return new LinkedHashMap<>(load().excludedDialogs);
    }

    public static boolean isDialogExcluded(long dialogId) {
        return load().isDialogExcluded(dialogId);
    }

    public static void addExcludedDialog(long dialogId, String title) {
        if (dialogId == 0L) return;
        Map<String, String> map = new LinkedHashMap<>(load().excludedTargets);
        String safeTitle = (title != null && !title.trim().isEmpty()) ? title.trim() : String.valueOf(dialogId);
        map.put(String.valueOf(dialogId), safeTitle);
        saveExcludedTargets(map);
    }

    public static void removeExcludedDialog(long dialogId) {
        Map<String, String> map = new LinkedHashMap<>(load().excludedTargets);
        if (map.remove(String.valueOf(dialogId)) != null) {
            saveExcludedTargets(map);
        }
    }

    public static void saveExcludedDialogs(Map<Long, String> dialogs) {
        Map<String, String> merged = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : load().excludedTargets.entrySet()) {
            if (parseTargetTopicId(e.getKey()) > 0L) {
                merged.put(e.getKey(), e.getValue());
            }
        }
        if (dialogs != null) {
            for (Map.Entry<Long, String> e : dialogs.entrySet()) {
                if (e.getKey() != null && e.getKey() != 0L) {
                    merged.put(String.valueOf(e.getKey()), e.getValue());
                }
            }
        }
        saveExcludedTargets(merged);
    }

    public static int normalizeBadgeParts(int mask) {
        int clean = mask & ALL_BADGE_PARTS;
        return clean != 0 ? clean : DEFAULT_BADGE_PARTS;
    }

    public static boolean hasBadgePart(int mask, int partBit) {
        return (normalizeBadgeParts(mask) & partBit) != 0;
    }

    public static int togglePartBit(int currentMask, int partBit, boolean enabled) {
        int cur = normalizeBadgeParts(currentMask);
        int bit = partBit & ALL_BADGE_PARTS;
        if (bit == 0) return cur;
        int candidate = enabled ? (cur | bit) : (cur & ~bit);
        return candidate != 0 ? candidate : cur;
    }

    public static int clampColorPreset(int preset) {
        return (preset >= 0 && preset < COLOR_PRESETS.length) ? preset : COLOR_RED;
    }

    public static int resolveBadgeColor(int preset) {
        return COLOR_PRESETS[clampColorPreset(preset)];
    }

    public static int resolveActiveBadgeColor() {
        return resolveBadgeColor(getColorPreset());
    }

    public static int normalizeTtlDays(int days) {
        return Math.max(0, days);
    }

    public static boolean isDialogExcluded(Map<Long, String> excluded, long dialogId) {
        if (excluded == null || excluded.isEmpty() || dialogId == 0L) return false;
        return excluded.containsKey(dialogId);
    }

    public static boolean hasTopicRulesForDialog(Map<String, String> targets, long dialogId) {
        if (targets == null || targets.isEmpty() || dialogId == 0L) return false;
        String prefix = dialogId + "#";
        for (String key : targets.keySet()) {
            if (key != null && key.startsWith(prefix) && parseTargetTopicId(key) > 0L) {
                return true;
            }
        }
        return false;
    }

    public static boolean canDialogEverBeProtected(
            int filterMode,
            Map<String, String> excludedTargets,
            Map<String, String> allowedTargets,
            long dialogId) {
        if (dialogId == 0L) return false;
        String wholeKey = String.valueOf(dialogId);
        if (normalizeFilterMode(filterMode) == FILTER_MODE_ALLOWLIST) {
            if (allowedTargets == null || allowedTargets.isEmpty()) return false;
            return allowedTargets.containsKey(wholeKey) || hasTopicRulesForDialog(allowedTargets, dialogId);
        }
        return excludedTargets == null || !excludedTargets.containsKey(wholeKey);
    }

    public static boolean isTargetProtected(
            int filterMode,
            Map<String, String> excludedTargets,
            Map<String, String> allowedTargets,
            long dialogId,
            long topicId) {
        if (dialogId == 0L) return false;
        String wholeKey = String.valueOf(dialogId);
        String topicKey = topicId > 0L ? targetKey(dialogId, topicId) : null;
        if (normalizeFilterMode(filterMode) == FILTER_MODE_ALLOWLIST) {
            if (allowedTargets == null || allowedTargets.isEmpty()) return false;
            if (allowedTargets.containsKey(wholeKey)) return true;
            return topicKey != null && allowedTargets.containsKey(topicKey);
        }
        if (excludedTargets == null || excludedTargets.isEmpty()) return true;
        if (excludedTargets.containsKey(wholeKey)) return false;
        return topicKey == null || !excludedTargets.containsKey(topicKey);
    }

    private static LinkedHashMap<String, String> toTargetMapFromDialogs(Map<Long, String> dialogs) {
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        if (dialogs == null) return out;
        for (Map.Entry<Long, String> e : dialogs.entrySet()) {
            if (e.getKey() != null && e.getKey() != 0L) {
                out.put(String.valueOf(e.getKey()), e.getValue() != null ? e.getValue() : String.valueOf(e.getKey()));
            }
        }
        return out;
    }

    private static LinkedHashMap<Long, String> extractWholeDialogs(Map<String, String> targets) {
        LinkedHashMap<Long, String> out = new LinkedHashMap<>();
        if (targets == null) return out;
        for (Map.Entry<String, String> e : targets.entrySet()) {
            if (parseTargetTopicId(e.getKey()) != 0L) continue;
            long did = parseTargetDialogId(e.getKey());
            if (did != 0L) {
                out.put(did, e.getValue());
            }
        }
        return out;
    }

    public static boolean includesIcon(int badgeParts) {
        return hasBadgePart(badgeParts, PART_ICON);
    }

    /**
     * Formats the text portion of the badge from composable {@code badgeParts} flags
     * ({@link #PART_ICON}, {@link #PART_TEXT}, {@link #PART_TIME}).
     * If only {@link #PART_TIME} is enabled and {@code deletedAtMs <= 0}, falls back to the
     * localized deleted text so historical messages still display an unmistakable badge.
     */
    private static final class BadgeTimeFmtHolder {
        SimpleDateFormat fmt;
        java.util.Locale locale;
        java.util.TimeZone tz;
    }

    private static final ThreadLocal<BadgeTimeFmtHolder> BADGE_TIME_FMT =
            ThreadLocal.withInitial(BadgeTimeFmtHolder::new);

    private static String formatBadgeClock(long deletedAtMs) {
        java.util.Locale locale = Translator.getCurrentLocale();
        if (locale == null) locale = java.util.Locale.getDefault();
        java.util.TimeZone tz = java.util.TimeZone.getDefault();
        BadgeTimeFmtHolder h = BADGE_TIME_FMT.get();
        if (h.fmt == null || !locale.equals(h.locale) || !tz.equals(h.tz)) {
            h.fmt = new SimpleDateFormat("HH:mm", locale);
            h.fmt.setTimeZone(tz);
            h.locale = locale;
            h.tz = tz;
        }
        return h.fmt.format(new Date(deletedAtMs));
    }

    public static String formatBadgeText(String localizedDeleted, int badgeParts, long deletedAtMs) {
        int mask = normalizeBadgeParts(badgeParts);
        boolean showIcon = (mask & PART_ICON) != 0;
        boolean showText = (mask & PART_TEXT) != 0;
        boolean showTime = (mask & PART_TIME) != 0;

        String base = (localizedDeleted != null && !localizedDeleted.trim().isEmpty())
                ? localizedDeleted.trim() : "deleted";
        String timeStr = (showTime && deletedAtMs > 0L)
                ? formatBadgeClock(deletedAtMs)
                : "";

        if (showText && !timeStr.isEmpty()) {
            return base + " \u00B7 " + timeStr;
        }
        if (showText) {
            return base;
        }
        if (!timeStr.isEmpty()) {
            return timeStr;
        }
        return showIcon ? "" : base;
    }

    /**
     * Formats elapsed time between original message send time (seconds) and deletion time (ms).
     */
    public static String formatDeletionDelta(long sentAtSec, long deletedAtMs) {
        if (sentAtSec <= 0L || deletedAtMs <= 0L) return "";
        long deltaSec = (deletedAtMs / 1000L) - sentAtSec;
        if (deltaSec < 0L) deltaSec = 0L;
        if (deltaSec < 60L) {
            return deltaSec + "s";
        }
        long mins = deltaSec / 60L;
        long remSec = deltaSec % 60L;
        if (mins < 60L) {
            return remSec > 0 ? (mins + "m " + remSec + "s") : (mins + "m");
        }
        long hours = mins / 60L;
        long remMin = mins % 60L;
        if (hours < 24L) {
            return remMin > 0 ? (hours + "h " + remMin + "m") : (hours + "h");
        }
        long days = hours / 24L;
        long remHours = hours % 24L;
        return remHours > 0 ? (days + "d " + remHours + "h") : (days + "d");
    }

    public static String encodeTargetMap(Map<String, String> targets) {
        if (targets == null || targets.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (Map.Entry<String, String> e : targets.entrySet()) {
            String key = e.getKey();
            long did = parseTargetDialogId(key);
            if (did == 0L) continue;
            long tid = parseTargetTopicId(key);
            String canonical = targetKey(did, tid);
            if (!first) sb.append('\n');
            first = false;
            String title = e.getValue() != null ? e.getValue() : "";
            title = title.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ').trim();
            sb.append(canonical).append('\t').append(title);
        }
        return sb.toString();
    }

    public static LinkedHashMap<String, String> parseTargetMap(String raw) {
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) return out;
        String[] lines = raw.split("\n");
        for (String line : lines) {
            if (line == null || line.trim().isEmpty()) continue;
            int tab = line.indexOf('\t');
            String idPart = tab >= 0 ? line.substring(0, tab).trim() : line.trim();
            String titlePart = tab >= 0 ? line.substring(tab + 1).trim() : "";
            long did = parseTargetDialogId(idPart);
            if (did == 0L) continue;
            long tid = parseTargetTopicId(idPart);
            String canonical = targetKey(did, tid);
            out.put(canonical, titlePart.isEmpty() ? canonical : titlePart);
        }
        return out;
    }

    public static String encodeExcludedDialogs(Map<Long, String> dialogs) {
        return encodeTargetMap(toTargetMapFromDialogs(dialogs));
    }

    public static LinkedHashMap<Long, String> parseExcludedDialogs(String raw) {
        return extractWholeDialogs(parseTargetMap(raw));
    }
}
