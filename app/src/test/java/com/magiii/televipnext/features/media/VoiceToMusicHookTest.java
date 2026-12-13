package com.magiii.televipnext.features.media;

import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import org.junit.After;
import org.junit.Test;

import java.lang.reflect.Field;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class VoiceToMusicHookTest {

    private static final class EqualButDistinctObject {
        private final int id;

        EqualButDistinctObject(int id) {
            this.id = id;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof EqualButDistinctObject && ((EqualButDistinctObject) other).id == id;
        }

        @Override
        public int hashCode() {
            return id;
        }
    }

    @After
    public void tearDown() {
        VoiceToMusicHook.clearSuppressionForTest();
    }

    @Test
    public void outsideGetMessageTypeNeverSuppresses() {
        Object voiceMsg = new Object();
        assertNull(VoiceToMusicHook.currentSuppressionTarget());
        assertFalse(VoiceToMusicHook.shouldSuppressVoice(true, VoiceToMusicHook.currentSuppressionTarget(), voiceMsg));
        assertFalse(VoiceToMusicHook.shouldSuppressVoice(true, null, null));
    }

    @Test
    public void insideGetMessageTypeSuppressesOnlyExactTargetIdentity() {
        EqualButDistinctObject targetMsg = new EqualButDistinctObject(42);
        EqualButDistinctObject equalOtherMsg = new EqualButDistinctObject(42);

        Object token = VoiceToMusicHook.beginSuppression(true, targetMsg, false);
        try {
            assertSame(targetMsg, VoiceToMusicHook.currentSuppressionTarget());
            assertTrue(VoiceToMusicHook.shouldSuppressVoice(true, VoiceToMusicHook.currentSuppressionTarget(), targetMsg));
            assertFalse(VoiceToMusicHook.shouldSuppressVoice(true, VoiceToMusicHook.currentSuppressionTarget(), equalOtherMsg));
        } finally {
            VoiceToMusicHook.endSuppression(token);
        }

        assertNull(VoiceToMusicHook.currentSuppressionTarget());
        assertFalse(VoiceToMusicHook.shouldSuppressVoice(true, VoiceToMusicHook.currentSuppressionTarget(), targetMsg));
    }

    @Test
    public void nestedSuppressionRestoresOuterTargetAndClearsOnExit() {
        Object outerMsg = new Object();
        Object innerMsg = new Object();

        Object outerToken = VoiceToMusicHook.beginSuppression(true, outerMsg, false);
        try {
            assertSame(outerMsg, VoiceToMusicHook.currentSuppressionTarget());
            assertTrue(VoiceToMusicHook.shouldSuppressVoice(true, VoiceToMusicHook.currentSuppressionTarget(), outerMsg));

            Object innerToken = VoiceToMusicHook.beginSuppression(true, innerMsg, false);
            try {
                assertSame(innerMsg, VoiceToMusicHook.currentSuppressionTarget());
                assertTrue(VoiceToMusicHook.shouldSuppressVoice(true, VoiceToMusicHook.currentSuppressionTarget(), innerMsg));
                assertFalse(VoiceToMusicHook.shouldSuppressVoice(true, VoiceToMusicHook.currentSuppressionTarget(), outerMsg));
            } finally {
                VoiceToMusicHook.endSuppression(innerToken);
            }

            assertSame(outerMsg, VoiceToMusicHook.currentSuppressionTarget());
            assertTrue(VoiceToMusicHook.shouldSuppressVoice(true, VoiceToMusicHook.currentSuppressionTarget(), outerMsg));
            assertFalse(VoiceToMusicHook.shouldSuppressVoice(true, VoiceToMusicHook.currentSuppressionTarget(), innerMsg));
        } finally {
            VoiceToMusicHook.endSuppression(outerToken);
        }

        assertNull(VoiceToMusicHook.currentSuppressionTarget());
    }

    @Test
    public void viewOnceAndTtlVoiceMessagesAreNeverSuppressed() {
        assertFalse(VoiceToMusicHook.isProtectedTtl(false, 0, 0));
        assertTrue(VoiceToMusicHook.isProtectedTtl(true, 0, 0));
        assertTrue(VoiceToMusicHook.isProtectedTtl(false, 30, 0));
        assertTrue(VoiceToMusicHook.isProtectedTtl(false, Integer.MAX_VALUE, 0));
        assertTrue(VoiceToMusicHook.isProtectedTtl(false, 0, Integer.MAX_VALUE));

        Object secretVoice = new Object();
        Object token = VoiceToMusicHook.beginSuppression(true, secretVoice, true);
        try {
            assertNull(token);
            assertNull(VoiceToMusicHook.currentSuppressionTarget());
            assertFalse(VoiceToMusicHook.shouldSuppressVoice(true, VoiceToMusicHook.currentSuppressionTarget(), secretVoice));
        } finally {
            VoiceToMusicHook.endSuppression(token);
        }
        assertNull(VoiceToMusicHook.currentSuppressionTarget());
    }

    @Test
    public void disabledFeatureNeverSuppresses() {
        Object voiceMsg = new Object();
        Object token = VoiceToMusicHook.beginSuppression(false, voiceMsg, false);
        try {
            assertNull(token);
            assertNull(VoiceToMusicHook.currentSuppressionTarget());
            assertFalse(VoiceToMusicHook.shouldSuppressVoice(false, voiceMsg, voiceMsg));
        } finally {
            VoiceToMusicHook.endSuppression(token);
        }
    }

    @SuppressWarnings("unused")
    private static final class FakeObfVoiceMedia {
        int b; // obfuscated ttl_seconds
    }

    @SuppressWarnings("unused")
    private static final class FakeObfVoiceOwner {
        Object m; // obfuscated media
    }

    @SuppressWarnings("unused")
    private static final class FakeObfVoiceMsgObj {
        Object messageOwner;
        private final boolean voiceOnce;

        FakeObfVoiceMsgObj(Object owner, boolean voiceOnce) {
            this.messageOwner = owner;
            this.voiceOnce = voiceOnce;
        }

        public boolean isVoiceOnce() {
            return voiceOnce;
        }
    }

    @Test
    public void isViewOnceOrSecretVoiceSupportsObfuscatedTtlAndRawIsVoiceOnceFallback() throws Exception {
        String json = "{"
                + "\"classes\":[],"
                + "\"fields\":["
                + "{\"c\":\"TLRPC$Message\",\"o\":\"media\",\"r\":\"m\"},"
                + "{\"c\":\"TLRPC$MessageMedia\",\"o\":\"ttl_seconds\",\"r\":\"b\"}"
                + "],"
                + "\"methods\":["
                + "{\"c\":\"MessageObject\",\"o\":\"isVoiceOnce\",\"r\":\"x99\"}"
                + "]"
                + "}";
        Field curField = ObfuscationManager.class.getDeclaredField("currentClientData");
        curField.setAccessible(true);
        Object prev = curField.get(null);
        try {
            curField.set(null, ClientObfuscationData.parse(json));

            FakeObfVoiceMedia secretMedia = new FakeObfVoiceMedia();
            secretMedia.b = Integer.MAX_VALUE;
            FakeObfVoiceOwner owner = new FakeObfVoiceOwner();
            owner.m = secretMedia;
            assertTrue(VoiceToMusicHook.isViewOnceOrSecretVoice(new FakeObfVoiceMsgObj(owner, false)));

            FakeObfVoiceMedia normalMedia = new FakeObfVoiceMedia();
            normalMedia.b = 0;
            FakeObfVoiceOwner normalOwner = new FakeObfVoiceOwner();
            normalOwner.m = normalMedia;
            assertFalse(VoiceToMusicHook.isViewOnceOrSecretVoice(new FakeObfVoiceMsgObj(normalOwner, false)));

            // Mapped method x99 absent on FakeObfVoiceMsgObj -> raw isVoiceOnce() fallback detects view-once
            assertTrue(VoiceToMusicHook.isViewOnceOrSecretVoice(new FakeObfVoiceMsgObj(normalOwner, true)));
        } finally {
            curField.set(null, prev);
        }
    }
}
