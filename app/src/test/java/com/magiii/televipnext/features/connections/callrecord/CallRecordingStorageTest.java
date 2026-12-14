package com.magiii.televipnext.features.connections.callrecord;

import org.junit.Test;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CallRecordingStorageTest {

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
}
