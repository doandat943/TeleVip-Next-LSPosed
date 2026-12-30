package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetSchema;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.chats.AutoCategoryFolders;
import com.magiii.televipnext.features.ui.chatlist.ChatListConfig;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Declarative bottom sheet for Chat List &amp; Navigation UX controls, including
 * virtual Auto-Category folder tabs and per-account Default Startup Tab selection.
 */
public final class ChatListSheet {

    private static final class FolderOption {
        final int id;
        final String label;

        FolderOption(int id, String label) {
            this.id = id;
            this.label = label;
        }
    }

    private static final UiSheetSchema<ChatListConfig.State> SCHEMA = UiSheetSchema
            .<ChatListConfig.State>row(Keys.ChatList, UiSheetSpec.TAB_APPEARANCE, Keys.InterfaceLayoutSettings)
            .keywords("chat list swipe folder tab counter unread pin pull archive styled unicode search preview buttons contacts groups channels bots private owner admin secret mentioned unmuted priority loop wrap badge back add folder auto category startup default account")
            .sheetHeight(0.90f, 660)
            .keyboardInsets()
            .state(ChatListConfig::loadCopy, ChatListConfig::save)
            .afterSave(state -> AutoCategoryFolders.syncAllAccountsNow())
            .pinnedMaster(s -> s.enabled, (s, v) -> s.enabled = v)
            .card(Keys.ChatListAutoCategoriesSection, 0xFF10B981, UiVectorIcons.ICON_UI, c -> c
                    .toggle("AutoCategoryTabs", Keys.ChatListAutoCategories, Keys.ChatListAutoCategoriesDesc,
                            s -> s.autoCategoryTabs, (s, v) -> {
                                s.autoCategoryTabs = v;
                                if (v && !s.hasAnyAutoCategorySelected()) {
                                    s.catPrivate = true;
                                    s.catGroups = true;
                                    s.catChannels = true;
                                    s.catBots = true;
                                }
                            })
                    .multiChipGrid("AutoCategoryItems", Keys.ChatListAutoCategoriesPick, null,
                            () -> new String[]{
                                    Translator.get(Keys.ChatListAutoCatPrivate),
                                    Translator.get(Keys.ChatListAutoCatGroups),
                                    Translator.get(Keys.ChatListAutoCatChannels),
                                    Translator.get(Keys.ChatListAutoCatBots),
                                    Translator.get(Keys.ChatListAutoCatUnread),
                                    Translator.get(Keys.ChatListAutoCatOwner),
                                    Translator.get(Keys.ChatListAutoCatAdmin),
                                    Translator.get(Keys.ChatListAutoCatSecret),
                                    Translator.get(Keys.ChatListAutoCatMentioned)
                            },
                            new int[]{3, 3, 3},
                            ChatListSheet::isCategoryChipSelected,
                            ChatListSheet::toggleCategoryChip,
                            true))
            .card(Keys.ChatListFoldersSection, 0xFF0EA5E9, UiVectorIcons.ICON_UI, c -> c
                    .value("StartupFolder", Keys.ChatListStartupFolder, Keys.ChatListStartupFolderDesc,
                            ChatListSheet::formatCurrentAccountStartupFolder,
                            ChatListSheet::showStartupFolderPicker)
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
                    .toggle("CountUnmutedOnly", Keys.ChatListCountUnmutedOnly, Keys.ChatListCountUnmutedOnlyDesc,
                            s -> s.countUnmutedOnly, (s, v) -> s.countUnmutedOnly = v)
                    .toggle("UnmutedUnreadFirst", Keys.ChatListUnmutedUnreadFirst, Keys.ChatListUnmutedUnreadFirstDesc,
                            s -> s.unmutedUnreadFirst, (s, v) -> s.unmutedUnreadFirst = v)
                    .toggle("LoopFolderTabs", Keys.ChatListLoopFolderTabs, Keys.ChatListLoopFolderTabsDesc,
                            s -> s.loopFolderTabs, (s, v) -> s.loopFolderTabs = v)
                    .toggle("UnreadBadgeBack", Keys.ChatListUnreadBadgeBack, Keys.ChatListUnreadBadgeBackDesc,
                            s -> s.unreadBadgeOnBackButton, (s, v) -> s.unreadBadgeOnBackButton = v)
                    .toggle("AddToFolderInChat", Keys.ChatListAddToFolder, Keys.ChatListAddToFolderDesc,
                            s -> s.addToFolderInChat, (s, v) -> s.addToFolderInChat = v)
                    .toggle("HideAllChatsTab", Keys.ChatListHideAllChatsTab, Keys.ChatListHideAllChatsTabDesc,
                            s -> s.hideAllChatsTab, (s, v) -> s.hideAllChatsTab = v))
            .card(Keys.ChatListGesturesSection, 0xFFAF52DE, UiVectorIcons.ICON_UI, c -> c
                    .toggle("DisableSwipe", Keys.ChatListDisableSwipe, Keys.ChatListDisableSwipeDesc,
                            s -> s.disableChatSwipeActions, (s, v) -> s.disableChatSwipeActions = v)
                    .toggle("DisablePullArchive", Keys.ChatListDisablePullArchive, Keys.ChatListDisablePullArchiveDesc,
                            s -> s.disablePullToArchive, (s, v) -> s.disablePullToArchive = v))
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

    private static boolean isCategoryChipSelected(ChatListConfig.State s, int idx) {
        if (s == null) return false;
        switch (idx) {
            case 0: return s.catPrivate;
            case 1: return s.catGroups;
            case 2: return s.catChannels;
            case 3: return s.catBots;
            case 4: return s.catUnread;
            case 5: return s.catOwner;
            case 6: return s.catAdmin;
            case 7: return s.catSecret;
            case 8: return s.catMentioned;
            default: return false;
        }
    }

    private static void toggleCategoryChip(ChatListConfig.State s, int idx, boolean next) {
        if (s == null) return;
        switch (idx) {
            case 0: s.catPrivate = next; break;
            case 1: s.catGroups = next; break;
            case 2: s.catChannels = next; break;
            case 3: s.catBots = next; break;
            case 4: s.catUnread = next; break;
            case 5: s.catOwner = next; break;
            case 6: s.catAdmin = next; break;
            case 7: s.catSecret = next; break;
            case 8: s.catMentioned = next; break;
            default: return;
        }
        if (next) {
            s.autoCategoryTabs = true;
        } else if (!s.hasAnyAutoCategorySelected()) {
            s.autoCategoryTabs = false;
        }
    }

    private static long currentAccountUserId() {
        try {
            int acc = UserConfig.getSelectedAccount();
            return UserConfig.getInstance(acc).getClientUserId();
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static List<FolderOption> collectCurrentAccountFolderOptions(ChatListConfig.State state) {
        List<FolderOption> options = new ArrayList<>();
        options.add(new FolderOption(
                ChatListConfig.STARTUP_FOLDER_DEFAULT,
                Translator.get(Keys.ChatListStartupFolderDefault)));
        options.add(new FolderOption(
                ChatListConfig.STARTUP_FOLDER_ALL_CHATS,
                Translator.get(Keys.ChatListStartupFolderAllChats)));

        Set<Integer> seenIds = new LinkedHashSet<>();
        seenIds.add(ChatListConfig.STARTUP_FOLDER_DEFAULT);
        seenIds.add(ChatListConfig.STARTUP_FOLDER_ALL_CHATS);

        try {
            int acc = UserConfig.getSelectedAccount();
            MessagesController mcWrap = MessagesController.getInstance(acc);
            Object mc = mcWrap != null ? mcWrap.getMessagesControllerObject() : null;
            List<Object> filters = AutoCategoryFolders.getMcDialogFiltersList(mc);
            if (filters != null) {
                for (Object df : filters) {
                    if (df == null) continue;
                    int fid = AutoCategoryFolders.extractDialogFilterId(df);
                    if (fid <= 0 || !seenIds.add(fid)) continue;
                    String title = MappedReflect.getString(df, "DialogFilter", "name");
                    if (title == null || title.trim().isEmpty()) {
                        AutoCategoryFolders.Category cat = AutoCategoryFolders.categoryForId(fid);
                        title = cat != null ? cat.resolveTitle() : ("#" + fid);
                    }
                    options.add(new FolderOption(fid, title));
                }
            }
        } catch (Throwable ignored) {}

        // Also surface enabled auto-category tabs immediately if not yet present in MessagesController
        for (AutoCategoryFolders.Category cat : AutoCategoryFolders.enabledCategories(state)) {
            if (seenIds.add(cat.id)) {
                options.add(new FolderOption(cat.id, cat.resolveTitle()));
            }
        }
        return options;
    }

    private static String formatCurrentAccountStartupFolder(ChatListConfig.State state) {
        long uid = currentAccountUserId();
        int folderId = state != null ? state.getStartupFolderId(uid) : ChatListConfig.STARTUP_FOLDER_DEFAULT;
        if (folderId < 0) {
            return Translator.get(Keys.ChatListStartupFolderDefault);
        }
        if (folderId == 0) {
            return Translator.get(Keys.ChatListStartupFolderAllChats);
        }
        AutoCategoryFolders.Category cat = AutoCategoryFolders.categoryForId(folderId);
        if (cat != null) {
            return cat.resolveTitle();
        }
        for (FolderOption opt : collectCurrentAccountFolderOptions(state)) {
            if (opt.id == folderId) {
                return opt.label;
            }
        }
        return "#" + folderId;
    }

    private static void showStartupFolderPicker(
            Activity activity,
            UiDesign.Palette p,
            ChatListConfig.State state,
            Runnable ensureMasterEnabled,
            Runnable persist) {
        if (activity == null || activity.isFinishing()) return;
        final long userId = currentAccountUserId();
        final int currentId = state.getStartupFolderId(userId);
        final List<FolderOption> options = collectCurrentAccountFolderOptions(state);
        final Typeface mediumTf = AndroidHelpers.mediumTypeface();
        final boolean rtl = Translator.isRtl();

        UiBottomSheet picker = UiBottomSheet.create(
                activity, p, mediumTf,
                Translator.get(Keys.ChatListStartupFolderPickerTitle),
                0.70f, 520);
        LinearLayout card = UiSheetComponents.createCard(activity, p);

        for (int i = 0; i < options.size(); i++) {
            final FolderOption opt = options.get(i);
            final boolean selected = opt.id == currentId;
            if (i > 0) {
                card.addView(UiSheetComponents.createDivider(activity, p));
            }
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(UiSheetComponents.dp(activity, 50));
            row.setPadding(
                    UiSheetComponents.dp(activity, 16),
                    UiSheetComponents.dp(activity, 12),
                    UiSheetComponents.dp(activity, 16),
                    UiSheetComponents.dp(activity, 12));
            row.setBackground(UiDesign.createRowRipple(p.ripple));

            TextView labelTv = new TextView(activity);
            labelTv.setText(opt.label);
            labelTv.setTextColor(selected ? p.tokens.accentText : p.textPrimary);
            labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            if (selected) labelTv.setTypeface(mediumTf);
            labelTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            labelTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

            TextView checkTv = new TextView(activity);
            checkTv.setText(selected ? "✓" : "");
            checkTv.setTextColor(p.tokens.accentText);
            checkTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
            checkTv.setTypeface(mediumTf);

            LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            LinearLayout.LayoutParams chkLp = UiSheetComponents.wrapWrap();
            if (rtl) {
                chkLp.rightMargin = UiSheetComponents.dp(activity, 10);
                row.addView(checkTv, chkLp);
                row.addView(labelTv, lblLp);
            } else {
                lblLp.rightMargin = UiSheetComponents.dp(activity, 10);
                row.addView(labelTv, lblLp);
                row.addView(checkTv, chkLp);
            }

            row.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                state.setStartupFolderId(userId, opt.id);
                if (opt.id >= 0) {
                    ensureMasterEnabled.run();
                }
                persist.run();
                picker.dismiss();
            });
            card.addView(row, UiSheetComponents.matchWrap());
        }

        picker.content.addView(card, UiSheetComponents.matchWrap());
        picker.present(p.light);
    }
}
