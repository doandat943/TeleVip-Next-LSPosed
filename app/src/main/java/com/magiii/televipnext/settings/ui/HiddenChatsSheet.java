package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.features.hiddenchats.HiddenChatsAuth;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsHooks;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.notes.ChatNotesHooks;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.messenger.LocalDialogCatalog;
import com.magiii.televipnext.virtuals.messenger.UserConfig;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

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

    private HiddenChatsSheet() {}

    private interface BoolGetter { boolean get(); }
    private interface BoolSetter { void set(boolean v); }

    /**
     * Entry point from TeleVip Settings row: prompts PIN/Biometric if already configured, or
     * opens the initial PIN setup sheet directly.
     */
    static void openFromSettings(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        HiddenChatsConfig.State st = HiddenChatsConfig.load(activity);
        if (!st.hasPinConfigured()) {
            showSetupOrUnlocked(activity, false, onChanged);
            return;
        }
        if (HiddenChatsSession.isUnlocked()) {
            showSetupOrUnlocked(activity, HiddenChatsSession.isDecoySession(), onChanged);
            return;
        }
        HiddenChatsAuth.promptUnlock(activity, true, decoy -> {
            if (!decoy) HiddenChatsHooks.cancelMaskedNotifications(activity);
            showSetupOrUnlocked(activity, decoy, onChanged);
        });
    }

    public static void showSetupOrUnlocked(Activity activity, boolean decoyMode, Runnable onChanged) {
        if (activity == null || activity.isFinishing()) return;
        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            int account = UserConfig.getSelectedAccount();

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.HiddenChatsVault), 0.90f, 680);
            sheet.enableKeyboardInsets();
            if (sheet.dialog != null) {
                HiddenChatsSession.registerProtectedDialog();
                sheet.dialog.setOnDismissListener(d -> HiddenChatsSession.unregisterProtectedDialog());
                if (sheet.dialog.getWindow() != null && HiddenChatsConfig.load(activity).flagSecureEnabled) {
                    sheet.dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                }
            }
            LinearLayout content = sheet.content;

            final HiddenChatsConfig.State state = HiddenChatsConfig.load(activity).copy();

            // First-time setup flow if PIN not yet configured
            if (!state.hasPinConfigured()) {
                LinearLayout setupCard = createCard(activity, p);
                setupCard.setPadding(CreditsSheet.dp(activity, 18), CreditsSheet.dp(activity, 18),
                        CreditsSheet.dp(activity, 18), CreditsSheet.dp(activity, 18));

                TextView descTv = new TextView(activity);
                descTv.setText(Translator.get(Keys.HiddenChatsSetupHint));
                descTv.setTextColor(p.textSecondary);
                descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                descTv.setLineSpacing(CreditsSheet.dp(activity, 3f), 1.0f);
                descTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                descTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                setupCard.addView(descTv, matchWrap());

                TextView setupBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                        Translator.get(Keys.HiddenChatsSetPinBtn), UiSheetComponents.BUTTON_PRIMARY);
                setupBtn.setOnClickListener(v -> HiddenChatsAuth.promptCreatePin(
                        activity, Translator.get(Keys.HiddenChatsCreatePinTitle), null, pin -> {
                            String[] hs = HiddenChatsConfig.hashPin(pin);
                            state.pinHash = hs[0];
                            state.pinSalt = hs[1];
                            state.enabled = true;
                            HiddenChatsConfig.save(activity, state);
                            HiddenChatsHooks.init();
                            HiddenChatsSession.markUnlocked(false);
                            sheet.dismiss();
                            if (onChanged != null) onChanged.run();
                            showSetupOrUnlocked(activity, false, onChanged);
                        }));
                setupBtn.setMinimumHeight(UiSheetComponents.dp(activity, 44));
                LinearLayout.LayoutParams sLp = UiSheetComponents.topMarginLp(activity, 16);
                setupCard.addView(setupBtn, sLp);
                content.addView(setupCard, matchWrap());
                sheet.present(p.light);
                return;
            }

            // Decoy mode: convincing empty Vault with zero access to real chats or real PIN settings
            if (decoyMode) {
                LinearLayout emptyCard = createCard(activity, p);
                emptyCard.setPadding(CreditsSheet.dp(activity, 18), CreditsSheet.dp(activity, 28),
                        CreditsSheet.dp(activity, 18), CreditsSheet.dp(activity, 28));
                TextView emptyTv = new TextView(activity);
                emptyTv.setText(Translator.get(Keys.HiddenChatsEmpty));
                emptyTv.setTextColor(p.textSecondary);
                emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                emptyTv.setGravity(Gravity.CENTER);
                emptyCard.addView(emptyTv, matchWrap());
                content.addView(emptyCard, matchWrap());
                sheet.present(p.light);
                return;
            }

            // --- REAL UNLOCKED VAULT ---
            sheet.setFixedHeight(true);
            Handler mainHandler = new Handler(Looper.getMainLooper());
            TextView toastView = sheet.attachToastOverlay();
            final Runnable[] hideToast = new Runnable[1];

            // 1. Top Actions Bar (+ Add Chats | Lock Now)
            LinearLayout topActions = new LinearLayout(activity);
            topActions.setOrientation(LinearLayout.HORIZONTAL);
            topActions.setGravity(Gravity.CENTER_VERTICAL);

            TextView addChatsBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                    "+ " + Translator.get(Keys.HiddenChatsAddChats), UiSheetComponents.BUTTON_PRIMARY);
            TextView lockNowBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                    Translator.get(Keys.HiddenChatsLockNow), UiSheetComponents.BUTTON_SECONDARY);
            lockNowBtn.setOnClickListener(v -> {
                sheet.dismiss();
                HiddenChatsSession.lockNow();
                Toast.makeText(activity, Translator.get(Keys.HiddenChatsLockedToast), Toast.LENGTH_SHORT).show();
            });

            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f);
            aLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
            topActions.addView(addChatsBtn, aLp);
            topActions.addView(lockNowBtn, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            content.addView(topActions, matchWrap());

            // 2. Hidden Chats List Container
            LinearLayout chatsContainer = new LinearLayout(activity);
            chatsContainer.setOrientation(LinearLayout.VERTICAL);
            content.addView(chatsContainer, topMarginLp(activity, 12));

            final Runnable[] renderChats = new Runnable[1];
            renderChats[0] = () -> {
                chatsContainer.removeAllViews();
                Set<Long> hiddenIds = HiddenChatsConfig.getHiddenSet(account);
                if (hiddenIds.isEmpty()) {
                    LinearLayout emptyCard = createCard(activity, p);
                    emptyCard.setPadding(CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 22),
                            CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 22));
                    TextView emptyTv = new TextView(activity);
                    emptyTv.setText(Translator.get(Keys.HiddenChatsEmpty));
                    emptyTv.setTextColor(p.textSecondary);
                    emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                    emptyTv.setGravity(Gravity.CENTER);
                    emptyCard.addView(emptyTv, matchWrap());
                    chatsContainer.addView(emptyCard, matchWrap());
                    return;
                }

                LinearLayout listCard = createCard(activity, p);
                List<Long> ids = new ArrayList<>(hiddenIds);
                for (int i = 0; i < ids.size(); i++) {
                    final long did = ids.get(i);
                    if (i > 0) listCard.addView(CreditsSheet.createDivider(activity, p));

                    String title = LocalDialogCatalog.resolvePeerTitle(did);
                    if (title == null || title.trim().isEmpty()) title = "Chat " + did;
                    int unread = LocalDialogCatalog.getDialogUnreadCount(account, did);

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
                        HiddenChatsConfig.setDialogHidden(account, did, false);
                        HiddenChatsHooks.refreshVisibleDialogsLists();
                        renderChats[0].run();
                        UiBottomSheet.showToast(toastView, mainHandler, hideToast,
                                Translator.get(Keys.HiddenChatsChatUnhiddenToast));
                        if (onChanged != null) onChanged.run();
                    });
                    LinearLayout.LayoutParams ulp = UiSheetComponents.wrapWrap();
                    ulp.setMarginStart(UiSheetComponents.dp(activity, 6));
                    row.addView(unhideBtn, ulp);

                    row.setOnClickListener(v -> {
                        sheet.dismiss();
                        ChatNotesHooks.openChat(activity, did);
                    });
                    listCard.addView(row, matchWrap());
                }
                chatsContainer.addView(listCard, matchWrap());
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

            // 3. Security & Stealth Settings Card
            LinearLayout secCard = createCard(activity, p);
            secCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.HiddenChatsSecuritySection),
                    Color.rgb(139, 107, 255), UiDesign.ICON_GHOST));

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
                if (sheet.dialog != null && sheet.dialog.getWindow() != null) {
                    if (state.flagSecureEnabled) {
                        sheet.dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                    } else {
                        sheet.dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
                    }
                }
                if (refreshNotifChips[0] != null) refreshNotifChips[0].run();
                if (refreshLockChips[0] != null) refreshLockChips[0].run();
                if (onChanged != null) onChanged.run();
            };

            addToggleRow(activity, p, rtl, secCard,
                    Keys.HiddenChatsBiometric, Keys.HiddenChatsBiometricDesc,
                    () -> state.biometricEnabled, v -> state.biometricEnabled = v, persistSettings);

            // Notification mode chips
            String[] notifLabels = {
                    Translator.get(Keys.HiddenChatsNotifSuppress),
                    Translator.get(Keys.HiddenChatsNotifMasked),
                    Translator.get(Keys.HiddenChatsNotifNormal)
            };
            refreshNotifChips[0] = addChipRow(activity, p, mediumTf, rtl, secCard,
                    Translator.get(Keys.HiddenChatsNotifModeTitle), notifLabels,
                    () -> state.notificationMode, idx -> {
                        state.notificationMode = idx;
                        persistSettings.run();
                    });

            // Auto-lock timer chips
            String[] lockLabels = {
                    Translator.get(Keys.HiddenChatsAutoLockNow), "30s", "1m", "5m"
            };
            refreshLockChips[0] = addChipRow(activity, p, mediumTf, rtl, secCard,
                    Translator.get(Keys.HiddenChatsAutoLockTitle), lockLabels,
                    () -> indexOfInt(HiddenChatsConfig.AUTO_LOCK_PRESETS, state.autoLockSeconds, 0),
                    idx -> {
                        state.autoLockSeconds = HiddenChatsConfig.AUTO_LOCK_PRESETS[idx];
                        persistSettings.run();
                    });

            addToggleRow(activity, p, rtl, secCard,
                    Keys.HiddenChatsTriggerSearch, Keys.HiddenChatsTriggerSearchDesc,
                    () -> state.triggerSearchLongPress, v -> state.triggerSearchLongPress = v, persistSettings);

            addToggleRow(activity, p, rtl, secCard,
                    Keys.HiddenChatsTriggerTitle, Keys.HiddenChatsTriggerTitleDesc,
                    () -> state.triggerTitleLongPress, v -> state.triggerTitleLongPress = v, persistSettings);

            addToggleRow(activity, p, rtl, secCard,
                    Keys.HiddenChatsFlagSecure, Keys.HiddenChatsFlagSecureDesc,
                    () -> state.flagSecureEnabled, v -> state.flagSecureEnabled = v, persistSettings);

            addToggleRow(activity, p, rtl, secCard,
                    Keys.HiddenChatsStealthSettings, Keys.HiddenChatsStealthSettingsDesc,
                    () -> state.stealthHideSettingsEntry, v -> state.stealthHideSettingsEntry = v, persistSettings);

            // PIN & Decoy PIN Actions
            secCard.addView(CreditsSheet.createDivider(activity, p));
            addActionRow(activity, p, mediumTf, rtl, secCard, Translator.get(Keys.HiddenChatsChangePin), p.tokens.accentText, () ->
                    HiddenChatsAuth.promptCreatePin(activity, Translator.get(Keys.HiddenChatsChangePin), null, newPin -> {
                        HiddenChatsConfig.State latest = HiddenChatsConfig.load(activity).copy();
                        String[] hs = HiddenChatsConfig.hashPin(newPin);
                        latest.pinHash = hs[0];
                        latest.pinSalt = hs[1];
                        HiddenChatsConfig.save(activity, latest);
                        UiBottomSheet.showToast(toastView, mainHandler, hideToast,
                                Translator.get(Keys.HiddenChatsPinUpdated));
                    }));

            secCard.addView(CreditsSheet.createDivider(activity, p));
            final TextView[] decoyRowRef = new TextView[1];
            decoyRowRef[0] = addActionRow(activity, p, mediumTf, rtl, secCard,
                    Translator.get(state.hasDecoyConfigured() ? Keys.HiddenChatsRemoveDecoyPin : Keys.HiddenChatsSetDecoyPin),
                    p.textPrimary, () -> {
                        HiddenChatsConfig.State latest = HiddenChatsConfig.load(activity).copy();
                        if (latest.hasDecoyConfigured()) {
                            new UiDialog.Builder(activity)
                                    .setTitle(Translator.get(Keys.HiddenChatsRemoveDecoyPin))
                                    .setMessage(Translator.get(Keys.HiddenChatsRemoveDecoyPin) + "?")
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
                                        UiBottomSheet.showToast(toastView, mainHandler, hideToast,
                                                Translator.get(Keys.HiddenChatsDecoyRemoved));
                                    })
                                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                                    .show();
                        } else {
                            HiddenChatsAuth.promptCreatePin(activity, Translator.get(Keys.HiddenChatsSetDecoyPin), null, decoyPin -> {
                                HiddenChatsConfig.State cur = HiddenChatsConfig.load(activity).copy();
                                if (HiddenChatsConfig.verifyPinHash(decoyPin, cur.pinHash, cur.pinSalt)) {
                                    UiBottomSheet.showToast(toastView, mainHandler, hideToast,
                                            Translator.get(Keys.HiddenChatsDecoySameError));
                                    return;
                                }
                                String[] hs = HiddenChatsConfig.hashPin(decoyPin);
                                cur.decoyPinHash = hs[0];
                                cur.decoyPinSalt = hs[1];
                                HiddenChatsConfig.save(activity, cur);
                                state.decoyPinHash = hs[0];
                                state.decoyPinSalt = hs[1];
                                if (decoyRowRef[0] != null) {
                                    decoyRowRef[0].setText(Translator.get(Keys.HiddenChatsRemoveDecoyPin));
                                }
                                UiBottomSheet.showToast(toastView, mainHandler, hideToast,
                                        Translator.get(Keys.HiddenChatsDecoySaved));
                            });
                        }
                    });

            secCard.addView(CreditsSheet.createDivider(activity, p));
            addActionRow(activity, p, mediumTf, rtl, secCard,
                    Translator.get(Keys.HiddenChatsDisableVault), p.tokens.dangerRed, () ->
                            new UiDialog.Builder(activity)
                                    .setTitle(Translator.get(Keys.HiddenChatsDisableVault))
                                    .setMessage(Translator.get(Keys.HiddenChatsVaultDesc))
                                    .setPositiveButton(Translator.get(Keys.HiddenChatsDisableVault), () -> {
                                        HiddenChatsConfig.State fresh = new HiddenChatsConfig.State();
                                        HiddenChatsConfig.save(activity, fresh);
                                        HiddenChatsSession.lockNow();
                                        HiddenChatsHooks.refreshVisibleDialogsLists();
                                        sheet.dismiss();
                                        if (onChanged != null) onChanged.run();
                                        Toast.makeText(activity, Translator.get(Keys.HiddenChatsDisabledToast), Toast.LENGTH_SHORT).show();
                                    })
                                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                                    .show());

            content.addView(secCard, topMarginLp(activity, 12));

            renderChats[0].run();
            refreshNotifChips[0].run();
            refreshLockChips[0].run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private interface IntGetter { int get(); }
    private interface IntSetter { void set(int idx); }

    private static int indexOfInt(int[] arr, int val, int fallback) {
        for (int i = 0; i < arr.length; i++) if (arr[i] == val) return i;
        return fallback;
    }

    private static LinearLayout createCard(Activity act, UiDesign.Palette p) {
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiDesign.createCardDrawable(p, CreditsSheet.dp(act, p.cardRadiusDp)));
        card.setClipToOutline(true);
        return card;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static LinearLayout.LayoutParams topMarginLp(Activity act, int dp) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = CreditsSheet.dp(act, dp);
        return lp;
    }

    private static TextView addActionRow(
            Activity act, UiDesign.Palette p, Typeface tf, boolean rtl,
            LinearLayout card, String label, int color, Runnable onClick) {
        return UiSheetComponents.addActionRow(act, p, tf, rtl, card, label, color, false, onClick);
    }

    private static Runnable addChipRow(
            Activity act, UiDesign.Palette p, Typeface tf, boolean rtl,
            LinearLayout card, String label, String[] labels, IntGetter getter, IntSetter setter) {
        return UiSheetComponents.addChipSelectorRow(
                act, p, tf, rtl, card, label, labels, getter::get, setter::set, true);
    }

    private static void addToggleRow(
            Activity act, UiDesign.Palette p, boolean rtl, LinearLayout card,
            String titleKey, String descKey, BoolGetter getter, BoolSetter setter, Runnable onUpdate) {
        UiSheetComponents.addToggleRow(act, p, null, rtl, card,
                Translator.get(titleKey), descKey != null ? Translator.get(descKey) : null,
                getter::get, setter::set, onUpdate, true);
    }
}
