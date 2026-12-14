package com.magiii.televipnext.features.ui.chatlist;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.features.system.TelePremium;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;

/**
 * Controls Telegram 13.4+ optional bottom-bar tab gates ({@code newsFeedAllowed} and
 * {@code callsTabShown}) and isolates {@code newsFeedAllowed} from {@code LocalPremiumStatus}
 * when Slot 2 is set to Auto.
 */
public class EnableNewsFeed {

    private static final String KEY_NEWS_FEED_AVAILABLE = "isNewsFeedAvailable";
    private static final String KEY_CALLS_TAB_SHOWN = "callsTabShown";

    private static volatile boolean loaded = false;

    public static boolean isSupported() {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        return mcCls != null && findGateMethod(mcCls, KEY_NEWS_FEED_AVAILABLE) != null;
    }

    public static boolean isCallsTabSupported() {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        return mcCls != null && findGateMethod(mcCls, KEY_CALLS_TAB_SHOWN) != null;
    }

    public static void init() {
        try {
            if (loaded) return;
            loaded = true;

            Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
            if (mcCls == null) {
                loaded = false;
                return;
            }

            Method newsAvailMethod = findGateMethod(mcCls, KEY_NEWS_FEED_AVAILABLE);
            if (newsAvailMethod != null) {
                HMethod.hookMethod(newsAvailMethod, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        int mode = BottomBarTabsConfig.getSlot2Mode();
                        if (mode == BottomBarTabsConfig.SLOT2_NEWS) {
                            param.setResult(true);
                            return;
                        }
                        if (mode == BottomBarTabsConfig.SLOT2_CONTACTS
                                || mode == BottomBarTabsConfig.SLOT2_HIDE) {
                            param.setResult(false);
                            return;
                        }
                        TelePremium.enterRealPremiumScope();
                        param.setObjectExtra("tv_enf_scope", Boolean.TRUE);
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (Boolean.TRUE.equals(param.getObjectExtra("tv_enf_scope"))) {
                            TelePremium.exitRealPremiumScope();
                        }
                    }
                });
            }

            Method callsShownMethod = findGateMethod(mcCls, KEY_CALLS_TAB_SHOWN);
            if (callsShownMethod != null) {
                HMethod.hookMethod(callsShownMethod, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        int mode = BottomBarTabsConfig.getSlot3Mode();
                        if (mode == BottomBarTabsConfig.SLOT3_CALLS) {
                            param.setResult(true);
                        } else if (mode == BottomBarTabsConfig.SLOT3_SETTINGS
                                || mode == BottomBarTabsConfig.SLOT3_HIDE) {
                            param.setResult(false);
                        }
                    }
                });
            }
        } catch (Throwable t) {
            loaded = false;
            Logger.e(t);
        }
    }

    private static Method findGateMethod(Class<?> mcCls, String methodKey) {
        String mapped = Obfuscate.getMethodName("MessagesController", methodKey);
        return findGateMethodInClass(mcCls, mapped, methodKey);
    }

    static Method findGateMethodInClass(Class<?> mcCls, String mappedName, String methodKey) {
        if (mcCls == null) return null;
        Method m = findBoolZeroArgMethod(mcCls, mappedName);
        if (m != null) return m;
        if (KEY_NEWS_FEED_AVAILABLE.equals(methodKey)) {
            m = findBoolZeroArgMethod(mcCls, "newsFeedAllowed");
            if (m != null) return m;
            if (!KEY_NEWS_FEED_AVAILABLE.equals(mappedName)) {
                return findBoolZeroArgMethod(mcCls, KEY_NEWS_FEED_AVAILABLE);
            }
        } else if (KEY_CALLS_TAB_SHOWN.equals(methodKey) && !KEY_CALLS_TAB_SHOWN.equals(mappedName)) {
            return findBoolZeroArgMethod(mcCls, KEY_CALLS_TAB_SHOWN);
        }
        return null;
    }

    private static Method findBoolZeroArgMethod(Class<?> cls, String name) {
        if (cls == null || name == null || name.isEmpty()) return null;
        Method m = ReflectHelper.findMethodExactIfExists(cls, name);
        return (m != null && m.getReturnType() == boolean.class) ? m : null;
    }
}
