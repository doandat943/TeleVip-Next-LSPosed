package com.magiii.televipnext.core.config;

import com.magiii.televipnext.features.privacy.CleanLinksConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.language.Keys;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure-Java one-tap Quick Setup Preset generator (Quiet &amp; Clean / Privacy Fortress).
 * Never touches personal account-scoped Vault state, Hidden Chats, or API credentials.
 */
public final class QuickSetupPresets {

    public enum Preset {
        QUIET_AND_CLEAN,
        PRIVACY_FORTRESS
    }

    private QuickSetupPresets() {}

    public static Map<String, Object> buildPresetValues(Preset preset) {
        Map<String, Object> values = new LinkedHashMap<>();
        if (preset == null) return values;

        if (preset == Preset.QUIET_AND_CLEAN) {
            values.put(Keys.HideSponsoredAds, true);
            values.put(Keys.HideProxySponsor, true);
            values.put(Keys.HidePromoBanners, true);
            values.put(Keys.HideRecommendations, true);
            values.put(Keys.HideStoriesChatList, true);
            values.put(Keys.DisableAppLogging, true);

            CleanLinksConfig.State links = new CleanLinksConfig.State();
            links.enabled = true;
            links.cleanIncomingOpen = true;
            links.cleanOutgoingSend = true;
            links.unwrapRedirects = true;
            links.safeLinkPreview = true;
            values.put(Keys.CleanTrackingLinks, true);
            values.put(Keys.CleanTrackingLinksData, CleanLinksConfig.serialize(links));
            return values;
        }

        // PRIVACY_FORTRESS
        values.put(Keys.HideSponsoredAds, true);
        values.put(Keys.HideProxySponsor, true);
        values.put(Keys.HidePromoBanners, true);
        values.put(Keys.HideRecommendations, true);
        values.put(Keys.DisableAppLogging, true);
        values.put(Keys.HideSeenPrivateChat, true);
        values.put(Keys.HideTypingText, true);
        values.put(Keys.HideTypingMedia, true);
        values.put(Keys.HideStoryView, true);

        PrivacyShieldConfig.State shield = new PrivacyShieldConfig.State();
        shield.enabled = true;
        shield.disableAnalytics = true;
        shield.disableCallDebugUpload = true;
        shield.suppressScreenshotNotice = true;
        shield.disableDraftLinkPreviews = true;
        shield.blockMiniAppGeolocation = true;
        values.put(Keys.PrivacyShield, true);
        values.put(Keys.PrivacyShieldData, PrivacyShieldConfig.serialize(shield));

        CleanLinksConfig.State links = new CleanLinksConfig.State();
        links.enabled = true;
        links.cleanIncomingOpen = true;
        links.cleanOutgoingSend = true;
        links.unwrapRedirects = true;
        links.safeLinkPreview = true;
        links.noTelegramAutoSignIn = true;
        values.put(Keys.CleanTrackingLinks, true);
        values.put(Keys.CleanTrackingLinksData, CleanLinksConfig.serialize(links));

        return values;
    }
}
