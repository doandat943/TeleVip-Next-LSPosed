package com.magiii.televipnext.features.chats.automation;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AutoForwardTest {

    @Test
    public void autoForwardMatchesRulesAndPreventsLoopsAndRateLimits() {
        AutoForwardConfig.State cfg = new AutoForwardConfig.State();
        cfg.enabled = true;
        AutoForwardConfig.Rule r = new AutoForwardConfig.Rule();
        r.sourceDialogId = -100111L;
        r.sourceTitle = "News";
        r.targetDialogId = 12345L;
        r.targetTitle = "Saved";
        r.mediaOnly = true;
        r.keywordFilter = "release, alert";
        r.hideSenderName = true;
        r.hideCaption = true;
        cfg.rules.add(r);

        // Round-trip
        AutoForwardConfig.State parsed = AutoForwardConfig.deserialize(AutoForwardConfig.serialize(cfg));
        assertEquals(1, parsed.rules.size());
        assertTrue(parsed.rules.get(0).hideSenderName);
        assertTrue(parsed.rules.get(0).hideCaption);

        // Match with media + keyword
        List<AutoForwardConfig.Rule> m1 = AutoForwardConfig.matchRules(
                parsed, 12345L, -100111L, false, false, true, "New RELEASE v2.0!");
        assertEquals(1, m1.size());

        // No media -> filtered out
        assertTrue(AutoForwardConfig.matchRules(
                parsed, 12345L, -100111L, false, false, false, "New RELEASE v2.0!").isEmpty());

        // Outgoing or forwarded from self -> blocked to prevent loops
        assertTrue(AutoForwardConfig.matchRules(
                parsed, 12345L, -100111L, true, false, true, "New RELEASE v2.0!").isEmpty());
        assertTrue(AutoForwardConfig.matchRules(
                parsed, 12345L, -100111L, false, true, true, "New RELEASE v2.0!").isEmpty());

        // Sliding window rate limiter: 20/min max
        AutoForwardConfig.RateLimiter limiter = new AutoForwardConfig.RateLimiter(20);
        long t0 = 1_000_000L;
        for (int i = 0; i < 20; i++) {
            assertTrue(limiter.tryAcquire(t0 + i * 100L));
        }
        assertFalse(limiter.tryAcquire(t0 + 5_000L));
        assertTrue(limiter.tryAcquire(t0 + 61_000L));
    }

    @Test
    public void autoForwardDetectsKeywordsAndCycles() {
        // Keyword filter supports positive terms, exclusion-only (-ad), and mixed (release, -beta)
        assertTrue(AutoForwardConfig.matchesKeywordFilter("Anything goes", ""));
        assertTrue(AutoForwardConfig.matchesKeywordFilter("Fresh RELEASE build", "release, alert"));
        assertFalse(AutoForwardConfig.matchesKeywordFilter("Sponsored ad here", "-ad, -promo"));
        assertTrue(AutoForwardConfig.matchesKeywordFilter("Normal announcement", "-ad, -promo"));
        assertTrue(AutoForwardConfig.matchesKeywordFilter("Production release ready", "release, -beta"));
        assertFalse(AutoForwardConfig.matchesKeywordFilter("Beta release ready", "release, -beta"));

        // Cyclic forwarding rule graph detection
        AutoForwardConfig.Rule ab = new AutoForwardConfig.Rule();
        ab.sourceDialogId = 100L;
        ab.targetDialogId = 200L;
        AutoForwardConfig.Rule bc = new AutoForwardConfig.Rule();
        bc.sourceDialogId = 200L;
        bc.targetDialogId = 300L;
        List<AutoForwardConfig.Rule> rules = Arrays.asList(ab, bc);

        // 2-hop / 3-hop cycles detected
        AutoForwardConfig.Rule ba = new AutoForwardConfig.Rule();
        ba.sourceDialogId = 200L;
        ba.targetDialogId = 100L;
        assertTrue(AutoForwardConfig.wouldCreateCycle(rules, ba, null));

        AutoForwardConfig.Rule ca = new AutoForwardConfig.Rule();
        ca.sourceDialogId = 300L;
        ca.targetDialogId = 100L;
        assertTrue(AutoForwardConfig.wouldCreateCycle(rules, ca, null));

        // Acyclic chain 300 -> 400 allowed, and re-saving existing rule ab does not self-conflict
        AutoForwardConfig.Rule cd = new AutoForwardConfig.Rule();
        cd.sourceDialogId = 300L;
        cd.targetDialogId = 400L;
        assertFalse(AutoForwardConfig.wouldCreateCycle(rules, cd, null));
        assertFalse(AutoForwardConfig.wouldCreateCycle(rules, ab.copy(), ab));
    }

    @SuppressWarnings("unused")
    private static final class FakeSendMessagesHelper {
        public void unrelatedVoid(ArrayList<Object> a, long b, boolean c, boolean d, Object extra) {}
        public int sendMessage(ArrayList<Object> msgs, long peer, boolean fromMyName, boolean noCaption,
                               boolean notify, int scheduleDate, long topicId) {
            return 1;
        }
    }

    @Test
    public void autoForwardMatchesExactIntForwardOverloadAndFifoDedup() {
        Method m = AutoForwardHooks.findExactForwardMethod(FakeSendMessagesHelper.class, Object.class);
        assertNotNull(m);
        assertEquals("sendMessage", m.getName());
        assertEquals(7, m.getParameterCount());
        assertEquals(int.class, m.getReturnType());

        AutoForwardHooks.clearProcessedKeysForTest();
        try {
            assertFalse(AutoForwardHooks.isProcessed("k-0"));
            assertTrue(AutoForwardHooks.markProcessedOnce("k-0"));
            assertTrue(AutoForwardHooks.isProcessed("k-0"));
            assertFalse(AutoForwardHooks.markProcessedOnce("k-0"));
            AutoForwardHooks.unmarkProcessed("k-0");
            assertFalse(AutoForwardHooks.isProcessed("k-0"));
            assertTrue(AutoForwardHooks.markProcessedOnce("k-0"));
            for (int i = 1; i < 512; i++) {
                assertTrue(AutoForwardHooks.markProcessedOnce("k-" + i));
            }
            // Adding the 513th entry evicts only oldest (k-0), preserving recent entries (k-511)
            assertTrue(AutoForwardHooks.markProcessedOnce("k-512"));
            assertFalse(AutoForwardHooks.markProcessedOnce("k-511"));
            assertTrue(AutoForwardHooks.markProcessedOnce("k-0"));
        } finally {
            AutoForwardHooks.clearProcessedKeysForTest();
        }
    }

    @Test
    public void autoForwardFingerprintsMedia() {
        assertNull(AutoForwardHooks.buildCopyFingerprintKey(0, 123L, "  ", null));
        String mediaFp = AutoForwardHooks.buildCopyFingerprintKey(0, 123L, "", "photo:999");
        assertNotNull(mediaFp);
        assertTrue(mediaFp.endsWith(":photo:999"));
    }

    @SuppressWarnings("unused")
    private static final class FakeSendMessagesHelperModern12 {
        public int p0(ArrayList<Object> msgs, long peer, boolean fromMyName, boolean noCaption,
                      boolean notify, int scheduleDate, int scheduleRepeat, Object replyToTopMsg,
                      int quickReply, long monoForumPeer, long paidStars, Object suggestion) {
            return 1;
        }
    }

    @SuppressWarnings("unused")
    private static final class FakeSendMessagesHelperNagram11 {
        public int sendMessage(ArrayList<Object> msgs, long peer, boolean fromMyName, boolean noCaption,
                               boolean notify, int scheduleDate, Object replyToTopMsg,
                               int quickReply, long monoForumPeer, long paidStars, Object suggestion) {
            return 1;
        }
    }

    @Test
    public void autoForwardTargetTopicSerializationAndModernOverloadsWork() {
        AutoForwardConfig.State cfg = new AutoForwardConfig.State();
        cfg.enabled = true;
        AutoForwardConfig.Rule r = new AutoForwardConfig.Rule();
        r.sourceDialogId = -100111L;
        r.sourceTitle = "Source Channel";
        r.targetDialogId = -100999L;
        r.targetTitle = "My Forum";
        r.targetTopicId = 42L;
        r.targetTopicTitle = "Releases";
        cfg.rules.add(r);

        AutoForwardConfig.Rule copied = r.copy();
        assertEquals(42L, copied.targetTopicId);
        assertEquals("Releases", copied.targetTopicTitle);

        AutoForwardConfig.State parsed = AutoForwardConfig.deserialize(AutoForwardConfig.serialize(cfg));
        assertEquals(1, parsed.rules.size());
        assertEquals(42L, parsed.rules.get(0).targetTopicId);
        assertEquals("Releases", parsed.rules.get(0).targetTopicTitle);

        // Legacy 7-arg client rejects needTopic=true so caller falls back safely to copy-with-topic
        assertNull(AutoForwardHooks.findExactForwardMethod(FakeSendMessagesHelper.class, Object.class, true));

        // Modern 12-arg client (TG 13.x / Nekogram / Plus / Cherrygram / Hihigram) places replyToTopMsg at index 7
        Method m12 = AutoForwardHooks.findExactForwardMethod(FakeSendMessagesHelperModern12.class, Object.class, true);
        assertNotNull(m12);
        assertEquals(12, m12.getParameterCount());
        Object topicSentinel = new Object();
        ArrayList<Object> msgs = new ArrayList<>();
        Object[] args12 = AutoForwardHooks.buildForwardArgs(m12.getParameterTypes(), msgs, -100999L, true, topicSentinel);
        assertNotNull(args12);
        assertEquals(12, args12.length);
        assertEquals(Boolean.TRUE, args12[3]);
        assertEquals(0, args12[6]);
        assertEquals(topicSentinel, args12[7]);

        // 11-arg client (Nagram) places replyToTopMsg at index 6
        Method m11 = AutoForwardHooks.findExactForwardMethod(FakeSendMessagesHelperNagram11.class, Object.class, true);
        assertNotNull(m11);
        assertEquals(11, m11.getParameterCount());
        Object[] args11 = AutoForwardHooks.buildForwardArgs(m11.getParameterTypes(), msgs, -100999L, false, topicSentinel);
        assertNotNull(args11);
        assertEquals(11, args11.length);
        assertEquals(topicSentinel, args11[6]);
    }
}
