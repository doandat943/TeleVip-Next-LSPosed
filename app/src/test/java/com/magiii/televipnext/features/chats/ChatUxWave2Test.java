package com.magiii.televipnext.features.chats;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ChatUxWave2Test {

    @Test
    public void chatUxConfigWave2RoundTripAndStickerScaleNormalization() {
        ChatUxConfig.State st = new ChatUxConfig.State();
        st.enabled = true;
        st.disableDoubleTapReaction = true;
        st.turnOffReactionEffects = true;
        st.hideGreetingStickers = true;
        st.hideTranslateBar = true;
        st.hideChannelBarButtons = true;
        st.hideSendAsButton = true;
        st.hideTimeOnStickers = true;
        st.stickerScalePercent = 72; // clamps to nearest preset 75
        st.keepDownloadedStickers = true;
        st.defaultHideSenderForward = true;
        st.composerTextDirectionMenu = true;
        st.guardPhotoCropAndCaptions = true;

        ChatUxConfig.State restored = ChatUxConfig.deserialize(ChatUxConfig.serialize(st));
        assertTrue(restored.disableDoubleTapReaction);
        assertTrue(restored.turnOffReactionEffects);
        assertTrue(restored.hideGreetingStickers);
        assertTrue(restored.hideTranslateBar);
        assertTrue(restored.hideChannelBarButtons);
        assertTrue(restored.hideSendAsButton);
        assertTrue(restored.hideTimeOnStickers);
        assertEquals(75, restored.stickerScalePercent);
        assertTrue(restored.keepDownloadedStickers);
        assertTrue(restored.defaultHideSenderForward);
        assertTrue(restored.composerTextDirectionMenu);
        assertTrue(restored.guardPhotoCropAndCaptions);
    }

    @Test
    public void insertDirectionMarkerPlacesRlmLrmAtLineStartAndZwnjAtCursor() {
        String rtl = ChatUxConfig.insertDirectionMarker("Hello\nWorld", 8, ChatUxConfig.MARK_RLM);
        assertEquals("Hello\n\u200FWorld", rtl);

        String ltr = ChatUxConfig.insertDirectionMarker("Test", 2, ChatUxConfig.MARK_LRM);
        assertEquals("\u200ETest", ltr);

        String zwnj = ChatUxConfig.insertDirectionMarker("ab", 1, ChatUxConfig.MARK_ZWNJ);
        assertEquals("a\u200Cb", zwnj);
    }

    @Test
    public void specialContactsDiffAndPersistenceRoundTrip() {
        SpecialContactsStore.Snapshot prev = new SpecialContactsStore.Snapshot();
        prev.name = "Alice";
        prev.username = "alice_old";
        prev.status = "Offline";

        SpecialContactsStore.Snapshot next = new SpecialContactsStore.Snapshot();
        next.name = "Alice Nguyen";
        next.username = "alice_new";
        next.status = "Online";

        String diff = SpecialContactsStore.diffSnapshots(prev, next);
        assertTrue(diff.contains("Alice -> Alice Nguyen"));
        assertTrue(diff.contains("@alice_old -> @alice_new"));
        assertTrue(diff.contains("Status: Online"));

        assertEquals("", SpecialContactsStore.diffSnapshots(next, next.copy()));

        SpecialContactsStore.State s = new SpecialContactsStore.State();
        s.trackedUserIds.add(4242L);
        s.lastSnapshots.put(4242L, next);
        s.events.add(new SpecialContactsStore.ChangeEvent(1700000000000L, 4242L, "Alice Nguyen", diff));

        SpecialContactsStore.State restored = SpecialContactsStore.deserialize(SpecialContactsStore.serialize(s));
        assertTrue(restored.trackedUserIds.contains(4242L));
        assertFalse(restored.events.isEmpty());
        assertEquals(diff, restored.events.get(0).changeSummary);
    }
}
