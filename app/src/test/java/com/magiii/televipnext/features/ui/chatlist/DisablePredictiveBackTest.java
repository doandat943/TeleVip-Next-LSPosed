package com.magiii.televipnext.features.ui.chatlist;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DisablePredictiveBackTest {

    @Test
    public void shouldWrapCallbackRespectsSdkFlagAndCallbackType() {
        assertFalse(DisablePredictiveBack.shouldWrapCallback(33, true, true));
        assertFalse(DisablePredictiveBack.shouldWrapCallback(34, false, true));
        assertFalse(DisablePredictiveBack.shouldWrapCallback(34, true, false));
        assertTrue(DisablePredictiveBack.shouldWrapCallback(34, true, true));
        assertTrue(DisablePredictiveBack.shouldWrapCallback(35, true, true));
    }
}
