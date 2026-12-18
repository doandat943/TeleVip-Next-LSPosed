package com.magiii.televipnext.features.menus;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.Toast;

import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.features.chats.automation.NotificationGuardConfig;
import com.magiii.televipnext.features.chats.automation.NotificationGuardHooks;
import com.magiii.televipnext.features.connections.proxy.ProxyScraperConfig;
import com.magiii.televipnext.features.ghost.GhostConfig;
import com.magiii.televipnext.features.ghost.GhostPolicy;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsHooks;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore;
import com.magiii.televipnext.features.messages.menu.MessageMenuHooks;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.features.ui.declutter.AlwaysShowProxy;
import com.magiii.televipnext.features.ui.chatlist.HideBottomBarTabs;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.settings.SettingsManager;
import com.magiii.televipnext.settings.SettingsController;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksSheet;
import com.magiii.televipnext.settings.sheets.ProxyScraperSheet;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.features.vault.ui.VaultSheet;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
/**
 * Unified orchestrator for {@code DialogsActivity}'s {@code ⋮} overflow menu ({@code ItemOptions}).
 * Routes global TeleVip Next tools into the unified Hub entry ({@link PopupMenuStyler#HUB_BRAND_TITLE})
 * or pinned/direct rows according to {@link MenuHubConfig}.
 */
public final class MainMenuHubHooks {

    /** Signed-byte menu ID (-90..-82) with zero collision against Chat (-128..-104). */
    public static final int ID_MAIN_MENU_HUB = -90;

    public static final class MainMenuContext {
        public final Object dialogsActivityObj;
        public final int account;

        public MainMenuContext(Object dialogsActivityObj, int account) {
            this.dialogsActivityObj = dialogsActivityObj;
            this.account = account;
        }
    }

    public static final class MainMenuAction {
        public final String id;
        public final int menuId;
        public final String group;
        public final String titleKey;
        public final int vectorIcon;
        public final int accentColor;
        private final String[] iconNames;
        private final Function<MainMenuContext, String[]> dynamicIconNames;
        public final Predicate<MainMenuContext> isAvailable;
        private final Function<MainMenuContext, String> labelResolver;
        private final Function<MainMenuContext, String> badgeResolver;
        public final Consumer<MainMenuContext> executor;

        MainMenuAction(
                String id,
                int menuId,
                String group,
                String titleKey,
                String[] iconNames,
                Function<MainMenuContext, String[]> dynamicIconNames,
                int vectorIcon,
                int accentColor,
                Predicate<MainMenuContext> isAvailable,
                Function<MainMenuContext, String> labelResolver,
                Function<MainMenuContext, String> badgeResolver,
                Consumer<MainMenuContext> executor) {
            this.id = id;
            this.menuId = menuId;
            this.group = group;
            this.titleKey = titleKey;
            this.iconNames = iconNames;
            this.dynamicIconNames = dynamicIconNames;
            this.vectorIcon = vectorIcon;
            this.accentColor = accentColor;
            this.isAvailable = isAvailable;
            this.labelResolver = labelResolver;
            this.badgeResolver = badgeResolver;
            this.executor = executor;
        }

        public String resolveLabel(MainMenuContext ctx) {
            if (labelResolver != null) {
                String v = labelResolver.apply(ctx);
                if (v != null && !v.isEmpty()) return v;
            }
            return Translator.get(titleKey);
        }

        public String resolveBadge(MainMenuContext ctx) {
            return badgeResolver != null ? badgeResolver.apply(ctx) : null;
        }

        public String[] resolveIconNames(MainMenuContext ctx) {
            if (dynamicIconNames != null) {
                String[] dyn = dynamicIconNames.apply(ctx);
                if (dyn != null && dyn.length > 0) return dyn;
            }
            return iconNames;
        }
    }

    private static final List<MainMenuAction> ACTIONS;
    private static final Map<String, MainMenuAction> ACTION_BY_ID;

    static {
        List<MainMenuAction> list = new ArrayList<>();

        // 1. Tools & Quick Access
        list.add(new MainMenuAction(
                MenuHubConfig.MAIN_TELEVIP_SETTINGS, -89, MenuHubConfig.GROUP_MAIN_TOOLS, Keys.SettingsTitle,
                null,
                null, UiVectorIcons.ICON_UI, 0xFF3B82F6,
                ctx -> true,
                null, null,
                ctx -> {
                    SettingsController controller = SettingsManager.getSettingsController();
                    if (controller != null) {
                        MainThread.post(controller::openView);
                    }
                }));

        list.add(new MainMenuAction(
                MenuHubConfig.MAIN_PROXY, -87, MenuHubConfig.GROUP_MAIN_TOOLS, Keys.MenuHubMainProxy,
                new String[]{"msg_shield", "msg_settings", "msg_info"},
                null, UiVectorIcons.ICON_CONNECTIONS, 0xFF0EA5E9,
                ctx -> true,
                null, null,
                ctx -> AlwaysShowProxy.openProxyList(ctx.dialogsActivityObj)));

        list.add(new MainMenuAction(
                MenuHubConfig.MAIN_BOOKMARKS, -83, MenuHubConfig.GROUP_MAIN_TOOLS, Keys.Bookmarks,
                new String[]{"msg_fave", "msg_saved", "msg_pin"},
                null, UiVectorIcons.ICON_MESSAGES, 0xFFEC4899,
                ctx -> {
                    MenuHubConfig.State cfg = MenuHubConfig.load();
                    return !MenuHubConfig.isMessageHidden(cfg, MenuHubConfig.MSG_BOOKMARK)
                            || !MenuHubConfig.isMessageHidden(cfg, MenuHubConfig.MSG_READING_CHECKPOINT)
                            || MessageBookmarksStore.countVisibleForAccount(ctx.account) > 0;
                },
                null,
                ctx -> {
                    int c = MessageBookmarksStore.countVisibleForAccount(ctx.account);
                    return c > 0 ? String.valueOf(c) : null;
                },
                ctx -> {
                    Activity act = Utils.getCurrentActivity();
                    if (act == null || act.isFinishing()) return;
                    MessageBookmarksSheet.show(act, ctx.account, 0L, 0L, entry ->
                            MessageMenuHooks.openChatAtMessage(null, entry.dialogId, entry.topicId, entry.messageId), null);
                }));

        list.add(new MainMenuAction(
                MenuHubConfig.MAIN_VAULT, -84, MenuHubConfig.GROUP_MAIN_TOOLS, Keys.Vault,
                new String[]{"msg_archive", "msg_saved", "msg_log", "msg_delete"},
                null, UiVectorIcons.ICON_VAULT, 0xFFEF4444,
                ctx -> ShowDeletedMessages.isVaultMenuAvailable(),
                null, null,
                ctx -> {
                    Activity act = Utils.getCurrentActivity();
                    if (act == null || act.isFinishing()) return;
                    VaultSheet.show(act, null, null);
                }));

        list.add(new MainMenuAction(
                MenuHubConfig.MAIN_PROXY_SCRAPER, -82, MenuHubConfig.GROUP_MAIN_TOOLS, Keys.ProxyScraper,
                new String[]{"msg_download", "msg_link2", "msg_info"},
                null, UiVectorIcons.ICON_CONNECTIONS, 0xFF10B981,
                ctx -> ProxyScraperConfig.isEnabled(),
                null, null,
                ctx -> {
                    Activity act = Utils.getCurrentActivity();
                    if (act == null || act.isFinishing()) return;
                    ProxyScraperSheet.show(act, null);
                }));

        // 2. Privacy & Mode Toggles
        list.add(new MainMenuAction(
                MenuHubConfig.MAIN_DND, -88, MenuHubConfig.GROUP_MAIN_PRIVACY, Keys.NotificationGuardDndNow,
                new String[]{"msg_mute", "notifications_off", "msg_silent"},
                ctx -> NotificationGuardConfig.isDndActive()
                        ? new String[]{"msg_unmute", "notifications_on", "msg_mute"}
                        : new String[]{"msg_mute", "notifications_off", "msg_silent"},
                UiVectorIcons.ICON_VAULT, 0xFFEF4444,
                ctx -> true,
                ctx -> Translator.get(NotificationGuardConfig.isDndActive()
                        ? Keys.NotificationGuardDndTurnOff
                        : Keys.NotificationGuardDndTurnOn),
                ctx -> NotificationGuardConfig.isDndActive() ? Translator.get(Keys.CopyAttrOn) : null,
                ctx -> NotificationGuardHooks.toggleDndFromMenu()));

        list.add(new MainMenuAction(
                MenuHubConfig.MAIN_GHOST_MODE, -86, MenuHubConfig.GROUP_MAIN_PRIVACY, Keys.GhostModeSettings,
                new String[]{"msg_stories_stealth", "msg_stories_stealth2", "msg_mask", "msg_secret"},
                null, UiVectorIcons.ICON_GHOST, 0xFF8B6BFF,
                ctx -> GhostPolicy.isAnyGhostConfigured(),
                null,
                ctx -> Translator.get(GhostConfig.isMasterPaused() ? Keys.CopyAttrOff : Keys.CopyAttrOn),
                ctx -> {
                    boolean nowActive = GhostConfig.toggleMasterQuick();
                    MainThread.post(() -> {
                        Context c = Utils.getCurrentActivity();
                        if (c != null) {
                            Toast.makeText(c,
                                    Translator.get(nowActive ? Keys.GhostModeEnabled : Keys.GhostModePaused),
                                    Toast.LENGTH_SHORT).show();
                        }
                    });
                }));

        list.add(new MainMenuAction(
                MenuHubConfig.MAIN_HIDDEN_CHATS, -85, MenuHubConfig.GROUP_MAIN_PRIVACY, Keys.HiddenChats,
                new String[]{"msg_secret", "msg_archive", "msg_info"},
                null, UiVectorIcons.ICON_VAULT, 0xFF6366F1,
                ctx -> HiddenChatsConfig.isEnabled() && !HiddenChatsConfig.isStealthHiddenInSettings(),
                null, null,
                ctx -> HiddenChatsHooks.openVaultWithAuth(Utils.getCurrentActivity())));

        ACTIONS = Collections.unmodifiableList(list);
        Map<String, MainMenuAction> byId = new LinkedHashMap<>();
        for (MainMenuAction a : list) {
            byId.put(a.id, a);
        }
        ACTION_BY_ID = Collections.unmodifiableMap(byId);
    }

    private MainMenuHubHooks() {}

    public static List<MainMenuAction> getRegisteredActions() {
        return ACTIONS;
    }

    public static void init() {
        HideBottomBarTabs.initOverflowMenuHook();
    }

    public static void injectIntoItemOptions(
            Object dialogsActivity,
            Object itemOptions,
            String addGapMethod,
            Method addIconItemMethod) {
        if (itemOptions == null || addIconItemMethod == null) return;
        try {
            MainMenuContext ctx = new MainMenuContext(dialogsActivity, UserConfig.getSelectedAccount());
            MenuHubConfig.State hubState = MenuHubConfig.load();
            List<String> availableIds = new ArrayList<>();
            for (MainMenuAction action : resolveAvailableActionsForContext(ctx, hubState)) {
                availableIds.add(action.id);
            }

            MenuHubConfig.RoutingResult routing =
                    MenuHubConfig.resolveMainRouting(hubState, availableIds);
            if (routing.directIds.isEmpty() && !routing.showHubEntry) {
                return;
            }

            LinearLayout container = PopupMenuStyler.findItemOptionsContainer(itemOptions);
            if (addGapMethod != null && !addGapMethod.isEmpty()
                    && (container == null || PopupMenuStyler.hasVisibleChildNeedingGapBefore(container))) {
                ReflectHelper.callMethod(itemOptions, addGapMethod);
            }

            for (String directId : routing.directIds) {
                MainMenuAction action = ACTION_BY_ID.get(directId);
                if (action == null) continue;
                int iconRes = resolveActionIcon(action.resolveIconNames(ctx));
                String label = action.resolveLabel(ctx);
                invokeAddIconItem(itemOptions, addIconItemMethod, iconRes, label, () ->
                        MainThread.post(() -> {
                            try {
                                action.executor.accept(ctx);
                            } catch (Throwable t) {
                                Logger.e(t);
                            }
                        }));
                if (MenuHubConfig.MAIN_TELEVIP_SETTINGS.equals(directId)) {
                    LinearLayout addedContainer = PopupMenuStyler.findItemOptionsContainer(itemOptions);
                    if (addedContainer != null && addedContainer.getChildCount() > 0) {
                        PopupMenuStyler.applySubItemGhostIcon(
                                addedContainer.getChildAt(addedContainer.getChildCount() - 1));
                    }
                }
            }

            if (routing.showHubEntry) {
                int activeCount = routing.directIds.size() + routing.hubIds.size();
                int subtextCount = activeCount > 0 ? activeCount : routing.hiddenIds.size();
                String subtext = PopupMenuOrdering.formatHubSubtext(
                        Translator.get(Keys.MenuHubToolsCount), subtextCount, "tools");
                int hubIcon = resolveActionIcon(new String[]{"msg_list", "msg_settings", "msg_info"});
                invokeAddIconItem(itemOptions, addIconItemMethod, hubIcon, PopupMenuStyler.HUB_BRAND_TITLE,
                        () -> MainThread.post(() -> openHubSheet(ctx)));
                LinearLayout afterContainer = PopupMenuStyler.findItemOptionsContainer(itemOptions);
                if (afterContainer != null && afterContainer.getChildCount() > 0) {
                    PopupMenuStyler.decorateHubSubItem(
                            afterContainer.getChildAt(afterContainer.getChildCount() - 1),
                            PopupMenuStyler.HUB_BRAND_TITLE,
                            subtext);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static void invokeAddIconItem(
            Object itemOptions, Method addIconItemMethod, int iconRes, CharSequence label, Runnable action)
            throws Throwable {
        Class<?>[] pt = addIconItemMethod.getParameterTypes();
        if (pt.length == 3) {
            addIconItemMethod.invoke(itemOptions, iconRes, label, action);
        } else if (pt[2] == Runnable.class) {
            addIconItemMethod.invoke(itemOptions, iconRes, label, action, false);
        } else {
            addIconItemMethod.invoke(itemOptions, iconRes, label, false, action);
        }
    }

    private static void openHubSheet(MainMenuContext ctx) {
        Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        final MenuHubConfig.State[] hubHolder = { MenuHubConfig.load() };
        List<MainMenuAction> available = resolveAvailableActionsForContext(ctx, hubHolder[0]);
        if (available.isEmpty()) return;

        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            final boolean[] editMode = { false };
            final Map<String, Boolean> expandState = new LinkedHashMap<>();

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    PopupMenuStyler.HUB_BRAND_TITLE,
                    Translator.get(Keys.MenuHubTabMain),
                    0.82f, 600);

            renderMainHub(activity, sheet, p, mediumTf, rtl, ctx, hubHolder, editMode, expandState, false);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static List<MainMenuAction> resolveAvailableActionsForContext(
            MainMenuContext ctx, MenuHubConfig.State hubState) {
        List<String> orderedIds = MenuHubConfig.getOrderedMainIds(hubState);
        List<MainMenuAction> out = new ArrayList<>(orderedIds.size());
        for (String id : orderedIds) {
            MainMenuAction action = ACTION_BY_ID.get(id);
            if (action == null) continue;
            try {
                if (action.isAvailable.test(ctx)) {
                    out.add(action);
                }
            } catch (Throwable ignored) {}
        }
        return out;
    }

    private static void renderMainHub(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            MainMenuContext ctx,
            MenuHubConfig.State[] hubHolder,
            boolean[] editMode,
            Map<String, Boolean> expandState,
            boolean isReRender) {
        int savedScrollY = isReRender ? sheet.getActiveScrollY() : 0;
        sheet.content.removeAllViews();

        final Runnable rerender = () -> renderMainHub(
                activity, sheet, p, mediumTf, rtl, ctx, hubHolder, editMode, expandState, true);

        MenuHubSheetUi.configureEditHeader(
                sheet, p,
                Translator.get(Keys.MenuHubTabMain),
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
                    () -> hubHolder[0].mainMenuMode,
                    idx -> {
                        hubHolder[0].mainMenuMode = idx;
                        MenuHubConfig.save(hubHolder[0]);
                    },
                    () -> MenuHubConfig.countMainCustomizations(hubHolder[0]) > 0,
                    () -> {
                        MenuHubConfig.resetMainCustomizations(hubHolder[0]);
                        MenuHubConfig.save(hubHolder[0]);
                        rerender.run();
                    });
            hasContentAbove = true;
        }

        List<MainMenuAction> available = resolveAvailableActionsForContext(ctx, hubHolder[0]);
        List<MainMenuAction> active = new ArrayList<>();
        List<String> visibleIds = new ArrayList<>();
        List<MainMenuAction> hidden = new ArrayList<>();
        for (MainMenuAction a : available) {
            if (MenuHubConfig.isMainHidden(hubHolder[0], a.id)) {
                hidden.add(a);
            } else {
                active.add(a);
                visibleIds.add(a.id);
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
                final MainMenuAction action = active.get(i);
                actionItems.add(MenuHubSheetUi.HubActionItem.builder(action.resolveLabel(ctx), action.accentColor)
                        .badge(action.resolveBadge(ctx))
                        .icons(action.resolveIconNames(ctx), action.vectorIcon)
                        .brandGhost(MenuHubConfig.MAIN_TELEVIP_SETTINGS.equals(action.id))
                        .pinning(
                                () -> MenuHubConfig.isMainPinned(hubHolder[0], action.id),
                                () -> {
                                    boolean nowPinned = MenuHubConfig.toggleMainPin(hubHolder[0], action.id);
                                    MenuHubConfig.save(hubHolder[0]);
                                    if (syncReset[0] != null) syncReset[0].run();
                                    return nowPinned;
                                })
                        .onHide(editMode[0] ? () -> {
                            MenuHubConfig.setMainHidden(hubHolder[0], action.id, true);
                            MenuHubConfig.save(hubHolder[0]);
                            rerender.run();
                        } : null)
                        .reorder(
                                i > 0,
                                i + 1 < active.size(),
                                editMode[0] ? () -> {
                                    if (MenuHubConfig.moveMainItem(hubHolder[0], visibleIds, action.id, -1)) {
                                        MenuHubConfig.save(hubHolder[0]);
                                        rerender.run();
                                    }
                                } : null,
                                editMode[0] ? () -> {
                                    if (MenuHubConfig.moveMainItem(hubHolder[0], visibleIds, action.id, 1)) {
                                        MenuHubConfig.save(hubHolder[0]);
                                        rerender.run();
                                    }
                                } : null,
                                editMode[0] ? () -> {
                                    if (MenuHubConfig.moveMainItem(hubHolder[0], visibleIds, action.id, Integer.MIN_VALUE)) {
                                        MenuHubConfig.save(hubHolder[0]);
                                        rerender.run();
                                    }
                                } : null,
                                editMode[0] ? () -> {
                                    if (MenuHubConfig.moveMainItem(hubHolder[0], visibleIds, action.id, Integer.MAX_VALUE)) {
                                        MenuHubConfig.save(hubHolder[0]);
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
            for (MainMenuAction action : hidden) {
                hiddenItems.add(MenuHubSheetUi.HubActionItem.builder(action.resolveLabel(ctx), action.accentColor)
                        .badge(action.resolveBadge(ctx))
                        .icons(action.resolveIconNames(ctx), action.vectorIcon)
                        .brandGhost(MenuHubConfig.MAIN_TELEVIP_SETTINGS.equals(action.id))
                        .onRestore(editMode[0] ? () -> {
                            MenuHubConfig.setMainHidden(hubHolder[0], action.id, false);
                            MenuHubConfig.save(hubHolder[0]);
                            rerender.run();
                        } : null)
                        .onClick(() -> action.executor.accept(ctx))
                        .build());
            }
            MenuHubSheetUi.addInlineDisabledSection(
                    activity, sheet, p, mediumTf, rtl, card,
                    "main_" + (editMode[0] ? "edit" : "normal"),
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

    private static int resolveActionIcon(String[] names) {
        int res = names != null ? TelegramDrawableResolver.resolveDrawableId(names) : 0;
        return res != 0 ? res : TelegramDrawableResolver.getIconSettings();
    }
}
