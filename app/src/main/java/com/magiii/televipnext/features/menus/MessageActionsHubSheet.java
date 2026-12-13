package com.magiii.televipnext.features.menus;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.widget.LinearLayout;

import com.magiii.televipnext.features.ai.actions.AiAction;
import com.magiii.televipnext.features.ai.actions.AiActionRegistry;
import com.magiii.televipnext.features.ai.hooks.AiMessageMenuHooks;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.messages.LocalHiddenMessagesStore;
import com.magiii.televipnext.features.messages.MessageMenuConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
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

import com.magiii.televipnext.utils.AndroidHelpers;
/**
 * Interactive quick-action and in-place customization bottom sheet opened when tapping
 * "TeleVip Next" inside Telegram's message context menu. Provides identical 3-state
 * (Pinned / Unpinned-in-Hub / Hidden) + position-reordering parity for both
 * {@code TeleVip Next Items} and {@code Telegram Items}.
 */
public final class MessageActionsHubSheet {

    private MessageActionsHubSheet() {}

    public static void show(Activity activity, MessageMenuHubHooks.MessageMenuContext ctx) {
        if (activity == null || activity.isFinishing() || ctx == null) return;
        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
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
            Map<Integer, Integer> liveNativeIcons = new LinkedHashMap<>();
            List<MessageMenuConfig.CapturedNativeOption> liveCustomizableNative = new ArrayList<>();
            Set<Integer> seenCanonical = new LinkedHashSet<>();

            collectCustomizableNative(
                    ctx.visibleNativeOptions, liveNativeLabels, liveNativeIcons,
                    liveCustomizableNative, seenCanonical);
            collectCustomizableNative(
                    ctx.hiddenNativeOptions, liveNativeLabels, liveNativeIcons,
                    liveCustomizableNative, seenCanonical);

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    PopupMenuStyler.HUB_BRAND_TITLE,
                    subtitle,
                    0.84f, 640);

            renderMessageHub(
                    activity, sheet, p, mediumTf, rtl, subtitle,
                    ctx, hubHolder, msgHolder, editMode, expandState,
                    liveNativeLabels, liveNativeIcons, liveCustomizableNative, false);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void collectCustomizableNative(
            List<MessageMenuConfig.CapturedNativeOption> source,
            Map<Integer, String> labelMap,
            Map<Integer, Integer> iconMap,
            List<MessageMenuConfig.CapturedNativeOption> outCustomizable,
            Set<Integer> seenCanonical) {
        if (source == null) return;
        for (MessageMenuConfig.CapturedNativeOption opt : source) {
            if (opt == null) continue;
            int canonical = MessageMenuConfig.canonicalNativeOptionId(opt.optionId);
            if (!TextUtils.isEmpty(opt.label)) {
                labelMap.putIfAbsent(canonical, opt.label);
            }
            if (opt.iconRes != 0) {
                iconMap.putIfAbsent(canonical, opt.iconRes);
            }
            if (MessageMenuConfig.CUSTOMIZABLE_NATIVE_OPTIONS.containsKey(canonical)
                    && seenCanonical.add(canonical)) {
                outCustomizable.add(opt);
            }
        }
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
            Map<Integer, Integer> liveNativeIcons,
            List<MessageMenuConfig.CapturedNativeOption> liveCustomizableNative,
            boolean isReRender) {
        int savedScrollY = isReRender ? sheet.getActiveScrollY() : 0;
        sheet.content.removeAllViews();

        final Runnable rerender = () -> renderMessageHub(
                activity, sheet, p, mediumTf, rtl, normalSubtitle,
                ctx, hubHolder, msgHolder, editMode, expandState,
                liveNativeLabels, liveNativeIcons, liveCustomizableNative, true);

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

            // Card 1: TeleVip Next Items (Active top + inline Hidden zone inside the same card)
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
                    List<MenuHubSheetUi.HubActionItem> tvItems = buildTeleVipHubItems(
                            ctx, hubHolder, activeEdit, visibleMsgIds, true, rerender);
                    MenuHubSheetUi.addActionList(
                            activity, sheet, p, mediumTf, rtl, tvCard, tvItems, true, false);
                } else {
                    MenuHubSheetUi.addInlineCardHint(
                            activity, tvCard, p, rtl, Translator.get(Keys.MenuHubAllHiddenHint));
                }

                if (!hiddenEdit.isEmpty()) {
                    List<MenuHubSheetUi.HubActionItem> hiddenTvItems =
                            new ArrayList<>(hiddenEdit.size());
                    for (MessageMenuHubHooks.MessageMenuAction action : hiddenEdit) {
                        hiddenTvItems.add(new MenuHubSheetUi.HubActionItem(
                                Translator.get(action.titleKey),
                                null,
                                0,
                                action.iconNames,
                                action.vectorIcon,
                                action.accentColor,
                                action.danger,
                                false,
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
                            "msg_tv_edit", hiddenTvItems, true, true, expandState);
                }
                sheet.content.addView(tvCard, UiSheetComponents.topMarginLp(activity, 10));
                hasContentAbove = true;
            }

            // Card 2: Telegram Items (Pin + Reorder + Hide + inline Hidden restore inside the same card)
            List<Integer> orderedNativeIds =
                    MessageMenuConfig.getOrderedCustomizableNativeIds(msgHolder[0]);
            List<Integer> activeNativeIds = new ArrayList<>();
            List<Integer> hiddenNativeIds = new ArrayList<>();
            for (Integer optId : orderedNativeIds) {
                if (MessageMenuConfig.isNativeHidden(msgHolder[0], optId)) {
                    hiddenNativeIds.add(optId);
                } else {
                    activeNativeIds.add(optId);
                }
            }
            for (Integer extraId : msgHolder[0].hiddenNativeOptionIds) {
                if (extraId != null && !hiddenNativeIds.contains(extraId)) {
                    hiddenNativeIds.add(extraId);
                }
            }

            int totalNative = activeNativeIds.size() + hiddenNativeIds.size();
            if (totalNative > 0) {
                String tgCountLabel = hiddenNativeIds.isEmpty()
                        ? String.valueOf(activeNativeIds.size())
                        : (activeNativeIds.size() + "/" + totalNative);
                LinearLayout tgCard = MenuHubSheetUi.createBrandGroupCard(
                        activity, p, mediumTf, rtl,
                        Translator.get(Keys.MenuHubDrawerNativeMenu),
                        false, MenuHubSheetUi.TELEGRAM_BRAND_BLUE, UiDesign.ICON_TELEGRAM,
                        tgCountLabel,
                        Translator.get(Keys.MsgMenuHideNativeHint));

                if (!activeNativeIds.isEmpty()) {
                    List<MenuHubSheetUi.HubActionItem> tgItems = new ArrayList<>(activeNativeIds.size());
                    for (int i = 0; i < activeNativeIds.size(); i++) {
                        final int optId = activeNativeIds.get(i);
                        String label = resolveBestNativeLabel(
                                activity, optId,
                                MessageMenuConfig.CUSTOMIZABLE_NATIVE_OPTIONS.get(optId),
                                liveNativeLabels);
                        int liveIconRes = resolveBestNativeIcon(optId, liveNativeIcons);
                        tgItems.add(new MenuHubSheetUi.HubActionItem(
                                label,
                                null,
                                liveIconRes,
                                MenuHubSheetUi.resolveNativeOptionIconNames(optId),
                                UiDesign.ICON_TELEGRAM,
                                MenuHubSheetUi.TELEGRAM_BRAND_BLUE,
                                false,
                                true,
                                i > 0,
                                i + 1 < activeNativeIds.size(),
                                () -> MessageMenuConfig.isNativePinned(msgHolder[0], optId),
                                () -> {
                                    boolean nowPinned = MessageMenuConfig.toggleNativePin(msgHolder[0], optId);
                                    MessageMenuConfig.save(msgHolder[0]);
                                    return nowPinned;
                                },
                                () -> {
                                    MessageMenuConfig.setNativeHidden(msgHolder[0], optId, true);
                                    MessageMenuConfig.save(msgHolder[0]);
                                    rerender.run();
                                },
                                null,
                                () -> {
                                    if (MessageMenuConfig.moveVisibleNativeOption(
                                            msgHolder[0], activeNativeIds, optId, -1)) {
                                        MessageMenuConfig.save(msgHolder[0]);
                                        rerender.run();
                                    }
                                },
                                () -> {
                                    if (MessageMenuConfig.moveVisibleNativeOption(
                                            msgHolder[0], activeNativeIds, optId, 1)) {
                                        MessageMenuConfig.save(msgHolder[0]);
                                        rerender.run();
                                    }
                                },
                                () -> {
                                    if (MessageMenuConfig.moveVisibleNativeOption(
                                            msgHolder[0], activeNativeIds, optId, Integer.MIN_VALUE)) {
                                        MessageMenuConfig.save(msgHolder[0]);
                                        rerender.run();
                                    }
                                },
                                () -> {
                                    if (MessageMenuConfig.moveVisibleNativeOption(
                                            msgHolder[0], activeNativeIds, optId, Integer.MAX_VALUE)) {
                                        MessageMenuConfig.save(msgHolder[0]);
                                        rerender.run();
                                    }
                                },
                                null));
                    }
                    MenuHubSheetUi.addActionList(
                            activity, sheet, p, mediumTf, rtl, tgCard, tgItems, true, false);
                } else {
                    MenuHubSheetUi.addInlineCardHint(
                            activity, tgCard, p, rtl, Translator.get(Keys.MenuHubAllHiddenHint));
                }

                if (!hiddenNativeIds.isEmpty()) {
                    List<MenuHubSheetUi.HubActionItem> hiddenNativeItems =
                            new ArrayList<>(hiddenNativeIds.size());
                    for (Integer optId : hiddenNativeIds) {
                        String label = resolveBestNativeLabel(
                                activity, optId,
                                MessageMenuConfig.CUSTOMIZABLE_NATIVE_OPTIONS.get(optId),
                                liveNativeLabels);
                        int liveIconRes = resolveBestNativeIcon(optId, liveNativeIcons);
                        hiddenNativeItems.add(new MenuHubSheetUi.HubActionItem(
                                label,
                                null,
                                liveIconRes,
                                MenuHubSheetUi.resolveNativeOptionIconNames(optId),
                                UiDesign.ICON_TELEGRAM,
                                MenuHubSheetUi.TELEGRAM_BRAND_BLUE,
                                false,
                                true,
                                false,
                                false,
                                null, null, null,
                                () -> {
                                    MessageMenuConfig.setNativeHidden(msgHolder[0], optId, false);
                                    MessageMenuConfig.save(msgHolder[0]);
                                    rerender.run();
                                },
                                null, null, null, null, null));
                    }
                    MenuHubSheetUi.addInlineDisabledSection(
                            activity, sheet, p, mediumTf, rtl, tgCard,
                            "msg_tg_edit", hiddenNativeItems, true, true, expandState);
                }

                sheet.content.addView(tgCard,
                        hasContentAbove ? UiSheetComponents.topMarginLp(activity, 10) : UiSheetComponents.matchWrap());
            }
        } else {
            if (AiMessageMenuHooks.isAiMessageAvailable(ctx.rawMsgObj, ctx.account, ctx.dialogId)
                    && !MenuHubConfig.isMessageHidden(hubHolder[0], MenuHubConfig.MSG_AI_ACTIONS)) {
                List<AiAction> quickAi = AiMessageMenuHooks.getQuickActionsForMessage(
                        ctx.rawMsgObj, ctx.text, 4);
                if (!quickAi.isEmpty()) {
                    List<String> chipLabels = new ArrayList<>(quickAi.size());
                    List<Runnable> chipActions = new ArrayList<>(quickAi.size());
                    for (final AiAction aiAction : quickAi) {
                        chipLabels.add(AiActionRegistry.getDisplayTitle(aiAction));
                        chipActions.add(() -> AiMessageMenuHooks.runDirectActionForMessage(
                                activity, ctx.chatFrag, ctx.rawMsgObj, ctx.account, ctx.dialogId, aiAction));
                    }
                    MenuHubSheetUi.addQuickAiStrip(
                            activity, sheet, p, mediumTf, rtl,
                            chipLabels, chipActions,
                            () -> AiMessageMenuHooks.openAiActionsForMessage(
                                    ctx.chatFrag, ctx.rawMsgObj, ctx.account, ctx.dialogId));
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
                    List<MenuHubSheetUi.HubActionItem> actionItems = buildTeleVipHubItems(
                            ctx, hubHolder, active, visibleIds, false, rerender);
                    MenuHubSheetUi.addActionList(
                            activity, sheet, p, mediumTf, rtl, tvCard, actionItems, false, false);
                } else {
                    MenuHubSheetUi.addInlineCardHint(
                            activity, tvCard, p, rtl, Translator.get(Keys.MenuHubAllHiddenHint));
                }

                if (!hidden.isEmpty()) {
                    List<MenuHubSheetUi.HubActionItem> hiddenItems = new ArrayList<>(hidden.size());
                    for (MessageMenuHubHooks.MessageMenuAction action : hidden) {
                        hiddenItems.add(new MenuHubSheetUi.HubActionItem(
                                action.resolveLabel(ctx),
                                null,
                                0,
                                action.iconNames,
                                action.vectorIcon,
                                action.accentColor,
                                action.danger,
                                false,
                                false,
                                false,
                                null, null, null, null,
                                null, null, null, null,
                                () -> action.executor.accept(ctx)));
                    }
                    MenuHubSheetUi.addInlineDisabledSection(
                            activity, sheet, p, mediumTf, rtl, tvCard,
                            "msg_tv_normal", hiddenItems, false, false, expandState);
                }

                sheet.content.addView(tvCard,
                        hasContentAbove ? UiSheetComponents.topMarginLp(activity, 10) : UiSheetComponents.matchWrap());
                hasContentAbove = true;
            }

            // Telegram Items card with full parity in Normal mode
            List<MessageMenuConfig.CapturedNativeOption> sortedLiveNative =
                    new ArrayList<>(liveCustomizableNative);
            MessageMenuConfig.sortCapturedNativeOptions(sortedLiveNative, msgHolder[0].nativeOptionOrder);
            List<MessageMenuConfig.CapturedNativeOption> activeLiveNative = new ArrayList<>();
            List<MessageMenuConfig.CapturedNativeOption> hiddenLiveNative = new ArrayList<>();
            for (MessageMenuConfig.CapturedNativeOption opt : sortedLiveNative) {
                if (MessageMenuConfig.isNativeHidden(msgHolder[0], opt.optionId)) {
                    hiddenLiveNative.add(opt);
                } else {
                    activeLiveNative.add(opt);
                }
            }

            if (!sortedLiveNative.isEmpty()) {
                String tgCountLabel = hiddenLiveNative.isEmpty()
                        ? String.valueOf(activeLiveNative.size())
                        : (activeLiveNative.size() + "/" + sortedLiveNative.size());
                LinearLayout tgCard = MenuHubSheetUi.createBrandGroupCard(
                        activity, p, mediumTf, rtl,
                        Translator.get(Keys.MenuHubDrawerNativeMenu),
                        false, MenuHubSheetUi.TELEGRAM_BRAND_BLUE, UiDesign.ICON_TELEGRAM,
                        tgCountLabel, null);
                if (!activeLiveNative.isEmpty()) {
                    List<MenuHubSheetUi.HubActionItem> tgItems = buildNormalNativeItems(
                            activity, ctx, msgHolder, liveNativeLabels, liveNativeIcons,
                            activeLiveNative, true);
                    MenuHubSheetUi.addActionList(
                            activity, sheet, p, mediumTf, rtl, tgCard, tgItems, false, false);
                } else {
                    MenuHubSheetUi.addInlineCardHint(
                            activity, tgCard, p, rtl, Translator.get(Keys.MenuHubAllHiddenHint));
                }

                if (!hiddenLiveNative.isEmpty()) {
                    List<MenuHubSheetUi.HubActionItem> hiddenNativeItems = buildNormalNativeItems(
                            activity, ctx, msgHolder, liveNativeLabels, liveNativeIcons,
                            hiddenLiveNative, false);
                    MenuHubSheetUi.addInlineDisabledSection(
                            activity, sheet, p, mediumTf, rtl, tgCard,
                            "msg_tg_normal", hiddenNativeItems, false, false, expandState);
                }

                sheet.content.addView(tgCard,
                        hasContentAbove ? UiSheetComponents.topMarginLp(activity, 10) : UiSheetComponents.matchWrap());
                hasContentAbove = true;
            } else if (!hasContentAbove) {
                LinearLayout emptyCard = MenuHubSheetUi.createBrandGroupCard(
                        activity, p, mediumTf, rtl,
                        Translator.get(Keys.MenuHubSectionTeleVip),
                        true, 0, 0, "0", null);
                MenuHubSheetUi.addInlineCardHint(
                        activity, emptyCard, p, rtl, Translator.get(Keys.MenuHubAllHiddenHint));
                sheet.content.addView(emptyCard, UiSheetComponents.matchWrap());
                hasContentAbove = true;
            }

            List<MenuHubSheetUi.DrawerSection> extraCards = new ArrayList<>();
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

    private static List<MenuHubSheetUi.HubActionItem> buildTeleVipHubItems(
            MessageMenuHubHooks.MessageMenuContext ctx,
            MenuHubConfig.State[] hubHolder,
            List<MessageMenuHubHooks.MessageMenuAction> actions,
            List<String> visibleIds,
            boolean editMode,
            Runnable rerender) {
        List<MenuHubSheetUi.HubActionItem> out = new ArrayList<>(actions.size());
        for (int i = 0; i < actions.size(); i++) {
            final MessageMenuHubHooks.MessageMenuAction action = actions.get(i);
            String label = editMode ? Translator.get(action.titleKey) : action.resolveLabel(ctx);
            out.add(new MenuHubSheetUi.HubActionItem(
                    label,
                    null,
                    0,
                    action.iconNames,
                    action.vectorIcon,
                    action.accentColor,
                    action.danger,
                    false,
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

    private static List<MenuHubSheetUi.HubActionItem> buildNormalNativeItems(
            Activity activity,
            MessageMenuHubHooks.MessageMenuContext ctx,
            MessageMenuConfig.State[] msgHolder,
            Map<Integer, String> liveNativeLabels,
            Map<Integer, Integer> liveNativeIcons,
            List<MessageMenuConfig.CapturedNativeOption> options,
            boolean pinnable) {
        List<MenuHubSheetUi.HubActionItem> out = new ArrayList<>(options.size());
        for (MessageMenuConfig.CapturedNativeOption opt : options) {
            final int optId = opt.optionId;
            int canonicalId = MessageMenuConfig.canonicalNativeOptionId(optId);
            String label = !TextUtils.isEmpty(opt.label)
                    ? opt.label
                    : resolveBestNativeLabel(
                            activity, optId,
                            MessageMenuConfig.CUSTOMIZABLE_NATIVE_OPTIONS.get(canonicalId),
                            liveNativeLabels);
            int iconRes = opt.iconRes != 0
                    ? opt.iconRes
                    : resolveBestNativeIcon(optId, liveNativeIcons);
            out.add(new MenuHubSheetUi.HubActionItem(
                    label,
                    null,
                    iconRes,
                    MenuHubSheetUi.resolveNativeOptionIconNames(optId),
                    UiDesign.ICON_TELEGRAM,
                    MenuHubSheetUi.TELEGRAM_BRAND_BLUE,
                    false,
                    true,
                    false,
                    false,
                    pinnable ? () -> MessageMenuConfig.isNativePinned(msgHolder[0], optId) : null,
                    pinnable ? () -> {
                        boolean nowPinned = MessageMenuConfig.toggleNativePin(msgHolder[0], optId);
                        MessageMenuConfig.save(msgHolder[0]);
                        return nowPinned;
                    } : null,
                    null, null, null, null, null, null,
                    () -> MessageMenuHubHooks.executeNativeOption(ctx, optId)));
        }
        return out;
    }

    private static int resolveBestNativeIcon(int optId, Map<Integer, Integer> liveNativeIcons) {
        if (liveNativeIcons == null) return 0;
        Integer res = liveNativeIcons.get(MessageMenuConfig.canonicalNativeOptionId(optId));
        return res != null ? res : 0;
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
