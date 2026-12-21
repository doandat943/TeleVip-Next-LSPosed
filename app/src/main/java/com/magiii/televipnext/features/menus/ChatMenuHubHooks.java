package com.magiii.televipnext.features.menus;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.features.ai.hooks.AiChatCatchupHooks;
import com.magiii.televipnext.features.chats.export.ChatHistoryExporter;
import com.magiii.televipnext.features.chats.ChatNavigationHelper;
import com.magiii.televipnext.features.chats.ChatSenderSearchHelper;
import com.magiii.televipnext.features.chats.ChatComposerHooks;
import com.magiii.televipnext.features.chats.GroupSelfMessageDeleter;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.ghost.GhostActions;
import com.magiii.televipnext.features.ghost.GhostChatMenu;
import com.magiii.televipnext.features.ghost.GhostPolicy;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsHooks;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore;
import com.magiii.televipnext.features.messages.menu.MessageMenuHooks;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.features.translator.ComposeTranslateHooks;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.features.translator.TranslatorHooks;
import com.magiii.televipnext.features.ui.wallpaper.PerChatWallpaperSheet;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import com.magiii.televipnext.core.utils.MainThread;
/**
 * Unified orchestrator for {@code ChatActivity}'s {@code ⋮} overflow menu.
 * Replaces 11 separate {@code createView} / {@code onItemClick} hook sites with one registry,
 * one single signed-byte hub entry ({@link #ID_CHAT_MENU_HUB}), optional pinned direct entries,
 * and {@link ChatToolsHubSheet}.
 */
public final class ChatMenuHubHooks {

    /**
     * Signed-byte menu ID (-128..-2) for R8 {@code ActionBarMenuItem$Item.id} narrowing compatibility.
     */
    public static final int ID_CHAT_MENU_HUB = -128;
    public static final int ID_CHAT_MENU_DIVIDER = PopupMenuStyler.ID_TELEVIP_MENU_DIVIDER;

    public static final class ChatMenuContext {
        public final Object chatActivityObj;
        public final ChatActivity chat;
        public final int account;
        public final long dialogId;

        public ChatMenuContext(Object chatActivityObj, ChatActivity chat, int account, long dialogId) {
            this.chatActivityObj = chatActivityObj;
            this.chat = chat;
            this.account = account;
            this.dialogId = dialogId;
        }
    }

    public static final class ChatMenuAction {
        public final String id;
        public final int menuId;
        public final String group;
        public final String titleKey;
        public final int vectorIcon;
        public final int accentColor;
        public final boolean danger;
        private final String[] iconNames;
        private final Function<ChatMenuContext, String[]> dynamicIconNames;
        public final Predicate<ChatMenuContext> isAvailable;
        private final Function<ChatMenuContext, String> labelResolver;
        private final Function<ChatMenuContext, String> badgeResolver;
        public final Consumer<ChatMenuContext> executor;

        ChatMenuAction(
                String id,
                int menuId,
                String group,
                String titleKey,
                String[] iconNames,
                Function<ChatMenuContext, String[]> dynamicIconNames,
                int vectorIcon,
                int accentColor,
                Predicate<ChatMenuContext> isAvailable,
                Function<ChatMenuContext, String> labelResolver,
                Function<ChatMenuContext, String> badgeResolver,
                Consumer<ChatMenuContext> executor) {
            this(id, menuId, group, titleKey, iconNames, dynamicIconNames,
                    vectorIcon, accentColor, false, isAvailable, labelResolver, badgeResolver, executor);
        }

        ChatMenuAction(
                String id,
                int menuId,
                String group,
                String titleKey,
                String[] iconNames,
                Function<ChatMenuContext, String[]> dynamicIconNames,
                int vectorIcon,
                int accentColor,
                boolean danger,
                Predicate<ChatMenuContext> isAvailable,
                Function<ChatMenuContext, String> labelResolver,
                Function<ChatMenuContext, String> badgeResolver,
                Consumer<ChatMenuContext> executor) {
            this.id = id;
            this.menuId = menuId;
            this.group = group;
            this.titleKey = titleKey;
            this.iconNames = iconNames;
            this.dynamicIconNames = dynamicIconNames;
            this.vectorIcon = vectorIcon;
            this.accentColor = accentColor;
            this.danger = danger;
            this.isAvailable = isAvailable;
            this.labelResolver = labelResolver;
            this.badgeResolver = badgeResolver;
            this.executor = executor;
        }

        public String resolveLabel(ChatMenuContext ctx) {
            if (labelResolver != null) {
                String v = labelResolver.apply(ctx);
                if (v != null && !v.isEmpty()) return v;
            }
            return Translator.get(titleKey);
        }

        public String resolveBadge(ChatMenuContext ctx) {
            return badgeResolver != null ? badgeResolver.apply(ctx) : null;
        }

        public String[] resolveIconNames(ChatMenuContext ctx) {
            if (dynamicIconNames != null) {
                String[] dyn = dynamicIconNames.apply(ctx);
                if (dyn != null && dyn.length > 0) return dyn;
            }
            return iconNames;
        }
    }

    private static final List<ChatMenuAction> ACTIONS;
    private static final Map<String, ChatMenuAction> ACTION_BY_ID;
    private static final Map<Integer, ChatMenuAction> ACTION_BY_MENU_ID;

    static {
        List<ChatMenuAction> list = new ArrayList<>();

        // 1. Privacy & Status
        list.add(new ChatMenuAction(
                MenuHubConfig.CHAT_GHOST_MODE, -124, MenuHubConfig.GROUP_CHAT_PRIVACY, Keys.GhostModeSettings,
                new String[]{"msg_stories_stealth", "msg_stories_stealth2", "msg_mask", "msg_secret", "msg_info"},
                null, UiVectorIcons.ICON_GHOST, 0xFF8B6BFF,
                ctx -> GhostPolicy.shouldShowChatMenuControls(ctx.dialogId),
                null,
                ctx -> GhostChatMenu.resolveHubStatusBadge(ctx.account, ctx.dialogId),
                ctx -> GhostChatMenu.showPerChatGhostDialog(ctx.account, ctx.dialogId)));

        list.add(new ChatMenuAction(
                MenuHubConfig.CHAT_MARK_READ, -123, MenuHubConfig.GROUP_CHAT_PRIVACY, Keys.GhostMarkAsRead,
                new String[]{"msg_markread", "msg_seen", "msg_select"},
                null, UiVectorIcons.ICON_GHOST, 0xFF10B981,
                ctx -> GhostPolicy.shouldShowChatMenuControls(ctx.dialogId)
                        && GhostPolicy.shouldHideRead(ctx.account, ctx.dialogId),
                null, null,
                ctx -> GhostChatMenu.triggerManualMarkRead(ctx.account, ctx.dialogId)));

        list.add(new ChatMenuAction(
                MenuHubConfig.CHAT_HIDE_CHAT, -126, MenuHubConfig.GROUP_CHAT_PRIVACY, Keys.HiddenChatsHideAction,
                new String[]{"msg_secret", "msg_archive", "msg_info"},
                ctx -> HiddenChatsConfig.isHidden(ctx.account, ctx.dialogId)
                        ? new String[]{"msg_unarchive", "msg_archive", "msg_info"}
                        : new String[]{"msg_secret", "msg_archive", "msg_info"},
                UiVectorIcons.ICON_VAULT, 0xFF6366F1,
                ctx -> HiddenChatsConfig.isEnabled(),
                ctx -> Translator.get(HiddenChatsConfig.isHidden(ctx.account, ctx.dialogId)
                        ? Keys.HiddenChatsUnhideAction : Keys.HiddenChatsHideAction),
                null,
                ctx -> HiddenChatsHooks.toggleHideChatFromMenu(ctx.chatActivityObj)));

        list.add(new ChatMenuAction(
                MenuHubConfig.CHAT_FAKE_TYPING, -106, MenuHubConfig.GROUP_CHAT_PRIVACY, Keys.ChatComposerFakeTyping,
                new String[]{"msg_edit", "msg_input_attach"},
                null, UiVectorIcons.ICON_MESSAGES, 0xFFF59E0B,
                ctx -> ctx.dialogId != 0L,
                ctx -> Translator.get(GhostActions.isFakeTypingActive(ctx.account, ctx.dialogId)
                        ? Keys.ChatComposerStopFakeTyping : Keys.ChatComposerStartFakeTyping),
                ctx -> GhostActions.isFakeTypingActive(ctx.account, ctx.dialogId)
                        ? Translator.get(Keys.CopyAttrOn) : null,
                ctx -> ChatComposerHooks.toggleFakeTypingForChat(ctx.account, ctx.dialogId)));

        // 2. Navigation
        list.add(new ChatMenuAction(
                MenuHubConfig.CHAT_TO_BEGINNING, -117, MenuHubConfig.GROUP_CHAT_NAVIGATION, Keys.ToTheBeginning,
                new String[]{"msg_go_up"},
                null, UiVectorIcons.ICON_MESSAGES, 0xFF3B82F6,
                ctx -> ChatNavigationHelper.isToBeginningSupported(),
                null, null,
                ctx -> ChatNavigationHelper.jumpToBeginning(ctx.chatActivityObj)));

        list.add(new ChatMenuAction(
                MenuHubConfig.CHAT_TO_MESSAGE, -118, MenuHubConfig.GROUP_CHAT_NAVIGATION, Keys.ToTheMessage,
                new String[]{"player_new_order", "msg_go_up", "msg_search"},
                null, UiVectorIcons.ICON_MESSAGES, 0xFF3B82F6,
                ctx -> ChatNavigationHelper.isNavigationSupported(),
                null, null,
                ctx -> ChatNavigationHelper.promptJumpToMessage(ctx.chatActivityObj)));

        list.add(new ChatMenuAction(
                MenuHubConfig.CHAT_MY_MESSAGES, -109, MenuHubConfig.GROUP_CHAT_NAVIGATION, Keys.ChatComposerMyMessages,
                new String[]{"msg_search", "ic_ab_search"},
                null, UiVectorIcons.ICON_MESSAGES, 0xFF0EA5E9,
                ctx -> ctx.dialogId < 0L,
                null, null,
                ctx -> ChatComposerHooks.triggerMyMessagesSearch(ctx.chatActivityObj, ctx.account)));

        list.add(new ChatMenuAction(
                MenuHubConfig.CHAT_SEARCH_BY_SENDER, -104, MenuHubConfig.GROUP_CHAT_NAVIGATION, Keys.SearchBySenderTitle,
                new String[]{"msg_contacts", "msg_search", "ic_ab_search"},
                null, UiVectorIcons.ICON_MESSAGES, 0xFF06B6D4,
                ctx -> ctx.dialogId < 0L,
                null, null,
                ctx -> ChatSenderSearchHelper.showSenderPickerSheet(ctx.chatActivityObj, ctx.account, ctx.dialogId)));

        list.add(new ChatMenuAction(
                MenuHubConfig.CHAT_LINKED_CHANNEL, -112, MenuHubConfig.GROUP_CHAT_NAVIGATION, Keys.GoToLinkedChannel,
                new String[]{"msg_channel", "msg_link2", "msg_go_up"},
                null, UiVectorIcons.ICON_TELEGRAM, 0xFF3B82F6,
                ctx -> ChatNavigationHelper.isLinkedChannelSupported()
                        && ChatNavigationHelper.resolveLinkedChatId(ctx.chatActivityObj, ctx.account, ctx.dialogId) != 0L,
                null, null,
                ctx -> ChatNavigationHelper.openLinkedChannel(ctx.chatActivityObj)));

        // 3. Tools & Data
        list.add(new ChatMenuAction(
                MenuHubConfig.CHAT_AI_CATCHUP, -115, MenuHubConfig.GROUP_CHAT_TOOLS, Keys.AiCatchupTitle,
                new String[]{"msg_summary", "msg_stars", "msg_info"},
                null, UiVectorIcons.ICON_SPARKLES, 0xFFA855F7,
                ctx -> AiChatCatchupHooks.isCatchupAvailable(ctx.account, ctx.dialogId),
                null, null,
                ctx -> AiChatCatchupHooks.openCatchupForChat(ctx.chatActivityObj, ctx.account, ctx.dialogId)));

        list.add(new ChatMenuAction(
                MenuHubConfig.CHAT_TRANSLATE_DRAFT, -116, MenuHubConfig.GROUP_CHAT_TOOLS, Keys.TranslatorChatSheetTitle,
                new String[]{"msg_translate", "msg_language", "msg_edit"},
                null, UiVectorIcons.ICON_LANGUAGE, 0xFF785CF6,
                ctx -> ComposeTranslateHooks.isTranslateDraftAvailable(ctx.account, ctx.dialogId),
                null, null,
                ctx -> ComposeTranslateHooks.openOutgoingTranslateForChat(ctx.chatActivityObj, ctx.account, ctx.dialogId)));

        list.add(new ChatMenuAction(
                MenuHubConfig.CHAT_BUBBLE_TRANSLATE, -125, MenuHubConfig.GROUP_CHAT_TOOLS, Keys.BubbleTranslate,
                new String[]{"msg_translate", "msg_language"},
                null, UiVectorIcons.ICON_LANGUAGE, 0xFF0EA5E9,
                ctx -> ctx.dialogId != 0L,
                null,
                ctx -> Translator.get(TranslatorConfig.isBubbleFeatureActive() ? Keys.CopyAttrOn : Keys.CopyAttrOff),
                ChatMenuHubHooks::toggleBubbleTranslateFromMenu));

        list.add(new ChatMenuAction(
                MenuHubConfig.CHAT_BOOKMARKS, -114, MenuHubConfig.GROUP_CHAT_TOOLS, Keys.Bookmarks,
                new String[]{"msg_fave", "msg_saved", "msg_pin"},
                null, UiVectorIcons.ICON_MESSAGES, 0xFFEC4899,
                ctx -> {
                    MenuHubConfig.State cfg = MenuHubConfig.load();
                    long topicId = ctx.chatActivityObj != null ? new ChatActivity(ctx.chatActivityObj).getTopicId() : 0L;
                    return !MenuHubConfig.isMessageHidden(cfg, MenuHubConfig.MSG_BOOKMARK)
                            || !MenuHubConfig.isMessageHidden(cfg, MenuHubConfig.MSG_READING_CHECKPOINT)
                            || MessageBookmarksStore.countForChat(ctx.account, ctx.dialogId, topicId) > 0;
                },
                null,
                ctx -> {
                    long topicId = ctx.chatActivityObj != null ? new ChatActivity(ctx.chatActivityObj).getTopicId() : 0L;
                    int c = MessageBookmarksStore.countForChat(ctx.account, ctx.dialogId, topicId);
                    return c > 0 ? String.valueOf(c) : null;
                },
                ctx -> MessageMenuHooks.openBookmarksForChat(ctx.chatActivityObj)));

        list.add(new ChatMenuAction(
                MenuHubConfig.CHAT_VAULT, -120, MenuHubConfig.GROUP_CHAT_TOOLS, Keys.Vault,
                new String[]{"msg_archive", "msg_saved", "msg_log", "msg_delete"},
                null, UiVectorIcons.ICON_VAULT, 0xFFEF4444,
                ctx -> ShowDeletedMessages.isVaultMenuAvailable(),
                null, null,
                ctx -> ShowDeletedMessages.openVaultForChat(ctx.chatActivityObj)));

        list.add(new ChatMenuAction(
                MenuHubConfig.CHAT_MESSAGE_FILTERS, -119, MenuHubConfig.GROUP_CHAT_TOOLS, Keys.MessageFilters,
                new String[]{"msg_block", "msg_search", "msg_info"},
                null, UiVectorIcons.ICON_MESSAGES, 0xFF14B8A6,
                ctx -> MessageFilterHooks.isFeatureEnabled(),
                null, null,
                ctx -> MessageFilterHooks.openFilterForChat(ctx.chatActivityObj)));

        list.add(new ChatMenuAction(
                MenuHubConfig.CHAT_EXPORT_HISTORY, -113, MenuHubConfig.GROUP_CHAT_TOOLS, Keys.ExportChatHistory,
                new String[]{"msg_download", "msg_share", "msg_save"},
                null, UiVectorIcons.ICON_BACKUP, 0xFF3B82F6,
                ctx -> true,
                null, null,
                ctx -> ChatHistoryExporter.startExportForChat(ctx.chatActivityObj)));

        list.add(new ChatMenuAction(
                MenuHubConfig.CHAT_WALLPAPER, -105, MenuHubConfig.GROUP_CHAT_TOOLS, Keys.PerChatWallpaperTitle,
                new String[]{"msg_photos", "msg_theme", "msg_background"},
                null, UiVectorIcons.ICON_UI, 0xFF8B5CF6,
                ctx -> ctx.dialogId != 0L,
                null,
                ctx -> PerChatWallpaperSheet.badgeLabelForChat(ctx.account, ctx.dialogId),
                ctx -> PerChatWallpaperSheet.show(ctx.chatActivityObj, ctx.account, ctx.dialogId)));

        list.add(new ChatMenuAction(
                MenuHubConfig.CHAT_DELETE_ALL_FROM_SELF, -103, MenuHubConfig.GROUP_CHAT_TOOLS, Keys.DeleteAllFromSelf,
                new String[]{"msg_delete", "msg_clear"},
                null, UiVectorIcons.ICON_VAULT, 0xFFEF4444, true,
                ctx -> GroupSelfMessageDeleter.isAvailableForChat(ctx.account, ctx.dialogId),
                null, null,
                ctx -> GroupSelfMessageDeleter.promptDeleteAllFromSelf(ctx.chatActivityObj, ctx.account, ctx.dialogId)));

        ACTIONS = Collections.unmodifiableList(list);
        Map<String, ChatMenuAction> byId = new LinkedHashMap<>();
        Map<Integer, ChatMenuAction> byMenuId = new LinkedHashMap<>();
        for (ChatMenuAction a : list) {
            byId.put(a.id, a);
            byMenuId.put(a.menuId, a);
        }
        ACTION_BY_ID = Collections.unmodifiableMap(byId);
        ACTION_BY_MENU_ID = Collections.unmodifiableMap(byMenuId);
    }

    static List<Integer> resolveOrderedChatMenuIds() {
        List<String> ordered = MenuHubConfig.getOrderedChatIds(MenuHubConfig.load());
        List<Integer> ids = new ArrayList<>(ordered.size());
        for (String id : ordered) {
            ChatMenuAction action = ACTION_BY_ID.get(id);
            if (action != null) {
                ids.add(action.menuId);
            }
        }
        return ids;
    }

    private static final class LiveSubItemEntry {
        final Object subItem;
        String lastLabel;
        int lastIconRes;

        LiveSubItemEntry(Object subItem, String lastLabel, int lastIconRes) {
            this.subItem = subItem;
            this.lastLabel = lastLabel;
            this.lastIconRes = lastIconRes;
        }
    }

    private static volatile boolean initialized = false;
    private static final Set<Class<?>> HOOKED_CLICK_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final Map<Object, WeakReference<Object>> LISTENER_TO_CHAT =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Set<Integer>> CHAT_INJECTED_IDS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Map<Integer, LiveSubItemEntry>> CHAT_LIVE_SUBITEMS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ConcurrentHashMap<Class<?>, Field> SUBITEM_TEXT_FIELDS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> SUBITEM_ICON_FIELDS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> SUBITEM_VIEW_FIELDS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Method> VIEW_SETTEXT_METHODS = new ConcurrentHashMap<>();
    private static final Set<Class<?>> VIEW_SETTEXT_SCANNED = ConcurrentHashMap.newKeySet();
    private static final ConcurrentHashMap<Class<?>, Method> VIEW_SETICON_METHODS = new ConcurrentHashMap<>();
    private static final Set<Class<?>> VIEW_SETICON_SCANNED = ConcurrentHashMap.newKeySet();

    private ChatMenuHubHooks() {}

    public static List<ChatMenuAction> getRegisteredActions() {
        return ACTIONS;
    }

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            PopupMenuStyler.ensureActionBarMenuItemHook();
            Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            if (chatCls == null) {
                initialized = false;
                return;
            }
            String createViewName = Obfuscate.getMethodName("ChatActivity", "createView");
            Method createViewMethod = ReflectHelper.findMethodInHierarchy(chatCls, createViewName, Context.class);
            if (createViewMethod == null) {
                initialized = false;
                return;
            }

            HMethod.hookMethod(createViewMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    try {
                        if (param.thisObject == null) return;
                        ChatActivity chat = new ChatActivity(param.thisObject);
                        long dialogId = chat.getDialogId();
                        if (dialogId == 0L) return;

                        ActionBarMenuItem headerItem = chat.getHeaderItem();
                        Object rawHeader = headerItem != null ? headerItem.getActionBarMenuItem() : null;
                        if (rawHeader == null) return;

                        ChatMenuContext ctx = new ChatMenuContext(
                                param.thisObject, chat, chat.getCurrentAccount(), dialogId);
                        MenuHubConfig.RoutingResult routing = resolveRoutingForContext(ctx);

                        Set<Integer> injectedIds = new HashSet<>();
                        Map<Integer, LiveSubItemEntry> liveEntries = new LinkedHashMap<>();

                        for (String directId : routing.directIds) {
                            ChatMenuAction action = ACTION_BY_ID.get(directId);
                            if (action == null) continue;
                            int iconRes = resolveActionIcon(action.resolveIconNames(ctx));
                            String label = action.resolveLabel(ctx);
                            Object sub = headerItem.lazilyAddSubItemWithResult(
                                    action.menuId, iconRes, label);
                            if (sub != null) {
                                injectedIds.add(action.menuId);
                                liveEntries.put(action.menuId, new LiveSubItemEntry(sub, label, iconRes));
                            }
                        }

                        if (routing.showHubEntry) {
                            int hubIcon = resolveActionIcon(new String[]{"msg_list", "msg_settings", "msg_info"});
                            String hubLabel = PopupMenuStyler.HUB_BRAND_TITLE;
                            Object hubSub = headerItem.lazilyAddSubItemWithResult(
                                    ID_CHAT_MENU_HUB, hubIcon, hubLabel);
                            if (hubSub != null) {
                                liveEntries.put(ID_CHAT_MENU_HUB, new LiveSubItemEntry(hubSub, hubLabel, hubIcon));
                            }
                        }

                        if (!injectedIds.isEmpty()) {
                            CHAT_INJECTED_IDS.put(param.thisObject, injectedIds);
                        }
                        if (!liveEntries.isEmpty()) {
                            CHAT_LIVE_SUBITEMS.put(param.thisObject, liveEntries);
                        }

                        if (!routing.directIds.isEmpty() || routing.showHubEntry) {
                            final WeakReference<Object> chatRef = new WeakReference<>(param.thisObject);
                            PopupMenuStyler.registerActionBarMenu(
                                    rawHeader,
                                    ChatMenuHubHooks::resolveOrderedChatMenuIds,
                                    ID_CHAT_MENU_HUB,
                                    () -> refreshLiveSubItemsForChat(chatRef),
                                    () -> resolveHubSubtextForChat(chatRef));
                            Object actionBar = chat.getActionBar();
                            if (actionBar == null) return;
                            String cbField = Obfuscate.getFieldName("ActionBar", "actionBarMenuOnItemClick");
                            if (ReflectHelper.findFieldIfExists(actionBar.getClass(), cbField) == null) return;
                            Object listener = ReflectHelper.getObjectField(actionBar, cbField);
                            if (listener != null) {
                                LISTENER_TO_CHAT.put(listener, new WeakReference<>(param.thisObject));
                                hookOnItemClick(listener.getClass());
                            }
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            });
        } catch (Throwable t) {
            initialized = false;
            Logger.e(t);
        }
    }

    private static MenuHubConfig.RoutingResult resolveRoutingForContext(ChatMenuContext ctx) {
        List<String> availableIds = new ArrayList<>();
        for (ChatMenuAction action : ACTIONS) {
            try {
                if (action.isAvailable.test(ctx)) {
                    availableIds.add(action.id);
                }
            } catch (Throwable ignored) {}
        }
        return MenuHubConfig.resolveChatRouting(MenuHubConfig.load(), availableIds);
    }

    static List<ChatMenuAction> resolveAvailableActionsForContext(ChatMenuContext ctx) {
        List<String> orderedIds = MenuHubConfig.getOrderedChatIds(MenuHubConfig.load());
        List<ChatMenuAction> out = new ArrayList<>(orderedIds.size());
        for (String id : orderedIds) {
            ChatMenuAction action = ACTION_BY_ID.get(id);
            if (action == null) continue;
            try {
                if (action.isAvailable.test(ctx)) {
                    out.add(action);
                }
            } catch (Throwable ignored) {}
        }
        return out;
    }

    static void syncLiveChatMenu(ChatMenuContext ctx) {
        ActionBarMenuItem headerItem = syncLiveChatMenuEntries(ctx);
        if (headerItem != null) {
            PopupMenuStyler.syncActionBarMenuPopup(headerItem.getActionBarMenuItem());
        }
    }

    private static ActionBarMenuItem syncLiveChatMenuEntries(ChatMenuContext ctx) {
        if (ctx == null || ctx.chat == null || ctx.chatActivityObj == null) return null;
        try {
            ActionBarMenuItem headerItem = ctx.chat.getHeaderItem();
            if (headerItem == null || headerItem.getActionBarMenuItem() == null) return null;

            MenuHubConfig.RoutingResult routing = resolveRoutingForContext(ctx);
            Set<Integer> desiredDirectMenuIds = new HashSet<>();
            for (String directId : routing.directIds) {
                ChatMenuAction a = ACTION_BY_ID.get(directId);
                if (a != null) {
                    desiredDirectMenuIds.add(a.menuId);
                }
            }

            Map<Integer, LiveSubItemEntry> liveEntries = CHAT_LIVE_SUBITEMS.get(ctx.chatActivityObj);
            if (liveEntries == null) {
                liveEntries = new LinkedHashMap<>();
                CHAT_LIVE_SUBITEMS.put(ctx.chatActivityObj, liveEntries);
            }
            Set<Integer> injectedIds = CHAT_INJECTED_IDS.get(ctx.chatActivityObj);
            if (injectedIds == null) {
                injectedIds = new HashSet<>();
                CHAT_INJECTED_IDS.put(ctx.chatActivityObj, injectedIds);
            }

            for (ChatMenuAction action : ACTIONS) {
                boolean show = desiredDirectMenuIds.contains(action.menuId);
                LiveSubItemEntry existing = liveEntries.get(action.menuId);
                if (existing != null) {
                    if (show) {
                        updateSubItemLabel(existing, action.resolveLabel(ctx));
                        updateSubItemIcon(existing, resolveActionIcon(action.resolveIconNames(ctx)));
                    }
                    setSubItemVisibility(headerItem, action.menuId, existing.subItem, show);
                } else if (show && !injectedIds.contains(action.menuId)) {
                    int iconRes = resolveActionIcon(action.resolveIconNames(ctx));
                    String label = action.resolveLabel(ctx);
                    Object added = headerItem.addSubItemWithResult(action.menuId, iconRes, label);
                    if (added != null) {
                        injectedIds.add(action.menuId);
                        liveEntries.put(action.menuId, new LiveSubItemEntry(added, label, iconRes));
                    }
                }
            }

            LiveSubItemEntry hubEntry = liveEntries.get(ID_CHAT_MENU_HUB);
            if (hubEntry != null) {
                setSubItemVisibility(headerItem, ID_CHAT_MENU_HUB, hubEntry.subItem, routing.showHubEntry);
            } else if (routing.showHubEntry) {
                int hubIcon = resolveActionIcon(new String[]{"msg_list", "msg_settings", "msg_info"});
                Object addedHub = headerItem.addSubItemWithResult(
                        ID_CHAT_MENU_HUB, hubIcon, PopupMenuStyler.HUB_BRAND_TITLE);
                if (addedHub != null) {
                    liveEntries.put(ID_CHAT_MENU_HUB, new LiveSubItemEntry(
                            addedHub, PopupMenuStyler.HUB_BRAND_TITLE, hubIcon));
                }
            }
            return headerItem;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static ChatMenuContext buildChatContextFromRef(WeakReference<Object> chatRef) {
        Object chatObj = chatRef != null ? chatRef.get() : null;
        if (chatObj == null) return null;
        ChatActivity chat = new ChatActivity(chatObj);
        long did = chat.getDialogId();
        if (did == 0L) return null;
        return new ChatMenuContext(chatObj, chat, chat.getCurrentAccount(), did);
    }

    private static void refreshLiveSubItemsForChat(WeakReference<Object> chatRef) {
        ChatMenuContext fresh = buildChatContextFromRef(chatRef);
        if (fresh != null) {
            refreshLiveSubItems(fresh);
        }
    }

    private static String resolveHubSubtextForChat(WeakReference<Object> chatRef) {
        ChatMenuContext fresh = buildChatContextFromRef(chatRef);
        if (fresh == null) return null;
        MenuHubConfig.RoutingResult routing = resolveRoutingForContext(fresh);
        int activeCount = routing.directIds.size() + routing.hubIds.size();
        int count = activeCount > 0 ? activeCount : routing.hiddenIds.size();
        return PopupMenuOrdering.formatHubSubtext(
                Translator.get(Keys.MenuHubToolsCount), count, "tools");
    }

    private static void refreshLiveSubItems(ChatMenuContext ctx) {
        syncLiveChatMenuEntries(ctx);
    }

    private static void updateSubItemIcon(LiveSubItemEntry entry, int newIconRes) {
        if (entry == null || entry.subItem == null || newIconRes == 0 || newIconRes == entry.lastIconRes) {
            return;
        }
        try {
            Object sub = entry.subItem;
            if (sub instanceof View) {
                applyIconToSubItemView((View) sub, newIconRes);
            } else {
                Field iconField = findSubItemIconField(sub.getClass(), sub, entry.lastIconRes);
                if (iconField != null) {
                    iconField.setInt(sub, newIconRes);
                }
                View materialized = getMaterializedSubItemView(sub);
                if (materialized != null) {
                    applyIconToSubItemView(materialized, newIconRes);
                }
            }
            entry.lastIconRes = newIconRes;
        } catch (Throwable ignored) {}
    }

    private static void applyIconToSubItemView(View view, int iconRes) {
        if (view == null || iconRes == 0) return;
        Class<?> cls = view.getClass();
        Method setIconM = VIEW_SETICON_METHODS.get(cls);
        if (setIconM == null && VIEW_SETICON_SCANNED.add(cls)) {
            Method found = ReflectHelper.findMethodInHierarchy(cls, "setIcon", int.class);
            if (found != null) {
                found.setAccessible(true);
                VIEW_SETICON_METHODS.put(cls, found);
                setIconM = found;
            }
        }
        if (setIconM != null) {
            try {
                setIconM.invoke(view, iconRes);
            } catch (Throwable ignored) {}
        }
    }

    private static Field findSubItemIconField(Class<?> cls, Object instance, int previousIconRes) {
        Field cached = SUBITEM_ICON_FIELDS.get(cls);
        if (cached != null) return cached;
        Field exact = ReflectHelper.findFieldIfExists(cls, "icon");
        if (exact != null && !Modifier.isStatic(exact.getModifiers()) && exact.getType() == int.class) {
            exact.setAccessible(true);
            SUBITEM_ICON_FIELDS.put(cls, exact);
            return exact;
        }
        if (previousIconRes != 0) {
            for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType() != int.class) continue;
                    f.setAccessible(true);
                    try {
                        if (f.getInt(instance) == previousIconRes) {
                            SUBITEM_ICON_FIELDS.put(cls, f);
                            return f;
                        }
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }

    private static void updateSubItemLabel(LiveSubItemEntry entry, String newLabel) {
        if (entry == null || entry.subItem == null || newLabel == null || newLabel.equals(entry.lastLabel)) {
            return;
        }
        try {
            Object sub = entry.subItem;
            if (sub instanceof View) {
                applyTextToSubItemView((View) sub, entry.lastLabel, newLabel);
            } else {
                Field textField = findSubItemTextField(sub.getClass(), sub, entry.lastLabel);
                if (textField != null) {
                    textField.set(sub, newLabel);
                }
                View materialized = getMaterializedSubItemView(sub);
                if (materialized != null) {
                    applyTextToSubItemView(materialized, entry.lastLabel, newLabel);
                }
            }
            entry.lastLabel = newLabel;
        } catch (Throwable ignored) {}
    }

    private static void setSubItemVisibility(
            ActionBarMenuItem headerItem, int menuId, Object subItem, boolean visible) {
        if (subItem == null) return;
        int vis = visible ? View.VISIBLE : View.GONE;
        try {
            if (subItem instanceof View) {
                ((View) subItem).setVisibility(vis);
                return;
            }
            Object rawHeader = headerItem != null ? headerItem.getActionBarMenuItem() : null;
            if (rawHeader != null) {
                String toggleName = visible ? "showSubItem" : "hideSubItem";
                Method m = ReflectHelper.findMethodExactIfExists(rawHeader.getClass(), toggleName, int.class);
                if (m != null) {
                    m.setAccessible(true);
                    m.invoke(rawHeader, menuId);
                }
            }
            Method setVis = ReflectHelper.findMethodExactIfExists(subItem.getClass(), "setVisibility", int.class);
            if (setVis != null) {
                setVis.setAccessible(true);
                setVis.invoke(subItem, vis);
            }
            View materialized = getMaterializedSubItemView(subItem);
            if (materialized != null) {
                materialized.setVisibility(vis);
            }
        } catch (Throwable ignored) {}
    }

    private static void applyTextToSubItemView(View view, String previousLabel, String newLabel) {
        if (view == null) return;
        Class<?> cls = view.getClass();
        Method setTextM = VIEW_SETTEXT_METHODS.get(cls);
        if (setTextM == null && VIEW_SETTEXT_SCANNED.add(cls)) {
            Method found = ReflectHelper.findMethodInHierarchy(cls, "setText", CharSequence.class);
            if (found != null) {
                found.setAccessible(true);
                VIEW_SETTEXT_METHODS.put(cls, found);
                setTextM = found;
            }
        }
        if (setTextM != null) {
            try {
                setTextM.invoke(view, newLabel);
                return;
            } catch (Throwable ignored) {}
        }
        TextView tv = findSubItemTextView(view, previousLabel);
        if (tv != null) {
            tv.setText(newLabel);
        }
    }

    private static TextView findSubItemTextView(View view, String previousLabel) {
        if (view instanceof TextView) {
            return (TextView) view;
        }
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup vg = (ViewGroup) view;
        TextView first = null;
        for (int i = 0; i < vg.getChildCount(); i++) {
            TextView child = findSubItemTextView(vg.getChildAt(i), previousLabel);
            if (child == null) continue;
            if (previousLabel != null && previousLabel.contentEquals(child.getText())) {
                return child;
            }
            if (first == null) first = child;
        }
        return first;
    }

    private static Field findSubItemTextField(Class<?> cls, Object instance, String previousLabel) {
        Field cached = SUBITEM_TEXT_FIELDS.get(cls);
        if (cached != null) return cached;
        Field exact = ReflectHelper.findFieldIfExists(cls, "text");
        if (exact != null && !Modifier.isStatic(exact.getModifiers())
                && CharSequence.class.isAssignableFrom(exact.getType())) {
            exact.setAccessible(true);
            SUBITEM_TEXT_FIELDS.put(cls, exact);
            return exact;
        }
        Field firstCharSeq = null;
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (!CharSequence.class.isAssignableFrom(f.getType())) continue;
                f.setAccessible(true);
                try {
                    Object cur = f.get(instance);
                    if (previousLabel != null && cur instanceof CharSequence
                            && previousLabel.contentEquals((CharSequence) cur)) {
                        SUBITEM_TEXT_FIELDS.put(cls, f);
                        return f;
                    }
                } catch (Throwable ignored) {}
                if (firstCharSeq == null) firstCharSeq = f;
            }
        }
        if (firstCharSeq != null) {
            SUBITEM_TEXT_FIELDS.put(cls, firstCharSeq);
        }
        return firstCharSeq;
    }

    private static View getMaterializedSubItemView(Object subItem) {
        if (subItem == null) return null;
        Class<?> cls = subItem.getClass();
        Field f = SUBITEM_VIEW_FIELDS.get(cls);
        if (f == null) {
            for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field cand : c.getDeclaredFields()) {
                    if (Modifier.isStatic(cand.getModifiers())) continue;
                    if (!View.class.isAssignableFrom(cand.getType())) continue;
                    cand.setAccessible(true);
                    f = cand;
                    SUBITEM_VIEW_FIELDS.put(cls, f);
                    break;
                }
                if (f != null) break;
            }
        }
        if (f == null) return null;
        try {
            Object v = f.get(subItem);
            return v instanceof View ? (View) v : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void hookOnItemClick(Class<?> listenerCls) {
        if (listenerCls == null || !HOOKED_CLICK_CLASSES.add(listenerCls)) return;
        try {
            String onItemClickName = Obfuscate.getMethodName("ActionBar$ActionBarMenuOnItemClick", "onItemClick");
            Method m = ReflectHelper.findMethodInHierarchy(listenerCls, onItemClickName, int.class);
            if (m == null) {
                HOOKED_CLICK_CLASSES.remove(listenerCls);
                return;
            }
            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    try {
                        if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof Integer)) {
                            return;
                        }
                        int id = (Integer) param.args[0];
                        ChatMenuAction action = id == ID_CHAT_MENU_HUB ? null : ACTION_BY_MENU_ID.get(id);
                        if (id != ID_CHAT_MENU_HUB && action == null) {
                            return;
                        }

                        Object outerChat = resolveOuterChatActivity(param.thisObject);
                        if (outerChat == null) return;

                        param.setResult(null);
                        ChatActivity chat = new ChatActivity(outerChat);
                        long dialogId = chat.getDialogId();
                        if (dialogId == 0L) return;
                        ChatMenuContext ctx = new ChatMenuContext(
                                outerChat, chat, chat.getCurrentAccount(), dialogId);

                        if (id == ID_CHAT_MENU_HUB) {
                            MainThread.post(() -> {
                                Activity act = Utils.getCurrentActivity();
                                if (act == null || act.isFinishing()) return;
                                List<ChatMenuAction> hubActions = resolveAvailableActionsForContext(ctx);
                                if (hubActions.isEmpty()) return;
                                ChatToolsHubSheet.show(act, ctx);
                            });
                        } else {
                            MainThread.post(() -> {
                                try {
                                    action.executor.accept(ctx);
                                    refreshLiveSubItems(ctx);
                                } catch (Throwable t) {
                                    Logger.e(t);
                                }
                            });
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            });
        } catch (Throwable t) {
            HOOKED_CLICK_CLASSES.remove(listenerCls);
            Logger.e(t);
        }
    }

    private static void toggleBubbleTranslateFromMenu(ChatMenuContext ctx) {
        TranslatorConfig.State next = TranslatorConfig.getMutableCopy();
        next.bubbleTranslateEnabled = !next.bubbleTranslateEnabled;
        TranslatorConfig.saveState(next);
        if (next.bubbleTranslateEnabled) {
            TranslatorHooks.init();
        }
        TranslatorHooks.refreshVisibleBubbleCells(ctx != null ? ctx.chatActivityObj : null);
        MainThread.post(() -> {
            Activity act = Utils.getCurrentActivity();
            if (act != null && !act.isFinishing()) {
                Toast.makeText(
                        act,
                        Translator.get(next.bubbleTranslateEnabled
                                ? Keys.BubbleTranslateEnabledToast
                                : Keys.BubbleTranslateDisabledToast),
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    private static int resolveActionIcon(String[] names) {
        int res = names != null ? TelegramDrawableResolver.resolveDrawableId(names) : 0;
        return res != 0 ? res : TelegramDrawableResolver.getIconSettings();
    }

    private static Object resolveOuterChatActivity(Object listener) {
        if (listener == null) return null;
        WeakReference<Object> mapped = LISTENER_TO_CHAT.get(listener);
        if (mapped != null) {
            Object cached = mapped.get();
            if (cached != null) return cached;
        }
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return null;
        for (Class<?> c = listener.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                Class<?> ft = f.getType();
                if (ft.isPrimitive()) continue;
                if (chatCls.isAssignableFrom(ft) || ft.isAssignableFrom(chatCls)) {
                    try {
                        f.setAccessible(true);
                        Object val = f.get(listener);
                        if (chatCls.isInstance(val)) return val;
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }
}
