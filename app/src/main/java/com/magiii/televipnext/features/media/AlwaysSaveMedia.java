package com.magiii.televipnext.features.media;

import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.ui.PhotoViewer;
import com.magiii.televipnext.xposed.XposedCompat;

public class AlwaysSaveMedia {
    public static void init() {
        try {
            Class<?> photoViewerCls = ClassLoad.getClass(ClassNames.PHOTO_VIEWER);
            if (photoViewerCls != null) {
                XposedCompat.hookAllMethods(
                        photoViewerCls,
                        Obfuscate.getMethodName("PhotoViewer", "setIsAboutToSwitchToIndex"),
                        new BaseMethodHook() {
                            @Override
                            protected void afterMethod(MethodHookParam param) {
                                if (param.args == null || param.args.length != 4) return;
                                final PhotoViewer photoViewer = new PhotoViewer(param.thisObject);
                                if (photoViewer.getGalleryButton() != null) {
                                    photoViewer.getGalleryButton().setVisibility(View.VISIBLE);
                                }
                            }
                        });
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}