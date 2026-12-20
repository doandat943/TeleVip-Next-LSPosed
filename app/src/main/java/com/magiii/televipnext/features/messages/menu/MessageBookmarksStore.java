package com.magiii.televipnext.features.messages.menu;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Persistent per-account, per-dialog/topic Message Bookmarks and Reading Checkpoints store
 * backed by {@link JsonConfigStore}.
 */
public final class MessageBookmarksStore {

    public static final int MAX_BOOKMARKS = 500;
    public static final int MAX_CHECKPOINTS = 500;

    public static final class BookmarkEntry {
        public final int account;
        public final long dialogId;
        public final long topicId;
        public final int messageId;
        public final String chatTitle;
        public final String senderName;
        public final String snippet;
        public final long savedAtMs;

        public BookmarkEntry(int account, long dialogId, int messageId,
                             String chatTitle, String senderName, String snippet, long savedAtMs) {
            this(account, dialogId, 0L, messageId, chatTitle, senderName, snippet, savedAtMs);
        }

        public BookmarkEntry(int account, long dialogId, long topicId, int messageId,
                             String chatTitle, String senderName, String snippet, long savedAtMs) {
            this.account = account;
            this.dialogId = dialogId;
            this.topicId = Math.max(0L, topicId);
            this.messageId = messageId;
            this.chatTitle = chatTitle != null ? chatTitle : "";
            this.senderName = senderName != null ? senderName : "";
            this.snippet = snippet != null ? snippet : "";
            this.savedAtMs = savedAtMs;
        }
    }

    /**
     * Single per-(account, dialogId, topicId) reading checkpoint ("Read up to here").
     */
    public static final class ReadingCheckpoint {
        public final int account;
        public final long dialogId;
        public final long topicId;
        public final int messageId;
        public final long groupedId;
        public final String chatTitle;
        public final String snippet;
        public final long savedAtMs;

        public ReadingCheckpoint(int account, long dialogId, long topicId, int messageId,
                                 long groupedId, String chatTitle, String snippet, long savedAtMs) {
            this.account = account;
            this.dialogId = dialogId;
            this.topicId = Math.max(0L, topicId);
            this.messageId = messageId;
            this.groupedId = groupedId;
            this.chatTitle = chatTitle != null ? chatTitle : "";
            this.snippet = snippet != null ? snippet : "";
            this.savedAtMs = savedAtMs;
        }

        public boolean matchesMessage(int msgId, long msgGroupedId) {
            if (groupedId != 0L && msgGroupedId != 0L) {
                return groupedId == msgGroupedId;
            }
            return msgId > 0 && msgId == messageId;
        }
    }

    public static final class State {
        public final List<BookmarkEntry> entries = new ArrayList<>();
        public final Map<String, ReadingCheckpoint> checkpoints = new LinkedHashMap<>();

        public State copy() {
            State c = new State();
            c.entries.addAll(this.entries);
            c.checkpoints.putAll(this.checkpoints);
            return c;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class, JsonConfigStore.configPrefsStorage(Keys.MessageBookmarksData, null), State::new)
            .copy(State::copy)
            .customParser(MessageBookmarksStore::deserialize)
            .customSerializer(MessageBookmarksStore::serialize)
            .build();

    private static volatile Map<String, ReadingCheckpoint> checkpointIndex;
    private static volatile int checkpointEpoch = 1;

    private MessageBookmarksStore() {}

    public static int getCheckpointEpoch() {
        return checkpointEpoch;
    }

    public static String checkpointKey(int account, long dialogId, long topicId) {
        return account + ":" + dialogId + ":" + Math.max(0L, topicId);
    }

    public static State load() {
        State state = STORE.getCopy();
        if (checkpointIndex == null) {
            rebuildCheckpointIndex(state);
        }
        return state;
    }

    public static void save(State state) {
        State normalized = state != null ? state : new State();
        STORE.save(normalized);
        rebuildCheckpointIndex(normalized);
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
        checkpointIndex = null;
        checkpointEpoch++;
    }

    private static void rebuildCheckpointIndex(State state) {
        if (state == null || state.checkpoints.isEmpty()) {
            checkpointIndex = Collections.emptyMap();
            checkpointEpoch++;
            return;
        }
        checkpointIndex = Collections.unmodifiableMap(new HashMap<>(state.checkpoints));
        checkpointEpoch++;
    }

    private static Map<String, ReadingCheckpoint> getCheckpointIndex() {
        Map<String, ReadingCheckpoint> idx = checkpointIndex;
        if (idx == null) {
            State state = STORE.getCopy();
            rebuildCheckpointIndex(state);
            idx = checkpointIndex;
        }
        return idx != null ? idx : Collections.emptyMap();
    }

    public static boolean hasAnyCheckpoints() {
        return !getCheckpointIndex().isEmpty();
    }

    public static ReadingCheckpoint getCheckpoint(int account, long dialogId, long topicId) {
        if (dialogId == 0L) return null;
        return getCheckpointIndex().get(checkpointKey(account, dialogId, topicId));
    }

    public static boolean isReadingCheckpoint(
            int account, long dialogId, long topicId, int messageId, long groupedId) {
        ReadingCheckpoint cp = getCheckpoint(account, dialogId, topicId);
        return cp != null && cp.matchesMessage(messageId, groupedId);
    }

    public static void setCheckpoint(ReadingCheckpoint checkpoint) {
        if (checkpoint == null || checkpoint.dialogId == 0L || checkpoint.messageId <= 0) return;
        State s = load();
        String key = checkpointKey(checkpoint.account, checkpoint.dialogId, checkpoint.topicId);
        Map<String, ReadingCheckpoint> reordered = new LinkedHashMap<>();
        reordered.put(key, checkpoint);
        for (Map.Entry<String, ReadingCheckpoint> e : s.checkpoints.entrySet()) {
            if (!key.equals(e.getKey()) && reordered.size() < MAX_CHECKPOINTS) {
                reordered.put(e.getKey(), e.getValue());
            }
        }
        s.checkpoints.clear();
        s.checkpoints.putAll(reordered);
        save(s);
    }

    public static boolean clearCheckpoint(int account, long dialogId, long topicId) {
        if (dialogId == 0L) return false;
        State s = load();
        if (s.checkpoints.remove(checkpointKey(account, dialogId, topicId)) != null) {
            save(s);
            return true;
        }
        return false;
    }

    /**
     * Toggles the reading checkpoint for {@code (account, dialogId, topicId)}.
     * Returns {@code true} if saved/moved, {@code false} if removed.
     */
    public static boolean toggleCheckpoint(ReadingCheckpoint checkpoint) {
        if (checkpoint == null || checkpoint.dialogId == 0L || checkpoint.messageId <= 0) return false;
        ReadingCheckpoint current = getCheckpoint(checkpoint.account, checkpoint.dialogId, checkpoint.topicId);
        if (current != null && current.matchesMessage(checkpoint.messageId, checkpoint.groupedId)) {
            clearCheckpoint(checkpoint.account, checkpoint.dialogId, checkpoint.topicId);
            return false;
        }
        setCheckpoint(checkpoint);
        return true;
    }

    public static List<ReadingCheckpoint> getVisibleCheckpointsForAccount(int account) {
        List<ReadingCheckpoint> out = new ArrayList<>();
        for (ReadingCheckpoint cp : load().checkpoints.values()) {
            if (cp != null && cp.account == account
                    && !com.magiii.televipnext.core.privacy.PrivacyContext.isConcealedDialog(account, cp.dialogId)) {
                out.add(cp);
            }
        }
        return out;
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
        return getForChat(account, dialogId, 0L);
    }

    public static List<BookmarkEntry> getForChat(int account, long dialogId, long topicId) {
        if (dialogId == 0L) return Collections.emptyList();
        long normTopic = Math.max(0L, topicId);
        List<BookmarkEntry> out = new ArrayList<>();
        for (BookmarkEntry e : load().entries) {
            if (e.account == account && e.dialogId == dialogId
                    && (normTopic == 0L || e.topicId == normTopic)) {
                out.add(e);
            }
        }
        return out;
    }

    public static int countForChat(int account, long dialogId, long topicId) {
        if (dialogId == 0L) return 0;
        int n = getForChat(account, dialogId, topicId).size();
        if (getCheckpoint(account, dialogId, topicId) != null) {
            n++;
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
        State state = load();
        int n = 0;
        for (BookmarkEntry e : state.entries) {
            if (e.account == account
                    && !com.magiii.televipnext.core.privacy.PrivacyContext.isConcealedDialog(account, e.dialogId)) {
                n++;
            }
        }
        for (ReadingCheckpoint cp : state.checkpoints.values()) {
            if (cp != null && cp.account == account
                    && !com.magiii.televipnext.core.privacy.PrivacyContext.isConcealedDialog(account, cp.dialogId)) {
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
        JsonArray cpArr = new JsonArray();
        if (s != null) {
            for (BookmarkEntry e : s.entries) {
                JsonObject o = new JsonObject();
                o.addProperty("a", e.account);
                o.addProperty("d", e.dialogId);
                if (e.topicId > 0L) o.addProperty("tp", e.topicId);
                o.addProperty("m", e.messageId);
                o.addProperty("c", e.chatTitle);
                o.addProperty("s", e.senderName);
                o.addProperty("t", e.snippet);
                o.addProperty("ts", e.savedAtMs);
                arr.add(o);
            }
            for (ReadingCheckpoint cp : s.checkpoints.values()) {
                if (cp == null) continue;
                JsonObject o = new JsonObject();
                o.addProperty("a", cp.account);
                o.addProperty("d", cp.dialogId);
                if (cp.topicId > 0L) o.addProperty("tp", cp.topicId);
                o.addProperty("m", cp.messageId);
                if (cp.groupedId != 0L) o.addProperty("g", cp.groupedId);
                o.addProperty("c", cp.chatTitle);
                o.addProperty("t", cp.snippet);
                o.addProperty("ts", cp.savedAtMs);
                cpArr.add(o);
            }
        }
        JsonObject root = new JsonObject();
        root.add("entries", arr);
        if (cpArr.size() > 0) {
            root.add("checkpoints", cpArr);
        }
        return root.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject root = JsonConfigStore.parseObject(json);
        if (root == null) return s;
        if (root.has("entries") && root.get("entries").isJsonArray()) {
            for (JsonElement el : root.getAsJsonArray("entries")) {
                if (!el.isJsonObject()) continue;
                JsonObject o = el.getAsJsonObject();
                int acc = o.has("a") ? JsonConfigStore.optInt(o, "a", 0) : JsonConfigStore.optInt(o, "account", 0);
                long did = o.has("d") ? JsonConfigStore.optLong(o, "d", 0L) : JsonConfigStore.optLong(o, "dialogId", 0L);
                long tid = o.has("tp") ? JsonConfigStore.optLong(o, "tp", 0L) : JsonConfigStore.optLong(o, "topicId", 0L);
                int mid = o.has("m") ? JsonConfigStore.optInt(o, "m", 0) : JsonConfigStore.optInt(o, "messageId", 0);
                if (did == 0L || mid <= 0) continue;
                s.entries.add(new BookmarkEntry(
                        acc, did, tid, mid,
                        o.has("c") ? JsonConfigStore.optString(o, "c", "") : JsonConfigStore.optString(o, "chatTitle", ""),
                        o.has("s") ? JsonConfigStore.optString(o, "s", "") : JsonConfigStore.optString(o, "senderName", ""),
                        o.has("t") ? JsonConfigStore.optString(o, "t", "") : JsonConfigStore.optString(o, "snippet", ""),
                        o.has("ts") ? JsonConfigStore.optLong(o, "ts", 0L) : JsonConfigStore.optLong(o, "savedAtMs", 0L)));
            }
        }
        if (root.has("checkpoints") && root.get("checkpoints").isJsonArray()) {
            for (JsonElement el : root.getAsJsonArray("checkpoints")) {
                if (!el.isJsonObject()) continue;
                JsonObject o = el.getAsJsonObject();
                int acc = JsonConfigStore.optInt(o, "a", 0);
                long did = JsonConfigStore.optLong(o, "d", 0L);
                long tid = JsonConfigStore.optLong(o, "tp", 0L);
                int mid = JsonConfigStore.optInt(o, "m", 0);
                if (did == 0L || mid <= 0) continue;
                ReadingCheckpoint cp = new ReadingCheckpoint(
                        acc, did, tid, mid,
                        JsonConfigStore.optLong(o, "g", 0L),
                        JsonConfigStore.optString(o, "c", ""),
                        JsonConfigStore.optString(o, "t", ""),
                        JsonConfigStore.optLong(o, "ts", 0L));
                s.checkpoints.put(checkpointKey(acc, did, tid), cp);
            }
        }
        return s;
    }
}
