package com.magiii.televipnext.features.privacy;

import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.language.Keys;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Configuration store for TeleVip Next's Privacy Shield &amp; Anti-Telemetry suite:
 * telemetry/call-debug blocking, screenshot suppression, draft/search/secret-chat isolation,
 * Mini App geolocation blocking, Camera privacy guards, Contact share/sync guards,
 * Emulator check bypass, Instant Passcode Lock, Receive-Only Mode, Power-Off Accounts,
 * and non-destructive Duress Passcode.
 */
public final class PrivacyShieldConfig {

    private static final String DURESS_SALT = "televipnext_duress:";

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
        // Wave 2 Privacy & Camera/Account Guards
        public boolean galleryCameraOnTap = false;
        public boolean hideGalleryCameraTile = false;
        public boolean cameraRearLensDefault = false;
        public boolean dontShareNumberByDefault = false;
        public boolean dontNotifyContactsOnJoin = false;
        public boolean bypassEmulatorCheck = false;
        public int pausedAccountMask = 0;
        public String duressPinHash = "";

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
            c.galleryCameraOnTap = this.galleryCameraOnTap;
            c.hideGalleryCameraTile = this.hideGalleryCameraTile;
            c.cameraRearLensDefault = this.cameraRearLensDefault;
            c.dontShareNumberByDefault = this.dontShareNumberByDefault;
            c.dontNotifyContactsOnJoin = this.dontNotifyContactsOnJoin;
            c.bypassEmulatorCheck = this.bypassEmulatorCheck;
            c.pausedAccountMask = this.pausedAccountMask & 0x0F;
            c.duressPinHash = this.duressPinHash != null ? this.duressPinHash : "";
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
            if (galleryCameraOnTap) n++;
            if (hideGalleryCameraTile) n++;
            if (cameraRearLensDefault) n++;
            if (dontShareNumberByDefault) n++;
            if (dontNotifyContactsOnJoin) n++;
            if (bypassEmulatorCheck) n++;
            if ((pausedAccountMask & 0x0F) != 0) n++;
            if (duressPinHash != null && !duressPinHash.isEmpty()) n++;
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

    public static boolean isAccountPaused(State s, int accountSlot) {
        if (s == null || !s.enabled || accountSlot < 0 || accountSlot > 3) return false;
        return (s.pausedAccountMask & (1 << accountSlot)) != 0;
    }

    public static void setAccountPaused(State s, int accountSlot, boolean paused) {
        if (s == null || accountSlot < 0 || accountSlot > 3) return;
        if (paused) {
            s.pausedAccountMask = (s.pausedAccountMask | (1 << accountSlot)) & 0x0F;
        } else {
            s.pausedAccountMask = (s.pausedAccountMask & ~(1 << accountSlot)) & 0x0F;
        }
    }

    public static String hashDuressPin(String rawPin) {
        if (rawPin == null) return "";
        String trimmed = rawPin.trim();
        if (trimmed.isEmpty()) return "";
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest((DURESS_SALT + trimmed).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b & 0xFF));
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    public static boolean matchesDuressPin(State s, String enteredPin) {
        if (s == null || !s.enabled || s.duressPinHash == null || s.duressPinHash.isEmpty()) {
            return false;
        }
        String candidate = hashDuressPin(enteredPin);
        if (candidate.isEmpty() || candidate.length() != s.duressPinHash.length()) return false;
        int diff = 0;
        for (int i = 0; i < candidate.length(); i++) {
            diff |= candidate.charAt(i) ^ s.duressPinHash.charAt(i);
        }
        return diff == 0;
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
        o.addProperty("galleryCameraOnTap", s.galleryCameraOnTap);
        o.addProperty("hideGalleryCameraTile", s.hideGalleryCameraTile);
        o.addProperty("cameraRearLensDefault", s.cameraRearLensDefault);
        o.addProperty("dontShareNumberByDefault", s.dontShareNumberByDefault);
        o.addProperty("dontNotifyContactsOnJoin", s.dontNotifyContactsOnJoin);
        o.addProperty("bypassEmulatorCheck", s.bypassEmulatorCheck);
        o.addProperty("pausedAccountMask", s.pausedAccountMask & 0x0F);
        o.addProperty("duressPinHash", s.duressPinHash != null ? s.duressPinHash : "");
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
        s.galleryCameraOnTap = JsonConfigStore.optBool(o, "galleryCameraOnTap", false);
        s.hideGalleryCameraTile = JsonConfigStore.optBool(o, "hideGalleryCameraTile", false);
        s.cameraRearLensDefault = JsonConfigStore.optBool(o, "cameraRearLensDefault", false);
        s.dontShareNumberByDefault = JsonConfigStore.optBool(o, "dontShareNumberByDefault", false);
        s.dontNotifyContactsOnJoin = JsonConfigStore.optBool(o, "dontNotifyContactsOnJoin", false);
        s.bypassEmulatorCheck = JsonConfigStore.optBool(o, "bypassEmulatorCheck", false);
        s.pausedAccountMask = JsonConfigStore.optInt(o, "pausedAccountMask", 0) & 0x0F;
        s.duressPinHash = JsonConfigStore.optString(o, "duressPinHash", "");
        return s;
    }

    public static String formatSummaryLabel(State s, String onLabel, String offLabel) {
        if (s == null || !s.enabled) return offLabel;
        int n = s.activeGuardCount();
        if (n <= 0) return offLabel;
        return onLabel + " (" + n + ")";
    }
}
