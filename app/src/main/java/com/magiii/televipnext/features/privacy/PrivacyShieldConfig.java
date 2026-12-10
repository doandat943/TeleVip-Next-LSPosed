package com.magiii.televipnext.features.privacy;

import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.language.Keys;

/**
 * Configuration store for TeleVip Next's Privacy Shield &amp; Anti-Telemetry suite:
 * blocks Telegram analytics/usage reports, call debug uploads, screenshot notifications,
 * draft link previews, cloud draft sync, server-side global searches, incoming secret chat
 * requests, Mini App geolocation, and provides Instant Passcode Lock and Receive-Only Mode.
 */
public final class PrivacyShieldConfig {

    public static final class State {
        public boolean enabled = false;
        public boolean disableAnalytics = true;
        public boolean disableCallDebugUpload = true;
        public boolean suppressScreenshotNotice = false;
        public boolean disableDraftLinkPreviews = false;
        public boolean keepDraftsLocal = false;
        public boolean localOnlySearch = false;
        public boolean disableIncomingSecretChats = false;
        public boolean blockMiniAppGeolocation = false;
        public boolean instantPasscodeLock = false;
        public boolean receiveOnlyMode = false;

        public State copy() {
            State c = new State();
            c.enabled = this.enabled;
            c.disableAnalytics = this.disableAnalytics;
            c.disableCallDebugUpload = this.disableCallDebugUpload;
            c.suppressScreenshotNotice = this.suppressScreenshotNotice;
            c.disableDraftLinkPreviews = this.disableDraftLinkPreviews;
            c.keepDraftsLocal = this.keepDraftsLocal;
            c.localOnlySearch = this.localOnlySearch;
            c.disableIncomingSecretChats = this.disableIncomingSecretChats;
            c.blockMiniAppGeolocation = this.blockMiniAppGeolocation;
            c.instantPasscodeLock = this.instantPasscodeLock;
            c.receiveOnlyMode = this.receiveOnlyMode;
            return c;
        }

        public int activeGuardCount() {
            int n = 0;
            if (disableAnalytics) n++;
            if (disableCallDebugUpload) n++;
            if (suppressScreenshotNotice) n++;
            if (disableDraftLinkPreviews) n++;
            if (keepDraftsLocal) n++;
            if (localOnlySearch) n++;
            if (disableIncomingSecretChats) n++;
            if (blockMiniAppGeolocation) n++;
            if (instantPasscodeLock) n++;
            if (receiveOnlyMode) n++;
            return n;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.PrivacyShieldData, Keys.PrivacyShield),
                    State::new)
            .copy(State::copy)
            .customParser(PrivacyShieldConfig::deserialize)
            .mirrorEnabled(s -> s.enabled)
            .build();

    private PrivacyShieldConfig() {}

    public static State load() {
        return STORE.get();
    }

    public static State loadCopy() {
        return STORE.getCopy();
    }

    public static void save(State state) {
        State norm = state != null ? state.copy() : new State();
        STORE.save(norm);
        if (ConfigManager.privacyShield != null) {
            ConfigManager.privacyShield.setEnable(norm.enabled);
        }
    }

    public static boolean isEnabled() {
        return load().enabled;
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static String serialize(State s) {
        if (s == null) s = new State();
        JsonObject o = new JsonObject();
        o.addProperty("enabled", s.enabled);
        o.addProperty("disableAnalytics", s.disableAnalytics);
        o.addProperty("disableCallDebugUpload", s.disableCallDebugUpload);
        o.addProperty("suppressScreenshotNotice", s.suppressScreenshotNotice);
        o.addProperty("disableDraftLinkPreviews", s.disableDraftLinkPreviews);
        o.addProperty("keepDraftsLocal", s.keepDraftsLocal);
        o.addProperty("localOnlySearch", s.localOnlySearch);
        o.addProperty("disableIncomingSecretChats", s.disableIncomingSecretChats);
        o.addProperty("blockMiniAppGeolocation", s.blockMiniAppGeolocation);
        o.addProperty("instantPasscodeLock", s.instantPasscodeLock);
        o.addProperty("receiveOnlyMode", s.receiveOnlyMode);
        return o.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject o = JsonConfigStore.parseObject(json);
        if (o == null) return s;
        s.enabled = JsonConfigStore.optBool(o, "enabled", false);
        s.disableAnalytics = JsonConfigStore.optBool(o, "disableAnalytics", true);
        s.disableCallDebugUpload = JsonConfigStore.optBool(o, "disableCallDebugUpload", true);
        s.suppressScreenshotNotice = JsonConfigStore.optBool(o, "suppressScreenshotNotice", false);
        s.disableDraftLinkPreviews = JsonConfigStore.optBool(o, "disableDraftLinkPreviews", false);
        s.keepDraftsLocal = JsonConfigStore.optBool(o, "keepDraftsLocal", false);
        s.localOnlySearch = JsonConfigStore.optBool(o, "localOnlySearch", false);
        s.disableIncomingSecretChats = JsonConfigStore.optBool(o, "disableIncomingSecretChats", false);
        s.blockMiniAppGeolocation = JsonConfigStore.optBool(o, "blockMiniAppGeolocation", false);
        s.instantPasscodeLock = JsonConfigStore.optBool(o, "instantPasscodeLock", false);
        s.receiveOnlyMode = JsonConfigStore.optBool(o, "receiveOnlyMode", false);
        return s;
    }

    public static String formatSummaryLabel(State s, String onLabel, String offLabel) {
        if (s == null || !s.enabled) return offLabel;
        int n = s.activeGuardCount();
        if (n <= 0) return offLabel;
        return onLabel + " (" + n + "/10)";
    }
}
