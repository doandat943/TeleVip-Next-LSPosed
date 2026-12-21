package com.magiii.televipnext.telegram.virtuals.messenger;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;

import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashSet;
import java.util.Set;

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
        if (mapped == null || mapped.isEmpty()) return null;
        for (Method m : flCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            if (!m.getName().equals(mapped)) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 4 && pt[0].isAssignableFrom(docCls) && pt[1] == Object.class
                    && pt[2] == int.class && pt[3] == int.class) {
                cachedLoadDocumentMethod = m;
                return m;
            }
        }
        return null;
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

    /**
     * Returns all non-static {@code FileLoader#getPathToMessage(Message[, boolean[, boolean]])} overloads
     * declared on {@code fileLoaderCls}.
     */
    public static Set<Method> findPathToMessageOverloads(Class<?> fileLoaderCls, Class<?> msgCls) {
        Set<Method> targets = new LinkedHashSet<>();
        if (fileLoaderCls == null || msgCls == null) return targets;
        for (Method m : fileLoaderCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != File.class) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length < 1 || pt.length > 3 || pt[0] != msgCls) continue;
            boolean allTailBool = true;
            for (int i = 1; i < pt.length; i++) {
                if (pt[i] != boolean.class) {
                    allTailBool = false;
                    break;
                }
            }
            if (allTailBool) {
                targets.add(m);
            }
        }
        return targets;
    }

    public static FileLoader getInstance(int num) {
        return new FileLoader(ReflectHelper.callStaticMethod(ClassLoad.getClass(ClassNames.FILE_LOADER), Obfuscate.getMethodName("FileLoader", "getInstance"), num));
    }

    public Object getFileLoaderObject() {
        return fileLoader;
    }

}
