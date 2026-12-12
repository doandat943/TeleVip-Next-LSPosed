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
import java.util.List;

/**
 * Grouped quick-action bottom sheet opened when tapping "TeleVip Tools" inside {@code ChatActivity}'s
 * {@code ⋮} overflow menu.
 */
public final class ChatToolsHubSheet {

    private ChatToolsHubSheet() {}

    public static void show(
            Activity activity,
            ChatMenuHubHooks.ChatMenuContext ctx,
            List<ChatMenuHubHooks.ChatMenuAction> hubActions) {
        if (activity == null || activity.isFinishing() || ctx == null) return;
        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            String chatTitle = resolveSubtitle(ctx.dialogId);
            final MenuHubConfig.State[] hubHolder = { MenuHubConfig.load() };

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.MenuHubChatTools),
                    chatTitle,
                    0.82f, 600);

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

            boolean firstCard = true;
            for (int g = 0; g < groups.length; g++) {
                List<ChatMenuHubHooks.ChatMenuAction> inGroup = filterByGroup(hubActions, groups[g]);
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
                                ChatMenuHubHooks.onInlinePinToggled(ctx, action, nowPinned);
                                return nowPinned;
                            },
                            () -> action.executor.accept(ctx)));
                }
                MenuHubSheetUi.addActionGrid(activity, sheet, p, mediumTf, rtl, card, gridItems);
                sheet.content.addView(card,
                        firstCard ? UiSheetComponents.matchWrap() : UiSheetComponents.topMarginLp(activity, 12));
                firstCard = false;
            }

            MenuHubSheetUi.addPinHintFooter(activity, sheet, p, rtl);
            MenuHubSheetUi.addCustomizeFooter(activity, sheet, p, mediumTf);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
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
