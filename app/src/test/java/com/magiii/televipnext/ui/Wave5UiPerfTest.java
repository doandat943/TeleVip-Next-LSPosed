package com.magiii.televipnext.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.magiii.televipnext.features.ui.chatappearance.ChatScreenHooks;
import com.magiii.televipnext.settings.ui.SettingsSearchIndex;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class Wave5UiPerfTest {

    @Test
    public void settingsSearchIndexLazyNormalizationParityAcrossQueries() {
        SettingsSearchIndex.Entry e1 = new SettingsSearchIndex.Entry(
                "HideSeen", 0, "Ẩn đã xem", "Không gửi trạng thái đã đọc",
                "Chế độ ẩn danh", "Quyền riêng tư", "HideSeen", null, "Riêng tư");
        SettingsSearchIndex.Entry e2 = new SettingsSearchIndex.Entry(
                "DesignStudio", 2, "Đổi giao diện", "Tùy biến màu sắc và hiệu ứng",
                "Giao diện", "Giao diện", "DesignStudio", null, "theme atmosphere");
        SettingsSearchIndex.Entry e3 = new SettingsSearchIndex.Entry(
                "ShowUserID", 3, "Hiện ID người dùng", "Hiển thị ID trong hồ sơ",
                "Hồ sơ", "Công cụ", "ShowUserID", null, "dc");
        List<SettingsSearchIndex.Entry> index = Arrays.asList(e1, e2, e3);

        List<SettingsSearchIndex.Entry> q1 = SettingsSearchIndex.search(index, "an da xem");
        assertEquals(1, q1.size());
        assertEquals("HideSeen", q1.get(0).key);

        // Second query reuses lazily normalized fields and preserves Vietnamese 'đ' + camelCase matching
        List<SettingsSearchIndex.Entry> q2 = SettingsSearchIndex.search(index, "doi giao dien");
        assertEquals(1, q2.size());
        assertEquals("DesignStudio", q2.get(0).key);

        List<SettingsSearchIndex.Entry> q3 = SettingsSearchIndex.search(index, "show user id");
        assertEquals(1, q3.size());
        assertEquals("ShowUserID", q3.get(0).key);

        assertEquals("HideSeen", SettingsSearchIndex.search(index, "an da xem").get(0).key);
    }

    @Test
    public void stickerFileDeleteGuardZeroAllocCaseInsensitiveParity() {
        // Protected mixed-case sticker paths on cache/queue threads
        assertTrue(ChatScreenHooks.shouldProtectStickerFileDelete(
                "/data/cache/file123.TGS", "GlobalQueue"));
        assertTrue(ChatScreenHooks.shouldProtectStickerFileDelete(
                "/storage/Telegram/Stickers/pack_1.bin", "stageQueueThread"));
        assertTrue(ChatScreenHooks.shouldProtectStickerFileDelete(
                "/storage/Telegram/Sticker_01.WEBP", "CacheCleaner"));
        assertTrue(ChatScreenHooks.shouldProtectStickerFileDelete(
                "/storage/Telegram/doc.tgs", "cleanWorker"));

        // Excluded paths & threads
        assertFalse(ChatScreenHooks.shouldProtectStickerFileDelete(
                "/data/cache/file123.tgs.tmp", "GlobalQueue"));
        assertFalse(ChatScreenHooks.shouldProtectStickerFileDelete(
                "/data/TeleVipNext/stickers/a.tgs", "GlobalQueue"));
        assertFalse(ChatScreenHooks.shouldProtectStickerFileDelete(
                "/storage/Telegram/photo_123.webp", "GlobalQueue"));
        assertFalse(ChatScreenHooks.shouldProtectStickerFileDelete(
                "/storage/Telegram/photo_123.jpg", "CacheCleaner"));
        assertFalse(ChatScreenHooks.shouldProtectStickerFileDelete(
                "/data/cache/file123.tgs", "main"));
        assertFalse(ChatScreenHooks.shouldProtectStickerFileDelete("", "GlobalQueue"));
        assertFalse(ChatScreenHooks.shouldProtectStickerFileDelete("/a.tgs", ""));
    }
}
