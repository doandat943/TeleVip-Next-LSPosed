package com.magiii.televipnext.features.messages.menu;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Pure-Java store for local-only "Hide For Me" messages (hidden only on this device without
 * touching Telegram servers, with one-tap restore).
 */
public final class LocalHiddenMessagesStore {

    public static final int MAX_ENTRIES = 500;
    private static final AtomicInteger VERSION = new AtomicInteger(0);

    public static final class State {
        public final Set<String> keys = new LinkedHashSet<>();

        public State copy() {
            State c = new State();
            c.keys.addAll(this.keys);
            return c;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class, JsonConfigStore.configPrefsStorage(Keys.LocalHiddenMessagesData, null), State::new)
            .copy(State::copy)
            .customParser(LocalHiddenMessagesStore::deserialize)
            .customSerializer(LocalHiddenMessagesStore::serialize)
            .build();

    private LocalHiddenMessagesStore() {}

    public static String makeKey(int account, long dialogId, int messageId) {
        return account + ":" + dialogId + ":" + messageId;
    }

    public static boolean isHidden(int account, long dialogId, int messageId) {
        if (dialogId == 0L || messageId <= 0) return false;
        State s = STORE.get();
        return !s.keys.isEmpty() && s.keys.contains(makeKey(account, dialogId, messageId));
    }

    public static void hide(int account, long dialogId, int messageId) {
        if (dialogId == 0L || messageId <= 0) return;
        State s = STORE.getCopy();
        String key = makeKey(account, dialogId, messageId);
        s.keys.remove(key);
        while (s.keys.size() >= MAX_ENTRIES) {
            String first = s.keys.iterator().next();
            s.keys.remove(first);
        }
        s.keys.add(key);
        STORE.save(s);
        VERSION.incrementAndGet();
    }

    public static int count() {
        return STORE.get().keys.size();
    }

    public static int getVersion() {
        return VERSION.get();
    }

    public static int clearAll() {
        State cur = STORE.get();
        int n = cur.keys.size();
        if (n > 0) {
            STORE.save(new State());
            VERSION.incrementAndGet();
        }
        return n;
    }

    public static String serialize(State s) {
        JsonObject o = new JsonObject();
        JsonArray arr = new JsonArray();
        if (s != null) {
            for (String k : s.keys) {
                if (k != null && !k.isEmpty()) arr.add(k);
            }
        }
        o.add("keys", arr);
        return o.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject o = JsonConfigStore.parseObject(json);
        if (o == null || !o.has("keys") || !o.get("keys").isJsonArray()) return s;
        for (JsonElement el : o.getAsJsonArray("keys")) {
            if (el.isJsonPrimitive() && s.keys.size() < MAX_ENTRIES) {
                String k = el.getAsString();
                if (!k.isEmpty()) s.keys.add(k);
            }
        }
        return s;
    }
}
