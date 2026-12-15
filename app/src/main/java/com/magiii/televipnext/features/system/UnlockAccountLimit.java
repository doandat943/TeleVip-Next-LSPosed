package com.magiii.televipnext.features.system;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Live-toggleable bypass for client-side soft multi-account tier locks up to each host
 * client's built-in compiled capacity:
 * <ul>
 *     <li>Telegram / forks: {@code UserConfig#hasPremiumOnAccounts()}</li>
 *     <li>iMe Play &amp; Web: {@code ForkPremiumHelper#anyAccountHasPremium()}</li>
 *     <li>Nagram: {@code NagramExtendedAccounts#check(boolean)}</li>
 * </ul>
 */
public final class UnlockAccountLimit {

    private static volatile boolean hasPremiumOnAccountsHookInstalled = false;
    private static volatile boolean iMeAnyAccountHookInstalled = false;
    private static volatile boolean nagramExtendedHookInstalled = false;

    private UnlockAccountLimit() {}

    public static boolean isEnabled() {
        return ConfigManager.unlockAccountLimit != null
                && ConfigManager.unlockAccountLimit.isEnable();
    }

    /**
     * Pure policy deciding whether Telegram/iMe multi-account Premium tier gates should unlock.
     * Suppressed inside {@code TelePremium.isInRealPremiumScope()} so server-truth checks stay accurate.
     */
    public static boolean shouldUnlockAccountGates(
            boolean unlockFeatureEnabled,
            boolean localPremiumEnabled,
            boolean inRealPremiumScope) {
        return !inRealPremiumScope && (unlockFeatureEnabled || localPremiumEnabled);
    }

    /**
     * Idempotently installs lightweight runtime hooks for multi-account gate checks.
     * Live UI toggles take effect immediately via {@link #isEnabled()} inside {@code beforeMethod}.
     */
    public static synchronized void init() {
        hookHasPremiumOnAccounts();
        hookIMeForkPremiumHelper();
        hookNagramExtendedAccounts();
    }

    private static void hookHasPremiumOnAccounts() {
        if (hasPremiumOnAccountsHookInstalled) return;
        try {
            Class<?> ucCls = ClassLoad.getClass(ClassNames.USER_CONFIG, Utils.classLoader, false);
            Method target = resolveBooleanMethod(
                    ucCls,
                    MappingKeys.OWNER_USER_CONFIG,
                    MappingKeys.METHOD_HAS_PREMIUM_ON_ACCOUNTS,
                    Boolean.TRUE);
            if (target == null) return;

            hasPremiumOnAccountsHookInstalled = true;
            HMethod.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (shouldUnlockAccountGates(
                            isEnabled(),
                            TelePremium.isLocalPremiumEnabled(),
                            TelePremium.isInRealPremiumScope())) {
                        param.setResult(true);
                    }
                }
            });
        } catch (Throwable t) {
            hasPremiumOnAccountsHookInstalled = false;
            Logger.e(t);
        }
    }

    private static void hookIMeForkPremiumHelper() {
        if (iMeAnyAccountHookInstalled) return;
        try {
            boolean isIMeClient = ClientManager.is(ClientManager.Client.iMe)
                    || ClientManager.is(ClientManager.Client.iMeWeb);
            Class<?> helperCls = resolveMappedClass(
                    MappingKeys.OWNER_IME_FORK_PREMIUM_HELPER,
                    isIMeClient ? "com.iMe.utils.helper.ForkPremiumHelper" : null);
            if (helperCls == null) return;

            Method target = resolveBooleanMethod(
                    helperCls,
                    MappingKeys.OWNER_IME_FORK_PREMIUM_HELPER,
                    MappingKeys.METHOD_IME_ANY_ACCOUNT_HAS_PREMIUM,
                    null);
            if (target == null) return;

            iMeAnyAccountHookInstalled = true;
            HMethod.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (shouldUnlockAccountGates(
                            isEnabled(),
                            TelePremium.isLocalPremiumEnabled(),
                            TelePremium.isInRealPremiumScope())) {
                        param.setResult(true);
                    }
                }
            });
        } catch (Throwable t) {
            iMeAnyAccountHookInstalled = false;
            Logger.e(t);
        }
    }

    private static void hookNagramExtendedAccounts() {
        if (nagramExtendedHookInstalled) return;
        try {
            Class<?> extCls = resolveMappedClass(MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS, null);
            if (extCls == null) return;

            Method target = resolveBooleanMethod(
                    extCls,
                    MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS,
                    MappingKeys.METHOD_CHECK,
                    null,
                    boolean.class);
            if (target == null) return;

            nagramExtendedHookInstalled = true;
            HMethod.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (isEnabled()) {
                        param.setResult(true);
                    }
                }
            });
        } catch (Throwable t) {
            nagramExtendedHookInstalled = false;
            Logger.e(t);
        }
    }

    static Class<?> resolveMappedClass(String ownerKey, String fallbackClassName) {
        if (ownerKey != null) {
            String mapped = Obfuscate.getClassName(ownerKey);
            if (mapped != null && !mapped.isEmpty() && !ownerKey.equals(mapped)) {
                Class<?> cls = ReflectHelper.findClassIfExists(mapped, Utils.classLoader);
                if (cls != null) return cls;
            }
        }
        if (fallbackClassName != null && !fallbackClassName.isEmpty()) {
            return ReflectHelper.findClassIfExists(fallbackClassName, Utils.classLoader);
        }
        return null;
    }

    static Method resolveBooleanMethod(
            Class<?> cls,
            String ownerKey,
            String rawMethodName,
            Boolean requireStatic,
            Class<?>... paramTypes) {
        if (cls == null || rawMethodName == null || rawMethodName.isEmpty()) return null;
        String mapped = Obfuscate.getMethodName(ownerKey, rawMethodName);
        Method target = findBooleanMethodExact(cls, mapped, requireStatic, paramTypes);
        if (target == null && !rawMethodName.equals(mapped)) {
            target = findBooleanMethodExact(cls, rawMethodName, requireStatic, paramTypes);
        }
        return target;
    }

    private static Method findBooleanMethodExact(
            Class<?> cls,
            String methodName,
            Boolean requireStatic,
            Class<?>... paramTypes) {
        if (methodName == null || methodName.isEmpty()) return null;
        Object[] sig = paramTypes != null ? paramTypes : new Object[0];
        Method m = ReflectHelper.findMethodExactIfExists(cls, methodName, sig);
        if (m == null || m.getReturnType() != boolean.class) return null;
        if (requireStatic != null && Modifier.isStatic(m.getModifiers()) != requireStatic) {
            return null;
        }
        return m;
    }
}
