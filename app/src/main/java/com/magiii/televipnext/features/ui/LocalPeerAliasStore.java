package com.magiii.televipnext.features.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.language.Keys;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure-Java store for local-only peer nicknames ("Rename on this phone").
 * Maps Telegram {@code dialogId -> localNickname} (up to 50 entries) strictly on this device;
 * nicknames are never transmitted to Telegram servers.
 */
public final class LocalPeerAliasStore {

    public static final int MAX_ALIASES = 50;
    public static final int MAX_ALIAS_LENGTH = 48;

    public static final class State {
        public final Map<Long, String> aliases = new LinkedHashMap<>();

        public State copy() {
            State c = new State();
            c.aliases.putAll(this.aliases);
            return c;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class, JsonConfigStore.configPrefsStorage(Keys.LocalPeerAliasesData, null), State::new)
            .copy(State::copy)
            .customParser(LocalPeerAliasStore::deserialize)
            .customSerializer(LocalPeerAliasStore::serialize)
            .build();

    private LocalPeerAliasStore() {}

    public static String getAlias(long dialogId) {
        if (dialogId == 0L) return null;
        return STORE.get().aliases.get(dialogId);
    }

    public static Map<Long, String> getAllSnapshot() {
        return new LinkedHashMap<>(STORE.get().aliases);
    }

    public static boolean setAlias(long dialogId, String nickname) {
        if (dialogId == 0L) return false;
        String clean = nickname != null ? nickname.trim() : "";
        State s = STORE.getCopy();
        if (clean.isEmpty()) {
            boolean removed = s.aliases.remove(dialogId) != null;
            if (removed) STORE.save(s);
            return removed;
        }
        if (clean.length() > MAX_ALIAS_LENGTH) {
            clean = clean.substring(0, MAX_ALIAS_LENGTH);
        }
        if (!s.aliases.containsKey(dialogId) && s.aliases.size() >= MAX_ALIASES) {
            return false;
        }
        s.aliases.put(dialogId, clean);
        STORE.save(s);
        return true;
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static String serialize(State s) {
        JsonObject o = new JsonObject();
        if (s != null) {
            for (Map.Entry<Long, String> e : s.aliases.entrySet()) {
                if (e.getKey() != null && e.getKey() != 0L && e.getValue() != null && !e.getValue().trim().isEmpty()) {
                    o.addProperty(String.valueOf(e.getKey()), e.getValue().trim());
                }
            }
        }
        return o.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject o = JsonConfigStore.parseObject(json);
        if (o == null) return s;
        for (Map.Entry<String, JsonElement> e : o.entrySet()) {
            if (s.aliases.size() >= MAX_ALIASES) break;
            if (!e.getValue().isJsonPrimitive()) continue;
            try {
                long id = Long.parseLong(e.getKey());
                String val = e.getValue().getAsString().trim();
                if (id != 0L && !val.isEmpty()) {
                    if (val.length() > MAX_ALIAS_LENGTH) val = val.substring(0, MAX_ALIAS_LENGTH);
                    s.aliases.put(id, val);
                }
            } catch (NumberFormatException ignored) {}
        }
        return s;
    }
}
