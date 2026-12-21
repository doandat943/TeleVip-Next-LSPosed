package com.magiii.televipnext.features.menus;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Interactive quick-action and in-place customization bottom sheet opened from
 * {@code ChatActivity}'s {@code ⋮} overflow menu. Shares {@link MenuHubSheetUi#renderUnifiedHubContent}
 * so TeleVip Next and dynamically captured Telegram native items behave identically.
 */
public final class ChatToolsHubSheet {

    private ChatToolsHubSheet() {}

    public static void show(Activity activity, ChatMenuHubHooks.ChatMenuContext ctx) {
        if (activity == null || activity.isFinishing() || ctx == null) return;
        List<MenuHubSheetUi.UnifiedHubEntry> normalItems = buildNormalEntries(ctx);
        List<MenuHubSheetUi.UnifiedHubEntry> notEnabledItems = buildNotEnabledEntries(ctx);
        if (normalItems.isEmpty() && notEnabledItems.isEmpty()) return;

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

            List<String> editLiveNativeIds = new ArrayList<>(ctx.liveNativeOptions.size());
            for (ChatMenuHubHooks.CapturedChatNative nat : ctx.liveNativeOptions) {
                editLiveNativeIds.add(nat.id);
            }
            List<MenuHubSheetUi.UnifiedHubEntry> editItems = buildEditEntries(ctx, hubHolder[0]);

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    PopupMenuStyler.HUB_BRAND_TITLE,
                    chatTitle,
                    0.82f, 600);

            MenuHubSheetUi.renderUnifiedHubContent(
                    activity, sheet, p, mediumTf, rtl,
                    chatTitle,
                    Translator.get(Keys.MenuHubTabChat),
                    MenuHubConfig.Scope.CHAT,
                    hubHolder, editMode, expandState, false,
                    normalItems, notEnabledItems, editItems, editLiveNativeIds,
                    null, null,
                    () -> ChatMenuHubHooks.syncLiveChatMenu(ctx));
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static List<MenuHubSheetUi.UnifiedHubEntry> buildNotEnabledEntries(
            ChatMenuHubHooks.ChatMenuContext ctx) {
        List<MenuHubSheetUi.UnifiedHubEntry> out = new ArrayList<>();
        for (ChatMenuHubHooks.ChatMenuAction action : ChatMenuHubHooks.getRegisteredActions()) {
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
                    .danger(action.danger)
                    .icons(action.resolveIconNames(ctx), action.vectorIcon)
                    .build());
        }
        return out;
    }

    private static List<MenuHubSheetUi.UnifiedHubEntry> buildNormalEntries(
            ChatMenuHubHooks.ChatMenuContext ctx) {
        List<MenuHubSheetUi.UnifiedHubEntry> out = new ArrayList<>();
        for (ChatMenuHubHooks.CapturedChatNative nat : ctx.liveNativeOptions) {
            out.add(MenuHubSheetUi.UnifiedHubEntry.builder(
                            nat.id, nat.label, MenuHubSheetUi.TELEGRAM_BRAND_BLUE)
                    .directIcon(nat.iconRes)
                    .directDrawable(nat.drawable)
                    .icons(resolveNativeIconNames(nat.iconName), UiVectorIcons.ICON_TELEGRAM)
                    .telegramNative(true)
                    .onClick(() -> ChatMenuHubHooks.executeNativeChatOption(ctx, nat))
                    .build());
        }
        for (ChatMenuHubHooks.ChatMenuAction action : ChatMenuHubHooks.resolveAvailableActionsForContext(ctx)) {
            out.add(MenuHubSheetUi.UnifiedHubEntry.builder(
                            action.id, action.resolveLabel(ctx), action.accentColor)
                    .danger(action.danger)
                    .badge(action.resolveBadge(ctx))
                    .icons(action.resolveIconNames(ctx), action.vectorIcon)
                    .onClick(() -> action.executor.accept(ctx))
                    .build());
        }
        return out;
    }

    private static List<MenuHubSheetUi.UnifiedHubEntry> buildEditEntries(
            ChatMenuHubHooks.ChatMenuContext ctx, MenuHubConfig.State state) {
        List<MenuHubSheetUi.UnifiedHubEntry> out = new ArrayList<>();
        Map<String, ChatMenuHubHooks.CapturedChatNative> liveById = new LinkedHashMap<>();
        for (ChatMenuHubHooks.CapturedChatNative nat : ctx.liveNativeOptions) {
            liveById.put(nat.id, nat);
        }

        LinkedHashSet<String> allNativeIds = new LinkedHashSet<>(liveById.keySet());
        allNativeIds.addAll(state.chat.knownNative.keySet());
        for (String k : state.chat.pinOverrides.keySet()) {
            if (MenuHubConfig.isNativeId(k)) allNativeIds.add(k);
        }
        for (String k : state.chat.hiddenOverrides.keySet()) {
            if (MenuHubConfig.isNativeId(k)) allNativeIds.add(k);
        }

        for (String id : allNativeIds) {
            ChatMenuHubHooks.CapturedChatNative live = liveById.get(id);
            MenuHubConfig.KnownNativeMeta meta = state.chat.knownNative.get(id);
            int menuId = MenuHubConfig.parseNativeChatMenuId(id);
            String label = live != null && !TextUtils.isEmpty(live.label)
                    ? live.label
                    : (meta != null && !TextUtils.isEmpty(meta.label)
                            ? meta.label
                            : ("#" + menuId));
            String iconName = live != null && !TextUtils.isEmpty(live.iconName)
                    ? live.iconName
                    : (meta != null ? meta.iconName : "");
            int iconRes = live != null ? live.iconRes : 0;
            Drawable drawable = live != null ? live.drawable : null;
            out.add(MenuHubSheetUi.UnifiedHubEntry.builder(
                            id, label, MenuHubSheetUi.TELEGRAM_BRAND_BLUE)
                    .directIcon(iconRes)
                    .directDrawable(drawable)
                    .icons(resolveNativeIconNames(iconName), UiVectorIcons.ICON_TELEGRAM)
                    .telegramNative(true)
                    .build());
        }

        // Edit mode includes ALL 18 TeleVip actions regardless of isAvailable
        for (ChatMenuHubHooks.ChatMenuAction action : ChatMenuHubHooks.getRegisteredActions()) {
            out.add(MenuHubSheetUi.UnifiedHubEntry.builder(
                            action.id, Translator.get(action.titleKey), action.accentColor)
                    .disabledSettingKey(action.resolveDisabledSettingKey())
                    .danger(action.danger)
                    .icons(action.resolveIconNames(ctx), action.vectorIcon)
                    .build());
        }
        return out;
    }

    private static String[] resolveNativeIconNames(String iconName) {
        if (!TextUtils.isEmpty(iconName)) {
            return new String[]{iconName, "msg_info"};
        }
        return new String[]{"msg_info"};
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
