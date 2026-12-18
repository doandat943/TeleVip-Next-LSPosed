package com.magiii.televipnext.features.connections;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.widget.Toast;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.magiii.televipnext.core.utils.MainThread;
/**
 * Displays a crisp post-call connection diagnostic summary (peer/relay IP endpoint, P2P vs Relay
 * mode, protocol/library, and latency) parsed from Telegram's {@code VoIPService#getDebugString()}
 * when a voice/video call ends (FR-117).
 */
public final class CallPeerInfoHook {

    private static final Pattern IPV4_PATTERN = Pattern.compile(
            "\\b((?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(?:\\.(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}(?::\\d{1,5})?)\\b");
    private static final Pattern IPV6_PATTERN = Pattern.compile(
            "\\[([0-9a-fA-F:]{4,39})\\](?::(\\d{1,5}))?");
    private static final Pattern RTT_PATTERN = Pattern.compile(
            "(?i)(?:rtt|ping|latency)\\s*[:=]\\s*(\\d+(?:\\.\\d+)?)\\s*(ms)?");
    private static final Pattern LIBRARY_PATTERN = Pattern.compile(
            "(?i)((?:tgcalls|libtgvoip)[^\\n\\r,;]{0,28})");

    private static volatile boolean loaded = false;
    private static volatile String lastCapturedDebug = null;
    private static volatile long lastShownMs = 0L;

    public static final class CallInfo {
        public final boolean isP2p;
        public final List<String> endpoints;
        public final String latencyMs;
        public final String protocol;

        public CallInfo(boolean isP2p, List<String> endpoints, String latencyMs, String protocol) {
            this.isP2p = isP2p;
            this.endpoints = endpoints;
            this.latencyMs = latencyMs;
            this.protocol = protocol;
        }

        public boolean hasUsefulData() {
            return !endpoints.isEmpty() || (latencyMs != null && !latencyMs.isEmpty())
                    || (protocol != null && !protocol.isEmpty());
        }
    }

    private CallPeerInfoHook() {}

    public static boolean isEnabled() {
        return ConfigManager.showCallPeerInfo != null && ConfigManager.showCallPeerInfo.isEnable();
    }

    public static void init() {
        if (loaded) return;
        loaded = true;
        try {
            Class<?> voipCls = ClassLoad.getClass(ClassNames.VOIP_SERVICE, Utils.classLoader, false);
            if (voipCls == null) {
                loaded = false;
                return;
            }

            final Method getDebugMethod = findGetDebugStringMethod(voipCls);

            // Capture debug string right before call teardown (avoid getDeclaredMethods() on VoIPService
            // because API 31+ return types throw NoClassDefFoundError on Android <= 11).
            for (Method m : findVoipTeardownMethods(voipCls)) {
                final boolean isOnDestroy = "onDestroy".equals(m.getName());
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!isEnabled() || param.thisObject == null) return;
                        captureFromService(param.thisObject, getDebugMethod);
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (!isEnabled()) return;
                        if (isOnDestroy) {
                            presentCapturedSummary();
                        }
                    }
                });
            }
        } catch (Throwable t) {
            loaded = false;
            Logger.e(t);
        }
    }

    /**
     * Pure-Java parser extracting connection mode, IP endpoints, latency, and protocol/library
     * from Telegram's {@code VoIPService#getDebugString()} output.
     */
    public static CallInfo parseDebugInfo(String debugString) {
        List<String> endpoints = new ArrayList<>();
        if (debugString == null || debugString.trim().isEmpty()) {
            return new CallInfo(false, endpoints, "", "");
        }

        String lower = debugString.toLowerCase(Locale.ROOT);
        boolean isP2p;
        if (lower.contains("p2p: true") || lower.contains("p2p=true")) {
            isP2p = true;
        } else if (lower.contains("p2p: false") || lower.contains("p2p=false")) {
            isP2p = false;
        } else {
            isP2p = lower.contains("p2p")
                    || lower.contains("peer_reflexive")
                    || lower.contains("direct")
                    || lower.contains("prflx")
                    || lower.contains("srflx");
            if (lower.contains("relay") && !lower.contains("direct") && !lower.contains("prflx")) {
                isP2p = false;
            }
        }

        Set<String> seen = new LinkedHashSet<>();
        Matcher m4 = IPV4_PATTERN.matcher(debugString);
        while (m4.find()) {
            String ip = m4.group(1);
            if (ip != null && !isIgnorableLocalIp(ip)) {
                seen.add(ip);
            }
        }
        Matcher m6 = IPV6_PATTERN.matcher(debugString);
        while (m6.find()) {
            String host = m6.group(1);
            String port = m6.group(2);
            if (host != null && !isIgnorableLocalIp(host)) {
                seen.add(port != null ? ("[" + host + "]:" + port) : host);
            }
        }
        endpoints.addAll(seen);

        String latency = "";
        Matcher rtt = RTT_PATTERN.matcher(debugString);
        if (rtt.find()) {
            latency = rtt.group(1) + " ms";
        }

        String protocol = "";
        Matcher lib = LIBRARY_PATTERN.matcher(debugString);
        if (lib.find()) {
            protocol = lib.group(1).trim();
        }
        return new CallInfo(isP2p, endpoints, latency, protocol);
    }

    public static String formatSummary(CallInfo info) {
        if (info == null) return "";
        StringBuilder sb = new StringBuilder();
        sb.append(info.isP2p
                ? Translator.getOrDefault(Keys.CallPeerInfoTypeP2p, "Mode: Direct P2P")
                : Translator.getOrDefault(Keys.CallPeerInfoTypeRelay, "Mode: Telegram Relay"));
        if (!info.endpoints.isEmpty()) {
            sb.append('\n').append(Translator.getOrDefault(Keys.CallPeerInfoEndpoint, "Endpoint"))
                    .append(": ").append(String.join(", ", info.endpoints));
        }
        if (info.latencyMs != null && !info.latencyMs.isEmpty()) {
            sb.append('\n').append(Translator.getOrDefault(Keys.CallPeerInfoLatency, "Latency"))
                    .append(": ").append(info.latencyMs);
        }
        if (info.protocol != null && !info.protocol.isEmpty()) {
            sb.append('\n').append(Translator.getOrDefault(Keys.CallPeerInfoProtocol, "Protocol"))
                    .append(": ").append(info.protocol);
        }
        return sb.toString();
    }

    static boolean isIgnorableLocalIp(String ipPort) {
        if (ipPort == null) return true;
        String host = ipPort.trim();
        if (host.isEmpty()) return true;
        if (host.startsWith("[")) {
            int closeBracket = host.indexOf(']');
            if (closeBracket <= 1) return true;
            host = host.substring(1, closeBracket);
        } else {
            int firstColon = host.indexOf(':');
            int lastColon = host.lastIndexOf(':');
            if (firstColon > 0 && firstColon == lastColon) {
                host = host.substring(0, firstColon);
            }
        }
        int zoneIdx = host.indexOf('%');
        if (zoneIdx >= 0) {
            host = host.substring(0, zoneIdx);
        }
        if (host.isEmpty()) return true;
        if (host.contains(":")) {
            return isIgnorableLocalIpv6(host);
        }
        return isIgnorableLocalIpv4(host);
    }

    private static boolean isIgnorableLocalIpv4(String ipv4) {
        String[] parts = ipv4.split("\\.", -1);
        if (parts.length != 4) return false;
        int[] o = new int[4];
        for (int i = 0; i < 4; i++) {
            try {
                int v = Integer.parseInt(parts[i]);
                if (v < 0 || v > 255) return false;
                o[i] = v;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return isIgnorableIpv4Bytes(o[0], o[1]);
    }

    private static boolean isIgnorableIpv4Bytes(int o0, int o1) {
        if (o0 == 0 || o0 == 10 || o0 == 127 || o0 >= 224) return true;
        if (o0 == 100 && o1 >= 64 && o1 <= 127) return true;
        if (o0 == 169 && o1 == 254) return true;
        if (o0 == 172 && o1 >= 16 && o1 <= 31) return true;
        return o0 == 192 && o1 == 168;
    }

    private static boolean isIgnorableLocalIpv6(String ipv6) {
        String lower = ipv6.toLowerCase(Locale.ROOT);
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            boolean ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || c == ':' || c == '.';
            if (!ok) return false;
        }
        try {
            InetAddress addr = InetAddress.getByName(lower);
            if (addr instanceof Inet4Address) {
                byte[] b = addr.getAddress();
                return b.length == 4 && isIgnorableIpv4Bytes(b[0] & 0xFF, b[1] & 0xFF);
            }
            if (addr instanceof Inet6Address) {
                if (addr.isAnyLocalAddress() || addr.isLoopbackAddress() || addr.isLinkLocalAddress()
                        || addr.isSiteLocalAddress() || addr.isMulticastAddress()) {
                    return true;
                }
                byte[] b = addr.getAddress();
                if (b.length == 16) {
                    int b0 = b[0] & 0xFF;
                    int b1 = b[1] & 0xFF;
                    if ((b0 & 0xFE) == 0xFC) return true; // ULA fc00::/7
                    if (b0 == 0xFE && (b1 & 0xC0) == 0x80) return true; // link-local fe80::/10
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    static List<Method> findVoipTeardownMethods(Class<?> voipCls) {
        if (voipCls == null) return java.util.Collections.emptyList();
        Set<Method> found = new LinkedHashSet<>();
        addInstanceMethod(found, ReflectHelper.findMethodExactIfExists(voipCls, "hangUp"));
        addInstanceMethod(found, ReflectHelper.findMethodExactIfExists(voipCls, "hangUp", int.class));
        addInstanceMethod(found, ReflectHelper.findMethodExactIfExists(voipCls, "hangUp", Runnable.class));
        addInstanceMethod(found, ReflectHelper.findMethodExactIfExists(voipCls, "hangUp", int.class, Runnable.class));
        addInstanceMethod(found, ReflectHelper.findMethodExactIfExists(voipCls, "onDestroy"));
        if (found.isEmpty()) {
            for (Method m : ReflectHelper.getDeclaredMethodsSafe(voipCls)) {
                if (!Modifier.isStatic(m.getModifiers())) {
                    String name = m.getName();
                    if ("hangUp".equals(name) || "onDestroy".equals(name)) {
                        found.add(m);
                    }
                }
            }
        }
        return new ArrayList<>(found);
    }

    private static void addInstanceMethod(Set<Method> out, Method m) {
        if (m != null && !Modifier.isStatic(m.getModifiers())) {
            out.add(m);
        }
    }

    private static Method findGetDebugStringMethod(Class<?> voipCls) {
        String mapped = Obfuscate.getMethodName("VoIPService", "getDebugString");
        for (String name : new String[]{mapped, "getDebugString"}) {
            if (name == null || name.isEmpty()) continue;
            Method m = ReflectHelper.findMethodExactIfExists(voipCls, name);
            if (m != null && m.getReturnType() == String.class) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static void captureFromService(Object serviceObj, Method getDebugMethod) {
        if (serviceObj == null || getDebugMethod == null) return;
        try {
            Object res = getDebugMethod.invoke(serviceObj);
            if (res instanceof String && !((String) res).trim().isEmpty()) {
                lastCapturedDebug = (String) res;
            }
        } catch (Throwable ignored) {}
    }

    private static void presentCapturedSummary() {
        final String debug = lastCapturedDebug;
        lastCapturedDebug = null;
        if (debug == null || debug.trim().isEmpty()) return;

        long now = System.currentTimeMillis();
        if (now - lastShownMs < 3000L) return;

        final CallInfo info = parseDebugInfo(debug);
        if (!info.hasUsefulData()) return;
        lastShownMs = now;

        final String summary = formatSummary(info);
        MainThread.post(() -> {
            try {
                Activity activity = Utils.getCurrentActivity();
                if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
                new UiDialog.Builder(activity)
                        .setTitle(Translator.get(Keys.CallPeerInfoTitle))
                        .setMessage(summary)
                        .setPositiveButton(Translator.get(Keys.CallPeerInfoCopy), () -> {
                            ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                            if (cm != null) {
                                cm.setPrimaryClip(ClipData.newPlainText("Call Info", summary));
                                Toast.makeText(activity, Translator.get(Keys.CallPeerInfoCopied), Toast.LENGTH_SHORT).show();
                            }
                        })
                        .setNegativeButton(Translator.get(Keys.Done), null)
                        .show();
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }
}
