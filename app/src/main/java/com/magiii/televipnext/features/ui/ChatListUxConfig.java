package com.magiii.televipnext.features.ui;

import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.language.Keys;

/**
 * Configuration store for Chat List &amp; Navigation UX enhancements:
 * swipe/haptics guards, folder tab counters, custom main-header title/emoji,
 * long-press settings shortcut, disable pull-to-archive, hide "Your contacts on Telegram",
 * quiet contacts permission nag, styled Unicode name search, chat preview buttons, and unread pinning.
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
        // Wave 2 Chat List & Navigation UX
        public boolean disablePullToArchive = false;
        public boolean hideContactsOnTelegram = false;
        public boolean quietContactsNag = false;
        public boolean findStyledUnicodeNames = false;
        public boolean chatPreviewActionButtons = false;
        public boolean pinUnreadChatsOnTop = false;

        public State copy() {
            State c = new State();
            c.enabled = this.enabled;
            c.disableChatSwipeActions = this.disableChatSwipeActions;
            c.disableHapticFeedback = this.disableHapticFeedback;
            c.hideFolderTabCounters = this.hideFolderTabCounters;
            c.longPressTitleOpensSettings = this.longPressTitleOpensSettings;
            c.customTitle = sanitizeTitle(this.customTitle);
            c.titleEmoji = sanitizeEmoji(this.titleEmoji);
            c.disablePullToArchive = this.disablePullToArchive;
            c.hideContactsOnTelegram = this.hideContactsOnTelegram;
            c.quietContactsNag = this.quietContactsNag;
            c.findStyledUnicodeNames = this.findStyledUnicodeNames;
            c.chatPreviewActionButtons = this.chatPreviewActionButtons;
            c.pinUnreadChatsOnTop = this.pinUnreadChatsOnTop;
            return c;
        }

        public int activeCount() {
            int n = 0;
            if (disableChatSwipeActions) n++;
            if (disableHapticFeedback) n++;
            if (hideFolderTabCounters) n++;
            if (longPressTitleOpensSettings) n++;
            if (!customTitle.isEmpty() || !titleEmoji.isEmpty()) n++;
            if (disablePullToArchive) n++;
            if (hideContactsOnTelegram) n++;
            if (quietContactsNag) n++;
            if (findStyledUnicodeNames) n++;
            if (chatPreviewActionButtons) n++;
            if (pinUnreadChatsOnTop) n++;
            return n;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.ChatListUxData, Keys.ChatListUx),
                    State::new)
            .copy(State::copy)
            .customParser(ChatListUxConfig::deserialize)
            .customSerializer(ChatListUxConfig::serialize)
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

    public static boolean hasCustomHeaderTitle(State cfg) {
        return cfg != null && cfg.enabled && (!cfg.customTitle.isEmpty() || !cfg.titleEmoji.isEmpty());
    }

    public static boolean isTransientHeaderTitle(CharSequence title) {
        if (title == null || title.length() == 0) return false;
        String s = title.toString();
        return s.contains("...") || s.contains("\u2026");
    }

    public static String formatCustomChatListTitle(State cfg, String originalTitle) {
        String orig = originalTitle != null ? originalTitle : "Telegram";
        if (cfg == null || !cfg.enabled) return orig;
        String base = !cfg.customTitle.isEmpty() ? cfg.customTitle : orig;
        if (!cfg.titleEmoji.isEmpty()) {
            return base + " " + cfg.titleEmoji;
        }
        return base;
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
        o.addProperty("disablePullToArchive", s.disablePullToArchive);
        o.addProperty("hideContactsOnTelegram", s.hideContactsOnTelegram);
        o.addProperty("quietContactsNag", s.quietContactsNag);
        o.addProperty("findStyledUnicodeNames", s.findStyledUnicodeNames);
        o.addProperty("chatPreviewActionButtons", s.chatPreviewActionButtons);
        o.addProperty("pinUnreadChatsOnTop", s.pinUnreadChatsOnTop);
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
        s.disablePullToArchive = JsonConfigStore.optBool(o, "disablePullToArchive", false);
        s.hideContactsOnTelegram = JsonConfigStore.optBool(o, "hideContactsOnTelegram", false);
        s.quietContactsNag = JsonConfigStore.optBool(o, "quietContactsNag", false);
        s.findStyledUnicodeNames = JsonConfigStore.optBool(o, "findStyledUnicodeNames", false);
        s.chatPreviewActionButtons = JsonConfigStore.optBool(o, "chatPreviewActionButtons", false);
        s.pinUnreadChatsOnTop = JsonConfigStore.optBool(o, "pinUnreadChatsOnTop", false);
        return s;
    }

    public static String formatSummaryLabel(State s, String onLabel, String offLabel) {
        if (s == null || !s.enabled) return offLabel;
        int n = s.activeCount();
        if (n <= 0) return offLabel;
        return onLabel + " (" + n + ")";
    }
}
