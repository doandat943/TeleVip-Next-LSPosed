package com.magiii.televipnext.features.vault;

import com.magiii.televipnext.features.vault.VaultModels.DeletedEntry;
import com.magiii.televipnext.features.vault.VaultModels.EditedRecord;
import com.magiii.televipnext.features.vault.VaultModels.SecretMediaEntry;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.Random;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class VaultBackupCryptoTest {

    @Test
    public void streamRoundTripSmallAndMultiChunkAndRejectsTamperOrWrongPassword() throws Exception {
        byte[] payload = new byte[96 * 1024 + 137];
        new Random(42L).nextBytes(payload);
        char[] password = "s3cr3t-vault-pass".toCharArray();
        char[] wrongPassword = "wrong-password".toCharArray();

        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (OutputStream enc = VaultBackupCrypto.wrapEncryptingStream(raw, password)) {
            enc.write(payload);
        }
        byte[] blob = raw.toByteArray();
        assertTrue(blob.length > payload.length + VaultBackupCrypto.HEADER_LEN);
        assertTrue(VaultBackupCrypto.hasEncryptedMagic(blob, blob.length));

        // 1. Valid decrypt (in-memory & temp-file)
        assertArrayEquals(payload, VaultBackupCrypto.decryptToBytes(new ByteArrayInputStream(blob), password));
        File tmpDir = Files.createTempDirectory("vault_crypto_test").toFile();
        try {
            File decFile = VaultBackupCrypto.decryptToTempFile(new ByteArrayInputStream(blob), password, tmpDir);
            assertTrue(decFile.isFile());
            byte[] fileBytes = Files.readAllBytes(decFile.toPath());
            assertArrayEquals(payload, fileBytes);
            //noinspection ResultOfMethodCallIgnored
            decFile.delete();

            // 2. Wrong password fails hard
            try {
                VaultBackupCrypto.decryptToTempFile(new ByteArrayInputStream(blob), wrongPassword, tmpDir);
                fail("Expected DecryptionFailedException on wrong password");
            } catch (VaultBackupCrypto.DecryptionFailedException expected) {
                assertFalse(hasNonEmptyTempFiles(tmpDir));
            }

            // 3. 1-bit tamper in AAD header (salt/iv/version) fails hard
            byte[] headerTampered = blob.clone();
            headerTampered[20] ^= 0x01;
            try {
                VaultBackupCrypto.decryptToTempFile(new ByteArrayInputStream(headerTampered), password, tmpDir);
                fail("Expected DecryptionFailedException on header AAD flip");
            } catch (VaultBackupCrypto.DecryptionFailedException expected) {
                assertFalse(hasNonEmptyTempFiles(tmpDir));
            }

            // 4. 1-bit tamper in ciphertext body fails hard
            byte[] bodyTampered = blob.clone();
            bodyTampered[VaultBackupCrypto.HEADER_LEN + 250] ^= 0x01;
            try {
                VaultBackupCrypto.decryptToTempFile(new ByteArrayInputStream(bodyTampered), password, tmpDir);
                fail("Expected DecryptionFailedException on ciphertext bit flip");
            } catch (VaultBackupCrypto.DecryptionFailedException expected) {
                assertFalse(hasNonEmptyTempFiles(tmpDir));
            }

            // 5. 1-bit tamper in GCM tag (last byte) fails hard
            byte[] tagTampered = blob.clone();
            tagTampered[tagTampered.length - 1] ^= 0x01;
            try {
                VaultBackupCrypto.decryptToTempFile(new ByteArrayInputStream(tagTampered), password, tmpDir);
                fail("Expected DecryptionFailedException on GCM tag flip");
            } catch (VaultBackupCrypto.DecryptionFailedException expected) {
                assertFalse(hasNonEmptyTempFiles(tmpDir));
            }
        } finally {
            deleteRecursively(tmpDir);
        }
    }

    @Test
    public void encryptedZipCodecRoundTripRespectsPasswordStates() throws Exception {
        File tmpDir = Files.createTempDirectory("vault_enc_zip_test").toFile();
        try {
            File srcMediaDir = new File(tmpDir, "src");
            File dstMediaDir = new File(tmpDir, "dst");
            assertTrue(srcMediaDir.mkdirs());
            assertTrue(dstMediaDir.mkdirs());

            File secFile = new File(srcMediaDir, "sec.jpg");
            try (FileOutputStream fos = new FileOutputStream(secFile)) {
                fos.write("encrypted-secret-bytes".getBytes(StandardCharsets.UTF_8));
            }

            DeletedEntry del = new DeletedEntry(
                    0, -10011L, 10, 50L, "Alice", "Group",
                    "Deleted text", "", 1700000100L, 1700000200000L, false, null, "");
            EditedRecord edit = new EditedRecord(
                    0, -10011L, 11, 1, 50L, "Alice", "Group",
                    "v1", "v2", 1700000300000L, false, "", "", "");
            SecretMediaEntry secret = new SecretMediaEntry(
                    0, -10011L, 12, 50L, "Alice", "Group",
                    "View once photo", "[Photo]", 5, 1700000400L, 1700000500000L, secFile.getAbsolutePath());

            char[] pw = "encVault99".toCharArray();
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            VaultBackupCodec.ExportResult exp = VaultBackupCodec.exportToEncryptedZip(
                    baos,
                    Collections.singletonList(del),
                    Collections.singletonList(edit),
                    Collections.singletonList(secret),
                    true,
                    null,
                    999L,
                    "@enc_tester",
                    pw);
            assertEquals(1, exp.deletedCount);
            assertEquals(1, exp.editedCount);
            assertEquals(1, exp.secretMediaCount);
            assertEquals(1, exp.mediaFilesPacked);

            byte[] encryptedZip = baos.toByteArray();

            // Locked summary when password omitted
            VaultBackupCodec.BackupSummary locked = VaultBackupCodec.inspectFromStream(
                    new ByteArrayInputStream(encryptedZip));
            assertFalse(locked.validFormat);
            assertTrue(locked.encrypted);
            assertFalse(locked.wrongPassword);

            // Wrong password inspection & import
            VaultBackupCodec.BackupSummary wrongInspect = VaultBackupCodec.inspectFromStream(
                    new ByteArrayInputStream(encryptedZip), "badpw".toCharArray(), tmpDir);
            assertFalse(wrongInspect.validFormat);
            assertTrue(wrongInspect.encrypted);
            assertTrue(wrongInspect.wrongPassword);

            VaultBackupCodec.ImportBundle wrongImport = VaultBackupCodec.importFromStream(
                    new ByteArrayInputStream(encryptedZip), 2, dstMediaDir, "badpw".toCharArray());
            assertFalse(wrongImport.validFormat);
            assertTrue(wrongImport.wrongPassword);

            // Valid inspection & import
            VaultBackupCodec.BackupSummary okInspect = VaultBackupCodec.inspectFromStream(
                    new ByteArrayInputStream(encryptedZip), pw, tmpDir);
            assertTrue(okInspect.validFormat);
            assertTrue(okInspect.encrypted);
            assertFalse(okInspect.wrongPassword);
            assertEquals(1, okInspect.deletedCount);
            assertEquals(1, okInspect.editedCount);
            assertEquals(1, okInspect.secretMediaCount);

            VaultBackupCodec.ImportBundle okImport = VaultBackupCodec.importFromStream(
                    new ByteArrayInputStream(encryptedZip), 2, dstMediaDir, pw);
            assertTrue(okImport.validFormat);
            assertFalse(okImport.wrongPassword);
            assertEquals(1, okImport.deletedEntries.size());
            assertEquals(1, okImport.editedRecords.size());
            assertEquals(1, okImport.secretMediaEntries.size());
            assertEquals(1, okImport.mediaRestoredCount);
            File restoredFile = new File(okImport.secretMediaEntries.get(0).mediaPath);
            assertTrue(restoredFile.exists());
            assertEquals("encrypted-secret-bytes", new String(Files.readAllBytes(restoredFile.toPath()), StandardCharsets.UTF_8));
        } finally {
            deleteRecursively(tmpDir);
        }
    }

    private static boolean hasNonEmptyTempFiles(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return false;
        for (File f : files) {
            if (f.isFile()) return true;
        }
        return false;
    }

    private static void deleteRecursively(File f) {
        if (f == null || !f.exists()) return;
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) deleteRecursively(c);
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
