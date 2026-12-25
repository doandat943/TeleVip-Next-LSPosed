package com.magiii.televipnext.ui;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TeleVipLauncherContractTest {

    @Test
    public void parseActionAcceptsExactActionsAndRejectsInvalidInputs() {
        assertEquals(TeleVipLauncherContract.Action.OPEN_SETTINGS,
                TeleVipLauncherContract.parseAction(TeleVipLauncherContract.ACTION_OPEN_SETTINGS));
        assertEquals(TeleVipLauncherContract.Action.ENABLE_SAFE_MODE,
                TeleVipLauncherContract.parseAction(TeleVipLauncherContract.ACTION_ENABLE_SAFE_MODE));
        assertEquals(TeleVipLauncherContract.Action.DISABLE_SAFE_MODE,
                TeleVipLauncherContract.parseAction(TeleVipLauncherContract.ACTION_DISABLE_SAFE_MODE));
        assertEquals(TeleVipLauncherContract.Action.OPEN_BUG_REPORT,
                TeleVipLauncherContract.parseAction(TeleVipLauncherContract.ACTION_OPEN_BUG_REPORT));

        assertEquals(TeleVipLauncherContract.Action.NONE, TeleVipLauncherContract.parseAction(null));
        assertEquals(TeleVipLauncherContract.Action.NONE, TeleVipLauncherContract.parseAction(""));
        assertEquals(TeleVipLauncherContract.Action.NONE, TeleVipLauncherContract.parseAction("OPEN_SETTINGS"));
        assertEquals(TeleVipLauncherContract.Action.NONE, TeleVipLauncherContract.parseAction("factory_reset"));
    }

    @Test
    public void requiresColdRestartReflectsProcessStartupPauseState() {
        assertTrue(TeleVipLauncherContract.requiresColdRestartForSafeModeChange(false, true));
        assertTrue(TeleVipLauncherContract.requiresColdRestartForSafeModeChange(true, false));
        assertFalse(TeleVipLauncherContract.requiresColdRestartForSafeModeChange(true, true));
        assertFalse(TeleVipLauncherContract.requiresColdRestartForSafeModeChange(false, false));
    }

    @Test
    public void isLauncherAliasEnabledRequiresExplicitEnabledState() {
        assertFalse(TeleVipLauncherContract.isLauncherAliasEnabled(0));
        assertFalse(TeleVipLauncherContract.isLauncherAliasEnabled(2));
        assertTrue(TeleVipLauncherContract.isLauncherAliasEnabled(TeleVipLauncherContract.COMPONENT_STATE_ENABLED));
    }

    @Test
    public void formatClientDisplayTitleIncludesVariantOnlyWhenPresent() {
        assertEquals("Telegram", TeleVipLauncherContract.formatClientDisplayTitle("Telegram", ""));
        assertEquals("Telegram", TeleVipLauncherContract.formatClientDisplayTitle("Telegram", null));
        assertEquals("Telegram (Beta)", TeleVipLauncherContract.formatClientDisplayTitle("Telegram", "Beta"));
        assertEquals("Nagram X", TeleVipLauncherContract.formatClientDisplayTitle(" Nagram X ", "   "));
    }

    @Test
    public void sortClientsOrdersOfficialFirstThenAlphabetically() {
        List<TeleVipLauncherContract.ClientEntry> input = Arrays.asList(
                new TeleVipLauncherContract.ClientEntry("org.forkgram.messenger", "Forkgram", "", false, "13.2"),
                new TeleVipLauncherContract.ClientEntry("com.exteragram.messenger", "exteraGram", "", false, "13.2"),
                new TeleVipLauncherContract.ClientEntry("org.telegram.messenger.web", "Telegram", "Web", true, "13.4"),
                new TeleVipLauncherContract.ClientEntry("org.telegram.messenger", "Telegram", "", true, "13.4"),
                null
        );

        List<TeleVipLauncherContract.ClientEntry> sorted = TeleVipLauncherContract.sortClients(input);
        assertEquals(4, sorted.size());
        assertEquals("org.telegram.messenger", sorted.get(0).packageName);
        assertEquals("org.telegram.messenger.web", sorted.get(1).packageName);
        assertEquals("com.exteragram.messenger", sorted.get(2).packageName);
        assertEquals("org.forkgram.messenger", sorted.get(3).packageName);
    }
}
