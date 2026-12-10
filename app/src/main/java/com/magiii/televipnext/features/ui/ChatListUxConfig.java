package com.magiii.televipnext.features.ui;

import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.language.Keys;

/**
 * Configuration store for Chat List &amp; Interface UX enhancements:
 * <ul>
 *     <li>Disable sideways swipe actions on chat list</li>
 *     <li>Turn off haptic feedback inside Telegram UI views</li>
 *     <li>Custom chat list title &amp; trailing emoji (local only)</li>
 *     <li>Long-press chat list title to open TeleVip Settings</li>
 *     <li>Hide folder tab unread counters</li>
 *     <li>Local peer nicknames ("Rename on this phone")</li>
 * </ul>
 */
public final class ChatListUxConfig {

    public static final int MAX_TITLE_LEN = 24;
    public static final int MAX_EMOJI_LEN = 8;

    public static final class State {
        public boolean enabled = false;
        public boolean disableChatSwipeActions = false;
        public boolean disableHapticFeedback = false;
        public boolean hideFolderTabCounters = false;
        public boolean longPressTitleOpensSettings = true;
        public String customTitle = "";
        public String titleEmoji = "";

        public State copy() {
            State c = new State();
            c.enabled = this.enabled;
            c.disableChatSwipeActions = this.disableChatSwipeActions;
            c.disableHapticFeedback = this.disableHapticFeedback;
            c.hideFolderTabCounters = this.hideFolderTabCounters;
            c.longPressTitleOpensSettings = this.longPressTitleOpensSettings;
            c.customTitle = sanitizeTitle(this.customTitle);
            c.titleEmoji = sanitizeEmoji(this.titleEmoji);
            return c;
        }

        public int activeCount() {
            int n = 0;
            if (disableChatSwipeActions) n++;
            if (disableHapticFeedback) n++;
            if (hideFolderTabCounters) n++;
            if (longPressTitleOpensSettings) n++;
            if (!customTitle.isEmpty() || !titleEmoji.isEmpty()) n++;
            return n;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.ChatListUxData, Keys.ChatListUx),
                    State::new)
            .copy(State::copy)
            .customParser(ChatListUxConfig::deserialize)
            .mirrorEnabled(s -> s.enabled)
            .build();

    private ChatListUxConfig() {}

    public static State load() {
        return STORE.get();
    }

    public static State loadCopy() {
        return STORE.getCopy();
    }

    public static void save(State state) {
        State norm = state != null ? state.copy() : new State();
        STORE.save(norm);
        if (ConfigManager.chatListUx != null) {
            ConfigManager.chatListUx.setEnable(norm.enabled);
        }
    }

    public static boolean isEnabled() {
        return load().enabled;
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static String sanitizeTitle(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        return t.length() > MAX_TITLE_LEN ? t.substring(0, MAX_TITLE_LEN) : t;
    }

    public static String sanitizeEmoji(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        return t.length() > MAX_EMOJI_LEN ? t.substring(0, MAX_EMOJI_LEN) : t;
    }

    /**
     * Formats the customized chat list title given Telegram's original title.
     */
    public static String formatCustomChatListTitle(State cfg, String originalTitle) {
        String orig = originalTitle != null ? originalTitle : "Telegram";
        if (cfg == null || !cfg.enabled) return orig;
        String base = !cfg.customTitle.isEmpty() ? cfg.customTitle : orig;
        if (!cfg.titleEmoji.isEmpty()) {
            return base + " " + cfg.titleEmoji;
        }
        return base;
    }

    /**
     * Parses a user-entered Telegram user/group/channel ID (supporting Bot API {@code -100...}
     * supergroup/channel IDs as well as raw positive/negative IDs).
     * Returns {@code 0L} when invalid.
     */
    public static long parseOpenByDialogId(String input) {
        if (input == null) return 0L;
        String s = input.trim();
        if (s.startsWith("#")) s = s.substring(1).trim();
        if (s.isEmpty()) return 0L;
        try {
            long val = Long.parseLong(s);
            if (val == 0L) return 0L;
            if (s.startsWith("-100") && s.length() > 4) {
                long channelId = Long.parseLong(s.substring(4));
                return channelId > 0L ? -channelId : 0L;
            }
            return val;
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    public static String serialize(State s) {
        if (s == null) s = new State();
        JsonObject o = new JsonObject();
        o.addProperty("enabled", s.enabled);
        o.addProperty("disableChatSwipeActions", s.disableChatSwipeActions);
        o.addProperty("disableHapticFeedback", s.disableHapticFeedback);
        o.addProperty("hideFolderTabCounters", s.hideFolderTabCounters);
        o.addProperty("longPressTitleOpensSettings", s.longPressTitleOpensSettings);
        o.addProperty("customTitle", sanitizeTitle(s.customTitle));
        o.addProperty("titleEmoji", sanitizeEmoji(s.titleEmoji));
        return o.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject o = JsonConfigStore.parseObject(json);
        if (o == null) return s;
        s.enabled = JsonConfigStore.optBool(o, "enabled", false);
        s.disableChatSwipeActions = JsonConfigStore.optBool(o, "disableChatSwipeActions", false);
        s.disableHapticFeedback = JsonConfigStore.optBool(o, "disableHapticFeedback", false);
        s.hideFolderTabCounters = JsonConfigStore.optBool(o, "hideFolderTabCounters", false);
        s.longPressTitleOpensSettings = JsonConfigStore.optBool(o, "longPressTitleOpensSettings", true);
        s.customTitle = sanitizeTitle(JsonConfigStore.optString(o, "customTitle", ""));
        s.titleEmoji = sanitizeEmoji(JsonConfigStore.optString(o, "titleEmoji", ""));
        return s;
    }

    public static String formatSummaryLabel(State s, String onLabel, String offLabel) {
        if (s == null || !s.enabled) return offLabel;
        int n = s.activeCount();
        if (n <= 0) return offLabel;
        return onLabel + " (" + n + "/5)";
    }
}
