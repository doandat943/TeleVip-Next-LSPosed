package com.magiii.televipnext.embedded;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PackageRenameHookTest {

    private static final String ORIG = "org.telegram.messenger.web";
    private static final String CUR = "org.telegram.messenger.next";

    @Test
    public void rewritePrefixHandlesExactMatchSubprefixAndOverlapGuard() {
        assertEquals(CUR, PackageRenameHook.rewritePrefix(ORIG, ORIG, CUR));
        assertEquals(CUR + ".provider", PackageRenameHook.rewritePrefix(ORIG + ".provider", ORIG, CUR));
        // Overlap guard: already-renamed strings must NOT be prefixed twice
        assertEquals(CUR, PackageRenameHook.rewritePrefix(CUR, ORIG, CUR));
        assertEquals(CUR + ".provider", PackageRenameHook.rewritePrefix(CUR + ".provider", ORIG, CUR));
        String overlap = ORIG + ".next";
        assertEquals(overlap + ".provider", PackageRenameHook.rewritePrefix(overlap + ".provider", ORIG, overlap));
        // Unrelated values stay untouched.
        assertEquals("androidx.car.app.connection",
                PackageRenameHook.rewritePrefix("androidx.car.app.connection", ORIG, CUR));
        assertEquals("org.telegram.messenger.web2.provider",
                PackageRenameHook.rewritePrefix("org.telegram.messenger.web2.provider", ORIG, CUR));
    }

    @Test
    public void rewriteUriStringHandlesContentPackageAndOverlapGuard() {
        assertEquals(
                "content://" + CUR + ".provider/files/a.jpg?x=1",
                PackageRenameHook.rewriteUriString(
                        "content://" + ORIG + ".provider/files/a.jpg?x=1", ORIG, CUR));
        assertEquals(
                "content://" + CUR + ".provider/files/a.jpg",
                PackageRenameHook.rewriteUriString(
                        "content://" + CUR + ".provider/files/a.jpg", ORIG, CUR));
        assertEquals(
                "package:" + CUR,
                PackageRenameHook.rewriteUriString("package:" + ORIG, ORIG, CUR));
        assertEquals(
                "package:" + CUR,
                PackageRenameHook.rewriteUriString("package:" + CUR, ORIG, CUR));
        assertEquals(
                "https://t.me/org.telegram.messenger.web",
                PackageRenameHook.rewriteUriString("https://t.me/org.telegram.messenger.web", ORIG, CUR));
    }

    @Test
    public void revertNotificationAuthorityRevertsOnlyNotificationProvider() {
        assertEquals(
                ORIG + ".notification_image_provider",
                PackageRenameHook.revertNotificationAuthority(CUR + ".notification_image_provider", ORIG, CUR));
        assertEquals(
                CUR + ".provider",
                PackageRenameHook.revertNotificationAuthority(CUR + ".provider", ORIG, CUR));
    }
}
