package com.magiii.televipnext.features.menus;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.features.messages.MessageMenuConfig;
import com.magiii.televipnext.language.Keys;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java configuration store and routing engine for TeleVip Next's unified
 * "Hub + Inline Pin" menu architecture across {@code ChatActivity}'s overflow menu ({@code ⋮})
 * and message context menu ({@code fillMessageMenu}).
 */
public final class MenuHubConfig {

    public static final int MODE_HUB = 0;
    public static final int MODE_FLAT = 1;

    // -------------------------------------------------------------------------
    // Group identifiers
    // -------------------------------------------------------------------------

    public static final String GROUP_MAIN_TOOLS = "main_tools";
    public static final String GROUP_MAIN_PRIVACY = "main_privacy";

    public static final String GROUP_CHAT_PRIVACY = "chat_privacy";
    public static final String GROUP_CHAT_NAVIGATION = "chat_nav";
    public static final String GROUP_CHAT_TOOLS = "chat_tools";

    public static final String GROUP_MSG_SAVE_FORWARD = "msg_save_forward";
    public static final String GROUP_MSG_AI_FILTER = "msg_ai_filter";
    public static final String GROUP_MSG_INSPECT = "msg_inspect";

    // -------------------------------------------------------------------------
    // 8 Main Menu (Dialogs ⋮) action IDs
    // -------------------------------------------------------------------------

    public static final String MAIN_TELEVIP_SETTINGS = "main.televip_settings";
    public static final String MAIN_PROXY = "main.proxy";
    public static final String MAIN_BOOKMARKS = "main.bookmarks";
    public static final String MAIN_VAULT = "main.vault";
    public static final String MAIN_PROXY_SCRAPER = "main.proxy_scraper";
    public static final String MAIN_DND = "main.dnd";
    public static final String MAIN_GHOST_MODE = "main.ghost_mode";
    public static final String MAIN_HIDDEN_CHATS = "main.hidden_chats";

    // -------------------------------------------------------------------------
    // 16 Chat ⋮ overflow action IDs
    // -------------------------------------------------------------------------

    public static final String CHAT_GHOST_MODE = "chat.ghost_mode";
    public static final String CHAT_MARK_READ = "chat.mark_read";
    public static final String CHAT_HIDE_CHAT = "chat.hide_chat";
    public static final String CHAT_FAKE_TYPING = "chat.fake_typing";
    public static final String CHAT_TO_BEGINNING = "chat.to_beginning";
    public static final String CHAT_TO_MESSAGE = "chat.to_message";
    public static final String CHAT_MY_MESSAGES = "chat.my_messages";
    public static final String CHAT_SEARCH_BY_SENDER = "chat.search_by_sender";
    public static final String CHAT_LINKED_CHANNEL = "chat.linked_channel";
    public static final String CHAT_AI_CATCHUP = "chat.ai_catchup";
    public static final String CHAT_TRANSLATE_DRAFT = "chat.translate_draft";
    public static final String CHAT_BOOKMARKS = "chat.bookmarks";
    public static final String CHAT_VAULT = "chat.vault";
    public static final String CHAT_MESSAGE_FILTERS = "chat.message_filters";
    public static final String CHAT_EXPORT_HISTORY = "chat.export_history";
    public static final String CHAT_WALLPAPER = "chat.wallpaper";

    // -------------------------------------------------------------------------
    // 23 Message context menu action IDs
    // -------------------------------------------------------------------------

    public static final String MSG_SAVE_TO_SAVED = "msg.save_to_saved";
    public static final String MSG_FORWARD_NO_QUOTE = "msg.forward_no_quote";
    public static final String MSG_FORWARD_PLAIN_TEXT = "msg.forward_plain_text";
    public static final String MSG_REPEAT = "msg.repeat";
    public static final String MSG_COPY_PART = "msg.copy_part";
    public static final String MSG_REPLY_IN_PRIVATE = "msg.reply_in_private";
    public static final String MSG_BOOKMARK = "msg.bookmark";
    public static final String MSG_SAVE_COVER_ART = "msg.save_cover_art";
    public static final String MSG_AI_ACTIONS = "msg.ai_actions";
    public static final String MSG_VOICE_STT = "msg.voice_stt";
    public static final String MSG_FILTER_MESSAGE = "msg.filter_message";
    public static final String MSG_DETAILS = "msg.details";
    public static final String MSG_SEND_READ_HERE = "msg.send_read_here";
    public static final String MSG_OUTGOING_READ_TIME = "msg.outgoing_read_time";
    public static final String MSG_EDITS_HISTORY = "msg.edits_history";
    public static final String MSG_DELETED_INFO = "msg.deleted_info";
    public static final String MSG_LOCAL_DELETE = "msg.local_delete";
    public static final String MSG_MARK_SECRET_VIEWED = "msg.mark_secret_viewed";
    public static final String MSG_VIEW_LYRICS = "msg.view_lyrics";
    public static final String MSG_DELETE_FROM_CACHE = "msg.delete_from_cache";
    public static final String MSG_HIDE_FOR_ME = "msg.hide_for_me";
    public static final String MSG_SEARCH_SENDER = "msg.search_sender";
    public static final String MSG_SENDER_MEDIA = "msg.sender_media";

    public static final class ActionMeta {
        public final String id;
        public final int numericId;
        public final String group;
        public final boolean defaultPinned;
        public final String titleKey;

        public ActionMeta(String id, int numericId, String group, boolean defaultPinned, String titleKey) {
            this.id = id;
            this.numericId = numericId;
            this.group = group;
            this.defaultPinned = defaultPinned;
            this.titleKey = titleKey;
        }
    }

    public static final List<ActionMeta> MAIN_ACTION_META;
    private static final Map<String, ActionMeta> MAIN_META_BY_ID;

    public static final List<ActionMeta> CHAT_ACTION_META;
    private static final Map<String, ActionMeta> CHAT_META_BY_ID;

    public static final List<ActionMeta> MESSAGE_ACTION_META;
    private static final Map<String, ActionMeta> MESSAGE_META_BY_ID;

    static {
        List<ActionMeta> main = new ArrayList<>();
        // Tools & Quick Access
        main.add(new ActionMeta(MAIN_TELEVIP_SETTINGS, -89, GROUP_MAIN_TOOLS, false, Keys.SettingsTitle));
        main.add(new ActionMeta(MAIN_PROXY, -87, GROUP_MAIN_TOOLS, false, Keys.MenuHubMainProxy));
        main.add(new ActionMeta(MAIN_BOOKMARKS, -83, GROUP_MAIN_TOOLS, false, Keys.BookmarksTitle));
        main.add(new ActionMeta(MAIN_VAULT, -84, GROUP_MAIN_TOOLS, false, Keys.VaultTitle));
        main.add(new ActionMeta(MAIN_PROXY_SCRAPER, -82, GROUP_MAIN_TOOLS, false, Keys.ProxyScraper));
        // Privacy & Mode Toggles
        main.add(new ActionMeta(MAIN_DND, -88, GROUP_MAIN_PRIVACY, false, Keys.NotificationGuardDndNow));
        main.add(new ActionMeta(MAIN_GHOST_MODE, -86, GROUP_MAIN_PRIVACY, false, Keys.GhostModeSettings));
        main.add(new ActionMeta(MAIN_HIDDEN_CHATS, -85, GROUP_MAIN_PRIVACY, false, Keys.HiddenChatsVault));
        MAIN_ACTION_META = Collections.unmodifiableList(main);

        Map<String, ActionMeta> mainMap = new LinkedHashMap<>();
        for (ActionMeta m : main) mainMap.put(m.id, m);
        MAIN_META_BY_ID = Collections.unmodifiableMap(mainMap);

        List<ActionMeta> chat = new ArrayList<>();
        // Privacy & Status
        chat.add(new ActionMeta(CHAT_GHOST_MODE, -124, GROUP_CHAT_PRIVACY, false, Keys.GhostModeSettings));
        chat.add(new ActionMeta(CHAT_MARK_READ, -123, GROUP_CHAT_PRIVACY, false, Keys.GhostMarkAsRead));
        chat.add(new ActionMeta(CHAT_HIDE_CHAT, -126, GROUP_CHAT_PRIVACY, false, Keys.HiddenChatsHideAction));
        chat.add(new ActionMeta(CHAT_FAKE_TYPING, -106, GROUP_CHAT_PRIVACY, false, Keys.ChatUxFakeTyping));
        // Navigation
        chat.add(new ActionMeta(CHAT_TO_BEGINNING, -117, GROUP_CHAT_NAVIGATION, false, Keys.ToTheBeginning));
        chat.add(new ActionMeta(CHAT_TO_MESSAGE, -118, GROUP_CHAT_NAVIGATION, false, Keys.ToTheMessage));
        chat.add(new ActionMeta(CHAT_MY_MESSAGES, -109, GROUP_CHAT_NAVIGATION, false, Keys.ChatUxMyMessages));
        chat.add(new ActionMeta(CHAT_SEARCH_BY_SENDER, -104, GROUP_CHAT_NAVIGATION, false, Keys.SearchBySenderTitle));
        chat.add(new ActionMeta(CHAT_LINKED_CHANNEL, -112, GROUP_CHAT_NAVIGATION, false, Keys.GoToLinkedChannel));
        // Tools & Data
        chat.add(new ActionMeta(CHAT_AI_CATCHUP, -115, GROUP_CHAT_TOOLS, false, Keys.AiCatchupTitle));
        chat.add(new ActionMeta(CHAT_TRANSLATE_DRAFT, -116, GROUP_CHAT_TOOLS, false, Keys.TranslatorBeforeSendDraft));
        chat.add(new ActionMeta(CHAT_BOOKMARKS, -114, GROUP_CHAT_TOOLS, false, Keys.BookmarksTitle));
        chat.add(new ActionMeta(CHAT_VAULT, -120, GROUP_CHAT_TOOLS, false, Keys.VaultTitle));
        chat.add(new ActionMeta(CHAT_MESSAGE_FILTERS, -119, GROUP_CHAT_TOOLS, false, Keys.MessageFilters));
        chat.add(new ActionMeta(CHAT_EXPORT_HISTORY, -113, GROUP_CHAT_TOOLS, false, Keys.ExportChatHistory));
        chat.add(new ActionMeta(CHAT_WALLPAPER, -105, GROUP_CHAT_TOOLS, false, Keys.PerChatWallpaperTitle));
        CHAT_ACTION_META = Collections.unmodifiableList(chat);

        Map<String, ActionMeta> chatMap = new LinkedHashMap<>();
        for (ActionMeta m : chat) chatMap.put(m.id, m);
        CHAT_META_BY_ID = Collections.unmodifiableMap(chatMap);

        List<ActionMeta> msg = new ArrayList<>();
        // Save & Forward
        msg.add(new ActionMeta(MSG_SAVE_TO_SAVED, 8353910, GROUP_MSG_SAVE_FORWARD, false, Keys.MsgMenuSaveToSaved));
        msg.add(new ActionMeta(MSG_FORWARD_NO_QUOTE, 8353911, GROUP_MSG_SAVE_FORWARD, false, Keys.MsgMenuForwardNoQuote));
        msg.add(new ActionMeta(MSG_FORWARD_PLAIN_TEXT, 8353918, GROUP_MSG_SAVE_FORWARD, false, Keys.MsgMenuForwardPlainText));
        msg.add(new ActionMeta(MSG_REPEAT, 8353912, GROUP_MSG_SAVE_FORWARD, false, Keys.MsgMenuRepeat));
        msg.add(new ActionMeta(MSG_COPY_PART, 8353913, GROUP_MSG_SAVE_FORWARD, false, Keys.MsgMenuCopyPart));
        msg.add(new ActionMeta(MSG_REPLY_IN_PRIVATE, 8353914, GROUP_MSG_SAVE_FORWARD, false, Keys.MsgMenuReplyInPrivate));
        msg.add(new ActionMeta(MSG_BOOKMARK, 8353916, GROUP_MSG_SAVE_FORWARD, false, Keys.MsgMenuBookmark));
        msg.add(new ActionMeta(MSG_SAVE_COVER_ART, 8353919, GROUP_MSG_SAVE_FORWARD, false, Keys.MsgMenuSaveCoverArt));
        // AI & Filtering
        msg.add(new ActionMeta(MSG_AI_ACTIONS, 8353904, GROUP_MSG_AI_FILTER, false, Keys.AiMessageMenuTitle));
        msg.add(new ActionMeta(MSG_VOICE_STT, 8353905, GROUP_MSG_AI_FILTER, false, Keys.AiVoiceTranscribeMenu));
        msg.add(new ActionMeta(MSG_FILTER_MESSAGE, 8353901, GROUP_MSG_AI_FILTER, false, Keys.FilterMessageAction));
        // Inspect & Manage
        msg.add(new ActionMeta(MSG_DETAILS, 8353917, GROUP_MSG_INSPECT, false, Keys.MsgMenuDetails));
        msg.add(new ActionMeta(MSG_SEND_READ_HERE, 8353921, GROUP_MSG_INSPECT, false, Keys.MsgMenuSendReadHere));
        msg.add(new ActionMeta(MSG_OUTGOING_READ_TIME, 8353903, GROUP_MSG_INSPECT, true, Keys.ShowOutgoingReadTime));
        msg.add(new ActionMeta(MSG_EDITS_HISTORY, 8353847, GROUP_MSG_INSPECT, true, Keys.EditsHistory));
        msg.add(new ActionMeta(MSG_DELETED_INFO, 99990, GROUP_MSG_INSPECT, true, Keys.DeletedMessageInfo));
        msg.add(new ActionMeta(MSG_LOCAL_DELETE, 99989, GROUP_MSG_INSPECT, true, Keys.DeleteLocally));
        msg.add(new ActionMeta(MSG_MARK_SECRET_VIEWED, 8353902, GROUP_MSG_INSPECT, true, Keys.MarkAsViewed));
        msg.add(new ActionMeta(MSG_VIEW_LYRICS, 8353922, GROUP_MSG_INSPECT, false, Keys.PlaybackViewLyrics));
        msg.add(new ActionMeta(MSG_DELETE_FROM_CACHE, 8353915, GROUP_MSG_INSPECT, false, Keys.MsgMenuDeleteFromCache));
        msg.add(new ActionMeta(MSG_HIDE_FOR_ME, 8353920, GROUP_MSG_INSPECT, false, Keys.MsgMenuHideForMe));
        msg.add(new ActionMeta(MSG_SEARCH_SENDER, 8353923, GROUP_MSG_INSPECT, false, Keys.SearchSenderMessages));
        msg.add(new ActionMeta(MSG_SENDER_MEDIA, 8353924, GROUP_MSG_INSPECT, false, Keys.SearchSenderMedia));
        MESSAGE_ACTION_META = Collections.unmodifiableList(msg);

        Map<String, ActionMeta> msgMap = new LinkedHashMap<>();
        for (ActionMeta m : msg) msgMap.put(m.id, m);
        MESSAGE_META_BY_ID = Collections.unmodifiableMap(msgMap);
    }

    public static final class RoutingResult {
        public final List<String> directIds;
        public final List<String> hubIds;
        public final boolean showHubEntry;

        public RoutingResult(List<String> directIds, List<String> hubIds, boolean showHubEntry) {
            this.directIds = Collections.unmodifiableList(directIds);
            this.hubIds = Collections.unmodifiableList(hubIds);
            this.showHubEntry = showHubEntry;
        }
    }

    public static final class State {
        public int mainMenuMode = MODE_HUB;
        public int chatMenuMode = MODE_HUB;
        public int messageMenuMode = MODE_HUB;
        public final Set<String> pinnedMainIds = new LinkedHashSet<>();
        public final Set<String> pinnedChatIds = new LinkedHashSet<>();
        public final Map<String, Boolean> messagePinOverrides = new LinkedHashMap<>();

        public State copy() {
            State c = new State();
            c.mainMenuMode = this.mainMenuMode;
            c.chatMenuMode = this.chatMenuMode;
            c.messageMenuMode = this.messageMenuMode;
            c.pinnedMainIds.addAll(this.pinnedMainIds);
            c.pinnedChatIds.addAll(this.pinnedChatIds);
            c.messagePinOverrides.putAll(this.messagePinOverrides);
            return c;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class, JsonConfigStore.configPrefsStorage(Keys.MenuHubData, null), State::new)
            .copy(State::copy)
            .customParser(MenuHubConfig::deserialize)
            .customSerializer(MenuHubConfig::serialize)
            .normalizer(MenuHubConfig::normalizeState)
            .build();

    private MenuHubConfig() {}

    public static State load() {
        return STORE.getCopy();
    }

    public static boolean save(State state) {
        return STORE.save(state != null ? state : new State());
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static int clampMode(int mode) {
        return mode == MODE_FLAT ? MODE_FLAT : MODE_HUB;
    }

    private static void normalizeState(State s) {
        if (s == null) return;
        s.mainMenuMode = clampMode(s.mainMenuMode);
        s.chatMenuMode = clampMode(s.chatMenuMode);
        s.messageMenuMode = clampMode(s.messageMenuMode);
        s.pinnedMainIds.removeIf(id -> id == null || !MAIN_META_BY_ID.containsKey(id));
        s.pinnedChatIds.removeIf(id -> id == null || !CHAT_META_BY_ID.containsKey(id));
        s.messagePinOverrides.entrySet().removeIf(e ->
                e.getKey() == null
                        || !MESSAGE_META_BY_ID.containsKey(e.getKey())
                        || e.getValue() == null
                        || e.getValue() == defaultMessagePinned(e.getKey()));
    }

    public static boolean defaultMessagePinned(String id) {
        ActionMeta m = MESSAGE_META_BY_ID.get(id);
        return m != null && m.defaultPinned;
    }

    public static boolean isMessagePackAction(String id) {
        if (id == null) return false;
        switch (id) {
            case MSG_SAVE_TO_SAVED:
            case MSG_FORWARD_NO_QUOTE:
            case MSG_REPEAT:
            case MSG_COPY_PART:
            case MSG_REPLY_IN_PRIVATE:
            case MSG_DELETE_FROM_CACHE:
            case MSG_BOOKMARK:
            case MSG_DETAILS:
            case MSG_FORWARD_PLAIN_TEXT:
            case MSG_SAVE_COVER_ART:
            case MSG_HIDE_FOR_ME:
            case MSG_SEND_READ_HERE:
                return true;
            default:
                return false;
        }
    }

    public static boolean isMessagePackActionEnabled(MessageMenuConfig.State cfg, String id) {
        if (cfg == null || id == null) return false;
        switch (id) {
            case MSG_SAVE_TO_SAVED: return cfg.saveToSavedMessages;
            case MSG_FORWARD_NO_QUOTE: return cfg.forwardNoQuote;
            case MSG_REPEAT: return cfg.repeatMessage;
            case MSG_COPY_PART: return cfg.copyPart;
            case MSG_REPLY_IN_PRIVATE: return cfg.replyInPrivate;
            case MSG_DELETE_FROM_CACHE: return cfg.deleteFromCache;
            case MSG_BOOKMARK: return cfg.bookmarkMessage;
            case MSG_DETAILS: return cfg.messageDetails;
            case MSG_FORWARD_PLAIN_TEXT: return cfg.forwardPlainText;
            case MSG_SAVE_COVER_ART: return cfg.saveCoverArt;
            case MSG_HIDE_FOR_ME: return cfg.hideForMe;
            case MSG_SEND_READ_HERE: return cfg.sendReadReceiptHere;
            default: return false;
        }
    }

    private static void setPinnedId(
            Set<String> target, Map<String, ActionMeta> validMeta, String id, boolean pinned) {
        if (target == null || id == null || !validMeta.containsKey(id)) return;
        if (pinned) {
            target.add(id);
        } else {
            target.remove(id);
        }
    }

    public static boolean isMainPinned(State s, String id) {
        return s != null && id != null && s.pinnedMainIds.contains(id);
    }

    public static void setMainPinned(State s, String id, boolean pinned) {
        if (s != null) setPinnedId(s.pinnedMainIds, MAIN_META_BY_ID, id, pinned);
    }

    public static boolean toggleMainPin(State s, String id) {
        boolean next = !isMainPinned(s, id);
        setMainPinned(s, id, next);
        return next;
    }

    public static boolean isChatPinned(State s, String id) {
        return s != null && id != null && s.pinnedChatIds.contains(id);
    }

    public static void setChatPinned(State s, String id, boolean pinned) {
        if (s != null) setPinnedId(s.pinnedChatIds, CHAT_META_BY_ID, id, pinned);
    }

    public static boolean toggleChatPin(State s, String id) {
        boolean next = !isChatPinned(s, id);
        setChatPinned(s, id, next);
        return next;
    }

    public static boolean isMessagePinned(State s, String id) {
        if (s != null && id != null && s.messagePinOverrides.containsKey(id)) {
            Boolean v = s.messagePinOverrides.get(id);
            if (v != null) return v;
        }
        return defaultMessagePinned(id);
    }

    public static void setMessagePinned(State s, String id, boolean pinned) {
        if (s == null || id == null || !MESSAGE_META_BY_ID.containsKey(id)) return;
        if (pinned == defaultMessagePinned(id)) {
            s.messagePinOverrides.remove(id);
        } else {
            s.messagePinOverrides.put(id, pinned);
        }
    }

    public static boolean toggleMessagePin(State s, String id) {
        boolean next = !isMessagePinned(s, id);
        setMessagePinned(s, id, next);
        return next;
    }

    public static int countCustomPinnedOverrides(State s) {
        return s == null ? 0 : (s.pinnedMainIds.size() + s.pinnedChatIds.size() + s.messagePinOverrides.size());
    }

    public static void resetPinnedOverrides(State s) {
        if (s == null) return;
        s.pinnedMainIds.clear();
        s.pinnedChatIds.clear();
        s.messagePinOverrides.clear();
    }

    public static RoutingResult resolveMainRouting(State s, List<String> availableIds) {
        State st = s != null ? s : new State();
        return resolvePinBasedRouting(st.mainMenuMode, st.pinnedMainIds, availableIds);
    }

    public static RoutingResult resolveChatRouting(State s, List<String> availableIds) {
        State st = s != null ? s : new State();
        return resolvePinBasedRouting(st.chatMenuMode, st.pinnedChatIds, availableIds);
    }

    private static RoutingResult resolvePinBasedRouting(
            int rawMode, Set<String> pinnedIds, List<String> availableIds) {
        int mode = clampMode(rawMode);
        List<String> direct = new ArrayList<>();
        List<String> hub = new ArrayList<>();
        if (availableIds != null) {
            for (String id : availableIds) {
                if (id == null) continue;
                if (mode == MODE_FLAT || (pinnedIds != null && pinnedIds.contains(id))) {
                    direct.add(id);
                } else {
                    hub.add(id);
                }
            }
        }
        return new RoutingResult(direct, hub, mode == MODE_HUB && !hub.isEmpty());
    }

    public static RoutingResult resolveMessageRouting(
            State s, MessageMenuConfig.State msgCfg, List<String> availableIds) {
        State st = s != null ? s : new State();
        int mode = clampMode(st.messageMenuMode);
        List<String> direct = new ArrayList<>();
        List<String> hub = new ArrayList<>();
        if (availableIds != null) {
            for (String id : availableIds) {
                if (id == null) continue;
                if (isMessagePackAction(id)
                        && msgCfg != null
                        && (!msgCfg.enabled || !isMessagePackActionEnabled(msgCfg, id))) {
                    continue;
                }
                if (mode == MODE_FLAT || isMessagePinned(st, id)) {
                    direct.add(id);
                } else {
                    hub.add(id);
                }
            }
        }
        return new RoutingResult(direct, hub, mode == MODE_HUB && !hub.isEmpty());
    }

    public static String formatSummaryLabel(
            State hubState, MessageMenuConfig.State msgCfg, String hubLabel, String flatLabel) {
        State s = hubState != null ? hubState : new State();
        String h = (hubLabel != null && !hubLabel.trim().isEmpty()) ? hubLabel.trim() : "Hub";
        String f = (flatLabel != null && !flatLabel.trim().isEmpty()) ? flatLabel.trim() : "Flat";
        boolean mainHub = clampMode(s.mainMenuMode) == MODE_HUB;
        boolean chatHub = clampMode(s.chatMenuMode) == MODE_HUB;
        boolean msgHub = clampMode(s.messageMenuMode) == MODE_HUB;
        String base;
        if (mainHub && chatHub && msgHub) {
            base = h;
        } else if (!mainHub && !chatHub && !msgHub) {
            base = f;
        } else {
            base = h + " / " + f;
        }
        int hiddenNative = msgCfg != null ? msgCfg.hiddenNativeOptionIds.size() : 0;
        if (hiddenNative > 0) {
            return base + " \u00B7 -" + hiddenNative;
        }
        return base;
    }

    public static String serialize(State s) {
        State st = s != null ? s : new State();
        JsonObject o = new JsonObject();
        o.addProperty("mainMenuMode", clampMode(st.mainMenuMode));
        o.addProperty("chatMenuMode", clampMode(st.chatMenuMode));
        o.addProperty("messageMenuMode", clampMode(st.messageMenuMode));

        JsonArray mainArr = new JsonArray();
        for (String id : st.pinnedMainIds) {
            if (id != null && MAIN_META_BY_ID.containsKey(id)) {
                mainArr.add(id);
            }
        }
        o.add("pinnedMainIds", mainArr);

        JsonArray chatArr = new JsonArray();
        for (String id : st.pinnedChatIds) {
            if (id != null && CHAT_META_BY_ID.containsKey(id)) {
                chatArr.add(id);
            }
        }
        o.add("pinnedChatIds", chatArr);

        JsonObject msgObj = new JsonObject();
        for (Map.Entry<String, Boolean> e : st.messagePinOverrides.entrySet()) {
            String key = e.getKey();
            Boolean val = e.getValue();
            if (key != null && val != null && MESSAGE_META_BY_ID.containsKey(key) && val != defaultMessagePinned(key)) {
                msgObj.addProperty(key, val);
            }
        }
        o.add("messagePinOverrides", msgObj);
        return o.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject o = JsonConfigStore.parseObject(json);
        if (o == null) return s;
        s.mainMenuMode = clampMode(JsonConfigStore.optInt(o, "mainMenuMode", MODE_HUB));
        s.chatMenuMode = clampMode(JsonConfigStore.optInt(o, "chatMenuMode", MODE_HUB));
        s.messageMenuMode = clampMode(JsonConfigStore.optInt(o, "messageMenuMode", MODE_HUB));

        if (o.has("pinnedMainIds") && o.get("pinnedMainIds").isJsonArray()) {
            for (JsonElement el : o.getAsJsonArray("pinnedMainIds")) {
                if (el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
                    setMainPinned(s, el.getAsString(), true);
                }
            }
        }
        if (o.has("pinnedChatIds") && o.get("pinnedChatIds").isJsonArray()) {
            for (JsonElement el : o.getAsJsonArray("pinnedChatIds")) {
                if (el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
                    setChatPinned(s, el.getAsString(), true);
                }
            }
        }
        if (o.has("messagePinOverrides") && o.get("messagePinOverrides").isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("messagePinOverrides").entrySet()) {
                JsonElement val = e.getValue();
                if (val != null && val.isJsonPrimitive() && val.getAsJsonPrimitive().isBoolean()) {
                    setMessagePinned(s, e.getKey(), val.getAsBoolean());
                }
            }
        }
        return s;
    }

    public static JsonConfigStore<State> getStoreForTests() {
        return STORE;
    }
}
