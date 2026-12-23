package com.magiii.televipnext.embedded;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.magiii.televipnext.BuildConfig;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.XposedCompat;

import org.junit.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public class EmbeddedLsplantBackendTest {

    public static class Target {
        public final String label;

        public Target(String label) {
            this.label = label;
        }

        public static String staticGreet(String name) {
            return "hello:" + name;
        }

        public String instanceAdd(String prefix, int value) {
            return prefix + "=" + value;
        }

        public static String throwsBoom() {
            throw new IllegalStateException("boom");
        }
    }

    private static final class FakeBridge implements EmbeddedLsplantBackend.NativeBridge {
        Method nextBackup;
        Executable lastHooked;
        boolean lastDeoptimized;
        final CountDownLatch hookEntered = new CountDownLatch(1);
        CountDownLatch allowHookReturn;

        @Override
        public Method hook(Executable target, Object hooker, Method callback) {
            lastHooked = target;
            hookEntered.countDown();
            if (allowHookReturn != null) {
                try {
                    allowHookReturn.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return nextBackup;
        }

        @Override
        public boolean unhook(Executable target) {
            return true;
        }

        @Override
        public boolean deoptimize(Executable target) {
            lastDeoptimized = true;
            return true;
        }

        @Override
        public Object newInstanceSpecial(Constructor<?> superCtor, Class<?> subClass, Object[] args) {
            return "special:" + subClass.getSimpleName() + ":" + args.length;
        }
    }

    @Test
    public void staticMethodHookMutatesArgsAndResult() throws Throwable {
        FakeBridge bridge = new FakeBridge();
        Method target = Target.class.getDeclaredMethod("staticGreet", String.class);
        bridge.nextBackup = target;

        EmbeddedLsplantBackend backend = new EmbeddedLsplantBackend(bridge);
        assertTrue(backend.isEmbeddedMode());
        assertEquals("LSPlant " + BuildConfig.LSPLANT_VERSION, backend.getFrameworkBadgeLabel());
        assertEquals("LSPlant v6.4", EmbeddedLsplantBackend.formatFrameworkBadgeLabel("v6.4"));
        assertEquals("LSPlant v6.5", EmbeddedLsplantBackend.formatFrameworkBadgeLabel("6.5"));
        assertEquals("LSPlant", EmbeddedLsplantBackend.formatFrameworkBadgeLabel(""));
        assertEquals("LSPlant " + BuildConfig.LSPLANT_VERSION + " \u00b7 Patched", backend.getFrameworkSummary());
        assertEquals("LSPlant v6.4 \u00b7 arm64-v8a", EmbeddedLsplantBackend.formatFrameworkSummary("v6.4", "arm64-v8a"));
        assertEquals("LSPlant v6.5 \u00b7 armeabi-v7a", EmbeddedLsplantBackend.formatFrameworkSummary("6.5", "armeabi-v7a"));
        assertEquals("LSPlant \u00b7 Patched", EmbeddedLsplantBackend.formatFrameworkSummary("", ""));

        assertEquals(
                "LSPosed v1.10.2",
                XposedCompat.formatModernFrameworkBadgeLabel("LSPosed", "1.10.2", "org.lsposed.impl"));
        assertEquals(
                "LSPosed v1.10.2 (7182) \u00b7 API 101",
                XposedCompat.formatModernFrameworkSummary("LSPosed", "1.10.2", 7182L, 101, "org.lsposed.impl"));
        assertEquals(
                "Vector v1.0.0",
                XposedCompat.formatModernFrameworkBadgeLabel("", "v1.0.0", "io.vector.XposedImpl"));
        assertEquals(
                "Modern Xposed",
                XposedCompat.formatModernFrameworkBadgeLabel("", "", "com.example.CustomBackend"));

        backend.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                assertNull(param.thisObject);
                param.args[0] = param.args[0] + "!";
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                param.setResult(param.getResult() + ":after");
            }
        });

        EmbeddedLsplantBackend.HookSlot slot = getSlot(backend, target);
        Object out = slot.callback(new Object[]{"world"});
        assertEquals("hello:world!:after", out);
    }

    @Test
    public void instanceMethodSlicesThisAndArgs() throws Throwable {
        FakeBridge bridge = new FakeBridge();
        Method target = Target.class.getDeclaredMethod("instanceAdd", String.class, int.class);
        bridge.nextBackup = target;

        EmbeddedLsplantBackend backend = new EmbeddedLsplantBackend(bridge);
        Target self = new Target("t");

        backend.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                assertEquals(self, param.thisObject);
                assertEquals("k", param.args[0]);
                assertEquals(7, param.args[1]);
                param.args[1] = 42;
            }
        });

        EmbeddedLsplantBackend.HookSlot slot = getSlot(backend, target);
        Object out = slot.callback(new Object[]{self, "k", 7});
        assertEquals("k=42", out);
    }

    @Test
    public void earlyReturnSkipsBackup() throws Throwable {
        FakeBridge bridge = new FakeBridge();
        Method target = Target.class.getDeclaredMethod("staticGreet", String.class);
        bridge.nextBackup = target;

        EmbeddedLsplantBackend backend = new EmbeddedLsplantBackend(bridge);
        backend.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                param.setResult("short-circuited");
            }
        });

        EmbeddedLsplantBackend.HookSlot slot = getSlot(backend, target);
        assertEquals("short-circuited", slot.callback(new Object[]{"ignored"}));
    }

    @Test
    public void invocationTargetExceptionIsUnwrapped() throws Throwable {
        FakeBridge bridge = new FakeBridge();
        Method target = Target.class.getDeclaredMethod("throwsBoom");
        bridge.nextBackup = target;

        EmbeddedLsplantBackend backend = new EmbeddedLsplantBackend(bridge);
        backend.hookMethod(target, new BaseMethodHook() {});

        EmbeddedLsplantBackend.HookSlot slot = getSlot(backend, target);
        try {
            slot.callback(new Object[0]);
            fail("Expected IllegalStateException");
        } catch (IllegalStateException expected) {
            assertEquals("boom", expected.getMessage());
        }
    }

    @Test
    public void multipleHooksRunBeforeInOrderAndAfterInReverse() throws Throwable {
        FakeBridge bridge = new FakeBridge();
        Method target = Target.class.getDeclaredMethod("staticGreet", String.class);
        bridge.nextBackup = target;

        List<String> order = new ArrayList<>();
        EmbeddedLsplantBackend backend = new EmbeddedLsplantBackend(bridge);

        backend.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) { order.add("b1"); }
            @Override
            protected void afterMethod(MethodHookParam param) { order.add("a1"); }
        });
        backend.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) { order.add("b2"); }
            @Override
            protected void afterMethod(MethodHookParam param) { order.add("a2"); }
        });

        EmbeddedLsplantBackend.HookSlot slot = getSlot(backend, target);
        assertEquals("hello:x", slot.callback(new Object[]{"x"}));
        assertEquals(List.of("b1", "b2", "a2", "a1"), order);
    }

    @Test
    public void concurrentCallbackWaitsForBackupLatch() throws Throwable {
        FakeBridge bridge = new FakeBridge();
        Method target = Target.class.getDeclaredMethod("staticGreet", String.class);
        bridge.nextBackup = target;
        bridge.allowHookReturn = new CountDownLatch(1);

        EmbeddedLsplantBackend backend = new EmbeddedLsplantBackend(bridge);
        ExecutorService exec = Executors.newFixedThreadPool(2);
        try {
            Future<?> installer = exec.submit(() -> backend.hookMethod(target, new BaseMethodHook() {}));
            assertTrue(bridge.hookEntered.await(5, TimeUnit.SECONDS));

            EmbeddedLsplantBackend.HookSlot slot = getSlot(backend, target);
            AtomicReference<Object> result = new AtomicReference<>();
            Future<?> caller = exec.submit(() -> {
                try {
                    result.set(slot.callback(new Object[]{"race"}));
                } catch (Throwable t) {
                    result.set(t);
                }
            });

            Thread.sleep(60L);
            assertFalse(caller.isDone());
            bridge.allowHookReturn.countDown();

            installer.get(5, TimeUnit.SECONDS);
            caller.get(5, TimeUnit.SECONDS);
            assertEquals("hello:race", result.get());
        } finally {
            exec.shutdownNow();
        }
    }

    @Test
    public void deoptimizeAndNewInstanceSpecialDelegateToBridge() throws Throwable {
        FakeBridge bridge = new FakeBridge();
        EmbeddedLsplantBackend backend = new EmbeddedLsplantBackend(bridge);
        Method target = Target.class.getDeclaredMethod("staticGreet", String.class);
        Constructor<Target> ctor = Target.class.getDeclaredConstructor(String.class);

        assertTrue(backend.deoptimize(target));
        assertTrue(bridge.lastDeoptimized);
        assertEquals("special:Target:1", backend.newInstanceSpecial(ctor, Target.class, "abc"));
    }

    private static EmbeddedLsplantBackend.HookSlot getSlot(
            EmbeddedLsplantBackend backend, Executable target) throws Exception {
        Method m = EmbeddedLsplantBackend.class.getDeclaredMethod("getSlot", Executable.class);
        m.setAccessible(true);
        return (EmbeddedLsplantBackend.HookSlot) m.invoke(backend, target);
    }
}
