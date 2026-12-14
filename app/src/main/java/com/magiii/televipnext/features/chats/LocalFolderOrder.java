package com.magiii.televipnext.features.chats;

import android.content.Context;
import com.magiii.televipnext.features.system.TelePremium;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.pipelines.OutgoingRpcPipeline;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Allows reordering any chat folder before "All" (setting a custom default folder)
 * and preserves only the local position of "All" across app restarts so other folders
 * continue syncing normally with Telegram's servers and other devices.
 */
public final class LocalFolderOrder {

    private static final String PREF_KEY_PREFIX = "LocalAllChatsIndex_";

    private static final Map<Object, Boolean> ACTIVE_FILTERS_SETUP =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> ACTIVE_TAB_BAR_EDITING =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<Boolean> IN_GET_DIALOG_FILTERS = new ThreadLocal<>();
    private static final Map<Class<?>, Method> CACHED_IS_DEFAULT_METHOD = new ConcurrentHashMap<>();

    private static volatile boolean loaded = false;

    private LocalFolderOrder() {}

    public static boolean isEnabled() {
        return ConfigManager.customDefaultFolder != null
                && ConfigManager.customDefaultFolder.isEnable();
    }

    public static boolean isFolderReorderContextActive() {
        return !ACTIVE_FILTERS_SETUP.isEmpty() || !ACTIVE_TAB_BAR_EDITING.isEmpty();
    }

    public static void init() {
        TelePremium.ensureUserConfigHookInstalled();
        if (loaded) return;
        loaded = true;
        try {
            hookFiltersSetupLifecycle();
            hookFilterTabsEditing();
            hookSendRequestInternal();
            hookProcessUpdateArray();
            hookGetDialogFilters();
        } catch (Throwable t) {
            loaded = false;
            Logger.e(t);
        }
    }

    private static void hookFiltersSetupLifecycle() {
        Class<?> filtersSetupCls = ClassLoad.getClass(
                ClassNames.FILTERS_SETUP_ACTIVITY, Utils.classLoader, false);
        if (filtersSetupCls == null) return;

        Method createView = findMethodWithFallback(
                filtersSetupCls, Obfuscate.getMethodName("BaseFragment", "createView"), "createView", Context.class);
        if (createView != null) {
            HMethod.hookMethod(createView, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.thisObject != null) {
                        ACTIVE_FILTERS_SETUP.put(param.thisObject, Boolean.TRUE);
                    }
                }
            });
        }

        Method onResume = findMethodWithFallback(
                filtersSetupCls, Obfuscate.getMethodName("BaseFragment", "onResume"), "onResume");
        if (onResume != null) {
            HMethod.hookMethod(onResume, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.thisObject != null) {
                        ACTIVE_FILTERS_SETUP.put(param.thisObject, Boolean.TRUE);
                    }
                }
            });
        }

        String onDestroyName = Obfuscate.getMethodName("BaseFragment", "onFragmentDestroy");
        Method onDestroy = onDestroyName != null
                ? ReflectHelper.findMethodInHierarchy(filtersSetupCls, onDestroyName)
                : null;
        if (onDestroy == null && !"onFragmentDestroy".equals(onDestroyName)) {
            onDestroy = ReflectHelper.findMethodInHierarchy(filtersSetupCls, "onFragmentDestroy");
        }
        if (onDestroy != null) {
            HMethod.hookMethod(onDestroy, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    ACTIVE_FILTERS_SETUP.remove(param.thisObject);
                }
            });
        }

        Class<?> baseFragCls = ClassLoad.getClass(
                ClassNames.BASE_FRAGMENT, Utils.classLoader, false);
        Method onPause = baseFragCls != null
                ? findMethodWithFallback(
                        baseFragCls, Obfuscate.getMethodName("BaseFragment", "onPause"), "onPause")
                : null;
        if (onPause != null) {
            HMethod.hookMethod(onPause, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (filtersSetupCls.isInstance(param.thisObject)) {
                        ACTIVE_FILTERS_SETUP.remove(param.thisObject);
                    }
                }
            });
        }
    }

    private static void hookFilterTabsEditing() {
        Class<?> filterTabsCls = ClassLoad.getClass(
                ClassNames.FILTER_TABS_VIEW, Utils.classLoader, false);
        if (filterTabsCls == null) return;

        Method setIsEditing = findMethodWithFallback(
                filterTabsCls,
                Obfuscate.getMethodName("FilterTabsView", "setIsEditing"),
                "setIsEditing",
                boolean.class);
        if (setIsEditing == null) return;

        HMethod.hookMethod(setIsEditing, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.thisObject == null || param.args == null || param.args.length == 0) return;
                if (Boolean.TRUE.equals(param.args[0])) {
                    ACTIVE_TAB_BAR_EDITING.put(param.thisObject, Boolean.TRUE);
                } else {
                    ACTIVE_TAB_BAR_EDITING.remove(param.thisObject);
                }
            }
        });
    }

    private static void hookSendRequestInternal() {
        OutgoingRpcPipeline.register("local_folder_order", OutgoingRpcPipeline.PRIORITY_FOLDER_ORDER, ctx -> {
            try {
                if (!isEnabled()) return;
                Object req = ctx.request;

                if (isFolderTlInstance(req, ClassNames.TL_MESSAGES_UPDATE_DIALOG_FILTERS_ORDER)) {
                    recordUpdatedOrder(ctx.account, req);
                    return;
                }

                Object origDelegate = ctx.getDelegate();
                if (isFolderTlInstance(req, ClassNames.TL_MESSAGES_GET_DIALOG_FILTERS)
                        && origDelegate != null && loadAllChatsIndex(ctx.account) > 0
                        && !isRealServerPremium(ctx.account)) {
                    Object wrapped = wrapDialogFiltersDelegate(origDelegate, ctx.account);
                    if (wrapped != null) {
                        ctx.setDelegate(wrapped);
                    }
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static void hookProcessUpdateArray() {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        if (mcCls == null) return;
        String mapped = Obfuscate.getMethodName("MessagesController", "processUpdateArray");
        Method target = findMethodWithFallback(
                mcCls, mapped, "processUpdateArray",
                ArrayList.class, ArrayList.class, ArrayList.class, boolean.class, int.class);
        if (target == null) return;

        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                try {
                    if (!isEnabled() || param.args == null || param.args.length < 1
                            || !(param.args[0] instanceof List<?>)) {
                        return;
                    }
                    int account = param.thisObject != null
                            ? MappedReflect.getInt(param.thisObject, "BaseController", "currentAccount",
                                    UserConfig.getSelectedAccount())
                            : UserConfig.getSelectedAccount();
                    int savedIndex = loadAllChatsIndex(account);
                    if (savedIndex <= 0 || isRealServerPremium(account)) return;

                    List<?> updates = (List<?>) param.args[0];
                    for (Object upd : updates) {
                        if (!isFolderTlInstance(upd, ClassNames.TL_UPDATE_DIALOG_FILTER_ORDER)) {
                            continue;
                        }
                        Object orderObj = MappedReflect.getObject(upd, "TLRPC$TL_updateDialogFilterOrder", "order");
                        if (orderObj instanceof List<?>) {
                            applyAllChatsIndexToOrderIds((List<Integer>) orderObj, savedIndex);
                        }
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static void recordUpdatedOrder(int account, Object req) {
        String orderField = Obfuscate.getFieldName("TLRPC$TL_messages_updateDialogFiltersOrder", "order");
        Object orderObj = ReflectHelper.getObjectField(req, orderField);
        if (orderObj == null && !"order".equals(orderField)) {
            orderObj = ReflectHelper.getObjectField(req, "order");
        }
        if (!(orderObj instanceof List<?>)) return;

        int idx = findAllChatsIndex((List<?>) orderObj);
        if (idx < 0) return;

        saveAllChatsIndex(account, idx);

        // Put "All" (0) back at index 0 in the outgoing RPC for non-Premium accounts so
        // Telegram's server still accepts and syncs the relative order of all other folders.
        if (idx > 0 && !isRealServerPremium(account)) {
            normalizeOutgoingOrderForServer((List<Integer>) orderObj);
        }
    }

    private static boolean isRealServerPremium(int account) {
        try {
            TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
            Object rawUser = user != null ? user.getUser() : null;
            return rawUser != null && MappedReflect.getBoolean(rawUser, "TLRPC$User", "premium", false);
        } catch (Throwable ignored) {}
        return false;
    }

    @SuppressWarnings("unchecked")
    private static Object wrapDialogFiltersDelegate(Object origDelegate, int account) {
        Class<?> delegateIface = ClassLoad.getClass(
                ClassNames.REQUEST_DELEGATE, Utils.classLoader, false);
        if (delegateIface == null || !delegateIface.isInterface() || !delegateIface.isInstance(origDelegate)) {
            return null;
        }
        Class<?> dialogFiltersRespCls = ClassLoad.getClass(
                ClassNames.TL_MESSAGES_DIALOG_FILTERS, Utils.classLoader, false);
        if (dialogFiltersRespCls == null) return null;

        String runMethodName = Obfuscate.getMethodName("RequestDelegate", "run");
        return Proxy.newProxyInstance(
                delegateIface.getClassLoader(),
                new Class<?>[]{delegateIface},
                (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return method.invoke(origDelegate, args);
                    }
                    if (args != null && args.length == 2
                            && (runMethodName == null || runMethodName.equals(method.getName()))) {
                        Object response = args[0];
                        int savedIndex = loadAllChatsIndex(account);
                        if (response != null && isEnabled() && savedIndex > 0
                                && !isRealServerPremium(account)
                                && isFolderTlInstance(response, ClassNames.TL_MESSAGES_DIALOG_FILTERS)) {
                            String filtersField = Obfuscate.getFieldName(
                                    "TLRPC$TL_messages_dialogFilters", "filters");
                            Object filtersObj = ReflectHelper.getObjectField(response, filtersField);
                            if (filtersObj == null && !"filters".equals(filtersField)) {
                                filtersObj = ReflectHelper.getObjectField(response, "filters");
                            }
                            if (filtersObj instanceof List<?>) {
                                applyAllChatsIndex(
                                        (List<Object>) filtersObj,
                                        savedIndex,
                                        LocalFolderOrder::isDefaultFilter);
                            }
                        }
                    }
                    return method.invoke(origDelegate, args);
                });
    }

    @SuppressWarnings("unchecked")
    private static void hookGetDialogFilters() {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        if (mcCls == null) return;
        String getFiltersName = Obfuscate.getMethodName("MessagesController", "getDialogFilters");
        Method target = ReflectHelper.findMethodExactIfExists(mcCls, getFiltersName);
        if (target == null && !"getDialogFilters".equals(getFiltersName)) {
            target = ReflectHelper.findMethodExactIfExists(mcCls, "getDialogFilters");
        }
        if (target == null || target.getReturnType() != ArrayList.class) return;

        final Class<?> filterCls = ClassLoad.getClass(ClassNames.DIALOG_FILTER, Utils.classLoader, false);
        final String isDefaultName = Obfuscate.getMethodName("DialogFilter", "isDefault");

        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (Boolean.TRUE.equals(IN_GET_DIALOG_FILTERS.get())) return;
                if (!isEnabled() || isFolderReorderContextActive()) return;
                Object res = param.getResult();
                if (!(res instanceof ArrayList<?>)) return;

                IN_GET_DIALOG_FILTERS.set(Boolean.TRUE);
                try {
                    int account = param.thisObject != null
                            ? MappedReflect.getInt(param.thisObject, "BaseController", "currentAccount",
                                    UserConfig.getSelectedAccount())
                            : UserConfig.getSelectedAccount();
                    int savedIndex = loadAllChatsIndex(account);
                    if (savedIndex <= 0 || isRealServerPremium(account)) return;
                    applyAllChatsIndex(
                            (List<Object>) res,
                            savedIndex,
                            item -> isDialogFilterInstanceDefault(item, filterCls, isDefaultName));
                } catch (Throwable t) {
                    Logger.e(t);
                } finally {
                    IN_GET_DIALOG_FILTERS.remove();
                }
            }
        });
    }

    static boolean isDialogFilterInstanceDefault(Object item, Class<?> filterCls, String mappedIsDefaultName) {
        if (item == null) return false;
        if (filterCls != null && !filterCls.isInstance(item)) return false;
        Class<?> cls = item.getClass();
        Method m = CACHED_IS_DEFAULT_METHOD.get(cls);
        if (m == null) {
            if (mappedIsDefaultName != null && !mappedIsDefaultName.isEmpty()) {
                m = ReflectHelper.findMethodExactIfExists(cls, mappedIsDefaultName);
            }
            if (m == null && !"isDefault".equals(mappedIsDefaultName)) {
                m = ReflectHelper.findMethodExactIfExists(cls, "isDefault");
            }
            if (m == null || Modifier.isStatic(m.getModifiers()) || m.getReturnType() != boolean.class) {
                return false;
            }
            m.setAccessible(true);
            CACHED_IS_DEFAULT_METHOD.put(cls, m);
        }
        try {
            return Boolean.TRUE.equals(m.invoke(item));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isDefaultFilter(Object filter) {
        return isFolderTlInstance(filter, ClassNames.TL_DIALOG_FILTER_DEFAULT);
    }

    private static boolean isFolderTlInstance(Object obj, String className) {
        if (obj == null || className == null) return false;
        Class<?> mapped = ClassLoad.getClass(className, Utils.classLoader, false);
        return matchesFolderTlType(obj, mapped, Obfuscate.getTlDiscriminator(className));
    }

    static boolean matchesFolderTlType(Object obj, Class<?> mapped, String discriminator) {
        if (obj == null || mapped == null || !mapped.isInstance(obj)) {
            return false;
        }
        return discriminator == null || ClassLoad.matchesTlDiscriminator(obj, mapped, discriminator);
    }

    private static Method findMethodWithFallback(
            Class<?> cls, String mappedName, String fallbackName, Class<?>... paramTypes) {
        Method m = mappedName != null
                ? ReflectHelper.findMethodExactIfExists(cls, mappedName, (Object[]) paramTypes)
                : null;
        if (m == null && !fallbackName.equals(mappedName)) {
            m = ReflectHelper.findMethodExactIfExists(cls, fallbackName, (Object[]) paramTypes);
        }
        return m;
    }

    public static int getLocalAllChatsIndex(int account) {
        return loadAllChatsIndex(account);
    }

    public static void setLocalAllChatsIndex(int account, int index) {
        saveAllChatsIndex(account, index);
    }

    private static void saveAllChatsIndex(int account, int index) {
        if (!ConfigPreferences.isInitialized()) return;
        ConfigPreferences.putInt(PREF_KEY_PREFIX + account, Math.max(0, index));
    }

    private static int loadAllChatsIndex(int account) {
        if (!ConfigPreferences.isInitialized()) return 0;
        return Math.max(0, ConfigPreferences.getInt(PREF_KEY_PREFIX + account));
    }

    static int findAllChatsIndex(List<?> order) {
        if (order == null || order.isEmpty()) return -1;
        for (int i = 0; i < order.size(); i++) {
            Object item = order.get(i);
            if (item instanceof Integer && ((Integer) item) == 0) {
                return i;
            }
        }
        return -1;
    }

    static boolean normalizeOutgoingOrderForServer(List<Integer> order) {
        if (order == null || order.size() < 2) return false;
        int idx = order.indexOf(0);
        if (idx <= 0) return false;
        order.add(0, order.remove(idx));
        return true;
    }

    static boolean applyAllChatsIndexToOrderIds(List<Integer> order, int allChatsIndex) {
        return applyAllChatsIndex(order, allChatsIndex, id -> id != null && id == 0);
    }

    static <T> boolean applyAllChatsIndex(
            List<T> filters, int allChatsIndex, Predicate<T> isDefault) {
        if (filters == null || filters.size() < 2 || allChatsIndex <= 0 || isDefault == null) {
            return false;
        }
        int curIdx = -1;
        for (int i = 0; i < filters.size(); i++) {
            T item = filters.get(i);
            if (item != null && isDefault.test(item)) {
                curIdx = i;
                break;
            }
        }
        if (curIdx < 0) return false;

        int targetIdx = Math.min(allChatsIndex, filters.size() - 1);
        if (curIdx == targetIdx) return false;

        filters.add(targetIdx, filters.remove(curIdx));
        return true;
    }
}
