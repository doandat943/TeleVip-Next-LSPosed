package com.magiii.televipnext.embedded;

import android.os.Build;
import android.os.Process;
import android.util.Log;

import com.magiii.televipnext.BuildConfig;
import com.magiii.televipnext.embedded.bootstrap.EmbeddedNativeBridge;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * {@link XposedCompat.Backend} backed by embedded LSPlant via {@link EmbeddedNativeBridge}.
 * Mirrors {@code ModernXposedBackend}'s per-Executable hook multiplexing and adds a
 * {@link CountDownLatch} barrier to close the concurrent LSPlant backup-assignment race window.
 */
public final class EmbeddedLsplantBackend implements XposedCompat.Backend {

    private static final String TAG = "TeleVipNext";
    private static final Object[] EMPTY_ARGS = new Object[0];
    private static final long BACKUP_WAIT_SECONDS = 5L;
    private static final Method CALLBACK_METHOD = resolveCallbackMethod();

    interface NativeBridge {
        Method hook(Executable target, Object hooker, Method callback);

        boolean unhook(Executable target);

        boolean deoptimize(Executable target);

        Object newInstanceSpecial(Constructor<?> superCtor, Class<?> subClass, Object[] args)
                throws Throwable;
    }

    private static final NativeBridge DEFAULT_BRIDGE = new NativeBridge() {
        @Override
        public Method hook(Executable target, Object hooker, Method callback) {
            return EmbeddedNativeBridge.nativeHook(target, hooker, callback);
        }

        @Override
        public boolean unhook(Executable target) {
            return EmbeddedNativeBridge.nativeUnhook(target);
        }

        @Override
        public boolean deoptimize(Executable target) {
            return EmbeddedNativeBridge.nativeDeoptimize(target);
        }

        @Override
        public Object newInstanceSpecial(Constructor<?> superCtor, Class<?> subClass, Object[] args)
                throws Throwable {
            return EmbeddedNativeBridge.nativeNewInstanceSpecial(superCtor, subClass, args);
        }
    };

    public static final class HookSlot {
        final Executable target;
        final boolean isStatic;
        final int paramCount;
        volatile BaseMethodHook[] callbacks;
        volatile Method backup;
        final CountDownLatch backupReady = new CountDownLatch(1);

        HookSlot(Executable target, BaseMethodHook firstCallback) {
            this.target = target;
            this.isStatic = (target instanceof Method) && Modifier.isStatic(target.getModifiers());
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

        void setBackup(Method method) {
            this.backup = method;
            backupReady.countDown();
        }

        Method awaitBackup() throws IllegalStateException {
            Method b = backup;
            if (b != null) return b;
            try {
                backupReady.await(BACKUP_WAIT_SECONDS, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            b = backup;
            if (b == null) {
                throw new IllegalStateException("LSPlant backup method unavailable for " + target);
            }
            return b;
        }

        public Object callback(Object[] rawArgs) throws Throwable {
            Object thisObj;
            Object[] args;
            if (isStatic) {
                thisObj = null;
                if (paramCount == 0 || rawArgs == null || rawArgs.length == 0) {
                    args = EMPTY_ARGS;
                } else {
                    args = Arrays.copyOf(rawArgs, rawArgs.length);
                }
            } else {
                thisObj = (rawArgs != null && rawArgs.length > 0) ? rawArgs[0] : null;
                if (paramCount == 0 || rawArgs == null || rawArgs.length <= 1) {
                    args = EMPTY_ARGS;
                } else {
                    args = Arrays.copyOfRange(rawArgs, 1, rawArgs.length);
                }
            }

            BaseMethodHook[] cbs = callbacks;
            BaseMethodHook.MethodHookParam param = new BaseMethodHook.MethodHookParam(
                    target, thisObj, args);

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

                invokeBackup(thisObj, param);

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
                invokeBackup(thisObj, param);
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

        private void invokeBackup(Object thisObj, BaseMethodHook.MethodHookParam param) {
            try {
                Method b = awaitBackup();
                Object[] callArgs = paramCount == 0 ? EMPTY_ARGS : param.args;
                Object result = b.invoke(thisObj, callArgs);
                param.setResultInternal(result);
            } catch (InvocationTargetException ite) {
                Throwable cause = ite.getTargetException();
                param.setThrowableInternal(cause != null ? cause : ite);
            } catch (Throwable t) {
                param.setThrowableInternal(t);
            }
        }
    }

    private final NativeBridge bridge;
    private final ConcurrentHashMap<Executable, HookSlot> hookSlots = new ConcurrentHashMap<>();

    public EmbeddedLsplantBackend() {
        this(DEFAULT_BRIDGE);
    }

    EmbeddedLsplantBackend(NativeBridge bridge) {
        this.bridge = bridge;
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
    public boolean deoptimize(Executable executable) {
        if (executable == null) return false;
        return bridge.deoptimize(executable);
    }

    @Override
    public boolean isEmbeddedMode() {
        return true;
    }

    @Override
    public Object newInstanceSpecial(Constructor<?> superCtor, Class<?> subClass, Object... args)
            throws Throwable {
        return bridge.newInstanceSpecial(superCtor, subClass, args != null ? args : EMPTY_ARGS);
    }

    private void hookExecutable(Executable target, BaseMethodHook callback) {
        if (target == null || callback == null) return;
        HookSlot existing = hookSlots.get(target);
        if (existing != null) {
            existing.add(callback);
            return;
        }
        HookSlot created = new HookSlot(target, callback);
        HookSlot prev = hookSlots.putIfAbsent(target, created);
        if (prev != null) {
            prev.add(callback);
            return;
        }
        Method backup = null;
        try {
            backup = bridge.hook(target, created, CALLBACK_METHOD);
            if (backup != null) {
                backup.setAccessible(true);
            }
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "LSPlant hook failed for " + target + ": " + t);
        } finally {
            created.setBackup(backup);
            if (backup == null) {
                hookSlots.remove(target, created);
            }
        }
    }

    HookSlot getSlot(Executable target) {
        return hookSlots.get(target);
    }

    @Override
    public void log(int priority, String tag, String msg) {
        try {
            Log.println(priority, tag, msg);
        } catch (Throwable ignored) {}
    }

    @Override
    public String getFrameworkBadgeLabel() {
        return formatFrameworkBadgeLabel(BuildConfig.LSPLANT_VERSION);
    }

    @Override
    public String getFrameworkSummary() {
        return formatFrameworkSummary(BuildConfig.LSPLANT_VERSION, resolveProcessAbi());
    }

    static String formatFrameworkBadgeLabel(String lsplantVersion) {
        String ver = lsplantVersion != null ? lsplantVersion.trim() : "";
        StringBuilder sb = new StringBuilder("LSPlant");
        if (!ver.isEmpty()) {
            sb.append(' ');
            if (!(ver.startsWith("v") || ver.startsWith("V"))) {
                sb.append('v');
            }
            sb.append(ver);
        }
        return sb.toString();
    }

    static String formatFrameworkSummary(String lsplantVersion, String processAbi) {
        String abi = processAbi != null ? processAbi.trim() : "";
        return formatFrameworkBadgeLabel(lsplantVersion) + " \u00b7 " + (abi.isEmpty() ? "Patched" : abi);
    }

    private static String resolveProcessAbi() {
        try {
            String[] candidates = Process.is64Bit()
                    ? Build.SUPPORTED_64_BIT_ABIS
                    : Build.SUPPORTED_32_BIT_ABIS;
            if (candidates != null && candidates.length > 0 && candidates[0] != null) {
                return candidates[0];
            }
            if (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0 && Build.SUPPORTED_ABIS[0] != null) {
                return Build.SUPPORTED_ABIS[0];
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private static Method resolveCallbackMethod() {
        try {
            Method m = HookSlot.class.getDeclaredMethod("callback", Object[].class);
            m.setAccessible(true);
            return m;
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException("HookSlot.callback(Object[]) not found", e);
        }
    }
}
