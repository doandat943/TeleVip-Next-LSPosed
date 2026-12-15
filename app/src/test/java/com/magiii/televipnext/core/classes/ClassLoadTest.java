package com.magiii.televipnext.core.classes;

import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import org.junit.After;
import org.junit.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ClassLoadTest {

    public static final class SampleTarget {}

    @After
    public void tearDown() {
        ObfuscationManager.setCurrentForTest(null);
    }

    @Test
    public void matchesTlDiscriminatorHandlesMissingFieldSafely() {
        Object target = new Object();
        assertFalse(ClassLoad.matchesTlDiscriminator(target, Object.class, "nonexistentField:1"));
        assertFalse(ClassLoad.matchesTlDiscriminator(target, Object.class, "nonexistentField:1"));
    }

    @Test
    public void negativeCachePreventsDuplicateLookupsAndResetsOnMappingEpochChange() {
        final AtomicInteger missLookups = new AtomicInteger();
        ClassLoader countingLoader = new ClassLoader(ClassLoadTest.class.getClassLoader()) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                if ("com.magiii.missing.FakeClass".equals(name)) {
                    missLookups.incrementAndGet();
                }
                throw new ClassNotFoundException(name);
            }
        };

        assertNull(ClassLoad.getClass("com.magiii.missing.FakeClass", countingLoader, false));
        assertNull(ClassLoad.getClass("com.magiii.missing.FakeClass", countingLoader, false));
        assertEquals(1, missLookups.get());

        // Switching ObfuscationManager epoch invalidates cached misses and picks up new mappings.
        ClientObfuscationData mapped = ClientObfuscationData.parse(
                "{\"classes\":[{\"o\":\"com.magiii.virtual.Alias\",\"r\":\""
                        + SampleTarget.class.getName()
                        + "\"}],\"fields\":[],\"methods\":[],\"tlDiscriminators\":[]}");
        ObfuscationManager.setCurrentForTest(mapped);

        assertSame(SampleTarget.class, ClassLoad.getClass("com.magiii.virtual.Alias", countingLoader, false));
        assertNull(ClassLoad.getClass("com.magiii.missing.FakeClass", countingLoader, false));
        assertEquals(2, missLookups.get());
    }

    @Test
    public void getMappedClassIgnoresUnmappedSentinelAndUsesFallback() {
        assertNull(ClassLoad.getMappedClass("SyntheticUnmappedOwner", null));
        assertFalse(ClassLoad.getRuntimeMissesSnapshot().contains("C:SyntheticUnmappedOwner"));
        assertNull(ClassLoad.getMappedClass("SyntheticMissingWithFallback", "com.magiii.does.not.Exist"));
        assertTrue(ClassLoad.getRuntimeMissesSnapshot().contains("C:SyntheticMissingWithFallback"));
        assertSame(SampleTarget.class,
                ClassLoad.getMappedClass("SyntheticUnmappedOwner", SampleTarget.class.getName()));

        ClientObfuscationData mapped = ClientObfuscationData.parse(
                "{\"classes\":[{\"o\":\"SyntheticMappedOwner\",\"r\":\""
                        + SampleTarget.class.getName()
                        + "\"}],\"fields\":[],\"methods\":[],\"tlDiscriminators\":[]}");
        ObfuscationManager.setCurrentForTest(mapped);

        assertSame(SampleTarget.class, ClassLoad.getMappedClass("SyntheticMappedOwner", null));
    }
}
