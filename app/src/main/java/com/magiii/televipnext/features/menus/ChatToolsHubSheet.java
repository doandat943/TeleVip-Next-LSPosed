package com.magiii.televipnext.features.menus;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.widget.LinearLayout;

import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.settings.ui.UiBottomSheet;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiSheetComponents;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.messenger.LocalDialogCatalog;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Interactive quick-action and in-place customization bottom sheet opened from
 * {@code ChatActivity}'s {@code ⋮} overflow menu.
 */
public final class ChatToolsHubSheet {

    private ChatToolsHubSheet() {}

    public static void show(Activity activity, ChatMenuHubHooks.ChatMenuContext ctx) {
        if (activity == null || activity.isFinishing() || ctx == null) return;
        List<ChatMenuHubHooks.ChatMenuAction> available = ChatMenuHubHooks.resolveAvailableActionsForContext(ctx);
        if (available.isEmpty()) return;

        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            String chatTitle = resolveSubtitle(ctx.dialogId);
            final MenuHubConfig.State[] hubHolder = { MenuHubConfig.load() };
            final boolean[] editMode = { false };
            final Set<String> expandedDrawers = new LinkedHashSet<>();

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.MenuHubChatTools),
                    chatTitle,
                    0.82f, 600);

            renderChatHub(
                    activity, sheet, p, mediumTf, rtl, chatTitle,
                    ctx, hubHolder, editMode, expandedDrawers, false);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void renderChatHub(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String normalSubtitle,
            ChatMenuHubHooks.ChatMenuContext ctx,
            MenuHubConfig.State[] hubHolder,
            boolean[] editMode,
            Set<String> expandedDrawers,
            boolean isReRender) {
        int savedScrollY = isReRender ? sheet.getActiveScrollY() : 0;
        sheet.content.removeAllViews();

        final Runnable rerender = () -> renderChatHub(
                activity, sheet, p, mediumTf, rtl, normalSubtitle,
                ctx, hubHolder, editMode, expandedDrawers, true);

        MenuHubSheetUi.configureEditHeader(
                sheet, p,
                Translator.get(Keys.MenuHubChatTools),
                normalSubtitle,
                editMode[0],
                () -> {
                    editMode[0] = !editMode[0];
                    rerender.run();
                });

        boolean hasContentAbove = false;
        if (editMode[0]) {
            MenuHubSheetUi.addCustomizeControlCard(
                    activity, sheet, p, mediumTf, rtl,
                    () -> hubHolder[0].chatMenuMode,
                    idx -> {
                        hubHolder[0].chatMenuMode = idx;
                        MenuHubConfig.save(hubHolder[0]);
                        ChatMenuHubHooks.syncLiveChatMenu(ctx);
                    },
                    MenuHubConfig.countChatCustomizations(hubHolder[0]) > 0,
                    () -> {
                        MenuHubConfig.resetChatCustomizations(hubHolder[0]);
                        MenuHubConfig.save(hubHolder[0]);
                        ChatMenuHubHooks.syncLiveChatMenu(ctx);
                        rerender.run();
                    });
            hasContentAbove = true;
        }

        List<ChatMenuHubHooks.ChatMenuAction> available = ChatMenuHubHooks.resolveAvailableActionsForContext(ctx);
        List<ChatMenuHubHooks.ChatMenuAction> active = new ArrayList<>();
        List<ChatMenuHubHooks.ChatMenuAction> hidden = new ArrayList<>();
        for (ChatMenuHubHooks.ChatMenuAction action : available) {
            if (MenuHubConfig.isChatHidden(hubHolder[0], action.id)) {
                hidden.add(action);
            } else {
                active.add(action);
            }
        }

        String[] groups = {
                MenuHubConfig.GROUP_CHAT_PRIVACY,
                MenuHubConfig.GROUP_CHAT_NAVIGATION,
                MenuHubConfig.GROUP_CHAT_TOOLS
        };
        String[] groupTitleKeys = {
                Keys.MenuHubGroupPrivacy,
                Keys.MenuHubGroupNavigation,
                Keys.MenuHubGroupTools
        };
        int[] groupIcons = {
                UiDesign.ICON_GHOST,
                UiDesign.ICON_MESSAGES,
                UiDesign.ICON_SPARKLES
        };
        int[] groupColors = {
                Color.rgb(139, 107, 255),
                Color.rgb(59, 130, 246),
                Color.rgb(168, 85, 247)
        };

        boolean anyActiveGroup = false;
        for (int g = 0; g < groups.length; g++) {
            List<ChatMenuHubHooks.ChatMenuAction> inGroup = filterByGroup(active, groups[g]);
            if (inGroup.isEmpty()) continue;

            LinearLayout card = MenuHubSheetUi.createGroupCard(
                    activity, p, mediumTf,
                    Translator.get(groupTitleKeys[g]),
                    groupColors[g],
                    groupIcons[g]);
            List<MenuHubSheetUi.GridActionItem> gridItems = new ArrayList<>(inGroup.size());
            for (ChatMenuHubHooks.ChatMenuAction action : inGroup) {
                gridItems.add(new MenuHubSheetUi.GridActionItem(
                        action.resolveLabel(ctx),
                        action.resolveBadge(ctx),
                        action.vectorIcon,
                        action.accentColor,
                        false,
                        () -> MenuHubConfig.isChatPinned(hubHolder[0], action.id),
                        () -> {
                            boolean nowPinned = MenuHubConfig.toggleChatPin(hubHolder[0], action.id);
                            MenuHubConfig.save(hubHolder[0]);
                            ChatMenuHubHooks.syncLiveChatMenu(ctx);
                            return nowPinned;
                        },
                        editMode[0] ? () -> {
                            MenuHubConfig.setChatHidden(hubHolder[0], action.id, true);
                            MenuHubConfig.save(hubHolder[0]);
                            ChatMenuHubHooks.syncLiveChatMenu(ctx);
                            rerender.run();
                        } : null,
                        () -> action.executor.accept(ctx)));
            }
            MenuHubSheetUi.addActionGrid(activity, sheet, p, mediumTf, rtl, card, gridItems, editMode[0]);
            sheet.content.addView(card,
                    hasContentAbove ? UiSheetComponents.topMarginLp(activity, 12) : UiSheetComponents.matchWrap());
            hasContentAbove = true;
            anyActiveGroup = true;
        }

        if (!anyActiveGroup && !editMode[0]) {
            MenuHubSheetUi.addEmptyVisibleCard(activity, sheet, p, rtl, hasContentAbove);
            hasContentAbove = true;
        }

        if (!hidden.isEmpty()) {
            List<MenuHubSheetUi.DrawerSection> drawers = new ArrayList<>(1);
            drawers.add(new MenuHubSheetUi.DrawerSection(
                    "hidden_televip",
                    Translator.get(Keys.MenuHubDrawerHiddenTeleVip),
                    Color.rgb(100, 116, 139),
                    UiDesign.ICON_UI,
                    hidden.size(),
                    body -> {
                        if (editMode[0]) {
                            List<MenuHubSheetUi.DrawerChip> chips = new ArrayList<>(hidden.size());
                            for (ChatMenuHubHooks.ChatMenuAction action : hidden) {
                                chips.add(new MenuHubSheetUi.DrawerChip(
                                        "+ " + action.resolveLabel(ctx),
                                        true,
                                        () -> {
                                            MenuHubConfig.setChatHidden(hubHolder[0], action.id, false);
                                            MenuHubConfig.save(hubHolder[0]);
                                            ChatMenuHubHooks.syncLiveChatMenu(ctx);
                                            sheet.showToast(Translator.get(Keys.MenuHubRestoredToast));
                                            rerender.run();
                                        }));
                            }
                            MenuHubSheetUi.populateChipDrawerBody(
                                    activity, p, mediumTf, rtl, body, null, chips);
                        } else {
                            List<MenuHubSheetUi.GridActionItem> hiddenGrid = new ArrayList<>(hidden.size());
                            for (ChatMenuHubHooks.ChatMenuAction action : hidden) {
                                hiddenGrid.add(new MenuHubSheetUi.GridActionItem(
                                        action.resolveLabel(ctx),
                                        action.resolveBadge(ctx),
                                        action.vectorIcon,
                                        action.accentColor,
                                        false,
                                        null, null, null,
                                        () -> action.executor.accept(ctx)));
                            }
                            MenuHubSheetUi.addActionGrid(
                                    activity, sheet, p, mediumTf, rtl, body, hiddenGrid, false);
                        }
                    }));
            MenuHubSheetUi.addExpandableDrawersCard(
                    activity, sheet, p, mediumTf, rtl, drawers, expandedDrawers, hasContentAbove);
        }

        if (!editMode[0]) {
            MenuHubSheetUi.addPinHintFooter(activity, sheet, p);
        }
        if (isReRender) {
            sheet.setActiveScrollY(savedScrollY);
        }
    }

    private static List<ChatMenuHubHooks.ChatMenuAction> filterByGroup(
            List<ChatMenuHubHooks.ChatMenuAction> all, String group) {
        List<ChatMenuHubHooks.ChatMenuAction> out = new ArrayList<>();
        if (all == null) return out;
        for (ChatMenuHubHooks.ChatMenuAction action : all) {
            if (action != null && group.equals(action.group)) {
                out.add(action);
            }
        }
        return out;
    }

    private static String resolveSubtitle(long dialogId) {
        if (dialogId == 0L) return null;
        try {
            String title = LocalDialogCatalog.resolvePeerTitle(dialogId);
            if (!TextUtils.isEmpty(title)) return title;
        } catch (Throwable ignored) {}
        return null;
    }
}
