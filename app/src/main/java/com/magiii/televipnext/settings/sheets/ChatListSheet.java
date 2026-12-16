package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetSchema;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.ui.chatlist.ChatListConfig;
import com.magiii.televipnext.features.ui.chatlist.ChatListHooks;

/**
 * Declarative bottom sheet for Chat List &amp; Navigation UX controls and custom top-bar header
 * title/emoji.
 */
public final class ChatListSheet {

    private static final UiSheetSchema<ChatListConfig.State> SCHEMA = UiSheetSchema
            .<ChatListConfig.State>row(Keys.ChatList, UiSheetSpec.TAB_APPEARANCE, Keys.InterfaceLayoutSettings)
            .keywords("chat list swipe haptic vibration folder tab counter unread pin title emoji pull archive styled unicode search preview buttons")
            .sheetHeight(0.90f, 660)
            .keyboardInsets()
            .state(ChatListConfig::loadCopy, ChatListConfig::save)
            .afterSave(state -> {
                ChatListHooks.refreshLiveDialogsHeaderTitle();
                ChatListHooks.refreshFolderTabsOnActiveDialogs();
            })
            .pinnedMaster(s -> s.enabled, (s, v) -> s.enabled = v)
            .card(Keys.ChatListGesturesSection, 0xFFAF52DE, UiVectorIcons.ICON_UI, c -> c
                    .toggle("DisableSwipe", Keys.ChatListDisableSwipe, Keys.ChatListDisableSwipeDesc,
                            s -> s.disableChatSwipeActions, (s, v) -> s.disableChatSwipeActions = v)
                    .toggle("DisablePullArchive", Keys.ChatListDisablePullArchive, Keys.ChatListDisablePullArchiveDesc,
                            s -> s.disablePullToArchive, (s, v) -> s.disablePullToArchive = v)
                    .toggle("DisableHaptics", Keys.ChatListDisableHaptics, Keys.ChatListDisableHapticsDesc,
                            s -> s.disableHapticFeedback, (s, v) -> s.disableHapticFeedback = v))
            .card(Keys.ChatListFoldersSection, 0xFF0EA5E9, UiVectorIcons.ICON_UI, c -> c
                    .toggle("PinUnreadTop", Keys.ChatListPinUnreadTop, Keys.ChatListPinUnreadTopDesc,
                            s -> s.pinUnreadChatsOnTop, (s, v) -> s.pinUnreadChatsOnTop = v)
                    .toggle("HideFolderCounters", Keys.ChatListHideFolderCounters, Keys.ChatListHideFolderCountersDesc,
                            s -> s.hideFolderTabCounters, (s, v) -> s.hideFolderTabCounters = v)
                    .toggle("HideAllChatsTab", Keys.ChatListHideAllChatsTab, Keys.ChatListHideAllChatsTabDesc,
                            s -> s.hideAllChatsTab, (s, v) -> s.hideAllChatsTab = v))
            .card(Keys.ChatListDisplaySection, 0xFF8B6BFF, UiVectorIcons.ICON_SPARKLES, c -> c
                    .value("CustomTitle", Keys.ChatListCustomTitle, Keys.ChatListCustomTitleHint,
                            ChatListSheet::formatCustomTitleValue,
                            (activity, palette, state, ensureMasterEnabled, persist) ->
                                    showCustomTitleDialog(activity, state, () -> {
                                        if (!state.customTitle.isEmpty() || !state.titleEmoji.isEmpty()) {
                                            ensureMasterEnabled.run();
                                        }
                                        persist.run();
                                    }))
                    .toggle("PreviewButtons", Keys.ChatListPreviewButtons, Keys.ChatListPreviewButtonsDesc,
                            s -> s.chatPreviewActionButtons, (s, v) -> s.chatPreviewActionButtons = v)
                    .toggle("StyledSearch", Keys.ChatListStyledSearch, Keys.ChatListStyledSearchDesc,
                            s -> s.findStyledUnicodeNames, (s, v) -> s.findStyledUnicodeNames = v)
                    .toggle("HideContactsRow", Keys.ChatListHideContactsRow, Keys.ChatListHideContactsRowDesc,
                            s -> s.hideContactsOnTelegram, (s, v) -> s.hideContactsOnTelegram = v)
                    .toggle("QuietContactsNag", Keys.ChatListQuietContactsNag, Keys.ChatListQuietContactsNagDesc,
                            s -> s.quietContactsNag, (s, v) -> s.quietContactsNag = v))
            .build();

    public static final UiSheetSpec SPEC = SCHEMA.toSpec();

    private ChatListSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        SCHEMA.show(ctx, p, onChanged);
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
            Activity activity, ChatListConfig.State state, Runnable onSaved) {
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
