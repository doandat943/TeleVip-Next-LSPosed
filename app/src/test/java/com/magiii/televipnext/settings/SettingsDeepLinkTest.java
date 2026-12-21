package com.magiii.televipnext.settings;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.features.privacy.links.UrlCleaner;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SettingsDeepLinkTest {

    @Test
    public void buildUrlEmitsExactCanonicalIdsWithoutAliasOrSuffixRewriting() {
        assertEquals("https://t.me/televipnext?setting=HideOnline", SettingsDeepLink.buildUrl(Keys.HideOnline));
        assertEquals("https://t.me/televipnext?setting=Vault", SettingsDeepLink.buildUrl(Keys.Vault));
        assertEquals("https://t.me/televipnext?setting=DesignStudio", SettingsDeepLink.buildUrl(Keys.DesignStudio));
        assertEquals("https://t.me/televipnext?setting=FullExport", SettingsDeepLink.buildUrl(Keys.FullExport));
        assertEquals("https://t.me/televipnext?setting=BackupRestore", SettingsDeepLink.buildUrl(Keys.BackupRestore));
        assertEquals("https://t.me/televipnext?setting=LiquidGlass", SettingsDeepLink.buildUrl(Keys.LiquidGlass));
        assertEquals("https://t.me/televipnext?setting=Credits", SettingsDeepLink.buildUrl(Keys.Credits));
        assertEquals("https://t.me/televipnext?setting=Playback", SettingsDeepLink.buildUrl(Keys.Playback));
        assertEquals("https://t.me/televipnext?setting=ChatComposer", SettingsDeepLink.buildUrl(Keys.ChatComposer));
        assertEquals("https://t.me/televipnext?setting=ChatScreen", SettingsDeepLink.buildUrl(Keys.ChatScreen));
        assertEquals("https://t.me/televipnext?setting=ChatList", SettingsDeepLink.buildUrl(Keys.ChatList));
        assertEquals("https://t.me/televipnext?setting=ForwardAttribution", SettingsDeepLink.buildUrl(Keys.ForwardAttribution));
        assertEquals("https://t.me/televipnext?setting=SpecialContacts", SettingsDeepLink.buildUrl(Keys.SpecialContacts));
        assertEquals("https://t.me/televipnext?setting=BlockAds", SettingsDeepLink.buildUrl(Keys.BlockAds));
        assertEquals("https://t.me/televipnext?setting=HideStories", SettingsDeepLink.buildUrl(Keys.HideStories));
        assertEquals("https://t.me/televipnext?setting=KeepDisappearingMedia", SettingsDeepLink.buildUrl(Keys.KeepDisappearingMedia));
        assertEquals("https://t.me/televipnext?setting=UnlockContentSaving", SettingsDeepLink.buildUrl(Keys.UnlockContentSaving));
        assertEquals("https://t.me/televipnext?setting=EditHistory", SettingsDeepLink.buildUrl(Keys.EditHistory));
        assertEquals("https://t.me/televipnext?setting=DisableNextTopic", SettingsDeepLink.buildUrl(Keys.DisableNextTopic));
        assertEquals("https://t.me/televipnext?setting=LocalPremium", SettingsDeepLink.buildUrl(Keys.LocalPremium));

        assertNull(SettingsDeepLink.buildUrl(null));
        assertNull(SettingsDeepLink.buildUrl("   "));
        assertNull(SettingsDeepLink.buildUrl("invalid key with spaces"));
    }

    @Test
    public void buildOptionUrlEmitsSheetDotOptionAndRoundTrips() {
        String receiveOnlyUrl = SettingsDeepLink.buildOptionUrl(Keys.PrivacyShield, "ReceiveOnly");
        assertEquals("https://t.me/televipnext?setting=PrivacyShield.ReceiveOnly", receiveOnlyUrl);
        assertEquals(
                new SettingsDeepLink.Target(Keys.PrivacyShield, "ReceiveOnly"),
                SettingsDeepLink.parseTarget(receiveOnlyUrl));

        String skipUrl = SettingsDeepLink.buildOptionUrl(Keys.Playback, "DoubleTapSkip");
        assertEquals("https://t.me/televipnext?setting=Playback.DoubleTapSkip", skipUrl);
        assertEquals(
                new SettingsDeepLink.Target(Keys.Playback, "DoubleTapSkip"),
                SettingsDeepLink.parseTarget(skipUrl));

        String bugUrl = SettingsDeepLink.buildOptionUrl(Keys.Credits, "BugReport");
        assertEquals("https://t.me/televipnext?setting=Credits.BugReport", bugUrl);
        assertEquals(
                new SettingsDeepLink.Target(Keys.Credits, "BugReport"),
                SettingsDeepLink.parseTarget(bugUrl));

        String resetUrl = SettingsDeepLink.buildOptionUrl(Keys.BackupRestore, "FactoryReset");
        assertEquals("https://t.me/televipnext?setting=BackupRestore.FactoryReset", resetUrl);
        assertEquals(
                new SettingsDeepLink.Target(Keys.BackupRestore, "FactoryReset"),
                SettingsDeepLink.parseTarget(resetUrl));

        String chatScreenUrl = SettingsDeepLink.buildOptionUrl(Keys.ChatScreen, "HideGreetingStickers");
        assertEquals("https://t.me/televipnext?setting=ChatScreen.HideGreetingStickers", chatScreenUrl);
        assertEquals(
                new SettingsDeepLink.Target(Keys.ChatScreen, "HideGreetingStickers"),
                SettingsDeepLink.parseTarget(chatScreenUrl));

        // Master toggle matching sheet ID collapses to sheet root URL cleanly
        assertEquals(
                "https://t.me/televipnext?setting=PrivacyShield",
                SettingsDeepLink.buildOptionUrl(Keys.PrivacyShield, Keys.PrivacyShield));
    }

    @Test
    public void parseTargetSupportsWebHostsAndTelegramSchemes() {
        assertEquals("HideOnline",
                SettingsDeepLink.parseTargetKey("https://t.me/televipnext?setting=HideOnline"));
        assertEquals("HideTypingRecording",
                SettingsDeepLink.parseTargetKey("HTTPS://T.ME/TeleVipNext/?foo=1&setting=HideTypingRecording#section"));
        assertEquals("Credits.BugReport",
                SettingsDeepLink.parseTargetKey("http://telegram.me/televipnext?setting=Credits.BugReport"));
        assertEquals("Vault",
                SettingsDeepLink.parseTargetKey("https://telegram.dog/televipnext?setting=Vault"));
        assertEquals("LiquidGlass",
                SettingsDeepLink.parseTargetKey("https://t.me/televipnext?setting=LiquidGlass"));
        assertEquals("Playback.StartVideosMuted",
                SettingsDeepLink.parseTargetKey("https://t.me/televipnext?setting=Playback.StartVideosMuted"));

        SettingsDeepLink.Target vaultTarget = SettingsDeepLink.parseTarget("https://t.me/televipnext?setting=Vault");
        assertNotNull(vaultTarget);
        assertEquals(Keys.Vault, vaultTarget.parentKey);
        assertNull(vaultTarget.optionId);

        // tg:// shorthand formats
        assertEquals("HideOnline",
                SettingsDeepLink.parseTargetKey("tg://televipnext?setting=HideOnline"));
        assertEquals("HideOnline",
                SettingsDeepLink.parseTargetKey("tg://televipnext/HideOnline"));
        assertEquals("HideOnline",
                SettingsDeepLink.parseTargetKey("tg://televipnext/HideOnline/"));
        assertEquals("HideOnline",
                SettingsDeepLink.parseTargetKey("tg://settings/televipnext/HideOnline"));
        assertEquals("HideOnline",
                SettingsDeepLink.parseTargetKey("tg://settings/televipnext?setting=HideOnline"));
        assertEquals("PrivacyShield.ReceiveOnly",
                SettingsDeepLink.parseTargetKey("tg://televipnext/PrivacyShield.ReceiveOnly"));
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
        assertNull(SettingsDeepLink.parseTargetKey("tg://televip?setting=HideOnline"));
        assertNull(SettingsDeepLink.parseTargetKey("tg://televip/HideOnline"));
        assertNull(SettingsDeepLink.parseTargetKey("tg://settings/televip/HideOnline"));

        // Invalid / unsafe keys
        assertNull(SettingsDeepLink.parseTargetKey("https://t.me/televipnext?setting="));
        assertNull(SettingsDeepLink.parseTargetKey("https://t.me/televipnext?setting=.Hidden"));
        assertNull(SettingsDeepLink.parseTargetKey("https://t.me/televipnext?setting=Vault."));
        assertNull(SettingsDeepLink.parseTargetKey("https://t.me/televipnext?setting=A.B.C"));
        assertNull(SettingsDeepLink.parseTargetKey("https://t.me/televipnext?setting=a/b"));
        assertNull(SettingsDeepLink.parseTargetKey("https://t.me/televipnext?setting=foo%20bar"));
        assertNull(SettingsDeepLink.parseTargetKey("https://t.me/televipnext?setting=<script>"));
        assertNull(SettingsDeepLink.parseTargetKey(null));
        assertNull(SettingsDeepLink.parseTargetKey(""));
    }

    @Test
    public void stealthGuardBlocksHiddenChatsRootAndSubOptionsOnlyWhenStealthActive() {
        assertTrue(SettingsDeepLink.isStealthBlocked(Keys.HiddenChats, true));
        assertTrue(SettingsDeepLink.isStealthBlocked("HiddenChats", true));
        assertTrue(SettingsDeepLink.isStealthBlocked("HiddenChats.Biometric", true));
        assertTrue(SettingsDeepLink.isStealthBlocked("hiddenchats.stealthsettings", true));
        assertFalse(SettingsDeepLink.isStealthBlocked("HiddenChats.Biometric", false));
        assertFalse(SettingsDeepLink.isStealthBlocked(Keys.HideOnline, true));
        assertFalse(SettingsDeepLink.isStealthBlocked(null, true));
    }

    @Test
    public void urlCleanerPreservesCanonicalFlatAndSheetOptionDeepLinks() {
        String flatLink = SettingsDeepLink.buildUrl(Keys.HideTypingRecording);
        assertEquals(flatLink, UrlCleaner.cleanUrl(flatLink));
        String cleanedFlat = UrlCleaner.cleanUrl(flatLink + "&utm_source=share");
        assertEquals(Keys.HideTypingRecording, SettingsDeepLink.parseTargetKey(cleanedFlat));

        String optLink = SettingsDeepLink.buildOptionUrl(Keys.PrivacyShield, "ReceiveOnly");
        assertEquals(optLink, UrlCleaner.cleanUrl(optLink));
        String cleanedOpt = UrlCleaner.cleanUrl(optLink + "&si=12345");
        assertEquals(
                new SettingsDeepLink.Target(Keys.PrivacyShield, "ReceiveOnly"),
                SettingsDeepLink.parseTarget(cleanedOpt));
    }

    @Test
    public void highlightPulseAndCenteredScrollMathMeetMotionSpec() {
        // Two-beat spotlight curve: 0 -> beat1(1.0) -> trough(0.28) -> beat2(0.92) -> 0
        assertEquals(0f, SettingsDeepLinkHooks.computeHighlightPulseIntensity(0f), 0.001f);
        assertEquals(1f, SettingsDeepLinkHooks.computeHighlightPulseIntensity(0.15f), 0.001f);
        assertEquals(0.28f, SettingsDeepLinkHooks.computeHighlightPulseIntensity(0.40f), 0.01f);
        assertEquals(0.92f, SettingsDeepLinkHooks.computeHighlightPulseIntensity(0.56f), 0.001f);
        assertEquals(0f, SettingsDeepLinkHooks.computeHighlightPulseIntensity(1f), 0.001f);

        // Centered scroll places target ~1/3 from top and clamps cleanly to [0, maxScroll]
        assertEquals(0, SettingsDeepLinkHooks.computeCenteredScrollY(100, 120, 1200, 3000, 60));
        assertEquals(1640, SettingsDeepLinkHooks.computeCenteredScrollY(2000, 120, 1200, 3000, 60));
        assertEquals(3000, SettingsDeepLinkHooks.computeCenteredScrollY(4000, 120, 1200, 3000, 60));

        // Scroll duration stays bounded within [180ms, 380ms]
        assertEquals(180L, SettingsDeepLinkHooks.computeScrollDurationMs(0, 3f));
        assertTrue(SettingsDeepLinkHooks.computeScrollDurationMs(900, 3f) >= 180L);
        assertTrue(SettingsDeepLinkHooks.computeScrollDurationMs(900, 3f) <= 380L);
        assertEquals(380L, SettingsDeepLinkHooks.computeScrollDurationMs(20000, 3f));
    }
}
