package com.magiii.televipnext.features.privacy.links;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LinkMismatchDetectorTest {

    @Test
    public void detectsDomainAndUrlMismatches() {
        LinkMismatchDetector.CheckResult r1 =
                LinkMismatchDetector.check("google.com", "https://evil.example/login");
        assertTrue(r1.suspicious);
        assertEquals(LinkMismatchDetector.Reason.DOMAIN_MISMATCH, r1.reason);
        assertEquals("google.com", r1.displayedTarget);
        assertEquals("evil.example", r1.targetHost);

        LinkMismatchDetector.CheckResult r2 =
                LinkMismatchDetector.check("https://github.com/org/repo", "https://phish.net/steal");
        assertTrue(r2.suspicious);
        assertEquals(LinkMismatchDetector.Reason.DOMAIN_MISMATCH, r2.reason);

        // Subdomain spoofing: google.com.evil.com != google.com
        LinkMismatchDetector.CheckResult r3 =
                LinkMismatchDetector.check("google.com", "https://google.com.evil.com/auth");
        assertTrue(r3.suspicious);
        assertEquals(LinkMismatchDetector.Reason.DOMAIN_MISMATCH, r3.reason);

        // Multi-part public suffix must not collapse co.uk
        LinkMismatchDetector.CheckResult r4 =
                LinkMismatchDetector.check("bank.co.uk", "https://phish.co.uk/signin");
        assertTrue(r4.suspicious);
        assertEquals(LinkMismatchDetector.Reason.DOMAIN_MISMATCH, r4.reason);

        // Userinfo spoofing
        LinkMismatchDetector.CheckResult r5 =
                LinkMismatchDetector.check("google.com", "https://google.com@evil.com/login");
        assertTrue(r5.suspicious);
        assertEquals(LinkMismatchDetector.Reason.DOMAIN_MISMATCH, r5.reason);
        assertEquals("evil.com", r5.targetHost);

        // Non-HTTP scheme masquerading as domain
        LinkMismatchDetector.CheckResult r6 =
                LinkMismatchDetector.check("google.com", "javascript:alert(1)");
        assertTrue(r6.suspicious);
        assertEquals(LinkMismatchDetector.Reason.DOMAIN_MISMATCH, r6.reason);

        // Mismatched email
        LinkMismatchDetector.CheckResult r7 =
                LinkMismatchDetector.check("support@example.com", "mailto:scam@attacker.org");
        assertTrue(r7.suspicious);
        assertEquals(LinkMismatchDetector.Reason.DOMAIN_MISMATCH, r7.reason);
    }

    @Test
    public void detectsTelegramLinkMismatchesAndAllowsAliases() {
        LinkMismatchDetector.CheckResult spoof1 =
                LinkMismatchDetector.check("t.me/official", "https://t.me/scammer");
        assertTrue(spoof1.suspicious);
        assertEquals(LinkMismatchDetector.Reason.DOMAIN_MISMATCH, spoof1.reason);

        LinkMismatchDetector.CheckResult spoof2 =
                LinkMismatchDetector.check("t.me/official", "https://evil.example/official");
        assertTrue(spoof2.suspicious);
        assertEquals(LinkMismatchDetector.Reason.DOMAIN_MISMATCH, spoof2.reason);

        assertFalse(LinkMismatchDetector.check("t.me/official", "https://t.me/official").suspicious);
        assertFalse(LinkMismatchDetector.check("t.me/official", "https://telegram.me/official/42?start=1").suspicious);
        assertFalse(LinkMismatchDetector.check("t.me/official", "tg://resolve?domain=official").suspicious);

        // Legitimate self-links for private/preview/special Telegram paths (zero false positives)
        assertFalse(LinkMismatchDetector.check("t.me/c/123456/789", "https://t.me/c/123456/789").suspicious);
        assertFalse(LinkMismatchDetector.check("t.me/s/durov", "https://t.me/s/durov").suspicious);
        assertFalse(LinkMismatchDetector.check("t.me/s/durov", "https://t.me/durov").suspicious);
        assertFalse(LinkMismatchDetector.check("t.me/addstickers/MyPack", "https://t.me/addstickers/MyPack").suspicious);
        assertFalse(LinkMismatchDetector.check("t.me/joinchat/AbCdEf", "https://t.me/joinchat/AbCdEf").suspicious);
        assertFalse(LinkMismatchDetector.check("t.me/joinchat/AbCdEf", "https://t.me/+AbCdEf").suspicious);
        assertFalse(LinkMismatchDetector.check("t.me/joinchat/AbCdEf", "tg://join?invite=AbCdEf").suspicious);
        assertFalse(LinkMismatchDetector.check("t.me/boost/channel", "https://t.me/boost/channel").suspicious);

        // Invite hash spoofing & private/special path mismatches MUST warn
        assertTrue(LinkMismatchDetector.check("t.me/+GoodInvite", "https://t.me/+EvilInvite").suspicious);
        assertTrue(LinkMismatchDetector.check("t.me/+GoodInvite", "https://t.me/scammer").suspicious);
        assertTrue(LinkMismatchDetector.check("t.me/joinchat/GoodHash", "https://t.me/joinchat/EvilHash").suspicious);
        assertTrue(LinkMismatchDetector.check("t.me/c/123456/789", "https://t.me/c/999999/789").suspicious);
        assertTrue(LinkMismatchDetector.check("t.me/addstickers/GoodPack", "https://t.me/addstickers/EvilPack").suspicious);
    }

    @Test
    public void detectsBidiControlsInDisplayOrTarget() {
        String[] controls = {"\u202A", "\u202B", "\u202C", "\u202D", "\u202E",
                "\u2066", "\u2067", "\u2068", "\u2069", "\u200E", "\u200F"};
        for (String ctrl : controls) {
            LinkMismatchDetector.CheckResult rDisplay =
                    LinkMismatchDetector.check("doc" + ctrl + "gnp.exe", "https://example.com/file");
            assertTrue("Expected BiDi detection for U+" + Integer.toHexString(ctrl.charAt(0)), rDisplay.suspicious);
            assertEquals(LinkMismatchDetector.Reason.BIDI_OVERRIDE, rDisplay.reason);

            LinkMismatchDetector.CheckResult rUrl =
                    LinkMismatchDetector.check("Click here", "https://example.com/" + ctrl + "abc");
            assertTrue(rUrl.suspicious);
            assertEquals(LinkMismatchDetector.Reason.BIDI_OVERRIDE, rUrl.reason);
        }
    }

    @Test
    public void detectsPunycodeAndHomographSpoofing() {
        LinkMismatchDetector.CheckResult punyTarget =
                LinkMismatchDetector.check("Click here", "https://xn--pple-43d.com/login");
        assertTrue(punyTarget.suspicious);
        assertEquals(LinkMismatchDetector.Reason.HOMOGRAPH_OR_PUNYCODE, punyTarget.reason);

        LinkMismatchDetector.CheckResult punyDisplay =
                LinkMismatchDetector.check("xn--80ak6aa92e.com", "https://example.com");
        assertTrue(punyDisplay.suspicious);
        assertEquals(LinkMismatchDetector.Reason.HOMOGRAPH_OR_PUNYCODE, punyDisplay.reason);

        // Mixed Latin + Cyrillic (Cyrillic 'а' U+0430)
        LinkMismatchDetector.CheckResult mixedCyr =
                LinkMismatchDetector.check("\u0430pple.com", "https://example.com");
        assertTrue(mixedCyr.suspicious);
        assertEquals(LinkMismatchDetector.Reason.HOMOGRAPH_OR_PUNYCODE, mixedCyr.reason);

        // All-Cyrillic label paired with ASCII .com TLD
        LinkMismatchDetector.CheckResult cyrCom =
                LinkMismatchDetector.check("\u0430\u0440\u0440\u04CF\u0435.com", "https://example.com");
        assertTrue(cyrCom.suspicious);
        assertEquals(LinkMismatchDetector.Reason.HOMOGRAPH_OR_PUNYCODE, cyrCom.reason);

        // Mixed Latin + Greek (Greek 'ο' U+03BF)
        LinkMismatchDetector.CheckResult mixedGreek =
                LinkMismatchDetector.check("g\u03BFogle.com", "https://example.com");
        assertTrue(mixedGreek.suspicious);
        assertEquals(LinkMismatchDetector.Reason.HOMOGRAPH_OR_PUNYCODE, mixedGreek.reason);

        // Legitimate Cyrillic IDN with native .рф TLD must pass
        assertFalse(LinkMismatchDetector.check("\u043F\u0440\u0438\u0432\u0435\u0442.\u0440\u0444",
                "https://\u043F\u0440\u0438\u0432\u0435\u0442.\u0440\u0444/page").suspicious);
    }

    @Test
    public void allowsBenignProseLinksAndMatchingDomains() {
        String[] benign = {
                "Click here",
                "Source",
                "Download",
                "Read more",
                "Official Channel",
                "Xem thêm",
                "Node.js",
                "index.html",
                "README.md",
                "photo.jpg",
                "v13.5.0"
        };
        for (String text : benign) {
            assertFalse("False positive for: " + text,
                    LinkMismatchDetector.check(text, "https://example.org/resource").suspicious);
        }

        // Matching domains / subdomains / email
        assertFalse(LinkMismatchDetector.check("google.com", "https://accounts.google.com/signin").suspicious);
        assertFalse(LinkMismatchDetector.check("https://www.google.com/a", "https://google.com/b").suspicious);
        assertFalse(LinkMismatchDetector.check("admin@example.com", "mailto:admin@example.com?subject=hi").suspicious);
    }
}
