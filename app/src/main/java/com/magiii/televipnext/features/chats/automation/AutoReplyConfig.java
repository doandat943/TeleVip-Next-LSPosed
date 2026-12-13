package com.magiii.televipnext.features.chats.automation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure-Java configuration & cooldown policy for Auto-Reply / Out of Office.
 */
public final class AutoReplyConfig {

    public static final int DEFAULT_COOLDOWN_MINUTES = 60;
    public static final String DEFAULT_REPLY_TEXT = "I'm currently away and will reply as soon as possible.";

    public static final class State {
        public boolean enabled = false;
        public String replyText = DEFAULT_REPLY_TEXT;
        public String keywordFilter = "";
        public int cooldownMinutes = DEFAULT_COOLDOWN_MINUTES;
        public boolean privateChatsOnly = true;
        public boolean ignoreBots = true;
        public final Map<Long, String> excludedChats = new LinkedHashMap<>();

        public State copy() {
            State c = new State();
            c.enabled = this.enabled;
            c.replyText = this.replyText;
            c.keywordFilter = this.keywordFilter != null ? this.keywordFilter : "";
            c.cooldownMinutes = this.cooldownMinutes;
            c.privateChatsOnly = this.privateChatsOnly;
            c.ignoreBots = this.ignoreBots;
            c.excludedChats.putAll(this.excludedChats);
            return c;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class, JsonConfigStore.configPrefsStorage(Keys.AutoReplyData, Keys.AutoReply), State::new)
            .copy(State::copy)
            .customParser(AutoReplyConfig::deserialize)
            .customSerializer(AutoReplyConfig::serialize)
            .mirrorEnabled(s -> s.enabled && s.replyText != null && !s.replyText.trim().isEmpty())
            .build();

    private AutoReplyConfig() {}

    public static State load() {
        return STORE.getCopy();
    }

    public static State peek() {
        return STORE.get();
    }

    public static void save(State state) {
        STORE.save(state != null ? state : new State());
    }

    public static boolean isEnabled() {
        State s = STORE.get();
        return s.enabled && s.replyText != null && !s.replyText.trim().isEmpty();
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    /**
     * Pure-Java eligibility check deciding whether an incoming message should trigger an auto-reply.
     */
    public static boolean shouldAutoReply(
            State s,
            long dialogId,
            long selfUserId,
            boolean isOutgoing,
            boolean isBot,
            long lastReplyTimestampMs,
            long nowMs) {
        if (s == null || !s.enabled) return false;
        if (s.replyText == null || s.replyText.trim().isEmpty()) return false;
        if (isOutgoing) return false;
        if (dialogId == 0L || (selfUserId != 0L && dialogId == selfUserId)) return false;
        // Telegram official service notifications (777000) & anti-spam system users
        if (dialogId == 777000L || dialogId == 42777L) return false;
        if (s.privateChatsOnly && dialogId < 0L) return false;
        if (s.ignoreBots && isBot) return false;
        if (s.excludedChats.containsKey(dialogId)) return false;
        long cooldownMs = Math.max(1, s.cooldownMinutes) * 60_000L;
        if (lastReplyTimestampMs > 0L && (nowMs - lastReplyTimestampMs) < cooldownMs) {
            return false;
        }
        return true;
    }

    /**
     * Evaluates incoming message content against service-message suppression, anti-ping-pong
     * self-reply matching, and optional CSV keyword filters (including {@code -word} exclusions).
     */
    public static boolean matchesIncomingMessage(State s, String incomingText, boolean isServiceMessage) {
        if (s == null || !s.enabled || isServiceMessage) return false;
        if (incomingText != null && s.replyText != null) {
            String trimmedReply = s.replyText.trim();
            if (!trimmedReply.isEmpty() && incomingText.trim().equalsIgnoreCase(trimmedReply)) {
                return false;
            }
        }
        return AutoForwardConfig.matchesKeywordFilter(incomingText, s.keywordFilter);
    }

    public static String serialize(State s) {
        if (s == null) s = new State();
        JsonObject o = new JsonObject();
        o.addProperty("enabled", s.enabled);
        o.addProperty("replyText", s.replyText != null ? s.replyText : "");
        o.addProperty("keywordFilter", s.keywordFilter != null ? s.keywordFilter : "");
        o.addProperty("cooldownMinutes", Math.max(1, Math.min(1440, s.cooldownMinutes)));
        o.addProperty("privateChatsOnly", s.privateChatsOnly);
        o.addProperty("ignoreBots", s.ignoreBots);
        JsonArray ex = new JsonArray();
        for (Map.Entry<Long, String> e : s.excludedChats.entrySet()) {
            JsonObject co = new JsonObject();
            co.addProperty("id", e.getKey());
            co.addProperty("title", e.getValue() != null ? e.getValue() : "");
            ex.add(co);
        }
        o.add("excludedChats", ex);
        return o.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject o = JsonConfigStore.parseObject(json);
        if (o == null) return s;
        s.enabled = JsonConfigStore.optBool(o, "enabled", false);
        s.replyText = JsonConfigStore.optString(o, "replyText", DEFAULT_REPLY_TEXT);
        s.keywordFilter = JsonConfigStore.optString(o, "keywordFilter", "");
        s.cooldownMinutes = Math.max(1, Math.min(1440, JsonConfigStore.optInt(o, "cooldownMinutes", DEFAULT_COOLDOWN_MINUTES)));
        s.privateChatsOnly = JsonConfigStore.optBool(o, "privateChatsOnly", true);
        s.ignoreBots = JsonConfigStore.optBool(o, "ignoreBots", true);
        if (o.has("excludedChats") && o.get("excludedChats").isJsonArray()) {
            for (JsonElement el : o.getAsJsonArray("excludedChats")) {
                if (!el.isJsonObject()) continue;
                JsonObject co = el.getAsJsonObject();
                long id = JsonConfigStore.optLong(co, "id", 0L);
                if (id != 0L) s.excludedChats.put(id, JsonConfigStore.optString(co, "title", ""));
            }
        }
        return s;
    }

    public static String formatSummaryLabel(State s, String onLabel, String offLabel) {
        if (s == null || !s.enabled || s.replyText == null || s.replyText.trim().isEmpty()) return offLabel;
        return onLabel + " · " + s.cooldownMinutes + "m";
    }
}
