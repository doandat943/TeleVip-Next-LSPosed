package com.magiii.televipnext.features.ui.chatlist;

import android.app.Activity;
import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.features.menus.PopupMenuStyler;
import com.magiii.televipnext.settings.NativeFeatureNavigator;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.features.menus.MainMenuHubHooks;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.SettingsManager;
import com.magiii.televipnext.settings.SettingsController;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.messenger.LocaleController;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.pipelines.ActiveDialogsTracker;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

public class HideBottomBarTabs {

    private static final int TABS_COUNT = 4;
    private static final int POSITION_CHATS = 0;
    private static final int POSITION_CONTACTS = 1;
    private static final int POSITION_CALLS_OR_SETTINGS = 2;
    private static final int POSITION_PROFILE = 3;

    private static final int INDEX_CHATS = 0;
    private static final int INDEX_CONTACTS = 1;
    private static final Object MISSING_MEMBER = new Object();
    private static final ConcurrentHashMap<String, Object> FIELD_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Object> NO_ARG_METHOD_CACHE = new ConcurrentHashMap<>();

    private static Field resolveFieldCached(Class<?> cls, String name) {
        if (cls == null || name == null) return null;
        String key = cls.getName() + "|" + name;
        Object cached = FIELD_CACHE.get(key);
        if (cached != null) {
            return cached instanceof Field ? (Field) cached : null;
        }
        Field f = ReflectHelper.findFieldIfExists(cls, name);
        if (f != null) {
            f.setAccessible(true);
            FIELD_CACHE.put(key, f);
            return f;
        }
        FIELD_CACHE.put(key, MISSING_MEMBER);
        return null;
    }

    private static Method resolveNoArgMethodCached(Class<?> cls, String name) {
        if (cls == null || name == null) return null;
        String key = cls.getName() + "|" + name;
        Object cached = NO_ARG_METHOD_CACHE.get(key);
        if (cached != null) {
            return cached instanceof Method ? (Method) cached : null;
        }
        Method m = ReflectHelper.findMethodInHierarchy(cls, name);
        if (m != null) {
            m.setAccessible(true);
            NO_ARG_METHOD_CACHE.put(key, m);
            return m;
        }
        NO_ARG_METHOD_CACHE.put(key, MISSING_MEMBER);
        return null;
    }
    private static final int INDEX_SETTINGS = 2;
    private static final int INDEX_CALLS = 3;
    private static final int INDEX_PROFILE = 4;
    private static final int INDEX_FEED = 5;

    private static final int PILL_MAX_WIDTH_4_TABS_DP = 344;
    private static final int PILL_MAX_WIDTH_3_TABS_DP = 312;
    private static final int PILL_MAX_WIDTH_2_TABS_DP = 224;

    private static volatile boolean loaded;
    private static volatile boolean overflowMenuHooked;
    private static final Object OVERFLOW_LOCK = new Object();
    private static volatile boolean hasAppliedHiddenState;

    private static final class CachedTabMeta {
        final TabLayout layout;
        final boolean hasContactsOrFeed;

        CachedTabMeta(TabLayout layout, boolean hasContactsOrFeed) {
            this.layout = layout;
            this.hasContactsOrFeed = hasContactsOrFeed;
        }
    }

    static final class TabLayout {
        final int idxSettingsSlide;
        final int idxChats;
        final int idxFeed;
        final int idxContacts;
        final int idxSettings;
        final int idxCalls;
        final int idxProfile;
        final int posChats;
        final int posContacts;
        final int posCallsOrSettings;
        final int posProfile;
        final int tabsCount;
        final boolean feedFirstLayout;
        final boolean nagramSettingsSlide;

        TabLayout(
                int idxSettingsSlide,
                int idxChats,
                int idxFeed,
                int idxContacts,
                int idxSettings,
                int idxCalls,
                int idxProfile,
                int posChats,
                int posContacts,
                int posCallsOrSettings,
                int posProfile,
                int tabsCount,
                boolean feedFirstLayout,
                boolean nagramSettingsSlide) {
            this.idxSettingsSlide = idxSettingsSlide;
            this.idxChats = idxChats;
            this.idxFeed = idxFeed;
            this.idxContacts = idxContacts;
            this.idxSettings = idxSettings;
            this.idxCalls = idxCalls;
            this.idxProfile = idxProfile;
            this.posChats = posChats;
            this.posContacts = posContacts;
            this.posCallsOrSettings = posCallsOrSettings;
            this.posProfile = posProfile;
            this.tabsCount = tabsCount;
            this.feedFirstLayout = feedFirstLayout;
            this.nagramSettingsSlide = nagramSettingsSlide;
        }
    }

    private static final Map<Object, WeakReference<Object>> VIEWPAGER_TO_MAIN_TABS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, CachedTabMeta> TAB_META_CACHE =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final ThreadLocal<Boolean> IN_APPLY = new ThreadLocal<>();
    private static final ThreadLocal<Object> CURRENT_OVERFLOW_DIALOGS = new ThreadLocal<>();
    private static final ThreadLocal<Integer> CAPTURE_CHILD_COUNT_BEFORE = new ThreadLocal<>();

    private static String tabsField;
    private static String tabsViewField;
    private static String tabsViewWrapperField;
    private static String fadeViewField;
    private static String mainTabsShowFeedTabField;
    private static String mainTabsShowCallsTabField;
    private static String checkOptionalTabsMethod;
    private static String checkUiCallTabVisibleMethod;
    private static String selectTabMethod;
    private static String indexToPositionMethod;
    private static String checkUiTabsPositionMethod;
    private static String checkUiFadeViewMethod;
    private static String setViewVisibleMethod;

    private static String viewPagerField;
    private static String canScrollBackwardMethod;
    private static String canScrollForwardMethod;
    private static String getCurrentPositionMethod;
    private static String scrollToPositionMethod;

    private static String getUserConfigMethod;
    private static String showCallsTabField;
    private static String showOverflowMenuMethod;

    private static Class<?> itemOptionsCls;
    private static String itemOptionsAddIconMethod;
    private static String itemOptionsAddGapMethod;
    private static String itemOptionsShowMethod;
    private static Method addIconItemMethodObj;

    private static Class<?> settingsActivityCls;

    private static boolean symbolsResolved;
    private static boolean overflowSymbolsResolved;

    private static Method setViewVisibleMethodObj;
    private static boolean setViewVisibleChecked;
    private static Method setMaxWidthMethodObj;
    private static boolean setMaxWidthChecked;
    private static Method getCurrentPositionMethodObj;
    private static boolean getCurrentPositionChecked;
    private static Method scrollToPositionMethodObj;
    private static boolean scrollToPositionChecked;
    private static Method setPositionMethodObj;
    private static boolean setPositionChecked;
    private static Method selectTabMethodObj;
    private static boolean selectTabChecked;
    private static Method indexToPositionMethodObj;
    private static boolean indexToPositionChecked;

    private static boolean shouldApplyBarChanges() {
        return BottomBarTabsConfig.load().affectsBottomBar();
    }

    static TabLayout resolveTabLayout(
            int tabsLength,
            boolean hasFeedFlagField,
            boolean isNagram,
            int hostTabsCount,
            int hostPosCallsOrSettings,
            int hostPosProfile) {
        if (isNagram && !hasFeedFlagField && tabsLength == 6) {
            return new TabLayout(
                    0, 1, -1, 2, 3, 4, 5,
                    1, 2, 3, 4, 5,
                    false, true);
        }
        if (tabsLength >= 6 && hasFeedFlagField) {
            return new TabLayout(
                    -1, 0, 1, 2, 3, 4, 5,
                    POSITION_CHATS, POSITION_CONTACTS, hostPosCallsOrSettings, hostPosProfile, hostTabsCount,
                    true, false);
        }
        return new TabLayout(
                -1, INDEX_CHATS, INDEX_FEED, INDEX_CONTACTS, INDEX_SETTINGS, INDEX_CALLS, INDEX_PROFILE,
                POSITION_CHATS, POSITION_CONTACTS, hostPosCallsOrSettings, hostPosProfile, hostTabsCount,
                false, false);
    }

    static TabLayout resolveDynamicPositions(
            TabLayout base,
            int posChats,
            int posContacts,
            int posCallsOrSettings,
            int posProfile) {
        if (base == null || base.nagramSettingsSlide) {
            return base;
        }
        if (posChats < 0 || posChats >= base.tabsCount
                || posContacts < 0 || posContacts >= base.tabsCount
                || posChats == posContacts
                || posCallsOrSettings < 0 || posCallsOrSettings >= base.tabsCount
                || posChats == posCallsOrSettings
                || posProfile < 0 || posProfile >= base.tabsCount
                || posChats == posProfile) {
            return base;
        }
        return new TabLayout(
                base.idxSettingsSlide,
                base.idxChats,
                base.idxFeed,
                base.idxContacts,
                base.idxSettings,
                base.idxCalls,
                base.idxProfile,
                posChats,
                posContacts,
                posCallsOrSettings,
                posProfile,
                base.tabsCount,
                base.feedFirstLayout,
                base.nagramSettingsSlide);
    }

    private static TabLayout resolveTabLayout(Object mainTabs) {
        Object tabsArrObj = getFieldSafe(mainTabs, tabsField);
        Object[] tabs = tabsArrObj instanceof Object[] ? (Object[]) tabsArrObj : null;
        return resolveTabLayout(mainTabs, tabs);
    }

    private static TabLayout resolveTabLayout(Object mainTabs, Object[] tabs) {
        int tabsLength = tabs != null ? tabs.length : 0;
        boolean hasFeedFlagField = mainTabsShowFeedTabField != null
                && mainTabs != null
                && ReflectHelper.findFieldIfExists(mainTabs.getClass(), mainTabsShowFeedTabField) != null;
        boolean hasFeedFirstSignal = computeHasFeedFirstSignal(
                mainTabs, tabsLength, hasFeedFlagField,
                checkOptionalTabsMethod, ClientManager.is(ClientManager.Client.Nagram));
        TabLayout base = resolveTabLayout(
                tabsLength,
                hasFeedFirstSignal,
                ClientManager.is(ClientManager.Client.Nagram),
                getTabsCount(mainTabs),
                getPositionCallsOrSettings(mainTabs),
                getPositionProfile(mainTabs));
        if (mainTabs == null || base.nagramSettingsSlide) {
            return base;
        }
        int posChats = invokeIndexToPosition(mainTabs, base.idxChats, base.posChats);
        int posContacts = invokeIndexToPosition(mainTabs, base.idxContacts, base.posContacts);
        int posCallsOrSettings = invokeIndexToPosition(mainTabs, base.idxSettings, base.posCallsOrSettings);
        int posProfile = invokeIndexToPosition(mainTabs, base.idxProfile, base.posProfile);
        return resolveDynamicPositions(base, posChats, posContacts, posCallsOrSettings, posProfile);
    }

    static boolean computeHasFeedFirstSignal(
            Object mainTabs,
            int tabsLength,
            boolean hasFeedFlagField,
            String optionalTabsMethodName,
            boolean isNagram) {
        if (hasFeedFlagField) {
            return true;
        }
        if (tabsLength < 6 || isNagram || mainTabs == null
                || optionalTabsMethodName == null || optionalTabsMethodName.isEmpty()) {
            return false;
        }
        return ReflectHelper.findMethodInHierarchy(mainTabs.getClass(), optionalTabsMethodName) != null;
    }

    private static CachedTabMeta getCachedTabMeta(Object mainTabs) {
        if (mainTabs == null) return null;
        CachedTabMeta cached = TAB_META_CACHE.get(mainTabs);
        if (cached != null) return cached;
        TabLayout layout = resolveTabLayout(mainTabs);
        boolean hasContacts = hasContactsOrFeedTab(mainTabs);
        CachedTabMeta created = new CachedTabMeta(layout, hasContacts);
        TAB_META_CACHE.put(mainTabs, created);
        return created;
    }

    private static boolean isPositionHidden(CachedTabMeta meta, int pos, BottomBarTabsConfig.Config cfg) {
        if (meta == null || meta.layout == null || cfg == null) return false;
        TabLayout layout = meta.layout;
        if (meta.hasContactsOrFeed && pos == layout.posContacts) {
            return cfg.isSlot2Hidden();
        }
        if (pos == layout.posCallsOrSettings) {
            return cfg.isSlot3Hidden();
        }
        if (pos == layout.posProfile) {
            return cfg.isSlot4Hidden();
        }
        return false;
    }

    public static boolean isSupported() {
        return ClassLoad.getClass(ClassNames.MAIN_TABS_ACTIVITY, Utils.classLoader, false) != null;
    }

    /**
     * Hooks MainTabsActivity, ViewPagerActivityPagerLayout, and DialogsActivity's 3-dot ItemOptions
     * menu to hide selected bottom navigation tabs without locking out Settings or TeleVip Next.
     */
    public static void init() {
        EnableNewsFeed.init();
        if (BottomBarTabsConfig.isSwipeSideMenu()) {
            ChatListHooks.ensureEdgeSwipeHooks();
        }
        if (!loaded) {
            loaded = true;
            installHooks();
        }
        refreshAll();
    }

    public static void refreshAll() {
        resolveSymbols();
        BottomBarTabsConfig.Config cfg = BottomBarTabsConfig.load();
        if (checkOptionalTabsMethod == null && !cfg.affectsBottomBar() && !hasAppliedHiddenState) {
            return;
        }
        MainThread.post(() -> {
            BottomBarTabsConfig.Config liveCfg = BottomBarTabsConfig.load();
            List<Object> snapshot = ActiveDialogsTracker.getLiveMainTabs();
            for (Object mainTabs : snapshot) {
                if (mainTabs == null) continue;
                try {
                    registerInstance(mainTabs);
                    if (checkOptionalTabsMethod != null) {
                        invokeNoArgIfExists(mainTabs, checkOptionalTabsMethod);
                    }
                    if (liveCfg.affectsBottomBar() || hasAppliedHiddenState) {
                        applyToInstance(mainTabs, false);
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
            hasAppliedHiddenState = liveCfg.affectsBottomBar();
        });
    }

    private static void installHooks() {
        try {
            Class<?> mainTabsCls = ClassLoad.getClass(ClassNames.MAIN_TABS_ACTIVITY, Utils.classLoader, false);
            if (mainTabsCls == null) return;

            resolveSymbols();

            String mtCreateView = Obfuscate.getMethodName(MappingKeys.OWNER_BASE_FRAGMENT, MappingKeys.METHOD_CREATE_VIEW);
            Method createViewM = ReflectHelper.findMethodInHierarchy(mainTabsCls, mtCreateView, Context.class);
            if (createViewM == null && !"createView".equals(mtCreateView)) {
                createViewM = ReflectHelper.findMethodInHierarchy(mainTabsCls, "createView", Context.class);
            }
            if (createViewM != null) {
                HMethod.hookMethod(createViewM, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        registerInstance(param.thisObject);
                        if (shouldApplyBarChanges()) {
                            applyToInstance(param.thisObject, false);
                        }
                    }
                });
            }

            String mtOnResume = Obfuscate.getMethodName("MainTabsActivity", "onResume");
            if (mtOnResume == null || "onResume".equals(mtOnResume)) {
                String bfResume = Obfuscate.getMethodName("BaseFragment", "onResume");
                if (bfResume != null && !"onResume".equals(bfResume)) mtOnResume = bfResume;
            }
            Method onResumeM = ReflectHelper.findMethodInHierarchy(mainTabsCls, mtOnResume);
            if (onResumeM == null && !"onResume".equals(mtOnResume)) {
                onResumeM = ReflectHelper.findMethodInHierarchy(mainTabsCls, "onResume");
            }
            if (onResumeM != null) {
                HMethod.hookMethod(onResumeM, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        registerInstance(param.thisObject);
                        if (shouldApplyBarChanges() || hasAppliedHiddenState) applyToInstance(param.thisObject, false);
                    }
                });
            }

            Method checkTabsVisM = resolveCheckTabVisibleMethod(mainTabsCls, checkUiCallTabVisibleMethod);
            if (checkTabsVisM != null) {
                final int animArgIdx = checkTabsVisM.getParameterCount() >= 2 ? 1
                        : (checkTabsVisM.getParameterCount() == 1 ? 0 : -1);
                HMethod.hookMethod(checkTabsVisM, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (Boolean.TRUE.equals(IN_APPLY.get())) return;
                        registerInstance(param.thisObject);
                        if (!shouldApplyBarChanges() && !hasAppliedHiddenState) return;
                        boolean animated = animArgIdx >= 0 && param.args != null && param.args.length > animArgIdx
                                && Boolean.TRUE.equals(param.args[animArgIdx]);
                        applyToInstance(param.thisObject, animated);
                    }
                });
            }

            String checkContactsFeedName = Obfuscate.getMethodName("MainTabsActivity", "checkUi_contactsOrFeedTabVisible");
            Method checkContactsFeedM = resolveCheckContactsFeedMethod(mainTabsCls, checkContactsFeedName);
            if (checkContactsFeedM != null && !checkContactsFeedM.equals(checkTabsVisM)) {
                final int animArgIdx = checkContactsFeedM.getParameterCount() >= 2 ? 1
                        : (checkContactsFeedM.getParameterCount() == 1 ? 0 : -1);
                HMethod.hookMethod(checkContactsFeedM, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (Boolean.TRUE.equals(IN_APPLY.get())) return;
                        registerInstance(param.thisObject);
                        if (!shouldApplyBarChanges() && !hasAppliedHiddenState) return;
                        boolean animated = animArgIdx >= 0 && param.args != null && param.args.length > animArgIdx
                                && Boolean.TRUE.equals(param.args[animArgIdx]);
                        applyToInstance(param.thisObject, animated);
                    }
                });
            }

            if (checkOptionalTabsMethod != null && hasNoArgMethod(mainTabsCls, checkOptionalTabsMethod)) {
                HMethod.hookMethod(mainTabsCls, checkOptionalTabsMethod, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (Boolean.TRUE.equals(IN_APPLY.get())) return;
                        registerInstance(param.thisObject);
                        if (!shouldApplyBarChanges() && !hasAppliedHiddenState) return;
                        applyToInstance(param.thisObject, false);
                    }
                });
            }

            if (hasNoArgMethod(mainTabsCls, checkUiTabsPositionMethod)) {
                HMethod.hookMethod(mainTabsCls, checkUiTabsPositionMethod, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (!BottomBarTabsConfig.load().isHideEntireBar()) return;
                        setViewGoneIfPresent(getFieldSafe(param.thisObject, tabsViewWrapperField));
                        setViewGoneIfPresent(getFieldSafe(param.thisObject, tabsViewField));
                    }
                });
            }

            if (hasNoArgMethod(mainTabsCls, checkUiFadeViewMethod)) {
                HMethod.hookMethod(mainTabsCls, checkUiFadeViewMethod, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (!BottomBarTabsConfig.load().isHideEntireBar()) return;
                        setViewGoneIfPresent(getFieldSafe(param.thisObject, fadeViewField));
                    }
                });
            }

            Class<?> vpLayoutCls = ClassLoad.getClass(ClassNames.VIEW_PAGER_ACTIVITY_PAGER_LAYOUT, Utils.classLoader, false);
            if (vpLayoutCls != null) {
                if (ReflectHelper.findMethodExactIfExists(vpLayoutCls, canScrollBackwardMethod, MotionEvent.class) != null) {
                    HMethod.hookMethod(vpLayoutCls, canScrollBackwardMethod, MotionEvent.class, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            WeakReference<Object> ref = VIEWPAGER_TO_MAIN_TABS.get(param.thisObject);
                            Object mainTabs = ref != null ? ref.get() : null;
                            BottomBarTabsConfig.Config cfg = BottomBarTabsConfig.load();
                            if (!cfg.isAnyTabHidden() || mainTabs == null) return;
                            CachedTabMeta meta = getCachedTabMeta(mainTabs);
                            int cur = getCurrentPosition(param.thisObject);
                            if (cur >= 0 && meta != null && (cur - 1 < 0 || isPositionHidden(meta, cur - 1, cfg))) {
                                param.setResult(false);
                            }
                        }
                    });
                }

                if (ReflectHelper.findMethodExactIfExists(vpLayoutCls, canScrollForwardMethod, MotionEvent.class) != null) {
                    HMethod.hookMethod(vpLayoutCls, canScrollForwardMethod, MotionEvent.class, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            WeakReference<Object> ref = VIEWPAGER_TO_MAIN_TABS.get(param.thisObject);
                            Object mainTabs = ref != null ? ref.get() : null;
                            BottomBarTabsConfig.Config cfg = BottomBarTabsConfig.load();
                            if (!cfg.isAnyTabHidden() || mainTabs == null) return;
                            CachedTabMeta meta = getCachedTabMeta(mainTabs);
                            int cur = getCurrentPosition(param.thisObject);
                            if (cur >= 0 && meta != null && meta.layout != null
                                    && (cur + 1 >= meta.layout.tabsCount || isPositionHidden(meta, cur + 1, cfg))) {
                                param.setResult(false);
                            }
                        }
                    });
                }
            }

            initOverflowMenuHook();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /**
     * Installs DialogsActivity 3-dot ItemOptions overflow menu hooks independently of MainTabsActivity,
     * allowing Main Menu Hub and Settings safety-net injection across all Telegram clients.
     */
    public static void initOverflowMenuHook() {
        if (overflowMenuHooked) return;
        synchronized (OVERFLOW_LOCK) {
            if (overflowMenuHooked) return;
            try {
                Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
                if (dialogsCls == null) return;
                resolveOverflowSymbols(dialogsCls);
                if (installOverflowSafetyNet(dialogsCls)) {
                    overflowMenuHooked = true;
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    private static boolean installOverflowSafetyNet(Class<?> dialogsCls) {
        if (showOverflowMenuMethod == null || !hasNoArgMethod(dialogsCls, showOverflowMenuMethod)) {
            return false;
        }
        boolean canHookShow = itemOptionsCls != null
                && itemOptionsShowMethod != null
                && !itemOptionsShowMethod.equals(itemOptionsAddGapMethod)
                && hasNoArgMethod(itemOptionsCls, itemOptionsShowMethod);
        if (!canHookShow) {
            return false;
        }
        addIconItemMethodObj = findAddIconItemMethod();
        if (addIconItemMethodObj == null) {
            return false;
        }

        HMethod.hookMethod(dialogsCls, showOverflowMenuMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                MainMenuHubHooks.beginMainOverflowCapture();
                CURRENT_OVERFLOW_DIALOGS.set(param.thisObject);
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                CURRENT_OVERFLOW_DIALOGS.remove();
                MainMenuHubHooks.drainCapturedMainNativeItems();
            }
        });

        HMethod.hookMethod(addIconItemMethodObj, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (CURRENT_OVERFLOW_DIALOGS.get() == null
                        || MainMenuHubHooks.isInjectingIntoItemOptions()) {
                    return;
                }
                LinearLayout container = PopupMenuStyler.findItemOptionsContainer(param.thisObject);
                CAPTURE_CHILD_COUNT_BEFORE.set(container != null ? container.getChildCount() : -1);
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                Integer before = CAPTURE_CHILD_COUNT_BEFORE.get();
                CAPTURE_CHILD_COUNT_BEFORE.remove();
                if (before == null || before < 0
                        || CURRENT_OVERFLOW_DIALOGS.get() == null
                        || MainMenuHubHooks.isInjectingIntoItemOptions()) {
                    return;
                }
                LinearLayout container = PopupMenuStyler.findItemOptionsContainer(param.thisObject);
                if (container == null || container.getChildCount() <= before) return;
                View added = container.getChildAt(container.getChildCount() - 1);
                if (param.args == null || param.args.length < 3) return;
                int iconRes = param.args[0] instanceof Integer ? (Integer) param.args[0] : 0;
                CharSequence label = param.args[1] instanceof CharSequence ? (CharSequence) param.args[1] : null;
                Runnable action = param.args[2] instanceof Runnable ? (Runnable) param.args[2] : null;
                MainMenuHubHooks.recordCapturedMainNativeItem(iconRes, label, added, action);
            }
        });

        HMethod.hookMethod(itemOptionsCls, itemOptionsShowMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                Object dialogs = CURRENT_OVERFLOW_DIALOGS.get();
                if (dialogs == null) return;
                try {
                    Context ctx = Utils.getCurrentActivity();
                    if (BottomBarTabsConfig.load().shouldEnsureSettingsInOverflow()) {
                        String settingsLabel = resolveSettingsLabel(ctx);
                        LinearLayout container = PopupMenuStyler.findItemOptionsContainer(param.thisObject);
                        if (!containerHasSettingsLabel(container, settingsLabel)) {
                            try {
                                MainMenuHubHooks.invokeAddIconItem(
                                        param.thisObject, addIconItemMethodObj,
                                        TelegramDrawableResolver.getIconSettings(),
                                        settingsLabel, () -> openSettings(dialogs));
                            } catch (Throwable t) {
                                Logger.e(t);
                            }
                        }
                    }
                    MainMenuHubHooks.injectIntoItemOptions(
                            dialogs, param.thisObject, itemOptionsAddGapMethod, addIconItemMethodObj);
                } finally {
                    CURRENT_OVERFLOW_DIALOGS.remove();
                    CAPTURE_CHILD_COUNT_BEFORE.remove();
                }
            }
        });
        return true;
    }

    private static boolean containerHasSettingsLabel(View view, String settingsLabel) {
        if (view instanceof TextView) {
            return isSettingsMenuLabel(settingsLabel, ((TextView) view).getText());
        }
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                if (containerHasSettingsLabel(vg.getChildAt(i), settingsLabel)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Method findAddIconItemMethod() {
        return findAddIconItemMethodInClass(itemOptionsCls, itemOptionsAddIconMethod);
    }

    static Method findAddIconItemMethodInClass(Class<?> cls, String mappedName) {
        if (cls == null) return null;
        for (String name : new String[]{mappedName, "add"}) {
            if (name == null || name.isEmpty()) continue;
            Method m = ReflectHelper.findMethodExactIfExists(
                    cls, name, int.class, CharSequence.class, Runnable.class);
            if (m != null) return m;
            m = ReflectHelper.findMethodExactIfExists(
                    cls, name, int.class, CharSequence.class, Runnable.class, boolean.class);
            if (m != null) return m;
        }
        return null;
    }

    static String resolveExistingFieldName(Class<?> cls, String mapped, String... fallbacks) {
        if (cls != null) {
            if (mapped != null && !mapped.isEmpty() && ReflectHelper.findFieldIfExists(cls, mapped) != null) {
                return mapped;
            }
            if (fallbacks != null) {
                for (String fb : fallbacks) {
                    if (fb != null && !fb.isEmpty() && ReflectHelper.findFieldIfExists(cls, fb) != null) {
                        return fb;
                    }
                }
            }
            return null;
        }
        return mapped;
    }

    static String resolveExistingNoArgMethodName(Class<?> cls, String mapped, String... fallbacks) {
        if (cls != null) {
            if (mapped != null && !mapped.isEmpty() && hasNoArgMethod(cls, mapped)) {
                return mapped;
            }
            if (fallbacks != null) {
                for (String fb : fallbacks) {
                    if (fb != null && !fb.isEmpty() && hasNoArgMethod(cls, fb)) {
                        return fb;
                    }
                }
            }
            return null;
        }
        return mapped;
    }

    static Method resolveCheckTabVisibleMethod(Class<?> mainTabsCls, String mapped) {
        if (mainTabsCls == null) return null;
        String[] candidates = new String[]{mapped, "checkUi_optionalTabsVisible", "checkUi_callTabVisible"};
        for (String name : candidates) {
            if (name == null || name.isEmpty()) continue;
            Method m = ReflectHelper.findMethodExactIfExists(mainTabsCls, name, boolean.class, boolean.class);
            if (m != null) return m;
            m = ReflectHelper.findMethodExactIfExists(mainTabsCls, name, boolean.class);
            if (m != null) return m;
            m = ReflectHelper.findMethodExactIfExists(mainTabsCls, name);
            if (m != null && !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class) {
                return m;
            }
        }
        return null;
    }

    static Method resolveCheckContactsFeedMethod(Class<?> mainTabsCls, String mapped) {
        if (mainTabsCls == null) return null;
        String[] candidates = new String[]{
                mapped, "checkUi_contactsOrFeedTabVisible", "checkUi_contactTabVisible"
        };
        for (String name : candidates) {
            if (name == null || name.isEmpty()) continue;
            Method m = ReflectHelper.findMethodExactIfExists(mainTabsCls, name, boolean.class);
            if (m != null) return m;
            m = ReflectHelper.findMethodExactIfExists(mainTabsCls, name, boolean.class, boolean.class);
            if (m != null) return m;
            m = ReflectHelper.findMethodExactIfExists(mainTabsCls, name);
            if (m != null && !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class) {
                return m;
            }
        }
        return null;
    }

    private static void resolveOverflowSymbols(Class<?> dialogsCls) {
        if (overflowSymbolsResolved) return;
        overflowSymbolsResolved = true;

        getUserConfigMethod = Obfuscate.getMethodName("BaseFragment", "getUserConfig");
        showCallsTabField = Obfuscate.getFieldName("UserConfig", "showCallsTab");
        showOverflowMenuMethod = resolveExistingNoArgMethodName(
                dialogsCls, Obfuscate.getMethodName("DialogsActivity", "showOverflowMenu"),
                "showItemOptions");

        itemOptionsCls = ClassLoad.getClass(ClassNames.ITEM_OPTIONS, Utils.classLoader, false);
        itemOptionsAddIconMethod = Obfuscate.getMethodName("ItemOptions", "addIconItem");
        itemOptionsAddGapMethod = Obfuscate.getMethodName("ItemOptions", "addGap");
        itemOptionsShowMethod = Obfuscate.getMethodName("ItemOptions", "show");

        settingsActivityCls = ReflectHelper.findClassIfExists(
                Obfuscate.getClassName("org.telegram.ui.SettingsActivity"), Utils.classLoader);
    }

    private static void resolveSymbols() {
        if (symbolsResolved) return;
        symbolsResolved = true;

        Class<?> mainTabsCls = ClassLoad.getClass(ClassNames.MAIN_TABS_ACTIVITY, Utils.classLoader, false);
        Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
        resolveOverflowSymbols(dialogsCls);

        tabsField = Obfuscate.getFieldName("MainTabsActivity", "tabs");
        tabsViewField = Obfuscate.getFieldName("MainTabsActivity", "tabsView");
        tabsViewWrapperField = Obfuscate.getFieldName("MainTabsActivity", "tabsViewWrapper");
        fadeViewField = Obfuscate.getFieldName("MainTabsActivity", "fadeView");
        mainTabsShowFeedTabField = resolveExistingFieldName(
                mainTabsCls, Obfuscate.getFieldName("MainTabsActivity", "showFeedTab"),
                "newsTabShown");
        mainTabsShowCallsTabField = resolveExistingFieldName(
                mainTabsCls, Obfuscate.getFieldName("MainTabsActivity", "showCallsTab"),
                "callsTabShown");
        checkOptionalTabsMethod = mainTabsCls != null
                ? resolveExistingNoArgMethodName(
                        mainTabsCls, Obfuscate.getMethodName("MainTabsActivity", "checkOptionalTabs"),
                        "checkOptionalTabs")
                : null;

        checkUiCallTabVisibleMethod = Obfuscate.getMethodName("MainTabsActivity", "checkUi_callTabVisible");
        selectTabMethod = Obfuscate.getMethodName("MainTabsActivity", "selectTab");
        indexToPositionMethod = Obfuscate.getMethodName("MainTabsActivity", "indexToPosition");
        checkUiTabsPositionMethod = Obfuscate.getMethodName("MainTabsActivity", "checkUi_tabsPosition");
        checkUiFadeViewMethod = Obfuscate.getMethodName("MainTabsActivity", "checkUi_fadeView");
        setViewVisibleMethod = Obfuscate.getMethodName("AnimatedLinearLayout", "setViewVisible");

        viewPagerField = Obfuscate.getFieldName("ViewPagerActivity", "viewPager");
        canScrollBackwardMethod = Obfuscate.getMethodName("ViewPagerActivityPagerLayout", "canScrollBackward");
        canScrollForwardMethod = Obfuscate.getMethodName("ViewPagerActivityPagerLayout", "canScrollForward");
        getCurrentPositionMethod = Obfuscate.getMethodName("ViewPagerFixed", "getCurrentPosition");
        scrollToPositionMethod = Obfuscate.getMethodName("ViewPagerFixed", "scrollToPosition");
    }

    private static void openSettings(Object dialogsActivity) {
        if (dialogsActivity != null && settingsActivityCls != null) {
            try {
                Object fragment = ReflectHelper.newInstance(settingsActivityCls);
                Activity act = Utils.getCurrentActivity();
                if (fragment != null && act != null
                        && NativeFeatureNavigator.presentFragment(act, fragment, false, false)) {
                    return;
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
        SettingsController controller = SettingsManager.getSettingsController();
        if (controller != null) {
            MainThread.post(controller::openView);
        }
    }

    static boolean isSettingsMenuLabel(String resolvedSettingsLabel, CharSequence candidateLabel) {
        if (candidateLabel == null) return false;
        String candidate = candidateLabel.toString().trim();
        if (candidate.isEmpty()) return false;
        return fallbackSettingsLabel(resolvedSettingsLabel).equalsIgnoreCase(candidate);
    }

    static String fallbackSettingsLabel(String resolved) {
        if (resolved == null) return "Settings";
        String trimmed = resolved.trim();
        return trimmed.isEmpty() ? "Settings" : trimmed;
    }

    private static String resolveSettingsLabel(Context ctx) {
        return fallbackSettingsLabel(LocaleController.getString(ctx, "Settings"));
    }

    private static void registerInstance(Object mainTabs) {
        if (mainTabs == null) return;
        ActiveDialogsTracker.recordMainTabs(mainTabs);
        Object vp = getFieldSafe(mainTabs, viewPagerField);
        if (vp != null) {
            VIEWPAGER_TO_MAIN_TABS.put(vp, new WeakReference<>(mainTabs));
        }
    }

    private static void applyToInstance(Object mainTabs, boolean animated) {
        if (mainTabs == null || Boolean.TRUE.equals(IN_APPLY.get())) return;
        resolveSymbols();
        BottomBarTabsConfig.Config cfg = BottomBarTabsConfig.load();
        IN_APPLY.set(Boolean.TRUE);
        try {
            Object tabsViewObj = getFieldSafe(mainTabs, tabsViewField);
            Object tabsArrObj = getFieldSafe(mainTabs, tabsField);
            if (!(tabsViewObj instanceof View) || !(tabsArrObj instanceof Object[])) {
                return;
            }
            View tabsView = (View) tabsViewObj;
            Object[] tabs = (Object[]) tabsArrObj;
            if (cfg.affectsBottomBar()) {
                hasAppliedHiddenState = true;
            }

            TabLayout layout = resolveTabLayout(mainTabs, tabs);
            if (tabs.length <= layout.idxProfile) {
                return;
            }

            if (!setViewVisibleChecked) {
                setViewVisibleChecked = true;
                setViewVisibleMethodObj = ReflectHelper.findMethodInHierarchy(
                        tabsView.getClass(), setViewVisibleMethod, View.class, boolean.class, boolean.class);
            }
            if (!setMaxWidthChecked) {
                setMaxWidthChecked = true;
                String mappedMaxW = Obfuscate.getMethodName("AnimatedLinearLayout", "setMaxWidth");
                if (mappedMaxW != null && !mappedMaxW.isEmpty()) {
                    setMaxWidthMethodObj = ReflectHelper.findMethodInHierarchy(
                            tabsView.getClass(), mappedMaxW, int.class);
                }
                if (setMaxWidthMethodObj == null) {
                    setMaxWidthMethodObj = ReflectHelper.findMethodInHierarchy(
                            tabsView.getClass(), "setMaxWidth", int.class);
                }
            }

            boolean showCallsTab = false;
            int slot3Mode = cfg.slot3Mode;
            if (slot3Mode == BottomBarTabsConfig.SLOT3_SETTINGS) {
                showCallsTab = false;
            } else if (slot3Mode == BottomBarTabsConfig.SLOT3_CALLS) {
                showCallsTab = true;
            } else if (layout.feedFirstLayout && mainTabsShowCallsTabField != null) {
                Field f = resolveFieldCached(mainTabs.getClass(), mainTabsShowCallsTabField);
                if (f != null) {
                    try {
                        showCallsTab = f.getBoolean(mainTabs);
                    } catch (Throwable ignored) {
                    }
                }
            } else {
                Object uc = resolveUserConfig(mainTabs);
                if (uc != null && showCallsTabField != null) {
                    try {
                        showCallsTab = ReflectHelper.getBooleanField(uc, showCallsTabField);
                    } catch (Throwable ignored) {
                    }
                }
            }

            boolean hasContactsOrFeed = hasContactsOrFeedTab(mainTabs);
            CachedTabMeta tabMeta = new CachedTabMeta(layout, hasContactsOrFeed);
            TAB_META_CACHE.put(mainTabs, tabMeta);
            boolean feedTabEnabled;
            int slot2Mode = cfg.slot2Mode;
            if (layout.idxFeed < 0) {
                feedTabEnabled = false;
            } else if (slot2Mode == BottomBarTabsConfig.SLOT2_CONTACTS) {
                feedTabEnabled = false;
            } else if (slot2Mode == BottomBarTabsConfig.SLOT2_NEWS && tabs.length > layout.idxFeed) {
                feedTabEnabled = true;
            } else if (layout.feedFirstLayout && mainTabsShowFeedTabField != null) {
                Field f = resolveFieldCached(mainTabs.getClass(), mainTabsShowFeedTabField);
                boolean enabled = false;
                if (f != null) {
                    try {
                        enabled = f.getBoolean(mainTabs);
                    } catch (Throwable ignored) {
                    }
                }
                feedTabEnabled = enabled;
            } else {
                feedTabEnabled = tabs.length > layout.idxFeed && isFeedTabEnabled(mainTabs);
            }
            boolean hideContacts = cfg.isSlot2Hidden();
            boolean hideSettingsOrCalls = cfg.isSlot3Hidden();
            boolean visContacts = hasContactsOrFeed && !feedTabEnabled && !hideContacts;
            boolean visFeed = hasContactsOrFeed && feedTabEnabled && !hideContacts;
            boolean visSettings = !showCallsTab && !hideSettingsOrCalls;
            boolean visCalls = showCallsTab && !hideSettingsOrCalls;
            boolean visProfile = !cfg.isSlot4Hidden();

            if (setViewVisibleMethodObj != null) {
                if (layout.idxSettingsSlide >= 0 && layout.idxSettingsSlide < tabs.length) {
                    setTabVisible(tabsView, tabs[layout.idxSettingsSlide], false, animated);
                }
                setTabVisible(tabsView, tabs[layout.idxChats], true, animated);
                setTabVisible(tabsView, tabs[layout.idxContacts], visContacts, animated);
                setTabVisible(tabsView, tabs[layout.idxSettings], visSettings, animated);
                setTabVisible(tabsView, tabs[layout.idxCalls], visCalls, animated);
                setTabVisible(tabsView, tabs[layout.idxProfile], visProfile, animated);
                if (layout.idxFeed >= 0 && tabs.length > layout.idxFeed) {
                    setTabVisible(tabsView, tabs[layout.idxFeed], visFeed, animated);
                }
            } else {
                if (layout.idxSettingsSlide >= 0 && layout.idxSettingsSlide < tabs.length) {
                    setViewVisibility(tabs[layout.idxSettingsSlide], false);
                }
                setViewVisibility(tabs[layout.idxContacts], visContacts);
                setViewVisibility(tabs[layout.idxSettings], visSettings);
                setViewVisibility(tabs[layout.idxCalls], visCalls);
                setViewVisibility(tabs[layout.idxProfile], visProfile);
                if (layout.idxFeed >= 0 && tabs.length > layout.idxFeed) {
                    setViewVisibility(tabs[layout.idxFeed], visFeed);
                }
            }

            if (tabsView instanceof ViewGroup
                    && layout.feedFirstLayout
                    && layout.idxChats >= 0 && layout.idxFeed >= 0
                    && tabs.length > Math.max(layout.idxChats, layout.idxFeed)
                    && tabs[layout.idxChats] instanceof View
                    && tabs[layout.idxFeed] instanceof View) {
                ViewGroup tabsGroup = (ViewGroup) tabsView;
                View chatsTabView = (View) tabs[layout.idxChats];
                View feedTabView = (View) tabs[layout.idxFeed];
                int chatsChildIdx = tabsGroup.indexOfChild(chatsTabView);
                int feedChildIdx = tabsGroup.indexOfChild(feedTabView);
                if (chatsChildIdx >= 0 && feedChildIdx >= 0) {
                    boolean wantChatsFirst = cfg.chatsBeforeNews && visFeed;
                    if (wantChatsFirst && chatsChildIdx > feedChildIdx) {
                        ViewGroup.LayoutParams lp = chatsTabView.getLayoutParams();
                        tabsGroup.removeView(chatsTabView);
                        tabsGroup.addView(chatsTabView, feedChildIdx, lp);
                    } else if (!wantChatsFirst && chatsChildIdx < feedChildIdx) {
                        ViewGroup.LayoutParams lp = feedTabView.getLayoutParams();
                        tabsGroup.removeView(feedTabView);
                        tabsGroup.addView(feedTabView, chatsChildIdx, lp);
                    }
                }
            }

            int visibleCount = 1 + ((visContacts || visFeed) ? 1 : 0) + ((visSettings || visCalls) ? 1 : 0) + (visProfile ? 1 : 0);
            boolean compactBar = cfg.compactBottomBar;
            boolean appliedMaxWidth = false;
            if (setMaxWidthMethodObj != null) {
                int maxWidthDp;
                if (compactBar) {
                    maxWidthDp = visibleCount >= 4 ? 268 : (visibleCount == 3 ? 218 : 156);
                } else {
                    maxWidthDp = visibleCount >= 4 ? PILL_MAX_WIDTH_4_TABS_DP
                            : (visibleCount == 3 ? PILL_MAX_WIDTH_3_TABS_DP : PILL_MAX_WIDTH_2_TABS_DP);
                }
                try {
                    setMaxWidthMethodObj.invoke(tabsView, AndroidHelpers.dp(tabsView.getContext(), maxWidthDp));
                    appliedMaxWidth = true;
                } catch (Throwable ignored) {}
            }
            try {
                float targetScaleY = compactBar ? 0.88f : 1.0f;
                if (Math.abs(tabsView.getScaleY() - targetScaleY) > 0.01f) {
                    tabsView.setScaleY(targetScaleY);
                }
                float targetScaleX = (compactBar && !appliedMaxWidth) ? 0.92f : 1.0f;
                if (Math.abs(tabsView.getScaleX() - targetScaleX) > 0.01f) {
                    tabsView.setScaleX(targetScaleX);
                }
            } catch (Throwable ignored) {}

            Object wrapperObj = getFieldSafe(mainTabs, tabsViewWrapperField);
            Object fadeObj = getFieldSafe(mainTabs, fadeViewField);
            boolean hideAll = cfg.isHideEntireBar();
            if (hideAll) {
                setViewGoneIfPresent(wrapperObj);
                setViewGoneIfPresent(tabsView);
                setViewGoneIfPresent(fadeObj);
            } else {
                if (wrapperObj instanceof View && ((View) wrapperObj).getVisibility() != View.VISIBLE) {
                    ((View) wrapperObj).setVisibility(View.VISIBLE);
                }
                if (!invokeNoArgIfExists(mainTabs, checkUiTabsPositionMethod)) {
                    tabsView.setVisibility(View.VISIBLE);
                }
                if (!invokeNoArgIfExists(mainTabs, checkUiFadeViewMethod) && fadeObj instanceof View) {
                    ((View) fadeObj).setVisibility(View.VISIBLE);
                }
            }

            Object vp = getFieldSafe(mainTabs, viewPagerField);
            if (vp != null) {
                int curPos = getCurrentPosition(vp);
                if (curPos >= 0 && isPositionHidden(tabMeta, curPos, cfg)) {
                    if (!selectTabChecked) {
                        selectTabChecked = true;
                        selectTabMethodObj = ReflectHelper.findMethodInHierarchy(
                                mainTabs.getClass(), selectTabMethod, int.class, boolean.class);
                    }
                    if (selectTabMethodObj != null) {
                        selectTabMethodObj.invoke(mainTabs, layout.posChats, animated);
                    }
                    scrollToPosition(vp, layout.posChats);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            IN_APPLY.remove();
        }
    }

    private static void setTabVisible(View tabsView, Object tabObj, boolean visible, boolean animated) {
        if (tabObj instanceof View && setViewVisibleMethodObj != null) {
            try {
                setViewVisibleMethodObj.invoke(tabsView, (View) tabObj, visible, animated);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void setViewVisibility(Object obj, boolean visible) {
        if (obj instanceof View) {
            ((View) obj).setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    private static void setViewGoneIfPresent(Object obj) {
        if (obj instanceof View && ((View) obj).getVisibility() != View.GONE) {
            ((View) obj).setVisibility(View.GONE);
        }
    }

    private static int invokeIndexToPosition(Object mainTabs, int index, int fallback) {
        if (mainTabs == null || index < 0) return fallback;
        if (!indexToPositionChecked) {
            indexToPositionChecked = true;
            Method m = indexToPositionMethod != null
                    ? ReflectHelper.findMethodInHierarchy(mainTabs.getClass(), indexToPositionMethod, int.class)
                    : null;
            if (m == null && !"indexToPosition".equals(indexToPositionMethod)) {
                m = ReflectHelper.findMethodInHierarchy(mainTabs.getClass(), "indexToPosition", int.class);
            }
            if (m != null && m.getReturnType() == int.class) {
                indexToPositionMethodObj = m;
            }
        }
        if (indexToPositionMethodObj == null) return fallback;
        try {
            Object target = Modifier.isStatic(indexToPositionMethodObj.getModifiers()) ? null : mainTabs;
            Object res = indexToPositionMethodObj.invoke(target, index);
            return res instanceof Integer ? (Integer) res : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static int getCurrentPosition(Object vp) {
        if (vp == null || getCurrentPositionMethod == null) return -1;
        if (!getCurrentPositionChecked) {
            getCurrentPositionChecked = true;
            getCurrentPositionMethodObj = ReflectHelper.findMethodInHierarchy(vp.getClass(), getCurrentPositionMethod);
        }
        if (getCurrentPositionMethodObj == null) return -1;
        try {
            Object res = getCurrentPositionMethodObj.invoke(vp);
            return res instanceof Integer ? (Integer) res : -1;
        } catch (Throwable t) {
            return -1;
        }
    }

    private static void scrollToPosition(Object vp, int pos) {
        if (vp == null) return;
        boolean scrolled = false;
        if (scrollToPositionMethod != null) {
            if (!scrollToPositionChecked) {
                scrollToPositionChecked = true;
                scrollToPositionMethodObj = ReflectHelper.findMethodInHierarchy(vp.getClass(), scrollToPositionMethod, int.class);
                if (scrollToPositionMethodObj == null) {
                    scrollToPositionMethodObj = ReflectHelper.findMethodInHierarchy(
                            vp.getClass(), scrollToPositionMethod, int.class, Boolean.class);
                }
            }
            if (scrollToPositionMethodObj != null) {
                try {
                    Object res = scrollToPositionMethodObj.getParameterCount() == 2
                            ? scrollToPositionMethodObj.invoke(vp, pos, null)
                            : scrollToPositionMethodObj.invoke(vp, pos);
                    scrolled = !(res instanceof Boolean) || (Boolean) res;
                } catch (Throwable ignored) {
                }
            }
        }
        if (!scrolled) {
            if (!setPositionChecked) {
                setPositionChecked = true;
                setPositionMethodObj = ReflectHelper.findMethodInHierarchy(vp.getClass(), "setPosition", int.class);
            }
            if (setPositionMethodObj != null) {
                try {
                    setPositionMethodObj.invoke(vp, pos);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static Object resolveUserConfig(Object fragmentObj) {
        if (fragmentObj != null && getUserConfigMethod != null) {
            try {
                Object uc = ReflectHelper.callMethod(fragmentObj, getUserConfigMethod);
                if (uc != null) return uc;
            } catch (Throwable ignored) {
            }
        }
        try {
            return UserConfig.getUserConfig().get_UserConfig();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object getFieldSafe(Object target, String fieldName) {
        if (target == null || fieldName == null) return null;
        Field f = resolveFieldCached(target.getClass(), fieldName);
        if (f == null) return null;
        try {
            return f.get(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean hasNoArgMethod(Class<?> cls, String name) {
        return resolveNoArgMethodCached(cls, name) != null;
    }

    private static boolean hasContactsOrFeedTab(Object mainTabs) {
        return invokeBoolMethodOrDefault(mainTabs, "hasContactsOrFeedTab", true);
    }

    private static boolean isFeedTabEnabled(Object mainTabs) {
        return invokeBoolMethodOrDefault(mainTabs, "isFeedTabEnabled", false);
    }

    private static int getTabsCount(Object mainTabs) {
        return invokeIntMethodOrDefault(mainTabs, "getTabsCount", TABS_COUNT);
    }

    private static int getPositionCallsOrSettings(Object mainTabs) {
        return invokeIntMethodOrDefault(mainTabs, "getPositionCallsOrSettings", POSITION_CALLS_OR_SETTINGS);
    }

    private static int getPositionProfile(Object mainTabs) {
        return invokeIntMethodOrDefault(mainTabs, "getPositionProfile", POSITION_PROFILE);
    }

    private static boolean invokeBoolMethodOrDefault(Object target, String name, boolean fallback) {
        if (target == null || name == null) return fallback;
        Method m = resolveNoArgMethodCached(target.getClass(), name);
        if (m == null) return fallback;
        try {
            Object res = m.invoke(target);
            return res instanceof Boolean ? (Boolean) res : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static int invokeIntMethodOrDefault(Object target, String name, int fallback) {
        if (target == null || name == null) return fallback;
        Method m = resolveNoArgMethodCached(target.getClass(), name);
        if (m == null) return fallback;
        try {
            Object res = m.invoke(target);
            return res instanceof Integer ? (Integer) res : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static boolean invokeNoArgIfExists(Object target, String name) {
        if (target == null || name == null) return false;
        Method m = resolveNoArgMethodCached(target.getClass(), name);
        if (m == null) return false;
        try {
            m.invoke(target);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
