package com.magiii.televipnext.features.ai.core;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import com.magiii.televipnext.core.logging.Logger;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Base64;
import java.util.Locale;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Encrypts AI API keys at rest using AndroidKeyStore AES-256-GCM ({@code enc:v1:<iv>:<ct>}).
 * On Android/Dalvik, refuses silent plaintext downgrade on KeyStore errors (throwing so saves
 * never wipe encrypted keys); on host JVM unit tests without AndroidKeyStore, passes plaintext
 * through so pure-JVM tests run deterministically.
 */
public final class AiKeyStore {

    private static final String KEYSTORE_PROVIDER = "AndroidKeyStore";
    private static final String KEY_ALIAS = "televipnext_ai_keys";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final String PREFIX = "enc:v1:";
    private static final int GCM_TAG_BITS = 128;
    private static volatile SecretKey cachedKey;

    private AiKeyStore() {}

    public static String protect(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) return "";
        if (isProtected(plaintext)) return plaintext;
        Throwable failure = null;
        try {
            SecretKey key = getKey(true);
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
                    || c == '+' || c == '/' || c == '=';
            if (!ok) return false;
        }
        return true;
    }

    private static boolean isAndroidRuntime() {
        String vm = System.getProperty("java.vm.name");
        return vm != null && vm.toLowerCase(Locale.ROOT).contains("dalvik");
    }

    static String decryptWithKey(String stored, SecretKey key) throws Exception {
        if (stored == null || stored.isEmpty()) return "";
        if (!stored.startsWith(PREFIX)) return stored;
        if (!isProtected(stored)) return "";
        if (key == null) return null;
        String rest = stored.substring(PREFIX.length());
        int colon = rest.indexOf(':');
        byte[] iv = Base64.getDecoder().decode(rest.substring(0, colon));
        byte[] ct = Base64.getDecoder().decode(rest.substring(colon + 1));
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
        byte[] pt = cipher.doFinal(ct);
        return new String(pt, StandardCharsets.UTF_8);
    }

    /**
     * Decrypts a stored secret, returning {@code ""} for blank/malformed input, plaintext as-is,
     * decrypted plaintext on success, or {@code null} when ciphertext could not be decrypted
     * (so passive saves preserve ciphertext instead of erasing stored secrets).
     */
    static String unprotectStrict(String stored) {
        if (stored == null || stored.isEmpty()) return "";
        if (!stored.startsWith(PREFIX)) return stored;
        if (!isProtected(stored)) return "";
        try {
            return decryptWithKey(stored, getKey(false));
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

    private static SecretKey getKey(boolean create) throws Exception {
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
            if (!create) return null;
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
