package com.magiii.televipnext.features.menus;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.widget.LinearLayout;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.magiii.televipnext.core.utils.AndroidHelpers;
/**
 * Interactive quick-action and in-place customization bottom sheet opened from
 * {@code ChatActivity}'s {@code ⋮} overflow menu, with enabled and disabled items grouped inside
 * the same {@code TeleVip Next Items} section card.
 */
public final class ChatToolsHubSheet {

    private ChatToolsHubSheet() {}

    public static void show(Activity activity, ChatMenuHubHooks.ChatMenuContext ctx) {
        if (activity == null || activity.isFinishing() || ctx == null) return;
        List<ChatMenuHubHooks.ChatMenuAction> available = ChatMenuHubHooks.resolveAvailableActionsForContext(ctx);
        if (available.isEmpty()) return;

        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            String chatTitle = resolveSubtitle(ctx.dialogId);
            if (TextUtils.isEmpty(chatTitle)) {
                chatTitle = Translator.get(Keys.MenuHubTabChat);
            }
            final MenuHubConfig.State[] hubHolder = { MenuHubConfig.load() };
            final boolean[] editMode = { false };
            final Map<String, Boolean> expandState = new LinkedHashMap<>();

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    PopupMenuStyler.HUB_BRAND_TITLE,
                    chatTitle,
                    0.82f, 600);

            renderChatHub(
                    activity, sheet, p, mediumTf, rtl, chatTitle,
                    ctx, hubHolder, editMode, expandState, false);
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
            Map<String, Boolean> expandState,
            boolean isReRender) {
        int savedScrollY = isReRender ? sheet.getActiveScrollY() : 0;
        sheet.content.removeAllViews();

        final Runnable rerender = () -> renderChatHub(
                activity, sheet, p, mediumTf, rtl, normalSubtitle,
                ctx, hubHolder, editMode, expandState, true);

        MenuHubSheetUi.configureEditHeader(
                sheet, p,
                normalSubtitle,
                editMode[0],
                () -> {
                    editMode[0] = !editMode[0];
                    rerender.run();
                });

        boolean hasContentAbove = false;
        final Runnable[] syncReset = new Runnable[1];
        if (editMode[0]) {
            syncReset[0] = MenuHubSheetUi.addCustomizeControlCard(
                    activity, sheet, p, mediumTf, rtl,
                    () -> hubHolder[0].chatMenuMode,
                    idx -> {
                        hubHolder[0].chatMenuMode = idx;
                        MenuHubConfig.save(hubHolder[0]);
                        ChatMenuHubHooks.syncLiveChatMenu(ctx);
                    },
                    () -> MenuHubConfig.countChatCustomizations(hubHolder[0]) > 0,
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

        String countLabel = hidden.isEmpty()
                ? String.valueOf(active.size())
                : (active.size() + "/" + available.size());
        LinearLayout card = MenuHubSheetUi.createBrandGroupCard(
                activity, p, mediumTf, rtl,
                Translator.get(Keys.MenuHubSectionTeleVip),
                true, 0, 0, countLabel, null);

        if (!active.isEmpty()) {
            List<MenuHubSheetUi.HubActionItem> actionItems = new ArrayList<>(active.size());
            for (int i = 0; i < active.size(); i++) {
                final ChatMenuHubHooks.ChatMenuAction action = active.get(i);
                actionItems.add(MenuHubSheetUi.HubActionItem.builder(action.resolveLabel(ctx), action.accentColor)
                        .danger(action.danger)
                        .badge(action.resolveBadge(ctx))
                        .icons(action.resolveIconNames(ctx), action.vectorIcon)
                        .pinning(
                                () -> MenuHubConfig.isChatPinned(hubHolder[0], action.id),
                                () -> {
                                    boolean nowPinned = MenuHubConfig.toggleChatPin(hubHolder[0], action.id);
                                    MenuHubConfig.save(hubHolder[0]);
                                    ChatMenuHubHooks.syncLiveChatMenu(ctx);
                                    if (syncReset[0] != null) syncReset[0].run();
                                    return nowPinned;
                                })
                        .onHide(editMode[0] ? () -> {
                            MenuHubConfig.setChatHidden(hubHolder[0], action.id, true);
                            MenuHubConfig.save(hubHolder[0]);
                            ChatMenuHubHooks.syncLiveChatMenu(ctx);
                            rerender.run();
                        } : null)
                        .reorder(
                                i > 0,
                                i + 1 < active.size(),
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
                                } : null)
                        .onClick(() -> action.executor.accept(ctx))
                        .build());
            }
            MenuHubSheetUi.addActionList(activity, sheet, p, mediumTf, rtl, card, actionItems, editMode[0], false);
        } else {
            MenuHubSheetUi.addInlineCardHint(activity, card, p, rtl, Translator.get(Keys.MenuHubAllHiddenHint));
        }

        if (!hidden.isEmpty()) {
            List<MenuHubSheetUi.HubActionItem> hiddenItems = new ArrayList<>(hidden.size());
            for (ChatMenuHubHooks.ChatMenuAction action : hidden) {
                hiddenItems.add(MenuHubSheetUi.HubActionItem.builder(action.resolveLabel(ctx), action.accentColor)
                        .danger(action.danger)
                        .badge(action.resolveBadge(ctx))
                        .icons(action.resolveIconNames(ctx), action.vectorIcon)
                        .onRestore(editMode[0] ? () -> {
                            MenuHubConfig.setChatHidden(hubHolder[0], action.id, false);
                            MenuHubConfig.save(hubHolder[0]);
                            ChatMenuHubHooks.syncLiveChatMenu(ctx);
                            rerender.run();
                        } : null)
                        .onClick(() -> action.executor.accept(ctx))
                        .build());
            }
            MenuHubSheetUi.addInlineDisabledSection(
                    activity, sheet, p, mediumTf, rtl, card,
                    "chat_" + (editMode[0] ? "edit" : "normal"),
                    hiddenItems, editMode[0], editMode[0], expandState);
        }

        sheet.content.addView(card,
                hasContentAbove ? UiSheetComponents.topMarginLp(activity, 10) : UiSheetComponents.matchWrap());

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
