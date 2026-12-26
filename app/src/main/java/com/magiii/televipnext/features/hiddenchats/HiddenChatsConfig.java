package com.magiii.televipnext.features.hiddenchats;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.magiii.televipnext.core.utils.Utils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Device-local security configuration store for Hidden Chats Vault (FR-087).
 * <p>
 * Stored in its own private {@link SharedPreferences} file ({@code TeleVipNext_HiddenChats}) and
 * <b>strictly excluded</b> from {@code SettingsBackupCodec} so PIN hashes, salts, decoy credentials,
 * and hidden dialog IDs never leave the device in Settings backups.
 */
public final class HiddenChatsConfig {

    private static final String PREFS_NAME = "TeleVipNext_HiddenChats";
    private static final String KEY_STATE_JSON = "vault_state_json";

    public static final int MIN_PIN_LENGTH = 4;
    public static final int MAX_PIN_LENGTH = 8;
    public static final int PBKDF2_ITERATIONS = 100_000;
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;

    public static final int NOTIF_SUPPRESS = 0;
    public static final int NOTIF_MASKED = 1;
    public static final int NOTIF_NORMAL = 2;

    public static final int[] AUTO_LOCK_PRESETS = {0, 30, 60, 300};

    public static final int SECRET_TAP_MODE_PIN = 0;
    public static final int SECRET_TAP_MODE_DIRECT = 1;
    public static final int MIN_SECRET_TAP_COUNT = 2;
    public static final int MAX_SECRET_TAP_COUNT = 7;
    public static final int DEFAULT_SECRET_TAP_COUNT = 5;

    public static final int AUTH_INVALID = 0;
    public static final int AUTH_REAL = 1;
    public static final int AUTH_DECOY = 2;
    public static final int AUTH_LOCKED_OUT = 3;
    public static final long MAX_LOCKOUT_MS = 5 * 60_000L;

    private static final Gson GSON = new Gson();
    private static final SecureRandom RNG = new SecureRandom();

    private static final Object LOCK = new Object();
    private static volatile State cached;
    private static final ConcurrentHashMap<Integer, Set<Long>> FAST_HIDDEN_SETS = new ConcurrentHashMap<>();

    public static final class WifiRule {
        public String ssid = "";
        public String bssid = "";

        public WifiRule() {}

        public WifiRule(String ssid, String bssid) {
            this.ssid = safe(ssid);
            this.bssid = safe(bssid);
        }

        public WifiRule copy() {
            return new WifiRule(this.ssid, this.bssid);
        }
    }

    public static final class State {
        public boolean enabled = false;
        public String pinHash = "";
        public String pinSalt = "";
        public String decoyPinHash = "";
        public String decoyPinSalt = "";

        public boolean biometricEnabled = true;
        public int notificationMode = NOTIF_SUPPRESS;
        public int autoLockSeconds = 0;
        public boolean triggerSearchLongPress = true;
        public boolean triggerTitleLongPress = true;
        public boolean triggerSecretTapEnabled = false;
        public int triggerSecretTapCount = DEFAULT_SECRET_TAP_COUNT;
        public int triggerSecretTapMode = SECRET_TAP_MODE_PIN;
        public boolean hideOnTitleDoubleTap = false;
        public boolean stealthHideSettingsEntry = false;
        public boolean flagSecureEnabled = true;

        public boolean wifiRulesEnabled = false;
        public boolean wifiWhitelistKeepOnScreenOff = true;
        public boolean wifiWhitelistKeepOnBackground = true;
        public boolean wifiWhitelistLockOnDisconnect = true;
        public boolean wifiMatchBssid = false;
        public List<WifiRule> wifiWhitelist = new ArrayList<>();
        public List<WifiRule> wifiBlacklist = new ArrayList<>();

        public int failedAttempts = 0;
        public long lockoutUntilMs = 0L;

        // account -> list of hidden dialog IDs
        public Map<String, List<Long>> hiddenDialogs = new LinkedHashMap<>();

        public State copy() {
            State s = new State();
            s.enabled = this.enabled;
            s.pinHash = safe(this.pinHash);
            s.pinSalt = safe(this.pinSalt);
            s.decoyPinHash = safe(this.decoyPinHash);
            s.decoyPinSalt = safe(this.decoyPinSalt);
            s.biometricEnabled = this.biometricEnabled;
            s.notificationMode = this.notificationMode;
            s.autoLockSeconds = this.autoLockSeconds;
            s.triggerSearchLongPress = this.triggerSearchLongPress;
            s.triggerTitleLongPress = this.triggerTitleLongPress;
            s.triggerSecretTapEnabled = this.triggerSecretTapEnabled;
            s.triggerSecretTapCount = this.triggerSecretTapCount;
            s.triggerSecretTapMode = this.triggerSecretTapMode;
            s.hideOnTitleDoubleTap = this.hideOnTitleDoubleTap;
            s.stealthHideSettingsEntry = this.stealthHideSettingsEntry;
            s.flagSecureEnabled = this.flagSecureEnabled;
            s.wifiRulesEnabled = this.wifiRulesEnabled;
            s.wifiWhitelistKeepOnScreenOff = this.wifiWhitelistKeepOnScreenOff;
            s.wifiWhitelistKeepOnBackground = this.wifiWhitelistKeepOnBackground;
            s.wifiWhitelistLockOnDisconnect = this.wifiWhitelistLockOnDisconnect;
            s.wifiMatchBssid = this.wifiMatchBssid;
            s.wifiWhitelist = copyWifiRules(this.wifiWhitelist);
            s.wifiBlacklist = copyWifiRules(this.wifiBlacklist);
            s.failedAttempts = this.failedAttempts;
            s.lockoutUntilMs = this.lockoutUntilMs;
            s.hiddenDialogs = new LinkedHashMap<>();
            if (this.hiddenDialogs != null) {
                for (Map.Entry<String, List<Long>> e : this.hiddenDialogs.entrySet()) {
                    if (e.getKey() != null && e.getValue() != null) {
                        s.hiddenDialogs.put(e.getKey(), new ArrayList<>(e.getValue()));
                    }
                }
            }
            return s;
        }

        private static List<WifiRule> copyWifiRules(List<WifiRule> src) {
            List<WifiRule> out = new ArrayList<>();
            if (src != null) {
                for (WifiRule r : src) {
                    if (r != null) {
                        out.add(r.copy());
                    }
                }
            }
            return out;
        }

        public boolean hasPinConfigured() {
            return !safe(pinHash).isEmpty() && !safe(pinSalt).isEmpty();
        }

        public boolean hasDecoyConfigured() {
            return !safe(decoyPinHash).isEmpty() && !safe(decoyPinSalt).isEmpty();
        }
    }

    private HiddenChatsConfig() {}

    public static State load() {
        return load(null);
    }

    public static State load(Context ctx) {
        State c = cached;
        if (c != null) return c;
        Context useCtx = resolveContext(ctx);
        if (useCtx == null) {
            return new State();
        }
        synchronized (LOCK) {
            c = cached;
            if (c != null) return c;
            SharedPreferences sp;
            try {
                sp = useCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            } catch (Throwable ignored) {
                return new State();
            }
            if (sp == null) {
                return new State();
            }
            State parsed = new State();
            try {
                String raw = sp.getString(KEY_STATE_JSON, null);
                if (raw != null && !raw.trim().isEmpty()) {
                    State fromJson = GSON.fromJson(raw, State.class);
                    if (fromJson != null) {
                        parsed = normalize(fromJson);
                    }
                }
            } catch (Throwable ignored) {}
            cached = parsed;
            rebuildFastSets(parsed);
            return parsed;
        }
    }

    public static void save(State state) {
        save(null, state);
    }

    public static void save(Context ctx, State state) {
        State norm = normalize(state);
        synchronized (LOCK) {
            cached = norm;
            rebuildFastSets(norm);
        }
        Context useCtx = resolveContext(ctx);
        if (useCtx != null) {
            try {
                SharedPreferences sp = useCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                if (sp != null) {
                    sp.edit().putString(KEY_STATE_JSON, GSON.toJson(norm)).apply();
                }
            } catch (Throwable ignored) {}
        }
    }

    public static boolean isEnabled() {
        return isEnabled(null);
    }

    public static boolean isEnabled(Context ctx) {
        State st = load(ctx);
        return st.enabled && st.hasPinConfigured();
    }

    static void invalidateCacheForTest() {
        synchronized (LOCK) {
            cached = null;
            FAST_HIDDEN_SETS.clear();
        }
    }

    public static boolean isStealthHiddenInSettings() {
        State st = load();
        return st.enabled && st.hasPinConfigured() && st.stealthHideSettingsEntry;
    }

    /**
     * Lock-free O(1) check used on hot UI paths ({@code DialogsActivity#getDialogsArray},
     * {@code NotificationsController}, Search/Share adapters).
     */
    public static boolean isHidden(int account, long dialogId) {
        if (dialogId == 0L || !isEnabled()) return false;
        Set<Long> set = FAST_HIDDEN_SETS.get(account);
        return set != null && set.contains(dialogId);
    }

    public static boolean hasAnyHiddenInAccount(int account) {
        if (!isEnabled()) return false;
        Set<Long> set = FAST_HIDDEN_SETS.get(account);
        return set != null && !set.isEmpty();
    }

    public static Set<Long> getHiddenSet(int account) {
        load();
        Set<Long> set = FAST_HIDDEN_SETS.get(account);
        return set != null ? Collections.unmodifiableSet(set) : Collections.emptySet();
    }

    public static void setDialogHidden(int account, long dialogId, boolean hidden) {
        if (dialogId == 0L) return;
        State st = load().copy();
        String key = String.valueOf(account);
        List<Long> list = st.hiddenDialogs.computeIfAbsent(key, k -> new ArrayList<>());
        if (hidden) {
            if (!list.contains(dialogId)) {
                list.add(dialogId);
            }
        } else {
            list.remove(dialogId);
        }
        save(st);
    }

    public static void setDialogsHiddenBatch(int account, List<Long> dialogIds, boolean hidden) {
        if (dialogIds == null || dialogIds.isEmpty()) return;
        State st = load().copy();
        String key = String.valueOf(account);
        List<Long> list = st.hiddenDialogs.computeIfAbsent(key, k -> new ArrayList<>());
        for (Long did : dialogIds) {
            if (did == null || did == 0L) continue;
            if (hidden) {
                if (!list.contains(did)) list.add(did);
            } else {
                list.remove(did);
            }
        }
        save(st);
    }

    // -------------------------------------------------------------------------
    // Cryptographic PIN hashing & lockout logic (pure Java)
    // -------------------------------------------------------------------------

    public static boolean isValidPinFormat(String pin) {
        if (pin == null) return false;
        int len = pin.length();
        if (len < MIN_PIN_LENGTH || len > MAX_PIN_LENGTH) return false;
        for (int i = 0; i < len; i++) {
            char c = pin.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    public static String[] hashPin(String pin) {
        byte[] salt = new byte[SALT_BYTES];
        RNG.nextBytes(salt);
        byte[] derived = deriveKey(pin, salt);
        return new String[]{
                Base64.getEncoder().encodeToString(derived),
                Base64.getEncoder().encodeToString(salt)
        };
    }

    public static boolean verifyPinHash(String pin, String expectedHashB64, String saltB64) {
        if (pin == null || expectedHashB64 == null || saltB64 == null
                || expectedHashB64.isEmpty() || saltB64.isEmpty()) {
            return false;
        }
        try {
            byte[] salt = Base64.getDecoder().decode(saltB64);
            byte[] expected = Base64.getDecoder().decode(expectedHashB64);
            byte[] actual = deriveKey(pin, salt);
            return MessageDigest.isEqual(expected, actual);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static byte[] deriveKey(String pin, byte[] salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS);
            try {
                SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
                return skf.generateSecret(spec).getEncoded();
            } finally {
                spec.clearPassword();
            }
        } catch (Throwable fallback) {
            try {
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                byte[] cur = pin.getBytes(StandardCharsets.UTF_8);
                for (int i = 0; i < 10_000; i++) {
                    md.reset();
                    md.update(salt);
                    md.update(cur);
                    cur = md.digest();
                }
                return cur;
            } catch (Throwable t) {
                throw new IllegalStateException(t);
            }
        }
    }

    public static long getRemainingLockoutMs(State st, long nowMs) {
        if (st == null) return 0L;
        return Math.min(MAX_LOCKOUT_MS, Math.max(0L, st.lockoutUntilMs - nowMs));
    }

    /**
     * Evaluates {@code candidatePin} against {@code st}, updating brute-force lockout counters on
     * failure and clearing them on success. Pure-Java testable by passing {@code nowMs}.
     */
    public static int evaluatePinAttempt(State st, String candidatePin, long nowMs, boolean allowDecoy) {
        if (st == null || !st.hasPinConfigured()) return AUTH_INVALID;
        if (st.lockoutUntilMs > nowMs) {
            return AUTH_LOCKED_OUT;
        }
        if (verifyPinHash(candidatePin, st.pinHash, st.pinSalt)) {
            st.failedAttempts = 0;
            st.lockoutUntilMs = 0L;
            return AUTH_REAL;
        }
        if (allowDecoy && st.hasDecoyConfigured()
                && verifyPinHash(candidatePin, st.decoyPinHash, st.decoyPinSalt)) {
            st.failedAttempts = 0;
            st.lockoutUntilMs = 0L;
            return AUTH_DECOY;
        }
        st.failedAttempts++;
        long penaltyMs = computeLockoutPenaltyMs(st.failedAttempts);
        if (penaltyMs > 0L) {
            st.lockoutUntilMs = nowMs + penaltyMs;
        }
        return AUTH_INVALID;
    }

    public static long computeLockoutPenaltyMs(int failedAttempts) {
        if (failedAttempts >= 10) return 5 * 60_000L;
        if (failedAttempts >= 8) return 2 * 60_000L;
        if (failedAttempts >= 5) return 30_000L;
        return 0L;
    }

    public static State normalize(State raw) {
        State out = raw != null ? raw.copy() : new State();
        if (out.notificationMode < NOTIF_SUPPRESS || out.notificationMode > NOTIF_NORMAL) {
            out.notificationMode = NOTIF_SUPPRESS;
        }
        if (out.autoLockSeconds < 0) out.autoLockSeconds = 0;
        if (out.autoLockSeconds > 3600) out.autoLockSeconds = 3600;
        if (out.triggerSecretTapCount < MIN_SECRET_TAP_COUNT) {
            out.triggerSecretTapCount = MIN_SECRET_TAP_COUNT;
        } else if (out.triggerSecretTapCount > MAX_SECRET_TAP_COUNT) {
            out.triggerSecretTapCount = MAX_SECRET_TAP_COUNT;
        }
        if (out.triggerSecretTapMode != SECRET_TAP_MODE_PIN
                && out.triggerSecretTapMode != SECRET_TAP_MODE_DIRECT) {
            out.triggerSecretTapMode = SECRET_TAP_MODE_PIN;
        }
        out.wifiWhitelist = HiddenChatsWifiMonitor.normalizeRuleList(out.wifiWhitelist);
        out.wifiBlacklist = HiddenChatsWifiMonitor.normalizeRuleList(out.wifiBlacklist);
        if (out.failedAttempts < 0) out.failedAttempts = 0;
        if (out.lockoutUntilMs < 0L) out.lockoutUntilMs = 0L;
        return out;
    }

    private static void rebuildFastSets(State st) {
        FAST_HIDDEN_SETS.clear();
        if (st == null || st.hiddenDialogs == null) return;
        for (Map.Entry<String, List<Long>> e : st.hiddenDialogs.entrySet()) {
            try {
                int acc = Integer.parseInt(e.getKey());
                Set<Long> set = Collections.newSetFromMap(new ConcurrentHashMap<>());
                if (e.getValue() != null) {
                    for (Long id : e.getValue()) {
                        if (id != null && id != 0L) set.add(id);
                    }
                }
                FAST_HIDDEN_SETS.put(acc, set);
            } catch (Throwable ignored) {}
        }
    }

    private static Context resolveContext(Context ctx) {
        if (ctx != null) {
            Context app = ctx.getApplicationContext();
            return app != null ? app : ctx;
        }
        try {
            Context act = Utils.getCurrentActivity();
            if (act != null) {
                Context app = act.getApplicationContext();
                return app != null ? app : act;
            }
        } catch (Throwable ignored) {}
        try {
            return com.magiii.televipnext.core.utils.HostApplicationContext.getApplicationContext();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String safe(String s) {
        return s != null ? s : "";
    }

    public static String formatSummaryLabel(State state, String offLabel, String lockedLabel) {
        if (state == null || !state.enabled || !state.hasPinConfigured()) return offLabel;
        return lockedLabel;
    }
}
