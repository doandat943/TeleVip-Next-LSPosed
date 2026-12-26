package com.magiii.televipnext.features.hiddenchats;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class HiddenChatsConfigTest {

    @Test
    public void validatesPinFormatAndPbkdf2HashingWithUniqueSalts() {
        assertFalse(HiddenChatsConfig.isValidPinFormat(null));
        assertFalse(HiddenChatsConfig.isValidPinFormat("123")); // too short
        assertFalse(HiddenChatsConfig.isValidPinFormat("123456789")); // too long
        assertFalse(HiddenChatsConfig.isValidPinFormat("12a4")); // non-digit
        assertTrue(HiddenChatsConfig.isValidPinFormat("1234"));
        assertTrue(HiddenChatsConfig.isValidPinFormat("00998877"));

        String[] h1 = HiddenChatsConfig.hashPin("2468");
        String[] h2 = HiddenChatsConfig.hashPin("2468");
        assertNotEquals("Each PIN hash must use a unique random salt", h1[1], h2[1]);
        assertNotEquals(h1[0], h2[0]);
        assertTrue(HiddenChatsConfig.verifyPinHash("2468", h1[0], h1[1]));
        assertTrue(HiddenChatsConfig.verifyPinHash("2468", h2[0], h2[1]));
        assertFalse(HiddenChatsConfig.verifyPinHash("2469", h1[0], h1[1]));
    }

    @Test
    public void evaluatesRealPinDecoyPinAndBruteForceLockout() {
        HiddenChatsConfig.State st = new HiddenChatsConfig.State();
        String[] real = HiddenChatsConfig.hashPin("1357");
        st.pinHash = real[0];
        st.pinSalt = real[1];
        String[] decoy = HiddenChatsConfig.hashPin("0000");
        st.decoyPinHash = decoy[0];
        st.decoyPinSalt = decoy[1];
        st.enabled = true;

        long t0 = 1_000_000L;
        // 4 wrong attempts -> AUTH_INVALID, no lockout yet
        for (int i = 0; i < 4; i++) {
            assertEquals(HiddenChatsConfig.AUTH_INVALID,
                    HiddenChatsConfig.evaluatePinAttempt(st, "9999", t0 + i * 100, true));
            assertEquals(0L, HiddenChatsConfig.getRemainingLockoutMs(st, t0 + i * 100));
        }

        // 5th wrong attempt triggers 30s lockout
        assertEquals(HiddenChatsConfig.AUTH_INVALID,
                HiddenChatsConfig.evaluatePinAttempt(st, "9999", t0 + 1000, true));
        assertEquals(30_000L, HiddenChatsConfig.getRemainingLockoutMs(st, t0 + 1000));

        // Even correct PIN is rejected during active lockout
        assertEquals(HiddenChatsConfig.AUTH_LOCKED_OUT,
                HiddenChatsConfig.evaluatePinAttempt(st, "1357", t0 + 5000, true));

        // After lockout expires, decoy PIN works when allowed
        long afterLock = t0 + 35_000L;
        assertEquals(HiddenChatsConfig.AUTH_DECOY,
                HiddenChatsConfig.evaluatePinAttempt(st, "0000", afterLock, true));
        assertEquals(0, st.failedAttempts);
        assertEquals(0L, st.lockoutUntilMs);

        // Decoy PIN rejected when allowDecoy = false
        assertEquals(HiddenChatsConfig.AUTH_INVALID,
                HiddenChatsConfig.evaluatePinAttempt(st, "0000", afterLock + 100, false));

        // Real PIN succeeds and resets failed attempts
        assertEquals(HiddenChatsConfig.AUTH_REAL,
                HiddenChatsConfig.evaluatePinAttempt(st, "1357", afterLock + 200, true));
        assertEquals(0, st.failedAttempts);
    }

    @Test
    public void summaryLabelNeverExposesHiddenCountOrCredentials() {
        HiddenChatsConfig.State st = new HiddenChatsConfig.State();
        assertEquals("Off", HiddenChatsConfig.formatSummaryLabel(st, "Off", "Protected"));
        String[] real = HiddenChatsConfig.hashPin("1234");
        st.pinHash = real[0];
        st.pinSalt = real[1];
        st.enabled = true;
        assertEquals("Protected", HiddenChatsConfig.formatSummaryLabel(st, "Off", "Protected"));
    }

    @Test
    public void resolveConcealedDialogsHidesWhenLockedOrDecoyAndRevealsOnRealUnlock() {
        HiddenChatsConfig.State st = new HiddenChatsConfig.State();
        String[] real = HiddenChatsConfig.hashPin("2468");
        st.pinHash = real[0];
        st.pinSalt = real[1];
        st.enabled = true;
        st.hiddenDialogs.put("0", java.util.Arrays.asList(101L, -202L));
        st.hiddenDialogs.put("1", java.util.Collections.singletonList(303L));

        // Locked or decoy (realUnlocked = false): conceals only the queried account's hidden dialogs
        java.util.Set<Long> acc0Locked = HiddenChatsSession.resolveConcealedDialogs(false, st, 0);
        assertEquals(2, acc0Locked.size());
        assertTrue(acc0Locked.contains(101L));
        assertTrue(acc0Locked.contains(-202L));
        assertFalse(acc0Locked.contains(303L));

        java.util.Set<Long> acc1Locked = HiddenChatsSession.resolveConcealedDialogs(false, st, 1);
        assertEquals(1, acc1Locked.size());
        assertTrue(acc1Locked.contains(303L));

        // Real unlocked: conceals nothing so owner can browse/export/manage
        assertTrue(HiddenChatsSession.resolveConcealedDialogs(true, st, 0).isEmpty());

        // Disabled state: conceals nothing
        st.enabled = false;
        assertTrue(HiddenChatsSession.resolveConcealedDialogs(false, st, 0).isEmpty());
    }

    @SuppressWarnings("unused")
    private static final class FakeDialog {
        long id;
        FakeDialog(long id) { this.id = id; }
    }

    @SuppressWarnings("unused")
    private static final class FakeUser {
        long id;
        FakeUser(long id) { this.id = id; }
    }

    @SuppressWarnings("unused")
    private static final class FakeChat {
        long id;
        FakeChat(long id) { this.id = id; }
    }

    @SuppressWarnings("unused")
    private static final class FakeRecentSearchWrapper {
        Object object;
        FakeRecentSearchWrapper(Object object) { this.object = object; }
    }

    @SuppressWarnings("unused")
    private static final class FakeObfuscatedRecentSearchObject {
        final byte a = 0;
        final int b = 1734400000;
        final long c;
        final Object d = null;

        FakeObfuscatedRecentSearchObject(long did) {
            this.c = did;
        }
    }

    @Test
    public void extractDialogIdFromObjectMatchesRuntimeWrapperFieldTypes() {
        assertEquals(777L, HiddenChatsHooks.extractDialogIdFromObject(
                new FakeRecentSearchWrapper(new FakeUser(777L)),
                FakeDialog.class, FakeUser.class, FakeChat.class, null));
        assertEquals(-100888L, HiddenChatsHooks.extractDialogIdFromObject(
                new FakeRecentSearchWrapper(new FakeChat(100888L)),
                FakeDialog.class, FakeUser.class, FakeChat.class, null));
        assertEquals(-999L, HiddenChatsHooks.extractDialogIdFromObject(
                new FakeRecentSearchWrapper(new FakeDialog(-999L)),
                FakeDialog.class, FakeUser.class, FakeChat.class, null));
        assertEquals(0L, HiddenChatsHooks.extractDialogIdFromObject(
                new FakeRecentSearchWrapper("unrelated"),
                FakeDialog.class, FakeUser.class, FakeChat.class, null));
        assertEquals(-100555666L, HiddenChatsHooks.extractDialogIdFromObject(
                new FakeObfuscatedRecentSearchObject(-100555666L),
                FakeDialog.class, FakeUser.class, FakeChat.class, null));
    }

    @Test
    public void sessionStateIsAtomicDismissesProtectedSheetsAndUsesMonotonicClock() {
        HiddenChatsSession.resetForTest();
        try {
            // 1. Atomic session transitions: decoy vs real vs locked
            assertFalse(HiddenChatsSession.isUnlocked());
            HiddenChatsSession.markUnlocked(true);
            assertTrue(HiddenChatsSession.isUnlocked());
            assertTrue(HiddenChatsSession.isDecoySession());
            assertFalse(HiddenChatsSession.isRealUnlocked());

            HiddenChatsSession.markUnlocked(false);
            assertTrue(HiddenChatsSession.isUnlocked());
            assertFalse(HiddenChatsSession.isDecoySession());
            assertTrue(HiddenChatsSession.isRealUnlocked());

            // 2. Protected sheet dismissal on lockNow() + FLAG_SECURE tracking cleanup
            AtomicBoolean sheetDismissed = new AtomicBoolean(false);
            Object token = new Object();
            HiddenChatsSession.registerProtectedSheet(token, () -> sheetDismissed.set(true));
            assertTrue(HiddenChatsSession.hasActiveProtectedUi());
            HiddenChatsSession.lockNow();
            assertTrue("lockNow must immediately dismiss registered protected sheets", sheetDismissed.get());
            assertFalse(HiddenChatsSession.isUnlocked());
            assertFalse(HiddenChatsSession.hasActiveProtectedUi());

            // 3. Monotonic auto-lock triggers on elapsed duration AND negative delta (clock skew)
            HiddenChatsConfig.State cfg = new HiddenChatsConfig.State();
            String[] real = HiddenChatsConfig.hashPin("1357");
            cfg.pinHash = real[0];
            cfg.pinSalt = real[1];
            cfg.enabled = true;
            cfg.autoLockSeconds = 30;
            HiddenChatsConfig.save(cfg);

            HiddenChatsSession.setMonotonicNowMsForTest(10_000L);
            HiddenChatsSession.markUnlocked(false);
            HiddenChatsSession.onAppEnteredBackground();
            assertTrue(HiddenChatsSession.isUnlocked());

            HiddenChatsSession.setMonotonicNowMsForTest(39_999L);
            HiddenChatsSession.checkElapsedBackgroundLock();
            assertTrue(HiddenChatsSession.isUnlocked());

            HiddenChatsSession.setMonotonicNowMsForTest(40_000L);
            HiddenChatsSession.checkElapsedBackgroundLock();
            assertFalse(HiddenChatsSession.isUnlocked());

            // Re-unlock and simulate negative elapsed clock skew -> fails closed and locks
            HiddenChatsSession.setMonotonicNowMsForTest(50_000L);
            HiddenChatsSession.markUnlocked(false);
            HiddenChatsSession.onAppEnteredBackground();
            HiddenChatsSession.setMonotonicNowMsForTest(49_000L);
            HiddenChatsSession.checkElapsedBackgroundLock();
            assertFalse(HiddenChatsSession.isUnlocked());

            // 4. Backwards wall-clock lockout cap
            HiddenChatsConfig.State lockoutState = new HiddenChatsConfig.State();
            lockoutState.lockoutUntilMs = 10_000_000_000L;
            assertEquals(HiddenChatsConfig.MAX_LOCKOUT_MS,
                    HiddenChatsConfig.getRemainingLockoutMs(lockoutState, 1_000_000L));
        } finally {
            HiddenChatsSession.resetForTest();
            HiddenChatsConfig.save(new HiddenChatsConfig.State());
        }
    }

    @Test
    public void suppressNextBackgroundLockSkipsOneBackgroundEventAndExpiresAfterWindow() {
        HiddenChatsSession.resetForTest();
        try {
            HiddenChatsConfig.State cfg = new HiddenChatsConfig.State();
            String[] real = HiddenChatsConfig.hashPin("1357");
            cfg.pinHash = real[0];
            cfg.pinSalt = real[1];
            cfg.enabled = true;
            cfg.autoLockSeconds = 0; // Immediate lock when unsuppressed
            HiddenChatsConfig.save(cfg);

            HiddenChatsSession.setMonotonicNowMsForTest(10_000L);
            HiddenChatsSession.markUnlocked(false);
            HiddenChatsSession.suppressNextBackgroundLock(5_000L);

            // First background inside window stays unlocked and consumes suppression
            HiddenChatsSession.setMonotonicNowMsForTest(12_000L);
            HiddenChatsSession.onAppEnteredBackground();
            assertTrue(HiddenChatsSession.isUnlocked());

            // Subsequent background inside window locks immediately because suppression is one-shot
            HiddenChatsSession.setMonotonicNowMsForTest(13_000L);
            HiddenChatsSession.onAppEnteredBackground();
            assertFalse(HiddenChatsSession.isUnlocked());

            // Expired suppression window locks immediately even on first background
            HiddenChatsSession.setMonotonicNowMsForTest(10_000L);
            HiddenChatsSession.markUnlocked(false);
            HiddenChatsSession.suppressNextBackgroundLock(5_000L);
            HiddenChatsSession.setMonotonicNowMsForTest(16_000L);
            HiddenChatsSession.onAppEnteredBackground();
            assertFalse(HiddenChatsSession.isUnlocked());
        } finally {
            HiddenChatsSession.resetForTest();
            HiddenChatsConfig.save(new HiddenChatsConfig.State());
        }
    }

    @SuppressWarnings("unused")
    private static final class FakeDialogsStandard {
        final java.util.ArrayList<Long> selectedDialogs = new java.util.ArrayList<>();
    }

    @SuppressWarnings("unused")
    private static final class FakeDialogsObfuscated {
        final java.util.ArrayList<Long> k2 = new java.util.ArrayList<>();
    }

    @SuppressWarnings("unused")
    private static final class FakeMergedListener {
        final byte a = 1;
        final Object b;

        FakeMergedListener(Object b) {
            this.b = b;
        }
    }

    @SuppressWarnings("unused")
    private static final class FakeDirectListener {
        final FakeDialogsStandard outer;

        FakeDirectListener(FakeDialogsStandard outer) {
            this.outer = outer;
        }
    }

    @Test
    public void actionModeHideIdAvoidsDividerCollisionAndResolvesMergedListeners() {
        assertEquals(-120, HiddenChatsHooks.ID_DIALOGS_HIDE_CHAT);
        assertNotEquals(
                com.magiii.televipnext.features.menus.PopupMenuStyler.ID_TELEVIP_MENU_DIVIDER,
                HiddenChatsHooks.ID_DIALOGS_HIDE_CHAT);
        assertTrue(HiddenChatsHooks.ID_DIALOGS_HIDE_CHAT >= -128 && HiddenChatsHooks.ID_DIALOGS_HIDE_CHAT <= -2);

        FakeDialogsStandard std = new FakeDialogsStandard();
        std.selectedDialogs.add(101L);
        FakeDialogsObfuscated obf = new FakeDialogsObfuscated();
        obf.k2.add(202L);

        org.junit.Assert.assertSame(std.selectedDialogs, HiddenChatsHooks.findSelectedDialogsList(std));
        org.junit.Assert.assertSame(obf.k2, HiddenChatsHooks.findSelectedDialogsList(obf));

        org.junit.Assert.assertSame(
                std, HiddenChatsHooks.resolveEnclosingInstance(new FakeDirectListener(std), FakeDialogsStandard.class));
        org.junit.Assert.assertSame(
                std, HiddenChatsHooks.resolveEnclosingInstance(new FakeMergedListener(std), FakeDialogsStandard.class));
        org.junit.Assert.assertNull(
                HiddenChatsHooks.resolveEnclosingInstance(new FakeMergedListener("other"), FakeDialogsStandard.class));
    }

    private static final class InMemoryPrefs implements android.content.SharedPreferences {
        private final java.util.Map<String, Object> data = new java.util.HashMap<>();

        @Override public java.util.Map<String, ?> getAll() { return new java.util.HashMap<>(data); }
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
                private final java.util.Map<String, Object> puts = new java.util.HashMap<>();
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
        private final java.util.Map<String, InMemoryPrefs> stores = new java.util.HashMap<>();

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
            HiddenChatsConfig.invalidateCacheForTest();
            HiddenChatsConfig.State st = new HiddenChatsConfig.State();
            String[] real = HiddenChatsConfig.hashPin("2468");
            st.enabled = true;
            st.pinHash = real[0];
            st.pinSalt = real[1];
            st.hiddenDialogs.put("0", java.util.Collections.singletonList(-100777L));

            HiddenChatsConfig.save(stubCtx, st);
            assertTrue(HiddenChatsConfig.isEnabled(stubCtx));
            assertTrue(HiddenChatsConfig.isHidden(0, -100777L));

            // Simulate process restart and early Application#onCreate read with no context
            HiddenChatsConfig.invalidateCacheForTest();
            assertFalse(HiddenChatsConfig.isEnabled());
            assertFalse(HiddenChatsConfig.load(null).enabled);

            // Subsequent load with a real context must hydrate from persisted prefs
            assertTrue(HiddenChatsConfig.isEnabled(stubCtx));
            assertTrue(HiddenChatsConfig.isEnabled());
            assertTrue(HiddenChatsConfig.isHidden(0, -100777L));
        } finally {
            HiddenChatsConfig.invalidateCacheForTest();
        }
    }
}
