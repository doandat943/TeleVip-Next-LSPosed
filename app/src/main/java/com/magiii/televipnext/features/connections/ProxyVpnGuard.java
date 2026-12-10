package com.magiii.televipnext.features.connections;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;

import com.magiii.televipnext.application.ApplicationLoaderHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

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
        if (initialized) return;
        initialized = true;
        try {
            Context ctx = ApplicationLoaderHook.getApplicationContext();
            if (ctx == null) {
                initialized = false;
                return;
            }
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;

            reconcileVpnState(isAnyVpnActive(cm));

            NetworkRequest req = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    .build();
            cm.registerNetworkCallback(req, new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    reconcileVpnState(true);
                }

                @Override
                public void onLost(Network network) {
                    reconcileVpnState(isAnyVpnActive(cm));
                }
            });
        } catch (Throwable t) {
            initialized = false;
            Logger.e(t);
        }
    }

    private static void reconcileVpnState(boolean vpnActive) {
        try {
            boolean curProxy = readSharedConfigProxyEnabled();
            Transition tr = computeTransition(isEnabled(), vpnActive, curProxy, pausedByVpn);
            if (tr == Transition.PAUSE_PROXY) {
                pausedByVpn = true;
                writeSharedConfigProxyEnabled(false);
            } else if (tr == Transition.RESTORE_PROXY) {
                pausedByVpn = false;
                writeSharedConfigProxyEnabled(true);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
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
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean readSharedConfigProxyEnabled() {
        try {
            Class<?> scCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
            if (scCls == null) return false;
            String fName = Obfuscate.getFieldName("SharedConfig", "proxyEnabled");
            Field f = ReflectHelper.findFieldIfExists(scCls, fName);
            if (f == null) f = ReflectHelper.findFieldIfExists(scCls, "proxyEnabled");
            if (f != null && f.getType() == boolean.class) {
                f.setAccessible(true);
                return f.getBoolean(null);
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static void writeSharedConfigProxyEnabled(boolean enabled) {
        try {
            Class<?> scCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
            if (scCls == null) return;
            String fName = Obfuscate.getFieldName("SharedConfig", "proxyEnabled");
            Field f = ReflectHelper.findFieldIfExists(scCls, fName);
            if (f == null) f = ReflectHelper.findFieldIfExists(scCls, "proxyEnabled");
            if (f == null || f.getType() != boolean.class) return;
            f.setAccessible(true);
            f.setBoolean(null, enabled);

            String saveName = Obfuscate.getMethodName("SharedConfig", "saveConfig");
            Method saveM = ReflectHelper.findMethodExactIfExists(scCls, saveName);
            if (saveM == null) saveM = ReflectHelper.findMethodExactIfExists(scCls, "saveConfig");
            if (saveM != null) {
                saveM.setAccessible(true);
                saveM.invoke(null);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
