package com.magiii.televipnext.design.ui;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.design.uikit.UiOptionSpec;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Pure-JVM verification that {@link DesignStudioSheet#resolveTabForOption(String)} routes every
 * tab key and registered {@link UiOptionSpec} to its exact tab index without touching Android APIs.
 */
public class DesignStudioRoutingTest {

    @Test
    public void nullAndEmptyDefaultToStyleTab() {
        assertEquals(0, DesignStudioSheet.resolveTabForOption(null));
        assertEquals(0, DesignStudioSheet.resolveTabForOption(""));
    }

    @Test
    public void tabKeysAndLiquidGlassAliasRouteToExactTabs() {
        assertEquals(0, DesignStudioSheet.resolveTabForOption(Keys.DesignTabStyle));
        assertEquals(1, DesignStudioSheet.resolveTabForOption(Keys.DesignTabWallpapers));
        assertEquals(2, DesignStudioSheet.resolveTabForOption(Keys.DesignTabAtmosphere));
        assertEquals(3, DesignStudioSheet.resolveTabForOption(Keys.DesignTabGlass));
        assertEquals(3, DesignStudioSheet.resolveTabForOption(Keys.LiquidGlass));
        assertEquals(2, DesignStudioSheet.resolveTabForOption(Keys.DesignTabAtmosphere.toLowerCase()));
    }

    @Test
    public void everyDeclaredDesignStudioOptionMapsToValidTabAndUnknownReturnsNegativeOne() {
        assertTrue(DesignStudioSheet.SPEC.options.size() >= 29);
        for (UiOptionSpec opt : DesignStudioSheet.SPEC.options) {
            int tab = DesignStudioSheet.resolveTabForOption(opt.id);
            assertTrue("Expected valid tab 0..3 for " + opt.id + ", got " + tab,
                    tab >= 0 && tab <= 3);
        }
        assertEquals(-1, DesignStudioSheet.resolveTabForOption("UnknownNonExistentOptionKey"));
    }
}
