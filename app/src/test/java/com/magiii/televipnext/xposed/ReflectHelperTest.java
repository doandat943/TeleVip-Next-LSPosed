package com.magiii.televipnext.xposed;

import org.junit.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class ReflectHelperTest {

    private static class BaseSample {
        @SuppressWarnings("unused")
        private String secret = "base-secret";

        @SuppressWarnings("unused")
        private String parentMethod(int x) {
            return "parent:" + x;
        }
    }

    private static class ChildSample extends BaseSample {
        public final int requiredArg;

        public ChildSample(int requiredArg) {
            this.requiredArg = requiredArg;
        }

        @SuppressWarnings("unused")
        public static String pick(int v) {
            return "exact-int:" + v;
        }

        @SuppressWarnings("unused")
        public static String pick(Number v) {
            return "number:" + v;
        }

        @SuppressWarnings("unused")
        public static String pick(Object v) {
            return "object:" + v;
        }

        @SuppressWarnings("unused")
        public static String widen(long v) {
            return "long:" + v;
        }

        @SuppressWarnings("unused")
        public static String widen(Object v) {
            return "obj:" + v;
        }

        @SuppressWarnings("unused")
        public static String ifaceOrObj(CharSequence cs) {
            return "charseq:" + cs;
        }

        @SuppressWarnings("unused")
        public static String ifaceOrObj(Object o) {
            return "obj:" + o;
        }

        @SuppressWarnings("unused")
        public static String nullRejectPrim(int x) {
            return "prim:" + x;
        }

        @SuppressWarnings("unused")
        public static String nullRejectPrim(String s) {
            return "str:" + s;
        }

        @SuppressWarnings("unused")
        public void throwsChecked() throws Exception {
            throw new Exception("checked-boom");
        }

        @SuppressWarnings("unused")
        public void throwsRuntime() {
            throw new IllegalStateException("runtime-boom");
        }

        @SuppressWarnings("unused")
        public void throwsError() {
            throw new AssertionError("error-boom");
        }
    }

    @Test
    public void fieldAndHierarchyMethodLookupSupportSuperclassesAndNegativeCaching() {
        ChildSample inst = new ChildSample(42);
        Field f = ReflectHelper.findFieldIfExists(ChildSample.class, "secret");
        assertNotNull(f);
        assertEquals("base-secret", ReflectHelper.getObjectField(inst, "secret"));
        ReflectHelper.setObjectField(inst, "secret", "updated");
        assertEquals("updated", ReflectHelper.getObjectField(inst, "secret"));

        assertNull(ReflectHelper.findFieldIfExists(ChildSample.class, "nonexistent"));
        assertEquals("parent:7", ReflectHelper.callMethod(inst, "parentMethod", 7));
        assertNotNull(ReflectHelper.findMethodInHierarchy(ChildSample.class, "parentMethod", int.class));
        assertNull(ReflectHelper.findMethodInHierarchy(ChildSample.class, "parentMethod", true, int.class));
        assertNull(ReflectHelper.findMethodExactIfExists(ChildSample.class, "parentMethod", int.class));
        assertNotNull(ReflectHelper.findMethodExactIfExists(ChildSample.class, "pick", "int"));
    }

    @Test
    public void overloadMatchingPrefersExactThenMostSpecificSupertypeAndConstructorWorks() {
        assertEquals("exact-int:5", ReflectHelper.callStaticMethod(ChildSample.class, "pick", 5));
        assertEquals("number:3.5", ReflectHelper.callStaticMethod(ChildSample.class, "pick", 3.5d));
        assertEquals("object:hi", ReflectHelper.callStaticMethod(ChildSample.class, "pick", "hi"));

        Constructor<?> ctor = ReflectHelper.findConstructorBestMatchIfExists(ChildSample.class, 99);
        assertNotNull(ctor);
        ChildSample created = (ChildSample) ReflectHelper.newInstance(ChildSample.class, 99);
        assertEquals(99, created.requiredArg);

        // allocateInstance works even without any declared 0-arg constructor (via Unsafe)
        Object allocated = ReflectHelper.allocateInstance(ChildSample.class);
        assertNotNull(allocated);
        assertSame(ChildSample.class, allocated.getClass());
    }

    @Test
    public void callMethodPreservesRuntimeExceptionsAndWrapsCheckedExceptions() {
        ChildSample inst = new ChildSample(1);
        try {
            ReflectHelper.callMethod(inst, "throwsRuntime");
            fail("Expected IllegalStateException");
        } catch (IllegalStateException expected) {
            assertEquals("runtime-boom", expected.getMessage());
        }

        try {
            ReflectHelper.callMethod(inst, "throwsChecked");
            fail("Expected wrapped RuntimeException");
        } catch (RuntimeException expected) {
            assertNotNull(expected.getCause());
            assertTrue(expected.getCause() instanceof Exception);
            assertEquals("checked-boom", expected.getCause().getMessage());
        }

        try {
            ReflectHelper.callMethod(inst, "throwsError");
            fail("Expected AssertionError to propagate unwrapped");
        } catch (AssertionError expected) {
            assertEquals("error-boom", expected.getMessage());
        }
    }

    @Test
    public void primitiveWideningInterfaceMatchAndNullHandlingSelectCorrectOverload() {
        assertEquals("long:5", ReflectHelper.callStaticMethod(ChildSample.class, "widen", (byte) 5));
        assertEquals("charseq:hi", ReflectHelper.callStaticMethod(ChildSample.class, "ifaceOrObj", "hi"));
        assertEquals("str:null", ReflectHelper.callStaticMethod(ChildSample.class, "nullRejectPrim", (Object) null));
    }

    @Test
    public void getDeclaredMethodsSafeHandlesNullAndNormalClasses() {
        assertEquals(0, ReflectHelper.getDeclaredMethodsSafe(null).length);
        assertTrue(ReflectHelper.getDeclaredMethodsSafe(ChildSample.class).length > 0);
    }

    @Test
    public void repeatedFieldAndHierarchyMethodLookupsReturnSameCachedMember() {
        Field f1 = ReflectHelper.findFieldIfExists(ChildSample.class, "secret");
        Field f2 = ReflectHelper.findFieldIfExists(ChildSample.class, "secret");
        assertNotNull(f1);
        assertSame(f1, f2);
        assertNull(ReflectHelper.findFieldIfExists(ChildSample.class, "missing_x"));
        assertNull(ReflectHelper.findFieldIfExists(ChildSample.class, "missing_x"));

        java.lang.reflect.Method m1 = ReflectHelper.findMethodInHierarchy(ChildSample.class, "throwsRuntime");
        java.lang.reflect.Method m2 = ReflectHelper.findMethodInHierarchy(ChildSample.class, "throwsRuntime");
        assertNotNull(m1);
        assertSame(m1, m2);
        assertNull(ReflectHelper.findMethodInHierarchy(ChildSample.class, "doesNotExistZeroArg"));
        assertNull(ReflectHelper.findMethodInHierarchy(ChildSample.class, "doesNotExistZeroArg"));

        java.lang.reflect.Method p1 = ReflectHelper.findMethodInHierarchy(ChildSample.class, "parentMethod", int.class);
        java.lang.reflect.Method p2 = ReflectHelper.findMethodInHierarchy(ChildSample.class, "parentMethod", int.class);
        assertNotNull(p1);
        assertSame(p1, p2);
    }
}
