package com.magiii.televipnext.features.privacy;

import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Configuration store for TeleVip Next's Privacy Shield &amp; Anti-Telemetry suite:
 * telemetry/call-debug blocking, screenshot suppression, draft/search/secret-chat isolation,
 * Mini App geolocation blocking, Camera privacy guards, Contact share/sync guards,
 * Emulator check bypass, Instant Passcode Lock, Receive-Only Mode, Power-Off Accounts,
 * and non-destructive Duress Passcode.
 */
public final class PrivacyShieldConfig {

    private static final String DURESS_HASH_PREFIX = "pbkdf2$v1$";
    private static final int DURESS_PBKDF2_ITERATIONS = 100_000;
    private static final int DURESS_SALT_BYTES = 16;
    private static final int DURESS_HASH_BITS = 256;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public static final int GALLERY_CAMERA_DEFAULT = 0;
    public static final int GALLERY_CAMERA_ON_TAP = 1;
    public static final int GALLERY_CAMERA_HIDE = 2;

    public static int sanitizeGalleryCameraMode(int mode) {
        return (mode >= GALLERY_CAMERA_DEFAULT && mode <= GALLERY_CAMERA_HIDE)
                ? mode : GALLERY_CAMERA_DEFAULT;
    }

    public static final class State {
        public boolean enabled = false;
        public boolean disableAnalytics = true;
        public boolean disableCallDebugUpload = true;
        public boolean disableAppLogging = false;
        public boolean suppressScreenshotNotice = false;
        public boolean disableDraftLinkPreviews = false;
        public boolean keepDraftsLocal = false;
        public boolean localOnlySearch = false;
        public boolean disableIncomingSecretChats = false;
        public boolean blockMiniAppGeolocation = false;
        public boolean instantPasscodeLock = false;
        public boolean receiveOnlyMode = false;
        public int galleryCameraMode = GALLERY_CAMERA_DEFAULT;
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
            c.disableAppLogging = this.disableAppLogging;
            c.suppressScreenshotNotice = this.suppressScreenshotNotice;
            c.disableDraftLinkPreviews = this.disableDraftLinkPreviews;
            c.keepDraftsLocal = this.keepDraftsLocal;
            c.localOnlySearch = this.localOnlySearch;
            c.disableIncomingSecretChats = this.disableIncomingSecretChats;
            c.blockMiniAppGeolocation = this.blockMiniAppGeolocation;
            c.instantPasscodeLock = this.instantPasscodeLock;
            c.receiveOnlyMode = this.receiveOnlyMode;
            c.galleryCameraMode = sanitizeGalleryCameraMode(this.galleryCameraMode);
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
            if (disableAppLogging) n++;
            if (suppressScreenshotNotice) n++;
            if (disableDraftLinkPreviews) n++;
            if (keepDraftsLocal) n++;
            if (localOnlySearch) n++;
            if (disableIncomingSecretChats) n++;
            if (blockMiniAppGeolocation) n++;
            if (instantPasscodeLock) n++;
            if (receiveOnlyMode) n++;
            if (sanitizeGalleryCameraMode(galleryCameraMode) != GALLERY_CAMERA_DEFAULT) n++;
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
            .customSerializer(PrivacyShieldConfig::serialize)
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
            byte[] salt = new byte[DURESS_SALT_BYTES];
            SECURE_RANDOM.nextBytes(salt);
            byte[] derived = deriveDuressKey(trimmed, salt);
            Base64.Encoder enc = Base64.getEncoder().withoutPadding();
            return DURESS_HASH_PREFIX + enc.encodeToString(salt) + "$" + enc.encodeToString(derived);
        } catch (Throwable t) {
            return "";
        }
    }

    public static boolean matchesDuressPin(State s, String enteredPin) {
        if (s == null || !s.enabled || s.duressPinHash == null || s.duressPinHash.isEmpty() || enteredPin == null) {
            return false;
        }
        String trimmed = enteredPin.trim();
        if (trimmed.isEmpty()) return false;
        String stored = s.duressPinHash;
        if (!stored.startsWith(DURESS_HASH_PREFIX)) {
            return false;
        }
        String rest = stored.substring(DURESS_HASH_PREFIX.length());
        int sep = rest.indexOf('$');
        if (sep <= 0 || sep + 1 >= rest.length()) {
            return false;
        }
        try {
            Base64.Decoder dec = Base64.getDecoder();
            byte[] salt = dec.decode(rest.substring(0, sep));
            byte[] expected = dec.decode(rest.substring(sep + 1));
            byte[] actual = deriveDuressKey(trimmed, salt);
            return MessageDigest.isEqual(expected, actual);
        } catch (Throwable t) {
            return false;
        }
    }

    private static byte[] deriveDuressKey(String pin, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, DURESS_PBKDF2_ITERATIONS, DURESS_HASH_BITS);
        try {
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return skf.generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    public static String serialize(State s) {
        if (s == null) s = new State();
        JsonObject o = new JsonObject();
        o.addProperty("enabled", s.enabled);
        o.addProperty("disableAnalytics", s.disableAnalytics);
        o.addProperty("disableCallDebugUpload", s.disableCallDebugUpload);
        o.addProperty("disableAppLogging", s.disableAppLogging);
        o.addProperty("suppressScreenshotNotice", s.suppressScreenshotNotice);
        o.addProperty("disableDraftLinkPreviews", s.disableDraftLinkPreviews);
        o.addProperty("keepDraftsLocal", s.keepDraftsLocal);
        o.addProperty("localOnlySearch", s.localOnlySearch);
        o.addProperty("disableIncomingSecretChats", s.disableIncomingSecretChats);
        o.addProperty("blockMiniAppGeolocation", s.blockMiniAppGeolocation);
        o.addProperty("instantPasscodeLock", s.instantPasscodeLock);
        o.addProperty("receiveOnlyMode", s.receiveOnlyMode);
        o.addProperty("galleryCameraMode", sanitizeGalleryCameraMode(s.galleryCameraMode));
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
        s.disableAppLogging = JsonConfigStore.optBool(o, "disableAppLogging", false);
        s.suppressScreenshotNotice = JsonConfigStore.optBool(o, "suppressScreenshotNotice", false);
        s.disableDraftLinkPreviews = JsonConfigStore.optBool(o, "disableDraftLinkPreviews", false);
        s.keepDraftsLocal = JsonConfigStore.optBool(o, "keepDraftsLocal", false);
        s.localOnlySearch = JsonConfigStore.optBool(o, "localOnlySearch", false);
        s.disableIncomingSecretChats = JsonConfigStore.optBool(o, "disableIncomingSecretChats", false);
        s.blockMiniAppGeolocation = JsonConfigStore.optBool(o, "blockMiniAppGeolocation", false);
        s.instantPasscodeLock = JsonConfigStore.optBool(o, "instantPasscodeLock", false);
        s.receiveOnlyMode = JsonConfigStore.optBool(o, "receiveOnlyMode", false);
        if (o.has("galleryCameraMode")) {
            s.galleryCameraMode = sanitizeGalleryCameraMode(
                    JsonConfigStore.optInt(o, "galleryCameraMode", GALLERY_CAMERA_DEFAULT));
        } else if (JsonConfigStore.optBool(o, "hideGalleryCameraTile", false)) {
            s.galleryCameraMode = GALLERY_CAMERA_HIDE;
        } else if (JsonConfigStore.optBool(o, "galleryCameraOnTap", false)) {
            s.galleryCameraMode = GALLERY_CAMERA_ON_TAP;
        } else {
            s.galleryCameraMode = GALLERY_CAMERA_DEFAULT;
        }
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
