package com.magiii.televipnext.features.chats;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LocalFolderOrderTest {

    private static final class StubFilter {
        final int id;
        final String name;

        StubFilter(int id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    private static List<Integer> extractIds(List<StubFilter> list) {
        List<Integer> ids = new ArrayList<>(list.size());
        for (StubFilter f : list) {
            ids.add(f.id);
        }
        return ids;
    }

    @Test
    public void findAllChatsIndexDetectsPositionSafely() {
        assertEquals(-1, LocalFolderOrder.findAllChatsIndex(null));
        assertEquals(-1, LocalFolderOrder.findAllChatsIndex(Arrays.asList(2, 3)));
        assertEquals(0, LocalFolderOrder.findAllChatsIndex(Arrays.asList(0, 2, 3)));
        assertEquals(1, LocalFolderOrder.findAllChatsIndex(Arrays.asList(2, 0, 3)));
    }

    @Test
    public void normalizeOutgoingOrderMovesAllChatsToFrontForServerSync() {
        List<Integer> custom = new ArrayList<>(Arrays.asList(2, 0, 4, 3));
        assertTrue(LocalFolderOrder.normalizeOutgoingOrderForServer(custom));
        assertEquals(Arrays.asList(0, 2, 4, 3), custom);

        assertFalse(LocalFolderOrder.normalizeOutgoingOrderForServer(custom));
        assertFalse(LocalFolderOrder.normalizeOutgoingOrderForServer(new ArrayList<>(Arrays.asList(2, 3))));
    }

    @Test
    public void applyAllChatsIndexPreservesRemoteOrderWhileRestoringDefaultFolder() {
        // Server returns PC-reordered list [0, 2, 4, 3]; device locally put 1 folder before "All"
        List<StubFilter> serverList = new ArrayList<>(Arrays.asList(
                new StubFilter(0, "All"),
                new StubFilter(2, "New"),
                new StubFilter(4, "Work"),
                new StubFilter(3, "Gaming")));

        boolean changed = LocalFolderOrder.applyAllChatsIndex(serverList, 1, f -> f.id == 0);
        assertTrue(changed);
        assertEquals(Arrays.asList(2, 0, 4, 3), extractIds(serverList));

        // Clamps cleanly when other folders were deleted remotely
        List<StubFilter> shorter = new ArrayList<>(Arrays.asList(
                new StubFilter(0, "All"),
                new StubFilter(2, "New"),
                new StubFilter(4, "Work")));
        assertTrue(LocalFolderOrder.applyAllChatsIndex(shorter, 5, f -> f.id == 0));
        assertEquals(Arrays.asList(2, 4, 0), extractIds(shorter));

        // No-op when index is 0 or already positioned
        assertFalse(LocalFolderOrder.applyAllChatsIndex(shorter, 0, f -> f.id == 0));
        assertFalse(LocalFolderOrder.applyAllChatsIndex(shorter, 2, f -> f.id == 0));
    }

    private static final class MockMergedFilter {
        final int $r8$classId;

        MockMergedFilter(int classId) {
            this.$r8$classId = classId;
        }
    }

    @Test
    public void matchesFolderTlTypeRespectsR8DiscriminatorAndNullMappings() {
        MockMergedFilter defaultFilter = new MockMergedFilter(3);
        MockMergedFilter customFilter = new MockMergedFilter(1);

        assertTrue(LocalFolderOrder.matchesFolderTlType(defaultFilter, MockMergedFilter.class, "$r8$classId:3"));
        assertFalse(LocalFolderOrder.matchesFolderTlType(customFilter, MockMergedFilter.class, "$r8$classId:3"));
        assertTrue(LocalFolderOrder.matchesFolderTlType(customFilter, MockMergedFilter.class, null));
        assertFalse(LocalFolderOrder.matchesFolderTlType(new StubFilter(0, "All"), MockMergedFilter.class, null));
        assertFalse(LocalFolderOrder.matchesFolderTlType(null, MockMergedFilter.class, "$r8$classId:3"));
        assertFalse(LocalFolderOrder.matchesFolderTlType(defaultFilter, null, "$r8$classId:3"));
    }

    @Test
    public void applyAllChatsIndexToOrderIdsMovesZeroWithoutDisturbingOthers() {
        List<Integer> order = new ArrayList<>(Arrays.asList(0, 10, 20, 30));
        assertTrue(LocalFolderOrder.applyAllChatsIndexToOrderIds(order, 2));
        assertEquals(Arrays.asList(10, 20, 0, 30), order);

        List<Integer> clamped = new ArrayList<>(Arrays.asList(0, 10, 20));
        assertTrue(LocalFolderOrder.applyAllChatsIndexToOrderIds(clamped, 99));
        assertEquals(Arrays.asList(10, 20, 0), clamped);

        assertFalse(LocalFolderOrder.applyAllChatsIndexToOrderIds(new ArrayList<>(Arrays.asList(0, 10)), 0));
        assertFalse(LocalFolderOrder.applyAllChatsIndexToOrderIds(new ArrayList<>(Arrays.asList(0)), 1));
        assertFalse(LocalFolderOrder.applyAllChatsIndexToOrderIds(null, 1));
    }

    @SuppressWarnings("unused")
    private static final class FakeRuntimeDialogFilter {
        final int id;
        private final boolean def;

        FakeRuntimeDialogFilter(int id, boolean def) {
            this.id = id;
            this.def = def;
        }

        public boolean isDefault() {
            return def;
        }

        public boolean obfIsDef() {
            return def;
        }
    }

    @Test
    public void isDialogFilterInstanceDefaultAndColdStartCacheOrderingWorkAcrossObfuscation() {
        FakeRuntimeDialogFilter fAll = new FakeRuntimeDialogFilter(0, true);
        FakeRuntimeDialogFilter fWork = new FakeRuntimeDialogFilter(2, false);
        FakeRuntimeDialogFilter fNews = new FakeRuntimeDialogFilter(3, false);

        assertTrue(LocalFolderOrder.isDialogFilterInstanceDefault(fAll, FakeRuntimeDialogFilter.class, "isDefault"));
        assertFalse(LocalFolderOrder.isDialogFilterInstanceDefault(fWork, FakeRuntimeDialogFilter.class, "isDefault"));
        assertFalse(LocalFolderOrder.isDialogFilterInstanceDefault(fAll, StubFilter.class, "isDefault"));
        assertFalse(LocalFolderOrder.isDialogFilterInstanceDefault(null, FakeRuntimeDialogFilter.class, "isDefault"));

        assertTrue(LocalFolderOrder.isDialogFilterInstanceDefault(fAll, null, "obfIsDef"));
        assertFalse(LocalFolderOrder.isDialogFilterInstanceDefault(fWork, null, "obfIsDef"));

        List<FakeRuntimeDialogFilter> cachedList = new ArrayList<>(Arrays.asList(fAll, fWork, fNews));
        boolean reordered = LocalFolderOrder.applyAllChatsIndex(
                cachedList,
                1,
                item -> LocalFolderOrder.isDialogFilterInstanceDefault(item, FakeRuntimeDialogFilter.class, "obfIsDef"));
        assertTrue(reordered);
        assertEquals(2, cachedList.get(0).id);
        assertEquals(0, cachedList.get(1).id);
        assertEquals(3, cachedList.get(2).id);
    }
}
