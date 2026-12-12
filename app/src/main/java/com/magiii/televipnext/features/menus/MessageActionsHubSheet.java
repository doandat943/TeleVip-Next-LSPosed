package com.magiii.televipnext.features.menus;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.ai.actions.AiAction;
import com.magiii.televipnext.features.ai.actions.AiActionRegistry;
import com.magiii.televipnext.features.ai.hooks.AiMessageMenuHooks;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.settings.ui.FilterKeywordChips.WrapChipGroup;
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
            if (AiMessageMenuHooks.isAiMessageAvailable(ctx.rawMsgObj, ctx.account, ctx.dialogId)) {
                List<AiAction> quickAi = AiMessageMenuHooks.getQuickActionsForMessage(
                        ctx.rawMsgObj, ctx.text, 4);
                if (!quickAi.isEmpty()) {
                    LinearLayout aiCard = MenuHubSheetUi.createGroupCard(
                            activity, p, mediumTf,
                            Translator.get(Keys.AiMessageMenuTitle),
                            Color.rgb(168, 85, 247),
                            UiDesign.ICON_SPARKLES);
                    WrapChipGroup chipGroup = new WrapChipGroup(activity, 8f, 8f, rtl);
                    float chipRadius = UiSheetComponents.dp(activity, 14);
                    for (AiAction aiAction : quickAi) {
                        TextView chip = buildAiQuickChip(
                                activity, p, mediumTf,
                                AiActionRegistry.getDisplayTitle(aiAction),
                                chipRadius, true);
                        chip.setOnClickListener(v -> {
                            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                            sheet.dismiss();
                            AiMessageMenuHooks.runDirectActionForMessage(
                                    activity, ctx.chatFrag, ctx.rawMsgObj, ctx.account, ctx.dialogId, aiAction);
                        });
                        chipGroup.addView(chip);
                    }
                    TextView moreChip = buildAiQuickChip(activity, p, mediumTf, "\u2026", chipRadius, false);
                    moreChip.setContentDescription(Translator.get(Keys.AiMessageMenuTitle));
                    moreChip.setOnClickListener(v -> {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        sheet.dismiss();
                        AiMessageMenuHooks.openAiActionsForMessage(
                                ctx.chatFrag, ctx.rawMsgObj, ctx.account, ctx.dialogId);
                    });
                    chipGroup.addView(moreChip);

                    LinearLayout.LayoutParams cLp = UiSheetComponents.matchWrap();
                    cLp.setMargins(
                            UiSheetComponents.dp(activity, 14),
                            UiSheetComponents.dp(activity, 4),
                            UiSheetComponents.dp(activity, 14),
                            UiSheetComponents.dp(activity, 14));
                    aiCard.addView(chipGroup, cLp);
                    sheet.content.addView(aiCard, UiSheetComponents.matchWrap());
                    firstCard = false;
                }
            }

            for (int g = 0; g < groups.length; g++) {
                List<MessageMenuHubHooks.MessageMenuAction> inGroup = filterByGroup(hubActions, groups[g]);
                if (inGroup.isEmpty()) continue;

                LinearLayout card = MenuHubSheetUi.createGroupCard(
                        activity, p, mediumTf,
                        Translator.get(groupTitleKeys[g]),
                        groupColors[g],
                        groupIcons[g]);
                List<MenuHubSheetUi.GridActionItem> gridItems = new ArrayList<>(inGroup.size());
                for (MessageMenuHubHooks.MessageMenuAction action : inGroup) {
                    gridItems.add(new MenuHubSheetUi.GridActionItem(
                            action.resolveLabel(ctx),
                            null,
                            action.vectorIcon,
                            action.accentColor,
                            action.danger,
                            () -> MenuHubConfig.isMessagePinned(hubHolder[0], action.id),
                            () -> {
                                boolean nowPinned = MenuHubConfig.toggleMessagePin(hubHolder[0], action.id);
                                MenuHubConfig.save(hubHolder[0]);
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

    private static TextView buildAiQuickChip(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            String label,
            float radiusPx,
            boolean accentTint) {
        TextView chip = new TextView(activity);
        chip.setText(label);
        chip.setTextColor(accentTint ? p.tokens.accentText : p.textSecondary);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        chip.setTypeface(mediumTf);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setPadding(
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 7),
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 7));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(radiusPx);
        bg.setColor(accentTint ? p.accentSoft : p.nativeChipBg);
        if (!accentTint) {
            bg.setStroke(Math.max(1, UiSheetComponents.dp(activity, 1f)), p.nativeChipBorder);
        }
        chip.setBackground(bg);
        chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radiusPx));
        UiDesign.attachPressScale(chip);
        return chip;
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
