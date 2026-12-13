package com.magiii.televipnext.features.ghost;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HideSeenTest {

    @SuppressWarnings("unused")
    private static class FakeInputPeer {
        long user_id;
        long chat_id;
        long channel_id;

        static FakeInputPeer user(long id) {
            FakeInputPeer p = new FakeInputPeer();
            p.user_id = id;
            return p;
        }

        static FakeInputPeer chat(long id) {
            FakeInputPeer p = new FakeInputPeer();
            p.chat_id = id;
            return p;
        }

        static FakeInputPeer channel(long id) {
            FakeInputPeer p = new FakeInputPeer();
            p.channel_id = id;
            return p;
        }

        static FakeInputPeer self() {
            return new FakeInputPeer();
        }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_readMentions {
        FakeInputPeer peer;
        TL_messages_readMentions(FakeInputPeer peer) { this.peer = peer; }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_readReactions {
        FakeInputPeer peer;
        TL_messages_readReactions(FakeInputPeer peer) { this.peer = peer; }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_readPollVotes {
        FakeInputPeer peer;
        TL_messages_readPollVotes(FakeInputPeer peer) { this.peer = peer; }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_readSavedHistory {
        FakeInputPeer parent_peer;
        FakeInputPeer peer;
        TL_messages_readSavedHistory(FakeInputPeer parentPeer, FakeInputPeer peer) {
            this.parent_peer = parentPeer;
            this.peer = peer;
        }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_readHistory {
        FakeInputPeer peer;
        TL_messages_readHistory(FakeInputPeer peer) { this.peer = peer; }
    }

    @Test
    public void identifiesAffectedHistoryReadRequests() {
        assertTrue(HideSeen.isAffectedHistoryReadRequest(new TL_messages_readMentions(FakeInputPeer.user(1L))));
        assertTrue(HideSeen.isAffectedHistoryReadRequest(new TL_messages_readReactions(FakeInputPeer.user(1L))));
        assertTrue(HideSeen.isAffectedHistoryReadRequest(new TL_messages_readPollVotes(FakeInputPeer.user(1L))));
        assertFalse(HideSeen.isAffectedHistoryReadRequest(new TL_messages_readSavedHistory(FakeInputPeer.self(), FakeInputPeer.user(1L))));
        assertFalse(HideSeen.isAffectedHistoryReadRequest(new TL_messages_readHistory(FakeInputPeer.user(1L))));
    }
}
