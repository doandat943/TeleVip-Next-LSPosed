package com.magiii.televipnext.features.storage;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class StoragePathTest {

    @Test
    public void sanitizesFolderSegmentsSafelyAcrossUnicodeAndPathTraversal() {
        assertEquals("Telegram", SmartSavePathBuilder.sanitizeFolderSegment("  ..//\\..  ", "Telegram"));
        assertEquals("AI Shop TUT & TRICK", SmartSavePathBuilder.sanitizeFolderSegment("AI: Shop / TUT* & \"TRICK\"?", "Chat"));
        assertEquals("Nhóm Công Việc 2026", SmartSavePathBuilder.sanitizeFolderSegment("..Nhóm Công Việc 2026..", "Chat"));
        assertEquals("Chat", SmartSavePathBuilder.sanitizeFolderSegment("   ", "Chat"));

        // Truncates overly long names cleanly
        StringBuilder longName = new StringBuilder();
        for (int i = 0; i < 80; i++) longName.append('x');
        assertEquals(SmartSavePathBuilder.MAX_SEGMENT_LENGTH,
                SmartSavePathBuilder.sanitizeFolderSegment(longName.toString(), "Chat").length());
    }

    @Test
    public void rejectsSystemAndTraversalCustomPaths() {
        assertEquals("/sdcard/Telegram", SmartSavePathBuilder.normalizeCustomPath(" /sdcard//Telegram/ "));
        assertEquals("", SmartSavePathBuilder.normalizeCustomPath("sdcard/Telegram")); // must start with /
        assertEquals("", SmartSavePathBuilder.normalizeCustomPath("/data/data/org.telegram.messenger"));
        assertEquals("", SmartSavePathBuilder.normalizeCustomPath("/system/priv-app"));
        assertEquals("", SmartSavePathBuilder.normalizeCustomPath("/sdcard/../data/secret"));
        assertEquals("", SmartSavePathBuilder.normalizeCustomPath("/"));
    }

    @Test
    public void buildsMediaProviderCompliantSmartSaveRelativePaths() {
        StoragePathConfig.State cfg = new StoragePathConfig.State();
        cfg.enabled = true;
        cfg.smartSaveEnabled = true;
        cfg.saveBaseFolder = "TeleVip";
        cfg.organizeByChat = true;
        cfg.saveAllToDownloads = false;

        assertEquals("Pictures", SmartSavePathBuilder.resolvePrimaryDir(
                "content://media/external/images/media", null, false));
        assertEquals("Movies", SmartSavePathBuilder.resolvePrimaryDir(
                "content://media/external/video/media", null, false));
        assertEquals("Music", SmartSavePathBuilder.resolvePrimaryDir(
                "content://media/external/audio/media", null, false));
        assertEquals("Download", SmartSavePathBuilder.resolvePrimaryDir(
                "content://media/external/images/media", null, true));

        assertEquals("Pictures/TeleVip/Design Team 2026",
                SmartSavePathBuilder.buildRelativePath("Pictures", cfg, "Design: Team/2026"));
        assertEquals("Download/TeleVip/Vault",
                SmartSavePathBuilder.buildVaultExportRelativePath(cfg));

        cfg.organizeByChat = false;
        assertEquals("Movies/TeleVip",
                SmartSavePathBuilder.buildRelativePath("Movies", cfg, "Design Team"));

        // Cache key 4 MUST NEVER be redirected!
        assertNull(SmartSavePathBuilder.mediaSubdirForKey(4));
        assertEquals("Images", SmartSavePathBuilder.mediaSubdirForKey(0));
        assertEquals("Images", SmartSavePathBuilder.mediaSubdirForKey(100));
        assertEquals("Video", SmartSavePathBuilder.mediaSubdirForKey(101));
        assertEquals("Documents", SmartSavePathBuilder.mediaSubdirForKey(3));
        assertEquals("Files", SmartSavePathBuilder.mediaSubdirForKey(5));
        assertEquals("Stories", SmartSavePathBuilder.mediaSubdirForKey(6));
        assertEquals("Downloads", SmartSavePathBuilder.mediaSubdirForKey(7));
        assertNull(SmartSavePathBuilder.mediaSubdirForKey(999));

        assertNull(SmartSavePathBuilder.resolveMediaSubdir(4, "Telegram Files"));
        assertEquals("Files", SmartSavePathBuilder.resolveMediaSubdir(5, "Telegram Files"));
        assertEquals("Stories", SmartSavePathBuilder.resolveMediaSubdir(6, "Telegram Stories"));
        assertEquals("Images", SmartSavePathBuilder.resolveMediaSubdir(0, "Telegram"));
        assertEquals("Stories", SmartSavePathBuilder.resolveMediaSubdir(8, "Telegram Stories"));
        assertNull(SmartSavePathBuilder.resolveMediaSubdir(3, "cache"));
    }

    @Test
    public void configNormalizationAndSummaryFormatting() {
        StoragePathConfig.State raw = new StoragePathConfig.State();
        raw.enabled = true;
        raw.mediaMode = 99;
        raw.customMediaPath = "/data/bad";
        raw.saveBaseFolder = "../..";

        StoragePathConfig.State norm = StoragePathConfig.normalize(raw);
        assertEquals(StoragePathConfig.MEDIA_MODE_DEFAULT, norm.mediaMode);
        assertEquals("", norm.customMediaPath);
        assertEquals(StoragePathConfig.DEFAULT_BASE_FOLDER, norm.saveBaseFolder);
        assertEquals("Smart Save", StoragePathConfig.formatSummaryLabel(norm, "Off", "Smart Save", "Custom"));

        norm.mediaMode = StoragePathConfig.MEDIA_MODE_ACCESSIBLE;
        assertEquals("Custom", StoragePathConfig.formatSummaryLabel(norm, "Off", "Smart Save", "Custom"));

        StoragePathConfig.State rt = StoragePathConfig.parse(StoragePathConfig.serialize(norm));
        assertTrue(rt.enabled);
        assertEquals(StoragePathConfig.MEDIA_MODE_ACCESSIBLE, rt.mediaMode);
    }

    @Test
    public void downloadsColumnAllowlistAndCrossThreadPendingHintsBehaveAccurately() {
        assertTrue(StoragePathHooks.isDownloadsAllowedColumn("_display_name"));
        assertTrue(StoragePathHooks.isDownloadsAllowedColumn("display_name"));
        assertTrue(StoragePathHooks.isDownloadsAllowedColumn("mime_type"));
        assertTrue(StoragePathHooks.isDownloadsAllowedColumn("relative_path"));
        assertTrue(StoragePathHooks.isDownloadsAllowedColumn("is_pending"));
        assertTrue(StoragePathHooks.isDownloadsAllowedColumn("_size"));
        assertFalse(StoragePathHooks.isDownloadsAllowedColumn("width"));
        assertFalse(StoragePathHooks.isDownloadsAllowedColumn("height"));
        assertFalse(StoragePathHooks.isDownloadsAllowedColumn("duration"));
        assertFalse(StoragePathHooks.isDownloadsAllowedColumn("datetaken"));
        assertFalse(StoragePathHooks.isDownloadsAllowedColumn("orientation"));
        assertFalse(StoragePathHooks.isDownloadsAllowedColumn("is_music"));
        assertFalse(StoragePathHooks.isDownloadsAllowedColumn("artist"));
        assertFalse(StoragePathHooks.isDownloadsAllowedColumn("album"));
        assertFalse(StoragePathHooks.isDownloadsAllowedColumn(null));

        StoragePathHooks.clearPendingSaveHintsForTest();
        try {
            StoragePathHooks.recordPendingSaveHint("/cache/photo_42.jpg", "Design Chat", 1_000L);
            assertEquals("Design Chat",
                    StoragePathHooks.consumePendingSaveHint("PHOTO_42.JPG", null, 2_000L));

            StoragePathHooks.recordPendingSaveHint("/cache/expired.jpg", "Expired Chat", 1_000L);
            assertNull(StoragePathHooks.consumePendingSaveHint("expired.jpg", "/cache/expired.jpg", 20_000L));
        } finally {
            StoragePathHooks.clearPendingSaveHintsForTest();
        }
    }

    @Test
    public void resolvesOriginalVideoFileNamesSafelyAndAlignsContainerExtension() {
        assertEquals("Vacation Trip.mp4",
                SmartSavePathBuilder.resolveOriginalVideoFileName("Vacation Trip.mp4", "4_543210987.mp4", "video/mp4"));
        assertEquals("Kỳ nghỉ 2027.mp4",
                SmartSavePathBuilder.resolveOriginalVideoFileName("Kỳ nghỉ 2027.mp4", "4_543210987.mp4", "video/mp4"));
        assertEquals("Dir Clip 01.mp4",
                SmartSavePathBuilder.resolveOriginalVideoFileName("../../bad/Dir:Clip*01?.mp4", "4_123.mp4", "video/mp4"));
        // Dots inside stem without a known video extension keep stem intact
        assertEquals("Episode.01.Final.mp4",
                SmartSavePathBuilder.resolveOriginalVideoFileName("Episode.01.Final", "4_123.mp4", "video/mp4"));
        // Transcoded container extension wins to avoid clip.avi.mp4
        assertEquals("clip.mp4",
                SmartSavePathBuilder.resolveOriginalVideoFileName("clip.avi", "4_123.mp4", "video/mp4"));
        // Matching container extension preserves original casing
        assertEquals("movie.MKV",
                SmartSavePathBuilder.resolveOriginalVideoFileName("movie.MKV", "4_123.mkv", "video/x-matroska"));
        // Numeric / Telegram ID names are rejected
        assertNull(SmartSavePathBuilder.resolveOriginalVideoFileName("4_543210987.mp4", "4_543210987.mp4", "video/mp4"));
        assertNull(SmartSavePathBuilder.resolveOriginalVideoFileName("543210987.mp4", "4_543210987.mp4", "video/mp4"));
        assertNull(SmartSavePathBuilder.resolveOriginalVideoFileName("   ", "4_123.mp4", "video/mp4"));
        assertNull(SmartSavePathBuilder.resolveOriginalVideoFileName(null, "4_123.mp4", "video/mp4"));

        // Overlong stem is truncated while preserving extension
        StringBuilder longStem = new StringBuilder();
        for (int i = 0; i < 160; i++) longStem.append('a');
        String truncated = SmartSavePathBuilder.resolveOriginalVideoFileName(
                longStem.toString() + ".mp4", "4_123.mp4", "video/mp4");
        assertTrue(truncated != null && truncated.endsWith(".mp4"));
        assertEquals(SmartSavePathBuilder.MAX_FILENAME_LENGTH, truncated.length());
    }

    @Test
    public void videoNameOverrideDetectionAndDocumentIdKeys() {
        assertTrue(SmartSavePathBuilder.isVideoMimeOrExtension("video/mp4", "clip.bin"));
        assertTrue(SmartSavePathBuilder.isVideoMimeOrExtension(null, "/tmp/demo.mkv"));
        assertFalse(SmartSavePathBuilder.isVideoMimeOrExtension("image/jpeg", "/tmp/photo.jpg"));

        assertTrue(SmartSavePathBuilder.isNumericOrTelegramIdFileName("543210987654321.mp4"));
        assertTrue(SmartSavePathBuilder.isNumericOrTelegramIdFileName("4_543210987654321.mp4"));
        assertFalse(SmartSavePathBuilder.isNumericOrTelegramIdFileName("My Video 01.mp4"));

        assertTrue(SmartSavePathBuilder.shouldOverrideVideoSaveName(null, "/cache/4_123.mp4"));
        assertTrue(SmartSavePathBuilder.shouldOverrideVideoSaveName("4_123.mp4", "/cache/4_123.mp4"));
        assertTrue(SmartSavePathBuilder.shouldOverrideVideoSaveName("123456789.mp4", null));
        assertTrue(SmartSavePathBuilder.shouldOverrideVideoSaveName("VID_20270101_120000_123.mp4", null));
        assertTrue(SmartSavePathBuilder.shouldOverrideVideoSaveName("video_2027-01-01_12-00-00.mp4", null));
        assertTrue(SmartSavePathBuilder.shouldOverrideVideoSaveName("temp_copy.mp4", "/cache/temp_copy.mp4"));
        assertFalse(SmartSavePathBuilder.shouldOverrideVideoSaveName("Already Named Clip.mp4", "/cache/4_123.mp4"));

        assertEquals("4_543210987", SmartSavePathBuilder.extractDocumentIdCacheKey("/storage/Telegram Video/4_543210987.mp4"));
        assertNull(SmartSavePathBuilder.extractDocumentIdCacheKey("/storage/Telegram Video/vacation.mp4"));
    }

    @Test
    public void originalVideoNameCacheAndCrossThreadHintsSupportPathBasenameDocIdAndExpiry() {
        StoragePathHooks.clearOriginalVideoNameCachesForTest();
        try {
            StoragePathHooks.cacheOriginalVideoNameForPath(
                    "/sdcard/Telegram/Video/4_987654321.mp4", 4, 987654321L, "Concert Finale.mp4");
            assertEquals("Concert Finale.mp4",
                    StoragePathHooks.lookupOriginalVideoFileName("/sdcard/Telegram/Video/4_987654321.mp4", "video/mp4"));
            assertEquals("Concert Finale.mp4",
                    StoragePathHooks.lookupOriginalVideoFileName("4_987654321.mp4", "video/mp4"));
            assertEquals("Concert Finale.mp4",
                    StoragePathHooks.lookupOriginalVideoFileName("/other/path/4_987654321.mp4", "video/mp4"));
            assertEquals("Concert Finale.mp4",
                    StoragePathHooks.lookupOriginalVideoFileName("2_987654321.mp4", "video/mp4"));
            assertNull(StoragePathHooks.lookupOriginalVideoFileName("4_111111111.mp4", "video/mp4"));

            StoragePathHooks.recordPendingVideoNameHint("/cache/4_555666.mp4", "Demo Clip.mp4", 1_000L);
            assertEquals("Demo Clip.mp4",
                    StoragePathHooks.consumePendingVideoNameHint("4_555666.mp4", null, 2_000L));

            StoragePathHooks.recordPendingVideoNameHint("/cache/4_777888.mp4", "Expired Clip.mp4", 1_000L);
            assertNull(StoragePathHooks.consumePendingVideoNameHint("4_777888.mp4", "/cache/4_777888.mp4", 20_000L));
        } finally {
            StoragePathHooks.clearOriginalVideoNameCachesForTest();
        }
    }
}
