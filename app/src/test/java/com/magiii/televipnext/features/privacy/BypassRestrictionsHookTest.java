package com.magiii.televipnext.features.privacy;

import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import org.junit.After;
import org.junit.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class BypassRestrictionsHookTest {

    private final ClientObfuscationData savedData = ObfuscationManager.peekCurrent();

    @After
    public void tearDown() {
        ObfuscationManager.setCurrentForTest(savedData);
    }

    @SuppressWarnings("unused")
    private static final class ExactNamedMc {
        public String getRestrictionReason(ArrayList<?> reasons) { return null; }
    }

    @SuppressWarnings("unused")
    private static final class R8MappedMc {
        public static String aB(ArrayList<?> reasons) { return null; }
    }

    @SuppressWarnings("unused")
    private static final class WrongReturnMc {
        public static int x(ArrayList<?> reasons) { return 0; }
    }

    @SuppressWarnings("unused")
    private static final class AmbiguousStaticMc {
        public static String a(ArrayList<?> r) { return null; }
        public static String b(ArrayList<?> r) { return null; }
    }

    @Test
    public void findGetRestrictionReasonMethodMatchesMappedExactAndUniqueStaticFallback() {
        ObfuscationManager.setCurrentForTest(null);

        Method exact = BypassRestrictionsHook.findGetRestrictionReasonMethod(ExactNamedMc.class);
        assertNotNull(exact);
        assertEquals("getRestrictionReason", exact.getName());

        Method uniqueFallback = BypassRestrictionsHook.findGetRestrictionReasonMethod(R8MappedMc.class);
        assertNotNull(uniqueFallback);
        assertEquals("aB", uniqueFallback.getName());

        assertNull(BypassRestrictionsHook.findGetRestrictionReasonMethod(WrongReturnMc.class));
        assertNull(BypassRestrictionsHook.findGetRestrictionReasonMethod(AmbiguousStaticMc.class));

        ObfuscationManager.setCurrentForTest(ClientObfuscationData.parse(
                "{\"methods\":[{\"c\":\"MessagesController\",\"o\":\"getRestrictionReason\",\"r\":\"aB\"}]}"));
        Method mapped = BypassRestrictionsHook.findGetRestrictionReasonMethod(R8MappedMc.class);
        assertNotNull(mapped);
        assertEquals("aB", mapped.getName());
    }
}
