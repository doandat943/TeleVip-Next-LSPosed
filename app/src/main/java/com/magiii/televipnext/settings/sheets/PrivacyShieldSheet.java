package com.magiii.televipnext.settings.sheets;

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
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Bottom sheet for configuring TeleVip Next's Privacy Shield &amp; Anti-Telemetry suite.
 */
public final class PrivacyShieldSheet {

    private PrivacyShieldSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShield), 0.90f, 680);
            final AtomicBoolean dismissed = new AtomicBoolean(false);
            final AtomicBoolean duressBusy = new AtomicBoolean(false);
            if (sheet.dialog != null) {
                sheet.dialog.setOnDismissListener(d -> dismissed.set(true));
            }

            final PrivacyShieldConfig.State state = PrivacyShieldConfig.loadCopy();

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            final LinearLayout[][] pagesRef = new LinearLayout[1][];
            Runnable persistAndRefresh = () -> {
                PrivacyShieldConfig.save(state);
                float alpha = state.enabled ? 1.0f : 0.55f;
                if (pagesRef[0] != null) {
                    for (LinearLayout pg : pagesRef[0]) {
                        pg.setAlpha(alpha);
                    }
                }
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            // Pinned compact master toggle with blocked count subtitle when > 0
            long blocked = PrivacyShieldHooks.getTotalBlockedCount();
            String blockedSubtitle = blocked > 0
                    ? Translator.get(Keys.PrivacyShieldBlockedCount, String.valueOf(blocked))
                    : null;
            masterSwRef[0] = UiSheetComponents.addPinnedMasterCard(
                    activity, sheet, p, mediumTf, rtl,
                    Translator.get(Keys.PrivacyShield), blockedSubtitle,
                    () -> state.enabled, v -> state.enabled = v, persistAndRefresh);

            UiBottomSheet.TabController tc = sheet.setupTabs(
                    new String[]{
                            Translator.get(Keys.PrivacyShieldTabTracking),
                            Translator.get(Keys.PrivacyShieldTabChats),
                            Translator.get(Keys.PrivacyShieldTabSafety)
                    },
                    0);
            pagesRef[0] = tc.pages;

            // Tab 0: Telemetry & Camera Privacy
            LinearLayout telemetryCard = UiSheetComponents.createCard(activity, p);
            telemetryCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShieldTelemetrySection),
                    Color.rgb(90, 145, 255), UiVectorIcons.ICON_VAULT));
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
            tc.pages[0].addView(telemetryCard, UiSheetComponents.matchWrap());

            LinearLayout cameraCard = UiSheetComponents.createCard(activity, p);
            cameraCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShieldCameraSection),
                    Color.rgb(52, 199, 89), UiVectorIcons.ICON_MEDIA));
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
            tc.pages[0].addView(cameraCard, UiSheetComponents.topMarginLp(activity, 12));

            // Tab 1: Drafts, Search & Secret Chat Guards
            LinearLayout draftsCard = UiSheetComponents.createCard(activity, p);
            draftsCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShieldDraftsSection),
                    Color.rgb(139, 107, 255), UiVectorIcons.ICON_MESSAGES));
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
            tc.pages[1].addView(draftsCard, UiSheetComponents.matchWrap());

            // Tab 2: Lock, Duress PIN & Power-Off Accounts
            LinearLayout safetyCard = UiSheetComponents.createCard(activity, p);
            safetyCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShieldSafetySection),
                    Color.rgb(235, 110, 90), UiVectorIcons.ICON_DEVICES));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, safetyCard,
                    Translator.get(Keys.PrivacyShieldInstantLock),
                    Translator.get(Keys.PrivacyShieldInstantLockDesc),
                    () -> state.instantPasscodeLock, v -> { if (v) ensureMasterEnabled.run(); state.instantPasscodeLock = v; }, persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, safetyCard,
                    Translator.get(Keys.PrivacyShieldReceiveOnly),
                    Translator.get(Keys.PrivacyShieldReceiveOnlyDesc),
                    () -> state.receiveOnlyMode, v -> { if (v) ensureMasterEnabled.run(); state.receiveOnlyMode = v; }, persistAndRefresh, true);

            final TextView[] duressValueRef = new TextView[1];
            duressValueRef[0] = UiSheetComponents.addValueRow(
                    activity, p, null, rtl, safetyCard,
                    Translator.get(Keys.PrivacyShieldDuressPinBtn),
                    Translator.get(Keys.PrivacyShieldDuressPinHint),
                    formatDuressStatus(state),
                    () -> showDuressPinDialog(activity, sheet, state, duressValueRef[0], dismissed, duressBusy, () -> {
                        if (state.duressPinHash != null && !state.duressPinHash.isEmpty()) {
                            ensureMasterEnabled.run();
                        }
                        persistAndRefresh.run();
                    }),
                    true);
            tc.pages[2].addView(safetyCard, UiSheetComponents.matchWrap());

            LinearLayout accountsCard = UiSheetComponents.createCard(activity, p);
            accountsCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShieldPowerOffAccounts),
                    Color.rgb(235, 110, 90), UiVectorIcons.ICON_DEVICES));
            accountsCard.addView(UiSheetComponents.createDivider(activity, p));
            TextView powerHint = UiSheetComponents.addCardHint(activity, p, rtl, accountsCard,
                    Translator.get(Keys.PrivacyShieldPowerOffAccountsDesc));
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
                UiSheetComponents.addToggleRow(activity, p, null, rtl, accountsCard,
                        slotInfo.title,
                        slotInfo.subtitle,
                        () -> (state.pausedAccountMask & (1 << accountSlot)) != 0,
                        v -> {
                            if (v) ensureMasterEnabled.run();
                            PrivacyShieldConfig.setAccountPaused(state, accountSlot, v);
                        },
                        persistAndRefresh, true);
            }
            tc.pages[2].addView(accountsCard, UiSheetComponents.topMarginLp(activity, 12));

            float alpha = state.enabled ? 1.0f : 0.55f;
            for (LinearLayout pg : tc.pages) {
                pg.setAlpha(alpha);
            }
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static String formatDuressStatus(PrivacyShieldConfig.State state) {
        boolean hasPin = state != null && state.duressPinHash != null && !state.duressPinHash.isEmpty();
        return Translator.get(hasPin ? Keys.CopyAttrOn : Keys.CopyAttrOff);
    }

    private static void showDuressPinDialog(
            Activity activity,
            UiBottomSheet sheet,
            PrivacyShieldConfig.State state,
            TextView valueRef,
            AtomicBoolean dismissed,
            AtomicBoolean duressBusy,
            Runnable persistAndRefresh) {
        final boolean hadPin = state.duressPinHash != null && !state.duressPinHash.isEmpty();
        EditText et = UiDialog.createEditText(
                activity,
                Translator.get(Keys.PrivacyShieldDuressPinHint),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        Runnable confirmClear = () -> new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.ClearAction) + " \u2014 " + Translator.get(Keys.PrivacyShieldDuressPinBtn))
                .setMessage(Translator.get(Keys.PrivacyShieldDuressPinClearConfirm))
                .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                    state.duressPinHash = "";
                    persistAndRefresh.run();
                    if (valueRef != null) valueRef.setText(formatDuressStatus(state));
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
                            sheet.showToast(Translator.get(Keys.PrivacyShieldDuressPinLengthHint));
                        }
                        return;
                    }
                    if (raw.length() < 4) {
                        sheet.showToast(Translator.get(Keys.PrivacyShieldDuressPinLengthHint));
                        return;
                    }
                    if (!duressBusy.compareAndSet(false, true)) return;
                    ModuleStorage.getStorage().post(() -> {
                        String hashed = PrivacyShieldConfig.hashDuressPin(raw);
                        MainThread.post(() -> {
                            duressBusy.set(false);
                            if (dismissed.get() || activity.isFinishing()
                                    || (sheet.dialog != null && !sheet.dialog.isShowing())) {
                                return;
                            }
                            if (hashed == null || hashed.isEmpty()) {
                                sheet.showToast(Translator.get(Keys.PrivacyShieldDuressPinLengthHint));
                                return;
                            }
                            state.duressPinHash = hashed;
                            persistAndRefresh.run();
                            if (valueRef != null) valueRef.setText(formatDuressStatus(state));
                            sheet.showToast(Translator.get(Keys.PrivacyShieldDuressPinSet));
                        });
                    });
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
