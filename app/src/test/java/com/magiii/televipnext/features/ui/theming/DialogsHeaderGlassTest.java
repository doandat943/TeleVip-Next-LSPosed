package com.magiii.televipnext.features.ui.theming;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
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

    @Test
    public void sizesAndCentersCompactTurritMenuPillsWithoutOverlap() {
        float d = 4.0f;
        int abW = 1440;
        int itemW = Math.round(26f * d);
        int rightMargin = Math.round(16f * d);
        int edgeInset = Math.round(6f * d);
        int checkInset = Math.round(1f * d) * 2;

        // Turrit 1-item, 2-item, and 3-item configurations
        int[] counts = {1, 2, 3};
        int[] expectedPillDp = {46, 88, 130};
        for (int i = 0; i < counts.length; i++) {
            int n = counts[i];
            int span = n * itemW + (n - 1) * rightMargin;
            int pill = DialogsHeaderGlass.computeCompactMenuGlassPillWidthPx(span, itemW, itemW, d);
            assertEquals(Math.round(expectedPillDp[i] * d), pill);

            int adjusted = DialogsHeaderGlass.computeCompactMenuAdjustedItemsWidthPx(span, span, itemW, itemW, d);
            assertEquals(pill + checkInset, adjusted);

            int menuLeft = abW - (span + rightMargin);
            float tx = DialogsHeaderGlass.computeCompactMenuCenteredTranslationX(
                    abW, menuLeft, 0f, span, pill, d);
            assertEquals(0f, tx, 0.01f);

            int pillLeft = abW - pill - edgeInset * 2;
            int pillRight = abW;
            int visibleLeft = pillLeft + edgeInset;
            int visibleRight = pillRight - edgeInset;
            float iconLeft = menuLeft + tx;
            float iconRight = iconLeft + span;
            // All icons sit 10dp inside both left and right visible capsule edges
            assertEquals(10f * d, iconLeft - visibleLeft, 0.01f);
            assertEquals(10f * d, visibleRight - iconRight, 0.01f);
            // Middle pill right edge leaves a clean 6dp gap before the right capsule
            int middlePillRight = abW - (adjusted - checkInset) - edgeInset * 2;
            assertEquals(Math.round(6f * d), visibleLeft - middlePillRight);
        }
    }

    @Test
    public void centersCompactMenuWithNarrowerMarginAndStandardItemsWithCustomMargin() {
        float d = 4.0f;
        int abW = 1440;

        // Compact fork: 2 items, 26dp width, 8dp rightMargin
        int item26 = Math.round(26f * d);
        int margin8 = Math.round(8f * d);
        int span2 = 2 * item26 + margin8;
        int pill2 = DialogsHeaderGlass.computeCompactMenuGlassPillWidthPx(span2, item26, item26, d);
        assertEquals(Math.round(80f * d), pill2);
        int menuLeft2 = abW - (span2 + margin8);
        assertEquals(-Math.round(8f * d),
                DialogsHeaderGlass.computeCompactMenuCenteredTranslationX(abW, menuLeft2, 0f, span2, pill2, d),
                0.01f);

        // Standard width 48dp with custom positive rightMargin 12dp, 2 items
        int item48 = Math.round(48f * d);
        int margin12 = Math.round(12f * d);
        int spanStd = 2 * item48 + margin12;
        int pillStd = DialogsHeaderGlass.computeCompactMenuGlassPillWidthPx(spanStd, item48, item48, d);
        assertEquals(spanStd, pillStd);
        int menuLeftStd = abW - (spanStd + margin12);
        assertEquals(Math.round(6f * d),
                DialogsHeaderGlass.computeCompactMenuCenteredTranslationX(abW, menuLeftStd, 0f, spanStd, pillStd, d),
                0.01f);

        // Non-positive edge cases remain unchanged
        assertEquals(0, DialogsHeaderGlass.computeCompactMenuGlassPillWidthPx(0, item26, item26, d));
        assertEquals(0, DialogsHeaderGlass.computeCompactMenuAdjustedItemsWidthPx(0, span2, item26, item26, d));
        assertEquals(span2, DialogsHeaderGlass.computeCompactMenuAdjustedItemsWidthPx(span2, 0, item26, item26, d));
        assertEquals(0f, DialogsHeaderGlass.computeCompactMenuCenteredTranslationX(abW, menuLeft2, 0f, 0f, pill2, d), 0.01f);
    }
}
