package com.magiii.televipnext.features.ui.declutter;

import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class IMeAdBlockerTest {

    @Before
    public void setUp() {
        ObfuscationManager.setCurrentForTest(null);
    }

    @After
    public void tearDown() {
        ObfuscationManager.setCurrentForTest(null);
    }

    @Test
    public void shouldBlockPlacementCoversPassiveMainBannerRewardedAndUnknown() {
        String[] passivePlacements = {
                "STORIES",
                "CHANNEL",
                "CHANNEL_OPEN",
                "ARCHIVE",
                "SEARCH",
                "CHATS_LIST",
                "BOT",
                "INTEPROST",
                "MINI_APP",
                "APP_OPEN",
                "VIDEO_OVERLAY",
                "NEWS"
        };
        for (String placement : passivePlacements) {
            assertTrue("Passive placement blocked when ads enabled: " + placement,
                    IMeAdBlocker.shouldBlockPlacement(true, false, placement));
            assertTrue("Passive placement blocked when both enabled: " + placement,
                    IMeAdBlocker.shouldBlockPlacement(true, true, placement));
            assertFalse("Passive placement unaffected by promo toggle alone: " + placement,
                    IMeAdBlocker.shouldBlockPlacement(false, true, placement));
            assertFalse("Passive placement allowed when both disabled: " + placement,
                    IMeAdBlocker.shouldBlockPlacement(false, false, placement));
        }

        assertTrue(IMeAdBlocker.shouldBlockPlacement(true, false, "MAIN_BANNER"));
        assertTrue(IMeAdBlocker.shouldBlockPlacement(false, true, "MAIN_BANNER"));
        assertTrue(IMeAdBlocker.shouldBlockPlacement(true, true, "MAIN_BANNER"));
        assertFalse(IMeAdBlocker.shouldBlockPlacement(false, false, "MAIN_BANNER"));

        String[] rewardedPlacements = {
                "AI_CREDITS",
                "DAILY_CHECK_IN",
                "INTRO_DEMO_PREMIUM",
                "POOL"
        };
        for (String placement : rewardedPlacements) {
            assertFalse("Rewarded placement must never be blocked: " + placement,
                    IMeAdBlocker.shouldBlockPlacement(true, true, placement));
        }

        assertFalse(IMeAdBlocker.shouldBlockPlacement(true, true, "FUTURE_OPT_IN_REWARD"));
        assertFalse(IMeAdBlocker.shouldBlockPlacement(true, true, ""));
        assertFalse(IMeAdBlocker.shouldBlockPlacement(true, true, null));
    }

    @Test
    public void shouldBlockDialogsBannerTypeCoversAdsPromoKeepAndUnknown() {
        assertTrue(IMeAdBlocker.shouldBlockDialogsBannerType(true, false, "ADS"));
        assertTrue(IMeAdBlocker.shouldBlockDialogsBannerType(false, true, "ADS"));
        assertTrue(IMeAdBlocker.shouldBlockDialogsBannerType(true, true, "ADS"));
        assertFalse(IMeAdBlocker.shouldBlockDialogsBannerType(false, false, "ADS"));

        String[] promoTypes = {
                "PREMIUM_GIFT",
                "APP_SHARE",
                "STABLE_CONNECTION_SHARE",
                "APP_REVIEW",
                "REMOTE"
        };
        for (String type : promoTypes) {
            assertTrue("Promo banner blocked when hidePromoBanners enabled: " + type,
                    IMeAdBlocker.shouldBlockDialogsBannerType(false, true, type));
            assertTrue("Promo banner blocked when both enabled: " + type,
                    IMeAdBlocker.shouldBlockDialogsBannerType(true, true, type));
            assertFalse("Promo banner unaffected by sponsored ads toggle alone: " + type,
                    IMeAdBlocker.shouldBlockDialogsBannerType(true, false, type));
            assertFalse("Promo banner allowed when both disabled: " + type,
                    IMeAdBlocker.shouldBlockDialogsBannerType(false, false, type));
        }

        String[] keepTypes = {
                "CONNECTION_HINT",
                "DAILY_CHECK_IN",
                "LINKS_VERIFICATION"
        };
        for (String type : keepTypes) {
            assertFalse("Functional banner must never be blocked: " + type,
                    IMeAdBlocker.shouldBlockDialogsBannerType(true, true, type));
        }

        assertFalse(IMeAdBlocker.shouldBlockDialogsBannerType(true, true, "UNKNOWN_BANNER"));
        assertFalse(IMeAdBlocker.shouldBlockDialogsBannerType(true, true, ""));
        assertFalse(IMeAdBlocker.shouldBlockDialogsBannerType(true, true, null));
    }

    private enum FakeAdPlacement {
        STORIES,
        AI_CREDITS,
        MAIN_BANNER,
        NEWS;

        @Override
        public String toString() {
            return "obfuscated_toString_" + ordinal();
        }
    }

    @Test
    public void extractPlacementNameUsesEnumNameAndRejectsNonEnums() {
        assertEquals("STORIES", IMeAdBlocker.extractPlacementName(FakeAdPlacement.STORIES));
        assertEquals("AI_CREDITS", IMeAdBlocker.extractPlacementName(FakeAdPlacement.AI_CREDITS));
        assertEquals("MAIN_BANNER", IMeAdBlocker.extractPlacementName(FakeAdPlacement.MAIN_BANNER));
        assertEquals("NEWS", IMeAdBlocker.extractPlacementName(FakeAdPlacement.NEWS));

        assertNull(IMeAdBlocker.extractPlacementName(null));
        assertNull(IMeAdBlocker.extractPlacementName("STORIES"));
        assertNull(IMeAdBlocker.extractPlacementName(new Object()));
    }

    private enum FakePlayBannerType {
        CONNECTION_HINT,
        DAILY_CHECK_IN,
        LINKS_VERIFICATION,
        ADS,
        PREMIUM_GIFT,
        APP_SHARE,
        STABLE_CONNECTION_SHARE,
        APP_REVIEW,
        REMOTE
    }

    private enum FakeWebBannerType {
        REMOTE,
        ADS,
        CONNECTION_HINT
    }

    @SuppressWarnings("unused")
    private static final class FakeDialogsBannerModel {
        private final int b;

        private FakeDialogsBannerModel(int typeOrdinal) {
            this.b = typeOrdinal;
        }
    }

    @Test
    public void resolveBannerTypeNameResolvesViaMappedOrdinalsAndRefreshesAcrossEpochs() {
        assertNull(IMeAdBlocker.resolveBannerTypeName(null));
        assertNull(IMeAdBlocker.resolveBannerTypeName(new FakeDialogsBannerModel(0)));

        Map<String, String> classes = new HashMap<>();
        classes.put(MappingKeys.OWNER_IME_DIALOGS_BANNER_TYPE, FakePlayBannerType.class.getName());
        classes.put(MappingKeys.OWNER_IME_DIALOGS_BANNER_MODEL, FakeDialogsBannerModel.class.getName());

        Map<String, String> fields = new HashMap<>();
        fields.put(
                MappingKeys.memberKey(MappingKeys.OWNER_IME_DIALOGS_BANNER_MODEL, MappingKeys.FIELD_IME_TYPE_ORDINAL),
                "b");

        ObfuscationManager.setCurrentForTest(
                ClientObfuscationData.fromMaps(classes, fields, null, null));

        assertEquals("CONNECTION_HINT",
                IMeAdBlocker.resolveBannerTypeName(new FakeDialogsBannerModel(FakePlayBannerType.CONNECTION_HINT.ordinal())));
        assertEquals("ADS",
                IMeAdBlocker.resolveBannerTypeName(new FakeDialogsBannerModel(FakePlayBannerType.ADS.ordinal())));
        assertEquals("PREMIUM_GIFT",
                IMeAdBlocker.resolveBannerTypeName(new FakeDialogsBannerModel(FakePlayBannerType.PREMIUM_GIFT.ordinal())));
        assertEquals("REMOTE",
                IMeAdBlocker.resolveBannerTypeName(new FakeDialogsBannerModel(FakePlayBannerType.REMOTE.ordinal())));
        assertNull(IMeAdBlocker.resolveBannerTypeName(new FakeDialogsBannerModel(-1)));
        assertNull(IMeAdBlocker.resolveBannerTypeName(new FakeDialogsBannerModel(99)));

        // Switching to a different enum layout (e.g. Web build) refreshes ordinal mapping automatically
        Map<String, String> webClasses = new HashMap<>(classes);
        webClasses.put(MappingKeys.OWNER_IME_DIALOGS_BANNER_TYPE, FakeWebBannerType.class.getName());
        ObfuscationManager.setCurrentForTest(
                ClientObfuscationData.fromMaps(webClasses, fields, null, null));

        assertEquals("REMOTE",
                IMeAdBlocker.resolveBannerTypeName(new FakeDialogsBannerModel(FakeWebBannerType.REMOTE.ordinal())));
        assertEquals("ADS",
                IMeAdBlocker.resolveBannerTypeName(new FakeDialogsBannerModel(FakeWebBannerType.ADS.ordinal())));
        assertEquals("CONNECTION_HINT",
                IMeAdBlocker.resolveBannerTypeName(new FakeDialogsBannerModel(FakeWebBannerType.CONNECTION_HINT.ordinal())));
    }
}
