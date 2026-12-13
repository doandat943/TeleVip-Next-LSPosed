package com.magiii.televipnext.features.connections;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class DownloadSpeedTest {

    @Test
    public void computeMaxCdnPartsSupportsFourGigabytePremiumDownloads() {
        assertEquals(8000, DownloadSpeed.computeMaxCdnParts(512 * 1024));
        assertEquals(4000, DownloadSpeed.computeMaxCdnParts(1024 * 1024));
        assertEquals(0, DownloadSpeed.computeMaxCdnParts(0));
        assertEquals(0, DownloadSpeed.computeMaxCdnParts(-1024));
    }
}
