package com.magiii.televipnext.telegram.virtuals.tgnet;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

public class ConnectionsManager {
    final Object connectionsManager;

    public ConnectionsManager(Object instance) {
        this.connectionsManager = instance;
    }

    public Object getInstanceObject() {
        return connectionsManager;
    }

    public void sendRequest(Object object, Object completionBlock) {
        sendRequestWithId(object, completionBlock);
    }

    /** Sends an MTProto request and returns the request ID ({@code >= 0}) on dispatch, or {@code -1} on failure. */
    public int sendRequestWithId(Object object, Object completionBlock) {
        if (connectionsManager == null || object == null) return -1;
        Class<?> cls = connectionsManager.getClass();
        String mapped = Obfuscate.getMethodName("ConnectionsManager", "sendRequest");
        for (String name : new String[]{mapped, "sendRequest"}) {
            if (name == null || name.isEmpty()) continue;
            for (Method m : cls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || !name.equals(m.getName())) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length == 2 && pt[0].isInstance(object)
                        && (completionBlock == null || pt[1].isInstance(completionBlock))) {
                    try {
                        m.setAccessible(true);
                        Object res = m.invoke(connectionsManager, object, completionBlock);
                        return res instanceof Integer ? (Integer) res : 0;
                    } catch (Throwable ignored) {
                        return -1;
                    }
                }
            }
        }
        return -1;
    }

    public void cancelRequest(int reqId, boolean notifyServer) {
        if (connectionsManager == null || reqId <= 0) return;
        Method m = MappedReflect.resolveMethod(
                connectionsManager.getClass(), "ConnectionsManager", "cancelRequest", int.class, boolean.class);
        if (m != null && !Modifier.isStatic(m.getModifiers())) {
            try {
                m.setAccessible(true);
                m.invoke(connectionsManager, reqId, notifyServer);
            } catch (Throwable ignored) {}
        }
    }

    public int getCurrentTime() {
        return callZeroArgInt("getCurrentTime");
    }

    public int getCurrentDatacenterId() {
        return callZeroArgInt("getCurrentDatacenterId");
    }

    private int callZeroArgInt(String methodKey) {
        if (connectionsManager == null) return 0;
        Method m = MappedReflect.resolveMethod(connectionsManager.getClass(), "ConnectionsManager", methodKey);
        if (m != null && !Modifier.isStatic(m.getModifiers())) {
            try {
                m.setAccessible(true);
                Object r = m.invoke(connectionsManager);
                if (r instanceof Number) return ((Number) r).intValue();
            } catch (Throwable ignored) {}
        }
        return 0;
    }

    public static ConnectionsManager getInstance(int num) {
        Class<?> cls = ClassLoad.getClass(ClassNames.CONNECTIONS_MANAGER);
        if (cls == null) return new ConnectionsManager(null);
        Method m = MappedReflect.resolveMethod(cls, "ConnectionsManager", "getInstance", int.class);
        if (m != null && Modifier.isStatic(m.getModifiers())) {
            try {
                m.setAccessible(true);
                return new ConnectionsManager(m.invoke(null, num));
            } catch (Throwable ignored) {}
        }
        return new ConnectionsManager(null);
    }

}
