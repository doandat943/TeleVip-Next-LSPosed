package com.magiii.televipnext.features.messages;

import com.google.gson.Gson;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.language.Keys;

/**
 * Pure-Java configuration store for Auto-Split Long Messages.
 */
public final class AutoSplitConfig {

    public static final int DEFAULT_MAX_CHUNK_LENGTH = 4096;
    public static final int MIN_CHUNK_LENGTH = 500;
    public static final int MAX_CHUNK_LENGTH = 4096;
    public static final int DEFAULT_CHUNK_DELAY_MS = 250;
    public static final int MAX_CHUNK_DELAY_MS = 3000;

    public static final int[] CHUNK_SIZE_PRESETS = {2000, 3000, 4000, 4096};
    public static final int[] DELAY_MS_PRESETS = {0, 250, 500, 1000};

    private static final Gson GSON = new Gson();
    private static volatile State cached;

    public static final class State {
        public boolean enabled = false;
        public int maxChunkLength = DEFAULT_MAX_CHUNK_LENGTH;
        public boolean replyFirstChunkOnly = true;
        public boolean silentFollowUpChunks = false;
        public int chunkDelayMs = DEFAULT_CHUNK_DELAY_MS;

        public State copy() {
            State s = new State();
            s.enabled = this.enabled;
            s.maxChunkLength = this.maxChunkLength;
            s.replyFirstChunkOnly = this.replyFirstChunkOnly;
            s.silentFollowUpChunks = this.silentFollowUpChunks;
            s.chunkDelayMs = this.chunkDelayMs;
            return s;
        }
    }

    private AutoSplitConfig() {}

    public static boolean isEnabled() {
        State s = load();
        return s.enabled;
    }

    public static State load() {
        State c = cached;
        if (c != null) return c;
        State parsed = new State();
        if (ConfigPreferences.isInitialized()) {
            String raw = ConfigPreferences.getString(Keys.AutoSplitLongMessagesData);
            if (raw != null && !raw.trim().isEmpty()) {
                try {
                    State fromJson = GSON.fromJson(raw, State.class);
                    if (fromJson != null) {
                        parsed = normalize(fromJson);
                    }
                } catch (Throwable ignored) {}
            }
            parsed.enabled = ConfigPreferences.getBoolean(Keys.AutoSplitLongMessages);
        }
        cached = parsed;
        return parsed;
    }

    public static void save(State state) {
        State norm = normalize(state);
        cached = norm;
        if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putBoolean(Keys.AutoSplitLongMessages, norm.enabled);
            ConfigPreferences.putString(Keys.AutoSplitLongMessagesData, GSON.toJson(norm));
        }
        if (ConfigManager.autoSplitLongMessages != null) {
            ConfigManager.autoSplitLongMessages.setEnable(norm.enabled);
        }
    }

    public static void invalidateCache() {
        cached = null;
    }

    public static State normalize(State raw) {
        State out = raw != null ? raw.copy() : new State();
        if (out.maxChunkLength < MIN_CHUNK_LENGTH) {
            out.maxChunkLength = MIN_CHUNK_LENGTH;
        } else if (out.maxChunkLength > MAX_CHUNK_LENGTH) {
            out.maxChunkLength = MAX_CHUNK_LENGTH;
        }
        if (out.chunkDelayMs < 0) {
            out.chunkDelayMs = 0;
        } else if (out.chunkDelayMs > MAX_CHUNK_DELAY_MS) {
            out.chunkDelayMs = MAX_CHUNK_DELAY_MS;
        }
        return out;
    }

    public static String serialize(State state) {
        return GSON.toJson(normalize(state));
    }

    public static State parse(String json) {
        if (json == null || json.trim().isEmpty()) return new State();
        try {
            return normalize(GSON.fromJson(json, State.class));
        } catch (Throwable ignored) {
            return new State();
        }
    }

    public static String formatSummaryLabel(State state, String offLabel, String instantLabel) {
        if (state == null || !state.enabled) return offLabel;
        String delay = state.chunkDelayMs <= 0
                ? instantLabel
                : (state.chunkDelayMs >= 1000 && state.chunkDelayMs % 1000 == 0
                        ? (state.chunkDelayMs / 1000) + "s"
                        : state.chunkDelayMs + "ms");
        return state.maxChunkLength + " · " + delay;
    }
}
