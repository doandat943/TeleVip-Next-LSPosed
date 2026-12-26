package com.magiii.televipnext.features.ghost;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class GhostQuickToggleTest {

    private static final class FakeActionBar {
        int hideCalls;

        @SuppressWarnings("unused")
        public void hideActionMode() {
            hideCalls++;
        }
    }

    private static final class FakeAdapter {
        int notifyCalls;

        @SuppressWarnings("unused")
        public void notifyDataSetChanged() {
            notifyCalls++;
        }
    }

    private static final class FakeViewPage {
        final FakeAdapter listAdapter;

        FakeViewPage(FakeAdapter listAdapter) {
            this.listAdapter = listAdapter;
        }
    }

    private static final class FakeDialogsActivityStandard {
        final FakeActionBar actionBar = new FakeActionBar();
        final ArrayList<Long> selectedDialogs = new ArrayList<>();
        final FakeAdapter dialogsAdapter;
        final Object[] viewPages;

        FakeDialogsActivityStandard(FakeAdapter direct, FakeAdapter pageAdapter) {
            this.dialogsAdapter = direct;
            this.viewPages = new Object[]{new FakeViewPage(pageAdapter), null};
        }
    }

    private static final class FakeDialogsActivityObfuscated {
        final FakeActionBar actionBar = new FakeActionBar();
        final ArrayList<Long> a = new ArrayList<>();
        final FakeAdapter b = new FakeAdapter();
    }

    @Test
    public void exitActionModeClearsSelectedDialogsAndNotifiesAdaptersOnce() {
        FakeAdapter direct = new FakeAdapter();
        FakeAdapter pageAdapter = new FakeAdapter();
        FakeDialogsActivityStandard da = new FakeDialogsActivityStandard(direct, pageAdapter);
        da.selectedDialogs.add(101L);
        da.selectedDialogs.add(202L);
        da.selectedDialogs.add(0L);

        List<?> live = GhostQuickToggle.findSelectedDialogsList(da);
        assertSame(da.selectedDialogs, live);
        List<Long> copied = GhostQuickToggle.copySelectedDialogIds(live);
        assertEquals(Arrays.asList(101L, 202L), copied);

        GhostQuickToggle.exitActionModeAndClearSelection(da, live);

        assertTrue(da.selectedDialogs.isEmpty());
        assertEquals(1, da.actionBar.hideCalls);
        assertEquals(1, direct.notifyCalls);
        assertEquals(1, pageAdapter.notifyCalls);
    }

    @Test
    public void fallbackFindsAndClearsObfuscatedSelectedDialogsList() {
        FakeDialogsActivityObfuscated da = new FakeDialogsActivityObfuscated();
        da.a.add(555L);

        List<?> live = GhostQuickToggle.findSelectedDialogsList(da);
        assertNotNull(live);
        assertSame(da.a, live);
        List<Long> copied = GhostQuickToggle.copySelectedDialogIds(live);
        assertEquals(Arrays.asList(555L), copied);

        GhostQuickToggle.exitActionModeAndClearSelection(da, live);

        assertTrue(da.a.isEmpty());
        assertEquals(1, da.actionBar.hideCalls);
        assertEquals(1, da.b.notifyCalls);
    }

    @Test
    public void shouldShowGhostMarkReadInActionModeSuppressesDuplicateWhenNativeVisible() {
        org.junit.Assert.assertFalse(GhostQuickToggle.shouldShowGhostMarkReadInActionMode(true, true, true));
        assertTrue(GhostQuickToggle.shouldShowGhostMarkReadInActionMode(true, true, false));
        assertTrue(GhostQuickToggle.shouldShowGhostMarkReadInActionMode(true, false, false));
        org.junit.Assert.assertFalse(GhostQuickToggle.shouldShowGhostMarkReadInActionMode(false, false, false));
        org.junit.Assert.assertFalse(GhostQuickToggle.shouldShowGhostMarkReadInActionMode(false, true, false));
    }

    @SuppressWarnings("unused")
    private static final class FakeMergedActionBarListener {
        final byte a = 2;
        final Object b;

        FakeMergedActionBarListener(Object b) {
            this.b = b;
        }
    }

    @Test
    public void resolvesOuterDialogsActivityFromR8ObjectTypedListener() {
        FakeDialogsActivityObfuscated da = new FakeDialogsActivityObfuscated();
        assertSame(da, GhostQuickToggle.resolveOuterDialogsActivity(
                new FakeMergedActionBarListener(da), FakeDialogsActivityObfuscated.class));
        org.junit.Assert.assertNull(GhostQuickToggle.resolveOuterDialogsActivity(
                new FakeMergedActionBarListener("unrelated"), FakeDialogsActivityObfuscated.class));
    }
}
