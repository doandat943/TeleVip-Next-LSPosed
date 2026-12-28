package com.magiii.televipnext.settings.sheets;

import android.content.Context;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetSchema;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.ui.chatlist.ChatListConfig;
import com.magiii.televipnext.features.ui.chatlist.ChatListHooks;

/**
 * Declarative bottom sheet for Chat List &amp; Navigation UX controls.
 */
public final class ChatListSheet {

    private static final UiSheetSchema<ChatListConfig.State> SCHEMA = UiSheetSchema
            .<ChatListConfig.State>row(Keys.ChatList, UiSheetSpec.TAB_APPEARANCE, Keys.InterfaceLayoutSettings)
            .keywords("chat list swipe folder tab counter unread pin pull archive styled unicode search preview buttons contacts groups channels unmuted priority")
            .sheetHeight(0.90f, 660)
            .keyboardInsets()
            .state(ChatListConfig::loadCopy, ChatListConfig::save)
            .afterSave(state -> ChatListHooks.refreshFolderTabsOnActiveDialogs())
            .pinnedMaster(s -> s.enabled, (s, v) -> s.enabled = v)
            .card(Keys.ChatListGesturesSection, 0xFFAF52DE, UiVectorIcons.ICON_UI, c -> c
                    .toggle("DisableSwipe", Keys.ChatListDisableSwipe, Keys.ChatListDisableSwipeDesc,
                            s -> s.disableChatSwipeActions, (s, v) -> s.disableChatSwipeActions = v)
                    .toggle("DisablePullArchive", Keys.ChatListDisablePullArchive, Keys.ChatListDisablePullArchiveDesc,
                            s -> s.disablePullToArchive, (s, v) -> s.disablePullToArchive = v))
            .card(Keys.ChatListFoldersSection, 0xFF0EA5E9, UiVectorIcons.ICON_UI, c -> c
                    .toggle("PinUnreadTop", Keys.ChatListPinUnreadTop, Keys.ChatListPinUnreadTopDesc,
                            s -> s.pinUnreadChatsOnTop, (s, v) -> s.pinUnreadChatsOnTop = v)
                    .chips("PinUnreadScope", Keys.ChatListPinUnreadScope, Keys.ChatListPinUnreadScopeDesc,
                            () -> Translator.get(Keys.ChatListPinUnreadScopeDesc),
                            () -> new String[]{
                                    Translator.get(Keys.ChatListPinUnreadScopeAll),
                                    Translator.get(Keys.ChatListPinUnreadScopeGroupsChannels)
                            },
                            s -> ChatListConfig.sanitizePinUnreadScope(s.pinUnreadScope),
                            (s, idx) -> s.pinUnreadScope = ChatListConfig.sanitizePinUnreadScope(idx),
                            null, true)
                    .toggle("HideFolderCounters", Keys.ChatListHideFolderCounters, Keys.ChatListHideFolderCountersDesc,
                            s -> s.hideFolderTabCounters, (s, v) -> s.hideFolderTabCounters = v)
                    .toggle("HideAllChatsTab", Keys.ChatListHideAllChatsTab, Keys.ChatListHideAllChatsTabDesc,
                            s -> s.hideAllChatsTab, (s, v) -> s.hideAllChatsTab = v))
            .card(Keys.ChatListDisplaySection, 0xFF8B6BFF, UiVectorIcons.ICON_SPARKLES, c -> c
                    .toggle("PreviewButtons", Keys.ChatListPreviewButtons, Keys.ChatListPreviewButtonsDesc,
                            s -> s.chatPreviewActionButtons, (s, v) -> s.chatPreviewActionButtons = v)
                    .toggle("StyledSearch", Keys.ChatListStyledSearch, Keys.ChatListStyledSearchDesc,
                            s -> s.findStyledUnicodeNames, (s, v) -> s.findStyledUnicodeNames = v)
                    .toggle("HideContactsRow", Keys.ChatListHideContactsRow, Keys.ChatListHideContactsRowDesc,
                            s -> s.hideContactsOnTelegram, (s, v) -> s.hideContactsOnTelegram = v))
            .build();

    public static final UiSheetSpec SPEC = SCHEMA.toSpec();

    private ChatListSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        SCHEMA.show(ctx, p, onChanged);
    }
}
