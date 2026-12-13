package com.magiii.televipnext.settings.host;

import android.content.Context;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.function.Predicate;

import dalvik.system.InMemoryDexClassLoader;

/**
 * Dynamically generates and caches a native Telegram {@code BaseFragment} subclass
 * via {@link InMemoryDexClassLoader} so TeleVip Next integrates directly into Telegram's
 * {@code ActionBarLayout} navigation stack.
 */
public final class TeleVipNextFragmentFactory {

    private static final String HOST_CLASS_NAME = "televipnext.HostFragment";
    private static final String HOST_CLASS_DESC = "Ltelevipnext/HostFragment;";

    private static volatile Class<?> cachedHostClass;
    private static volatile String cachedKey;

    private TeleVipNextFragmentFactory() {}

    public static final class Callbacks {
        public final Function<Context, View> onCreateView;
        public final IntPredicate onBackPressed;
        public final Predicate<MotionEvent> onSwipeBackEnabled;
        public final Runnable onResume;
        public final Runnable onDestroy;

        public Callbacks(
                Function<Context, View> onCreateView,
                IntPredicate onBackPressed,
                Predicate<MotionEvent> onSwipeBackEnabled,
                Runnable onResume,
                Runnable onDestroy) {
            this.onCreateView = onCreateView;
            this.onBackPressed = onBackPressed;
            this.onSwipeBackEnabled = onSwipeBackEnabled;
            this.onResume = onResume;
            this.onDestroy = onDestroy;
        }
    }

    public static Object createFragment(Callbacks callbacks) {
        if (callbacks == null) return null;
        try {
            Class<?> hostClass = getOrBuildHostClass();
            if (hostClass == null) return null;

            Constructor<?> ctor = hostClass.getDeclaredConstructor(Bundle.class);
            ctor.setAccessible(true);
            Object instance = ctor.newInstance((Bundle) null);

            ReflectHelper.setObjectField(instance, MinimalDexBuilder.FIELD_CREATE_VIEW_FN, callbacks.onCreateView);
            ReflectHelper.setObjectField(instance, MinimalDexBuilder.FIELD_ON_BACK_FN, callbacks.onBackPressed);
            ReflectHelper.setObjectField(instance, MinimalDexBuilder.FIELD_SWIPE_BACK_FN, callbacks.onSwipeBackEnabled);
            ReflectHelper.setObjectField(instance, MinimalDexBuilder.FIELD_ON_RESUME_FN, callbacks.onResume);
            ReflectHelper.setObjectField(instance, MinimalDexBuilder.FIELD_ON_DESTROY_FN, callbacks.onDestroy);
            return instance;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    public static void setFragmentView(Object fragment, View view) {
        if (fragment == null) return;
        try {
            String field = Obfuscate.getFieldName("BaseFragment", "fragmentView");
            if (ReflectHelper.findFieldIfExists(fragment.getClass(), field) == null) {
                field = "fragmentView";
            }
            ReflectHelper.setObjectField(fragment, field, view);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static void finishFragment(Object fragment) {
        if (fragment == null) return;
        try {
            String finishVoid = Obfuscate.getMethodName("BaseFragment", "finishFragment");
            if (ReflectHelper.findMethodInHierarchy(fragment.getClass(), finishVoid, false) != null) {
                ReflectHelper.callMethod(fragment, finishVoid);
                return;
            }
            String finishBool = Obfuscate.getMethodName("BaseFragment", "finishFragmentBool");
            if (ReflectHelper.findMethodInHierarchy(fragment.getClass(), finishBool, false, boolean.class) != null) {
                ReflectHelper.callMethod(fragment, finishBool, true);
                return;
            }
            ReflectHelper.callMethod(fragment, "finishFragment", true);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static synchronized Class<?> getOrBuildHostClass() {
        ClassLoader cl = Utils.classLoader;
        if (cl == null) return null;

        String baseFragName = Obfuscate.getClassName(ClassNames.BASE_FRAGMENT);
        String key = System.identityHashCode(cl) + "#" + baseFragName;
        if (cachedHostClass != null && key.equals(cachedKey)) {
            return cachedHostClass;
        }

        String actionBarName = Obfuscate.getClassName("org.telegram.ui.ActionBar.ActionBar");
        Class<?> actionBarCls = actionBarName != null ? ReflectHelper.findClassIfExists(actionBarName, cl) : null;
        String actionBarDesc = actionBarCls != null ? toDesc(actionBarName) : null;
        String createViewM = fragmentMethodExists(cl, baseFragName, "createView", View.class, Context.class);
        if (createViewM == null) {
            Logger.w("TeleVipNextFragmentFactory: BaseFragment.createView missing on " + baseFragName);
            return null;
        }
        String createAbM = actionBarCls != null
                ? fragmentMethodExists(cl, baseFragName, "createActionBar", actionBarCls, Context.class) : null;
        String onBackM = fragmentMethodExists(cl, baseFragName, "onBackPressed", boolean.class, boolean.class);
        boolean onBackZeroArg = false;
        if (onBackM == null) {
            onBackM = fragmentMethodExists(cl, baseFragName, "onBackPressed", boolean.class);
            onBackZeroArg = onBackM != null;
        }

        MinimalDexBuilder.HostFragmentSpec spec = new MinimalDexBuilder.HostFragmentSpec(
                HOST_CLASS_DESC,
                toDesc(baseFragName),
                actionBarDesc,
                createViewM,
                createAbM,
                onBackM,
                fragmentMethodExists(cl, baseFragName, "isSwipeBackEnabled", boolean.class, MotionEvent.class),
                fragmentMethodExists(cl, baseFragName, "onResume", void.class),
                fragmentMethodExists(cl, baseFragName, "onFragmentDestroy", void.class),
                fragmentMethodExists(cl, baseFragName, "isSupportEdgeToEdge", boolean.class),
                fragmentMethodExists(cl, baseFragName, "drawEdgeNavigationBar", boolean.class),
                onBackZeroArg
        );

        byte[] dexBytes = MinimalDexBuilder.buildHostFragmentDex(spec);
        InMemoryDexClassLoader dexLoader = new InMemoryDexClassLoader(ByteBuffer.wrap(dexBytes), cl);
        try {
            Class<?> cls = dexLoader.loadClass(HOST_CLASS_NAME);
            cachedHostClass = cls;
            cachedKey = key;
            return cls;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static String fragmentMethodExists(
            ClassLoader cl, String className, String key, Class<?> expectedReturnType, Class<?>... params) {
        String methodName = Obfuscate.getMethodName("BaseFragment", key);
        if (methodName == null) return null;
        Class<?> cls = ReflectHelper.findClassIfExists(className, cl);
        if (cls == null) return null;
        Method method = ReflectHelper.findMethodInHierarchy(cls, methodName, false, params);
        if (method == null) return null;
        int mod = method.getModifiers();
        if (Modifier.isFinal(mod) || Modifier.isStatic(mod) || Modifier.isPrivate(mod)) {
            return null;
        }
        if (expectedReturnType != null && method.getReturnType() != expectedReturnType) {
            return null;
        }
        return methodName;
    }

    private static String toDesc(String javaName) {
        return "L" + javaName.replace('.', '/') + ";";
    }
}
