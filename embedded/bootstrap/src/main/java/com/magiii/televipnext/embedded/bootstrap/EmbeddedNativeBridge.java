package com.magiii.televipnext.embedded.bootstrap;

import android.util.Log;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;

/**
 * JNI bridge loaded in the host ClassLoader namespace so native LSPlant hooking works
 * identically with both {@code extractNativeLibs=true} and {@code extractNativeLibs=false}.
 */
public final class EmbeddedNativeBridge {

    private static final String TAG = "TeleVipNext";
    private static final String LIB_NAME = "televipnext";

    private static volatile boolean loadAttempted = false;
    private static volatile boolean libraryLoaded = false;

    private EmbeddedNativeBridge() {}

    public static synchronized boolean ensureLoaded() {
        if (loadAttempted) {
            return libraryLoaded;
        }
        loadAttempted = true;
        try {
            System.loadLibrary(LIB_NAME);
            libraryLoaded = true;
        } catch (Throwable t) {
            Log.e(TAG, "Failed to load lib" + LIB_NAME + ".so", t);
            libraryLoaded = false;
        }
        return libraryLoaded;
    }

    public static boolean isLoaded() {
        return libraryLoaded || ensureLoaded();
    }

    public static native boolean nativeInit();

    public static native Method nativeHook(Executable target, Object hooker, Method callback);

    public static native boolean nativeUnhook(Executable target);

    public static native boolean nativeDeoptimize(Executable target);

    public static native Object nativeNewInstanceSpecial(
            Constructor<?> superCtor, Class<?> subClass, Object[] args) throws Throwable;
}
