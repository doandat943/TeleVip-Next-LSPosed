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
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
import android.view.View;
/**
 * Bottom sheet for configuring TeleVip Next's Privacy Shield &amp; Anti-Telemetry suite.
 */
public final class PrivacyShieldSheet {

    private static final UiOptionSpec OPT_DISABLE_ANALYTICS =
            UiOptionSpec.of("DisableAnalytics", Keys.PrivacyShieldDisableAnalytics, Keys.PrivacyShieldDisableAnalyticsDesc);
    private static final UiOptionSpec OPT_DISABLE_CALL_DEBUG =
            UiOptionSpec.of("DisableCallDebug", Keys.PrivacyShieldDisableCallDebug, Keys.PrivacyShieldDisableCallDebugDesc);
    private static final UiOptionSpec OPT_DISABLE_APP_LOGGING =
            UiOptionSpec.of("DisableAppLogging", Keys.DisableAppLogging, Keys.DisableAppLoggingDesc);
    private static final UiOptionSpec OPT_SUPPRESS_SCREENSHOT =
            UiOptionSpec.of("SuppressScreenshot", Keys.PrivacyShieldSuppressScreenshot, Keys.PrivacyShieldSuppressScreenshotDesc);
    private static final UiOptionSpec OPT_BLOCK_MINI_APP_GEO =
            UiOptionSpec.of("BlockMiniAppGeo", Keys.PrivacyShieldBlockMiniAppGeo, Keys.PrivacyShieldBlockMiniAppGeoDesc);
    private static final UiOptionSpec OPT_BYPASS_EMULATOR =
            UiOptionSpec.of("BypassEmulator", Keys.PrivacyShieldBypassEmulator, Keys.PrivacyShieldBypassEmulatorDesc);
    private static final UiOptionSpec OPT_GALLERY_CAMERA =
            UiOptionSpec.of("GalleryCamera", Keys.PrivacyShieldGalleryCamera, Keys.PrivacyShieldGalleryCameraDesc);
    private static final UiOptionSpec OPT_CAMERA_REAR_LENS =
            UiOptionSpec.of("CameraRearLens", Keys.PrivacyShieldCameraRearLens, Keys.PrivacyShieldCameraRearLensDesc);
    private static final UiOptionSpec OPT_DONT_SHARE_NUMBER =
            UiOptionSpec.of("DontShareNumber", Keys.PrivacyShieldDontShareNumber, Keys.PrivacyShieldDontShareNumberDesc);
    private static final UiOptionSpec OPT_BLOCK_CONTACT_SYNC =
            UiOptionSpec.of("BlockContactSync", Keys.PrivacyShieldBlockContactSync, Keys.PrivacyShieldBlockContactSyncDesc);
    private static final UiOptionSpec OPT_STRIP_METADATA =
            UiOptionSpec.of("StripMediaMetadata", Keys.PrivacyShieldStripMetadata, Keys.PrivacyShieldStripMetadataDesc);
    private static final UiOptionSpec OPT_DISABLE_DRAFT_PREVIEWS =
            UiOptionSpec.of("DisableDraftPreviews", Keys.PrivacyShieldDisableDraftPreviews, Keys.PrivacyShieldDisableDraftPreviewsDesc);
    private static final UiOptionSpec OPT_KEEP_DRAFTS_LOCAL =
            UiOptionSpec.of("KeepDraftsLocal", Keys.PrivacyShieldKeepDraftsLocal, Keys.PrivacyShieldKeepDraftsLocalDesc);
    private static final UiOptionSpec OPT_LOCAL_ONLY_SEARCH =
            UiOptionSpec.of("LocalOnlySearch", Keys.PrivacyShieldLocalOnlySearch, Keys.PrivacyShieldLocalOnlySearchDesc);
    private static final UiOptionSpec OPT_DISABLE_SECRET_CHATS =
            UiOptionSpec.of("DisableSecretChats", Keys.PrivacyShieldDisableSecretChats, Keys.PrivacyShieldDisableSecretChatsDesc);
    private static final UiOptionSpec OPT_INSTANT_LOCK =
            UiOptionSpec.of("InstantLock", Keys.PrivacyShieldInstantLock, Keys.PrivacyShieldInstantLockDesc);
    private static final UiOptionSpec OPT_RECEIVE_ONLY =
            UiOptionSpec.of("ReceiveOnly", Keys.PrivacyShieldReceiveOnly, Keys.PrivacyShieldReceiveOnlyDesc);
    private static final UiOptionSpec OPT_DURESS_PIN =
            UiOptionSpec.of("DuressPin", Keys.PrivacyShieldDuressPin, Keys.PrivacyShieldDuressPinHint);
    private static final UiOptionSpec OPT_POWER_OFF_ACCOUNTS =
            UiOptionSpec.of("PowerOffAccounts", Keys.PrivacyShieldPowerOffAccounts, Keys.PrivacyShieldPowerOffAccountsDesc);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
            Keys.PrivacyShield, UiSheetSpec.TAB_PRIVACY, Keys.PrivacyProtectionSettings)
            .keywords("privacy shield analytics log screenshot draft local search secret chat location lock passcode receive only camera gallery rear lens contacts sync import emulator duress pin power off account exif gps metadata xmp mp4 heic webp png jpeg strip")
            .options(
                    OPT_DISABLE_ANALYTICS,
                    OPT_DISABLE_CALL_DEBUG,
                    OPT_DISABLE_APP_LOGGING,
                    OPT_SUPPRESS_SCREENSHOT,
                    OPT_BLOCK_MINI_APP_GEO,
                    OPT_BYPASS_EMULATOR,
                    OPT_GALLERY_CAMERA,
                    OPT_CAMERA_REAR_LENS,
                    OPT_DONT_SHARE_NUMBER,
                    OPT_BLOCK_CONTACT_SYNC,
                    OPT_STRIP_METADATA,
                    OPT_DISABLE_DRAFT_PREVIEWS,
                    OPT_KEEP_DRAFTS_LOCAL,
                    OPT_LOCAL_ONLY_SEARCH,
                    OPT_DISABLE_SECRET_CHATS,
                    OPT_INSTANT_LOCK,
                    OPT_RECEIVE_ONLY,
                    OPT_DURESS_PIN,
                    OPT_POWER_OFF_ACCOUNTS)
            .build();

    private PrivacyShieldSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.PrivacyShield), 0.90f, 680);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            final AtomicBoolean dismissed = new AtomicBoolean(false);
            final AtomicBoolean duressBusy = new AtomicBoolean(false);
            if (sheet.dialog != null) {
                sheet.dialog.setOnDismissListener(d -> dismissed.set(true));
            }

            final PrivacyShieldConfig.State state = PrivacyShieldConfig.loadCopy();

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            final LinearLayout[][] pagesRef = new LinearLayout[1][];
            final Runnable[] syncRearLensRef = new Runnable[1];
            Runnable persistAndRefresh = () -> {
                PrivacyShieldConfig.save(state);
                if (syncRearLensRef[0] != null) syncRearLensRef[0].run();
                ui.applyEnabledAlpha(state.enabled, pagesRef[0]);
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            long blocked = PrivacyShieldHooks.getTotalBlockedCount();
            String blockedSubtitle = blocked > 0
                    ? Translator.get(Keys.PrivacyShieldBlockedCount, String.valueOf(blocked))
                    : null;
            masterSwRef[0] = ui.master(
                    Keys.PrivacyShield, blockedSubtitle,
                    () -> state.enabled, v -> state.enabled = v, persistAndRefresh);

            UiBottomSheet.TabController tc = ui.tabs(
                    Keys.PrivacyShieldTabTracking,
                    Keys.PrivacyShieldTabChats,
                    Keys.PrivacyShieldTabSafety);
            pagesRef[0] = tc.pages;

            LinearLayout telemetryCard = ui.card();
            ui.sectionHeader(telemetryCard, Keys.PrivacyShieldTelemetrySection,
                    Color.rgb(90, 145, 255), UiVectorIcons.ICON_VAULT);
            ui.toggle(telemetryCard, OPT_DISABLE_ANALYTICS,
                    () -> state.disableAnalytics, v -> { if (v) ensureMasterEnabled.run(); state.disableAnalytics = v; }, persistAndRefresh);
            ui.toggle(telemetryCard, OPT_DISABLE_CALL_DEBUG,
                    () -> state.disableCallDebugUpload, v -> { if (v) ensureMasterEnabled.run(); state.disableCallDebugUpload = v; }, persistAndRefresh);
            ui.toggle(telemetryCard, OPT_DISABLE_APP_LOGGING,
                    () -> state.disableAppLogging, v -> { if (v) ensureMasterEnabled.run(); state.disableAppLogging = v; }, persistAndRefresh);
            ui.toggle(telemetryCard, OPT_SUPPRESS_SCREENSHOT,
                    () -> state.suppressScreenshotNotice, v -> { if (v) ensureMasterEnabled.run(); state.suppressScreenshotNotice = v; }, persistAndRefresh);
            ui.toggle(telemetryCard, OPT_BLOCK_MINI_APP_GEO,
                    () -> state.blockMiniAppGeolocation, v -> { if (v) ensureMasterEnabled.run(); state.blockMiniAppGeolocation = v; }, persistAndRefresh);
            ui.toggle(telemetryCard, OPT_BYPASS_EMULATOR,
                    () -> state.bypassEmulatorCheck, v -> { if (v) ensureMasterEnabled.run(); state.bypassEmulatorCheck = v; }, persistAndRefresh);
            tc.pages[0].addView(telemetryCard, UiSheetComponents.matchWrap());

            LinearLayout cameraCard = ui.card();
            ui.sectionHeader(cameraCard, Keys.PrivacyShieldCameraSection,
                    Color.rgb(52, 199, 89), UiVectorIcons.ICON_MEDIA);
            ui.chips(cameraCard, OPT_GALLERY_CAMERA,
                    Translator.get(Keys.PrivacyShieldGalleryCameraDesc),
                    new String[]{
                            Translator.get(Keys.PrivacyShieldGalleryCameraDefault),
                            Translator.get(Keys.PrivacyShieldGalleryCameraOnTapMode),
                            Translator.get(Keys.PrivacyShieldGalleryCameraDisabled)
                    },
                    () -> PrivacyShieldConfig.sanitizeGalleryCameraMode(state.galleryCameraMode),
                    idx -> {
                        int mode = PrivacyShieldConfig.sanitizeGalleryCameraMode(idx);
                        if (mode != PrivacyShieldConfig.GALLERY_CAMERA_DEFAULT) ensureMasterEnabled.run();
                        state.galleryCameraMode = mode;
                        persistAndRefresh.run();
                    },
                    null,
                    true);
            UiDesign.PillSwitchView rearLensSw = ui.toggle(cameraCard, OPT_CAMERA_REAR_LENS,
                    () -> state.cameraRearLensDefault, v -> { if (v) ensureMasterEnabled.run(); state.cameraRearLensDefault = v; }, persistAndRefresh);
            final View rearLensRow = rearLensSw.getParent() instanceof View ? (View) rearLensSw.getParent() : null;
            syncRearLensRef[0] = () -> {
                boolean camDisabled = PrivacyShieldConfig.sanitizeGalleryCameraMode(state.galleryCameraMode)
                        == PrivacyShieldConfig.GALLERY_CAMERA_HIDE;
                String baseDesc = Translator.get(Keys.PrivacyShieldCameraRearLensDesc);
                String desc = camDisabled
                        ? (baseDesc + "\n" + Translator.get(Keys.PrivacyShieldCameraRearLensDisabledHint))
                        : baseDesc;
                UiSheetComponents.setRowSubtitle(rearLensRow, desc);
                UiSheetComponents.applyConditionDisabled(rearLensRow, camDisabled);
            };
            syncRearLensRef[0].run();
            ui.toggle(cameraCard, OPT_DONT_SHARE_NUMBER,
                    () -> state.dontShareNumberByDefault, v -> { if (v) ensureMasterEnabled.run(); state.dontShareNumberByDefault = v; }, persistAndRefresh);
            ui.toggle(cameraCard, OPT_BLOCK_CONTACT_SYNC,
                    () -> state.blockContactSync, v -> { if (v) ensureMasterEnabled.run(); state.blockContactSync = v; }, persistAndRefresh);
            ui.toggle(cameraCard, OPT_STRIP_METADATA,
                    () -> state.stripMediaMetadata, v -> { if (v) ensureMasterEnabled.run(); state.stripMediaMetadata = v; }, persistAndRefresh);
            tc.pages[0].addView(cameraCard, UiSheetComponents.topMarginLp(activity, 12));

            LinearLayout draftsCard = ui.card();
            ui.sectionHeader(draftsCard, Keys.PrivacyShieldDraftsSection,
                    Color.rgb(139, 107, 255), UiVectorIcons.ICON_MESSAGES);
            ui.toggle(draftsCard, OPT_DISABLE_DRAFT_PREVIEWS,
                    () -> state.disableDraftLinkPreviews, v -> { if (v) ensureMasterEnabled.run(); state.disableDraftLinkPreviews = v; }, persistAndRefresh);
            ui.toggle(draftsCard, OPT_KEEP_DRAFTS_LOCAL,
                    () -> state.keepDraftsLocal, v -> { if (v) ensureMasterEnabled.run(); state.keepDraftsLocal = v; }, persistAndRefresh);
            ui.toggle(draftsCard, OPT_LOCAL_ONLY_SEARCH,
                    () -> state.localOnlySearch, v -> { if (v) ensureMasterEnabled.run(); state.localOnlySearch = v; }, persistAndRefresh);
            ui.toggle(draftsCard, OPT_DISABLE_SECRET_CHATS,
                    () -> state.disableIncomingSecretChats, v -> { if (v) ensureMasterEnabled.run(); state.disableIncomingSecretChats = v; }, persistAndRefresh);
            tc.pages[1].addView(draftsCard, UiSheetComponents.matchWrap());

            final boolean passcodeConfigured = PrivacyShieldHooks.isTelegramPasscodeConfigured();
            final String passcodeReason = Translator.get(Keys.PrivacyShieldRequiresPasscode);

            LinearLayout safetyCard = ui.card();
            ui.sectionHeader(safetyCard, Keys.PrivacyShieldSafetySection,
                    Color.rgb(235, 110, 90), UiVectorIcons.ICON_DEVICES);
            String instantLockDesc = passcodeConfigured
                    ? Translator.get(OPT_INSTANT_LOCK.descKey)
                    : (Translator.get(OPT_INSTANT_LOCK.descKey) + "\n" + passcodeReason);
            UiDesign.PillSwitchView instantLockSw = ui.toggleText(
                    safetyCard, OPT_INSTANT_LOCK.id,
                    Translator.get(OPT_INSTANT_LOCK.titleKey), instantLockDesc,
                    () -> passcodeConfigured && state.instantPasscodeLock,
                    v -> {
                        if (!passcodeConfigured) return;
                        if (v) ensureMasterEnabled.run();
                        state.instantPasscodeLock = v;
                    },
                    persistAndRefresh, true);
            if (!passcodeConfigured && instantLockSw.getParent() instanceof View) {
                UiSheetComponents.applyConditionDisabled((View) instantLockSw.getParent(), true);
            }
            ui.toggle(safetyCard, OPT_RECEIVE_ONLY,
                    () -> state.receiveOnlyMode, v -> { if (v) ensureMasterEnabled.run(); state.receiveOnlyMode = v; }, persistAndRefresh);

            final TextView[] duressValueRef = new TextView[1];
            String duressDesc = passcodeConfigured
                    ? Translator.get(OPT_DURESS_PIN.descKey)
                    : (Translator.get(OPT_DURESS_PIN.descKey) + "\n" + passcodeReason);
            duressValueRef[0] = ui.valueText(
                    safetyCard,
                    OPT_DURESS_PIN.id,
                    Translator.get(OPT_DURESS_PIN.titleKey),
                    duressDesc,
                    passcodeConfigured ? formatDuressStatus(state) : Translator.get(Keys.SettingUnavailable),
                    passcodeConfigured
                            ? () -> showDuressPinDialog(activity, sheet, state, duressValueRef[0], dismissed, duressBusy, () -> {
                                if (state.duressPinHash != null && !state.duressPinHash.isEmpty()) {
                                    ensureMasterEnabled.run();
                                }
                                persistAndRefresh.run();
                            })
                            : null,
                    true);
            if (!passcodeConfigured && duressValueRef[0].getParent() instanceof View) {
                UiSheetComponents.applyConditionDisabled((View) duressValueRef[0].getParent(), true);
            }
            tc.pages[2].addView(safetyCard, UiSheetComponents.matchWrap());

            LinearLayout accountsCard = ui.card();
            ui.sectionHeader(accountsCard, Keys.PrivacyShieldPowerOffAccounts,
                    Color.rgb(235, 110, 90), UiVectorIcons.ICON_DEVICES);
            accountsCard.addView(UiSheetComponents.createDivider(activity, p));
            TextView powerHint = ui.hint(accountsCard, Keys.PrivacyShieldPowerOffAccountsDesc);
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
                ui.toggleText(accountsCard, null,
                        slotInfo.title,
                        slotInfo.subtitle,
                        () -> (state.pausedAccountMask & (1 << accountSlot)) != 0,
                        v -> {
                            if (v) ensureMasterEnabled.run();
                            PrivacyShieldConfig.setAccountPaused(state, accountSlot, v);
                        },
                        persistAndRefresh, true);
            }
            ui.bind(accountsCard, OPT_POWER_OFF_ACCOUNTS);
            tc.pages[2].addView(accountsCard, UiSheetComponents.topMarginLp(activity, 12));

            ui.applyEnabledAlpha(state.enabled, tc.pages);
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
                .setTitle(Translator.get(Keys.ClearAction) + " \u2014 " + Translator.get(Keys.PrivacyShieldDuressPin))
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
                .setTitle(Translator.get(Keys.PrivacyShieldDuressPin))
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
