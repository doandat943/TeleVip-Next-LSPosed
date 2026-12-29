package com.magiii.televipnext.features.privacy.hidephone;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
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

    private static final class FakeUItem {
        int id;
        CharSequence text;
        CharSequence subtext;

        FakeUItem(int id, CharSequence text, CharSequence subtext) {
            this.id = id;
            this.text = text;
            this.subtext = subtext;
        }
    }

    @SuppressWarnings("unused")
    private static final class FakeObfuscatedUserInfoActivity {
        public void Z(ArrayList<Object> items, Object adapter) {}
        public void other(String s) {}
    }

    @Test
    public void findPhoneSpan_locatesFormattedPhoneInValidateBannerAndRejectsNonMatches() {
        Set<String> own = Collections.singleton("84912345678");

        String banner = "Is +84 912 345 678 still your number?";
        int[] span = AccountPhoneMatcher.findPhoneSpan(banner, own);
        assertNotNull(span);
        assertEquals("+84 912 345 678", banner.substring(span[0], span[1]));

        String bidiBanner = "Is \u202A+84 (912) 345-678\u202C still your number?";
        int[] bidiSpan = AccountPhoneMatcher.findPhoneSpan(bidiBanner, own);
        assertNotNull(bidiSpan);
        assertEquals("+84 (912) 345-678", bidiBanner.substring(bidiSpan[0], bidiSpan[1]));

        assertNull(AccountPhoneMatcher.findPhoneSpan("Order #849123456789", own));
        assertNull(AccountPhoneMatcher.findPhoneSpan("84 cats 912 dogs 345678", own));
        assertNull(AccountPhoneMatcher.findPhoneSpan("@username", own));

        assertEquals("+\u2022\u2022 \u2022\u2022\u2022 \u2022\u2022\u2022 \u2022\u2022\u2022",
                AccountPhoneMatcher.maskPhonePreservingFormat("+84 912 345 678"));
    }

    @Test
    public void applyUserInfoItems_hidesOrCustomizesOwnPhoneAndLeavesOtherRowsIntact() throws Exception {
        Field textField = FakeUItem.class.getDeclaredField("text");
        textField.setAccessible(true);
        Set<String> own = Collections.singleton("84912345678");
        HidePhone.PhonePredicate ownPred = cs -> own.contains(AccountPhoneMatcher.extractDigits(cs));

        List<Object> hideItems = new ArrayList<>(Arrays.asList(
                new FakeUItem(0, "Account", null),
                new FakeUItem(7, "+84 912 345 678", "Tap to change phone number"),
                new FakeUItem(8, "@tester", "Username")
        ));
        assertTrue(HidePhone.applyUserInfoItems(hideItems, HidePhone.MODE_HIDE, "", textField, ownPred));
        assertEquals(2, hideItems.size());
        assertEquals("Account", ((FakeUItem) hideItems.get(0)).text);
        assertEquals("@tester", ((FakeUItem) hideItems.get(1)).text);

        List<Object> customItems = new ArrayList<>(Arrays.asList(
                new FakeUItem(7, "+84 912 345 678", "Tap to change phone number"),
                new FakeUItem(8, "@tester", "Username")
        ));
        assertTrue(HidePhone.applyUserInfoItems(customItems, HidePhone.MODE_CUSTOM, "+1 555 0100", textField, ownPred));
        assertEquals("+1 555 0100", ((FakeUItem) customItems.get(0)).text);
        assertEquals("@tester", ((FakeUItem) customItems.get(1)).text);

        // MODE_SPOILER & MODE_OFF leave UItem text intact for SettingCell$Factory#bindView.
        List<Object> spoilerItems = new ArrayList<>(Collections.singletonList(
                new FakeUItem(7, "+84 912 345 678", "Tap to change phone number")
        ));
        assertFalse(HidePhone.applyUserInfoItems(spoilerItems, HidePhone.MODE_SPOILER, "", textField, ownPred));
        assertEquals("+84 912 345 678", ((FakeUItem) spoilerItems.get(0)).text);
    }

    @Test
    public void applySettingsBannerItems_handlesHideCustomAndSpoilerModesCleanly() throws Exception {
        Field idField = FakeUItem.class.getDeclaredField("id");
        Field textField = FakeUItem.class.getDeclaredField("text");
        Field subtextField = FakeUItem.class.getDeclaredField("subtext");
        idField.setAccessible(true);
        textField.setAccessible(true);
        subtextField.setAccessible(true);

        Set<String> own = Collections.singleton("84912345678");
        HidePhone.PhoneSpanFinder finder = cs -> AccountPhoneMatcher.findPhoneSpan(cs, own);

        // MODE_HIDE removes the VALIDATE_PHONE_NUMBER banner and its trailing empty shadow only.
        List<Object> hideItems = new ArrayList<>(Arrays.asList(
                new FakeUItem(0, "Is +84 912 345 678 still your number?", "CheckPhoneNumberInfo"),
                new FakeUItem(0, null, null),
                new FakeUItem(1, "Account", "Number, Username, Bio")
        ));
        assertTrue(HidePhone.applySettingsBannerItems(
                hideItems, HidePhone.MODE_HIDE, "", idField, textField, subtextField, finder));
        assertEquals(1, hideItems.size());
        assertEquals("Account", ((FakeUItem) hideItems.get(0)).text);

        // MODE_CUSTOM replaces only the phone span inside the prompt sentence.
        List<Object> customItems = new ArrayList<>(Collections.singletonList(
                new FakeUItem(0, "Is +84 912 345 678 still your number?", "CheckPhoneNumberInfo")
        ));
        assertTrue(HidePhone.applySettingsBannerItems(
                customItems, HidePhone.MODE_CUSTOM, "+1 555 0100", idField, textField, subtextField, finder));
        assertEquals("Is +1 555 0100 still your number?", ((FakeUItem) customItems.get(0)).text);

        // MODE_SPOILER masks only the phone digits while preserving prompt text & format.
        List<Object> spoilerItems = new ArrayList<>(Collections.singletonList(
                new FakeUItem(0, "Is +84 912 345 678 still your number?", "CheckPhoneNumberInfo")
        ));
        assertTrue(HidePhone.applySettingsBannerItems(
                spoilerItems, HidePhone.MODE_SPOILER, "", idField, textField, subtextField, finder));
        assertEquals("Is +\u2022\u2022 \u2022\u2022\u2022 \u2022\u2022\u2022 \u2022\u2022\u2022 still your number?",
                ((FakeUItem) spoilerItems.get(0)).text);
    }

    @Test
    public void findUserInfoFillItemsMethod_resolvesMappedAndUniqueObfuscatedFillItems() {
        Method mapped = HidePhone.findUserInfoFillItemsMethod(FakeObfuscatedUserInfoActivity.class, "Z");
        assertNotNull(mapped);
        assertEquals("Z", mapped.getName());

        Method fallback = HidePhone.findUserInfoFillItemsMethod(FakeObfuscatedUserInfoActivity.class, "fillItems");
        assertNotNull(fallback);
        assertEquals("Z", fallback.getName());
    }
}
