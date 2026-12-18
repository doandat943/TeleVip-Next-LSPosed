package com.magiii.televipnext.features.system;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SuppressLanguagePopupTest {

    @Test
    public void buildsMainConfigPrefNamesAcrossClampedAccountBounds() {
        assertEquals(Collections.singletonList("mainconfig"),
                SuppressLanguagePopup.buildMainConfigPrefNames(0));
        assertEquals(Collections.singletonList("mainconfig"),
                SuppressLanguagePopup.buildMainConfigPrefNames(1));
        assertEquals(Arrays.asList("mainconfig", "mainconfig1", "mainconfig2", "mainconfig3"),
                SuppressLanguagePopup.buildMainConfigPrefNames(4));
        List<String> capped = SuppressLanguagePopup.buildMainConfigPrefNames(32);
        assertEquals(16, capped.size());
        assertEquals("mainconfig", capped.get(0));
        assertEquals("mainconfig15", capped.get(15));
    }

    @Test
    public void fixTlErrorNotificationGuardChecksIdAndArgs() {
        assertTrue(FixTLError.shouldSuppressNotification(true, 42, new Object[]{42, 0, null}));
        assertFalse(FixTLError.shouldSuppressNotification(false, 42, new Object[]{42}));
        assertFalse(FixTLError.shouldSuppressNotification(true, -1, new Object[]{-1}));
        assertFalse(FixTLError.shouldSuppressNotification(true, 0, new Object[]{0}));
        assertFalse(FixTLError.shouldSuppressNotification(true, 42, null));
        assertFalse(FixTLError.shouldSuppressNotification(true, 42, new Object[0]));
        assertFalse(FixTLError.shouldSuppressNotification(true, 42, new Object[]{"42"}));
        assertFalse(FixTLError.shouldSuppressNotification(true, 42, new Object[]{99}));
    }

    @SuppressWarnings("unused")
    private static class FakeLaunchActivity {
        void a() {}
        void showLanguageAlert(boolean afterInit) {}
        void b(Object d1, Object d2, String lang) {}
        void showLanguageAlertInternal(Object d1, Object d2, String lang, int mode) {}
        void showLanguageAlertInternal(String d1, String d2, int wrongType) {}
        void showLanguageAlertInternal(Object a, String b, String c) {}
        static void a(boolean staticIgnored) {}
        int showLanguageAlert() { return 0; }
        void a(Object wrongParamIgnored) {}
    }

    @Test
    public void findLanguageAlertMethodsMatchesMainAndInternalVariants() {
        List<Method> methods = SuppressLanguagePopup.findLanguageAlertMethods(
                FakeLaunchActivity.class, "a", "b");
        assertEquals(4, methods.size());
        assertTrue(methods.stream().anyMatch(m -> "a".equals(m.getName()) && m.getParameterCount() == 0));
        assertTrue(methods.stream().anyMatch(m -> "showLanguageAlert".equals(m.getName()) && m.getParameterCount() == 1));
        assertTrue(methods.stream().anyMatch(m -> "b".equals(m.getName()) && m.getParameterCount() == 3));
        assertTrue(methods.stream().anyMatch(m -> "showLanguageAlertInternal".equals(m.getName()) && m.getParameterCount() == 4));
        assertTrue(SuppressLanguagePopup.findLanguageAlertMethods(null, "a", "b").isEmpty());
    }
}
