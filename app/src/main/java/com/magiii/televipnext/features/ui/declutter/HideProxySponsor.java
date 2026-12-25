package com.magiii.televipnext.features.ui.declutter;

import android.content.SharedPreferences;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

public class HideProxySponsor {

    public static boolean isEnable = false;
    private static final Set<Object> INITIAL_CLEANED_CONTROLLERS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    static Method resolveCheckPromoHookMethod(Class<?> mcCls, String mappedName) {
        if (mcCls == null) return null;
        String[] primary = (mappedName != null && !mappedName.isEmpty()
                && !"checkPromoInfoInternal".equals(mappedName))
                ? new String[]{mappedName, "checkPromoInfoInternal"}
                : new String[]{"checkPromoInfoInternal"};

        for (String name : primary) {
            Method m = ReflectHelper.findMethodExactIfExists(mcCls, name, boolean.class);
            if (m != null && !Modifier.isStatic(m.getModifiers())) {
                return m;
            }
        }
        for (String name : primary) {
            Method m = ReflectHelper.findMethodExactIfExists(mcCls, name, mcCls, boolean.class);
            if (m != null && Modifier.isStatic(m.getModifiers())) {
                return m;
            }
        }
        String[] zeroArg = (mappedName != null && !mappedName.isEmpty()
                && !"checkPromoInfoInternal".equals(mappedName)
                && !"checkPromoInfo".equals(mappedName))
                ? new String[]{mappedName, "checkPromoInfoInternal", "checkPromoInfo"}
                : new String[]{"checkPromoInfoInternal", "checkPromoInfo"};
        for (String name : zeroArg) {
            Method m = ReflectHelper.findMethodExactIfExists(mcCls, name);
            if (m != null && !Modifier.isStatic(m.getModifiers())) {
                return m;
            }
        }
        return null;
    }

    public static void init() {
        try {
            if (!isEnable) {
                isEnable = true;
                Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER);
                if (mcCls != null) {
                    String mapped = Obfuscate.getMethodName("MessagesController", "checkPromoInfoInternal");
                    Method hookTarget = resolveCheckPromoHookMethod(mcCls, mapped);
                    if (hookTarget == null) {
                        Logger.w("HideProxySponsor: checkPromoInfoInternal not found on " + mcCls.getName());
                        if (ConfigManager.hideProxySponsor != null && ConfigManager.hideProxySponsor.isEnable()) {
                            clearProxyPromoPrefs(MessagesController.getGlobalMainSettings());
                        }
                        return;
                    }
                    HMethod.hookMethod(hookTarget, new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            if (!ConfigManager.hideProxySponsor.isEnable()) {
                                return;
                            }
                            boolean removedPrefs = clearProxyPromoPrefs(MessagesController.getGlobalMainSettings());
                            Object ctrl = param.thisObject != null
                                    ? param.thisObject
                                    : (param.args != null && param.args.length > 0 && mcCls.isInstance(param.args[0])
                                            ? param.args[0] : null);
                            if (ctrl == null) {
                                return;
                            }
                            boolean firstForController = INITIAL_CLEANED_CONTROLLERS.add(ctrl);
                            if (removedPrefs || firstForController) {
                                MessagesController messagesController = new MessagesController(ctrl);
                                MainThread.post(messagesController::removePromoDialog);
                            }
                        }
                    });
                }
            }
        } catch (Throwable e) {
            Logger.e(e);
        }
    }

    public static void removePromoDialog() {
        clearProxyPromoPrefs(MessagesController.getGlobalMainSettings());
    }

    /**
     * Removes only proxy sponsor keys when present. Never removes {@code nextPromoInfoCheckTime}:
     * clearing the check timestamp resets Telegram's promo-check throttle to 0 on every update,
     * causing an infinite {@code TL_help_getPromoData} and {@code SharedPreferences} commit storm.
     */
    static boolean clearProxyPromoPrefs(SharedPreferences prefs) {
        if (prefs == null) return false;
        boolean hasDialog = prefs.contains("proxy_dialog");
        boolean hasAddress = prefs.contains("proxyDialogAddress");
        if (!hasDialog && !hasAddress) {
            return false;
        }
        SharedPreferences.Editor editor = prefs.edit();
        if (hasDialog) editor.remove("proxy_dialog");
        if (hasAddress) editor.remove("proxyDialogAddress");
        editor.apply();
        return true;
    }

}
