package com.magiii.televipnext.telegram.obfuscate;

import android.content.Context;

import com.magiii.televipnext.telegram.obfuscate.auto.AutoMappingResolver;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;
import com.magiii.televipnext.core.utils.Utils;

public class ObfuscationManager {

    private static volatile ClientObfuscationData currentClientData;
    private static volatile boolean attemptedLoad = false;

    public static void initRuntimeResolver() {
        initRuntimeResolver(null);
    }

    public static synchronized void initRuntimeResolver(Context appContext) {
        if (currentClientData != null) return;
        attemptedLoad = false;
        resolveCurrent(appContext);
    }

    public static ClientObfuscationData current() {
        return resolveCurrent(null);
    }

    public static ClientObfuscationData peekCurrent() {
        return currentClientData;
    }

    public static synchronized void setCurrentForTest(ClientObfuscationData data) {
        currentClientData = data;
        attemptedLoad = data != null;
    }

    private static ClientObfuscationData resolveCurrent(Context appContext) {
        if (currentClientData != null) return currentClientData;
        if (attemptedLoad) return null;

        synchronized (ObfuscationManager.class) {
            if (currentClientData != null) return currentClientData;
            if (attemptedLoad) return null;

            Context ctx = Utils.getCurrentActivity();
            if (ctx == null) {
                ctx = appContext;
            }
            // Defer runtime auto-resolution until Context, sourceDir, and ClassLoader are available
            if (ctx == null || Utils.sourceDir == null || Utils.classLoader == null) {
                return null;
            }

            ClientObfuscationData resolved = AutoMappingResolver.resolveOrLoadCache(
                    ctx,
                    Utils.sourceDir,
                    Utils.classLoader
            );
            if (resolved != null) {
                currentClientData = resolved;
                attemptedLoad = true;
            }
            return currentClientData;
        }
    }

}