package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.ui.chatlist.ChatListConfig;
import com.magiii.televipnext.features.ui.chatlist.ChatListHooks;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Bottom sheet for Chat List &amp; Navigation UX controls and custom top-bar header title/emoji.
 */
public final class ChatListSheet {

    private static final UiOptionSpec OPT_DISABLE_SWIPE =
            UiOptionSpec.of("DisableSwipe", Keys.ChatListDisableSwipe, Keys.ChatListDisableSwipeDesc);
    private static final UiOptionSpec OPT_DISABLE_PULL_ARCHIVE =
            UiOptionSpec.of("DisablePullArchive", Keys.ChatListDisablePullArchive, Keys.ChatListDisablePullArchiveDesc);
    private static final UiOptionSpec OPT_DISABLE_HAPTICS =
            UiOptionSpec.of("DisableHaptics", Keys.ChatListDisableHaptics, Keys.ChatListDisableHapticsDesc);
    private static final UiOptionSpec OPT_PIN_UNREAD_TOP =
            UiOptionSpec.of("PinUnreadTop", Keys.ChatListPinUnreadTop, Keys.ChatListPinUnreadTopDesc);
    private static final UiOptionSpec OPT_HIDE_FOLDER_COUNTERS =
            UiOptionSpec.of("HideFolderCounters", Keys.ChatListHideFolderCounters, Keys.ChatListHideFolderCountersDesc);
    private static final UiOptionSpec OPT_HIDE_ALL_CHATS_TAB =
            UiOptionSpec.of("HideAllChatsTab", Keys.ChatListHideAllChatsTab, Keys.ChatListHideAllChatsTabDesc);
    private static final UiOptionSpec OPT_CUSTOM_TITLE =
            UiOptionSpec.of("CustomTitle", Keys.ChatListCustomTitle);
    private static final UiOptionSpec OPT_PREVIEW_BUTTONS =
            UiOptionSpec.of("PreviewButtons", Keys.ChatListPreviewButtons, Keys.ChatListPreviewButtonsDesc);
    private static final UiOptionSpec OPT_STYLED_SEARCH =
            UiOptionSpec.of("StyledSearch", Keys.ChatListStyledSearch, Keys.ChatListStyledSearchDesc);
    private static final UiOptionSpec OPT_HIDE_CONTACTS_ROW =
            UiOptionSpec.of("HideContactsRow", Keys.ChatListHideContactsRow, Keys.ChatListHideContactsRowDesc);
    private static final UiOptionSpec OPT_QUIET_CONTACTS_NAG =
            UiOptionSpec.of("QuietContactsNag", Keys.ChatListQuietContactsNag, Keys.ChatListQuietContactsNagDesc);

    public static final UiSheetSpec SPEC = UiSheetSpec
            .row(Keys.ChatList, UiSheetSpec.TAB_APPEARANCE, Keys.InterfaceLayoutSettings)
            .keywords("chat list swipe haptic vibration folder tab counter unread pin title emoji pull archive styled unicode search preview buttons")
            .options(
                    OPT_DISABLE_SWIPE,
                    OPT_DISABLE_PULL_ARCHIVE,
                    OPT_DISABLE_HAPTICS,
                    OPT_PIN_UNREAD_TOP,
                    OPT_HIDE_FOLDER_COUNTERS,
                    OPT_HIDE_ALL_CHATS_TAB,
                    OPT_CUSTOM_TITLE,
                    OPT_PREVIEW_BUTTONS,
                    OPT_STYLED_SEARCH,
                    OPT_HIDE_CONTACTS_ROW,
                    OPT_QUIET_CONTACTS_NAG)
            .build();

    private ChatListSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ChatList), 0.90f, 660);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            sheet.enableKeyboardInsets();
            LinearLayout content = sheet.content;

            final ChatListConfig.State state = ChatListConfig.loadCopy();

            LinearLayout gesturesCard = ui.card();
            LinearLayout foldersCard = ui.card();
            LinearLayout displayCard = ui.card();

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            final TextView[] titleValueRef = new TextView[1];
            Runnable persist = () -> {
                ChatListConfig.save(state);
                ChatListHooks.refreshLiveDialogsHeaderTitle();
                ChatListHooks.refreshFolderTabsOnActiveDialogs();
                if (titleValueRef[0] != null) {
                    titleValueRef[0].setText(formatCustomTitleValue(state));
                }
                ui.applyEnabledAlpha(state.enabled, gesturesCard, foldersCard, displayCard);
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            masterSwRef[0] = ui.master(
                    Keys.ChatList, null,
                    () -> state.enabled, v -> state.enabled = v, persist);

            ui.sectionHeader(gesturesCard, Keys.ChatListGesturesSection,
                    Color.rgb(175, 82, 222), UiVectorIcons.ICON_UI);
            ui.toggle(gesturesCard, OPT_DISABLE_SWIPE,
                    () -> state.disableChatSwipeActions, v -> { if (v) ensureMasterEnabled.run(); state.disableChatSwipeActions = v; }, persist);
            ui.toggle(gesturesCard, OPT_DISABLE_PULL_ARCHIVE,
                    () -> state.disablePullToArchive, v -> { if (v) ensureMasterEnabled.run(); state.disablePullToArchive = v; }, persist);
            ui.toggle(gesturesCard, OPT_DISABLE_HAPTICS,
                    () -> state.disableHapticFeedback, v -> { if (v) ensureMasterEnabled.run(); state.disableHapticFeedback = v; }, persist);
            content.addView(gesturesCard, UiSheetComponents.matchWrap());

            ui.sectionHeader(foldersCard, Keys.ChatListFoldersSection,
                    Color.rgb(14, 165, 233), UiVectorIcons.ICON_UI);
            ui.toggle(foldersCard, OPT_PIN_UNREAD_TOP,
                    () -> state.pinUnreadChatsOnTop, v -> { if (v) ensureMasterEnabled.run(); state.pinUnreadChatsOnTop = v; }, persist);
            ui.toggle(foldersCard, OPT_HIDE_FOLDER_COUNTERS,
                    () -> state.hideFolderTabCounters, v -> { if (v) ensureMasterEnabled.run(); state.hideFolderTabCounters = v; }, persist);
            ui.toggle(foldersCard, OPT_HIDE_ALL_CHATS_TAB,
                    () -> state.hideAllChatsTab, v -> { if (v) ensureMasterEnabled.run(); state.hideAllChatsTab = v; }, persist);
            content.addView(foldersCard, UiSheetComponents.topMarginLp(activity, 12));

            ui.sectionHeader(displayCard, Keys.ChatListDisplaySection,
                    Color.rgb(139, 107, 255), UiVectorIcons.ICON_SPARKLES);
            titleValueRef[0] = ui.valueText(
                    displayCard,
                    OPT_CUSTOM_TITLE.id,
                    Translator.get(OPT_CUSTOM_TITLE.titleKey),
                    Translator.get(Keys.ChatListCustomTitleHint),
                    formatCustomTitleValue(state),
                    () -> showCustomTitleDialog(activity, p, state, () -> {
                        if (!state.customTitle.isEmpty() || !state.titleEmoji.isEmpty()) {
                            ensureMasterEnabled.run();
                        }
                        persist.run();
                    }),
                    true);
            ui.toggle(displayCard, OPT_PREVIEW_BUTTONS,
                    () -> state.chatPreviewActionButtons, v -> { if (v) ensureMasterEnabled.run(); state.chatPreviewActionButtons = v; }, persist);
            ui.toggle(displayCard, OPT_STYLED_SEARCH,
                    () -> state.findStyledUnicodeNames, v -> { if (v) ensureMasterEnabled.run(); state.findStyledUnicodeNames = v; }, persist);
            ui.toggle(displayCard, OPT_HIDE_CONTACTS_ROW,
                    () -> state.hideContactsOnTelegram, v -> { if (v) ensureMasterEnabled.run(); state.hideContactsOnTelegram = v; }, persist);
            ui.toggle(displayCard, OPT_QUIET_CONTACTS_NAG,
                    () -> state.quietContactsNag, v -> { if (v) ensureMasterEnabled.run(); state.quietContactsNag = v; }, persist);
            content.addView(displayCard, UiSheetComponents.topMarginLp(activity, 12));

            ui.applyEnabledAlpha(state.enabled, gesturesCard, foldersCard, displayCard);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static String formatCustomTitleValue(ChatListConfig.State state) {
        if (state != null && (!state.customTitle.isEmpty() || !state.titleEmoji.isEmpty())) {
            ChatListConfig.State preview = state.copy();
            preview.enabled = true;
            return ChatListConfig.formatCustomChatListTitle(preview, "Telegram");
        }
        return Translator.get(Keys.BottomTabsDefault);
    }

    private static void showCustomTitleDialog(
            Activity activity, UiDesign.Palette p, ChatListConfig.State state, Runnable onSaved) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        EditText titleEt = UiDialog.createEditText(activity, Translator.get(Keys.ChatListCustomTitleHint), InputType.TYPE_CLASS_TEXT);
        titleEt.setText(state.customTitle);
        box.addView(titleEt, UiSheetComponents.matchWrap());

        EditText emojiEt = UiDialog.createEditText(activity, Translator.get(Keys.ChatListTitleEmojiHint), InputType.TYPE_CLASS_TEXT);
        emojiEt.setText(state.titleEmoji);
        box.addView(emojiEt, UiSheetComponents.topMarginLp(activity, 10));

        new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.ChatListCustomTitle))
                .setView(box)
                .setPositiveButton(Translator.get(Keys.Done), () -> {
                    state.customTitle = ChatListConfig.sanitizeTitle(
                            titleEt.getText() != null ? titleEt.getText().toString() : "");
                    state.titleEmoji = ChatListConfig.sanitizeEmoji(
                            emojiEt.getText() != null ? emojiEt.getText().toString() : "");
                    if (onSaved != null) onSaved.run();
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
    }
}
