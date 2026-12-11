package com.magiii.televipnext.features.chats;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class NotificationAndAutoForwardTest {

    @Test
    public void notificationGuardRulesProtectContactsBotsAndTelegramService() {
        NotificationGuardConfig.State cfg = new NotificationGuardConfig.State();
        cfg.enabled = true;
        cfg.silenceNonContacts = true;
        cfg.ignoreMentionsInMuted = true;

        // Non-contact stranger DM -> silenced
        assertTrue(NotificationGuardConfig.shouldSilenceNonContact(cfg, 999999L, 12345L, false, false, false));
        // Saved contact -> audible
        assertFalse(NotificationGuardConfig.shouldSilenceNonContact(cfg, 999999L, 12345L, true, false, false));
        // Bot -> audible
        assertFalse(NotificationGuardConfig.shouldSilenceNonContact(cfg, 999999L, 12345L, false, true, false));
        // Telegram 777000 login codes -> audible
        assertFalse(NotificationGuardConfig.shouldSilenceNonContact(cfg, 777000L, 12345L, false, false, false));
        // Saved Messages (self) -> audible
        assertFalse(NotificationGuardConfig.shouldSilenceNonContact(cfg, 12345L, 12345L, false, false, false));
        // Group -> not handled by non-contact rule
        assertFalse(NotificationGuardConfig.shouldSilenceNonContact(cfg, -100123L, 12345L, false, false, false));

        // Muted group mention/reply -> suppressed
        assertTrue(NotificationGuardConfig.shouldSuppressMutedMention(cfg, -100123L, true, true));
        assertFalse(NotificationGuardConfig.shouldSuppressMutedMention(cfg, -100123L, false, true));
        assertFalse(NotificationGuardConfig.shouldSuppressMutedMention(cfg, 999999L, true, true));

        // Round-trip & ephemeral DND summary
        NotificationGuardConfig.setDndActive(false);
        String json = NotificationGuardConfig.serialize(cfg);
        NotificationGuardConfig.State parsed = NotificationGuardConfig.deserialize(json);
        assertTrue(parsed.enabled && parsed.silenceNonContacts && parsed.ignoreMentionsInMuted);
        assertEquals("On (2/3)", NotificationGuardConfig.formatSummaryLabel(parsed, "On", "Off", "DND"));
        NotificationGuardConfig.setDndActive(true);
        try {
            assertEquals("DND", NotificationGuardConfig.formatSummaryLabel(parsed, "On", "Off", "DND"));
        } finally {
            NotificationGuardConfig.setDndActive(false);
        }
    }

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
    public void notificationGuardReleasesCountDownLatchOnCancel() {
        CountDownLatch latch = new CountDownLatch(1);
        Object[] args = new Object[]{new ArrayList<>(), Boolean.TRUE, Boolean.FALSE, latch};
        NotificationGuardHooks.releaseCountDownLatch(args);
        assertEquals(0L, latch.getCount());

        // Safe on null or args without a latch
        NotificationGuardHooks.releaseCountDownLatch(null);
        NotificationGuardHooks.releaseCountDownLatch(new Object[]{"x", 123});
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
            assertTrue(AutoForwardHooks.markProcessedOnce("k-0"));
            assertFalse(AutoForwardHooks.markProcessedOnce("k-0"));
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
}
