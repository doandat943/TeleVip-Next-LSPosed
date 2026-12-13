package com.magiii.televipnext.features.connections;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CallPeerInfoHookTest {

    @Test
    public void callPeerInfoParsesP2pAndRelayDebugStrings() {
        String p2pDebug = "tgcalls 2.4.4\nSelected candidate: prflx 203.0.113.42:54321 -> 198.51.100.7:12000\nRTT: 42 ms\np2p: true";
        CallPeerInfoHook.CallInfo p2p = CallPeerInfoHook.parseDebugInfo(p2pDebug);
        assertTrue(p2p.isP2p);
        assertTrue(p2p.hasUsefulData());
        assertEquals(2, p2p.endpoints.size());
        assertTrue(p2p.endpoints.contains("203.0.113.42:54321"));
        assertEquals("42 ms", p2p.latencyMs);
        assertTrue(p2p.protocol.startsWith("tgcalls"));

        String relayDebug = "libtgvoip 2.7\nrelay endpoint 149.154.167.91:1400\nping=88ms\np2p: false";
        CallPeerInfoHook.CallInfo relay = CallPeerInfoHook.parseDebugInfo(relayDebug);
        assertFalse(relay.isP2p);
        assertEquals(1, relay.endpoints.size());
        assertEquals("149.154.167.91:1400", relay.endpoints.get(0));
        assertEquals("88 ms", relay.latencyMs);

        // Explicit p2p: true wins even when relay candidates appear in debug output
        String mixedP2p = "tgcalls 2.4.4\nrelay candidates: 2\np2p: true\n203.0.113.55:40000";
        CallPeerInfoHook.CallInfo mixed = CallPeerInfoHook.parseDebugInfo(mixedP2p);
        assertTrue(mixed.isP2p);
    }

    @Test
    public void isIgnorableLocalIpFiltersPrivateAndRetainsPublicEndpoints() {
        assertTrue(CallPeerInfoHook.isIgnorableLocalIp("10.0.0.1:443"));
        assertTrue(CallPeerInfoHook.isIgnorableLocalIp("172.16.5.1:3478"));
        assertTrue(CallPeerInfoHook.isIgnorableLocalIp("172.31.255.254"));
        assertTrue(CallPeerInfoHook.isIgnorableLocalIp("192.168.1.2:5000"));
        assertTrue(CallPeerInfoHook.isIgnorableLocalIp("100.64.1.1"));
        assertTrue(CallPeerInfoHook.isIgnorableLocalIp("100.127.255.1"));
        assertTrue(CallPeerInfoHook.isIgnorableLocalIp("169.254.1.1"));
        assertTrue(CallPeerInfoHook.isIgnorableLocalIp("127.0.0.1"));
        assertTrue(CallPeerInfoHook.isIgnorableLocalIp("0.0.0.0"));
        assertTrue(CallPeerInfoHook.isIgnorableLocalIp("224.0.0.1"));

        assertTrue(CallPeerInfoHook.isIgnorableLocalIp("fd12::1"));
        assertTrue(CallPeerInfoHook.isIgnorableLocalIp("fc00::1"));
        assertTrue(CallPeerInfoHook.isIgnorableLocalIp("fe80::1%wlan0"));
        assertTrue(CallPeerInfoHook.isIgnorableLocalIp("::1"));
        assertTrue(CallPeerInfoHook.isIgnorableLocalIp("::ffff:192.168.1.1"));

        assertFalse(CallPeerInfoHook.isIgnorableLocalIp("8.8.8.8:443"));
        assertFalse(CallPeerInfoHook.isIgnorableLocalIp("172.32.0.1"));
        assertFalse(CallPeerInfoHook.isIgnorableLocalIp("100.128.0.1"));
        assertFalse(CallPeerInfoHook.isIgnorableLocalIp("[2606:4700::1]:599"));
        assertFalse(CallPeerInfoHook.isIgnorableLocalIp("2001:4860:4860::8888"));
    }
}
