package com.magiii.televipnext.telegram.clients;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.xposed.ReflectHelper;

public class Telegraph {

    public static void removeAd() {
        try {
            Class<?> connectionsManager = ClassLoad.getClass(ClassNames.CONNECTIONS_MANAGER);
            if (connectionsManager != null) {
                if (ReflectHelper.findMethodExactIfExists(connectionsManager, "native_expireFile", long.class) != null) {
                    HMethod.hookMethod(connectionsManager, "native_expireFile", long.class, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            param.setResult(false);
                        }
                    });
                }
                if (ReflectHelper.findMethodExactIfExists(connectionsManager, "native_daysFile", long.class) != null) {
                    HMethod.hookMethod(connectionsManager, "native_daysFile", long.class, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            param.setResult(999);
                        }
                    });
                }
                if (ReflectHelper.findMethodExactIfExists(connectionsManager, "native_checkLicense", long.class) != null) {
                    HMethod.hookMethod(connectionsManager, "native_checkLicense", long.class, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            param.setResult(true);
                        }
                    });
                }
                if (ReflectHelper.findMethodExactIfExists(connectionsManager, "native_removeInstance", int.class, boolean.class) != null) {
                    HMethod.hookMethod(connectionsManager, "native_removeInstance", int.class, boolean.class, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            param.setResult(null);
                        }
                    });
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
