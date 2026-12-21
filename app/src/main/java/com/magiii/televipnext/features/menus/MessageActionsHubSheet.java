package com.magiii.televipnext.features.menus;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.ai.actions.AiAction;
import com.magiii.televipnext.features.ai.actions.AiActionRegistry;
import com.magiii.televipnext.features.ai.hooks.AiMessageMenuHooks;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.messages.menu.LocalHiddenMessagesStore;
import com.magiii.televipnext.features.messages.menu.MessageMenuConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.LocaleController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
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
        final Runnable[] syncReset = new Runnable[1];

        if (editMode[0]) {
            syncReset[0] = MenuHubSheetUi.addCustomizeControlCard(
                    activity, sheet, p, mediumTf, rtl,
                    () -> hubHolder[0].messageMenuMode,
                    idx -> {
                        hubHolder[0].messageMenuMode = idx;
                        MenuHubConfig.save(hubHolder[0]);
                    },
                    () -> MenuHubConfig.countMessageCustomizations(hubHolder[0], msgHolder[0]) > 0,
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
                            ctx, hubHolder, activeEdit, visibleMsgIds, true, rerender, syncReset[0]);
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
                        hiddenTvItems.add(MenuHubSheetUi.HubActionItem.builder(Translator.get(action.titleKey), action.accentColor)
                                .icons(action.iconNames, action.vectorIcon)
                                .danger(action.danger)
                                .onRestore(() -> {
                                    MenuHubConfig.setMessageHidden(hubHolder[0], action.id, false);
                                    MenuHubConfig.save(hubHolder[0]);
                                    rerender.run();
                                })
                                .build());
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
                        false, MenuHubSheetUi.TELEGRAM_BRAND_BLUE, UiVectorIcons.ICON_TELEGRAM,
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
                        tgItems.add(MenuHubSheetUi.HubActionItem.builder(label, MenuHubSheetUi.TELEGRAM_BRAND_BLUE)
                                .directIcon(liveIconRes)
                                .icons(resolveNativeOptionIconNames(optId), UiVectorIcons.ICON_TELEGRAM)
                                .telegramNative(true)
                                .pinning(
                                        () -> MessageMenuConfig.isNativePinned(msgHolder[0], optId),
                                        () -> {
                                            boolean nowPinned = MessageMenuConfig.toggleNativePin(msgHolder[0], optId);
                                            MessageMenuConfig.save(msgHolder[0]);
                                            if (syncReset[0] != null) syncReset[0].run();
                                            return nowPinned;
                                        })
                                .onHide(() -> {
                                    MessageMenuConfig.setNativeHidden(msgHolder[0], optId, true);
                                    MessageMenuConfig.save(msgHolder[0]);
                                    rerender.run();
                                })
                                .reorder(
                                        i > 0,
                                        i + 1 < activeNativeIds.size(),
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
                                        })
                                .build());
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
                        hiddenNativeItems.add(MenuHubSheetUi.HubActionItem.builder(label, MenuHubSheetUi.TELEGRAM_BRAND_BLUE)
                                .directIcon(liveIconRes)
                                .icons(resolveNativeOptionIconNames(optId), UiVectorIcons.ICON_TELEGRAM)
                                .telegramNative(true)
                                .onRestore(() -> {
                                    MessageMenuConfig.setNativeHidden(msgHolder[0], optId, false);
                                    MessageMenuConfig.save(msgHolder[0]);
                                    rerender.run();
                                })
                                .build());
                    }
                    MenuHubSheetUi.addInlineDisabledSection(
                            activity, sheet, p, mediumTf, rtl, tgCard,
                            "msg_tg_edit", hiddenNativeItems, true, true, expandState);
                }

                sheet.content.addView(tgCard,
                        hasContentAbove ? UiSheetComponents.topMarginLp(activity, 10) : UiSheetComponents.matchWrap());
            }
        } else {
            List<MessageMenuHubHooks.MessageMenuAction> available =
                    MessageMenuHubHooks.resolveAvailableActionsForContext(hubHolder[0], ctx);
            List<MessageMenuHubHooks.MessageMenuAction> active = new ArrayList<>();
            List<String> visibleIds = new ArrayList<>();
            List<MessageMenuHubHooks.MessageMenuAction> hidden = new ArrayList<>();
            boolean aiActionsAvailableAndVisible = false;
            for (MessageMenuHubHooks.MessageMenuAction action : available) {
                if (MenuHubConfig.isMessageHidden(hubHolder[0], action.id)) {
                    hidden.add(action);
                } else {
                    active.add(action);
                    visibleIds.add(action.id);
                    if (MenuHubConfig.MSG_AI_ACTIONS.equals(action.id)) {
                        aiActionsAvailableAndVisible = true;
                    }
                }
            }

            if (aiActionsAvailableAndVisible) {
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
                    addQuickAiStrip(
                            activity, sheet, p, mediumTf, rtl,
                            chipLabels, chipActions,
                            () -> AiMessageMenuHooks.openAiActionsForMessage(
                                    ctx.chatFrag, ctx.rawMsgObj, ctx.account, ctx.dialogId));
                    hasContentAbove = true;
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
                            ctx, hubHolder, active, visibleIds, false, rerender, null);
                    MenuHubSheetUi.addActionList(
                            activity, sheet, p, mediumTf, rtl, tvCard, actionItems, false, false);
                } else {
                    MenuHubSheetUi.addInlineCardHint(
                            activity, tvCard, p, rtl, Translator.get(Keys.MenuHubAllHiddenHint));
                }

                if (!hidden.isEmpty()) {
                    List<MenuHubSheetUi.HubActionItem> hiddenItems = new ArrayList<>(hidden.size());
                    for (MessageMenuHubHooks.MessageMenuAction action : hidden) {
                        hiddenItems.add(MenuHubSheetUi.HubActionItem.builder(action.resolveLabel(ctx), action.accentColor)
                                .icons(action.iconNames, action.vectorIcon)
                                .danger(action.danger)
                                .onClick(() -> action.executor.accept(ctx))
                                .build());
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
                        false, MenuHubSheetUi.TELEGRAM_BRAND_BLUE, UiVectorIcons.ICON_TELEGRAM,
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
                        UiVectorIcons.ICON_VAULT,
                        hiddenMsgCount,
                        body -> {
                            String restoreTitle = Translator.get(
                                    Keys.MsgMenuRestoreHidden, String.valueOf(hiddenMsgCount));
                            UiSheetComponents.addActionRow(
                                    activity, p, mediumTf, rtl, body,
                                    restoreTitle, p.tokens.accentText, false,
                                    () -> new UiDialog.Builder(activity)
                                            .setTitle(restoreTitle)
                                            .setMessage(Translator.get(Keys.MsgMenuHideForMeDesc))
                                            .setPositiveButton(Translator.get(Keys.Done), () -> {
                                                LocalHiddenMessagesStore.clearAll();
                                                MessageFilterHooks.onLocalHiddenMessagesChanged(ctx != null ? ctx.chatFrag : null);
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
            Runnable rerender,
            Runnable syncReset) {
        List<MenuHubSheetUi.HubActionItem> out = new ArrayList<>(actions.size());
        for (int i = 0; i < actions.size(); i++) {
            final MessageMenuHubHooks.MessageMenuAction action = actions.get(i);
            String label = editMode ? Translator.get(action.titleKey) : action.resolveLabel(ctx);
            out.add(MenuHubSheetUi.HubActionItem.builder(label, action.accentColor)
                    .icons(action.iconNames, action.vectorIcon)
                    .danger(action.danger)
                    .pinning(
                            () -> MenuHubConfig.isMessagePinned(hubHolder[0], action.id),
                            () -> {
                                boolean nowPinned = MenuHubConfig.toggleMessagePin(hubHolder[0], action.id);
                                MenuHubConfig.save(hubHolder[0]);
                                if (syncReset != null) syncReset.run();
                                return nowPinned;
                            })
                    .onHide(editMode ? () -> {
                        MenuHubConfig.setMessageHidden(hubHolder[0], action.id, true);
                        MenuHubConfig.save(hubHolder[0]);
                        rerender.run();
                    } : null)
                    .reorder(
                            i > 0,
                            i + 1 < actions.size(),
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
                            } : null)
                    .onClick(() -> action.executor.accept(ctx))
                    .build());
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
            out.add(MenuHubSheetUi.HubActionItem.builder(label, MenuHubSheetUi.TELEGRAM_BRAND_BLUE)
                    .directIcon(iconRes)
                    .icons(resolveNativeOptionIconNames(optId), UiVectorIcons.ICON_TELEGRAM)
                    .telegramNative(true)
                    .pinning(
                            pinnable ? () -> MessageMenuConfig.isNativePinned(msgHolder[0], optId) : null,
                            pinnable ? () -> {
                                boolean nowPinned = MessageMenuConfig.toggleNativePin(msgHolder[0], optId);
                                MessageMenuConfig.save(msgHolder[0]);
                                return nowPinned;
                            } : null)
                    .onClick(() -> MessageMenuHubHooks.executeNativeOption(ctx, optId))
                    .build());
        }
        return out;
    }

    private static void addQuickAiStrip(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            List<String> chipLabels,
            List<Runnable> chipActions,
            Runnable onMoreClick) {
        if (chipLabels == null || chipLabels.isEmpty()) return;

        HorizontalScrollView hsv = new HorizontalScrollView(activity);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hsv.setClipToPadding(false);

        LinearLayout strip = new LinearLayout(activity);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setPadding(
                UiSheetComponents.dp(activity, 2),
                0,
                UiSheetComponents.dp(activity, 2),
                UiSheetComponents.dp(activity, 2));

        int aiColor = Color.rgb(168, 85, 247);
        int aiTint = MenuHubSheetUi.normalizeIconTint(p, aiColor);
        float iconRadius = UiSheetComponents.dp(activity, 15f);
        ImageView sparkBtn = new ImageView(activity);
        int sparkSize = UiSheetComponents.dp(activity, 31);
        int sparkPad = UiSheetComponents.dp(activity, 7);
        sparkBtn.setPadding(sparkPad, sparkPad, sparkPad, sparkPad);
        sparkBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable sparkBg = new GradientDrawable();
        sparkBg.setCornerRadius(iconRadius);
        sparkBg.setColor(ContrastGuard.withAlpha(aiColor, p.light ? 26 : 42));
        sparkBg.setStroke(
                Math.max(1, UiSheetComponents.dp(activity, 0.7f)),
                ContrastGuard.withAlpha(aiColor, p.light ? 44 : 68));
        sparkBtn.setBackground(sparkBg);
        sparkBtn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, iconRadius));
        sparkBtn.setImageDrawable(UiVectorIcons.iconDrawable(UiVectorIcons.ICON_SPARKLES, aiTint));
        sparkBtn.setContentDescription(Translator.get(Keys.AiMessageMenuTitle));
        UiDesign.attachPressScale(sparkBtn);
        if (onMoreClick != null) {
            sparkBtn.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                sheet.dismiss();
                onMoreClick.run();
            });
        }
        strip.addView(sparkBtn, new LinearLayout.LayoutParams(sparkSize, sparkSize));

        int gap = UiSheetComponents.dp(activity, 6);
        int count = Math.min(chipLabels.size(), chipActions != null ? chipActions.size() : 0);
        for (int i = 0; i < count; i++) {
            final Runnable act = chipActions.get(i);
            TextView chip = buildStripChip(activity, p, mediumTf, chipLabels.get(i), iconRadius, true);
            chip.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                sheet.dismiss();
                if (act != null) act.run();
            });
            LinearLayout.LayoutParams cLp = UiSheetComponents.wrapWrap();
            cLp.setMarginStart(gap);
            strip.addView(chip, cLp);
        }

        if (onMoreClick != null) {
            TextView moreChip = buildStripChip(activity, p, mediumTf, "\u2026", iconRadius, false);
            moreChip.setContentDescription(Translator.get(Keys.AiMessageMenuTitle));
            moreChip.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                sheet.dismiss();
                onMoreClick.run();
            });
            LinearLayout.LayoutParams mLp = UiSheetComponents.wrapWrap();
            mLp.setMarginStart(gap);
            strip.addView(moreChip, mLp);
        }

        hsv.addView(strip, UiSheetComponents.wrapWrap());
        sheet.content.addView(hsv, UiSheetComponents.matchWrap());
    }

    private static TextView buildStripChip(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            String label,
            float radiusPx,
            boolean accentTint) {
        TextView chip = new TextView(activity);
        chip.setText(label);
        chip.setTextColor(accentTint ? p.tokens.accentText : p.textSecondary);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
        chip.setTypeface(mediumTf);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setMinimumHeight(UiSheetComponents.dp(activity, 31));
        chip.setPadding(
                UiSheetComponents.dp(activity, 11),
                UiSheetComponents.dp(activity, 5),
                UiSheetComponents.dp(activity, 11),
                UiSheetComponents.dp(activity, 5));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(radiusPx);
        bg.setColor(accentTint ? p.accentSoft : p.nativeChipBg);
        bg.setStroke(
                Math.max(1, UiSheetComponents.dp(activity, 0.7f)),
                accentTint ? ContrastGuard.withAlpha(p.accentBlue, 72) : p.nativeChipBorder);
        chip.setBackground(bg);
        chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radiusPx));
        UiDesign.attachPressScale(chip);
        return chip;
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
        return resolveNativeOptionLabel(activity, optId, fallback);
    }

    private static String[] resolveNativeOptionIconNames(int optId) {
        switch (MessageMenuConfig.canonicalNativeOptionId(optId)) {
            case 8: return new String[]{"msg_reply", "menu_reply"};
            case 2: return new String[]{"msg_forward"};
            case 3: return new String[]{"msg_copy"};
            case 22: return new String[]{"msg_link2", "msg_link"};
            case 13: return new String[]{"msg_pin", "msg_unpin"};
            case 1: return new String[]{"msg_delete"};
            case 4: return new String[]{"msg_gallery", "msg_photos", "msg_save"};
            case 10: return new String[]{"msg_download"};
            case 11: return new String[]{"msg_gif", "msg_saved"};
            case 9: return new String[]{"msg_sticker", "msg_add"};
            case 12: return new String[]{"msg_edit"};
            case 6: return new String[]{"msg_share", "msg_forward"};
            case 23: return new String[]{"msg_report", "msg_info"};
            case 27: return new String[]{"msg_discussion", "msg_replies", "msg_message"};
            case 29: return new String[]{"msg_translate", "msg_language"};
            case 30: return new String[]{"msg_transcribe", "msg_voice_unmuted"};
            case 32: return new String[]{"msg_topics", "msg_go_up"};
            default: return new String[]{"msg_info"};
        }
    }

    private static String resolveNativeOptionLabel(Activity activity, int optId, String fallback) {
        int canonical = MessageMenuConfig.canonicalNativeOptionId(optId);
        String tgKey = null;
        switch (canonical) {
            case 8: tgKey = "Reply"; break;
            case 2: tgKey = "Forward"; break;
            case 3: tgKey = "Copy"; break;
            case 22: tgKey = "CopyLink"; break;
            case 13: tgKey = "PinMessage"; break;
            case 1: tgKey = "Delete"; break;
            case 4: tgKey = "SaveToGallery"; break;
            case 10: tgKey = "SaveToDownloads"; break;
            case 11: tgKey = "SaveToGIFs"; break;
            case 9: tgKey = "AddToStickers"; break;
            case 12: tgKey = "Edit"; break;
            case 6: tgKey = "ShareFile"; break;
            case 23: tgKey = "ReportChat"; break;
            case 27: tgKey = "ViewReplies"; break;
            case 29: tgKey = "TranslateMessage"; break;
            case 30: tgKey = "Transcribe"; break;
            case 32: tgKey = "ViewInTopic"; break;
            default: break;
        }
        if (tgKey != null && activity != null) {
            String localized = LocaleController.getString(activity, tgKey);
            if (localized != null && !localized.trim().isEmpty()) {
                return localized.trim();
            }
        }
        String televipKey = MessageMenuConfig.getOptionLabelKey(canonical);
        if (televipKey != null) {
            String tv = Translator.get(televipKey);
            if (tv != null && !tv.trim().isEmpty()) {
                return tv.trim();
            }
        }
        return fallback != null ? fallback : ("#" + optId);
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
