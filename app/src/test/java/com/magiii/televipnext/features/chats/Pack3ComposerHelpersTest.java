package com.magiii.televipnext.features.chats;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class Pack3ComposerHelpersTest {

    @Test
    public void autoMergeAcceptsEligibleTextAndShiftsUtf16Entities() {
        long now = 100_000L;
        Object e1 = new Object();
        Object e2 = new Object();
        // Include a surrogate-pair emoji (2 UTF-16 code units) in prev text
        String prevText = "Hi \uD83D\uDE00"; // length 5
        String nextText = "world!";

        AutoMergePolicy.Slot prev = new AutoMergePolicy.Slot(
                0, 42L, 0, 101, 0, prevText,
                Collections.singletonList(new AutoMergePolicy.EntityItem(0, 2, e1)),
                now - 5_000L, true, true);
        AutoMergePolicy.Candidate next = new AutoMergePolicy.Candidate(
                0, 42L, 0, 0, nextText,
                Collections.singletonList(new AutoMergePolicy.EntityItem(0, 5, e2)),
                true, false, false, 0L, false, false, false, false);

        AutoMergePolicy.MergeResult res = AutoMergePolicy.evaluate(prev, next, now, 120);
        assertTrue(res.eligible);
        assertEquals("Hi \uD83D\uDE00\nworld!", res.mergedText);
        assertEquals(2, res.mergedEntities.size());
        assertEquals(0, res.mergedEntities.get(0).offset);
        assertEquals(2, res.mergedEntities.get(0).length);
        assertEquals(prevText.length() + 1, res.mergedEntities.get(1).offset);
        assertEquals(5, res.mergedEntities.get(1).length);
        assertEquals(0x800, AutoMergePolicy.computeEditFlags(false));
        assertEquals(0x808, AutoMergePolicy.computeEditFlags(true));
    }

    @Test
    public void autoMergeRejectsAllIneligibleCasesAndBoundaryLength() {
        long now = 200_000L;
        AutoMergePolicy.Slot basePrev = new AutoMergePolicy.Slot(
                0, 42L, 10, 50, 10, "first", null, now - 10_000L, true, true);
        AutoMergePolicy.Candidate baseNext = new AutoMergePolicy.Candidate(
                0, 42L, 10, 10, "second", null, true, false, false, 0L, false, false, false, false);

        assertFalse(AutoMergePolicy.evaluate(null, baseNext, now, 120).eligible);
        assertFalse(AutoMergePolicy.evaluate(basePrev, null, now, 120).eligible);
        assertFalse(AutoMergePolicy.evaluate(
                new AutoMergePolicy.Slot(0, 42L, 10, 50, 10, "a", null, now - 1000L, false, true),
                baseNext, now, 120).eligible);
        assertFalse(AutoMergePolicy.evaluate(
                new AutoMergePolicy.Slot(0, 42L, 10, 50, 10, "a", null, now - 1000L, true, false),
                baseNext, now, 120).eligible);
        assertFalse(AutoMergePolicy.evaluate(
                new AutoMergePolicy.Slot(0, 42L, 10, -5, 10, "a", null, now - 1000L, true, true),
                baseNext, now, 120).eligible);
        assertFalse(AutoMergePolicy.evaluate(basePrev,
                new AutoMergePolicy.Candidate(0, 42L, 10, 10, "b", null, false, false, false, 0L, false, false, false, false),
                now, 120).eligible);
        assertFalse(AutoMergePolicy.evaluate(basePrev,
                new AutoMergePolicy.Candidate(0, 42L, 10, 10, "b", null, true, true, false, 0L, false, false, false, false),
                now, 120).eligible);
        assertFalse(AutoMergePolicy.evaluate(basePrev,
                new AutoMergePolicy.Candidate(0, 42L, 10, 10, "b", null, true, false, true, 0L, false, false, false, false),
                now, 120).eligible);
        assertFalse(AutoMergePolicy.evaluate(basePrev,
                new AutoMergePolicy.Candidate(0, 42L, 10, 10, "b", null, true, false, false, 5L, false, false, false, false),
                now, 120).eligible);
        assertFalse(AutoMergePolicy.evaluate(basePrev,
                new AutoMergePolicy.Candidate(1, 42L, 10, 10, "b", null, true, false, false, 0L, false, false, false, false),
                now, 120).eligible);
        assertFalse(AutoMergePolicy.evaluate(basePrev,
                new AutoMergePolicy.Candidate(0, 99L, 10, 10, "b", null, true, false, false, 0L, false, false, false, false),
                now, 120).eligible);
        assertFalse(AutoMergePolicy.evaluate(basePrev,
                new AutoMergePolicy.Candidate(0, 42L, 11, 10, "b", null, true, false, false, 0L, false, false, false, false),
                now, 120).eligible);
        assertFalse(AutoMergePolicy.evaluate(basePrev,
                new AutoMergePolicy.Candidate(0, 42L, 10, 99, "b", null, true, false, false, 0L, false, false, false, false),
                now, 120).eligible);
        assertFalse(AutoMergePolicy.evaluate(basePrev, baseNext, now + 120_000L, 120).eligible);
        assertFalse(AutoMergePolicy.evaluate(basePrev,
                new AutoMergePolicy.Candidate(0, 42L, 10, 10, "/help", null, true, false, false, 0L, false, false, false, false),
                now, 120).eligible);
        assertFalse(AutoMergePolicy.evaluate(
                new AutoMergePolicy.Slot(0, 42L, 10, 50, 10, "/start", null, now - 1000L, true, true),
                baseNext, now, 120).eligible);

        // Secret chat (encrypted dialog ID) must never merge via TL_messages_editMessage.
        long secretDid = 0x4000000000000000L | 12345L;
        assertTrue(AutoMergePolicy.isEncryptedDialog(secretDid));
        assertFalse(AutoMergePolicy.isEncryptedDialog(-1001234567890L));
        assertFalse(AutoMergePolicy.isEncryptedDialog(42L));
        AutoMergePolicy.MergeResult encRes = AutoMergePolicy.evaluate(
                new AutoMergePolicy.Slot(0, secretDid, 0, 50, 0, "hello", null, now - 1000L, true, true),
                new AutoMergePolicy.Candidate(0, secretDid, 0, 0, "world", null, true, false, false, 0L, false, false, false, false),
                now, 120);
        assertFalse(encRes.eligible);
        assertEquals("encrypted_dialog", encRes.reason);

        // Exact 4096 UTF-16 limit accepted; 4097 rejected.
        char[] exactA = new char[2000];
        Arrays.fill(exactA, 'a');
        char[] exactB = new char[2095]; // 2000 + 1 + 2095 == 4096
        Arrays.fill(exactB, 'b');
        AutoMergePolicy.Slot sExact = new AutoMergePolicy.Slot(
                0, 42L, 0, 1, 0, new String(exactA), null, now - 1000L, true, true);
        assertTrue(AutoMergePolicy.evaluate(sExact,
                new AutoMergePolicy.Candidate(0, 42L, 0, 0, new String(exactB), null, true, false, false, 0L, false, false, false, false),
                now, 120).eligible);
        assertFalse(AutoMergePolicy.evaluate(sExact,
                new AutoMergePolicy.Candidate(0, 42L, 0, 0, new String(exactB) + "c", null, true, false, false, 0L, false, false, false, false),
                now, 120).eligible);
    }

    @Test
    public void autoMergePeerInvalidationEditEchoAndThreadNormalization() {
        AutoMergePolicy policy = new AutoMergePolicy();
        policy.recordOutgoing(new AutoMergePolicy.Slot(0, 10L, 0, 5, 0, "one", null, 1000L, true, true));
        policy.recordOutgoing(new AutoMergePolicy.Slot(0, 20L, 0, 6, 0, "other", null, 1000L, true, true));

        // Incoming on dialog 10 invalidates only dialog 10.
        policy.invalidate(0, 10L, 2000L);
        assertNull(policy.getSlot(0, 10L));
        assertTrue(policy.isInvalidatedAfter(0, 10L, 1500L));
        assertNotNull(policy.getSlot(0, 20L));

        // In-flight guard and committed edit echo keep chaining alive; external edit invalidates.
        assertTrue(policy.tryMarkInFlight(0, 20L, 6));
        assertFalse(policy.tryMarkInFlight(0, 20L, 6));
        policy.commitMerged(0, 20L, 6, "other\ntwo", null);
        policy.invalidateIfExternalEdit(0, 20L, 6, "other\ntwo", 2500L);
        assertNotNull(policy.getSlot(0, 20L));
        policy.invalidateIfExternalEdit(0, 20L, 6, "edited externally", 2600L);
        assertNull(policy.getSlot(0, 20L));

        // Delete invalidation
        policy.recordOutgoing(new AutoMergePolicy.Slot(0, 30L, 0, 99, 0, "keep?", null, 3000L, true, true));
        policy.invalidateIfAnyMessageDeleted(0, Collections.singletonList(99), 3100L);
        assertNull(policy.getSlot(0, 30L));

        // Thread ID normalization & slight positive clock skew clamping
        assertTrue(Arrays.equals(new int[]{10, 10}, AutoMergePolicy.normalizeThreadIds(10, 0, false)));
        assertTrue(Arrays.equals(new int[]{10, 10}, AutoMergePolicy.normalizeThreadIds(0, 10, true)));
        assertTrue(Arrays.equals(new int[]{10, 25}, AutoMergePolicy.normalizeThreadIds(10, 25, true)));
        assertTrue(Arrays.equals(new int[]{0, 25}, AutoMergePolicy.normalizeThreadIds(0, 25, false)));
        assertEquals(50_000L, AutoMergePolicy.serverDateSecToSentAtMs(53, 50_000L));
        assertEquals(10_000L, AutoMergePolicy.serverDateSecToSentAtMs(10, 50_000L));

        // Bypass token consumed cleanly (used by AutoSplit follow-ups and RPC failure fallback)
        Object token = new Object();
        assertFalse(ChatComposerHooks.consumeAutoMergeBypass(token));
        ChatComposerHooks.markAutoMergeBypass(token);
        assertTrue(ChatComposerHooks.consumeAutoMergeBypass(token));
        assertFalse(ChatComposerHooks.consumeAutoMergeBypass(token));
    }

    @Test
    public void charCounterFormatsEmptyNormalWarnAndOverStates() {
        assertFalse(ComposerCharCounterHelper.format("", 4096).visible);
        assertFalse(ComposerCharCounterHelper.format(null, 4096).visible);

        ComposerCharCounterHelper.BadgeState normal = ComposerCharCounterHelper.format("hello", 4096);
        assertTrue(normal.visible);
        assertEquals("5", normal.text);
        assertEquals(ComposerCharCounterHelper.SEVERITY_NORMAL, normal.severity);

        char[] nearText = new char[3687];
        Arrays.fill(nearText, 'x');
        ComposerCharCounterHelper.BadgeState warn = ComposerCharCounterHelper.format(new String(nearText), 4096);
        assertEquals("3687/4096", warn.text);
        assertEquals(ComposerCharCounterHelper.SEVERITY_WARN, warn.severity);

        char[] overCap = new char[1025];
        Arrays.fill(overCap, 'c');
        int stdLimit = ComposerCharCounterHelper.resolveLimit(true, false);
        int premLimit = ComposerCharCounterHelper.resolveLimit(true, true);
        assertEquals(1024, stdLimit);
        assertEquals(2048, premLimit);
        ComposerCharCounterHelper.BadgeState over = ComposerCharCounterHelper.format(new String(overCap), stdLimit);
        assertEquals("1025/1024", over.text);
        assertEquals(ComposerCharCounterHelper.SEVERITY_OVER, over.severity);
        ComposerCharCounterHelper.BadgeState premOk = ComposerCharCounterHelper.format(new String(overCap), premLimit);
        assertEquals("1025", premOk.text);
        assertEquals(ComposerCharCounterHelper.SEVERITY_NORMAL, premOk.severity);
    }

    @Test
    public void mentionSeparatorHandlesModesPunctuationAndManualTyping() {
        assertNull(MentionSeparatorHelper.buildReplacement("", 0, 0, "@alice ", MentionSeparatorHelper.MODE_OFF));
        assertEquals("@alice, ",
                MentionSeparatorHelper.buildReplacement("", 0, 0, "@alice ", MentionSeparatorHelper.MODE_COMMA));
        assertEquals("@alice: ",
                MentionSeparatorHelper.buildReplacement("", 0, 0, "@alice", MentionSeparatorHelper.MODE_COLON));
        // Avoid duplicating existing punctuation (even across spaces)
        assertNull(MentionSeparatorHelper.buildReplacement("@alice, hi", 0, 6, "@alice ", MentionSeparatorHelper.MODE_COMMA));
        assertNull(MentionSeparatorHelper.buildReplacement("@alice : hi", 0, 6, "@alice ", MentionSeparatorHelper.MODE_COLON));
        // Reject bare '@' or prose
        assertNull(MentionSeparatorHelper.buildReplacement("", 0, 0, "@", MentionSeparatorHelper.MODE_COMMA));
        assertNull(MentionSeparatorHelper.buildReplacement("", 0, 0, "@alice hello", MentionSeparatorHelper.MODE_COMMA));
        // TextWatcher fallback ignores single-char typing and catches multi-char autocomplete
        assertNull(MentionSeparatorHelper.detectAutocompleteInsertion("a", 0, 1, MentionSeparatorHelper.MODE_COMMA));
        assertNull(MentionSeparatorHelper.detectAutocompleteInsertion("foo@bar ", 3, 5, MentionSeparatorHelper.MODE_COMMA));
        assertEquals("@bob, ",
                MentionSeparatorHelper.detectAutocompleteInsertion("@bob ", 0, 5, MentionSeparatorHelper.MODE_COMMA));
    }

    @Test
    public void screenshotCaptionFilterDropsOemFilenamesAndPreservesProse() {
        assertTrue(ScreenshotCaptionFilter.shouldDropCaption(
                "Screenshot_2026-12-30-14-30-00-123_com.android.chrome.png", null));
        assertTrue(ScreenshotCaptionFilter.shouldDropCaption(
                "Screenshot_20261230_143000_Telegram.jpg", null));
        assertTrue(ScreenshotCaptionFilter.shouldDropCaption(
                "Screen Shot 2026-12-30 at 14.30.00.png", null));
        assertTrue(ScreenshotCaptionFilter.shouldDropCaption(
                "Screenshot 2026-12-30 14.30.00", null));
        assertTrue(ScreenshotCaptionFilter.shouldDropCaption(
                "Screenshot (12).png", null));
        assertTrue(ScreenshotCaptionFilter.shouldDropCaption(
                "screencap_20261230_143000.png", null));
        assertTrue(ScreenshotCaptionFilter.shouldDropCaption(
                "截屏_20261230_143000.png", null));
        assertTrue(ScreenshotCaptionFilter.shouldDropCaption(
                "Screenshot_20261230_143000", "/storage/emulated/0/Pictures/Screenshots/Screenshot_20261230_143000.png"));

        // Never drop genuine user-typed captions or non-screenshot filenames
        assertFalse(ScreenshotCaptionFilter.shouldDropCaption("Look at this bug", "/storage/Screenshots/Screenshot_20261230_143000.png"));
        assertFalse(ScreenshotCaptionFilter.shouldDropCaption("Screenshot looks broken", null));
        assertFalse(ScreenshotCaptionFilter.shouldDropCaption("Screenshot_2026 is cool", null));
        assertFalse(ScreenshotCaptionFilter.shouldDropCaption("Here is the screenshot 2026-12-30", null));
        assertFalse(ScreenshotCaptionFilter.shouldDropCaption("Screenshot", null));
        assertFalse(ScreenshotCaptionFilter.shouldDropCaption("IMG_20261230_143000.jpg", null));
        assertFalse(ScreenshotCaptionFilter.shouldDropCaption("Screenshot_20261230_143000.png\nextra line", null));
        assertFalse(ScreenshotCaptionFilter.shouldDropCaption("", null));
        assertFalse(ScreenshotCaptionFilter.shouldDropCaption(null, null));
    }
}
