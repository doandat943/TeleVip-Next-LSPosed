package com.magiii.televipnext.features.privacy;

import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.language.Keys;

/**
 * Pure-Java configuration store for Clean Tracking Links &amp; Safe Link Preview backed by {@link JsonConfigStore}.
 */
public final class CleanLinksConfig {

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.CleanTrackingLinksData, Keys.CleanTrackingLinks),
                    State::new)
            .copy(State::copy)
            .afterLoad(s -> {
                if (ConfigPreferences.isInitialized() && ConfigPreferences.contains(Keys.CleanTrackingLinks)) {
                    s.enabled = ConfigPreferences.getBoolean(Keys.CleanTrackingLinks);
                }
                return s;
            })
            .mirrorEnabled(s -> s.enabled)
            .build();

    public static final class State {
        public boolean enabled = false;
        public boolean cleanIncomingOpen = true;
        public boolean cleanOutgoingSend = true;
        public boolean cleanClipboardCopy = false;
        public boolean safeLinkPreview = true;

        public State copy() {
            State s = new State();
            s.enabled = this.enabled;
            s.cleanIncomingOpen = this.cleanIncomingOpen;
            s.cleanOutgoingSend = this.cleanOutgoingSend;
            s.cleanClipboardCopy = this.cleanClipboardCopy;
            s.safeLinkPreview = this.safeLinkPreview;
            return s;
        }

        public int activeFeatureCount() {
            int n = 0;
            if (cleanIncomingOpen) n++;
            if (cleanOutgoingSend) n++;
            if (cleanClipboardCopy) n++;
            if (safeLinkPreview) n++;
            return n;
        }
    }

    private CleanLinksConfig() {}

    public static boolean isEnabled() {
        return load().enabled;
    }

    public static State load() {
        return STORE.get();
    }

    public static void save(State state) {
        State norm = state != null ? state.copy() : new State();
        STORE.save(norm);
        if (ConfigManager.cleanTrackingLinks != null) {
            ConfigManager.cleanTrackingLinks.setEnable(norm.enabled);
        }
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static String serialize(State state) {
        return STORE.toJson(state);
    }

    public static State parse(String json) {
        State parsed = STORE.parseFromJson(json);
        return parsed != null ? parsed : new State();
    }

    public static String formatSummaryLabel(State state, String onLabel, String offLabel) {
        if (state == null || !state.enabled) return offLabel;
        int count = state.activeFeatureCount();
        if (count <= 0) return offLabel;
        return onLabel + " (" + count + "/4)";
    }
}
