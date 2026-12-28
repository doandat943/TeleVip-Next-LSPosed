package com.magiii.televipnext.features.ui.chatlist;

import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

/**
 * Configuration store for Chat List UX enhancements:
 * swipe/pull-to-archive guards, folder tab counters, hide "Your contacts on Telegram",
 * styled Unicode name search, chat preview buttons, and unread pinning.
 */
public final class ChatListConfig {

    public static final int PIN_UNREAD_ALL = 0;
    public static final int PIN_UNREAD_GROUPS_AND_CHANNELS = 1;

    public static int sanitizePinUnreadScope(int scope) {
        return scope == PIN_UNREAD_GROUPS_AND_CHANNELS
                ? PIN_UNREAD_GROUPS_AND_CHANNELS
                : PIN_UNREAD_ALL;
    }

    public static final class State {
        public boolean enabled = false;
        public boolean disableChatSwipeActions = false;
        public boolean hideFolderTabCounters = false;
        public boolean hideAllChatsTab = false;
        public boolean disablePullToArchive = false;
        public boolean hideContactsOnTelegram = false;
        public boolean findStyledUnicodeNames = false;
        public boolean chatPreviewActionButtons = false;
        public boolean pinUnreadChatsOnTop = false;
        public int pinUnreadScope = PIN_UNREAD_ALL;

        public State copy() {
            State c = new State();
            c.enabled = this.enabled;
            c.disableChatSwipeActions = this.disableChatSwipeActions;
            c.hideFolderTabCounters = this.hideFolderTabCounters;
            c.hideAllChatsTab = this.hideAllChatsTab;
            c.disablePullToArchive = this.disablePullToArchive;
            c.hideContactsOnTelegram = this.hideContactsOnTelegram;
            c.findStyledUnicodeNames = this.findStyledUnicodeNames;
            c.chatPreviewActionButtons = this.chatPreviewActionButtons;
            c.pinUnreadChatsOnTop = this.pinUnreadChatsOnTop;
            c.pinUnreadScope = sanitizePinUnreadScope(this.pinUnreadScope);
            return c;
        }

        public int activeCount() {
            int n = 0;
            if (disableChatSwipeActions) n++;
            if (hideFolderTabCounters) n++;
            if (hideAllChatsTab) n++;
            if (disablePullToArchive) n++;
            if (hideContactsOnTelegram) n++;
            if (findStyledUnicodeNames) n++;
            if (chatPreviewActionButtons) n++;
            if (pinUnreadChatsOnTop) n++;
            return n;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.ChatListData, Keys.ChatList),
                    State::new)
            .copy(State::copy)
            .customParser(ChatListConfig::deserialize)
            .customSerializer(ChatListConfig::serialize)
            .mirrorEnabled(s -> s.enabled)
            .build();

    private ChatListConfig() {}

    public static State load() {
        return STORE.get();
    }

    public static State loadCopy() {
        return STORE.getCopy();
    }

    public static void save(State state) {
        State norm = state != null ? state.copy() : new State();
        STORE.save(norm);
    }

    public static boolean isEnabled() {
        return load().enabled;
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static String serialize(State s) {
        if (s == null) s = new State();
        JsonObject o = new JsonObject();
        o.addProperty("enabled", s.enabled);
        o.addProperty("disableChatSwipeActions", s.disableChatSwipeActions);
        o.addProperty("hideFolderTabCounters", s.hideFolderTabCounters);
        o.addProperty("hideAllChatsTab", s.hideAllChatsTab);
        o.addProperty("disablePullToArchive", s.disablePullToArchive);
        o.addProperty("hideContactsOnTelegram", s.hideContactsOnTelegram);
        o.addProperty("findStyledUnicodeNames", s.findStyledUnicodeNames);
        o.addProperty("chatPreviewActionButtons", s.chatPreviewActionButtons);
        o.addProperty("pinUnreadChatsOnTop", s.pinUnreadChatsOnTop);
        o.addProperty("pinUnreadScope", sanitizePinUnreadScope(s.pinUnreadScope));
        return o.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject o = JsonConfigStore.parseObject(json);
        if (o == null) return s;
        s.enabled = JsonConfigStore.optBool(o, "enabled", false);
        s.disableChatSwipeActions = JsonConfigStore.optBool(o, "disableChatSwipeActions", false);
        s.hideFolderTabCounters = JsonConfigStore.optBool(o, "hideFolderTabCounters", false);
        s.hideAllChatsTab = JsonConfigStore.optBool(o, "hideAllChatsTab", false);
        s.disablePullToArchive = JsonConfigStore.optBool(o, "disablePullToArchive", false);
        s.hideContactsOnTelegram = JsonConfigStore.optBool(o, "hideContactsOnTelegram", false);
        s.findStyledUnicodeNames = JsonConfigStore.optBool(o, "findStyledUnicodeNames", false);
        s.chatPreviewActionButtons = JsonConfigStore.optBool(o, "chatPreviewActionButtons", false);
        s.pinUnreadChatsOnTop = JsonConfigStore.optBool(o, "pinUnreadChatsOnTop", false);
        s.pinUnreadScope = sanitizePinUnreadScope(
                JsonConfigStore.optInt(o, "pinUnreadScope", PIN_UNREAD_ALL));
        return s;
    }

    public static String formatSummaryLabel(State s, String onLabel, String offLabel) {
        if (s == null || !s.enabled) return offLabel;
        int n = s.activeCount();
        if (n <= 0) return offLabel;
        return onLabel + " (" + n + ")";
    }
}
