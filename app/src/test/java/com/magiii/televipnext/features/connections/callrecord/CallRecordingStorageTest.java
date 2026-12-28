package com.magiii.televipnext.features.connections.callrecord;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CallRecordingStorageTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void buildFilenameSanitizesAndFormatsCorrectly() {
        long epochMs = 1_765_000_000_000L;
        String ts = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date(epochMs));

        assertEquals("Call_Nguyễn_Văn_A_" + ts + ".m4a",
                CallRecordingStorage.buildFilename("  Nguyễn  Văn A ", 123L, false, epochMs, ".M4A"));

        String dirty = CallRecordingStorage.buildFilename("../a\\b:c*d?e\"f<g>h|i", 55L, false, epochMs, "opus");
        assertTrue(dirty.startsWith("Call_"));
        assertTrue(dirty.endsWith("_" + ts + ".opus"));
        assertFalse(dirty.contains("/"));
        assertFalse(dirty.contains("\\"));
        assertFalse(dirty.contains(":"));
        assertFalse(dirty.contains("*"));
        assertFalse(dirty.contains("?"));
        assertFalse(dirty.contains("\""));
        assertFalse(dirty.contains("<"));
        assertFalse(dirty.contains(">"));
        assertFalse(dirty.contains("|"));

        String longName = "VeryLongContactNameThatDefinitelyExceedsFortyCharactersForSanitization";
        String builtLong = CallRecordingStorage.buildFilename(longName, 99L, false, epochMs, null);
        assertTrue(builtLong.endsWith("_" + ts + ".m4a"));
        String labelPart = builtLong.substring("Call_".length(), builtLong.length() - ("_" + ts + ".m4a").length());
        assertTrue("Expected sanitized label <= 40 chars, got " + labelPart.length(), labelPart.length() <= 40);

        assertEquals("Call_User_12345_" + ts + ".m4a",
                CallRecordingStorage.buildFilename("   ", -12345L, false, epochMs, "m4a"));
        assertEquals("Call_Group_67890_" + ts + ".ogg",
                CallRecordingStorage.buildFilename(null, -67890L, true, epochMs, "ogg"));
        assertEquals("Call_Call_" + ts + ".m4a",
                CallRecordingStorage.buildFilename("", 0L, false, epochMs, ""));
        assertEquals("Call_GroupCall_" + ts + ".m4a",
                CallRecordingStorage.buildFilename("", 0L, true, epochMs, ""));
    }

    @Test
    public void buildSavedMessagesCaptionFormatsPeerAndDuration() {
        assertEquals("Alice \u00B7 00:00",
                CallRecordingStorage.buildSavedMessagesCaption("  Alice  ", 123L, false, 0L));
        assertEquals("Alice \u00B7 00:00",
                CallRecordingStorage.buildSavedMessagesCaption("Alice", 123L, false, -5_000L));
        assertEquals("Team Standup \u00B7 01:05",
                CallRecordingStorage.buildSavedMessagesCaption("Team Standup", -456L, true, 65_000L));
        assertEquals("Alice \u00B7 1:01:01",
                CallRecordingStorage.buildSavedMessagesCaption("Alice", 123L, false, 3_661_000L));
        assertEquals("User #12345 \u00B7 01:05",
                CallRecordingStorage.buildSavedMessagesCaption("   ", -12345L, false, 65_000L));
        assertEquals("Group #67890 \u00B7 1:01:01",
                CallRecordingStorage.buildSavedMessagesCaption(null, -67890L, true, 3_661_000L));
        assertEquals("Call \u00B7 00:00",
                CallRecordingStorage.buildSavedMessagesCaption("", 0L, false, 0L));
        assertEquals("Group Call \u00B7 01:05",
                CallRecordingStorage.buildSavedMessagesCaption("", 0L, true, 65_000L));
    }

    @Test
    public void stageCopyForSavedMessagesCopiesBytesKeepsSourceAndPrunesStale() throws Exception {
        File uploadDir = new File(tempFolder.getRoot(), "televip_callrec_upload");
        assertTrue(uploadDir.mkdirs());

        long nowMs = 1_800_000_000_000L;
        File staleFile = new File(uploadDir, "Call_Old_20250101_000000.m4a");
        Files.write(staleFile.toPath(), "old".getBytes(StandardCharsets.UTF_8));
        assertTrue(staleFile.setLastModified(nowMs - CallRecordingStorage.STAGED_UPLOAD_TTL_MS - 60_000L));

        File recentFile = new File(uploadDir, "Call_Recent_20250102_000000.m4a");
        Files.write(recentFile.toPath(), "recent".getBytes(StandardCharsets.UTF_8));
        assertTrue(recentFile.setLastModified(nowMs - 60_000L));

        File sourceFile = new File(tempFolder.getRoot(), "tmp_12345.m4a");
        byte[] payload = "recorded-audio-bytes-0123456789".getBytes(StandardCharsets.UTF_8);
        Files.write(sourceFile.toPath(), payload);

        String displayName = "Call_Alice_20261228_100000.m4a";
        File staged = CallRecordingStorage.stageCopyForSavedMessages(uploadDir, sourceFile, displayName, nowMs);

        assertEquals(new File(uploadDir, displayName), staged);
        assertTrue(staged.isFile());
        assertArrayEquals(payload, Files.readAllBytes(staged.toPath()));
        assertTrue("Source file must remain intact for local save", sourceFile.isFile());
        assertArrayEquals(payload, Files.readAllBytes(sourceFile.toPath()));
        assertFalse("Stale file (>24h) must be pruned", staleFile.exists());
        assertTrue("Recent file (<=24h) must be retained", recentFile.isFile());
    }
}
