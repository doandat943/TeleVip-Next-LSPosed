package com.magiii.televipnext.features.connections;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class DownloadSpeedTest {

    @Test
    public void computeMaxCdnPartsSupportsFourGigabytePremiumDownloads() {
        assertEquals(16000, DownloadSpeed.computeMaxCdnParts(256 * 1024));
        assertEquals(8000, DownloadSpeed.computeMaxCdnParts(512 * 1024));
        assertEquals(4000, DownloadSpeed.computeMaxCdnParts(1024 * 1024));
        assertEquals(0, DownloadSpeed.computeMaxCdnParts(0));
        assertEquals(0, DownloadSpeed.computeMaxCdnParts(-1024));
    }

    @Test
    public void modePoliciesAndByteBudgetFlagStrippingWorkAcrossConnectionIndices() {
        assertEquals(4, DownloadSpeed.BOOST_CONNECTIONS_COUNT);
        assertEquals(256 * 1024, DownloadSpeed.chunkSizeForMode(DownloadSpeed.MODE_FAST));
        assertEquals(512 * 1024, DownloadSpeed.chunkSizeForMode(DownloadSpeed.MODE_ULTRA));
        assertEquals(8, DownloadSpeed.maxRequestsForMode(DownloadSpeed.MODE_FAST));
        assertEquals(12, DownloadSpeed.maxRequestsForMode(DownloadSpeed.MODE_ULTRA));
        // Empirically tuned ceilings: 2 MB window for Fast, 6 MB window for Ultra across 4 connections
        assertEquals(2 * 1024 * 1024,
                DownloadSpeed.chunkSizeForMode(DownloadSpeed.MODE_FAST)
                        * DownloadSpeed.maxRequestsForMode(DownloadSpeed.MODE_FAST));
        assertEquals(6 * 1024 * 1024,
                DownloadSpeed.chunkSizeForMode(DownloadSpeed.MODE_ULTRA)
                        * DownloadSpeed.maxRequestsForMode(DownloadSpeed.MODE_ULTRA));

        int baseFlags = 0x10 | DownloadSpeed.FLAG_BYTE_BUDGET;
        // Download connection with index 0 and index 5 in upper 16 bits strips FLAG_BYTE_BUDGET when boosted
        assertEquals(0x10, DownloadSpeed.stripByteBudgetFlag(baseFlags, DownloadSpeed.CONNECTION_TYPE_DOWNLOAD, DownloadSpeed.MODE_FAST));
        assertEquals(0x10, DownloadSpeed.stripByteBudgetFlag(baseFlags, (5 << 16) | DownloadSpeed.CONNECTION_TYPE_DOWNLOAD, DownloadSpeed.MODE_ULTRA));
        // MODE_OFF and non-download connections (generic=1, upload=4) keep flags untouched
        assertEquals(baseFlags, DownloadSpeed.stripByteBudgetFlag(baseFlags, DownloadSpeed.CONNECTION_TYPE_DOWNLOAD, DownloadSpeed.MODE_OFF));
        assertEquals(baseFlags, DownloadSpeed.stripByteBudgetFlag(baseFlags, 1, DownloadSpeed.MODE_ULTRA));
        assertEquals(baseFlags, DownloadSpeed.stripByteBudgetFlag(baseFlags, (2 << 16) | 4, DownloadSpeed.MODE_ULTRA));
    }
}
