package com.magiii.televipnext.xposed;

import org.junit.Test;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import io.github.libxposed.api.XposedInterface;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class ModernXposedBackendTest {

    private static final class DummyTarget {
        @SuppressWarnings("unused")
        public String zeroArg() {
            return "zero";
        }

        @SuppressWarnings("unused")
        public String oneArg(String input) {
            return "one:" + input;
        }
    }

    private static final class FakeXposedHarness {
        final AtomicInteger nativeHookCount = new AtomicInteger();
        final AtomicReference<XposedInterface.Hooker> lastHooker = new AtomicReference<>();
        final XposedInterface xposed;

        FakeXposedHarness() {
            XposedInterface.HookHandle handle = (XposedInterface.HookHandle) Proxy.newProxyInstance(
                    XposedInterface.class.getClassLoader(),
                    new Class<?>[]{XposedInterface.HookHandle.class},
                    (proxy, method, args) -> null);

            XposedInterface.HookBuilder builder = (XposedInterface.HookBuilder) Proxy.newProxyInstance(
                    XposedInterface.class.getClassLoader(),
                    new Class<?>[]{XposedInterface.HookBuilder.class},
                    (proxy, method, args) -> {
                        if ("intercept".equals(method.getName())) {
                            lastHooker.set((XposedInterface.Hooker) args[0]);
                            return handle;
                        }
                        return proxy;
                    });

            this.xposed = (XposedInterface) Proxy.newProxyInstance(
                    XposedInterface.class.getClassLoader(),
                    new Class<?>[]{XposedInterface.class},
                    (proxy, method, args) -> {
                        if ("hook".equals(method.getName())) {
                            nativeHookCount.incrementAndGet();
                            return builder;
                        }
                        return null;
                    });
        }
    }

    private static XposedInterface.Chain createChain(
            Executable target,
            Object thisObj,
            Object[] initialArgs,
            AtomicInteger proceedCalls,
            AtomicBoolean usedZeroArgProceed,
            AtomicBoolean calledGetArgs,
            ThrowingSupplier targetAction) {
        return (XposedInterface.Chain) Proxy.newProxyInstance(
                XposedInterface.class.getClassLoader(),
                new Class<?>[]{XposedInterface.Chain.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getExecutable":
                            return target;
                        case "getThisObject":
                            return thisObj;
                        case "getArgs":
                            calledGetArgs.set(true);
                            return initialArgs == null
                                    ? Collections.emptyList()
                                    : Arrays.asList(initialArgs);
                        case "getArg":
                            return initialArgs[(Integer) args[0]];
                        case "proceed":
                            proceedCalls.incrementAndGet();
                            if (args == null || args.length == 0) {
                                usedZeroArgProceed.set(true);
                                return targetAction.get(initialArgs);
                            }
                            return targetAction.get((Object[]) args[0]);
                        default:
                            return null;
                    }
                });
    }

    @FunctionalInterface
    private interface ThrowingSupplier {
        Object get(Object[] args) throws Throwable;
    }

    @Test
    public void multiplexesMultipleHooksIntoSingleNativeHookAndPreservesOrder() throws Throwable {
        FakeXposedHarness harness = new FakeXposedHarness();
        ModernXposedBackend backend = new ModernXposedBackend(harness.xposed);
        Method target = DummyTarget.class.getDeclaredMethod("oneArg", String.class);

        List<String> events = new ArrayList<>();
        BaseMethodHook h1 = new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                events.add("h1.before:" + param.args[0]);
                param.args[0] = param.args[0] + "+h1";
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                events.add("h1.after:" + param.getResult());
                param.setResult(param.getResult() + "|h1");
            }
        };
        BaseMethodHook h2 = new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                events.add("h2.before:" + param.args[0]);
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                events.add("h2.after:" + param.getResult());
                param.setResult(param.getResult() + "|h2");
            }
        };

        backend.hookMethod(target, h1);
        backend.hookMethod(target, h2);
        backend.hookMethod(target, h1); // duplicate ignored

        assertEquals(1, harness.nativeHookCount.get());

        AtomicInteger proceedCalls = new AtomicInteger();
        AtomicBoolean zeroArgProceed = new AtomicBoolean();
        AtomicBoolean calledGetArgs = new AtomicBoolean();
        XposedInterface.Chain chain = createChain(
                target, new DummyTarget(), new Object[]{"seed"},
                proceedCalls, zeroArgProceed, calledGetArgs,
                a -> {
                    events.add("orig:" + a[0]);
                    return "orig:" + a[0];
                });

        Object res = harness.lastHooker.get().intercept(chain);
        assertEquals("orig:seed+h1|h2|h1", res);
        assertEquals(1, proceedCalls.get());
        assertEquals(
                Arrays.asList("h1.before:seed", "h2.before:seed+h1", "orig:seed+h1",
                        "h2.after:orig:seed+h1", "h1.after:orig:seed+h1|h2"),
                events);
    }

    @Test
    public void innerEarlyReturnSkipsOriginalAndRunsOuterAfterOnly() throws Throwable {
        FakeXposedHarness harness = new FakeXposedHarness();
        ModernXposedBackend backend = new ModernXposedBackend(harness.xposed);
        Method target = DummyTarget.class.getDeclaredMethod("oneArg", String.class);

        List<String> events = new ArrayList<>();
        backend.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                events.add("h0.before");
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                events.add("h0.after:" + param.getResult());
                param.setResult(param.getResult() + "+outer");
            }
        });
        backend.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                events.add("h1.before");
                param.setResult("short");
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                events.add("h1.after");
            }
        });
        backend.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                events.add("h2.before");
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                events.add("h2.after");
            }
        });

        AtomicInteger proceedCalls = new AtomicInteger();
        XposedInterface.Chain chain = createChain(
                target, new DummyTarget(), new Object[]{"x"},
                proceedCalls, new AtomicBoolean(), new AtomicBoolean(),
                a -> {
                    events.add("orig");
                    return "orig";
                });

        Object res = harness.lastHooker.get().intercept(chain);
        assertEquals("short+outer", res);
        assertEquals(0, proceedCalls.get());
        assertEquals(Arrays.asList("h0.before", "h1.before", "h0.after:short"), events);
    }

    @Test
    public void zeroArgMethodUsesZeroArgProceedWithoutGetArgs() throws Throwable {
        FakeXposedHarness harness = new FakeXposedHarness();
        ModernXposedBackend backend = new ModernXposedBackend(harness.xposed);
        Method target = DummyTarget.class.getDeclaredMethod("zeroArg");

        backend.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                assertEquals(0, param.args.length);
                param.setResult(param.getResult() + "!");
            }
        });

        AtomicInteger proceedCalls = new AtomicInteger();
        AtomicBoolean usedZeroArgProceed = new AtomicBoolean();
        AtomicBoolean calledGetArgs = new AtomicBoolean();
        XposedInterface.Chain chain = createChain(
                target, new DummyTarget(), new Object[0],
                proceedCalls, usedZeroArgProceed, calledGetArgs,
                a -> "zero");

        Object res = harness.lastHooker.get().intercept(chain);
        assertEquals("zero!", res);
        assertEquals(1, proceedCalls.get());
        assertTrue(usedZeroArgProceed.get());
        assertFalse(calledGetArgs.get());
    }

    @Test
    public void targetExceptionPropagatesUnlessClearedInAfter() throws Throwable {
        FakeXposedHarness harness = new FakeXposedHarness();
        ModernXposedBackend backend = new ModernXposedBackend(harness.xposed);
        Method target = DummyTarget.class.getDeclaredMethod("zeroArg");

        AtomicReference<Throwable> seen = new AtomicReference<>();
        backend.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                seen.set(param.getThrowable());
            }
        });

        XposedInterface.Chain chain = createChain(
                target, new DummyTarget(), new Object[0],
                new AtomicInteger(), new AtomicBoolean(), new AtomicBoolean(),
                a -> {
                    throw new IllegalStateException("boom");
                });

        try {
            harness.lastHooker.get().intercept(chain);
            fail("Expected IllegalStateException");
        } catch (IllegalStateException e) {
            assertEquals("boom", e.getMessage());
            assertTrue(seen.get() == e);
        }
    }

    @Test
    public void methodHookParamExtrasHandleInlineSlotsAndOverflowMap() throws Throwable {
        Method target = DummyTarget.class.getDeclaredMethod("zeroArg");
        BaseMethodHook.MethodHookParam param = new BaseMethodHook.MethodHookParam(target, null, null);
        assertNull(param.getObjectExtra("a"));
        param.setObjectExtra("k0", "v0");
        param.setObjectExtra("k1", "v1");
        param.setObjectExtra("k2", "v2");
        assertEquals("v0", param.getObjectExtra("k0"));
        assertEquals("v1", param.getObjectExtra("k1"));
        assertEquals("v2", param.getObjectExtra("k2"));
        param.setObjectExtra("k0", "v0_new");
        param.setObjectExtra("k1", "v1_new");
        param.setObjectExtra("k2", "v2_new");
        assertEquals("v0_new", param.getObjectExtra("k0"));
        assertEquals("v1_new", param.getObjectExtra("k1"));
        assertEquals("v2_new", param.getObjectExtra("k2"));
    }

    @Test
    public void failedNativeInstallDoesNotPoisonSlotAndRetryInstalls() throws Throwable {
        AtomicInteger interceptCalls = new AtomicInteger();
        AtomicReference<XposedInterface.Hooker> installed = new AtomicReference<>();
        XposedInterface.HookHandle handle = (XposedInterface.HookHandle) Proxy.newProxyInstance(
                XposedInterface.class.getClassLoader(),
                new Class<?>[]{XposedInterface.HookHandle.class},
                (proxy, method, args) -> null);
        XposedInterface.HookBuilder builder = (XposedInterface.HookBuilder) Proxy.newProxyInstance(
                XposedInterface.class.getClassLoader(),
                new Class<?>[]{XposedInterface.HookBuilder.class},
                (proxy, method, args) -> {
                    if ("intercept".equals(method.getName())) {
                        if (interceptCalls.incrementAndGet() == 1) {
                            throw new IllegalStateException("install failed");
                        }
                        installed.set((XposedInterface.Hooker) args[0]);
                        return handle;
                    }
                    return proxy;
                });
        XposedInterface xposed = (XposedInterface) Proxy.newProxyInstance(
                XposedInterface.class.getClassLoader(),
                new Class<?>[]{XposedInterface.class},
                (proxy, method, args) -> "hook".equals(method.getName()) ? builder : null);
        ModernXposedBackend backend = new ModernXposedBackend(xposed);
        Method target = DummyTarget.class.getDeclaredMethod("zeroArg");
        AtomicBoolean fired = new AtomicBoolean();
        BaseMethodHook hook = new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                fired.set(true);
            }
        };

        try {
            backend.hookMethod(target, hook);
            fail("Expected install failure to propagate");
        } catch (IllegalStateException expected) {
            assertEquals("install failed", expected.getMessage());
        }

        // Retry must attempt native installation again instead of adding the
        // callback to the never-installed slot from the failed attempt.
        backend.hookMethod(target, hook);
        assertEquals(2, interceptCalls.get());
        XposedInterface.Chain chain = createChain(
                target, new DummyTarget(), new Object[0],
                new AtomicInteger(), new AtomicBoolean(), new AtomicBoolean(),
                a -> "zero");
        assertEquals("zero", installed.get().intercept(chain));
        assertTrue(fired.get());
    }
}
