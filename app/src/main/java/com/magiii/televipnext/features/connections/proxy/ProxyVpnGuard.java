package com.magiii.televipnext.features.connections.proxy;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.NotificationCenter;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Automatically pauses Telegram's MTProto/SOCKS proxy while an Android system VPN is connected
 * and restores the previous proxy state as soon as the VPN disconnects.
 */
public final class ProxyVpnGuard {

    public enum Transition {
        NO_OP,
        PAUSE_PROXY,
        RESTORE_PROXY
    }

    private static final String RUNTIME_PREFS = "televipnext_runtime";
    private static final String KEY_PAUSED_BY_VPN = "proxy_paused_by_vpn";
    private static final Set<Network> ACTIVE_VPN_NETWORKS =
            Collections.synchronizedSet(new HashSet<>());

    private static volatile boolean initialized = false;
    private static volatile boolean pausedByVpn = false;

    private ProxyVpnGuard() {}

    public static boolean isEnabled() {
        return ConfigManager.proxyPauseOnVpn != null && ConfigManager.proxyPauseOnVpn.isEnable();
    }

    /**
     * Pure-Java state-machine transition evaluator.
     */
    public static Transition computeTransition(
            boolean featureEnabled, boolean vpnActive, boolean proxyCurrentlyEnabled, boolean wasPausedByVpn) {
        if (!featureEnabled) {
            return wasPausedByVpn ? Transition.RESTORE_PROXY : Transition.NO_OP;
        }
        if (vpnActive) {
            return proxyCurrentlyEnabled ? Transition.PAUSE_PROXY : Transition.NO_OP;
        }
        return wasPausedByVpn ? Transition.RESTORE_PROXY : Transition.NO_OP;
    }

    public static void init() {
        boolean alreadyInitialized;
        synchronized (ProxyVpnGuard.class) {
            alreadyInitialized = initialized;
            if (!alreadyInitialized) {
                try {
                    Context ctx = HostApplicationContext.getApplicationContext();
                    if (ctx == null) return;
                    ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
                    if (cm == null) return;

                    pausedByVpn = readPersistedPausedByVpn(ctx);

                    NetworkRequest req = new NetworkRequest.Builder()
                            .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                            .build();
                    cm.registerNetworkCallback(req, new ConnectivityManager.NetworkCallback() {
                        @Override
                        public void onAvailable(Network network) {
                            if (network != null) {
                                ACTIVE_VPN_NETWORKS.add(network);
                            }
                            reconcileVpnState(true);
                        }

                        @Override
                        public void onLost(Network network) {
                            if (network != null) {
                                ACTIVE_VPN_NETWORKS.remove(network);
                            }
                            reconcileVpnState(isAnyVpnActive(cm));
                        }
                    });
                    initialized = true;
                    reconcileVpnState(isAnyVpnActive(cm));
                    return;
                } catch (Throwable t) {
                    Logger.e(t);
                    return;
                }
            }
        }
        if (alreadyInitialized) {
            reconcileNow();
        }
    }

    /** Reconciles proxy state immediately (e.g. when the user toggles the guard OFF while paused). */
    public static void reconcileNow() {
        try {
            Context ctx = HostApplicationContext.getApplicationContext();
            if (ctx == null) return;
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;
            reconcileVpnState(isAnyVpnActive(cm));
        } catch (Throwable ignored) {}
    }

    private static void reconcileVpnState(boolean vpnActive) {
        MainThread.runOrPost(() -> reconcileVpnStateOnMain(vpnActive));
    }

    private static void reconcileVpnStateOnMain(boolean vpnActive) {
        try {
            boolean curProxy = readProxyEnabled();
            Transition tr = computeTransition(isEnabled(), vpnActive, curProxy, pausedByVpn);
            if (tr == Transition.PAUSE_PROXY) {
                if (applyProxyEnabled(false)) {
                    pausedByVpn = true;
                    writePersistedPausedByVpn(true);
                }
            } else if (tr == Transition.RESTORE_PROXY) {
                if (applyProxyEnabled(true)) {
                    pausedByVpn = false;
                    writePersistedPausedByVpn(false);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static boolean readPersistedPausedByVpn(Context ctx) {
        if (ctx == null) return false;
        try {
            return ctx.getSharedPreferences(RUNTIME_PREFS, Context.MODE_PRIVATE)
                    .getBoolean(KEY_PAUSED_BY_VPN, false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void writePersistedPausedByVpn(boolean paused) {
        try {
            Context ctx = HostApplicationContext.getApplicationContext();
            if (ctx != null) {
                ctx.getSharedPreferences(RUNTIME_PREFS, Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean(KEY_PAUSED_BY_VPN, paused)
                        .apply();
            }
        } catch (Throwable ignored) {}
    }

    private static boolean isAnyVpnActive(ConnectivityManager cm) {
        try {
            Network active = cm.getActiveNetwork();
            if (active != null) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(active);
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    return true;
                }
            }
            List<Network> tracked;
            synchronized (ACTIVE_VPN_NETWORKS) {
                tracked = new ArrayList<>(ACTIVE_VPN_NETWORKS);
            }
            for (Network n : tracked) {
                if (n == null) continue;
                NetworkCapabilities caps = cm.getNetworkCapabilities(n);
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    return true;
                }
                ACTIVE_VPN_NETWORKS.remove(n);
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean readProxyEnabled() {
        try {
            Context ctx = HostApplicationContext.getApplicationContext();
            if (ctx != null) {
                return ctx.getSharedPreferences("mainconfig", Context.MODE_PRIVATE)
                        .getBoolean("proxy_enabled", false);
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean applyProxyEnabled(boolean enabled) {
        try {
            Context ctx = HostApplicationContext.getApplicationContext();
            SharedPreferences mainPrefs = ctx != null
                    ? ctx.getSharedPreferences("mainconfig", Context.MODE_PRIVATE)
                    : null;
            Class<?> cmCls = ClassLoad.getClass(ClassNames.CONNECTIONS_MANAGER, Utils.classLoader, false);
            Class<?> scCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);

            boolean nativeApplied = applyNativeProxySettings(cmCls, scCls, mainPrefs, enabled);
            if (!nativeApplied) {
                return false;
            }
            if (mainPrefs != null) {
                mainPrefs.edit().putBoolean("proxy_enabled", enabled).apply();
            }
            NotificationCenter.postProxySettingsChanged();
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    static boolean applyNativeProxySettings(
            Class<?> cmCls, Class<?> scCls, SharedPreferences mainPrefs, boolean enabled) {
        if (cmCls == null) return false;

        try {
            String mappedSetProxy = Obfuscate.getMethodName("ConnectionsManager", "setProxySettings");
            Method twoArg = null;
            for (Method m : cmCls.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers())) continue;
                String name = m.getName();
                if (!"setProxySettings".equals(name)
                        && (mappedSetProxy == null || !mappedSetProxy.equals(name))) {
                    continue;
                }
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length == 2 && pt[0] == boolean.class && !pt[1].isPrimitive()) {
                    twoArg = m;
                    break;
                }
            }
            if (twoArg != null) {
                Object proxyArg = enabled ? resolveProxySettingsArg(scCls, mainPrefs, twoArg.getParameterTypes()[1]) : null;
                if (!enabled || proxyArg != null) {
                    twoArg.setAccessible(true);
                    twoArg.invoke(null, enabled, proxyArg);
                    return true;
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        return false;
    }

    /**
     * Resolves the {@code ProxyData}/{@code ProxySettings} argument expected by
     * {@code ConnectionsManager.setProxySettings(boolean, T)}, unwrapping
     * {@code SharedConfig.currentProxy.proxy} or falling back to
     * {@code ProxyData.fromSharedPreferences(mainconfig)} on cold start.
     */
    static Object resolveProxySettingsArg(
            Class<?> scCls, SharedPreferences mainPrefs, Class<?> expectedType) {
        if (expectedType == null) return null;
        if (scCls != null) {
            try {
                Field curField = MappedReflect.resolveField(scCls, "SharedConfig", "currentProxy");
                if (curField != null && Modifier.isStatic(curField.getModifiers())) {
                    Object curProxy = curField.get(null);
                    if (curProxy != null) {
                        Field dataField = MappedReflect.resolveField(curProxy.getClass(), "ProxyInfo", "proxy");
                        if (dataField != null && !Modifier.isStatic(dataField.getModifiers())) {
                            Object unwrapped = dataField.get(curProxy);
                            if (expectedType.isInstance(unwrapped)) {
                                return unwrapped;
                            }
                        }
                        for (Field f : curProxy.getClass().getDeclaredFields()) {
                            if (!Modifier.isStatic(f.getModifiers()) && expectedType.isAssignableFrom(f.getType())) {
                                f.setAccessible(true);
                                Object unwrapped = f.get(curProxy);
                                if (unwrapped != null) {
                                    return unwrapped;
                                }
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        if (mainPrefs != null) {
            try {
                Method fromPrefs = MappedReflect.resolveMethod(
                        expectedType, "ProxyData", "fromSharedPreferences", SharedPreferences.class);
                if (fromPrefs == null) {
                    for (Method m : expectedType.getDeclaredMethods()) {
                        if (Modifier.isStatic(m.getModifiers())
                                && expectedType.isAssignableFrom(m.getReturnType())
                                && m.getParameterTypes().length == 1
                                && m.getParameterTypes()[0] == SharedPreferences.class) {
                            fromPrefs = m;
                            break;
                        }
                    }
                }
                if (fromPrefs != null && Modifier.isStatic(fromPrefs.getModifiers())) {
                    fromPrefs.setAccessible(true);
                    Object parsed = fromPrefs.invoke(null, mainPrefs);
                    if (expectedType.isInstance(parsed)) {
                        return parsed;
                    }
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }
}
