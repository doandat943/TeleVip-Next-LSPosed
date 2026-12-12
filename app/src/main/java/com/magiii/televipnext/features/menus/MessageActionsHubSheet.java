package com.magiii.televipnext.features.menus;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.ai.actions.AiAction;
import com.magiii.televipnext.features.ai.actions.AiActionRegistry;
import com.magiii.televipnext.features.ai.hooks.AiMessageMenuHooks;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.messages.LocalHiddenMessagesStore;
import com.magiii.televipnext.features.messages.MessageMenuConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.settings.ui.FilterKeywordChips.WrapChipGroup;
import com.magiii.televipnext.settings.ui.UiBottomSheet;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiDialog;
import com.magiii.televipnext.settings.ui.UiSheetComponents;
import com.magiii.televipnext.virtuals.actionbar.Theme;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Interactive quick-action and in-place customization bottom sheet opened when tapping
 * "TeleVip Next" inside Telegram's message context menu, including bottom collapsible categorized
 * drawers for hidden native Telegram options, hidden TeleVip actions, and locally hidden messages.
 */
public final class MessageActionsHubSheet {

    private MessageActionsHubSheet() {}

    public static void show(Activity activity, MessageMenuHubHooks.MessageMenuContext ctx) {
        if (activity == null || activity.isFinishing() || ctx == null) return;
        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            String subtitle = buildPreviewSubtitle(ctx);
            final MenuHubConfig.State[] hubHolder = { MenuHubConfig.load() };
            final MessageMenuConfig.State[] msgHolder = { MessageMenuConfig.load() };
            final boolean[] editMode = { false };
            final Set<String> expandedDrawers = new LinkedHashSet<>();

            Map<Integer, String> liveNativeLabels = new LinkedHashMap<>();
            for (MessageMenuConfig.CapturedNativeOption opt : ctx.visibleNativeOptions) {
                recordNativeLabel(liveNativeLabels, opt);
            }
            for (MessageMenuConfig.CapturedNativeOption opt : ctx.hiddenNativeOptions) {
                recordNativeLabel(liveNativeLabels, opt);
            }

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.MenuHubMessageActions),
                    subtitle,
                    0.84f, 640);

            renderMessageHub(
                    activity, sheet, p, mediumTf, rtl, subtitle,
                    ctx, hubHolder, msgHolder, editMode, expandedDrawers, liveNativeLabels, false);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void recordNativeLabel(
            Map<Integer, String> map, MessageMenuConfig.CapturedNativeOption opt) {
        if (opt == null || TextUtils.isEmpty(opt.label)) return;
        int canonical = MessageMenuConfig.canonicalNativeOptionId(opt.optionId);
        map.putIfAbsent(canonical, opt.label);
    }

    private static void renderMessageHub(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String normalSubtitle,
            MessageMenuHubHooks.MessageMenuContext ctx,
            MenuHubConfig.State[] hubHolder,
            MessageMenuConfig.State[] msgHolder,
            boolean[] editMode,
            Set<String> expandedDrawers,
            Map<Integer, String> liveNativeLabels,
            boolean isReRender) {
        int savedScrollY = isReRender ? sheet.getActiveScrollY() : 0;
        sheet.content.removeAllViews();

        final Runnable rerender = () -> renderMessageHub(
                activity, sheet, p, mediumTf, rtl, normalSubtitle,
                ctx, hubHolder, msgHolder, editMode, expandedDrawers, liveNativeLabels, true);

        MenuHubSheetUi.configureEditHeader(
                sheet, p,
                Translator.get(Keys.MenuHubMessageActions),
                normalSubtitle,
                editMode[0],
                () -> {
                    editMode[0] = !editMode[0];
                    rerender.run();
                });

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

        boolean hasContentAbove = false;

        if (editMode[0]) {
            MenuHubSheetUi.addCustomizeControlCard(
                    activity, sheet, p, mediumTf, rtl,
                    () -> hubHolder[0].messageMenuMode,
                    idx -> {
                        hubHolder[0].messageMenuMode = idx;
                        MenuHubConfig.save(hubHolder[0]);
                    },
                    MenuHubConfig.countMessageCustomizations(hubHolder[0], msgHolder[0]) > 0,
                    () -> {
                        MenuHubConfig.resetMessageCustomizations(hubHolder[0], msgHolder[0]);
                        MenuHubConfig.save(hubHolder[0]);
                        MessageMenuConfig.save(msgHolder[0]);
                        rerender.run();
                    });
            hasContentAbove = true;

            List<MessageMenuHubHooks.MessageMenuAction> allMsg = MessageMenuHubHooks.getRegisteredActions();
            List<MessageMenuHubHooks.MessageMenuAction> activeEdit = new ArrayList<>();
            List<MessageMenuHubHooks.MessageMenuAction> hiddenEdit = new ArrayList<>();
            for (MessageMenuHubHooks.MessageMenuAction action : allMsg) {
                if (MenuHubConfig.isMessageHidden(hubHolder[0], action.id)) {
                    hiddenEdit.add(action);
                } else {
                    activeEdit.add(action);
                }
            }

            hasContentAbove = appendActionGroupCards(
                    activity, sheet, p, mediumTf, rtl, ctx, hubHolder,
                    groups, groupTitleKeys, groupIcons, groupColors,
                    activeEdit, true, hasContentAbove, rerender);

            List<MenuHubSheetUi.DrawerSection> editDrawers = new ArrayList<>();
            if (!hiddenEdit.isEmpty()) {
                editDrawers.add(new MenuHubSheetUi.DrawerSection(
                        "hidden_televip",
                        Translator.get(Keys.MenuHubDrawerHiddenTeleVip),
                        Color.rgb(100, 116, 139),
                        UiDesign.ICON_UI,
                        hiddenEdit.size(),
                        body -> {
                            List<MenuHubSheetUi.DrawerChip> chips = new ArrayList<>(hiddenEdit.size());
                            for (MessageMenuHubHooks.MessageMenuAction action : hiddenEdit) {
                                chips.add(new MenuHubSheetUi.DrawerChip(
                                        "+ " + Translator.get(action.titleKey),
                                        true,
                                        () -> {
                                            MenuHubConfig.setMessageHidden(hubHolder[0], action.id, false);
                                            MenuHubConfig.save(hubHolder[0]);
                                            sheet.showToast(Translator.get(Keys.MenuHubRestoredToast));
                                            rerender.run();
                                        }));
                            }
                            MenuHubSheetUi.populateChipDrawerBody(
                                    activity, p, mediumTf, rtl, body, null, chips);
                        }));
            }

            List<Integer> hiddenNativeOrdered = collectOrderedHiddenNativeIds(msgHolder[0].hiddenNativeOptionIds);
            if (!hiddenNativeOrdered.isEmpty()) {
                editDrawers.add(new MenuHubSheetUi.DrawerSection(
                        "hidden_native",
                        Translator.get(Keys.MenuHubDrawerHiddenNative),
                        Color.rgb(245, 158, 11),
                        UiDesign.ICON_TELEGRAM,
                        hiddenNativeOrdered.size(),
                        body -> {
                            List<MenuHubSheetUi.DrawerChip> chips = new ArrayList<>(hiddenNativeOrdered.size());
                            for (Integer optId : hiddenNativeOrdered) {
                                String label = resolveBestNativeLabel(
                                        activity, optId,
                                        MessageMenuConfig.CUSTOMIZABLE_NATIVE_OPTIONS.get(optId),
                                        liveNativeLabels);
                                chips.add(new MenuHubSheetUi.DrawerChip(
                                        "+ " + label,
                                        true,
                                        () -> {
                                            msgHolder[0].hiddenNativeOptionIds.remove(optId);
                                            MessageMenuConfig.save(msgHolder[0]);
                                            sheet.showToast(Translator.get(Keys.MenuHubNativeRestoredToast));
                                            rerender.run();
                                        }));
                            }
                            MenuHubSheetUi.populateChipDrawerBody(
                                    activity, p, mediumTf, rtl, body, null, chips);
                        }));
            }

            List<Map.Entry<Integer, String>> visibleNativeCandidates = new ArrayList<>();
            for (Map.Entry<Integer, String> entry : MessageMenuConfig.CUSTOMIZABLE_NATIVE_OPTIONS.entrySet()) {
                if (!msgHolder[0].hiddenNativeOptionIds.contains(entry.getKey())) {
                    visibleNativeCandidates.add(entry);
                }
            }
            if (!visibleNativeCandidates.isEmpty()) {
                editDrawers.add(new MenuHubSheetUi.DrawerSection(
                        "native_menu",
                        Translator.get(Keys.MenuHubDrawerNativeMenu),
                        Color.rgb(59, 130, 246),
                        UiDesign.ICON_MESSAGES,
                        visibleNativeCandidates.size(),
                        body -> {
                            List<MenuHubSheetUi.DrawerChip> chips = new ArrayList<>(visibleNativeCandidates.size());
                            for (Map.Entry<Integer, String> entry : visibleNativeCandidates) {
                                int optId = entry.getKey();
                                String label = resolveBestNativeLabel(
                                        activity, optId, entry.getValue(), liveNativeLabels);
                                chips.add(new MenuHubSheetUi.DrawerChip(
                                        label,
                                        false,
                                        () -> {
                                            msgHolder[0].hiddenNativeOptionIds.add(optId);
                                            MessageMenuConfig.save(msgHolder[0]);
                                            sheet.showToast(Translator.get(Keys.MenuHubNativeHiddenToast));
                                            rerender.run();
                                        }));
                            }
                            MenuHubSheetUi.populateChipDrawerBody(
                                    activity, p, mediumTf, rtl, body,
                                    Translator.get(Keys.MsgMenuHideNativeHint), chips);
                        }));
            }

            MenuHubSheetUi.addExpandableDrawersCard(
                    activity, sheet, p, mediumTf, rtl, editDrawers, expandedDrawers, hasContentAbove);
        } else {
            if (AiMessageMenuHooks.isAiMessageAvailable(ctx.rawMsgObj, ctx.account, ctx.dialogId)
                    && !MenuHubConfig.isMessageHidden(hubHolder[0], MenuHubConfig.MSG_AI_ACTIONS)) {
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
                        TextView chip = MenuHubSheetUi.buildChip(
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
                    TextView moreChip = MenuHubSheetUi.buildChip(
                            activity, p, mediumTf, "\u2026", chipRadius, false);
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
                    hasContentAbove = true;
                }
            }

            List<MessageMenuHubHooks.MessageMenuAction> available =
                    MessageMenuHubHooks.resolveAvailableActionsForContext(ctx);
            List<MessageMenuHubHooks.MessageMenuAction> active = new ArrayList<>();
            List<MessageMenuHubHooks.MessageMenuAction> hidden = new ArrayList<>();
            for (MessageMenuHubHooks.MessageMenuAction action : available) {
                if (MenuHubConfig.isMessageHidden(hubHolder[0], action.id)) {
                    hidden.add(action);
                } else {
                    active.add(action);
                }
            }

            boolean beforeActive = hasContentAbove;
            hasContentAbove = appendActionGroupCards(
                    activity, sheet, p, mediumTf, rtl, ctx, hubHolder,
                    groups, groupTitleKeys, groupIcons, groupColors,
                    active, false, beforeActive, rerender);

            if (active.isEmpty() && !beforeActive) {
                MenuHubSheetUi.addEmptyVisibleCard(activity, sheet, p, rtl, false);
                hasContentAbove = true;
            }

            List<MenuHubSheetUi.DrawerSection> drawers = new ArrayList<>();
            if (!ctx.hiddenNativeOptions.isEmpty()) {
                drawers.add(new MenuHubSheetUi.DrawerSection(
                        "hidden_native",
                        Translator.get(Keys.MenuHubDrawerHiddenNative),
                        Color.rgb(245, 158, 11),
                        UiDesign.ICON_TELEGRAM,
                        ctx.hiddenNativeOptions.size(),
                        body -> {
                            List<MenuHubSheetUi.DrawerChip> chips =
                                    new ArrayList<>(ctx.hiddenNativeOptions.size());
                            for (MessageMenuConfig.CapturedNativeOption opt : ctx.hiddenNativeOptions) {
                                String label = !TextUtils.isEmpty(opt.label)
                                        ? opt.label
                                        : resolveBestNativeLabel(
                                                activity, opt.optionId,
                                                MessageMenuConfig.CUSTOMIZABLE_NATIVE_OPTIONS.get(
                                                        MessageMenuConfig.canonicalNativeOptionId(opt.optionId)),
                                                liveNativeLabels);
                                chips.add(new MenuHubSheetUi.DrawerChip(
                                        label,
                                        false,
                                        () -> {
                                            sheet.dismiss();
                                            MessageMenuHubHooks.executeNativeOption(ctx, opt.optionId);
                                        }));
                            }
                            MenuHubSheetUi.populateChipDrawerBody(
                                    activity, p, mediumTf, rtl, body, null, chips);
                        }));
            }

            if (!hidden.isEmpty()) {
                drawers.add(new MenuHubSheetUi.DrawerSection(
                        "hidden_televip",
                        Translator.get(Keys.MenuHubDrawerHiddenTeleVip),
                        Color.rgb(100, 116, 139),
                        UiDesign.ICON_UI,
                        hidden.size(),
                        body -> {
                            List<MenuHubSheetUi.GridActionItem> hiddenGrid = new ArrayList<>(hidden.size());
                            for (MessageMenuHubHooks.MessageMenuAction action : hidden) {
                                hiddenGrid.add(new MenuHubSheetUi.GridActionItem(
                                        action.resolveLabel(ctx),
                                        null,
                                        action.vectorIcon,
                                        action.accentColor,
                                        action.danger,
                                        null, null, null,
                                        () -> action.executor.accept(ctx)));
                            }
                            MenuHubSheetUi.addActionGrid(
                                    activity, sheet, p, mediumTf, rtl, body, hiddenGrid, false);
                        }));
            }

            int hiddenMsgCount = LocalHiddenMessagesStore.count();
            if (hiddenMsgCount > 0) {
                drawers.add(new MenuHubSheetUi.DrawerSection(
                        "hidden_messages",
                        Translator.get(Keys.MenuHubDrawerHiddenMessages),
                        Color.rgb(99, 102, 241),
                        UiDesign.ICON_VAULT,
                        hiddenMsgCount,
                        body -> {
                            String restoreTitle = Translator.get(
                                    Keys.MsgMenuRestoreHiddenBtn, String.valueOf(hiddenMsgCount));
                            UiSheetComponents.addActionRow(
                                    activity, p, mediumTf, rtl, body,
                                    restoreTitle, p.tokens.accentText, false,
                                    () -> new UiDialog.Builder(activity)
                                            .setTitle(restoreTitle)
                                            .setMessage(Translator.get(Keys.MsgMenuHideForMeDesc))
                                            .setPositiveButton(Translator.get(Keys.Done), () -> {
                                                LocalHiddenMessagesStore.clearAll();
                                                MessageFilterHooks.refreshVisibleViews();
                                                rerender.run();
                                            })
                                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                                            .show());
                        }));
            }

            MenuHubSheetUi.addExpandableDrawersCard(
                    activity, sheet, p, mediumTf, rtl, drawers, expandedDrawers, hasContentAbove);
            MenuHubSheetUi.addPinHintFooter(activity, sheet, p);
        }

        if (isReRender) {
            sheet.setActiveScrollY(savedScrollY);
        }
    }

    private static boolean appendActionGroupCards(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            MessageMenuHubHooks.MessageMenuContext ctx,
            MenuHubConfig.State[] hubHolder,
            String[] groups,
            String[] groupTitleKeys,
            int[] groupIcons,
            int[] groupColors,
            List<MessageMenuHubHooks.MessageMenuAction> sourceActions,
            boolean editMode,
            boolean hasContentAbove,
            Runnable rerender) {
        boolean any = hasContentAbove;
        for (int g = 0; g < groups.length; g++) {
            List<MessageMenuHubHooks.MessageMenuAction> inGroup = filterByGroup(sourceActions, groups[g]);
            if (inGroup.isEmpty()) continue;

            LinearLayout card = MenuHubSheetUi.createGroupCard(
                    activity, p, mediumTf,
                    Translator.get(groupTitleKeys[g]),
                    groupColors[g],
                    groupIcons[g]);
            List<MenuHubSheetUi.GridActionItem> gridItems = new ArrayList<>(inGroup.size());
            for (MessageMenuHubHooks.MessageMenuAction action : inGroup) {
                String label = editMode ? Translator.get(action.titleKey) : action.resolveLabel(ctx);
                gridItems.add(new MenuHubSheetUi.GridActionItem(
                        label,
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
                        editMode ? () -> {
                            MenuHubConfig.setMessageHidden(hubHolder[0], action.id, true);
                            MenuHubConfig.save(hubHolder[0]);
                            rerender.run();
                        } : null,
                        () -> action.executor.accept(ctx)));
            }
            MenuHubSheetUi.addActionGrid(activity, sheet, p, mediumTf, rtl, card, gridItems, editMode);
            sheet.content.addView(card,
                    any ? UiSheetComponents.topMarginLp(activity, 12) : UiSheetComponents.matchWrap());
            any = true;
        }
        return any;
    }

    private static List<Integer> collectOrderedHiddenNativeIds(Set<Integer> hiddenIds) {
        List<Integer> out = new ArrayList<>();
        if (hiddenIds == null || hiddenIds.isEmpty()) return out;
        for (Integer id : MessageMenuConfig.CUSTOMIZABLE_NATIVE_OPTIONS.keySet()) {
            if (hiddenIds.contains(id)) {
                out.add(id);
            }
        }
        for (Integer id : hiddenIds) {
            if (id != null && !out.contains(id)) {
                out.add(id);
            }
        }
        return out;
    }

    private static String resolveBestNativeLabel(
            Activity activity, int optId, String fallback, Map<Integer, String> liveNativeLabels) {
        if (liveNativeLabels != null) {
            String live = liveNativeLabels.get(MessageMenuConfig.canonicalNativeOptionId(optId));
            if (!TextUtils.isEmpty(live)) {
                return live;
            }
        }
        return MenuHubSheetUi.resolveNativeOptionLabel(activity, optId, fallback);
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
