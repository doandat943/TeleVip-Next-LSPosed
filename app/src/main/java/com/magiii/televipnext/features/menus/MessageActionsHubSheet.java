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

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.features.ai.actions.AiAction;
import com.magiii.televipnext.features.ai.actions.AiActionRegistry;
import com.magiii.televipnext.features.ai.hooks.AiMessageMenuHooks;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.messages.menu.LocalHiddenMessagesStore;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.LocaleController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Interactive quick-action and in-place customization bottom sheet opened from the unified
 * "TeleVip Next" entry inside Telegram's message context menu. Uses
 * {@link MenuHubSheetUi#renderUnifiedHubContent} so TeleVip Next and dynamically captured
 * Telegram native message items share one card, state machine, and reorder order.
 */
public final class MessageActionsHubSheet {

    private MessageActionsHubSheet() {}

    public static void show(Activity activity, MessageMenuHubHooks.MessageMenuContext ctx) {
        if (activity == null || activity.isFinishing() || ctx == null) return;
        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            String rawSubtitle = buildPreviewSubtitle(ctx);
            final String subtitle = TextUtils.isEmpty(rawSubtitle)
                    ? Translator.get(Keys.MenuHubTabMessage)
                    : rawSubtitle;
            final MenuHubConfig.State[] hubHolder = { MenuHubConfig.load() };
            final boolean[] editMode = { false };
            final Map<String, Boolean> expandState = new LinkedHashMap<>();

            List<MenuHubSheetUi.UnifiedHubEntry> normalItems = buildNormalEntries(ctx);
            List<MenuHubSheetUi.UnifiedHubEntry> notEnabledItems = buildNotEnabledEntries(ctx);
            List<String> editLiveNativeIds = new ArrayList<>(ctx.liveNativeOptions.size());
            for (MessageMenuHubHooks.CapturedMessageNative nat : ctx.liveNativeOptions) {
                editLiveNativeIds.add(nat.unifiedId);
            }
            List<MenuHubSheetUi.UnifiedHubEntry> editItems = buildEditEntries(activity, ctx, hubHolder[0]);

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    PopupMenuStyler.HUB_BRAND_TITLE,
                    subtitle,
                    0.84f, 640);

            final Runnable[] rerenderHolder = new Runnable[1];
            rerenderHolder[0] = () -> MenuHubSheetUi.renderUnifiedHubContent(
                    activity, sheet, p, mediumTf, rtl,
                    subtitle,
                    Translator.get(Keys.MenuHubTabMessage),
                    MenuHubConfig.Scope.MESSAGE,
                    hubHolder, editMode, expandState, true,
                    normalItems, notEnabledItems, editItems, editLiveNativeIds,
                    () -> maybeAddQuickAiStrip(activity, sheet, p, mediumTf, rtl, ctx, hubHolder[0]),
                    () -> maybeAddHiddenMessagesDrawer(activity, sheet, p, mediumTf, rtl, ctx, expandState, rerenderHolder[0]),
                    null);

            MenuHubSheetUi.renderUnifiedHubContent(
                    activity, sheet, p, mediumTf, rtl,
                    subtitle,
                    Translator.get(Keys.MenuHubTabMessage),
                    MenuHubConfig.Scope.MESSAGE,
                    hubHolder, editMode, expandState, false,
                    normalItems, notEnabledItems, editItems, editLiveNativeIds,
                    () -> maybeAddQuickAiStrip(activity, sheet, p, mediumTf, rtl, ctx, hubHolder[0]),
                    () -> maybeAddHiddenMessagesDrawer(activity, sheet, p, mediumTf, rtl, ctx, expandState, rerenderHolder[0]),
                    null);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static List<MenuHubSheetUi.UnifiedHubEntry> buildNotEnabledEntries(
            MessageMenuHubHooks.MessageMenuContext ctx) {
        List<MenuHubSheetUi.UnifiedHubEntry> out = new ArrayList<>();
        for (MessageMenuHubHooks.MessageMenuAction action : MessageMenuHubHooks.getRegisteredActions()) {
            if (action.settingKey == null || action.canPromptSettings == null) continue;
            boolean prompt = false;
            try {
                if (!action.isAvailable.test(ctx)) {
                    prompt = action.canPromptSettings.test(ctx);
                }
            } catch (Throwable ignored) {}
            if (!prompt) continue;
            out.add(MenuHubSheetUi.UnifiedHubEntry.builder(
                            action.id, Translator.get(action.titleKey), action.accentColor)
                    .disabledSettingKey(action.settingKey)
                    .icons(action.iconNames, action.vectorIcon)
                    .danger(action.danger)
                    .build());
        }
        return out;
    }

    private static List<MenuHubSheetUi.UnifiedHubEntry> buildNormalEntries(
            MessageMenuHubHooks.MessageMenuContext ctx) {
        List<MenuHubSheetUi.UnifiedHubEntry> out = new ArrayList<>();
        for (MessageMenuHubHooks.CapturedMessageNative nat : ctx.liveNativeOptions) {
            int canonicalOptId = MenuHubConfig.canonicalNativeMsgOptionId(nat.optionId);
            String label = !TextUtils.isEmpty(nat.label)
                    ? nat.label
                    : ("#" + nat.optionId);
            out.add(MenuHubSheetUi.UnifiedHubEntry.builder(
                            nat.unifiedId, label, MenuHubSheetUi.TELEGRAM_BRAND_BLUE)
                    .directIcon(nat.iconRes)
                    .icons(resolveNativeOptionIconNames(canonicalOptId, nat.iconName), UiVectorIcons.ICON_TELEGRAM)
                    .telegramNative(true)
                    .onClick(() -> MessageMenuHubHooks.executeNativeOption(ctx, nat.optionId))
                    .build());
        }
        for (MessageMenuHubHooks.MessageMenuAction action : MessageMenuHubHooks.resolveAvailableActionsForContext(ctx)) {
            out.add(MenuHubSheetUi.UnifiedHubEntry.builder(
                            action.id, action.resolveLabel(ctx), action.accentColor)
                    .icons(action.iconNames, action.vectorIcon)
                    .danger(action.danger)
                    .onClick(() -> action.executor.accept(ctx))
                    .build());
        }
        return out;
    }

    private static List<MenuHubSheetUi.UnifiedHubEntry> buildEditEntries(
            Activity activity,
            MessageMenuHubHooks.MessageMenuContext ctx,
            MenuHubConfig.State state) {
        List<MenuHubSheetUi.UnifiedHubEntry> out = new ArrayList<>();
        Map<String, MessageMenuHubHooks.CapturedMessageNative> liveById = new LinkedHashMap<>();
        for (MessageMenuHubHooks.CapturedMessageNative nat : ctx.liveNativeOptions) {
            liveById.put(nat.unifiedId, nat);
        }

        LinkedHashSet<String> allNativeIds = new LinkedHashSet<>(liveById.keySet());
        allNativeIds.addAll(MenuHubConfig.SEED_NATIVE_MSG_IDS);
        allNativeIds.addAll(state.message.knownNative.keySet());
        for (String k : state.message.pinOverrides.keySet()) {
            if (MenuHubConfig.isNativeId(k)) allNativeIds.add(k);
        }
        for (String k : state.message.hiddenOverrides.keySet()) {
            if (MenuHubConfig.isNativeId(k)) allNativeIds.add(k);
        }

        for (String id : allNativeIds) {
            MessageMenuHubHooks.CapturedMessageNative live = liveById.get(id);
            MenuHubConfig.KnownNativeMeta meta = state.message.knownNative.get(id);
            int optId = MenuHubConfig.parseNativeMsgOptionId(id);
            String label = resolveBestNativeLabel(activity, optId, live, meta);
            int iconRes = live != null ? live.iconRes : 0;
            String iconName = live != null && !TextUtils.isEmpty(live.iconName)
                    ? live.iconName
                    : (meta != null ? meta.iconName : "");
            out.add(MenuHubSheetUi.UnifiedHubEntry.builder(
                            id, label, MenuHubSheetUi.TELEGRAM_BRAND_BLUE)
                    .directIcon(iconRes)
                    .icons(resolveNativeOptionIconNames(optId, iconName), UiVectorIcons.ICON_TELEGRAM)
                    .telegramNative(true)
                    .build());
        }

        // Edit mode includes ALL 25 TeleVip actions regardless of isAvailable
        for (MessageMenuHubHooks.MessageMenuAction action : MessageMenuHubHooks.getRegisteredActions()) {
            out.add(MenuHubSheetUi.UnifiedHubEntry.builder(
                            action.id, Translator.get(action.titleKey), action.accentColor)
                    .disabledSettingKey(action.resolveDisabledSettingKey())
                    .icons(action.iconNames, action.vectorIcon)
                    .danger(action.danger)
                    .build());
        }
        return out;
    }

    private static void maybeAddQuickAiStrip(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            MessageMenuHubHooks.MessageMenuContext ctx,
            MenuHubConfig.State state) {
        if (MenuHubConfig.isHidden(state, MenuHubConfig.Scope.MESSAGE, MenuHubConfig.MSG_AI_ACTIONS)) {
            return;
        }
        boolean aiAvailable = false;
        for (MessageMenuHubHooks.MessageMenuAction action : MessageMenuHubHooks.getRegisteredActions()) {
            if (MenuHubConfig.MSG_AI_ACTIONS.equals(action.id)) {
                try {
                    aiAvailable = action.isAvailable.test(ctx);
                } catch (Throwable ignored) {}
                break;
            }
        }
        if (!aiAvailable) return;
        List<AiAction> quickAi = AiMessageMenuHooks.getQuickActionsForMessage(ctx.rawMsgObj, ctx.text, 4);
        if (quickAi.isEmpty()) return;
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
    }

    private static void maybeAddHiddenMessagesDrawer(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            MessageMenuHubHooks.MessageMenuContext ctx,
            Map<String, Boolean> expandState,
            Runnable rerender) {
        int hiddenMsgCount = LocalHiddenMessagesStore.count();
        if (hiddenMsgCount <= 0) return;
        List<MenuHubSheetUi.DrawerSection> extraCards = new ArrayList<>(1);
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
                                    .setMessage(Translator.get(Keys.MsgMenuRestoreHiddenConfirm))
                                    .setPositiveButton(Translator.get(Keys.Done), () -> {
                                        LocalHiddenMessagesStore.clearAll();
                                        MessageFilterHooks.onLocalHiddenMessagesChanged(
                                                ctx != null ? ctx.chatFrag : null);
                                        if (rerender != null) rerender.run();
                                    })
                                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                                    .show());
                }));
        MenuHubSheetUi.addExpandableDrawersCard(
                activity, sheet, p, mediumTf, rtl, extraCards, expandState, false, true);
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

    private static String resolveBestNativeLabel(
            Activity activity,
            int optId,
            MessageMenuHubHooks.CapturedMessageNative live,
            MenuHubConfig.KnownNativeMeta meta) {
        if (live != null && !TextUtils.isEmpty(live.label)) {
            return live.label;
        }
        if (meta != null && !TextUtils.isEmpty(meta.label)) {
            return meta.label;
        }
        int canonical = MenuHubConfig.canonicalNativeMsgOptionId(optId);
        String tgKey = seedTelegramLocaleKey(canonical);
        if (tgKey != null && activity != null) {
            String localized = LocaleController.getString(activity, tgKey);
            if (localized != null && !localized.trim().isEmpty()) {
                return localized.trim();
            }
        }
        String televipKey = MenuHubConfig.getNativeMsgOptionLabelKey(canonical);
        if (televipKey != null) {
            String tv = Translator.get(televipKey);
            if (tv != null && !tv.trim().isEmpty()) {
                return tv.trim();
            }
        }
        String seedFallback = MenuHubConfig.SEED_NATIVE_MSG_OPTIONS.get(canonical);
        if (seedFallback != null) {
            return seedFallback;
        }
        return "#" + optId;
    }

    private static String seedTelegramLocaleKey(int canonical) {
        switch (canonical) {
            case 8: return "Reply";
            case 2: return "Forward";
            case 3: return "Copy";
            case 22: return "CopyLink";
            case 13: return "PinMessage";
            case 1: return "Delete";
            case 4: return "SaveToGallery";
            case 10: return "SaveToDownloads";
            case 11: return "SaveToGIFs";
            case 9: return "AddToStickers";
            case 12: return "Edit";
            case 6: return "ShareFile";
            case 23: return "ReportChat";
            case 27: return "ViewReplies";
            case 29: return "TranslateMessage";
            case 30: return "Transcribe";
            case 32: return "ViewInTopic";
            default: return null;
        }
    }

    private static String[] resolveNativeOptionIconNames(int optId, String iconName) {
        if (!TextUtils.isEmpty(iconName)) {
            return new String[]{iconName, "msg_info"};
        }
        switch (MenuHubConfig.canonicalNativeMsgOptionId(optId)) {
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
