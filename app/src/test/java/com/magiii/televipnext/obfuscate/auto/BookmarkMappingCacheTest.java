package com.magiii.televipnext.obfuscate.auto;

import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.*;

public final class BookmarkMappingCacheTest {
    @Test public void missingBookmarkSchemaInvalidatesOnlyNekogramCache() {
        assertFalse(AutoMappingResolver.bookmarkCacheCompatible("tw.nekomimi.nekogram", 0));
        assertTrue(AutoMappingResolver.bookmarkCacheCompatible("tw.nekomimi.nekogram", 1));
        assertFalse(AutoMappingResolver.bookmarkCacheCompatible("tw.nekomimi.nekogram", 2));
        assertTrue(AutoMappingResolver.bookmarkCacheCompatible("org.telegram.messenger", 0));
        assertTrue(AutoMappingResolver.bookmarkCacheCompatible("xyz.nextalone.nagram", 0));
    }

    @Test public void nekogramFixtureMapsLiveTopicGetter() throws Exception {
        String apk = System.getenv("TELEVIP_NEKOGRAM_APK");
        Assume.assumeTrue(apk != null && new File(apk).isFile());

        DexScanner scanner = new DexScanner(apk);
        Map<String, String> classes = new HashMap<>();
        Map<String, String> fields = new HashMap<>();
        Map<String, String> methods = new HashMap<>();
        CoreMappingResolver.resolveAll(new MappingContext(classes, fields, methods), scanner, null);

        String name = methods.get("ChatActivity#getTopicId");
        assertNotNull("Nekogram topic getter must survive a fresh mapping scan", name);
        String chatDesc = DexScanner.javaToDesc(classes.get("org.telegram.ui.ChatActivity"));
        assertTrue(scanner.getMethods(chatDesc).stream().anyMatch(m ->
                name.equals(m.name) && !m.isStatic && m.paramDescs.length == 0
                        && "J".equals(m.returnDesc)));
    }
}
