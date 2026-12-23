package com.magiii.televipnext.features;

import com.magiii.televipnext.features.chats.automation.AutoForwardConfig;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.messages.ZalgoSanitizer;
import com.magiii.televipnext.features.messages.time.ForwardedMessageDateFormatter;
import com.magiii.televipnext.features.privacy.links.ClearUrlsRuleEngine;
import com.magiii.televipnext.features.privacy.links.UrlCleaner;

import org.junit.Test;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class Wave3FeaturesPerfTest {

    @Test
    public void messageFilterConfig_fastSetsReflectMutationsAndNormalize() {
        MessageFilterConfig.State state = new MessageFilterConfig.State();
        state.whitelistedChats.add(new MessageFilterConfig.ChatRef(101L, "Allow"));
        MessageFilterConfig.ShadowBanEntry sb = new MessageFilterConfig.ShadowBanEntry();
        sb.peerId = 202L;
        state.shadowBans.add(sb);
        MessageFilterConfig.FilterRule rule = new MessageFilterConfig.FilterRule();
        rule.excludedChats.add(new MessageFilterConfig.ChatRef(303L, "Skip"));
        state.rules.add(rule);

        assertTrue(state.isChatWhitelisted(101L));
        assertFalse(state.isChatWhitelisted(999L));
        assertTrue(state.isShadowBanned(202L));
        assertFalse(state.isShadowBanned(888L));
        assertTrue(rule.excludesChat(303L));
        assertFalse(rule.excludesChat(777L));

        // Direct list mutation after initial cache build must stay consistent
        state.whitelistedChats.add(new MessageFilterConfig.ChatRef(404L, "Allow2"));
        state.shadowBans.remove(0);
        rule.excludedChats.add(new MessageFilterConfig.ChatRef(505L, "Skip2"));
        assertTrue(state.isChatWhitelisted(404L));
        assertFalse(state.isShadowBanned(202L));
        assertTrue(rule.excludesChat(505L));
    }

    @Test
    public void autoForwardConfig_precompiledKeywordsMatchAndTrackChanges() {
        AutoForwardConfig.State cfg = new AutoForwardConfig.State();
        cfg.enabled = true;
        AutoForwardConfig.Rule rule = new AutoForwardConfig.Rule();
        rule.enabled = true;
        rule.sourceDialogId = -1001L;
        rule.targetDialogId = -1002L;
        rule.keywordFilter = "Release, Beta, -promo";
        cfg.rules.add(rule);

        assertEquals(1, AutoForwardConfig.matchRules(
                cfg, 1L, -1001L, false, false, false, "New RELEASE build!").size());
        assertEquals(0, AutoForwardConfig.matchRules(
                cfg, 1L, -1001L, false, false, false, "New RELEASE promo").size());
        assertEquals(0, AutoForwardConfig.matchRules(
                cfg, 1L, -1001L, false, false, false, "Unrelated note").size());

        rule.keywordFilter = "urgent";
        assertEquals(1, AutoForwardConfig.matchRules(
                cfg, 1L, -1001L, false, false, false, "URGENT ping").size());
        assertEquals(0, AutoForwardConfig.matchRules(
                cfg, 1L, -1001L, false, false, false, "New release build").size());
    }

    @Test
    public void clearUrlsRuleEngine_preFilteredProvidersMatchUrlCleaner() {
        String url = "https://example.com/item?utm_source=tg&utm_medium=chat&id=42";
        List<ClearUrlsRuleEngine.ProviderRule> matched = ClearUrlsRuleEngine.matchRuleProviders(url);
        assertEquals("https://example.com/item?id=42", UrlCleaner.cleanUrl(url));
        assertFalse(ClearUrlsRuleEngine.shouldStripByMatchedProviders(matched, "id"));
    }

    @Test
    public void zalgoSanitizer_widenedBmpFastPathPreservesCleanScriptsAndCatchesMarks() {
        String cleanMultilingual = "Привет мир مرحبا สวัสดี こんにちは カタカナ 한국어";
        assertFalse(ZalgoSanitizer.needsSanitization(cleanMultilingual));
        assertEquals(cleanMultilingual, ZalgoSanitizer.sanitizeSingleLine(cleanMultilingual));

        // Cyrillic enclosing mark U+0488 must still be caught
        String cyrillicGlitch = "П\u0488р\u0489ивет";
        assertTrue(ZalgoSanitizer.needsSanitization(cyrillicGlitch));
        assertNotEquals(cyrillicGlitch, ZalgoSanitizer.sanitizeSingleLine(cyrillicGlitch));

        // Excessive combining marks on Arabic/Latin still caught
        String zalgo = "H\u0301\u0302\u0303\u0304e";
        assertTrue(ZalgoSanitizer.needsSanitization(zalgo));
        assertEquals("H\u0301\u0302e", ZalgoSanitizer.sanitizeSingleLine(zalgo));
    }

    @Test
    public void forwardedMessageDateFormatter_threadLocalCacheHandlesLocaleAndTimezoneChanges() {
        long epochSec = 1_700_000_000L; // 2023-11-14T22:13:20Z
        long sameDayNowMs = epochSec * 1000L + 60_000L;
        long olderNowMs = epochSec * 1000L + 5L * 86_400_000L;

        String utc24 = ForwardedMessageDateFormatter.formatDate(
                epochSec, sameDayNowMs, true, Locale.US, TimeZone.getTimeZone("UTC"),
                "Yesterday at", null, null);
        String utc12 = ForwardedMessageDateFormatter.formatDate(
                epochSec, sameDayNowMs, false, Locale.US, TimeZone.getTimeZone("UTC"),
                "Yesterday at", null, null);
        String plus7 = ForwardedMessageDateFormatter.formatDate(
                epochSec, sameDayNowMs, true, Locale.US, TimeZone.getTimeZone("GMT+07:00"),
                "Yesterday at", null, null);
        String older = ForwardedMessageDateFormatter.formatDate(
                epochSec, olderNowMs, true, Locale.US, TimeZone.getTimeZone("UTC"),
                "Yesterday at", null, null);

        assertEquals("22:13", utc24);
        assertEquals("10:13 PM", utc12);
        assertEquals("05:13", plus7);
        assertEquals("14 Nov, 22:13", older);
        assertEquals(Collections.emptyList(), Collections.emptyList());
    }
}
