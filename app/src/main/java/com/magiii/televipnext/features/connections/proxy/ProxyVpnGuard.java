package com.magiii.televipnext.features.connections.proxy;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;

import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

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
            Class<?> scCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
            if (scCls != null) {
                String mName = Obfuscate.getMethodName("SharedConfig", "isProxyEnabled");
                for (String n : new String[]{mName, "isProxyEnabled"}) {
                    if (n == null || n.isEmpty()) continue;
                    Method m = ReflectHelper.findMethodExactIfExists(scCls, n);
                    if (m != null && Modifier.isStatic(m.getModifiers()) && m.getReturnType() == boolean.class) {
                        return Boolean.TRUE.equals(m.invoke(null));
                    }
                }
                String fName = Obfuscate.getFieldName("SharedConfig", "proxyEnabled");
                Field f = ReflectHelper.findFieldIfExists(scCls, fName);
                if (f == null) f = ReflectHelper.findFieldIfExists(scCls, "proxyEnabled");
                if (f != null && f.getType() == boolean.class) {
                    f.setAccessible(true);
                    return f.getBoolean(null);
                }
            }
        } catch (Throwable ignored) {}
        // R8-proof fallback: Telegram persists proxy_enabled in global mainconfig SharedPreferences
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
            boolean wroteState = false;
            // 1. Update SharedConfig.proxyEnabled + mainconfig SharedPreferences so UI & reconnect state stay in sync
            Class<?> scCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
            if (scCls != null) {
                String fName = Obfuscate.getFieldName("SharedConfig", "proxyEnabled");
                Field f = ReflectHelper.findFieldIfExists(scCls, fName);
                if (f == null) f = ReflectHelper.findFieldIfExists(scCls, "proxyEnabled");
                if (f != null && f.getType() == boolean.class) {
                    f.setAccessible(true);
                    f.setBoolean(null, enabled);
                    wroteState = true;
                }
            }
            Context ctx = HostApplicationContext.getApplicationContext();
            String addr = "";
            int port = 0;
            String user = "";
            String pass = "";
            String secret = "";
            if (ctx != null) {
                SharedPreferences sp = ctx.getSharedPreferences("mainconfig", Context.MODE_PRIVATE);
                sp.edit().putBoolean("proxy_enabled", enabled).apply();
                wroteState = true;
                if (enabled) {
                    addr = sp.getString("proxy_ip", "");
                    port = sp.getInt("proxy_port", 1080);
                    user = sp.getString("proxy_user", "");
                    pass = sp.getString("proxy_pass", "");
                    secret = sp.getString("proxy_secret", "");
                }
            }

            // 2. Apply live to native MTProto sockets via ConnectionsManager.setProxySettings / native_setProxySettings
            boolean nativeApplied = applyNativeProxySettings(scCls, enabled, addr, port, user, pass, secret);

            if (scCls != null) {
                String saveName = Obfuscate.getMethodName("SharedConfig", "saveConfig");
                Method saveM = ReflectHelper.findMethodExactIfExists(scCls, saveName);
                if (saveM == null) saveM = ReflectHelper.findMethodExactIfExists(scCls, "saveConfig");
                if (saveM != null) {
                    saveM.setAccessible(true);
                    saveM.invoke(null);
                }
            }
            return nativeApplied || wroteState;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    static boolean applyNativeProxySettings(
            Class<?> scCls, boolean enabled, String addr, int port, String user, String pass, String secret) {
        Class<?> cmCls = ClassLoad.getClass(ClassNames.CONNECTIONS_MANAGER, Utils.classLoader, false);
        if (cmCls == null) return false;
        String safeAddr = enabled && addr != null ? addr : "";
        int safePort = enabled ? port : 0;
        String safeUser = enabled && user != null ? user : "";
        String safePass = enabled && pass != null ? pass : "";
        String safeSecret = enabled && secret != null ? secret : "";

        // Path A: Telegram 13.4+ static ConnectionsManager.setProxySettings(boolean, ProxyInfo)
        try {
            String mappedSetProxy = Obfuscate.getMethodName("ConnectionsManager", "setProxySettings");
            for (Method m : cmCls.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers())) continue;
                String name = m.getName();
                if (!"setProxySettings".equals(name)
                        && (mappedSetProxy == null || !mappedSetProxy.equals(name))) {
                    continue;
                }
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length == 2 && pt[0] == boolean.class && !pt[1].isPrimitive()) {
                    Object currentProxy = enabled ? resolveSharedConfigCurrentProxy(scCls, pt[1]) : null;
                    if (!enabled || currentProxy != null) {
                        m.setAccessible(true);
                        m.invoke(null, enabled, currentProxy);
                        return true;
                    }
                } else if (pt.length == 6 && pt[0] == boolean.class && pt[1] == String.class
                        && pt[2] == int.class && pt[3] == String.class
                        && pt[4] == String.class && pt[5] == String.class) {
                    m.setAccessible(true);
                    m.invoke(null, enabled, safeAddr, safePort, safeUser, safePass, safeSecret);
                    return true;
                }
            }
        } catch (Throwable ignored) {}

        // Path B: Direct JNI native_setProxySettings(int account, String addr, int port, String user, String pass, String secret)
        try {
            Method nativeM = ReflectHelper.findMethodExactIfExists(
                    cmCls, "native_setProxySettings",
                    int.class, String.class, int.class, String.class, String.class, String.class);
            if (nativeM != null && Modifier.isStatic(nativeM.getModifiers())) {
                nativeM.setAccessible(true);
                int maxAccounts = Math.min(128, Math.max(4, UserConfig.getMaxAccountCount()));
                for (int account = 0; account < maxAccounts; account++) {
                    if (account >= 4 && !UserConfig.isAccountSlotAllocated(account)) {
                        continue;
                    }
                    nativeM.invoke(null, account, safeAddr, safePort, safeUser, safePass, safeSecret);
                }
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static Object resolveSharedConfigCurrentProxy(Class<?> scCls, Class<?> proxyInfoCls) {
        if (scCls == null || proxyInfoCls == null) return null;
        try {
            String mapped = Obfuscate.getFieldName("SharedConfig", "currentProxy");
            for (String n : new String[]{mapped, "currentProxy"}) {
                if (n == null || n.isEmpty()) continue;
                Field f = ReflectHelper.findFieldIfExists(scCls, n);
                if (f != null && Modifier.isStatic(f.getModifiers()) && proxyInfoCls.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    return f.get(null);
                }
            }
            for (Field f : scCls.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) && f.getType() == proxyInfoCls) {
                    f.setAccessible(true);
                    Object v = f.get(null);
                    if (v != null) return v;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }
}
