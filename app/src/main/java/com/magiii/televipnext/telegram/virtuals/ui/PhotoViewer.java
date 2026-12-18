package com.magiii.televipnext.telegram.virtuals.ui;

import android.app.Activity;
import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;

import java.lang.reflect.Method;

import com.magiii.televipnext.xposed.ReflectHelper;

public class PhotoViewer {

    Object photoViewer;

    public PhotoViewer(Object photoViewer){
        this.photoViewer = photoViewer;
    }

    public static PhotoViewer getInstance(){
        return new PhotoViewer(ReflectHelper.callStaticMethod(ClassLoad.getClass(ClassNames.PHOTO_VIEWER), Obfuscate.getMethodName("PhotoViewer", "getInstance")));
    }

    public void setParentActivity(Activity activity){
        String methodName = Obfuscate.getMethodName("PhotoViewer", "setParentActivity");
        Class<?> pvClass = photoViewer.getClass();
        Method exact = ReflectHelper.findMethodExactIfExists(pvClass, methodName, Activity.class);
        if (exact != null) {
            ReflectHelper.callMethod(photoViewer, methodName, activity);
            return;
        }
        for (Method m : ReflectHelper.getDeclaredMethodsSafe(pvClass)) {
            Class<?>[] pt = m.getParameterTypes();
            if (m.getName().equals(methodName) && pt.length >= 1 && pt.length <= 3) {
                int actIdx = -1;
                for (int i = 0; i < pt.length; i++) {
                    if (pt[i] == Activity.class) {
                        actIdx = i;
                        break;
                    }
                }
                if (actIdx >= 0) {
                    Object[] args = new Object[pt.length];
                    args[actIdx] = activity;
                    try {
                        m.setAccessible(true);
                        m.invoke(photoViewer, args);
                        return;
                    } catch (Throwable ignored) {}
                }
            }
        }
        ReflectHelper.callMethod(photoViewer, methodName, activity);
    }

    public void openPhoto(MessageObject messageObject, long l, long l2, long l3, PhotoViewerProvider provider, boolean b){
        String methodName = Obfuscate.getMethodName("PhotoViewer", "openPhoto");
        Class<?> pvClass = photoViewer.getClass();
        Object rawMsg = messageObject.getMessageObject();
        Object rawProv = provider != null ? provider.getPhotoViewerProvider() : null;
        for (Method m : ReflectHelper.getDeclaredMethodsSafe(pvClass)) {
            Class<?>[] pt = m.getParameterTypes();
            if (m.getName().equals(methodName) && pt.length == 6 && pt[0].isInstance(rawMsg)) {
                try {
                    m.setAccessible(true);
                    if (pt[1] == long.class && pt[2] == long.class && pt[3] == long.class && pt[5] == boolean.class) {
                        m.invoke(photoViewer, rawMsg, l, l2, l3, rawProv, b);
                        return;
                    } else if (pt[2] == long.class && pt[3] == long.class && pt[4] == long.class
                            && (rawProv == null || pt[5].isInstance(rawProv))) {
                        m.invoke(photoViewer, rawMsg, null, l, l2, l3, rawProv);
                        return;
                    }
                } catch (Throwable ignored) {}
            }
        }
        ReflectHelper.callMethod(photoViewer, methodName, rawMsg, l, l2, l3, rawProv, b);
    }

    public View getGalleryButton() {
        Object v = MappedReflect.getObject(photoViewer, "PhotoViewer", "galleryButton");
        return v instanceof View ? (View) v : null;
    }

    public static class PhotoViewerProvider {
        Object photoViewerProvider;

        public PhotoViewerProvider(Object photoViewer) {
            photoViewerProvider = photoViewer;
        }

        public Object getPhotoViewerProvider() {
            return photoViewerProvider;
        }

    }

}
