package com.magiii.televipnext.features.messages;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.language.Keys;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Configuration store for Message Context Menu Pack (Save to Saved Messages, Forward No Quote/Caption,
 * Repeat +1, Copy Part / Plain, Reply in Private, Delete from Cache, Bookmark) and Native Menu Customizer.
 */
public final class MessageMenuConfig {

    /** Verified Telegram {@code ChatActivity.OPTION_*} popup IDs that users can optionally hide. */
    public static final Map<Integer, String> CUSTOMIZABLE_NATIVE_OPTIONS;
    static {
        Map<Integer, String> m = new LinkedHashMap<>();
        m.put(8, "Reply");
        m.put(2, "Forward");
        m.put(3, "Copy");
        m.put(22, "Copy Link");
        m.put(13, "Pin");
        m.put(1, "Delete");
        m.put(4, "Save to Gallery");
        m.put(10, "Save to Downloads");
        m.put(11, "Add to GIFs");
        m.put(9, "Add to Stickers");
        m.put(12, "Edit");
        m.put(6, "Share");
        m.put(23, "Report");
        m.put(27, "View Replies");
        m.put(29, "Translate");
        m.put(30, "Transcribe");
        m.put(32, "View in Topic");
        CUSTOMIZABLE_NATIVE_OPTIONS = Collections.unmodifiableMap(m);
    }

    /** Returns the TeleVip {@link Keys} constant for a customizable native option ID, or {@code null}. */
    public static String getOptionLabelKey(int optionId) {
        switch (optionId) {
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

    /** Expands user-hidden native option IDs with paired Telegram IDs (Pin/Unpin, Gallery variants). */
    public static Set<Integer> expandHiddenOptionIds(Set<Integer> hiddenIds) {
        if (hiddenIds == null || hiddenIds.isEmpty()) return Collections.emptySet();
        Set<Integer> expanded = new LinkedHashSet<>(hiddenIds);
        if (expanded.contains(13)) {
            expanded.add(14); // OPTION_UNPIN
        }
        if (expanded.contains(4)) {
            expanded.add(7); // OPTION_SAVE_TO_GALLERY2
        }
        return expanded;
    }

    public static final class State {
        public boolean enabled = true;
        public boolean saveToSavedMessages = true;
        public boolean forwardNoQuote = true;
        public boolean repeatMessage = true;
        public boolean copyPart = true;
        public boolean replyInPrivate = false;
        public boolean deleteFromCache = true;
        public boolean bookmarkMessage = true;
        public boolean messageDetails = true;
        public boolean forwardPlainText = false;
        public boolean saveCoverArt = false;
        public boolean hideForMe = false;
        public boolean sendReadReceiptHere = true;
        public final Set<Integer> hiddenNativeOptionIds = new LinkedHashSet<>();

        public State copy() {
            State c = new State();
            c.enabled = this.enabled;
            c.saveToSavedMessages = this.saveToSavedMessages;
            c.forwardNoQuote = this.forwardNoQuote;
            c.repeatMessage = this.repeatMessage;
            c.copyPart = this.copyPart;
            c.replyInPrivate = this.replyInPrivate;
            c.deleteFromCache = this.deleteFromCache;
            c.bookmarkMessage = this.bookmarkMessage;
            c.messageDetails = this.messageDetails;
            c.forwardPlainText = this.forwardPlainText;
            c.saveCoverArt = this.saveCoverArt;
            c.hideForMe = this.hideForMe;
            c.sendReadReceiptHere = this.sendReadReceiptHere;
            c.hiddenNativeOptionIds.addAll(this.hiddenNativeOptionIds);
            return c;
        }

        public int activeActionCount() {
            int n = 0;
            if (saveToSavedMessages) n++;
            if (forwardNoQuote) n++;
            if (repeatMessage) n++;
            if (copyPart) n++;
            if (replyInPrivate) n++;
            if (deleteFromCache) n++;
            if (bookmarkMessage) n++;
            if (messageDetails) n++;
            if (forwardPlainText) n++;
            if (saveCoverArt) n++;
            if (hideForMe) n++;
            if (sendReadReceiptHere) n++;
            return n;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class, JsonConfigStore.configPrefsStorage(Keys.MessageMenuData, Keys.MessageContextMenu), State::new)
            .copy(State::copy)
            .customParser(MessageMenuConfig::deserialize)
            .customSerializer(MessageMenuConfig::serialize)
            .mirrorEnabled(s -> s.enabled)
            .build();

    private MessageMenuConfig() {}

    public static State load() {
        return STORE.getCopy();
    }

    public static void save(State state) {
        STORE.save(state != null ? state : new State());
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
        o.addProperty("saveToSavedMessages", s.saveToSavedMessages);
        o.addProperty("forwardNoQuote", s.forwardNoQuote);
        o.addProperty("repeatMessage", s.repeatMessage);
        o.addProperty("copyPart", s.copyPart);
        o.addProperty("replyInPrivate", s.replyInPrivate);
        o.addProperty("deleteFromCache", s.deleteFromCache);
        o.addProperty("bookmarkMessage", s.bookmarkMessage);
        o.addProperty("messageDetails", s.messageDetails);
        o.addProperty("forwardPlainText", s.forwardPlainText);
        o.addProperty("saveCoverArt", s.saveCoverArt);
        o.addProperty("hideForMe", s.hideForMe);
        o.addProperty("sendReadReceiptHere", s.sendReadReceiptHere);
        JsonArray arr = new JsonArray();
        for (Integer id : s.hiddenNativeOptionIds) {
            if (id != null) arr.add(id);
        }
        o.add("hiddenNativeOptionIds", arr);
        return o.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject o = JsonConfigStore.parseObject(json);
        if (o == null) return s;
        s.enabled = JsonConfigStore.optBool(o, "enabled", true);
        s.saveToSavedMessages = JsonConfigStore.optBool(o, "saveToSavedMessages", true);
        s.forwardNoQuote = JsonConfigStore.optBool(o, "forwardNoQuote", true);
        s.repeatMessage = JsonConfigStore.optBool(o, "repeatMessage", true);
        s.copyPart = JsonConfigStore.optBool(o, "copyPart", true);
        s.replyInPrivate = JsonConfigStore.optBool(o, "replyInPrivate", false);
        s.deleteFromCache = JsonConfigStore.optBool(o, "deleteFromCache", true);
        s.bookmarkMessage = JsonConfigStore.optBool(o, "bookmarkMessage", true);
        s.messageDetails = JsonConfigStore.optBool(o, "messageDetails", true);
        s.forwardPlainText = JsonConfigStore.optBool(o, "forwardPlainText", false);
        s.saveCoverArt = JsonConfigStore.optBool(o, "saveCoverArt", false);
        s.hideForMe = JsonConfigStore.optBool(o, "hideForMe", false);
        s.sendReadReceiptHere = JsonConfigStore.optBool(o, "sendReadReceiptHere", true);
        if (o.has("hiddenNativeOptionIds") && o.get("hiddenNativeOptionIds").isJsonArray()) {
            for (JsonElement el : o.getAsJsonArray("hiddenNativeOptionIds")) {
                try {
                    s.hiddenNativeOptionIds.add(el.getAsInt());
                } catch (Throwable ignored) {}
            }
        }
        return s;
    }

    public static String formatSummaryLabel(State s, String onLabel, String offLabel) {
        if (s == null) return offLabel;
        int actions = s.enabled ? s.activeActionCount() : 0;
        int hidden = s.hiddenNativeOptionIds.size();
        if (actions == 0 && hidden == 0) return offLabel;
        if (!s.enabled) return "-" + hidden;
        if (hidden > 0) return actions + " \u00B7 -" + hidden;
        return actions + "/12";
    }

    /** Strips HTTP/HTTPS/t.me URLs from text for "Copy Without Links". */
    public static String stripUrls(String text) {
        if (text == null || text.isEmpty()) return "";
        String cleaned = text.replaceAll("(?i)(?:https?://|tg://|www\\.)\\S+", "");
        cleaned = cleaned.replaceAll("[ \\t]{2,}", " ").replaceAll(" *\\n *", "\n");
        return cleaned.trim();
    }

    /** Removes hidden native option IDs (plus paired IDs) from parallel popup lists in reverse order. */
    public static int pruneHiddenNativeOptions(
            List<?> items, List<Integer> options, List<Integer> icons, Set<Integer> hiddenIds) {
        if (items == null || options == null || hiddenIds == null || hiddenIds.isEmpty()) return 0;
        Set<Integer> expanded = expandHiddenOptionIds(hiddenIds);
        int removed = 0;
        int n = Math.min(items.size(), options.size());
        for (int i = n - 1; i >= 0; i--) {
            Integer optId = options.get(i);
            if (optId != null && expanded.contains(optId)) {
                items.remove(i);
                options.remove(i);
                if (icons != null && i < icons.size()) {
                    icons.remove(i);
                }
                removed++;
            }
        }
        return removed;
    }
}
