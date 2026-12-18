package com.magiii.televipnext.features.connections.proxy;

import android.content.SharedPreferences;

import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ProxyVpnGuardTest {

    @Test
    public void proxyVpnGuardStateMachinePausesAndRestoresCleanly() {
        // VPN connects while proxy is active -> PAUSE_PROXY
        assertEquals(ProxyVpnGuard.Transition.PAUSE_PROXY,
                ProxyVpnGuard.computeTransition(true, true, true, false));
        // VPN connects while proxy was already OFF -> NO_OP
        assertEquals(ProxyVpnGuard.Transition.NO_OP,
                ProxyVpnGuard.computeTransition(true, true, false, false));
        // VPN disconnects after we paused proxy -> RESTORE_PROXY
        assertEquals(ProxyVpnGuard.Transition.RESTORE_PROXY,
                ProxyVpnGuard.computeTransition(true, false, false, true));
        // VPN disconnects when we never paused -> NO_OP
        assertEquals(ProxyVpnGuard.Transition.NO_OP,
                ProxyVpnGuard.computeTransition(true, false, false, false));
        // Feature toggled off while paused -> RESTORE_PROXY
        assertEquals(ProxyVpnGuard.Transition.RESTORE_PROXY,
                ProxyVpnGuard.computeTransition(false, true, false, true));
    }

    @SuppressWarnings("unused")
    private static final class MockProxyData {
        final String host;

        MockProxyData(String host) {
            this.host = host;
        }

        static MockProxyData c(SharedPreferences prefs) {
            String ip = prefs != null ? prefs.getString("proxy_ip", "") : "";
            return (ip != null && !ip.isEmpty()) ? new MockProxyData(ip) : null;
        }
    }

    @SuppressWarnings("unused")
    private static final class MockProxyInfo {
        final MockProxyData a;

        MockProxyInfo(MockProxyData a) {
            this.a = a;
        }
    }

    @SuppressWarnings("unused")
    private static final class MockSharedConfig {
        static MockProxyInfo w1;
    }

    @SuppressWarnings("unused")
    private static final class MockConnectionsManager {
        static Boolean lastEnabled;
        static MockProxyData lastProxyData;

        static void setProxySettings(boolean enabled, MockProxyData data) {
            lastEnabled = enabled;
            lastProxyData = data;
        }
    }

    private static SharedPreferences fakePrefsWithIp(String ip) {
        return (SharedPreferences) Proxy.newProxyInstance(
                SharedPreferences.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.class},
                (p, m, args) -> {
                    if ("getString".equals(m.getName()) && args != null && "proxy_ip".equals(args[0])) {
                        return ip;
                    }
                    return null;
                });
    }

    @Test
    public void applyNativeProxySettingsUnwrapsProxyInfoToProxyDataAndSupportsColdStartFromPrefs() {
        ClientObfuscationData prev = ObfuscationManager.peekCurrent();
        try {
            Map<String, String> fields = new LinkedHashMap<>();
            fields.put("SharedConfig#currentProxy", "w1");
            fields.put("ProxyInfo#proxy", "a");
            Map<String, String> methods = new LinkedHashMap<>();
            methods.put("ProxyData#fromSharedPreferences", "c");
            methods.put("ConnectionsManager#setProxySettings", "setProxySettings");
            ObfuscationManager.setCurrentForTest(ClientObfuscationData.fromMaps(null, fields, methods, null));

            MockProxyData activeData = new MockProxyData("1.2.3.4");
            MockSharedConfig.w1 = new MockProxyInfo(activeData);
            MockConnectionsManager.lastEnabled = null;
            MockConnectionsManager.lastProxyData = null;

            // Pause passes (false, null)
            assertTrue(ProxyVpnGuard.applyNativeProxySettings(
                    MockConnectionsManager.class, MockSharedConfig.class, null, false));
            assertEquals(Boolean.FALSE, MockConnectionsManager.lastEnabled);
            assertNull(MockConnectionsManager.lastProxyData);

            // Restore unwraps SharedConfig.w1 (ProxyInfo) -> w1.a (ProxyData)
            assertTrue(ProxyVpnGuard.applyNativeProxySettings(
                    MockConnectionsManager.class, MockSharedConfig.class, null, true));
            assertEquals(Boolean.TRUE, MockConnectionsManager.lastEnabled);
            assertSame(activeData, MockConnectionsManager.lastProxyData);

            // Cold start when currentProxy == null falls back to ProxyData.fromSharedPreferences(mainconfig)
            MockSharedConfig.w1 = null;
            MockConnectionsManager.lastEnabled = null;
            MockConnectionsManager.lastProxyData = null;
            assertTrue(ProxyVpnGuard.applyNativeProxySettings(
                    MockConnectionsManager.class, MockSharedConfig.class, fakePrefsWithIp("9.8.7.6"), true));
            assertEquals(Boolean.TRUE, MockConnectionsManager.lastEnabled);
            assertEquals("9.8.7.6", MockConnectionsManager.lastProxyData.host);

            // Fails closed when neither currentProxy nor mainconfig has a proxy
            assertFalse(ProxyVpnGuard.applyNativeProxySettings(
                    MockConnectionsManager.class, MockSharedConfig.class, fakePrefsWithIp(""), true));
        } finally {
            MockSharedConfig.w1 = null;
            ObfuscationManager.setCurrentForTest(prev);
        }
    }
}
