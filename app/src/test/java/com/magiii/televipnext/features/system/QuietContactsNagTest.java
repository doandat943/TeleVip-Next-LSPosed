package com.magiii.televipnext.features.system;

import android.Manifest;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class QuietContactsNagTest {

    @Test
    public void matchesContactsOnlyPermissionsAndRejectsMixedOrEmpty() {
        assertTrue(QuietContactsNag.isContactsOnlyPermissions(new String[]{
                Manifest.permission.READ_CONTACTS
        }));
        assertTrue(QuietContactsNag.isContactsOnlyPermissions(new String[]{
                Manifest.permission.WRITE_CONTACTS
        }));
        assertTrue(QuietContactsNag.isContactsOnlyPermissions(new String[]{
                Manifest.permission.READ_CONTACTS,
                Manifest.permission.WRITE_CONTACTS
        }));
        assertFalse(QuietContactsNag.isContactsOnlyPermissions(new String[]{
                Manifest.permission.READ_CONTACTS,
                Manifest.permission.CAMERA
        }));
        assertFalse(QuietContactsNag.isContactsOnlyPermissions(new String[0]));
        assertFalse(QuietContactsNag.isContactsOnlyPermissions(null));
    }
}
