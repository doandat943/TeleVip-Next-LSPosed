package com.magiii.televipnext.features.system;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.chats.AutoCategoryFolders;
import com.magiii.televipnext.features.privacy.PrivacyShieldHooks;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.NotificationCenter;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.pipelines.OutgoingRpcPipeline;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class LocalFolderTags {

    static final int FLAG_DIALOG_FILTER_COLOR = 0x08000000;
    static final int FLAG_DIALOG_FILTERS_TAGS_ENABLED = 0x01;
    static final int COLOR_NONE = -1;
    static final int DEFAULT_TAG_COLOR_COUNT = 7;

    private static final String PREF_TAGS_ENABLED_PREFIX = "LocalFolderTagsEnabled_";
    private static final String PREF_TAG_COLORS_PREFIX = "LocalFolderTagColors_";

    private static volatile boolean initialized = false;
    private static volatile int hydratedAccountsMask = 0;

    private LocalFolderTags() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            registerRpcInterceptor();
            hookProcessUpdateArray();
            onLocalPremiumEnabled();
        } catch (Throwable t) {
            initialized = false;
            Logger.e(t);
        }
    }

    static void onLocalPremiumEnabled() {
        hydratedAccountsMask = 0;
        MainThread.post(() -> ensureAccountHydrated(UserConfig.getSelectedAccount()));
    }

    static void ensureAccountHydratedFast() {
        if (!TelePremium.isLocalPremiumEnabled()) return;
        int acc = UserConfig.getSelectedAccount();
        if (acc >= 0 && acc < 16 && (hydratedAccountsMask & (1 << acc)) != 0) {
            return;
        }
        ensureAccountHydrated(acc);
    }

    static void ensureAccountHydrated(int account) {
        if (account < 0 || account >= 16) return;
        if (!TelePremium.isLocalPremiumEnabled()) return;
        if (TelePremium.isRealServerPremium(account)) {
            hydratedAccountsMask |= (1 << account);
            return;
        }
        try {
            MessagesController mcWrapper = MessagesController.getInstance(account);
            Object mc = mcWrapper != null ? mcWrapper.getMessagesControllerObject() : null;
            if (mc == null) return;

            boolean savedTagsEnabled = loadTagsEnabled(account);
            boolean curFolderTags = MappedReflect.getBoolean(mc, "MessagesController", "folderTags", false);
            boolean changed = false;

            if (savedTagsEnabled && !curFolderTags) {
                MappedReflect.setBoolean(mc, "MessagesController", "folderTags", true);
                curFolderTags = true;
                changed = true;
            }

            Object filtersObj = MappedReflect.getObject(mc, "MessagesController", "dialogFilters");
            if (!(filtersObj instanceof List<?>)) {
                if (changed) {
                    notifyFiltersAndDialogsChanged(account);
                }
                return;
            }
            List<?> dialogFilters = (List<?>) filtersObj;
            if (dialogFilters.isEmpty()) {
                if (changed) {
                    notifyFiltersAndDialogsChanged(account);
                }
                return;
            }

            if (savedTagsEnabled || curFolderTags) {
                Map<Integer, Integer> localColors = loadColorMap(account);
                for (Object df : dialogFilters) {
                    if (df == null) continue;
                    int id = MappedReflect.getInt(df, "DialogFilter", "id", 0);
                    if (!isColorEligibleFilterId(id) || isDefaultDialogFilter(df)) continue;
                    int curColor = MappedReflect.getInt(df, "DialogFilter", "color", COLOR_NONE);
                    int nextColor = computeHydratedInMemoryColor(id, curColor, localColors);
                    if (nextColor != curColor) {
                        MappedReflect.setInt(df, "DialogFilter", "color", nextColor);
                        changed = true;
                    }
                }
            }

            hydratedAccountsMask |= (1 << account);
            if (changed) {
                notifyFiltersAndDialogsChanged(account);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static boolean isDefaultDialogFilter(Object df) {
        if (df == null) return false;
        Object res = MappedReflect.invoke(df, "DialogFilter", "isDefault");
        return Boolean.TRUE.equals(res);
    }

    private static void notifyFiltersAndDialogsChanged(int account) {
        NotificationCenter.postDialogFiltersUpdated(account);
        NotificationCenter.postDialogsNeedReload(account);
    }

    private static void registerRpcInterceptor() {
        OutgoingRpcPipeline.register("local_folder_tags", OutgoingRpcPipeline.PRIORITY_LOCAL_PREMIUM, ctx -> {
            try {
                if (!TelePremium.isLocalPremiumEnabled()) {
                    return;
                }
                Object req = ctx.request;
                if (req == null) return;

                if (matchesTl(req, ClassNames.TL_MESSAGES_TOGGLE_DIALOG_FILTER_TAGS)) {
                    if (TelePremium.isRealServerPremium(ctx.account)) return;
                    boolean enabled = MappedReflect.getBoolean(
                            req, "TLRPC$TL_messages_toggleDialogFilterTags", "enabled", false);
                    saveTagsEnabled(ctx.account, enabled);
                    final int acc = ctx.account;
                    try {
                        MessagesController mcWrapper = MessagesController.getInstance(acc);
                        Object mc = mcWrapper != null ? mcWrapper.getMessagesControllerObject() : null;
                        if (mc != null) {
                            MappedReflect.setBoolean(mc, "MessagesController", "folderTags", enabled);
                        }
                    } catch (Throwable ignored) {}
                    if (enabled && acc >= 0 && acc < 16) {
                        hydratedAccountsMask &= ~(1 << acc);
                        MainThread.post(() -> ensureAccountHydrated(acc));
                    } else {
                        MainThread.post(() -> notifyFiltersAndDialogsChanged(acc));
                    }
                    PrivacyShieldHooks.deliverSyntheticBoolTrue(ctx.getDelegate());
                    ctx.cancelWithSyntheticId();
                    return;
                }

                if (matchesTl(req, ClassNames.TL_MESSAGES_UPDATE_DIALOG_FILTER)) {
                    if (TelePremium.isRealServerPremium(ctx.account)) return;
                    handleOutgoingUpdateDialogFilter(ctx.account, req);
                    return;
                }

                if (matchesTl(req, ClassNames.TL_MESSAGES_GET_DIALOG_FILTERS)) {
                    if (TelePremium.isRealServerPremium(ctx.account)) return;
                    Object origDelegate = ctx.getDelegate();
                    if (origDelegate != null) {
                        Object wrapped = wrapDialogFiltersDelegate(origDelegate, ctx.account);
                        if (wrapped != null) {
                            ctx.setDelegate(wrapped);
                        }
                    }
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    private static void handleOutgoingUpdateDialogFilter(int account, Object req) {
        int id = MappedReflect.getInt(req, "TLRPC$TL_messages_updateDialogFilter", "id", 0);
        if (!isColorEligibleFilterId(id)) return;

        Object tlFilter = MappedReflect.getObject(req, "TLRPC$TL_messages_updateDialogFilter", "filter");
        if (tlFilter == null) {
            removeFilterColor(account, id);
            return;
        }
        if (!isTaggedDialogFilter(tlFilter)) return;

        int flags = MappedReflect.getInt(tlFilter, "TLRPC$DialogFilter", "flags", 0);
        int color = MappedReflect.getInt(tlFilter, "TLRPC$DialogFilter", "color", COLOR_NONE);
        int chosen = extractOutgoingColor(flags, color);
        saveFilterColor(account, id, chosen);

        MappedReflect.setInt(tlFilter, "TLRPC$DialogFilter", "flags", stripColorFlag(flags));
        MappedReflect.setInt(tlFilter, "TLRPC$DialogFilter", "color", 0);
    }

    private static Object wrapDialogFiltersDelegate(Object origDelegate, int account) {
        Class<?> delegateIface = ClassLoad.getClass(ClassNames.REQUEST_DELEGATE, Utils.classLoader, false);
        if (delegateIface == null || !delegateIface.isInterface() || !delegateIface.isInstance(origDelegate)) {
            return null;
        }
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
                        boolean spoofSafeScope = TelePremium.isLocalPremiumEnabled()
                                && !TelePremium.isRealServerPremium(account);
                        if (response != null
                                && spoofSafeScope
                                && matchesTl(response, ClassNames.TL_MESSAGES_DIALOG_FILTERS)) {
                            applyLocalStateToDialogFiltersResponse(account, response);
                        }
                        if (spoofSafeScope && TelePremium.isSafeMode()) {
                            TelePremium.enterLocalPremiumScope();
                            try {
                                return method.invoke(origDelegate, args);
                            } finally {
                                TelePremium.exitLocalPremiumScope();
                            }
                        }
                    }
                    return method.invoke(origDelegate, args);
                });
    }

    private static void applyLocalStateToDialogFiltersResponse(int account, Object response) {
        if (loadTagsEnabled(account)) {
            MappedReflect.setBoolean(response, "TLRPC$TL_messages_dialogFilters", "tags_enabled", true);
            int flags = MappedReflect.getInt(response, "TLRPC$TL_messages_dialogFilters", "flags", 0);
            MappedReflect.setInt(
                    response, "TLRPC$TL_messages_dialogFilters", "flags",
                    flags | FLAG_DIALOG_FILTERS_TAGS_ENABLED);
        }

        Object filtersObj = MappedReflect.getObject(response, "TLRPC$TL_messages_dialogFilters", "filters");
        if (!(filtersObj instanceof List<?>)) return;

        Map<Integer, Integer> localColors = loadColorMap(account);
        for (Object item : (List<?>) filtersObj) {
            applyLocalColorToTlFilter(item, localColors);
        }
    }

    private static void hookProcessUpdateArray() {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        if (mcCls == null) return;
        String mapped = Obfuscate.getMethodName("MessagesController", "processUpdateArray");
        Method target = mapped != null
                ? ReflectHelper.findMethodExactIfExists(
                        mcCls, mapped, ArrayList.class, ArrayList.class, ArrayList.class, boolean.class, int.class)
                : null;
        if (target == null && !"processUpdateArray".equals(mapped)) {
            target = ReflectHelper.findMethodExactIfExists(
                    mcCls, "processUpdateArray",
                    ArrayList.class, ArrayList.class, ArrayList.class, boolean.class, int.class);
        }
        if (target == null) return;

        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                try {
                    if (!TelePremium.isLocalPremiumEnabled()
                            || param.args == null || param.args.length < 1
                            || !(param.args[0] instanceof List<?>)) {
                        return;
                    }
                    int account = param.thisObject != null
                            ? MappedReflect.getInt(
                                    param.thisObject, "BaseController", "currentAccount",
                                    UserConfig.getSelectedAccount())
                            : UserConfig.getSelectedAccount();
                    if (TelePremium.isRealServerPremium(account)) return;

                    Map<Integer, Integer> localColors = null;
                    for (Object upd : (List<?>) param.args[0]) {
                        if (!matchesTl(upd, ClassNames.TL_UPDATE_DIALOG_FILTER)) continue;
                        Object tlFilter = MappedReflect.getObject(upd, "TLRPC$TL_updateDialogFilter", "filter");
                        if (tlFilter == null || !isTaggedDialogFilter(tlFilter)) continue;
                        if (localColors == null) {
                            localColors = loadColorMap(account);
                        }
                        applyLocalColorToTlFilter(tlFilter, localColors);
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static void applyLocalColorToTlFilter(Object tlFilter, Map<Integer, Integer> localColors) {
        if (tlFilter == null || !isTaggedDialogFilter(tlFilter)) return;
        int id = MappedReflect.getInt(tlFilter, "TLRPC$DialogFilter", "id", 0);
        if (!isColorEligibleFilterId(id)) return;

        int flags = MappedReflect.getInt(tlFilter, "TLRPC$DialogFilter", "flags", 0);
        int remoteColor = MappedReflect.getInt(tlFilter, "TLRPC$DialogFilter", "color", COLOR_NONE);
        boolean hasRemoteColor = (flags & FLAG_DIALOG_FILTER_COLOR) != 0 && remoteColor >= 0;

        int effectiveColor = resolveEffectiveColor(id, hasRemoteColor, remoteColor, localColors);
        MappedReflect.setInt(tlFilter, "TLRPC$DialogFilter", "flags", applyColorFlag(flags, effectiveColor));
        MappedReflect.setInt(tlFilter, "TLRPC$DialogFilter", "color", effectiveColor);
    }

    private static boolean isTaggedDialogFilter(Object obj) {
        return matchesTl(obj, ClassNames.TL_DIALOG_FILTER)
                || matchesTl(obj, ClassNames.TL_DIALOG_FILTER_CHATLIST);
    }

    static boolean matchesTl(Object obj, String className) {
        if (obj == null || className == null) return false;
        Class<?> mapped = ClassLoad.getClass(className, Utils.classLoader, false);
        if (mapped == null || !mapped.isInstance(obj)) return false;
        String discriminator = Obfuscate.getTlDiscriminator(className);
        return discriminator == null || ClassLoad.matchesTlDiscriminator(obj, mapped, discriminator);
    }

    private static boolean loadTagsEnabled(int account) {
        if (!ConfigPreferences.isInitialized()) return false;
        return ConfigPreferences.getBoolean(PREF_TAGS_ENABLED_PREFIX + account);
    }

    private static void saveTagsEnabled(int account, boolean enabled) {
        if (!ConfigPreferences.isInitialized()) return;
        ConfigPreferences.putBoolean(PREF_TAGS_ENABLED_PREFIX + account, enabled);
    }

    private static Map<Integer, Integer> loadColorMap(int account) {
        if (!ConfigPreferences.isInitialized()) return new TreeMap<>();
        return parseColorMap(ConfigPreferences.getString(PREF_TAG_COLORS_PREFIX + account));
    }

    private static void saveFilterColor(int account, int filterId, int color) {
        if (!ConfigPreferences.isInitialized() || filterId <= 0) return;
        Map<Integer, Integer> map = loadColorMap(account);
        map.put(filterId, normalizeColorValue(color));
        ConfigPreferences.putString(PREF_TAG_COLORS_PREFIX + account, serializeColorMap(map));
    }

    private static void removeFilterColor(int account, int filterId) {
        if (!ConfigPreferences.isInitialized() || filterId <= 0) return;
        Map<Integer, Integer> map = loadColorMap(account);
        if (map.remove(filterId) != null) {
            ConfigPreferences.putString(PREF_TAG_COLORS_PREFIX + account, serializeColorMap(map));
        }
    }

    static boolean isColorEligibleFilterId(int filterId) {
        return filterId > 0 && !AutoCategoryFolders.isReservedAutoCategoryId(filterId);
    }

    static int computeHydratedInMemoryColor(
            int filterId,
            int currentColor,
            Map<Integer, Integer> localColors) {
        if (localColors != null && localColors.containsKey(filterId)) {
            Integer saved = localColors.get(filterId);
            if (saved != null) {
                return normalizeColorValue(saved);
            }
        }
        if (currentColor >= 0) {
            return currentColor;
        }
        return defaultColorForFilterId(filterId);
    }

    static int defaultColorForFilterId(int filterId) {
        return Math.floorMod(filterId, DEFAULT_TAG_COLOR_COUNT);
    }

    static int normalizeColorValue(int color) {
        return color < 0 ? COLOR_NONE : color;
    }

    static int extractOutgoingColor(int flags, int color) {
        if ((flags & FLAG_DIALOG_FILTER_COLOR) != 0 && color >= 0) {
            return color;
        }
        return COLOR_NONE;
    }

    static int stripColorFlag(int flags) {
        return flags & ~FLAG_DIALOG_FILTER_COLOR;
    }

    static int applyColorFlag(int flags, int effectiveColor) {
        if (effectiveColor >= 0) {
            return flags | FLAG_DIALOG_FILTER_COLOR;
        }
        return flags & ~FLAG_DIALOG_FILTER_COLOR;
    }

    static int resolveEffectiveColor(
            int filterId,
            boolean hasRemoteColor,
            int remoteColor,
            Map<Integer, Integer> localColors) {
        if (localColors != null && localColors.containsKey(filterId)) {
            Integer saved = localColors.get(filterId);
            if (saved != null) {
                return normalizeColorValue(saved);
            }
        }
        if (hasRemoteColor && remoteColor >= 0) {
            return remoteColor;
        }
        return defaultColorForFilterId(filterId);
    }

    static Map<Integer, Integer> parseColorMap(String encoded) {
        Map<Integer, Integer> result = new TreeMap<>();
        if (encoded == null || encoded.isEmpty()) return result;
        String[] entries = encoded.split(",");
        for (String entry : entries) {
            if (entry == null || entry.isEmpty()) continue;
            int sep = entry.indexOf(':');
            if (sep <= 0 || sep >= entry.length() - 1) continue;
            try {
                int id = Integer.parseInt(entry.substring(0, sep).trim());
                int color = Integer.parseInt(entry.substring(sep + 1).trim());
                if (id > 0 && color >= COLOR_NONE) {
                    result.put(id, normalizeColorValue(color));
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return result;
    }

    static String serializeColorMap(Map<Integer, Integer> colors) {
        if (colors == null || colors.isEmpty()) return "";
        Map<Integer, Integer> sorted = new TreeMap<>();
        for (Map.Entry<Integer, Integer> e : colors.entrySet()) {
            Integer id = e.getKey();
            Integer color = e.getValue();
            if (id != null && id > 0 && color != null) {
                sorted.put(id, normalizeColorValue(color));
            }
        }
        if (sorted.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Integer, Integer> e : sorted.entrySet()) {
            if (sb.length() > 0) sb.append(',');
            sb.append(e.getKey()).append(':').append(e.getValue());
        }
        return sb.toString();
    }
}
