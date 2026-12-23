package com.magiii.televipnext.features.ui.peerbadges;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeKind.Glyph;

import org.junit.Test;

public class PeerBadgeRendererPerfTest {

    @Test
    public void cornerBadgeKeyDistinguishesVisualSignature() {
        PeerBadgeRenderer.CornerBadgeKey base =
                PeerBadgeRenderer.buildCornerBadgeKey(Glyph.STAR, 0xFF112233, true, 48f, 4.5f);
        PeerBadgeRenderer.CornerBadgeKey same =
                PeerBadgeRenderer.buildCornerBadgeKey(Glyph.STAR, 0xFF112233, true, 48f, 4.5f);
        PeerBadgeRenderer.CornerBadgeKey diffGlyph =
                PeerBadgeRenderer.buildCornerBadgeKey(Glyph.HEART, 0xFF112233, true, 48f, 4.5f);
        PeerBadgeRenderer.CornerBadgeKey diffColor =
                PeerBadgeRenderer.buildCornerBadgeKey(Glyph.STAR, 0xFF445566, true, 48f, 4.5f);
        PeerBadgeRenderer.CornerBadgeKey diffTheme =
                PeerBadgeRenderer.buildCornerBadgeKey(Glyph.STAR, 0xFF112233, false, 48f, 4.5f);
        PeerBadgeRenderer.CornerBadgeKey diffSize =
                PeerBadgeRenderer.buildCornerBadgeKey(Glyph.STAR, 0xFF112233, true, 45f, 4.5f);

        assertEquals(base, same);
        assertEquals(base.hashCode(), same.hashCode());
        assertNotEquals(base, diffGlyph);
        assertNotEquals(base, diffColor);
        assertNotEquals(base, diffTheme);
        assertNotEquals(base, diffSize);
    }
}
