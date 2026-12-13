package com.magiii.televipnext.ui;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RestartTrampolineActivityTest {

    @Test
    public void hyperOsRestartUsesLongerHandoffDelay() {
        assertTrue(RestartTrampolineActivity.isHyperOsOrMiui("Xiaomi", "Redmi"));
        assertTrue(RestartTrampolineActivity.isHyperOsOrMiui("Xiaomi", "POCO"));
        assertFalse(RestartTrampolineActivity.isHyperOsOrMiui("Google", "google"));
        assertTrue(RestartTrampolineActivity.resolveKillDelayMs("Xiaomi", "Redmi")
                > RestartTrampolineActivity.resolveKillDelayMs("Google", "Pixel"));
    }
}
