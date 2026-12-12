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
import java.util.List;
import java.util.Map;

/**
 * Interactive quick-action and in-place customization bottom sheet opened when tapping
 * "TeleVip Next" inside Telegram's message context menu. Groups enabled and disabled items inside
 * their respective {@code TeleVip Next Items} and {@code Telegram Items} section cards with clear
 * visual separation, brand styling, and position reordering.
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
            if (TextUtils.isEmpty(subtitle)) {
                subtitle = Translator.get(Keys.MenuHubTabMessage);
            }
            final MenuHubConfig.State[] hubHolder = { MenuHubConfig.load() };
            final MessageMenuConfig.State[] msgHolder = { MessageMenuConfig.load() };
            final boolean[] editMode = { false };
            final Map<String, Boolean> expandState = new LinkedHashMap<>();

            Map<Integer, String> liveNativeLabels = new LinkedHashMap<>();
            for (MessageMenuConfig.CapturedNativeOption opt : ctx.visibleNativeOptions) {
                recordNativeLabel(liveNativeLabels, opt);
            }
            for (MessageMenuConfig.CapturedNativeOption opt : ctx.hiddenNativeOptions) {
                recordNativeLabel(liveNativeLabels, opt);
            }

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    PopupMenuStyler.HUB_BRAND_TITLE,
                    subtitle,
                    0.84f, 640);

            renderMessageHub(
                    activity, sheet, p, mediumTf, rtl, subtitle,
                    ctx, hubHolder, msgHolder, editMode, expandState, liveNativeLabels, false);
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
            Map<String, Boolean> expandState,
            Map<Integer, String> liveNativeLabels,
            boolean isReRender) {
        int savedScrollY = isReRender ? sheet.getActiveScrollY() : 0;
        sheet.content.removeAllViews();

        final Runnable rerender = () -> renderMessageHub(
                activity, sheet, p, mediumTf, rtl, normalSubtitle,
                ctx, hubHolder, msgHolder, editMode, expandState, liveNativeLabels, true);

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

            // Card 1: TeleVip Next Items (Enabled top + inline Disabled zone inside the same card)
            List<MessageMenuHubHooks.MessageMenuAction> allMsg =
                    MessageMenuHubHooks.resolveOrderedActions(hubHolder[0]);
            List<MessageMenuHubHooks.MessageMenuAction> activeEdit = new ArrayList<>();
            List<String> visibleMsgIds = new ArrayList<>();
            List<MessageMenuHubHooks.MessageMenuAction> hiddenEdit = new ArrayList<>();
            for (MessageMenuHubHooks.MessageMenuAction action : allMsg) {
                if (MenuHubConfig.isMessageHidden(hubHolder[0], action.id)) {
                    hiddenEdit.add(action);
                } else {
                    activeEdit.add(action);
                    visibleMsgIds.add(action.id);
                }
            }

            if (!allMsg.isEmpty()) {
                String tvCountLabel = hiddenEdit.isEmpty()
                        ? String.valueOf(activeEdit.size())
                        : (activeEdit.size() + "/" + allMsg.size());
                LinearLayout tvCard = MenuHubSheetUi.createBrandGroupCard(
                        activity, p, mediumTf, rtl,
                        Translator.get(Keys.MenuHubSectionTeleVip),
                        true, 0, 0, tvCountLabel, null);
                if (!activeEdit.isEmpty()) {
                    List<MenuHubSheetUi.GridActionItem> tvItems = buildTeleVipGridItems(
                            ctx, hubHolder, activeEdit, visibleMsgIds, true, rerender);
                    MenuHubSheetUi.addActionGrid(
                            activity, sheet, p, mediumTf, rtl, tvCard, tvItems, true, false);
                } else {
                    MenuHubSheetUi.addInlineCardHint(
                            activity, tvCard, p, rtl, Translator.get(Keys.MenuHubAllHiddenHint));
                }

                if (!hiddenEdit.isEmpty()) {
                    List<MenuHubSheetUi.GridActionItem> disabledTvItems =
                            new ArrayList<>(hiddenEdit.size());
                    for (MessageMenuHubHooks.MessageMenuAction action : hiddenEdit) {
                        disabledTvItems.add(new MenuHubSheetUi.GridActionItem(
                                Translator.get(action.titleKey),
                                null,
                                action.vectorIcon,
                                action.accentColor,
                                action.danger,
                                false,
                                true,
                                false,
                                false,
                                null, null, null,
                                () -> {
                                    MenuHubConfig.setMessageHidden(hubHolder[0], action.id, false);
                                    MenuHubConfig.save(hubHolder[0]);
                                    rerender.run();
                                },
                                null, null, null, null, null));
                    }
                    MenuHubSheetUi.addInlineDisabledSection(
                            activity, sheet, p, mediumTf, rtl, tvCard,
                            "msg_tv_edit", disabledTvItems, true, true, expandState);
                }
                sheet.content.addView(tvCard, UiSheetComponents.topMarginLp(activity, 12));
                hasContentAbove = true;
            }

            // Card 2: Telegram Items (Enabled top + inline Disabled zone inside the same card)
            List<Integer> orderedNativeIds =
                    MessageMenuConfig.getOrderedCustomizableNativeIds(msgHolder[0]);
            List<Integer> visibleNativeIds = new ArrayList<>();
            List<Integer> hiddenNativeIds = new ArrayList<>();
            for (Integer optId : orderedNativeIds) {
                if (msgHolder[0].hiddenNativeOptionIds.contains(optId)) {
                    hiddenNativeIds.add(optId);
                } else {
                    visibleNativeIds.add(optId);
                }
            }
            for (Integer extraId : msgHolder[0].hiddenNativeOptionIds) {
                if (extraId != null && !hiddenNativeIds.contains(extraId)) {
                    hiddenNativeIds.add(extraId);
                }
            }

            int totalNative = visibleNativeIds.size() + hiddenNativeIds.size();
            if (totalNative > 0) {
                String tgCountLabel = hiddenNativeIds.isEmpty()
                        ? String.valueOf(visibleNativeIds.size())
                        : (visibleNativeIds.size() + "/" + totalNative);
                LinearLayout tgCard = MenuHubSheetUi.createBrandGroupCard(
                        activity, p, mediumTf, rtl,
                        Translator.get(Keys.MenuHubDrawerNativeMenu),
                        false, MenuHubSheetUi.TELEGRAM_BRAND_BLUE, UiDesign.ICON_TELEGRAM,
                        tgCountLabel,
                        Translator.get(Keys.MsgMenuHideNativeHint));

                if (!visibleNativeIds.isEmpty()) {
                    List<MenuHubSheetUi.GridActionItem> tgItems = new ArrayList<>(visibleNativeIds.size());
                    for (int i = 0; i < visibleNativeIds.size(); i++) {
                        final int optId = visibleNativeIds.get(i);
                        String label = resolveBestNativeLabel(
                                activity, optId,
                                MessageMenuConfig.CUSTOMIZABLE_NATIVE_OPTIONS.get(optId),
                                liveNativeLabels);
                        tgItems.add(new MenuHubSheetUi.GridActionItem(
                                label,
                                null,
                                UiDesign.ICON_TELEGRAM,
                                MenuHubSheetUi.TELEGRAM_BRAND_BLUE,
                                false,
                                true,
                                true,
                                i > 0,
                                i + 1 < visibleNativeIds.size(),
                                null, null,
                                () -> {
                                    msgHolder[0].hiddenNativeOptionIds.add(optId);
                                    MessageMenuConfig.save(msgHolder[0]);
                                    rerender.run();
                                },
                                null,
                                () -> {
                                    if (MessageMenuConfig.moveVisibleNativeOption(
                                            msgHolder[0], visibleNativeIds, optId, -1)) {
                                        MessageMenuConfig.save(msgHolder[0]);
                                        rerender.run();
                                    }
                                },
                                () -> {
                                    if (MessageMenuConfig.moveVisibleNativeOption(
                                            msgHolder[0], visibleNativeIds, optId, 1)) {
                                        MessageMenuConfig.save(msgHolder[0]);
                                        rerender.run();
                                    }
                                },
                                () -> {
                                    if (MessageMenuConfig.moveVisibleNativeOption(
                                            msgHolder[0], visibleNativeIds, optId, Integer.MIN_VALUE)) {
                                        MessageMenuConfig.save(msgHolder[0]);
                                        rerender.run();
                                    }
                                },
                                () -> {
                                    if (MessageMenuConfig.moveVisibleNativeOption(
                                            msgHolder[0], visibleNativeIds, optId, Integer.MAX_VALUE)) {
                                        MessageMenuConfig.save(msgHolder[0]);
                                        rerender.run();
                                    }
                                },
                                null));
                    }
                    MenuHubSheetUi.addActionGrid(
                            activity, sheet, p, mediumTf, rtl, tgCard, tgItems, true, false);
                }

                if (!hiddenNativeIds.isEmpty()) {
                    List<MenuHubSheetUi.GridActionItem> disabledNativeItems =
                            new ArrayList<>(hiddenNativeIds.size());
                    for (Integer optId : hiddenNativeIds) {
                        String label = resolveBestNativeLabel(
                                activity, optId,
                                MessageMenuConfig.CUSTOMIZABLE_NATIVE_OPTIONS.get(optId),
                                liveNativeLabels);
                        disabledNativeItems.add(new MenuHubSheetUi.GridActionItem(
                                label,
                                null,
                                UiDesign.ICON_TELEGRAM,
                                MenuHubSheetUi.TELEGRAM_BRAND_BLUE,
                                false,
                                true,
                                true,
                                false,
                                false,
                                null, null, null,
                                () -> {
                                    msgHolder[0].hiddenNativeOptionIds.remove(optId);
                                    MessageMenuConfig.save(msgHolder[0]);
                                    rerender.run();
                                },
                                null, null, null, null, null));
                    }
                    MenuHubSheetUi.addInlineDisabledSection(
                            activity, sheet, p, mediumTf, rtl, tgCard,
                            "msg_tg_edit", disabledNativeItems, true, true, expandState);
                }

                sheet.content.addView(tgCard,
                        hasContentAbove ? UiSheetComponents.topMarginLp(activity, 12) : UiSheetComponents.matchWrap());
            }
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
                    MessageMenuHubHooks.resolveAvailableActionsForContext(hubHolder[0], ctx);
            List<MessageMenuHubHooks.MessageMenuAction> active = new ArrayList<>();
            List<String> visibleIds = new ArrayList<>();
            List<MessageMenuHubHooks.MessageMenuAction> hidden = new ArrayList<>();
            for (MessageMenuHubHooks.MessageMenuAction action : available) {
                if (MenuHubConfig.isMessageHidden(hubHolder[0], action.id)) {
                    hidden.add(action);
                } else {
                    active.add(action);
                    visibleIds.add(action.id);
                }
            }

            if (!available.isEmpty()) {
                String tvCountLabel = hidden.isEmpty()
                        ? String.valueOf(active.size())
                        : (active.size() + "/" + available.size());
                LinearLayout tvCard = MenuHubSheetUi.createBrandGroupCard(
                        activity, p, mediumTf, rtl,
                        Translator.get(Keys.MenuHubSectionTeleVip),
                        true, 0, 0, tvCountLabel, null);
                if (!active.isEmpty()) {
                    List<MenuHubSheetUi.GridActionItem> gridItems = buildTeleVipGridItems(
                            ctx, hubHolder, active, visibleIds, false, rerender);
                    MenuHubSheetUi.addActionGrid(
                            activity, sheet, p, mediumTf, rtl, tvCard, gridItems, false, false);
                } else {
                    MenuHubSheetUi.addInlineCardHint(
                            activity, tvCard, p, rtl, Translator.get(Keys.MenuHubAllHiddenHint));
                }

                if (!hidden.isEmpty()) {
                    List<MenuHubSheetUi.GridActionItem> disabledGrid = new ArrayList<>(hidden.size());
                    for (MessageMenuHubHooks.MessageMenuAction action : hidden) {
                        disabledGrid.add(new MenuHubSheetUi.GridActionItem(
                                action.resolveLabel(ctx),
                                null,
                                action.vectorIcon,
                                action.accentColor,
                                action.danger,
                                false,
                                false,
                                false,
                                false,
                                null, null, null, null,
                                null, null, null, null,
                                () -> action.executor.accept(ctx)));
                    }
                    MenuHubSheetUi.addInlineDisabledSection(
                            activity, sheet, p, mediumTf, rtl, tvCard,
                            "msg_tv_normal", disabledGrid, false, false, expandState);
                }

                sheet.content.addView(tvCard,
                        hasContentAbove ? UiSheetComponents.topMarginLp(activity, 12) : UiSheetComponents.matchWrap());
                hasContentAbove = true;
            } else if (!hasContentAbove) {
                MenuHubSheetUi.addEmptyVisibleCard(activity, sheet, p, rtl, false);
                hasContentAbove = true;
            }

            List<MenuHubSheetUi.DrawerSection> extraCards = new ArrayList<>();
            if (!ctx.hiddenNativeOptions.isEmpty()) {
                extraCards.add(new MenuHubSheetUi.DrawerSection(
                        "msg_tg_normal",
                        Translator.get(Keys.MenuHubDrawerNativeMenu),
                        Translator.get(Keys.MenuHubDisabledSection),
                        false,
                        MenuHubSheetUi.TELEGRAM_BRAND_BLUE,
                        UiDesign.ICON_TELEGRAM,
                        ctx.hiddenNativeOptions.size(),
                        body -> {
                            List<MenuHubSheetUi.GridActionItem> nativeGrid =
                                    new ArrayList<>(ctx.hiddenNativeOptions.size());
                            for (MessageMenuConfig.CapturedNativeOption opt : ctx.hiddenNativeOptions) {
                                String label = !TextUtils.isEmpty(opt.label)
                                        ? opt.label
                                        : resolveBestNativeLabel(
                                                activity, opt.optionId,
                                                MessageMenuConfig.CUSTOMIZABLE_NATIVE_OPTIONS.get(
                                                        MessageMenuConfig.canonicalNativeOptionId(opt.optionId)),
                                                liveNativeLabels);
                                nativeGrid.add(new MenuHubSheetUi.GridActionItem(
                                        label,
                                        null,
                                        UiDesign.ICON_TELEGRAM,
                                        MenuHubSheetUi.TELEGRAM_BRAND_BLUE,
                                        false,
                                        true,
                                        true,
                                        false,
                                        false,
                                        null, null, null, null,
                                        null, null, null, null,
                                        () -> MessageMenuHubHooks.executeNativeOption(ctx, opt.optionId)));
                            }
                            MenuHubSheetUi.addActionGrid(
                                    activity, sheet, p, mediumTf, rtl, body, nativeGrid, false, true);
                        }));
            }

            int hiddenMsgCount = LocalHiddenMessagesStore.count();
            if (hiddenMsgCount > 0) {
                extraCards.add(new MenuHubSheetUi.DrawerSection(
                        "hidden_messages",
                        Translator.get(Keys.MenuHubDrawerHiddenMessages),
                        null,
                        false,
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
                    activity, sheet, p, mediumTf, rtl, extraCards, expandState, false, hasContentAbove);
            MenuHubSheetUi.addPinHintFooter(activity, sheet, p);
        }

        if (isReRender) {
            sheet.setActiveScrollY(savedScrollY);
        }
    }

    private static List<MenuHubSheetUi.GridActionItem> buildTeleVipGridItems(
            MessageMenuHubHooks.MessageMenuContext ctx,
            MenuHubConfig.State[] hubHolder,
            List<MessageMenuHubHooks.MessageMenuAction> actions,
            List<String> visibleIds,
            boolean editMode,
            Runnable rerender) {
        List<MenuHubSheetUi.GridActionItem> out = new ArrayList<>(actions.size());
        for (int i = 0; i < actions.size(); i++) {
            final MessageMenuHubHooks.MessageMenuAction action = actions.get(i);
            String label = editMode ? Translator.get(action.titleKey) : action.resolveLabel(ctx);
            out.add(new MenuHubSheetUi.GridActionItem(
                    label,
                    null,
                    action.vectorIcon,
                    action.accentColor,
                    action.danger,
                    false,
                    editMode,
                    i > 0,
                    i + 1 < actions.size(),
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
                    null,
                    editMode ? () -> {
                        if (MenuHubConfig.moveMessageItem(hubHolder[0], visibleIds, action.id, -1)) {
                            MenuHubConfig.save(hubHolder[0]);
                            rerender.run();
                        }
                    } : null,
                    editMode ? () -> {
                        if (MenuHubConfig.moveMessageItem(hubHolder[0], visibleIds, action.id, 1)) {
                            MenuHubConfig.save(hubHolder[0]);
                            rerender.run();
                        }
                    } : null,
                    editMode ? () -> {
                        if (MenuHubConfig.moveMessageItem(hubHolder[0], visibleIds, action.id, Integer.MIN_VALUE)) {
                            MenuHubConfig.save(hubHolder[0]);
                            rerender.run();
                        }
                    } : null,
                    editMode ? () -> {
                        if (MenuHubConfig.moveMessageItem(hubHolder[0], visibleIds, action.id, Integer.MAX_VALUE)) {
                            MenuHubConfig.save(hubHolder[0]);
                            rerender.run();
                        }
                    } : null,
                    () -> action.executor.accept(ctx)));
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
