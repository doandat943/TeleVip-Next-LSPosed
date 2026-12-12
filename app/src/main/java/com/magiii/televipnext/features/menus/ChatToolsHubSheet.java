package com.magiii.televipnext.features.menus;

import android.app.Activity;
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
            if (TextUtils.isEmpty(chatTitle)) {
                chatTitle = Translator.get(Keys.MenuHubTabChat);
            }
            final MenuHubConfig.State[] hubHolder = { MenuHubConfig.load() };
            final boolean[] editMode = { false };
            final Set<String> expandedDrawers = new LinkedHashSet<>();

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    PopupMenuStyler.HUB_BRAND_TITLE,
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
        List<String> visibleIds = new ArrayList<>();
        List<ChatMenuHubHooks.ChatMenuAction> hidden = new ArrayList<>();
        for (ChatMenuHubHooks.ChatMenuAction action : available) {
            if (MenuHubConfig.isChatHidden(hubHolder[0], action.id)) {
                hidden.add(action);
            } else {
                active.add(action);
                visibleIds.add(action.id);
            }
        }

        if (!active.isEmpty()) {
            LinearLayout card = MenuHubSheetUi.createBrandGroupCard(
                    activity, p, mediumTf, rtl,
                    Translator.get(Keys.MenuHubSectionTeleVip),
                    true, 0, 0, active.size(), null);
            List<MenuHubSheetUi.GridActionItem> gridItems = new ArrayList<>(active.size());
            for (int i = 0; i < active.size(); i++) {
                final int idx = i;
                final ChatMenuHubHooks.ChatMenuAction action = active.get(i);
                gridItems.add(new MenuHubSheetUi.GridActionItem(
                        action.resolveLabel(ctx),
                        action.resolveBadge(ctx),
                        action.vectorIcon,
                        action.accentColor,
                        false,
                        false,
                        editMode[0],
                        idx > 0,
                        idx + 1 < active.size(),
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
                        null,
                        editMode[0] ? () -> {
                            if (MenuHubConfig.moveChatItem(hubHolder[0], visibleIds, action.id, -1)) {
                                MenuHubConfig.save(hubHolder[0]);
                                ChatMenuHubHooks.syncLiveChatMenu(ctx);
                                rerender.run();
                            }
                        } : null,
                        editMode[0] ? () -> {
                            if (MenuHubConfig.moveChatItem(hubHolder[0], visibleIds, action.id, 1)) {
                                MenuHubConfig.save(hubHolder[0]);
                                ChatMenuHubHooks.syncLiveChatMenu(ctx);
                                rerender.run();
                            }
                        } : null,
                        editMode[0] ? () -> {
                            if (MenuHubConfig.moveChatItem(hubHolder[0], visibleIds, action.id, Integer.MIN_VALUE)) {
                                MenuHubConfig.save(hubHolder[0]);
                                ChatMenuHubHooks.syncLiveChatMenu(ctx);
                                rerender.run();
                            }
                        } : null,
                        editMode[0] ? () -> {
                            if (MenuHubConfig.moveChatItem(hubHolder[0], visibleIds, action.id, Integer.MAX_VALUE)) {
                                MenuHubConfig.save(hubHolder[0]);
                                ChatMenuHubHooks.syncLiveChatMenu(ctx);
                                rerender.run();
                            }
                        } : null,
                        () -> action.executor.accept(ctx)));
            }
            MenuHubSheetUi.addActionGrid(activity, sheet, p, mediumTf, rtl, card, gridItems, editMode[0]);
            sheet.content.addView(card,
                    hasContentAbove ? UiSheetComponents.topMarginLp(activity, 12) : UiSheetComponents.matchWrap());
            hasContentAbove = true;
        } else if (!editMode[0]) {
            MenuHubSheetUi.addEmptyVisibleCard(activity, sheet, p, rtl, hasContentAbove);
            hasContentAbove = true;
        }

        if (!hidden.isEmpty()) {
            List<MenuHubSheetUi.DrawerSection> drawers = new ArrayList<>(1);
            drawers.add(new MenuHubSheetUi.DrawerSection(
                    "hidden_televip",
                    Translator.get(Keys.MenuHubDrawerHiddenTeleVip),
                    true,
                    0,
                    0,
                    hidden.size(),
                    body -> {
                        List<MenuHubSheetUi.GridActionItem> hiddenGrid = new ArrayList<>(hidden.size());
                        for (ChatMenuHubHooks.ChatMenuAction action : hidden) {
                            hiddenGrid.add(new MenuHubSheetUi.GridActionItem(
                                    action.resolveLabel(ctx),
                                    action.resolveBadge(ctx),
                                    action.vectorIcon,
                                    action.accentColor,
                                    false,
                                    false,
                                    true,
                                    false,
                                    false,
                                    null, null, null,
                                    editMode[0] ? () -> {
                                        MenuHubConfig.setChatHidden(hubHolder[0], action.id, false);
                                        MenuHubConfig.save(hubHolder[0]);
                                        ChatMenuHubHooks.syncLiveChatMenu(ctx);
                                        rerender.run();
                                    } : null,
                                    null, null, null, null,
                                    () -> action.executor.accept(ctx)));
                        }
                        MenuHubSheetUi.addActionGrid(
                                activity, sheet, p, mediumTf, rtl, body, hiddenGrid, editMode[0]);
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

    private static String resolveSubtitle(long dialogId) {
        if (dialogId == 0L) return null;
        try {
            String title = LocalDialogCatalog.resolvePeerTitle(dialogId);
            if (!TextUtils.isEmpty(title)) return title;
        } catch (Throwable ignored) {}
        return null;
    }
}
