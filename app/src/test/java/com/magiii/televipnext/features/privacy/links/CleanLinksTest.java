package com.magiii.televipnext.features.privacy.links;

import com.magiii.televipnext.core.net.SsrfGuard;

import org.junit.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CleanLinksTest {

    @Test
    public void stripsGlobalAndDomainScopedTrackersWhilePreservingEssentialParams() {
        // YouTube: strip si, pp, feature; keep v, t, list
        assertEquals(
                "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s&list=PL123",
                UrlCleaner.cleanUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ&si=abc123&t=42s&pp=ygU&feature=shared&list=PL123"));

        // youtu.be short link: strip si, keep t
        assertEquals(
                "https://youtu.be/dQw4w9WgXcQ?t=15",
                UrlCleaner.cleanUrl("https://youtu.be/dQw4w9WgXcQ?si=tracker999&t=15"));

        // X / Twitter: strip s and t
        assertEquals(
                "https://x.com/telegram/status/1234567890",
                UrlCleaner.cleanUrl("https://x.com/telegram/status/1234567890?s=20&t=AbCdEfGh"));

        // Spotify: strip si, keep fragment
        assertEquals(
                "https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT#top",
                UrlCleaner.cleanUrl("https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT?si=1234567890abcdef#top"));

        // Google Search: strip ved/ei/oq, keep q & hl
        assertEquals(
                "https://www.google.com/search?q=telegram+lsposed&hl=en",
                UrlCleaner.cleanUrl("https://www.google.com/search?q=telegram+lsposed&oq=telegram&ved=2ahUKE&ei=xyz&hl=en"));

        // Shopee: strip sp_atk & xptdk
        assertEquals(
                "https://shopee.vn/product-i.123.456",
                UrlCleaner.cleanUrl("https://shopee.vn/product-i.123.456?sp_atk=aaa-bbb&xptdk=ccc-ddd"));
    }

    @Test
    public void neverStripsRefGloballyOrModifiesTelegramAndNonHttpSchemes() {
        // GitHub ?ref=main MUST remain untouched
        String github = "https://api.github.com/repos/owner/repo/contents/README.md?ref=main";
        assertEquals(github, UrlCleaner.cleanUrl(github));

        // Telegram links & non-HTTP schemes MUST remain untouched
        String tme = "https://t.me/mybot?start=utm_campaign_123&fbclid=keepme";
        assertEquals(tme, UrlCleaner.cleanUrl(tme));
        assertEquals("tg://resolve?domain=test&utm_source=x",
                UrlCleaner.cleanUrl("tg://resolve?domain=test&utm_source=x"));
        assertEquals("mailto:test@example.com?subject=hi&utm_source=x",
                UrlCleaner.cleanUrl("mailto:test@example.com?subject=hi&utm_source=x"));
    }

    @Test
    public void preservesPercentEncodingAndFragmentWithQuestionMark() {
        String url = "https://example.com/search?q=hello%20world%2B1&utm_source=tg&fbclid=abc#section?tab=2";
        assertEquals(
                "https://example.com/search?q=hello%20world%2B1#section?tab=2",
                UrlCleaner.cleanUrl(url));

        // Query only inside fragment must not be touched
        String fragOnly = "https://example.com/app#route?utm_source=keep";
        assertEquals(fragOnly, UrlCleaner.cleanUrl(fragOnly));
    }

    @Test
    public void standaloneClipboardCleaningIgnoresMultiWordTextAndCode() {
        assertEquals(
                "https://example.com/article",
                UrlCleaner.cleanStandaloneUrl("https://example.com/article?utm_medium=social&fbclid=999"));

        String codeSnippet = "curl \"https://example.com/api?utm_source=test\"";
        assertEquals(codeSnippet, UrlCleaner.cleanStandaloneUrl(codeSnippet));

        String multiLine = "https://example.com/a?utm_source=1\nhttps://example.com/b?utm_source=2";
        assertEquals(multiLine, UrlCleaner.cleanStandaloneUrl(multiLine));
    }

    @Test
    public void cleansOutgoingTextAndRemapsEntityOffsetsWhileSkippingCodeBlocks() {
        // "See https://x.com/a/status/1?s=20&t=abc and bold!"
        String url = "https://x.com/a/status/1?s=20&t=abc";
        String text = "See " + url + " and bold!";
        int boldOffset = text.indexOf("bold");
        UrlCleaner.EntityRange boldSpan = new UrlCleaner.EntityRange(0, boldOffset, 4, false);

        UrlCleaner.TextCleanResult res = UrlCleaner.cleanTextAndRemapEntities(
                text, Collections.singletonList(boldSpan));
        assertTrue(res.changed);
        assertEquals(1, res.cleanedUrlCount);
        assertEquals("See https://x.com/a/status/1 and bold!", res.text);
        assertEquals("bold", res.text.substring(boldSpan.offset, boldSpan.offset + boldSpan.length));

        // URL inside Code/Pre entity MUST NOT be modified
        String codeText = "Run: https://x.com/a/status/1?s=20&t=abc";
        UrlCleaner.EntityRange preSpan = new UrlCleaner.EntityRange(0, 5, codeText.length() - 5, true);
        UrlCleaner.TextCleanResult skipped = UrlCleaner.cleanTextAndRemapEntities(
                codeText, Collections.singletonList(preSpan));
        assertFalse(skipped.changed);
        assertEquals(codeText, skipped.text);
    }

    @Test
    public void detectsShortLinksSecurityWarningsAndHtmlRedirects() {
        assertTrue(ShortLinkResolver.isShortLink("https://bit.ly/3xAbCdE"));
        assertTrue(ShortLinkResolver.isShortLink("https://t.co/abc123"));
        assertTrue(ShortLinkResolver.isShortLink("https://vt.tiktok.com/ZSY12345/"));
        assertTrue(ShortLinkResolver.isShortLink("https://shope.ee/abcDEF"));
        // Root path without slug should NOT trigger preview
        assertFalse(ShortLinkResolver.isShortLink("https://bit.ly/"));
        assertFalse(ShortLinkResolver.isShortLink("https://bit.ly"));
        assertFalse(ShortLinkResolver.isShortLink("https://youtube.com/watch?v=123"));
        assertFalse(ShortLinkResolver.isShortLink("tg://resolve?domain=bitly"));

        // Punycode & private/loopback detection
        assertTrue(ShortLinkResolver.isPunycodeHost("xn--pple-43d.com"));
        assertTrue(ShortLinkResolver.isPunycodeHost("login.xn--80ak6aa92e.com"));
        assertFalse(ShortLinkResolver.isPunycodeHost("example.com"));

        assertTrue(SsrfGuard.isPrivateOrLoopbackHost("127.0.0.1"));
        assertTrue(SsrfGuard.isPrivateOrLoopbackHost("10.0.0.1"));
        assertTrue(SsrfGuard.isPrivateOrLoopbackHost("192.168.1.1"));
        assertTrue(SsrfGuard.isPrivateOrLoopbackHost("172.16.0.5"));
        assertTrue(SsrfGuard.isPrivateOrLoopbackHost("169.254.169.254"));
        assertTrue(SsrfGuard.isPrivateOrLoopbackHost("localhost"));
        assertTrue(SsrfGuard.isPrivateOrLoopbackHost("[::1]"));
        assertFalse(SsrfGuard.isPrivateOrLoopbackHost("172.32.0.1"));
        assertFalse(SsrfGuard.isPrivateOrLoopbackHost("1.1.1.1"));

        // t.co meta-refresh extraction
        String tcoHtml = "<html><head><META http-equiv=\"refresh\" content=\"0;URL=https://example.org/post?utm_source=tco\"></head></html>";
        assertEquals("https://example.org/post?utm_source=tco", ShortLinkResolver.extractHtmlRedirectUrl(tcoHtml));

        // Relative URL resolution & scheme check
        assertEquals("https://example.com/target",
                ShortLinkResolver.resolveRelativeUrl("https://example.com/a/b", "/target"));
        assertFalse(ShortLinkResolver.isHttpOrHttps("intent://scan/#Intent;end"));
        assertFalse(ShortLinkResolver.isHttpOrHttps("javascript:alert(1)"));
    }

    @Test
    public void configSerializationAndSummary() {
        CleanLinksConfig.State st = new CleanLinksConfig.State();
        assertEquals("Off", CleanLinksConfig.formatSummaryLabel(st, "On", "Off"));
        st.enabled = true;
        assertEquals("On (5/9)", CleanLinksConfig.formatSummaryLabel(st, "On", "Off"));
        st.cleanClipboardCopy = true;
        assertEquals("On (6/9)", CleanLinksConfig.formatSummaryLabel(st, "On", "Off"));

        CleanLinksConfig.State roundTrip = CleanLinksConfig.parse(CleanLinksConfig.serialize(st));
        assertTrue(roundTrip.enabled);
        assertTrue(roundTrip.cleanClipboardCopy);
        assertTrue(roundTrip.safeLinkPreview);
        assertTrue(roundTrip.warnMismatchedLinks);
        assertTrue(roundTrip.unwrapRedirects);
    }

    @Test
    public void unwrapsRedirectTrackersAndAppliesCustomClearUrlsWithRedosGuard() {
        // Google redirect + UTM stripped
        String googleBounce = "https://www.google.com/url?q=https%3A%2F%2Fexample.org%2Fpost%3Futm_source%3Dtg%26id%3D7&sa=D&ust=123";
        assertEquals("https://example.org/post?id=7", UrlCleaner.cleanUrl(googleBounce));

        // YouTube redirect
        String ytBounce = "https://www.youtube.com/redirect?q=https%3A%2F%2Fgithub.com%2Frepo%3Ffbclid%3Dxyz&redir_token=abc";
        assertEquals("https://github.com/repo", UrlCleaner.cleanUrl(ytBounce));

        // href.li carries the raw destination URL: '+' and %20 are literal data
        assertEquals("https://example.org/search?q=a+b%20c",
                ClearUrlsRuleEngine.unwrapRedirectUrl(
                        "https://href.li/?https://example.org/search?q=a+b%20c"));

        // Partially encoded Google redirect with raw scheme and encoded '?'
        assertEquals("https://example.org/search?q=a+b",
                UrlCleaner.cleanUrl(
                        "https://www.google.com/url?q=https://example.org/search%3Fq%3Da%2Bb%26utm_source%3Dtg&sa=D"));

        // Fully encoded redirect preserves literal '+' and single-decodes '%2520'
        assertEquals("https://example.org/search?q=a+b%20c",
                UrlCleaner.cleanUrl(
                        "https://www.google.com/url?q=https%3A%2F%2Fexample.org%2Fsearch%3Fq%3Da+b%2520c%26utm_source%3Dtg"));

        // Raw destination with nested percent-encoded param is not double-decoded
        assertEquals("https://example.org/login?next=https%3A%2F%2Fapp.example.org%2Fhome",
                ClearUrlsRuleEngine.unwrapRedirectUrl(
                        "https://www.google.com/url?q=https://example.org/login?next=https%3A%2F%2Fapp.example.org%2Fhome"));

        // Reject unsafe javascript: redirect
        String badBounce = "https://www.google.com/url?q=javascript%3Aalert(1)";
        assertTrue(ClearUrlsRuleEngine.unwrapRedirectUrl(badBounce).startsWith("https://www.google.com/url"));

        // ReDoS safety guard rejects catastrophic nested quantifiers
        assertFalse(ClearUrlsRuleEngine.isSafeRegex("(a+)+$"));
        assertFalse(ClearUrlsRuleEngine.isSafeRegex("(.*)*foo"));
        assertTrue(ClearUrlsRuleEngine.isSafeRegex("track_[a-z0-9]+"));

        // Custom ClearURLs JSON parsing & application
        String clearUrlsJson = "{\"providers\":{\"demo\":{\"urlPattern\":\"^https?://demo\\\\.example/\",\"rules\":[\"custom_trk\",\"(a+)+\"]}}}";
        ClearUrlsRuleEngine.RuleSet rs = ClearUrlsRuleEngine.parseClearUrlsJson(clearUrlsJson);
        assertEquals(1, rs.providers.size());
        assertEquals(1, rs.loadedPatternCount);
        assertEquals(1, rs.skippedUnsafeCount);

        ClearUrlsRuleEngine.setCustomRuleSet(rs);
        try {
            assertEquals("https://demo.example/page?keep=1",
                    UrlCleaner.cleanUrl("https://demo.example/page?keep=1&custom_trk=999"));
        } finally {
            ClearUrlsRuleEngine.setCustomRuleSet(null);
        }
    }

    @Test
    public void rewritesSocialLinkPreviews() {
        List<LinkPreviewFixer.Rule> rules = LinkPreviewFixer.parseRules(LinkPreviewFixer.DEFAULT_RULES);
        assertEquals("https://fixupx.com/elon/status/12345",
                LinkPreviewFixer.rewriteUrl("https://x.com/elon/status/12345", rules));
        // Profile URL on x.com must NOT be rewritten by x.com/*/status/*
        assertEquals("https://x.com/telegram",
                LinkPreviewFixer.rewriteUrl("https://x.com/telegram", rules));
        assertEquals("https://kkinstagram.com/reel/AbCd123/",
                LinkPreviewFixer.rewriteUrl("https://www.instagram.com/reel/AbCd123/", rules));
    }

    @Test
    public void secretChatDialogIdBitmaskAllowsModern64BitUsers() {
        // Modern 2021+ Telegram user IDs >= 2^32 MUST NOT be misclassified as secret chats
        assertFalse(CleanLinksHooks.isSecretChatDialogId(5_000_000_000L));
        assertFalse(CleanLinksHooks.isSecretChatDialogId(7_891_234_567L));
        assertFalse(CleanLinksHooks.isSecretChatDialogId(123456L));
        assertFalse(CleanLinksHooks.isSecretChatDialogId(-1001234567890L));
        assertFalse(CleanLinksHooks.isSecretChatDialogId(0L));

        // Real Telegram encrypted dialog IDs have bit 62 set and sign bit clear
        assertTrue(CleanLinksHooks.isSecretChatDialogId(0x4000000000000000L | 98765L));
        assertFalse(CleanLinksHooks.isSecretChatDialogId(0xC000000000000000L | 98765L));

        // IN_OPEN_URL_CORE depth stays balanced
        assertEquals(0, CleanLinksHooks.getOpenUrlCoreDepth());
        CleanLinksHooks.pushOpenUrlCoreDepth();
        assertEquals(1, CleanLinksHooks.getOpenUrlCoreDepth());
        CleanLinksHooks.popOpenUrlCoreDepth();
        assertEquals(0, CleanLinksHooks.getOpenUrlCoreDepth());
    }

    @Test
    public void ipv6UlaCheckDoesNotFlagPublicFdFcDomainsAndUnwrapRedirectsToggleRespected() {
        assertFalse(SsrfGuard.isPrivateOrLoopbackHost("fdroid.org"));
        assertFalse(SsrfGuard.isPrivateOrLoopbackHost("fda.gov"));
        assertFalse(SsrfGuard.isPrivateOrLoopbackHost("fc2.com"));
        assertTrue(SsrfGuard.isPrivateOrLoopbackHost("[fc00::1]"));
        assertTrue(SsrfGuard.isPrivateOrLoopbackHost("[fd12:3456::1]"));
        assertTrue(SsrfGuard.isPrivateOrLoopbackHost("[fe80::1]"));

        String bounce = "https://www.google.com/url?q=https%3A%2F%2Fexample.org%2Fpost&utm_source=tg";
        assertEquals("https://www.google.com/url?q=https%3A%2F%2Fexample.org%2Fpost",
                UrlCleaner.cleanStandaloneUrl(bounce, false));
        assertEquals("https://example.org/post",
                UrlCleaner.cleanStandaloneUrl(bounce, true));

        String msg = "Link " + bounce + " tail";
        UrlCleaner.EntityRange tail = new UrlCleaner.EntityRange(0, msg.indexOf("tail"), 4, false);
        UrlCleaner.TextCleanResult noUnwrap =
                UrlCleaner.cleanTextAndRemapEntities(msg, Collections.singletonList(tail), false);
        assertTrue(noUnwrap.text.startsWith("Link https://www.google.com/url?q="));
        assertEquals("tail", noUnwrap.text.substring(tail.offset, tail.offset + tail.length));
    }
}
