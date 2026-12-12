package com.magiii.televipnext.virtuals.messenger;

import org.junit.Test;

import static org.junit.Assert.*;

public final class MessagesControllerInputChannelTest {
    static final class NativeChat {
        final int id;
        NativeChat(int id) { this.id = id; }
    }

    static final class NativePeer {
        final int id;
        NativePeer(int id) { this.id = id; }
    }

    static final class NativeChannel {
        final int id;
        NativeChannel(int id) { this.id = id; }
    }

    // Nekogram 13.4.6 style: the mapped static i1 accepts Chat, not InputPeer.
    static final class ChatOnlyController {
        static NativeChannel i1(NativeChat chat) { return new NativeChannel(chat.id); }
    }

    static final class IdController {
        static NativeChannel i1(long id) { return new NativeChannel((int) id); }
    }

    static final class WrongReturnController {
        static Object i1(NativeChat chat) { return chat; }
    }

    @Test public void mappedNekogramMethodAcceptsChatNotInputPeer() {
        assertNull(MessagesController.invokeCompatibleInputChannel(
                ChatOnlyController.class, NativeChannel.class, "i1", new NativePeer(22)));
        NativeChannel result = (NativeChannel) MessagesController.invokeCompatibleInputChannel(
                ChatOnlyController.class, NativeChannel.class, "i1", new NativeChat(123));
        assertNotNull(result);
        assertEquals(123, result.id);
    }

    @Test public void boxedIdCanInvokePrimitiveLongHelper() {
        NativeChannel result = (NativeChannel) MessagesController.invokeCompatibleInputChannel(
                IdController.class, NativeChannel.class, "i1", Long.valueOf(299L));
        assertNotNull(result);
        assertEquals(299, result.id);
    }

    @Test public void rejectsUnrelatedReturnTypeAndUnknownMethod() {
        assertNull(MessagesController.invokeCompatibleInputChannel(
                WrongReturnController.class, NativeChannel.class, "i1", new NativeChat(7)));
        assertNull(MessagesController.invokeCompatibleInputChannel(
                ChatOnlyController.class, NativeChannel.class, "missing", new NativeChat(7)));
    }

    @Test public void rejectsNullOrMissingType() {
        assertNull(MessagesController.invokeCompatibleInputChannel(
                null, NativeChannel.class, "i1", new NativeChat(7)));
        assertNull(MessagesController.invokeCompatibleInputChannel(
                ChatOnlyController.class, null, "i1", new NativeChat(7)));
        assertNull(MessagesController.invokeCompatibleInputChannel(
                ChatOnlyController.class, NativeChannel.class, "i1", null));
    }
}
