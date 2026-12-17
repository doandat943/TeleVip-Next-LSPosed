package com.magiii.televipnext.features.messages.forward;

import com.magiii.televipnext.features.ghost.GhostPeerResolver;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ForwardAsCopyServerFastPathTest {

    private static ForwardAttributionFormatter.Config makeConfig(boolean enabled, boolean serverFastForward) {
        return new ForwardAttributionFormatter.Config(
                enabled,
                true, true, true, true, true, true,
                ForwardAttributionFormatter.PREFIX_FORWARDED,
                ForwardAttributionFormatter.STYLE_ITALIC,
                ForwardAttributionFormatter.POS_TOP,
                ForwardAttributionFormatter.SPACING_BLANK_LINE,
                ForwardAttributionFormatter.DEFAULT_PREFIX_FORWARDED,
                ForwardAttributionFormatter.DEFAULT_PREFIX_FROM,
                serverFastForward);
    }

    @Test
    public void configDefaultsServerFastForwardToFalseAndClonesToggle() {
        ForwardAttributionFormatter.Config legacy = new ForwardAttributionFormatter.Config(
                true, true, true, true, true, true, true, 0, 0, 0, 0);
        assertFalse("Opt-in toggle must default to false", legacy.serverFastForward);

        ForwardAttributionFormatter.Config enabled = legacy.withServerFastForward(true);
        assertTrue(enabled.serverFastForward);
        assertTrue(enabled.enabled);
        assertSame(enabled, enabled.withServerFastForward(true));

        ForwardAttributionFormatter.Config disabled = enabled.withServerFastForward(false);
        assertFalse(disabled.serverFastForward);
        assertTrue(disabled.enabled);
    }

    @Test
    public void editableMediaClassifierAllowsPhotosVideosDocsAndRejectsNonCaptionables() {
        assertTrue("Photo supports caption edit",
                ForwardAsCopyServerFastPath.isEditableMediaItem(true, false, false, false));
        assertTrue("Video/audio/file document supports caption edit",
                ForwardAsCopyServerFastPath.isEditableMediaItem(false, true, false, false));
        assertFalse("Sticker cannot be caption-edited",
                ForwardAsCopyServerFastPath.isEditableMediaItem(false, true, true, false));
        assertFalse("Round video note cannot be caption-edited",
                ForwardAsCopyServerFastPath.isEditableMediaItem(false, true, false, true));
        assertFalse("Text/webpage/poll/contact without photo or document is excluded",
                ForwardAsCopyServerFastPath.isEditableMediaItem(false, false, false, false));
    }

    @Test
    public void eligibilityRequiresOptInToggleAndSafeUnrestrictedMediaBoundaries() {
        ForwardAttributionFormatter.Config on = makeConfig(true, true);
        ForwardAttributionFormatter.Config off = makeConfig(true, false);
        ForwardAttributionFormatter.Config masterOff = makeConfig(false, true);

        // Eligible single HLS video or mixed photo+video album (2..10 items)
        assertTrue(ForwardAsCopyServerFastPath.isEligibleForServerFastPath(
                on, false, true, -1001234567890L, 0L, 1, true, true));
        assertTrue(ForwardAsCopyServerFastPath.isEligibleForServerFastPath(
                on, false, true, 123456789L, 0L, 10, true, true));

        // Opt-in toggle OFF or attribution master OFF
        assertFalse(ForwardAsCopyServerFastPath.isEligibleForServerFastPath(
                off, false, true, -1001234567890L, 0L, 2, true, true));
        assertFalse(ForwardAsCopyServerFastPath.isEligibleForServerFastPath(
                masterOff, false, true, -1001234567890L, 0L, 2, true, true));
        assertFalse(ForwardAsCopyServerFastPath.isEligibleForServerFastPath(
                null, false, true, -1001234567890L, 0L, 2, true, true));

        // Message Only mode (forwardFromMyName=true) or restricted/deleted (allowServerMediaRef=false)
        assertFalse(ForwardAsCopyServerFastPath.isEligibleForServerFastPath(
                on, true, true, -1001234567890L, 0L, 2, true, true));
        assertFalse(ForwardAsCopyServerFastPath.isEligibleForServerFastPath(
                on, false, false, -1001234567890L, 0L, 2, true, true));

        // Secret Chat, zero peer, or monoForumPeer
        long secretPeer = GhostPeerResolver.makeEncryptedDialogId(42);
        assertFalse(ForwardAsCopyServerFastPath.isEligibleForServerFastPath(
                on, false, true, secretPeer, 0L, 1, true, true));
        assertFalse(ForwardAsCopyServerFastPath.isEligibleForServerFastPath(
                on, false, true, 0L, 0L, 1, true, true));
        assertFalse(ForwardAsCopyServerFastPath.isEligibleForServerFastPath(
                on, false, true, -1001234567890L, 999L, 1, true, true));

        // Empty bucket, > 10 items, non-editable media, or heterogeneous source dialogs
        assertFalse(ForwardAsCopyServerFastPath.isEligibleForServerFastPath(
                on, false, true, -1001234567890L, 0L, 0, true, true));
        assertFalse(ForwardAsCopyServerFastPath.isEligibleForServerFastPath(
                on, false, true, -1001234567890L, 0L, 11, true, true));
        assertFalse(ForwardAsCopyServerFastPath.isEligibleForServerFastPath(
                on, false, true, -1001234567890L, 0L, 2, false, true));
        assertFalse(ForwardAsCopyServerFastPath.isEligibleForServerFastPath(
                on, false, true, -1001234567890L, 0L, 2, true, false));
    }

    @Test
    public void forwardFlagsMatchTelegram1346SerializeToStreamWireBits() {
        // Basic drop_author only
        assertEquals(0x800,
                ForwardAsCopyServerFastPath.computeForwardFlags(false, true, false, 0, 0, 0, false));

        // Silent + drop_author + drop_media_captions + topic + schedule + repeat (when field exists)
        int all = ForwardAsCopyServerFastPath.computeForwardFlags(true, true, true, 77, 1_750_000_000, 86400, true);
        assertEquals(0x20 | 0x200 | 0x400 | 0x800 | 0x1000 | 0x1000000, all);

        // Older APK without schedule_repeat_period field MUST NOT set 0x1000000
        int withoutRepeatField = ForwardAsCopyServerFastPath.computeForwardFlags(
                false, true, false, 0, 1_750_000_000, 86400, false);
        assertEquals(0x800 | 0x400, withoutRepeatField);
    }

    @Test
    public void editFlagsMatchTelegram1346SerializeToStreamWireBits() {
        // Plain message only
        assertEquals(0x800,
                ForwardAsCopyServerFastPath.computeEditFlags(false, 0, 0, false));

        // Message + entities + schedule + repeat
        int all = ForwardAsCopyServerFastPath.computeEditFlags(true, 1_750_000_000, 86400, true);
        assertEquals(0x800 | 0x8 | 0x8000 | 0x40000, all);

        // Repeat ignored when scheduleDate == 0 or field missing
        assertEquals(0x800 | 0x8,
                ForwardAsCopyServerFastPath.computeEditFlags(true, 0, 86400, true));
        assertEquals(0x800 | 0x8000,
                ForwardAsCopyServerFastPath.computeEditFlags(false, 1_750_000_000, 86400, false));
    }

    @Test
    public void selectAttributionMessageIdPrefersExactRandomIdMappingWithOrderFallback() {
        List<Long> randomIds = Arrays.asList(1001L, 2002L, 3003L);
        Map<Long, Integer> byRandom = new HashMap<>();
        byRandom.put(3003L, 503);
        byRandom.put(1001L, 501);
        byRandom.put(2002L, 502);

        // Exact random_id lookup succeeds even if orderedNewMsgIds is out of order or empty
        assertEquals(502, ForwardAsCopyServerFastPath.selectAttributionMessageId(
                randomIds, 1, byRandom, Arrays.asList(999, 998, 997)));
        assertEquals(501, ForwardAsCopyServerFastPath.selectAttributionMessageId(
                randomIds, 0, byRandom, Collections.emptyList()));

        // Fallback to orderedNewMsgIds when TL_updateMessageID was absent
        assertEquals(802, ForwardAsCopyServerFastPath.selectAttributionMessageId(
                randomIds, 1, Collections.emptyMap(), Arrays.asList(801, 802, 803)));

        // Returns 0 when neither source has a valid positive ID
        assertEquals(0, ForwardAsCopyServerFastPath.selectAttributionMessageId(
                randomIds, 2, Collections.emptyMap(), Arrays.asList(801)));
        assertEquals(0, ForwardAsCopyServerFastPath.selectAttributionMessageId(
                randomIds, -1, byRandom, Arrays.asList(801, 802)));
    }

    @Test
    public void skipsAttributionEditWhenNoHeaderOrEmptyText() {
        ForwardAttributionFormatter.FormattedHeader header = new ForwardAttributionFormatter.FormattedHeader(
                "Forwarded from Alice", "Forwarded from Alice", Collections.emptyList());
        assertTrue(ForwardAsCopyServerFastPath.shouldSkipAttributionEdit(null, "Original caption"));
        assertTrue(ForwardAsCopyServerFastPath.shouldSkipAttributionEdit(header, ""));
        assertTrue(ForwardAsCopyServerFastPath.shouldSkipAttributionEdit(header, null));
        assertFalse(ForwardAsCopyServerFastPath.shouldSkipAttributionEdit(header, "Forwarded from Alice"));
    }

    @Test
    public void classifiesRestrictionErrorsAndShortFloodWaits() {
        assertTrue(ForwardAsCopyServerFastPath.isRestrictionForwardError("CHAT_FORWARDS_RESTRICTED"));
        assertTrue(ForwardAsCopyServerFastPath.isRestrictionForwardError("400: chat_forwards_restricted"));
        assertTrue(ForwardAsCopyServerFastPath.isRestrictionForwardError("MESSAGE_PROTECTED"));
        assertFalse(ForwardAsCopyServerFastPath.isRestrictionForwardError("MESSAGE_ID_INVALID"));
        assertFalse(ForwardAsCopyServerFastPath.isRestrictionForwardError("FLOOD_WAIT_3"));
        assertFalse(ForwardAsCopyServerFastPath.isRestrictionForwardError(null));

        assertEquals(1, ForwardAsCopyServerFastPath.parseShortFloodWaitSeconds("FLOOD_WAIT_1"));
        assertEquals(5, ForwardAsCopyServerFastPath.parseShortFloodWaitSeconds("420: FLOOD_WAIT_5"));
        assertEquals(0, ForwardAsCopyServerFastPath.parseShortFloodWaitSeconds("FLOOD_WAIT_6"));
        assertEquals(0, ForwardAsCopyServerFastPath.parseShortFloodWaitSeconds("FLOOD_WAIT_0"));
        assertEquals(0, ForwardAsCopyServerFastPath.parseShortFloodWaitSeconds("MESSAGE_NOT_MODIFIED"));
        assertEquals(0, ForwardAsCopyServerFastPath.parseShortFloodWaitSeconds(null));
    }
}
