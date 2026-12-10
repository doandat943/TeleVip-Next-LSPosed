package com.magiii.televipnext.features.privacy;

import com.google.gson.Gson;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.language.Keys;

/**
 * Pure-Java configuration store for Clean Tracking Links &amp; Safe Link Preview.
 */
public final class CleanLinksConfig {

    private static final Gson GSON = new Gson();
    private static volatile State cached;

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
        State c = cached;
        if (c != null) return c;
        State parsed = new State();
        if (ConfigPreferences.isInitialized()) {
            String raw = ConfigPreferences.getString(Keys.CleanTrackingLinksData);
            if (raw != null && !raw.trim().isEmpty()) {
                try {
                    State fromJson = GSON.fromJson(raw, State.class);
                    if (fromJson != null) {
                        parsed = fromJson.copy();
                    }
                } catch (Throwable ignored) {}
            }
            parsed.enabled = ConfigPreferences.getBoolean(Keys.CleanTrackingLinks);
        }
        cached = parsed;
        return parsed;
    }

    public static void save(State state) {
        State norm = state != null ? state.copy() : new State();
        cached = norm;
        if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putBoolean(Keys.CleanTrackingLinks, norm.enabled);
            ConfigPreferences.putString(Keys.CleanTrackingLinksData, GSON.toJson(norm));
        }
        if (ConfigManager.cleanTrackingLinks != null) {
            ConfigManager.cleanTrackingLinks.setEnable(norm.enabled);
        }
    }

    public static void invalidateCache() {
        cached = null;
    }

    public static String serialize(State state) {
        return GSON.toJson(state != null ? state.copy() : new State());
    }

    public static State parse(String json) {
        if (json == null || json.trim().isEmpty()) return new State();
        try {
            State s = GSON.fromJson(json, State.class);
            return s != null ? s.copy() : new State();
        } catch (Throwable ignored) {
            return new State();
        }
    }

    public static String formatSummaryLabel(State state, String onLabel, String offLabel) {
        if (state == null || !state.enabled) return offLabel;
        int count = state.activeFeatureCount();
        if (count <= 0) return offLabel;
        return onLabel + " (" + count + "/4)";
    }
}
