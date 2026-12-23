package com.magiii.televipnext.telegram.virtuals.messenger.browser;

import android.content.Context;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;

import com.magiii.televipnext.xposed.ReflectHelper;

public class Browser {

    public static boolean openUrl(Context context, String url) {
        if (context == null || url == null) return false;
        try {
            Class<?> cls = ClassLoad.getClass(ClassNames.BROWSER, Utils.classLoader, false);
            if (cls != null) {
                ReflectHelper.callStaticMethod(
                        cls,
                        Obfuscate.getMethodName("Browser", "openUrl"), context, url
                );
                return true;
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        return false;
    }

}
