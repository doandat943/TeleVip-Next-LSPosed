package com.magiii.televipnext.features.ai.core;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class AiKeyStoreCryptoTest {

    private static SecretKey generateAes256Key() throws Exception {
        KeyGenerator kg = KeyGenerator.getInstance("AES");
        kg.init(256);
        return kg.generateKey();
    }

    private static String encryptForTest(String plaintext, SecretKey key) throws Exception {
        if (plaintext == null || plaintext.isEmpty()) return "";
        if (AiKeyStore.isProtected(plaintext)) return plaintext;
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
        byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
        return "enc:v1:" + Base64.getEncoder().encodeToString(iv)
                + ":" + Base64.getEncoder().encodeToString(ct);
    }

    @Test
    public void encryptAndDecryptWithKeyRoundTripsWithUniqueIvsAndIdempotency() throws Exception {
        SecretKey key = generateAes256Key();
        String secret = "sk-ant-api03-roundtrip-secret-key";

        String enc1 = encryptForTest(secret, key);
        String enc2 = encryptForTest(secret, key);

        assertTrue(AiKeyStore.isProtected(enc1));
        assertTrue(AiKeyStore.isProtected(enc2));
        assertNotEquals("Each encryption must use a fresh random GCM IV", enc1, enc2);

        assertEquals(secret, AiKeyStore.decryptWithKey(enc1, key));
        assertEquals(secret, AiKeyStore.decryptWithKey(enc2, key));
        assertEquals(enc1, encryptForTest(enc1, key));
        assertEquals("", encryptForTest("", key));
        assertEquals("", encryptForTest(null, key));
        assertEquals("plain-token", AiKeyStore.decryptWithKey("plain-token", key));
    }

    @Test
    public void tamperedCiphertextOrWrongKeyFailsGcmAuthentication() throws Exception {
        SecretKey key = generateAes256Key();
        SecretKey wrongKey = generateAes256Key();
        String enc = encryptForTest("sk-sensitive-12345", key);

        int lastColon = enc.lastIndexOf(':');
        String ctPart = enc.substring(lastColon + 1);
        char origLast = ctPart.charAt(0);
        char mutatedChar = origLast == 'A' ? 'B' : 'A';
        String tampered = enc.substring(0, lastColon + 1) + mutatedChar + ctPart.substring(1);

        try {
            AiKeyStore.decryptWithKey(tampered, key);
            fail("Tampered AES-GCM ciphertext must fail tag verification");
        } catch (AEADBadTagException expected) {
            // Expected GCM auth tag mismatch
        }

        try {
            AiKeyStore.decryptWithKey(enc, wrongKey);
            fail("Decrypting with wrong key must fail tag verification");
        } catch (GeneralSecurityException expected) {
            // Expected AEAD failure
        }
    }

    @Test
    public void nullKeyAndUnprotectStrictPreserveUnencryptedAndFailClosedOnCiphertext() throws Exception {
        assertNull(AiKeyStore.decryptWithKey("enc:v1:AAAA:BBBB", null));
        assertEquals("", AiKeyStore.decryptWithKey("enc:v1:malformed", null));

        assertEquals("", AiKeyStore.unprotectStrict(""));
        assertEquals("", AiKeyStore.unprotectStrict(null));
        assertEquals("sk-plain", AiKeyStore.unprotectStrict("sk-plain"));
        assertEquals("", AiKeyStore.unprotectStrict("enc:v1:malformed"));
        assertNull(AiKeyStore.unprotectStrict("enc:v1:AAAA:BBBB"));

        assertFalse(AiKeyStore.isProtected("enc:v1::abc"));
        assertFalse(AiKeyStore.isProtected("enc:v1:abc:"));
        assertFalse(AiKeyStore.isProtected("enc:v1:abc:def!"));
    }

    @Test
    public void aiKeyStoreHandlesPlaintextStrictFailClosedAndPreservationOnJvm() {
        assertFalse(AiKeyStore.isProtected(null));
        assertFalse(AiKeyStore.isProtected("sk-plain"));
        assertFalse(AiKeyStore.isProtected("enc:v1:abc:def\nsk-new"));
        assertFalse(AiKeyStore.isProtected("enc:v1:abc:def:extra"));
        assertTrue(AiKeyStore.isProtected("enc:v1:abc:def"));

        assertEquals("", AiKeyStore.protect(null));
        assertEquals("", AiKeyStore.protect(""));
        assertEquals("enc:v1:abc:def", AiKeyStore.protect("enc:v1:abc:def"));
        // On JVM without AndroidKeyStore, protect falls back cleanly without losing plaintext
        assertEquals("sk-test-1234", AiKeyStore.protect("sk-test-1234"));
        assertEquals("enc:v1:abc:def\nsk-new", AiKeyStore.protect("enc:v1:abc:def\nsk-new"));

        assertEquals("", AiKeyStore.unprotectStrict(null));
        assertEquals("", AiKeyStore.unprotectStrict(""));
        assertEquals("sk-plain", AiKeyStore.unprotectStrict("sk-plain"));
        assertEquals("", AiKeyStore.unprotectStrict("enc:v1:malformed"));
        // Valid-shaped enc:v1 ciphertext returns null on unprotectStrict so passive saves never erase secrets
        assertNull(AiKeyStore.unprotectStrict("enc:v1:AAAA:BBBB"));
        assertEquals("enc:v1:AAAA:BBBB", AiKeyStore.unprotectOrKeep("enc:v1:AAAA:BBBB"));
    }
}
