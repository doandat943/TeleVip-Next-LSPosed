package com.magiii.televipnext.features.vault;

import com.magiii.televipnext.core.config.SettingsBackupCodec;
import com.magiii.televipnext.core.i18n.Keys;

import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class VaultLockConfigTest {

    @Before
    public void setUp() {
        VaultLockConfig.invalidateCache();
        VaultLockSession.resetForTests();
    }

    @Test
    public void pinFormatValidationAccepts4To8DigitsOnly() {
        assertFalse(VaultLockConfig.isValidPinFormat(null));
        assertFalse(VaultLockConfig.isValidPinFormat(""));
        assertFalse(VaultLockConfig.isValidPinFormat("123"));
        assertFalse(VaultLockConfig.isValidPinFormat("123456789"));
        assertFalse(VaultLockConfig.isValidPinFormat("12a4"));
        assertFalse(VaultLockConfig.isValidPinFormat("12 4"));

        assertTrue(VaultLockConfig.isValidPinFormat("1234"));
        assertTrue(VaultLockConfig.isValidPinFormat("0000"));
        assertTrue(VaultLockConfig.isValidPinFormat("123456"));
        assertTrue(VaultLockConfig.isValidPinFormat("12345678"));
    }

    @Test
    public void pinHashingGeneratesUniqueSaltsAndVerifiesCorrectly() {
        String[] h1 = VaultLockConfig.hashPin("2468");
        String[] h2 = VaultLockConfig.hashPin("2468");
        assertNotEquals(h1[0], h2[0]);
        assertNotEquals(h1[1], h2[1]);

        assertTrue(VaultLockConfig.verifyPinHash("2468", h1[0], h1[1]));
        assertTrue(VaultLockConfig.verifyPinHash("2468", h2[0], h2[1]));
        assertFalse(VaultLockConfig.verifyPinHash("2469", h1[0], h1[1]));
        assertFalse(VaultLockConfig.verifyPinHash("2468", "", h1[1]));
        assertFalse(VaultLockConfig.verifyPinHash(null, h1[0], h1[1]));
    }

    @Test
    public void evaluatePinAttemptEnforcesLockoutScheduleAndResetsOnSuccess() {
        VaultLockConfig.State st = new VaultLockConfig.State();
        String[] hashed = VaultLockConfig.hashPin("4321");
        st.enabled = true;
        st.pinHash = hashed[0];
        st.pinSalt = hashed[1];

        long now = 1_000_000L;
        for (int i = 0; i < 4; i++) {
            assertEquals(VaultLockConfig.AUTH_INVALID, VaultLockConfig.evaluatePinAttempt(st, "0000", now));
            assertEquals(0L, VaultLockConfig.getRemainingLockoutMs(st, now));
        }
        // 5th failure triggers 30s lockout
        assertEquals(VaultLockConfig.AUTH_INVALID, VaultLockConfig.evaluatePinAttempt(st, "0000", now));
        assertEquals(30_000L, VaultLockConfig.getRemainingLockoutMs(st, now));
        assertEquals(VaultLockConfig.AUTH_LOCKED_OUT, VaultLockConfig.evaluatePinAttempt(st, "4321", now + 10_000L));

        // Advance past 30s for 6th & 7th failures, reach 8th failure -> 120s
        now += 31_000L;
        assertEquals(VaultLockConfig.AUTH_INVALID, VaultLockConfig.evaluatePinAttempt(st, "0000", now)); // 6
        assertEquals(30_000L, VaultLockConfig.getRemainingLockoutMs(st, now));
        now += 31_000L;
        assertEquals(VaultLockConfig.AUTH_INVALID, VaultLockConfig.evaluatePinAttempt(st, "0000", now)); // 7
        assertEquals(30_000L, VaultLockConfig.getRemainingLockoutMs(st, now));
        now += 31_000L;
        assertEquals(VaultLockConfig.AUTH_INVALID, VaultLockConfig.evaluatePinAttempt(st, "0000", now)); // 8
        assertEquals(120_000L, VaultLockConfig.getRemainingLockoutMs(st, now));

        // Advance past 120s for 9th failure, reach 10th failure -> 300s (max)
        now += 121_000L;
        assertEquals(VaultLockConfig.AUTH_INVALID, VaultLockConfig.evaluatePinAttempt(st, "0000", now)); // 9
        assertEquals(120_000L, VaultLockConfig.getRemainingLockoutMs(st, now));
        now += 121_000L;
        assertEquals(VaultLockConfig.AUTH_INVALID, VaultLockConfig.evaluatePinAttempt(st, "0000", now)); // 10
        assertEquals(300_000L, VaultLockConfig.getRemainingLockoutMs(st, now));

        // Advance past 300s and authenticate with correct PIN -> resets counters
        now += 301_000L;
        assertEquals(VaultLockConfig.AUTH_OK, VaultLockConfig.evaluatePinAttempt(st, "4321", now));
        assertEquals(0, st.failedAttempts);
        assertEquals(0L, st.lockoutUntilMs);
    }

    @Test
    public void vaultLockSessionEnforcesImmediateAndTimedAutoLock() {
        VaultLockConfig.State disabled = new VaultLockConfig.State();
        assertTrue(VaultLockSession.isUnlocked(disabled, 1000L));

        VaultLockConfig.State immediate = new VaultLockConfig.State();
        String[] h = VaultLockConfig.hashPin("5678");
        immediate.enabled = true;
        immediate.pinHash = h[0];
        immediate.pinSalt = h[1];
        immediate.autoLockSeconds = 0;

        assertFalse(VaultLockSession.isUnlocked(immediate, 1000L));
        VaultLockSession.markUnlocked();
        assertTrue(VaultLockSession.isUnlocked(immediate, 1000L));
        VaultLockSession.onVaultOpened();
        assertTrue(VaultLockSession.isUnlocked(immediate, 2000L));
        VaultLockSession.onVaultClosed(2000L, 0);
        assertFalse(VaultLockSession.isUnlocked(immediate, 2001L));

        VaultLockConfig.State timed = immediate.copy();
        timed.autoLockSeconds = 30;
        VaultLockSession.markUnlocked();
        VaultLockSession.onVaultOpened();
        VaultLockSession.onVaultClosed(10_000L, 30);
        assertTrue(VaultLockSession.isUnlocked(timed, 25_000L));
        assertTrue(VaultLockSession.isUnlocked(timed, 40_000L));
        assertFalse(VaultLockSession.isUnlocked(timed, 40_001L));

        // Stray close with nothing open must not lock or refresh grace
        VaultLockSession.markUnlocked(50_000L);
        VaultLockSession.onVaultClosed(51_000L, 0);
        assertTrue(VaultLockSession.isUnlocked(timed, 52_000L));
        // Unlock that never opens a sheet expires after the pending window
        assertFalse(VaultLockSession.isUnlocked(timed, 50_000L + 61_000L));

        VaultLockSession.markUnlocked();
        VaultLockSession.lockNow();
        assertFalse(VaultLockSession.isUnlocked(timed, 41_000L));
    }

    @Test
    public void settingsBackupCodecNeverExportsVaultLockCredentials() {
        Map<String, Object> snapshot = new HashMap<>();
        snapshot.put(VaultLockConfig.PREFS_NAME, "{\"enabled\":true,\"pinHash\":\"secret\"}");
        snapshot.put(Keys.VaultLockToggle, true);
        snapshot.put("state_json", "{\"pinHash\":\"abc\",\"pinSalt\":\"def\"}");
        snapshot.put("pinHash", "abc");
        snapshot.put("pinSalt", "def");
        snapshot.put(Keys.HideSeenPrivateChat, true);

        SettingsBackupCodec.ExportOutcome outcome = SettingsBackupCodec.exportToJson(snapshot, "2.0", true);
        assertTrue(outcome.json.contains(Keys.HideSeenPrivateChat));
        assertFalse(outcome.json.contains(VaultLockConfig.PREFS_NAME));
        assertFalse(outcome.json.contains(Keys.VaultLockToggle));
        assertFalse(outcome.json.contains("state_json"));
        assertFalse(outcome.json.contains("pinHash"));
        assertFalse(outcome.json.contains("pinSalt"));
    }

    private static final class InMemoryPrefs implements android.content.SharedPreferences {
        private final Map<String, Object> data = new HashMap<>();

        @Override public Map<String, ?> getAll() { return new HashMap<>(data); }
        @Override public String getString(String key, String defValue) {
            Object v = data.get(key);
            return v instanceof String ? (String) v : defValue;
        }
        @Override @SuppressWarnings("unchecked")
        public java.util.Set<String> getStringSet(String key, java.util.Set<String> defValues) {
            Object v = data.get(key);
            return v instanceof java.util.Set<?> ? (java.util.Set<String>) v : defValues;
        }
        @Override public int getInt(String key, int defValue) {
            Object v = data.get(key);
            return v instanceof Integer ? (Integer) v : defValue;
        }
        @Override public long getLong(String key, long defValue) {
            Object v = data.get(key);
            return v instanceof Long ? (Long) v : defValue;
        }
        @Override public float getFloat(String key, float defValue) {
            Object v = data.get(key);
            return v instanceof Float ? (Float) v : defValue;
        }
        @Override public boolean getBoolean(String key, boolean defValue) {
            Object v = data.get(key);
            return v instanceof Boolean ? (Boolean) v : defValue;
        }
        @Override public boolean contains(String key) { return data.containsKey(key); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}

        @Override
        public Editor edit() {
            return new Editor() {
                private final Map<String, Object> puts = new HashMap<>();
                private final java.util.Set<String> removals = new java.util.HashSet<>();
                private boolean clearFirst = false;

                @Override public Editor putString(String k, String v) { puts.put(k, v); return this; }
                @Override public Editor putStringSet(String k, java.util.Set<String> v) { puts.put(k, v); return this; }
                @Override public Editor putInt(String k, int v) { puts.put(k, v); return this; }
                @Override public Editor putLong(String k, long v) { puts.put(k, v); return this; }
                @Override public Editor putFloat(String k, float v) { puts.put(k, v); return this; }
                @Override public Editor putBoolean(String k, boolean v) { puts.put(k, v); return this; }
                @Override public Editor remove(String k) { removals.add(k); return this; }
                @Override public Editor clear() { clearFirst = true; return this; }
                @Override public boolean commit() { apply(); return true; }
                @Override public void apply() {
                    if (clearFirst) data.clear();
                    for (String k : removals) data.remove(k);
                    data.putAll(puts);
                }
            };
        }
    }

    private static final class StubPrefsContext extends android.content.ContextWrapper {
        private final Map<String, InMemoryPrefs> stores = new HashMap<>();

        StubPrefsContext() {
            super(null);
        }

        @Override
        public android.content.Context getApplicationContext() {
            return this;
        }

        @Override
        public android.content.SharedPreferences getSharedPreferences(String name, int mode) {
            return stores.computeIfAbsent(name, k -> new InMemoryPrefs());
        }
    }

    @Test
    public void coldStartLoadWithoutContextDoesNotPoisonCacheForSubsequentContextLoad() {
        StubPrefsContext stubCtx = new StubPrefsContext();
        try {
            VaultLockConfig.invalidateCache();
            VaultLockConfig.State st = new VaultLockConfig.State();
            String[] hashed = VaultLockConfig.hashPin("4321");
            st.enabled = true;
            st.pinHash = hashed[0];
            st.pinSalt = hashed[1];

            VaultLockConfig.save(stubCtx, st);
            assertTrue(VaultLockConfig.isEnabled(stubCtx));

            // Simulate process restart and early read with no context
            VaultLockConfig.invalidateCache();
            assertFalse(VaultLockConfig.isEnabled());
            assertFalse(VaultLockConfig.load(null).enabled);

            // Subsequent load with a real context must hydrate from persisted prefs
            assertTrue(VaultLockConfig.isEnabled(stubCtx));
            assertTrue(VaultLockConfig.isEnabled());
        } finally {
            VaultLockConfig.invalidateCache();
        }
    }
}
