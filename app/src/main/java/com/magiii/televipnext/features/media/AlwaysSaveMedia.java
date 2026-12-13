package com.magiii.televipnext.features.media;

import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.XposedCompat;

public class AlwaysSaveMedia {

    private static volatile boolean initialized = false;

    static boolean isFeatureEnabled() {
        return (ConfigManager.removesContentSaving != null && ConfigManager.removesContentSaving.isEnable())
                || (ConfigManager.secretMediaSave != null && ConfigManager.secretMediaSave.isEnable());
    }

    public static synchronized void init() {
        if (initialized) return;
        try {
            Class<?> photoViewerCls = ClassLoad.getClass(ClassNames.PHOTO_VIEWER);
            if (photoViewerCls == null) return;
            String methodName = Obfuscate.getMethodName("PhotoViewer", "setIsAboutToSwitchToIndex");
            if (methodName == null || methodName.isEmpty()) return;

            XposedCompat.hookAllMethods(
                    photoViewerCls,
                    methodName,
                    new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            if (!isFeatureEnabled()
                                    || param.thisObject == null
                                    || param.args == null
                                    || param.args.length != 4) {
                                return;
                            }
                            Object galleryButton = MappedReflect.getObject(
                                    param.thisObject, "PhotoViewer", "galleryButton");
                            if (galleryButton instanceof View) {
                                ((View) galleryButton).setVisibility(View.VISIBLE);
                            }
                        }
                    });
            initialized = true;
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}