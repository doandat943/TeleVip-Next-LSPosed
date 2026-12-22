package com.magiii.televipnext.features.media;

import org.junit.After;
import org.junit.Test;

import com.magiii.televipnext.telegram.virtuals.messenger.FileLoader;

import java.io.File;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;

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
        boolean out;
        FakeMedia media;
    }

    @SuppressWarnings("unused")
    private static class FakeMsgObjWithOwner {
        FakeMessage messageOwner;
    }

    @SuppressWarnings("unused")
    private static class FakeFileLoader {
        File getPathToMessage(FakeMessage m) { return null; }
        File getPathToMessage(FakeMessage m, boolean forceCache) { return null; }
        File getPathToMessage(FakeMessage m, boolean forceCache, boolean useExt) { return null; }
        File other(FakeMessage m, int x) { return null; }
        static File staticMethod(FakeMessage m) { return null; }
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
    public void clearsLegacyTtlTimedTtlSecondsAndViewOnceTtl() {
        FakeMessage msg = new FakeMessage();
        msg.ttl = 10;
        msg.media = new FakeMedia();
        msg.media.ttl_seconds = 30;

        assertTrue(SecretMediaSave.clearSecretTtlWithNames(msg, "ttl", "media", "ttl_seconds"));
        assertEquals(0, msg.ttl);
        assertEquals(0, msg.media.ttl_seconds);

        // Modern timed photo: message.ttl == 0, only media.ttl_seconds > 0
        msg.ttl = 0;
        msg.media.ttl_seconds = 15;
        assertTrue(SecretMediaSave.clearSecretTtlWithNames(msg, "ttl", "media", "ttl_seconds"));
        assertEquals(0, msg.media.ttl_seconds);

        // View-once media: media.ttl_seconds == VIEW_ONCE_TTL
        FakeMessage viewOnce = new FakeMessage();
        viewOnce.ttl = 0;
        viewOnce.media = new FakeMedia();
        viewOnce.media.ttl_seconds = SecretMediaSave.VIEW_ONCE_TTL;
        assertTrue(SecretMediaSave.clearSecretTtlWithNames(viewOnce, "ttl", "media", "ttl_seconds"));
        assertEquals(0, viewOnce.media.ttl_seconds);
    }

    @Test
    public void clearSecretTtlHandlesNullAndZeroSafely() {
        assertFalse(SecretMediaSave.clearSecretTtlWithNames(null, "ttl", "media", "ttl_seconds"));

        FakeMessage clean = new FakeMessage();
        clean.ttl = 0;
        clean.media = null;
        assertFalse(SecretMediaSave.clearSecretTtlWithNames(clean, "ttl", "media", "ttl_seconds"));
    }

    @Test
    public void findSecretZeroArgMethodsDeduplicatesSameNameAndOnlyHooksRequestedName() {
        List<Method> mediaOnly = SecretMediaSave.findSecretZeroArgMethods(
                FakeMessageObjectBoth.class, "isSecretMedia");
        assertEquals(1, mediaOnly.size());
        assertEquals("isSecretMedia", mediaOnly.get(0).getName());

        List<Method> merged = SecretMediaSave.findSecretZeroArgMethods(
                FakeMessageObjectMerged.class, "l4", "l4");
        assertEquals(1, merged.size());
        assertEquals("l4", merged.get(0).getName());

        assertTrue(SecretMediaSave.findSecretZeroArgMethods(null, "isSecretMedia").isEmpty());
        assertTrue(SecretMediaSave.findSecretZeroArgMethods(FakeMessageObjectBoth.class, (String) null).isEmpty());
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
    public void cachedSecretPathsIsolatesAccountsDialogsAndBoundsCapacity() {
        SecretMediaSave.clearCachedSecretPathsForTest();
        File f0d1 = new File("/tmp/a0_d1_m1.jpg");
        File f0d2 = new File("/tmp/a0_d2_m1.jpg");
        File f1d1 = new File("/tmp/a1_d1_m1.jpg");
        SecretMediaSave.putCachedSecretPath(0, 100L, 1, f0d1);
        SecretMediaSave.putCachedSecretPath(0, 200L, 1, f0d2);
        SecretMediaSave.putCachedSecretPath(1, 100L, 1, f1d1);

        assertEquals(f0d1, SecretMediaSave.getCachedSecretPath(0, 100L, 1));
        assertEquals(f0d2, SecretMediaSave.getCachedSecretPath(0, 200L, 1));
        assertEquals(f1d1, SecretMediaSave.getCachedSecretPath(1, 100L, 1));
        assertNull(SecretMediaSave.getCachedSecretPath(0, 100L, 999));

        for (int i = 10; i < 90; i++) {
            SecretMediaSave.putCachedSecretPath(0, 100L, i, new File("/tmp/m_" + i + ".jpg"));
        }
        assertNull(SecretMediaSave.getCachedSecretPath(0, 100L, 10));
        assertEquals(new File("/tmp/m_89.jpg"), SecretMediaSave.getCachedSecretPath(0, 100L, 89));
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
    public void negativeSecretChatMessageIdsAreCachedPerDialog() {
        SecretMediaSave.clearCachedSecretPathsForTest();
        long secretA = 0x4000000000000001L;
        long secretB = 0x4000000000000002L;
        File fileA = new File("/tmp/secret_a.jpg");
        File fileB = new File("/tmp/secret_b.jpg");

        SecretMediaSave.putCachedSecretPath(0, secretA, -42, fileA);
        SecretMediaSave.putCachedSecretPath(0, secretB, -42, fileB);
        SecretMediaSave.putCachedSecretPath(0, 0L, -42, new File("/tmp/ignored.jpg"));

        assertEquals(fileA, SecretMediaSave.getCachedSecretPath(0, secretA, -42));
        assertEquals(fileB, SecretMediaSave.getCachedSecretPath(0, secretB, -42));
        assertNull(SecretMediaSave.getCachedSecretPath(0, 0L, -42));
        assertNull(SecretMediaSave.getCachedSecretPath(0, secretA, 0));
        SecretMediaSave.clearCachedSecretPathsForTest();
    }

    @Test
    public void outgoingMessageDetectionAndFileLoaderOverloadDiscovery() {
        FakeMessage outgoing = new FakeMessage();
        outgoing.out = true;
        FakeMessage incoming = new FakeMessage();
        incoming.out = false;

        assertTrue(SecretMediaSave.isOutMessage(outgoing));
        assertFalse(SecretMediaSave.isOutMessage(incoming));
        assertFalse(SecretMediaSave.isOutMessage(null));

        FakeMsgObjWithOwner moOut = new FakeMsgObjWithOwner();
        moOut.messageOwner = outgoing;
        FakeMsgObjWithOwner moIn = new FakeMsgObjWithOwner();
        moIn.messageOwner = incoming;
        assertTrue(SecretMediaSave.isOutMessageObject(moOut));
        assertFalse(SecretMediaSave.isOutMessageObject(moIn));
        assertFalse(SecretMediaSave.isOutMessageObject(null));

        Set<Method> overloads = FileLoader.findPathToMessageOverloads(FakeFileLoader.class, FakeMessage.class);
        assertEquals(3, overloads.size());
        assertTrue(FileLoader.findPathToMessageOverloads(null, FakeMessage.class).isEmpty());
    }
}
