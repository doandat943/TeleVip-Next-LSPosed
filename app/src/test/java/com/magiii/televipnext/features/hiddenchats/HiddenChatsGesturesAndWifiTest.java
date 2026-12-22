package com.magiii.televipnext.features.hiddenchats;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HiddenChatsGesturesAndWifiTest {

    private static HiddenChatsConfig.State enabledState() {
        HiddenChatsConfig.State st = new HiddenChatsConfig.State();
        String[] real = HiddenChatsConfig.hashPin("2468");
        st.pinHash = real[0];
        st.pinSalt = real[1];
        st.enabled = true;
        return st;
    }

    @Test
    public void configNormalizeClampsTapSettingsSanitizesWifiRulesAndDeepCopies() {
        HiddenChatsConfig.State raw = enabledState();
        raw.triggerSecretTapCount = 99;
        raw.triggerSecretTapMode = 42;
        raw.wifiWhitelist = Arrays.asList(
                new HiddenChatsConfig.WifiRule(" \"HomeWiFi\" ", "AA:BB:CC:DD:EE:01"),
                new HiddenChatsConfig.WifiRule("HomeWiFi", "aa:bb:cc:dd:ee:01"),
                new HiddenChatsConfig.WifiRule("HomeWiFi", "aa:bb:cc:dd:ee:02"),
                new HiddenChatsConfig.WifiRule("<unknown ssid>", "aa:bb:cc:dd:ee:03"),
                new HiddenChatsConfig.WifiRule("\"0x\"", "aa:bb:cc:dd:ee:04"),
                new HiddenChatsConfig.WifiRule("   ", "aa:bb:cc:dd:ee:05"),
                new HiddenChatsConfig.WifiRule("Cafe", "02:00:00:00:00:00"),
                new HiddenChatsConfig.WifiRule("Office", "00:00:00:00:00:00"),
                null
        );
        raw.wifiBlacklist = Collections.singletonList(
                new HiddenChatsConfig.WifiRule(" \"PublicNet\" ", "11:22:33:44:55:66")
        );

        HiddenChatsConfig.State norm = HiddenChatsConfig.normalize(raw);
        assertEquals(HiddenChatsConfig.MAX_SECRET_TAP_COUNT, norm.triggerSecretTapCount);
        assertEquals(HiddenChatsConfig.SECRET_TAP_MODE_PIN, norm.triggerSecretTapMode);
        assertEquals(4, norm.wifiWhitelist.size());
        assertEquals("HomeWiFi", norm.wifiWhitelist.get(0).ssid);
        assertEquals("aa:bb:cc:dd:ee:01", norm.wifiWhitelist.get(0).bssid);
        assertEquals("HomeWiFi", norm.wifiWhitelist.get(1).ssid);
        assertEquals("aa:bb:cc:dd:ee:02", norm.wifiWhitelist.get(1).bssid);
        assertEquals("Cafe", norm.wifiWhitelist.get(2).ssid);
        assertEquals("", norm.wifiWhitelist.get(2).bssid);
        assertEquals("Office", norm.wifiWhitelist.get(3).ssid);
        assertEquals("", norm.wifiWhitelist.get(3).bssid);
        assertEquals(1, norm.wifiBlacklist.size());
        assertEquals("PublicNet", norm.wifiBlacklist.get(0).ssid);
        assertEquals("11:22:33:44:55:66", norm.wifiBlacklist.get(0).bssid);

        raw.triggerSecretTapCount = 0;
        raw.triggerSecretTapMode = HiddenChatsConfig.SECRET_TAP_MODE_DIRECT;
        HiddenChatsConfig.State low = HiddenChatsConfig.normalize(raw);
        assertEquals(HiddenChatsConfig.MIN_SECRET_TAP_COUNT, low.triggerSecretTapCount);
        assertEquals(HiddenChatsConfig.SECRET_TAP_MODE_DIRECT, low.triggerSecretTapMode);

        // Mutating copy must not affect original lists or rule objects
        HiddenChatsConfig.State copy = norm.copy();
        copy.wifiWhitelist.get(0).ssid = "Changed";
        copy.wifiBlacklist.clear();
        assertEquals("HomeWiFi", norm.wifiWhitelist.get(0).ssid);
        assertEquals(1, norm.wifiBlacklist.size());
    }

    @Test
    public void tapDetectorHandlesSecretTapModesGapTimeoutClockSkewAndDoubleTapHide() {
        HiddenChatsTapDetector detector = new HiddenChatsTapDetector();
        HiddenChatsConfig.State cfg = enabledState();
        cfg.triggerSecretTapEnabled = true;
        cfg.triggerSecretTapCount = 3;
        cfg.triggerSecretTapMode = HiddenChatsConfig.SECRET_TAP_MODE_PIN;
        cfg.hideOnTitleDoubleTap = true;

        // PIN mode triggers on exact tap count and resets
        assertEquals(HiddenChatsTapDetector.Action.NONE, detector.onTap(1_000L, false, cfg));
        assertEquals(HiddenChatsTapDetector.Action.NONE, detector.onTap(1_650L, false, cfg));
        assertEquals(HiddenChatsTapDetector.Action.OPEN_VAULT_PIN, detector.onTap(2_300L, false, cfg));
        assertEquals(HiddenChatsTapDetector.Action.NONE, detector.onTap(2_400L, false, cfg));

        // Gap > 650ms resets sequence
        assertEquals(HiddenChatsTapDetector.Action.NONE, detector.onTap(3_051L, false, cfg));
        assertEquals(HiddenChatsTapDetector.Action.NONE, detector.onTap(3_400L, false, cfg));
        assertEquals(HiddenChatsTapDetector.Action.NONE, detector.onTap(4_100L, false, cfg)); // gap 700ms -> count=1
        assertEquals(HiddenChatsTapDetector.Action.NONE, detector.onTap(4_400L, false, cfg)); // count=2

        // Negative clock delta resets safely to fresh tap count=1
        cfg.triggerSecretTapMode = HiddenChatsConfig.SECRET_TAP_MODE_DIRECT;
        assertEquals(HiddenChatsTapDetector.Action.NONE, detector.onTap(4_000L, false, cfg)); // skew -> count=1
        assertEquals(HiddenChatsTapDetector.Action.NONE, detector.onTap(4_200L, false, cfg)); // count=2
        assertEquals(HiddenChatsTapDetector.Action.OPEN_VAULT_DIRECT, detector.onTap(4_400L, false, cfg));

        // Secret tap does not fire while unlocked; double-tap hide fires only within 350ms
        assertEquals(HiddenChatsTapDetector.Action.NONE, detector.onTap(5_000L, true, cfg));
        assertEquals(HiddenChatsTapDetector.Action.NONE, detector.onTap(5_351L, true, cfg)); // too slow -> fresh tap
        assertEquals(HiddenChatsTapDetector.Action.LOCK_NOW, detector.onTap(5_701L, true, cfg)); // exactly 350ms

        // Double-tap hide disabled -> no lock; disabled secret tap -> no unlock
        cfg.hideOnTitleDoubleTap = false;
        assertEquals(HiddenChatsTapDetector.Action.NONE, detector.onTap(6_000L, true, cfg));
        assertEquals(HiddenChatsTapDetector.Action.NONE, detector.onTap(6_100L, true, cfg));
        cfg.triggerSecretTapEnabled = false;
        cfg.triggerSecretTapCount = 2;
        assertEquals(HiddenChatsTapDetector.Action.NONE, detector.onTap(7_000L, false, cfg));
        assertEquals(HiddenChatsTapDetector.Action.NONE, detector.onTap(7_100L, false, cfg));

        // Vault disabled -> always NONE
        cfg.triggerSecretTapEnabled = true;
        cfg.enabled = false;
        assertEquals(HiddenChatsTapDetector.Action.NONE, detector.onTap(8_000L, false, cfg));
        assertEquals(HiddenChatsTapDetector.Action.NONE, detector.onTap(8_100L, false, cfg));
    }

    @Test
    public void wifiPolicyFailsClosedEnforcesBlacklistPrecedenceAndRespectsBssidAndFlags() {
        HiddenChatsConfig.State cfg = enabledState();
        cfg.wifiRulesEnabled = true;
        cfg.wifiWhitelist = Collections.singletonList(
                new HiddenChatsConfig.WifiRule("Home", "aa:bb:cc:dd:ee:01"));
        cfg.wifiBlacklist = Collections.singletonList(
                new HiddenChatsConfig.WifiRule("Airport", "11:22:33:44:55:00"));

        HiddenChatsWifiMonitor.WifiSnapshot homeExact =
                new HiddenChatsWifiMonitor.WifiSnapshot("Home", "AA:BB:CC:DD:EE:01");
        HiddenChatsWifiMonitor.WifiSnapshot homeOtherAp =
                new HiddenChatsWifiMonitor.WifiSnapshot("Home", "aa:bb:cc:dd:ee:99");
        HiddenChatsWifiMonitor.WifiSnapshot homeNoBssid =
                new HiddenChatsWifiMonitor.WifiSnapshot("Home", "02:00:00:00:00:00");
        HiddenChatsWifiMonitor.WifiSnapshot unknown =
                new HiddenChatsWifiMonitor.WifiSnapshot("<unknown ssid>", "aa:bb:cc:dd:ee:01");
        HiddenChatsWifiMonitor.WifiSnapshot airport =
                new HiddenChatsWifiMonitor.WifiSnapshot("Airport", "11:22:33:44:55:00");

        // Fail closed on unreadable SSID / null / empty
        assertFalse(HiddenChatsWifiMonitor.matchesList(unknown, cfg.wifiWhitelist, false));
        assertFalse(HiddenChatsWifiMonitor.matchesList(null, cfg.wifiWhitelist, false));
        assertFalse(HiddenChatsWifiMonitor.matchesList(HiddenChatsWifiMonitor.WifiSnapshot.EMPTY, cfg.wifiWhitelist, false));

        // matchBssid=false ignores BSSID mismatch; matchBssid=true rejects mismatch and unreadable BSSID
        assertTrue(HiddenChatsWifiMonitor.matchesList(homeOtherAp, cfg.wifiWhitelist, false));
        assertTrue(HiddenChatsWifiMonitor.matchesList(homeNoBssid, cfg.wifiWhitelist, false));
        assertFalse(HiddenChatsWifiMonitor.matchesList(homeOtherAp, cfg.wifiWhitelist, true));
        assertFalse(HiddenChatsWifiMonitor.matchesList(homeNoBssid, cfg.wifiWhitelist, true));
        assertTrue(HiddenChatsWifiMonitor.matchesList(homeExact, cfg.wifiWhitelist, true));

        // Blacklist locks on every event even if also whitelisted
        HiddenChatsConfig.State both = cfg.copy();
        both.wifiBlacklist = Collections.singletonList(new HiddenChatsConfig.WifiRule("Home", ""));
        for (HiddenChatsWifiMonitor.LockEvent ev : HiddenChatsWifiMonitor.LockEvent.values()) {
            assertEquals(HiddenChatsWifiMonitor.LockDecision.LOCK_NOW,
                    HiddenChatsWifiMonitor.evaluateLockDecision(homeExact, homeExact, ev, both));
        }
        assertEquals(HiddenChatsWifiMonitor.LockDecision.LOCK_NOW,
                HiddenChatsWifiMonitor.evaluateLockDecision(homeExact, airport, HiddenChatsWifiMonitor.LockEvent.SCREEN_OFF, cfg));

        // Whitelist keeps unlocked on SCREEN_OFF and BACKGROUND only when respective flag is enabled
        assertEquals(HiddenChatsWifiMonitor.LockDecision.KEEP_UNLOCKED,
                HiddenChatsWifiMonitor.evaluateLockDecision(homeExact, homeExact, HiddenChatsWifiMonitor.LockEvent.SCREEN_OFF, cfg));
        assertEquals(HiddenChatsWifiMonitor.LockDecision.KEEP_UNLOCKED,
                HiddenChatsWifiMonitor.evaluateLockDecision(homeExact, homeExact, HiddenChatsWifiMonitor.LockEvent.BACKGROUND, cfg));
        cfg.wifiWhitelistKeepOnScreenOff = false;
        cfg.wifiWhitelistKeepOnBackground = false;
        assertEquals(HiddenChatsWifiMonitor.LockDecision.NORMAL,
                HiddenChatsWifiMonitor.evaluateLockDecision(homeExact, homeExact, HiddenChatsWifiMonitor.LockEvent.SCREEN_OFF, cfg));
        assertEquals(HiddenChatsWifiMonitor.LockDecision.NORMAL,
                HiddenChatsWifiMonitor.evaluateLockDecision(homeExact, homeExact, HiddenChatsWifiMonitor.LockEvent.BACKGROUND, cfg));

        // Leaving whitelist locks only when wifiWhitelistLockOnDisconnect=true
        assertEquals(HiddenChatsWifiMonitor.LockDecision.LOCK_NOW,
                HiddenChatsWifiMonitor.evaluateLockDecision(homeExact, unknown, HiddenChatsWifiMonitor.LockEvent.NETWORK_CHANGED, cfg));
        assertEquals(HiddenChatsWifiMonitor.LockDecision.LOCK_NOW,
                HiddenChatsWifiMonitor.evaluateLockDecision(homeExact, HiddenChatsWifiMonitor.WifiSnapshot.EMPTY,
                        HiddenChatsWifiMonitor.LockEvent.FOREGROUND_CHECK, cfg));
        cfg.wifiWhitelistLockOnDisconnect = false;
        assertEquals(HiddenChatsWifiMonitor.LockDecision.NORMAL,
                HiddenChatsWifiMonitor.evaluateLockDecision(homeExact, unknown, HiddenChatsWifiMonitor.LockEvent.NETWORK_CHANGED, cfg));

        // wifiRulesEnabled=false always yields NORMAL
        cfg.wifiRulesEnabled = false;
        assertEquals(HiddenChatsWifiMonitor.LockDecision.NORMAL,
                HiddenChatsWifiMonitor.evaluateLockDecision(homeExact, airport, HiddenChatsWifiMonitor.LockEvent.SCREEN_OFF, cfg));
    }

    @Test
    public void sessionLifecycleAppliesWifiWhitelistBlacklistAndDisconnectRules() {
        HiddenChatsSession.resetForTest();
        try {
            AtomicReference<HiddenChatsWifiMonitor.WifiSnapshot> currentWifi =
                    new AtomicReference<>(new HiddenChatsWifiMonitor.WifiSnapshot("Home", "aa:bb:cc:dd:ee:01"));
            HiddenChatsWifiMonitor.setSnapshotSupplierForTest(currentWifi::get);

            HiddenChatsConfig.State cfg = enabledState();
            cfg.wifiRulesEnabled = true;
            cfg.autoLockSeconds = 10;
            cfg.wifiWhitelistKeepOnScreenOff = true;
            cfg.wifiWhitelistKeepOnBackground = true;
            cfg.wifiWhitelistLockOnDisconnect = true;
            cfg.wifiWhitelist = Collections.singletonList(new HiddenChatsConfig.WifiRule("Home", ""));
            cfg.wifiBlacklist = Collections.singletonList(new HiddenChatsConfig.WifiRule("Cafe", ""));
            HiddenChatsConfig.save(cfg);

            // Screen-off on whitelisted Wi-Fi stays unlocked
            HiddenChatsSession.setMonotonicNowMsForTest(10_000L);
            HiddenChatsSession.markUnlocked(false);
            HiddenChatsSession.onScreenOff();
            assertTrue(HiddenChatsSession.isUnlocked());

            // Screen-off locks when flag is false
            cfg.wifiWhitelistKeepOnScreenOff = false;
            HiddenChatsConfig.save(cfg);
            HiddenChatsSession.onScreenOff();
            assertFalse(HiddenChatsSession.isUnlocked());

            // Screen-off locks when unreadable even if keepOnScreenOff is true
            cfg.wifiWhitelistKeepOnScreenOff = true;
            HiddenChatsConfig.save(cfg);
            currentWifi.set(new HiddenChatsWifiMonitor.WifiSnapshot("<unknown ssid>", ""));
            HiddenChatsSession.markUnlocked(false);
            HiddenChatsSession.onScreenOff();
            assertFalse(HiddenChatsSession.isUnlocked());

            // Background on whitelisted Wi-Fi skips auto-lock timer
            currentWifi.set(new HiddenChatsWifiMonitor.WifiSnapshot("Home", "aa:bb:cc:dd:ee:01"));
            HiddenChatsSession.setMonotonicNowMsForTest(20_000L);
            HiddenChatsSession.markUnlocked(false);
            HiddenChatsSession.onAppEnteredBackground();
            HiddenChatsSession.setMonotonicNowMsForTest(60_000L);
            HiddenChatsSession.onForegroundCheck();
            assertTrue(HiddenChatsSession.isUnlocked());

            // Background off whitelist arms auto-lock timer and locks after elapsed window
            currentWifi.set(new HiddenChatsWifiMonitor.WifiSnapshot("Office", "22:33:44:55:66:77"));
            HiddenChatsSession.setMonotonicNowMsForTest(70_000L);
            HiddenChatsSession.markUnlocked(false);
            HiddenChatsSession.onAppEnteredBackground();
            assertTrue(HiddenChatsSession.isUnlocked());
            HiddenChatsSession.setMonotonicNowMsForTest(80_000L);
            HiddenChatsSession.onForegroundCheck();
            assertFalse(HiddenChatsSession.isUnlocked());

            // Disconnect via onWifiSnapshotChanged locks when flag true, stays unlocked when false
            currentWifi.set(new HiddenChatsWifiMonitor.WifiSnapshot("Home", "aa:bb:cc:dd:ee:01"));
            HiddenChatsSession.markUnlocked(false);
            HiddenChatsSession.onWifiSnapshotChanged(HiddenChatsWifiMonitor.WifiSnapshot.EMPTY);
            assertFalse(HiddenChatsSession.isUnlocked());

            cfg.wifiWhitelistLockOnDisconnect = false;
            HiddenChatsConfig.save(cfg);
            currentWifi.set(new HiddenChatsWifiMonitor.WifiSnapshot("Home", "aa:bb:cc:dd:ee:01"));
            HiddenChatsSession.markUnlocked(false);
            currentWifi.set(HiddenChatsWifiMonitor.WifiSnapshot.EMPTY);
            HiddenChatsSession.onWifiSnapshotChanged(HiddenChatsWifiMonitor.WifiSnapshot.EMPTY);
            assertTrue(HiddenChatsSession.isUnlocked());

            // Disconnect via onForegroundCheck locks when flag true
            cfg.wifiWhitelistLockOnDisconnect = true;
            HiddenChatsConfig.save(cfg);
            currentWifi.set(new HiddenChatsWifiMonitor.WifiSnapshot("Home", "aa:bb:cc:dd:ee:01"));
            HiddenChatsSession.markUnlocked(false);
            currentWifi.set(HiddenChatsWifiMonitor.WifiSnapshot.EMPTY);
            HiddenChatsSession.onForegroundCheck();
            assertFalse(HiddenChatsSession.isUnlocked());

            // Blacklisted Wi-Fi locks immediately via both onWifiSnapshotChanged and onForegroundCheck
            currentWifi.set(new HiddenChatsWifiMonitor.WifiSnapshot("Home", "aa:bb:cc:dd:ee:01"));
            HiddenChatsSession.markUnlocked(false);
            HiddenChatsSession.onWifiSnapshotChanged(new HiddenChatsWifiMonitor.WifiSnapshot("Cafe", ""));
            assertFalse(HiddenChatsSession.isUnlocked());

            HiddenChatsSession.markUnlocked(false);
            currentWifi.set(new HiddenChatsWifiMonitor.WifiSnapshot("Cafe", ""));
            HiddenChatsSession.onForegroundCheck();
            assertFalse(HiddenChatsSession.isUnlocked());
        } finally {
            HiddenChatsSession.resetForTest();
            HiddenChatsConfig.save(new HiddenChatsConfig.State());
        }
    }
}
