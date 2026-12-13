package com.magiii.televipnext.features.messages;

import com.magiii.televipnext.features.chats.ChatUxConfig;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import com.magiii.televipnext.features.messages.menu.LocalHiddenMessagesStore;
import com.magiii.televipnext.features.messages.menu.MessageInspector;

public class ChatUxAndInspectorTest {

    static class DummyMessage {
        int id = 42;
        String text = "hello";
        long access_hash = 999888777L;
        byte[] file_reference = new byte[]{1, 2, 3, 4};
    }

    @Test
    public void messageInspectorComputesBitrateAndRedactsSecretsByDefault() {
        // 1.2 MB over 10 seconds -> 1_200_000 * 8 / 10_000 = 960 kbps
        assertEquals(960L, MessageInspector.computeBitrateKbps(1_200_000L, 10.0d));
        assertEquals(0L, MessageInspector.computeBitrateKbps(0L, 10.0d));
        assertEquals(0L, MessageInspector.computeBitrateKbps(1000L, 0.0d));

        DummyMessage msg = new DummyMessage();
        String redacted = MessageInspector.serializeObjectToJson(msg, false);
        assertTrue(redacted.contains("\"id\": 42"));
        assertTrue(redacted.contains("[REDACTED]"));
        assertFalse(redacted.contains("999888777"));

        String revealed = MessageInspector.serializeObjectToJson(msg, true);
        assertTrue(revealed.contains("999888777"));
        assertTrue(revealed.contains("<bytes[4]>"));
    }

    @Test
    public void localHiddenMessagesStoreRoundTrips() {
        LocalHiddenMessagesStore.State s = new LocalHiddenMessagesStore.State();
        s.keys.add(LocalHiddenMessagesStore.makeKey(0, -100123L, 55));
        s.keys.add(LocalHiddenMessagesStore.makeKey(0, 777L, 99));
        String json = LocalHiddenMessagesStore.serialize(s);
        LocalHiddenMessagesStore.State restored = LocalHiddenMessagesStore.deserialize(json);
        assertEquals(2, restored.keys.size());
        assertTrue(restored.keys.contains("0:-100123:55"));
    }

    @Test
    public void chatUxExtractsMentionByIdTokensAndSerializes() {
        List<ChatUxConfig.MentionToken> tokens = ChatUxConfig.findMentionByIdTokens(
                "Ping @123456789 and tg://user?id=987654321 not email@123456 or @123");
        assertEquals(2, tokens.size());
        assertEquals(123456789L, tokens.get(0).userId);
        assertEquals(987654321L, tokens.get(1).userId);

        ChatUxConfig.State st = new ChatUxConfig.State();
        st.enabled = true;
        st.useNormalPaste = true;
        st.hideKeyboardOnScroll = true;
        st.disablePullToNextTopic = true;
        st.hideChannelShareButton = true;
        st.hideReactionsUnderMessages = true;
        ChatUxConfig.State parsed = ChatUxConfig.deserialize(ChatUxConfig.serialize(st));
        assertTrue(parsed.enabled);
        assertTrue(parsed.useNormalPaste);
        assertTrue(parsed.disablePullToNextTopic);
        assertTrue(parsed.hideChannelShareButton);
        assertTrue(parsed.hideReactionsUnderMessages);
        assertEquals("On (6)", ChatUxConfig.formatSummaryLabel(parsed, "On", "Off"));
    }
}
