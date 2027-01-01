package com.magiii.televipnext.features.chats;

import com.magiii.televipnext.features.ghost.GhostRpcClassifier;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class MarkAllReadEngineTest {

    @Test
    public void classifiesAllFourCategoriesAndSpecialCases() {
        assertNull(MarkAllReadEngine.classifyDialog(0L, false, false, false, false));
        assertEquals(
                MarkAllReadEngine.Category.PERSONAL,
                MarkAllReadEngine.classifyDialog(123456L, false, false, false, false));
        assertEquals(
                MarkAllReadEngine.Category.PERSONAL,
                MarkAllReadEngine.classifyDialog(-123456L << 32, true, false, false, false));
        assertEquals(
                MarkAllReadEngine.Category.BOTS,
                MarkAllReadEngine.classifyDialog(987654L, false, true, false, false));
        assertEquals(
                MarkAllReadEngine.Category.CHANNELS,
                MarkAllReadEngine.classifyDialog(-100111222333L, false, false, true, false));
        assertEquals(
                MarkAllReadEngine.Category.GROUPS,
                MarkAllReadEngine.classifyDialog(-100444555666L, false, false, false, true));
        assertEquals(
                MarkAllReadEngine.Category.GROUPS,
                MarkAllReadEngine.classifyDialog(-100777888999L, false, false, true, true));
        assertEquals(
                MarkAllReadEngine.Category.GROUPS,
                MarkAllReadEngine.classifyDialog(-555444L, false, false, false, false));
    }

    @Test
    public void detectsEveryUnreadSignal() {
        assertFalse(MarkAllReadEngine.needsMarkAsRead(0, 0, 0, 0, false));
        assertTrue(MarkAllReadEngine.needsMarkAsRead(1, 0, 0, 0, false));
        assertTrue(MarkAllReadEngine.needsMarkAsRead(0, 1, 0, 0, false));
        assertTrue(MarkAllReadEngine.needsMarkAsRead(0, 0, 1, 0, false));
        assertTrue(MarkAllReadEngine.needsMarkAsRead(0, 0, 0, 1, false));
        assertTrue(MarkAllReadEngine.needsMarkAsRead(0, 0, 0, 0, true));
    }

    @Test
    public void filtersCountsAndResolvesMaxDate() {
        List<MarkAllReadEngine.DialogCandidate> list = Arrays.asList(
                new MarkAllReadEngine.DialogCandidate(1L, 10, 100, 2, 0, 0, 0, false, MarkAllReadEngine.Category.PERSONAL),
                new MarkAllReadEngine.DialogCandidate(2L, 20, 200, 1, 0, 0, 0, false, MarkAllReadEngine.Category.BOTS),
                new MarkAllReadEngine.DialogCandidate(-1001L, 30, 300, 0, 1, 0, 0, false, MarkAllReadEngine.Category.CHANNELS),
                new MarkAllReadEngine.DialogCandidate(-1002L, 40, 400, 3, 0, 0, 0, false, MarkAllReadEngine.Category.CHANNELS),
                new MarkAllReadEngine.DialogCandidate(-50L, 50, 500, 0, 0, 0, 0, true, MarkAllReadEngine.Category.GROUPS)
        );
        assertEquals(1, MarkAllReadEngine.countCategory(list, MarkAllReadEngine.Category.PERSONAL));
        assertEquals(1, MarkAllReadEngine.countCategory(list, MarkAllReadEngine.Category.BOTS));
        assertEquals(2, MarkAllReadEngine.countCategory(list, MarkAllReadEngine.Category.CHANNELS));
        assertEquals(1, MarkAllReadEngine.countCategory(list, MarkAllReadEngine.Category.GROUPS));
        assertEquals(0, MarkAllReadEngine.countCategory(Collections.emptyList(), MarkAllReadEngine.Category.GROUPS));

        List<MarkAllReadEngine.DialogCandidate> channels =
                MarkAllReadEngine.filterCategory(list, MarkAllReadEngine.Category.CHANNELS);
        assertEquals(2, channels.size());
        assertEquals(-1001L, channels.get(0).dialogId);
        assertEquals(-1002L, channels.get(1).dialogId);

        assertEquals(1234, MarkAllReadEngine.resolveEffectiveMaxDate(1234, false, 9999));
        assertEquals(0, MarkAllReadEngine.resolveEffectiveMaxDate(0, false, 9999));
        assertEquals(9999, MarkAllReadEngine.resolveEffectiveMaxDate(0, true, 9999));
    }

    @Test
    public void briefDialogReadAllowlistPrunesExpiredEntriesBeforeClearingActive() {
        for (int i = 1; i <= 128; i++) {
            GhostRpcClassifier.allowDialogReadBriefly(7, i, 1L);
        }
        try {
            Thread.sleep(5L);
        } catch (InterruptedException ignored) {}
        GhostRpcClassifier.allowDialogReadBriefly(7, 999L, 10_000L);
        assertTrue(GhostRpcClassifier.isDialogReadAllowedBriefly(7, 999L));

        GhostRpcClassifier.allowDialogReadBriefly(7, 1000L, 10_000L);
        assertTrue(GhostRpcClassifier.isDialogReadAllowedBriefly(7, 999L));
        assertTrue(GhostRpcClassifier.isDialogReadAllowedBriefly(7, 1000L));
    }
}
