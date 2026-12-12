package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.ui.ChatListUxConfig;
import com.magiii.televipnext.features.ui.ChatListUxHooks;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;

/**
 * Bottom sheet for Chat List &amp; Navigation UX controls and custom top-bar header title/emoji.
 */
final class ChatListUxSheet {

    private ChatListUxSheet() {}

    static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ChatListUx), 0.90f, 660);
            sheet.enableKeyboardInsets();
            LinearLayout content = sheet.content;
            int pad = UiSheetComponents.dp(activity, 14);

            final ChatListUxConfig.State state = ChatListUxConfig.loadCopy();

            LinearLayout masterCard = UiSheetComponents.createCard(activity, p);
            LinearLayout togglesCard = UiSheetComponents.createCard(activity, p);

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            final TextView[] titleBtnRef = new TextView[1];
            Runnable persist = () -> {
                ChatListUxConfig.save(state);
                ChatListUxHooks.refreshLiveDialogsHeaderTitle();
                ChatListUxHooks.refreshFolderTabsOnActiveDialogs();
                if (titleBtnRef[0] != null) {
                    titleBtnRef[0].setText(formatCustomTitleBtnLabel(state));
                }
                togglesCard.setAlpha(state.enabled ? 1.0f : 0.55f);
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            masterSwRef[0] = UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, masterCard,
                    Translator.get(Keys.ChatListUx), null,
                    () -> state.enabled, v -> state.enabled = v, persist, false);
            UiSheetComponents.addCardHint(activity, p, rtl, masterCard,
                    Translator.get(Keys.ChatListUxHint));
            content.addView(masterCard, UiSheetComponents.matchWrap());

            togglesCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ChatListUxControlsSection),
                    Color.rgb(175, 82, 222), UiDesign.ICON_UI));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxDisableSwipe), Translator.get(Keys.ChatListUxDisableSwipeDesc),
                    () -> state.disableChatSwipeActions, v -> { if (v) ensureMasterEnabled.run(); state.disableChatSwipeActions = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxDisablePullArchive), Translator.get(Keys.ChatListUxDisablePullArchiveDesc),
                    () -> state.disablePullToArchive, v -> { if (v) ensureMasterEnabled.run(); state.disablePullToArchive = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxDisableHaptics), Translator.get(Keys.ChatListUxDisableHapticsDesc),
                    () -> state.disableHapticFeedback, v -> { if (v) ensureMasterEnabled.run(); state.disableHapticFeedback = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxHideFolderCounters), Translator.get(Keys.ChatListUxHideFolderCountersDesc),
                    () -> state.hideFolderTabCounters, v -> { if (v) ensureMasterEnabled.run(); state.hideFolderTabCounters = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxHideAllChatsTab), Translator.get(Keys.ChatListUxHideAllChatsTabDesc),
                    () -> state.hideAllChatsTab, v -> { if (v) ensureMasterEnabled.run(); state.hideAllChatsTab = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxHideContactsRow), Translator.get(Keys.ChatListUxHideContactsRowDesc),
                    () -> state.hideContactsOnTelegram, v -> { if (v) ensureMasterEnabled.run(); state.hideContactsOnTelegram = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxQuietContactsNag), Translator.get(Keys.ChatListUxQuietContactsNagDesc),
                    () -> state.quietContactsNag, v -> { if (v) ensureMasterEnabled.run(); state.quietContactsNag = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxStyledSearch), Translator.get(Keys.ChatListUxStyledSearchDesc),
                    () -> state.findStyledUnicodeNames, v -> { if (v) ensureMasterEnabled.run(); state.findStyledUnicodeNames = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxPreviewButtons), Translator.get(Keys.ChatListUxPreviewButtonsDesc),
                    () -> state.chatPreviewActionButtons, v -> { if (v) ensureMasterEnabled.run(); state.chatPreviewActionButtons = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, togglesCard,
                    Translator.get(Keys.ChatListUxPinUnreadTop), Translator.get(Keys.ChatListUxPinUnreadTopDesc),
                    () -> state.pinUnreadChatsOnTop, v -> { if (v) ensureMasterEnabled.run(); state.pinUnreadChatsOnTop = v; }, persist, true);

            TextView titleBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, formatCustomTitleBtnLabel(state), UiSheetComponents.BUTTON_SECONDARY);
            titleBtnRef[0] = titleBtn;
            titleBtn.setOnClickListener(v -> showCustomTitleDialog(activity, p, state, () -> {
                if (!state.customTitle.isEmpty() || !state.titleEmoji.isEmpty()) {
                    ensureMasterEnabled.run();
                }
                persist.run();
            }));
            LinearLayout.LayoutParams tlp = UiSheetComponents.matchWrap();
            tlp.setMargins(pad, UiSheetComponents.dp(activity, 8), pad, pad);
            togglesCard.addView(titleBtn, tlp);
            content.addView(togglesCard, UiSheetComponents.topMarginLp(activity, 12));

            togglesCard.setAlpha(state.enabled ? 1.0f : 0.55f);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static String formatCustomTitleBtnLabel(ChatListUxConfig.State state) {
        String base = Translator.get(Keys.ChatListUxCustomTitleBtn);
        if (state != null && (!state.customTitle.isEmpty() || !state.titleEmoji.isEmpty())) {
            ChatListUxConfig.State preview = state.copy();
            preview.enabled = true;
            return base + ": " + ChatListUxConfig.formatCustomChatListTitle(preview, "Telegram");
        }
        return base;
    }

    private static void showCustomTitleDialog(
            Activity activity, UiDesign.Palette p, ChatListUxConfig.State state, Runnable onSaved) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        EditText titleEt = UiDialog.createEditText(activity, Translator.get(Keys.ChatListUxCustomTitleHint), InputType.TYPE_CLASS_TEXT);
        titleEt.setText(state.customTitle);
        box.addView(titleEt, UiSheetComponents.matchWrap());

        EditText emojiEt = UiDialog.createEditText(activity, Translator.get(Keys.ChatListUxTitleEmojiHint), InputType.TYPE_CLASS_TEXT);
        emojiEt.setText(state.titleEmoji);
        box.addView(emojiEt, UiSheetComponents.topMarginLp(activity, 10));

        new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.ChatListUxCustomTitleBtn))
                .setView(box)
                .setPositiveButton(Translator.get(Keys.Done), () -> {
                    state.customTitle = ChatListUxConfig.sanitizeTitle(
                            titleEt.getText() != null ? titleEt.getText().toString() : "");
                    state.titleEmoji = ChatListUxConfig.sanitizeEmoji(
                            emojiEt.getText() != null ? emojiEt.getText().toString() : "");
                    if (onSaved != null) onSaved.run();
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
    }
}
