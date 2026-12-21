package com.magiii.televipnext.features.menus;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.features.messages.menu.MessageMenuConfig;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java configuration store and routing engine for TeleVip Next's unified
 * "Hub + Inline Pin" menu architecture across {@code DialogsActivity} ({@code ⋮}),
 * {@code ChatActivity} overflow menu ({@code ⋮}), and message context menu ({@code fillMessageMenu}).
 */
public final class MenuHubConfig {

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
    // 18 Chat ⋮ overflow action IDs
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
    public static final String CHAT_BUBBLE_TRANSLATE = "chat.bubble_translate";
    public static final String CHAT_BOOKMARKS = "chat.bookmarks";
    public static final String CHAT_VAULT = "chat.vault";
    public static final String CHAT_MESSAGE_FILTERS = "chat.message_filters";
    public static final String CHAT_EXPORT_HISTORY = "chat.export_history";
    public static final String CHAT_WALLPAPER = "chat.wallpaper";
    public static final String CHAT_DELETE_ALL_FROM_SELF = "chat.delete_all_from_self";

    // -------------------------------------------------------------------------
    // 25 Message context menu action IDs
    // -------------------------------------------------------------------------

    public static final String MSG_SAVE_TO_SAVED = "msg.save_to_saved";
    public static final String MSG_FORWARD_NO_QUOTE = "msg.forward_no_quote";
    public static final String MSG_FORWARD_PLAIN_TEXT = "msg.forward_plain_text";
    public static final String MSG_REPEAT = "msg.repeat";
    public static final String MSG_COPY_PART = "msg.copy_part";
    public static final String MSG_REPLY_IN_PRIVATE = "msg.reply_in_private";
    public static final String MSG_BOOKMARK = "msg.bookmark";
    public static final String MSG_READING_CHECKPOINT = "msg.reading_checkpoint";
    public static final String MSG_SAVE_COVER_ART = "msg.save_cover_art";
    public static final String MSG_AI_ACTIONS = "msg.ai_actions";
    public static final String MSG_VOICE_STT = "msg.voice_stt";
    public static final String MSG_FILTER_MESSAGE = "msg.filter_message";
    public static final String MSG_DETAILS = "msg.details";
    public static final String MSG_SEND_READ_HERE = "msg.send_read_here";
    public static final String MSG_OUTGOING_READ_TIME = "msg.outgoing_read_time";
    public static final String MSG_EDITS_HISTORY = "msg.edits_history";
    public static final String MSG_LOCAL_EDIT = "msg.local_edit";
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
        public final boolean defaultPinned;
        public final boolean defaultHidden;

        public ActionMeta(String id, int numericId) {
            this(id, numericId, false, false);
        }

        public ActionMeta(String id, int numericId, boolean defaultPinned, boolean defaultHidden) {
            this.id = id;
            this.numericId = numericId;
            this.defaultPinned = defaultPinned;
            this.defaultHidden = defaultHidden;
        }
    }

    public static final List<ActionMeta> MAIN_ACTION_META;
    public static final List<String> MAIN_DEFAULT_ORDER;
    private static final Map<String, ActionMeta> MAIN_META_BY_ID;

    public static final List<ActionMeta> CHAT_ACTION_META;
    public static final List<String> CHAT_DEFAULT_ORDER;
    private static final Map<String, ActionMeta> CHAT_META_BY_ID;

    public static final List<ActionMeta> MESSAGE_ACTION_META;
    public static final List<String> MESSAGE_DEFAULT_ORDER;
    private static final Map<String, ActionMeta> MESSAGE_META_BY_ID;

    static {
        List<ActionMeta> main = new ArrayList<>();
        // Tools & Quick Access
        main.add(new ActionMeta(MAIN_TELEVIP_SETTINGS, -89));
        main.add(new ActionMeta(MAIN_PROXY, -87));
        main.add(new ActionMeta(MAIN_BOOKMARKS, -83));
        main.add(new ActionMeta(MAIN_VAULT, -84));
        main.add(new ActionMeta(MAIN_PROXY_SCRAPER, -82));
        // Privacy & Mode Toggles
        main.add(new ActionMeta(MAIN_DND, -88));
        main.add(new ActionMeta(MAIN_GHOST_MODE, -86));
        main.add(new ActionMeta(MAIN_HIDDEN_CHATS, -85));
        MAIN_ACTION_META = Collections.unmodifiableList(main);

        Map<String, ActionMeta> mainMap = new LinkedHashMap<>();
        List<String> mainDefOrder = new ArrayList<>(main.size());
        for (ActionMeta m : main) {
            mainMap.put(m.id, m);
            mainDefOrder.add(m.id);
        }
        MAIN_META_BY_ID = Collections.unmodifiableMap(mainMap);
        MAIN_DEFAULT_ORDER = Collections.unmodifiableList(mainDefOrder);

        List<ActionMeta> chat = new ArrayList<>();
        // Privacy & Status
        chat.add(new ActionMeta(CHAT_GHOST_MODE, -124));
        chat.add(new ActionMeta(CHAT_MARK_READ, -123));
        chat.add(new ActionMeta(CHAT_HIDE_CHAT, -126));
        chat.add(new ActionMeta(CHAT_FAKE_TYPING, -106));
        // Navigation
        chat.add(new ActionMeta(CHAT_TO_BEGINNING, -117));
        chat.add(new ActionMeta(CHAT_TO_MESSAGE, -118));
        chat.add(new ActionMeta(CHAT_MY_MESSAGES, -109));
        chat.add(new ActionMeta(CHAT_SEARCH_BY_SENDER, -104));
        chat.add(new ActionMeta(CHAT_LINKED_CHANNEL, -112));
        // Tools & Data
        chat.add(new ActionMeta(CHAT_AI_CATCHUP, -115));
        chat.add(new ActionMeta(CHAT_TRANSLATE_DRAFT, -116));
        chat.add(new ActionMeta(CHAT_BUBBLE_TRANSLATE, -125));
        chat.add(new ActionMeta(CHAT_BOOKMARKS, -114));
        chat.add(new ActionMeta(CHAT_VAULT, -120));
        chat.add(new ActionMeta(CHAT_MESSAGE_FILTERS, -119));
        chat.add(new ActionMeta(CHAT_EXPORT_HISTORY, -113));
        chat.add(new ActionMeta(CHAT_WALLPAPER, -105));
        chat.add(new ActionMeta(CHAT_DELETE_ALL_FROM_SELF, -103));
        CHAT_ACTION_META = Collections.unmodifiableList(chat);

        Map<String, ActionMeta> chatMap = new LinkedHashMap<>();
        List<String> chatDefOrder = new ArrayList<>(chat.size());
        for (ActionMeta m : chat) {
            chatMap.put(m.id, m);
            chatDefOrder.add(m.id);
        }
        CHAT_META_BY_ID = Collections.unmodifiableMap(chatMap);
        CHAT_DEFAULT_ORDER = Collections.unmodifiableList(chatDefOrder);

        List<ActionMeta> msg = new ArrayList<>();
        // Save & Forward
        msg.add(new ActionMeta(MSG_SAVE_TO_SAVED, 8353910, false, false));
        msg.add(new ActionMeta(MSG_FORWARD_NO_QUOTE, 8353911, false, false));
        msg.add(new ActionMeta(MSG_FORWARD_PLAIN_TEXT, 8353918, false, true));
        msg.add(new ActionMeta(MSG_REPEAT, 8353912, false, false));
        msg.add(new ActionMeta(MSG_COPY_PART, 8353913, false, false));
        msg.add(new ActionMeta(MSG_REPLY_IN_PRIVATE, 8353914, false, true));
        msg.add(new ActionMeta(MSG_BOOKMARK, 8353916, false, false));
        msg.add(new ActionMeta(MSG_READING_CHECKPOINT, 8353925, false, false));
        msg.add(new ActionMeta(MSG_SAVE_COVER_ART, 8353919, false, true));
        // AI & Filtering
        msg.add(new ActionMeta(MSG_AI_ACTIONS, 8353904, false, false));
        msg.add(new ActionMeta(MSG_VOICE_STT, 8353905, false, false));
        msg.add(new ActionMeta(MSG_FILTER_MESSAGE, 8353901, false, false));
        // Inspect & Manage
        msg.add(new ActionMeta(MSG_DETAILS, 8353917, false, false));
        msg.add(new ActionMeta(MSG_SEND_READ_HERE, 8353921, false, false));
        msg.add(new ActionMeta(MSG_OUTGOING_READ_TIME, 8353903, true, false));
        msg.add(new ActionMeta(MSG_EDITS_HISTORY, 8353847, true, false));
        msg.add(new ActionMeta(MSG_LOCAL_EDIT, 8353926, false, false));
        msg.add(new ActionMeta(MSG_DELETED_INFO, 99990, true, false));
        msg.add(new ActionMeta(MSG_LOCAL_DELETE, 99989, true, false));
        msg.add(new ActionMeta(MSG_MARK_SECRET_VIEWED, 8353902, true, false));
        msg.add(new ActionMeta(MSG_VIEW_LYRICS, 8353922, false, false));
        msg.add(new ActionMeta(MSG_DELETE_FROM_CACHE, 8353915, false, false));
        msg.add(new ActionMeta(MSG_HIDE_FOR_ME, 8353920, false, true));
        msg.add(new ActionMeta(MSG_SEARCH_SENDER, 8353923, false, false));
        msg.add(new ActionMeta(MSG_SENDER_MEDIA, 8353924, false, false));
        MESSAGE_ACTION_META = Collections.unmodifiableList(msg);

        Map<String, ActionMeta> msgMap = new LinkedHashMap<>();
        List<String> msgDefOrder = new ArrayList<>(msg.size());
        for (ActionMeta m : msg) {
            msgMap.put(m.id, m);
            msgDefOrder.add(m.id);
        }
        MESSAGE_META_BY_ID = Collections.unmodifiableMap(msgMap);
        MESSAGE_DEFAULT_ORDER = Collections.unmodifiableList(msgDefOrder);
    }

    public static final class RoutingResult {
        public final List<String> directIds;
        public final List<String> hubIds;
        public final List<String> hiddenIds;

        public RoutingResult(List<String> directIds, List<String> hubIds, List<String> hiddenIds) {
            this.directIds = Collections.unmodifiableList(directIds);
            this.hubIds = Collections.unmodifiableList(hubIds);
            this.hiddenIds = Collections.unmodifiableList(hiddenIds);
        }

        public boolean isEmpty() {
            return directIds.isEmpty() && hubIds.isEmpty() && hiddenIds.isEmpty();
        }
    }

    public static final class State {
        public final Set<String> pinnedMainIds = new LinkedHashSet<>();
        public final Set<String> pinnedChatIds = new LinkedHashSet<>();
        public final Map<String, Boolean> messagePinOverrides = new LinkedHashMap<>();
        public final Set<String> hiddenMainIds = new LinkedHashSet<>();
        public final Set<String> hiddenChatIds = new LinkedHashSet<>();
        public final Map<String, Boolean> messageHiddenOverrides = new LinkedHashMap<>();
        public final List<String> mainOrder = new ArrayList<>();
        public final List<String> chatOrder = new ArrayList<>();
        public final List<String> messageOrder = new ArrayList<>();

        public State copy() {
            State c = new State();
            c.pinnedMainIds.addAll(this.pinnedMainIds);
            c.pinnedChatIds.addAll(this.pinnedChatIds);
            c.messagePinOverrides.putAll(this.messagePinOverrides);
            c.hiddenMainIds.addAll(this.hiddenMainIds);
            c.hiddenChatIds.addAll(this.hiddenChatIds);
            c.messageHiddenOverrides.putAll(this.messageHiddenOverrides);
            c.mainOrder.addAll(this.mainOrder);
            c.chatOrder.addAll(this.chatOrder);
            c.messageOrder.addAll(this.messageOrder);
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

    private static void normalizeState(State s) {
        if (s == null) return;
        s.pinnedMainIds.removeIf(id -> id == null || !MAIN_META_BY_ID.containsKey(id));
        s.pinnedChatIds.removeIf(id -> id == null || !CHAT_META_BY_ID.containsKey(id));
        s.messagePinOverrides.entrySet().removeIf(e ->
                e.getKey() == null
                        || !MESSAGE_META_BY_ID.containsKey(e.getKey())
                        || e.getValue() == null
                        || e.getValue() == defaultMessagePinned(e.getKey()));
        s.hiddenMainIds.removeIf(id -> id == null || !MAIN_META_BY_ID.containsKey(id));
        s.hiddenChatIds.removeIf(id -> id == null || !CHAT_META_BY_ID.containsKey(id));
        s.messageHiddenOverrides.entrySet().removeIf(e ->
                e.getKey() == null
                        || !MESSAGE_META_BY_ID.containsKey(e.getKey())
                        || e.getValue() == null
                        || e.getValue() == defaultMessageHidden(e.getKey()));
        normalizeOrder(s.mainOrder, MAIN_META_BY_ID.keySet(), MAIN_DEFAULT_ORDER);
        normalizeOrder(s.chatOrder, CHAT_META_BY_ID.keySet(), CHAT_DEFAULT_ORDER);
        normalizeOrder(s.messageOrder, MESSAGE_META_BY_ID.keySet(), MESSAGE_DEFAULT_ORDER);
    }

    public static <T> List<T> mergeOrder(List<T> customOrder, List<T> defaultOrder) {
        if (defaultOrder == null) return Collections.emptyList();
        if (customOrder == null || customOrder.isEmpty()) {
            return new ArrayList<>(defaultOrder);
        }
        Set<T> valid = new LinkedHashSet<>(defaultOrder);
        LinkedHashSet<T> merged = new LinkedHashSet<>();
        for (T item : customOrder) {
            if (item != null && valid.contains(item)) {
                merged.add(item);
            }
        }
        merged.addAll(defaultOrder);
        return new ArrayList<>(merged);
    }

    public static <T> void normalizeOrder(
            List<T> orderTarget, Set<T> validIds, List<T> defaultOrder) {
        if (orderTarget == null || defaultOrder == null) return;
        if (orderTarget.isEmpty()) return;
        List<T> filtered = new ArrayList<>();
        for (T item : orderTarget) {
            if (item != null && validIds.contains(item)) {
                filtered.add(item);
            }
        }
        List<T> merged = mergeOrder(filtered, defaultOrder);
        orderTarget.clear();
        if (!merged.equals(defaultOrder)) {
            orderTarget.addAll(merged);
        }
    }

    /**
     * Moves {@code targetId} within {@code customOrderTarget} relative to {@code visibleIds}:
     * {@code delta == -1} swaps with previous visible neighbor, {@code +1} with next,
     * {@code Integer.MIN_VALUE} jumps before first visible, and {@code Integer.MAX_VALUE} jumps after last visible.
     */
    public static <T> boolean moveVisibleItem(
            List<T> customOrderTarget,
            List<T> defaultOrder,
            List<T> visibleIds,
            T targetId,
            int delta) {
        if (customOrderTarget == null || defaultOrder == null
                || visibleIds == null || visibleIds.size() < 2
                || targetId == null || delta == 0) {
            return false;
        }
        int visIdx = visibleIds.indexOf(targetId);
        if (visIdx < 0) return false;
        int targetVisIdx;
        if (delta == Integer.MIN_VALUE) {
            targetVisIdx = 0;
        } else if (delta == Integer.MAX_VALUE) {
            targetVisIdx = visibleIds.size() - 1;
        } else {
            targetVisIdx = Math.max(0, Math.min(visibleIds.size() - 1, visIdx + delta));
        }
        if (targetVisIdx == visIdx) return false;

        List<T> full = mergeOrder(customOrderTarget, defaultOrder);
        if (delta == Integer.MIN_VALUE) {
            T anchor = visibleIds.get(0);
            full.remove(targetId);
            int anchorPos = full.indexOf(anchor);
            full.add(Math.max(0, anchorPos), targetId);
        } else if (delta == Integer.MAX_VALUE) {
            T anchor = visibleIds.get(visibleIds.size() - 1);
            full.remove(targetId);
            int anchorPos = full.indexOf(anchor);
            full.add(anchorPos >= 0 ? anchorPos + 1 : full.size(), targetId);
        } else {
            T neighbor = visibleIds.get(targetVisIdx);
            int posA = full.indexOf(targetId);
            int posB = full.indexOf(neighbor);
            if (posA < 0 || posB < 0 || posA == posB) return false;
            Collections.swap(full, posA, posB);
        }

        customOrderTarget.clear();
        if (!full.equals(defaultOrder)) {
            customOrderTarget.addAll(full);
        }
        return true;
    }

    public static List<String> getOrderedMainIds(State s) {
        return mergeOrder(s != null ? s.mainOrder : null, MAIN_DEFAULT_ORDER);
    }

    public static List<String> getOrderedChatIds(State s) {
        return mergeOrder(s != null ? s.chatOrder : null, CHAT_DEFAULT_ORDER);
    }

    public static List<String> getOrderedMessageIds(State s) {
        return mergeOrder(s != null ? s.messageOrder : null, MESSAGE_DEFAULT_ORDER);
    }

    public static boolean moveMainItem(
            State s, List<String> visibleIds, String targetId, int delta) {
        return s != null && moveVisibleItem(
                s.mainOrder, MAIN_DEFAULT_ORDER, visibleIds, targetId, delta);
    }

    public static boolean moveChatItem(
            State s, List<String> visibleIds, String targetId, int delta) {
        return s != null && moveVisibleItem(
                s.chatOrder, CHAT_DEFAULT_ORDER, visibleIds, targetId, delta);
    }

    public static boolean moveMessageItem(
            State s, List<String> visibleIds, String targetId, int delta) {
        return s != null && moveVisibleItem(
                s.messageOrder, MESSAGE_DEFAULT_ORDER, visibleIds, targetId, delta);
    }

    public static boolean defaultMessagePinned(String id) {
        ActionMeta m = MESSAGE_META_BY_ID.get(id);
        return m != null && m.defaultPinned;
    }

    public static boolean defaultMessageHidden(String id) {
        ActionMeta m = MESSAGE_META_BY_ID.get(id);
        return m != null && m.defaultHidden;
    }

    private static void setIdInSet(
            Set<String> target, Map<String, ActionMeta> validMeta, String id, boolean present) {
        if (target == null || id == null || !validMeta.containsKey(id)) return;
        if (present) {
            target.add(id);
        } else {
            target.remove(id);
        }
    }

    public static boolean isMainPinned(State s, String id) {
        return s != null && id != null && s.pinnedMainIds.contains(id);
    }

    public static void setMainPinned(State s, String id, boolean pinned) {
        if (s != null) setIdInSet(s.pinnedMainIds, MAIN_META_BY_ID, id, pinned);
    }

    public static boolean toggleMainPin(State s, String id) {
        boolean next = !isMainPinned(s, id);
        setMainPinned(s, id, next);
        return next;
    }

    public static boolean isMainHidden(State s, String id) {
        return s != null && id != null && s.hiddenMainIds.contains(id);
    }

    public static void setMainHidden(State s, String id, boolean hidden) {
        if (s == null || id == null || !MAIN_META_BY_ID.containsKey(id)) return;
        setIdInSet(s.hiddenMainIds, MAIN_META_BY_ID, id, hidden);
        if (hidden) {
            setMainPinned(s, id, false);
        }
    }

    public static boolean isChatPinned(State s, String id) {
        return s != null && id != null && s.pinnedChatIds.contains(id);
    }

    public static void setChatPinned(State s, String id, boolean pinned) {
        if (s != null) setIdInSet(s.pinnedChatIds, CHAT_META_BY_ID, id, pinned);
    }

    public static boolean toggleChatPin(State s, String id) {
        boolean next = !isChatPinned(s, id);
        setChatPinned(s, id, next);
        return next;
    }

    public static boolean isChatHidden(State s, String id) {
        return s != null && id != null && s.hiddenChatIds.contains(id);
    }

    public static void setChatHidden(State s, String id, boolean hidden) {
        if (s == null || id == null || !CHAT_META_BY_ID.containsKey(id)) return;
        setIdInSet(s.hiddenChatIds, CHAT_META_BY_ID, id, hidden);
        if (hidden) {
            setChatPinned(s, id, false);
        }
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

    public static boolean isMessageHidden(State s, String id) {
        if (s != null && id != null && s.messageHiddenOverrides.containsKey(id)) {
            Boolean v = s.messageHiddenOverrides.get(id);
            if (v != null) return v;
        }
        return defaultMessageHidden(id);
    }

    public static void setMessageHidden(State s, String id, boolean hidden) {
        if (s == null || id == null || !MESSAGE_META_BY_ID.containsKey(id)) return;
        if (hidden == defaultMessageHidden(id)) {
            s.messageHiddenOverrides.remove(id);
        } else {
            s.messageHiddenOverrides.put(id, hidden);
        }
        if (hidden && !defaultMessagePinned(id)) {
            setMessagePinned(s, id, false);
        }
    }

    public static int countMainCustomizations(State s) {
        if (s == null) return 0;
        return s.pinnedMainIds.size()
                + s.hiddenMainIds.size()
                + (!s.mainOrder.isEmpty() ? 1 : 0);
    }

    public static void resetMainCustomizations(State s) {
        if (s == null) return;
        s.pinnedMainIds.clear();
        s.hiddenMainIds.clear();
        s.mainOrder.clear();
    }

    public static int countChatCustomizations(State s) {
        if (s == null) return 0;
        return s.pinnedChatIds.size()
                + s.hiddenChatIds.size()
                + (!s.chatOrder.isEmpty() ? 1 : 0);
    }

    public static void resetChatCustomizations(State s) {
        if (s == null) return;
        s.pinnedChatIds.clear();
        s.hiddenChatIds.clear();
        s.chatOrder.clear();
    }

    public static int countMessageCustomizations(State s, MessageMenuConfig.State msgCfg) {
        int hubCount = s == null ? 0 : (
                s.messagePinOverrides.size()
                        + s.messageHiddenOverrides.size()
                        + (!s.messageOrder.isEmpty() ? 1 : 0));
        int nativeCount = msgCfg == null ? 0
                : (msgCfg.hiddenNativeOptionIds.size()
                        + msgCfg.unpinnedNativeOptionIds.size()
                        + (!msgCfg.nativeOptionOrder.isEmpty() ? 1 : 0));
        return hubCount + nativeCount;
    }

    public static void resetMessageCustomizations(State s, MessageMenuConfig.State msgCfg) {
        if (s != null) {
            s.messagePinOverrides.clear();
            s.messageHiddenOverrides.clear();
            s.messageOrder.clear();
        }
        if (msgCfg != null) {
            msgCfg.hiddenNativeOptionIds.clear();
            msgCfg.unpinnedNativeOptionIds.clear();
            msgCfg.nativeOptionOrder.clear();
        }
    }

    private static List<String> orderAvailableIds(List<String> fullOrderedIds, List<String> availableIds) {
        if (availableIds == null || availableIds.isEmpty()) return Collections.emptyList();
        if (fullOrderedIds == null || fullOrderedIds.isEmpty()) return availableIds;
        Map<String, Integer> rank = new HashMap<>(fullOrderedIds.size());
        for (int i = 0; i < fullOrderedIds.size(); i++) {
            rank.put(fullOrderedIds.get(i), i);
        }
        List<String> sorted = new ArrayList<>(availableIds);
        sorted.sort((a, b) -> Integer.compare(
                rank.getOrDefault(a, Integer.MAX_VALUE),
                rank.getOrDefault(b, Integer.MAX_VALUE)));
        return sorted;
    }

    public static RoutingResult resolveMainRouting(State s, List<String> availableIds) {
        State st = s != null ? s : new State();
        List<String> direct = new ArrayList<>();
        List<String> hub = new ArrayList<>();
        List<String> hidden = new ArrayList<>();
        for (String id : orderAvailableIds(getOrderedMainIds(st), availableIds)) {
            if (id == null) continue;
            if (isMainHidden(st, id)) {
                hidden.add(id);
            } else if (isMainPinned(st, id)) {
                direct.add(id);
            } else {
                hub.add(id);
            }
        }
        return new RoutingResult(direct, hub, hidden);
    }

    public static RoutingResult resolveChatRouting(State s, List<String> availableIds) {
        State st = s != null ? s : new State();
        List<String> direct = new ArrayList<>();
        List<String> hub = new ArrayList<>();
        List<String> hidden = new ArrayList<>();
        for (String id : orderAvailableIds(getOrderedChatIds(st), availableIds)) {
            if (id == null) continue;
            if (isChatHidden(st, id)) {
                hidden.add(id);
            } else if (isChatPinned(st, id)) {
                direct.add(id);
            } else {
                hub.add(id);
            }
        }
        return new RoutingResult(direct, hub, hidden);
    }

    public static RoutingResult resolveMessageRouting(State s, List<String> availableIds) {
        State st = s != null ? s : new State();
        List<String> direct = new ArrayList<>();
        List<String> hub = new ArrayList<>();
        List<String> hidden = new ArrayList<>();
        for (String id : orderAvailableIds(getOrderedMessageIds(st), availableIds)) {
            if (id == null) continue;
            if (isMessageHidden(st, id)) {
                hidden.add(id);
            } else if (isMessagePinned(st, id)) {
                direct.add(id);
            } else {
                hub.add(id);
            }
        }
        return new RoutingResult(direct, hub, hidden);
    }

    public static String serialize(State s) {
        State st = s != null ? s : new State();
        JsonObject o = new JsonObject();

        o.add("pinnedMainIds", toStringArray(st.pinnedMainIds, MAIN_META_BY_ID));
        o.add("pinnedChatIds", toStringArray(st.pinnedChatIds, CHAT_META_BY_ID));

        JsonObject msgPinObj = new JsonObject();
        for (Map.Entry<String, Boolean> e : st.messagePinOverrides.entrySet()) {
            String key = e.getKey();
            Boolean val = e.getValue();
            if (key != null && val != null && MESSAGE_META_BY_ID.containsKey(key) && val != defaultMessagePinned(key)) {
                msgPinObj.addProperty(key, val);
            }
        }
        o.add("messagePinOverrides", msgPinObj);

        o.add("hiddenMainIds", toStringArray(st.hiddenMainIds, MAIN_META_BY_ID));
        o.add("hiddenChatIds", toStringArray(st.hiddenChatIds, CHAT_META_BY_ID));

        JsonObject msgHiddenObj = new JsonObject();
        for (Map.Entry<String, Boolean> e : st.messageHiddenOverrides.entrySet()) {
            String key = e.getKey();
            Boolean val = e.getValue();
            if (key != null && val != null && MESSAGE_META_BY_ID.containsKey(key) && val != defaultMessageHidden(key)) {
                msgHiddenObj.addProperty(key, val);
            }
        }
        o.add("messageHiddenOverrides", msgHiddenObj);
        if (!st.mainOrder.isEmpty()) {
            o.add("mainOrder", toStringArray(st.mainOrder, MAIN_META_BY_ID));
        }
        if (!st.chatOrder.isEmpty()) {
            o.add("chatOrder", toStringArray(st.chatOrder, CHAT_META_BY_ID));
        }
        if (!st.messageOrder.isEmpty()) {
            o.add("messageOrder", toStringArray(st.messageOrder, MESSAGE_META_BY_ID));
        }
        return o.toString();
    }

    private static JsonArray toStringArray(java.util.Collection<String> ids, Map<String, ActionMeta> validMeta) {
        JsonArray arr = new JsonArray();
        if (ids != null) {
            for (String id : ids) {
                if (id != null && validMeta.containsKey(id)) {
                    arr.add(id);
                }
            }
        }
        return arr;
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject o = JsonConfigStore.parseObject(json);
        if (o == null) return s;

        readStringArray(o, "pinnedMainIds", id -> setMainPinned(s, id, true));
        readStringArray(o, "pinnedChatIds", id -> setChatPinned(s, id, true));
        readBoolOverrides(o, "messagePinOverrides", (k, v) -> setMessagePinned(s, k, v));

        readStringArray(o, "hiddenMainIds", id -> setMainHidden(s, id, true));
        readStringArray(o, "hiddenChatIds", id -> setChatHidden(s, id, true));
        readBoolOverrides(o, "messageHiddenOverrides", (k, v) -> setMessageHidden(s, k, v));

        readStringArray(o, "mainOrder", s.mainOrder::add);
        readStringArray(o, "chatOrder", s.chatOrder::add);
        readStringArray(o, "messageOrder", s.messageOrder::add);
        normalizeOrder(s.mainOrder, MAIN_META_BY_ID.keySet(), MAIN_DEFAULT_ORDER);
        normalizeOrder(s.chatOrder, CHAT_META_BY_ID.keySet(), CHAT_DEFAULT_ORDER);
        normalizeOrder(s.messageOrder, MESSAGE_META_BY_ID.keySet(), MESSAGE_DEFAULT_ORDER);
        return s;
    }

    private static void readStringArray(
            JsonObject o, String key, java.util.function.Consumer<String> consumer) {
        if (!o.has(key) || !o.get(key).isJsonArray()) return;
        for (JsonElement el : o.getAsJsonArray(key)) {
            if (el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
                consumer.accept(el.getAsString());
            }
        }
    }

    private static void readBoolOverrides(
            JsonObject o, String key, java.util.function.BiConsumer<String, Boolean> consumer) {
        if (!o.has(key) || !o.get(key).isJsonObject()) return;
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject(key).entrySet()) {
            JsonElement val = e.getValue();
            if (val != null && val.isJsonPrimitive() && val.getAsJsonPrimitive().isBoolean()) {
                consumer.accept(e.getKey(), val.getAsBoolean());
            }
        }
    }

    public static JsonConfigStore<State> getStoreForTests() {
        return STORE;
    }
}
