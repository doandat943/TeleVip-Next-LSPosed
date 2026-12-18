package com.magiii.televipnext.design.uikit;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class UiValuePickerRowTest {

    @Test
    public void clampValue_respectsBoundsAndSentinel() {
        assertEquals(50, UiValuePickerRow.clampValue(50, 10, 500, UiValuePickerRow.NO_SENTINEL));
        assertEquals(10, UiValuePickerRow.clampValue(2, 10, 500, UiValuePickerRow.NO_SENTINEL));
        assertEquals(500, UiValuePickerRow.clampValue(999, 10, 500, UiValuePickerRow.NO_SENTINEL));

        // Sentinel (0 = Unread / All) passes through untouched even when min > 0
        assertEquals(0, UiValuePickerRow.clampValue(0, 10, 500, 0));
        assertEquals(10, UiValuePickerRow.clampValue(3, 10, 500, 0));
    }

    @Test
    public void stepValue_alignsToStepGridAndHandlesSentinelCleanly() {
        // Regular grid stepping
        assertEquals(20, UiValuePickerRow.stepValue(10, +1, 10, 500, 10, UiValuePickerRow.NO_SENTINEL));
        assertEquals(10, UiValuePickerRow.stepValue(10, -1, 10, 500, 10, UiValuePickerRow.NO_SENTINEL));

        // Off-grid custom value (e.g. 23) snaps cleanly up to 30 and down to 20
        assertEquals(30, UiValuePickerRow.stepValue(23, +1, 10, 500, 10, UiValuePickerRow.NO_SENTINEL));
        assertEquals(20, UiValuePickerRow.stepValue(23, -1, 10, 500, 10, UiValuePickerRow.NO_SENTINEL));

        // From sentinel 0 (below min=10): + jumps to min (10), - cannot step further
        assertTrue(UiValuePickerRow.canStep(0, +1, 10, 500, 0));
        assertFalse(UiValuePickerRow.canStep(0, -1, 10, 500, 0));
        assertEquals(10, UiValuePickerRow.stepValue(0, +1, 10, 500, 10, 0));

        // Upper bound clamp
        assertFalse(UiValuePickerRow.canStep(500, +1, 10, 500, 0));
        assertEquals(500, UiValuePickerRow.stepValue(495, +1, 10, 500, 10, 0));
    }

    @Test
    public void parseDirectInput_stripsSeparatorsClampsAndHandlesZeroSentinel() {
        assertEquals(Integer.valueOf(2500), UiValuePickerRow.parseDirectInput("2,500", 50, 10_000, 0, true));
        assertEquals(Integer.valueOf(2500), UiValuePickerRow.parseDirectInput(" 2 500 ", 50, 10_000, 0, true));
        assertEquals(Integer.valueOf(0), UiValuePickerRow.parseDirectInput("0", 50, 10_000, 0, true));
        assertEquals(Integer.valueOf(50), UiValuePickerRow.parseDirectInput("0", 50, 10_000, UiValuePickerRow.NO_SENTINEL, false));
        assertEquals(Integer.valueOf(10_000), UiValuePickerRow.parseDirectInput("99999999", 50, 10_000, 0, true));
        assertNull(UiValuePickerRow.parseDirectInput("", 1, 500, UiValuePickerRow.NO_SENTINEL, false));
        assertNull(UiValuePickerRow.parseDirectInput("abc", 1, 500, UiValuePickerRow.NO_SENTINEL, false));
    }

    @Test
    public void findMatchingPresetIndex_returnsIndexOrNegativeOne() {
        int[] presets = {0, 5, 10, 20, 50};
        assertEquals(0, UiValuePickerRow.findMatchingPresetIndex(0, presets));
        assertEquals(3, UiValuePickerRow.findMatchingPresetIndex(20, presets));
        assertEquals(-1, UiValuePickerRow.findMatchingPresetIndex(17, presets));
        assertEquals(-1, UiValuePickerRow.findMatchingPresetIndex(10, null));
    }
}
