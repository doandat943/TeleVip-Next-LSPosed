package com.magiii.televipnext.features.privacy;

import org.junit.Test;

import java.util.Arrays;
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

        assertTrue(ShortLinkResolver.isPrivateOrLoopbackHost("127.0.0.1"));
        assertTrue(ShortLinkResolver.isPrivateOrLoopbackHost("10.0.0.1"));
        assertTrue(ShortLinkResolver.isPrivateOrLoopbackHost("192.168.1.1"));
        assertTrue(ShortLinkResolver.isPrivateOrLoopbackHost("172.16.0.5"));
        assertTrue(ShortLinkResolver.isPrivateOrLoopbackHost("169.254.169.254"));
        assertTrue(ShortLinkResolver.isPrivateOrLoopbackHost("localhost"));
        assertTrue(ShortLinkResolver.isPrivateOrLoopbackHost("[::1]"));
        assertFalse(ShortLinkResolver.isPrivateOrLoopbackHost("172.32.0.1"));
        assertFalse(ShortLinkResolver.isPrivateOrLoopbackHost("1.1.1.1"));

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
        assertEquals("On (3/4)", CleanLinksConfig.formatSummaryLabel(st, "On", "Off"));
        st.cleanClipboardCopy = true;
        assertEquals("On (4/4)", CleanLinksConfig.formatSummaryLabel(st, "On", "Off"));

        CleanLinksConfig.State roundTrip = CleanLinksConfig.parse(CleanLinksConfig.serialize(st));
        assertTrue(roundTrip.enabled);
        assertTrue(roundTrip.cleanClipboardCopy);
        assertTrue(roundTrip.safeLinkPreview);
    }
}
