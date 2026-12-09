package com.magiii.televipnext.features.notes;

import com.magiii.televipnext.vault.VaultBackupCodec;
import com.magiii.televipnext.vault.VaultModels.ChatNote;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ChatNotesTest {

    @Test
    public void vaultBackupRoundTripPreservesChatNotesAndDeduplicatesNewestWins() throws Exception {
        ChatNote older = new ChatNote(0, 12345L, "Alice", "Old note", false, 1000L, 1500L);
        ChatNote newer = new ChatNote(0, 12345L, "Alice", "Updated private memo", true, 1000L, 2500L);
        ChatNote group = new ChatNote(0, -100999888L, "Dev Group", "Standup at 10am", false, 2000L, 2000L);
        ChatNote blank = new ChatNote(0, 999L, "Empty", "   ", true, 1000L, 1000L);

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        VaultBackupCodec.ExportResult exp = VaultBackupCodec.exportToZip(
                baos,
                Collections.emptyList(),
                Collections.emptyList(),
                false,
                null,
                777L,
                "@tester",
                Arrays.asList(older, newer, group, blank));

        assertEquals(2, exp.chatNotesCount);

        VaultBackupCodec.BackupSummary summary = VaultBackupCodec.inspectFromStream(
                new ByteArrayInputStream(baos.toByteArray()));
        assertTrue(summary.validFormat);
        assertEquals(2, summary.chatNotesCount);
        assertEquals(2, summary.totalEntries());

        VaultBackupCodec.ImportBundle imported = VaultBackupCodec.importFromStream(
                new ByteArrayInputStream(baos.toByteArray()), 2, null);
        assertTrue(imported.validFormat);
        assertEquals(2, imported.chatNotes.size());

        ChatNote n1 = imported.chatNotes.get(0);
        assertEquals(2, n1.account); // remapped to target account
        assertEquals(12345L, n1.dialogId);
        assertEquals("Updated private memo", n1.noteText);
        assertTrue(n1.pinned);
        assertEquals(2500L, n1.updatedAtMs);

        ChatNote n2 = imported.chatNotes.get(1);
        assertEquals(-100999888L, n2.dialogId);
        assertEquals("Standup at 10am", n2.noteText);
        assertFalse(n2.pinned);
    }

    @Test
    public void clampsOversizedNoteTextToMaxLengthOnBackupSerialization() {
        StringBuilder huge = new StringBuilder();
        for (int i = 0; i < VaultBackupCodec.MAX_CHAT_NOTE_LENGTH + 500; i++) {
            huge.append('A');
        }
        ChatNote hugeNote = new ChatNote(0, 42L, "Huge", huge.toString(), true, 100L, 200L);
        String json = VaultBackupCodec.serializeToJson(
                Collections.emptyList(), Collections.emptyList(), false,
                null, 0L, null, Collections.singletonList(hugeNote));

        VaultBackupCodec.ImportBundle parsed = VaultBackupCodec.parseFromJson(json, 0, Collections.emptyMap());
        assertTrue(parsed.validFormat);
        assertEquals(1, parsed.chatNotes.size());
        assertEquals(VaultBackupCodec.MAX_CHAT_NOTE_LENGTH, parsed.chatNotes.get(0).noteText.length());
    }

    @Test
    public void formatsSingleLinePreviewCleanly() {
        assertEquals("Line one Line two", ChatNotesProfileHook.formatSingleLinePreview("Line one\n  Line two\r\n", 100));
        String trunc = ChatNotesProfileHook.formatSingleLinePreview("abcdefghij", 6);
        assertTrue(trunc.endsWith("\u2026"));
        assertTrue(trunc.length() <= 6);
    }
}
