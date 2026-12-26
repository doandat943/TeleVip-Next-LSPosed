package com.magiii.televipnext.core.utils;

import android.content.Context;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.ReflectHelper;

public class HostApplicationContext {

    private static volatile Context applicationContext;

    /** Returns the already-cached application context without triggering class loading or logging. */
    public static Context peekApplicationContext() {
        return applicationContext;
    }

    public static void setApplicationContext(Context ctx) {
        if (ctx == null) return;
        Context app = ctx.getApplicationContext();
        applicationContext = app != null ? app : ctx;
    }

    public static Context getApplicationContext() {
        Context ctx = applicationContext;
        if (ctx == null && Utils.classLoader != null) {
            Class<?> cls = ClassLoad.getClass(ClassNames.APPLICATION_LOADER, Utils.classLoader, false);
            if (cls != null) {
                ctx = (Context) ReflectHelper.getStaticObjectField(
                        cls,
                        Obfuscate.getFieldName("ApplicationLoader", "applicationContext")
                );
                if (ctx != null) {
                    applicationContext = ctx;
                }
            }
        }
        return ctx;
    }
}