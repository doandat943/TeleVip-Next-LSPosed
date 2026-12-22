package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.hiddenchats.HiddenChatsAuth;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsHooks;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsWifiMonitor;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.settings.NativeFeatureNavigator;
import com.magiii.televipnext.settings.SettingsSheetNavigationHost;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.BiometricSupport;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiChatPickerPage;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.uikit.UiValuePickerRow;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Hidden Chats Vault bottom sheet ({@code FLAG_SECURE} protected):
 * <ul>
 *     <li>First-time setup wizard (set 4–8 digit PIN to enable Vault).</li>
 *     <li>Unlocked Vault showing all hidden chats with live unread badges, 1-tap open into
 *         {@code ChatActivity}, {@code + Add Chats} via {@link UiChatPickerPage}, and Unhide.</li>
 *     <li>Decoy Mode renders a convincing empty Vault without revealing real hidden chats or PINs.</li>
 *     <li>Security &amp; Stealth Controls: Biometric unlock, Notification mode (Suppress / Masked /
 *         Normal), Auto-Lock timer, Discreet triggers (Search / Title long-press), Stealth hide in
 *         Settings, Decoy PIN management, Change PIN, and Lock Now.</li>
 * </ul>
 */
public final class HiddenChatsSheet {

    private static final UiOptionSpec OPT_ADD_CHATS =
            UiOptionSpec.of("AddChats", Keys.HiddenChatsAddChats);
    private static final UiOptionSpec OPT_LOCK_NOW =
            UiOptionSpec.of("LockNow", Keys.HiddenChatsLockNow);
    private static final UiOptionSpec OPT_BIOMETRIC =
            UiOptionSpec.of("Biometric", Keys.HiddenChatsBiometric, Keys.HiddenChatsBiometricDesc);
    private static final UiOptionSpec OPT_NOTIF_MODE =
            UiOptionSpec.of("NotifMode", Keys.HiddenChatsNotifMode);
    private static final UiOptionSpec OPT_AUTO_LOCK =
            UiOptionSpec.of("AutoLock", Keys.HiddenChatsAutoLock);
    private static final UiOptionSpec OPT_TRIGGER_SEARCH =
            UiOptionSpec.of("TriggerSearch", Keys.HiddenChatsTriggerSearch, Keys.HiddenChatsTriggerSearchDesc);
    private static final UiOptionSpec OPT_TRIGGER_TITLE =
            UiOptionSpec.of("TriggerTitle", Keys.HiddenChatsTriggerTitle, Keys.HiddenChatsTriggerTitleDesc);
    private static final UiOptionSpec OPT_TRIGGER_SECRET_TAP =
            UiOptionSpec.of("TriggerSecretTap", Keys.HiddenChatsTriggerSecretTap, Keys.HiddenChatsTriggerSecretTapDesc);
    private static final UiOptionSpec OPT_SECRET_TAP_COUNT =
            UiOptionSpec.of("SecretTapCount", Keys.HiddenChatsSecretTapCount);
    private static final UiOptionSpec OPT_SECRET_TAP_MODE =
            UiOptionSpec.of("SecretTapMode", Keys.HiddenChatsSecretTapMode);
    private static final UiOptionSpec OPT_HIDE_DOUBLE_TAP =
            UiOptionSpec.of("HideDoubleTap", Keys.HiddenChatsHideDoubleTap, Keys.HiddenChatsHideDoubleTapDesc);
    private static final UiOptionSpec OPT_WIFI_RULES =
            UiOptionSpec.of("WifiRules", Keys.HiddenChatsWifiRules, Keys.HiddenChatsWifiRulesDesc);
    private static final UiOptionSpec OPT_WIFI_KEEP_SCREEN_OFF =
            UiOptionSpec.of("WifiKeepScreenOff", Keys.HiddenChatsWifiKeepScreenOff, Keys.HiddenChatsWifiKeepScreenOffDesc);
    private static final UiOptionSpec OPT_WIFI_KEEP_BACKGROUND =
            UiOptionSpec.of("WifiKeepBackground", Keys.HiddenChatsWifiKeepBackground, Keys.HiddenChatsWifiKeepBackgroundDesc);
    private static final UiOptionSpec OPT_WIFI_LOCK_DISCONNECT =
            UiOptionSpec.of("WifiLockDisconnect", Keys.HiddenChatsWifiLockDisconnect, Keys.HiddenChatsWifiLockDisconnectDesc);
    private static final UiOptionSpec OPT_WIFI_MATCH_BSSID =
            UiOptionSpec.of("WifiMatchBssid", Keys.HiddenChatsWifiMatchBssid, Keys.HiddenChatsWifiMatchBssidDesc);
    private static final UiOptionSpec OPT_WIFI_WHITELIST =
            UiOptionSpec.of("WifiWhitelist", Keys.HiddenChatsWifiWhitelist);
    private static final UiOptionSpec OPT_WIFI_BLACKLIST =
            UiOptionSpec.of("WifiBlacklist", Keys.HiddenChatsWifiBlacklist);
    private static final UiOptionSpec OPT_FLAG_SECURE =
            UiOptionSpec.of("FlagSecure", Keys.HiddenChatsFlagSecure, Keys.HiddenChatsFlagSecureDesc);
    private static final UiOptionSpec OPT_STEALTH_SETTINGS =
            UiOptionSpec.of("StealthSettings", Keys.HiddenChatsStealthSettings, Keys.HiddenChatsStealthSettingsDesc);
    private static final UiOptionSpec OPT_CHANGE_PIN =
            UiOptionSpec.of("ChangePin", Keys.HiddenChatsChangePin);
    private static final UiOptionSpec OPT_SET_DECOY_PIN =
            UiOptionSpec.of("SetDecoyPin", Keys.HiddenChatsSetDecoyPin);
    private static final UiOptionSpec OPT_DISABLE_VAULT =
            UiOptionSpec.of("DisableVault", Keys.HiddenChatsDisableVault);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
            Keys.HiddenChats, UiSheetSpec.TAB_PRIVACY, Keys.PrivacyProtectionSettings)
            .stealth()
            .keywords("hidden chats lock pin fingerprint biometric decoy secret hide privacy tap gesture double wifi ssid bssid whitelist blacklist")
            .options(
                    OPT_ADD_CHATS,
                    OPT_LOCK_NOW,
                    OPT_BIOMETRIC,
                    OPT_NOTIF_MODE,
                    OPT_AUTO_LOCK,
                    OPT_TRIGGER_SEARCH,
                    OPT_TRIGGER_TITLE,
                    OPT_TRIGGER_SECRET_TAP,
                    OPT_SECRET_TAP_COUNT,
                    OPT_SECRET_TAP_MODE,
                    OPT_HIDE_DOUBLE_TAP,
                    OPT_WIFI_RULES,
                    OPT_WIFI_KEEP_SCREEN_OFF,
                    OPT_WIFI_KEEP_BACKGROUND,
                    OPT_WIFI_LOCK_DISCONNECT,
                    OPT_WIFI_MATCH_BSSID,
                    OPT_WIFI_WHITELIST,
                    OPT_WIFI_BLACKLIST,
                    OPT_FLAG_SECURE,
                    OPT_STEALTH_SETTINGS,
                    OPT_CHANGE_PIN,
                    OPT_SET_DECOY_PIN,
                    OPT_DISABLE_VAULT)
            .build();

    private HiddenChatsSheet() {}

    /**
     * Entry point from TeleVip Settings row: prompts PIN/Biometric if already configured, or
     * opens the initial PIN setup sheet directly.
     */
    public static void openFromSettings(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        final String pendingOpt = SettingsSheetNavigationHost.consumePendingOption(Keys.HiddenChats);
        HiddenChatsConfig.State st = HiddenChatsConfig.load(activity);
        if (!st.hasPinConfigured()) {
            SettingsSheetNavigationHost.runInSheetScope(
                    Keys.HiddenChats, pendingOpt,
                    () -> showSetupOrUnlocked(activity, p, false, onChanged));
            return;
        }
        if (HiddenChatsSession.isUnlocked()) {
            SettingsSheetNavigationHost.runInSheetScope(
                    Keys.HiddenChats, pendingOpt,
                    () -> showSetupOrUnlocked(activity, p, HiddenChatsSession.isDecoySession(), onChanged));
            return;
        }
        HiddenChatsAuth.promptUnlock(activity, true, decoy -> {
            if (!decoy) HiddenChatsHooks.cancelMaskedNotifications(activity);
            SettingsSheetNavigationHost.runInSheetScope(
                    Keys.HiddenChats, pendingOpt,
                    () -> showSetupOrUnlocked(activity, p, decoy, onChanged));
        });
    }

    public static void showSetupOrUnlocked(Activity activity, boolean decoyMode, Runnable onChanged) {
        showSetupOrUnlocked(activity, null, decoyMode, onChanged);
    }

    public static void showSetupOrUnlocked(
            Activity activity, UiDesign.Palette callerPalette, boolean decoyMode, Runnable onChanged) {
        if (activity == null || activity.isFinishing()) return;
        try {
            final UiDesign.Palette p = callerPalette != null ? callerPalette : UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            int account = UserConfig.getSelectedAccount();
            final AtomicBoolean dismissed = new AtomicBoolean(false);
            final AtomicBoolean pinOpBusy = new AtomicBoolean(false);

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.HiddenChats), 0.90f, 680);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            sheet.enableKeyboardInsets();
            if (sheet.dialog != null) {
                HiddenChatsSession.registerProtectedSheet(sheet.dialog, sheet::dismiss);
                sheet.dialog.setOnDismissListener(d -> {
                    dismissed.set(true);
                    HiddenChatsSession.unregisterProtectedSheet(sheet.dialog);
                });
                if (sheet.dialog.getWindow() != null && HiddenChatsConfig.load(activity).flagSecureEnabled) {
                    sheet.dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                }
            }
            LinearLayout content = sheet.content;

            final HiddenChatsConfig.State state = HiddenChatsConfig.load(activity).copy();

            if (!state.hasPinConfigured()) {
                LinearLayout setupCard = ui.card();
                setupCard.setPadding(UiSheetComponents.dp(activity, 18), UiSheetComponents.dp(activity, 18),
                        UiSheetComponents.dp(activity, 18), UiSheetComponents.dp(activity, 18));

                TextView descTv = new TextView(activity);
                descTv.setText(Translator.get(Keys.HiddenChatsSetupHint));
                descTv.setTextColor(p.textSecondary);
                descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                descTv.setLineSpacing(UiSheetComponents.dp(activity, 3f), 1.0f);
                descTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                descTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                setupCard.addView(descTv, UiSheetComponents.matchWrap());

                TextView setupBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                        Translator.get(Keys.HiddenChatsSetPinBtn), UiSheetComponents.BUTTON_PRIMARY);
                setupBtn.setOnClickListener(v -> HiddenChatsAuth.promptCreatePin(
                        activity, Translator.get(Keys.HiddenChatsCreatePinTitle), null, pin -> {
                            if (!pinOpBusy.compareAndSet(false, true)) return;
                            ModuleStorage.getStorage().post(() -> {
                                String[] hs = HiddenChatsConfig.hashPin(pin);
                                MainThread.post(() -> {
                                    pinOpBusy.set(false);
                                    if (dismissed.get() || activity.isFinishing()
                                            || (sheet.dialog != null && !sheet.dialog.isShowing())) {
                                        return;
                                    }
                                    state.pinHash = hs[0];
                                    state.pinSalt = hs[1];
                                    state.enabled = true;
                                    HiddenChatsConfig.save(activity, state);
                                    HiddenChatsHooks.init();
                                    HiddenChatsSession.markUnlocked(false);
                                    sheet.dismiss();
                                    if (onChanged != null) onChanged.run();
                                    showSetupOrUnlocked(activity, p, false, onChanged);
                                });
                            });
                        }));
                setupBtn.setMinimumHeight(UiSheetComponents.dp(activity, 44));
                LinearLayout.LayoutParams sLp = UiSheetComponents.topMarginLp(activity, 16);
                setupCard.addView(setupBtn, sLp);
                ui.bind(setupBtn, Keys.HiddenChatsSetPinBtn);
                content.addView(setupCard, UiSheetComponents.matchWrap());
                sheet.present(p.light);
                return;
            }

            if (decoyMode) {
                renderDecoyVault(ui, account);
                return;
            }

            sheet.setFixedHeight(true);

            TextView[] topBtns = buildTopActionsBar(activity, sheet, p, mediumTf);
            TextView addChatsBtn = topBtns[0];
            ui.bind(topBtns[0], OPT_ADD_CHATS);
            ui.bind(topBtns[1], OPT_LOCK_NOW);

            LinearLayout chatsContainer = new LinearLayout(activity);
            chatsContainer.setOrientation(LinearLayout.VERTICAL);
            content.addView(chatsContainer, UiSheetComponents.topMarginLp(activity, 12));

            final Runnable[] renderChats = new Runnable[1];
            renderChats[0] = () -> {
                chatsContainer.removeAllViews();
                Set<Long> hiddenIds = HiddenChatsConfig.getHiddenSet(account);
                if (hiddenIds.isEmpty()) {
                    chatsContainer.addView(buildEmptyVaultCard(activity, p, 16, 22), UiSheetComponents.matchWrap());
                    return;
                }

                LinearLayout listCard = ui.card();
                List<Long> ids = new ArrayList<>(hiddenIds);
                for (int i = 0; i < ids.size(); i++) {
                    final long did = ids.get(i);
                    if (i > 0) listCard.addView(UiSheetComponents.createDivider(activity, p));

                    String title = LocalDialogCatalog.resolvePeerTitle(did);
                    if (title == null || title.trim().isEmpty()) title = "Chat " + did;
                    int unread = LocalDialogCatalog.getDialogUnreadCount(account, did);
                    listCard.addView(buildHiddenChatRow(activity, sheet, p, mediumTf, rtl, title, unread, did, () -> {
                        HiddenChatsConfig.setDialogHidden(account, did, false);
                        HiddenChatsHooks.refreshVisibleDialogsLists();
                        renderChats[0].run();
                        sheet.showToast(Translator.get(Keys.HiddenChatsChatUnhiddenToast));
                        if (onChanged != null) onChanged.run();
                    }), UiSheetComponents.matchWrap());
                }
                chatsContainer.addView(listCard, UiSheetComponents.matchWrap());
            };

            addChatsBtn.setOnClickListener(v -> {
                final Map<Long, String> selected = new LinkedHashMap<>();
                for (Long id : HiddenChatsConfig.getHiddenSet(account)) {
                    selected.put(id, LocalDialogCatalog.resolvePeerTitle(id));
                }
                UiChatPickerPage.open(
                        activity, sheet, p, mediumTf, rtl,
                        Translator.get(Keys.HiddenChatsAddChats),
                        UiChatPickerPage.forMap(selected),
                        () -> {
                            HiddenChatsConfig.State fresh = HiddenChatsConfig.load(activity).copy();
                            List<Long> newIds = new ArrayList<>(selected.keySet());
                            fresh.hiddenDialogs.put(String.valueOf(account), newIds);
                            HiddenChatsConfig.save(activity, fresh);
                            for (Long did : newIds) {
                                HiddenChatsHooks.removeTelegramNotificationsForDialog(account, did);
                            }
                            HiddenChatsHooks.refreshVisibleDialogsLists();
                            renderChats[0].run();
                            if (onChanged != null) onChanged.run();
                        });
            });

            LinearLayout secCard = ui.card();
            final Runnable[] refreshNotifChips = new Runnable[1];
            final Runnable[] refreshLockChips = new Runnable[1];
            final Runnable[] refreshGestureControls = new Runnable[1];
            final Runnable[] refreshWifiControls = new Runnable[1];
            Runnable persistSettings = () -> {
                HiddenChatsConfig.State latest = HiddenChatsConfig.load(activity).copy();
                latest.biometricEnabled = state.biometricEnabled;
                latest.notificationMode = state.notificationMode;
                latest.autoLockSeconds = state.autoLockSeconds;
                latest.triggerSearchLongPress = state.triggerSearchLongPress;
                latest.triggerTitleLongPress = state.triggerTitleLongPress;
                latest.triggerSecretTapEnabled = state.triggerSecretTapEnabled;
                latest.triggerSecretTapCount = state.triggerSecretTapCount;
                latest.triggerSecretTapMode = state.triggerSecretTapMode;
                latest.hideOnTitleDoubleTap = state.hideOnTitleDoubleTap;
                latest.stealthHideSettingsEntry = state.stealthHideSettingsEntry;
                latest.flagSecureEnabled = state.flagSecureEnabled;
                latest.wifiRulesEnabled = state.wifiRulesEnabled;
                latest.wifiWhitelistKeepOnScreenOff = state.wifiWhitelistKeepOnScreenOff;
                latest.wifiWhitelistKeepOnBackground = state.wifiWhitelistKeepOnBackground;
                latest.wifiWhitelistLockOnDisconnect = state.wifiWhitelistLockOnDisconnect;
                latest.wifiMatchBssid = state.wifiMatchBssid;
                latest.wifiWhitelist = copyRules(state.wifiWhitelist);
                latest.wifiBlacklist = copyRules(state.wifiBlacklist);
                HiddenChatsConfig.save(activity, latest);
                HiddenChatsWifiMonitor.syncRegistration(activity);
                syncSheetFlagSecure(sheet, state.flagSecureEnabled);
                if (refreshNotifChips[0] != null) refreshNotifChips[0].run();
                if (refreshLockChips[0] != null) refreshLockChips[0].run();
                if (refreshGestureControls[0] != null) refreshGestureControls[0].run();
                if (refreshWifiControls[0] != null) refreshWifiControls[0].run();
                if (onChanged != null) onChanged.run();
            };

            addSecurityControls(ui, secCard, state, persistSettings, refreshNotifChips, refreshLockChips);

            ui.action(secCard, OPT_CHANGE_PIN, p.tokens.accentText, true, () ->
                    HiddenChatsAuth.promptCreatePin(activity, Translator.get(Keys.HiddenChatsChangePin), null, newPin -> {
                        if (!pinOpBusy.compareAndSet(false, true)) return;
                        ModuleStorage.getStorage().post(() -> {
                            HiddenChatsConfig.State latest = HiddenChatsConfig.load(activity).copy();
                            boolean sameAsDecoy = latest.hasDecoyConfigured()
                                    && HiddenChatsConfig.verifyPinHash(newPin, latest.decoyPinHash, latest.decoyPinSalt);
                            String[] hs = sameAsDecoy ? null : HiddenChatsConfig.hashPin(newPin);
                            MainThread.post(() -> {
                                pinOpBusy.set(false);
                                if (dismissed.get() || activity.isFinishing()
                                        || (sheet.dialog != null && !sheet.dialog.isShowing())) {
                                    return;
                                }
                                if (sameAsDecoy) {
                                    sheet.showToast(Translator.get(Keys.HiddenChatsDecoySameError));
                                    return;
                                }
                                latest.pinHash = hs[0];
                                latest.pinSalt = hs[1];
                                HiddenChatsConfig.save(activity, latest);
                                sheet.showToast(Translator.get(Keys.HiddenChatsPinUpdated));
                            });
                        });
                    }));

            final TextView[] decoyRowRef = new TextView[1];
            String decoyLabel = Translator.get(state.hasDecoyConfigured()
                    ? Keys.HiddenChatsRemoveDecoyPin
                    : Keys.HiddenChatsSetDecoyPin);
            decoyRowRef[0] = ui.actionText(
                    secCard, OPT_SET_DECOY_PIN.id, decoyLabel, p.textPrimary, true, () -> {
                        HiddenChatsConfig.State latest = HiddenChatsConfig.load(activity).copy();
                        if (latest.hasDecoyConfigured()) {
                            new UiDialog.Builder(activity)
                                    .setTitle(Translator.get(Keys.HiddenChatsRemoveDecoyPin))
                                    .setMessage(Translator.get(Keys.HiddenChatsRemoveDecoyPinConfirm))
                                    .setPositiveButton(Translator.get(Keys.HiddenChatsRemoveDecoyPin), () -> {
                                        HiddenChatsConfig.State cur = HiddenChatsConfig.load(activity).copy();
                                        cur.decoyPinHash = "";
                                        cur.decoyPinSalt = "";
                                        HiddenChatsConfig.save(activity, cur);
                                        state.decoyPinHash = "";
                                        state.decoyPinSalt = "";
                                        if (decoyRowRef[0] != null) {
                                            decoyRowRef[0].setText(Translator.get(Keys.HiddenChatsSetDecoyPin));
                                        }
                                        sheet.showToast(Translator.get(Keys.HiddenChatsDecoyRemoved));
                                    })
                                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                                    .show();
                        } else {
                            HiddenChatsAuth.promptCreatePin(activity, Translator.get(Keys.HiddenChatsSetDecoyPin), null, decoyPin -> {
                                if (!pinOpBusy.compareAndSet(false, true)) return;
                                ModuleStorage.getStorage().post(() -> {
                                    HiddenChatsConfig.State cur = HiddenChatsConfig.load(activity).copy();
                                    boolean sameAsReal = HiddenChatsConfig.verifyPinHash(decoyPin, cur.pinHash, cur.pinSalt);
                                    String[] hs = sameAsReal ? null : HiddenChatsConfig.hashPin(decoyPin);
                                    MainThread.post(() -> {
                                        pinOpBusy.set(false);
                                        if (dismissed.get() || activity.isFinishing()
                                                || (sheet.dialog != null && !sheet.dialog.isShowing())) {
                                            return;
                                        }
                                        if (sameAsReal) {
                                            sheet.showToast(Translator.get(Keys.HiddenChatsDecoySameError));
                                            return;
                                        }
                                        cur.decoyPinHash = hs[0];
                                        cur.decoyPinSalt = hs[1];
                                        HiddenChatsConfig.save(activity, cur);
                                        state.decoyPinHash = hs[0];
                                        state.decoyPinSalt = hs[1];
                                        if (decoyRowRef[0] != null) {
                                            decoyRowRef[0].setText(Translator.get(Keys.HiddenChatsRemoveDecoyPin));
                                        }
                                        sheet.showToast(Translator.get(Keys.HiddenChatsDecoySaved));
                                    });
                                });
                            });
                        }
                    });

            ui.action(secCard, OPT_DISABLE_VAULT, p.tokens.dangerRed, true, () ->
                    new UiDialog.Builder(activity)
                            .setTitle(Translator.get(Keys.HiddenChatsDisableVault))
                            .setMessage(Translator.get(Keys.HiddenChatsDisableConfirm))
                            .setPositiveButton(Translator.get(Keys.HiddenChatsDisableVault), () -> {
                                HiddenChatsConfig.State fresh = new HiddenChatsConfig.State();
                                HiddenChatsConfig.save(activity, fresh);
                                HiddenChatsWifiMonitor.syncRegistration(activity);
                                HiddenChatsSession.lockNow();
                                HiddenChatsHooks.refreshVisibleDialogsLists();
                                sheet.showToast(Translator.get(Keys.HiddenChatsDisabledToast));
                                sheet.dismiss();
                                if (onChanged != null) onChanged.run();
                            })
                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                            .show());

            content.addView(secCard, UiSheetComponents.topMarginLp(activity, 12));
            content.addView(addTriggersCard(ui, state, persistSettings, refreshGestureControls),
                    UiSheetComponents.topMarginLp(activity, 12));
            content.addView(addWifiRulesCard(ui, state, persistSettings, refreshWifiControls),
                    UiSheetComponents.topMarginLp(activity, 12));

            renderChats[0].run();
            refreshNotifChips[0].run();
            refreshLockChips[0].run();
            if (refreshGestureControls[0] != null) refreshGestureControls[0].run();
            if (refreshWifiControls[0] != null) refreshWifiControls[0].run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void renderDecoyVault(UiSheetScope ui, int account) {
        Activity activity = ui.activity;
        UiBottomSheet sheet = ui.sheet;
        UiDesign.Palette p = ui.palette;
        Typeface mediumTf = ui.mediumTf;
        boolean rtl = ui.rtl;

        sheet.setFixedHeight(true);
        LinearLayout content = sheet.content;
        final Map<Long, String> decoySelected = new LinkedHashMap<>();
        final HiddenChatsConfig.State decoyState = new HiddenChatsConfig.State();

        TextView[] topBtns = buildTopActionsBar(activity, sheet, p, mediumTf);
        TextView addChatsBtn = topBtns[0];
        ui.bind(topBtns[0], OPT_ADD_CHATS);
        ui.bind(topBtns[1], OPT_LOCK_NOW);

        LinearLayout chatsContainer = new LinearLayout(activity);
        chatsContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(chatsContainer, UiSheetComponents.topMarginLp(activity, 12));

        final Runnable[] renderDecoyChats = new Runnable[1];
        renderDecoyChats[0] = () -> {
            chatsContainer.removeAllViews();
            if (decoySelected.isEmpty()) {
                chatsContainer.addView(buildEmptyVaultCard(activity, p, 16, 22), UiSheetComponents.matchWrap());
                return;
            }
            LinearLayout listCard = ui.card();
            List<Map.Entry<Long, String>> entries = new ArrayList<>(decoySelected.entrySet());
            for (int i = 0; i < entries.size(); i++) {
                final long did = entries.get(i).getKey();
                if (i > 0) listCard.addView(UiSheetComponents.createDivider(activity, p));
                String rawTitle = entries.get(i).getValue();
                String title = (rawTitle != null && !rawTitle.trim().isEmpty())
                        ? rawTitle : LocalDialogCatalog.resolvePeerTitle(did);
                if (title == null || title.trim().isEmpty()) title = "Chat " + did;
                int unread = LocalDialogCatalog.getDialogUnreadCount(account, did);
                listCard.addView(buildHiddenChatRow(activity, sheet, p, mediumTf, rtl, title, unread, did, () -> {
                    decoySelected.remove(did);
                    renderDecoyChats[0].run();
                    sheet.showToast(Translator.get(Keys.HiddenChatsChatUnhiddenToast));
                }), UiSheetComponents.matchWrap());
            }
            chatsContainer.addView(listCard, UiSheetComponents.matchWrap());
        };

        addChatsBtn.setOnClickListener(v -> UiChatPickerPage.open(
                activity, sheet, p, mediumTf, rtl,
                Translator.get(Keys.HiddenChatsAddChats),
                UiChatPickerPage.forMap(decoySelected),
                renderDecoyChats[0]));

        LinearLayout secCard = ui.card();
        final Runnable[] refreshNotifChips = new Runnable[1];
        final Runnable[] refreshLockChips = new Runnable[1];
        final Runnable[] refreshGestureControls = new Runnable[1];
        final Runnable[] refreshWifiControls = new Runnable[1];
        Runnable applyInMemoryOnly = () -> {
            syncSheetFlagSecure(sheet, decoyState.flagSecureEnabled);
            if (refreshNotifChips[0] != null) refreshNotifChips[0].run();
            if (refreshLockChips[0] != null) refreshLockChips[0].run();
            if (refreshGestureControls[0] != null) refreshGestureControls[0].run();
            if (refreshWifiControls[0] != null) refreshWifiControls[0].run();
        };

        addSecurityControls(ui, secCard, decoyState, applyInMemoryOnly, refreshNotifChips, refreshLockChips);

        ui.action(secCard, OPT_CHANGE_PIN, p.tokens.accentText, true, () ->
                HiddenChatsAuth.promptCreatePin(activity, Translator.get(Keys.HiddenChatsChangePin), null,
                        newPin -> sheet.showToast(Translator.get(Keys.HiddenChatsPinUpdated))));

        ui.action(secCard, OPT_SET_DECOY_PIN, p.textPrimary, true, () ->
                HiddenChatsAuth.promptCreatePin(activity, Translator.get(Keys.HiddenChatsSetDecoyPin), null,
                        decoyPin -> sheet.showToast(Translator.get(Keys.HiddenChatsDecoySaved))));

        ui.action(secCard, OPT_DISABLE_VAULT, p.tokens.dangerRed, true, () ->
                new UiDialog.Builder(activity)
                        .setTitle(Translator.get(Keys.HiddenChatsDisableVault))
                        .setMessage(Translator.get(Keys.HiddenChatsDisableConfirm))
                        .setPositiveButton(Translator.get(Keys.HiddenChatsDisableVault), () -> {
                            HiddenChatsSession.lockNow();
                            sheet.dismiss();
                        })
                        .setNegativeButton(Translator.get(Keys.Cancel), null)
                        .show());

        content.addView(secCard, UiSheetComponents.topMarginLp(activity, 12));
        content.addView(addTriggersCard(ui, decoyState, applyInMemoryOnly, refreshGestureControls),
                UiSheetComponents.topMarginLp(activity, 12));
        content.addView(addWifiRulesCard(ui, decoyState, applyInMemoryOnly, refreshWifiControls),
                UiSheetComponents.topMarginLp(activity, 12));

        renderDecoyChats[0].run();
        refreshNotifChips[0].run();
        refreshLockChips[0].run();
        if (refreshGestureControls[0] != null) refreshGestureControls[0].run();
        if (refreshWifiControls[0] != null) refreshWifiControls[0].run();
        sheet.present(p.light);
    }

    private static TextView[] buildTopActionsBar(
            Activity activity, UiBottomSheet sheet, UiDesign.Palette p, Typeface mediumTf) {
        LinearLayout topActions = new LinearLayout(activity);
        topActions.setOrientation(LinearLayout.HORIZONTAL);
        topActions.setGravity(Gravity.CENTER_VERTICAL);

        TextView addChatsBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                "+ " + Translator.get(Keys.HiddenChatsAddChats), UiSheetComponents.BUTTON_PRIMARY);
        TextView lockNowBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                Translator.get(Keys.HiddenChatsLockNow), UiSheetComponents.BUTTON_SECONDARY);
        lockNowBtn.setOnClickListener(v -> {
            sheet.showToast(Translator.get(Keys.HiddenChatsLockedToast));
            HiddenChatsSession.lockNow();
            sheet.dismiss();
        });

        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f);
        aLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        topActions.addView(addChatsBtn, aLp);
        topActions.addView(lockNowBtn, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sheet.content.addView(topActions, UiSheetComponents.matchWrap());
        return new TextView[]{addChatsBtn, lockNowBtn};
    }

    private static LinearLayout buildEmptyVaultCard(Activity activity, UiDesign.Palette p, int padH, int padV) {
        LinearLayout emptyCard = UiSheetComponents.createCard(activity, p);
        emptyCard.setPadding(UiSheetComponents.dp(activity, padH), UiSheetComponents.dp(activity, padV),
                UiSheetComponents.dp(activity, padH), UiSheetComponents.dp(activity, padV));
        TextView emptyTv = new TextView(activity);
        emptyTv.setText(Translator.get(Keys.HiddenChatsEmpty));
        emptyTv.setTextColor(p.textSecondary);
        emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        emptyTv.setGravity(Gravity.CENTER);
        emptyCard.addView(emptyTv, UiSheetComponents.matchWrap());
        return emptyCard;
    }

    private static LinearLayout buildHiddenChatRow(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String title,
            int unread,
            long did,
            Runnable onUnhide) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padH = UiSheetComponents.dp(activity, 14);
        int padV = UiSheetComponents.dp(activity, 10);
        row.setPadding(padH, padV, padH, padV);
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        TextView titleTv = new TextView(activity);
        titleTv.setText(title);
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        titleTv.setTypeface(mediumTf);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        row.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (unread > 0) {
            TextView badge = new TextView(activity);
            badge.setText(unread > 999 ? "999+" : String.valueOf(unread));
            badge.setTextColor(p.tokens.onAccentText);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            badge.setTypeface(mediumTf);
            badge.setPadding(UiSheetComponents.dp(activity, 8), UiSheetComponents.dp(activity, 2),
                    UiSheetComponents.dp(activity, 8), UiSheetComponents.dp(activity, 2));
            GradientDrawable bbg = new GradientDrawable();
            bbg.setCornerRadius(UiSheetComponents.dp(activity, 10));
            bbg.setColor(p.accentBlue);
            badge.setBackground(bbg);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.setMarginStart(UiSheetComponents.dp(activity, 8));
            blp.setMarginEnd(UiSheetComponents.dp(activity, 6));
            row.addView(badge, blp);
        }

        TextView unhideBtn = new TextView(activity);
        unhideBtn.setText(Translator.get(Keys.HiddenChatsUnhideAction));
        unhideBtn.setTextColor(p.tokens.dangerRed);
        unhideBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        unhideBtn.setTypeface(mediumTf);
        unhideBtn.setGravity(Gravity.CENTER);
        unhideBtn.setMinimumWidth(UiSheetComponents.dp(activity, 40));
        unhideBtn.setMinimumHeight(UiSheetComponents.dp(activity, 40));
        unhideBtn.setPadding(UiSheetComponents.dp(activity, 10), UiSheetComponents.dp(activity, 8),
                UiSheetComponents.dp(activity, 10), UiSheetComponents.dp(activity, 8));
        unhideBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, 10)));
        UiDesign.attachPressScale(unhideBtn);
        unhideBtn.setOnClickListener(v -> {
            if (onUnhide != null) onUnhide.run();
        });
        LinearLayout.LayoutParams ulp = UiSheetComponents.wrapWrap();
        ulp.setMarginStart(UiSheetComponents.dp(activity, 6));
        row.addView(unhideBtn, ulp);

        row.setOnClickListener(v -> {
            sheet.dismiss();
            NativeFeatureNavigator.openChat(activity, did);
        });
        return row;
    }

    private static void addSecurityControls(
            UiSheetScope ui,
            LinearLayout secCard,
            HiddenChatsConfig.State targetState,
            Runnable onMutated,
            Runnable[] refreshNotifChips,
            Runnable[] refreshLockChips) {
        ui.sectionHeader(secCard, Keys.HiddenChatsSecuritySection,
                Color.rgb(139, 107, 255), UiVectorIcons.ICON_GHOST);

        final boolean bioAvailable = BiometricSupport.isAvailable(ui.activity);
        String bioDesc = bioAvailable
                ? Translator.get(OPT_BIOMETRIC.descKey)
                : (Translator.get(OPT_BIOMETRIC.descKey) + "\n" + Translator.get(Keys.BiometricUnavailableReason));
        UiDesign.PillSwitchView bioSw = ui.toggleText(secCard, OPT_BIOMETRIC.id,
                Translator.get(OPT_BIOMETRIC.titleKey), bioDesc,
                () -> bioAvailable && targetState.biometricEnabled,
                v -> {
                    if (bioAvailable) targetState.biometricEnabled = v;
                },
                onMutated, true);
        if (!bioAvailable && bioSw.getParent() instanceof View) {
            UiSheetComponents.applyConditionDisabled((View) bioSw.getParent(), true);
        }

        String[] notifLabels = {
                Translator.get(Keys.HiddenChatsNotifSuppress),
                Translator.get(Keys.HiddenChatsNotifMasked),
                Translator.get(Keys.HiddenChatsNotifNormal)
        };
        refreshNotifChips[0] = ui.chips(secCard, OPT_NOTIF_MODE, notifLabels,
                () -> targetState.notificationMode, idx -> {
                    targetState.notificationMode = idx;
                    if (onMutated != null) onMutated.run();
                }, true);

        ui.sheet.enableKeyboardInsets();
        final String nowLbl = Translator.get(Keys.HiddenChatsAutoLockNow);
        String[] lockLabels = {nowLbl, "30s", "1m", "5m"};
        UiValuePickerRow.Spec lockSpec = UiValuePickerRow.Spec
                .builder(Translator.get(Keys.HiddenChatsAutoLock), 0, 3600,
                        Math.max(0, Math.min(3600, targetState.autoLockSeconds)))
                .step(30)
                .presets(HiddenChatsConfig.AUTO_LOCK_PRESETS, lockLabels)
                .equalWidthPresets(true)
                .stepper(true)
                .directEdit(true)
                .slider(false)
                .inputHint("0 \u2013 3600s")
                .formatter(sec -> formatAutoLockSeconds(sec, nowLbl))
                .onChanged((val, fromUser, finished) -> {
                    if (!fromUser) return;
                    targetState.autoLockSeconds = val;
                    if (finished && onMutated != null) onMutated.run();
                })
                .build();
        UiValuePickerRow.Handle lockHandle = ui.valuePicker(secCard, OPT_AUTO_LOCK, lockSpec, true);
        refreshLockChips[0] = () -> lockHandle.setValue(Math.max(0, Math.min(3600, targetState.autoLockSeconds)));

        ui.toggle(secCard, OPT_FLAG_SECURE,
                () -> targetState.flagSecureEnabled, v -> targetState.flagSecureEnabled = v, onMutated);

        ui.toggle(secCard, OPT_STEALTH_SETTINGS,
                () -> targetState.stealthHideSettingsEntry, v -> targetState.stealthHideSettingsEntry = v, onMutated);
    }

    private static LinearLayout addTriggersCard(
            UiSheetScope ui,
            HiddenChatsConfig.State targetState,
            Runnable onMutated,
            Runnable[] refreshOut) {
        LinearLayout card = ui.card();
        ui.sectionHeader(card, Keys.HiddenChatsTriggersSection,
                Color.rgb(52, 170, 220), UiVectorIcons.ICON_UI);

        ui.toggle(card, OPT_TRIGGER_SEARCH,
                () -> targetState.triggerSearchLongPress, v -> targetState.triggerSearchLongPress = v, onMutated, false);

        ui.toggle(card, OPT_TRIGGER_TITLE,
                () -> targetState.triggerTitleLongPress, v -> targetState.triggerTitleLongPress = v, onMutated);

        ui.toggle(card, OPT_TRIGGER_SECRET_TAP,
                () -> targetState.triggerSecretTapEnabled, v -> targetState.triggerSecretTapEnabled = v, onMutated);

        LinearLayout secretTapSub = new LinearLayout(ui.activity);
        secretTapSub.setOrientation(LinearLayout.VERTICAL);

        int[] tapPresets = {2, 3, 4, 5, 6, 7};
        UiValuePickerRow.Spec tapSpec = UiValuePickerRow.Spec
                .builder(Translator.get(Keys.HiddenChatsSecretTapCount),
                        HiddenChatsConfig.MIN_SECRET_TAP_COUNT,
                        HiddenChatsConfig.MAX_SECRET_TAP_COUNT,
                        clampTapCount(targetState.triggerSecretTapCount))
                .step(1)
                .presets(tapPresets)
                .equalWidthPresets(true)
                .stepper(true)
                .directEdit(false)
                .slider(false)
                .formatter(String::valueOf)
                .onChanged((val, fromUser, finished) -> {
                    if (!fromUser) return;
                    targetState.triggerSecretTapCount = clampTapCount(val);
                    if (finished && onMutated != null) onMutated.run();
                })
                .build();
        UiValuePickerRow.Handle tapCountHandle = ui.valuePicker(secretTapSub, OPT_SECRET_TAP_COUNT, tapSpec, true);

        String[] modeLabels = {
                Translator.get(Keys.HiddenChatsSecretTapModePin),
                Translator.get(Keys.HiddenChatsSecretTapModeDirect)
        };
        Runnable refreshModeChips = ui.chips(secretTapSub, OPT_SECRET_TAP_MODE, modeLabels,
                () -> targetState.triggerSecretTapMode == HiddenChatsConfig.SECRET_TAP_MODE_DIRECT ? 1 : 0,
                idx -> {
                    targetState.triggerSecretTapMode = idx == 1
                            ? HiddenChatsConfig.SECRET_TAP_MODE_DIRECT
                            : HiddenChatsConfig.SECRET_TAP_MODE_PIN;
                    if (onMutated != null) onMutated.run();
                }, true);

        card.addView(secretTapSub, UiSheetComponents.matchWrap());

        ui.toggle(card, OPT_HIDE_DOUBLE_TAP,
                () -> targetState.hideOnTitleDoubleTap, v -> targetState.hideOnTitleDoubleTap = v, onMutated);

        refreshOut[0] = () -> {
            boolean enabled = targetState.triggerSecretTapEnabled;
            tapCountHandle.setValue(clampTapCount(targetState.triggerSecretTapCount));
            tapCountHandle.setInteractive(enabled);
            if (refreshModeChips != null) refreshModeChips.run();
            UiSheetComponents.applyConditionDisabled(secretTapSub, !enabled);
        };
        return card;
    }

    private static LinearLayout addWifiRulesCard(
            UiSheetScope ui,
            HiddenChatsConfig.State targetState,
            Runnable onMutated,
            Runnable[] refreshOut) {
        Activity activity = ui.activity;
        UiDesign.Palette p = ui.palette;
        LinearLayout card = ui.card();
        ui.sectionHeader(card, Keys.HiddenChatsWifiSection,
                Color.rgb(46, 184, 114), UiVectorIcons.ICON_CONNECTIONS);

        ui.toggle(card, OPT_WIFI_RULES,
                () -> targetState.wifiRulesEnabled, v -> targetState.wifiRulesEnabled = v, onMutated, false);

        card.addView(UiSheetComponents.createDivider(activity, p));
        TextView statusTv = new TextView(activity);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        statusTv.setLineSpacing(UiSheetComponents.dp(activity, 2f), 1.0f);
        statusTv.setGravity(ui.rtl ? Gravity.RIGHT : Gravity.LEFT);
        statusTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        statusTv.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 10));
        statusTv.setBackground(UiDesign.createRowRipple(p.ripple));
        Runnable refreshStatus = () -> bindWifiStatusRow(activity, p, statusTv);
        statusTv.setOnClickListener(v -> {
            HiddenChatsWifiMonitor.WifiStatus st = HiddenChatsWifiMonitor.getStatus(activity);
            if (!st.locationPermissionGranted) {
                openAppSettings(activity);
            } else if (!st.locationEnabled) {
                openLocationSettings(activity);
            } else {
                refreshStatus.run();
            }
        });
        card.addView(statusTv, UiSheetComponents.matchWrap());

        LinearLayout wifiSub = new LinearLayout(activity);
        wifiSub.setOrientation(LinearLayout.VERTICAL);

        ui.toggle(wifiSub, OPT_WIFI_KEEP_SCREEN_OFF,
                () -> targetState.wifiWhitelistKeepOnScreenOff,
                v -> targetState.wifiWhitelistKeepOnScreenOff = v, onMutated);
        ui.toggle(wifiSub, OPT_WIFI_KEEP_BACKGROUND,
                () -> targetState.wifiWhitelistKeepOnBackground,
                v -> targetState.wifiWhitelistKeepOnBackground = v, onMutated);
        ui.toggle(wifiSub, OPT_WIFI_LOCK_DISCONNECT,
                () -> targetState.wifiWhitelistLockOnDisconnect,
                v -> targetState.wifiWhitelistLockOnDisconnect = v, onMutated);
        ui.toggle(wifiSub, OPT_WIFI_MATCH_BSSID,
                () -> targetState.wifiMatchBssid,
                v -> targetState.wifiMatchBssid = v, onMutated);

        Runnable refreshWl = addWifiRuleListSection(
                ui, wifiSub, OPT_WIFI_WHITELIST, Keys.HiddenChatsWifiWhitelistEmpty,
                targetState, targetState.wifiWhitelist, onMutated);
        Runnable refreshBl = addWifiRuleListSection(
                ui, wifiSub, OPT_WIFI_BLACKLIST, Keys.HiddenChatsWifiBlacklistEmpty,
                targetState, targetState.wifiBlacklist, onMutated);

        card.addView(wifiSub, UiSheetComponents.matchWrap());

        refreshOut[0] = () -> {
            refreshStatus.run();
            refreshWl.run();
            refreshBl.run();
            UiSheetComponents.applyConditionDisabled(wifiSub, !targetState.wifiRulesEnabled);
        };
        return card;
    }

    private static Runnable addWifiRuleListSection(
            UiSheetScope ui,
            LinearLayout parent,
            UiOptionSpec opt,
            String emptyKey,
            HiddenChatsConfig.State targetState,
            List<HiddenChatsConfig.WifiRule> rules,
            Runnable onMutated) {
        Activity activity = ui.activity;
        UiDesign.Palette p = ui.palette;
        Typeface mediumTf = ui.mediumTf;

        parent.addView(UiSheetComponents.createDivider(activity, p));
        LinearLayout section = new LinearLayout(activity);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12));

        TextView titleTv = new TextView(activity);
        titleTv.setText(Translator.get(opt.titleKey));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(ui.rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        section.addView(titleTv, UiSheetComponents.matchWrap());

        LinearLayout listWrap = new LinearLayout(activity);
        listWrap.setOrientation(LinearLayout.VERTICAL);
        section.addView(listWrap, UiSheetComponents.topMarginLp(activity, 8));

        final Runnable[] renderList = new Runnable[1];
        renderList[0] = () -> {
            listWrap.removeAllViews();
            if (rules.isEmpty()) {
                TextView emptyTv = new TextView(activity);
                emptyTv.setText(Translator.get(emptyKey));
                emptyTv.setTextColor(p.textSecondary);
                emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                emptyTv.setGravity(ui.rtl ? Gravity.RIGHT : Gravity.LEFT);
                emptyTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                emptyTv.setPadding(0, UiSheetComponents.dp(activity, 2), 0, UiSheetComponents.dp(activity, 4));
                listWrap.addView(emptyTv, UiSheetComponents.matchWrap());
                return;
            }
            for (int i = 0; i < rules.size(); i++) {
                final HiddenChatsConfig.WifiRule rule = rules.get(i);
                if (i > 0) listWrap.addView(UiSheetComponents.createDivider(activity, p, 0));

                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, UiSheetComponents.dp(activity, 6), 0, UiSheetComponents.dp(activity, 6));

                LinearLayout textCol = new LinearLayout(activity);
                textCol.setOrientation(LinearLayout.VERTICAL);

                TextView ssidTv = new TextView(activity);
                ssidTv.setText(rule.ssid);
                ssidTv.setTextColor(p.textPrimary);
                ssidTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                ssidTv.setSingleLine(true);
                ssidTv.setEllipsize(TextUtils.TruncateAt.END);
                ssidTv.setGravity(ui.rtl ? Gravity.RIGHT : Gravity.LEFT);
                ssidTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                textCol.addView(ssidTv, UiSheetComponents.matchWrap());

                if (rule.bssid != null && !rule.bssid.isEmpty()) {
                    TextView bssidTv = new TextView(activity);
                    bssidTv.setText(rule.bssid);
                    bssidTv.setTextColor(p.textSecondary);
                    bssidTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                    bssidTv.setTypeface(Typeface.MONOSPACE);
                    bssidTv.setSingleLine(true);
                    bssidTv.setEllipsize(TextUtils.TruncateAt.END);
                    bssidTv.setGravity(ui.rtl ? Gravity.RIGHT : Gravity.LEFT);
                    bssidTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                    textCol.addView(bssidTv, UiSheetComponents.matchWrap());
                }
                row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView removeBtn = new TextView(activity);
                removeBtn.setText(Translator.get(Keys.HiddenChatsWifiRemove));
                removeBtn.setTextColor(p.tokens.dangerRed);
                removeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                removeBtn.setTypeface(mediumTf);
                removeBtn.setGravity(Gravity.CENTER);
                removeBtn.setMinimumHeight(UiSheetComponents.dp(activity, 36));
                removeBtn.setPadding(UiSheetComponents.dp(activity, 10), UiSheetComponents.dp(activity, 6),
                        UiSheetComponents.dp(activity, 10), UiSheetComponents.dp(activity, 6));
                removeBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, 10)));
                UiDesign.attachPressScale(removeBtn);
                removeBtn.setOnClickListener(v -> {
                    rules.remove(rule);
                    renderList[0].run();
                    if (onMutated != null) onMutated.run();
                });
                LinearLayout.LayoutParams rlp = UiSheetComponents.wrapWrap();
                rlp.setMarginStart(UiSheetComponents.dp(activity, 6));
                row.addView(removeBtn, rlp);
                listWrap.addView(row, UiSheetComponents.matchWrap());
            }
        };

        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView addCurrentBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.HiddenChatsWifiAddCurrent),
                UiSheetComponents.BUTTON_ACCENT_SOFT);
        addCurrentBtn.setOnClickListener(v -> {
            HiddenChatsWifiMonitor.WifiSnapshot snap = HiddenChatsWifiMonitor.getCurrentSnapshot(activity);
            if (!snap.readable) {
                ui.sheet.showToast(Translator.get(Keys.HiddenChatsWifiUnreadableToast));
                return;
            }
            addWifiRuleAndNotify(ui.sheet, rules, snap.ssid, snap.bssid, renderList[0], onMutated);
        });

        TextView addManualBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.HiddenChatsWifiAddManual),
                UiSheetComponents.BUTTON_SECONDARY);
        addManualBtn.setOnClickListener(v -> showAddWifiRuleDialog(
                ui, opt, targetState.flagSecureEnabled, rules, renderList[0], onMutated));

        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b1Lp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        btnRow.addView(addCurrentBtn, b1Lp);
        btnRow.addView(addManualBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        section.addView(btnRow, UiSheetComponents.topMarginLp(activity, 10));

        parent.addView(section, UiSheetComponents.matchWrap());
        ui.bind(section, opt);
        return renderList[0];
    }

    private static void showAddWifiRuleDialog(
            UiSheetScope ui,
            UiOptionSpec opt,
            boolean flagSecure,
            List<HiddenChatsConfig.WifiRule> rules,
            Runnable refreshList,
            Runnable onMutated) {
        Activity activity = ui.activity;
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);

        EditText ssidInput = UiDialog.createEditText(
                activity, Translator.get(Keys.HiddenChatsWifiSsidHint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        box.addView(ssidInput, UiSheetComponents.matchWrap());

        EditText bssidInput = UiDialog.createEditText(
                activity, Translator.get(Keys.HiddenChatsWifiBssidHint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        box.addView(bssidInput, UiSheetComponents.topMarginLp(activity, 10));

        Dialog dlg = new UiDialog.Builder(activity)
                .setPalette(ui.palette)
                .setTitle(Translator.get(opt.titleKey))
                .setView(box)
                .setPositiveButton(Translator.get(Keys.HiddenChatsWifiAddManual), () -> {
                    String ssid = HiddenChatsWifiMonitor.normalizeSsid(
                            ssidInput.getText() != null ? ssidInput.getText().toString() : "");
                    if (ssid.isEmpty()) {
                        ui.sheet.showToast(Translator.get(Keys.HiddenChatsWifiInvalidSsidToast));
                        return;
                    }
                    String bssid = HiddenChatsWifiMonitor.normalizeBssid(
                            bssidInput.getText() != null ? bssidInput.getText().toString() : "");
                    addWifiRuleAndNotify(ui.sheet, rules, ssid, bssid, refreshList, onMutated);
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
        if (dlg != null && dlg.getWindow() != null && flagSecure) {
            dlg.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    private static void addWifiRuleAndNotify(
            UiBottomSheet sheet,
            List<HiddenChatsConfig.WifiRule> rules,
            String rawSsid,
            String rawBssid,
            Runnable refreshList,
            Runnable onMutated) {
        String ssid = HiddenChatsWifiMonitor.normalizeSsid(rawSsid);
        if (ssid.isEmpty()) {
            sheet.showToast(Translator.get(Keys.HiddenChatsWifiInvalidSsidToast));
            return;
        }
        String bssid = HiddenChatsWifiMonitor.normalizeBssid(rawBssid);
        for (HiddenChatsConfig.WifiRule existing : rules) {
            if (existing != null
                    && ssid.equals(HiddenChatsWifiMonitor.normalizeSsid(existing.ssid))
                    && bssid.equals(HiddenChatsWifiMonitor.normalizeBssid(existing.bssid))) {
                sheet.showToast(Translator.get(Keys.HiddenChatsWifiAlreadyAddedToast));
                return;
            }
        }
        rules.add(new HiddenChatsConfig.WifiRule(ssid, bssid));
        if (refreshList != null) refreshList.run();
        if (onMutated != null) onMutated.run();
        sheet.showToast(Translator.get(Keys.HiddenChatsWifiAddedToast, ssid));
    }

    private static void bindWifiStatusRow(Activity activity, UiDesign.Palette p, TextView statusTv) {
        HiddenChatsWifiMonitor.WifiStatus st = HiddenChatsWifiMonitor.getStatus(activity);
        if (!st.locationPermissionGranted) {
            statusTv.setText(Translator.get(Keys.HiddenChatsWifiStatusNeedPermission));
            statusTv.setTextColor(p.restartBadgeText);
        } else if (!st.locationEnabled) {
            statusTv.setText(Translator.get(Keys.HiddenChatsWifiStatusNeedGps));
            statusTv.setTextColor(p.restartBadgeText);
        } else if (!st.onWifiTransport || !st.snapshot.readable) {
            statusTv.setText(Translator.get(Keys.HiddenChatsWifiStatusNotWifi));
            statusTv.setTextColor(p.textSecondary);
        } else {
            String display = st.snapshot.bssid.isEmpty()
                    ? st.snapshot.ssid
                    : st.snapshot.ssid + " (" + st.snapshot.bssid + ")";
            statusTv.setText(Translator.get(Keys.HiddenChatsWifiStatusConnected, display));
            statusTv.setTextColor(p.tokens.accentText);
        }
    }

    private static void openAppSettings(Activity activity) {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.fromParts("package", activity.getPackageName(), null));
            activity.startActivity(intent);
        } catch (Throwable ignored) {}
    }

    private static void openLocationSettings(Activity activity) {
        try {
            activity.startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        } catch (Throwable ignored) {}
    }

    private static List<HiddenChatsConfig.WifiRule> copyRules(List<HiddenChatsConfig.WifiRule> src) {
        List<HiddenChatsConfig.WifiRule> out = new ArrayList<>();
        if (src != null) {
            for (HiddenChatsConfig.WifiRule r : src) {
                if (r != null) out.add(r.copy());
            }
        }
        return out;
    }

    private static int clampTapCount(int count) {
        return Math.max(HiddenChatsConfig.MIN_SECRET_TAP_COUNT,
                Math.min(HiddenChatsConfig.MAX_SECRET_TAP_COUNT, count));
    }

    private static void syncSheetFlagSecure(UiBottomSheet sheet, boolean enabled) {
        if (sheet.dialog != null && sheet.dialog.getWindow() != null) {
            if (enabled) {
                sheet.dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            } else {
                sheet.dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            }
        }
    }

    private static String formatAutoLockSeconds(int sec, String nowLabel) {
        if (sec <= 0) return nowLabel;
        if (sec >= 60 && sec % 60 == 0) return (sec / 60) + "m";
        if (sec > 60) return (sec / 60) + "m " + (sec % 60) + "s";
        return sec + "s";
    }
}
