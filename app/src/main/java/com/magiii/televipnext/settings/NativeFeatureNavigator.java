package com.magiii.televipnext.settings;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.clients.Nagram;
import com.magiii.televipnext.core.config.NativeConfigBinding;
import com.magiii.televipnext.core.config.NativeConfigController;
import com.magiii.televipnext.core.config.NativeFeatureTarget;
import com.magiii.televipnext.core.config.NativeFeatureTarget.LaunchMode;
import com.magiii.televipnext.core.config.NativeFeatureTarget.NativeScrollMode;
import com.magiii.televipnext.core.config.NativeMappingKeys;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import com.magiii.televipnext.core.utils.MainThread;
/**
 * Navigates from TeleVip Next settings directly into a client's native settings screen,
 * then scrolls to and highlights the exact target row using client-native helpers
 * with a universal 3-tier fallback.
 */
public final class NativeFeatureNavigator {

    private static final String BASE_FRAGMENT_CLASS = "org.telegram.ui.ActionBar.BaseFragment";
    private static final String RECYCLER_VIEW_CLASS = "androidx.recyclerview.widget.RecyclerView";
    private static final String NULLGRAM_EXPERIMENT_CLASS = "top.qwq2333.nullgram.activity.ExperimentSettingActivity";
    private static final NativeFeatureTarget NULLGRAM_HIDDEN_SETTINGS_TARGET =
            NativeFeatureTarget.fragment(NULLGRAM_EXPERIMENT_CLASS)
                    .nativeConfig(NativeConfigBinding.sharedPrefsBool("globalConfig", "showHiddenSettings", false)
                            .withStaticCache(NativeMappingKeys.NULLGRAM_SHOW_HIDDEN_SETTINGS))
                    .build();

    private static final long[] POLL_DELAYS_MS = {40L, 90L, 150L, 230L, 340L, 480L, 680L, 950L};

    private NativeFeatureNavigator() {}

    public static void navigate(Activity activity, NativeFeatureTarget target, String clientName) {
        if (target == null || !target.isJumpable()) return;
        Activity act = activity != null ? activity : Utils.getCurrentActivity();
        if (act == null) return;

        Runnable task = () -> navigateInternal(act, target, clientName, 0);
        MainThread.runOrPost(task);
    }

    public static boolean openChat(Activity activity, long dialogId) {
        if (activity == null || activity.isFinishing() || dialogId == 0L) return false;
        try {
            Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            if (chatCls == null) return false;
            Constructor<?> ctor = chatCls.getDeclaredConstructor(Bundle.class);
            ctor.setAccessible(true);
            Bundle args = new Bundle();
            if (dialogId > 0L) {
                if ((dialogId & 0x4000000000000000L) != 0L) {
                    args.putInt("enc_id", (int) (dialogId & 0xFFFFFFFFL));
                } else {
                    args.putLong("user_id", dialogId);
                }
            } else {
                args.putLong("chat_id", -dialogId);
            }
            Object fragment = ctor.newInstance(args);
            return presentFragment(activity, fragment, false, false);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static void navigateInternal(
            Activity activity, NativeFeatureTarget target, String clientName, int depth) {
        navigateInternal(activity, target, clientName, depth, false, true);
    }

    private static void navigateInternal(
            Activity activity,
            NativeFeatureTarget target,
            String clientName,
            int depth,
            boolean replaceCurrent,
            boolean allowNagramHiddenPrompt) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (target == null || !target.isJumpable()) {
            showFailureToast(activity, target, clientName);
            return;
        }

        try {
            if (target.launchMode == LaunchMode.EXTERA_REGISTRY) {
                if (tryExteraRegistryLaunch(target)) {
                    return;
                }
                handleFailure(activity, target, clientName, depth);
                return;
            }

            if (target.launchMode == LaunchMode.ENTINY_REGISTRY) {
                if (tryEntinyRegistryLaunch(activity, target)) {
                    return;
                }
                handleFailure(activity, target, clientName, depth);
                return;
            }

            if (allowNagramHiddenPrompt
                    && ClientManager.is(ClientManager.Client.Nullgram)
                    && NULLGRAM_EXPERIMENT_CLASS.equals(target.targetClassName)
                    && Boolean.FALSE.equals(NativeConfigController.getNativeEnabled(activity, NULLGRAM_HIDDEN_SETTINGS_TARGET))) {
                showNullgramHiddenSettingsDialog(activity, target, clientName);
                return;
            }

            Object fragment = instantiateFragment(target);
            if (fragment == null) {
                handleFailure(activity, target, clientName, depth);
                return;
            }

            boolean preScrollApplied = false;
            if (target.nativeScrollMode == NativeScrollMode.MOMO_SET_SCROLL_TO
                    && target.nativeScrollKey != null) {
                preScrollApplied = tryMomoSetScrollTo(fragment, target.nativeScrollKey);
            }

            long navStartMs = SystemClock.uptimeMillis();
            if (!presentFragment(activity, fragment, replaceCurrent, replaceCurrent)) {
                handleFailure(activity, target, clientName, depth);
                return;
            }

            if (!preScrollApplied) {
                schedulePostNavigation(activity, fragment, target, clientName, navStartMs, allowNagramHiddenPrompt);
            }
        } catch (Throwable t) {
            Logger.e(t);
            handleFailure(activity, target, clientName, depth);
        }
    }

    private static void handleFailure(
            Activity activity, NativeFeatureTarget target, String clientName, int depth) {
        if (target != null && target.fallbackTarget != null && depth < 1) {
            navigateInternal(activity, target.fallbackTarget, clientName, depth + 1);
            return;
        }
        showFailureToast(activity, target, clientName);
    }

    private static void showFailureToast(
            Activity activity, NativeFeatureTarget target, String clientName) {
        try {
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
            String safeClient = (clientName != null && !clientName.isEmpty()) ? clientName : "Telegram";
            String hint = (target != null && target.sectionHint != null && !target.sectionHint.isEmpty())
                    ? target.sectionHint : safeClient;
            String message = Translator.get(Keys.NativeOpenFailed, safeClient, hint);
            Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {}
    }

    // =========================================================================
    // Launch Mode Implementations
    // =========================================================================

    private static boolean tryExteraRegistryLaunch(NativeFeatureTarget target) {
        try {
            if (target.nativeScrollKey == null || target.nativeScrollKey.isEmpty()) return false;
            Class<?> registryCls = resolveClass(target.targetClassName, target.fallbackClassNames);
            if (registryCls == null) return false;
            Object instance = null;
            Method getInstance = ReflectHelper.findMethodInHierarchy(registryCls, "getInstance", true);
            if (getInstance != null) {
                instance = getInstance.invoke(null);
            }
            if (instance == null) {
                Field f = ReflectHelper.findFieldIfExists(registryCls, "INSTANCE");
                if (f != null && Modifier.isStatic(f.getModifiers())) {
                    instance = f.get(null);
                }
            }
            if (instance == null) return false;
            Method handleLink = ReflectHelper.findMethodInHierarchy(
                    instance.getClass(), "handleLink", false, String.class, String.class);
            if (handleLink == null) return false;
            Object res = handleLink.invoke(instance, target.nativeScrollKey, null);
            Class<?> rt = handleLink.getReturnType();
            if (rt == boolean.class || rt == Boolean.class) {
                return Boolean.TRUE.equals(res);
            }
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static boolean tryEntinyRegistryLaunch(Activity activity, NativeFeatureTarget target) {
        try {
            if (activity == null || target.nativeScrollKey == null || target.nativeScrollKey.isEmpty()) {
                return false;
            }
            Class<?> registryCls = resolveClass(target.targetClassName, target.fallbackClassNames);
            Class<?> launchActCls = ClassLoad.getClass(ClassNames.LAUNCH_ACTIVITY, Utils.classLoader, false);
            if (registryCls == null || launchActCls == null || !launchActCls.isInstance(activity)) {
                return false;
            }
            Method handle = ReflectHelper.findMethodInHierarchy(
                    registryCls, "tryHandleDeepLink", true, launchActCls, Intent.class);
            if (handle == null) return false;
            Intent intent = new Intent(
                    Intent.ACTION_VIEW, Uri.parse("tg://entinySettings/" + target.nativeScrollKey));
            Object res = handle.invoke(null, activity, intent);
            return Boolean.TRUE.equals(res);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static Object instantiateFragment(NativeFeatureTarget target) {
        try {
            Object fragment = null;
            if (target.launchMode == LaunchMode.FRAGMENT) {
                Class<?> fragCls = resolveClass(target.targetClassName, target.fallbackClassNames);
                if (fragCls != null) {
                    fragment = invokeNoArgConstructor(fragCls);
                }
            }

            if (fragment == null) return null;
            Class<?> baseFragCls = resolveBaseFragmentClass();
            if (baseFragCls != null && !baseFragCls.isInstance(fragment)) {
                return null;
            }
            return fragment;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static boolean tryMomoSetScrollTo(Object fragment, String key) {
        try {
            Method m = ReflectHelper.findMethodInHierarchy(
                    fragment.getClass(), "setScrollTo", false, String.class, int.class, boolean.class);
            if (m != null) {
                m.invoke(fragment, key, 0, true);
                return true;
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        return false;
    }

    // =========================================================================
    // Presenting on LaunchActivity
    // =========================================================================

    static boolean evaluatePresentResult(Object invokeResult, boolean attachedAfterInvoke) {
        if (attachedAfterInvoke) return true;
        return !(invokeResult instanceof Boolean) || (Boolean) invokeResult;
    }

    static boolean isFragmentAttachedOrCreated(Object fragment) {
        if (fragment == null) return false;
        try {
            String fvField = Obfuscate.getFieldName("BaseFragment", "fragmentView");
            Field f = ReflectHelper.findFieldIfExists(fragment.getClass(), fvField);
            if (f == null && !"fragmentView".equals(fvField)) {
                f = ReflectHelper.findFieldIfExists(fragment.getClass(), "fragmentView");
            }
            if (f != null) {
                f.setAccessible(true);
                if (f.get(fragment) != null) return true;
            }
        } catch (Throwable ignored) {}
        try {
            String getFv = Obfuscate.getMethodName("BaseFragment", "getFragmentView");
            Method m = ReflectHelper.findMethodInHierarchy(fragment.getClass(), getFv, false);
            if (m == null && !"getFragmentView".equals(getFv)) {
                m = ReflectHelper.findMethodInHierarchy(fragment.getClass(), "getFragmentView", false);
            }
            if (m != null && m.invoke(fragment) != null) return true;
        } catch (Throwable ignored) {}
        try {
            Field pl = ReflectHelper.findFieldIfExists(fragment.getClass(), "parentLayout");
            if (pl != null) {
                pl.setAccessible(true);
                if (pl.get(fragment) != null) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static Method findUniqueThreeArgPresentMethod(Class<?> targetCls, Class<?> baseFragCls) {
        if (targetCls == null || baseFragCls == null) return null;
        Method unique = null;
        int hits = 0;
        for (Class<?> cur = targetCls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Method m : cur.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != boolean.class) {
                    continue;
                }
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 3
                        && p[0] == baseFragCls
                        && p[1] == boolean.class
                        && p[2] == boolean.class) {
                    unique = m;
                    hits++;
                }
            }
            if (hits > 0) break;
        }
        if (hits == 1 && unique != null) {
            unique.setAccessible(true);
            return unique;
        }
        return null;
    }

    public static boolean presentFragment(
            Activity activity, Object fragment, boolean removeLast, boolean forceWithoutAnimation) {
        Class<?> baseFragCls = resolveBaseFragmentClass();
        Class<?> actCls = activity.getClass();

        // Primary: mapped LaunchActivity#presentFragment3(BaseFragment, boolean, boolean) -> boolean
        try {
            String mapped = Obfuscate.getMethodName("LaunchActivity", "presentFragment3");
            if (mapped != null && baseFragCls != null) {
                Method m = ReflectHelper.findMethodInHierarchy(
                        actCls, mapped, false, baseFragCls, boolean.class, boolean.class);
                if (m != null) {
                    Object res = m.invoke(activity, fragment, removeLast, forceWithoutAnimation);
                    if (evaluatePresentResult(res, isFragmentAttachedOrCreated(fragment))) {
                        return true;
                    }
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }

        // Fallback 1: unique non-static (BaseFragment, boolean, boolean) -> boolean on LaunchActivity
        if (baseFragCls != null) {
            try {
                Method unique = findUniqueThreeArgPresentMethod(actCls, baseFragCls);
                if (unique != null) {
                    Object res = unique.invoke(activity, fragment, removeLast, forceWithoutAnimation);
                    if (evaluatePresentResult(res, isFragmentAttachedOrCreated(fragment))) {
                        return true;
                    }
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }

        // Fallback 2: method named "presentFragment" taking (BaseFragment, boolean, boolean) or (BaseFragment)
        if (baseFragCls != null) {
            try {
                Method m3 = ReflectHelper.findMethodInHierarchy(
                        actCls, "presentFragment", false, baseFragCls, boolean.class, boolean.class);
                if (m3 != null) {
                    Object res = m3.invoke(activity, fragment, removeLast, forceWithoutAnimation);
                    if (evaluatePresentResult(res, isFragmentAttachedOrCreated(fragment))) {
                        return true;
                    }
                }
                Method m1 = ReflectHelper.findMethodInHierarchy(actCls, "presentFragment", false, baseFragCls);
                if (m1 != null) {
                    Object res = m1.invoke(activity, fragment);
                    if (evaluatePresentResult(res, isFragmentAttachedOrCreated(fragment))) {
                        return true;
                    }
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }

        // Fallback 3: actionBarLayout / INavigationLayout field -> presentFragment
        if (baseFragCls != null) {
            try {
                for (Class<?> cur = actCls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
                    for (Field f : cur.getDeclaredFields()) {
                        if (Modifier.isStatic(f.getModifiers())) continue;
                        String typeName = f.getType().getName();
                        if (!typeName.contains("NavigationLayout") && !typeName.contains("ActionBarLayout")) {
                            continue;
                        }
                        f.setAccessible(true);
                        Object nav = f.get(activity);
                        if (nav == null) continue;
                        Method pm3 = ReflectHelper.findMethodInHierarchy(
                                nav.getClass(), "presentFragment", false,
                                baseFragCls, boolean.class, boolean.class);
                        if (pm3 == null) {
                            pm3 = findUniqueThreeArgPresentMethod(nav.getClass(), baseFragCls);
                        }
                        if (pm3 != null) {
                            Object res = pm3.invoke(nav, fragment, removeLast, forceWithoutAnimation);
                            if (evaluatePresentResult(res, isFragmentAttachedOrCreated(fragment))) {
                                return true;
                            }
                        }
                        Method pm = ReflectHelper.findMethodInHierarchy(nav.getClass(), "presentFragment", false, baseFragCls);
                        if (pm != null) {
                            Object res = pm.invoke(nav, fragment);
                            if (evaluatePresentResult(res, isFragmentAttachedOrCreated(fragment))) {
                                return true;
                            }
                        }
                    }
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }

        return false;
    }

    // =========================================================================
    // Post-Navigation Native Scroll & 3-Tier Universal Locator
    // =========================================================================

    private static void schedulePostNavigation(
            Activity activity,
            Object fragment,
            NativeFeatureTarget target,
            String clientName,
            long navStartMs,
            boolean allowNagramHiddenPrompt) {
        boolean hasNativePostScroll = target.nativeScrollKey != null && !target.nativeScrollKey.isEmpty()
                && (target.nativeScrollMode == NativeScrollMode.CHERRYGRAM_SLUG
                || target.nativeScrollMode == NativeScrollMode.NEKO_SCROLL_TO_ROW
                || target.nativeScrollMode == NativeScrollMode.NEKOGRAM_SCROLL_TO_ROW);
        boolean hasUniversalHints = target.rowStringResKeys.length > 0
                || target.rowFallbackTexts.length > 0
                || target.rowFieldNames.length > 0;
        if (!hasNativePostScroll && !hasUniversalHints) return;

        pollForLayout(activity, fragment, target, clientName, navStartMs, allowNagramHiddenPrompt, 0);
    }

    private static void pollForLayout(
            Activity activity,
            Object fragment,
            NativeFeatureTarget target,
            String clientName,
            long navStartMs,
            boolean allowNagramHiddenPrompt,
            int attempt) {
        if (attempt >= POLL_DELAYS_MS.length) return;
        long delay = attempt == 0
                ? POLL_DELAYS_MS[0]
                : (POLL_DELAYS_MS[attempt] - POLL_DELAYS_MS[attempt - 1]);

        MainThread.postDelayed(() -> {
            try {
                if (activity.isFinishing() || activity.isDestroyed()) return;

                View fragRoot = NativeFeatureRowLocator.getFragmentView(fragment);
                if (fragRoot == null || !fragRoot.isAttachedToWindow() || fragRoot.getHeight() <= 0) {
                    pollForLayout(activity, fragment, target, clientName, navStartMs, allowNagramHiddenPrompt, attempt + 1);
                    return;
                }

                ViewGroup scrollable = NativeFeatureRowLocator.findPrimaryScrollable(fragRoot);
                boolean listReady = scrollable != null
                        && scrollable.isAttachedToWindow()
                        && scrollable.getHeight() > 0
                        && scrollable.getChildCount() > 0;

                if (!listReady) {
                    if (attempt + 1 < POLL_DELAYS_MS.length) {
                        pollForLayout(activity, fragment, target, clientName, navStartMs, allowNagramHiddenPrompt, attempt + 1);
                        return;
                    }
                    // Final attempt: still try native post-scroll if the fragment root is attached
                    tryNativePostScroll(activity, fragment, scrollable, target, clientName, navStartMs, allowNagramHiddenPrompt);
                    return;
                }

                if (tryNativePostScroll(activity, fragment, scrollable, target, clientName, navStartMs, allowNagramHiddenPrompt)) {
                    return;
                }

                NativeFeatureRowLocator.runUniversalRowLocator(activity, fragment, scrollable, target, navStartMs);
            } catch (Throwable t) {
                Logger.e(t);
            }
        }, Math.max(16L, delay));
    }

    private static boolean tryNativePostScroll(
            Activity activity,
            Object fragment,
            ViewGroup scrollable,
            NativeFeatureTarget target,
            String clientName,
            long navStartMs,
            boolean allowNagramHiddenPrompt) {
        if (target.nativeScrollKey == null || target.nativeScrollKey.isEmpty()) return false;

        Runnable universalFallback = () -> {
            try {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                View root = NativeFeatureRowLocator.getFragmentView(fragment);
                ViewGroup sc = root != null ? NativeFeatureRowLocator.findPrimaryScrollable(root) : scrollable;
                if (sc != null) {
                    NativeFeatureRowLocator.runUniversalRowLocator(activity, fragment, sc, target, navStartMs);
                }
            } catch (Throwable ignored) {}
        };
        Runnable fallbackRunner = () -> MainThread.post(universalFallback);

        try {
            if (target.nativeScrollMode == NativeScrollMode.CHERRYGRAM_SLUG) {
                if (invokeScrollToRowWithRunnable(fragment, "scrollToRow", target.nativeScrollKey, fallbackRunner)) {
                    return true;
                }
            } else if (target.nativeScrollMode == NativeScrollMode.NEKO_SCROLL_TO_ROW) {
                Runnable nekoNotFound = () -> MainThread.post(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (allowNagramHiddenPrompt
                            && ClientManager.is(ClientManager.Client.Nagram)
                            && !Nagram.isHiddenFeatureEnabled(activity)) {
                        showNagramHiddenFeatureDialog(activity, target, clientName);
                        return;
                    }
                    universalFallback.run();
                });
                String mapped = Obfuscate.getMethodName("BaseNekoXSettingsActivity", "scrollToRow");
                if (invokeScrollToRowWithRunnable(fragment, mapped, target.nativeScrollKey, nekoNotFound)) {
                    return true;
                }
                if (!"scrollToRow".equals(mapped)
                        && invokeScrollToRowWithRunnable(fragment, "scrollToRow", target.nativeScrollKey, nekoNotFound)) {
                    return true;
                }
            } else if (target.nativeScrollMode == NativeScrollMode.NEKOGRAM_SCROLL_TO_ROW) {
                String mapped = Obfuscate.getMethodName("BaseNekoSettingsActivity", "scrollToRow");
                if (invokeScrollToRowWithRunnable(fragment, mapped, target.nativeScrollKey, fallbackRunner)) {
                    return true;
                }
                if (!"scrollToRow".equals(mapped)
                        && invokeScrollToRowWithRunnable(fragment, "scrollToRow", target.nativeScrollKey, fallbackRunner)) {
                    return true;
                }
                Method m = findStringPlusOneArgMethod(fragment.getClass(), mapped);
                if (m == null && !"scrollToRow".equals(mapped)) {
                    m = findStringPlusOneArgMethod(fragment.getClass(), "scrollToRow");
                }
                if (m != null) {
                    m.invoke(fragment, target.nativeScrollKey, null);
                    return true;
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        return false;
    }

    private static void showNagramHiddenFeatureDialog(
            Activity activity, NativeFeatureTarget target, String clientName) {
        new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.NagramHiddenFeatureTitle))
                .setMessage(Translator.get(Keys.NagramHiddenFeatureMessage))
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .setPositiveButton(Translator.get(Keys.NagramHiddenFeatureEnableAndOpen), () -> {
                    if (Nagram.enableHiddenFeatures()) {
                        navigateInternal(activity, target, clientName, 0, true, false);
                    } else {
                        showFailureToast(activity, target, clientName);
                    }
                })
                .show();
    }

    private static void showNullgramHiddenSettingsDialog(
            Activity activity, NativeFeatureTarget target, String clientName) {
        String label = (clientName != null && !clientName.isEmpty()) ? clientName : "Nullgram";
        String title = Translator.get(Keys.NagramHiddenFeatureTitle).replace("Nagram", label);
        String msg = Translator.get(Keys.NagramHiddenFeatureMessage).replace("Nagram", label);
        new UiDialog.Builder(activity)
                .setTitle(title)
                .setMessage(msg)
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .setPositiveButton(Translator.get(Keys.NagramHiddenFeatureEnableAndOpen), () -> {
                    if (NativeConfigController.setNativeEnabled(activity, NULLGRAM_HIDDEN_SETTINGS_TARGET, true)) {
                        navigateInternal(activity, target, clientName, 0, false, false);
                    } else {
                        showFailureToast(activity, target, clientName);
                    }
                })
                .show();
    }

    private static boolean invokeScrollToRowWithRunnable(
            Object fragment, String methodName, String key, Runnable onNotFound) throws Throwable {
        if (fragment == null || methodName == null || methodName.isEmpty()) return false;
        Class<?> cls = fragment.getClass();
        Method m = ReflectHelper.findMethodInHierarchy(cls, methodName, false, String.class, Runnable.class);
        if (m != null) {
            m.invoke(fragment, key, onNotFound);
            return true;
        }
        // R8 may reorder parameters to (Runnable, String) (e.g. Nagram 13.2.2 BaseNekoXSettingsActivity#g0)
        Method swapped = ReflectHelper.findMethodInHierarchy(cls, methodName, false, Runnable.class, String.class);
        if (swapped != null) {
            swapped.invoke(fragment, onNotFound, key);
            return true;
        }
        return false;
    }

    private static Method findStringPlusOneArgMethod(Class<?> cls, String name) {
        if (cls == null || name == null) return null;
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Method m : cur.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers())) continue;
                if (!name.equals(m.getName())) continue;
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 2 && p[0] == String.class && !p[1].isPrimitive()) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }

    // =========================================================================
    // Reflection Utilities
    // =========================================================================

    private static Class<?> resolveBaseFragmentClass() {
        return ClassLoad.getClass(BASE_FRAGMENT_CLASS, Utils.classLoader, false);
    }

    static Class<?> resolveRecyclerViewClass() {
        return ClassLoad.getClass(RECYCLER_VIEW_CLASS, Utils.classLoader, false);
    }

    static Class<?> resolveClass(String primary, String[] fallbacks) {
        Class<?> cls = resolveSingleClass(primary);
        if (cls != null) return cls;
        if (fallbacks != null) {
            for (String fb : fallbacks) {
                cls = resolveSingleClass(fb);
                if (cls != null) return cls;
            }
        }
        return null;
    }

    private static Class<?> resolveSingleClass(String name) {
        if (name == null || name.isEmpty()) return null;
        Class<?> cls = ClassLoad.getClass(name, Utils.classLoader, false);
        if (cls != null) return cls;
        return ReflectHelper.findClassIfExists(name, Utils.classLoader);
    }

    private static Object invokeNoArgConstructor(Class<?> cls) {
        try {
            Constructor<?> zeroArg = cls.getDeclaredConstructor();
            zeroArg.setAccessible(true);
            return zeroArg.newInstance();
        } catch (Throwable ignored) {}

        // Fallback for settings fragments requiring boolean feature flags (e.g. Nullgram ExperimentSettingActivity(boolean, boolean))
        try {
            Constructor<?> twoBool = cls.getDeclaredConstructor(boolean.class, boolean.class);
            twoBool.setAccessible(true);
            return twoBool.newInstance(false, false);
        } catch (Throwable ignored) {}

        // Fallback for fragments requiring a single int type arg (e.g. ThemeActivity(0))
        try {
            Constructor<?> oneInt = cls.getDeclaredConstructor(int.class);
            oneInt.setAccessible(true);
            return oneInt.newInstance(0);
        } catch (Throwable ignored) {}

        try {
            return ReflectHelper.newInstance(cls);
        } catch (Throwable directError) {
            if (directError instanceof NoSuchMethodError || cls.getDeclaredConstructors().length == 0) {
                Object viaSuper = instantiateViaSuperConstructor(cls, new Object[0]);
                if (viaSuper != null) {
                    return viaSuper;
                }
            }
            Logger.e(directError);
            return null;
        }
    }

    private static Object instantiateViaSuperConstructor(Class<?> cls, Object[] safeArgs) {
        for (Class<?> sup = cls.getSuperclass(); sup != null && sup != Object.class; sup = sup.getSuperclass()) {
            Constructor<?> superCtor = ReflectHelper.findConstructorBestMatchIfExists(sup, safeArgs);
            if (superCtor == null) continue;
            try {
                Object instance = XposedCompat.newInstanceSpecial(superCtor, cls, safeArgs);
                if (instance != null) {
                    return instance;
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
        return null;
    }
}
