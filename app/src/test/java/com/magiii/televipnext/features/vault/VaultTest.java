package com.magiii.televipnext.features.vault;

import com.magiii.televipnext.features.messages.edits.EditHistorySheet;
import com.magiii.televipnext.features.messages.edits.EditHistory;
import com.magiii.televipnext.features.vault.VaultModels.AccountState;
import com.magiii.televipnext.features.vault.VaultModels.ChatRefItem;
import com.magiii.televipnext.features.vault.VaultModels.DeletedEntry;
import com.magiii.televipnext.features.vault.VaultModels.EditedRecord;
import com.magiii.televipnext.features.vault.VaultModels.ShadowBanItem;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class VaultTest {

    @Test
    public void jsonRoundTripPreservesDeletedAndEditedModules() throws Exception {
        byte[] rawBlob = new byte[]{0x10, 0x20, (byte) 0xFF, 0x00, 0x7F, 0x42};
        DeletedEntry del = new DeletedEntry(
                0, -100999888L, 42, 777111L,
                "Nguyễn \"Văn\" A", "Nhóm Dev\nTeleVip",
                "Xin chào! Line 2 with \\slash and \"quotes\" \uD83D\uDE80",
                "[Photo]", 1_700_000_100L, 1_700_000_250_000L, true, rawBlob, "");

        EditedRecord e1 = new EditedRecord(
                0, -100999888L, 88, 1, 777111L, "Alice", "Nhóm Dev",
                "Original draft", "Second draft", 1_700_000_500_000L, true);
        EditedRecord e2 = new EditedRecord(
                0, -100999888L, 88, 2, 777111L, "Alice", "Nhóm Dev",
                "Second draft", "Final message", 1_700_000_600_000L, true);

        String json = VaultBackupCodec.serializeToJson(
                Collections.singletonList(del), Arrays.asList(e1, e2), false);

        VaultBackupCodec.ImportBundle bundle = VaultBackupCodec.importFromStream(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)), 2, null);

        assertTrue(bundle.validFormat);
        assertEquals(1, bundle.deletedEntries.size());
        assertEquals(2, bundle.editedRecords.size());
        assertEquals(0, bundle.mediaRestoredCount);

        DeletedEntry pDel = bundle.deletedEntries.get(0);
        assertEquals(2, pDel.account);
        assertEquals(-100999888L, pDel.dialogId);
        assertEquals(42, pDel.msgId);
        assertEquals("Nguyễn \"Văn\" A", pDel.senderName);
        assertEquals("Nhóm Dev\nTeleVip", pDel.dialogTitle);
        assertEquals("Xin chào! Line 2 with \\slash and \"quotes\" \uD83D\uDE80", pDel.messageText);
        assertEquals("[Photo]", pDel.mediaSummary);
        assertTrue(pDel.isChannel);
        assertArrayEquals(rawBlob, pDel.rawData);

        EditedRecord pE1 = bundle.editedRecords.get(0);
        assertEquals(2, pE1.account);
        assertEquals(-100999888L, pE1.dialogId);
        assertEquals(88, pE1.msgId);
        assertEquals(1, pE1.version);
        assertEquals("Original draft", pE1.oldText);
        assertEquals("Second draft", pE1.currentText);

        EditedRecord pE2 = bundle.editedRecords.get(1);
        assertEquals(2, pE2.version);
        assertEquals("Final message", pE2.currentText);
    }

    @Test
    public void zipBundleRoundTripPacksAndRestoresMediaTransactionally() throws Exception {
        File tmpRoot = Files.createTempDirectory("televip_vault_zip_test").toFile();
        File srcMediaDir = new File(tmpRoot, "src_media");
        File dstMediaDir = new File(tmpRoot, "dst_media");
        assertTrue(srcMediaDir.mkdirs());
        assertTrue(dstMediaDir.mkdirs());

        try {
            File photo = new File(srcMediaDir, "acc0_-1001_55.jpg");
            byte[] photoBytes = new byte[256];
            Arrays.fill(photoBytes, (byte) 0x3C);
            try (FileOutputStream fos = new FileOutputStream(photo)) {
                fos.write(photoBytes);
            }

            DeletedEntry delWithMedia = new DeletedEntry(
                    0, -1001L, 55, 999L, "Bob", "Secret Chat",
                    "Look at this", "[Photo]", 1_700_000_000L, 1_700_000_100_000L,
                    false, null, photo.getAbsolutePath());
            EditedRecord edit = new EditedRecord(
                    0, -1001L, 56, 1, 999L, "Bob", "Secret Chat",
                    "typo", "fixed", 1_700_000_200_000L, false);

            DeletedEntry invalidDel = new DeletedEntry(0, -1001L, 0, 0L, "", "", "bad", "", 0L, 0L, false, null, "");
            EditedRecord invalidEdit = new EditedRecord(0, 0L, 56, 1, 0L, "", "", "", "", 0L, false);

            ByteArrayOutputStream zipOut = new ByteArrayOutputStream();
            VaultBackupCodec.ExportResult expRes = VaultBackupCodec.exportToZip(
                    zipOut,
                    Arrays.asList(delWithMedia, invalidDel, null),
                    Arrays.asList(edit, invalidEdit, null),
                    true);
            assertEquals(1, expRes.deletedCount);
            assertEquals(1, expRes.editedCount);
            assertEquals(1, expRes.mediaFilesPacked);

            VaultBackupCodec.ImportBundle imported = VaultBackupCodec.importFromStream(
                    new ByteArrayInputStream(zipOut.toByteArray()), 1, dstMediaDir);
            assertTrue(imported.validFormat);
            assertEquals(1, imported.deletedEntries.size());
            assertEquals(1, imported.editedRecords.size());
            assertEquals(1, imported.mediaRestoredCount);

            DeletedEntry restoredDel = imported.deletedEntries.get(0);
            assertEquals(1, restoredDel.account);
            assertFalse(restoredDel.mediaPath.isEmpty());
            File restoredFile = new File(restoredDel.mediaPath);
            assertTrue(restoredFile.isFile());
            assertEquals(dstMediaDir.getCanonicalPath(), restoredFile.getParentFile().getCanonicalPath());
            assertArrayEquals(photoBytes, Files.readAllBytes(restoredFile.toPath()));
        } finally {
            deleteRecursively(tmpRoot);
        }
    }

    @Test
    public void invalidZipDoesNotMutateExistingMediaAndBlocksZipSlip() throws Exception {
        File tmpRoot = Files.createTempDirectory("televip_vault_sec_test").toFile();
        File dstMediaDir = new File(tmpRoot, "media");
        assertTrue(dstMediaDir.mkdirs());

        try {
            File existing = new File(dstMediaDir, "acc0_1_1.jpg");
            byte[] originalBytes = "PROTECTED_EXISTING_MEDIA".getBytes(StandardCharsets.UTF_8);
            try (FileOutputStream fos = new FileOutputStream(existing)) {
                fos.write(originalBytes);
            }

            // Craft malicious ZIP with zip-slip entry, colliding filename, and invalid manifest
            ByteArrayOutputStream badZip = new ByteArrayOutputStream();
            try (ZipOutputStream zos = new ZipOutputStream(badZip)) {
                zos.putNextEntry(new ZipEntry("../escaped.txt"));
                zos.write("pwn".getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();

                zos.putNextEntry(new ZipEntry("media/acc0_1_1.jpg"));
                zos.write("OVERWRITTEN".getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();

                zos.putNextEntry(new ZipEntry("vault.json"));
                zos.write("{\"format\":\"wrong_format\"}".getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }

            VaultBackupCodec.ImportBundle res = VaultBackupCodec.importFromStream(
                    new ByteArrayInputStream(badZip.toByteArray()), 0, dstMediaDir);
            assertFalse(res.validFormat);
            assertFalse(new File(tmpRoot, "escaped.txt").exists());
            assertTrue(existing.isFile());
            assertArrayEquals(originalBytes, Files.readAllBytes(existing.toPath()));

            assertFalse(VaultBackupCodec.isSafeZipEntryPath("../a"));
            assertFalse(VaultBackupCodec.isSafeZipEntryPath("/abs/path"));
            assertFalse(VaultBackupCodec.isSafeZipEntryPath("media\\..\\x"));
            assertTrue(VaultBackupCodec.isSafeZipEntryPath("media/acc0_1_2.jpg"));

            assertNull(VaultMediaStore.sanitizeMediaBasename("../evil.jpg"));
            assertNull(VaultMediaStore.sanitizeMediaBasename(".hidden"));
            assertNull(VaultMediaStore.sanitizeMediaBasename("dir/file.jpg"));
            assertEquals("acc0_-100_12.ogg", VaultMediaStore.sanitizeMediaBasename("acc0_-100_12.ogg"));

            assertFalse(VaultBackupCodec.parseFromJson("", 0, null).validFormat);
            assertFalse(VaultBackupCodec.parseFromJson("{not-json", 0, null).validFormat);
            assertFalse(VaultBackupCodec.parseFromJson("{\"version\":1}", 0, null).validFormat);
        } finally {
            deleteRecursively(tmpRoot);
        }
    }

    @Test
    public void buildVersionEntriesPreservesMultiEditTimelineAndReverts() {
        EditedRecord v1 = new EditedRecord(0, 100L, 5, 1, 100L, "U", "U", "A", "B", 1_700_000_001_000L, false);
        EditedRecord v2 = new EditedRecord(0, 100L, 5, 2, 100L, "U", "U", "B", "A", 1_700_000_002_000L, false);

        // Offline Vault view (no live text supplied -> uses last record's currentText)
        List<EditHistorySheet.VersionEntry> offline = EditHistory.buildVersionEntries(
                Arrays.asList(v1, v2), null, 0L);
        assertEquals(3, offline.size());
        assertEquals("A", offline.get(0).text);
        assertFalse(offline.get(0).isCurrent);
        assertEquals("B", offline.get(1).text);
        assertFalse(offline.get(1).isCurrent);
        assertEquals("A", offline.get(2).text);
        assertTrue(offline.get(2).isCurrent);

        // Live chat view overrides current text cleanly
        List<EditHistorySheet.VersionEntry> live = EditHistory.buildVersionEntries(
                Collections.singletonList(v1), "Live Edited", 1_700_000_009_000L);
        assertEquals(2, live.size());
        assertEquals("A", live.get(0).text);
        assertEquals("Live Edited", live.get(1).text);
        assertTrue(live.get(1).isCurrent);

        // Bounded stream reader enforces cap
        try {
            byte[] payload = "0123456789ABCDEF".getBytes(StandardCharsets.UTF_8);
            assertNotNull(VaultBackupCodec.readUtf8StreamBounded(new ByteArrayInputStream(payload), 32));
            assertNull(VaultBackupCodec.readUtf8StreamBounded(new ByteArrayInputStream(payload), 8));
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }

    @Test
    public void accountStateAndOwnerMetadataRoundTripInZipAndInspect() throws Exception {
        Map<Long, String> excluded = new LinkedHashMap<>();
        excluded.put(-100555L, "Work Chat");
        excluded.put(0L, "Invalid");
        excluded.put(444L, "");

        AccountState state = new AccountState(
                Arrays.asList(-100111L, 222L, -100111L, 0L),
                3,
                excluded,
                Arrays.asList(
                        new ShadowBanItem(998877L, "spam_bot", "Spammer"),
                        new ShadowBanItem(-998877L, "dup", "Dup"),
                        new ShadowBanItem(0L, "zero", "Zero")),
                Arrays.asList(
                        new ChatRefItem(-100777L, "VIP Group"),
                        new ChatRefItem(0L, "Invalid")));

        ByteArrayOutputStream zipOut = new ByteArrayOutputStream();
        VaultBackupCodec.ExportResult exp = VaultBackupCodec.exportToZip(
                zipOut,
                Collections.emptyList(),
                Collections.emptyList(),
                false,
                state,
                123456789L,
                "Alice (@alice)");

        assertEquals(0, exp.deletedCount);
        assertEquals(0, exp.editedCount);
        assertEquals(0, exp.mediaFilesPacked);
        // 2 pins + 1 folder index + 2 excluded + 1 shadow-ban + 1 whitelisted = 7
        assertEquals(7, exp.accountStateCount);

        byte[] zipBytes = zipOut.toByteArray();

        // Read-only inspect detects owner & account state without writing to disk
        VaultBackupCodec.BackupSummary summary = VaultBackupCodec.inspectFromStream(
                new ByteArrayInputStream(zipBytes));
        assertTrue(summary.validFormat);
        assertFalse(summary.isSettingsBackup);
        assertEquals(123456789L, summary.ownerUserId);
        assertEquals("Alice (@alice)", summary.ownerLabel);
        assertEquals(7, summary.accountStateCount);
        assertEquals(7, summary.totalEntries());

        // Full import restores exact AccountState
        VaultBackupCodec.ImportBundle imported = VaultBackupCodec.importFromStream(
                new ByteArrayInputStream(zipBytes), 2, null);
        assertTrue(imported.validFormat);
        assertEquals(123456789L, imported.ownerUserId);
        assertEquals("Alice (@alice)", imported.ownerLabel);
        assertEquals(Arrays.asList(-100111L, 222L), imported.accountState.localPinnedDialogs);
        assertEquals(3, imported.accountState.localAllChatsIndex);
        assertEquals(2, imported.accountState.deletedExcludedChats.size());
        assertEquals("Work Chat", imported.accountState.deletedExcludedChats.get(-100555L));
        assertEquals("444", imported.accountState.deletedExcludedChats.get(444L));
        assertEquals(1, imported.accountState.filterShadowBans.size());
        assertEquals(998877L, imported.accountState.filterShadowBans.get(0).peerId);
        assertEquals("spam_bot", imported.accountState.filterShadowBans.get(0).username);
        assertEquals(1, imported.accountState.filterWhitelistedChats.size());
        assertEquals(-100777L, imported.accountState.filterWhitelistedChats.get(0).dialogId);
        assertEquals("VIP Group", imported.accountState.filterWhitelistedChats.get(0).title);

        // Inspecting a Settings Config JSON flags isSettingsBackup cleanly
        String settingsJson = "{\"format\":\"televipnext_settings\",\"version\":1,\"settings\":{}}";
        VaultBackupCodec.BackupSummary wrong = VaultBackupCodec.inspectFromStream(
                new ByteArrayInputStream(settingsJson.getBytes(StandardCharsets.UTF_8)));
        assertFalse(wrong.validFormat);
        assertTrue(wrong.isSettingsBackup);

        // Unsupported future schema version rejected cleanly
        String futureVault = "{\"format\":\"televipnext_vault\",\"version\":99,\"modules\":{}}";
        assertFalse(VaultBackupCodec.parseFromJson(futureVault, 0, null).validFormat);
        assertFalse(VaultBackupCodec.inspectFromStream(
                new ByteArrayInputStream(futureVault.getBytes(StandardCharsets.UTF_8))).validFormat);
    }

    @Test
    public void crossAccountZipImportNamespacesMediaAndProtectsOtherAccountFiles() throws Exception {
        File tmpRoot = Files.createTempDirectory("televip_vault_cross_acc_test").toFile();
        File srcMediaDir = new File(tmpRoot, "src_media");
        File sharedMediaDir = new File(tmpRoot, "shared_media");
        assertTrue(srcMediaDir.mkdirs());
        assertTrue(sharedMediaDir.mkdirs());

        try {
            // Account 0 already owns acc0_-1001_55.jpg in shared media dir
            File existingAcc0 = new File(sharedMediaDir, "acc0_-1001_55.jpg");
            byte[] acc0Bytes = "ACCOUNT_0_ORIGINAL_MEDIA".getBytes(StandardCharsets.UTF_8);
            try (FileOutputStream fos = new FileOutputStream(existingAcc0)) {
                fos.write(acc0Bytes);
            }

            // Export a ZIP originally from Account 0 with the same dialog/msgId
            File incomingSrc = new File(srcMediaDir, "acc0_-1001_55.jpg");
            byte[] importedBytes = "IMPORTED_BACKUP_MEDIA".getBytes(StandardCharsets.UTF_8);
            try (FileOutputStream fos = new FileOutputStream(incomingSrc)) {
                fos.write(importedBytes);
            }

            DeletedEntry exportedEntry = new DeletedEntry(
                    0, -1001L, 55, 111L, "Sender", "Chat",
                    "hello", "[Photo]", 1_700_000_000L, 1_700_000_100_000L,
                    true, null, incomingSrc.getAbsolutePath());

            ByteArrayOutputStream zipOut = new ByteArrayOutputStream();
            VaultBackupCodec.exportToZip(zipOut, Collections.singletonList(exportedEntry), Collections.emptyList(), true);

            // Import into Account 1 in the shared media dir
            VaultBackupCodec.ImportBundle bundle = VaultBackupCodec.importFromStream(
                    new ByteArrayInputStream(zipOut.toByteArray()), 1, sharedMediaDir);
            assertTrue(bundle.validFormat);
            assertEquals(1, bundle.mediaRestoredCount);

            DeletedEntry restored = bundle.deletedEntries.get(0);
            assertEquals(1, restored.account);
            File restoredFile = new File(restored.mediaPath);
            assertTrue(restoredFile.isFile());
            assertEquals("acc1_-1001_55.jpg", restoredFile.getName());
            assertArrayEquals(importedBytes, Files.readAllBytes(restoredFile.toPath()));

            // Account 0's file MUST remain completely untouched!
            assertTrue(existingAcc0.isFile());
            assertArrayEquals(acc0Bytes, Files.readAllBytes(existingAcc0.toPath()));
        } finally {
            deleteRecursively(tmpRoot);
        }
    }

    @Test
    public void accountStateRoundTripsExtendedJsonFields() throws Exception {
        AccountState state = new AccountState(
                Collections.singletonList(-100111L),
                -1,
                Collections.emptyMap(),
                Collections.emptyList(),
                Collections.emptyList(),
                "{\"items\":[{\"dialogId\":10,\"msgId\":20}]}",
                "{\"tracked\":[{\"id\":99,\"name\":\"VIP\"}]}",
                "{\"hidden\":{\"10\":[21,22]}}");

        ByteArrayOutputStream zipOut = new ByteArrayOutputStream();
        VaultBackupCodec.ExportResult exp = VaultBackupCodec.exportToZip(
                zipOut, Collections.emptyList(), Collections.emptyList(), false, state, 42L, "Tester");
        // 1 pin + 3 extended JSON stores = 4
        assertEquals(4, exp.accountStateCount);

        byte[] zipBytes = zipOut.toByteArray();
        VaultBackupCodec.BackupSummary summary = VaultBackupCodec.inspectFromStream(new ByteArrayInputStream(zipBytes));
        assertTrue(summary.validFormat);
        assertEquals(4, summary.accountStateCount);

        VaultBackupCodec.ImportBundle imported = VaultBackupCodec.importFromStream(
                new ByteArrayInputStream(zipBytes), 0, null);
        assertTrue(imported.validFormat);
        assertEquals("{\"items\":[{\"dialogId\":10,\"msgId\":20}]}", imported.accountState.messageBookmarksJson);
        assertEquals("{\"tracked\":[{\"id\":99,\"name\":\"VIP\"}]}", imported.accountState.specialContactsJson);
        assertEquals("{\"hidden\":{\"10\":[21,22]}}", imported.accountState.localHiddenMessagesJson);
    }

    @Test
    public void twoPhaseStagedImportCommitsDbBeforeMediaAndCleansStaleStagingDirs() throws Exception {
        File tmpRoot = Files.createTempDirectory("televip_vault_twophase_test").toFile();
        File srcDir = new File(tmpRoot, "src");
        File mediaDir = new File(tmpRoot, "media");
        assertTrue(srcDir.mkdirs());
        assertTrue(mediaDir.mkdirs());

        try {
            // Plant an orphaned .vault_import_* directory from a simulated previous crash
            File staleDir = new File(mediaDir, ".vault_import_stale_999");
            assertTrue(staleDir.mkdirs());
            File staleFile = new File(staleDir, "orphan.jpg");
            try (FileOutputStream fos = new FileOutputStream(staleFile)) {
                fos.write("orphan".getBytes(StandardCharsets.UTF_8));
            }

            File srcMedia = new File(srcDir, "acc0_-1002_88.jpg");
            byte[] mediaBytes = "PHASE_COMMIT_MEDIA".getBytes(StandardCharsets.UTF_8);
            try (FileOutputStream fos = new FileOutputStream(srcMedia)) {
                fos.write(mediaBytes);
            }

            DeletedEntry entry = new DeletedEntry(
                    0, -1002L, 88, 7L, "Bob", "Room",
                    "hello", "[Photo]", 1_700_000_000L, 1_700_000_200_000L,
                    true, null, srcMedia.getAbsolutePath());

            ByteArrayOutputStream zipOut = new ByteArrayOutputStream();
            VaultBackupCodec.exportToZip(
                    zipOut, Collections.singletonList(entry), Collections.emptyList(),
                    true, null, 0L, null);
            byte[] zipBytes = zipOut.toByteArray();

            // 1. If DB commit returns false, live mediaDir MUST NOT be mutated and stale staging dir is swept
            VaultBackupCodec.ImportBundle failedCommit = VaultBackupCodec.importFromStreamWithCommit(
                    new ByteArrayInputStream(zipBytes), 0, mediaDir, bundle -> {
                        assertEquals(1, bundle.deletedEntries.size());
                        File plannedTarget = new File(bundle.deletedEntries.get(0).mediaPath);
                        assertFalse("Live media file must not exist before DB commit succeeds", plannedTarget.exists());
                        return false;
                    });
            assertFalse(failedCommit.validFormat);
            assertFalse("Stale .vault_import_* dir must be cleaned", staleDir.exists());
            assertEquals(0, mediaDir.listFiles().length);

            // 2. When DB commit returns true, media is finalized AFTER commit into exact planned path
            VaultBackupCodec.ImportBundle committed = VaultBackupCodec.importFromStreamWithCommit(
                    new ByteArrayInputStream(zipBytes), 0, mediaDir, bundle -> {
                        File plannedTarget = new File(bundle.deletedEntries.get(0).mediaPath);
                        assertFalse("Media must be finalized only after commit returns true", plannedTarget.exists());
                        return true;
                    });
            assertTrue(committed.validFormat);
            assertEquals(1, committed.mediaRestoredCount);
            File finalFile = new File(committed.deletedEntries.get(0).mediaPath);
            assertTrue(finalFile.isFile());
            assertArrayEquals(mediaBytes, Files.readAllBytes(finalFile.toPath()));

            // 3. No leftover .vault_import_* staging dirs remain
            for (File child : mediaDir.listFiles()) {
                assertFalse(child.getName().startsWith(VaultMediaStore.IMPORT_STAGING_PREFIX));
            }
        } finally {
            deleteRecursively(tmpRoot);
        }
    }

    @Test
    public void vaultMediaPathCacheScopesAccountsDialogsAndChannelsSafely() {
        VaultDatabase.clearCachesForTest();
        try {
            VaultDatabase.putMediaPathCache(0, -100555L, 42, true, "/tmp/ch_42.jpg");
            VaultDatabase.putMediaPathCache(0, 999L, 77, false, "/tmp/dm_77.ogg");
            VaultDatabase.putMediaPathCache(1, 999L, 77, false, "/tmp/acc1_dm_77.ogg");
            long secretA = 0x4000000000000001L;
            long secretB = 0x4000000000000002L;
            VaultDatabase.putMediaPathCache(0, secretA, -12, false, "/tmp/secret_a_12.jpg");
            VaultDatabase.putMediaPathCache(0, 0L, -12, false, "/tmp/ignored_zero_dialog.jpg");

            assertEquals("/tmp/ch_42.jpg", VaultDatabase.getCachedMediaPath(0, -100555L, 42, true));
            assertEquals("", VaultDatabase.getCachedMediaPath(0, 0L, 42, true));
            assertEquals("/tmp/dm_77.ogg", VaultDatabase.getCachedMediaPath(0, 999L, 77, false));
            assertEquals("/tmp/dm_77.ogg", VaultDatabase.getCachedMediaPath(0, 0L, 77, false));
            assertEquals("/tmp/acc1_dm_77.ogg", VaultDatabase.getCachedMediaPath(1, 999L, 77, false));
            assertEquals("/tmp/secret_a_12.jpg", VaultDatabase.getCachedMediaPath(0, secretA, -12, false));
            assertEquals("", VaultDatabase.getCachedMediaPath(0, secretB, -12, false));
            assertEquals("", VaultDatabase.getCachedMediaPath(0, 0L, -12, false));

            VaultDatabase.removeMediaPathCache(0, 999L, 77, false);
            assertEquals("", VaultDatabase.getCachedMediaPath(0, 999L, 77, false));
            assertEquals("/tmp/acc1_dm_77.ogg", VaultDatabase.getCachedMediaPath(1, 999L, 77, false));
            VaultDatabase.removeMediaPathCache(0, secretA, -12, false);
            assertEquals("", VaultDatabase.getCachedMediaPath(0, secretA, -12, false));
        } finally {
            VaultDatabase.clearCachesForTest();
        }
    }

    @Test
    public void appendExcludedDialogsClauseHandlesEmptyNullOnlyBoundAndInlineBatches() {
        StringBuilder emptySql = new StringBuilder("WHERE account = ?");
        List<String> emptyArgs = new ArrayList<>(Collections.singletonList("0"));
        VaultDatabase.appendExcludedDialogsClause(emptySql, emptyArgs, Collections.emptySet());
        VaultDatabase.appendExcludedDialogsClause(emptySql, emptyArgs, null);
        assertEquals("WHERE account = ?", emptySql.toString());
        assertEquals(1, emptyArgs.size());

        StringBuilder nullOnlySql = new StringBuilder("WHERE account = ?");
        List<String> nullOnlyArgs = new ArrayList<>(Collections.singletonList("0"));
        Set<Long> nullSet = new LinkedHashSet<>();
        nullSet.add(null);
        VaultDatabase.appendExcludedDialogsClause(nullOnlySql, nullOnlyArgs, nullSet);
        assertEquals("WHERE account = ? AND dialog_id NOT IN (0)", nullOnlySql.toString());
        assertEquals(1, nullOnlyArgs.size());

        StringBuilder boundSql = new StringBuilder("WHERE account = ?");
        List<String> boundArgs = new ArrayList<>(Collections.singletonList("0"));
        Set<Long> smallSet = new LinkedHashSet<>(Arrays.asList(-1001L, 2002L));
        VaultDatabase.appendExcludedDialogsClause(boundSql, boundArgs, smallSet);
        assertEquals("WHERE account = ? AND dialog_id NOT IN (?,?)", boundSql.toString());
        assertEquals(Arrays.asList("0", "-1001", "2002"), boundArgs);

        StringBuilder inlineSql = new StringBuilder("WHERE account = ?");
        List<String> inlineArgs = new ArrayList<>(Collections.singletonList("0"));
        Set<Long> largeSet = new LinkedHashSet<>();
        for (long i = 1; i <= 505; i++) {
            largeSet.add(i);
        }
        VaultDatabase.appendExcludedDialogsClause(inlineSql, inlineArgs, largeSet);
        assertTrue(inlineSql.toString().startsWith("WHERE account = ? AND dialog_id NOT IN (1,2,"));
        assertTrue(inlineSql.toString().endsWith(",505)"));
        assertFalse(inlineSql.toString().substring("WHERE account = ?".length()).contains("?"));
        assertEquals(1, inlineArgs.size());
    }

    @Test
    public void exportImportSecretMediaAndEditMediaRoundTrip() throws Exception {
        File tmpRoot = java.nio.file.Files.createTempDirectory("vault_w2_test").toFile();
        try {
            File srcMediaDir = new File(tmpRoot, "src_media");
            File importMediaDir = new File(tmpRoot, "import_media");
            assertTrue(srcMediaDir.mkdirs());
            assertTrue(importMediaDir.mkdirs());

            File secretFile = new File(srcMediaDir, "secret_orig.jpg");
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(secretFile)) {
                fos.write("secret-photo-bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            File editOldFile = new File(srcMediaDir, "edit_old_orig.jpg");
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(editOldFile)) {
                fos.write("edit-prev-photo-bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }

            long secretDialogId = 0x4000000000000042L;
            VaultModels.SecretMediaEntry secretEntry = new VaultModels.SecretMediaEntry(
                    0, secretDialogId, -88, 777L, "Alice", "SecretChat",
                    "Burn after viewing", "Photo (TTL 5s)", 5, 1700001000L, 1700001005000L,
                    secretFile.getAbsolutePath());
            VaultModels.EditedRecord editEntry = new VaultModels.EditedRecord(
                    0, -100333L, 99, 1, 777L, "Alice", "EditChat",
                    "Old caption", "", 1700002000000L, false,
                    "Photo (1080x1080)", "Video (0:05)", editOldFile.getAbsolutePath());

            java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
            VaultBackupCodec.ExportResult exp = VaultBackupCodec.exportToZip(
                    baos,
                    Collections.emptyList(),
                    Collections.singletonList(editEntry),
                    Collections.singletonList(secretEntry),
                    true,
                    null,
                    111L,
                    "@tester");
            assertEquals(0, exp.deletedCount);
            assertEquals(1, exp.editedCount);
            assertEquals(1, exp.secretMediaCount);
            assertEquals(2, exp.mediaFilesPacked);

            byte[] zipBytes = baos.toByteArray();
            VaultBackupCodec.BackupSummary summary = VaultBackupCodec.inspectFromStream(
                    new java.io.ByteArrayInputStream(zipBytes));
            assertTrue(summary.validFormat);
            assertEquals(1, summary.editedCount);
            assertEquals(1, summary.secretMediaCount);
            assertEquals(2, summary.totalEntries());

            VaultBackupCodec.ImportBundle bundle = VaultBackupCodec.importFromStream(
                    new java.io.ByteArrayInputStream(zipBytes), 1, importMediaDir);
            assertTrue(bundle.validFormat);
            assertEquals(1, bundle.secretMediaEntries.size());
            assertEquals(1, bundle.editedRecords.size());
            assertEquals(2, bundle.mediaRestoredCount);

            VaultModels.SecretMediaEntry restoredSecret = bundle.secretMediaEntries.get(0);
            assertEquals(1, restoredSecret.account);
            assertEquals(secretDialogId, restoredSecret.dialogId);
            assertEquals(-88, restoredSecret.msgId);
            assertEquals("Photo (TTL 5s)", restoredSecret.mediaSummary);
            assertEquals(5, restoredSecret.ttlSeconds);
            File restoredSecretFile = new File(restoredSecret.mediaPath);
            assertTrue(restoredSecretFile.exists());
            assertTrue(restoredSecretFile.getName().startsWith("acc1_secret_" + secretDialogId + "_-88"));

            VaultModels.EditedRecord restoredEdit = bundle.editedRecords.get(0);
            assertEquals(1, restoredEdit.account);
            assertEquals("Old caption", restoredEdit.oldText);
            assertEquals("", restoredEdit.currentText);
            assertEquals("Photo (1080x1080)", restoredEdit.oldMediaSummary);
            assertEquals("Video (0:05)", restoredEdit.newMediaSummary);
            File restoredEditFile = new File(restoredEdit.oldMediaPath);
            assertTrue(restoredEditFile.exists());
            assertTrue(restoredEditFile.getName().startsWith("acc1_edit_-100333_99_v1"));
        } finally {
            deleteRecursively(tmpRoot);
        }
    }

    @Test
    public void saveEditsHistoryShouldRecordMediaAndEmptyCaptionTransitions() {
        assertFalse(com.magiii.televipnext.features.messages.edits.EditHistory.shouldRecordEdit(
                "", "new", "", ""));
        assertFalse(com.magiii.televipnext.features.messages.edits.EditHistory.shouldRecordEdit(
                "same", "same", "", ""));
        assertTrue(com.magiii.televipnext.features.messages.edits.EditHistory.shouldRecordEdit(
                "hi", "", "", ""));
        assertTrue(com.magiii.televipnext.features.messages.edits.EditHistory.shouldRecordEdit(
                "cap", "", "photo_1", "photo_1"));
        assertTrue(com.magiii.televipnext.features.messages.edits.EditHistory.shouldRecordEdit(
                "", "added", "photo_1", "photo_1"));
        assertTrue(com.magiii.televipnext.features.messages.edits.EditHistory.shouldRecordEdit(
                "", "", "photo_1", "video_2"));
        assertFalse(com.magiii.televipnext.features.messages.edits.EditHistory.shouldRecordEdit(
                "cap", "cap", "photo_1", "photo_1"));
    }

    @Test
    public void appendMediaFilterClauseBuildsExpectedPredicates() {
        StringBuilder allSql = new StringBuilder("WHERE account = ?");
        List<String> allArgs = new ArrayList<>(Collections.singletonList("0"));
        VaultDeletedStore.appendMediaFilterClause(allSql, allArgs, VaultDeletedStore.MEDIA_FILTER_ALL);
        assertEquals("WHERE account = ?", allSql.toString());
        assertEquals(1, allArgs.size());

        StringBuilder txtSql = new StringBuilder("WHERE account = ?");
        List<String> txtArgs = new ArrayList<>(Collections.singletonList("0"));
        VaultDeletedStore.appendMediaFilterClause(txtSql, txtArgs, VaultDeletedStore.MEDIA_FILTER_TEXT);
        assertTrue(txtSql.toString().contains("COALESCE(media_summary, '') = ''"));
        assertEquals(1, txtArgs.size());

        StringBuilder photoSql = new StringBuilder("WHERE account = ?");
        List<String> photoArgs = new ArrayList<>(Collections.singletonList("0"));
        VaultDeletedStore.appendMediaFilterClause(photoSql, photoArgs, VaultDeletedStore.MEDIA_FILTER_PHOTO);
        assertTrue(photoSql.toString().contains("LOWER(COALESCE(media_summary, '')) LIKE ?"));
        assertTrue(photoArgs.contains("%photo%"));
        assertTrue(photoArgs.contains("%.jpg"));

        StringBuilder voiceSql = new StringBuilder("WHERE account = ?");
        List<String> voiceArgs = new ArrayList<>(Collections.singletonList("0"));
        VaultDeletedStore.appendMediaFilterClause(voiceSql, voiceArgs, VaultDeletedStore.MEDIA_FILTER_VOICE);
        assertTrue(voiceArgs.contains("%voice%"));
        assertTrue(voiceArgs.contains("%.ogg"));
    }

    @Test
    public void vaultBackupFormatAcceptsOnlyV2AndDatabaseSupportsOnDowngrade() throws Exception {
        String legacyVault = "{\"format\":\"televip_vault\",\"version\":1,\"modules\":{}}";
        assertFalse(VaultBackupCodec.parseFromJson(legacyVault, 0, null).validFormat);
        assertFalse(VaultBackupCodec.inspectFromStream(
                new ByteArrayInputStream(legacyVault.getBytes(StandardCharsets.UTF_8))).validFormat);

        String currentVault = "{\"format\":\"televipnext_vault\",\"version\":1,\"modules\":{}}";
        assertTrue(VaultBackupCodec.parseFromJson(currentVault, 0, null).validFormat);
        assertTrue(VaultBackupCodec.inspectFromStream(
                new ByteArrayInputStream(currentVault.getBytes(StandardCharsets.UTF_8))).validFormat);

        String settingsBackup = "{\"format\":\"televipnext_settings\",\"version\":1,\"settings\":{}}";
        VaultBackupCodec.BackupSummary wrong = VaultBackupCodec.inspectFromStream(
                new ByteArrayInputStream(settingsBackup.getBytes(StandardCharsets.UTF_8)));
        assertFalse(wrong.validFormat);
        assertTrue(wrong.isSettingsBackup);

        // VaultDatabase overrides onDowngrade(SQLiteDatabase, int, int) to avoid SQLiteException on build rollback
        java.lang.reflect.Method onDowngrade = VaultDatabase.class.getDeclaredMethod(
                "onDowngrade", android.database.sqlite.SQLiteDatabase.class, int.class, int.class);
        assertNotNull(onDowngrade);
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
