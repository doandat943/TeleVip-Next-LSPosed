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
}
