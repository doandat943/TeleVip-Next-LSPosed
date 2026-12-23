package com.magiii.televipnext.features.connections.proxy;

import static org.junit.Assert.assertEquals;

import org.junit.After;
import org.junit.Test;

public class ProxyScraperStorePerfTest {

    @After
    public void tearDown() {
        ProxyScraperStore.invalidateDeadProxyCountCache();
    }

    @Test
    public void deadProxyCountCacheHitAndInvalidation() {
        ProxyScraperStore.setDeadProxyCountCacheForTest(7, 5_000_000_000L);
        assertEquals(7, ProxyScraperStore.countDeadProxies());
        assertEquals(7, ProxyScraperStore.getDeadProxyCountCacheForTest());

        ProxyScraperStore.invalidateDeadProxyCountCache();
        // Without Telegram host classes loaded in JVM test, countDeadProxies returns 0
        assertEquals(0, ProxyScraperStore.countDeadProxies());
    }
}
