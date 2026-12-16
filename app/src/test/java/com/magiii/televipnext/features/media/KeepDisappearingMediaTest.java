package com.magiii.televipnext.features.media;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class KeepDisappearingMediaTest {

    @Test
    public void burnAfterReadingSplitModeControlsReceiptsAndLocalDestructionIndependently() {
        // Both off -> normal Telegram behavior
        assertFalse(KeepDisappearingMedia.shouldBlockReadReceipt(false, false));
        assertFalse(KeepDisappearingMedia.shouldBlockLocalDestruction(false, false));

        // KeepDisappearingMedia only -> block both read receipt and local destruction
        assertTrue(KeepDisappearingMedia.shouldBlockReadReceipt(true, false));
        assertTrue(KeepDisappearingMedia.shouldBlockLocalDestruction(true, false));

        // ReportViewedKeepLocal ON -> allow read receipt to sender, STILL block local destruction
        assertFalse(KeepDisappearingMedia.shouldBlockReadReceipt(true, true));
        assertTrue(KeepDisappearingMedia.shouldBlockLocalDestruction(true, true));
        assertFalse(KeepDisappearingMedia.shouldBlockReadReceipt(false, true));
        assertTrue(KeepDisappearingMedia.shouldBlockLocalDestruction(false, true));
    }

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
}
