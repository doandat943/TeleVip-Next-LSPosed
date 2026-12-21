package com.magiii.televipnext.features.media;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class KeepDisappearingMediaTest {

    @SuppressWarnings("unused")
    private static final class FakeStorageUnobfuscated {
        void emptyMessagesMedia(int type, Object mids) {}
    }

    @SuppressWarnings("unused")
    private static final class FakeStorageMappedLambda {
        void lambda$emptyMessagesMedia$9(int a, int b) {}
        void emptyMessagesMedia(int type, Object mids) {}
    }

    @Test
    public void resolveEmptyMessagesMediaMethodSupportsMappedLambdaAndUnobfuscatedFallback() {
        assertEquals("lambda$emptyMessagesMedia$9",
                KeepDisappearingMedia.resolveEmptyMessagesMediaMethod(
                        FakeStorageMappedLambda.class, "lambda$emptyMessagesMedia$9"));
        assertEquals("emptyMessagesMedia",
                KeepDisappearingMedia.resolveEmptyMessagesMediaMethod(
                        FakeStorageUnobfuscated.class, "emptyMessagesMediaLambda"));
        assertEquals("emptyMessagesMedia",
                KeepDisappearingMedia.resolveEmptyMessagesMediaMethod(
                        FakeStorageUnobfuscated.class, "missingObfuscatedName"));
        assertNull(KeepDisappearingMedia.resolveEmptyMessagesMediaMethod(Object.class, "emptyMessagesMediaLambda"));
        assertNull(KeepDisappearingMedia.resolveEmptyMessagesMediaMethod(null, "a"));
    }

    @Test
    public void shouldBlockContentReadProtectsOnlyIncomingUnmarkedSecretOrTrackedMedia() {
        // Enabled + incoming + TTL still present (view-once voice or video note) -> block
        assertTrue(KeepDisappearingMedia.shouldBlockContentRead(true, false, true, false, false));
        // Enabled + incoming + TTL cleared in RAM but tracked (round video race after didPressImage) -> block
        assertTrue(KeepDisappearingMedia.shouldBlockContentRead(true, false, false, true, false));
        // Enabled + incoming + normal non-secret voice/video note -> allow read receipt
        assertFalse(KeepDisappearingMedia.shouldBlockContentRead(true, false, false, false, false));
        // Outgoing -> allow
        assertFalse(KeepDisappearingMedia.shouldBlockContentRead(true, true, true, true, false));
        // Already manually marked viewed -> allow
        assertFalse(KeepDisappearingMedia.shouldBlockContentRead(true, false, true, true, true));
        // Feature disabled -> allow
        assertFalse(KeepDisappearingMedia.shouldBlockContentRead(false, false, true, true, false));
    }
}
