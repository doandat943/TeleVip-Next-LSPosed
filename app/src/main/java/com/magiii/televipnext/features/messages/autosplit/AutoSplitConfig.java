package com.magiii.televipnext.features.messages.autosplit;

import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

/**
 * Pure-Java configuration store for Auto-Split Long Messages backed by {@link JsonConfigStore}.
 */
public final class AutoSplitConfig {

    public static final int DEFAULT_MAX_CHUNK_LENGTH = 4096;
    public static final int MIN_CHUNK_LENGTH = 500;
    public static final int MAX_CHUNK_LENGTH = 4096;
    public static final int DEFAULT_CHUNK_DELAY_MS = 250;
    public static final int MAX_CHUNK_DELAY_MS = 3000;

    public static final int[] CHUNK_SIZE_PRESETS = {2000, 3000, 4000, 4096};
    public static final int[] DELAY_MS_PRESETS = {0, 250, 500, 1000};

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.AutoSplitLongMessagesData, Keys.AutoSplitLongMessages),
                    State::new)
            .copy(State::copy)
            .normalizer(AutoSplitConfig::normalizeInPlace)
            .afterLoad(s -> {
                if (ConfigPreferences.isInitialized() && ConfigPreferences.contains(Keys.AutoSplitLongMessages)) {
                    s.enabled = ConfigPreferences.getBoolean(Keys.AutoSplitLongMessages);
                }
                return s;
            })
            .mirrorEnabled(s -> s.enabled)
            .build();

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
        return load().enabled;
    }

    public static State load() {
        return STORE.get();
    }

    public static void save(State state) {
        State norm = normalize(state);
        STORE.save(norm);
        if (ConfigManager.autoSplitLongMessages != null) {
            ConfigManager.autoSplitLongMessages.setEnable(norm.enabled);
        }
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    private static void normalizeInPlace(State out) {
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
    }

    public static State normalize(State raw) {
        State out = raw != null ? raw.copy() : new State();
        normalizeInPlace(out);
        return out;
    }

    public static String serialize(State state) {
        return STORE.toJson(normalize(state));
    }

    public static State parse(String json) {
        State parsed = STORE.parseFromJson(json);
        return parsed != null ? parsed : new State();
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
