package com.magiii.televipnext.features.ui.chatlist;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.chats.AutoCategoryFolders;
import com.magiii.televipnext.features.chats.automation.NotificationGuardHooks;
import com.magiii.televipnext.features.ghost.GhostPeerResolver;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsHooks;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.ModuleEntryStealth;
import com.magiii.televipnext.settings.NativeFeatureNavigator;
import com.magiii.televipnext.settings.SettingsManager;
import com.magiii.televipnext.settings.SettingsController;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.ui.theming.TelegramUiViewHelper;
import com.magiii.televipnext.telegram.virtuals.actionbar.SimpleTextView;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.LocaleController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.NotificationCenter;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.pipelines.ActiveDialogsTracker;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
/**
 * Runtime hooks for Chat List UX enhancements:
 * <ul>
 *     <li>Disable Chat Swipe Actions ({@code SharedConfig#getChatSwipeAction})</li>
 *     <li>Custom Chat List Title / Emoji</li>
 *     <li>Hide Folder Tab Unread Counters</li>
 *     <li>Disable Pull-to-Archive gesture</li>
 *     <li>Hide "Your contacts on Telegram" section in short chat lists</li>
 *     <li>Find names written in styled Unicode letters via {@link StyledTextNormalizer}</li>
 *     <li>Pin unmuted unread chats on top &amp; Chat Preview action buttons</li>
 *     <li>Edge-swipe right Side Menu drawer on modern tab-only Telegram clients</li>
 * </ul>
 */
public final class ChatListHooks {

    private static final int TAG_TITLE_LONG_PRESS = 0x5456544C;
    private static final int TAG_TITLE_TAP_OBSERVER = 0x5456544D;
    private static final int TAG_EDGE_SWIPE_GUARD = 0x5456534D;
    private static final int TAG_EDGE_SWIPE_STATE = 0x5456534E;
    private static final int TAG_PREVIEW_ACTIONS_BAR = 0x54565042;
    private static final int TAG_LOOP_TABS_GUARD = 0x54564C54;
    private static final int TAG_LOOP_TABS_STATE = 0x54564C55;
    private static final int TAG_BACK_UNREAD_BADGE = 0x54564242;
    private static final int TAG_BACK_BADGE_LAYOUT_LISTENER = 0x54564243;
    private static final Object MISSING_MEMBER = new Object();
    private static final ConcurrentHashMap<String, Object> IS_DEFAULT_FILTER_METHOD_CACHE =
            new ConcurrentHashMap<>();
    /** Telegram {@code DialogsActivity.SWIPE_ACTION_NONE} (checked as {@code == 5} in {@code SwipeController#getMovementFlags}). */
    static final int SWIPE_ACTION_NONE = 5;

    private static volatile boolean titleHooksInstalled = false;
    private static volatile boolean edgeSwipeHooksInstalled = false;
    private static volatile boolean chatListConfigHooksInstalled = false;
    private static volatile boolean hiddenChatsTitleTriggerHookInstalled = false;
    private static volatile boolean backBadgeNotifHookInstalled = false;
    private static volatile long lastBackBadgeRefreshMs = 0L;
    private static final Set<Class<?>> HOOKED_SWIPE_VIEW_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final Set<Class<?>> HOOKED_LOOP_VIEW_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final Map<Object, TextView> LIVE_CHAT_BACK_BADGES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<View, Object> LOOP_VIEW_TO_DIALOGS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<int[]> IN_HIDE_ALL_DIALOGS_SCOPE =
            ThreadLocal.withInitial(() -> new int[]{0});
    private static final BaseMethodHook FILTER_SCOPE_HOOK = new BaseMethodHook() {
        @Override
        protected void beforeMethod(MethodHookParam param) {
            IN_HIDE_ALL_DIALOGS_SCOPE.get()[0]++;
        }

        @Override
        protected void afterMethod(MethodHookParam param) {
            int[] depth = IN_HIDE_ALL_DIALOGS_SCOPE.get();
            if (depth[0] > 0) depth[0]--;
        }
    };
    private static final Map<Object, Boolean> ACTIVE_DIALOGS_ACTION_BARS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> MAIN_STORIES_CELLS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> CUSTOM_APPLIED_STORIES_CELLS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, CharSequence> ORIGINAL_ACTION_BAR_TITLES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> APPLIED_STARTUP_TAB =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ConcurrentHashMap<Class<?>, Field> DELEGATE_DIALOGS_FIELD_CACHE =
            new ConcurrentHashMap<>();

    enum StartupTabAction {
        NO_OP,
        DEFER_WAIT_FOR_FOLDERS,
        SELECT_TARGET,
        MISSING_STAY_DEFAULT
    }

    static StartupTabAction evaluateStartupTab(
            boolean featureEnabled,
            int configuredFolderId,
            boolean alreadyApplied,
            Collection<Integer> availableFilterIds) {
        if (!featureEnabled || configuredFolderId < 0 || alreadyApplied) {
            return StartupTabAction.NO_OP;
        }
        if (availableFilterIds == null || availableFilterIds.size() <= 1) {
            return StartupTabAction.DEFER_WAIT_FOR_FOLDERS;
        }
        if (availableFilterIds.contains(configuredFolderId)) {
            return StartupTabAction.SELECT_TARGET;
        }
        return StartupTabAction.MISSING_STAY_DEFAULT;
    }

    static boolean applyStartupTabOnce(
            Map<Object, Boolean> appliedTracker,
            Object dialogsInstance,
            boolean featureEnabled,
            int configuredFolderId,
            Collection<Integer> availableFilterIds,
            java.util.function.IntConsumer selectFolderCallback) {
        if (appliedTracker == null || dialogsInstance == null) return false;
        boolean alreadyApplied = Boolean.TRUE.equals(appliedTracker.get(dialogsInstance));
        StartupTabAction action = evaluateStartupTab(
                featureEnabled, configuredFolderId, alreadyApplied, availableFilterIds);
        if (action == StartupTabAction.NO_OP || action == StartupTabAction.DEFER_WAIT_FOR_FOLDERS) {
            return false;
        }
        appliedTracker.put(dialogsInstance, Boolean.TRUE);
        if (action == StartupTabAction.SELECT_TARGET && selectFolderCallback != null) {
            selectFolderCallback.accept(configuredFolderId);
            return true;
        }
        return false;
    }

    private ChatListHooks() {}

    public static boolean isAnyFeatureEnabled() {
        return ChatListConfig.isEnabled()
                || CustomAppTitle.isCustomized()
                || BottomBarTabsConfig.isSwipeSideMenu();
    }

    public static void init() {
        try {
            if (CustomAppTitle.isCustomized()) {
                ensureTitleHooks();
            }
            if (BottomBarTabsConfig.isSwipeSideMenu()) {
                ensureEdgeSwipeHooks();
            }
            if (ChatListConfig.isEnabled()) {
                ensureChatListConfigHooks();
                if (ChatListConfig.isAutoCategoryTabsActive()) {
                    AutoCategoryFolders.init();
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static synchronized void ensureTitleHooks() {
        if (titleHooksInstalled) return;
        titleHooksInstalled = true;
        try {
            hookDialogsTitleHooks();
            hookDialogStoriesTitle();
        } catch (Throwable t) {
            titleHooksInstalled = false;
            Logger.e(t);
        }
    }

    public static synchronized void ensureEdgeSwipeHooks() {
        if (edgeSwipeHooksInstalled) {
            attachEdgeSwipeToLiveDialogs();
            return;
        }
        edgeSwipeHooksInstalled = true;
        try {
            Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
            if (dialogsCls != null) {
                String createViewName = Obfuscate.getMethodName("DialogsActivity", "createView");
                Method createViewM = ReflectHelper.findMethodInHierarchy(dialogsCls, createViewName, Context.class);
                if (createViewM == null && !"createView".equals(createViewName)) {
                    createViewM = ReflectHelper.findMethodInHierarchy(dialogsCls, "createView", Context.class);
                }
                if (createViewM != null) {
                    HMethod.hookMethod(createViewM, new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            if (param.getResult() instanceof ViewGroup) {
                                attachEdgeSwipeSideMenu((ViewGroup) param.getResult());
                            }
                        }
                    });
                }
            }
            attachEdgeSwipeToLiveDialogs();
        } catch (Throwable t) {
            edgeSwipeHooksInstalled = false;
            Logger.e(t);
        }
    }

    private static void attachEdgeSwipeToLiveDialogs() {
        List<Map.Entry<Object, ViewGroup>> live = ActiveDialogsTracker.getLiveDialogsWithViews();
        if (live.isEmpty()) return;
        MainThread.post(() -> {
            for (Map.Entry<Object, ViewGroup> entry : live) {
                ViewGroup root = entry.getValue();
                if (root == null && entry.getKey() != null) {
                    Object fv = MappedReflect.getObject(entry.getKey(), "BaseFragment", "fragmentView");
                    if (fv instanceof ViewGroup) {
                        root = (ViewGroup) fv;
                    }
                }
                if (root != null) {
                    attachEdgeSwipeSideMenu(root);
                }
            }
        });
    }

    public static synchronized void ensureHiddenChatsTitleTriggerHook() {
        if (hiddenChatsTitleTriggerHookInstalled) return;
        hiddenChatsTitleTriggerHookInstalled = true;
        try {
            hookActionBarCreateTitleTextView();
        } catch (Throwable t) {
            hiddenChatsTitleTriggerHookInstalled = false;
            Logger.e(t);
        }
    }

    private static synchronized void ensureChatListConfigHooks() {
        if (chatListConfigHooksInstalled) return;
        chatListConfigHooksInstalled = true;
        try {
            hookDisableSwipeActions();
            Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
            if (dialogsCls != null) {
                hookDisablePullToArchive(dialogsCls);
                hookPinUnreadChats(dialogsCls);
                hookStartupAndAutoCategoryTabs(dialogsCls);
                hookLoopFolderTabs(dialogsCls);
            }
            AutoCategoryFolders.init();
            hookFolderTabCounters();
            hookHideAllChatsFolderTab();
            hookHideContactsOnTelegram();
            hookStyledUnicodeSearch();
            hookChatPreviewActionButtons();
            hookChatBackButtonUnreadBadge();
        } catch (Throwable t) {
            chatListConfigHooksInstalled = false;
            Logger.e(t);
        }
    }

    private static void hookDisableSwipeActions() {
        Class<?> scCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
        if (scCls == null) return;
        String mName = Obfuscate.getMethodName("SharedConfig", "getChatSwipeAction");
        Method m = ReflectHelper.findMethodExactIfExists(scCls, mName, int.class);
        if (m == null && !"getChatSwipeAction".equals(mName)) {
            m = ReflectHelper.findMethodExactIfExists(scCls, "getChatSwipeAction", int.class);
        }
        if (m != null && m.getReturnType() == int.class) {
            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    ChatListConfig.State cfg = ChatListConfig.load();
                    if (cfg.enabled && cfg.disableChatSwipeActions) {
                        param.setResult(SWIPE_ACTION_NONE);
                    }
                }
            });
        }
    }

    private static void hookDisablePullToArchive(Class<?> dialogsCls) {
        String hasArchiveName = Obfuscate.getMethodName("DialogsActivity", "hasHiddenArchive");
        Method hasArchiveM = ReflectHelper.findMethodExactIfExists(dialogsCls, hasArchiveName);
        if (hasArchiveM == null && !"hasHiddenArchive".equals(hasArchiveName)) {
            hasArchiveM = ReflectHelper.findMethodExactIfExists(dialogsCls, "hasHiddenArchive");
        }
        if (hasArchiveM != null && hasArchiveM.getReturnType() == boolean.class) {
            HMethod.hookMethod(hasArchiveM, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    ChatListConfig.State cfg = ChatListConfig.load();
                    if (cfg.enabled && cfg.disablePullToArchive) {
                        param.setResult(Boolean.FALSE);
                    }
                }
            });
        }
    }

    private static void hookDialogsTitleHooks() {
        Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
        if (dialogsCls == null) return;

        // 1. Custom app header title on DialogsActivity#createView
        String createViewName = Obfuscate.getMethodName("DialogsActivity", "createView");
        Method createViewM = ReflectHelper.findMethodInHierarchy(dialogsCls, createViewName, Context.class);
        if (createViewM == null && !"createView".equals(createViewName)) {
            createViewM = ReflectHelper.findMethodInHierarchy(dialogsCls, "createView", Context.class);
        }
        if (createViewM != null) {
            HMethod.hookMethod(createViewM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject == null) return;
                    try {
                        Object actionBar = MappedReflect.getObject(param.thisObject, "BaseFragment", "actionBar");
                        if (isMainDialogsActivity(param.thisObject)) {
                            ActiveDialogsTracker.recordDialogs(param.thisObject);
                            Object storiesCell = findDialogStoriesCell(param.thisObject);
                            if (storiesCell != null) {
                                MAIN_STORIES_CELLS.put(storiesCell, Boolean.TRUE);
                            }
                            captureOriginalActionBarTitle(actionBar);
                            applyHeaderTitleToDialogs(param.thisObject, false);
                        }
                    } catch (Throwable ignored) {}
                }
            });
        }

        // 2. Re-apply custom home header title on resume & overlay clearance ("Connecting..." -> "Telegram")
        String onResumeName = Obfuscate.getMethodName("DialogsActivity", "onResume");
        Method onResumeM = ReflectHelper.findMethodInHierarchy(dialogsCls, onResumeName);
        if (onResumeM == null && !"onResume".equals(onResumeName)) {
            onResumeM = ReflectHelper.findMethodInHierarchy(dialogsCls, "onResume");
        }
        if (onResumeM != null) {
            HMethod.hookMethod(onResumeM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!isMainDialogsActivity(param.thisObject)) return;
                    ActiveDialogsTracker.recordDialogs(param.thisObject);
                    if (CustomAppTitle.isCustomized()) {
                        applyHeaderTitleToDialogs(param.thisObject, false);
                    }
                }
            });
        }

        String overlayName = Obfuscate.getMethodName("DialogsActivity", "setTitleOverlayText");
        Method overlayM = ReflectHelper.findMethodInHierarchy(
                dialogsCls, overlayName, String.class, int.class, Runnable.class);
        if (overlayM == null && !"setTitleOverlayText".equals(overlayName)) {
            overlayM = ReflectHelper.findMethodInHierarchy(
                    dialogsCls, "setTitleOverlayText", String.class, int.class, Runnable.class);
        }
        if (overlayM != null) {
            HMethod.hookMethod(overlayM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject == null
                            || !dialogsCls.isInstance(param.thisObject)
                            || !isMainDialogsActivity(param.thisObject)) {
                        return;
                    }
                    ActiveDialogsTracker.recordDialogs(param.thisObject);
                    if (param.args == null || param.args.length == 0 || param.args[0] == null) {
                        applyHeaderTitleToDialogs(param.thisObject, true);
                    }
                }
            });
        }
    }

    private static void hookActionBarCreateTitleTextView() {
        Class<?> abCls = ClassLoad.getClass("org.telegram.ui.ActionBar.ActionBar", Utils.classLoader, false);
        if (abCls == null) return;
        String mapped = Obfuscate.getMethodName("ActionBar", "createTitleTextView");
        Method target = findCreateTitleTextViewMethod(abCls, mapped);
        if (target == null && !"createTitleTextView".equals(mapped)) {
            target = findCreateTitleTextViewMethod(abCls, "createTitleTextView");
        }
        if (target == null) return;
        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                Object ab = param.thisObject;
                if (ab != null && ACTIVE_DIALOGS_ACTION_BARS.containsKey(ab)) {
                    bindDialogsTitleLongPressTargets(null, ab);
                }
            }
        });
    }

    private static Method findCreateTitleTextViewMethod(Class<?> abCls, String name) {
        if (abCls == null || name == null || name.isEmpty()) return null;
        Method m = ReflectHelper.findMethodExactIfExists(abCls, name, int.class);
        if (m != null) return m;
        return ReflectHelper.findMethodExactIfExists(abCls, name, int.class, boolean.class);
    }

    private static void hookDialogStoriesTitle() {
        Class<?> dscCls = ClassLoad.getClass(ClassNames.DIALOG_STORIES_CELL, Utils.classLoader, false);
        if (dscCls == null) return;
        String updName = Obfuscate.getMethodName("DialogStoriesCell", "updateItems");
        Method updM = ReflectHelper.findMethodExactIfExists(dscCls, updName, boolean.class, boolean.class);
        if (updM == null && !"updateItems".equals(updName)) {
            updM = ReflectHelper.findMethodExactIfExists(dscCls, "updateItems", boolean.class, boolean.class);
        }
        if (updM == null) return;
        HMethod.hookMethod(updM, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (!isMainStoriesCell(param.thisObject)) return;
                String customTitle = CustomAppTitle.get();
                if (customTitle.isEmpty()) {
                    CUSTOM_APPLIED_STORIES_CELLS.remove(param.thisObject);
                    return;
                }
                boolean animated = param.args != null && param.args.length > 0 && Boolean.TRUE.equals(param.args[0]);
                applyStoriesCellHeaderTitle(param.thisObject, customTitle, animated);
            }
        });
    }

    @FunctionalInterface
    interface DialogBucketClassifier {
        /**
         * Bucket 0 = folder/pinned, bucket 1 = unmuted unread,
         * bucket 2 = muted unread (or muted/read when {@code unmutedUnreadFirst=false}),
         * bucket 3 = read/out-of-scope (when {@code unmutedUnreadFirst=true}).
         */
        int classifyBucket(Object dialog);
    }

    /**
     * Stably partitions dialogs into up to 4 buckets:
     * (0) folders &amp; pinned dialogs, (1) unmuted unread dialogs, (2) muted unread dialogs
     * (or muted/read when 3-bucket), (3) read/out-of-scope dialogs.
     * Returns {@code null} when already ordered with no null elements (zero-copy fast path).
     */
    static <T> ArrayList<T> partitionDialogsUnreadOnTop(List<T> orig, DialogBucketClassifier classifier) {
        if (orig == null || orig.size() <= 1 || classifier == null) {
            return null;
        }
        final int n = orig.size();
        int[] buckets = new int[n];
        int maxBucket = 0;
        boolean outOfOrder = false;
        boolean hasNull = false;
        for (int i = 0; i < n; i++) {
            T d = orig.get(i);
            if (d == null) {
                hasNull = true;
                buckets[i] = -1;
                continue;
            }
            int b = Math.max(0, Math.min(3, classifier.classifyBucket(d)));
            buckets[i] = b;
            if (b < maxBucket) {
                outOfOrder = true;
            } else {
                maxBucket = b;
            }
        }
        if (!outOfOrder && !hasNull) {
            return null;
        }
        ArrayList<T> out = new ArrayList<>(n);
        for (int targetBucket = 0; targetBucket <= 3; targetBucket++) {
            for (int i = 0; i < n; i++) {
                T d = orig.get(i);
                if (d != null && buckets[i] == targetBucket) {
                    out.add(d);
                }
            }
        }
        return out;
    }

    static int classifyDialogForUnreadPin(
            boolean isFolderOrPinned,
            boolean hasUnread,
            long dialogId,
            boolean isMuted,
            int pinUnreadScope) {
        return classifyDialogForUnreadPin(
                isFolderOrPinned, hasUnread, dialogId, isMuted, pinUnreadScope, false);
    }

    static int classifyDialogForUnreadPin(
            boolean isFolderOrPinned,
            boolean hasUnread,
            long dialogId,
            boolean isMuted,
            int pinUnreadScope,
            boolean unmutedUnreadFirst) {
        if (isFolderOrPinned) {
            return 0;
        }
        int readBucket = unmutedUnreadFirst ? 3 : 2;
        if (!hasUnread) {
            return readBucket;
        }
        if (ChatListConfig.sanitizePinUnreadScope(pinUnreadScope) == ChatListConfig.PIN_UNREAD_GROUPS_AND_CHANNELS
                && dialogId >= 0L) {
            return readBucket;
        }
        if (dialogId != 0L && isMuted) {
            return 2;
        }
        return 1;
    }

    static int countUnmutedUnreadDialogs(
            Collection<?> dialogs, Predicate<Object> isUnread, Predicate<Object> isMuted) {
        if (dialogs == null || dialogs.isEmpty() || isUnread == null) return 0;
        int count = 0;
        for (Object d : dialogs) {
            if (d == null) continue;
            if (!isUnread.test(d)) continue;
            if (isMuted != null && isMuted.test(d)) continue;
            count++;
        }
        return count;
    }

    static int wrapTabIndex(int currentIndex, int delta, int tabCount) {
        if (tabCount <= 1) return currentIndex;
        int next = currentIndex + delta;
        if (next < 0) return tabCount - 1;
        if (next >= tabCount) return 0;
        return next;
    }

    static String formatBackButtonBadge(int unreadCount) {
        if (unreadCount <= 0) return "";
        if (unreadCount > 99) return "99+";
        return String.valueOf(unreadCount);
    }

    static boolean shouldStripArchiveFolderFromDialogsArray(
            ChatListConfig.State cfg, int dialogsType, int folderId) {
        return cfg != null && cfg.enabled && cfg.disablePullToArchive
                && dialogsType == 0 && folderId == 0;
    }

    static ArrayList<Object> stripArchiveFolderDialogs(
            ArrayList<Object> dialogs, Predicate<Object> isArchiveFolder) {
        if (dialogs == null || dialogs.isEmpty() || isArchiveFolder == null) {
            return null;
        }
        ArrayList<Object> filtered = null;
        for (int i = 0, n = dialogs.size(); i < n; i++) {
            Object d = dialogs.get(i);
            if (d != null && isArchiveFolder.test(d)) {
                if (filtered == null) {
                    filtered = new ArrayList<>(n);
                    for (int j = 0; j < i; j++) {
                        filtered.add(dialogs.get(j));
                    }
                }
            } else if (filtered != null) {
                filtered.add(d);
            }
        }
        return filtered;
    }

    private static void hookPinUnreadChats(Class<?> dialogsCls) {
        String getDialogsName = Obfuscate.getMethodName("DialogsActivity", "getDialogsArray");
        Method m = ReflectHelper.findMethodExactIfExists(
                dialogsCls, getDialogsName, int.class, int.class, int.class, boolean.class);
        if (m == null && !"getDialogsArray".equals(getDialogsName)) {
            m = ReflectHelper.findMethodExactIfExists(
                    dialogsCls, "getDialogsArray", int.class, int.class, int.class, boolean.class);
        }
        if (m == null) return;

        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                ChatListConfig.State cfg = ChatListConfig.load();
                boolean stripArchive = false;
                if (param.args != null && param.args.length >= 3
                        && param.args[1] instanceof Integer
                        && param.args[2] instanceof Integer) {
                    stripArchive = shouldStripArchiveFolderFromDialogsArray(
                            cfg, (Integer) param.args[1], (Integer) param.args[2]);
                }
                boolean reorderUnread = cfg.enabled && (cfg.pinUnreadChatsOnTop || cfg.unmutedUnreadFirst);
                if (!stripArchive && !reorderUnread) return;
                Object res = param.getResult();
                if (!(res instanceof ArrayList<?>)) return;
                @SuppressWarnings("unchecked")
                ArrayList<Object> list = (ArrayList<Object>) res;
                if (stripArchive && !list.isEmpty()) {
                    ArrayList<Object> stripped = stripArchiveFolderDialogs(list, d ->
                            ClassLoad.isTlInstance(d, ClassNames.TLRPC_TL_DIALOG_FOLDER, "TL_dialogFolder"));
                    if (stripped != null) {
                        list = stripped;
                        param.setResult(list);
                    }
                }
                if (!reorderUnread || list.size() <= 1) return;

                final int acc = (param.args != null && param.args.length > 0 && param.args[0] instanceof Integer)
                        ? (Integer) param.args[0] : UserConfig.getSelectedAccount();
                final int pinUnreadScope = ChatListConfig.sanitizePinUnreadScope(cfg.pinUnreadScope);
                final boolean unmutedFirst = cfg.unmutedUnreadFirst;
                final MessagesController[] mcHolder = new MessagesController[1];
                final boolean[] mcLoaded = new boolean[1];
                ArrayList<Object> partitioned = partitionDialogsUnreadOnTop(list, dialog -> {
                    boolean isFolderOrPinned = ClassLoad.isTlInstance(
                            dialog, ClassNames.TLRPC_TL_DIALOG_FOLDER, "TL_dialogFolder")
                            || MappedReflect.getBoolean(dialog, "TLRPC$Dialog", "pinned", false);
                    if (isFolderOrPinned) {
                        return classifyDialogForUnreadPin(true, false, 0L, false, pinUnreadScope, unmutedFirst);
                    }
                    boolean hasUnread = MappedReflect.getInt(dialog, "TLRPC$Dialog", "unread_count", 0) > 0
                            || MappedReflect.getBoolean(dialog, "TLRPC$Dialog", "unread_mark", false);
                    if (!hasUnread) {
                        return classifyDialogForUnreadPin(false, false, 0L, false, pinUnreadScope, unmutedFirst);
                    }
                    long did = extractDialogId(dialog);
                    if (pinUnreadScope == ChatListConfig.PIN_UNREAD_GROUPS_AND_CHANNELS && did >= 0L) {
                        return classifyDialogForUnreadPin(false, true, did, false, pinUnreadScope, unmutedFirst);
                    }
                    boolean muted = false;
                    if (did != 0L) {
                        if (!mcLoaded[0]) {
                            mcHolder[0] = MessagesController.getInstance(acc);
                            mcLoaded[0] = true;
                        }
                        muted = NotificationGuardHooks.isDialogMuted(mcHolder[0], did);
                    }
                    return classifyDialogForUnreadPin(false, true, did, muted, pinUnreadScope, unmutedFirst);
                });
                if (partitioned != null) {
                    param.setResult(partitioned);
                }
            }
        });
    }

    private static long extractDialogId(Object dialog) {
        if (dialog == null) return 0L;
        long did = MappedReflect.getLong(dialog, MappingKeys.OWNER_TLRPC_DIALOG, MappingKeys.FIELD_ID, 0L);
        if (did == 0L) {
            did = GhostPeerResolver.dialogIdFromPeer(
                    MappedReflect.getObject(dialog, MappingKeys.OWNER_TLRPC_DIALOG, MappingKeys.FIELD_PEER));
        }
        return did;
    }

    private static void hookHideContactsOnTelegram() {
        Class<?> adapterCls = ClassLoad.getClass(ClassNames.DIALOGS_ADAPTER, Utils.classLoader, false);
        if (adapterCls == null) return;
        String sortName = Obfuscate.getMethodName("DialogsAdapter", "sortOnlineContacts");
        Method m = ReflectHelper.findMethodExactIfExists(adapterCls, sortName, boolean.class);
        if (m == null && !"sortOnlineContacts".equals(sortName)) {
            m = ReflectHelper.findMethodExactIfExists(adapterCls, "sortOnlineContacts", boolean.class);
        }
        if (m == null) return;
        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                ChatListConfig.State cfg = ChatListConfig.load();
                if (!cfg.enabled || !cfg.hideContactsOnTelegram || param.thisObject == null) return;
                try {
                    Object list = MappedReflect.getObject(param.thisObject, "DialogsAdapter", "onlineContacts");
                    if (list instanceof java.util.List<?>) {
                        ((java.util.List<?>) list).clear();
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    private static void hookStyledUnicodeSearch() {
        Class<?> auCls = ClassLoad.getClass(ClassNames.ANDROID_UTILITIES, Utils.classLoader, false);
        if (auCls == null) return;
        String mName = Obfuscate.getMethodName("AndroidUtilities", "translitSafe");
        Method m = ReflectHelper.findMethodExactIfExists(auCls, mName, String.class);
        if (m == null && !"translitSafe".equals(mName)) {
            m = ReflectHelper.findMethodExactIfExists(auCls, "translitSafe", String.class);
        }
        if (m == null || !Modifier.isStatic(m.getModifiers())) return;
        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                ChatListConfig.State cfg = ChatListConfig.load();
                if (!cfg.enabled || !cfg.findStyledUnicodeNames) return;
                if (param.args != null && param.args.length > 0 && param.args[0] instanceof String) {
                    String orig = (String) param.args[0];
                    String folded = StyledTextNormalizer.foldStyledLetters(orig);
                    if (folded != null && !folded.equals(orig)) {
                        param.args[0] = folded;
                    }
                }
            }
        });
    }

    private static void hookFolderTabCounters() {
        Class<?> implCls = ClassLoad.getClass(ClassNames.FILTER_TABS_DELEGATE_IMPL, Utils.classLoader, false);
        if (implCls == null) return;
        Method getCounterM = MappedReflect.resolveInstanceMethod(
                implCls, "DialogsActivity$FilterTabsDelegateImpl", "getTabCounter", int.class);
        if (getCounterM == null) return;
        final Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
        HMethod.hookMethod(getCounterM, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                ChatListConfig.State cfg = ChatListConfig.load();
                if (cfg.enabled && cfg.hideFolderTabCounters) {
                    param.setResult(0);
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                ChatListConfig.State cfg = ChatListConfig.load();
                if (!cfg.enabled || cfg.hideFolderTabCounters) return;
                if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof Integer)) return;
                int tabId = (Integer) param.args[0];
                Object dialogs = resolveOuterDialogsFromDelegate(param.thisObject, dialogsCls);
                if (dialogs == null) return;
                if (cfg.countUnmutedOnly) {
                    int unmuted = computeUnmutedUnreadCountForTab(dialogs, tabId);
                    if (unmuted >= 0) {
                        param.setResult(unmuted);
                    }
                    return;
                }
                if (!cfg.isAutoCategoryTabsActive()) return;
                if (!(param.getResult() instanceof Integer) || ((Integer) param.getResult()) > 0) return;
                int live = AutoCategoryFolders.computeLiveUnreadCountForTab(dialogs, tabId);
                if (live > 0) {
                    param.setResult(live);
                }
            }
        });
    }

    private static int computeUnmutedUnreadCountForTab(Object dialogsActivity, int tabId) {
        if (dialogsActivity == null) return -1;
        try {
            int acc = MappedReflect.getInt(dialogsActivity, "BaseFragment", "currentAccount",
                    UserConfig.getSelectedAccount());
            MessagesController mcWrap = MessagesController.getInstance(acc);
            Object mc = mcWrap != null ? mcWrap.getMessagesControllerObject() : null;
            if (mc == null) return -1;

            if (tabId == Integer.MAX_VALUE) {
                return countUnreadFromDialogsDict(mcWrap, mc, acc, 0L, true);
            }

            List<Object> filters = AutoCategoryFolders.getMcDialogFiltersList(mc);
            if (filters != null) {
                for (Object df : filters) {
                    if (df == null) continue;
                    int fid = AutoCategoryFolders.extractDialogFilterId(df);
                    int localId = MappedReflect.getInt(df, "DialogFilter", "localId", -1);
                    if (localId == tabId || fid == tabId) {
                        if (fid == 0) {
                            return countUnreadFromDialogsDict(mcWrap, mc, acc, 0L, true);
                        }
                        Object dialogsObj = MappedReflect.getObject(df, "DialogFilter", "dialogs");
                        if (!(dialogsObj instanceof Collection<?>)) return 0;
                        return countUnmutedUnreadDialogs(
                                (Collection<?>) dialogsObj,
                                AutoCategoryFolders::isDialogUnread,
                                d -> {
                                    long did = extractDialogId(d);
                                    return HiddenChatsConfig.isHidden(acc, did)
                                            || (did != 0L && NotificationGuardHooks.isDialogMuted(mcWrap, did));
                                });
                    }
                }
            }
            if (tabId == 0) {
                return countUnreadFromDialogsDict(mcWrap, mc, acc, 0L, true);
            }
        } catch (Throwable ignored) {}
        return -1;
    }

    private static int countUnreadFromDialogsDict(
            MessagesController mcWrap, Object mc, int account, long excludeDialogId, boolean unmutedOnly) {
        try {
            Object dictObj = MappedReflect.getObject(mc, "MessagesController", "dialogs_dict");
            if (dictObj == null) return 0;
            Method sizeM = ReflectHelper.findMethodInHierarchy(dictObj.getClass(), "size");
            Method keyAtM = ReflectHelper.findMethodInHierarchy(dictObj.getClass(), "keyAt", int.class);
            Method valAtM = ReflectHelper.findMethodInHierarchy(dictObj.getClass(), "valueAt", int.class);
            if (sizeM == null || keyAtM == null || valAtM == null) return 0;
            int n = ((Number) sizeM.invoke(dictObj)).intValue();
            int count = 0;
            for (int i = 0; i < n; i++) {
                long did = ((Number) keyAtM.invoke(dictObj, i)).longValue();
                if (excludeDialogId != 0L && did == excludeDialogId) continue;
                Object dialog = valAtM.invoke(dictObj, i);
                if (dialog == null) continue;
                if (ClassLoad.isTlInstance(dialog, ClassNames.TLRPC_TL_DIALOG_FOLDER, "TL_dialogFolder")) continue;
                if (MappedReflect.getInt(dialog, "TLRPC$Dialog", "folder_id", 0) != 0) continue;
                if (HiddenChatsConfig.isHidden(account, did)) continue;
                if (!AutoCategoryFolders.isDialogUnread(dialog)) continue;
                if (unmutedOnly && did != 0L && NotificationGuardHooks.isDialogMuted(mcWrap, did)) continue;
                count++;
            }
            return count;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static void hookLoopFolderTabs(Class<?> dialogsCls) {
        String createViewName = Obfuscate.getMethodName("DialogsActivity", "createView");
        Method createViewM = ReflectHelper.findMethodInHierarchy(dialogsCls, createViewName, Context.class);
        if (createViewM == null && !"createView".equals(createViewName)) {
            createViewM = ReflectHelper.findMethodInHierarchy(dialogsCls, "createView", Context.class);
        }
        if (createViewM == null) return;
        HMethod.hookMethod(createViewM, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (param.thisObject == null || !isMainDialogsActivity(param.thisObject)) return;
                if (!(param.getResult() instanceof ViewGroup)) return;
                attachLoopFolderTabsObserver(param.thisObject, (ViewGroup) param.getResult());
            }
        });
    }

    private static void attachLoopFolderTabsObserver(Object dialogsActivity, ViewGroup root) {
        if (dialogsActivity == null || root == null) return;
        LOOP_VIEW_TO_DIALOGS.put(root, dialogsActivity);
        if (Boolean.TRUE.equals(root.getTag(TAG_LOOP_TABS_GUARD))) return;
        root.setTag(TAG_LOOP_TABS_GUARD, Boolean.TRUE);
        Class<?> viewCls = root.getClass();
        if (!HOOKED_LOOP_VIEW_CLASSES.add(viewCls)) return;
        Method dispatchM = ReflectHelper.findMethodInHierarchy(viewCls, "dispatchTouchEvent", MotionEvent.class);
        if (dispatchM == null) return;
        HMethod.hookMethod(dispatchM, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                ChatListConfig.State cfg = ChatListConfig.load();
                if (!cfg.enabled || !cfg.loopFolderTabs) return;
                if (!(param.thisObject instanceof View)) return;
                View v = (View) param.thisObject;
                if (!Boolean.TRUE.equals(v.getTag(TAG_LOOP_TABS_GUARD))) return;
                Object dialogs = LOOP_VIEW_TO_DIALOGS.get(v);
                if (dialogs == null || !isMainDialogsActivity(dialogs)) return;
                if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof MotionEvent)) return;
                MotionEvent ev = (MotionEvent) param.args[0];

                float[] state = v.getTag(TAG_LOOP_TABS_STATE) instanceof float[]
                        ? (float[]) v.getTag(TAG_LOOP_TABS_STATE) : null;
                if (state == null) {
                    state = new float[]{-1f, -1f, 0f};
                    v.setTag(TAG_LOOP_TABS_STATE, state);
                }
                float d = v.getResources().getDisplayMetrics().density;
                int action = ev.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    float edgeBand = 76f * d;
                    float topHeader = 110f * d;
                    int w = v.getWidth();
                    if (ev.getY() > topHeader && ev.getX() > edgeBand && (w <= 0 || ev.getX() < w - edgeBand)) {
                        state[0] = ev.getX();
                        state[1] = ev.getY();
                        state[2] = 0f;
                    } else {
                        state[0] = -1f;
                        state[2] = 0f;
                    }
                } else if (action == MotionEvent.ACTION_UP && state[0] >= 0f && state[2] == 0f) {
                    float dx = ev.getX() - state[0];
                    float dy = Math.abs(ev.getY() - state[1]);
                    state[0] = -1f;
                    state[2] = 1f;
                    if (Math.abs(dx) >= 88f * d && Math.abs(dx) > dy * 2.0f
                            && !isDialogsBlockingFolderWrap(dialogs)) {
                        boolean rtl = Translator.isRtl();
                        int delta = (dx > 0f) ? (rtl ? 1 : -1) : (rtl ? -1 : 1);
                        maybeWrapFolderTab(dialogs, delta);
                    }
                } else if (action == MotionEvent.ACTION_CANCEL) {
                    state[0] = -1f;
                    state[2] = 0f;
                }
            }
        });
    }

    private static boolean isDialogsBlockingFolderWrap(Object dialogs) {
        try {
            Object ab = MappedReflect.getObject(dialogs, "BaseFragment", "actionBar");
            if (ab != null) {
                if (MappedReflect.getBoolean(ab, "ActionBar", "isSearchFieldVisible", false)) {
                    return true;
                }
                Object actionMode = MappedReflect.getObject(ab, "ActionBar", "actionMode");
                if (actionMode instanceof View && ((View) actionMode).getVisibility() == View.VISIBLE) {
                    return true;
                }
            }
            Object pagesObj = MappedReflect.getObject(dialogs, "DialogsActivity", "viewPages");
            if (pagesObj instanceof View[]) {
                View[] pages = (View[]) pagesObj;
                if (pages.length > 0 && pages[0] instanceof ViewGroup) {
                    ViewGroup activePage = (ViewGroup) pages[0];
                    if (Math.abs(activePage.getTranslationX()) > 2f) {
                        return true;
                    }
                    if (hasHorizontallyTranslatedChildRow(activePage, 0)) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean hasHorizontallyTranslatedChildRow(ViewGroup vg, int depth) {
        if (vg == null || depth > 3) return false;
        for (int i = 0, n = vg.getChildCount(); i < n; i++) {
            View child = vg.getChildAt(i);
            if (child == null || child.getVisibility() != View.VISIBLE) continue;
            if (Math.abs(child.getTranslationX()) > 4f) {
                return true;
            }
            if (child instanceof ViewGroup && hasHorizontallyTranslatedChildRow((ViewGroup) child, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    private static int readCurrentFilterTabId(Object ftv) {
        if (ftv == null) return Integer.MIN_VALUE;
        try {
            Method curIdM = ReflectHelper.findMethodExactIfExists(ftv.getClass(), "getCurrentTabId");
            if (curIdM != null) {
                Object curIdObj = curIdM.invoke(ftv);
                if (curIdObj instanceof Integer) {
                    return (Integer) curIdObj;
                }
            }
        } catch (Throwable ignored) {}
        return MappedReflect.getInt(ftv, "FilterTabsView", "selectedTabId", Integer.MIN_VALUE);
    }

    private static void maybeWrapFolderTab(Object dialogs, int delta) {
        try {
            Object ftv = MappedReflect.getObject(dialogs, "DialogsActivity", "filterTabsView");
            if (ftv == null) return;
            Object tabsObj = MappedReflect.getObject(ftv, "FilterTabsView", "tabs");
            if (!(tabsObj instanceof List<?>)) return;
            List<?> tabs = (List<?>) tabsObj;
            int count = tabs.size();
            if (count < 2) return;

            int curId = readCurrentFilterTabId(ftv);
            if (curId == Integer.MIN_VALUE) return;

            int curIdx = -1;
            for (int i = 0; i < count; i++) {
                Object t = tabs.get(i);
                if (t != null && MappedReflect.getInt(t, "FilterTabsView$Tab", "id", Integer.MIN_VALUE) == curId) {
                    curIdx = i;
                    break;
                }
            }
            if (curIdx < 0) return;
            // Only wrap when crossing either edge!
            if (!((curIdx == 0 && delta < 0) || (curIdx == count - 1 && delta > 0))) {
                return;
            }
            int nextIdx = wrapTabIndex(curIdx, delta, count);
            Object nextTab = tabs.get(nextIdx);
            if (nextTab == null) return;

            String scrollTabName = Obfuscate.getMethodName("FilterTabsView", "scrollToTab");
            Method scrollTabM = ReflectHelper.findMethodInHierarchy(
                    ftv.getClass(), scrollTabName, nextTab.getClass(), int.class);
            if (scrollTabM == null && !"scrollToTab".equals(scrollTabName)) {
                scrollTabM = ReflectHelper.findMethodInHierarchy(
                        ftv.getClass(), "scrollToTab", nextTab.getClass(), int.class);
            }
            if (scrollTabM != null) {
                scrollTabM.setAccessible(true);
                scrollTabM.invoke(ftv, nextTab, nextIdx);
                return;
            }
            int nextTabId = MappedReflect.getInt(nextTab, "FilterTabsView$Tab", "id", -1);
            if (nextTabId >= 0) {
                String scrollFolderName = Obfuscate.getMethodName("DialogsActivity", "scrollToFolder");
                Method scrollFolderM = ReflectHelper.findMethodExactIfExists(
                        dialogs.getClass(), scrollFolderName, int.class);
                if (scrollFolderM == null && !"scrollToFolder".equals(scrollFolderName)) {
                    scrollFolderM = ReflectHelper.findMethodExactIfExists(
                            dialogs.getClass(), "scrollToFolder", int.class);
                }
                if (scrollFolderM != null) {
                    scrollFolderM.setAccessible(true);
                    scrollFolderM.invoke(dialogs, nextTabId);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookChatBackButtonUnreadBadge() {
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;

        String createViewName = Obfuscate.getMethodName("ChatActivity", "createView");
        Method cvM = ReflectHelper.findMethodInHierarchy(chatCls, createViewName, Context.class);
        if (cvM == null && !"createView".equals(createViewName)) {
            cvM = ReflectHelper.findMethodInHierarchy(chatCls, "createView", Context.class);
        }
        if (cvM != null) {
            HMethod.hookMethod(cvM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    updateBackButtonBadgeForChat(param.thisObject);
                }
            });
        }

        String onResumeName = Obfuscate.getMethodName("ChatActivity", "onResume");
        Method resumeM = ReflectHelper.findMethodInHierarchy(chatCls, onResumeName);
        if (resumeM == null && !"onResume".equals(onResumeName)) {
            resumeM = ReflectHelper.findMethodInHierarchy(chatCls, "onResume");
        }
        if (resumeM != null) {
            HMethod.hookMethod(resumeM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    updateBackButtonBadgeForChat(param.thisObject);
                }
            });
        }

        if (!backBadgeNotifHookInstalled) {
            Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATION_CENTER, Utils.classLoader, false);
            if (ncCls != null) {
                String postName = Obfuscate.getMethodName("NotificationCenter", "postNotificationName");
                Method postM = ReflectHelper.findMethodExactIfExists(ncCls, postName, int.class, Object[].class);
                if (postM == null && !"postNotificationName".equals(postName)) {
                    postM = ReflectHelper.findMethodExactIfExists(ncCls, "postNotificationName", int.class, Object[].class);
                }
                if (postM != null) {
                    backBadgeNotifHookInstalled = true;
                    HMethod.hookMethod(postM, new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            if (LIVE_CHAT_BACK_BADGES.isEmpty()) return;
                            ChatListConfig.State cfg = ChatListConfig.load();
                            if (!cfg.enabled || !cfg.unreadBadgeOnBackButton) return;
                            if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Integer)) return;
                            int id = (Integer) param.args[0];
                            if (id != NotificationCenter.getDialogsNeedReload()) return;
                            long now = System.currentTimeMillis();
                            if (now - lastBackBadgeRefreshMs < 250L) return;
                            lastBackBadgeRefreshMs = now;
                            MainThread.post(() -> {
                                List<Object> chats = new ArrayList<>(LIVE_CHAT_BACK_BADGES.keySet());
                                for (Object c : chats) {
                                    updateBackButtonBadgeForChat(c);
                                }
                            });
                        }
                    });
                }
            }
        }
    }

    private static void updateBackButtonBadgeForChat(Object chatObj) {
        if (chatObj == null) return;
        try {
            Object actionBarObj = MappedReflect.getObject(chatObj, "BaseFragment", "actionBar");
            if (!(actionBarObj instanceof FrameLayout)) return;
            FrameLayout actionBar = (FrameLayout) actionBarObj;
            ChatListConfig.State cfg = ChatListConfig.load();

            TextView badge = actionBar.findViewWithTag(TAG_BACK_UNREAD_BADGE);
            if (!cfg.enabled || !cfg.unreadBadgeOnBackButton || isFragmentInPreviewMode(chatObj)) {
                if (badge != null) badge.setVisibility(View.GONE);
                return;
            }
            Object backBtnObj = MappedReflect.getObject(actionBar, "ActionBar", "backButtonImageView");
            if (!(backBtnObj instanceof View)) return;
            View backBtn = (View) backBtnObj;
            if (backBtn.getVisibility() != View.VISIBLE) {
                if (badge != null) badge.setVisibility(View.GONE);
                return;
            }

            if (badge == null) {
                Context ctx = actionBar.getContext();
                if (ctx == null) return;
                badge = new TextView(ctx);
                badge.setTag(TAG_BACK_UNREAD_BADGE);
                badge.setClickable(false);
                badge.setFocusable(false);
                badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                badge.setGravity(Gravity.CENTER);
                badge.setTextColor(0xFFFFFFFF);
                badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
                badge.setTypeface(AndroidHelpers.mediumTypeface());
                int padH = AndroidHelpers.dp(ctx, 4.5f);
                badge.setPadding(padH, 0, padH, 0);
                badge.setMinimumWidth(AndroidHelpers.dp(ctx, 16));
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setCornerRadius(AndroidHelpers.dp(ctx, 8));
                UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
                bg.setColor(p.accentBlue);
                badge.setBackground(bg);

                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        AndroidHelpers.dp(ctx, 16),
                        Gravity.LEFT | Gravity.TOP);
                actionBar.addView(badge, lp);
            }
            final TextView fBadge = badge;
            if (!Boolean.TRUE.equals(backBtn.getTag(TAG_BACK_BADGE_LAYOUT_LISTENER))) {
                backBtn.setTag(TAG_BACK_BADGE_LAYOUT_LISTENER, Boolean.TRUE);
                backBtn.addOnLayoutChangeListener((v, left, top, right, bottom, ol, ot, or, ob) ->
                        anchorBackBadgeToButton(v, fBadge));
            }
            anchorBackBadgeToButton(backBtn, fBadge);
            LIVE_CHAT_BACK_BADGES.put(chatObj, badge);

            int acc = MappedReflect.getInt(chatObj, "BaseFragment", "currentAccount",
                    UserConfig.getSelectedAccount());
            com.magiii.televipnext.telegram.virtuals.ui.ChatActivity chat =
                    new com.magiii.televipnext.telegram.virtuals.ui.ChatActivity(chatObj);
            long activeDid = chat.getDialogId();
            MessagesController mcWrap = MessagesController.getInstance(acc);
            Object mc = mcWrap != null ? mcWrap.getMessagesControllerObject() : null;
            int unread = mc != null
                    ? countUnreadFromDialogsDict(mcWrap, mc, acc, activeDid, cfg.countUnmutedOnly)
                    : 0;
            String label = formatBackButtonBadge(unread);
            if (label.isEmpty()) {
                badge.setVisibility(View.GONE);
            } else {
                badge.setText(label);
                badge.setVisibility(backBtn.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE);
                anchorBackBadgeToButton(backBtn, badge);
            }
        } catch (Throwable ignored) {}
    }

    private static void anchorBackBadgeToButton(View backBtn, TextView badge) {
        if (backBtn == null || badge == null) return;
        if (!(badge.getLayoutParams() instanceof FrameLayout.LayoutParams)) return;
        Context ctx = badge.getContext();
        int width = backBtn.getWidth();
        if (width <= 0) return;
        boolean rtl = Translator.isRtl();
        int targetLeft = rtl
                ? Math.max(0, backBtn.getLeft() + AndroidHelpers.dp(ctx, 4))
                : backBtn.getLeft() + Math.max(AndroidHelpers.dp(ctx, 24), width - AndroidHelpers.dp(ctx, 22));
        int targetTop = backBtn.getTop() + AndroidHelpers.dp(ctx, 8);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) badge.getLayoutParams();
        if (lp.leftMargin != targetLeft || lp.topMargin != targetTop) {
            lp.leftMargin = targetLeft;
            lp.topMargin = targetTop;
            badge.setLayoutParams(lp);
        }
    }

    private static Object resolveOuterDialogsFromDelegate(Object delegateObj, Class<?> dialogsCls) {
        if (delegateObj == null || dialogsCls == null) return null;
        Class<?> cls = delegateObj.getClass();
        Field f = DELEGATE_DIALOGS_FIELD_CACHE.get(cls);
        if (f == null) {
            for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field cand : c.getDeclaredFields()) {
                    if (!Modifier.isStatic(cand.getModifiers()) && dialogsCls.isAssignableFrom(cand.getType())) {
                        cand.setAccessible(true);
                        f = cand;
                        DELEGATE_DIALOGS_FIELD_CACHE.put(cls, f);
                        break;
                    }
                }
                if (f != null) break;
            }
        }
        if (f == null) return null;
        try {
            return f.get(delegateObj);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void hookStartupAndAutoCategoryTabs(Class<?> dialogsCls) {
        String updName = Obfuscate.getMethodName("DialogsActivity", "updateTabsMetadata");
        Set<Method> targets = new HashSet<>();
        Method m2 = ReflectHelper.findMethodExactIfExists(dialogsCls, updName, boolean.class, boolean.class);
        if (m2 == null && !"updateTabsMetadata".equals(updName)) {
            m2 = ReflectHelper.findMethodExactIfExists(dialogsCls, "updateTabsMetadata", boolean.class, boolean.class);
        }
        if (m2 == null && !"updateFilterTabs".equals(updName)) {
            m2 = ReflectHelper.findMethodExactIfExists(dialogsCls, "updateFilterTabs", boolean.class, boolean.class);
        }
        if (m2 != null) targets.add(m2);

        Method m3 = ReflectHelper.findMethodExactIfExists(dialogsCls, updName, boolean.class, boolean.class, int.class);
        if (m3 == null && !"updateFilterTabs".equals(updName)) {
            m3 = ReflectHelper.findMethodExactIfExists(dialogsCls, "updateFilterTabs", boolean.class, boolean.class, int.class);
        }
        if (m3 != null) targets.add(m3);

        if (targets.isEmpty()) return;

        BaseMethodHook hook = new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                Object dialogs = param.thisObject;
                if (dialogs == null || !isMainDialogsActivity(dialogs)) return;
                int acc = MappedReflect.getInt(dialogs, "BaseFragment", "currentAccount",
                        UserConfig.getSelectedAccount());
                AutoCategoryFolders.reconcileAccountIfNeeded(acc);
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                Object dialogs = param.thisObject;
                if (dialogs == null || !isMainDialogsActivity(dialogs)) return;
                maybeApplyStartupFolder(dialogs);
            }
        };
        for (Method target : targets) {
            HMethod.hookMethod(target, hook);
        }
    }

    private static void maybeApplyStartupFolder(Object dialogs) {
        if (dialogs == null || Boolean.TRUE.equals(APPLIED_STARTUP_TAB.get(dialogs))) return;
        ChatListConfig.State cfg = ChatListConfig.load();
        if (!cfg.enabled) return;
        int acc = MappedReflect.getInt(dialogs, "BaseFragment", "currentAccount",
                UserConfig.getSelectedAccount());
        if (acc < 0) return;
        long userId = UserConfig.getInstance(acc).getClientUserId();
        int targetFolderId = cfg.getStartupFolderId(userId);
        if (targetFolderId < 0) return;

        MessagesController mcWrap = MessagesController.getInstance(acc);
        Object mc = mcWrap != null ? mcWrap.getMessagesControllerObject() : null;
        List<Object> filters = AutoCategoryFolders.getMcDialogFiltersList(mc);
        if (filters == null) return;

        List<Integer> availableIds = new ArrayList<>(filters.size());
        boolean dropDefault = cfg.hideAllChatsTab && filters.size() > 2;
        for (Object df : filters) {
            int fid = AutoCategoryFolders.extractDialogFilterId(df);
            if (fid < 0) continue;
            if (dropDefault && fid == 0) continue;
            availableIds.add(fid);
        }

        final int fAcc = acc;
        final boolean hideAll = cfg.hideAllChatsTab;
        applyStartupTabOnce(
                APPLIED_STARTUP_TAB,
                dialogs,
                true,
                targetFolderId,
                availableIds,
                folderId -> MainThread.post(() -> scrollDialogsToFolder(dialogs, fAcc, folderId, hideAll)));
    }

    private static void scrollDialogsToFolder(
            Object dialogs, int account, int targetFolderId, boolean hideAllChatsTab) {
        if (dialogs == null || targetFolderId < 0) return;
        try {
            MessagesController mcWrap = MessagesController.getInstance(account);
            Object mc = mcWrap != null ? mcWrap.getMessagesControllerObject() : null;
            List<Object> filters = AutoCategoryFolders.getMcDialogFiltersList(mc);
            Object targetFilter = null;
            if (filters != null) {
                for (Object df : filters) {
                    if (AutoCategoryFolders.extractDialogFilterId(df) == targetFolderId) {
                        targetFilter = df;
                        break;
                    }
                }
            }
            if (targetFilter == null) return;

            int expectedTabId = targetFolderId == 0
                    ? Integer.MAX_VALUE
                    : MappedReflect.getInt(targetFilter, "DialogFilter", "localId", -1);
            Object ftv = MappedReflect.getObject(dialogs, "DialogsActivity", "filterTabsView");
            if (ftv != null && expectedTabId != -1) {
                Object tabsObj = MappedReflect.getObject(ftv, "FilterTabsView", "tabs");
                if (tabsObj instanceof List<?>) {
                    List<?> tabs = (List<?>) tabsObj;
                    int matchPos = -1;
                    Object matchTab = null;
                    for (int i = 0, n = tabs.size(); i < n; i++) {
                        Object t = tabs.get(i);
                        if (t == null) continue;
                        int tid = MappedReflect.getInt(t, "FilterTabsView$Tab", "id", Integer.MIN_VALUE);
                        if (tid == expectedTabId) {
                            matchPos = i;
                            matchTab = t;
                            break;
                        }
                    }
                    if (matchTab != null && matchPos >= 0) {
                        Method curIdM = ReflectHelper.findMethodExactIfExists(ftv.getClass(), "getCurrentTabId");
                        if (curIdM != null) {
                            Object curId = curIdM.invoke(ftv);
                            if (curId instanceof Integer && ((Integer) curId) == expectedTabId) {
                                return;
                            }
                        }
                        String scrollTabName = Obfuscate.getMethodName("FilterTabsView", "scrollToTab");
                        Method scrollTabM = ReflectHelper.findMethodInHierarchy(
                                ftv.getClass(), scrollTabName, matchTab.getClass(), int.class);
                        if (scrollTabM == null && !"scrollToTab".equals(scrollTabName)) {
                            scrollTabM = ReflectHelper.findMethodInHierarchy(
                                    ftv.getClass(), "scrollToTab", matchTab.getClass(), int.class);
                        }
                        if (scrollTabM != null) {
                            scrollTabM.setAccessible(true);
                            scrollTabM.invoke(ftv, matchTab, matchPos);
                            return;
                        }
                    }
                }
            }

            if (!hideAllChatsTab) {
                String scrollFolderName = Obfuscate.getMethodName("DialogsActivity", "scrollToFolder");
                Method scrollFolderM = ReflectHelper.findMethodExactIfExists(
                        dialogs.getClass(), scrollFolderName, int.class);
                if (scrollFolderM == null && !"scrollToFolder".equals(scrollFolderName)) {
                    scrollFolderM = ReflectHelper.findMethodExactIfExists(
                            dialogs.getClass(), "scrollToFolder", int.class);
                }
                if (scrollFolderM != null) {
                    scrollFolderM.setAccessible(true);
                    scrollFolderM.invoke(dialogs, targetFolderId);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookHideAllChatsFolderTab() {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
        Class<?> delegateImplCls = ClassLoad.getClass(ClassNames.FILTER_TABS_DELEGATE_IMPL, Utils.classLoader, false);
        Class<?> tabsCls = ClassLoad.getClass(ClassNames.FILTER_TABS_VIEW, Utils.classLoader, false);
        Class<?> filterCls = ClassLoad.getClass(ClassNames.DIALOG_FILTER, Utils.classLoader, false);

        if (mcCls != null) {
            String getFiltersName = Obfuscate.getMethodName("MessagesController", "getDialogFilters");
            Method getFiltersM = ReflectHelper.findMethodExactIfExists(mcCls, getFiltersName);
            if (getFiltersM == null && !"getDialogFilters".equals(getFiltersName)) {
                getFiltersM = ReflectHelper.findMethodExactIfExists(mcCls, "getDialogFilters");
            }
            if (getFiltersM != null && getFiltersM.getReturnType() == ArrayList.class) {
                final String isDefaultName = Obfuscate.getMethodName("DialogFilter", "isDefault");
                final Class<?> fFilterCls = filterCls;
                HMethod.hookMethod(getFiltersM, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (IN_HIDE_ALL_DIALOGS_SCOPE.get()[0] <= 0) return;
                        ChatListConfig.State cfg = ChatListConfig.load();
                        if (!cfg.enabled || !cfg.hideAllChatsTab) return;
                        Object res = param.getResult();
                        if (!(res instanceof ArrayList<?>)) return;
                        ArrayList<Object> filtered = filterOutDefaultDialogFilter(
                                (List<?>) res, item -> isDefaultDialogFilter(item, fFilterCls, isDefaultName));
                        if (filtered != null) {
                            param.setResult(filtered);
                        }
                    }
                });
            }
        }

        hookFilterScope(dialogsCls, "DialogsActivity");
        hookFilterScope(delegateImplCls, "DialogsActivity$FilterTabsDelegateImpl");

        if (tabsCls != null) {
            Method getDefaultTabM = ReflectHelper.findMethodExactIfExists(tabsCls, "getDefaultTabId");
            Method getFirstTabM = ReflectHelper.findMethodExactIfExists(tabsCls, "getFirstTabId");
            Method getTabsCountM = ReflectHelper.findMethodExactIfExists(tabsCls, "getTabsCount");
            String hasTabName = Obfuscate.getMethodName("FilterTabsView", "hasTab");
            Method hasTabM = ReflectHelper.findMethodExactIfExists(tabsCls, hasTabName, int.class);
            if (hasTabM == null && !"hasTab".equals(hasTabName)) {
                hasTabM = ReflectHelper.findMethodExactIfExists(tabsCls, "hasTab", int.class);
            }
            final Method fGetFirst = getFirstTabM;
            final Method fGetCount = getTabsCountM;
            final Method fHasTab = hasTabM;
            if (getDefaultTabM != null && fGetFirst != null && fGetCount != null && fHasTab != null) {
                HMethod.hookMethod(getDefaultTabM, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        ChatListConfig.State cfg = ChatListConfig.load();
                        if (!cfg.enabled || !cfg.hideAllChatsTab || param.thisObject == null) return;
                        if (!(param.getResult() instanceof Integer)) return;
                        try {
                            int defId = (Integer) param.getResult();
                            int count = (Integer) fGetCount.invoke(param.thisObject);
                            int firstId = (Integer) fGetFirst.invoke(param.thisObject);
                            boolean hasDef = Boolean.TRUE.equals(fHasTab.invoke(param.thisObject, defId));
                            int effective = resolveEffectiveDefaultTabId(true, defId, firstId, count, hasDef);
                            if (effective != defId) {
                                param.setResult(effective);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }
        }
    }

    private static void hookFilterScope(Class<?> cls, String ownerKey) {
        if (cls == null) return;
        String callersCsv = Obfuscate.getMethodName(ownerKey, "dialogFilterCallers");
        if (callersCsv == null || callersCsv.isEmpty() || "dialogFilterCallers".equals(callersCsv)) {
            return;
        }
        Set<String> callerSet = new HashSet<>();
        for (String token : callersCsv.split(",")) {
            String t = token.trim();
            if (!t.isEmpty()) callerSet.add(t);
        }
        if (callerSet.isEmpty()) return;
        for (Method m : cls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && callerSet.contains(m.getName())) {
                HMethod.hookMethod(m, FILTER_SCOPE_HOOK);
            }
        }
    }

    private static boolean isDefaultDialogFilter(Object item, Class<?> filterCls, String isDefaultName) {
        if (item == null) return false;
        if (filterCls != null && !filterCls.isInstance(item)) return false;
        try {
            Class<?> itemCls = item.getClass();
            String cacheKey = itemCls.getName() + "|" + isDefaultName;
            Object cached = IS_DEFAULT_FILTER_METHOD_CACHE.get(cacheKey);
            Method m;
            if (cached == null) {
                m = ReflectHelper.findMethodExactIfExists(itemCls, isDefaultName);
                if (m == null && !"isDefault".equals(isDefaultName)) {
                    m = ReflectHelper.findMethodExactIfExists(itemCls, "isDefault");
                }
                if (m != null && m.getReturnType() == boolean.class) {
                    m.setAccessible(true);
                    IS_DEFAULT_FILTER_METHOD_CACHE.put(cacheKey, m);
                } else {
                    m = null;
                    IS_DEFAULT_FILTER_METHOD_CACHE.put(cacheKey, MISSING_MEMBER);
                }
            } else {
                m = cached instanceof Method ? (Method) cached : null;
            }
            if (m != null) {
                return Boolean.TRUE.equals(m.invoke(item));
            }
        } catch (Throwable ignored) {}
        return false;
    }

    static ArrayList<Object> filterOutDefaultDialogFilter(
            List<?> filters, Predicate<Object> isDefaultFilter) {
        if (filters == null || filters.size() <= 2 || isDefaultFilter == null) {
            return null;
        }
        ArrayList<Object> filtered = new ArrayList<>(filters.size());
        boolean removedDefault = false;
        for (int i = 0, n = filters.size(); i < n; i++) {
            Object item = filters.get(i);
            if (item == null) continue;
            if (!removedDefault && isDefaultFilter.test(item)) {
                removedDefault = true;
                continue;
            }
            filtered.add(item);
        }
        if (!removedDefault || filtered.size() < 2) {
            return null;
        }
        return filtered;
    }

    static int resolveEffectiveDefaultTabId(
            boolean hideAllChats, int defaultTabId, int firstTabId, int tabsCount, boolean hasDefaultTab) {
        if (hideAllChats && tabsCount > 0 && !hasDefaultTab) {
            return firstTabId;
        }
        return defaultTabId;
    }

    public static void refreshFolderTabsOnActiveDialogs() {
        if (ChatListConfig.isEnabled()) {
            ensureChatListConfigHooks();
        }
        if (ChatListConfig.isAutoCategoryTabsActive() || ChatListConfig.isEnabled()) {
            AutoCategoryFolders.init();
        }
        List<Object> snapshot = ActiveDialogsTracker.getLiveDialogs();
        String updName = Obfuscate.getMethodName("DialogsActivity", "updateTabsMetadata");
        MainThread.post(() -> {
            Set<Integer> accountsToReload = new HashSet<>();
            int selected = UserConfig.getSelectedAccount();
            if (selected >= 0) {
                accountsToReload.add(selected);
            }
            for (Object dialogs : snapshot) {
                if (dialogs == null) continue;
                int acc = MappedReflect.getInt(dialogs, "BaseFragment", "currentAccount", -1);
                if (acc >= 0) {
                    accountsToReload.add(acc);
                }
            }
            for (int account : accountsToReload) {
                AutoCategoryFolders.reconcileAccount(account, false);
            }
            for (Object dialogs : snapshot) {
                if (dialogs == null || !isMainDialogsActivity(dialogs)) continue;
                try {
                    Method m = ReflectHelper.findMethodExactIfExists(
                            dialogs.getClass(), updName, boolean.class, boolean.class);
                    if (m == null && !"updateTabsMetadata".equals(updName)) {
                        m = ReflectHelper.findMethodExactIfExists(
                                dialogs.getClass(), "updateTabsMetadata", boolean.class, boolean.class);
                    }
                    if (m == null && !"updateFilterTabs".equals(updName)) {
                        m = ReflectHelper.findMethodExactIfExists(
                                dialogs.getClass(), "updateFilterTabs", boolean.class, boolean.class);
                    }
                    if (m != null) {
                        m.setAccessible(true);
                        m.invoke(dialogs, true, true);
                    }
                } catch (Throwable ignored) {}
            }
            for (int account : accountsToReload) {
                NotificationCenter.postDialogFiltersUpdated(account);
                NotificationCenter.postDialogsNeedReload(account);
            }
        });
    }

    /**
     * Attaches the header title long-press handler for {@link HiddenChatsHooks}.
     */
    public static void attachUnifiedTitleLongPress(View titleView) {
        if (titleView == null) return;
        if (!Boolean.TRUE.equals(titleView.getTag(TAG_TITLE_LONG_PRESS)) || !titleView.isLongClickable()) {
            titleView.setTag(TAG_TITLE_LONG_PRESS, Boolean.TRUE);
            titleView.setLongClickable(true);
            titleView.setOnLongClickListener(v -> {
                HiddenChatsConfig.State hs = HiddenChatsConfig.load();
                if (hs.enabled && hs.hasPinConfigured() && hs.triggerTitleLongPress) {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    HiddenChatsHooks.openVaultWithAuth(Utils.getCurrentActivity());
                    return true;
                }
                return false;
            });
        }
        if (!Boolean.TRUE.equals(titleView.getTag(TAG_TITLE_TAP_OBSERVER))) {
            titleView.setTag(TAG_TITLE_TAP_OBSERVER, Boolean.TRUE);
            final int touchSlop = ViewConfiguration.get(titleView.getContext()).getScaledTouchSlop();
            final long longPressTimeout = ViewConfiguration.getLongPressTimeout();
            titleView.setOnTouchListener(new View.OnTouchListener() {
                private float downX;
                private float downY;
                private long downTime;
                private boolean tracking;
                private boolean moved;

                @Override
                public boolean onTouch(View v, MotionEvent event) {
                    int action = event.getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN) {
                        downX = event.getX();
                        downY = event.getY();
                        downTime = event.getEventTime();
                        tracking = true;
                        moved = false;
                    } else if (action == MotionEvent.ACTION_MOVE && tracking && !moved) {
                        float dx = event.getX() - downX;
                        float dy = event.getY() - downY;
                        if (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop) {
                            moved = true;
                        }
                    } else if (action == MotionEvent.ACTION_CANCEL) {
                        tracking = false;
                        moved = false;
                    } else if (action == MotionEvent.ACTION_UP) {
                        boolean validTap = tracking && !moved
                                && event.getEventTime() >= downTime
                                && (event.getEventTime() - downTime) < longPressTimeout;
                        tracking = false;
                        moved = false;
                        if (validTap) {
                            HiddenChatsHooks.handleTitleTap(v);
                        }
                    }
                    return false;
                }
            });
        }
    }

    /**
     * Binds the unified title long-press trigger to ActionBar title view(s) ONLY.
     * Never attach long-click listeners to {@code DialogStoriesCell} or its {@code titleView},
     * which are {@code MATCH_PARENT}-width overlays sitting above {@code ActionBar} in Telegram 13.4+.
     */
    public static void bindDialogsTitleLongPressTargets(Object dialogsActivity, Object actionBar) {
        if (actionBar == null) return;
        ACTIVE_DIALOGS_ACTION_BARS.put(actionBar, Boolean.TRUE);
        Object tvObj = MappedReflect.getObject(actionBar, "ActionBar", "titleTextView");
        if (tvObj instanceof Object[]) {
            for (Object el : (Object[]) tvObj) {
                if (el instanceof View && el != actionBar) {
                    attachUnifiedTitleLongPress((View) el);
                }
            }
        }
    }

    private static void hookChatPreviewActionButtons() {
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;
        String createViewName = Obfuscate.getMethodName("ChatActivity", "createView");
        Method m = ReflectHelper.findMethodInHierarchy(chatCls, createViewName, Context.class);
        if (m == null && !"createView".equals(createViewName)) {
            m = ReflectHelper.findMethodInHierarchy(chatCls, "createView", Context.class);
        }
        if (m == null) return;
        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                ChatListConfig.State cfg = ChatListConfig.load();
                if (!cfg.enabled || !cfg.chatPreviewActionButtons || param.thisObject == null) return;
                if (!isFragmentInPreviewMode(param.thisObject)) return;
                if (!(param.getResult() instanceof ViewGroup)) return;
                try {
                    attachChatPreviewActionBar(param.thisObject, (ViewGroup) param.getResult());
                } catch (Throwable ignored) {}
            }
        });
    }

    private static boolean isFragmentInPreviewMode(Object fragment) {
        if (fragment == null) return false;
        if (MappedReflect.getBoolean(fragment, "BaseFragment", "inPreviewMode", false)) {
            return true;
        }
        try {
            Method m = ReflectHelper.findMethodInHierarchy(fragment.getClass(), "isInPreviewMode");
            if (m != null && m.getReturnType() == boolean.class) {
                return Boolean.TRUE.equals(m.invoke(fragment));
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static void attachChatPreviewActionBar(Object chatFrag, ViewGroup root) {
        if (root.findViewWithTag(TAG_PREVIEW_ACTIONS_BAR) != null) return;
        Context ctx = root.getContext();
        if (ctx == null) return;
        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        Typeface mediumTf = AndroidHelpers.mediumTypeface();
        int padH = UiSheetComponents.dp(ctx, 10);
        int padV = UiSheetComponents.dp(ctx, 8);

        LinearLayout bar = new LinearLayout(ctx);
        bar.setTag(TAG_PREVIEW_ACTIONS_BAR);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(padH, padV, padH, padV);
        bar.setBackground(UiDesign.createCardDrawable(p, UiSheetComponents.dp(ctx, 18)));
        bar.setElevation(UiSheetComponents.dp(ctx, 6));

        String openLabel = LocaleController.getString(ctx, "OpenChat");
        if (openLabel == null || openLabel.trim().isEmpty()) {
            openLabel = LocaleController.getString(ctx, "Open");
        }
        if (openLabel == null || openLabel.trim().isEmpty()) {
            openLabel = "Open";
        }
        TextView openBtn = UiSheetComponents.createActionButton(
                ctx, p, mediumTf, openLabel, UiSheetComponents.BUTTON_PRIMARY);
        openBtn.setOnClickListener(v -> expandPreviewChat(chatFrag));

        TextView closeBtn = UiSheetComponents.createActionButton(
                ctx, p, mediumTf, Translator.get(Keys.Cancel), UiSheetComponents.BUTTON_SECONDARY);
        closeBtn.setOnClickListener(v -> finishPreviewChat(chatFrag));

        LinearLayout.LayoutParams btnLp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        btnLp1.setMarginEnd(UiSheetComponents.dp(ctx, 8));
        LinearLayout.LayoutParams btnLp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bar.addView(openBtn, btnLp1);
        bar.addView(closeBtn, btnLp2);

        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        int m = UiSheetComponents.dp(ctx, 12);
        barLp.setMargins(m, 0, m, m);
        root.addView(bar, barLp);
    }

    private static void expandPreviewChat(Object chatFrag) {
        if (chatFrag == null) return;
        try {
            Object parentLayout = MappedReflect.getObject(chatFrag, "BaseFragment", "parentLayout");
            if (parentLayout != null) {
                String expandName = Obfuscate.getMethodName("ActionBarLayout", "expandPreviewFragment");
                Method expand = expandName != null
                        ? ReflectHelper.findMethodInHierarchy(parentLayout.getClass(), expandName)
                        : null;
                if (expand == null && !"expandPreviewFragment".equals(expandName)) {
                    expand = ReflectHelper.findMethodInHierarchy(parentLayout.getClass(), "expandPreviewFragment");
                }
                if (expand != null) {
                    expand.invoke(parentLayout);
                    return;
                }
            }
            String finishPrevName = Obfuscate.getMethodName("BaseFragment", "finishPreviewFragment");
            Method finishPrev = finishPrevName != null
                    ? ReflectHelper.findMethodInHierarchy(chatFrag.getClass(), finishPrevName)
                    : null;
            if (finishPrev == null && !"finishPreviewFragment".equals(finishPrevName)) {
                finishPrev = ReflectHelper.findMethodInHierarchy(chatFrag.getClass(), "finishPreviewFragment");
            }
            if (finishPrev != null) {
                finishPrev.invoke(chatFrag);
            }
            com.magiii.televipnext.telegram.virtuals.ui.ChatActivity chat =
                    new com.magiii.televipnext.telegram.virtuals.ui.ChatActivity(chatFrag);
            long did = chat.getDialogId();
            Activity act = Utils.getCurrentActivity();
            if (did != 0L && act != null) {
                NativeFeatureNavigator.openChat(act, did);
            }
        } catch (Throwable ignored) {}
    }

    private static void finishPreviewChat(Object chatFrag) {
        if (chatFrag == null) return;
        try {
            String finishPrevName = Obfuscate.getMethodName("BaseFragment", "finishPreviewFragment");
            Method finishPrev = finishPrevName != null
                    ? ReflectHelper.findMethodInHierarchy(chatFrag.getClass(), finishPrevName)
                    : null;
            if (finishPrev == null && !"finishPreviewFragment".equals(finishPrevName)) {
                finishPrev = ReflectHelper.findMethodInHierarchy(chatFrag.getClass(), "finishPreviewFragment");
            }
            if (finishPrev != null) {
                finishPrev.invoke(chatFrag);
                return;
            }
            String finishBool = Obfuscate.getMethodName("BaseFragment", "finishFragmentBool");
            Method fm = ReflectHelper.findMethodInHierarchy(chatFrag.getClass(), finishBool, boolean.class);
            if (fm == null) fm = ReflectHelper.findMethodInHierarchy(chatFrag.getClass(), "finishFragment", boolean.class);
            if (fm != null) {
                fm.invoke(chatFrag, true);
            }
        } catch (Throwable ignored) {}
    }

    /**
     * Checks whether a touch-down X coordinate is inside the safe inner-edge band for the
     * Quick Side Menu swipe gesture (strictly outside Android's {@code <= 28dp} system back edge).
     */
    static boolean isSafeSideMenuSwipeStart(float downX, int viewWidth, float density, boolean rtl) {
        float d = density > 0f ? density : 1f;
        float systemBackEdgePx = 28f * d;
        float outerBandPx = 76f * d;
        if (rtl && viewWidth > 0) {
            float fromRight = viewWidth - downX;
            return fromRight > systemBackEdgePx && fromRight <= outerBandPx;
        }
        return downX > systemBackEdgePx && downX <= outerBandPx;
    }

    private static void attachEdgeSwipeSideMenu(ViewGroup root) {
        if (root == null || Boolean.TRUE.equals(root.getTag(TAG_EDGE_SWIPE_GUARD))) return;
        root.setTag(TAG_EDGE_SWIPE_GUARD, Boolean.TRUE);
        Class<?> viewCls = root.getClass();
        if (!HOOKED_SWIPE_VIEW_CLASSES.add(viewCls)) return;
        Method interceptM = ReflectHelper.findMethodInHierarchy(viewCls, "onInterceptTouchEvent", MotionEvent.class);
        if (interceptM == null) return;
        HMethod.hookMethod(interceptM, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!BottomBarTabsConfig.isSwipeSideMenu()) return;
                if (!(param.thisObject instanceof View)) return;
                View v = (View) param.thisObject;
                if (!Boolean.TRUE.equals(v.getTag(TAG_EDGE_SWIPE_GUARD))) return;
                if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof MotionEvent)) return;
                MotionEvent ev = (MotionEvent) param.args[0];

                float[] state = v.getTag(TAG_EDGE_SWIPE_STATE) instanceof float[]
                        ? (float[]) v.getTag(TAG_EDGE_SWIPE_STATE) : null;
                if (state == null) {
                    state = new float[]{-1f, -1f};
                    v.setTag(TAG_EDGE_SWIPE_STATE, state);
                }
                float density = v.getResources().getDisplayMetrics().density;
                boolean rtl = Translator.isRtl();
                float triggerDx = 76f * density;
                int action = ev.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    if (isSafeSideMenuSwipeStart(ev.getX(), v.getWidth(), density, rtl)) {
                        state[0] = ev.getX();
                        state[1] = ev.getY();
                    } else {
                        state[0] = -1f;
                    }
                } else if (action == MotionEvent.ACTION_MOVE && state[0] >= 0f) {
                    float dx = rtl ? (state[0] - ev.getX()) : (ev.getX() - state[0]);
                    float dy = Math.abs(ev.getY() - state[1]);
                    if (dx >= triggerDx && dy < dx * 0.55f) {
                        state[0] = -1f;
                        Activity act = Utils.getCurrentActivity();
                        if (act != null && !act.isFinishing()) {
                            showQuickSideMenu(act);
                        }
                        param.setResult(Boolean.TRUE);
                    }
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    state[0] = -1f;
                }
            }
        });
    }

    private static void showQuickSideMenu(Activity activity) {
        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.SideMenuTitle), 0.65f, 440);
            int pad = UiSheetComponents.dp(activity, 14);
            LinearLayout card = UiSheetComponents.createCard(activity, p);
            LinearLayout list = new LinearLayout(activity);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setPadding(pad, pad, pad, pad);

            TextView savedBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(Keys.SideMenuSavedMessages), UiSheetComponents.BUTTON_SECONDARY);
            savedBtn.setOnClickListener(v -> {
                sheet.dismiss();
                long selfId = UserConfig.getInstance(UserConfig.getSelectedAccount()).getClientUserId();
                if (selfId > 0L) NativeFeatureNavigator.openChat(activity, selfId);
            });
            list.addView(savedBtn, UiSheetComponents.matchWrap());

            if (!ModuleEntryStealth.isHidden()) {
                TextView settingsBtn = UiSheetComponents.createActionButton(
                        activity, p, mediumTf, Translator.get(Keys.SettingsTitle), UiSheetComponents.BUTTON_PRIMARY);
                settingsBtn.setOnClickListener(v -> {
                    sheet.dismiss();
                    openTeleVipNextSettings();
                });
                list.addView(settingsBtn, UiSheetComponents.topMarginLp(activity, 8));
            }

            card.addView(list, UiSheetComponents.matchWrap());
            sheet.content.addView(card, UiSheetComponents.matchWrap());
            sheet.present(p.light);
        } catch (Throwable ignored) {}
    }

    public static void refreshLiveDialogsHeaderTitle() {
        if (CustomAppTitle.isCustomized()) {
            ensureTitleHooks();
        }
        MainThread.post(() -> {
            List<Object> snapshot = ActiveDialogsTracker.getLiveDialogs();
            for (Object d : snapshot) {
                if (d == null || !isMainDialogsActivity(d)) continue;
                try {
                    applyHeaderTitleToDialogs(d, true);
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static boolean isMainDialogsActivity(Object dialogsActivity) {
        if (dialogsActivity == null) return false;
        if (MappedReflect.getInt(dialogsActivity, "DialogsActivity", "dialogsType", 0) != 0) {
            return false;
        }
        if (MappedReflect.getInt(dialogsActivity, "DialogsActivity", "folderId", 0) != 0) {
            return false;
        }
        Object argsObj = MappedReflect.getObject(dialogsActivity, "BaseFragment", "arguments");
        if (argsObj instanceof Bundle) {
            Bundle b = (Bundle) argsObj;
            if (b.getInt("dialogsType", 0) != 0
                    || b.getInt("folderId", 0) != 0
                    || b.getBoolean("onlySelect", false)
                    || b.getLong("bot_id", 0L) != 0L
                    || b.getLong("savedDialogId", 0L) != 0L
                    || b.getLong("monoforumDialogId", 0L) != 0L) {
                return false;
            }
        }
        return true;
    }

    private static boolean isMainStoriesCell(Object storiesCell) {
        if (storiesCell == null) return false;
        if (MAIN_STORIES_CELLS.containsKey(storiesCell)) return true;
        Object parent = MappedReflect.getObject(storiesCell, "DialogStoriesCell", "parentFragment");
        if (parent != null && isMainDialogsActivity(parent)) {
            MAIN_STORIES_CELLS.put(storiesCell, Boolean.TRUE);
            return true;
        }
        return false;
    }

    private static Object findDialogStoriesCell(Object dialogsActivity) {
        if (dialogsActivity == null) return null;
        return MappedReflect.getObject(dialogsActivity, "DialogsActivity", "dialogStoriesCell");
    }

    private static void captureOriginalActionBarTitle(Object actionBar) {
        if (actionBar == null || ORIGINAL_ACTION_BAR_TITLES.containsKey(actionBar)) return;
        try {
            Object lastTitle = MappedReflect.getObject(actionBar, "ActionBar", "lastTitle");
            if (lastTitle instanceof CharSequence) {
                ORIGINAL_ACTION_BAR_TITLES.put(actionBar, (CharSequence) lastTitle);
                return;
            }
            String title = readActionBarTitle(actionBar);
            if (title != null && !CustomAppTitle.isTransientHeaderTitle(title)) {
                ORIGINAL_ACTION_BAR_TITLES.put(actionBar, title);
            }
        } catch (Throwable ignored) {}
    }

    private static void applyHeaderTitleToDialogs(Object dialogsActivity, boolean animated) {
        if (dialogsActivity == null) return;
        String customTitle = CustomAppTitle.get();
        boolean active = !customTitle.isEmpty();

        Object actionBar = MappedReflect.getObject(dialogsActivity, "BaseFragment", "actionBar");
        if (actionBar != null && !(actionBar instanceof ViewGroup
                && TelegramUiViewHelper.isActionBarInOverlayMode((ViewGroup) actionBar))) {
            captureOriginalActionBarTitle(actionBar);
            if (active) {
                String cur = readActionBarTitle(actionBar);
                if (!CustomAppTitle.isTransientHeaderTitle(cur)) {
                    applyActionBarTitlePreservingRightDrawable(actionBar, customTitle);
                }
            } else {
                CharSequence orig = ORIGINAL_ACTION_BAR_TITLES.get(actionBar);
                if (orig != null) {
                    applyActionBarTitlePreservingRightDrawable(actionBar, orig);
                }
            }
        }

        Object storiesCell = findDialogStoriesCell(dialogsActivity);
        if (storiesCell != null) {
            MAIN_STORIES_CELLS.put(storiesCell, Boolean.TRUE);
            if (active) {
                applyStoriesCellHeaderTitle(storiesCell, customTitle, animated);
            } else {
                clearStoriesCellCustomTitle(storiesCell, animated);
            }
        }
    }

    private static void applyStoriesCellHeaderTitle(
            Object storiesCell, String custom, boolean animated) {
        if (storiesCell == null) return;
        try {
            if (MappedReflect.getBoolean(storiesCell, "DialogStoriesCell", "hasOverlayText", false)) {
                return;
            }
            Object curObj = MappedReflect.getObject(storiesCell, "DialogStoriesCell", "currentTitle");
            if (curObj instanceof CharSequence && CustomAppTitle.isTransientHeaderTitle((CharSequence) curObj)) {
                return;
            }
            CUSTOM_APPLIED_STORIES_CELLS.put(storiesCell, Boolean.TRUE);
            Object titleView = MappedReflect.getObject(storiesCell, "DialogStoriesCell", "titleView");
            if (curObj instanceof CharSequence && custom.contentEquals((CharSequence) curObj) && titleView != null) {
                Method getTextM = ReflectHelper.findMethodInHierarchy(titleView.getClass(), "getText");
                Object tvText = getTextM != null ? getTextM.invoke(titleView) : null;
                if (tvText instanceof CharSequence && custom.contentEquals((CharSequence) tvText)) {
                    return;
                }
            }
            MappedReflect.setObject(storiesCell, "DialogStoriesCell", "currentTitle", custom);
            if (titleView != null) {
                invokeAnimatedTextSetText(titleView, custom, animated, true);
            }
            Object animFloat = MappedReflect.getObject(storiesCell, "DialogStoriesCell", "titleAnimatedFloat");
            if (animFloat != null) {
                invokeBoolAnimatorSetValue(animFloat, true, animated);
            }
            if (storiesCell instanceof View) {
                ((View) storiesCell).invalidate();
            }
        } catch (Throwable ignored) {}
    }

    private static void clearStoriesCellCustomTitle(Object storiesCell, boolean animated) {
        if (storiesCell == null || !CUSTOM_APPLIED_STORIES_CELLS.containsKey(storiesCell)) return;
        CUSTOM_APPLIED_STORIES_CELLS.remove(storiesCell);
        try {
            if (MappedReflect.getBoolean(storiesCell, "DialogStoriesCell", "hasOverlayText", false)) {
                return;
            }
            MappedReflect.setObject(storiesCell, "DialogStoriesCell", "currentTitle", null);
            String updName = Obfuscate.getMethodName("DialogStoriesCell", "updateItems");
            Method updM = ReflectHelper.findMethodExactIfExists(
                    storiesCell.getClass(), updName, boolean.class, boolean.class);
            if (updM == null && !"updateItems".equals(updName)) {
                updM = ReflectHelper.findMethodExactIfExists(
                        storiesCell.getClass(), "updateItems", boolean.class, boolean.class);
            }
            if (updM != null) {
                updM.setAccessible(true);
                updM.invoke(storiesCell, animated, true);
                return;
            }
            Object titleView = MappedReflect.getObject(storiesCell, "DialogStoriesCell", "titleView");
            if (titleView != null) {
                invokeAnimatedTextSetText(titleView, null, animated, true);
            }
            Object animFloat = MappedReflect.getObject(storiesCell, "DialogStoriesCell", "titleAnimatedFloat");
            if (animFloat != null) {
                invokeBoolAnimatorSetValue(animFloat, false, animated);
            }
            if (storiesCell instanceof View) {
                ((View) storiesCell).invalidate();
            }
        } catch (Throwable ignored) {}
    }

    private static void invokeAnimatedTextSetText(
            Object titleView, CharSequence text, boolean animated, boolean cancel) {
        try {
            String mName = Obfuscate.getMethodName("AnimatedTextView", "setText");
            Method m = ReflectHelper.findMethodInHierarchy(
                    titleView.getClass(), mName, CharSequence.class, boolean.class, boolean.class);
            if (m == null && !"setText".equals(mName)) {
                m = ReflectHelper.findMethodInHierarchy(
                        titleView.getClass(), "setText", CharSequence.class, boolean.class, boolean.class);
            }
            if (m != null) {
                m.setAccessible(true);
                m.invoke(titleView, text, animated, cancel);
            }
        } catch (Throwable ignored) {}
    }

    private static void invokeBoolAnimatorSetValue(Object animFloat, boolean value, boolean animated) {
        try {
            String mName = Obfuscate.getMethodName("BoolAnimator", "setValue");
            Method m = ReflectHelper.findMethodInHierarchy(
                    animFloat.getClass(), mName, boolean.class, boolean.class);
            if (m == null && !"setValue".equals(mName)) {
                m = ReflectHelper.findMethodInHierarchy(
                        animFloat.getClass(), "setValue", boolean.class, boolean.class);
            }
            if (m != null) {
                m.setAccessible(true);
                m.invoke(animFloat, value, animated);
            }
        } catch (Throwable ignored) {}
    }

    private static void applyActionBarTitlePreservingRightDrawable(Object actionBar, CharSequence title) {
        if (actionBar == null || title == null) return;
        try {
            Object curLast = MappedReflect.getObject(actionBar, "ActionBar", "lastTitle");
            if (curLast == title || (curLast != null && title.equals(curLast))) {
                return;
            }
            Method setTd = findActionBarSetTitleDrawable(actionBar.getClass());
            if (setTd != null) {
                Object rightDrawable = MappedReflect.getObject(actionBar, "ActionBar", "lastRightDrawable");
                Object safeDrawable = (rightDrawable != null && setTd.getParameterTypes()[1].isInstance(rightDrawable))
                        ? rightDrawable : null;
                setTd.setAccessible(true);
                setTd.invoke(actionBar, title, safeDrawable);
                return;
            }
            Method m = ReflectHelper.findMethodExactIfExists(
                    actionBar.getClass(), "setTitle", CharSequence.class);
            if (m != null) {
                m.setAccessible(true);
                m.invoke(actionBar, title);
            }
        } catch (Throwable ignored) {}
    }

    private static Method findActionBarSetTitleDrawable(Class<?> abClass) {
        String setTdName = Obfuscate.getMethodName("ActionBar", "setTitleDrawable");
        for (Class<?> c = abClass; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (m.getParameterCount() != 2) continue;
                Class<?>[] p = m.getParameterTypes();
                if (p[0] == CharSequence.class && !p[1].isPrimitive()
                        && (m.getName().equals(setTdName) || "setTitle".equals(m.getName()))) {
                    return m;
                }
            }
        }
        return null;
    }

    private static void openTeleVipNextSettings() {
        try {
            SettingsController ctrl = SettingsManager.getSettingsController();
            Activity act = Utils.getCurrentActivity();
            if (ctrl != null && act != null && !act.isFinishing()) {
                ctrl.openView();
            }
        } catch (Throwable ignored) {}
    }

    private static String readActionBarTitle(Object actionBar) {
        try {
            Object tvObj = MappedReflect.getObject(actionBar, "ActionBar", "titleTextView");
            if (tvObj instanceof Object[]) {
                Object[] arr = (Object[]) tvObj;
                tvObj = arr.length > 0 ? arr[0] : null;
            }
            if (tvObj == null) return null;
            CharSequence text = new SimpleTextView(tvObj).getText();
            return text != null ? text.toString() : null;
        } catch (Throwable ignored) {}
        return null;
    }
}
