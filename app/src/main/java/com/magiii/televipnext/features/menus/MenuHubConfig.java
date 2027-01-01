package com.magiii.televipnext.features.menus;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Pure-Java unified configuration store and routing engine for TeleVip Next's
 * Main ({@code DialogsActivity ⋮}), Chat ({@code ChatActivity ⋮}), and Message
 * ({@code fillMessageMenu}) Menu Hubs. Both TeleVip Next items and dynamically discovered
 * Telegram native items share one orthogonal 3-state model (Pinned / In-Hub / Hidden),
 * unified ordering (allowing full cross-interleaving), and one persistence store
 * ({@link Keys#MenuHubData}).
 */
public final class MenuHubConfig {

    public enum Scope {
        MAIN,
        CHAT,
        MESSAGE
    }

    public static final String NATIVE_PREFIX = "native.";
    public static final String NATIVE_MAIN_PREFIX = "native.main.";
    public static final String NATIVE_CHAT_PREFIX = "native.chat.";
    public static final String NATIVE_MSG_PREFIX = "native.msg.";

    public static final int MAX_KNOWN_NATIVE_PER_SCOPE = 64;

    // -------------------------------------------------------------------------
    // 8 Main Menu (Dialogs ⋮) TeleVip action IDs
    // -------------------------------------------------------------------------

    public static final String MAIN_TELEVIP_SETTINGS = "main.televip_settings";
    public static final String MAIN_PROXY = "main.proxy";
    public static final String MAIN_BOOKMARKS = "main.bookmarks";
    public static final String MAIN_VAULT = "main.vault";
    public static final String MAIN_PROXY_SCRAPER = "main.proxy_scraper";
    public static final String MAIN_DND = "main.dnd";
    public static final String MAIN_GHOST_MODE = "main.ghost_mode";
    public static final String MAIN_HIDDEN_CHATS = "main.hidden_chats";
    public static final String MAIN_SCREEN_PRIVACY = "main.screen_privacy";
    public static final String MAIN_MARK_ALL_READ = "main.mark_all_read";

    // -------------------------------------------------------------------------
    // 20 Chat ⋮ overflow TeleVip action IDs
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
    public static final String CHAT_REMARK = "chat.remark";
    public static final String CHAT_ADD_TO_FOLDER = "chat.add_to_folder";
    public static final String CHAT_DELETE_ALL_FROM_SELF = "chat.delete_all_from_self";
    public static final String CHAT_VOICE_DICTATION = "chat.voice_dictation";

    // -------------------------------------------------------------------------
    // 26 Message context menu TeleVip action IDs
    // -------------------------------------------------------------------------

    public static final String MSG_SAVE_TO_SAVED = "msg.save_to_saved";
    public static final String MSG_FORWARD_NO_QUOTE = "msg.forward_no_quote";
    public static final String MSG_FORWARD_PLAIN_TEXT = "msg.forward_plain_text";
    public static final String MSG_REPEAT = "msg.repeat";
    public static final String MSG_COPY_PART = "msg.copy_part";
    public static final String MSG_SPEAK_TEXT = "msg.speak_text";
    public static final String MSG_REPLY_IN_PRIVATE = "msg.reply_in_private";
    public static final String MSG_BOOKMARK = "msg.bookmark";
    public static final String MSG_READING_CHECKPOINT = "msg.reading_checkpoint";
    public static final String MSG_SAVE_COVER_ART = "msg.save_cover_art";
    public static final String MSG_AI_ACTIONS = "msg.ai_actions";
    public static final String MSG_AI_CALIBRATE = "msg.ai_calibrate";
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

    /** Seed catalog of 17 verified Telegram message option IDs (NOT an allowlist gate). */
    public static final Map<Integer, String> SEED_NATIVE_MSG_OPTIONS;
    public static final List<String> SEED_NATIVE_MSG_IDS;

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

    public static final class KnownNativeMeta {
        public final String label;
        public final String iconName;

        public KnownNativeMeta(String label, String iconName) {
            this.label = label != null ? label.trim() : "";
            this.iconName = iconName != null ? iconName.trim() : "";
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof KnownNativeMeta)) return false;
            KnownNativeMeta that = (KnownNativeMeta) o;
            return Objects.equals(label, that.label) && Objects.equals(iconName, that.iconName);
        }

        @Override
        public int hashCode() {
            return Objects.hash(label, iconName);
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
        Map<Integer, String> seed = new LinkedHashMap<>();
        seed.put(8, "Reply");
        seed.put(2, "Forward");
        seed.put(3, "Copy");
        seed.put(22, "Copy Link");
        seed.put(13, "Pin");
        seed.put(1, "Delete");
        seed.put(4, "Save to Gallery");
        seed.put(10, "Save to Downloads");
        seed.put(11, "Add to GIFs");
        seed.put(9, "Add to Stickers");
        seed.put(12, "Edit");
        seed.put(6, "Share");
        seed.put(23, "Report");
        seed.put(27, "View Replies");
        seed.put(29, "Translate");
        seed.put(30, "Transcribe");
        seed.put(32, "View in Topic");
        SEED_NATIVE_MSG_OPTIONS = Collections.unmodifiableMap(seed);
        List<String> seedIds = new ArrayList<>(seed.size());
        for (Integer optId : seed.keySet()) {
            seedIds.add(nativeMsgId(optId));
        }
        SEED_NATIVE_MSG_IDS = Collections.unmodifiableList(seedIds);

        List<ActionMeta> main = new ArrayList<>();
        main.add(new ActionMeta(MAIN_TELEVIP_SETTINGS, -89));
        main.add(new ActionMeta(MAIN_PROXY, -87));
        main.add(new ActionMeta(MAIN_BOOKMARKS, -83));
        main.add(new ActionMeta(MAIN_VAULT, -84));
        main.add(new ActionMeta(MAIN_PROXY_SCRAPER, -82));
        main.add(new ActionMeta(MAIN_DND, -88));
        main.add(new ActionMeta(MAIN_GHOST_MODE, -86));
        main.add(new ActionMeta(MAIN_HIDDEN_CHATS, -85));
        main.add(new ActionMeta(MAIN_SCREEN_PRIVACY, -81));
        main.add(new ActionMeta(MAIN_MARK_ALL_READ, -80));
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
        chat.add(new ActionMeta(CHAT_GHOST_MODE, -124));
        chat.add(new ActionMeta(CHAT_MARK_READ, -123));
        chat.add(new ActionMeta(CHAT_HIDE_CHAT, -126));
        chat.add(new ActionMeta(CHAT_FAKE_TYPING, -106));
        chat.add(new ActionMeta(CHAT_TO_BEGINNING, -117));
        chat.add(new ActionMeta(CHAT_TO_MESSAGE, -118));
        chat.add(new ActionMeta(CHAT_MY_MESSAGES, -109));
        chat.add(new ActionMeta(CHAT_SEARCH_BY_SENDER, -104));
        chat.add(new ActionMeta(CHAT_LINKED_CHANNEL, -112));
        chat.add(new ActionMeta(CHAT_AI_CATCHUP, -115));
        chat.add(new ActionMeta(CHAT_TRANSLATE_DRAFT, -116));
        chat.add(new ActionMeta(CHAT_BUBBLE_TRANSLATE, -125));
        chat.add(new ActionMeta(CHAT_BOOKMARKS, -114));
        chat.add(new ActionMeta(CHAT_VAULT, -120));
        chat.add(new ActionMeta(CHAT_MESSAGE_FILTERS, -119));
        chat.add(new ActionMeta(CHAT_EXPORT_HISTORY, -113));
        chat.add(new ActionMeta(CHAT_WALLPAPER, -105));
        chat.add(new ActionMeta(CHAT_REMARK, -102));
        chat.add(new ActionMeta(CHAT_ADD_TO_FOLDER, -101));
        chat.add(new ActionMeta(CHAT_DELETE_ALL_FROM_SELF, -103));
        chat.add(new ActionMeta(CHAT_VOICE_DICTATION, -100));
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
        msg.add(new ActionMeta(MSG_SAVE_TO_SAVED, 8353910, false, false));
        msg.add(new ActionMeta(MSG_FORWARD_NO_QUOTE, 8353911, false, false));
        msg.add(new ActionMeta(MSG_FORWARD_PLAIN_TEXT, 8353918, false, true));
        msg.add(new ActionMeta(MSG_REPEAT, 8353912, false, false));
        msg.add(new ActionMeta(MSG_COPY_PART, 8353913, false, false));
        msg.add(new ActionMeta(MSG_SPEAK_TEXT, 8353927, false, false));
        msg.add(new ActionMeta(MSG_REPLY_IN_PRIVATE, 8353914, false, true));
        msg.add(new ActionMeta(MSG_BOOKMARK, 8353916, false, false));
        msg.add(new ActionMeta(MSG_READING_CHECKPOINT, 8353925, false, false));
        msg.add(new ActionMeta(MSG_SAVE_COVER_ART, 8353919, false, true));
        msg.add(new ActionMeta(MSG_AI_ACTIONS, 8353904, false, false));
        msg.add(new ActionMeta(MSG_AI_CALIBRATE, 8353928, false, false));
        msg.add(new ActionMeta(MSG_VOICE_STT, 8353905, false, false));
        msg.add(new ActionMeta(MSG_FILTER_MESSAGE, 8353901, false, false));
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

    public static final class ScopeState {
        public final Map<String, Boolean> pinOverrides = new LinkedHashMap<>();
        public final Map<String, Boolean> hiddenOverrides = new LinkedHashMap<>();
        public final List<String> order = new ArrayList<>();
        public final Map<String, KnownNativeMeta> knownNative = new LinkedHashMap<>();

        public ScopeState copy() {
            ScopeState c = new ScopeState();
            c.pinOverrides.putAll(this.pinOverrides);
            c.hiddenOverrides.putAll(this.hiddenOverrides);
            c.order.addAll(this.order);
            c.knownNative.putAll(this.knownNative);
            return c;
        }
    }

    public static final class State {
        public final ScopeState main = new ScopeState();
        public final ScopeState chat = new ScopeState();
        public final ScopeState message = new ScopeState();

        public State copy() {
            State c = new State();
            c.main.pinOverrides.putAll(this.main.pinOverrides);
            c.main.hiddenOverrides.putAll(this.main.hiddenOverrides);
            c.main.order.addAll(this.main.order);
            c.main.knownNative.putAll(this.main.knownNative);
            c.chat.pinOverrides.putAll(this.chat.pinOverrides);
            c.chat.hiddenOverrides.putAll(this.chat.hiddenOverrides);
            c.chat.order.addAll(this.chat.order);
            c.chat.knownNative.putAll(this.chat.knownNative);
            c.message.pinOverrides.putAll(this.message.pinOverrides);
            c.message.hiddenOverrides.putAll(this.message.hiddenOverrides);
            c.message.order.addAll(this.message.order);
            c.message.knownNative.putAll(this.message.knownNative);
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

    public static JsonConfigStore<State> getStoreForTests() {
        return STORE;
    }

    // -------------------------------------------------------------------------
    // Native ID helpers & validation
    // -------------------------------------------------------------------------

    public static boolean isNativeId(String id) {
        return id != null && id.startsWith(NATIVE_PREFIX);
    }

    /**
     * Maps paired and fork-aliased Telegram native option IDs
     * (Unpin -> Pin, SaveToGallery2 -> SaveToGallery, NekoX/Nagram/Momogram/Hihigram Translate 2008 -> 29).
     */
    public static int canonicalNativeMsgOptionId(int optionId) {
        if (optionId == 14) return 13;
        if (optionId == 7) return 4;
        if (optionId == 2008) return 29;
        return optionId;
    }

    public static String nativeMsgId(int optionId) {
        return NATIVE_MSG_PREFIX + canonicalNativeMsgOptionId(optionId);
    }

    public static int parseNativeMsgOptionId(String id) {
        if (id == null || !id.startsWith(NATIVE_MSG_PREFIX)) return Integer.MIN_VALUE;
        return parseSuffixInt(id.substring(NATIVE_MSG_PREFIX.length()));
    }

    public static String nativeChatId(int menuId) {
        return NATIVE_CHAT_PREFIX + menuId;
    }

    public static int parseNativeChatMenuId(String id) {
        if (id == null || !id.startsWith(NATIVE_CHAT_PREFIX)) return Integer.MIN_VALUE;
        return parseSuffixInt(id.substring(NATIVE_CHAT_PREFIX.length()));
    }

    public static String nativeMainId(String suffix) {
        if (suffix == null) return null;
        String trimmed = suffix.trim();
        if (trimmed.isEmpty()) return null;
        return NATIVE_MAIN_PREFIX + trimmed;
    }

    private static int parseSuffixInt(String suffix) {
        if (suffix == null || suffix.isEmpty()) return Integer.MIN_VALUE;
        try {
            return Integer.parseInt(suffix);
        } catch (NumberFormatException ignored) {
            return Integer.MIN_VALUE;
        }
    }

    /** Returns the TeleVip {@link Keys} constant for a seeded native message option ID, or {@code null}. */
    public static String getNativeMsgOptionLabelKey(int optionId) {
        switch (canonicalNativeMsgOptionId(optionId)) {
            case 3: return Keys.CopyAction;
            case 22: return Keys.MsgMenuOptCopyLink;
            case 10: return Keys.MsgMenuOptSaveToDownloads;
            case 11: return Keys.MsgMenuOptAddToGifs;
            case 9: return Keys.MsgMenuOptAddToStickers;
            case 12: return Keys.AutoForwardEditRule;
            case 1: return Keys.AutoForwardDeleteRule;
            case 6: return Keys.MsgMenuOptShare;
            case 27: return Keys.MsgMenuOptViewReplies;
            case 30: return Keys.MsgMenuOptTranscribe;
            case 32: return Keys.MsgMenuOptViewInTopic;
            default: return null;
        }
    }

    public static ScopeState scopeState(State s, Scope scope) {
        if (s == null || scope == null) return null;
        switch (scope) {
            case MAIN: return s.main;
            case CHAT: return s.chat;
            case MESSAGE: return s.message;
            default: return null;
        }
    }

    private static Map<String, ActionMeta> teleVipMetaMap(Scope scope) {
        if (scope == null) return Collections.emptyMap();
        switch (scope) {
            case MAIN: return MAIN_META_BY_ID;
            case CHAT: return CHAT_META_BY_ID;
            case MESSAGE: return MESSAGE_META_BY_ID;
            default: return Collections.emptyMap();
        }
    }

    private static List<String> teleVipDefaultOrder(Scope scope) {
        if (scope == null) return Collections.emptyList();
        switch (scope) {
            case MAIN: return MAIN_DEFAULT_ORDER;
            case CHAT: return CHAT_DEFAULT_ORDER;
            case MESSAGE: return MESSAGE_DEFAULT_ORDER;
            default: return Collections.emptyList();
        }
    }

    public static String canonicalizeId(Scope scope, String id) {
        if (scope == null || id == null || id.isEmpty()) return null;
        if (isNativeId(id)) {
            switch (scope) {
                case MESSAGE: {
                    int optId = parseNativeMsgOptionId(id);
                    return optId == Integer.MIN_VALUE ? null : nativeMsgId(optId);
                }
                case CHAT: {
                    int menuId = parseNativeChatMenuId(id);
                    return menuId == Integer.MIN_VALUE ? null : nativeChatId(menuId);
                }
                case MAIN: {
                    if (!id.startsWith(NATIVE_MAIN_PREFIX)) return null;
                    return nativeMainId(id.substring(NATIVE_MAIN_PREFIX.length()));
                }
                default:
                    return null;
            }
        }
        return teleVipMetaMap(scope).containsKey(id) ? id : null;
    }

    public static boolean isValidId(Scope scope, String id) {
        return canonicalizeId(scope, id) != null;
    }

    // -------------------------------------------------------------------------
    // Orthogonal 3-state defaults & transitions (identical for TeleVip & native)
    // -------------------------------------------------------------------------

    public static boolean defaultPinned(Scope scope, String id) {
        String canon = canonicalizeId(scope, id);
        if (canon == null) return false;
        if (isNativeId(canon)) return true;
        ActionMeta m = teleVipMetaMap(scope).get(canon);
        return m != null && m.defaultPinned;
    }

    public static boolean defaultHidden(Scope scope, String id) {
        String canon = canonicalizeId(scope, id);
        if (canon == null) return false;
        if (isNativeId(canon)) return false;
        ActionMeta m = teleVipMetaMap(scope).get(canon);
        return m != null && m.defaultHidden;
    }

    public static boolean isPinned(State s, Scope scope, String id) {
        String canon = canonicalizeId(scope, id);
        if (canon == null) return false;
        ScopeState ss = scopeState(s, scope);
        if (ss != null && ss.pinOverrides.containsKey(canon)) {
            Boolean v = ss.pinOverrides.get(canon);
            if (v != null) return v;
        }
        return defaultPinned(scope, canon);
    }

    public static void setPinned(State s, Scope scope, String id, boolean pinned) {
        ScopeState ss = scopeState(s, scope);
        String canon = canonicalizeId(scope, id);
        if (ss == null || canon == null) return;
        if (pinned == defaultPinned(scope, canon)) {
            ss.pinOverrides.remove(canon);
        } else {
            ss.pinOverrides.put(canon, pinned);
        }
    }

    public static boolean togglePin(State s, Scope scope, String id) {
        boolean next = !isPinned(s, scope, id);
        setPinned(s, scope, id, next);
        return next;
    }

    public static boolean isHidden(State s, Scope scope, String id) {
        String canon = canonicalizeId(scope, id);
        if (canon == null) return false;
        ScopeState ss = scopeState(s, scope);
        if (ss != null && ss.hiddenOverrides.containsKey(canon)) {
            Boolean v = ss.hiddenOverrides.get(canon);
            if (v != null) return v;
        }
        return defaultHidden(scope, canon);
    }

    /**
     * Updates hidden state independently of pin state so restoring any item
     * (TeleVip or Telegram native) returns it to its exact prior Pinned or In-Hub state.
     */
    public static void setHidden(State s, Scope scope, String id, boolean hidden) {
        ScopeState ss = scopeState(s, scope);
        String canon = canonicalizeId(scope, id);
        if (ss == null || canon == null) return;
        if (hidden == defaultHidden(scope, canon)) {
            ss.hiddenOverrides.remove(canon);
        } else {
            ss.hiddenOverrides.put(canon, hidden);
        }
    }

    // -------------------------------------------------------------------------
    // Dynamic native discovery metadata
    // -------------------------------------------------------------------------

    /**
     * Records observed native items for {@code scope} and returns {@code true} only when
     * the stored metadata actually changes so steady-state menu opens skip disk writes.
     */
    public static boolean recordKnownNative(
            State s, Scope scope, Map<String, KnownNativeMeta> observed) {
        ScopeState ss = scopeState(s, scope);
        if (ss == null || observed == null || observed.isEmpty()) return false;
        boolean changed = false;
        Set<String> batchIds = new HashSet<>();
        for (Map.Entry<String, KnownNativeMeta> e : observed.entrySet()) {
            String canon = canonicalizeId(scope, e.getKey());
            if (canon == null || !isNativeId(canon)) continue;
            batchIds.add(canon);
            KnownNativeMeta incoming = e.getValue();
            String newLabel = incoming != null ? incoming.label : "";
            String newIcon = incoming != null ? incoming.iconName : "";
            KnownNativeMeta existing = ss.knownNative.get(canon);
            if (existing != null) {
                if (newLabel.isEmpty()) newLabel = existing.label;
                if (newIcon.isEmpty()) newIcon = existing.iconName;
            }
            KnownNativeMeta merged = new KnownNativeMeta(newLabel, newIcon);
            if (!merged.equals(existing)) {
                ss.knownNative.put(canon, merged);
                changed = true;
            }
        }

        if (ss.knownNative.size() > MAX_KNOWN_NATIVE_PER_SCOPE) {
            Set<String> orderSet = new HashSet<>(ss.order);
            Iterator<String> it = ss.knownNative.keySet().iterator();
            while (ss.knownNative.size() > MAX_KNOWN_NATIVE_PER_SCOPE && it.hasNext()) {
                String candidate = it.next();
                if (batchIds.contains(candidate)
                        || ss.pinOverrides.containsKey(candidate)
                        || ss.hiddenOverrides.containsKey(candidate)
                        || orderSet.contains(candidate)) {
                    continue;
                }
                it.remove();
                changed = true;
            }
        }
        return changed;
    }

    // -------------------------------------------------------------------------
    // Unified ordering, cross-interleaving, routing & customization counts
    // -------------------------------------------------------------------------

    private static List<String> buildDefaultNativeIds(
            State s, Scope scope, List<String> liveNativeIds) {
        LinkedHashSet<String> natives = new LinkedHashSet<>();
        if (scope == Scope.MESSAGE) {
            natives.addAll(SEED_NATIVE_MSG_IDS);
        }
        if (liveNativeIds != null) {
            for (String raw : liveNativeIds) {
                String canon = canonicalizeId(scope, raw);
                if (canon != null && isNativeId(canon)) {
                    natives.add(canon);
                }
            }
        }
        ScopeState ss = scopeState(s, scope);
        if (ss != null) {
            addNativeIds(scope, ss.knownNative.keySet(), natives);
            addNativeIds(scope, ss.pinOverrides.keySet(), natives);
            addNativeIds(scope, ss.hiddenOverrides.keySet(), natives);
            addNativeIds(scope, ss.order, natives);
        }
        return new ArrayList<>(natives);
    }

    private static void addNativeIds(
            Scope scope, java.util.Collection<String> source, Set<String> out) {
        for (String raw : source) {
            String canon = canonicalizeId(scope, raw);
            if (canon != null && isNativeId(canon)) {
                out.add(canon);
            }
        }
    }

    public static List<String> buildDefaultOrder(
            State s, Scope scope, List<String> liveNativeIds) {
        List<String> nativeDefaults = buildDefaultNativeIds(s, scope, liveNativeIds);
        List<String> tvDefaults = teleVipDefaultOrder(scope);
        List<String> out = new ArrayList<>(nativeDefaults.size() + tvDefaults.size());
        out.addAll(nativeDefaults);
        out.addAll(tvDefaults);
        return out;
    }

    /**
     * Merges a user's unified {@code customOrder} with {@code defaultNativeIds} and
     * {@code defaultTeleVipIds}. Unseen native items are inserted right after the last native
     * item already present in {@code customOrder} (or index 0 if none), while unseen TeleVip
     * items are appended at the end.
     */
    public static List<String> mergeOrderWithNativeDefaults(
            List<String> customOrder,
            List<String> defaultNativeIds,
            List<String> defaultTeleVipIds) {
        List<String> natDefs = defaultNativeIds != null ? defaultNativeIds : Collections.emptyList();
        List<String> tvDefs = defaultTeleVipIds != null ? defaultTeleVipIds : Collections.emptyList();
        if (customOrder == null || customOrder.isEmpty()) {
            List<String> def = new ArrayList<>(natDefs.size() + tvDefs.size());
            def.addAll(natDefs);
            def.addAll(tvDefs);
            return def;
        }

        Set<String> valid = new HashSet<>(natDefs.size() + tvDefs.size());
        valid.addAll(natDefs);
        valid.addAll(tvDefs);

        List<String> merged = new ArrayList<>(valid.size());
        Set<String> seen = new HashSet<>(valid.size());
        for (String id : customOrder) {
            if (id != null && valid.contains(id) && seen.add(id)) {
                merged.add(id);
            }
        }

        int lastNativeIdx = -1;
        for (int i = 0; i < merged.size(); i++) {
            if (isNativeId(merged.get(i))) {
                lastNativeIdx = i;
            }
        }
        int insertAt = lastNativeIdx >= 0 ? lastNativeIdx + 1 : 0;
        for (String natId : natDefs) {
            if (natId != null && seen.add(natId)) {
                merged.add(insertAt++, natId);
            }
        }
        for (String tvId : tvDefs) {
            if (tvId != null && seen.add(tvId)) {
                merged.add(tvId);
            }
        }
        return merged;
    }

    public static List<String> getOrderedIds(
            State s, Scope scope, List<String> liveNativeIds) {
        ScopeState ss = scopeState(s, scope);
        List<String> natDefs = buildDefaultNativeIds(s, scope, liveNativeIds);
        List<String> tvDefs = teleVipDefaultOrder(scope);
        return mergeOrderWithNativeDefaults(ss != null ? ss.order : null, natDefs, tvDefs);
    }

    /**
     * Moves {@code targetId} within {@code scope}'s unified order relative to {@code visibleIds}:
     * {@code -1} swaps with previous visible neighbor, {@code +1} with next,
     * {@code Integer.MIN_VALUE} jumps before first visible, and {@code Integer.MAX_VALUE}
     * jumps after last visible. Clears stored custom order when it matches default order.
     */
    public static boolean moveItem(
            State s,
            Scope scope,
            List<String> visibleIds,
            String targetId,
            int delta,
            List<String> liveNativeIds) {
        ScopeState ss = scopeState(s, scope);
        String canonTarget = canonicalizeId(scope, targetId);
        if (ss == null || canonTarget == null || visibleIds == null || visibleIds.size() < 2 || delta == 0) {
            return false;
        }
        List<String> normVisible = new ArrayList<>(visibleIds.size());
        Set<String> seenVis = new HashSet<>(visibleIds.size());
        for (String raw : visibleIds) {
            String c = canonicalizeId(scope, raw);
            if (c != null && seenVis.add(c)) {
                normVisible.add(c);
            }
        }
        int visIdx = normVisible.indexOf(canonTarget);
        if (visIdx < 0 || normVisible.size() < 2) return false;

        int targetVisIdx;
        if (delta == Integer.MIN_VALUE) {
            targetVisIdx = 0;
        } else if (delta == Integer.MAX_VALUE) {
            targetVisIdx = normVisible.size() - 1;
        } else {
            targetVisIdx = Math.max(0, Math.min(normVisible.size() - 1, visIdx + delta));
        }
        if (targetVisIdx == visIdx) return false;

        List<String> defaultNativeIds = buildDefaultNativeIds(s, scope, liveNativeIds);
        List<String> defaultTeleVipIds = teleVipDefaultOrder(scope);
        List<String> defaultOrder = new ArrayList<>(defaultNativeIds.size() + defaultTeleVipIds.size());
        defaultOrder.addAll(defaultNativeIds);
        defaultOrder.addAll(defaultTeleVipIds);

        List<String> full = mergeOrderWithNativeDefaults(ss.order, defaultNativeIds, defaultTeleVipIds);
        if (delta == Integer.MIN_VALUE) {
            String anchor = normVisible.get(0);
            full.remove(canonTarget);
            int anchorPos = full.indexOf(anchor);
            full.add(Math.max(0, anchorPos), canonTarget);
        } else if (delta == Integer.MAX_VALUE) {
            String anchor = normVisible.get(normVisible.size() - 1);
            full.remove(canonTarget);
            int anchorPos = full.indexOf(anchor);
            full.add(anchorPos >= 0 ? anchorPos + 1 : full.size(), canonTarget);
        } else {
            String neighbor = normVisible.get(targetVisIdx);
            int posA = full.indexOf(canonTarget);
            int posB = full.indexOf(neighbor);
            if (posA < 0 || posB < 0 || posA == posB) return false;
            Collections.swap(full, posA, posB);
        }

        ss.order.clear();
        if (!full.equals(defaultOrder)) {
            ss.order.addAll(full);
        }
        return true;
    }

    public static RoutingResult resolveRouting(
            State s, Scope scope, List<String> liveIds, List<String> liveNativeIds) {
        if (liveIds == null || liveIds.isEmpty()) {
            return new RoutingResult(Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        }
        State st = s != null ? s : new State();
        LinkedHashSet<String> normLive = new LinkedHashSet<>();
        for (String raw : liveIds) {
            String c = canonicalizeId(scope, raw);
            if (c != null) {
                normLive.add(c);
            }
        }
        if (normLive.isEmpty()) {
            return new RoutingResult(Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        }
        List<String> orderedFull = getOrderedIds(st, scope, liveNativeIds);
        Map<String, Integer> rank = new HashMap<>(orderedFull.size());
        for (int i = 0; i < orderedFull.size(); i++) {
            rank.put(orderedFull.get(i), i);
        }
        List<String> sorted = new ArrayList<>(normLive);
        sorted.sort((a, b) -> Integer.compare(
                rank.getOrDefault(a, Integer.MAX_VALUE),
                rank.getOrDefault(b, Integer.MAX_VALUE)));

        List<String> direct = new ArrayList<>();
        List<String> hub = new ArrayList<>();
        List<String> hidden = new ArrayList<>();
        for (String id : sorted) {
            if (isHidden(st, scope, id)) {
                hidden.add(id);
            } else if (isPinned(st, scope, id)) {
                direct.add(id);
            } else {
                hub.add(id);
            }
        }
        return new RoutingResult(direct, hub, hidden);
    }

    /** Returns {@code true} iff any native item appears after any TeleVip item in {@code directIds}. */
    public static boolean hasInterleavedDirectOrder(List<String> directIds) {
        if (directIds == null || directIds.size() < 2) return false;
        boolean seenTeleVip = false;
        for (String id : directIds) {
            if (id == null) continue;
            if (isNativeId(id)) {
                if (seenTeleVip) return true;
            } else {
                seenTeleVip = true;
            }
        }
        return false;
    }

    /** Consistent Hub badge/subtext count across all 3 menus: in-Hub count, else hidden, else direct. */
    public static int resolveHubSubtextCount(RoutingResult routing) {
        if (routing == null || routing.isEmpty()) return 0;
        if (!routing.hubIds.isEmpty()) return routing.hubIds.size();
        if (!routing.hiddenIds.isEmpty()) return routing.hiddenIds.size();
        return routing.directIds.size();
    }

    public static int countCustomizations(State s, Scope scope) {
        ScopeState ss = scopeState(s, scope);
        if (ss == null) return 0;
        return ss.pinOverrides.size()
                + ss.hiddenOverrides.size()
                + (!ss.order.isEmpty() ? 1 : 0);
    }

    /** Clears user pins, hides, and custom order while preserving discovered {@code knownNative} items. */
    public static void resetCustomizations(State s, Scope scope) {
        ScopeState ss = scopeState(s, scope);
        if (ss == null) return;
        ss.pinOverrides.clear();
        ss.hiddenOverrides.clear();
        ss.order.clear();
    }

    // -------------------------------------------------------------------------
    // Normalization & JSON serialization
    // -------------------------------------------------------------------------

    private static void normalizeState(State s) {
        if (s == null) return;
        normalizeScope(Scope.MAIN, s.main);
        normalizeScope(Scope.CHAT, s.chat);
        normalizeScope(Scope.MESSAGE, s.message);
    }

    private static void normalizeScope(Scope scope, ScopeState ss) {
        Map<String, Boolean> cleanPins = new LinkedHashMap<>();
        for (Map.Entry<String, Boolean> e : ss.pinOverrides.entrySet()) {
            String canon = canonicalizeId(scope, e.getKey());
            Boolean val = e.getValue();
            if (canon != null && val != null && val != defaultPinned(scope, canon)) {
                cleanPins.put(canon, val);
            }
        }
        ss.pinOverrides.clear();
        ss.pinOverrides.putAll(cleanPins);

        Map<String, Boolean> cleanHidden = new LinkedHashMap<>();
        for (Map.Entry<String, Boolean> e : ss.hiddenOverrides.entrySet()) {
            String canon = canonicalizeId(scope, e.getKey());
            Boolean val = e.getValue();
            if (canon != null && val != null && val != defaultHidden(scope, canon)) {
                cleanHidden.put(canon, val);
            }
        }
        ss.hiddenOverrides.clear();
        ss.hiddenOverrides.putAll(cleanHidden);

        Map<String, KnownNativeMeta> cleanKnown = new LinkedHashMap<>();
        for (Map.Entry<String, KnownNativeMeta> e : ss.knownNative.entrySet()) {
            String canon = canonicalizeId(scope, e.getKey());
            if (canon != null && isNativeId(canon) && e.getValue() != null) {
                cleanKnown.put(canon, e.getValue());
            }
        }
        ss.knownNative.clear();
        ss.knownNative.putAll(cleanKnown);

        List<String> cleanOrder = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String raw : ss.order) {
            String canon = canonicalizeId(scope, raw);
            if (canon != null && seen.add(canon)) {
                cleanOrder.add(canon);
            }
        }
        ss.order.clear();
        if (!cleanOrder.isEmpty()) {
            List<String> tvDefs = teleVipDefaultOrder(scope);
            LinkedHashSet<String> natDefs = new LinkedHashSet<>();
            if (scope == Scope.MESSAGE) natDefs.addAll(SEED_NATIVE_MSG_IDS);
            addNativeIds(scope, ss.knownNative.keySet(), natDefs);
            addNativeIds(scope, ss.pinOverrides.keySet(), natDefs);
            addNativeIds(scope, ss.hiddenOverrides.keySet(), natDefs);
            addNativeIds(scope, cleanOrder, natDefs);
            List<String> natList = new ArrayList<>(natDefs);
            List<String> merged = mergeOrderWithNativeDefaults(cleanOrder, natList, tvDefs);
            List<String> defaultFull = new ArrayList<>(natList.size() + tvDefs.size());
            defaultFull.addAll(natList);
            defaultFull.addAll(tvDefs);
            if (!merged.equals(defaultFull)) {
                ss.order.addAll(merged);
            }
        }
    }

    public static String serialize(State s) {
        State st = s != null ? s : new State();
        JsonObject o = new JsonObject();
        serializeScope(o, Scope.MAIN, st.main, "mainPinOverrides", "mainHiddenOverrides", "mainOrder", "knownMainNative");
        serializeScope(o, Scope.CHAT, st.chat, "chatPinOverrides", "chatHiddenOverrides", "chatOrder", "knownChatNative");
        serializeScope(o, Scope.MESSAGE, st.message, "messagePinOverrides", "messageHiddenOverrides", "messageOrder", "knownMessageNative");
        return o.toString();
    }

    private static void serializeScope(
            JsonObject out,
            Scope scope,
            ScopeState ss,
            String pinKey,
            String hiddenKey,
            String orderKey,
            String knownKey) {
        if (!ss.pinOverrides.isEmpty()) {
            JsonObject pinObj = new JsonObject();
            for (Map.Entry<String, Boolean> e : ss.pinOverrides.entrySet()) {
                String canon = canonicalizeId(scope, e.getKey());
                Boolean val = e.getValue();
                if (canon != null && val != null && val != defaultPinned(scope, canon)) {
                    pinObj.addProperty(canon, val);
                }
            }
            if (pinObj.size() > 0) {
                out.add(pinKey, pinObj);
            }
        }
        if (!ss.hiddenOverrides.isEmpty()) {
            JsonObject hidObj = new JsonObject();
            for (Map.Entry<String, Boolean> e : ss.hiddenOverrides.entrySet()) {
                String canon = canonicalizeId(scope, e.getKey());
                Boolean val = e.getValue();
                if (canon != null && val != null && val != defaultHidden(scope, canon)) {
                    hidObj.addProperty(canon, val);
                }
            }
            if (hidObj.size() > 0) {
                out.add(hiddenKey, hidObj);
            }
        }
        if (!ss.order.isEmpty()) {
            JsonArray arr = new JsonArray();
            for (String id : ss.order) {
                String canon = canonicalizeId(scope, id);
                if (canon != null) {
                    arr.add(canon);
                }
            }
            if (arr.size() > 0) {
                out.add(orderKey, arr);
            }
        }
        if (!ss.knownNative.isEmpty()) {
            JsonObject knownObj = new JsonObject();
            for (Map.Entry<String, KnownNativeMeta> e : ss.knownNative.entrySet()) {
                String canon = canonicalizeId(scope, e.getKey());
                KnownNativeMeta meta = e.getValue();
                if (canon == null || !isNativeId(canon) || meta == null) continue;
                JsonObject entry = new JsonObject();
                if (!meta.label.isEmpty()) entry.addProperty("l", meta.label);
                if (!meta.iconName.isEmpty()) entry.addProperty("i", meta.iconName);
                knownObj.add(canon, entry);
            }
            if (knownObj.size() > 0) {
                out.add(knownKey, knownObj);
            }
        }
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject o = JsonConfigStore.parseObject(json);
        if (o == null) return s;

        // Unified per-scope maps, orders & knownNative catalogs
        deserializeScope(o, s, Scope.MAIN, "mainPinOverrides", "mainHiddenOverrides", "mainOrder", "knownMainNative");
        deserializeScope(o, s, Scope.CHAT, "chatPinOverrides", "chatHiddenOverrides", "chatOrder", "knownChatNative");
        deserializeScope(o, s, Scope.MESSAGE, "messagePinOverrides", "messageHiddenOverrides", "messageOrder", "knownMessageNative");

        normalizeState(s);
        return s;
    }

    private static void deserializeScope(
            JsonObject o,
            State s,
            Scope scope,
            String pinKey,
            String hiddenKey,
            String orderKey,
            String knownKey) {
        ScopeState ss = scopeState(s, scope);
        readBoolOverrides(o, pinKey, (k, v) -> setPinned(s, scope, k, v));
        readBoolOverrides(o, hiddenKey, (k, v) -> setHidden(s, scope, k, v));
        readStringArray(o, orderKey, ss.order::add);
        if (o.has(knownKey) && o.get(knownKey).isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject(knownKey).entrySet()) {
                String canon = canonicalizeId(scope, e.getKey());
                if (canon == null || !isNativeId(canon)) continue;
                JsonElement el = e.getValue();
                if (el == null || !el.isJsonObject()) continue;
                JsonObject obj = el.getAsJsonObject();
                String label = (obj.has("l") && obj.get("l").isJsonPrimitive()) ? obj.get("l").getAsString() : "";
                String iconName = (obj.has("i") && obj.get("i").isJsonPrimitive()) ? obj.get("i").getAsString() : "";
                KnownNativeMeta existing = ss.knownNative.get(canon);
                if (existing != null) {
                    if (label.trim().isEmpty()) label = existing.label;
                    if (iconName.trim().isEmpty()) iconName = existing.iconName;
                }
                ss.knownNative.put(canon, new KnownNativeMeta(label, iconName));
            }
        }
    }

    private static void readStringArray(
            JsonObject o, String key, Consumer<String> consumer) {
        if (!o.has(key) || !o.get(key).isJsonArray()) return;
        for (JsonElement el : o.getAsJsonArray(key)) {
            if (el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
                consumer.accept(el.getAsString());
            }
        }
    }

    private static void readBoolOverrides(
            JsonObject o, String key, BiConsumer<String, Boolean> consumer) {
        if (!o.has(key) || !o.get(key).isJsonObject()) return;
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject(key).entrySet()) {
            JsonElement val = e.getValue();
            if (val != null && val.isJsonPrimitive() && val.getAsJsonPrimitive().isBoolean()) {
                consumer.accept(e.getKey(), val.getAsBoolean());
            }
        }
    }
}
