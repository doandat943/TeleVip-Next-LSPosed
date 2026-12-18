package com.magiii.televipnext.features.system;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class HideUpdateAppTest {

    static class DummyProgress {}

    static class UnobfuscatedLaunch {
        public void checkAppUpdate(boolean force, DummyProgress progress) {}
        public void checkAppUpdate(int unrelated) {}
    }

    static class ObfuscatedLaunch {
        public void A(boolean force) {}
        public void A(int flags, boolean other) {}
        public boolean A(String s) { return false; }
    }

    static class OverloadedLaunch {
        public void checkAppUpdate(boolean force) {}
        public void checkAppUpdate(boolean force, boolean beta) {}
        public void checkAppUpdate(boolean force, DummyProgress progress) {}
        public void checkAppUpdate(boolean force, DummyProgress progress, boolean beta) {}
        public void checkAppUpdate(int unrelated) {}
        public int checkAppUpdate(boolean force, DummyProgress progress, int extra) { return 0; }
    }

    static class UnobfuscatedBeta {
        public void checkForUpdate(boolean force, Runnable whenDone) {}
        public void downloadUpdate(boolean force) {}
    }

    static class ObfuscatedBeta {
        public void a(Runnable whenDone, boolean force) {}
        public void a(Object a, Object b) {}
        public void b(boolean force) {}
    }

    @Test
    public void findsLaunchCheckAppUpdateAcrossSignatures() {
        Method m1 = HideUpdateApp.findCheckAppUpdateMethod(UnobfuscatedLaunch.class, "A");
        assertNotNull(m1);
        assertEquals("checkAppUpdate", m1.getName());
        assertEquals(2, m1.getParameterCount());

        Method m2 = HideUpdateApp.findCheckAppUpdateMethod(ObfuscatedLaunch.class, "A");
        assertNotNull(m2);
        assertEquals("A", m2.getName());
        assertEquals(1, m2.getParameterCount());
        assertEquals(boolean.class, m2.getParameterTypes()[0]);

        assertNull(HideUpdateApp.findCheckAppUpdateMethod(ObfuscatedLaunch.class, "missing"));
    }

    @Test
    public void findsBetaUpdaterMethodsAcrossReorderedSignatures() {
        Method c1 = HideUpdateApp.findBetaCheckForUpdateMethod(UnobfuscatedBeta.class, "a");
        assertNotNull(c1);
        assertEquals("checkForUpdate", c1.getName());

        Method c2 = HideUpdateApp.findBetaCheckForUpdateMethod(ObfuscatedBeta.class, "a");
        assertNotNull(c2);
        assertEquals("a", c2.getName());
        assertEquals(Runnable.class, c2.getParameterTypes()[0]);

        Method d1 = HideUpdateApp.findBetaDownloadUpdateMethod(UnobfuscatedBeta.class, "b");
        assertNotNull(d1);
        assertEquals("downloadUpdate", d1.getName());

        Method d2 = HideUpdateApp.findBetaDownloadUpdateMethod(ObfuscatedBeta.class, "b");
        assertNotNull(d2);
        assertEquals("b", d2.getName());

        assertNull(HideUpdateApp.findBetaCheckForUpdateMethod(ObfuscatedBeta.class, "missing"));
        assertNull(HideUpdateApp.findBetaDownloadUpdateMethod(ObfuscatedBeta.class, "missing"));
    }

    @Test
    public void collectsAllMatchingCheckAppUpdateOverloadsWithoutDuplicates() {
        List<Method> methods = HideUpdateApp.findCheckAppUpdateMethods(OverloadedLaunch.class, "A");
        assertEquals(4, methods.size());
        assertTrue(methods.stream().anyMatch(m -> m.getParameterCount() == 1));
        assertTrue(methods.stream().anyMatch(m -> m.getParameterCount() == 2
                && m.getParameterTypes()[1] == boolean.class));
        assertTrue(methods.stream().anyMatch(m -> m.getParameterCount() == 2
                && m.getParameterTypes()[1] == DummyProgress.class));
        assertTrue(methods.stream().anyMatch(m -> m.getParameterCount() == 3
                && m.getParameterTypes()[1] == DummyProgress.class
                && m.getParameterTypes()[2] == boolean.class));
    }

    @SuppressWarnings("unused")
    private static class FakeNekogramUpdater {
        void i(Object listener) {}
        void g(Object list, Object listener) {}
        void checkUpdate(Object listener) {}
        void i() {}
        void g(Object a, Object b, Object c) {}
        static void i(Object a, Object b) {}
        int checkUpdate(Object a, Object b) { return 0; }
    }

    @Test
    public void findNekogramUpdateMethodsMatchesObfuscatedAndLiteralSignatures() {
        List<Method> methods = HideUpdateApp.findNekogramUpdateMethods(
                FakeNekogramUpdater.class, "i", "g");
        assertEquals(3, methods.size());
        assertTrue(methods.stream().anyMatch(m -> "i".equals(m.getName()) && m.getParameterCount() == 1));
        assertTrue(methods.stream().anyMatch(m -> "g".equals(m.getName()) && m.getParameterCount() == 2));
        assertTrue(methods.stream().anyMatch(m -> "checkUpdate".equals(m.getName()) && m.getParameterCount() == 1));
        assertTrue(HideUpdateApp.findNekogramUpdateMethods(null, "i", "g").isEmpty());
    }
}
