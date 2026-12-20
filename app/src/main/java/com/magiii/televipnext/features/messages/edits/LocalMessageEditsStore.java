package com.magiii.televipnext.features.messages.edits;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Pure-Java persistent store for local-only message edits keyed by {@code account:dialogId:messageId}.
 * <p>
 * Strictly device-local (excluded from portable settings backups, never modifies Telegram's server
 * or SQLite {@code messages_v2}). Preserves the first captured server {@code originalText} across
 * repeated local edits so "Restore Original" always reverts cleanly.
 */
public final class LocalMessageEditsStore {

    public static final int MAX_ENTRIES = 500;
    public static final int MAX_TEXT_LENGTH = 4096;

    private static final AtomicInteger VERSION = new AtomicInteger(0);

    public static final class Entry {
        public final int account;
        public final long dialogId;
        public final int messageId;
        public final String editedText;
        public final String originalText;
        public final long editedAtMs;

        public Entry(
                int account,
                long dialogId,
                int messageId,
                String editedText,
                String originalText,
                long editedAtMs) {
            this.account = account;
            this.dialogId = dialogId;
            this.messageId = messageId;
            this.editedText = sanitizeText(editedText);
            this.originalText = sanitizeText(originalText);
            this.editedAtMs = Math.max(0L, editedAtMs);
        }
    }

    private static final class DialogIndex {
        final State stateRef;
        final Set<String> dialogKeys;

        DialogIndex(State stateRef, Set<String> dialogKeys) {
            this.stateRef = stateRef;
            this.dialogKeys = dialogKeys;
        }
    }

    private static volatile DialogIndex cachedDialogIndex;

    public static final class State {
        public final LinkedHashMap<String, Entry> entries = new LinkedHashMap<>();

        public State copy() {
            State c = new State();
            c.entries.putAll(this.entries);
            return c;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class, JsonConfigStore.configPrefsStorage(Keys.LocalMessageEditsData, null), State::new)
            .copy(State::copy)
            .customParser(LocalMessageEditsStore::deserialize)
            .customSerializer(LocalMessageEditsStore::serialize)
            .build();

    private LocalMessageEditsStore() {}

    public static String makeKey(int account, long dialogId, int messageId) {
        return account + ":" + dialogId + ":" + messageId;
    }

    public static String sanitizeText(String raw) {
        if (raw == null) return "";
        if (raw.length() <= MAX_TEXT_LENGTH) return raw;
        int cut = MAX_TEXT_LENGTH;
        if (Character.isLowSurrogate(raw.charAt(cut))
                && Character.isHighSurrogate(raw.charAt(cut - 1))) {
            cut--;
        }
        return raw.substring(0, cut);
    }

    public static boolean hasAny() {
        return !STORE.get().entries.isEmpty();
    }

    public static int count() {
        return STORE.get().entries.size();
    }

    public static int getVersion() {
        return VERSION.get();
    }

    public static Entry get(int account, long dialogId, int messageId) {
        if (dialogId == 0L || messageId <= 0) return null;
        State s = STORE.get();
        if (s.entries.isEmpty()) return null;
        return s.entries.get(makeKey(account, dialogId, messageId));
    }

    public static boolean hasEdit(int account, long dialogId, int messageId) {
        return get(account, dialogId, messageId) != null;
    }

    public static boolean hasEditsInDialog(int account, long dialogId) {
        if (dialogId == 0L) return false;
        State s = STORE.get();
        if (s.entries.isEmpty()) return false;
        DialogIndex idx = cachedDialogIndex;
        if (idx == null || idx.stateRef != s) {
            Set<String> dKeys = new HashSet<>();
            for (Entry e : s.entries.values()) {
                if (e != null) {
                    dKeys.add(e.account + ":" + e.dialogId);
                }
            }
            idx = new DialogIndex(s, dKeys);
            cachedDialogIndex = idx;
        }
        return idx.dialogKeys.contains(account + ":" + dialogId);
    }

    /**
     * Stores or updates a local edit. If the message was already locally edited, its original
     * server text is preserved so later restoration returns to the true server message.
     */
    public static Entry putEdit(
            int account,
            long dialogId,
            int messageId,
            String editedText,
            String currentOriginalText,
            long nowMs) {
        if (dialogId == 0L || messageId <= 0) return null;
        String cleanEdited = sanitizeText(editedText);
        if (cleanEdited.trim().isEmpty()) return null;

        final String key = makeKey(account, dialogId, messageId);
        final Entry[] stored = new Entry[1];
        STORE.update(s -> {
            Entry existing = s.entries.remove(key);
            String preservedOriginal = existing != null
                    ? existing.originalText
                    : sanitizeText(currentOriginalText);
            while (s.entries.size() >= MAX_ENTRIES) {
                String oldestKey = s.entries.keySet().iterator().next();
                s.entries.remove(oldestKey);
            }
            Entry next = new Entry(account, dialogId, messageId, cleanEdited, preservedOriginal, nowMs);
            s.entries.put(key, next);
            stored[0] = next;
        });
        cachedDialogIndex = null;
        VERSION.incrementAndGet();
        return stored[0];
    }

    public static Entry removeEdit(int account, long dialogId, int messageId) {
        if (dialogId == 0L || messageId <= 0) return null;
        final String key = makeKey(account, dialogId, messageId);
        final Entry[] removed = new Entry[1];
        STORE.updateIfChanged(s -> {
            Entry prev = s.entries.remove(key);
            if (prev == null) return false;
            removed[0] = prev;
            return true;
        });
        if (removed[0] != null) {
            cachedDialogIndex = null;
            VERSION.incrementAndGet();
        }
        return removed[0];
    }

    public static int clearAll() {
        final int[] cleared = {0};
        STORE.updateIfChanged(s -> {
            cleared[0] = s.entries.size();
            if (cleared[0] <= 0) return false;
            s.entries.clear();
            return true;
        });
        if (cleared[0] > 0) {
            cachedDialogIndex = null;
            VERSION.incrementAndGet();
        }
        return cleared[0];
    }

    public static Map<String, Entry> snapshotEntries() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(STORE.get().entries));
    }

    public static String serialize(State s) {
        JsonObject root = new JsonObject();
        JsonArray arr = new JsonArray();
        if (s != null) {
            for (Entry e : s.entries.values()) {
                if (e == null || e.dialogId == 0L || e.messageId <= 0 || e.editedText.isEmpty()) continue;
                JsonObject obj = new JsonObject();
                obj.addProperty("a", e.account);
                obj.addProperty("d", e.dialogId);
                obj.addProperty("m", e.messageId);
                obj.addProperty("e", e.editedText);
                obj.addProperty("o", e.originalText);
                obj.addProperty("t", e.editedAtMs);
                arr.add(obj);
            }
        }
        root.add("entries", arr);
        return root.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject root = JsonConfigStore.parseObject(json);
        if (root == null || !root.has("entries") || !root.get("entries").isJsonArray()) {
            return s;
        }
        for (JsonElement el : root.getAsJsonArray("entries")) {
            if (!el.isJsonObject() || s.entries.size() >= MAX_ENTRIES) continue;
            JsonObject obj = el.getAsJsonObject();
            int acc = JsonConfigStore.optInt(obj, "a", 0);
            long did = JsonConfigStore.optLong(obj, "d", 0L);
            int mid = JsonConfigStore.optInt(obj, "m", 0);
            String edited = JsonConfigStore.optString(obj, "e", "");
            String orig = JsonConfigStore.optString(obj, "o", "");
            long editedAt = JsonConfigStore.optLong(obj, "t", 0L);
            if (did == 0L || mid <= 0 || edited.trim().isEmpty()) continue;
            Entry entry = new Entry(acc, did, mid, edited, orig, editedAt);
            s.entries.put(makeKey(acc, did, mid), entry);
        }
        return s;
    }

    public static void setTestStorage(JsonConfigStore.StorageAdapter storage) {
        STORE.setTestStorage(storage);
        cachedDialogIndex = null;
    }

    public static void resetForTests() {
        STORE.resetForTests();
        cachedDialogIndex = null;
        VERSION.set(0);
    }
}
