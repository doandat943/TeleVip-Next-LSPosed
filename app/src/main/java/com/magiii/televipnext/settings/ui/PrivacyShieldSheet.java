package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.LinearLayout;

import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldHooks;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;

/**
 * Bottom sheet for configuring TeleVip Next's Privacy Shield &amp; Anti-Telemetry suite.
 */
final class PrivacyShieldSheet {

    private PrivacyShieldSheet() {}

    static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShield), 0.88f, 640);
            LinearLayout content = sheet.content;

            final PrivacyShieldConfig.State state = PrivacyShieldConfig.loadCopy();

            LinearLayout masterCard = UiSheetComponents.createCard(activity, p);
            LinearLayout telemetryCard = UiSheetComponents.createCard(activity, p);
            LinearLayout draftsCard = UiSheetComponents.createCard(activity, p);
            LinearLayout safetyCard = UiSheetComponents.createCard(activity, p);

            Runnable persistAndRefresh = () -> {
                PrivacyShieldConfig.save(state);
                float alpha = state.enabled ? 1.0f : 0.55f;
                telemetryCard.setAlpha(alpha);
                draftsCard.setAlpha(alpha);
                safetyCard.setAlpha(alpha);
                if (onChanged != null) onChanged.run();
            };

            // 1. Master toggle + live blocked stats hint
            UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, masterCard,
                    Translator.get(Keys.PrivacyShield), null,
                    () -> state.enabled, v -> state.enabled = v, persistAndRefresh, false);
            long blocked = PrivacyShieldHooks.getTotalBlockedCount();
            String hint = Translator.get(Keys.PrivacyShieldHint);
            if (blocked > 0) {
                hint = hint + "\n" + Translator.get(Keys.PrivacyShieldBlockedCount, String.valueOf(blocked));
            }
            UiSheetComponents.addCardHint(activity, p, rtl, masterCard, hint);
            content.addView(masterCard, UiSheetComponents.matchWrap());

            // 2. Telemetry & Leak Protection
            telemetryCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShieldTelemetrySection),
                    Color.rgb(90, 145, 255), UiDesign.ICON_GHOST));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, telemetryCard,
                    Translator.get(Keys.PrivacyShieldDisableAnalytics),
                    Translator.get(Keys.PrivacyShieldDisableAnalyticsDesc),
                    () -> state.disableAnalytics, v -> state.disableAnalytics = v, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, telemetryCard,
                    Translator.get(Keys.PrivacyShieldDisableCallDebug),
                    Translator.get(Keys.PrivacyShieldDisableCallDebugDesc),
                    () -> state.disableCallDebugUpload, v -> state.disableCallDebugUpload = v, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, telemetryCard,
                    Translator.get(Keys.PrivacyShieldSuppressScreenshot),
                    Translator.get(Keys.PrivacyShieldSuppressScreenshotDesc),
                    () -> state.suppressScreenshotNotice, v -> state.suppressScreenshotNotice = v, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, telemetryCard,
                    Translator.get(Keys.PrivacyShieldBlockMiniAppGeo),
                    Translator.get(Keys.PrivacyShieldBlockMiniAppGeoDesc),
                    () -> state.blockMiniAppGeolocation, v -> state.blockMiniAppGeolocation = v, persistAndRefresh, true);
            content.addView(telemetryCard, UiSheetComponents.topMarginLp(activity, 12));

            // 3. Drafts, Search & Secret Chat Guards
            draftsCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShieldDraftsSection),
                    Color.rgb(139, 107, 255), UiDesign.ICON_GHOST));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, draftsCard,
                    Translator.get(Keys.PrivacyShieldDisableDraftPreviews),
                    Translator.get(Keys.PrivacyShieldDisableDraftPreviewsDesc),
                    () -> state.disableDraftLinkPreviews, v -> state.disableDraftLinkPreviews = v, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, draftsCard,
                    Translator.get(Keys.PrivacyShieldKeepDraftsLocal),
                    Translator.get(Keys.PrivacyShieldKeepDraftsLocalDesc),
                    () -> state.keepDraftsLocal, v -> state.keepDraftsLocal = v, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, draftsCard,
                    Translator.get(Keys.PrivacyShieldLocalOnlySearch),
                    Translator.get(Keys.PrivacyShieldLocalOnlySearchDesc),
                    () -> state.localOnlySearch, v -> state.localOnlySearch = v, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, draftsCard,
                    Translator.get(Keys.PrivacyShieldDisableSecretChats),
                    Translator.get(Keys.PrivacyShieldDisableSecretChatsDesc),
                    () -> state.disableIncomingSecretChats, v -> state.disableIncomingSecretChats = v, persistAndRefresh, true);
            content.addView(draftsCard, UiSheetComponents.topMarginLp(activity, 12));

            // 4. Device & Account Safety
            safetyCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShieldSafetySection),
                    Color.rgb(235, 110, 90), UiDesign.ICON_GHOST));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, safetyCard,
                    Translator.get(Keys.PrivacyShieldInstantLock),
                    Translator.get(Keys.PrivacyShieldInstantLockDesc),
                    () -> state.instantPasscodeLock, v -> state.instantPasscodeLock = v, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, safetyCard,
                    Translator.get(Keys.PrivacyShieldReceiveOnly),
                    Translator.get(Keys.PrivacyShieldReceiveOnlyDesc),
                    () -> state.receiveOnlyMode, v -> state.receiveOnlyMode = v, persistAndRefresh, true);
            content.addView(safetyCard, UiSheetComponents.topMarginLp(activity, 12));

            float alpha = state.enabled ? 1.0f : 0.55f;
            telemetryCard.setAlpha(alpha);
            draftsCard.setAlpha(alpha);
            safetyCard.setAlpha(alpha);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
