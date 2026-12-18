package com.magiii.televipnext.telegram.virtuals.messenger;

import org.junit.Test;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public class MessagesControllerInputChannelTest {

    private static class FakeInputChannel {}
    private static final class FakeInputPeer {}
    private static final class FakeChat {}

    @SuppressWarnings("unused")
    private static final class FakeController {
        static final FakeInputChannel FROM_ID = new FakeInputChannel();
        static final FakeInputChannel FROM_CHAT = new FakeInputChannel();

        static FakeInputChannel x(long channelId) {
            return channelId == 42L ? FROM_ID : null;
        }

        static FakeInputChannel y(FakeChat chat) {
            return chat != null ? FROM_CHAT : null;
        }

        static String wrongReturn(FakeInputPeer peer) {
            return "not-an-input-channel";
        }
    }

    @Test
    public void invokeCompatibleInputChannel_checksReturnTypeAndSupportsLongAndChatOverloads() {
        // Rejects wrong return type cleanly
        assertNull(MessagesController.invokeCompatibleInputChannel(
                FakeController.class, FakeInputChannel.class, new String[]{"wrongReturn"}, new FakeInputPeer()));
        // Resolves long channelId overload
        assertSame(FakeController.FROM_ID, MessagesController.invokeCompatibleInputChannel(
                FakeController.class, FakeInputChannel.class, new String[]{"x"}, 42L));
        // Resolves cached Chat overload
        assertSame(FakeController.FROM_CHAT, MessagesController.invokeCompatibleInputChannel(
                FakeController.class, FakeInputChannel.class, new String[]{"y"}, new FakeChat()));
    }
}
