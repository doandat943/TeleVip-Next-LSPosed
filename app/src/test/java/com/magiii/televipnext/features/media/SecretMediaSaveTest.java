package com.magiii.televipnext.features.media;

import org.junit.After;
import org.junit.Test;

import java.io.File;
import java.lang.reflect.Method;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SecretMediaSaveTest {

    @After
    public void tearDown() {
        SecretMediaSave.clearCachedSecretPathsForTest();
    }

    @SuppressWarnings("unused")
    private static class FakeMedia {
        int ttl_seconds;
    }

    @SuppressWarnings("unused")
    private static class FakeMessage {
        int ttl;
        FakeMedia media;
    }

    @SuppressWarnings("unused")
    private static class FakeMessageObjectBoth {
        boolean isSecret() { return false; }
        boolean isSecretMedia() { return true; }
    }

    @SuppressWarnings("unused")
    private static class FakeMessageObjectMerged {
        boolean l4() { return true; }
    }

    @Test
    public void clearsBothLegacyTtlAndModernMediaTtlSecondsWhenSaveEnabled() {
        FakeMessage msg = new FakeMessage();
        msg.ttl = 10;
        msg.media = new FakeMedia();
        msg.media.ttl_seconds = 30;

        assertTrue(SecretMediaSave.clearSecretTtlWithNames(msg, "ttl", "media", "ttl_seconds", true, false));
        assertEquals(0, msg.ttl);
        assertEquals(0, msg.media.ttl_seconds);

        // Modern timed photo: message.ttl == 0, only media.ttl_seconds > 0
        msg.ttl = 0;
        msg.media.ttl_seconds = 15;
        assertTrue(SecretMediaSave.clearSecretTtlWithNames(msg, "ttl", "media", "ttl_seconds", true, false));
        assertEquals(0, msg.media.ttl_seconds);
    }

    @Test
    public void preventOnlyClearsViewOnceTtlWithoutTouchingTimedCountdown() {
        FakeMessage timed = new FakeMessage();
        timed.ttl = 0;
        timed.media = new FakeMedia();
        timed.media.ttl_seconds = 10;

        assertFalse(SecretMediaSave.clearSecretTtlWithNames(timed, "ttl", "media", "ttl_seconds", false, true));
        assertEquals(10, timed.media.ttl_seconds);

        FakeMessage viewOnce = new FakeMessage();
        viewOnce.ttl = 0;
        viewOnce.media = new FakeMedia();
        viewOnce.media.ttl_seconds = SecretMediaSave.VIEW_ONCE_TTL;

        assertTrue(SecretMediaSave.clearSecretTtlWithNames(viewOnce, "ttl", "media", "ttl_seconds", false, true));
        assertEquals(0, viewOnce.media.ttl_seconds);
    }

    @Test
    public void clearSecretTtlHandlesNullAndZeroSafely() {
        assertFalse(SecretMediaSave.clearSecretTtlWithNames(null, "ttl", "media", "ttl_seconds", true, true));

        FakeMessage clean = new FakeMessage();
        clean.ttl = 0;
        clean.media = null;
        assertFalse(SecretMediaSave.clearSecretTtlWithNames(clean, "ttl", "media", "ttl_seconds", true, true));
        assertFalse(SecretMediaSave.clearSecretTtlWithNames(clean, "ttl", "media", "ttl_seconds", false, false));
    }

    @Test
    public void findSecretZeroArgMethodsDeduplicatesSameNameAndFindsDistinctOverloads() {
        List<Method> both = SecretMediaSave.findSecretZeroArgMethods(
                FakeMessageObjectBoth.class, "isSecret", "isSecretMedia");
        assertEquals(2, both.size());

        List<Method> merged = SecretMediaSave.findSecretZeroArgMethods(
                FakeMessageObjectMerged.class, "l4", "l4");
        assertEquals(1, merged.size());
        assertEquals("l4", merged.get(0).getName());

        assertTrue(SecretMediaSave.findSecretZeroArgMethods(null, "isSecret").isEmpty());
    }

    @SuppressWarnings("unused")
    private static class FakeByteDiscRunnable {
        final byte a;
        FakeByteDiscRunnable(byte a) { this.a = a; }
    }

    @SuppressWarnings("unused")
    private static class FakeIntDiscRunnable {
        final int tag;
        FakeIntDiscRunnable(int tag) { this.tag = tag; }
    }

    @Test
    public void hasSecretTtlDetectsLegacyAndModernFields() {
        FakeMessage msg = new FakeMessage();
        assertFalse(SecretMediaSave.hasSecretTtlWithNames(msg, "ttl", "media", "ttl_seconds"));

        msg.media = new FakeMedia();
        msg.media.ttl_seconds = SecretMediaSave.VIEW_ONCE_TTL;
        assertTrue(SecretMediaSave.hasSecretTtlWithNames(msg, "ttl", "media", "ttl_seconds"));

        msg.media.ttl_seconds = 0;
        msg.ttl = 15;
        assertTrue(SecretMediaSave.hasSecretTtlWithNames(msg, "ttl", "media", "ttl_seconds"));
    }

    @Test
    public void cachedSecretPathsIsolatesAccountsAndBoundsCapacity() {
        SecretMediaSave.clearCachedSecretPathsForTest();
        File f0 = new File("/tmp/a0_m1.jpg");
        File f1 = new File("/tmp/a1_m1.jpg");
        SecretMediaSave.putCachedSecretPath(0, 1, f0);
        SecretMediaSave.putCachedSecretPath(1, 1, f1);

        assertEquals(f0, SecretMediaSave.getCachedSecretPath(0, 1));
        assertEquals(f1, SecretMediaSave.getCachedSecretPath(1, 1));
        assertNull(SecretMediaSave.getCachedSecretPath(0, 999));

        for (int i = 10; i < 90; i++) {
            SecretMediaSave.putCachedSecretPath(0, i, new File("/tmp/m_" + i + ".jpg"));
        }
        assertNull(SecretMediaSave.getCachedSecretPath(0, 10));
        assertEquals(new File("/tmp/m_89.jpg"), SecretMediaSave.getCachedSecretPath(0, 89));
        SecretMediaSave.clearCachedSecretPathsForTest();
    }

    @Test
    public void preventMediaMatchesDiscriminatorHandlesByteIntAndEmpty() {
        FakeByteDiscRunnable rByte = new FakeByteDiscRunnable((byte) 2);
        assertTrue(KeepDisappearingMedia.matchesDiscriminator(rByte, "a:2"));
        assertFalse(KeepDisappearingMedia.matchesDiscriminator(rByte, "a:3"));
        assertTrue(KeepDisappearingMedia.matchesDiscriminator(rByte, ""));
        assertTrue(KeepDisappearingMedia.matchesDiscriminator(rByte, null));
        assertFalse(KeepDisappearingMedia.matchesDiscriminator(null, "a:2"));

        FakeIntDiscRunnable rInt = new FakeIntDiscRunnable(7);
        assertTrue(KeepDisappearingMedia.matchesDiscriminator(rInt, "tag:7"));
        assertFalse(KeepDisappearingMedia.matchesDiscriminator(rInt, "tag:1"));
        assertFalse(KeepDisappearingMedia.matchesDiscriminator(rInt, "missing:7"));
    }

    @Test
    public void negativeSecretChatMessageIdsAreCachedAndViewOnceTtlClearsOnlyOnSave() {
        SecretMediaSave.clearCachedSecretPathsForTest();
        File secretFile = new File("/tmp/secret_neg.jpg");
        SecretMediaSave.putCachedSecretPath(0, -42, secretFile);
        assertEquals(secretFile, SecretMediaSave.getCachedSecretPath(0, -42));
        assertNull(SecretMediaSave.getCachedSecretPath(0, 0));
        SecretMediaSave.clearCachedSecretPathsForTest();

        assertFalse(SecretMediaSave.shouldClearViewOnceTtlBeforeOpen(false, true));
        assertTrue(SecretMediaSave.shouldClearViewOnceTtlBeforeOpen(true, true));
        assertTrue(SecretMediaSave.shouldClearViewOnceTtlBeforeOpen(true, false));
        assertFalse(SecretMediaSave.shouldClearViewOnceTtlBeforeOpen(false, false));
    }
}
