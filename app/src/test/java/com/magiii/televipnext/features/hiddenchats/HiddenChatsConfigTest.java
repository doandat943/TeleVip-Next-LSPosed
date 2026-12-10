package com.magiii.televipnext.features.hiddenchats;

import org.junit.Test;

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
}
