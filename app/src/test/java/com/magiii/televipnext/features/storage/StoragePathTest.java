package com.magiii.televipnext.features.storage;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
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
        assertEquals("Documents", SmartSavePathBuilder.mediaSubdirForKey(3));
        assertEquals("Downloads", SmartSavePathBuilder.mediaSubdirForKey(7));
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
}
