package com.magiii.televipnext.features.translator;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class CaptionComposeTranslateTest {

    @Before
    public void setUp() {
        ComposeTranslateHooks.clearDraftUndoForTests();
    }

    @After
    public void tearDown() {
        ComposeTranslateHooks.clearDraftUndoForTests();
    }

    @Test
    public void marginEndFloorsAgainstEditTextEdgeGapForTopCommentWhilePreservingChatEnterView() {
        int idleGap = 18; // 6dp @ 3x
        int btnW = 126;   // 42dp @ 3x
        int textGap = 18; // 6dp @ 3x

        // ChatAttachAlert#topCommentTextView: EditText has 96dp (288px) rightMargin for external siblings
        // (topCommentMoveButton + writeButton), while internal trailing sibling extent is 0.
        int topCommentMarginEnd = ComposeTranslateHooks.computeComposeButtonMarginEnd(0, 288, idleGap);
        assertEquals(306, topCommentMarginEnd);
        int topCommentPadEnd = ComposeTranslateHooks.computeEditTextPaddingEnd(
                0, 288, topCommentMarginEnd, btnW, textGap, true);
        assertEquals(162, topCommentPadEnd);

        // ChatAttachAlert#commentTextView (36dp = 108px rightMargin) and PhotoViewer CaptionContainerView (24dp = 72px)
        assertEquals(126, ComposeTranslateHooks.computeComposeButtonMarginEnd(0, 108, idleGap));
        assertEquals(90, ComposeTranslateHooks.computeComposeButtonMarginEnd(0, 72, idleGap));

        // External edge gap still dominates when smaller internal trailing sibling is visible
        assertEquals(306, ComposeTranslateHooks.computeComposeButtonMarginEnd(120, 288, idleGap));

        // Normal ChatActivityEnterView regression checks:
        // 1. Attach buttons hidden, etEdgeGap=5px (2dp) < idleGap=15px -> stays at idleGap (15px)
        assertEquals(15, ComposeTranslateHooks.computeComposeButtonMarginEnd(0, 5, 15));
        // 2. Paperclip visible (144px), etEdgeGap=144px -> stays at 144px (not shifted by +idleGap)
        assertEquals(144, ComposeTranslateHooks.computeComposeButtonMarginEnd(144, 144, 18));
        assertEquals(114, ComposeTranslateHooks.computeEditTextPaddingEnd(0, 144, 144, 96, 18, true));
        // 3. Paperclip + notify visible (288px), etEdgeGap=144px -> stays at 288px
        assertEquals(288, ComposeTranslateHooks.computeComposeButtonMarginEnd(288, 144, 18));
        // 4. Negative inputs clamped safely
        assertEquals(18, ComposeTranslateHooks.computeComposeButtonMarginEnd(-10, -20, 18));
    }

    @Test
    public void undoStateIsIsolatedPerEditTextInSameDialogAndAcrossReusedDialogs() {
        Object chatEditor = new Object();
        Object photoCaptionEditor = new Object();
        Object attachTopCaptionEditor = new Object();

        int account = 0;
        long dialogId = 123456789L;

        ComposeTranslateHooks.putDraftUndo(
                chatEditor,
                new ComposeTranslateHooks.DraftUndoEntry("Hello chat", "Xin chao chat", "vi", account, dialogId));
        ComposeTranslateHooks.putDraftUndo(
                photoCaptionEditor,
                new ComposeTranslateHooks.DraftUndoEntry("Sunset photo", "Anh hoang hon", "vi", account, dialogId));
        ComposeTranslateHooks.putDraftUndo(
                attachTopCaptionEditor,
                new ComposeTranslateHooks.DraftUndoEntry("Quarterly report", "Bao cao quy", "vi", account, dialogId));

        // Each editor reads back its own independent undo entry despite sharing account:dialogId
        ComposeTranslateHooks.DraftUndoEntry chatUndo = ComposeTranslateHooks.getDraftUndo(chatEditor);
        ComposeTranslateHooks.DraftUndoEntry photoUndo = ComposeTranslateHooks.getDraftUndo(photoCaptionEditor);
        ComposeTranslateHooks.DraftUndoEntry attachUndo = ComposeTranslateHooks.getDraftUndo(attachTopCaptionEditor);
        assertTrue(ComposeTranslateHooks.isUndoMatchingDraft(chatUndo, "Xin chao chat", account, dialogId));
        assertTrue(ComposeTranslateHooks.isUndoMatchingDraft(photoUndo, "Anh hoang hon", account, dialogId));
        assertTrue(ComposeTranslateHooks.isUndoMatchingDraft(attachUndo, "Bao cao quy", account, dialogId));

        // Removing/consuming caption undo never affects the underlying chat composer or another caption editor
        ComposeTranslateHooks.removeDraftUndo(photoCaptionEditor);
        assertNull(ComposeTranslateHooks.getDraftUndo(photoCaptionEditor));
        assertNotNull(ComposeTranslateHooks.getDraftUndo(chatEditor));
        assertEquals("Hello chat", ComposeTranslateHooks.getDraftUndo(chatEditor).original);
        assertNotNull(ComposeTranslateHooks.getDraftUndo(attachTopCaptionEditor));

        // Reused singleton PhotoViewer editor switched to a different chat must not match previous dialog's undo
        assertFalse(ComposeTranslateHooks.isUndoMatchingDraft(attachUndo, "Bao cao quy", account, 987654321L));
        assertFalse(ComposeTranslateHooks.isUndoMatchingDraft(attachUndo, "Bao cao quy", 1, dialogId));
    }

    @Test
    public void captionContextPrefersLiveContainerThenParentFragmentThenActiveChatFallback() {
        Object parentFrag = new Object();
        Object activeFrag = new Object();

        // 1. PhotoViewer CaptionContainerView has live (account, dialogId)
        ComposeTranslateHooks.ResolvedComposeContext pvCtx = ComposeTranslateHooks.resolveCaptionContext(
                1, 555001L,
                null, -1, 0L,
                activeFrag, 0, 111001L,
                0);
        assertEquals(1, pvCtx.account);
        assertEquals(555001L, pvCtx.dialogId);
        assertNull(pvCtx.chatFrag);

        // When active chat matches container dialogId, active fragment is linked automatically
        ComposeTranslateHooks.ResolvedComposeContext pvMatchingActive = ComposeTranslateHooks.resolveCaptionContext(
                1, 555001L,
                null, -1, 0L,
                activeFrag, 1, 555001L,
                0);
        assertEquals(1, pvMatchingActive.account);
        assertEquals(555001L, pvMatchingActive.dialogId);
        assertSame(activeFrag, pvMatchingActive.chatFrag);

        // 2. ChatAttachAlert: no CaptionContainerView, resolves from EditTextEmoji.parentFragment (ChatActivity)
        ComposeTranslateHooks.ResolvedComposeContext attachCtx = ComposeTranslateHooks.resolveCaptionContext(
                -1, 0L,
                parentFrag, 2, -100777888L,
                activeFrag, 0, 111001L,
                0);
        assertEquals(2, attachCtx.account);
        assertEquals(-100777888L, attachCtx.dialogId);
        assertSame(parentFrag, attachCtx.chatFrag);

        // 3. Fallback to ActiveChatTracker when container dialogId is unset (0L) and parentFragment is null
        ComposeTranslateHooks.ResolvedComposeContext fallbackCtx = ComposeTranslateHooks.resolveCaptionContext(
                -1, 0L,
                null, -1, 0L,
                activeFrag, 1, 222002L,
                0);
        assertEquals(1, fallbackCtx.account);
        assertEquals(222002L, fallbackCtx.dialogId);
        assertSame(activeFrag, fallbackCtx.chatFrag);

        // 4. Preserves containerAccount=0 (valid primary account) instead of dropping to fallbackAccount
        ComposeTranslateHooks.ResolvedComposeContext accZeroCtx = ComposeTranslateHooks.resolveCaptionContext(
                0, 333003L,
                null, -1, 0L,
                activeFrag, 2, 444004L,
                2);
        assertEquals(0, accZeroCtx.account);
        assertEquals(333003L, accZeroCtx.dialogId);
    }

    @Test
    public void editTextEmojiEligibilityAcceptsPhotoViewerAndChatAttachAndRejectsUnrelatedSurfaces() {
        // Accepted: PhotoViewer CaptionPhotoViewer (CaptionContainerView ancestor + STYLE_PHOTOVIEWER=3)
        assertTrue(ComposeTranslateHooks.isEligibleCaptionEditTextEmoji(
                true, false, ComposeTranslateHooks.EDIT_TEXT_EMOJI_STYLE_PHOTOVIEWER));
        // Accepted: CaptionContainerView ancestor when style field was unavailable (-1)
        assertTrue(ComposeTranslateHooks.isEligibleCaptionEditTextEmoji(true, false, -1));
        // Accepted: ChatAttachAlert commentTextView / topCommentTextView (registered + STYLE_DIALOG=1)
        assertTrue(ComposeTranslateHooks.isEligibleCaptionEditTextEmoji(
                false, true, ComposeTranslateHooks.EDIT_TEXT_EMOJI_STYLE_DIALOG));

        // Rejected: GroupCallActivity (STYLE_CALL=4)
        assertFalse(ComposeTranslateHooks.isEligibleCaptionEditTextEmoji(
                false, false, ComposeTranslateHooks.EDIT_TEXT_EMOJI_STYLE_CALL));
        assertFalse(ComposeTranslateHooks.isEligibleCaptionEditTextEmoji(
                true, false, ComposeTranslateHooks.EDIT_TEXT_EMOJI_STYLE_CALL));
        assertFalse(ComposeTranslateHooks.isEligibleCaptionEditTextEmoji(
                false, true, ComposeTranslateHooks.EDIT_TEXT_EMOJI_STYLE_CALL));

        // Rejected: ChatEditActivity / ChannelCreateActivity / GroupCreateFinalActivity (STYLE_FRAGMENT=0)
        assertFalse(ComposeTranslateHooks.isEligibleCaptionEditTextEmoji(
                false, false, ComposeTranslateHooks.EDIT_TEXT_EMOJI_STYLE_FRAGMENT));
        assertFalse(ComposeTranslateHooks.isEligibleCaptionEditTextEmoji(
                true, false, ComposeTranslateHooks.EDIT_TEXT_EMOJI_STYLE_FRAGMENT));
        assertFalse(ComposeTranslateHooks.isEligibleCaptionEditTextEmoji(
                false, true, ComposeTranslateHooks.EDIT_TEXT_EMOJI_STYLE_FRAGMENT));

        // Rejected: unrelated dialogs (STYLE_DIALOG=1 outside ChatAttachAlert)
        assertFalse(ComposeTranslateHooks.isEligibleCaptionEditTextEmoji(
                false, false, ComposeTranslateHooks.EDIT_TEXT_EMOJI_STYLE_DIALOG));
        // Rejected: Story caption container (STYLE_STORY=2)
        assertFalse(ComposeTranslateHooks.isEligibleCaptionEditTextEmoji(
                true, false, ComposeTranslateHooks.EDIT_TEXT_EMOJI_STYLE_STORY));
    }
}
