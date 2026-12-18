package com.magiii.televipnext.telegram.virtuals.messenger;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;

import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import com.magiii.televipnext.xposed.ReflectHelper;

public class FileLoader {

    private static volatile Method cachedLoadDocumentMethod;

    Object fileLoader;

    public FileLoader(Object fileLoader){
        this.fileLoader = fileLoader;
    }

    public boolean loadDocument(Object document, Object parentObject, int priority, int cacheType) {
        if (fileLoader == null || document == null) return false;
        try {
            Method target = findLoadDocumentMethod(fileLoader.getClass(), document.getClass());
            if (target == null) return false;
            target.setAccessible(true);
            target.invoke(fileLoader, document, parentObject, priority, cacheType);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Method findLoadDocumentMethod(Class<?> flCls, Class<?> docCls) {
        Method cached = cachedLoadDocumentMethod;
        if (cached != null && cached.getDeclaringClass().isAssignableFrom(flCls)
                && cached.getParameterTypes()[0].isAssignableFrom(docCls)) {
            return cached;
        }
        String mapped = Obfuscate.getMethodName("FileLoader", "loadFileDocument");
        Method fallbackByName = null;
        Method fallbackBySig = null;
        for (Method m : flCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 4 && pt[0].isAssignableFrom(docCls) && pt[1] == Object.class
                    && pt[2] == int.class && pt[3] == int.class) {
                if (mapped != null && m.getName().equals(mapped)) {
                    cachedLoadDocumentMethod = m;
                    return m;
                }
                if ("loadFile".equals(m.getName()) && fallbackByName == null) fallbackByName = m;
                if (fallbackBySig == null) fallbackBySig = m;
            }
        }
        Method res = fallbackByName != null ? fallbackByName : fallbackBySig;
        if (res != null) cachedLoadDocumentMethod = res;
        return res;
    }

    public File getPathToMessage(Object rawTlMsg) {
        if (fileLoader == null || rawTlMsg == null) return null;
        try {
            String mapped = Obfuscate.getMethodName("FileLoader", "getPathToMessage");
            Class<?> msgCls = ClassLoad.getClass(ClassNames.MESSAGE);
            if (msgCls != null && mapped != null) {
                Method m = ReflectHelper.findMethodExactIfExists(fileLoader.getClass(), mapped, msgCls);
                if (m == null && !"getPathToMessage".equals(mapped)) {
                    m = ReflectHelper.findMethodExactIfExists(fileLoader.getClass(), "getPathToMessage", msgCls);
                }
                if (m != null) {
                    m.setAccessible(true);
                    Object r = m.invoke(fileLoader, rawTlMsg);
                    return r instanceof File ? (File) r : null;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static FileLoader getInstance(int num) {
        return new FileLoader(ReflectHelper.callStaticMethod(ClassLoad.getClass(ClassNames.FILE_LOADER), Obfuscate.getMethodName("FileLoader", "getInstance"), num));
    }

    public Object getFileLoaderObject() {
        return fileLoader;
    }

}
