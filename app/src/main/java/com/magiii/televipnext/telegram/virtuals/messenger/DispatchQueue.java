package com.magiii.televipnext.telegram.virtuals.messenger;

import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

public class DispatchQueue {

    private final Object dispatchQueue;
    private final String mappingOwner;

    public DispatchQueue(Object obj) {
        this(obj, null);
    }

    public DispatchQueue(Object obj, String mappingOwner) {
        this.dispatchQueue = obj;
        this.mappingOwner = mappingOwner;
    }

    public boolean postRunnable(Runnable runnable) {
        if (dispatchQueue == null || runnable == null) return false;
        Class<?> cls = dispatchQueue.getClass();
        String ownerMapped = mappingOwner != null
                ? Obfuscate.getMethodName(mappingOwner, "postRunnable") : null;
        String genericMapped = Obfuscate.getMethodName("DispatchQueue", "postRunnable");
        String target = resolvePostRunnableName(cls, ownerMapped, genericMapped);
        if (target == null) return false;
        try {
            ReflectHelper.callMethod(dispatchQueue, target, runnable);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static String resolvePostRunnableName(Class<?> host, String ownerMapped, String genericMapped) {
        if (host == null) return null;
        if (hasRunnableMethod(host, ownerMapped)) return ownerMapped;
        if (hasRunnableMethod(host, genericMapped)) return genericMapped;
        if (hasRunnableMethod(host, "postRunnable")) return "postRunnable";
        return null;
    }

    private static boolean hasRunnableMethod(Class<?> type, String name) {
        if (name == null || name.isEmpty()) return false;
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            Method method = ReflectHelper.findMethodExactIfExists(c, name, Runnable.class);
            if (method != null && !Modifier.isStatic(method.getModifiers())
                    && (method.getReturnType() == void.class || method.getReturnType() == boolean.class)) {
                return true;
            }
        }
        return false;
    }
}
