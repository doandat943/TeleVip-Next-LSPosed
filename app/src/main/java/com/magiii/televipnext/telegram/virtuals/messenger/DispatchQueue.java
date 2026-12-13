package com.magiii.televipnext.telegram.virtuals.messenger;

import com.magiii.televipnext.telegram.obfuscate.Obfuscate;

import com.magiii.televipnext.xposed.ReflectHelper;

public class DispatchQueue {

    Object dispatchQueue;

    public DispatchQueue(Object obj){
        dispatchQueue = obj;
    }

    public boolean postRunnable(Runnable runnable) {
        if (dispatchQueue == null || runnable == null) return false;
        Class<?> cls = dispatchQueue.getClass();
        String mapped = Obfuscate.getMethodName("DispatchQueue", "postRunnable");
        if (mapped != null && !mapped.isEmpty()
                && ReflectHelper.findMethodInHierarchy(cls, mapped, false, Runnable.class) != null) {
            try {
                ReflectHelper.callMethod(dispatchQueue, mapped, runnable);
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }
        if (!"postRunnable".equals(mapped)
                && ReflectHelper.findMethodInHierarchy(cls, "postRunnable", false, Runnable.class) != null) {
            try {
                ReflectHelper.callMethod(dispatchQueue, "postRunnable", runnable);
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }
        return false;
    }

}
