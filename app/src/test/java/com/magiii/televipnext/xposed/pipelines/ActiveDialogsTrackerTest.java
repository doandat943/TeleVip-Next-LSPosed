package com.magiii.televipnext.xposed.pipelines;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ActiveDialogsTrackerTest {

    @Before
    public void setUp() {
        ActiveDialogsTracker.clearForTests();
    }

    @After
    public void tearDown() {
        ActiveDialogsTracker.clearForTests();
    }

    @Test
    public void recordsAndRemovesLiveFragmentsByType() {
        Object dialogs = new Object();
        Object mainTabs = new Object();
        Object settings = new Object();
        Object profile = new Object();
        Object chat = new Object();

        ActiveDialogsTracker.recordDialogs(dialogs);
        ActiveDialogsTracker.recordMainTabs(mainTabs);
        ActiveDialogsTracker.recordSettings(settings);
        ActiveDialogsTracker.recordProfile(profile, null);
        ActiveDialogsTracker.recordChat(chat, null);

        assertEquals(1, ActiveDialogsTracker.getLiveDialogs().size());
        assertSame(dialogs, ActiveDialogsTracker.getLiveDialogs().get(0));
        assertEquals(1, ActiveDialogsTracker.getLiveMainTabs().size());
        assertSame(mainTabs, ActiveDialogsTracker.getLiveMainTabs().get(0));
        assertEquals(1, ActiveDialogsTracker.getLiveSettings().size());
        assertSame(settings, ActiveDialogsTracker.getLiveSettings().get(0));
        assertEquals(1, ActiveDialogsTracker.getLiveProfiles().size());
        assertSame(profile, ActiveDialogsTracker.getLiveProfiles().get(0));
        assertEquals(1, ActiveDialogsTracker.getLiveChats().size());
        assertSame(chat, ActiveDialogsTracker.getLiveChats().get(0));

        List<Map.Entry<Object, android.view.ViewGroup>> entries = ActiveDialogsTracker.getLiveDialogsWithViews();
        assertEquals(1, entries.size());
        assertSame(dialogs, entries.get(0).getKey());
        assertNull(entries.get(0).getValue());

        ActiveDialogsTracker.onFragmentDestroyed(dialogs);
        ActiveDialogsTracker.onFragmentDestroyed(mainTabs);
        ActiveDialogsTracker.onFragmentDestroyed(settings);
        ActiveDialogsTracker.onFragmentDestroyed(profile);
        ActiveDialogsTracker.onFragmentDestroyed(chat);

        assertTrue(ActiveDialogsTracker.getLiveDialogs().isEmpty());
        assertTrue(ActiveDialogsTracker.getLiveMainTabs().isEmpty());
        assertTrue(ActiveDialogsTracker.getLiveSettings().isEmpty());
        assertTrue(ActiveDialogsTracker.getLiveProfiles().isEmpty());
        assertTrue(ActiveDialogsTracker.getLiveChats().isEmpty());
    }

    @Test
    public void nullRecordCallsAreIgnoredCleanly() {
        ActiveDialogsTracker.recordDialogs(null);
        ActiveDialogsTracker.recordMainTabs(null);
        ActiveDialogsTracker.recordSettings(null);
        ActiveDialogsTracker.recordProfile(null, null);
        ActiveDialogsTracker.recordChat(null, null);
        ActiveDialogsTracker.onFragmentDestroyed(null);

        assertTrue(ActiveDialogsTracker.getLiveDialogs().isEmpty());
        assertTrue(ActiveDialogsTracker.getLiveMainTabs().isEmpty());
        assertTrue(ActiveDialogsTracker.getLiveSettings().isEmpty());
        assertTrue(ActiveDialogsTracker.getLiveProfiles().isEmpty());
        assertTrue(ActiveDialogsTracker.getLiveChats().isEmpty());
    }
}
