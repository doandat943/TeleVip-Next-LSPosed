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

import java.util.ArrayList;
import java.util.List;

/**
 * Grouped quick-action bottom sheet opened when tapping "TeleVip Actions" inside Telegram's
 * message context menu.
 */
public final class MessageActionsHubSheet {

    private MessageActionsHubSheet() {}

    public static void show(
            Activity activity,
            MessageMenuHubHooks.MessageMenuContext ctx,
            List<MessageMenuHubHooks.MessageMenuAction> hubActions) {
        if (activity == null || activity.isFinishing() || ctx == null) return;
        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            String subtitle = buildPreviewSubtitle(ctx);
            final MenuHubConfig.State[] hubHolder = { MenuHubConfig.load() };

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.MenuHubMessageActions),
                    subtitle,
                    0.82f, 600);

            String[] groups = {
                    MenuHubConfig.GROUP_MSG_SAVE_FORWARD,
                    MenuHubConfig.GROUP_MSG_AI_FILTER,
                    MenuHubConfig.GROUP_MSG_INSPECT
            };
            String[] groupTitleKeys = {
                    Keys.MenuHubGroupSaveForward,
                    Keys.MenuHubGroupAiFilter,
                    Keys.MenuHubGroupInspect
            };
            int[] groupIcons = {
                    UiDesign.ICON_MESSAGES,
                    UiDesign.ICON_SPARKLES,
                    UiDesign.ICON_VAULT
            };
            int[] groupColors = {
                    Color.rgb(59, 130, 246),
                    Color.rgb(168, 85, 247),
                    Color.rgb(20, 184, 166)
            };

            boolean firstCard = true;
            for (int g = 0; g < groups.length; g++) {
                List<MessageMenuHubHooks.MessageMenuAction> inGroup = filterByGroup(hubActions, groups[g]);
                if (inGroup.isEmpty()) continue;

                LinearLayout card = MenuHubSheetUi.createGroupCard(
                        activity, p, mediumTf,
                        Translator.get(groupTitleKeys[g]),
                        groupColors[g],
                        groupIcons[g]);
                for (MessageMenuHubHooks.MessageMenuAction action : inGroup) {
                    String label = action.resolveLabel(ctx);
                    MenuHubSheetUi.addHubActionRow(
                            activity, sheet, p, mediumTf, rtl, card,
                            label, null,
                            action.vectorIcon, action.accentColor, action.danger,
                            () -> MenuHubConfig.isMessagePinned(hubHolder[0], action.id),
                            () -> {
                                boolean nowPinned = MenuHubConfig.toggleMessagePin(hubHolder[0], action.id);
                                MenuHubConfig.save(hubHolder[0]);
                                return nowPinned;
                            },
                            () -> action.executor.accept(ctx));
                }
                sheet.content.addView(card,
                        firstCard ? UiSheetComponents.matchWrap() : UiSheetComponents.topMarginLp(activity, 12));
                firstCard = false;
            }

            MenuHubSheetUi.addCustomizeFooter(activity, sheet, p, mediumTf);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static List<MessageMenuHubHooks.MessageMenuAction> filterByGroup(
            List<MessageMenuHubHooks.MessageMenuAction> all, String group) {
        List<MessageMenuHubHooks.MessageMenuAction> out = new ArrayList<>();
        if (all == null) return out;
        for (MessageMenuHubHooks.MessageMenuAction action : all) {
            if (action != null && group.equals(action.group)) {
                out.add(action);
            }
        }
        return out;
    }

    private static String buildPreviewSubtitle(MessageMenuHubHooks.MessageMenuContext ctx) {
        if (!TextUtils.isEmpty(ctx.text)) {
            String single = ctx.text.replace('\n', ' ').trim();
            if (single.length() > 48) {
                return single.substring(0, 48) + "\u2026";
            }
            if (!single.isEmpty()) return single;
        }
        return ctx.msgId > 0 ? ("#" + ctx.msgId) : null;
    }
}
