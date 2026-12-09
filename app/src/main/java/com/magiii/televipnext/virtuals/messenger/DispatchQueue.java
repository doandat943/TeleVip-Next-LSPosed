package com.magiii.televipnext.virtuals.messenger;

import com.magiii.televipnext.obfuscate.ArgsResolver;
import com.magiii.televipnext.obfuscate.Obfuscate;

import com.magiii.televipnext.xposed.ReflectHelper;

public class DispatchQueue {

    Object dispatchQueue;

    public DispatchQueue(Object obj){
        dispatchQueue = obj;
    }

    public void postRunnable(Runnable runnable) {
        if (dispatchQueue == null || runnable == null) return;
        Class<?> cls = dispatchQueue.getClass();
        String mapped = Obfuscate.getMethodName("DispatchQueue", "postRunnable");
        if (ReflectHelper.findMethodInHierarchy(cls, mapped, false, Runnable.class) != null) {
            ReflectHelper.callMethod(dispatchQueue, mapped, runnable);
            return;
        }
        if (!"postRunnable".equals(mapped)
                && ReflectHelper.findMethodInHierarchy(cls, "postRunnable", false, Runnable.class) != null) {
            ReflectHelper.callMethod(dispatchQueue, "postRunnable", runnable);
        }
    }

}
