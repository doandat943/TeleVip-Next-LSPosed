package com.magiii.televipnext.features.menus;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Toast;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.features.chats.MarkAllReadSheet;
import com.magiii.televipnext.features.chats.automation.NotificationGuardConfig;
import com.magiii.televipnext.features.chats.automation.NotificationGuardHooks;
import com.magiii.televipnext.features.connections.proxy.ProxyScraperConfig;
import com.magiii.televipnext.features.ghost.GhostConfig;
import com.magiii.televipnext.features.ghost.GhostPolicy;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsHooks;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksSheet;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore;
import com.magiii.televipnext.features.messages.menu.MessageMenuHooks;
import com.magiii.televipnext.features.privacy.screenprivacy.ScreenPrivacyConfig;
import com.magiii.televipnext.features.privacy.screenprivacy.ScreenPrivacyHooks;
import com.magiii.televipnext.features.ui.chatlist.HideBottomBarTabs;
import com.magiii.televipnext.features.ui.declutter.AlwaysShowProxy;
import com.magiii.televipnext.features.vault.ui.VaultSheet;
import com.magiii.televipnext.settings.ModuleEntryStealth;
import com.magiii.televipnext.settings.SettingsController;
import com.magiii.televipnext.settings.SettingsManager;
import com.magiii.televipnext.settings.sheets.ProxyScraperSheet;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Unified orchestrator for {@code DialogsActivity}'s {@code ⋮} overflow menu ({@code ItemOptions}).
 * Manages both TeleVip Next tools and dynamically captured Telegram native entries through
 * {@link MenuHubConfig.Scope#MAIN}.
 */
public final class MainMenuHubHooks {

    /** Signed-byte menu ID (-90..-82) with zero collision against Chat (-128..-104). */
    public static final int ID_MAIN_MENU_HUB = -90;

    private static final ThreadLocal<Boolean> IN_TELEVIP_INJECT = new ThreadLocal<>();
    private static final ThreadLocal<List<RawCapturedItem>> CAPTURED_BUFFER = new ThreadLocal<>();

    private static final class RawCapturedItem {
        final int iconRes;
        final String label;
        final View view;
        final Runnable action;

        RawCapturedItem(int iconRes, String label, View view, Runnable action) {
            this.iconRes = iconRes;
            this.label = label;
            this.view = view;
            this.action = action;
        }
    }

    public static final class CapturedMainNative {
        public final String id;
        public final String label;
        public final int iconRes;
        public final String iconName;
        public final Drawable drawable;
        public final View view;
        public final Runnable action;

        public CapturedMainNative(
                String id,
                String label,
                int iconRes,
                String iconName,
                Drawable drawable,
                View view,
                Runnable action) {
            this.id = id;
            this.label = label != null ? label : "";
            this.iconRes = iconRes;
            this.iconName = iconName != null ? iconName : "";
            this.drawable = drawable;
            this.view = view;
            this.action = action;
        }
    }

    public static final class MainMenuContext {
        public final Object dialogsActivityObj;
        public final int account;
        public final List<CapturedMainNative> liveNativeOptions;

        public MainMenuContext(Object dialogsActivityObj, int account) {
            this(dialogsActivityObj, account, Collections.emptyList());
        }

        public MainMenuContext(
                Object dialogsActivityObj,
                int account,
                List<CapturedMainNative> liveNativeOptions) {
            this.dialogsActivityObj = dialogsActivityObj;
            this.account = account;
            this.liveNativeOptions = liveNativeOptions != null
                    ? Collections.unmodifiableList(new ArrayList<>(liveNativeOptions))
                    : Collections.emptyList();
        }
    }

    public static final class MainMenuAction {
        public final String id;
        public final int menuId;
        public final String titleKey;
        public final int vectorIcon;
        public final int accentColor;
        private final String[] iconNames;
        private final Function<MainMenuContext, String[]> dynamicIconNames;
        public final Predicate<MainMenuContext> isAvailable;
        public final String settingKey;
        public final Predicate<MainMenuContext> canPromptSettings;
        private final Function<MainMenuContext, String> labelResolver;
        private final Function<MainMenuContext, String> badgeResolver;
        public final Consumer<MainMenuContext> executor;

        MainMenuAction(
                String id,
                int menuId,
                String titleKey,
                String[] iconNames,
                Function<MainMenuContext, String[]> dynamicIconNames,
                int vectorIcon,
                int accentColor,
                Predicate<MainMenuContext> isAvailable,
                String settingKey,
                Predicate<MainMenuContext> canPromptSettings,
                Function<MainMenuContext, String> labelResolver,
                Function<MainMenuContext, String> badgeResolver,
                Consumer<MainMenuContext> executor) {
            this.id = id;
            this.menuId = menuId;
            this.titleKey = titleKey;
            this.iconNames = iconNames;
            this.dynamicIconNames = dynamicIconNames;
            this.vectorIcon = vectorIcon;
            this.accentColor = accentColor;
            this.isAvailable = isAvailable;
            this.settingKey = settingKey;
            this.canPromptSettings = canPromptSettings;
            this.labelResolver = labelResolver;
            this.badgeResolver = badgeResolver;
            this.executor = executor;
        }

        public String resolveDisabledSettingKey() {
            if (settingKey == null) return null;
            if (MenuHubConfig.MAIN_VAULT.equals(id)) {
                return ShowDeletedMessages.isVaultMenuAvailable() ? null : settingKey;
            }
            if (MenuHubConfig.MAIN_PROXY_SCRAPER.equals(id)) {
                return ProxyScraperConfig.isEnabled() ? null : settingKey;
            }
            if (MenuHubConfig.MAIN_GHOST_MODE.equals(id)) {
                return GhostPolicy.isAnyGhostConfigured() ? null : settingKey;
            }
            if (MenuHubConfig.MAIN_HIDDEN_CHATS.equals(id)) {
                return HiddenChatsConfig.isEnabled() ? null : settingKey;
            }
            return null;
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

        list.add(new MainMenuAction(
                MenuHubConfig.MAIN_TELEVIP_SETTINGS, -89, Keys.SettingsTitle,
                null,
                null, UiVectorIcons.ICON_UI, 0xFF3B82F6,
                ctx -> true,
                null, null,
                null, null,
                ctx -> {
                    SettingsController controller = SettingsManager.getSettingsController();
                    if (controller != null) {
                        MainThread.post(controller::openView);
                    }
                }));

        list.add(new MainMenuAction(
                MenuHubConfig.MAIN_PROXY, -87, Keys.MenuHubMainProxy,
                new String[]{"msg_shield", "msg_settings", "msg_info"},
                null, UiVectorIcons.ICON_CONNECTIONS, 0xFF0EA5E9,
                ctx -> true,
                null, null,
                null, null,
                ctx -> AlwaysShowProxy.openProxyList(ctx.dialogsActivityObj)));

        list.add(new MainMenuAction(
                MenuHubConfig.MAIN_BOOKMARKS, -83, Keys.Bookmarks,
                new String[]{"msg_fave", "msg_saved", "msg_pin"},
                null, UiVectorIcons.ICON_MESSAGES, 0xFFEC4899,
                ctx -> {
                    MenuHubConfig.State cfg = MenuHubConfig.load();
                    return !MenuHubConfig.isHidden(cfg, MenuHubConfig.Scope.MESSAGE, MenuHubConfig.MSG_BOOKMARK)
                            || !MenuHubConfig.isHidden(cfg, MenuHubConfig.Scope.MESSAGE, MenuHubConfig.MSG_READING_CHECKPOINT)
                            || MessageBookmarksStore.countVisibleForAccount(ctx.account) > 0;
                },
                null, null,
                null,
                ctx -> {
                    int c = MessageBookmarksStore.countVisibleForAccount(ctx.account);
                    return c > 0 ? String.valueOf(c) : null;
                },
                ctx -> {
                    Activity act = Utils.getCurrentActivity();
                    if (act == null || act.isFinishing()) return;
                    MessageBookmarksSheet.show(act, ctx.account, 0L, 0L, (entry, checkpoint) -> {
                        if (checkpoint) {
                            MessageMenuHooks.jumpToReadingCheckpoint(null, entry);
                        } else {
                            MessageMenuHooks.openChatAtMessage(null, entry.dialogId, entry.topicId, entry.messageId);
                        }
                    }, null);
                }));

        list.add(new MainMenuAction(
                MenuHubConfig.MAIN_VAULT, -84, Keys.Vault,
                new String[]{"msg_archive", "msg_saved", "msg_log", "msg_delete"},
                null, UiVectorIcons.ICON_VAULT, 0xFFEF4444,
                ctx -> ShowDeletedMessages.isVaultMenuAvailable(),
                Keys.DeletedMessages,
                ctx -> !ShowDeletedMessages.isVaultMenuAvailable(),
                null, null,
                ctx -> {
                    Activity act = Utils.getCurrentActivity();
                    if (act == null || act.isFinishing()) return;
                    VaultSheet.show(act, null, null);
                }));

        list.add(new MainMenuAction(
                MenuHubConfig.MAIN_PROXY_SCRAPER, -82, Keys.ProxyScraper,
                new String[]{"msg_download", "msg_link2", "msg_info"},
                null, UiVectorIcons.ICON_CONNECTIONS, 0xFF10B981,
                ctx -> ProxyScraperConfig.isEnabled(),
                Keys.ProxyScraper,
                ctx -> !ProxyScraperConfig.isEnabled(),
                null, null,
                ctx -> {
                    Activity act = Utils.getCurrentActivity();
                    if (act == null || act.isFinishing()) return;
                    ProxyScraperSheet.show(act, null);
                }));

        list.add(new MainMenuAction(
                MenuHubConfig.MAIN_DND, -88, Keys.NotificationGuardDndNow,
                new String[]{"msg_mute", "notifications_off", "msg_silent"},
                ctx -> NotificationGuardConfig.isDndActive()
                        ? new String[]{"msg_unmute", "notifications_on", "msg_mute"}
                        : new String[]{"msg_mute", "notifications_off", "msg_silent"},
                UiVectorIcons.ICON_VAULT, 0xFFEF4444,
                ctx -> true,
                null, null,
                ctx -> Translator.get(NotificationGuardConfig.isDndActive()
                        ? Keys.NotificationGuardDndTurnOff
                        : Keys.NotificationGuardDndTurnOn),
                ctx -> NotificationGuardConfig.isDndActive() ? Translator.get(Keys.CopyAttrOn) : null,
                ctx -> NotificationGuardHooks.toggleDndFromMenu()));

        list.add(new MainMenuAction(
                MenuHubConfig.MAIN_GHOST_MODE, -86, Keys.GhostModeSettings,
                new String[]{"msg_stories_stealth", "msg_stories_stealth2", "msg_mask", "msg_secret"},
                null, UiVectorIcons.ICON_GHOST, 0xFF8B6BFF,
                ctx -> GhostPolicy.isAnyGhostConfigured(),
                Keys.GhostMode,
                ctx -> !GhostPolicy.isAnyGhostConfigured(),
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
                MenuHubConfig.MAIN_HIDDEN_CHATS, -85, Keys.HiddenChats,
                new String[]{"msg_secret", "msg_archive", "msg_info"},
                null, UiVectorIcons.ICON_VAULT, 0xFF6366F1,
                ctx -> HiddenChatsConfig.isEnabled() && !HiddenChatsConfig.isStealthHiddenInSettings(),
                Keys.HiddenChats,
                ctx -> !HiddenChatsConfig.isEnabled(),
                null, null,
                ctx -> HiddenChatsHooks.openVaultWithAuth(Utils.getCurrentActivity())));

        list.add(new MainMenuAction(
                MenuHubConfig.MAIN_SCREEN_PRIVACY, -81, Keys.ScreenPrivacy,
                new String[]{"msg_secret", "msg_stories_stealth", "msg_mask"},
                ctx -> ScreenPrivacyConfig.isActive()
                        ? new String[]{"msg_visible", "msg_info", "msg_secret"}
                        : new String[]{"msg_secret", "msg_stories_stealth", "msg_mask"},
                UiVectorIcons.ICON_GHOST, 0xFF14B8A6,
                ctx -> true,
                null, null,
                ctx -> Translator.get(ScreenPrivacyConfig.isActive()
                        ? Keys.ScreenPrivacyTurnOff
                        : Keys.ScreenPrivacyTurnOn),
                ctx -> ScreenPrivacyConfig.isActive() ? Translator.get(Keys.CopyAttrOn) : null,
                ctx -> ScreenPrivacyHooks.toggleFromMainMenu()));

        list.add(new MainMenuAction(
                MenuHubConfig.MAIN_MARK_ALL_READ, -80, Keys.MarkAllRead,
                new String[]{"msg_markread", "msg_select", "msg_check"},
                null, UiVectorIcons.ICON_MESSAGES, 0xFF0EA5E9,
                ctx -> true,
                null, null,
                null, null,
                ctx -> {
                    Activity act = Utils.getCurrentActivity();
                    if (act == null || act.isFinishing()) return;
                    MarkAllReadSheet.show(act, ctx.account);
                }));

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

    public static boolean isInjectingIntoItemOptions() {
        return Boolean.TRUE.equals(IN_TELEVIP_INJECT.get());
    }

    public static void beginMainOverflowCapture() {
        CAPTURED_BUFFER.set(new ArrayList<>());
    }

    public static void recordCapturedMainNativeItem(
            int iconRes, CharSequence label, View view, Runnable action) {
        List<RawCapturedItem> buf = CAPTURED_BUFFER.get();
        if (buf == null || view == null) return;
        String labelStr = label != null ? label.toString().trim() : PopupMenuStyler.extractSubItemLabel(view);
        if (labelStr.isEmpty()) return;
        buf.add(new RawCapturedItem(iconRes, labelStr, view, action));
    }

    public static void drainCapturedMainNativeItems() {
        CAPTURED_BUFFER.remove();
    }

    public static void injectIntoItemOptions(
            Object dialogsActivity,
            Object itemOptions,
            String addGapMethod,
            Method addIconItemMethod) {
        if (itemOptions == null || addIconItemMethod == null) {
            drainCapturedMainNativeItems();
            return;
        }
        if (ModuleEntryStealth.isHidden()) {
            drainCapturedMainNativeItems();
            return;
        }
        List<RawCapturedItem> rawCaptured = CAPTURED_BUFFER.get();
        CAPTURED_BUFFER.remove();

        try {
            LinearLayout container = PopupMenuStyler.findItemOptionsContainer(itemOptions);
            Context appCtx = container != null ? container.getContext() : Utils.getCurrentActivity();

            List<CapturedMainNative> liveNatives = resolveCapturedNatives(
                    dialogsActivity, container, appCtx, rawCaptured);

            Map<String, MenuHubConfig.KnownNativeMeta> observed = new LinkedHashMap<>();
            List<String> liveNativeIds = new ArrayList<>(liveNatives.size());
            Map<View, String> nativeViewToId = new HashMap<>(liveNatives.size());
            for (CapturedMainNative nat : liveNatives) {
                liveNativeIds.add(nat.id);
                if (nat.view != null) {
                    nativeViewToId.put(nat.view, nat.id);
                }
                observed.put(nat.id, new MenuHubConfig.KnownNativeMeta(nat.label, nat.iconName));
            }

            MenuHubConfig.State hubState = MenuHubConfig.load();
            if (MenuHubConfig.recordKnownNative(hubState, MenuHubConfig.Scope.MAIN, observed)) {
                MenuHubConfig.save(hubState);
            }

            MainMenuContext ctx = new MainMenuContext(
                    dialogsActivity, UserConfig.getSelectedAccount(), liveNatives);

            List<String> liveIds = new ArrayList<>(liveNativeIds);
            for (MainMenuAction action : ACTIONS) {
                try {
                    if (action.isAvailable.test(ctx)) {
                        liveIds.add(action.id);
                    }
                } catch (Throwable ignored) {}
            }
            if (liveIds.isEmpty()) return;

            MenuHubConfig.RoutingResult routing = MenuHubConfig.resolveRouting(
                    hubState, MenuHubConfig.Scope.MAIN, liveIds, liveNativeIds);
            Set<String> directSet = new HashSet<>(routing.directIds);

            for (CapturedMainNative nat : liveNatives) {
                if (nat.view != null && !directSet.contains(nat.id)) {
                    nat.view.setVisibility(View.GONE);
                }
            }

            View dividerView = null;
            View hubView = null;
            Map<View, String> teleVipViewToId = new HashMap<>();

            IN_TELEVIP_INJECT.set(Boolean.TRUE);
            try {
                if (container != null) {
                    int beforeGap = container.getChildCount();
                    if (addGapMethod != null && !addGapMethod.isEmpty()) {
                        try {
                            ReflectHelper.callMethod(itemOptions, addGapMethod);
                        } catch (Throwable ignored) {}
                    }
                    if (container.getChildCount() > beforeGap) {
                        dividerView = container.getChildAt(container.getChildCount() - 1);
                    } else if (beforeGap > 0) {
                        View fallbackGap = PopupMenuStyler.createNativeGapView(container.getChildAt(0));
                        if (fallbackGap != null) {
                            int gapH = AndroidHelpers.dp(container.getContext(), 8);
                            container.addView(fallbackGap, new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, gapH));
                            dividerView = fallbackGap;
                        }
                    }
                }

                for (String directId : routing.directIds) {
                    if (MenuHubConfig.isNativeId(directId)) continue;
                    MainMenuAction action = ACTION_BY_ID.get(directId);
                    if (action == null) continue;
                    int iconRes = resolveActionIcon(action.resolveIconNames(ctx));
                    String label = action.resolveLabel(ctx);
                    int beforeAdd = container != null ? container.getChildCount() : -1;
                    invokeAddIconItem(itemOptions, addIconItemMethod, iconRes, label, () ->
                            MainThread.post(() -> {
                                try {
                                    action.executor.accept(ctx);
                                } catch (Throwable t) {
                                    Logger.e(t);
                                }
                            }));
                    if (container != null && container.getChildCount() > beforeAdd) {
                        View addedView = container.getChildAt(container.getChildCount() - 1);
                        teleVipViewToId.put(addedView, directId);
                        if (MenuHubConfig.MAIN_TELEVIP_SETTINGS.equals(directId)) {
                            PopupMenuStyler.applySubItemGhostIcon(addedView);
                        }
                    }
                }

                if (!routing.isEmpty()) {
                    int hubIcon = resolveActionIcon(new String[]{"msg_list", "msg_settings", "msg_info"});
                    int beforeHub = container != null ? container.getChildCount() : -1;
                    invokeAddIconItem(itemOptions, addIconItemMethod, hubIcon, PopupMenuStyler.HUB_BRAND_TITLE,
                            () -> MainThread.post(() -> openHubSheet(ctx)));
                    if (container != null && container.getChildCount() > beforeHub) {
                        hubView = container.getChildAt(container.getChildCount() - 1);
                        PopupMenuStyler.decorateHubSubItem(
                                hubView, PopupMenuStyler.HUB_BRAND_TITLE, null);
                    }
                }
            } finally {
                IN_TELEVIP_INJECT.remove();
            }

            if (container != null && container.getChildCount() > 0) {
                boolean interleaved = MenuHubConfig.hasInterleavedDirectOrder(routing.directIds);
                int count = container.getChildCount();
                List<PopupMenuOrdering.UnifiedEntry> entries = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    View child = container.getChildAt(i);
                    boolean vis = child.getVisibility() == View.VISIBLE;
                    if (child == dividerView) {
                        entries.add(new PopupMenuOrdering.UnifiedEntry(
                                i, null, PopupMenuOrdering.EntryKind.TELEVIP_DIVIDER, vis));
                    } else if (child == hubView) {
                        entries.add(new PopupMenuOrdering.UnifiedEntry(
                                i, null, PopupMenuOrdering.EntryKind.HUB, vis));
                    } else if (nativeViewToId.containsKey(child)) {
                        entries.add(new PopupMenuOrdering.UnifiedEntry(
                                i, nativeViewToId.get(child), PopupMenuOrdering.EntryKind.NATIVE_ITEM, vis));
                    } else if (teleVipViewToId.containsKey(child)) {
                        entries.add(new PopupMenuOrdering.UnifiedEntry(
                                i, teleVipViewToId.get(child), PopupMenuOrdering.EntryKind.TELEVIP_ITEM, vis));
                    } else if (PopupMenuStyler.isGapView(child)) {
                        entries.add(new PopupMenuOrdering.UnifiedEntry(
                                i, null, PopupMenuOrdering.EntryKind.NATIVE_GAP, vis));
                    } else {
                        entries.add(new PopupMenuOrdering.UnifiedEntry(
                                i, null, PopupMenuOrdering.EntryKind.FIXED_TOP, vis));
                    }
                }

                PopupMenuOrdering.UnifiedOrderPlan plan = PopupMenuOrdering.planUnifiedOrder(
                        entries, routing.directIds, interleaved);
                for (Integer gapIdx : plan.hiddenNativeGapIndices) {
                    if (gapIdx >= 0 && gapIdx < count) {
                        container.getChildAt(gapIdx).setVisibility(View.GONE);
                    }
                }
                if (dividerView != null) {
                    dividerView.setVisibility(plan.showDivider ? View.VISIBLE : View.GONE);
                }
                if (plan.needsReorder) {
                    PopupMenuStyler.reorderLinearLayoutChildren(container, plan.orderedIndices);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static List<CapturedMainNative> resolveCapturedNatives(
            Object dialogsActivity,
            LinearLayout container,
            Context ctx,
            List<RawCapturedItem> rawCaptured) {
        List<CapturedMainNative> result = new ArrayList<>();
        Set<View> seenViews = new HashSet<>();
        Map<String, Integer> seenBaseCounts = new HashMap<>();

        if (rawCaptured != null) {
            for (RawCapturedItem raw : rawCaptured) {
                if (raw.view == null || !seenViews.add(raw.view)) continue;
                String iconName = PopupMenuStyler.resolveResourceEntryName(ctx, raw.iconRes);
                String baseSuffix = !TextUtils.isEmpty(iconName) ? iconName : slugifyLabel(raw.label);
                if (baseSuffix == null) continue;
                int occ = seenBaseCounts.getOrDefault(baseSuffix, 0);
                seenBaseCounts.put(baseSuffix, occ + 1);
                String id = MenuHubConfig.nativeMainId(occ == 0 ? baseSuffix : (baseSuffix + "_" + occ));
                if (id == null) continue;
                Drawable drawable = PopupMenuStyler.extractSubItemDrawable(raw.view);
                Runnable act = raw.action != null
                        ? raw.action
                        : () -> MainThread.post(raw.view::performClick);
                result.add(new CapturedMainNative(
                        id, raw.label, raw.iconRes, iconName, drawable, raw.view, act));
            }
        }

        if (dialogsActivity != null && container != null) {
            try {
                String proxyField = Obfuscate.getFieldName("DialogsActivity", "proxySubItem");
                if (proxyField != null && !proxyField.isEmpty()
                        && ReflectHelper.findFieldIfExists(dialogsActivity.getClass(), proxyField) != null) {
                    Object proxyObj = ReflectHelper.getObjectField(dialogsActivity, proxyField);
                    if (proxyObj instanceof View) {
                        View proxyView = (View) proxyObj;
                        if (proxyView.getParent() == container
                                && proxyView.getVisibility() == View.VISIBLE
                                && seenViews.add(proxyView)) {
                            String label = PopupMenuStyler.extractSubItemLabel(proxyView);
                            if (TextUtils.isEmpty(label)) {
                                label = Translator.get(Keys.MenuHubMainProxy);
                            }
                            int iconRes = PopupMenuStyler.extractSubItemIconRes(proxyView);
                            String iconName = PopupMenuStyler.resolveResourceEntryName(ctx, iconRes);
                            String id = MenuHubConfig.nativeMainId("proxy");
                            Drawable drawable = PopupMenuStyler.extractSubItemDrawable(proxyView);
                            result.add(new CapturedMainNative(
                                    id, label, iconRes, iconName, drawable, proxyView,
                                    () -> MainThread.post(proxyView::performClick)));
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        return result;
    }

    private static String slugifyLabel(String label) {
        if (label == null) return null;
        String slug = label.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        return slug.isEmpty() ? null : slug;
    }

    public static void invokeAddIconItem(
            Object itemOptions, Method addIconItemMethod, int iconRes, CharSequence label, Runnable action)
            throws Throwable {
        Class<?>[] pt = addIconItemMethod.getParameterTypes();
        if (pt.length == 3) {
            addIconItemMethod.invoke(itemOptions, iconRes, label, action);
        } else {
            addIconItemMethod.invoke(itemOptions, iconRes, label, action, false);
        }
    }

    private static void openHubSheet(MainMenuContext ctx) {
        Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        final MenuHubConfig.State[] hubHolder = { MenuHubConfig.load() };

        List<MenuHubSheetUi.UnifiedHubEntry> normalItems = buildNormalEntries(ctx);
        List<MenuHubSheetUi.UnifiedHubEntry> notEnabledItems = buildNotEnabledEntries(ctx);
        if (normalItems.isEmpty() && notEnabledItems.isEmpty()) return;

        List<String> editLiveNativeIds = new ArrayList<>(ctx.liveNativeOptions.size());
        for (CapturedMainNative nat : ctx.liveNativeOptions) {
            editLiveNativeIds.add(nat.id);
        }
        List<MenuHubSheetUi.UnifiedHubEntry> editItems = buildEditEntries(activity, ctx, hubHolder[0]);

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

            MenuHubSheetUi.renderUnifiedHubContent(
                    activity, sheet, p, mediumTf, rtl,
                    Translator.get(Keys.MenuHubTabMain),
                    Translator.get(Keys.MenuHubTabMain),
                    MenuHubConfig.Scope.MAIN,
                    hubHolder, editMode, expandState, false,
                    normalItems, notEnabledItems, editItems, editLiveNativeIds,
                    null, null, null);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static List<MenuHubSheetUi.UnifiedHubEntry> buildNotEnabledEntries(MainMenuContext ctx) {
        List<MenuHubSheetUi.UnifiedHubEntry> out = new ArrayList<>();
        for (MainMenuAction action : ACTIONS) {
            if (action.settingKey == null || action.canPromptSettings == null) continue;
            boolean avail = false;
            boolean prompt = false;
            try {
                avail = action.isAvailable.test(ctx);
                if (!avail) prompt = action.canPromptSettings.test(ctx);
            } catch (Throwable ignored) {}
            if (!prompt) continue;
            out.add(MenuHubSheetUi.UnifiedHubEntry.builder(
                            action.id, Translator.get(action.titleKey), action.accentColor)
                    .disabledSettingKey(action.settingKey)
                    .icons(action.resolveIconNames(ctx), action.vectorIcon)
                    .brandGhost(MenuHubConfig.MAIN_TELEVIP_SETTINGS.equals(action.id))
                    .build());
        }
        return out;
    }

    private static List<MenuHubSheetUi.UnifiedHubEntry> buildNormalEntries(MainMenuContext ctx) {
        List<MenuHubSheetUi.UnifiedHubEntry> out = new ArrayList<>();
        for (CapturedMainNative nat : ctx.liveNativeOptions) {
            out.add(MenuHubSheetUi.UnifiedHubEntry.builder(
                            nat.id, nat.label, MenuHubSheetUi.TELEGRAM_BRAND_BLUE)
                    .directIcon(nat.iconRes)
                    .directDrawable(nat.drawable)
                    .icons(resolveNativeIconNames(nat.id, nat.iconName), UiVectorIcons.ICON_TELEGRAM)
                    .telegramNative(true)
                    .onClick(nat.action)
                    .build());
        }
        for (MainMenuAction action : ACTIONS) {
            boolean avail = false;
            try {
                avail = action.isAvailable.test(ctx);
            } catch (Throwable ignored) {}
            if (!avail) continue;
            out.add(MenuHubSheetUi.UnifiedHubEntry.builder(
                            action.id, action.resolveLabel(ctx), action.accentColor)
                    .badge(action.resolveBadge(ctx))
                    .icons(action.resolveIconNames(ctx), action.vectorIcon)
                    .brandGhost(MenuHubConfig.MAIN_TELEVIP_SETTINGS.equals(action.id))
                    .onClick(() -> action.executor.accept(ctx))
                    .build());
        }
        return out;
    }

    private static List<MenuHubSheetUi.UnifiedHubEntry> buildEditEntries(
            Activity activity, MainMenuContext ctx, MenuHubConfig.State state) {
        List<MenuHubSheetUi.UnifiedHubEntry> out = new ArrayList<>();
        Map<String, CapturedMainNative> liveById = new LinkedHashMap<>();
        for (CapturedMainNative nat : ctx.liveNativeOptions) {
            liveById.put(nat.id, nat);
        }

        LinkedHashSet<String> allNativeIds = new LinkedHashSet<>(liveById.keySet());
        allNativeIds.addAll(state.main.knownNative.keySet());
        for (String k : state.main.pinOverrides.keySet()) {
            if (MenuHubConfig.isNativeId(k)) allNativeIds.add(k);
        }
        for (String k : state.main.hiddenOverrides.keySet()) {
            if (MenuHubConfig.isNativeId(k)) allNativeIds.add(k);
        }

        for (String id : allNativeIds) {
            CapturedMainNative live = liveById.get(id);
            MenuHubConfig.KnownNativeMeta meta = state.main.knownNative.get(id);
            String label = live != null && !TextUtils.isEmpty(live.label)
                    ? live.label
                    : (meta != null && !TextUtils.isEmpty(meta.label)
                            ? meta.label
                            : id.substring(MenuHubConfig.NATIVE_MAIN_PREFIX.length()));
            String iconName = live != null && !TextUtils.isEmpty(live.iconName)
                    ? live.iconName
                    : (meta != null ? meta.iconName : "");
            int iconRes = live != null ? live.iconRes : 0;
            Drawable drawable = live != null ? live.drawable : null;
            out.add(MenuHubSheetUi.UnifiedHubEntry.builder(
                            id, label, MenuHubSheetUi.TELEGRAM_BRAND_BLUE)
                    .directIcon(iconRes)
                    .directDrawable(drawable)
                    .icons(resolveNativeIconNames(id, iconName), UiVectorIcons.ICON_TELEGRAM)
                    .telegramNative(true)
                    .build());
        }

        // Edit mode includes ALL 8 TeleVip actions regardless of isAvailable
        for (MainMenuAction action : ACTIONS) {
            out.add(MenuHubSheetUi.UnifiedHubEntry.builder(
                            action.id, Translator.get(action.titleKey), action.accentColor)
                    .disabledSettingKey(action.resolveDisabledSettingKey())
                    .icons(action.resolveIconNames(ctx), action.vectorIcon)
                    .brandGhost(MenuHubConfig.MAIN_TELEVIP_SETTINGS.equals(action.id))
                    .build());
        }
        return out;
    }

    private static String[] resolveNativeIconNames(String id, String iconName) {
        if (!TextUtils.isEmpty(iconName)) {
            return new String[]{iconName, "msg_info"};
        }
        if (id != null && id.startsWith(MenuHubConfig.NATIVE_MAIN_PREFIX)) {
            String suffix = id.substring(MenuHubConfig.NATIVE_MAIN_PREFIX.length());
            if ("proxy".equals(suffix)) return new String[]{"msg_shield", "msg_settings"};
            if (!suffix.isEmpty()) return new String[]{suffix, "msg_info"};
        }
        return new String[]{"msg_info"};
    }

    private static int resolveActionIcon(String[] names) {
        int res = names != null ? TelegramDrawableResolver.resolveDrawableId(names) : 0;
        return res != 0 ? res : TelegramDrawableResolver.getIconSettings();
    }
}
