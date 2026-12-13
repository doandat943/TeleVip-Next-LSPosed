package com.magiii.televipnext.xposed;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

public class HMethod {

    public static void hookMethod(Class<?> cls, String name, Object... args) {
        try {
            if (cls != null) {
                XposedCompat.findAndHookMethod(cls, name, args);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static void hookMethod(Class<?> cls, String className, String[] names, Object... args) {
        if (cls == null || names == null) return;
        for (String name : names) {
            try {
                XposedCompat.findAndHookMethod(cls, Obfuscate.getMethodName(className, name), args);
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    public static void hookMethod(Method method, BaseMethodHook callback) {
        try {
            if (method != null) {
                XposedCompat.hookMethod(method, callback);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static void hookConstructor(Constructor<?> constructor, BaseMethodHook callback) {
        try {
            if (constructor != null) {
                XposedCompat.hookConstructor(constructor, callback);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

}
