package com.magiii.televipnext.features.messages;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.language.Keys;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/**
 * Persistent per-account, per-dialog Message Bookmarks store (FR-125) backed by {@link JsonConfigStore}.
 */
public final class MessageBookmarksStore {

    public static final int MAX_BOOKMARKS = 500;

    public static final class BookmarkEntry {
        public final int account;
        public final long dialogId;
        public final int messageId;
        public final String chatTitle;
        public final String senderName;
        public final String snippet;
        public final long savedAtMs;

        public BookmarkEntry(int account, long dialogId, int messageId,
                             String chatTitle, String senderName, String snippet, long savedAtMs) {
            this.account = account;
            this.dialogId = dialogId;
            this.messageId = messageId;
            this.chatTitle = chatTitle != null ? chatTitle : "";
            this.senderName = senderName != null ? senderName : "";
            this.snippet = snippet != null ? snippet : "";
            this.savedAtMs = savedAtMs;
        }
    }

    public static final class State {
        public final List<BookmarkEntry> entries = new ArrayList<>();

        public State copy() {
            State c = new State();
            c.entries.addAll(this.entries);
            return c;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class, JsonConfigStore.configPrefsStorage(Keys.MessageBookmarksData, null), State::new)
            .copy(State::copy)
            .customParser(MessageBookmarksStore::deserialize)
            .customSerializer(MessageBookmarksStore::serialize)
            .build();

    private MessageBookmarksStore() {}

    public static State load() {
        return STORE.getCopy();
    }

    public static void save(State state) {
        STORE.save(state != null ? state : new State());
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static boolean isBookmarked(int account, long dialogId, int messageId) {
        if (dialogId == 0L || messageId <= 0) return false;
        for (BookmarkEntry e : load().entries) {
            if (e.account == account && e.dialogId == dialogId && e.messageId == messageId) {
                return true;
            }
        }
        return false;
    }

    /** Toggles bookmark for a message. Returns {@code true} if now bookmarked, {@code false} if removed. */
    public static boolean toggle(BookmarkEntry entry) {
        if (entry == null || entry.dialogId == 0L || entry.messageId <= 0) return false;
        State s = load();
        for (Iterator<BookmarkEntry> it = s.entries.iterator(); it.hasNext(); ) {
            BookmarkEntry e = it.next();
            if (e.account == entry.account && e.dialogId == entry.dialogId && e.messageId == entry.messageId) {
                it.remove();
                save(s);
                return false;
            }
        }
        s.entries.add(0, entry);
        while (s.entries.size() > MAX_BOOKMARKS) {
            s.entries.remove(s.entries.size() - 1);
        }
        save(s);
        return true;
    }

    public static void remove(int account, long dialogId, int messageId) {
        State s = load();
        boolean changed = false;
        for (Iterator<BookmarkEntry> it = s.entries.iterator(); it.hasNext(); ) {
            BookmarkEntry e = it.next();
            if (e.account == account && e.dialogId == dialogId && e.messageId == messageId) {
                it.remove();
                changed = true;
            }
        }
        if (changed) save(s);
    }

    public static List<BookmarkEntry> getForChat(int account, long dialogId) {
        if (dialogId == 0L) return Collections.emptyList();
        List<BookmarkEntry> out = new ArrayList<>();
        for (BookmarkEntry e : load().entries) {
            if (e.account == account && e.dialogId == dialogId) {
                out.add(e);
            }
        }
        return out;
    }

    public static List<BookmarkEntry> getForAccount(int account) {
        List<BookmarkEntry> out = new ArrayList<>();
        for (BookmarkEntry e : load().entries) {
            if (e.account == account) {
                out.add(e);
            }
        }
        return out;
    }

    public static int countForAccount(int account) {
        int n = 0;
        for (BookmarkEntry e : load().entries) {
            if (e.account == account) n++;
        }
        return n;
    }

    public static List<BookmarkEntry> getVisibleForAccount(int account) {
        List<BookmarkEntry> out = new ArrayList<>();
        for (BookmarkEntry e : load().entries) {
            if (e.account == account
                    && !com.magiii.televipnext.core.privacy.PrivacyContext.isConcealedDialog(account, e.dialogId)) {
                out.add(e);
            }
        }
        return out;
    }

    public static int countVisibleForAccount(int account) {
        int n = 0;
        for (BookmarkEntry e : load().entries) {
            if (e.account == account
                    && !com.magiii.televipnext.core.privacy.PrivacyContext.isConcealedDialog(account, e.dialogId)) {
                n++;
            }
        }
        return n;
    }

    public static void clearAll() {
        save(new State());
    }

    public static String serialize(State s) {
        JsonArray arr = new JsonArray();
        if (s != null) {
            for (BookmarkEntry e : s.entries) {
                JsonObject o = new JsonObject();
                o.addProperty("a", e.account);
                o.addProperty("d", e.dialogId);
                o.addProperty("m", e.messageId);
                o.addProperty("c", e.chatTitle);
                o.addProperty("s", e.senderName);
                o.addProperty("t", e.snippet);
                o.addProperty("ts", e.savedAtMs);
                arr.add(o);
            }
        }
        JsonObject root = new JsonObject();
        root.add("entries", arr);
        return root.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject root = JsonConfigStore.parseObject(json);
        if (root == null || !root.has("entries") || !root.get("entries").isJsonArray()) return s;
        for (JsonElement el : root.getAsJsonArray("entries")) {
            if (!el.isJsonObject()) continue;
            JsonObject o = el.getAsJsonObject();
            int acc = o.has("a") ? JsonConfigStore.optInt(o, "a", 0) : JsonConfigStore.optInt(o, "account", 0);
            long did = o.has("d") ? JsonConfigStore.optLong(o, "d", 0L) : JsonConfigStore.optLong(o, "dialogId", 0L);
            int mid = o.has("m") ? JsonConfigStore.optInt(o, "m", 0) : JsonConfigStore.optInt(o, "messageId", 0);
            if (did == 0L || mid <= 0) continue;
            s.entries.add(new BookmarkEntry(
                    acc, did, mid,
                    o.has("c") ? JsonConfigStore.optString(o, "c", "") : JsonConfigStore.optString(o, "chatTitle", ""),
                    o.has("s") ? JsonConfigStore.optString(o, "s", "") : JsonConfigStore.optString(o, "senderName", ""),
                    o.has("t") ? JsonConfigStore.optString(o, "t", "") : JsonConfigStore.optString(o, "snippet", ""),
                    o.has("ts") ? JsonConfigStore.optLong(o, "ts", 0L) : JsonConfigStore.optLong(o, "savedAtMs", 0L)));
        }
        return s;
    }
}
