package com.magiii.televipnext.features.chats.pinned;

import org.junit.Test;

import java.lang.reflect.Method;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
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

    private interface AbstractIntConfig {
        int get();
    }

    private static final class ConcreteIntConfig implements AbstractIntConfig {
        @Override
        public int get() {
            return 5;
        }
    }

    @Test
    public void findZeroArgIntMethod_rejectsAbstractMethodsAcrossAllCallers() throws Exception {
        assertNull(LocalPinnedChatsReflect.findZeroArgIntMethod(AbstractIntConfig.class, "get"));
        Method pinnedConcrete = LocalPinnedChatsReflect.findZeroArgIntMethod(ConcreteIntConfig.class, "get");
        assertNotNull(pinnedConcrete);
        assertEquals("get", pinnedConcrete.getName());

        Method foldersFinder = com.magiii.televipnext.features.chats.LocalUnlimitedFolders.class
                .getDeclaredMethod("findZeroArgIntMethod", Class.class, String.class);
        foldersFinder.setAccessible(true);
        assertNull(foldersFinder.invoke(null, AbstractIntConfig.class, "get"));
        assertNotNull(foldersFinder.invoke(null, ConcreteIntConfig.class, "get"));

        Method favedFinder = com.magiii.televipnext.features.chats.LocalFavedStickers.class
                .getDeclaredMethod("findZeroArgIntMethod", Class.class, String.class);
        favedFinder.setAccessible(true);
        assertNull(favedFinder.invoke(null, AbstractIntConfig.class, "get"));
        assertNotNull(favedFinder.invoke(null, ConcreteIntConfig.class, "get"));
    }
}
