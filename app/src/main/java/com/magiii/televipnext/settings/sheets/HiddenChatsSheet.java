package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.hiddenchats.HiddenChatsAuth;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsHooks;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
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
            .keywords("hidden chats lock pin fingerprint biometric decoy secret hide privacy")
            .options(
                    OPT_ADD_CHATS,
                    OPT_LOCK_NOW,
                    OPT_BIOMETRIC,
                    OPT_NOTIF_MODE,
                    OPT_AUTO_LOCK,
                    OPT_TRIGGER_SEARCH,
                    OPT_TRIGGER_TITLE,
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
            Runnable persistSettings = () -> {
                HiddenChatsConfig.State latest = HiddenChatsConfig.load(activity).copy();
                latest.biometricEnabled = state.biometricEnabled;
                latest.notificationMode = state.notificationMode;
                latest.autoLockSeconds = state.autoLockSeconds;
                latest.triggerSearchLongPress = state.triggerSearchLongPress;
                latest.triggerTitleLongPress = state.triggerTitleLongPress;
                latest.stealthHideSettingsEntry = state.stealthHideSettingsEntry;
                latest.flagSecureEnabled = state.flagSecureEnabled;
                HiddenChatsConfig.save(activity, latest);
                syncSheetFlagSecure(sheet, state.flagSecureEnabled);
                if (refreshNotifChips[0] != null) refreshNotifChips[0].run();
                if (refreshLockChips[0] != null) refreshLockChips[0].run();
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
                                HiddenChatsSession.lockNow();
                                HiddenChatsHooks.refreshVisibleDialogsLists();
                                sheet.showToast(Translator.get(Keys.HiddenChatsDisabledToast));
                                sheet.dismiss();
                                if (onChanged != null) onChanged.run();
                            })
                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                            .show());

            content.addView(secCard, UiSheetComponents.topMarginLp(activity, 12));

            renderChats[0].run();
            refreshNotifChips[0].run();
            refreshLockChips[0].run();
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
        Runnable applyInMemoryOnly = () -> {
            syncSheetFlagSecure(sheet, decoyState.flagSecureEnabled);
            if (refreshNotifChips[0] != null) refreshNotifChips[0].run();
            if (refreshLockChips[0] != null) refreshLockChips[0].run();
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

        renderDecoyChats[0].run();
        refreshNotifChips[0].run();
        refreshLockChips[0].run();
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

        ui.toggle(secCard, OPT_TRIGGER_SEARCH,
                () -> targetState.triggerSearchLongPress, v -> targetState.triggerSearchLongPress = v, onMutated);

        ui.toggle(secCard, OPT_TRIGGER_TITLE,
                () -> targetState.triggerTitleLongPress, v -> targetState.triggerTitleLongPress = v, onMutated);

        ui.toggle(secCard, OPT_FLAG_SECURE,
                () -> targetState.flagSecureEnabled, v -> targetState.flagSecureEnabled = v, onMutated);

        ui.toggle(secCard, OPT_STEALTH_SETTINGS,
                () -> targetState.stealthHideSettingsEntry, v -> targetState.stealthHideSettingsEntry = v, onMutated);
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
