package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.ui.chatlist.ChatListUxConfig;
import com.magiii.televipnext.features.ui.chatlist.ChatListUxHooks;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Bottom sheet for Chat List &amp; Navigation UX controls and custom top-bar header title/emoji.
 */
public final class ChatListUxSheet {

    private ChatListUxSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ChatListUx), 0.90f, 660);
            sheet.enableKeyboardInsets();
            LinearLayout content = sheet.content;

            final ChatListUxConfig.State state = ChatListUxConfig.loadCopy();

            LinearLayout gesturesCard = UiSheetComponents.createCard(activity, p);
            LinearLayout foldersCard = UiSheetComponents.createCard(activity, p);
            LinearLayout displayCard = UiSheetComponents.createCard(activity, p);

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            final TextView[] titleValueRef = new TextView[1];
            Runnable persist = () -> {
                ChatListUxConfig.save(state);
                ChatListUxHooks.refreshLiveDialogsHeaderTitle();
                ChatListUxHooks.refreshFolderTabsOnActiveDialogs();
                if (titleValueRef[0] != null) {
                    titleValueRef[0].setText(formatCustomTitleValue(state));
                }
                float alpha = state.enabled ? 1.0f : 0.55f;
                gesturesCard.setAlpha(alpha);
                foldersCard.setAlpha(alpha);
                displayCard.setAlpha(alpha);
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
                    Translator.get(Keys.ChatListUx), null,
                    () -> state.enabled, v -> state.enabled = v, persist);

            // 1. Gestures & Haptics
            gesturesCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ChatListUxGesturesSection),
                    Color.rgb(175, 82, 222), UiVectorIcons.ICON_UI));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, gesturesCard,
                    Translator.get(Keys.ChatListUxDisableSwipe), Translator.get(Keys.ChatListUxDisableSwipeDesc),
                    () -> state.disableChatSwipeActions, v -> { if (v) ensureMasterEnabled.run(); state.disableChatSwipeActions = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, gesturesCard,
                    Translator.get(Keys.ChatListUxDisablePullArchive), Translator.get(Keys.ChatListUxDisablePullArchiveDesc),
                    () -> state.disablePullToArchive, v -> { if (v) ensureMasterEnabled.run(); state.disablePullToArchive = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, gesturesCard,
                    Translator.get(Keys.ChatListUxDisableHaptics), Translator.get(Keys.ChatListUxDisableHapticsDesc),
                    () -> state.disableHapticFeedback, v -> { if (v) ensureMasterEnabled.run(); state.disableHapticFeedback = v; }, persist, true);
            content.addView(gesturesCard, UiSheetComponents.matchWrap());

            // 2. Folders & Pinning
            foldersCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ChatListUxFoldersSection),
                    Color.rgb(14, 165, 233), UiVectorIcons.ICON_UI));
            UiSheetComponents.addToggleRow(activity, p, null, rtl, foldersCard,
                    Translator.get(Keys.ChatListUxPinUnreadTop), Translator.get(Keys.ChatListUxPinUnreadTopDesc),
                    () -> state.pinUnreadChatsOnTop, v -> { if (v) ensureMasterEnabled.run(); state.pinUnreadChatsOnTop = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, foldersCard,
                    Translator.get(Keys.ChatListUxHideFolderCounters), Translator.get(Keys.ChatListUxHideFolderCountersDesc),
                    () -> state.hideFolderTabCounters, v -> { if (v) ensureMasterEnabled.run(); state.hideFolderTabCounters = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, foldersCard,
                    Translator.get(Keys.ChatListUxHideAllChatsTab), Translator.get(Keys.ChatListUxHideAllChatsTabDesc),
                    () -> state.hideAllChatsTab, v -> { if (v) ensureMasterEnabled.run(); state.hideAllChatsTab = v; }, persist, true);
            content.addView(foldersCard, UiSheetComponents.topMarginLp(activity, 12));

            // 3. Header & Display
            displayCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ChatListUxDisplaySection),
                    Color.rgb(139, 107, 255), UiVectorIcons.ICON_SPARKLES));
            titleValueRef[0] = UiSheetComponents.addValueRow(
                    activity, p, null, rtl, displayCard,
                    Translator.get(Keys.ChatListUxCustomTitleBtn),
                    Translator.get(Keys.ChatListUxCustomTitleHint),
                    formatCustomTitleValue(state),
                    () -> showCustomTitleDialog(activity, p, state, () -> {
                        if (!state.customTitle.isEmpty() || !state.titleEmoji.isEmpty()) {
                            ensureMasterEnabled.run();
                        }
                        persist.run();
                    }),
                    true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, displayCard,
                    Translator.get(Keys.ChatListUxPreviewButtons), Translator.get(Keys.ChatListUxPreviewButtonsDesc),
                    () -> state.chatPreviewActionButtons, v -> { if (v) ensureMasterEnabled.run(); state.chatPreviewActionButtons = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, displayCard,
                    Translator.get(Keys.ChatListUxStyledSearch), Translator.get(Keys.ChatListUxStyledSearchDesc),
                    () -> state.findStyledUnicodeNames, v -> { if (v) ensureMasterEnabled.run(); state.findStyledUnicodeNames = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, displayCard,
                    Translator.get(Keys.ChatListUxHideContactsRow), Translator.get(Keys.ChatListUxHideContactsRowDesc),
                    () -> state.hideContactsOnTelegram, v -> { if (v) ensureMasterEnabled.run(); state.hideContactsOnTelegram = v; }, persist, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, displayCard,
                    Translator.get(Keys.ChatListUxQuietContactsNag), Translator.get(Keys.ChatListUxQuietContactsNagDesc),
                    () -> state.quietContactsNag, v -> { if (v) ensureMasterEnabled.run(); state.quietContactsNag = v; }, persist, true);
            content.addView(displayCard, UiSheetComponents.topMarginLp(activity, 12));

            float alpha = state.enabled ? 1.0f : 0.55f;
            gesturesCard.setAlpha(alpha);
            foldersCard.setAlpha(alpha);
            displayCard.setAlpha(alpha);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static String formatCustomTitleValue(ChatListUxConfig.State state) {
        if (state != null && (!state.customTitle.isEmpty() || !state.titleEmoji.isEmpty())) {
            ChatListUxConfig.State preview = state.copy();
            preview.enabled = true;
            return ChatListUxConfig.formatCustomChatListTitle(preview, "Telegram");
        }
        return Translator.get(Keys.BottomTabsDefault);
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
