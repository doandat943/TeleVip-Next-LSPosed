package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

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
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShield), 0.90f, 660);
            LinearLayout content = sheet.content;

            final PrivacyShieldConfig.State state = PrivacyShieldConfig.loadCopy();

            LinearLayout masterCard = UiSheetComponents.createCard(activity, p);
            LinearLayout telemetryCard = UiSheetComponents.createCard(activity, p);
            LinearLayout cameraCard = UiSheetComponents.createCard(activity, p);
            LinearLayout draftsCard = UiSheetComponents.createCard(activity, p);
            LinearLayout safetyCard = UiSheetComponents.createCard(activity, p);

            Runnable persistAndRefresh = () -> {
                PrivacyShieldConfig.save(state);
                float alpha = state.enabled ? 1.0f : 0.55f;
                telemetryCard.setAlpha(alpha);
                cameraCard.setAlpha(alpha);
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
                    Color.rgb(90, 145, 255), UiDesign.ICON_VAULT));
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
            UiSheetComponents.addToggleRow(activity, p, null, rtl, telemetryCard,
                    Translator.get(Keys.PrivacyShieldBypassEmulator),
                    Translator.get(Keys.PrivacyShieldBypassEmulatorDesc),
                    () -> state.bypassEmulatorCheck, v -> state.bypassEmulatorCheck = v, persistAndRefresh, true);
            content.addView(telemetryCard, UiSheetComponents.topMarginLp(activity, 12));

            // 3. Camera & Contacts Privacy
            cameraCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShieldCameraSection),
                    Color.rgb(52, 199, 89), UiDesign.ICON_MEDIA));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, cameraCard,
                    Translator.get(Keys.PrivacyShieldGalleryCameraOnTap),
                    Translator.get(Keys.PrivacyShieldGalleryCameraOnTapDesc),
                    () -> state.galleryCameraOnTap, v -> state.galleryCameraOnTap = v, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, cameraCard,
                    Translator.get(Keys.PrivacyShieldHideCameraTile),
                    Translator.get(Keys.PrivacyShieldHideCameraTileDesc),
                    () -> state.hideGalleryCameraTile, v -> state.hideGalleryCameraTile = v, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, cameraCard,
                    Translator.get(Keys.PrivacyShieldCameraRearLens),
                    Translator.get(Keys.PrivacyShieldCameraRearLensDesc),
                    () -> state.cameraRearLensDefault, v -> state.cameraRearLensDefault = v, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, cameraCard,
                    Translator.get(Keys.PrivacyShieldDontShareNumber),
                    Translator.get(Keys.PrivacyShieldDontShareNumberDesc),
                    () -> state.dontShareNumberByDefault, v -> state.dontShareNumberByDefault = v, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, cameraCard,
                    Translator.get(Keys.PrivacyShieldDontNotifyContacts),
                    Translator.get(Keys.PrivacyShieldDontNotifyContactsDesc),
                    () -> state.dontNotifyContactsOnJoin, v -> state.dontNotifyContactsOnJoin = v, persistAndRefresh, true);
            content.addView(cameraCard, UiSheetComponents.topMarginLp(activity, 12));

            // 4. Drafts, Search & Secret Chat Guards
            draftsCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShieldDraftsSection),
                    Color.rgb(139, 107, 255), UiDesign.ICON_MESSAGES));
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

            // 5. Device, Power-Off Accounts & Duress Safety
            safetyCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShieldSafetySection),
                    Color.rgb(235, 110, 90), UiDesign.ICON_DEVICES));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, safetyCard,
                    Translator.get(Keys.PrivacyShieldInstantLock),
                    Translator.get(Keys.PrivacyShieldInstantLockDesc),
                    () -> state.instantPasscodeLock, v -> state.instantPasscodeLock = v, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, safetyCard,
                    Translator.get(Keys.PrivacyShieldReceiveOnly),
                    Translator.get(Keys.PrivacyShieldReceiveOnlyDesc),
                    () -> state.receiveOnlyMode, v -> state.receiveOnlyMode = v, persistAndRefresh, true);

            // Power-off accounts (per-slot pause toggles 1..4)
            safetyCard.addView(UiSheetComponents.createDivider(activity, p));
            TextView powerHint = UiSheetComponents.addCardHint(activity, p, rtl, safetyCard,
                    Translator.get(Keys.PrivacyShieldPowerOffAccounts) + " — "
                            + Translator.get(Keys.PrivacyShieldPowerOffAccountsDesc));
            if (powerHint.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams hp = (LinearLayout.LayoutParams) powerHint.getLayoutParams();
                hp.topMargin = UiSheetComponents.dp(activity, 10);
                hp.bottomMargin = UiSheetComponents.dp(activity, 4);
                powerHint.setLayoutParams(hp);
            }
            for (int slot = 0; slot < 4; slot++) {
                final int accountSlot = slot;
                UiSheetComponents.addToggleRow(activity, p, null, rtl, safetyCard,
                        Translator.get(Keys.PrivacyShieldAccountSlot, String.valueOf(slot + 1)),
                        null,
                        () -> (state.pausedAccountMask & (1 << accountSlot)) != 0,
                        v -> PrivacyShieldConfig.setAccountPaused(state, accountSlot, v),
                        persistAndRefresh, true);
            }

            // Duress Passcode button
            int pad = UiSheetComponents.dp(activity, 14);
            TextView duressBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.PrivacyShieldDuressPinBtn)
                            + (state.duressPinHash != null && !state.duressPinHash.isEmpty() ? " ✓" : ""),
                    UiSheetComponents.BUTTON_SECONDARY);
            duressBtn.setOnClickListener(v -> showDuressPinDialog(activity, state, duressBtn, persistAndRefresh));
            LinearLayout.LayoutParams dLp = UiSheetComponents.matchWrap();
            dLp.setMargins(pad, UiSheetComponents.dp(activity, 10), pad, pad);
            safetyCard.addView(duressBtn, dLp);
            content.addView(safetyCard, UiSheetComponents.topMarginLp(activity, 12));

            float alpha = state.enabled ? 1.0f : 0.55f;
            telemetryCard.setAlpha(alpha);
            cameraCard.setAlpha(alpha);
            draftsCard.setAlpha(alpha);
            safetyCard.setAlpha(alpha);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void showDuressPinDialog(
            Activity activity,
            PrivacyShieldConfig.State state,
            TextView btn,
            Runnable persistAndRefresh) {
        final boolean hadPin = state.duressPinHash != null && !state.duressPinHash.isEmpty();
        EditText et = UiDialog.createEditText(
                activity,
                Translator.get(Keys.PrivacyShieldDuressPinHint),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        Runnable confirmClear = () -> new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.ClearAction) + " \u2014 " + Translator.get(Keys.PrivacyShieldDuressPinBtn))
                .setMessage(Translator.get(Keys.PrivacyShieldDuressPinHint))
                .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                    state.duressPinHash = "";
                    persistAndRefresh.run();
                    btn.setText(Translator.get(Keys.PrivacyShieldDuressPinBtn));
                    Toast.makeText(activity,
                            Translator.get(Keys.PrivacyShieldDuressPinCleared),
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
        UiDialog.Builder builder = new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.PrivacyShieldDuressPinBtn))
                .setMessage(Translator.get(Keys.PrivacyShieldDuressPinHint))
                .setView(et)
                .setPositiveButton(Translator.get(Keys.Done), () -> {
                    String raw = et.getText() != null ? et.getText().toString().trim() : "";
                    if (raw.isEmpty()) {
                        if (hadPin) {
                            confirmClear.run();
                        } else {
                            Toast.makeText(activity,
                                    Translator.get(Keys.HiddenChatsPinLengthHint),
                                    Toast.LENGTH_SHORT).show();
                        }
                        return;
                    }
                    state.duressPinHash = PrivacyShieldConfig.hashDuressPin(raw);
                    persistAndRefresh.run();
                    btn.setText(Translator.get(Keys.PrivacyShieldDuressPinBtn) + " \u2713");
                    Toast.makeText(activity,
                            Translator.get(Keys.PrivacyShieldDuressPinSet),
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null);
        if (hadPin) {
            builder.setNeutralButton(Translator.get(Keys.ClearAction), confirmClear);
        }
        builder.show();
    }
}
