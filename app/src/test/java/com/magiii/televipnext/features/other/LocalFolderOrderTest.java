package com.magiii.televipnext.features.other;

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

    private static class StubTlFilter {}
    private static final class StubTlFilterVariant extends StubTlFilter {}

    private static final class StubMergedTl {
        final byte constructorVariant;

        StubMergedTl(byte constructorVariant) {
            this.constructorVariant = constructorVariant;
        }
    }

    @Test
    public void matchesFolderTlTypeSupportsSubclassesAndRejectsMismatchedR8Variants() {
        assertTrue(LocalFolderOrder.matchesFolderTlType(
                new StubTlFilterVariant(), StubTlFilter.class, null));
        assertFalse(LocalFolderOrder.matchesFolderTlType(
                new StubTlFilter(), StubMergedTl.class, null));
        assertFalse(LocalFolderOrder.matchesFolderTlType(
                null, StubTlFilter.class, null));

        StubMergedTl wanted = new StubMergedTl((byte) 2);
        StubMergedTl other = new StubMergedTl((byte) 3);
        assertTrue(LocalFolderOrder.matchesFolderTlType(
                wanted, StubMergedTl.class, "constructorVariant:2"));
        assertFalse(LocalFolderOrder.matchesFolderTlType(
                other, StubMergedTl.class, "constructorVariant:2"));
        assertFalse(LocalFolderOrder.matchesFolderTlType(
                wanted, StubMergedTl.class, "constructorVariant:invalid"));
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
}
