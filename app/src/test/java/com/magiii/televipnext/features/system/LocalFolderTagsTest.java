package com.magiii.televipnext.features.system;

import org.junit.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LocalFolderTagsTest {

    @Test
    public void defaultColorIsDeterministicAndWithinTelegramPalette() {
        for (int id = 1; id <= 30; id++) {
            int color = LocalFolderTags.defaultColorForFilterId(id);
            assertTrue("Expected color in 0..6 for id=" + id, color >= 0 && color < 7);
        }
        assertEquals(2, LocalFolderTags.defaultColorForFilterId(2));
        assertEquals(0, LocalFolderTags.defaultColorForFilterId(7));
        assertEquals(LocalFolderTags.defaultColorForFilterId(12), LocalFolderTags.defaultColorForFilterId(12));
    }

    @Test
    public void colorMapRoundTripsSortedAndPreservesExplicitNoColor() {
        Map<Integer, Integer> input = new LinkedHashMap<>();
        input.put(9, -1);
        input.put(2, 4);
        input.put(5, 0);
        input.put(0, 3);
        input.put(-3, 2);

        String encoded = LocalFolderTags.serializeColorMap(input);
        assertEquals("2:4,5:0,9:-1", encoded);

        Map<Integer, Integer> parsed = LocalFolderTags.parseColorMap(encoded);
        assertEquals(3, parsed.size());
        assertEquals(Integer.valueOf(4), parsed.get(2));
        assertEquals(Integer.valueOf(0), parsed.get(5));
        assertEquals(Integer.valueOf(-1), parsed.get(9));
    }

    @Test
    public void parseColorMapIgnoresMalformedAndInvalidEntries() {
        Map<Integer, Integer> parsed = LocalFolderTags.parseColorMap("bad,2:abc,0:3,4:-2,7:5,,10:-1,11:");
        assertEquals(2, parsed.size());
        assertEquals(Integer.valueOf(5), parsed.get(7));
        assertEquals(Integer.valueOf(-1), parsed.get(10));
        assertTrue(LocalFolderTags.parseColorMap(null).isEmpty());
        assertTrue(LocalFolderTags.parseColorMap("").isEmpty());
    }

    @Test
    public void resolveEffectiveColorPrioritizesLocalOverRemoteOverDefault() {
        Map<Integer, Integer> local = LocalFolderTags.parseColorMap("2:5,3:-1");

        assertEquals(5, LocalFolderTags.resolveEffectiveColor(2, true, 1, local));
        assertEquals(-1, LocalFolderTags.resolveEffectiveColor(3, true, 4, local));
        assertEquals(6, LocalFolderTags.resolveEffectiveColor(4, true, 6, local));
        assertEquals(
                LocalFolderTags.defaultColorForFilterId(5),
                LocalFolderTags.resolveEffectiveColor(5, false, 0, local));
        assertEquals(
                LocalFolderTags.defaultColorForFilterId(6),
                LocalFolderTags.resolveEffectiveColor(6, true, -1, Collections.emptyMap()));
    }

    @Test
    public void outgoingColorExtractionAndFlagBitTransformsWorkCleanly() {
        int baseFlags = 0x105;
        int withColorFlag = baseFlags | LocalFolderTags.FLAG_DIALOG_FILTER_COLOR;

        assertEquals(4, LocalFolderTags.extractOutgoingColor(withColorFlag, 4));
        assertEquals(0, LocalFolderTags.extractOutgoingColor(withColorFlag, 0));
        assertEquals(LocalFolderTags.COLOR_NONE, LocalFolderTags.extractOutgoingColor(baseFlags, 4));
        assertEquals(LocalFolderTags.COLOR_NONE, LocalFolderTags.extractOutgoingColor(withColorFlag, -1));

        assertEquals(baseFlags, LocalFolderTags.stripColorFlag(withColorFlag));
        assertEquals(withColorFlag, LocalFolderTags.applyColorFlag(baseFlags, 3));
        assertEquals(baseFlags, LocalFolderTags.applyColorFlag(withColorFlag, LocalFolderTags.COLOR_NONE));
    }

    @Test
    public void excludesNonPositiveAndAutoCategoryFilterIds() {
        assertFalse(LocalFolderTags.isColorEligibleFilterId(0));
        assertFalse(LocalFolderTags.isColorEligibleFilterId(-5));
        for (int id = 9001; id <= 9008; id++) {
            assertFalse("Expected reserved id excluded: " + id, LocalFolderTags.isColorEligibleFilterId(id));
        }
        assertTrue(LocalFolderTags.isColorEligibleFilterId(2));
        assertTrue(LocalFolderTags.isColorEligibleFilterId(255));
    }

    @Test
    public void computeHydratedInMemoryColorHydratesUnsetWhilePreservingOverridesAndExisting() {
        Map<Integer, Integer> local = LocalFolderTags.parseColorMap("2:5,3:-1");
        assertEquals(5, LocalFolderTags.computeHydratedInMemoryColor(2, -1, local));
        assertEquals(5, LocalFolderTags.computeHydratedInMemoryColor(2, 1, local));
        assertEquals(-1, LocalFolderTags.computeHydratedInMemoryColor(3, 4, local));
        assertEquals(6, LocalFolderTags.computeHydratedInMemoryColor(4, 6, local));
        assertEquals(
                LocalFolderTags.defaultColorForFilterId(5),
                LocalFolderTags.computeHydratedInMemoryColor(5, -1, local));
        assertEquals(
                LocalFolderTags.defaultColorForFilterId(6),
                LocalFolderTags.computeHydratedInMemoryColor(6, -1, Collections.emptyMap()));
    }
}
