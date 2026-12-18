package com.magiii.televipnext.features.chats.pinned;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class LocalPinnedChatsReflectTest {

    @SuppressWarnings("unused")
    private static final class FakeRequest {
        int folder_id;

        FakeRequest(int folderId) {
            this.folder_id = folderId;
        }
    }

    @SuppressWarnings("unused")
    private static final class FakeObfuscatedRequestWithoutFolder {
        int f = 1;
    }

    @Test
    public void getRequestFolderId_returnsNullWhenUnmappedInsteadOfSilentlyZero() {
        assertEquals(Integer.valueOf(0),
                LocalPinnedChatsReflect.getRequestFolderId(new FakeRequest(0), "TLRPC$TL_messages_getDialogs"));
        assertEquals(Integer.valueOf(1),
                LocalPinnedChatsReflect.getRequestFolderId(new FakeRequest(1), "TLRPC$TL_messages_getDialogs"));
        assertNull(LocalPinnedChatsReflect.getRequestFolderId(
                new FakeObfuscatedRequestWithoutFolder(), "TLRPC$TL_messages_getDialogs"));
    }
}
