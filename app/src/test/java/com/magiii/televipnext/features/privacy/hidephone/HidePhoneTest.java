package com.magiii.televipnext.features.privacy.hidephone;

import org.junit.Test;

import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class HidePhoneTest {

    private static class FakeTextView {
        final String text;

        FakeTextView(String text) {
            this.text = text;
        }
    }

    private static final class FakeSpoilersTextView extends FakeTextView {
        FakeSpoilersTextView(String text) {
            super(text);
        }
    }

    private static final class MockForkgramSettingsActivity {
        @SuppressWarnings("unused")
        static final FakeTextView STATIC_HEADER = new FakeTextView("+1 234 567 8900");
        @SuppressWarnings("unused")
        final FakeTextView J = new FakeTextView("ilal");
        @SuppressWarnings("unused")
        final FakeSpoilersTextView K = new FakeSpoilersTextView("+62 812 3456 7890 \u2022 @ilal4");
        @SuppressWarnings("unused")
        final FakeTextView L = new FakeTextView("Forkgram for Android v13.4.5");
    }

    @Test
    public void parseSettingsSubtitle_splitsPhoneAndUsernameCleanly() {
        HidePhone.SettingsSubtitleParts both = HidePhone.parseSettingsSubtitle("+62 812 3456 7890 \u2022 @ilal4");
        assertEquals("+62 812 3456 7890", both.phonePart);
        assertEquals(" \u2022 @ilal4", both.restPart);
        assertEquals("@ilal4", both.suffixOnly);

        HidePhone.SettingsSubtitleParts phoneOnly = HidePhone.parseSettingsSubtitle("+84 912 345 678");
        assertEquals("+84 912 345 678", phoneOnly.phonePart);
        assertEquals("", phoneOnly.restPart);
        assertEquals("", phoneOnly.suffixOnly);

        HidePhone.SettingsSubtitleParts usernameOnly = HidePhone.parseSettingsSubtitle("@ilal4");
        assertEquals("@ilal4", usernameOnly.phonePart);
        assertEquals("", usernameOnly.restPart);
        assertEquals("", usernameOnly.suffixOnly);

        HidePhone.SettingsSubtitleParts empty = HidePhone.parseSettingsSubtitle(null);
        assertEquals("", empty.phonePart);
        assertEquals("", empty.restPart);
        assertEquals("", empty.suffixOnly);
    }

    @Test
    public void findMatchingInstanceField_locatesTextViewSubclassSkippingWrongMappedField() throws Exception {
        MockForkgramSettingsActivity sa = new MockForkgramSettingsActivity();
        Field wrongVersionField = MockForkgramSettingsActivity.class.getDeclaredField("L");

        Field resolved = HidePhone.findMatchingInstanceField(
                sa, FakeTextView.class, wrongVersionField, (f, val) -> {
                    HidePhone.SettingsSubtitleParts parts =
                            HidePhone.parseSettingsSubtitle(((FakeTextView) val).text);
                    return parts.phonePart.startsWith("+")
                            && AccountPhoneMatcher.extractDigits(parts.phonePart).length() >= 4;
                });

        assertNotNull(resolved);
        assertEquals("K", resolved.getName());
        assertEquals(FakeSpoilersTextView.class, resolved.getType());
    }

    @Test
    public void findMatchingInstanceField_ignoresStaticFieldsAndReturnsNullWhenUnmatched() {
        MockForkgramSettingsActivity sa = new MockForkgramSettingsActivity();
        Field none = HidePhone.findMatchingInstanceField(
                sa, FakeTextView.class, null, (f, val) -> "+1 234 567 8900".equals(((FakeTextView) val).text));
        assertNull(none);
    }

    @Test
    public void extractDigits_stripsFormattingAndHandlesNull() {
        assertEquals("6281234567890", AccountPhoneMatcher.extractDigits("+62 812-3456-7890"));
        assertEquals("4", AccountPhoneMatcher.extractDigits("@ilal4"));
        assertEquals("", AccountPhoneMatcher.extractDigits("@username"));
        assertEquals("", AccountPhoneMatcher.extractDigits(null));
    }

    @Test
    public void customPhoneMode_sanitizesAndResolvesDefault() {
        assertEquals(3, HidePhone.MODE_CUSTOM);
        assertEquals("", HidePhone.sanitizeCustomPhone(null));
        assertEquals("", HidePhone.sanitizeCustomPhone("   \n\r  "));
        assertEquals("+1 555 0100", HidePhone.sanitizeCustomPhone("  +1 555\n0100  "));

        String overlong = "123456789012345678901234567890123456789012345";
        assertEquals(40, HidePhone.sanitizeCustomPhone(overlong).length());

        assertEquals(HidePhone.DEFAULT_CUSTOM_PHONE, HidePhone.resolveCustomDisplayPhone(""));
        assertEquals(HidePhone.DEFAULT_CUSTOM_PHONE, HidePhone.resolveCustomDisplayPhone(null));
        assertEquals("Hidden", HidePhone.resolveCustomDisplayPhone(" Hidden "));
    }

    @Test
    public void generateRandomFakePhone_producesRealisticDiverseNumbers() {
        String a = HidePhone.generateRandomFakePhone(new Random(42L));
        String b = HidePhone.generateRandomFakePhone(new Random(42L));
        assertEquals(a, b);
        assertTrue(a.startsWith("+"));
        assertFalse(a.contains("X"));
        assertTrue(a.length() >= 8 && a.length() <= 40);

        Set<String> seen = new HashSet<>();
        Random seq = new Random(12345L);
        for (int i = 0; i < 20; i++) {
            String p = HidePhone.generateRandomFakePhone(seq);
            assertTrue(p.startsWith("+"));
            assertFalse(p.contains("X"));
            seen.add(p);
        }
        assertTrue(seen.size() >= 10);
    }
}
