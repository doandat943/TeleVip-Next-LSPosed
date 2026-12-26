package com.magiii.televipnext.features.ui.theming;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DialogsHeaderGlassTest {

    @Test
    public void disablesGlassMenuCompressionForCompactOrCustomMarginItems() {
        float density = 3.0f;
        // Turrit right-side ActionBarMenu items: 26dp width + 16dp rightMargin
        assertTrue(DialogsHeaderGlass.shouldDisableGlassMenuCompression(
                Math.round(26f * density), 0, Math.round(16f * density), density));
        // Compact width alone (< 40dp)
        assertTrue(DialogsHeaderGlass.shouldDisableGlassMenuCompression(
                Math.round(26f * density), 0, 0, density));
        // Standard width with positive custom margin
        assertTrue(DialogsHeaderGlass.shouldDisableGlassMenuCompression(
                Math.round(48f * density), 0, Math.round(12f * density), density));
        assertTrue(DialogsHeaderGlass.shouldDisableGlassMenuCompression(
                -2 /* WRAP_CONTENT */, Math.round(8f * density), 0, density));

        // Upstream Telegram ActionBarMenu items: 48dp width, 0dp margins (or negative glass margins)
        assertFalse(DialogsHeaderGlass.shouldDisableGlassMenuCompression(
                Math.round(48f * density), 0, 0, density));
        assertFalse(DialogsHeaderGlass.shouldDisableGlassMenuCompression(
                -2 /* WRAP_CONTENT */, 0, 0, density));
        assertFalse(DialogsHeaderGlass.shouldDisableGlassMenuCompression(
                Math.round(48f * density), -Math.round(5f * density), -Math.round(5f * density), density));
    }
}
