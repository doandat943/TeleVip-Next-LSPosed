package com.magiii.televipnext.settings.ui;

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
import android.widget.Toast;

import com.magiii.televipnext.features.hiddenChats.HiddenChatsAuth;
import com.magiii.televipnext.features.hiddenChats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenChats.HiddenChatsHooks;
import com.magiii.televipnext.features.hiddenChats.HiddenChatsSession;
import com.magiii.televipnext.features.notes.ChatNotesHooks;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.ActionBar.Theme;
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
            if (sheet.dialog != null && sheet.dialog.getWindow() != null
                    && HiddenChatsConfig.load(activity).flagSecureEnabled) {
                sheet.dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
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

                TextView setupBtn = buildPillBtn(activity, mediumTf,
                        Translator.get(Keys.HiddenChatsSetPinBtn), Color.WHITE, p.accentBlue);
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
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, CreditsSheet.dp(activity, 44));
                sLp.topMargin = CreditsSheet.dp(activity, 16);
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
            // 1. Top Actions Bar (+ Add Chats | Lock Now)
            LinearLayout topActions = new LinearLayout(activity);
            topActions.setOrientation(LinearLayout.HORIZONTAL);

            TextView addChatsBtn = buildPillBtn(activity, mediumTf,
                    "+ " + Translator.get(Keys.HiddenChatsAddChats), Color.WHITE, p.accentBlue);
            TextView lockNowBtn = buildPillBtn(activity, mediumTf,
                    Translator.get(Keys.HiddenChatsLockNow), p.textPrimary, p.accentSoft);
            lockNowBtn.setOnClickListener(v -> {
                sheet.dismiss();
                HiddenChatsSession.lockNow();
                Toast.makeText(activity, Translator.get(Keys.HiddenChatsLockedToast), Toast.LENGTH_SHORT).show();
            });

            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(0, CreditsSheet.dp(activity, 42), 1.3f);
            aLp.rightMargin = CreditsSheet.dp(activity, 8);
            topActions.addView(addChatsBtn, aLp);
            topActions.addView(lockNowBtn, new LinearLayout.LayoutParams(0, CreditsSheet.dp(activity, 42), 1f));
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
                    row.setPadding(CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12),
                            CreditsSheet.dp(activity, 12), CreditsSheet.dp(activity, 12));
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
                        badge.setTextColor(Color.WHITE);
                        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                        badge.setTypeface(mediumTf);
                        badge.setPadding(CreditsSheet.dp(activity, 8), CreditsSheet.dp(activity, 2),
                                CreditsSheet.dp(activity, 8), CreditsSheet.dp(activity, 2));
                        GradientDrawable bbg = new GradientDrawable();
                        bbg.setCornerRadius(CreditsSheet.dp(activity, 10));
                        bbg.setColor(p.accentBlue);
                        badge.setBackground(bbg);
                        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        blp.rightMargin = CreditsSheet.dp(activity, 8);
                        row.addView(badge, blp);
                    }

                    TextView unhideBtn = new TextView(activity);
                    unhideBtn.setText(Translator.get(Keys.HiddenChatsUnhideAction));
                    unhideBtn.setTextColor(Color.rgb(229, 72, 77));
                    unhideBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                    unhideBtn.setTypeface(mediumTf);
                    unhideBtn.setPadding(CreditsSheet.dp(activity, 8), CreditsSheet.dp(activity, 5),
                            CreditsSheet.dp(activity, 8), CreditsSheet.dp(activity, 5));
                    unhideBtn.setOnClickListener(v -> {
                        HiddenChatsConfig.setDialogHidden(account, did, false);
                        HiddenChatsHooks.refreshVisibleDialogsLists();
                        renderChats[0].run();
                        if (onChanged != null) onChanged.run();
                    });
                    row.addView(unhideBtn);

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
            addActionRow(activity, p, mediumTf, rtl, secCard, Translator.get(Keys.HiddenChatsChangePin), p.accentBlue, () ->
                    HiddenChatsAuth.promptCreatePin(activity, Translator.get(Keys.HiddenChatsChangePin), null, newPin -> {
                        HiddenChatsConfig.State latest = HiddenChatsConfig.load(activity).copy();
                        String[] hs = HiddenChatsConfig.hashPin(newPin);
                        latest.pinHash = hs[0];
                        latest.pinSalt = hs[1];
                        HiddenChatsConfig.save(activity, latest);
                        Toast.makeText(activity, Translator.get(Keys.HiddenChatsPinUpdated), Toast.LENGTH_SHORT).show();
                    }));

            secCard.addView(CreditsSheet.createDivider(activity, p));
            addActionRow(activity, p, mediumTf, rtl, secCard,
                    Translator.get(state.hasDecoyConfigured() ? Keys.HiddenChatsRemoveDecoyPin : Keys.HiddenChatsSetDecoyPin),
                    p.textPrimary, () -> {
                        HiddenChatsConfig.State latest = HiddenChatsConfig.load(activity).copy();
                        if (latest.hasDecoyConfigured()) {
                            latest.decoyPinHash = "";
                            latest.decoyPinSalt = "";
                            HiddenChatsConfig.save(activity, latest);
                            Toast.makeText(activity, Translator.get(Keys.HiddenChatsDecoyRemoved), Toast.LENGTH_SHORT).show();
                            sheet.dismiss();
                            showSetupOrUnlocked(activity, false, onChanged);
                        } else {
                            HiddenChatsAuth.promptCreatePin(activity, Translator.get(Keys.HiddenChatsSetDecoyPin), null, decoyPin -> {
                                if (HiddenChatsConfig.verifyPinHash(decoyPin, latest.pinHash, latest.pinSalt)) {
                                    Toast.makeText(activity, Translator.get(Keys.HiddenChatsDecoySameError), Toast.LENGTH_LONG).show();
                                    return;
                                }
                                String[] hs = HiddenChatsConfig.hashPin(decoyPin);
                                latest.decoyPinHash = hs[0];
                                latest.decoyPinSalt = hs[1];
                                HiddenChatsConfig.save(activity, latest);
                                Toast.makeText(activity, Translator.get(Keys.HiddenChatsDecoySaved), Toast.LENGTH_SHORT).show();
                                sheet.dismiss();
                                showSetupOrUnlocked(activity, false, onChanged);
                            });
                        }
                    });

            secCard.addView(CreditsSheet.createDivider(activity, p));
            addActionRow(activity, p, mediumTf, rtl, secCard,
                    Translator.get(Keys.HiddenChatsDisableVault), Color.rgb(229, 72, 77), () -> {
                        HiddenChatsConfig.State fresh = new HiddenChatsConfig.State();
                        HiddenChatsConfig.save(activity, fresh);
                        HiddenChatsSession.lockNow();
                        HiddenChatsHooks.refreshVisibleDialogsLists();
                        sheet.dismiss();
                        if (onChanged != null) onChanged.run();
                        Toast.makeText(activity, Translator.get(Keys.HiddenChatsDisabledToast), Toast.LENGTH_SHORT).show();
                    });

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

    private static TextView buildPillBtn(Activity act, Typeface tf, String text, int fg, int bgColor) {
        TextView tv = new TextView(act);
        tv.setText(text);
        tv.setTextColor(fg);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tv.setTypeface(tf);
        tv.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(CreditsSheet.dp(act, 12));
        bg.setColor(bgColor);
        tv.setBackground(bg);
        return tv;
    }

    private static void addActionRow(
            Activity act, UiDesign.Palette p, Typeface tf, boolean rtl,
            LinearLayout card, String label, int color, Runnable onClick) {
        TextView tv = new TextView(act);
        tv.setText(label);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        tv.setTypeface(tf);
        tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        tv.setPadding(CreditsSheet.dp(act, 16), CreditsSheet.dp(act, 13),
                CreditsSheet.dp(act, 16), CreditsSheet.dp(act, 13));
        tv.setBackground(UiDesign.createRowRipple(p.ripple));
        tv.setOnClickListener(v -> onClick.run());
        card.addView(tv, matchWrap());
    }

    private static Runnable addChipRow(
            Activity act, UiDesign.Palette p, Typeface tf, boolean rtl,
            LinearLayout card, String label, String[] labels, IntGetter getter, IntSetter setter) {
        card.addView(CreditsSheet.createDivider(act, p));
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(CreditsSheet.dp(act, 16), CreditsSheet.dp(act, 12),
                CreditsSheet.dp(act, 16), CreditsSheet.dp(act, 12));

        TextView titleTv = new TextView(act);
        titleTv.setText(label);
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        titleTv.setTypeface(tf);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        box.addView(titleTv, matchWrap());

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = matchWrap();
        rlp.topMargin = CreditsSheet.dp(act, 8);
        TextView[] chips = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView ch = new TextView(act);
            ch.setText(labels[i]);
            ch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            ch.setTypeface(tf);
            ch.setGravity(Gravity.CENTER);
            ch.setPadding(CreditsSheet.dp(act, 6), CreditsSheet.dp(act, 7),
                    CreditsSheet.dp(act, 6), CreditsSheet.dp(act, 7));
            ch.setOnClickListener(v -> setter.set(idx));
            chips[i] = ch;
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) clp.leftMargin = CreditsSheet.dp(act, 6);
            row.addView(ch, clp);
        }
        box.addView(row, rlp);
        card.addView(box, matchWrap());

        return () -> {
            int sel = getter.get();
            for (int i = 0; i < chips.length; i++) {
                boolean active = (i == sel);
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(CreditsSheet.dp(act, 9));
                bg.setColor(active ? p.accentBlue : p.accentSoft);
                chips[i].setBackground(bg);
                chips[i].setTextColor(active ? Color.WHITE : p.textPrimary);
            }
        };
    }

    private static void addToggleRow(
            Activity act, UiDesign.Palette p, boolean rtl, LinearLayout card,
            String titleKey, String descKey, BoolGetter getter, BoolSetter setter, Runnable onUpdate) {
        card.addView(CreditsSheet.createDivider(act, p));
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(CreditsSheet.dp(act, 16), CreditsSheet.dp(act, 12),
                CreditsSheet.dp(act, 16), CreditsSheet.dp(act, 12));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(act);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(act);
        titleTv.setText(Translator.get(titleKey));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv, matchWrap());

        if (descKey != null) {
            TextView subTv = new TextView(act);
            subTv.setText(Translator.get(descKey));
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams subLp = matchWrap();
            subLp.topMargin = CreditsSheet.dp(act, 2);
            textCol.addView(subTv, subLp);
        }

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(act, getter.get(), p);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            swLp.rightMargin = CreditsSheet.dp(act, 12);
            row.addView(sw, swLp);
            row.addView(textCol, textLp);
        } else {
            textLp.rightMargin = CreditsSheet.dp(act, 12);
            row.addView(textCol, textLp);
            row.addView(sw, swLp);
        }

        Runnable toggle = () -> {
            boolean next = !getter.get();
            setter.set(next);
            sw.setChecked(next, true);
            onUpdate.run();
        };
        row.setOnClickListener(v -> toggle.run());
        sw.setOnClickListener(v -> toggle.run());
        card.addView(row, matchWrap());
    }
}
