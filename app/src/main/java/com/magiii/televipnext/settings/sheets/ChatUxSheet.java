package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.chats.ChatUxConfig;
import com.magiii.televipnext.features.chats.automation.SpecialContactsStore;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiChatPickerPage;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Bottom sheet for Chat &amp; Composer UX enhancements (Composer, Reactions &amp; Stickers,
 * Chat Declutter, Default Hide Sender Forward, RTL/LTR menu, Crop Guard &amp; Special Contacts).
 */
public final class ChatUxSheet {

    private ChatUxSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ChatUxPack), 0.90f, 680);
            sheet.enableKeyboardInsets();

            final ChatUxConfig.State state = ChatUxConfig.loadCopy();

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            final LinearLayout[][] pagesRef = new LinearLayout[1][];
            Runnable persist = () -> {
                ChatUxConfig.save(state);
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

            masterSwRef[0] = UiSheetComponents.addPinnedMasterCard(
                    activity, sheet, p, mediumTf, rtl,
                    Translator.get(Keys.ChatUxPack), null,
                    () -> state.enabled, v -> state.enabled = v, persist);

            UiBottomSheet.TabController tc = sheet.setupTabs(
                    new String[]{
                            Translator.get(Keys.ChatUxTabComposer),
                            Translator.get(Keys.ChatUxTabReactions),
                            Translator.get(Keys.ChatUxTabDeclutter)
                    },
                    0);
            pagesRef[0] = tc.pages;

            // Tab 0: Composer & Gestures
            LinearLayout composerCard = UiSheetComponents.createCard(activity, p);
            composerCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ChatUxComposerSection),
                    Color.rgb(14, 165, 233), UiVectorIcons.ICON_TELEGRAM));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, composerCard,
                    Translator.get(Keys.ChatUxMentionById), Translator.get(Keys.ChatUxMentionByIdDesc),
                    () -> state.mentionById, v -> { if (v) ensureMasterEnabled.run(); state.mentionById = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, composerCard,
                    Translator.get(Keys.ChatUxNormalPaste), Translator.get(Keys.ChatUxNormalPasteDesc),
                    () -> state.useNormalPaste, v -> { if (v) ensureMasterEnabled.run(); state.useNormalPaste = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, composerCard,
                    Translator.get(Keys.ChatUxTextDirectionMenu), Translator.get(Keys.ChatUxTextDirectionMenuDesc),
                    () -> state.composerTextDirectionMenu, v -> { if (v) ensureMasterEnabled.run(); state.composerTextDirectionMenu = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, composerCard,
                    Translator.get(Keys.ChatUxDefaultHideSenderForward), Translator.get(Keys.ChatUxDefaultHideSenderForwardDesc),
                    () -> state.defaultHideSenderForward, v -> { if (v) ensureMasterEnabled.run(); state.defaultHideSenderForward = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, composerCard,
                    Translator.get(Keys.ChatUxCropCaptionGuard), Translator.get(Keys.ChatUxCropCaptionGuardDesc),
                    () -> state.guardPhotoCropAndCaptions, v -> { if (v) ensureMasterEnabled.run(); state.guardPhotoCropAndCaptions = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, composerCard,
                    Translator.get(Keys.ChatUxHideKeyboardScroll), Translator.get(Keys.ChatUxHideKeyboardScrollDesc),
                    () -> state.hideKeyboardOnScroll, v -> { if (v) ensureMasterEnabled.run(); state.hideKeyboardOnScroll = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, composerCard,
                    Translator.get(Keys.ChatUxDisableNextTopic), Translator.get(Keys.ChatUxDisableNextTopicDesc),
                    () -> state.disablePullToNextTopic, v -> { if (v) ensureMasterEnabled.run(); state.disablePullToNextTopic = v; }, persist, true);
            tc.pages[0].addView(composerCard, UiSheetComponents.matchWrap());

            // Tab 1: Reactions & Stickers (split into 2 focused cards)
            LinearLayout reactCard = UiSheetComponents.createCard(activity, p);
            reactCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ChatUxTabReactions),
                    Color.rgb(255, 138, 52), UiVectorIcons.ICON_SPARKLES));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, reactCard,
                    Translator.get(Keys.ChatUxDisableDoubleTapReaction), Translator.get(Keys.ChatUxDisableDoubleTapReactionDesc),
                    () -> state.disableDoubleTapReaction, v -> { if (v) ensureMasterEnabled.run(); state.disableDoubleTapReaction = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, reactCard,
                    Translator.get(Keys.ChatUxTurnOffReactionEffects), Translator.get(Keys.ChatUxTurnOffReactionEffectsDesc),
                    () -> state.turnOffReactionEffects, v -> { if (v) ensureMasterEnabled.run(); state.turnOffReactionEffects = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, reactCard,
                    Translator.get(Keys.ChatUxHideReactions), Translator.get(Keys.ChatUxHideReactionsDesc),
                    () -> state.hideReactionsUnderMessages, v -> { if (v) ensureMasterEnabled.run(); state.hideReactionsUnderMessages = v; }, persist, true);
            tc.pages[1].addView(reactCard, UiSheetComponents.matchWrap());

            LinearLayout stickersCard = UiSheetComponents.createCard(activity, p);
            stickersCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ChatUxStickersSection),
                    Color.rgb(255, 138, 52), UiVectorIcons.ICON_SPARKLES));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, stickersCard,
                    Translator.get(Keys.ChatUxHideTimeOnStickers), Translator.get(Keys.ChatUxHideTimeOnStickersDesc),
                    () -> state.hideTimeOnStickers, v -> { if (v) ensureMasterEnabled.run(); state.hideTimeOnStickers = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, stickersCard,
                    Translator.get(Keys.ChatUxKeepStickersCache), Translator.get(Keys.ChatUxKeepStickersCacheDesc),
                    () -> state.keepDownloadedStickers, v -> { if (v) ensureMasterEnabled.run(); state.keepDownloadedStickers = v; }, persist, true);

            String[] scaleLabels = new String[ChatUxConfig.STICKER_SCALE_PRESETS.length];
            for (int i = 0; i < scaleLabels.length; i++) {
                scaleLabels[i] = ChatUxConfig.STICKER_SCALE_PRESETS[i] + "%";
            }
            UiSheetComponents.addChipSelectorRow(
                    activity, p, mediumTf, rtl, stickersCard,
                    Translator.get(Keys.ChatUxStickerScaleTitle),
                    scaleLabels,
                    () -> {
                        int cur = ChatUxConfig.normalizeStickerScale(state.stickerScalePercent);
                        for (int i = 0; i < ChatUxConfig.STICKER_SCALE_PRESETS.length; i++) {
                            if (ChatUxConfig.STICKER_SCALE_PRESETS[i] == cur) return i;
                        }
                        return 2;
                    },
                    idx -> {
                        if (idx >= 0 && idx < ChatUxConfig.STICKER_SCALE_PRESETS.length) {
                            state.stickerScalePercent = ChatUxConfig.STICKER_SCALE_PRESETS[idx];
                            ensureMasterEnabled.run();
                            persist.run();
                        }
                    },
                    true);
            tc.pages[1].addView(stickersCard, UiSheetComponents.topMarginLp(activity, 12));

            // Tab 2: Declutter & Chat Tools
            LinearLayout declutterCard = UiSheetComponents.createCard(activity, p);
            declutterCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ChatUxTabDeclutter),
                    Color.rgb(139, 107, 255), UiVectorIcons.ICON_MESSAGES));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, declutterCard,
                    Translator.get(Keys.ChatUxHideGreetingStickers), Translator.get(Keys.ChatUxHideGreetingStickersDesc),
                    () -> state.hideGreetingStickers, v -> { if (v) ensureMasterEnabled.run(); state.hideGreetingStickers = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, declutterCard,
                    Translator.get(Keys.ChatUxHideTranslateBar), Translator.get(Keys.ChatUxHideTranslateBarDesc),
                    () -> state.hideTranslateBar, v -> { if (v) ensureMasterEnabled.run(); state.hideTranslateBar = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, declutterCard,
                    Translator.get(Keys.ChatUxHideChannelShare), Translator.get(Keys.ChatUxHideChannelShareDesc),
                    () -> state.hideChannelShareButton, v -> { if (v) ensureMasterEnabled.run(); state.hideChannelShareButton = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, declutterCard,
                    Translator.get(Keys.ChatUxHideChannelBarButtons), Translator.get(Keys.ChatUxHideChannelBarButtonsDesc),
                    () -> state.hideChannelBarButtons, v -> { if (v) ensureMasterEnabled.run(); state.hideChannelBarButtons = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, declutterCard,
                    Translator.get(Keys.ChatUxHideSendAs), Translator.get(Keys.ChatUxHideSendAsDesc),
                    () -> state.hideSendAsButton, v -> { if (v) ensureMasterEnabled.run(); state.hideSendAsButton = v; }, persist, true);
            tc.pages[2].addView(declutterCard, UiSheetComponents.matchWrap());

            LinearLayout toolsCard = UiSheetComponents.createCard(activity, p);
            toolsCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ChatUxToolsSection),
                    Color.rgb(139, 107, 255), UiVectorIcons.ICON_MESSAGES));

            final TextView[] specialValRef = new TextView[1];
            specialValRef[0] = UiSheetComponents.addValueRow(
                    activity, p, null, rtl, toolsCard,
                    Translator.get(Keys.SpecialContactsBtn),
                    null,
                    String.valueOf(getVisibleSpecialContactsCount()),
                    () -> showSpecialContactsDialog(
                            activity, sheet, p, mediumTf, rtl, specialValRef[0], ensureMasterEnabled, persist),
                    true);
            tc.pages[2].addView(toolsCard, UiSheetComponents.topMarginLp(activity, 12));

            float alpha = state.enabled ? 1.0f : 0.55f;
            for (LinearLayout pg : tc.pages) {
                pg.setAlpha(alpha);
            }
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void showSpecialContactsDialog(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            TextView valueRef,
            Runnable ensureMasterEnabled,
            Runnable persist) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);

        TextView addBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.SpecialContactsTrack), UiSheetComponents.BUTTON_PRIMARY);
        box.addView(addBtn, UiSheetComponents.matchWrap());

        List<SpecialContactsStore.ChangeEvent> rawEvents = SpecialContactsStore.getRecentEvents();
        int acc = com.magiii.televipnext.telegram.virtuals.messenger.UserConfig.getSelectedAccount();
        List<SpecialContactsStore.ChangeEvent> events = new java.util.ArrayList<>(rawEvents.size());
        for (SpecialContactsStore.ChangeEvent ev : rawEvents) {
            if (ev != null && !com.magiii.televipnext.core.privacy.PrivacyContext.isConcealedDialog(acc, ev.userId)) {
                events.add(ev);
            }
        }
        TextView logTv = new TextView(activity);
        logTv.setTextColor(p.textSecondary);
        logTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        logTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        logTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        if (events.isEmpty()) {
            logTv.setText(Translator.get(Keys.SpecialContactsEmpty));
        } else {
            SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
            StringBuilder sb = new StringBuilder();
            int limit = Math.min(events.size(), 30);
            for (int i = 0; i < limit; i++) {
                SpecialContactsStore.ChangeEvent ev = events.get(i);
                sb.append("• ").append(fmt.format(new Date(ev.timestampMs)))
                        .append(" · ").append(ev.label).append(": ").append(ev.changeSummary);
                if (i + 1 < limit) sb.append("\n");
            }
            logTv.setText(sb.toString());
        }
        box.addView(logTv, UiSheetComponents.topMarginLp(activity, 10));

        final android.app.Dialog[] dlgRef = new android.app.Dialog[1];
        addBtn.setOnClickListener(v -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            pickSpecialContact(activity, sheet, p, mediumTf, rtl, valueRef, ensureMasterEnabled, persist);
        });

        UiDialog.Builder b = new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.SpecialContactsBtn))
                .setScrollableView(box)
                .setNegativeButton(Translator.get(Keys.Done), null);
        if (!events.isEmpty()) {
            b.setNeutralButton(Translator.get(Keys.SpecialContactsClearLog), () ->
                    new UiDialog.Builder(activity)
                            .setTitle(Translator.get(Keys.SpecialContactsClearLog))
                            .setMessage(Translator.get(Keys.SpecialContactsBtn))
                            .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                                SpecialContactsStore.clearEvents();
                                sheet.showToast(Translator.get(Keys.Done));
                            })
                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                            .show());
        }
        dlgRef[0] = b.show();
    }

    private static void pickSpecialContact(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            TextView valueRef,
            Runnable ensureMasterEnabled,
            Runnable persist) {
        final Map<Long, String> picked = new LinkedHashMap<>();
        SpecialContactsStore.State scState = SpecialContactsStore.load();
        int acc = com.magiii.televipnext.telegram.virtuals.messenger.UserConfig.getSelectedAccount();
        for (Long uid : scState.trackedUserIds) {
            if (uid == null || uid <= 0L) continue;
            if (com.magiii.televipnext.core.privacy.PrivacyContext.isConcealedDialog(acc, uid)) continue;
            SpecialContactsStore.Snapshot snap = scState.lastSnapshots.get(uid);
            String snapName = snap != null ? snap.name : null;
            picked.put(uid, UiChatPickerPage.resolveChatDisplayName(uid, snapName));
        }

        UiChatPickerPage.SelectionAdapter adapter = new UiChatPickerPage.SelectionAdapter() {
            @Override public Map<Long, String> getSelectedSnapshot() { return new LinkedHashMap<>(picked); }
            @Override public boolean isSelected(long dialogId) { return picked.containsKey(dialogId); }
            @Override public void setSelected(long dialogId, String title, boolean selected) {
                if (dialogId <= 0L) {
                    sheet.showToast(Translator.get(Keys.AutoReplyPrivateOnly));
                    return;
                }
                if (selected) {
                    String clean = UiChatPickerPage.resolveChatDisplayName(dialogId, title);
                    if (!SpecialContactsStore.isTracked(dialogId)) {
                        String username = LocalDialogCatalog.resolvePeerUsername(dialogId);
                        SpecialContactsStore.toggleTracked(dialogId, clean, username != null ? username : "");
                    }
                    picked.put(dialogId, clean);
                    if (ensureMasterEnabled != null) ensureMasterEnabled.run();
                    if (persist != null) persist.run();
                    sheet.showToast(Translator.get(Keys.SpecialContactsTrackedToast));
                } else {
                    if (SpecialContactsStore.isTracked(dialogId)) {
                        SpecialContactsStore.toggleTracked(dialogId, "", "");
                    }
                    picked.remove(dialogId);
                    sheet.showToast(Translator.get(Keys.SpecialContactsUntrackedToast));
                }
                if (valueRef != null) {
                    valueRef.setText(String.valueOf(getVisibleSpecialContactsCount()));
                }
            }
        };
        UiChatPickerPage.open(activity, sheet, p, mediumTf, rtl,
                Translator.get(Keys.SpecialContactsTrack), adapter, () -> {
                    if (valueRef != null) {
                        valueRef.setText(String.valueOf(getVisibleSpecialContactsCount()));
                    }
                });
    }

    private static int getVisibleSpecialContactsCount() {
        SpecialContactsStore.State scState = SpecialContactsStore.load();
        int acc = com.magiii.televipnext.telegram.virtuals.messenger.UserConfig.getSelectedAccount();
        int count = 0;
        for (Long uid : scState.trackedUserIds) {
            if (uid != null && uid > 0L
                    && !com.magiii.televipnext.core.privacy.PrivacyContext.isConcealedDialog(acc, uid)) {
                count++;
            }
        }
        return count;
    }
}
