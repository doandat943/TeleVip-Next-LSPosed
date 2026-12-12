package com.magiii.televipnext.features.media.management;

import org.junit.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public final class NativeSelectionVerifierTest {
    private static MediaEntry item(int id) {
        return new MediaEntry(new MediaKey(0, -101, id), 0, 1000, new Object());
    }

    @Test public void realSixtyFourMatchesNativeCount() {
        List<MediaEntry> entries = new ArrayList<>();
        for (int i = 1; i <= 64; i++) entries.add(item(i));
        assertTrue(NativeSelectionVerifier.matches(64, entries, 0));
        assertFalse(NativeSelectionVerifier.matches(65, entries, 0));
        assertFalse(NativeSelectionVerifier.matches(63, entries, 0));
    }

    @Test public void duplicatesOrRejectedClicksCannotCountAsSuccess() {
        assertFalse(NativeSelectionVerifier.matches(2,
                Arrays.asList(item(1), item(1)), 0));
        assertFalse(NativeSelectionVerifier.matches(2,
                Arrays.asList(item(1), item(2)), 1));
        assertFalse(NativeSelectionVerifier.matches(1,
                Arrays.asList(item(1), null), 0));
    }

    @Test public void zeroAndMissingEntries() {
        assertTrue(NativeSelectionVerifier.matches(0, Collections.emptyList(), 0));
        assertFalse(NativeSelectionVerifier.matches(-1, Collections.emptyList(), 0));
        assertFalse(NativeSelectionVerifier.matches(0, null, 0));
    }
}
