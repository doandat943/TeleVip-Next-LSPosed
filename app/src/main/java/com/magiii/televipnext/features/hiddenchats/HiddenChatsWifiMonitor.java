package com.magiii.televipnext.features.hiddenchats;

import android.Manifest;
import android.app.Application;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Pure Wi-Fi Whitelist/Blacklist auto-lock policy paired with a thin Android
 * {@link ConnectivityManager} adapter shell.
 */
public final class HiddenChatsWifiMonitor {

    private static final String UNKNOWN_SSID = "<unknown ssid>";
    private static final String PLACEHOLDER_BSSID = "02:00:00:00:00:00";
    private static final String ZERO_BSSID = "00:00:00:00:00:00";

    public enum LockEvent {
        SCREEN_OFF,
        BACKGROUND,
        FOREGROUND_CHECK,
        NETWORK_CHANGED
    }

    public enum LockDecision {
        KEEP_UNLOCKED,
        LOCK_NOW,
        NORMAL
    }

    public static final class WifiSnapshot {
        public static final WifiSnapshot EMPTY = new WifiSnapshot("", "");

        public final String ssid;
        public final String bssid;
        public final boolean readable;

        public WifiSnapshot(String ssid, String bssid) {
            this.ssid = normalizeSsid(ssid);
            this.bssid = normalizeBssid(bssid);
            this.readable = !this.ssid.isEmpty();
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof WifiSnapshot)) return false;
            WifiSnapshot that = (WifiSnapshot) o;
            return readable == that.readable
                    && ssid.equals(that.ssid)
                    && bssid.equals(that.bssid);
        }

        @Override
        public int hashCode() {
            return Objects.hash(ssid, bssid, readable);
        }

        @Override
        public String toString() {
            return "WifiSnapshot{ssid='" + ssid + "', bssid='" + bssid + "', readable=" + readable + "}";
        }
    }

    public static final class WifiStatus {
        public final WifiSnapshot snapshot;
        public final boolean onWifiTransport;
        public final boolean locationPermissionGranted;
        public final boolean locationEnabled;

        public WifiStatus(
                WifiSnapshot snapshot,
                boolean onWifiTransport,
                boolean locationPermissionGranted,
                boolean locationEnabled) {
            this.snapshot = snapshot != null ? snapshot : WifiSnapshot.EMPTY;
            this.onWifiTransport = onWifiTransport;
            this.locationPermissionGranted = locationPermissionGranted;
            this.locationEnabled = locationEnabled;
        }
    }

    private static final Object LOCK = new Object();
    private static volatile Context appContext;
    private static volatile ConnectivityManager.NetworkCallback activeCallback;
    private static volatile Supplier<WifiSnapshot> testSnapshotSupplier;

    private HiddenChatsWifiMonitor() {}

    // -------------------------------------------------------------------------
    // Pure domain normalization and lock-decision policy
    // -------------------------------------------------------------------------

    public static String normalizeSsid(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.length() >= 2 && s.charAt(0) == '"' && s.charAt(s.length() - 1) == '"') {
            s = s.substring(1, s.length() - 1).trim();
        }
        if (s.isEmpty() || UNKNOWN_SSID.equalsIgnoreCase(s) || "0x".equalsIgnoreCase(s)) {
            return "";
        }
        return s;
    }

    public static String normalizeBssid(String raw) {
        if (raw == null) return "";
        String b = raw.trim().toLowerCase(Locale.ROOT);
        if (b.isEmpty() || PLACEHOLDER_BSSID.equals(b) || ZERO_BSSID.equals(b)) {
            return "";
        }
        return b;
    }

    public static List<HiddenChatsConfig.WifiRule> normalizeRuleList(List<HiddenChatsConfig.WifiRule> raw) {
        List<HiddenChatsConfig.WifiRule> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        Set<String> seen = new LinkedHashSet<>();
        for (HiddenChatsConfig.WifiRule rule : raw) {
            if (rule == null) continue;
            String ssid = normalizeSsid(rule.ssid);
            if (ssid.isEmpty()) continue;
            String bssid = normalizeBssid(rule.bssid);
            if (seen.add(ssid + "\0" + bssid)) {
                out.add(new HiddenChatsConfig.WifiRule(ssid, bssid));
            }
        }
        return out;
    }

    public static boolean matchesList(
            WifiSnapshot snapshot, List<HiddenChatsConfig.WifiRule> rules, boolean matchBssid) {
        if (snapshot == null || !snapshot.readable || rules == null || rules.isEmpty()) {
            return false;
        }
        for (HiddenChatsConfig.WifiRule rule : rules) {
            if (rule == null) continue;
            String ruleSsid = normalizeSsid(rule.ssid);
            if (ruleSsid.isEmpty() || !snapshot.ssid.equals(ruleSsid)) continue;
            if (matchBssid) {
                String ruleBssid = normalizeBssid(rule.bssid);
                if (!ruleBssid.isEmpty() && (snapshot.bssid.isEmpty() || !snapshot.bssid.equals(ruleBssid))) {
                    continue;
                }
            }
            return true;
        }
        return false;
    }

    public static LockDecision evaluateLockDecision(
            WifiSnapshot prev, WifiSnapshot cur, LockEvent event, HiddenChatsConfig.State cfg) {
        if (cfg == null || !cfg.enabled || !cfg.hasPinConfigured() || !cfg.wifiRulesEnabled) {
            return LockDecision.NORMAL;
        }
        if (matchesList(cur, cfg.wifiBlacklist, cfg.wifiMatchBssid)) {
            return LockDecision.LOCK_NOW;
        }
        boolean prevWl = matchesList(prev, cfg.wifiWhitelist, cfg.wifiMatchBssid);
        boolean curWl = matchesList(cur, cfg.wifiWhitelist, cfg.wifiMatchBssid);
        if (event == LockEvent.SCREEN_OFF) {
            return curWl && cfg.wifiWhitelistKeepOnScreenOff
                    ? LockDecision.KEEP_UNLOCKED
                    : LockDecision.NORMAL;
        }
        if (event == LockEvent.BACKGROUND) {
            return curWl && cfg.wifiWhitelistKeepOnBackground
                    ? LockDecision.KEEP_UNLOCKED
                    : LockDecision.NORMAL;
        }
        if (event == LockEvent.NETWORK_CHANGED || event == LockEvent.FOREGROUND_CHECK) {
            return prevWl && !curWl && cfg.wifiWhitelistLockOnDisconnect
                    ? LockDecision.LOCK_NOW
                    : LockDecision.NORMAL;
        }
        return LockDecision.NORMAL;
    }

    // -------------------------------------------------------------------------
    // Android ConnectivityManager / WifiManager adapter shell
    // -------------------------------------------------------------------------

    public static void init(Application app) {
        if (app == null) return;
        Context c = app.getApplicationContext();
        if (c == null) c = app;
        appContext = c;
        syncRegistration(c);
    }

    public static void syncRegistration(Context ctx) {
        Context c = resolveContext(ctx);
        if (c == null) return;
        appContext = c;
        boolean wantRegistered;
        try {
            HiddenChatsConfig.State cfg = HiddenChatsConfig.load(c);
            wantRegistered = cfg.enabled && cfg.hasPinConfigured() && cfg.wifiRulesEnabled;
        } catch (Throwable ignored) {
            wantRegistered = false;
        }
        synchronized (LOCK) {
            ConnectivityManager cm;
            try {
                cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            } catch (Throwable ignored) {
                return;
            }
            if (cm == null) return;
            if (!wantRegistered) {
                if (activeCallback != null) {
                    try {
                        cm.unregisterNetworkCallback(activeCallback);
                    } catch (Throwable ignored) {}
                    activeCallback = null;
                }
                return;
            }
            if (activeCallback != null) return;
            try {
                ConnectivityManager.NetworkCallback cb = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                        ? CallbackApi31.create(c, cm)
                        : createLegacyCallback(c, cm);
                NetworkRequest request = new NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                        .build();
                cm.registerNetworkCallback(request, cb);
                activeCallback = cb;
            } catch (Throwable ignored) {
                activeCallback = null;
            }
        }
    }

    public static WifiSnapshot getCurrentSnapshot(Context ctx) {
        Supplier<WifiSnapshot> supplier = testSnapshotSupplier;
        if (supplier != null) {
            WifiSnapshot s = supplier.get();
            return s != null ? s : WifiSnapshot.EMPTY;
        }
        Context c = resolveContext(ctx);
        if (c == null) return WifiSnapshot.EMPTY;
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return WifiSnapshot.EMPTY;
            Network active = cm.getActiveNetwork();
            if (active == null) return WifiSnapshot.EMPTY;
            NetworkCapabilities caps = cm.getNetworkCapabilities(active);
            if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                return WifiSnapshot.EMPTY;
            }
            return resolveSnapshotFromCapabilities(c, caps);
        } catch (Throwable ignored) {
            return WifiSnapshot.EMPTY;
        }
    }

    public static WifiStatus getStatus(Context ctx) {
        WifiSnapshot snap = getCurrentSnapshot(ctx);
        if (testSnapshotSupplier != null) {
            return new WifiStatus(snap, snap.readable, true, true);
        }
        Context c = resolveContext(ctx);
        if (c == null) {
            return new WifiStatus(WifiSnapshot.EMPTY, false, false, false);
        }
        boolean onWifi = false;
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                Network active = cm.getActiveNetwork();
                NetworkCapabilities caps = active != null ? cm.getNetworkCapabilities(active) : null;
                onWifi = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
            }
        } catch (Throwable ignored) {}
        boolean permGranted = false;
        try {
            permGranted = c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable ignored) {}
        boolean locationEnabled = false;
        try {
            LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
            if (lm != null) {
                locationEnabled = lm.isLocationEnabled();
            }
        } catch (Throwable ignored) {}
        return new WifiStatus(snap, onWifi, permGranted, locationEnabled);
    }

    static void setSnapshotSupplierForTest(Supplier<WifiSnapshot> supplier) {
        testSnapshotSupplier = supplier;
    }

    static void resetForTest() {
        testSnapshotSupplier = null;
        synchronized (LOCK) {
            activeCallback = null;
            appContext = null;
        }
    }

    private static Context resolveContext(Context ctx) {
        if (ctx != null) {
            Context app = ctx.getApplicationContext();
            return app != null ? app : ctx;
        }
        return appContext;
    }

    private static WifiSnapshot resolveSnapshotFromCapabilities(Context ctx, NetworkCapabilities caps) {
        WifiSnapshot fromCaps = WifiSnapshot.EMPTY;
        if (caps != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                Object transportInfo = caps.getTransportInfo();
                if (transportInfo instanceof WifiInfo) {
                    WifiInfo info = (WifiInfo) transportInfo;
                    fromCaps = new WifiSnapshot(info.getSSID(), info.getBSSID());
                }
            } catch (Throwable ignored) {}
        }
        if (fromCaps.readable && !fromCaps.bssid.isEmpty()) {
            return fromCaps;
        }
        WifiSnapshot fromMgr = readSnapshotFromWifiManager(ctx);
        if (!fromCaps.readable) {
            return fromMgr;
        }
        if (fromMgr.readable && fromCaps.ssid.equals(fromMgr.ssid) && !fromMgr.bssid.isEmpty()) {
            return fromMgr;
        }
        return fromCaps;
    }

    @SuppressWarnings("deprecation")
    private static WifiSnapshot readSnapshotFromWifiManager(Context ctx) {
        if (ctx == null) return WifiSnapshot.EMPTY;
        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm == null) return WifiSnapshot.EMPTY;
            WifiInfo info = wm.getConnectionInfo();
            if (info == null) return WifiSnapshot.EMPTY;
            return new WifiSnapshot(info.getSSID(), info.getBSSID());
        } catch (Throwable ignored) {
            return WifiSnapshot.EMPTY;
        }
    }

    private static void handleCapabilitiesChanged(Context ctx, NetworkCapabilities caps) {
        try {
            WifiSnapshot snapshot = resolveSnapshotFromCapabilities(ctx, caps);
            HiddenChatsSession.onWifiSnapshotChanged(snapshot);
        } catch (Throwable ignored) {}
    }

    private static void handleNetworkLost(Context ctx, ConnectivityManager cm, Network lostNetwork) {
        try {
            Network active = cm.getActiveNetwork();
            if (active == null || active.equals(lostNetwork)) {
                HiddenChatsSession.onWifiSnapshotChanged(WifiSnapshot.EMPTY);
                return;
            }
            NetworkCapabilities caps = cm.getNetworkCapabilities(active);
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                HiddenChatsSession.onWifiSnapshotChanged(resolveSnapshotFromCapabilities(ctx, caps));
            } else {
                HiddenChatsSession.onWifiSnapshotChanged(WifiSnapshot.EMPTY);
            }
        } catch (Throwable ignored) {}
    }

    private static ConnectivityManager.NetworkCallback createLegacyCallback(Context ctx, ConnectivityManager cm) {
        return new ConnectivityManager.NetworkCallback() {
            @Override
            public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                handleCapabilitiesChanged(ctx, caps);
            }

            @Override
            public void onLost(Network network) {
                handleNetworkLost(ctx, cm, network);
            }
        };
    }

    private static final class CallbackApi31 {
        private CallbackApi31() {}

        static ConnectivityManager.NetworkCallback create(Context ctx, ConnectivityManager cm) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                return createLegacyCallback(ctx, cm);
            }
            return new ConnectivityManager.NetworkCallback(
                    ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
                @Override
                public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                    handleCapabilitiesChanged(ctx, caps);
                }

                @Override
                public void onLost(Network network) {
                    handleNetworkLost(ctx, cm, network);
                }
            };
        }
    }
}
