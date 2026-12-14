package com.magiii.televipnext.features.translator;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ComposeTranslateSelectionTest {

    @Test
    public void normalizeSelectionRangeHandlesEmptyFullReversedAndPartial() {
        assertNull(ComposeTranslateHooks.normalizeSelectionRange(null, 0, 1));
        assertNull(ComposeTranslateHooks.normalizeSelectionRange("Hello world", 3, 3));
        assertNull(ComposeTranslateHooks.normalizeSelectionRange("Hello world", -1, 4));
        assertNull(ComposeTranslateHooks.normalizeSelectionRange("Hello world", 0, 11));
        assertNull(ComposeTranslateHooks.normalizeSelectionRange("Hello   world", 5, 8));

        // Reversed cursor indices are normalized cleanly
        assertArrayEquals(new int[]{6, 11},
                ComposeTranslateHooks.normalizeSelectionRange("Hello world", 11, 6));
        assertArrayEquals(new int[]{0, 5},
                ComposeTranslateHooks.normalizeSelectionRange("Hello world", 0, 5));
    }

    @Test
    public void spliceTranslatedSelectionReplacesOnlyTargetSlice() {
        assertEquals("Xin chào world!",
                ComposeTranslateHooks.spliceTranslatedSelection("Hello world!", 0, 5, "Xin chào"));
        assertEquals("Hello thế giới!",
                ComposeTranslateHooks.spliceTranslatedSelection("Hello world!", 6, 11, "thế giới"));
        assertEquals("Prefix suffixed",
                ComposeTranslateHooks.spliceTranslatedSelection("Prefix end", 7, 10, "suffixed"));
    }

    @Test
    public void shouldApplyAsyncDraftGuardsConcurrentUserEdits() {
        assertTrue(ComposeTranslateHooks.shouldApplyAsyncDraft("hello", "hello", false));
        assertFalse(ComposeTranslateHooks.shouldApplyAsyncDraft("hello", "hello world", false));
        assertFalse(ComposeTranslateHooks.shouldApplyAsyncDraft("hello", "", false));
        assertTrue(ComposeTranslateHooks.shouldApplyAsyncDraft("hello", "", true));
        assertFalse(ComposeTranslateHooks.shouldApplyAsyncDraft(null, "", true));
    }

    @Test
    public void isAlreadyTranslatedDraftNormalizesWhitespaceAndNewlines() {
        assertTrue(ComposeTranslateHooks.isAlreadyTranslatedDraft("Hello world  ", "Hello world"));
        assertTrue(ComposeTranslateHooks.isAlreadyTranslatedDraft("Line 1\r\nLine 2\n", "Line 1\nLine 2"));
        assertFalse(ComposeTranslateHooks.isAlreadyTranslatedDraft("   ", "Hello"));
        assertFalse(ComposeTranslateHooks.isAlreadyTranslatedDraft(null, "Hello"));
        assertFalse(ComposeTranslateHooks.isAlreadyTranslatedDraft("Hello", "Hola"));
    }

    @Test
    public void shouldDispatchImmediatelyOnReviewDetectsNoOpOrEmptyTranslations() {
        assertTrue(ComposeTranslateHooks.shouldDispatchImmediatelyOnReview("Hello", "Hello "));
        assertTrue(ComposeTranslateHooks.shouldDispatchImmediatelyOnReview("Hello", ""));
        assertTrue(ComposeTranslateHooks.shouldDispatchImmediatelyOnReview("Hello", null));
        assertFalse(ComposeTranslateHooks.shouldDispatchImmediatelyOnReview("Xin chào", "Hello"));
    }
}
