package com.magiii.televipnext.features.media;

import android.view.WindowManager;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RemoveContentSavingTest {

    @Test
    public void stripFlagSecureClearsOnlySecureBitAndPreservesOtherFlags() {
        int secure = WindowManager.LayoutParams.FLAG_SECURE;
        int other = WindowManager.LayoutParams.FLAG_FULLSCREEN
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;

        assertEquals(0, RemoveContentSaving.stripFlagSecure(secure));
        assertEquals(other, RemoveContentSaving.stripFlagSecure(other | secure));
        assertEquals(other, RemoveContentSaving.stripFlagSecure(other));
        assertEquals(0, RemoveContentSaving.stripFlagSecure(0));
    }

    @Test
    public void stripFlagSecureFromParamsHandlesNullCleanAndSecureParams() {
        assertFalse(RemoveContentSaving.stripFlagSecureFromParams(null));

        WindowManager.LayoutParams clean = new WindowManager.LayoutParams();
        clean.flags = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        assertFalse(RemoveContentSaving.stripFlagSecureFromParams(clean));
        assertEquals(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON, clean.flags);

        WindowManager.LayoutParams secured = new WindowManager.LayoutParams();
        secured.flags = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_SECURE;
        assertTrue(RemoveContentSaving.stripFlagSecureFromParams(secured));
        assertEquals(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON, secured.flags);
        assertEquals(0, secured.flags & WindowManager.LayoutParams.FLAG_SECURE);
    }
}
