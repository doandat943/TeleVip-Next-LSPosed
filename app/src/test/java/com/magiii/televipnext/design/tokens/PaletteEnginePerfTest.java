package com.magiii.televipnext.design.tokens;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.After;
import org.junit.Test;

public class PaletteEnginePerfTest {

    @After
    public void tearDown() {
        PaletteEngine.clearMonetSeedCacheForTest();
    }

    @Test
    public void monetCacheKeyAndSeedColorCopySafety() {
        assertNotEquals(
                PaletteEngine.buildMonetCacheKey(true, 16),
                PaletteEngine.buildMonetCacheKey(false, 16));
        assertNotEquals(
                PaletteEngine.buildMonetCacheKey(true, 16),
                PaletteEngine.buildMonetCacheKey(true, 32));
        assertEquals(
                PaletteEngine.buildMonetCacheKey(false, 32),
                PaletteEngine.buildMonetCacheKey(false, 32));

        int[] first = PaletteEngine.resolveSeedColors(null, true, AccentColor.MONET, null);
        int origAccent = first[0];
        first[0] = 0xDEADBEEF;
        int[] second = PaletteEngine.resolveSeedColors(null, true, AccentColor.MONET, null);
        assertEquals(origAccent, second[0]);
        assertArrayEquals(
                new int[]{AccentColor.MONET.accentLight, AccentColor.MONET.secondaryLight, 0xFFF3F6FC},
                second);
    }
}
