package com.magiii.televipnext.features.system;

import org.junit.After;
import org.junit.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TelePremiumAllowlistTest {

    @After
    public void resetScopes() {
        while (TelePremium.isLocalPremiumScopeActive()) {
            TelePremium.exitLocalPremiumScope();
        }
        while (TelePremium.isInRealPremiumScope()) {
            TelePremium.exitRealPremiumScope();
        }
    }

    @Test
    public void userConfigIsPremiumNeverSpoofsGloballyWhenOutsideExplicitClientScopes() {
        assertFalse(TelePremium.shouldSpoofUserConfigIsPremium(false, false, false, false, false));
        assertFalse(TelePremium.shouldSpoofUserConfigIsPremium(false, true, false, false, false));

        assertTrue(TelePremium.shouldSpoofUserConfigIsPremium(false, true, true, false, false));
        assertFalse(TelePremium.shouldSpoofUserConfigIsPremium(false, false, true, false, false));

        assertTrue(TelePremium.shouldSpoofUserConfigIsPremium(false, false, false, true, false));
        assertTrue(TelePremium.shouldSpoofUserConfigIsPremium(false, false, false, false, true));

        assertTrue(TelePremium.shouldSpoofUserConfigIsPremium(false, false, false, false, false, true));
        assertFalse(TelePremium.shouldSpoofUserConfigIsPremium(false, false, false, false, false, false));

        assertFalse(TelePremium.shouldSpoofUserConfigIsPremium(true, true, true, true, true));
        assertFalse(TelePremium.shouldSpoofUserConfigIsPremium(true, true, true, true, true, true));
    }

    @Test
    public void localAndRealPremiumScopesAreReentrantAndNeverUnderflow() {
        assertFalse(TelePremium.isLocalPremiumScopeActive());
        assertFalse(TelePremium.isInRealPremiumScope());

        TelePremium.enterLocalPremiumScope();
        TelePremium.enterLocalPremiumScope();
        assertTrue(TelePremium.isLocalPremiumScopeActive());
        TelePremium.exitLocalPremiumScope();
        assertTrue(TelePremium.isLocalPremiumScopeActive());
        TelePremium.exitLocalPremiumScope();
        assertFalse(TelePremium.isLocalPremiumScopeActive());
        TelePremium.exitLocalPremiumScope();
        assertFalse(TelePremium.isLocalPremiumScopeActive());

        TelePremium.enterRealPremiumScope();
        TelePremium.enterRealPremiumScope();
        assertTrue(TelePremium.isInRealPremiumScope());
        TelePremium.exitRealPremiumScope();
        assertTrue(TelePremium.isInRealPremiumScope());
        TelePremium.exitRealPremiumScope();
        assertFalse(TelePremium.isInRealPremiumScope());
        TelePremium.exitRealPremiumScope();
        assertFalse(TelePremium.isInRealPremiumScope());
    }

    private static final class FakeDocument {}

    @SuppressWarnings("unused")
    private static final class FakeAllowlistTargets {
        public static boolean hasPremiumOnAccounts() {
            return false;
        }

        public void lockFiltersInternal() {}

        public FakeDocument getDocument() {
            return null;
        }

        public int preprocessFlagsCount(int flags) {
            return flags;
        }

        public void showPremiumFloodWaitBulletin(boolean upload) {}

        public boolean isSpeedItemVisible() {
            return false;
        }
    }

    @Test
    public void resolvesAllowlistMethodSignaturesAndRejectsMismatches() {
        Method hasPrem = TelePremium.resolveScopedMethod(
                FakeAllowlistTargets.class, "UserConfig", "hasPremiumOnAccounts",
                Boolean.TRUE, boolean.class);
        assertNotNull(hasPrem);
        assertEquals("hasPremiumOnAccounts", hasPrem.getName());

        assertNull(TelePremium.resolveScopedMethod(
                FakeAllowlistTargets.class, "UserConfig", "hasPremiumOnAccounts",
                Boolean.FALSE, boolean.class));

        Method lockFilters = TelePremium.resolveScopedMethod(
                FakeAllowlistTargets.class, "MessagesController", "lockFiltersInternal",
                Boolean.FALSE, void.class);
        assertNotNull(lockFilters);

        Method getDoc = TelePremium.resolveScopedMethod(
                FakeAllowlistTargets.class, "TLRPC$MessageMedia", "getDocument",
                Boolean.FALSE, FakeDocument.class);
        assertNotNull(getDoc);

        Method liteFlags = TelePremium.resolveScopedMethod(
                FakeAllowlistTargets.class, "LiteModeSettingsActivity$SwitchCell", "preprocessFlagsCount",
                Boolean.FALSE, int.class, int.class);
        assertNotNull(liteFlags);

        Method flood = TelePremium.resolveScopedMethod(
                FakeAllowlistTargets.class, "ChatActivity", "showPremiumFloodWaitBulletin",
                Boolean.FALSE, void.class, boolean.class);
        assertNotNull(flood);

        Method speedItem = TelePremium.resolveScopedMethod(
                FakeAllowlistTargets.class, "SearchViewPager", "isSpeedItemVisible",
                Boolean.FALSE, boolean.class);
        assertNotNull(speedItem);
    }

    private static final class FakeFiltersSetupActivity {}
    private static final class FakeFilterCreateActivity {}
    private static final class FakeUnrelatedFragment {}

    @SuppressWarnings("unused")
    private static final class FakeMergedAdapter {
        private final byte discriminator;
        private final Object outer;

        FakeMergedAdapter(byte discriminator, Object outer) {
            this.discriminator = discriminator;
            this.outer = outer;
        }

        public void onBindViewHolder(Object holder, int position) {}
    }

    @SuppressWarnings("unused")
    private static final class FakeMergedCallback {
        private final byte discriminator;
        private final Object adapter;
        private final String label = "ignored";

        FakeMergedCallback(byte discriminator, Object adapter) {
            this.discriminator = discriminator;
            this.adapter = adapter;
        }
    }

    @Test
    public void ownerGuardMatchesDirectMergedStaticAndTwoHopOwnersWithoutLeaking() {
        FakeFiltersSetupActivity fsa = new FakeFiltersSetupActivity();
        FakeFilterCreateActivity fca = new FakeFilterCreateActivity();
        FakeUnrelatedFragment unrelated = new FakeUnrelatedFragment();

        assertTrue(TelePremium.matchesOwnerOrField(fsa, null, FakeFiltersSetupActivity.class, 1));
        assertFalse(TelePremium.matchesOwnerOrField(unrelated, null, FakeFiltersSetupActivity.class, 1));

        FakeMergedAdapter fsaAdapter = new FakeMergedAdapter((byte) 1, fsa);
        FakeMergedAdapter fcaAdapter = new FakeMergedAdapter((byte) 2, fca);
        FakeMergedAdapter otherAdapter = new FakeMergedAdapter((byte) 3, unrelated);

        List<TelePremium.OwnerGuard> adapterGuards = Arrays.asList(
                new TelePremium.OwnerGuard(FakeFiltersSetupActivity.class, 1),
                new TelePremium.OwnerGuard(FakeFilterCreateActivity.class, 1));
        assertTrue(TelePremium.matchesAnyOwnerGuard(fsaAdapter, null, adapterGuards));
        assertTrue(TelePremium.matchesAnyOwnerGuard(fcaAdapter, null, adapterGuards));
        assertFalse(TelePremium.matchesAnyOwnerGuard(otherAdapter, null, adapterGuards));

        assertTrue(TelePremium.matchesOwnerOrField(
                null, new Object[]{fsa, "ctx"}, FakeFiltersSetupActivity.class, 1));
        assertFalse(TelePremium.matchesOwnerOrField(
                null, new Object[]{unrelated, "ctx"}, FakeFiltersSetupActivity.class, 1));

        FakeMergedCallback fcaColorCb = new FakeMergedCallback((byte) 4, fcaAdapter);
        FakeMergedCallback otherCb = new FakeMergedCallback((byte) 5, otherAdapter);
        assertFalse(TelePremium.matchesOwnerOrField(fcaColorCb, null, FakeFilterCreateActivity.class, 1));
        assertTrue(TelePremium.matchesOwnerOrField(fcaColorCb, null, FakeFilterCreateActivity.class, 2));
        assertFalse(TelePremium.matchesOwnerOrField(otherCb, null, FakeFilterCreateActivity.class, 2));

        List<Method> binds = TelePremium.resolveAdapterOnBindMethods(
                FakeMergedAdapter.class, "FiltersSetupActivity$ListAdapter");
        assertEquals(1, binds.size());
        assertEquals("onBindViewHolder", binds.get(0).getName());
    }
}
