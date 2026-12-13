package com.magiii.televipnext.features.media;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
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
}
