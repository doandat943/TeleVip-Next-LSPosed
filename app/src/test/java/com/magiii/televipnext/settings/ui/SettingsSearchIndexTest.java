package com.magiii.televipnext.settings.ui;

import com.magiii.televipnext.core.i18n.Keys;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SettingsSearchIndexTest {

    private static SettingsSearchIndex.Entry entry(
            String key, int tab, String title, String subtitle,
            String section, String tabTitle, String parentKey, String extraTerms) {
        return new SettingsSearchIndex.Entry(
                key, tab, title, subtitle, section, tabTitle, key, parentKey, extraTerms);
    }

    @Test
    public void normalizeHandlesVietnameseDiacriticsAndPunctuation() {
        assertEquals("an da xem", SettingsSearchIndex.normalize("Ẩn đã xem"));
        assertEquals("doi giao dien", SettingsSearchIndex.normalize("Đổi giao diện"));
        assertEquals("tat quang cao kenh", SettingsSearchIndex.normalize("Tắt quảng cáo (kênh)!"));
        assertEquals("", SettingsSearchIndex.normalize("   ---  "));
        assertEquals("", SettingsSearchIndex.normalize(null));
    }

    @Test
    public void splitCamelCaseTokenizesKeysAccurately() {
        assertEquals("Hide Seen Private Chat", SettingsSearchIndex.splitCamelCase("HideSeenPrivateChat"));
        assertEquals("Show User ID", SettingsSearchIndex.splitCamelCase("ShowUserID"));
        assertEquals("UI Style Settings", SettingsSearchIndex.splitCamelCase("UIStyleSettings"));
        assertEquals("hide story view", SettingsSearchIndex.splitCamelCase("hide_story-view"));
    }

    @Test
    public void searchMatchesDiacriticInsensitiveMultiWordAndCanonicalKeys() {
        List<SettingsSearchIndex.Entry> index = Arrays.asList(
                entry("HideSeen", 0, "Ẩn trạng thái đã xem", "Không gửi xác nhận đã đọc",
                        "Chế độ ẩn danh", "Quyền riêng tư", null, "Riêng tư Kênh"),
                entry("HideSeenPrivateChat", 0, "Trò chuyện riêng tư", "Không gửi đã xem với bạn bè",
                        "Chế độ ẩn danh", "Quyền riêng tư", "HideSeen", null),
                entry("LiquidGlassSettings", 2, "Kính lỏng (Liquid Glass)", "Hiệu ứng mờ trong suốt hiện đại",
                        "Giao diện", "Giao diện", null, "blur opacity crystal"),
                entry("UnlimitedPinnedChats", 3, "Ghim cuộc trò chuyện không giới hạn",
                        "Ghim nhiều hơn 5 đoạn chat trên máy", "Telegram Premium", "Công cụ", null, null)
        );

        // Diacritic-insensitive Vietnamese multi-word AND query
        List<SettingsSearchIndex.Entry> hitsVi = SettingsSearchIndex.search(index, "an da xem");
        assertEquals(2, hitsVi.size());
        assertEquals("HideSeen", hitsVi.get(0).key);

        // Child matching with AND query
        List<SettingsSearchIndex.Entry> childHits = SettingsSearchIndex.search(index, "rieng tu ban be");
        assertEquals(1, childHits.size());
        assertEquals("HideSeenPrivateChat", childHits.get(0).key);
        assertEquals("HideSeen", childHits.get(0).parentKey);

        // Canonical English camelCase key matches even when UI is Vietnamese
        List<SettingsSearchIndex.Entry> canonicalHits = SettingsSearchIndex.search(index, "unlimited pinned");
        assertEquals(1, canonicalHits.size());
        assertEquals("UnlimitedPinnedChats", canonicalHits.get(0).key);

        // Extra terms matching
        List<SettingsSearchIndex.Entry> extraHits = SettingsSearchIndex.search(index, "blur opacity");
        assertEquals(1, extraHits.size());
        assertEquals("LiquidGlassSettings", extraHits.get(0).key);

        // Empty / non-matching queries
        assertTrue(SettingsSearchIndex.search(index, "").isEmpty());
        assertTrue(SettingsSearchIndex.search(index, "   ").isEmpty());
        assertTrue(SettingsSearchIndex.search(index, "khong ton tai xyz").isEmpty());
        assertTrue(SettingsSearchIndex.search(Collections.<SettingsSearchIndex.Entry>emptyList(), "test").isEmpty());
    }

    @Test
    public void rankingPrioritizesExactTitleOverPrefixContainsSubtitleAndKey() {
        List<SettingsSearchIndex.Entry> index = Arrays.asList(
                entry("AlphaBetaProxy", 3, "Mục khác", "Mô tả chứa proxy ở giữa",
                        "Kết nối", "Công cụ", null, null),
                entry("ProxyDisplay", 2, "Hiển thị nút Proxy", "Luôn hiện biểu tượng proxy",
                        "Giao diện", "Giao diện", null, null),
                entry("AlwaysShowProxy", 2, "Proxy nhanh", "Cấu hình Proxy",
                        "Giao diện", "Giao diện", null, null),
                entry("ExactProxyItem", 2, "Proxy", "Bật tắt proxy",
                        "Giao diện", "Giao diện", null, null)
        );

        List<SettingsSearchIndex.Entry> hits = SettingsSearchIndex.search(index, "proxy");
        assertEquals(4, hits.size());
        assertEquals("ExactProxyItem", hits.get(0).key);
        assertEquals("AlwaysShowProxy", hits.get(1).key);
        assertEquals("ProxyDisplay", hits.get(2).key);
        assertEquals("AlphaBetaProxy", hits.get(3).key);
    }

    @Test
    public void sheetRouterProvidesExtraSearchTermsForEverySheetKey() {
        String[] allSheetKeys = {
                Keys.SayWhereCopyCameFrom,
                Keys.ShowMediaFileSize,
                Keys.PlaybackPack,
                Keys.ChatListUx,
                Keys.HideBottomBarTabs,
                Keys.ProxyScraper,
                Keys.CallRecording,
                Keys.MessageFilters,
                Keys.TranslatorProvider,
                Keys.ShowDeletedMessages,
                Keys.ConfirmBeforeSending,
                Keys.AutoSplitLongMessages,
                Keys.MessageContextMenu,
                Keys.AutoReply,
                Keys.AutoForward,
                Keys.NotificationGuard,
                Keys.ChatUxPack,
                Keys.ChatAppearancePack,
                Keys.SpecialContactsBtn,
                Keys.CustomMessageTimeFormat,
                Keys.PeerBadges,
                Keys.CleanTrackingLinks,
                Keys.PrivacyShield,
                Keys.CustomAppFont,
                Keys.CustomStoragePath,
                Keys.HiddenChatsVault,
                Keys.GhostOptionsAndExceptions,
                Keys.Language,
                Keys.BugReportTitle
        };

        for (String key : allSheetKeys) {
            assertTrue("Expected sheet key: " + key, SettingsSheetRouter.isSheetKey(key));
            String extra = SettingsSheetRouter.resolveExtraSearchTerms(key);
            assertNotNull("Missing extra search terms for " + key, extra);
            assertFalse("Blank extra search terms for " + key, extra.trim().isEmpty());
        }
        assertNull(SettingsSheetRouter.resolveExtraSearchTerms(null));
        assertNull(SettingsSheetRouter.resolveExtraSearchTerms("NonExistentKey"));
    }

    @Test
    public void newlyAddedExtraSearchTermsAreSearchable() {
        List<SettingsSearchIndex.Entry> index = Arrays.asList(
                entry(Keys.SayWhereCopyCameFrom, 1, "Copy Attribution", "", "Messages", "Messages",
                        null, SettingsSheetRouter.resolveExtraSearchTerms(Keys.SayWhereCopyCameFrom)),
                entry(Keys.ShowMediaFileSize, 1, "Media File Size", "", "Media", "Messages",
                        null, SettingsSheetRouter.resolveExtraSearchTerms(Keys.ShowMediaFileSize)),
                entry(Keys.HideBottomBarTabs, 2, "Bottom Bar", "", "Layout", "Appearance",
                        null, SettingsSheetRouter.resolveExtraSearchTerms(Keys.HideBottomBarTabs)),
                entry(Keys.AutoReply, 1, "Auto Reply", "", "Sending", "Messages",
                        null, SettingsSheetRouter.resolveExtraSearchTerms(Keys.AutoReply)),
                entry(Keys.CustomMessageTimeFormat, 2, "Message Time", "", "Formatting", "Appearance",
                        null, SettingsSheetRouter.resolveExtraSearchTerms(Keys.CustomMessageTimeFormat)),
                entry(Keys.PeerBadges, 2, "Peer Badges", "", "Formatting", "Appearance",
                        null, SettingsSheetRouter.resolveExtraSearchTerms(Keys.PeerBadges)),
                entry(Keys.CallRecording, 3, "Call Recording", "", "Calls", "Tools",
                        null, SettingsSheetRouter.resolveExtraSearchTerms(Keys.CallRecording)),
                entry(Keys.ChatAppearancePack, 2, "Chat Screen & Declutter", "", "Layout", "Appearance",
                        null, SettingsSheetRouter.resolveExtraSearchTerms(Keys.ChatAppearancePack)),
                entry(Keys.SpecialContactsBtn, 0, "Special Contacts Tracker", "", "Privacy", "Privacy",
                        null, SettingsSheetRouter.resolveExtraSearchTerms(Keys.SpecialContactsBtn))
        );

        assertEquals(Keys.SayWhereCopyCameFrom, SettingsSearchIndex.search(index, "forward source").get(0).key);
        assertEquals(Keys.ShowMediaFileSize, SettingsSearchIndex.search(index, "kb mb gb").get(0).key);
        assertEquals(Keys.HideBottomBarTabs, SettingsSearchIndex.search(index, "bottom navigation").get(0).key);
        assertEquals(Keys.AutoReply, SettingsSearchIndex.search(index, "afk cooldown").get(0).key);
        assertEquals(Keys.CustomMessageTimeFormat, SettingsSearchIndex.search(index, "timezone utc").get(0).key);
        assertEquals(Keys.PeerBadges, SettingsSearchIndex.search(index, "mutual contact").get(0).key);
        assertEquals(Keys.CallRecording, SettingsSearchIndex.search(index, "call record stereo").get(0).key);
        assertEquals(Keys.ChatAppearancePack, SettingsSearchIndex.search(index, "sticker scale").get(0).key);
        assertEquals(Keys.SpecialContactsBtn, SettingsSearchIndex.search(index, "special contacts").get(0).key);
    }
}
