package com.magiii.televipnext.features.connections.proxy;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ProxyVpnAndPresetsTest {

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
}
