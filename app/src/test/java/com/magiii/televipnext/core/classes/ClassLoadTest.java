package com.magiii.televipnext.core.classes;

import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import org.junit.After;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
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

    public static class SampleTlBase {
        public ArrayList<String> items;
        public int pts;
    }

    @Test
    public void instantiateTlClassHandlesR8StrippedZeroConstructorSubclasses() throws Exception {
        final String className = "com.magiii.televipnext.core.classes.R8StrippedTlStub";
        byte[] bytecode = buildZeroConstructorSubclassBytes(
                className.replace('.', '/'),
                SampleTlBase.class.getName().replace('.', '/'));
        ClassLoader loader = new ClassLoader(ClassLoadTest.class.getClassLoader()) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                if (className.equals(name)) {
                    return defineClass(name, bytecode, 0, bytecode.length);
                }
                throw new ClassNotFoundException(name);
            }
        };
        Class<?> strippedCls = loader.loadClass(className);
        assertEquals(0, strippedCls.getDeclaredConstructors().length);

        Object inst = ClassLoad.instantiateTlClass(strippedCls, null);
        assertNotNull(inst);
        assertSame(strippedCls, inst.getClass());
        SampleTlBase base = (SampleTlBase) inst;
        assertNotNull(base.items);
        assertTrue(base.items.isEmpty());
        assertEquals(0, base.pts);
    }

    private static byte[] buildZeroConstructorSubclassBytes(String internalName, String superInternalName)
            throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(baos);
        out.writeInt(0xCAFEBABE);
        out.writeShort(0);
        out.writeShort(52);
        out.writeShort(5);
        out.writeByte(7); out.writeShort(2);
        out.writeByte(1); out.writeUTF(internalName);
        out.writeByte(7); out.writeShort(4);
        out.writeByte(1); out.writeUTF(superInternalName);
        out.writeShort(0x0021);
        out.writeShort(1);
        out.writeShort(3);
        out.writeShort(0);
        out.writeShort(0);
        out.writeShort(0);
        out.writeShort(0);
        out.flush();
        return baos.toByteArray();
    }
}
