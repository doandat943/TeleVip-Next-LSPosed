package com.magiii.televipnext.features.privacy.screenprivacy;

import org.junit.After;
import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class ScreenPrivacyTest {

    @After
    public void tearDown() {
        ScreenPrivacyConfig.setActive(false);
        ScreenPrivacyConfig.resetCacheForTests();
    }

    @Test
    public void activeToggleIsRamOnlyAndStyleGenerationIncrements() {
        assertFalse(ScreenPrivacyConfig.isActive());
        assertTrue(ScreenPrivacyConfig.toggle());
        assertTrue(ScreenPrivacyConfig.isActive());
        assertFalse(ScreenPrivacyConfig.toggle());
        assertFalse(ScreenPrivacyConfig.isActive());

        int g0 = ScreenPrivacyConfig.getStyleGeneration();
        int g1 = ScreenPrivacyConfig.bumpStyleGeneration();
        assertEquals(g0 + 1, g1);
        assertEquals(g1, ScreenPrivacyConfig.getStyleGeneration());

        ScreenPrivacyConfig.invalidateCache();
        assertEquals(g1 + 1, ScreenPrivacyConfig.getStyleGeneration());
    }

    @Test
    public void isNonSensitiveMetaTextKeepsUiMetadataAndFlagsPersonalContent() {
        // Non-sensitive UI metadata should remain crisp
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText(null));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("   "));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("42"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("1.2K"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("10:24"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("9:05 AM"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("02:15"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("14.5 MB"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("85%"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("DC 5"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("Sun"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("Yesterday"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("5 days ago"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("3 phút trước"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("online"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("last seen recently"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("287 members, 27 online"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("Contacts · 5"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("Other Members"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("has access to messages"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("11:28:15"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("edited 11:28:15"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("#12345 · 11:28:15"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("Community with 3 chats"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("Pinned Message"));
        assertTrue(ScreenPrivacyConfig.isNonSensitiveMetaText("Pinned Message #3"));
        assertTrue(ScreenPrivacyConfig.isPinnedHeaderLabel("Pinned Message"));
        assertTrue(ScreenPrivacyConfig.isPinnedHeaderLabel("Pinned Message #2"));
        assertFalse(ScreenPrivacyConfig.isPinnedHeaderLabel("TeleVip Next v1.5.2"));
        assertTrue(ScreenPrivacyConfig.isCommunityMetaSubtitle("Community with 3 chats"));
        assertFalse(ScreenPrivacyConfig.isCommunityMetaSubtitle("TeleVip-Next"));

        // Personal names, messages, phones, handles, and links must be masked
        assertFalse(ScreenPrivacyConfig.isNonSensitiveMetaText("Nguyen Van A"));
        assertFalse(ScreenPrivacyConfig.isNonSensitiveMetaText("Meet me at 5pm tomorrow"));
        assertFalse(ScreenPrivacyConfig.isNonSensitiveMetaText("@real_username"));
        assertFalse(ScreenPrivacyConfig.isNonSensitiveMetaText("+84 912 345 678"));
        assertFalse(ScreenPrivacyConfig.isNonSensitiveMetaText("https://t.me/private_invite"));
        assertFalse(ScreenPrivacyConfig.isNonSensitiveMetaText("t.me/my_secret_group"));
        assertFalse(ScreenPrivacyConfig.isNonSensitiveMetaText("TeleVip-Next Chat"));
    }

    @Test
    public void entityNamesInitialsAndColorsAreDeterministic() {
        String u1 = ScreenPrivacyConfig.generateEntityName(123456L, false, false, false);
        String u2 = ScreenPrivacyConfig.generateEntityName(123456L, false, false, false);
        assertEquals(u1, u2);
        assertTrue(u1.matches("User #\\d{2}"));

        String g1 = ScreenPrivacyConfig.generateEntityName(-100999L, true, false, false);
        assertTrue(g1.matches("Group #\\d{2}"));

        String c1 = ScreenPrivacyConfig.generateEntityName(-1001234567890L, false, true, false);
        assertTrue(c1.matches("Channel #\\d{2}"));

        String b1 = ScreenPrivacyConfig.generateEntityName(777L, false, false, true);
        assertTrue(b1.matches("Bot #\\d{2}"));

        assertTrue(ScreenPrivacyConfig.generateAvatarInitials(123456L, false, false, false).matches("U[1-9]"));
        assertTrue(ScreenPrivacyConfig.generateAvatarInitials(-100L, true, false, false).matches("G[1-9]"));
        assertTrue(ScreenPrivacyConfig.generateAvatarInitials(-200L, false, true, false).matches("C[1-9]"));
        assertTrue(ScreenPrivacyConfig.generateAvatarInitials(777L, false, false, true).matches("B[1-9]"));

        int idx = ScreenPrivacyConfig.pickAvatarColorIndex(123456L);
        assertEquals(idx, ScreenPrivacyConfig.pickAvatarColorIndex(123456L));
        assertTrue(idx >= 0 && idx < 6);
    }

    @Test
    public void placeholderMessagesAndDetailValuesKeepCleanShapes() {
        String shortMsg = ScreenPrivacyConfig.generatePlaceholderMessage(12, 1L);
        assertTrue(shortMsg.length() >= 6 && shortMsg.length() <= 14);

        String longMsg = ScreenPrivacyConfig.generatePlaceholderMessage(120, 2L);
        assertTrue(longMsg.length() >= 60 && longMsg.length() <= 125);
        assertNotEquals(shortMsg, longMsg);

        assertEquals("+00 000 0000", ScreenPrivacyConfig.generatePlaceholderDetailValue("+84 912 345 678"));
        assertEquals("+00 000 0000 • @user_demo",
                ScreenPrivacyConfig.generatePlaceholderDetailValue("+84 34 5785426 • @bon_mercury"));
        assertEquals("@user_demo", ScreenPrivacyConfig.generatePlaceholderDetailValue("@alice"));
        assertEquals("t.me/hidden_link", ScreenPrivacyConfig.generatePlaceholderDetailValue("https://t.me/joinchat/abc"));
        assertEquals("100000000", ScreenPrivacyConfig.generatePlaceholderDetailValue("1234567890"));
        assertEquals("Sample text", ScreenPrivacyConfig.generatePlaceholderDetailValue("May 12, 1999"));
        assertEquals("Sample text", ScreenPrivacyConfig.generatePlaceholderDetailValue("Dec 24, 2001 (25 years old)"));
        assertTrue(ScreenPrivacyConfig.isSettingsAccountSubtitle("+84 34 5785426 • @bon_mercury"));
        assertTrue(ScreenPrivacyConfig.isSettingsAccountSubtitle("+84 34 5785426"));
        assertTrue(ScreenPrivacyConfig.isSettingsAccountSubtitle("@bon_mercury"));
        assertFalse(ScreenPrivacyConfig.isSettingsAccountSubtitle("Number, Username, Bio"));
        assertFalse(ScreenPrivacyConfig.isSettingsAccountSubtitle("Account"));
        assertFalse(ScreenPrivacyConfig.isSettingsAccountSubtitle("online"));
        assertFalse(ScreenPrivacyConfig.isSettingsAccountSubtitle(""));
        String bio = ScreenPrivacyConfig.generatePlaceholderDetailValue("Software engineer building cool Android apps");
        assertTrue(bio.length() >= 6 && bio.length() <= 32);
    }

    @Test
    public void defaultStyleIsPlaceholderAndAllScopeTogglesDefaultTrue() {
        ScreenPrivacyConfig.State st = new ScreenPrivacyConfig.State();
        assertEquals(ScreenPrivacyConfig.STYLE_PLACEHOLDER, ScreenPrivacyConfig.getStyle());
        assertEquals(ScreenPrivacyConfig.AVATAR_STYLE_INITIALS, st.avatarStyle);
        assertEquals(ScreenPrivacyConfig.MEDIA_STYLE_FRAME, st.mediaStyle);
        assertTrue(st.hideNames);
        assertTrue(st.hideMessages);
        assertTrue(st.hideAvatars);
        assertTrue(st.hideMedia);
        assertTrue(st.hideProfileDetails);
        assertTrue(st.keepStickers);
    }

    @Test
    public void jsonSerializationRoundTripsAndSanitizesEnums() {
        ScreenPrivacyConfig.State st = new ScreenPrivacyConfig.State();
        st.textStyle = ScreenPrivacyConfig.STYLE_REDACT;
        st.avatarStyle = ScreenPrivacyConfig.AVATAR_STYLE_GHOSTS;
        st.mediaStyle = ScreenPrivacyConfig.MEDIA_STYLE_FROSTED;
        st.hideNames = false;
        st.hideMessages = true;
        st.hideAvatars = true;
        st.hideMedia = false;
        st.hideProfileDetails = true;
        st.keepStickers = false;

        String json = ScreenPrivacyConfig.toJson(st);
        ScreenPrivacyConfig.State back = ScreenPrivacyConfig.fromJson(json);
        assertNotNull(back);
        assertEquals(ScreenPrivacyConfig.STYLE_REDACT, back.textStyle);
        assertEquals(ScreenPrivacyConfig.AVATAR_STYLE_GHOSTS, back.avatarStyle);
        assertEquals(ScreenPrivacyConfig.MEDIA_STYLE_FROSTED, back.mediaStyle);
        assertFalse(back.hideNames);
        assertTrue(back.hideMessages);
        assertTrue(back.hideAvatars);
        assertFalse(back.hideMedia);
        assertTrue(back.hideProfileDetails);
        assertFalse(back.keepStickers);

        ScreenPrivacyConfig.State outOfBounds = ScreenPrivacyConfig.fromJson(
                "{\"textStyle\":9,\"avatarStyle\":-4,\"mediaStyle\":7}");
        assertNotNull(outOfBounds);
        assertEquals(ScreenPrivacyConfig.STYLE_PLACEHOLDER, outOfBounds.textStyle);
        assertEquals(ScreenPrivacyConfig.AVATAR_STYLE_INITIALS, outOfBounds.avatarStyle);
        assertEquals(ScreenPrivacyConfig.MEDIA_STYLE_FRAME, outOfBounds.mediaStyle);
    }

    @Test
    public void legacyIntMigrationMapsRedactAndPlaceholderCleanly() {
        ScreenPrivacyConfig.State redact = ScreenPrivacyConfig.migrateFromLegacyStyle(1);
        assertEquals(ScreenPrivacyConfig.STYLE_REDACT, redact.textStyle);
        assertEquals(ScreenPrivacyConfig.AVATAR_STYLE_SILHOUETTE, redact.avatarStyle);
        assertEquals(ScreenPrivacyConfig.MEDIA_STYLE_FROSTED, redact.mediaStyle);

        ScreenPrivacyConfig.State placeholder = ScreenPrivacyConfig.migrateFromLegacyStyle(0);
        assertEquals(ScreenPrivacyConfig.STYLE_PLACEHOLDER, placeholder.textStyle);
        assertEquals(ScreenPrivacyConfig.AVATAR_STYLE_INITIALS, placeholder.avatarStyle);
        assertEquals(ScreenPrivacyConfig.MEDIA_STYLE_FRAME, placeholder.mediaStyle);
    }

    @Test
    public void ghostVariantPickerIsDeterministicAndCoversAll17Variants() {
        int count = ScreenPrivacyLayoutFactory.getGhostVariantCount();
        assertEquals(17, count);
        assertEquals(0, ScreenPrivacyConfig.pickGhostVariantIndex(123L, 1));
        int v1 = ScreenPrivacyConfig.pickGhostVariantIndex(987654321L, count);
        assertEquals(v1, ScreenPrivacyConfig.pickGhostVariantIndex(987654321L, count));

        Set<Integer> seen = new HashSet<>();
        for (long id = 1L; id <= 200L; id++) {
            int idx = ScreenPrivacyConfig.pickGhostVariantIndex(id, count);
            assertTrue(idx >= 0 && idx < count);
            seen.add(idx);
        }
        assertEquals(count, seen.size());
    }

    @Test
    public void formatSummaryLabelReflectsActiveTextAndGhostAvatarState() {
        ScreenPrivacyConfig.State st = new ScreenPrivacyConfig.State();
        assertEquals("Placeholder", ScreenPrivacyConfig.formatSummaryLabel(
                st, false, "On", "Placeholder", "Redact", "Ghosts"));
        assertEquals("On · Placeholder", ScreenPrivacyConfig.formatSummaryLabel(
                st, true, "On", "Placeholder", "Redact", "Ghosts"));

        st.avatarStyle = ScreenPrivacyConfig.AVATAR_STYLE_GHOSTS;
        assertEquals("Placeholder · Ghosts", ScreenPrivacyConfig.formatSummaryLabel(
                st, false, "On", "Placeholder", "Redact", "Ghosts"));

        st.hideAvatars = false;
        assertEquals("Placeholder", ScreenPrivacyConfig.formatSummaryLabel(
                st, false, "On", "Placeholder", "Redact", "Ghosts"));

        st.textStyle = ScreenPrivacyConfig.STYLE_REDACT;
        assertEquals("On · Redact", ScreenPrivacyConfig.formatSummaryLabel(
                st, true, "On", "Placeholder", "Redact", "Ghosts"));
    }
}
