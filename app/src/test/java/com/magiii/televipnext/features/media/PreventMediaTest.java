package com.magiii.televipnext.features.media;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PreventMediaTest {

    @Test
    public void burnAfterReadingSplitModeControlsReceiptsAndLocalDestructionIndependently() {
        // Both off -> normal Telegram behavior
        assertFalse(PreventMedia.shouldBlockReadReceipt(false, false));
        assertFalse(PreventMedia.shouldBlockLocalDestruction(false, false));

        // PreventMedia only -> block both read receipt and local destruction
        assertTrue(PreventMedia.shouldBlockReadReceipt(true, false));
        assertTrue(PreventMedia.shouldBlockLocalDestruction(true, false));

        // ReportViewedKeepLocal ON -> allow read receipt to sender, STILL block local destruction
        assertFalse(PreventMedia.shouldBlockReadReceipt(true, true));
        assertTrue(PreventMedia.shouldBlockLocalDestruction(true, true));
        assertFalse(PreventMedia.shouldBlockReadReceipt(false, true));
        assertTrue(PreventMedia.shouldBlockLocalDestruction(false, true));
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
                PreventMedia.resolveEmptyMessagesMediaMethod(
                        FakeStorageMappedLambda.class, "lambda$emptyMessagesMedia$9"));
        assertEquals("emptyMessagesMedia",
                PreventMedia.resolveEmptyMessagesMediaMethod(
                        FakeStorageUnobfuscated.class, "emptyMessagesMediaLambda"));
        assertEquals("emptyMessagesMedia",
                PreventMedia.resolveEmptyMessagesMediaMethod(
                        FakeStorageUnobfuscated.class, "missingObfuscatedName"));
        assertNull(PreventMedia.resolveEmptyMessagesMediaMethod(Object.class, "emptyMessagesMediaLambda"));
        assertNull(PreventMedia.resolveEmptyMessagesMediaMethod(null, "a"));
    }
}
