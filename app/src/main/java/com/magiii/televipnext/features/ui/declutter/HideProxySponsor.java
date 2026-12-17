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

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

public class HideProxySponsor {

    public static boolean isEnable = false;
    private static final Set<Object> INITIAL_CLEANED_CONTROLLERS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    public static void init() {
        try {
            if (!isEnable) {
                isEnable = true;
                Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER);
                if (mcCls != null) {
                    HMethod.hookMethod(mcCls,
                            Obfuscate.getMethodName("MessagesController", "checkPromoInfoInternal"),
                            boolean.class, new BaseMethodHook() {
                                @Override
                                protected void afterMethod(MethodHookParam param) {
                                    if (!ConfigManager.hideProxySponsor.isEnable()) {
                                        return;
                                    }
                                    boolean removedPrefs = clearProxyPromoPrefs(MessagesController.getGlobalMainSettings());
                                    boolean firstForController = param.thisObject != null
                                            && INITIAL_CLEANED_CONTROLLERS.add(param.thisObject);
                                    if (removedPrefs || firstForController) {
                                        MessagesController messagesController = new MessagesController(param.thisObject);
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
