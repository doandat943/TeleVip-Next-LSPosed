package com.magiii.televipnext.features.vault;

import com.magiii.televipnext.features.vault.VaultBackupCodec.BackupSummary;
import com.magiii.televipnext.features.vault.VaultBackupCodec.ImportBundle;
import com.magiii.televipnext.features.vault.VaultModels.AccountState;
import com.magiii.televipnext.features.vault.VaultModels.ChatRefItem;
import com.magiii.televipnext.features.vault.VaultModels.DeletedEntry;
import com.magiii.televipnext.features.vault.VaultModels.EditedRecord;
import com.magiii.televipnext.features.vault.VaultModels.ShadowBanItem;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class VaultBackupJsonCodecTest {

    @Test
    public void serializeInspectAndParseRoundTripPreservesAllVaultData() {
        byte[] raw = new byte[]{0x01, 0x02, 0x03, (byte) 0xFF};
        DeletedEntry del = new DeletedEntry(
                2, -100123456L, 42, 999L, "Alice", "Channel X",
                "Hello \uD83D\uDE80 UTF-8", "[Photo]", 1700000000L, 1700000500000L, true, raw);
        EditedRecord edit = new EditedRecord(
                2, -100123456L, 43, 2, 888L, "Bob", "Channel X",
                "Draft text", "Final text", 1700000600000L, true);

        Map<Long, String> excluded = new LinkedHashMap<>();
        excluded.put(-100999L, "Muted Room");
        AccountState acctState = new AccountState(
                Arrays.asList(-100111L, 222L),
                3,
                excluded,
                Collections.singletonList(new ShadowBanItem(777L, "spammer", "Spam Bot")),
                Collections.singletonList(new ChatRefItem(555L, "VIP Group")),
                "{\"bookmarks\":[]}",
                "{\"contacts\":[]}",
                "{\"hidden\":[]}");

        String json = VaultBackupJsonCodec.serializeToJson(
                Collections.singletonList(del),
                Collections.singletonList(edit),
                false,
                acctState,
                1234567L,
                "@owner");

        assertNotNull(json);
        assertTrue(json.contains("\"format\": \"televipnext_vault\""));

        // Inspect with leading UTF-8 BOM + whitespace
        BackupSummary summary = VaultBackupJsonCodec.inspectManifestJson("\uFEFF  " + json);
        assertTrue(summary.validFormat);
        assertFalse(summary.isSettingsBackup);
        assertEquals(1234567L, summary.ownerUserId);
        assertEquals("@owner", summary.ownerLabel);
        assertEquals(1, summary.deletedCount);
        assertEquals(1, summary.editedCount);
        assertTrue(summary.accountStateCount > 0);

        ImportBundle parsed = VaultBackupJsonCodec.parseFromJson("\uFEFF" + json, 4, Collections.emptyMap());
        assertTrue(parsed.validFormat);
        assertEquals(1234567L, parsed.ownerUserId);
        assertEquals("@owner", parsed.ownerLabel);
        assertEquals(1, parsed.deletedEntries.size());
        DeletedEntry parsedDel = parsed.deletedEntries.get(0);
        assertEquals(4, parsedDel.account);
        assertEquals(-100123456L, parsedDel.dialogId);
        assertEquals(42, parsedDel.msgId);
        assertEquals("Hello \uD83D\uDE80 UTF-8", parsedDel.messageText);
        assertArrayEquals(raw, parsedDel.rawData);

        assertEquals(1, parsed.editedRecords.size());
        EditedRecord parsedEdit = parsed.editedRecords.get(0);
        assertEquals(4, parsedEdit.account);
        assertEquals("Draft text", parsedEdit.oldText);
        assertEquals("Final text", parsedEdit.currentText);

        assertEquals(Arrays.asList(-100111L, 222L), parsed.accountState.localPinnedDialogs);
        assertEquals(3, parsed.accountState.localAllChatsIndex);
        assertEquals("Muted Room", parsed.accountState.deletedExcludedChats.get(-100999L));
        assertEquals(1, parsed.accountState.filterShadowBans.size());
        assertEquals("spammer", parsed.accountState.filterShadowBans.get(0).username);
    }

    @Test
    public void rejectsSettingsBackupsInvalidFormatsAndBadVersions() {
        BackupSummary settings = VaultBackupJsonCodec.inspectManifestJson(
                "{\"format\":\"televipnext_settings\",\"version\":1}");
        assertFalse(settings.validFormat);
        assertTrue(settings.isSettingsBackup);

        BackupSummary wrongFormat = VaultBackupJsonCodec.inspectManifestJson(
                "{\"format\":\"other\",\"version\":1,\"modules\":{}}");
        assertFalse(wrongFormat.validFormat);
        assertFalse(wrongFormat.isSettingsBackup);

        assertFalse(VaultBackupJsonCodec.inspectManifestJson(null).validFormat);
        assertFalse(VaultBackupJsonCodec.inspectManifestJson("not json").validFormat);

        assertFalse(VaultBackupJsonCodec.parseFromJson(
                "{\"format\":\"televipnext_vault\",\"version\":0,\"modules\":{}}", 0, null).validFormat);
        assertFalse(VaultBackupJsonCodec.parseFromJson(
                "{\"format\":\"televipnext_vault\",\"version\":999,\"modules\":{}}", 0, null).validFormat);
        assertFalse(VaultBackupJsonCodec.parseFromJson(
                "{\"format\":\"televipnext_vault\",\"version\":1}", 0, null).validFormat);
    }

    @Test
    public void sanitizesNullAccountState() {
        assertTrue(VaultBackupJsonCodec.sanitizeAccountState(null).isEmpty());
    }

    @Test
    public void roundTripsSecretMediaEditMediaAndGhostOverrides() throws Exception {
        java.io.File tmpDir = java.nio.file.Files.createTempDirectory("vault_json_w2").toFile();
        try {
            java.io.File secFile = new java.io.File(tmpDir, "sec.mp4");
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(secFile)) {
                fos.write(new byte[]{1, 2, 3, 4});
            }
            java.io.File editFile = new java.io.File(tmpDir, "edit_old.jpg");
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(editFile)) {
                fos.write(new byte[]{5, 6, 7, 8});
            }

            long secretDialogId = 0x4000000000000055L;
            VaultModels.SecretMediaEntry secret = new VaultModels.SecretMediaEntry(
                    0, secretDialogId, -42, 9001L, "Bob", "SecretRoom",
                    "Secret cap", "Video (TTL 3s)", 3, 1700000100L, 1700000200000L,
                    secFile.getAbsolutePath());
            VaultModels.EditedRecord edit = new VaultModels.EditedRecord(
                    0, -100555L, 43, 1, 9001L, "Bob", "Room",
                    "Initial caption", "", 1700000300000L, false,
                    "Photo (800x600)", "Document (report.pdf)", editFile.getAbsolutePath());
            VaultModels.AccountState state = new VaultModels.AccountState(
                    null, -1, null, null, null, "", "", "", "-100555\t1\t0\t0\tRoom");

            String json = VaultBackupJsonCodec.serializeToJson(
                    java.util.Collections.emptyList(),
                    java.util.Collections.singletonList(edit),
                    java.util.Collections.singletonList(secret),
                    true,
                    state,
                    12345L,
                    "@bob");

            assertTrue(json.contains("\"media_file\": \"sec.mp4\""));
            assertTrue(json.contains("\"old_media_file\": \"edit_old.jpg\""));

            VaultBackupCodec.BackupSummary summary = VaultBackupJsonCodec.inspectManifestJson(json);
            assertTrue(summary.validFormat);
            assertEquals(1, summary.editedCount);
            assertEquals(1, summary.secretMediaCount);
            assertEquals(1, summary.accountStateCount);
            assertEquals(3, summary.totalEntries());

            java.util.Map<String, java.io.File> mediaMap = new java.util.HashMap<>();
            mediaMap.put("sec.mp4", secFile);
            mediaMap.put("edit_old.jpg", editFile);

            VaultBackupCodec.ImportBundle parsed = VaultBackupJsonCodec.parseFromJson(json, 0, mediaMap);
            assertTrue(parsed.validFormat);
            assertEquals(1, parsed.secretMediaEntries.size());
            VaultModels.SecretMediaEntry outSecret = parsed.secretMediaEntries.get(0);
            assertEquals(secretDialogId, outSecret.dialogId);
            assertEquals(-42, outSecret.msgId);
            assertEquals("Video (TTL 3s)", outSecret.mediaSummary);
            assertEquals(3, outSecret.ttlSeconds);
            assertEquals(secFile.getAbsolutePath(), outSecret.mediaPath);

            assertEquals(1, parsed.editedRecords.size());
            VaultModels.EditedRecord outEdit = parsed.editedRecords.get(0);
            assertEquals("Initial caption", outEdit.oldText);
            assertEquals("", outEdit.currentText);
            assertEquals("Photo (800x600)", outEdit.oldMediaSummary);
            assertEquals("Document (report.pdf)", outEdit.newMediaSummary);
            assertEquals(editFile.getAbsolutePath(), outEdit.oldMediaPath);

            assertEquals("-100555\t1\t0\t0\tRoom", parsed.accountState.ghostOverridesData);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            new java.io.File(tmpDir, "sec.mp4").delete();
            //noinspection ResultOfMethodCallIgnored
            new java.io.File(tmpDir, "edit_old.jpg").delete();
            //noinspection ResultOfMethodCallIgnored
            tmpDir.delete();
        }
    }
}
