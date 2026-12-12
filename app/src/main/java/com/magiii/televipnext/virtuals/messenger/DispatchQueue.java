package com.magiii.televipnext.virtuals.messenger;

import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

public class DispatchQueue {
    Object dispatchQueue;

    public DispatchQueue(Object obj) {
        dispatchQueue = obj;
    }

    public void postRunnable(Runnable runnable) {
        if (dispatchQueue == null || runnable == null) {
            throw new IllegalArgumentException("Missing DispatchQueue or Runnable");
        }
        Class<?> type = dispatchQueue.getClass();
        String mapped = Obfuscate.getMethodName(
                "DispatchQueue:" + type.getName(), "postRunnable");
        String name = resolvePostRunnableName(type, mapped);
        ReflectHelper.callMethod(dispatchQueue, name, runnable);
    }

    static String resolvePostRunnableName(Class<?> host, String mapped) {
        if (host == null) throw new IllegalArgumentException("Missing queue type");
        if (hasRunnableMethod(host, mapped)) return mapped;
        if (hasRunnableMethod(host, "postRunnable")) return "postRunnable";
        throw new NoSuchMethodError(host.getName() + "#postRunnable(Runnable)");
    }

    private static boolean hasRunnableMethod(Class<?> type, String name) {
        if (name == null || name.isEmpty()) return false;
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            Method method = ReflectHelper.findMethodExactIfExists(c, name, Runnable.class);
            if (method != null && !Modifier.isStatic(method.getModifiers())
                    && (method.getReturnType() == void.class
                        || method.getReturnType() == boolean.class)) return true;
        }
        return false;
    }
}
