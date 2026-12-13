package com.magiii.televipnext.features.ai.core;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import com.magiii.televipnext.core.logging.Logger;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Encrypts AI API keys at rest using AndroidKeyStore AES-256-GCM ({@code enc:v1:<iv>:<ct>}),
 * falling back gracefully to plaintext on JVM unit tests or restricted host environments
 * where AndroidKeyStore is unavailable. Transient KeyStore errors never latch a permanent
 * broken state, preventing silent API key loss on subsequent saves.
 */
public final class AiKeyStore {

    private static final String KEYSTORE_PROVIDER = "AndroidKeyStore";
    private static final String KEY_ALIAS = "televipnext_ai_keys";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final String PREFIX = "enc:v1:";
    private static final int GCM_TAG_BITS = 128;
    private static final int GCM_IV_BYTES = 12;
    private static volatile SecretKey cachedKey;

    private AiKeyStore() {}

    public static String protect(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) return "";
        if (isProtected(plaintext)) return plaintext;
        Throwable failure = null;
        try {
            SecretKey key = getOrCreateKey();
            if (key != null) {
                Cipher cipher = Cipher.getInstance(TRANSFORMATION);
                cipher.init(Cipher.ENCRYPT_MODE, key);
                byte[] iv = cipher.getIV();
                byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
                return PREFIX + Base64.getEncoder().encodeToString(iv)
                        + ":" + Base64.getEncoder().encodeToString(ct);
            }
        } catch (Throwable t) {
            cachedKey = null;
            failure = t;
        }
        String errDesc = failure != null ? failure.getClass().getSimpleName() : "missing key";
        if (!isAndroidRuntime()) {
            Logger.w("AiKeyStore: protect fell back to plaintext (" + errDesc + ")");
            return plaintext;
        }
        Logger.w("AiKeyStore: refusing plaintext downgrade (" + errDesc + ")");
        throw new IllegalStateException("AndroidKeyStore encryption unavailable", failure);
    }

    public static boolean isProtected(String value) {
        if (value == null || !value.startsWith(PREFIX)) return false;
        String rest = value.substring(PREFIX.length());
        int colon = rest.indexOf(':');
        if (colon <= 0 || colon + 1 >= rest.length() || rest.indexOf(':', colon + 1) >= 0) {
            return false;
        }
        return isBase64Segment(rest, 0, colon) && isBase64Segment(rest, colon + 1, rest.length());
    }

    private static boolean isBase64Segment(String s, int start, int end) {
        for (int i = start; i < end; i++) {
            char c = s.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z')
                    || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || c == '+' || c == '/' || c == '=' || c == '_' || c == '-';
            if (!ok) return false;
        }
        return true;
    }

    private static boolean isAndroidRuntime() {
        String vm = System.getProperty("java.vm.name");
        return vm != null && vm.toLowerCase(java.util.Locale.ROOT).contains("dalvik");
    }

    public static String encryptWithKey(String plaintext, SecretKey key) throws Exception {
        if (plaintext == null || plaintext.isEmpty()) return "";
        if (isProtected(plaintext)) return plaintext;
        if (key == null) throw new IllegalArgumentException("SecretKey must not be null");
        byte[] iv = new byte[GCM_IV_BYTES];
        new SecureRandom().nextBytes(iv);
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
        byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
        return PREFIX + Base64.getEncoder().encodeToString(iv)
                + ":" + Base64.getEncoder().encodeToString(ct);
    }

    public static String decryptWithKey(String stored, SecretKey key) throws Exception {
        if (stored == null || stored.isEmpty()) return "";
        if (!stored.startsWith(PREFIX)) return stored;
        String rest = stored.substring(PREFIX.length());
        int colon = rest.indexOf(':');
        if (colon <= 0 || colon + 1 >= rest.length()) return "";
        if (key == null) return null;
        byte[] iv = decodeBase64Segment(rest.substring(0, colon));
        byte[] ct = decodeBase64Segment(rest.substring(colon + 1));
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
        byte[] pt = cipher.doFinal(ct);
        return new String(pt, StandardCharsets.UTF_8);
    }

    private static byte[] decodeBase64Segment(String segment) {
        if (segment.indexOf('-') >= 0 || segment.indexOf('_') >= 0) {
            return Base64.getUrlDecoder().decode(segment);
        }
        return Base64.getDecoder().decode(segment);
    }

    /**
     * Decrypts a stored secret, returning {@code ""} only for blank input, plaintext as-is,
     * decrypted plaintext on success, or {@code null} when ciphertext could not be decrypted
     * (so passive saves can preserve the ciphertext instead of erasing stored secrets).
     */
    public static String unprotectStrict(String stored) {
        if (stored == null || stored.isEmpty()) return "";
        if (!stored.startsWith(PREFIX)) return stored;
        String rest = stored.substring(PREFIX.length());
        int colon = rest.indexOf(':');
        if (colon <= 0 || colon + 1 >= rest.length()) return "";
        try {
            SecretKey key = getExistingKey();
            return decryptWithKey(stored, key);
        } catch (Throwable t) {
            cachedKey = null;
            Logger.w("AiKeyStore: unprotect failed (" + t.getClass().getSimpleName() + ")");
            return null;
        }
    }

    public static String unprotectOrKeep(String stored) {
        if (stored == null || stored.isEmpty()) return "";
        String dec = unprotectStrict(stored);
        return dec != null ? dec : stored;
    }

    public static String unprotect(String stored) {
        String dec = unprotectStrict(stored);
        return dec != null ? dec : "";
    }

    private static SecretKey getExistingKey() throws Exception {
        SecretKey k = cachedKey;
        if (k != null) return k;
        synchronized (AiKeyStore.class) {
            if (cachedKey != null) return cachedKey;
            KeyStore ks = KeyStore.getInstance(KEYSTORE_PROVIDER);
            ks.load(null);
            if (!ks.containsAlias(KEY_ALIAS)) return null;
            cachedKey = (SecretKey) ks.getKey(KEY_ALIAS, null);
            return cachedKey;
        }
    }

    private static SecretKey getOrCreateKey() throws Exception {
        SecretKey k = cachedKey;
        if (k != null) return k;
        synchronized (AiKeyStore.class) {
            if (cachedKey != null) return cachedKey;
            KeyStore ks = KeyStore.getInstance(KEYSTORE_PROVIDER);
            ks.load(null);
            if (ks.containsAlias(KEY_ALIAS)) {
                cachedKey = (SecretKey) ks.getKey(KEY_ALIAS, null);
                return cachedKey;
            }
            KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER);
            KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build();
            kg.init(spec);
            cachedKey = kg.generateKey();
            return cachedKey;
        }
    }
}
