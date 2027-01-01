package com.magiii.televipnext.core.classes;

import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import org.junit.After;
import org.junit.Test;
import org.telegram.tgnet.TLEnum;
import org.telegram.tgnet.TLEnumObject;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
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

    public static class SampleNoArgTl {
        public ArrayList<String> emptyList;
        public ArrayList<String> seededList;

        public SampleNoArgTl() {
            seededList = new ArrayList<>(Collections.singletonList("keep"));
        }
    }

    public static class SampleByteDiscTl {
        public byte a;
        public ArrayList<String> emptyList;
        public ArrayList<String> seededList;

        public SampleByteDiscTl(byte a) {
            this.a = a;
            seededList = new ArrayList<>(Collections.singletonList("keep"));
        }
    }

    @Test
    public void instantiateTlClassHandlesR8StrippedZeroConstructorSubclasses() throws Exception {
        final String className = "com.magiii.televipnext.core.classes.R8StrippedTlStub";
        byte[] bytecode = buildZeroConstructorSubclassBytes(
                className.replace('.', '/'),
                SampleTlBase.class.getName().replace('.', '/'),
                "ownResults",
                "ownUsers");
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

        Field ownResults = strippedCls.getDeclaredField("ownResults");
        Field ownUsers = strippedCls.getDeclaredField("ownUsers");
        Object resultsVal = ownResults.get(inst);
        Object usersVal = ownUsers.get(inst);
        assertTrue(resultsVal instanceof ArrayList && ((ArrayList<?>) resultsVal).isEmpty());
        assertTrue(usersVal instanceof ArrayList && ((ArrayList<?>) usersVal).isEmpty());
    }

    @Test
    public void instantiateTlClassInitializesNullListsWithoutOverwritingPopulatedLists() {
        SampleNoArgTl noArg = (SampleNoArgTl) ClassLoad.instantiateTlClass(SampleNoArgTl.class, null);
        assertNotNull(noArg);
        assertNotNull(noArg.emptyList);
        assertTrue(noArg.emptyList.isEmpty());
        assertEquals(Collections.singletonList("keep"), noArg.seededList);

        SampleByteDiscTl disc = (SampleByteDiscTl) ClassLoad.instantiateTlClass(SampleByteDiscTl.class, "a:3");
        assertNotNull(disc);
        assertEquals(3, disc.a);
        assertNotNull(disc.emptyList);
        assertTrue(disc.emptyList.isEmpty());
        assertEquals(Collections.singletonList("keep"), disc.seededList);
    }

    public enum SampleTlBoolEnum implements TLEnum {
        boolFalse(0xbc799737),
        boolTrue(0x997275b5);

        private final int constructor;

        SampleTlBoolEnum(int constructor) {
            this.constructor = constructor;
        }
    }

    @Test
    public void instantiateAndMatchTlEnumObjectWrapsMatchingConstantAndFailsClosed() {
        ClassLoader prevLoader = Utils.classLoader;
        try {
            Utils.classLoader = ClassLoadTest.class.getClassLoader();
            ClientObfuscationData mapped = ClientObfuscationData.parse(
                    "{\"classes\":[{\"o\":\"" + ClassNames.TL_BOOL_TRUE + "\",\"r\":\""
                            + SampleTlBoolEnum.class.getName()
                            + "\"}],\"fields\":[],\"methods\":[],"
                            + "\"tlDiscriminators\":[{\"o\":\"" + ClassNames.TL_BOOL_TRUE
                            + "\",\"d\":\"constructor:" + 0x997275b5 + "\"}]}");
            ObfuscationManager.setCurrentForTest(mapped);

            Object wrappedTrue = ClassLoad.instantiateTlClass(
                    SampleTlBoolEnum.class, "constructor:" + 0x997275b5);
            assertTrue(wrappedTrue instanceof TLEnumObject);
            assertSame(SampleTlBoolEnum.boolTrue, ((TLEnumObject) wrappedTrue).value);
            assertTrue(ClassLoad.isTlInstance(wrappedTrue, ClassNames.TL_BOOL_TRUE, "TL_boolTrue"));
            assertTrue(ClassLoad.isTlInstance(
                    SampleTlBoolEnum.boolTrue, ClassNames.TL_BOOL_TRUE, "TL_boolTrue"));

            TLEnumObject wrappedFalse = new TLEnumObject(SampleTlBoolEnum.boolFalse);
            assertFalse(ClassLoad.isTlInstance(wrappedFalse, ClassNames.TL_BOOL_TRUE, "TL_boolTrue"));

            assertNull(ClassLoad.instantiateTlClass(SampleTlBoolEnum.class, null));
            assertNull(ClassLoad.instantiateTlClass(SampleTlBoolEnum.class, "constructor:12345"));
            assertEquals("13.5.0", ClientManager.Client.Telegram.getMaxTestedVersion());
        } finally {
            Utils.classLoader = prevLoader;
        }
    }

    private static byte[] buildZeroConstructorSubclassBytes(
            String internalName, String superInternalName, String... ownArrayListFields)
            throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(baos);
        out.writeInt(0xCAFEBABE);
        out.writeShort(0);
        out.writeShort(52);
        int fieldCount = ownArrayListFields != null ? ownArrayListFields.length : 0;
        int cpCount = fieldCount == 0 ? 5 : 6 + fieldCount;
        out.writeShort(cpCount);
        out.writeByte(7); out.writeShort(2);
        out.writeByte(1); out.writeUTF(internalName);
        out.writeByte(7); out.writeShort(4);
        out.writeByte(1); out.writeUTF(superInternalName);
        if (fieldCount > 0) {
            out.writeByte(1); out.writeUTF("Ljava/util/ArrayList;");
            for (String fName : ownArrayListFields) {
                out.writeByte(1); out.writeUTF(fName);
            }
        }
        out.writeShort(0x0021);
        out.writeShort(1);
        out.writeShort(3);
        out.writeShort(0);
        out.writeShort(fieldCount);
        for (int i = 0; i < fieldCount; i++) {
            out.writeShort(0x0001);
            out.writeShort(6 + i);
            out.writeShort(5);
            out.writeShort(0);
        }
        out.writeShort(0);
        out.writeShort(0);
        out.flush();
        return baos.toByteArray();
    }
}
