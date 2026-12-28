package com.magiii.televipnext.xposed;


import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;

import io.github.libxposed.api.XposedInterface;

/**
 * Modern Xposed backend (libxposed API 101/102) with per-Executable hook multiplexing
 * so duplicate registrations share a single native/LSPlant hook slot.
 */
public final class ModernXposedBackend implements XposedCompat.Backend {

    private static final Object[] EMPTY_ARGS = new Object[0];

    private final XposedInterface xposed;
    private final ConcurrentHashMap<Executable, HookSlot> hookSlots = new ConcurrentHashMap<>();

    private static final class HookSlot {
        final Executable target;
        final int paramCount;
        volatile BaseMethodHook[] callbacks;

        HookSlot(Executable target, BaseMethodHook firstCallback) {
            this.target = target;
            this.paramCount = target.getParameterCount();
            this.callbacks = new BaseMethodHook[]{firstCallback};
        }

        synchronized void add(BaseMethodHook cb) {
            BaseMethodHook[] cur = callbacks;
            for (int i = 0; i < cur.length; i++) {
                if (cur[i] == cb) return;
            }
            BaseMethodHook[] next = Arrays.copyOf(cur, cur.length + 1);
            next[cur.length] = cb;
            callbacks = next;
        }
    }

    public ModernXposedBackend(XposedInterface xposed) {
        this.xposed = xposed;
    }

    @Override
    public void hookMethod(Method method, BaseMethodHook callback) {
        hookExecutable(method, callback);
    }

    @Override
    public void hookConstructor(Constructor<?> constructor, BaseMethodHook callback) {
        hookExecutable(constructor, callback);
    }

    @Override
    public Object newInstanceSpecial(Constructor<?> superCtor, Class<?> subClass, Object... args) throws Throwable {
        return xposed.getInvoker(superCtor).newInstanceSpecial(subClass, args != null ? args : EMPTY_ARGS);
    }

    private void hookExecutable(Executable target, BaseMethodHook callback) {
        if (target == null || callback == null) return;
        // Serialize slot publication with native installation. Publishing the
        // slot first meant a throwing intercept() left a poisoned slot behind:
        // every later registration was added to a hook that was never
        // installed and silently never fired.
        synchronized (hookSlots) {
            HookSlot existing = hookSlots.get(target);
            if (existing != null) {
                existing.add(callback);
                return;
            }
            HookSlot created = new HookSlot(target, callback);
            hookSlots.put(target, created);
            try {
                xposed.hook(target).intercept(chain -> dispatch(created, chain));
            } catch (RuntimeException | Error e) {
                hookSlots.remove(target, created);
                throw e;
            }
        }
    }

    static Object dispatch(HookSlot slot, XposedInterface.Chain chain) throws Throwable {
        BaseMethodHook[] cbs = slot.callbacks;
        int paramCount = slot.paramCount;
        Object[] args = paramCount == 0 ? EMPTY_ARGS : chain.getArgs().toArray();
        BaseMethodHook.MethodHookParam param = new BaseMethodHook.MethodHookParam(
                slot.target,
                chain.getThisObject(),
                args
        );

        int count = cbs.length;
        if (count == 1) {
            BaseMethodHook cb = cbs[0];
            cb.invokeBefore(param);
            if (param.isReturnEarly()) {
                if (param.hasThrowable()) {
                    throw param.getThrowable();
                }
                return param.getResult();
            }

            try {
                Object result = paramCount == 0 ? chain.proceed() : chain.proceed(param.args);
                param.setResultInternal(result);
            } catch (Throwable t) {
                param.setThrowableInternal(t);
            }

            param.clearReturnEarly();
            cb.invokeAfter(param);

            if (param.hasThrowable()) {
                throw param.getThrowable();
            }
            return param.getResult();
        }

        int ranCount = 0;
        boolean returnedEarly = false;
        for (int i = 0; i < count; i++) {
            cbs[i].invokeBefore(param);
            if (param.isReturnEarly()) {
                returnedEarly = true;
                break;
            }
            ranCount = i + 1;
        }

        if (!returnedEarly) {
            try {
                Object result = paramCount == 0 ? chain.proceed() : chain.proceed(param.args);
                param.setResultInternal(result);
            } catch (Throwable t) {
                param.setThrowableInternal(t);
            }
        }

        for (int i = ranCount - 1; i >= 0; i--) {
            param.clearReturnEarly();
            cbs[i].invokeAfter(param);
        }

        if (param.hasThrowable()) {
            throw param.getThrowable();
        }
        return param.getResult();
    }

    @Override
    public void log(int priority, String tag, String msg) {
        xposed.log(priority, tag, msg);
    }

    @Override
    public String getFrameworkBadgeLabel() {
        String name = "";
        String ver = "";
        try { name = xposed.getFrameworkName(); } catch (Throwable ignored) {}
        try { ver = xposed.getFrameworkVersion(); } catch (Throwable ignored) {}
        String implClass = xposed != null ? xposed.getClass().getName() : "";
        return XposedCompat.formatModernFrameworkBadgeLabel(name, ver, implClass);
    }

    @Override
    public String getFrameworkSummary() {
        String name = "";
        String ver = "";
        long verCode = 0L;
        int api = 0;
        try { name = xposed.getFrameworkName(); } catch (Throwable ignored) {}
        try { ver = xposed.getFrameworkVersion(); } catch (Throwable ignored) {}
        try { verCode = xposed.getFrameworkVersionCode(); } catch (Throwable ignored) {}
        try { api = xposed.getApiVersion(); } catch (Throwable ignored) {}
        String implClass = xposed != null ? xposed.getClass().getName() : "";
        return XposedCompat.formatModernFrameworkSummary(name, ver, verCode, api, implClass);
    }
}
