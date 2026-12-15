package com.magiii.televipnext.settings;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.features.privacy.links.UrlCleaner;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SettingsDeepLinkTest {

    @Test
    public void buildUrlUsesCanonicalTelegramClickableFormatAndNormalizesAliases() {
        assertEquals(
                "https://t.me/televipnext?setting=HideOnline",
                SettingsDeepLink.buildUrl(Keys.HideOnline));
        assertEquals(
                "https://t.me/televipnext?setting=LiquidGlassSettings",
                SettingsDeepLink.buildUrl(Keys.LiquidGlass));
        assertEquals(
                "https://t.me/televipnext?setting=CreditsTitle",
                SettingsDeepLink.buildUrl("credits"));
        assertNull(SettingsDeepLink.buildUrl(null));
        assertNull(SettingsDeepLink.buildUrl("   "));
        assertNull(SettingsDeepLink.buildUrl("invalid key with spaces"));
    }

    @Test
    public void parseTargetKeySupportsAllCanonicalAndTelegramSchemes() {
        assertEquals("HideOnline",
                SettingsDeepLink.parseTargetKey("https://t.me/televipnext?setting=HideOnline"));
        assertEquals("HideTypingRecording",
                SettingsDeepLink.parseTargetKey("HTTPS://T.ME/TeleVipNext/?foo=1&setting=HideTypingRecording#section"));
        assertEquals("BugReportTitle",
                SettingsDeepLink.parseTargetKey("http://telegram.me/televipnext?setting=BugReportTitle"));
        assertEquals("VaultTitle",
                SettingsDeepLink.parseTargetKey("https://telegram.dog/televipnext?setting=vault"));
        assertEquals("LiquidGlassSettings",
                SettingsDeepLink.parseTargetKey("https://t.me/televipnext?setting=LiquidGlass"));

        // tg:// shorthand formats
        assertEquals("HideOnline",
                SettingsDeepLink.parseTargetKey("tg://televip?setting=HideOnline"));
        assertEquals("HideOnline",
                SettingsDeepLink.parseTargetKey("tg://televip/HideOnline"));
        assertEquals("HideOnline",
                SettingsDeepLink.parseTargetKey("tg://televipnext/HideOnline/"));
        assertEquals("HideOnline",
                SettingsDeepLink.parseTargetKey("tg://settings/televip/HideOnline"));
        assertEquals("HideOnline",
                SettingsDeepLink.parseTargetKey("tg://settings/televip?setting=HideOnline"));
        assertEquals("HideTypingRecording",
                SettingsDeepLink.parseTargetKey("tg://televipnext?setting=HideTypingRecording"));
    }

    @Test
    public void parseTargetKeyRejectsPlainChannelAndUnrelatedOrMalformedUrls() {
        // Plain developer channel link MUST NOT be hijacked
        assertNull(SettingsDeepLink.parseTargetKey("https://t.me/televipnext"));
        assertNull(SettingsDeepLink.parseTargetKey("https://t.me/televipnext/"));
        assertNull(SettingsDeepLink.parseTargetKey("https://t.me/televipnext/123"));
        assertNull(SettingsDeepLink.parseTargetKey("https://t.me/televipnext?start=abc"));

        // Other channels or external domains
        assertNull(SettingsDeepLink.parseTargetKey("https://t.me/telegram?setting=HideOnline"));
        assertNull(SettingsDeepLink.parseTargetKey("https://example.com/televipnext?setting=HideOnline"));
        assertNull(SettingsDeepLink.parseTargetKey("tg://resolve?domain=televipnext"));
        assertNull(SettingsDeepLink.parseTargetKey("tg://settings/privacy"));

        // Invalid / unsafe keys
        assertNull(SettingsDeepLink.parseTargetKey("https://t.me/televipnext?setting="));
        assertNull(SettingsDeepLink.parseTargetKey("https://t.me/televipnext?setting=a/b"));
        assertNull(SettingsDeepLink.parseTargetKey("https://t.me/televipnext?setting=foo%20bar"));
        assertNull(SettingsDeepLink.parseTargetKey("https://t.me/televipnext?setting=<script>"));
        assertNull(SettingsDeepLink.parseTargetKey(null));
        assertNull(SettingsDeepLink.parseTargetKey(""));
    }

    @Test
    public void stealthGuardBlocksHiddenChatsDeepLinkOnlyWhenStealthActive() {
        assertTrue(SettingsDeepLink.isStealthBlocked(Keys.HiddenChatsVault, true));
        assertTrue(SettingsDeepLink.isStealthBlocked("hiddenchatsvault", true));
        assertFalse(SettingsDeepLink.isStealthBlocked(Keys.HiddenChatsVault, false));
        assertFalse(SettingsDeepLink.isStealthBlocked(Keys.HideOnline, true));
        assertFalse(SettingsDeepLink.isStealthBlocked(null, true));
    }

    @Test
    public void urlCleanerPreservesCanonicalSettingsDeepLinkQueryParam() {
        String link = SettingsDeepLink.buildUrl(Keys.HideTypingRecording);
        assertEquals(link, UrlCleaner.cleanUrl(link));
        String cleanedWithExtra = UrlCleaner.cleanUrl(link + "&utm_source=share");
        assertEquals(Keys.HideTypingRecording, SettingsDeepLink.parseTargetKey(cleanedWithExtra));
    }
}
