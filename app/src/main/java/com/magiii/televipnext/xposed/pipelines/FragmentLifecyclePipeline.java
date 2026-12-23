package com.magiii.televipnext.xposed.pipelines;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Single lazy Xposed hook hub for {@code BaseFragment} lifecycle methods
 * ({@code onResume}, {@code onPause}, {@code onFragmentDestroy}), replacing duplicate
 * lifecycle hooks across trackers and feature modules.
 */
public final class FragmentLifecyclePipeline {

    @FunctionalInterface
    public interface Listener {
        void onEvent(Object fragment);
    }

    private static final CopyOnWriteArrayList<Listener> RESUME_BEFORE = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Listener> RESUME_AFTER = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Listener> PAUSE_AFTER = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Listener> DESTROY_BEFORE = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Listener> DESTROY_AFTER = new CopyOnWriteArrayList<>();

    private static volatile boolean resumeHookInstalled = false;
    private static volatile boolean pauseHookInstalled = false;
    private static volatile boolean destroyHookInstalled = false;

    private FragmentLifecyclePipeline() {}

    public static void registerOnResumeBefore(Listener listener) {
        if (listener == null) return;
        RESUME_BEFORE.addIfAbsent(listener);
        ensureResumeHook();
    }

    public static void registerOnResumeAfter(Listener listener) {
        if (listener == null) return;
        RESUME_AFTER.addIfAbsent(listener);
        ensureResumeHook();
    }

    public static void registerOnPauseAfter(Listener listener) {
        if (listener == null) return;
        PAUSE_AFTER.addIfAbsent(listener);
        ensurePauseHook();
    }

    public static void registerOnDestroyBefore(Listener listener) {
        if (listener == null) return;
        DESTROY_BEFORE.addIfAbsent(listener);
        ensureDestroyHook();
    }

    public static void registerOnDestroyAfter(Listener listener) {
        if (listener == null) return;
        DESTROY_AFTER.addIfAbsent(listener);
        ensureDestroyHook();
    }

    public static void resetForTest() {
        RESUME_BEFORE.clear();
        RESUME_AFTER.clear();
        PAUSE_AFTER.clear();
        DESTROY_BEFORE.clear();
        DESTROY_AFTER.clear();
    }

    private static void dispatch(CopyOnWriteArrayList<Listener> listeners, Object fragment) {
        if (fragment == null || listeners.isEmpty()) return;
        for (Listener l : listeners) {
            try {
                l.onEvent(fragment);
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    private static Method resolveBaseMethod(String key, String fallback) {
        Class<?> bfCls = ClassLoad.getClass(ClassNames.BASE_FRAGMENT, Utils.classLoader, false);
        if (bfCls == null) return null;
        String mapped = Obfuscate.getMethodName(MappingKeys.OWNER_BASE_FRAGMENT, key);
        Method m = ReflectHelper.findMethodInHierarchy(bfCls, mapped);
        if (m == null && !fallback.equals(mapped)) {
            m = ReflectHelper.findMethodInHierarchy(bfCls, fallback);
        }
        return m;
    }

    private static synchronized void ensureResumeHook() {
        if (resumeHookInstalled) return;
        Method m = resolveBaseMethod(MappingKeys.METHOD_ON_RESUME, "onResume");
        if (m == null) return;
        resumeHookInstalled = true;
        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                dispatch(RESUME_BEFORE, param.thisObject);
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                dispatch(RESUME_AFTER, param.thisObject);
            }
        });
    }

    private static synchronized void ensurePauseHook() {
        if (pauseHookInstalled) return;
        Method m = resolveBaseMethod("onPause", "onPause");
        if (m == null) return;
        pauseHookInstalled = true;
        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                dispatch(PAUSE_AFTER, param.thisObject);
            }
        });
    }

    private static synchronized void ensureDestroyHook() {
        if (destroyHookInstalled) return;
        Method m = resolveBaseMethod("onFragmentDestroy", "onFragmentDestroy");
        if (m == null) return;
        destroyHookInstalled = true;
        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                dispatch(DESTROY_BEFORE, param.thisObject);
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                dispatch(DESTROY_AFTER, param.thisObject);
            }
        });
    }
}
