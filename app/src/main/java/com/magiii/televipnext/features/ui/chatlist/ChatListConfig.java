package com.magiii.televipnext.features.ui.chatlist;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.features.chats.AutoCategoryFolders;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Configuration store for Chat List UX enhancements:
 * swipe/pull-to-archive guards, folder tab counters, hide "Your contacts on Telegram",
 * styled Unicode name search, chat preview buttons, unread pinning,
 * auto-category virtual tabs, and per-account default startup folder.
 */
public final class ChatListConfig {

    public static final int PIN_UNREAD_ALL = 0;
    public static final int PIN_UNREAD_GROUPS_AND_CHANNELS = 1;

    public static final int STARTUP_FOLDER_DEFAULT = -1;
    public static final int STARTUP_FOLDER_ALL_CHATS = 0;

    public static int sanitizePinUnreadScope(int scope) {
        return scope == PIN_UNREAD_GROUPS_AND_CHANNELS
                ? PIN_UNREAD_GROUPS_AND_CHANNELS
                : PIN_UNREAD_ALL;
    }

    public static int sanitizeStartupFolderId(int folderId) {
        return folderId >= 0 ? folderId : STARTUP_FOLDER_DEFAULT;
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
        public boolean countUnmutedOnly = false;
        public boolean unmutedUnreadFirst = false;
        public boolean loopFolderTabs = false;
        public boolean unreadBadgeOnBackButton = false;
        public boolean addToFolderInChat = false;

        public boolean autoCategoryTabs = false;
        public boolean catPrivate = true;
        public boolean catGroups = true;
        public boolean catChannels = true;
        public boolean catBots = true;
        public boolean catUnread = false;
        public boolean catOwner = false;
        public boolean catAdmin = false;
        public boolean catSecret = false;
        public boolean catMentioned = false;

        public Map<Long, Integer> startupFolderByUserId = new LinkedHashMap<>();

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
            c.countUnmutedOnly = this.countUnmutedOnly;
            c.unmutedUnreadFirst = this.unmutedUnreadFirst;
            c.loopFolderTabs = this.loopFolderTabs;
            c.unreadBadgeOnBackButton = this.unreadBadgeOnBackButton;
            c.addToFolderInChat = this.addToFolderInChat;
            c.autoCategoryTabs = this.autoCategoryTabs;
            c.catPrivate = this.catPrivate;
            c.catGroups = this.catGroups;
            c.catChannels = this.catChannels;
            c.catBots = this.catBots;
            c.catUnread = this.catUnread;
            c.catOwner = this.catOwner;
            c.catAdmin = this.catAdmin;
            c.catSecret = this.catSecret;
            c.catMentioned = this.catMentioned;
            c.startupFolderByUserId = copyStartupFolderMap(this.startupFolderByUserId);
            return c;
        }

        public boolean hasAnyAutoCategorySelected() {
            return catPrivate || catGroups || catChannels || catBots || catUnread
                    || catOwner || catAdmin || catSecret || catMentioned;
        }

        public boolean isAutoCategoryTabsActive() {
            return enabled && autoCategoryTabs && hasAnyAutoCategorySelected();
        }

        public int getStartupFolderId(long userId) {
            if (userId <= 0L || startupFolderByUserId == null) return STARTUP_FOLDER_DEFAULT;
            Integer val = startupFolderByUserId.get(userId);
            return val != null ? sanitizeStartupFolderId(val) : STARTUP_FOLDER_DEFAULT;
        }

        public void setStartupFolderId(long userId, int folderId) {
            if (userId <= 0L) return;
            if (startupFolderByUserId == null) {
                startupFolderByUserId = new LinkedHashMap<>();
            }
            int clean = sanitizeStartupFolderId(folderId);
            if (clean < 0) {
                startupFolderByUserId.remove(userId);
            } else {
                startupFolderByUserId.put(userId, clean);
            }
        }

        public boolean hasAnyStartupFolder() {
            if (startupFolderByUserId == null || startupFolderByUserId.isEmpty()) return false;
            for (Map.Entry<Long, Integer> e : startupFolderByUserId.entrySet()) {
                if (e.getKey() != null && e.getKey() > 0L
                        && e.getValue() != null && e.getValue() >= 0) {
                    return true;
                }
            }
            return false;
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
            if (countUnmutedOnly) n++;
            if (unmutedUnreadFirst) n++;
            if (loopFolderTabs) n++;
            if (unreadBadgeOnBackButton) n++;
            if (addToFolderInChat) n++;
            if (autoCategoryTabs && hasAnyAutoCategorySelected()) n++;
            if (hasAnyStartupFolder()) n++;
            return n;
        }
    }

    private static Map<Long, Integer> copyStartupFolderMap(Map<Long, Integer> source) {
        Map<Long, Integer> out = new LinkedHashMap<>();
        if (source == null || source.isEmpty()) return out;
        for (Map.Entry<Long, Integer> e : source.entrySet()) {
            if (e.getKey() != null && e.getKey() > 0L
                    && e.getValue() != null && e.getValue() >= 0) {
                out.put(e.getKey(), e.getValue());
            }
        }
        return out;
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

    public static boolean isAutoCategoryTabsActive() {
        return load().isAutoCategoryTabsActive();
    }

    public static int getStartupFolderId(long userId) {
        State s = load();
        if (!s.enabled) return STARTUP_FOLDER_DEFAULT;
        return s.getStartupFolderId(userId);
    }

    public static void setStartupFolderId(long userId, int folderId) {
        if (userId <= 0L) return;
        State copy = loadCopy();
        int clean = sanitizeStartupFolderId(folderId);
        copy.setStartupFolderId(userId, clean);
        if (clean >= 0) {
            copy.enabled = true;
        }
        save(copy);
    }

    public static boolean hasAnyStartupFolder() {
        State s = load();
        return s.enabled && s.hasAnyStartupFolder();
    }

    public static boolean disableAutoCategoryById(int filterId) {
        if (!AutoCategoryFolders.isReservedAutoCategoryId(filterId)) return false;
        State copy = loadCopy();
        boolean changed = false;
        switch (filterId) {
            case AutoCategoryFolders.AUTO_CAT_PRIVATE_ID:
                if (copy.catPrivate) { copy.catPrivate = false; changed = true; }
                break;
            case AutoCategoryFolders.AUTO_CAT_GROUPS_ID:
                if (copy.catGroups) { copy.catGroups = false; changed = true; }
                break;
            case AutoCategoryFolders.AUTO_CAT_CHANNELS_ID:
                if (copy.catChannels) { copy.catChannels = false; changed = true; }
                break;
            case AutoCategoryFolders.AUTO_CAT_BOTS_ID:
                if (copy.catBots) { copy.catBots = false; changed = true; }
                break;
            case AutoCategoryFolders.AUTO_CAT_UNREAD_ID:
                if (copy.catUnread) { copy.catUnread = false; changed = true; }
                break;
            case AutoCategoryFolders.AUTO_CAT_OWNER_ID:
                if (copy.catOwner) { copy.catOwner = false; changed = true; }
                break;
            case AutoCategoryFolders.AUTO_CAT_ADMIN_ID:
                if (copy.catAdmin) { copy.catAdmin = false; changed = true; }
                break;
            case AutoCategoryFolders.AUTO_CAT_SECRET_ID:
                if (copy.catSecret) { copy.catSecret = false; changed = true; }
                break;
            case AutoCategoryFolders.AUTO_CAT_MENTIONED_ID:
                if (copy.catMentioned) { copy.catMentioned = false; changed = true; }
                break;
            default:
                return false;
        }
        if (!copy.hasAnyAutoCategorySelected() && copy.autoCategoryTabs) {
            copy.autoCategoryTabs = false;
            changed = true;
        }
        if (changed) {
            save(copy);
        }
        return changed;
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    static void setTestStorage(JsonConfigStore.StorageAdapter adapter) {
        STORE.setTestStorage(adapter);
    }

    static void resetForTests() {
        STORE.resetForTests();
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
        o.addProperty("countUnmutedOnly", s.countUnmutedOnly);
        o.addProperty("unmutedUnreadFirst", s.unmutedUnreadFirst);
        o.addProperty("loopFolderTabs", s.loopFolderTabs);
        o.addProperty("unreadBadgeOnBackButton", s.unreadBadgeOnBackButton);
        o.addProperty("addToFolderInChat", s.addToFolderInChat);
        o.addProperty("autoCategoryTabs", s.autoCategoryTabs);
        o.addProperty("catPrivate", s.catPrivate);
        o.addProperty("catGroups", s.catGroups);
        o.addProperty("catChannels", s.catChannels);
        o.addProperty("catBots", s.catBots);
        o.addProperty("catUnread", s.catUnread);
        o.addProperty("catOwner", s.catOwner);
        o.addProperty("catAdmin", s.catAdmin);
        o.addProperty("catSecret", s.catSecret);
        o.addProperty("catMentioned", s.catMentioned);
        Map<Long, Integer> startupMap = copyStartupFolderMap(s.startupFolderByUserId);
        if (!startupMap.isEmpty()) {
            JsonObject sfObj = new JsonObject();
            for (Map.Entry<Long, Integer> e : startupMap.entrySet()) {
                sfObj.addProperty(String.valueOf(e.getKey()), e.getValue());
            }
            o.add("startupFolderByUserId", sfObj);
        }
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
        s.countUnmutedOnly = JsonConfigStore.optBool(o, "countUnmutedOnly", false);
        s.unmutedUnreadFirst = JsonConfigStore.optBool(o, "unmutedUnreadFirst", false);
        s.loopFolderTabs = JsonConfigStore.optBool(o, "loopFolderTabs", false);
        s.unreadBadgeOnBackButton = JsonConfigStore.optBool(o, "unreadBadgeOnBackButton", false);
        s.addToFolderInChat = JsonConfigStore.optBool(o, "addToFolderInChat", false);
        s.autoCategoryTabs = JsonConfigStore.optBool(o, "autoCategoryTabs", false);
        s.catPrivate = JsonConfigStore.optBool(o, "catPrivate", true);
        s.catGroups = JsonConfigStore.optBool(o, "catGroups", true);
        s.catChannels = JsonConfigStore.optBool(o, "catChannels", true);
        s.catBots = JsonConfigStore.optBool(o, "catBots", true);
        s.catUnread = JsonConfigStore.optBool(o, "catUnread", false);
        s.catOwner = JsonConfigStore.optBool(o, "catOwner", false);
        s.catAdmin = JsonConfigStore.optBool(o, "catAdmin", false);
        s.catSecret = JsonConfigStore.optBool(o, "catSecret", false);
        s.catMentioned = JsonConfigStore.optBool(o, "catMentioned", false);

        JsonElement sfEl = o.get("startupFolderByUserId");
        if (sfEl != null && sfEl.isJsonObject()) {
            JsonObject sfObj = sfEl.getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : sfObj.entrySet()) {
                try {
                    long uid = Long.parseLong(e.getKey());
                    if (uid <= 0L || e.getValue() == null || !e.getValue().isJsonPrimitive()) continue;
                    int fid = e.getValue().getAsInt();
                    if (fid >= 0) {
                        s.startupFolderByUserId.put(uid, fid);
                    }
                } catch (Throwable ignored) {}
            }
        }
        return s;
    }

    public static String formatSummaryLabel(State s, String onLabel, String offLabel) {
        if (s == null || !s.enabled) return offLabel;
        int n = s.activeCount();
        if (n <= 0) return offLabel;
        return onLabel + " (" + n + ")";
    }
}
