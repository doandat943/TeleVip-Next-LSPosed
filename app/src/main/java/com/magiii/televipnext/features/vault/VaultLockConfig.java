package com.magiii.televipnext.features.vault;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.core.utils.Utils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Isolated configuration and PBKDF2-HMAC-SHA256 PIN verification for optional Vault Lock.
 * <p>
 * Persisted strictly in private {@link SharedPreferences} ({@link #PREFS_NAME}) and intentionally
 * excluded from {@code SettingsBackupCodec} and Vault backups so device lock credentials never
 * leak into exported backup artifacts.
 */
public final class VaultLockConfig {

    public static final String PREFS_NAME = "TeleVipNext_VaultLock";
    private static final String KEY_STATE = "state_json";

    public static final int MIN_PIN_LENGTH = 4;
    public static final int MAX_PIN_LENGTH = 8;
    public static final int PBKDF2_ITERATIONS = 100_000;
    private static final int KEY_BITS = 256;
    private static final int SALT_BYTES = 16;

    public static final int[] AUTO_LOCK_PRESETS = {0, 30, 60, 300};

    public static final int AUTH_INVALID = 0;
    public static final int AUTH_OK = 1;
    public static final int AUTH_LOCKED_OUT = 2;
    public static final long MAX_LOCKOUT_MS = 5 * 60_000L;

    private static final Gson GSON = new Gson();
    private static final Object LOCK = new Object();
    private static final SecureRandom RNG = new SecureRandom();
    private static volatile State cachedState = null;

    public static final class State {
        public boolean enabled = false;
        public String pinHash = "";
        public String pinSalt = "";
        public boolean biometricEnabled = false;
        public boolean flagSecureEnabled = true;
        public int autoLockSeconds = 0;
        public int failedAttempts = 0;
        public long lockoutUntilMs = 0L;

        public State copy() {
            State s = new State();
            s.enabled = this.enabled;
            s.pinHash = safe(this.pinHash);
            s.pinSalt = safe(this.pinSalt);
            s.biometricEnabled = this.biometricEnabled;
            s.flagSecureEnabled = this.flagSecureEnabled;
            s.autoLockSeconds = this.autoLockSeconds;
            s.failedAttempts = this.failedAttempts;
            s.lockoutUntilMs = this.lockoutUntilMs;
            return s;
        }

        public boolean hasPinConfigured() {
            return !safe(pinHash).isEmpty() && !safe(pinSalt).isEmpty();
        }
    }

    private VaultLockConfig() {}

    public static State load() {
        return load(null);
    }

    public static State load(Context ctx) {
        State cur = cachedState;
        if (cur != null) return cur;
        Context appCtx = resolveContext(ctx);
        if (appCtx == null) {
            return new State();
        }
        synchronized (LOCK) {
            cur = cachedState;
            if (cur != null) return cur;
            SharedPreferences sp;
            try {
                sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            } catch (Throwable t) {
                Logger.e(t);
                return new State();
            }
            if (sp == null) {
                return new State();
            }
            State loaded = new State();
            try {
                String raw = sp.getString(KEY_STATE, null);
                if (raw != null && !raw.trim().isEmpty()) {
                    State parsed = GSON.fromJson(raw, State.class);
                    if (parsed != null) loaded = parsed;
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
            State norm = normalize(loaded);
            cachedState = norm;
            return norm;
        }
    }

    public static void save(State state) {
        save(null, state);
    }

    public static void save(Context ctx, State state) {
        State norm = normalize(state);
        synchronized (LOCK) {
            cachedState = norm;
        }
        try {
            Context appCtx = resolveContext(ctx);
            if (appCtx != null) {
                SharedPreferences sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                sp.edit().putString(KEY_STATE, GSON.toJson(norm)).apply();
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static boolean isEnabled() {
        return isEnabled(null);
    }

    public static boolean isEnabled(Context ctx) {
        State st = load(ctx);
        return st.enabled && st.hasPinConfigured();
    }

    public static void invalidateCache() {
        synchronized (LOCK) {
            cachedState = null;
        }
    }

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

    /**
     * Generates a random 16-byte salt and derives a 256-bit PBKDF2-HMAC-SHA256 PIN digest.
     *
     * @return {@code [base64Hash, base64Salt]}
     */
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
     * Evaluates {@code candidatePin} against {@code st}, enforcing exponential brute-force lockouts
     * on repeated failures and resetting failure counters upon valid authentication.
     */
    public static int evaluatePinAttempt(State st, String candidatePin, long nowMs) {
        if (st == null || !st.hasPinConfigured()) return AUTH_INVALID;
        if (st.lockoutUntilMs > nowMs) {
            return AUTH_LOCKED_OUT;
        }
        if (verifyPinHash(candidatePin, st.pinHash, st.pinSalt)) {
            st.failedAttempts = 0;
            st.lockoutUntilMs = 0L;
            return AUTH_OK;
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
        if (out.autoLockSeconds < 0) out.autoLockSeconds = 0;
        if (out.autoLockSeconds > 3600) out.autoLockSeconds = 3600;
        if (out.failedAttempts < 0) out.failedAttempts = 0;
        if (out.lockoutUntilMs < 0L) out.lockoutUntilMs = 0L;
        return out;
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
            return HostApplicationContext.getApplicationContext();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String safe(String s) {
        return s != null ? s : "";
    }
}
