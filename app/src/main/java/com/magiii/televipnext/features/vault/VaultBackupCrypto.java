package com.magiii.televipnext.features.vault;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.CipherOutputStream;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Pure-Java authenticated encryption envelope ({@code TVNV1\0}) for portable password-protected
 * TeleVip Next Vault backups.
 * <p>
 * Layout (40-byte header bound in full as GCM AAD, big-endian):
 * <ul>
 *     <li>0..5 (6 bytes): Magic {@code "TVNV1\0"}</li>
 *     <li>6 (1 byte): Format version ({@code 1})</li>
 *     <li>7 (1 byte): KDF algorithm ID ({@code 1} = PBKDF2WithHmacSHA256)</li>
 *     <li>8..11 (4 bytes): PBKDF2 iteration count ({@code 100,000})</li>
 *     <li>12..27 (16 bytes): Random KDF salt</li>
 *     <li>28..39 (12 bytes): Random AES-GCM IV</li>
 *     <li>40..EOF: AES-256-GCM ciphertext + 16-byte authentication tag</li>
 * </ul>
 * Decryption streams explicitly through {@link Cipher#update} and {@link Cipher#doFinal()} rather
 * than {@code CipherInputStream} so tag verification failures always raise {@link DecryptionFailedException}.
 */
public final class VaultBackupCrypto {

    public static final byte[] MAGIC = {'T', 'V', 'N', 'V', '1', 0x00};
    public static final byte VERSION_1 = 1;
    public static final byte KDF_PBKDF2_SHA256 = 1;
    public static final int DEFAULT_ITERATIONS = 100_000;
    static final int MIN_ITERATIONS = 10_000;
    static final int MAX_ITERATIONS = 2_000_000;

    static final int SALT_LEN = 16;
    static final int IV_LEN = 12;
    public static final int HEADER_LEN = MAGIC.length + 1 + 1 + 4 + SALT_LEN + IV_LEN; // 40 bytes
    private static final int KEY_BITS = 256;
    private static final int GCM_TAG_BITS = 128;
    private static final int IO_BUF_BYTES = 16 * 1024;

    private static final SecureRandom RNG = new SecureRandom();

    /**
     * Raised when an encrypted backup fails authentication (wrong password or corrupted/tampered data)
     * or has a malformed/unsupported crypto header.
     */
    public static final class DecryptionFailedException extends IOException {
        public DecryptionFailedException(String message) {
            super(message);
        }

        public DecryptionFailedException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private VaultBackupCrypto() {}

    public static boolean hasEncryptedMagic(byte[] prefix, int len) {
        if (prefix == null || len < MAGIC.length) return false;
        for (int i = 0; i < MAGIC.length; i++) {
            if (prefix[i] != MAGIC[i]) return false;
        }
        return true;
    }

    /**
     * Writes the 40-byte authenticated header directly to {@code rawOut} and returns a wrapping stream
     * whose {@code close()} finalizes and flushes the AES-GCM tag without closing {@code rawOut}.
     */
    public static OutputStream wrapEncryptingStream(OutputStream rawOut, char[] password) throws IOException {
        if (rawOut == null) throw new IOException("Output stream is null");
        if (password == null || password.length == 0) {
            throw new IOException("Encryption password must not be empty");
        }

        byte[] salt = new byte[SALT_LEN];
        byte[] iv = new byte[IV_LEN];
        RNG.nextBytes(salt);
        RNG.nextBytes(iv);

        byte[] header = buildHeader(DEFAULT_ITERATIONS, salt, iv);
        rawOut.write(header);
        rawOut.flush();

        byte[] keyBytes = deriveKey(password, salt, DEFAULT_ITERATIONS);
        try {
            Cipher cipher = initCipher(Cipher.ENCRYPT_MODE, keyBytes, iv, header);
            return new BufferedOutputStream(
                    new CipherOutputStream(new NonClosingOutputStream(rawOut), cipher),
                    8192);
        } catch (GeneralSecurityException e) {
            throw new IOException("Failed to initialize Vault encryption cipher", e);
        } finally {
            Arrays.fill(keyBytes, (byte) 0);
        }
    }

    /**
     * Decrypts an encrypted Vault backup stream into a temporary file inside {@code tempDir} (or system temp)
     * with full GCM tag verification before returning. Deletes any partial temp file on failure.
     */
    public static File decryptToTempFile(InputStream in, char[] password, File tempDir) throws IOException {
        File dir = tempDir;
        if (dir != null && !dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        File outFile = File.createTempFile("vault_dec_", ".tmp", (dir != null && dir.isDirectory()) ? dir : null);
        boolean success = false;
        try {
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                decryptToStream(in, password, fos);
                fos.flush();
            }
            success = true;
            return outFile;
        } finally {
            if (!success) {
                deleteFileQuietly(outFile);
            }
        }
    }

    /**
     * Decrypts an encrypted Vault backup stream directly into an in-memory byte array with strict
     * GCM tag verification. Primarily used by unit tests and small payloads.
     */
    public static byte[] decryptToBytes(InputStream in, char[] password) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        decryptToStream(in, password, baos);
        return baos.toByteArray();
    }

    private static void decryptToStream(InputStream in, char[] password, OutputStream out) throws IOException {
        if (in == null) throw new DecryptionFailedException("Input stream is null");
        if (password == null || password.length == 0) {
            throw new DecryptionFailedException("Missing decryption password");
        }

        byte[] header = new byte[HEADER_LEN];
        int headerRead = readFully(in, header);
        if (headerRead < HEADER_LEN) {
            throw new DecryptionFailedException("Truncated Vault crypto header");
        }
        if (!hasEncryptedMagic(header, HEADER_LEN)) {
            throw new DecryptionFailedException("Invalid Vault crypto magic");
        }

        ByteBuffer bb = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN);
        bb.position(MAGIC.length);
        byte version = bb.get();
        byte kdfId = bb.get();
        int iterations = bb.getInt();
        if (version != VERSION_1 || kdfId != KDF_PBKDF2_SHA256) {
            throw new DecryptionFailedException("Unsupported Vault crypto parameters");
        }
        if (iterations < MIN_ITERATIONS || iterations > MAX_ITERATIONS) {
            throw new DecryptionFailedException("Out-of-bounds KDF iteration count");
        }

        byte[] salt = new byte[SALT_LEN];
        byte[] iv = new byte[IV_LEN];
        bb.get(salt);
        bb.get(iv);

        byte[] keyBytes = deriveKey(password, salt, iterations);
        Cipher cipher;
        try {
            cipher = initCipher(Cipher.DECRYPT_MODE, keyBytes, iv, header);
        } catch (GeneralSecurityException e) {
            throw new DecryptionFailedException("Failed to initialize decryption cipher", e);
        } finally {
            Arrays.fill(keyBytes, (byte) 0);
        }

        byte[] inBuf = new byte[IO_BUF_BYTES];
        try {
            int n;
            while ((n = in.read(inBuf)) != -1) {
                if (n > 0) {
                    byte[] plain = cipher.update(inBuf, 0, n);
                    if (plain != null && plain.length > 0) {
                        out.write(plain);
                    }
                }
            }
            byte[] finalPlain = cipher.doFinal();
            if (finalPlain != null && finalPlain.length > 0) {
                out.write(finalPlain);
            }
        } catch (AEADBadTagException e) {
            throw new DecryptionFailedException("Wrong password or corrupted encrypted backup", e);
        } catch (GeneralSecurityException e) {
            throw new DecryptionFailedException("Vault decryption failed", e);
        }
    }

    private static byte[] buildHeader(int iterations, byte[] salt, byte[] iv) {
        ByteBuffer bb = ByteBuffer.allocate(HEADER_LEN).order(ByteOrder.BIG_ENDIAN);
        bb.put(MAGIC);
        bb.put(VERSION_1);
        bb.put(KDF_PBKDF2_SHA256);
        bb.putInt(iterations);
        bb.put(salt, 0, SALT_LEN);
        bb.put(iv, 0, IV_LEN);
        return bb.array();
    }

    private static byte[] deriveKey(char[] password, byte[] salt, int iterations) throws IOException {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, KEY_BITS);
        try {
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return skf.generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IOException("PBKDF2WithHmacSHA256 unavailable", e);
        } finally {
            spec.clearPassword();
        }
    }

    private static Cipher initCipher(int opMode, byte[] keyBytes, byte[] iv, byte[] headerAad)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        SecretKeySpec keySpec = new SecretKeySpec(keyBytes, "AES");
        GCMParameterSpec gcmSpec = new GCMParameterSpec(GCM_TAG_BITS, iv);
        cipher.init(opMode, keySpec, gcmSpec);
        cipher.updateAAD(headerAad);
        return cipher;
    }

    private static int readFully(InputStream in, byte[] dst) throws IOException {
        int off = 0;
        while (off < dst.length) {
            int n = in.read(dst, off, dst.length - off);
            if (n == -1) break;
            off += n;
        }
        return off;
    }

    private static void deleteFileQuietly(File file) {
        if (file == null) return;
        try {
            if (file.exists() && !file.delete()) {
                file.deleteOnExit();
            }
        } catch (Throwable ignored) {}
    }

    private static final class NonClosingOutputStream extends FilterOutputStream {
        private boolean closed = false;

        NonClosingOutputStream(OutputStream out) {
            super(out);
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            out.write(b, off, len);
        }

        @Override
        public void close() throws IOException {
            if (!closed) {
                closed = true;
                out.flush();
            }
        }
    }
}
