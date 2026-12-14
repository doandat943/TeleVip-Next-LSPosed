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
}
