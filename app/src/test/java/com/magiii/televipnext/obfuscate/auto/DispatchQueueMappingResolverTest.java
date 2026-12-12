package com.magiii.televipnext.obfuscate.auto;

import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public final class DispatchQueueMappingResolverTest {
    @Test public void oldQueueMappingCacheIsNotReused() {
        assertFalse(DispatchQueueMappingResolver.cacheCompatible(0));
        assertTrue(DispatchQueueMappingResolver.cacheCompatible(1));
        assertFalse(DispatchQueueMappingResolver.cacheCompatible(2));
    }

    @Test public void fullMapperUsesVerifiedQueuePostAndChatOverload() throws Exception {
        String apk = System.getenv("TELEVIP_NEKOGRAM_APK");
        Assume.assumeTrue(apk != null && new File(apk).isFile());

        DexScanner scanner = new DexScanner(apk);
        Map<String, String> classes = new HashMap<>();
        Map<String, String> fields = new HashMap<>();
        Map<String, String> methods = new HashMap<>();
        CoreMappingResolver.resolveAll(
                new MappingContext(classes, fields, methods), scanner, null);
        assertEquals("jk3", classes.get("org.telegram.messenger.DispatchQueue"));
        assertEquals("c", methods.get("DispatchQueue#postRunnable"));
        assertEquals("b", methods.get("DispatchQueue:ik3#postRunnable"));
        assertEquals("c", methods.get("DispatchQueue:jk3#postRunnable"));
        assertEquals("i1", methods.get("MessagesController#getInputChannel"));
    }

    @Test public void nekogramFixtureResolvesEnqueueNotRemove() throws Exception {
        String apk = System.getenv("TELEVIP_NEKOGRAM_APK");
        Assume.assumeTrue(apk != null && new File(apk).isFile());

        DexScanner scanner = new DexScanner(apk);
        assertEquals("b", DispatchQueueMappingResolver.resolvePostRunnable(
                scanner, "Lik3;"));
        List<DexScanner.MethodRef> calls = scanner.getCalledMethodsInMethod(
                "Lik3;", "b", new String[]{"Ljava/lang/Runnable;"}, "Lik3;");
        assertTrue(calls.stream().anyMatch(method -> "c".equals(method.name)
                && "Z".equals(method.returnDesc)
                && Arrays.equals(method.paramDescs,
                        new String[]{"Ljava/lang/Runnable;", "J"})));
        assertFalse(scanner.getCalledMethodsInMethod(
                "Lik3;", "a", new String[]{"Ljava/lang/Runnable;"}, "Lik3;")
                .stream().anyMatch(method -> "c".equals(method.name)));
    }
}
