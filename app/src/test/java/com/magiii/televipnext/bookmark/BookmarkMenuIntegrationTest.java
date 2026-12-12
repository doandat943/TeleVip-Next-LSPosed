package com.magiii.televipnext.bookmark;

import org.junit.Test;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import static org.junit.Assert.*;

/** Menu mapping regression checks; no Telegram binary is required. */
public class BookmarkMenuIntegrationTest {
    static class MockMenu {
        Object z(int id, int icon, String label) { return new Object(); }
        Object y(int id, int icon, CharSequence label) { return new Object(); }
        void bad(int id, int icon, String label) {}
        static Object staticMethod(int id, int icon, String label) { return new Object(); }
        Object extra(long id, int icon, String label) { return new Object(); }
    }
    static class MockListener {
        void d(int id) {}
        void bad(long id) {}
        static void staticClick(int id) {}
        int wrongReturn(int id) { return id; }
    }
    static class MockBar {
        @SuppressWarnings("unused") Object callback = new Object();
        @SuppressWarnings("unused") static Object global = new Object();
    }
    static class DerivedBar extends MockBar {}

    @Test public void menuUsesUniqueSignedByteId() {
        assertEquals(-121, BookmarkMenuIntegration.MENU_ID);
        assertTrue(BookmarkMenuIntegration.MENU_ID >= -128);
        assertTrue(BookmarkMenuIntegration.MENU_ID <= -2);
    }
    @Test public void mappedLazyMethodIsPreferredOverEagerAndValidatesShape() {
        Method lazy = BookmarkMenuIntegration.findSubItemMethod(MockMenu.class, "z", "y");
        assertNotNull(lazy);
        assertEquals("z", lazy.getName());
        Method eager = BookmarkMenuIntegration.findSubItemMethod(MockMenu.class, "missing", "y");
        assertNotNull(eager);
        assertEquals("y", eager.getName());
        assertNull(BookmarkMenuIntegration.findSubItemMethod(MockMenu.class, "bad", null));
        assertNull(BookmarkMenuIntegration.findSubItemMethod(MockMenu.class, "staticMethod", null));
        assertNull(BookmarkMenuIntegration.findSubItemMethod(MockMenu.class, "extra", null));
        assertNull(BookmarkMenuIntegration.findSubItemMethod(MockMenu.class, "missing", "missing"));
    }
    @Test public void onlyMappedInstanceVoidIntClickIsHooked() {
        Method good = BookmarkMenuIntegration.findMenuClickMethod(MockListener.class, "d");
        assertNotNull(good);
        assertEquals("d", good.getName());
        assertNull(BookmarkMenuIntegration.findMenuClickMethod(MockListener.class, "bad"));
        assertNull(BookmarkMenuIntegration.findMenuClickMethod(MockListener.class, "staticClick"));
        assertNull(BookmarkMenuIntegration.findMenuClickMethod(MockListener.class, "wrongReturn"));
        assertNull(BookmarkMenuIntegration.findMenuClickMethod(MockListener.class, null));
    }
    @Test public void actionBarListenerFieldIsFoundInSuperclassByMappedName() {
        Field good = BookmarkMenuIntegration.findInstanceField(DerivedBar.class, "callback");
        assertNotNull(good);
        assertEquals("callback", good.getName());
        assertNull(BookmarkMenuIntegration.findInstanceField(DerivedBar.class, "global"));
        assertNull(BookmarkMenuIntegration.findInstanceField(DerivedBar.class, "missing"));
    }
}
