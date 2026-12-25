package com.magiii.televipnext.features.ui.declutter;

import android.content.SharedPreferences;

import org.junit.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HideProxySponsorTest {

    private static SharedPreferences createInMemoryPrefs(Map<String, Object> backing, AtomicInteger editCount) {
        SharedPreferences.Editor editor = (SharedPreferences.Editor) Proxy.newProxyInstance(
                SharedPreferences.Editor.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.Editor.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("remove".equals(name) && args != null && args.length == 1) {
                        backing.remove(args[0]);
                        return proxy;
                    }
                    if ("apply".equals(name)) {
                        return null;
                    }
                    if ("commit".equals(name)) {
                        return Boolean.TRUE;
                    }
                    return proxy;
                });

        return (SharedPreferences) Proxy.newProxyInstance(
                SharedPreferences.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("contains".equals(name) && args != null && args.length == 1) {
                        return backing.containsKey(args[0]);
                    }
                    if ("edit".equals(name)) {
                        editCount.incrementAndGet();
                        return editor;
                    }
                    return null;
                });
    }

    @Test
    public void clearProxyPromoPrefsPreservesNextPromoInfoCheckTimeAndAvoidsNoOpEdits() {
        Map<String, Object> backing = new HashMap<>();
        backing.put("proxy_dialog", -100123456L);
        backing.put("proxyDialogAddress", "1.2.3.4:443");
        backing.put("nextPromoInfoCheckTime", 1800000000);
        AtomicInteger edits = new AtomicInteger(0);
        SharedPreferences prefs = createInMemoryPrefs(backing, edits);

        assertTrue(HideProxySponsor.clearProxyPromoPrefs(prefs));
        assertFalse(backing.containsKey("proxy_dialog"));
        assertFalse(backing.containsKey("proxyDialogAddress"));
        assertTrue("nextPromoInfoCheckTime must stay intact to prevent infinite promo-check storm",
                backing.containsKey("nextPromoInfoCheckTime"));
        assertEquals(1800000000, backing.get("nextPromoInfoCheckTime"));
        assertEquals(1, edits.get());

        // Subsequent call must be a complete no-op with zero SharedPreferences commits
        assertFalse(HideProxySponsor.clearProxyPromoPrefs(prefs));
        assertEquals(1, edits.get());
        assertFalse(HideProxySponsor.clearProxyPromoPrefs(null));
    }

    @SuppressWarnings("unused")
    private static final class FakeInstancePromo {
        void x(boolean force) {}
    }

    @SuppressWarnings("unused")
    private static final class FakeStaticPromo {
        static void x(FakeStaticPromo self, boolean force) {}
    }

    @SuppressWarnings("unused")
    private static final class FakeZeroArgPromo {
        void checkPromoInfo() {}
    }

    @SuppressWarnings("unused")
    private static final class FakeRawFallbackPromo {
        void checkPromoInfoInternal(boolean force) {}
    }

    @SuppressWarnings("unused")
    private static final class FakeMissingPromo {
        void unrelated(boolean force) {}
    }

    @Test
    public void resolveCheckPromoHookMethodHandlesObfuscatedStaticZeroArgFallbackAndMissing() {
        Method inst = HideProxySponsor.resolveCheckPromoHookMethod(FakeInstancePromo.class, "x");
        assertTrue(inst != null && "x".equals(inst.getName()) && inst.getParameterCount() == 1);

        Method stat = HideProxySponsor.resolveCheckPromoHookMethod(FakeStaticPromo.class, "x");
        assertTrue(stat != null && "x".equals(stat.getName()) && stat.getParameterCount() == 2);

        Method zero = HideProxySponsor.resolveCheckPromoHookMethod(FakeZeroArgPromo.class, "missing");
        assertTrue(zero != null && "checkPromoInfo".equals(zero.getName()) && zero.getParameterCount() == 0);

        Method raw = HideProxySponsor.resolveCheckPromoHookMethod(FakeRawFallbackPromo.class, "missing");
        assertTrue(raw != null && "checkPromoInfoInternal".equals(raw.getName()) && raw.getParameterCount() == 1);

        assertTrue(HideProxySponsor.resolveCheckPromoHookMethod(FakeMissingPromo.class, "missing") == null);
        assertTrue(HideProxySponsor.resolveCheckPromoHookMethod(null, "x") == null);
    }
}
