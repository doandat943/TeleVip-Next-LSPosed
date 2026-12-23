package com.magiii.televipnext.settings;

import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.i18n.Keys;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ModuleEntryStealthTest {

    @Before
    public void setUp() {
        ModuleEntryStealth.resetTapStateForTests();
        ConfigManager.pauseTeleVipHooks = null;
        ConfigManager.hideModuleEntry = null;
    }

    @After
    public void tearDown() {
        ConfigManager.pauseTeleVipHooks = null;
        ConfigManager.hideModuleEntry = null;
    }

    @Test
    public void safeModeForcesModuleEntryVisibleEvenWhenStealthEnabled() {
        ConfigManager.hideModuleEntry = new ConfigItem(ConfigItem.SWITCH, Keys.HideModuleEntry, true, null);
        ConfigManager.pauseTeleVipHooks = new ConfigItem(ConfigItem.SWITCH, Keys.PauseTeleVipHooks, false, null);
        assertTrue(ModuleEntryStealth.isHidden());

        ConfigManager.pauseTeleVipHooks = new ConfigItem(ConfigItem.SWITCH, Keys.PauseTeleVipHooks, true, null);
        assertFalse(ModuleEntryStealth.isHidden());
    }

    @Test
    public void fiveRapidTapsTriggerReopenAndResetCounter() {
        long t = 10_000L;
        assertFalse(ModuleEntryStealth.recordSecretFooterTap(t));
        assertFalse(ModuleEntryStealth.recordSecretFooterTap(t + 200));
        assertFalse(ModuleEntryStealth.recordSecretFooterTap(t + 450));
        assertFalse(ModuleEntryStealth.recordSecretFooterTap(t + 700));
        assertTrue(ModuleEntryStealth.recordSecretFooterTap(t + 950));

        // Counter resets after triggering, so an immediate 6th tap does not re-trigger
        assertFalse(ModuleEntryStealth.recordSecretFooterTap(t + 1100));
    }

    @Test
    public void slowGapBetweenTapsResetsSequence() {
        long t = 20_000L;
        assertFalse(ModuleEntryStealth.recordSecretFooterTap(t));
        assertFalse(ModuleEntryStealth.recordSecretFooterTap(t + 300));
        assertFalse(ModuleEntryStealth.recordSecretFooterTap(t + 600));
        assertFalse(ModuleEntryStealth.recordSecretFooterTap(t + 900));

        // Exceeds SECRET_TAP_WINDOW_MS -> restarts at tap #1
        long afterGap = t + 900 + ModuleEntryStealth.SECRET_TAP_WINDOW_MS + 100;
        assertFalse(ModuleEntryStealth.recordSecretFooterTap(afterGap));
        assertFalse(ModuleEntryStealth.recordSecretFooterTap(afterGap + 200));
        assertFalse(ModuleEntryStealth.recordSecretFooterTap(afterGap + 400));
        assertFalse(ModuleEntryStealth.recordSecretFooterTap(afterGap + 600));
        assertTrue(ModuleEntryStealth.recordSecretFooterTap(afterGap + 800));
    }

    @Test
    public void openRootDeepLinkTokenParsesCleanly() {
        SettingsDeepLink.Target target = SettingsDeepLink.parseTarget("https://t.me/televipnext?setting=open");
        assertEquals(SettingsDeepLink.KEY_OPEN_ROOT, target.parentKey);
        assertFalse(target.hasOption());
    }
}
