package com.magiii.televipnext.core.config;

import com.magiii.televipnext.features.privacy.CleanLinksConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.language.Keys;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure-Java one-tap Quick Setup Preset generator (Quiet &amp; Clean / Privacy Fortress).
 * Never touches personal account-scoped Vault state, Hidden Chats, Duress PIN, or API credentials.
 */
public final class QuickSetupPresets {

    public enum Preset {
        QUIET_AND_CLEAN,
        PRIVACY_FORTRESS
    }

    private QuickSetupPresets() {}

    public static Map<String, Object> buildPresetValues(Preset preset) {
        Map<String, Object> current = ConfigPreferences.isInitialized()
                ? ConfigPreferences.getAllSnapshot()
                : Collections.emptyMap();
        return buildPresetValues(preset, current);
    }

    public static Map<String, Object> buildPresetValues(Preset preset, Map<String, Object> currentPrefs) {
        Map<String, Object> values = new LinkedHashMap<>();
        if (preset == null) return values;
        Map<String, Object> existing = currentPrefs != null ? currentPrefs : Collections.emptyMap();

        if (preset == Preset.QUIET_AND_CLEAN) {
            values.put(Keys.HideSponsoredAds, true);
            values.put(Keys.HideProxySponsor, true);
            values.put(Keys.HidePromoBanners, true);
            values.put(Keys.HideRecommendations, true);
            values.put(Keys.HideStoriesChatList, true);
            values.put(Keys.DisableAppLogging, true);

            CleanLinksConfig.State links = loadExistingCleanLinks(existing);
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

        // Preserve existing Privacy Shield state (especially duressPinHash & pausedAccountMask)
        PrivacyShieldConfig.State shield = loadExistingPrivacyShield(existing);
        shield.enabled = true;
        shield.disableAnalytics = true;
        shield.disableCallDebugUpload = true;
        shield.suppressScreenshotNotice = true;
        shield.disableDraftLinkPreviews = true;
        shield.blockMiniAppGeolocation = true;
        values.put(Keys.PrivacyShield, true);
        values.put(Keys.PrivacyShieldData, PrivacyShieldConfig.serialize(shield));

        CleanLinksConfig.State links = loadExistingCleanLinks(existing);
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

    private static PrivacyShieldConfig.State loadExistingPrivacyShield(Map<String, Object> existing) {
        Object raw = existing.get(Keys.PrivacyShieldData);
        if (raw instanceof String && !((String) raw).trim().isEmpty()) {
            return PrivacyShieldConfig.deserialize((String) raw);
        }
        return new PrivacyShieldConfig.State();
    }

    private static CleanLinksConfig.State loadExistingCleanLinks(Map<String, Object> existing) {
        Object raw = existing.get(Keys.CleanTrackingLinksData);
        if (raw instanceof String && !((String) raw).trim().isEmpty()) {
            return CleanLinksConfig.parse((String) raw);
        }
        return new CleanLinksConfig.State();
    }
}
