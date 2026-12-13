package com.magiii.televipnext.features.ai.core;

import org.junit.Test;

import java.security.GeneralSecurityException;

import javax.crypto.AEADBadTagException;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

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

    @Test
    public void encryptAndDecryptWithKeyRoundTripsWithUniqueIvsAndIdempotency() throws Exception {
        SecretKey key = generateAes256Key();
        String secret = "sk-ant-api03-roundtrip-secret-key";

        String enc1 = AiKeyStore.encryptWithKey(secret, key);
        String enc2 = AiKeyStore.encryptWithKey(secret, key);

        assertTrue(AiKeyStore.isProtected(enc1));
        assertTrue(AiKeyStore.isProtected(enc2));
        assertNotEquals("Each encryption must use a fresh random GCM IV", enc1, enc2);

        assertEquals(secret, AiKeyStore.decryptWithKey(enc1, key));
        assertEquals(secret, AiKeyStore.decryptWithKey(enc2, key));
        assertEquals(enc1, AiKeyStore.encryptWithKey(enc1, key));
        assertEquals("", AiKeyStore.encryptWithKey("", key));
        assertEquals("", AiKeyStore.encryptWithKey(null, key));
        assertEquals("plain-token", AiKeyStore.decryptWithKey("plain-token", key));
    }

    @Test
    public void tamperedCiphertextOrWrongKeyFailsGcmAuthentication() throws Exception {
        SecretKey key = generateAes256Key();
        SecretKey wrongKey = generateAes256Key();
        String enc = AiKeyStore.encryptWithKey("sk-sensitive-12345", key);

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
}
