package com.magiii.televipnext.obfuscate.auto;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import org.junit.Assume;
import org.junit.Test;

import static org.junit.Assert.*;

public class LocalPinnedMappingTest {
    @Test public void installedFixtureMapsDialogPinFieldsFromController() throws Exception {
        String apk = System.getenv("TELEVIP_NEKOGRAM_APK");
        Assume.assumeTrue(apk != null && new File(apk).isFile());
        DexScanner scanner = new DexScanner(apk);
        Map<String,String> classes = new HashMap<>();
        Map<String,String> fields = new HashMap<>();
        Map<String,String> methods = new HashMap<>();
        CoreMappingResolver.resolveAll(new MappingContext(classes, fields, methods), scanner, null);

        assertEquals("pad", classes.get("org.telegram.tgnet.TLRPC$messages_Dialogs"));
        assertEquals("vlb", classes.get("org.telegram.tgnet.TLRPC$Dialog"));
        assertEquals("f", fields.get("TLRPC$Dialog#peer"));
        assertEquals("b", fields.get("TLRPC$Dialog#pinned"));
        assertEquals("v", fields.get("TLRPC$Dialog#pinnedNum"));
        assertEquals("q", fields.get("TLRPC$Dialog#folder_id"));
        assertEquals("u", fields.get("TLRPC$Dialog#id"));
        assertEquals("c0", fields.get("MessagesController#dialogs_dict"));
        assertEquals("c", fields.get("TLRPC$TL_messages_getDialogs#folder_id"));
        assertEquals("b", fields.get("TLRPC$TL_messages_getPinnedDialogs#folder_id"));
        assertEquals("d", fields.get("TLRPC$TL_messages_reorderPinnedDialogs#folder_id"));
        assertEquals("e", fields.get("TLRPC$TL_messages_reorderPinnedDialogs#order"));
    }
}
