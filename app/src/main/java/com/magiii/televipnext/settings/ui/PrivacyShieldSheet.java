package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldHooks;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.List;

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

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            Runnable persistAndRefresh = () -> {
                PrivacyShieldConfig.save(state);
                float alpha = state.enabled ? 1.0f : 0.55f;
                telemetryCard.setAlpha(alpha);
                cameraCard.setAlpha(alpha);
                draftsCard.setAlpha(alpha);
                safetyCard.setAlpha(alpha);
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            // 1. Master toggle + live blocked stats hint
            masterSwRef[0] = UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, masterCard,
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
            telemetryCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShieldTelemetrySection),
                    Color.rgb(90, 145, 255), UiDesign.ICON_VAULT));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, telemetryCard,
                    Translator.get(Keys.PrivacyShieldDisableAnalytics),
                    Translator.get(Keys.PrivacyShieldDisableAnalyticsDesc),
                    () -> state.disableAnalytics, v -> { if (v) ensureMasterEnabled.run(); state.disableAnalytics = v; }, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, telemetryCard,
                    Translator.get(Keys.PrivacyShieldDisableCallDebug),
                    Translator.get(Keys.PrivacyShieldDisableCallDebugDesc),
                    () -> state.disableCallDebugUpload, v -> { if (v) ensureMasterEnabled.run(); state.disableCallDebugUpload = v; }, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, telemetryCard,
                    Translator.get(Keys.PrivacyShieldSuppressScreenshot),
                    Translator.get(Keys.PrivacyShieldSuppressScreenshotDesc),
                    () -> state.suppressScreenshotNotice, v -> { if (v) ensureMasterEnabled.run(); state.suppressScreenshotNotice = v; }, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, telemetryCard,
                    Translator.get(Keys.PrivacyShieldBlockMiniAppGeo),
                    Translator.get(Keys.PrivacyShieldBlockMiniAppGeoDesc),
                    () -> state.blockMiniAppGeolocation, v -> { if (v) ensureMasterEnabled.run(); state.blockMiniAppGeolocation = v; }, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, telemetryCard,
                    Translator.get(Keys.PrivacyShieldBypassEmulator),
                    Translator.get(Keys.PrivacyShieldBypassEmulatorDesc),
                    () -> state.bypassEmulatorCheck, v -> { if (v) ensureMasterEnabled.run(); state.bypassEmulatorCheck = v; }, persistAndRefresh, true);
            content.addView(telemetryCard, UiSheetComponents.topMarginLp(activity, 12));

            // 3. Camera & Contacts Privacy
            cameraCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShieldCameraSection),
                    Color.rgb(52, 199, 89), UiDesign.ICON_MEDIA));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, cameraCard,
                    Translator.get(Keys.PrivacyShieldGalleryCameraOnTap),
                    Translator.get(Keys.PrivacyShieldGalleryCameraOnTapDesc),
                    () -> state.galleryCameraOnTap, v -> { if (v) ensureMasterEnabled.run(); state.galleryCameraOnTap = v; }, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, cameraCard,
                    Translator.get(Keys.PrivacyShieldHideCameraTile),
                    Translator.get(Keys.PrivacyShieldHideCameraTileDesc),
                    () -> state.hideGalleryCameraTile, v -> { if (v) ensureMasterEnabled.run(); state.hideGalleryCameraTile = v; }, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, cameraCard,
                    Translator.get(Keys.PrivacyShieldCameraRearLens),
                    Translator.get(Keys.PrivacyShieldCameraRearLensDesc),
                    () -> state.cameraRearLensDefault, v -> { if (v) ensureMasterEnabled.run(); state.cameraRearLensDefault = v; }, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, cameraCard,
                    Translator.get(Keys.PrivacyShieldDontShareNumber),
                    Translator.get(Keys.PrivacyShieldDontShareNumberDesc),
                    () -> state.dontShareNumberByDefault, v -> { if (v) ensureMasterEnabled.run(); state.dontShareNumberByDefault = v; }, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, cameraCard,
                    Translator.get(Keys.PrivacyShieldDontNotifyContacts),
                    Translator.get(Keys.PrivacyShieldDontNotifyContactsDesc),
                    () -> state.dontNotifyContactsOnJoin, v -> { if (v) ensureMasterEnabled.run(); state.dontNotifyContactsOnJoin = v; }, persistAndRefresh, true);
            content.addView(cameraCard, UiSheetComponents.topMarginLp(activity, 12));

            // 4. Drafts, Search & Secret Chat Guards
            draftsCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShieldDraftsSection),
                    Color.rgb(139, 107, 255), UiDesign.ICON_MESSAGES));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, draftsCard,
                    Translator.get(Keys.PrivacyShieldDisableDraftPreviews),
                    Translator.get(Keys.PrivacyShieldDisableDraftPreviewsDesc),
                    () -> state.disableDraftLinkPreviews, v -> { if (v) ensureMasterEnabled.run(); state.disableDraftLinkPreviews = v; }, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, draftsCard,
                    Translator.get(Keys.PrivacyShieldKeepDraftsLocal),
                    Translator.get(Keys.PrivacyShieldKeepDraftsLocalDesc),
                    () -> state.keepDraftsLocal, v -> { if (v) ensureMasterEnabled.run(); state.keepDraftsLocal = v; }, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, draftsCard,
                    Translator.get(Keys.PrivacyShieldLocalOnlySearch),
                    Translator.get(Keys.PrivacyShieldLocalOnlySearchDesc),
                    () -> state.localOnlySearch, v -> { if (v) ensureMasterEnabled.run(); state.localOnlySearch = v; }, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, draftsCard,
                    Translator.get(Keys.PrivacyShieldDisableSecretChats),
                    Translator.get(Keys.PrivacyShieldDisableSecretChatsDesc),
                    () -> state.disableIncomingSecretChats, v -> { if (v) ensureMasterEnabled.run(); state.disableIncomingSecretChats = v; }, persistAndRefresh, true);
            content.addView(draftsCard, UiSheetComponents.topMarginLp(activity, 12));

            // 5. Device, Power-Off Accounts & Duress Safety
            safetyCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShieldSafetySection),
                    Color.rgb(235, 110, 90), UiDesign.ICON_DEVICES));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, safetyCard,
                    Translator.get(Keys.PrivacyShieldInstantLock),
                    Translator.get(Keys.PrivacyShieldInstantLockDesc),
                    () -> state.instantPasscodeLock, v -> { if (v) ensureMasterEnabled.run(); state.instantPasscodeLock = v; }, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, safetyCard,
                    Translator.get(Keys.PrivacyShieldReceiveOnly),
                    Translator.get(Keys.PrivacyShieldReceiveOnlyDesc),
                    () -> state.receiveOnlyMode, v -> { if (v) ensureMasterEnabled.run(); state.receiveOnlyMode = v; }, persistAndRefresh, true);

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
            List<AccountSlotInfo> slotsToRender = new ArrayList<>();
            for (int slot = 0; slot < 4; slot++) {
                AccountSlotInfo info = resolveAccountSlotInfo(slot);
                if (info.active || ((state.pausedAccountMask & (1 << slot)) != 0)) {
                    slotsToRender.add(info);
                }
            }
            if (slotsToRender.isEmpty()) {
                for (int slot = 0; slot < 4; slot++) {
                    String slotLabel = Translator.get(Keys.PrivacyShieldAccountSlot, String.valueOf(slot + 1));
                    slotsToRender.add(new AccountSlotInfo(slot, false, slotLabel, null));
                }
            }
            for (AccountSlotInfo slotInfo : slotsToRender) {
                final int accountSlot = slotInfo.slot;
                UiSheetComponents.addToggleRow(activity, p, null, rtl, safetyCard,
                        slotInfo.title,
                        slotInfo.subtitle,
                        () -> (state.pausedAccountMask & (1 << accountSlot)) != 0,
                        v -> {
                            if (v) ensureMasterEnabled.run();
                            PrivacyShieldConfig.setAccountPaused(state, accountSlot, v);
                        },
                        persistAndRefresh, true);
            }

            // Duress Passcode button
            int pad = UiSheetComponents.dp(activity, 14);
            TextView duressBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.PrivacyShieldDuressPinBtn)
                            + (state.duressPinHash != null && !state.duressPinHash.isEmpty() ? " ✓" : ""),
                    UiSheetComponents.BUTTON_SECONDARY);
            duressBtn.setOnClickListener(v -> showDuressPinDialog(activity, sheet, state, duressBtn, () -> {
                if (state.duressPinHash != null && !state.duressPinHash.isEmpty()) {
                    ensureMasterEnabled.run();
                }
                persistAndRefresh.run();
            }));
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
            UiBottomSheet sheet,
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
                    sheet.showToast(Translator.get(Keys.PrivacyShieldDuressPinCleared));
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
                            sheet.showToast(Translator.get(Keys.HiddenChatsPinLengthHint));
                        }
                        return;
                    }
                    state.duressPinHash = PrivacyShieldConfig.hashDuressPin(raw);
                    persistAndRefresh.run();
                    btn.setText(Translator.get(Keys.PrivacyShieldDuressPinBtn) + " \u2713");
                    sheet.showToast(Translator.get(Keys.PrivacyShieldDuressPinSet));
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null);
        if (hadPin) {
            builder.setNeutralButton(Translator.get(Keys.ClearAction), confirmClear);
        }
        builder.show();
    }

    private static final class AccountSlotInfo {
        final int slot;
        final boolean active;
        final String title;
        final String subtitle;

        AccountSlotInfo(int slot, boolean active, String title, String subtitle) {
            this.slot = slot;
            this.active = active;
            this.title = title;
            this.subtitle = subtitle;
        }
    }

    private static AccountSlotInfo resolveAccountSlotInfo(int slot) {
        String slotLabel = Translator.get(Keys.PrivacyShieldAccountSlot, String.valueOf(slot + 1));
        try {
            UserConfig uc = UserConfig.getInstance(slot);
            if (uc.getUserConfig() == null || uc.getClientUserId() <= 0L) {
                return new AccountSlotInfo(slot, false, slotLabel, null);
            }
            TLRPC.User user = uc.getCurrentUser();
            Object rawUser = user.getUser();
            String first = rawUser != null ? MappedReflect.getString(rawUser, "TLRPC$User", "first_name") : null;
            String last = rawUser != null ? MappedReflect.getString(rawUser, "TLRPC$User", "last_name") : null;
            String username = rawUser != null ? MappedReflect.getString(rawUser, "TLRPC$User", "username") : null;
            String displayName = ((first != null ? first : "") + " " + (last != null ? last : "")).trim();
            String handle = (username != null && !username.isEmpty()) ? ("@" + username) : "";

            String title = !displayName.isEmpty() ? displayName : (!handle.isEmpty() ? handle : slotLabel);
            String subtitle;
            if (!displayName.isEmpty()) {
                subtitle = !handle.isEmpty() ? (slotLabel + " \u00B7 " + handle) : slotLabel;
            } else {
                subtitle = !handle.isEmpty() ? slotLabel : null;
            }
            return new AccountSlotInfo(slot, true, title, subtitle);
        } catch (Throwable ignored) {
            return new AccountSlotInfo(slot, false, slotLabel, null);
        }
    }
}
