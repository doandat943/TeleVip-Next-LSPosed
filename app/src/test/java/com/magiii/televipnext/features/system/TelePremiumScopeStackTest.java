package com.magiii.televipnext.features.system;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TelePremiumScopeStackTest {

    @Test
    public void nestedMixedPushPopPreservesExactLifoOrder() {
        TelePremium.ScopeBitStack stack = new TelePremium.ScopeBitStack();
        boolean[] pattern = {true, false, true, true, false, false, true};
        for (boolean v : pattern) {
            assertEquals(v, stack.push(v));
        }
        assertEquals(pattern.length, stack.sp);
        for (int i = pattern.length - 1; i >= 0; i--) {
            assertEquals(pattern[i], stack.pop());
        }
        assertEquals(0, stack.sp);
    }

    @Test
    public void deepNestingAcrossWordBoundaryAndOverflowStaysBalanced() {
        TelePremium.ScopeBitStack stack = new TelePremium.ScopeBitStack();
        int total = 140;
        boolean[] recorded = new boolean[total];
        for (int i = 0; i < total; i++) {
            boolean active = (i % 3 == 0) || i == 63 || i == 64 || i == 127 || i == 128;
            boolean pushResult = stack.push(active);
            recorded[i] = pushResult;
            if (i < 128) {
                assertEquals("idx=" + i, active, pushResult);
            } else {
                assertFalse("overflow idx=" + i, pushResult);
            }
        }
        assertEquals(total, stack.sp);
        for (int i = total - 1; i >= 0; i--) {
            assertEquals("pop idx=" + i, recorded[i], stack.pop());
        }
        assertEquals(0, stack.sp);
    }

    @Test
    public void underflowPopIsSafeAndLeavesDepthAtZero() {
        TelePremium.ScopeBitStack stack = new TelePremium.ScopeBitStack();
        assertFalse(stack.pop());
        assertEquals(0, stack.sp);
        assertTrue(stack.push(true));
        assertTrue(stack.pop());
        assertFalse(stack.pop());
        assertEquals(0, stack.sp);
    }

    @Test
    public void reusedSlotsClearPreviousActiveBits() {
        TelePremium.ScopeBitStack stack = new TelePremium.ScopeBitStack();
        for (int i = 0; i < 80; i++) {
            assertTrue(stack.push(true));
        }
        for (int i = 0; i < 80; i++) {
            assertTrue(stack.pop());
        }
        for (int i = 0; i < 80; i++) {
            assertFalse(stack.push(false));
        }
        for (int i = 0; i < 80; i++) {
            assertFalse(stack.pop());
        }
        assertEquals(0, stack.sp);
    }
}
