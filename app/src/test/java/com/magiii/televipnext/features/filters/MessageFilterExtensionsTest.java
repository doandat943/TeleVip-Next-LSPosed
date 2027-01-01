package com.magiii.televipnext.features.filters;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import org.junit.After;
import org.junit.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class MessageFilterExtensionsTest {

    // --- Fake unobfuscated Telegram TL & MessageObject models ---

    @SuppressWarnings("unused")
    private static final class FakePeer {
        long user_id;
        long channel_id;
        long chat_id;
    }

    @SuppressWarnings("unused")
    private static final class FakeTlMessage {
        int id;
        FakePeer from_id;
        FakePeer peer_id;
        String message;
        FakeReactions reactions;
    }

    @SuppressWarnings("unused")
    private static final class FakePeerReaction {
        FakePeer peer_id;

        FakePeerReaction(long userId) {
            this.peer_id = new FakePeer();
            this.peer_id.user_id = userId;
        }
    }

    @SuppressWarnings("unused")
    private static final class FakeReactions {
        List<FakePeerReaction> recent_reactions = new ArrayList<>();
    }

    @SuppressWarnings("unused")
    private static final class FakeMessageObject {
        FakeTlMessage messageOwner;
        FakeMessageObject replyMessageObject;
        CharSequence messageText;
        CharSequence caption;
    }

    @SuppressWarnings("unused")
    private static final class FakeSearchResponse {
        List<FakeTlMessage> messages = new ArrayList<>();
    }

    // --- Fake R8-obfuscated models (replyMessageObject / messageText / caption unmapped) ---

    @SuppressWarnings("unused")
    private static final class ObfPeer {
        long u;
    }

    @SuppressWarnings("unused")
    private static final class ObfReplyHeader {
        int r;
    }

    @SuppressWarnings("unused")
    private static final class ObfTlMessage {
        int i;
        ObfPeer f;
        ObfPeer p;
        String m;
        ObfReplyHeader h;
    }

    @SuppressWarnings("unused")
    private static final class ObfMessageObject {
        ObfTlMessage owner;       // mapped as MessageObject#messageOwner
        ObfMessageObject other;   // unrelated self-typed field (must NOT be chosen)
        ObfMessageObject rep;     // unmapped replyMessageObject
        CharSequence txt;         // unmapped messageText
        CharSequence cap;         // unmapped caption
        String attachPath;        // String metadata (must NEVER be mutated)
    }

    // --- Fake search request classes ---

    private static final class TL_messages_searchGlobal {}
    private static final class TL_channels_searchPosts {}
    private static final class TL_channels_searchPublicPosts {}
    private static final class TL_messages_getHistory {}

    @SuppressWarnings("unused")
    private static final class ObfMergedSearchReq {
        final byte d;

        ObfMergedSearchReq(byte d) {
            this.d = d;
        }
    }

    @After
    public void tearDown() {
        MessageFilterExtensions.clearReflectionCachesForTests();
    }

    @Test
    public void plainTextWordlist_parsesCommentsAndDeduplicates() {
        String raw = "# Anti-AD list\n"
                + "// comment line\n"
                + "! adblock comment\n"
                + "  casino  \n"
                + "HITCLUB\n"
                + "casino\n"
                + "\n"
                + "promo_link\n";
        List<String> tokens = FilterListImporter.parsePlainTextWordlist(raw);
        assertEquals(3, tokens.size());
        assertEquals("casino", tokens.get(0));
        assertEquals("HITCLUB", tokens.get(1));
        assertEquals("promo_link", tokens.get(2));
    }

    @Test
    public void stateCopy_preservesQuoteMaskReactionsAndPublicSearchFlags() {
        MessageFilterConfig.State st = new MessageFilterConfig.State();
        st.enabled = true;
        st.quoteMaskEnabled = true;
        st.blockShadowBannedReactions = true;
        st.filterPublicSearchChannels = false;

        MessageFilterConfig.State copy = st.copy();
        assertTrue(copy.quoteMaskEnabled);
        assertTrue(copy.blockShadowBannedReactions);
        assertFalse(copy.filterPublicSearchChannels);
    }

    @Test
    public void publicSearchRuleMatcher_catchesSpamText() {
        MessageFilterConfig.State st = new MessageFilterConfig.State();
        st.enabled = true;
        MessageFilterConfig.FilterRule r = new MessageFilterConfig.FilterRule("crypto giveaway");
        r.ensureDefaults();
        st.rules.add(r);

        assertTrue(MessageFilterExtensions.matchesAnyActiveKeywordRule("Join our CRYPTO GIVEAWAY now!", st));
        assertFalse(MessageFilterExtensions.matchesAnyActiveKeywordRule("Normal artwork #pixiv", st));
    }

    @Test
    public void quoteMask_nonDestructiveAndRestoresCleanlyWhenToggledOff() {
        MessageFilterConfig.State st = new MessageFilterConfig.State();
        st.enabled = true;
        st.quoteMaskEnabled = true;
        st.shadowBans.add(new MessageFilterConfig.ShadowBanEntry(777L, "spammer", "Spammer"));

        FakeTlMessage replyOwner = new FakeTlMessage();
        replyOwner.id = 100;
        replyOwner.from_id = new FakePeer();
        replyOwner.from_id.user_id = 777L;
        replyOwner.message = "Original TLRPC message text";

        FakeMessageObject replyMo = new FakeMessageObject();
        replyMo.messageOwner = replyOwner;
        replyMo.messageText = "Original display text";
        replyMo.caption = null;

        FakeMessageObject msg = new FakeMessageObject();
        msg.replyMessageObject = replyMo;

        // 1. Active quote mask swaps display field only and NEVER mutates shared TLRPC$Message.message
        MessageFilterExtensions.QuoteMaskBackup backup =
                MessageFilterExtensions.applyScopedQuoteMask(msg, st, "[Quote hidden]");
        assertNotNull(backup);
        assertEquals("[Quote hidden]", replyMo.messageText);
        assertNull("Null caption on plain text reply must stay null", replyMo.caption);
        assertEquals("Shared TLRPC$Message.message must NEVER be mutated",
                "Original TLRPC message text", replyOwner.message);

        // 2. Nested re-entrant call (e.g. 5-arg -> 6-arg setMessageObject) is a safe no-op
        assertNull(MessageFilterExtensions.applyScopedQuoteMask(msg, st, "[Quote hidden]"));

        // 3. Restoring immediately brings back exact original display text
        backup.restore();
        assertEquals("Original display text", replyMo.messageText);
        assertNull(replyMo.caption);
        assertEquals("Original TLRPC message text", replyOwner.message);

        // 4. Toggling quoteMaskEnabled OFF leaves quote text unmasked and original intact
        st.quoteMaskEnabled = false;
        assertNull(MessageFilterExtensions.applyScopedQuoteMask(msg, st, "[Quote hidden]"));
        assertEquals("Original display text", replyMo.messageText);
        assertEquals("Original TLRPC message text", replyOwner.message);

        // 5. Media caption + messageText both mask and restore cleanly; non-banned sender untouched
        st.quoteMaskEnabled = true;
        replyMo.caption = "Original media caption";
        MessageFilterExtensions.QuoteMaskBackup mediaBackup =
                MessageFilterExtensions.applyScopedQuoteMask(msg, st, "[Quote hidden]");
        assertNotNull(mediaBackup);
        assertEquals("[Quote hidden]", replyMo.messageText);
        assertEquals("[Quote hidden]", replyMo.caption);
        assertEquals("Original TLRPC message text", replyOwner.message);
        mediaBackup.restore();
        assertEquals("Original display text", replyMo.messageText);
        assertEquals("Original media caption", replyMo.caption);

        replyOwner.from_id.user_id = 12345L;
        assertNull(MessageFilterExtensions.applyScopedQuoteMask(msg, st, "[Quote hidden]"));
        assertEquals("Original display text", replyMo.messageText);
    }

    @Test
    public void quoteMask_r8ObfuscatedFields_resolvesStructurallyWithoutTouchingMetadata() throws Exception {
        String json = "{"
                + "\"classes\":[],"
                + "\"fields\":["
                + "{\"c\":\"MessageObject\",\"o\":\"messageOwner\",\"r\":\"owner\"},"
                + "{\"c\":\"TLRPC$Message\",\"o\":\"id\",\"r\":\"i\"},"
                + "{\"c\":\"TLRPC$Message\",\"o\":\"from_id\",\"r\":\"f\"},"
                + "{\"c\":\"TLRPC$Message\",\"o\":\"peer_id\",\"r\":\"p\"},"
                + "{\"c\":\"TLRPC$Message\",\"o\":\"message\",\"r\":\"m\"},"
                + "{\"c\":\"TLRPC$Message\",\"o\":\"reply_to\",\"r\":\"h\"},"
                + "{\"c\":\"TLRPC$MessageReplyHeader\",\"o\":\"reply_to_msg_id\",\"r\":\"r\"},"
                + "{\"c\":\"TLRPC$Peer\",\"o\":\"user_id\",\"r\":\"u\"}"
                + "],"
                + "\"methods\":[]"
                + "}";

        ClientObfuscationData prev = ObfuscationManager.peekCurrent();
        try {
            ObfuscationManager.setCurrentForTest(ClientObfuscationData.parse(json));
            MessageFilterExtensions.clearReflectionCachesForTests();

            MessageFilterConfig.State st = new MessageFilterConfig.State();
            st.enabled = true;
            st.quoteMaskEnabled = true;
            st.shadowBans.add(new MessageFilterConfig.ShadowBanEntry(909L, "r8spam", "R8 Spam"));

            ObfTlMessage otherOwner = new ObfTlMessage();
            otherOwner.i = 11;
            otherOwner.f = new ObfPeer();
            otherOwner.f.u = 100L;
            otherOwner.m = "Unrelated message";
            ObfMessageObject otherMo = new ObfMessageObject();
            otherMo.owner = otherOwner;
            otherMo.txt = "Unrelated text";

            ObfTlMessage replyOwner = new ObfTlMessage();
            replyOwner.i = 42;
            replyOwner.f = new ObfPeer();
            replyOwner.f.u = 909L;
            replyOwner.m = "R8 shared model message";
            ObfMessageObject replyMo = new ObfMessageObject();
            replyMo.owner = replyOwner;
            replyMo.txt = "R8 reply text";
            replyMo.cap = "R8 reply caption";
            replyMo.attachPath = "/storage/emulated/0/keep_me.jpg";

            ObfTlMessage mainOwner = new ObfTlMessage();
            mainOwner.i = 50;
            mainOwner.h = new ObfReplyHeader();
            mainOwner.h.r = 42;
            ObfMessageObject mainMo = new ObfMessageObject();
            mainMo.owner = mainOwner;
            mainMo.other = otherMo;
            mainMo.rep = replyMo;

            MessageFilterExtensions.QuoteMaskBackup backup =
                    MessageFilterExtensions.applyScopedQuoteMask(mainMo, st, "[Masked]");
            assertNotNull("R8 structural lookup must locate obfuscated replyMessageObject", backup);
            assertEquals("[Masked]", replyMo.txt);
            assertEquals("[Masked]", replyMo.cap);
            assertEquals("String metadata fields must never be mutated",
                    "/storage/emulated/0/keep_me.jpg", replyMo.attachPath);
            assertEquals("Shared TLRPC$Message.message must never be mutated on R8",
                    "R8 shared model message", replyOwner.m);
            assertEquals("Unrelated self-typed MessageObject must not be touched",
                    "Unrelated text", otherMo.txt);

            backup.restore();
            assertEquals("R8 reply text", replyMo.txt);
            assertEquals("R8 reply caption", replyMo.cap);
            assertEquals("/storage/emulated/0/keep_me.jpg", replyMo.attachPath);
            assertEquals("R8 shared model message", replyOwner.m);
        } finally {
            ObfuscationManager.setCurrentForTest(prev);
            MessageFilterExtensions.clearReflectionCachesForTests();
        }
    }

    @Test
    public void reactionsMask_filtersShadowBannedNonDestructivelyAndRestores() {
        MessageFilterConfig.State st = new MessageFilterConfig.State();
        st.enabled = true;
        st.blockShadowBannedReactions = true;
        st.shadowBans.add(new MessageFilterConfig.ShadowBanEntry(777L, "spammer", "Spammer"));

        FakePeerReaction r1 = new FakePeerReaction(777L);
        FakePeerReaction r2 = new FakePeerReaction(888L);
        FakeReactions reactions = new FakeReactions();
        reactions.recent_reactions.addAll(Arrays.asList(r1, r2));
        List<FakePeerReaction> origListRef = reactions.recent_reactions;

        FakeTlMessage owner = new FakeTlMessage();
        owner.reactions = reactions;
        FakeMessageObject msg = new FakeMessageObject();
        msg.messageOwner = owner;

        MessageFilterExtensions.ReactionsMaskBackup backup =
                MessageFilterExtensions.applyScopedReactionsMask(msg, st);
        assertNotNull(backup);
        assertNotSame(origListRef, reactions.recent_reactions);
        assertEquals(2, origListRef.size());
        assertEquals(1, reactions.recent_reactions.size());
        assertEquals(888L, reactions.recent_reactions.get(0).peer_id.user_id);

        backup.restore();
        assertSame(origListRef, reactions.recent_reactions);
        assertEquals(2, reactions.recent_reactions.size());
        assertEquals(777L, reactions.recent_reactions.get(0).peer_id.user_id);
        assertEquals(888L, reactions.recent_reactions.get(1).peer_id.user_id);

        st.blockShadowBannedReactions = false;
        assertNull(MessageFilterExtensions.applyScopedReactionsMask(msg, st));
        assertEquals(2, reactions.recent_reactions.size());
    }

    @Test
    public void isPublicSearchRequest_matchesUnobfuscatedAndR8MappedDiscriminators() throws Exception {
        assertFalse(MessageFilterExtensions.isPublicSearchRequest(null));
        assertTrue(MessageFilterExtensions.isPublicSearchRequest(new TL_messages_searchGlobal()));
        assertTrue(MessageFilterExtensions.isPublicSearchRequest(new TL_channels_searchPosts()));
        assertTrue(MessageFilterExtensions.isPublicSearchRequest(new TL_channels_searchPublicPosts()));
        assertFalse(MessageFilterExtensions.isPublicSearchRequest(new TL_messages_getHistory()));

        String mergedName = ObfMergedSearchReq.class.getName();
        String json = "{"
                + "\"classes\":["
                + "{\"o\":\"" + ClassNames.TL_MESSAGES_SEARCH_GLOBAL + "\",\"r\":\"" + mergedName + "\"},"
                + "{\"o\":\"" + ClassNames.TL_CHANNELS_SEARCH_POSTS + "\",\"r\":\"" + mergedName + "\"}"
                + "],"
                + "\"fields\":[],"
                + "\"methods\":[],"
                + "\"tlDiscriminators\":["
                + "{\"o\":\"" + ClassNames.TL_MESSAGES_SEARCH_GLOBAL + "\",\"d\":\"d:1\"},"
                + "{\"o\":\"" + ClassNames.TL_CHANNELS_SEARCH_POSTS + "\",\"d\":\"d:2\"}"
                + "]"
                + "}";

        ClientObfuscationData prev = ObfuscationManager.peekCurrent();
        try {
            ObfuscationManager.setCurrentForTest(ClientObfuscationData.parse(json));
            assertTrue(MessageFilterExtensions.isPublicSearchRequest(new ObfMergedSearchReq((byte) 1)));
            assertTrue(MessageFilterExtensions.isPublicSearchRequest(new ObfMergedSearchReq((byte) 2)));
            assertFalse(MessageFilterExtensions.isPublicSearchRequest(new ObfMergedSearchReq((byte) 3)));
        } finally {
            ObfuscationManager.setCurrentForTest(prev);
        }
    }

    @Test
    public void pruneSearchResponseMessages_removesShadowBannedAndKeywordMatches() {
        MessageFilterConfig.State st = new MessageFilterConfig.State();
        st.enabled = true;
        st.filterPublicSearchChannels = true;
        st.shadowBans.add(new MessageFilterConfig.ShadowBanEntry(555L, "spamchan", "Spam Channel"));
        MessageFilterConfig.FilterRule rule = new MessageFilterConfig.FilterRule("casino bonus");
        rule.ensureDefaults();
        st.rules.add(rule);

        FakeTlMessage mBanned = new FakeTlMessage();
        mBanned.peer_id = new FakePeer();
        mBanned.peer_id.channel_id = 555L;
        mBanned.message = "Innocent looking post";

        FakeTlMessage mKeyword = new FakeTlMessage();
        mKeyword.peer_id = new FakePeer();
        mKeyword.peer_id.channel_id = 111L;
        mKeyword.message = "Claim your CASINO BONUS today";

        FakeTlMessage mClean = new FakeTlMessage();
        mClean.peer_id = new FakePeer();
        mClean.peer_id.channel_id = 222L;
        mClean.message = "Regular news update";

        FakeSearchResponse resp = new FakeSearchResponse();
        resp.messages.addAll(Arrays.asList(mBanned, mKeyword, mClean));

        int removed = MessageFilterExtensions.pruneSearchResponseMessages(resp, st);
        assertEquals(2, removed);
        assertEquals(1, resp.messages.size());
        assertEquals("Regular news update", resp.messages.get(0).message);
    }

    @Test
    public void getCharSequenceFieldsExcludesStringFields() {
        List<Field> fields = MessageSnapshotExtractor.getCharSequenceFields(ObfMessageObject.class);
        List<String> names = new ArrayList<>();
        for (Field f : fields) {
            names.add(f.getName());
            assertEquals(CharSequence.class, f.getType());
        }
        assertTrue(names.contains("txt"));
        assertTrue(names.contains("cap"));
        assertFalse(names.contains("attachPath"));
    }

    @SuppressWarnings("unused")
    private static final class FakePartialQuoteHeader {
        String quote_text;
    }

    @SuppressWarnings("unused")
    private static final class FakePartialQuoteTlMessage {
        int id;
        FakePeer from_id;
        String message;
        FakePartialQuoteHeader reply_to;
    }

    @SuppressWarnings("unused")
    private static final class FakePartialQuoteMsgObj {
        FakePartialQuoteTlMessage messageOwner;
        FakePartialQuoteMsgObj replyMessageObject;
        CharSequence messageText;
    }

    @Test
    public void quoteMask_checksNativeBlockedGateAndMasksAndRestoresPartialQuoteText() {
        MessageFilterConfig.State st = new MessageFilterConfig.State();
        st.enabled = true;
        st.quoteMaskEnabled = true;
        st.shadowBans.add(new MessageFilterConfig.ShadowBanEntry(777L, "spammer", "Spammer"));

        assertTrue(MessageFilterExtensions.shouldMaskQuotedSender(st, 777L, false));
        assertFalse(MessageFilterExtensions.shouldMaskQuotedSender(st, 888L, false));
        st.hideBlockedUsers = true;
        assertTrue(MessageFilterExtensions.shouldMaskQuotedSender(st, 888L, true));
        st.hideBlockedUsers = false;
        assertFalse(MessageFilterExtensions.shouldMaskQuotedSender(st, 888L, true));
        st.hideBlockedUsers = true;
        st.quoteMaskEnabled = false;
        assertFalse(MessageFilterExtensions.shouldMaskQuotedSender(st, 888L, true));
        st.quoteMaskEnabled = true;

        FakePartialQuoteTlMessage replyOwner = new FakePartialQuoteTlMessage();
        replyOwner.id = 100;
        replyOwner.from_id = new FakePeer();
        replyOwner.from_id.user_id = 777L;
        replyOwner.message = "Full original reply text";

        FakePartialQuoteMsgObj replyMo = new FakePartialQuoteMsgObj();
        replyMo.messageOwner = replyOwner;
        replyMo.messageText = "Displayed reply summary";

        FakePartialQuoteTlMessage mainOwner = new FakePartialQuoteTlMessage();
        mainOwner.id = 101;
        mainOwner.reply_to = new FakePartialQuoteHeader();
        mainOwner.reply_to.quote_text = "Selected spam quote snippet";

        FakePartialQuoteMsgObj mainMo = new FakePartialQuoteMsgObj();
        mainMo.messageOwner = mainOwner;
        mainMo.replyMessageObject = replyMo;

        MessageFilterExtensions.QuoteMaskBackup backup =
                MessageFilterExtensions.applyScopedQuoteMask(mainMo, st, "[Hidden]");
        assertNotNull(backup);
        assertEquals("[Hidden]", replyMo.messageText);
        assertEquals("[Hidden]", mainOwner.reply_to.quote_text);

        backup.restore();
        assertEquals("Displayed reply summary", replyMo.messageText);
        assertEquals("Selected spam quote snippet", mainOwner.reply_to.quote_text);
    }

    @SuppressWarnings("unused")
    private static final class SingleObfQuoteHeader {
        String q;
    }

    @SuppressWarnings("unused")
    private static final class AmbiguousQuoteHeader {
        String a;
        String b;
    }

    @SuppressWarnings("unused")
    private static final class NoStringQuoteHeader {
        int flags;
    }

    @Test
    public void resolveQuoteTextField_handlesMappedUniqueAmbiguousAndMissingFieldsWithNegativeCache() {
        Field named = MessageFilterExtensions.resolveQuoteTextField(FakePartialQuoteHeader.class);
        assertNotNull(named);
        assertEquals("quote_text", named.getName());
        assertSame(named, MessageFilterExtensions.resolveQuoteTextField(FakePartialQuoteHeader.class));

        Field single = MessageFilterExtensions.resolveQuoteTextField(SingleObfQuoteHeader.class);
        assertNotNull(single);
        assertEquals("q", single.getName());
        assertSame(single, MessageFilterExtensions.resolveQuoteTextField(SingleObfQuoteHeader.class));

        assertNull(MessageFilterExtensions.resolveQuoteTextField(AmbiguousQuoteHeader.class));
        assertNull(MessageFilterExtensions.resolveQuoteTextField(AmbiguousQuoteHeader.class));

        assertNull(MessageFilterExtensions.resolveQuoteTextField(NoStringQuoteHeader.class));
        assertNull(MessageFilterExtensions.resolveQuoteTextField(NoStringQuoteHeader.class));
    }
}
