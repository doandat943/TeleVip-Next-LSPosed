package com.magiii.televipnext.features.ui.chatappearance;

import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

import com.magiii.televipnext.features.ui.chatappearance.ChatGestureActionDispatcher.MessageFacts;
import com.magiii.televipnext.features.ui.chatappearance.ChatScreenConfig.ChatGestureAction;
import com.magiii.televipnext.xposed.pipelines.BubbleSideButton;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ChatGesturesTest {

    @SuppressWarnings("unused")
    private static class UnobfuscatedChatListView {
        void processTouchEvent(MotionEvent ev) {}
        void helper(MotionEvent ev) {}
    }

    @SuppressWarnings("unused")
    private static class R8ChatListView {
        void J1(MotionEvent ev) {}
        boolean onInterceptTouchEvent(MotionEvent ev) { return false; }
        boolean onTouchEvent(MotionEvent ev) { return false; }
    }

    @SuppressWarnings("unused")
    private static class AmbiguousChatListView {
        void a(MotionEvent ev) {}
        void b(MotionEvent ev) {}
    }

    @SuppressWarnings("unused")
    private static class UnrelatedView {
        void a() {}
        boolean b(MotionEvent ev) { return false; }
    }

    private static MessageFacts baseFacts(
            boolean isService,
            boolean isOutgoing,
            boolean isDeleted,
            boolean isForwarded,
            boolean hasText,
            boolean translateEligible,
            boolean alreadyTranslated,
            boolean hasMedia,
            boolean isPhotoOrVideo,
            boolean isSavedMessages,
            boolean isChannelOrGroup,
            int dateSec,
            long nowSec,
            boolean aiAvailable,
            boolean isBookmarked) {
        return new MessageFacts(
                42,
                isChannelOrGroup ? -100123456L : (isSavedMessages ? 777L : 999L),
                0,
                isService,
                isOutgoing,
                isDeleted,
                isForwarded,
                hasText,
                translateEligible,
                alreadyTranslated,
                hasMedia,
                isPhotoOrVideo,
                isSavedMessages,
                isChannelOrGroup,
                dateSec,
                nowSec,
                aiAvailable,
                isBookmarked);
    }

    @Test
    public void actionFromIdAndSlotSanitizationWorkCleanly() {
        assertEquals(ChatGestureAction.DEFAULT, ChatGestureAction.fromId(null));
        assertEquals(ChatGestureAction.DEFAULT, ChatGestureAction.fromId(""));
        assertEquals(ChatGestureAction.DEFAULT, ChatGestureAction.fromId("unknown_action"));
        assertEquals(ChatGestureAction.FORWARD_NO_QUOTE, ChatGestureAction.fromId("  FORWARD_NO_QUOTE "));
        assertEquals(ChatGestureAction.MULTI_ACTION_PICKER, ChatGestureAction.fromId("multi_action_picker"));

        // Swipe treats REPLY as DEFAULT (native swipe-to-reply)
        assertEquals(ChatGestureAction.DEFAULT, ChatGestureAction.sanitizeForSwipe(null));
        assertEquals(ChatGestureAction.DEFAULT, ChatGestureAction.sanitizeForSwipe(ChatGestureAction.REPLY));
        assertEquals(ChatGestureAction.NONE, ChatGestureAction.sanitizeForSwipe(ChatGestureAction.NONE));
        assertEquals(ChatGestureAction.COPY, ChatGestureAction.sanitizeForSwipe(ChatGestureAction.COPY));

        // Side button treats NONE as DEFAULT (off/hidden)
        assertEquals(ChatGestureAction.DEFAULT, ChatGestureAction.sanitizeForSideButton(null));
        assertEquals(ChatGestureAction.DEFAULT, ChatGestureAction.sanitizeForSideButton(ChatGestureAction.NONE));
        assertEquals(ChatGestureAction.REPLY, ChatGestureAction.sanitizeForSideButton(ChatGestureAction.REPLY));
        assertEquals(ChatGestureAction.BOOKMARK, ChatGestureAction.sanitizeForSideButton(ChatGestureAction.BOOKMARK));

        // Side button priority sits after translate (10) and filter rehide (20)
        assertEquals(30, BubbleSideButton.PRIORITY_CUSTOM_ACTION);
        assertTrue(BubbleSideButton.PRIORITY_CUSTOM_ACTION > BubbleSideButton.PRIORITY_FILTER_REHIDE);
    }

    @Test
    public void legacyDisableDoubleTapMigratesBothWaysAndRoundTrips() {
        // Legacy JSON with disableDoubleTapReaction=true and no doubleTapAction -> NONE
        ChatScreenConfig.State fromLegacyTrue = ChatScreenConfig.deserialize(
                "{\"enabled\":true,\"disableDoubleTapReaction\":true}");
        assertEquals(ChatGestureAction.NONE, fromLegacyTrue.effectiveDoubleTapAction());
        assertEquals(ChatGestureAction.NONE, fromLegacyTrue.doubleTapAction);
        assertTrue(fromLegacyTrue.disableDoubleTapReaction);
        assertEquals(1, fromLegacyTrue.activeCount());

        // Legacy JSON with disableDoubleTapReaction=false -> DEFAULT
        ChatScreenConfig.State fromLegacyFalse = ChatScreenConfig.deserialize(
                "{\"enabled\":true,\"disableDoubleTapReaction\":false}");
        assertEquals(ChatGestureAction.DEFAULT, fromLegacyFalse.effectiveDoubleTapAction());
        assertFalse(fromLegacyFalse.disableDoubleTapReaction);
        assertEquals(0, fromLegacyFalse.activeCount());

        // Explicit doubleTapAction wins over stale legacy flag
        ChatScreenConfig.State explicitWins = ChatScreenConfig.deserialize(
                "{\"enabled\":true,\"disableDoubleTapReaction\":true,\"doubleTapAction\":\"copy\"}");
        assertEquals(ChatGestureAction.COPY, explicitWins.effectiveDoubleTapAction());
        assertFalse(explicitWins.disableDoubleTapReaction);

        // Legacy Java field mutation keeps serialize/copy/activeCount synced
        ChatScreenConfig.State legacyField = new ChatScreenConfig.State();
        legacyField.enabled = true;
        legacyField.disableDoubleTapReaction = true;
        assertEquals(ChatGestureAction.NONE, legacyField.effectiveDoubleTapAction());
        assertEquals(1, legacyField.activeCount());
        ChatScreenConfig.State copied = legacyField.copy();
        assertEquals(ChatGestureAction.NONE, copied.doubleTapAction);
        assertTrue(copied.disableDoubleTapReaction);

        // Full round-trip of all three gesture slots
        ChatScreenConfig.State full = new ChatScreenConfig.State();
        full.enabled = true;
        full.setDoubleTapAction(ChatGestureAction.BOOKMARK);
        full.setSwipeAction(ChatGestureAction.MULTI_ACTION_PICKER);
        full.setSideButtonAction(ChatGestureAction.FORWARD_NO_QUOTE);
        assertFalse(full.disableDoubleTapReaction);
        assertEquals(3, full.activeCount());

        ChatScreenConfig.State restored = ChatScreenConfig.deserialize(ChatScreenConfig.serialize(full));
        assertEquals(ChatGestureAction.BOOKMARK, restored.doubleTapAction);
        assertEquals(ChatGestureAction.MULTI_ACTION_PICKER, restored.swipeAction);
        assertEquals(ChatGestureAction.FORWARD_NO_QUOTE, restored.sideButtonAction);
        assertFalse(restored.disableDoubleTapReaction);
        assertEquals(3, restored.activeCount());

        // Setting doubleTapAction to NONE syncs legacy flag back to true
        restored.setDoubleTapAction(ChatGestureAction.NONE);
        assertTrue(restored.disableDoubleTapReaction);
        assertTrue(ChatScreenConfig.serialize(restored).contains("\"disableDoubleTapReaction\":true"));
        assertTrue(ChatScreenConfig.serialize(restored).contains("\"doubleTapAction\":\"none\""));
    }

    @Test
    public void eligibilityRulesGuardServiceEditSaveTranslateAndAi() {
        long now = 1_700_000_000L;
        int recent = (int) (now - 3600L);
        int stale = (int) (now - 72L * 3600L);

        // Service message disables every action
        MessageFacts service = baseFacts(
                true, true, false, false, true, true, false, true, true,
                false, false, recent, now, true, false);
        for (ChatGestureAction a : ChatGestureAction.values()) {
            assertFalse("Service message should reject " + a,
                    ChatGestureActionDispatcher.isActionEligible(a, service));
        }
        assertTrue(ChatGestureActionDispatcher.collectPickerActions(service).isEmpty());

        // Incoming text message: no EDIT, no SAVE, no AI when blocked/unconfigured
        MessageFacts incoming = baseFacts(
                false, false, false, false, true, true, false, false, false,
                false, false, recent, now, false, false);
        assertTrue(ChatGestureActionDispatcher.isActionEligible(ChatGestureAction.REPLY, incoming));
        assertTrue(ChatGestureActionDispatcher.isActionEligible(ChatGestureAction.COPY, incoming));
        assertTrue(ChatGestureActionDispatcher.isActionEligible(ChatGestureAction.TRANSLATE, incoming));
        assertFalse(ChatGestureActionDispatcher.isActionEligible(ChatGestureAction.SAVE, incoming));
        assertFalse(ChatGestureActionDispatcher.isActionEligible(ChatGestureAction.EDIT, incoming));
        assertFalse(ChatGestureActionDispatcher.isActionEligible(ChatGestureAction.AI_ACTIONS, incoming));

        // Own recent non-forwarded text -> editable
        MessageFacts ownRecent = baseFacts(
                false, true, false, false, true, false, true, true, false,
                false, false, recent, now, true, true);
        assertTrue(ChatGestureActionDispatcher.isActionEligible(ChatGestureAction.EDIT, ownRecent));
        assertTrue(ChatGestureActionDispatcher.isActionEligible(ChatGestureAction.SAVE, ownRecent));
        assertTrue(ChatGestureActionDispatcher.isActionEligible(ChatGestureAction.TRANSLATE, ownRecent));
        assertTrue(ChatGestureActionDispatcher.isActionEligible(ChatGestureAction.AI_ACTIONS, ownRecent));
        assertEquals(ChatGestureActionDispatcher.NATIVE_OPT_SAVE_TO_DOWNLOADS,
                ChatGestureActionDispatcher.resolveSaveOptionId(false));
        assertEquals(ChatGestureActionDispatcher.NATIVE_OPT_SAVE_TO_GALLERY,
                ChatGestureActionDispatcher.resolveSaveOptionId(true));

        // Own stale private message (>48h) -> not editable; forwarded -> not editable; deleted -> not editable
        MessageFacts ownStalePrivate = baseFacts(
                false, true, false, false, true, false, false, false, false,
                false, false, stale, now, false, false);
        assertFalse(ChatGestureActionDispatcher.isActionEligible(ChatGestureAction.EDIT, ownStalePrivate));

        MessageFacts ownStaleSaved = baseFacts(
                false, true, false, false, true, false, false, false, false,
                true, false, stale, now, false, false);
        assertTrue(ChatGestureActionDispatcher.isActionEligible(ChatGestureAction.EDIT, ownStaleSaved));

        MessageFacts ownStaleChannel = baseFacts(
                false, true, false, false, true, false, false, false, false,
                false, true, stale, now, false, false);
        assertTrue(ChatGestureActionDispatcher.isActionEligible(ChatGestureAction.EDIT, ownStaleChannel));

        MessageFacts ownForwarded = baseFacts(
                false, true, false, true, true, false, false, false, false,
                false, false, recent, now, false, false);
        assertFalse(ChatGestureActionDispatcher.isActionEligible(ChatGestureAction.EDIT, ownForwarded));

        MessageFacts ownDeleted = baseFacts(
                false, true, true, false, true, false, false, false, false,
                false, false, recent, now, false, false);
        assertFalse(ChatGestureActionDispatcher.isActionEligible(ChatGestureAction.EDIT, ownDeleted));

        List<ChatGestureAction> picker = ChatGestureActionDispatcher.collectPickerActions(ownRecent);
        assertTrue(picker.contains(ChatGestureAction.REPLY));
        assertTrue(picker.contains(ChatGestureAction.EDIT));
        assertTrue(picker.contains(ChatGestureAction.AI_ACTIONS));
        assertFalse(picker.contains(ChatGestureAction.DEFAULT));
        assertFalse(picker.contains(ChatGestureAction.NONE));
        assertFalse(picker.contains(ChatGestureAction.MULTI_ACTION_PICKER));
    }

    @Test
    public void swipeScopeGuardAndProcessTouchEventDiscoveryWork() {
        assertFalse(ChatScreenHooks.isSwipeTouchScopeActive());
        ChatScreenHooks.runInSwipeTouchScope(() -> {
            assertTrue(ChatScreenHooks.isSwipeTouchScopeActive());
            ChatScreenHooks.runInSwipeTouchScope(() ->
                    assertTrue(ChatScreenHooks.isSwipeTouchScopeActive()));
            assertTrue(ChatScreenHooks.isSwipeTouchScopeActive());
        });
        assertFalse(ChatScreenHooks.isSwipeTouchScopeActive());

        // Exception inside swipe scope still resets depth cleanly
        try {
            ChatScreenHooks.runInSwipeTouchScope(() -> {
                assertTrue(ChatScreenHooks.isSwipeTouchScopeActive());
                throw new IllegalStateException("boom");
            });
        } catch (IllegalStateException expected) {
            // expected
        }
        assertFalse(ChatScreenHooks.isSwipeTouchScopeActive());

        Object msgObj = new Object();
        Object[] validSwipeArgs = {Boolean.TRUE, msgObj, null, null, Boolean.TRUE, 0, null, null, Boolean.FALSE, 0L, Boolean.TRUE};
        assertTrue(ChatScreenHooks.shouldInterceptSwipeShowFieldPanel(true, validSwipeArgs));
        assertFalse(ChatScreenHooks.shouldInterceptSwipeShowFieldPanel(false, validSwipeArgs));
        Object[] hidePanelArgs = {Boolean.FALSE, msgObj, null, null, Boolean.FALSE, 0, null, null};
        assertFalse(ChatScreenHooks.shouldInterceptSwipeShowFieldPanel(true, hidePanelArgs));
        Object[] nullMsgArgs = {Boolean.TRUE, null, null, null, Boolean.TRUE, 0, null, null};
        assertFalse(ChatScreenHooks.shouldInterceptSwipeShowFieldPanel(true, nullMsgArgs));
        assertFalse(ChatScreenHooks.shouldInterceptSwipeShowFieldPanel(true, new Object[]{Boolean.TRUE, msgObj}));

        Method unobf = ChatScreenHooks.findProcessTouchEventMethod(UnobfuscatedChatListView.class);
        assertNotNull(unobf);
        assertEquals("processTouchEvent", unobf.getName());

        Method r8 = ChatScreenHooks.findProcessTouchEventMethod(R8ChatListView.class);
        assertNotNull(r8);
        assertEquals("J1", r8.getName());

        assertNull(ChatScreenHooks.findProcessTouchEventMethod(AmbiguousChatListView.class));
        assertNull(ChatScreenHooks.findProcessTouchEventMethod(UnrelatedView.class));
    }

    @Test
    public void hookPredicateFlagsRespectEnabledMasterAndDefaults() {
        ChatScreenConfig.State cfg = new ChatScreenConfig.State();
        assertFalse(ChatScreenHooks.shouldHookDoubleTap(cfg));
        assertFalse(ChatScreenHooks.shouldHookSwipe(cfg));
        assertFalse(ChatScreenHooks.shouldRegisterSideButton(cfg));

        cfg.setDoubleTapAction(ChatGestureAction.COPY);
        cfg.setSwipeAction(ChatGestureAction.TRANSLATE);
        cfg.setSideButtonAction(ChatGestureAction.BOOKMARK);
        // Master off -> none active
        assertFalse(ChatScreenHooks.shouldHookDoubleTap(cfg));
        assertFalse(ChatScreenHooks.shouldHookSwipe(cfg));
        assertFalse(ChatScreenHooks.shouldRegisterSideButton(cfg));

        cfg.enabled = true;
        assertTrue(ChatScreenHooks.shouldHookDoubleTap(cfg));
        assertTrue(ChatScreenHooks.shouldHookSwipe(cfg));
        assertTrue(ChatScreenHooks.shouldRegisterSideButton(cfg));
    }

    private interface RenamedDefaultDoubleTapInterface {
        void c(View v, float x, float y, int pos);
        default void z(View v, float x, float y, int pos) {}
    }

    @SuppressWarnings("unused")
    private static class ImeOrCherryListener implements RenamedDefaultDoubleTapInterface {
        boolean has(View v) { return true; }
        @Override public void c(View v, float x, float y, int pos) {}
        @Override public void z(View v, float x, float y, int pos) {}
    }

    private interface AmbiguousAbstractDoubleTapInterface {
        void f(float x, float y, int pos, View v);
        void l(float x, float y, int pos, View v);
    }

    @SuppressWarnings("unused")
    private static class NagramStyleListener implements AmbiguousAbstractDoubleTapInterface {
        boolean h(View v) { return true; }
        @Override public void f(float x, float y, int pos, View v) {}
        @Override public void l(float x, float y, int pos, View v) {}
    }

    @Test
    public void doubleTapDiscoveryResolvesInterfaceDefaultsAndAmbiguousFourArgScope() {
        // iMe / Cherrygram style: interface default method identifies onDoubleTap unambiguously
        ChatScreenHooks.DoubleTapMethods ime = ChatScreenHooks.findDoubleTapMethods(ImeOrCherryListener.class);
        assertNotNull(ime);
        assertNotNull(ime.onDoubleTap);
        assertEquals("z", ime.onDoubleTap.getName());
        assertFalse(ime.requiresGestureScope());

        // Nagram style: both 4-arg methods are abstract -> scoped fallback with both candidates
        ChatScreenHooks.DoubleTapMethods nagram = ChatScreenHooks.findDoubleTapMethods(NagramStyleListener.class);
        assertNotNull(nagram);
        assertNull(nagram.onDoubleTap);
        assertTrue(nagram.requiresGestureScope());
        assertEquals(2, nagram.ambiguousOnDoubleTapCandidates.length);

        // Gesture scope guard is re-entrant and exception-safe
        assertFalse(ChatScreenHooks.isDoubleTapGestureScopeActive());
        ChatScreenHooks.runInDoubleTapGestureScope(() -> {
            assertTrue(ChatScreenHooks.isDoubleTapGestureScopeActive());
            ChatScreenHooks.runInDoubleTapGestureScope(() ->
                    assertTrue(ChatScreenHooks.isDoubleTapGestureScopeActive()));
            assertTrue(ChatScreenHooks.isDoubleTapGestureScopeActive());
        });
        assertFalse(ChatScreenHooks.isDoubleTapGestureScopeActive());
        try {
            ChatScreenHooks.runInDoubleTapGestureScope(() -> {
                throw new IllegalStateException("gesture boom");
            });
        } catch (IllegalStateException expected) {
            // expected
        }
        assertFalse(ChatScreenHooks.isDoubleTapGestureScopeActive());

        // findViewArg locates View regardless of parameter order (e.g. Nagram args[3])
        assertNull(ChatScreenHooks.findViewArg(new Object[]{1.0f, 2.0f, 3, "not-a-view"}));
        assertNull(ChatScreenHooks.findViewArg(null));
        assertNull(ChatScreenHooks.findViewArg(new Object[]{null, 1.0f, 2.0f, null}));
    }

    @Test
    public void chatFallbackAndSavableMediaGuardsWork() {
        Object primary = new Object();
        Object byDialog = new Object();
        Object active = new Object();
        assertEquals(primary, ChatScreenHooks.resolveChatWithFallback(primary, byDialog, active));
        assertEquals(byDialog, ChatScreenHooks.resolveChatWithFallback(null, byDialog, active));
        assertEquals(active, ChatScreenHooks.resolveChatWithFallback(null, null, active));
        assertNull(ChatScreenHooks.resolveChatWithFallback(null, null, null));

        // Poll / Contact / Geo / Dice have neither photo nor document -> NOT savable
        assertFalse(ChatGestureActionDispatcher.hasSavableMediaFields(false, false));
        assertTrue(ChatGestureActionDispatcher.hasSavableMediaFields(true, false));
        assertTrue(ChatGestureActionDispatcher.hasSavableMediaFields(false, true));
        assertTrue(ChatGestureActionDispatcher.hasSavableMediaFields(true, true));
        assertFalse(ChatGestureActionDispatcher.hasSavableMedia(null));
    }

    @SuppressWarnings("unused")
    private static class FakeConcreteDoubleTapListener extends GestureDetector.SimpleOnGestureListener {
        @Override
        public boolean onDoubleTap(MotionEvent e) {
            return true;
        }
    }

    @SuppressWarnings("unused")
    private static class FakeGestureCompatImpl {
        final GestureDetector.SimpleOnGestureListener f;
        final GestureDetector.SimpleOnGestureListener g;

        FakeGestureCompatImpl(GestureDetector.SimpleOnGestureListener listener) {
            this.f = listener;
            this.g = listener;
        }
    }

    @SuppressWarnings("unused")
    private static class FakeDetectorWrapper {
        final Object a;

        FakeDetectorWrapper(Object impl) {
            this.a = impl;
        }
    }

    @SuppressWarnings("unused")
    private static class FakeNagramChatListView {
        final FakeDetectorWrapper L1;

        FakeNagramChatListView(FakeDetectorWrapper wrapper) {
            this.L1 = wrapper;
        }
    }

    @Test
    public void findDoubleTapGestureListenerClassesReachesThreeHopWrappedListener() {
        FakeConcreteDoubleTapListener concrete = new FakeConcreteDoubleTapListener();
        FakeNagramChatListView lv = new FakeNagramChatListView(
                new FakeDetectorWrapper(new FakeGestureCompatImpl(concrete)));
        Set<Class<?>> found = ChatScreenHooks.findDoubleTapGestureListenerClasses(lv);
        assertTrue("Expected 3-hop concrete listener class, got " + found,
                found.contains(FakeConcreteDoubleTapListener.class));
        assertEquals(1, found.size());
    }
}
