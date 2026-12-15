package com.magiii.televipnext.design.uikit;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class UiDesignInsetTest {

    @Test
    public void nullInsetsUsesClampedFallbackTopHeight() {
        assertEquals(84, UiDesign.resolveSystemBarTopInset(null, 84));
        assertEquals(0, UiDesign.resolveSystemBarTopInset(null, 0));
        assertEquals(0, UiDesign.resolveSystemBarTopInset(null, -24));
    }

    @Test
    public void nonNullZeroTopInsetInSplitScreenOrFreeformIsNotOverriddenByFallback() {
        assertEquals(0, UiDesign.selectInsetOrFallback(true, 0, 84));
        assertEquals(0, UiDesign.selectInsetOrFallback(true, 0, 120));
        assertEquals(0, UiDesign.selectInsetOrFallback(true, -8, 84));
    }

    @Test
    public void nonNullPositiveTopInsetTakesPrecedenceOverFallback() {
        // Smaller live inset (e.g. desktop / multi-window caption) is kept instead of max(fallback, inset)
        assertEquals(42, UiDesign.selectInsetOrFallback(true, 42, 84));
        // Taller display cutout inset exceeds status_bar_height fallback
        assertEquals(112, UiDesign.selectInsetOrFallback(true, 112, 84));
    }

    @Test
    public void missingInsetsSelectsFallbackCleanly() {
        assertEquals(72, UiDesign.selectInsetOrFallback(false, 0, 72));
        assertEquals(72, UiDesign.selectInsetOrFallback(false, 99, 72));
        assertEquals(0, UiDesign.selectInsetOrFallback(false, 99, -1));
    }

    @Test
    public void nullBottomInsetsUsesClampedFallback() {
        assertEquals(126, UiDesign.resolveSystemBarBottomInset(null, 126));
        assertEquals(0, UiDesign.resolveSystemBarBottomInset(null, -1));
    }
}
