package com.magiii.televipnext.features.chats;

import android.app.Activity;
import android.graphics.Typeface;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldHooks;
import com.magiii.televipnext.features.ui.chatlist.ChatListConfig;
import com.magiii.televipnext.features.ui.chatlist.ChatListHooks;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.DispatchQueue;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.NotificationCenter;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.ConnectionsManager;
import com.magiii.televipnext.telegram.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.pipelines.OutgoingRpcPipeline;
import com.magiii.televipnext.xposed.pipelines.UpdateArrayPipeline;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Virtual local Auto-Category folder tabs ({@code Private}, {@code Groups}, {@code Channels},
 * {@code Bots}, {@code Unread}) backed by reserved non-colliding IDs {@code 9001..9005}.
 *
 * <p>Operates independently of {@link LocalUnlimitedFolders} while sharing outgoing RPC and
 * incoming update protection so synthetic auto-category tabs never touch Telegram servers or
 * consume cloud folder slots, populate real chats + unread badges even with 0 cloud folders,
 * and tear down cleanly without restart when toggled off.
 */
public final class AutoCategoryFolders {

    public static final int AUTO_CAT_PRIVATE_ID = 9001;
    public static final int AUTO_CAT_GROUPS_ID = 9002;
    public static final int AUTO_CAT_CHANNELS_ID = 9003;
    public static final int AUTO_CAT_BOTS_ID = 9004;
    public static final int AUTO_CAT_UNREAD_ID = 9005;
    public static final int AUTO_CAT_OWNER_ID = 9006;
    public static final int AUTO_CAT_ADMIN_ID = 9007;
    public static final int AUTO_CAT_SECRET_ID = 9008;
    public static final int AUTO_CAT_MENTIONED_ID = 9009;

    // MessagesController$DialogFilter bit flags
    public static final int FLAG_CONTACTS = 1;
    public static final int FLAG_NON_CONTACTS = 2;
    public static final int FLAG_GROUPS = 4;
    public static final int FLAG_CHANNELS = 8;
    public static final int FLAG_BOTS = 16;
    public static final int FLAG_ALL_CHATS =
            FLAG_CONTACTS | FLAG_NON_CONTACTS | FLAG_GROUPS | FLAG_CHANNELS | FLAG_BOTS; // 31
    public static final int FLAG_EXCLUDE_MUTED = 32;
    public static final int FLAG_EXCLUDE_READ = 64;
    public static final int FLAG_EXCLUDE_ARCHIVED = 128;
    public static final int FLAG_ONLY_ARCHIVED = 256;
    public static final int FLAG_CHATLIST = 512;

    public static final int MASK_PRIVATE = FLAG_CONTACTS | FLAG_NON_CONTACTS | FLAG_EXCLUDE_ARCHIVED; // 131
    public static final int MASK_GROUPS = FLAG_GROUPS | FLAG_EXCLUDE_ARCHIVED;                        // 132
    public static final int MASK_CHANNELS = FLAG_CHANNELS | FLAG_EXCLUDE_ARCHIVED;                    // 136
    public static final int MASK_BOTS = FLAG_BOTS | FLAG_EXCLUDE_ARCHIVED;                            // 144
    public static final int MASK_UNREAD = FLAG_ALL_CHATS | FLAG_EXCLUDE_READ | FLAG_EXCLUDE_ARCHIVED; // 223

    // TLRPC$TL_dialogFilter wire bit flags
    static final int TL_FLAG_CONTACTS = 1;
    static final int TL_FLAG_NON_CONTACTS = 1 << 1;
    static final int TL_FLAG_GROUPS = 1 << 2;
    static final int TL_FLAG_BROADCASTS = 1 << 3;
    static final int TL_FLAG_BOTS = 1 << 4;
    static final int TL_FLAG_EXCLUDE_MUTED = 1 << 11;
    static final int TL_FLAG_EXCLUDE_READ = 1 << 12;
    static final int TL_FLAG_EXCLUDE_ARCHIVED = 1 << 13;
    static final int TL_FLAG_EMOTICON = 1 << 25;
    static final int TL_FLAG_COLOR = 1 << 27;
    static final int TL_FLAG_TITLE_NOANIMATE = 1 << 28;

    public enum Category {
        PRIVATE(AUTO_CAT_PRIVATE_ID, MASK_PRIVATE, Keys.ChatListAutoCatPrivate, "Private",
                true, true, false, false, false, false, true),
        GROUPS(AUTO_CAT_GROUPS_ID, MASK_GROUPS, Keys.ChatListAutoCatGroups, "Groups",
                false, false, true, false, false, false, true),
        CHANNELS(AUTO_CAT_CHANNELS_ID, MASK_CHANNELS, Keys.ChatListAutoCatChannels, "Channels",
                false, false, false, true, false, false, true),
        BOTS(AUTO_CAT_BOTS_ID, MASK_BOTS, Keys.ChatListAutoCatBots, "Bots",
                false, false, false, false, true, false, true),
        UNREAD(AUTO_CAT_UNREAD_ID, MASK_UNREAD, Keys.ChatListAutoCatUnread, "Unread",
                true, true, true, true, true, true, true, false),
        OWNER(AUTO_CAT_OWNER_ID, 0, Keys.ChatListAutoCatOwner, "Owner",
                false, false, false, false, false, false, true, true),
        ADMIN(AUTO_CAT_ADMIN_ID, 0, Keys.ChatListAutoCatAdmin, "Admin",
                false, false, false, false, false, false, true, true),
        SECRET(AUTO_CAT_SECRET_ID, 0, Keys.ChatListAutoCatSecret, "Secret",
                false, false, false, false, false, false, true, true),
        MENTIONED(AUTO_CAT_MENTIONED_ID, 0, Keys.ChatListAutoCatMentioned, "Mentioned",
                false, false, false, false, false, false, true, true);

        public final int id;
        public final int mcFlags;
        public final String titleKey;
        public final String fallbackTitle;
        public final boolean contacts;
        public final boolean nonContacts;
        public final boolean groups;
        public final boolean broadcasts;
        public final boolean bots;
        public final boolean excludeRead;
        public final boolean excludeArchived;
        public final boolean customPredicate;

        Category(
                int id,
                int mcFlags,
                String titleKey,
                String fallbackTitle,
                boolean contacts,
                boolean nonContacts,
                boolean groups,
                boolean broadcasts,
                boolean bots,
                boolean excludeRead,
                boolean excludeArchived) {
            this(id, mcFlags, titleKey, fallbackTitle, contacts, nonContacts,
                    groups, broadcasts, bots, excludeRead, excludeArchived, false);
        }

        Category(
                int id,
                int mcFlags,
                String titleKey,
                String fallbackTitle,
                boolean contacts,
                boolean nonContacts,
                boolean groups,
                boolean broadcasts,
                boolean bots,
                boolean excludeRead,
                boolean excludeArchived,
                boolean customPredicate) {
            this.id = id;
            this.mcFlags = mcFlags;
            this.titleKey = titleKey;
            this.fallbackTitle = fallbackTitle;
            this.contacts = contacts;
            this.nonContacts = nonContacts;
            this.groups = groups;
            this.broadcasts = broadcasts;
            this.bots = bots;
            this.excludeRead = excludeRead;
            this.excludeArchived = excludeArchived;
            this.customPredicate = customPredicate;
        }

        public int tlFlagsMask() {
            int f = 0;
            if (contacts) f |= TL_FLAG_CONTACTS;
            if (nonContacts) f |= TL_FLAG_NON_CONTACTS;
            if (groups) f |= TL_FLAG_GROUPS;
            if (broadcasts) f |= TL_FLAG_BROADCASTS;
            if (bots) f |= TL_FLAG_BOTS;
            if (excludeRead) f |= TL_FLAG_EXCLUDE_READ;
            if (excludeArchived) f |= TL_FLAG_EXCLUDE_ARCHIVED;
            return f;
        }

        public boolean isSelected(ChatListConfig.State s) {
            if (s == null) return false;
            switch (this) {
                case PRIVATE: return s.catPrivate;
                case GROUPS: return s.catGroups;
                case CHANNELS: return s.catChannels;
                case BOTS: return s.catBots;
                case UNREAD: return s.catUnread;
                case OWNER: return s.catOwner;
                case ADMIN: return s.catAdmin;
                case SECRET: return s.catSecret;
                case MENTIONED: return s.catMentioned;
                default: return false;
            }
        }

        public String resolveTitle() {
            try {
                String t = Translator.get(titleKey);
                if (t != null && !t.trim().isEmpty() && !titleKey.equals(t)) {
                    return t;
                }
            } catch (Throwable ignored) {}
            return fallbackTitle;
        }
    }

    public static final class ReconciliationPlan {
        public final List<Integer> idsToRemove;
        public final List<Category> categoriesToEnsure;

        public ReconciliationPlan(List<Integer> idsToRemove, List<Category> categoriesToEnsure) {
            this.idsToRemove = Collections.unmodifiableList(idsToRemove);
            this.categoriesToEnsure = Collections.unmodifiableList(categoriesToEnsure);
        }

        public boolean hasChanges(Collection<Integer> existingFilterIds) {
            if (!idsToRemove.isEmpty()) return true;
            Set<Integer> existing = existingFilterIds != null
                    ? new HashSet<>(existingFilterIds)
                    : Collections.emptySet();
            for (Category c : categoriesToEnsure) {
                if (!existing.contains(c.id)) return true;
            }
            return false;
        }
    }

    private static final ThreadLocal<int[]> IN_FILTERS_SETUP_SCOPE =
            ThreadLocal.withInitial(() -> new int[]{0});
    private static final ThreadLocal<Boolean> IN_RECONCILE = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IN_CUSTOM_POPULATE = new ThreadLocal<>();
    private static volatile boolean hooksInstalled = false;

    private AutoCategoryFolders() {}

    public static boolean isReservedAutoCategoryId(int id) {
        return id >= AUTO_CAT_PRIVATE_ID && id <= AUTO_CAT_MENTIONED_ID;
    }

    /**
     * Pure-Java classifier for predicate-backed auto-category tabs ({@code Owner}, {@code Admin},
     * {@code Secret}, {@code Mentioned}) that native {@code DialogFilter} bitmasks cannot express.
     */
    public static boolean matchesCustomCategory(
            Category cat,
            long dialogId,
            boolean isChatCreator,
            boolean hasAdminRights,
            int unreadMentions,
            int unreadReactions) {
        if (cat == null) return false;
        switch (cat) {
            case OWNER:
                return dialogId < 0L && isChatCreator;
            case ADMIN:
                return dialogId < 0L && (isChatCreator || hasAdminRights);
            case SECRET:
                return (dialogId & 0x4000000000000000L) != 0L
                        && (dialogId & 0x8000000000000000L) == 0L;
            case MENTIONED:
                return unreadMentions > 0 || unreadReactions > 0;
            default:
                return false;
        }
    }

    public static Category categoryForId(int id) {
        for (Category c : Category.values()) {
            if (c.id == id) return c;
        }
        return null;
    }

    public static List<Category> enabledCategories(ChatListConfig.State state) {
        if (state == null || !state.enabled || !state.autoCategoryTabs) {
            return Collections.emptyList();
        }
        List<Category> out = new ArrayList<>(Category.values().length);
        for (Category c : Category.values()) {
            if (c.isSelected(state)) {
                out.add(c);
            }
        }
        return out;
    }

    public static List<Integer> stripReservedIdsFromOrder(List<Integer> order) {
        List<Integer> out = new ArrayList<>();
        if (order == null || order.isEmpty()) return out;
        for (Integer id : order) {
            if (id != null && !isReservedAutoCategoryId(id) && !out.contains(id)) {
                out.add(id);
            }
        }
        return out;
    }

    public static List<Integer> appendMissingEnabledIdsToOrder(
            List<Integer> serverOrder, ChatListConfig.State state) {
        List<Integer> out = new ArrayList<>();
        if (serverOrder != null) {
            for (Integer id : serverOrder) {
                if (id != null && !isReservedAutoCategoryId(id) && !out.contains(id)) {
                    out.add(id);
                }
            }
        }
        for (Category c : enabledCategories(state)) {
            if (!out.contains(c.id)) {
                out.add(c.id);
            }
        }
        return out;
    }

    public static ReconciliationPlan planReconciliation(
            Collection<Integer> existingFilterIds, ChatListConfig.State state) {
        List<Category> desired = enabledCategories(state);
        Set<Integer> desiredIds = new HashSet<>(desired.size());
        for (Category c : desired) {
            desiredIds.add(c.id);
        }
        List<Integer> toRemove = new ArrayList<>();
        if (existingFilterIds != null) {
            for (Integer id : existingFilterIds) {
                if (id != null && isReservedAutoCategoryId(id) && !desiredIds.contains(id)
                        && !toRemove.contains(id)) {
                    toRemove.add(id);
                }
            }
        }
        return new ReconciliationPlan(toRemove, desired);
    }

    public static List<Object> filterOutAutoCategoryFilters(
            List<?> filters, java.util.function.ToIntFunction<Object> idExtractor) {
        if (filters == null || filters.isEmpty() || idExtractor == null) return null;
        boolean foundAny = false;
        for (int i = 0, n = filters.size(); i < n; i++) {
            Object item = filters.get(i);
            if (item != null && isReservedAutoCategoryId(idExtractor.applyAsInt(item))) {
                foundAny = true;
                break;
            }
        }
        if (!foundAny) return null;
        ArrayList<Object> out = new ArrayList<>(filters.size());
        for (int i = 0, n = filters.size(); i < n; i++) {
            Object item = filters.get(i);
            if (item != null && !isReservedAutoCategoryId(idExtractor.applyAsInt(item))) {
                out.add(item);
            }
        }
        return out;
    }

    public static int countUnreadDialogs(Collection<?> dialogs, Predicate<Object> isUnread) {
        if (dialogs == null || dialogs.isEmpty() || isUnread == null) return 0;
        int count = 0;
        for (Object d : dialogs) {
            if (d != null && isUnread.test(d)) {
                count++;
            }
        }
        return count;
    }

    public static boolean isShouldBootstrap() {
        return ChatListConfig.isAutoCategoryTabsActive() || LocalUnlimitedFolders.isEnabled();
    }

    public static synchronized void init() {
        if (hooksInstalled) return;
        hooksInstalled = true;
        try {
            registerRpcInterceptor();
            registerUpdateArrayInterceptor();
            hookFiltersSetupGuard();
            hookUpdateFilterDialogsForCustomCategories();
        } catch (Throwable t) {
            hooksInstalled = false;
            Logger.e(t);
        }
    }

    private static void registerRpcInterceptor() {
        OutgoingRpcPipeline.register(
                "auto_category_folders",
                OutgoingRpcPipeline.PRIORITY_AUTO_CATEGORY_FOLDERS,
                ctx -> {
                    try {
                        if (ctx == null || ctx.request == null) return;
                        Object req = ctx.request;

                        if (matchesTl(req, ClassNames.TL_MESSAGES_UPDATE_DIALOG_FILTER)) {
                            int id = MappedReflect.getInt(req, "TLRPC$TL_messages_updateDialogFilter", "id", 0);
                            if (!isReservedAutoCategoryId(id)) return;
                            Object tlFilter = MappedReflect.getObject(
                                    req, "TLRPC$TL_messages_updateDialogFilter", "filter");
                            if (tlFilter == null) {
                                ChatListConfig.disableAutoCategoryById(id);
                                final int account = ctx.account;
                                MainThread.post(() -> {
                                    reconcileAccount(account, true);
                                    ChatListHooks.refreshFolderTabsOnActiveDialogs();
                                });
                            }
                            PrivacyShieldHooks.deliverSyntheticBoolTrue(ctx.getDelegate());
                            ctx.cancelWithSyntheticId();
                            return;
                        }

                        if (matchesTl(req, ClassNames.TL_MESSAGES_UPDATE_DIALOG_FILTERS_ORDER)) {
                            Object orderObj = MappedReflect.getObject(
                                    req, "TLRPC$TL_messages_updateDialogFiltersOrder", "order");
                            if (!(orderObj instanceof List<?>)) return;
                            @SuppressWarnings("unchecked")
                            List<Integer> orderList = (List<Integer>) orderObj;
                            boolean hasReserved = false;
                            for (Integer id : orderList) {
                                if (id != null && isReservedAutoCategoryId(id)) {
                                    hasReserved = true;
                                    break;
                                }
                            }
                            if (!hasReserved) return;
                            List<Integer> cleaned = stripReservedIdsFromOrder(orderList);
                            if (cleaned.isEmpty()) {
                                PrivacyShieldHooks.deliverSyntheticBoolTrue(ctx.getDelegate());
                                ctx.cancelWithSyntheticId();
                                return;
                            }
                            orderList.clear();
                            orderList.addAll(cleaned);
                            return;
                        }

                        if (matchesTl(req, ClassNames.TL_MESSAGES_GET_DIALOG_FILTERS)) {
                            Object origDelegate = ctx.getDelegate();
                            if (origDelegate != null) {
                                Object wrapped = wrapGetDialogFiltersDelegate(origDelegate);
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

    private static void registerUpdateArrayInterceptor() {
        UpdateArrayPipeline.registerBefore(
                "auto_category_folders",
                UpdateArrayPipeline.PRIORITY_AUTO_CATEGORY_FOLDERS,
                ctx -> {
                    try {
                        ChatListConfig.State cfg = ChatListConfig.load();
                        if (!cfg.isAutoCategoryTabsActive()) return;
                        List<?> updates = ctx.getUpdatesAsList();
                        if (updates == null || updates.isEmpty()) return;
                        for (Object upd : updates) {
                            if (!matchesTl(upd, ClassNames.TL_UPDATE_DIALOG_FILTER_ORDER)) continue;
                            Object orderObj = MappedReflect.getObject(
                                    upd, "TLRPC$TL_updateDialogFilterOrder", "order");
                            if (!(orderObj instanceof List<?>)) continue;
                            @SuppressWarnings("unchecked")
                            List<Integer> orderList = (List<Integer>) orderObj;
                            List<Integer> merged = appendMissingEnabledIdsToOrder(orderList, cfg);
                            orderList.clear();
                            orderList.addAll(merged);
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                });
    }

    private static void hookFiltersSetupGuard() {
        Class<?> fsaCls = ClassLoad.getClass(ClassNames.FILTERS_SETUP_ACTIVITY, Utils.classLoader, false);
        if (fsaCls != null) {
            String updName = Obfuscate.getMethodName("FiltersSetupActivity", "updateRows");
            Method updM = ReflectHelper.findMethodExactIfExists(fsaCls, updName, boolean.class);
            if (updM == null && !"updateRows".equals(updName)) {
                updM = ReflectHelper.findMethodExactIfExists(fsaCls, "updateRows", boolean.class);
            }
            if (updM != null) {
                HMethod.hookMethod(updM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        IN_FILTERS_SETUP_SCOPE.get()[0]++;
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        int[] depth = IN_FILTERS_SETUP_SCOPE.get();
                        if (depth[0] > 0) depth[0]--;
                    }
                });
            }
        }

        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        if (mcCls != null) {
            String getFName = Obfuscate.getMethodName("MessagesController", "getDialogFilters");
            Method getFM = ReflectHelper.findMethodExactIfExists(mcCls, getFName);
            if (getFM == null && !"getDialogFilters".equals(getFName)) {
                getFM = ReflectHelper.findMethodExactIfExists(mcCls, "getDialogFilters");
            }
            if (getFM != null && getFM.getReturnType() == ArrayList.class) {
                HMethod.hookMethod(getFM, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (IN_FILTERS_SETUP_SCOPE.get()[0] <= 0) return;
                        Object res = param.getResult();
                        if (!(res instanceof List<?>)) return;
                        List<Object> filtered = filterOutAutoCategoryFilters(
                                (List<?>) res, AutoCategoryFolders::extractDialogFilterId);
                        if (filtered != null) {
                            param.setResult(filtered);
                        }
                    }
                });
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Object wrapGetDialogFiltersDelegate(Object origDelegate) {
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
                        try {
                            Object response = args[0];
                            if (response != null && matchesTl(response, ClassNames.TL_MESSAGES_DIALOG_FILTERS)) {
                                Object filtersObj = MappedReflect.getObject(
                                        response, "TLRPC$TL_messages_dialogFilters", "filters");
                                if (filtersObj instanceof List<?>) {
                                    reconcileTlFiltersResponse((List<Object>) filtersObj, ChatListConfig.load());
                                }
                            }
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                    }
                    return method.invoke(origDelegate, args);
                });
    }

    private static void reconcileTlFiltersResponse(List<Object> filters, ChatListConfig.State cfg) {
        if (filters == null) return;
        for (int i = filters.size() - 1; i >= 0; i--) {
            Object item = filters.get(i);
            int fid = extractTlFilterId(item);
            if (isReservedAutoCategoryId(fid)) {
                filters.remove(i);
            }
        }
        List<Category> enabled = enabledCategories(cfg);
        if (enabled.isEmpty()) return;

        boolean hasDefault = false;
        for (Object item : filters) {
            if (matchesTl(item, ClassNames.TL_DIALOG_FILTER_DEFAULT)) {
                hasDefault = true;
                break;
            }
        }
        if (!hasDefault) {
            Object defTl = ClassLoad.newTlInstance(ClassNames.TL_DIALOG_FILTER_DEFAULT);
            if (defTl != null) {
                filters.add(0, defTl);
            }
        }
        for (Category cat : enabled) {
            Object synthetic = buildSyntheticTlDialogFilter(cat);
            if (synthetic != null) {
                filters.add(synthetic);
            }
        }
    }

    private static Object buildSyntheticTlDialogFilter(Category cat) {
        Object tlFilter = ClassLoad.newTlInstance(ClassNames.TL_DIALOG_FILTER);
        if (tlFilter == null) return null;
        try {
            MappedReflect.setInt(tlFilter, "TLRPC$DialogFilter", "id", cat.id);
            MappedReflect.setInt(tlFilter, "TLRPC$DialogFilter", "flags", cat.tlFlagsMask());
            MappedReflect.setInt(tlFilter, "TLRPC$DialogFilter", "color", -1);
            MappedReflect.setBoolean(tlFilter, "TLRPC$DialogFilter", "contacts", cat.contacts);
            MappedReflect.setBoolean(tlFilter, "TLRPC$DialogFilter", "non_contacts", cat.nonContacts);
            MappedReflect.setBoolean(tlFilter, "TLRPC$DialogFilter", "groups", cat.groups);
            MappedReflect.setBoolean(tlFilter, "TLRPC$DialogFilter", "broadcasts", cat.broadcasts);
            MappedReflect.setBoolean(tlFilter, "TLRPC$DialogFilter", "bots", cat.bots);
            MappedReflect.setBoolean(tlFilter, "TLRPC$DialogFilter", "exclude_muted", false);
            MappedReflect.setBoolean(tlFilter, "TLRPC$DialogFilter", "exclude_read", cat.excludeRead);
            MappedReflect.setBoolean(tlFilter, "TLRPC$DialogFilter", "exclude_archived", cat.excludeArchived);

            Object twe = ClassLoad.newTlInstance(ClassNames.TL_TEXT_WITH_ENTITIES);
            if (twe != null) {
                MappedReflect.setObject(twe, "TL_textWithEntities", "text", cat.resolveTitle());
                MappedReflect.setObject(twe, "TL_textWithEntities", "entities", new ArrayList<>());
                MappedReflect.setObject(tlFilter, "TLRPC$DialogFilter", "title", twe);
            }
            ensureFilterPeerListsInitialized(tlFilter);
            return tlFilter;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static void ensureFilterPeerListsInitialized(Object tlFilter) {
        String[] fields = {"pinned_peers", "include_peers", "exclude_peers"};
        for (String f : fields) {
            Object existing = MappedReflect.getObject(tlFilter, "TLRPC$DialogFilter", f);
            if (existing == null) {
                MappedReflect.setObject(tlFilter, "TLRPC$DialogFilter", f, new ArrayList<>());
            }
        }
    }

    /**
     * Immediately reconciles auto-category virtual tabs across all allocated accounts on the main
     * thread, then triggers a live tab-bar refresh.
     */
    public static void syncAllAccountsNow() {
        if (ChatListConfig.isAutoCategoryTabsActive() || ChatListConfig.isEnabled()) {
            init();
        }
        Runnable task = () -> {
            Set<Integer> accounts = new LinkedHashSet<>();
            int selected = UserConfig.getSelectedAccount();
            if (selected >= 0) accounts.add(selected);
            int max = UserConfig.getMaxAccountCount();
            for (int a = 0; a < max; a++) {
                if (UserConfig.isAccountSlotAllocated(a)) {
                    accounts.add(a);
                }
            }
            for (int acc : accounts) {
                reconcileAccount(acc, true);
            }
            ChatListHooks.refreshFolderTabsOnActiveDialogs();
        };
        if (MainThread.isMainThread()) {
            task.run();
        } else {
            MainThread.post(task);
        }
    }

    /**
     * Fast-path reconciliation invoked before {@code DialogsActivity#updateTabsMetadata} builds tabs
     * so cold-start, offline, 0-cloud-folder, and toggle-off states always converge cleanly.
     */
    public static void reconcileAccountIfNeeded(int account) {
        if (account < 0) return;
        if (Boolean.TRUE.equals(IN_RECONCILE.get())) return;
        try {
            MessagesController mcWrap = MessagesController.getInstance(account);
            Object mc = mcWrap != null ? mcWrap.getMessagesControllerObject() : null;
            if (mc == null) return;
            List<Object> dialogFilters = getMcDialogFiltersList(mc);
            if (dialogFilters == null) return;

            ChatListConfig.State cfg = ChatListConfig.load();
            List<Integer> existingIds = new ArrayList<>(dialogFilters.size());
            boolean needsUpdate = false;
            for (Object df : dialogFilters) {
                int id = extractDialogFilterId(df);
                if (id >= 0) existingIds.add(id);
                if (isReservedAutoCategoryId(id)) {
                    Category cat = categoryForId(id);
                    if (cat != null) {
                        String curName = MappedReflect.getString(df, "DialogFilter", "name");
                        int curFlags = MappedReflect.getInt(df, "DialogFilter", "flags", 0);
                        if (!cat.resolveTitle().equals(curName) || curFlags != cat.mcFlags) {
                            needsUpdate = true;
                        }
                    }
                }
            }
            ReconciliationPlan plan = planReconciliation(existingIds, cfg);
            if (needsUpdate || plan.hasChanges(existingIds)) {
                reconcileAccount(account, false);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /**
     * Idempotently reconciles {@code MessagesController.dialogFilters} / {@code dialogFiltersById}
     * (and purges disabled virtual IDs from {@code MessagesStorage}) for {@code account}.
     */
    public static boolean reconcileAccount(int account, boolean postFiltersUpdated) {
        if (account < 0) return false;
        if (Boolean.TRUE.equals(IN_RECONCILE.get())) return false;
        IN_RECONCILE.set(Boolean.TRUE);
        try {
            MessagesController mcWrap = MessagesController.getInstance(account);
            Object mc = mcWrap != null ? mcWrap.getMessagesControllerObject() : null;
            if (mc == null) return false;

            List<Object> dialogFilters = getMcDialogFiltersList(mc);
            SparseArray<Object> byId = getMcDialogFiltersById(mc);
            if (dialogFilters == null || byId == null) return false;

            ChatListConfig.State cfg = ChatListConfig.load();
            List<Integer> existingIds = new ArrayList<>(dialogFilters.size());
            for (Object df : dialogFilters) {
                int id = extractDialogFilterId(df);
                if (id >= 0) existingIds.add(id);
            }
            ReconciliationPlan plan = planReconciliation(existingIds, cfg);
            boolean changed = false;

            // 1. Teardown disabled / stale 9001..9005 entries from MessagesController & MessagesStorage
            if (!plan.idsToRemove.isEmpty()) {
                Set<Integer> removeSet = new HashSet<>(plan.idsToRemove);
                List<Object> toDrop = new ArrayList<>();
                for (Object df : dialogFilters) {
                    if (df != null && removeSet.contains(extractDialogFilterId(df))) {
                        toDrop.add(df);
                    }
                }
                for (Object df : toDrop) {
                    removeFilterFromMc(mc, dialogFilters, byId, df);
                    deleteFilterFromStorage(mcWrap, df);
                    changed = true;
                }
                for (int rid : plan.idsToRemove) {
                    Object lingering = byId.get(rid);
                    if (lingering != null) {
                        byId.remove(rid);
                        deleteFilterFromStorage(mcWrap, lingering);
                        changed = true;
                    }
                }
            }

            // 2. Ensure enabled 9001..9005 entries exist, have current title & flags, and populated dialogs
            if (!plan.categoriesToEnsure.isEmpty()) {
                if (dialogFilters.isEmpty() || !containsDefaultFilter(dialogFilters)) {
                    Object defFilter = instantiateDialogFilter(0, "", Integer.MAX_VALUE, 0);
                    if (defFilter != null) {
                        MappedReflect.setInt(defFilter, "DialogFilter", "localId", 0);
                        dialogFilters.add(0, defFilter);
                        byId.put(0, defFilter);
                        changed = true;
                    }
                }

                for (Category cat : plan.categoriesToEnsure) {
                    String title = cat.resolveTitle();
                    Object df = byId.get(cat.id);
                    if (df == null) {
                        df = findFilterById(dialogFilters, cat.id);
                    }
                    if (df == null) {
                        df = instantiateDialogFilter(cat.id, title, cat.mcFlags, dialogFilters.size());
                        if (df == null) continue;
                        dialogFilters.add(df);
                        byId.put(cat.id, df);
                        changed = true;
                    } else {
                        String curName = MappedReflect.getString(df, "DialogFilter", "name");
                        int curFlags = MappedReflect.getInt(df, "DialogFilter", "flags", 0);
                        if (!title.equals(curName)) {
                            MappedReflect.setObject(df, "DialogFilter", "name", title);
                            changed = true;
                        }
                        if (curFlags != cat.mcFlags) {
                            MappedReflect.setInt(df, "DialogFilter", "flags", cat.mcFlags);
                            changed = true;
                        }
                        if (byId.get(cat.id) != df) {
                            byId.put(cat.id, df);
                        }
                    }
                    invokeUpdateFilterDialogs(mc, df);
                    syncUnreadCountFromDialogs(df);
                }
            }

            if (changed && postFiltersUpdated) {
                NotificationCenter.postDialogFiltersUpdated(account);
            }
            return changed;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        } finally {
            IN_RECONCILE.remove();
        }
    }

    /**
     * Computes live unread badge count for an auto-category tab when Telegram's SQLite counter
     * has not yet populated {@code DialogFilter.unreadCount}. Returns {@code -1} for non-virtual tabs.
     */
    public static int computeLiveUnreadCountForTab(Object dialogsActivity, int tabId) {
        if (dialogsActivity == null) return -1;
        try {
            int acc = MappedReflect.getInt(dialogsActivity, "BaseFragment", "currentAccount",
                    UserConfig.getSelectedAccount());
            MessagesController mcWrap = MessagesController.getInstance(acc);
            Object mc = mcWrap != null ? mcWrap.getMessagesControllerObject() : null;
            if (mc == null) return -1;
            List<Object> filters = getMcDialogFiltersList(mc);
            if (filters == null) return -1;
            for (Object df : filters) {
                if (df == null) continue;
                int fid = extractDialogFilterId(df);
                if (!isReservedAutoCategoryId(fid)) continue;
                int localId = MappedReflect.getInt(df, "DialogFilter", "localId", -1);
                if (localId == tabId || fid == tabId) {
                    return syncUnreadCountFromDialogs(df);
                }
            }
        } catch (Throwable ignored) {}
        return -1;
    }

    private static int syncUnreadCountFromDialogs(Object df) {
        if (df == null) return 0;
        Object dialogsObj = MappedReflect.getObject(df, "DialogFilter", "dialogs");
        if (!(dialogsObj instanceof Collection<?>)) return 0;
        int count = countUnreadDialogs((Collection<?>) dialogsObj, AutoCategoryFolders::isDialogUnread);
        MappedReflect.setInt(df, "DialogFilter", "unreadCount", count);
        return count;
    }

    public static boolean isDialogUnread(Object dialog) {
        if (dialog == null) return false;
        return MappedReflect.getInt(dialog, "TLRPC$Dialog", "unread_count", 0) > 0
                || MappedReflect.getBoolean(dialog, "TLRPC$Dialog", "unread_mark", false);
    }

    /**
     * Pure-Java membership toggle helper for {@code DialogFilter.alwaysShow} and {@code neverShow}.
     * Only populates {@code neverShow} when the folder has category include flags; refuses
     * removing the last peer from a peer-only folder to avoid {@code FILTER_INCLUDE_EMPTY}.
     */
    public static boolean applyFolderMembershipToggle(
            List<Long> alwaysShow, List<Long> neverShow, long dialogId, boolean include) {
        return applyFolderMembershipToggle(alwaysShow, neverShow, dialogId, include, FLAG_ALL_CHATS);
    }

    public static boolean applyFolderMembershipToggle(
            List<Long> alwaysShow, List<Long> neverShow, long dialogId, boolean include, int mcFlags) {
        if (alwaysShow == null || neverShow == null || dialogId == 0L) return false;
        boolean hasCategoryFlags = (mcFlags & FLAG_ALL_CHATS) != 0;
        boolean changed = false;
        if (include) {
            if (neverShow.remove(dialogId)) changed = true;
            if (!alwaysShow.contains(dialogId)) {
                alwaysShow.add(dialogId);
                changed = true;
            }
        } else {
            if (!hasCategoryFlags && alwaysShow.contains(dialogId) && alwaysShow.size() <= 1) {
                return false;
            }
            if (alwaysShow.remove(dialogId)) changed = true;
            if (hasCategoryFlags && !neverShow.contains(dialogId)) {
                neverShow.add(dialogId);
                changed = true;
            }
        }
        return changed;
    }

    @SuppressWarnings("unchecked")
    public static void showAddToFolderDialog(Object chatActivityObj, int account, long dialogId) {
        if (dialogId == 0L) return;
        Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        MessagesController mcWrap = MessagesController.getInstance(account);
        Object mc = mcWrap != null ? mcWrap.getMessagesControllerObject() : null;
        List<Object> filters = getMcDialogFiltersList(mc);
        List<Object> userFolders = new ArrayList<>();
        if (filters != null) {
            for (Object df : filters) {
                if (df == null) continue;
                int fid = extractDialogFilterId(df);
                if (fid <= 0 || isReservedAutoCategoryId(fid)) continue;
                int mcFlags = MappedReflect.getInt(df, "DialogFilter", "flags", 0);
                // Exclude shareable chatlist folders to avoid overwriting TL_dialogFilterChatlist
                if ((mcFlags & FLAG_CHATLIST) != 0) continue;
                userFolders.add(df);
            }
        }
        if (userFolders.isEmpty()) {
            Toast.makeText(activity, Translator.get(Keys.ChatAddToFolderNoFolders), Toast.LENGTH_SHORT).show();
            return;
        }

        final Set<Integer> initialChecked = new HashSet<>();
        final Set<Integer> selected = new HashSet<>();
        for (Object df : userFolders) {
            int fid = extractDialogFilterId(df);
            if (isDialogInFilter(df, dialogId)) {
                initialChecked.add(fid);
                selected.add(fid);
            }
        }

        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        Typeface mediumTf = AndroidHelpers.mediumTypeface();
        boolean rtl = Translator.isRtl();

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < userFolders.size(); i++) {
            Object df = userFolders.get(i);
            final int fid = extractDialogFilterId(df);
            String title = MappedReflect.getString(df, "DialogFilter", "name");
            if (title == null || title.trim().isEmpty()) title = "#" + fid;

            if (i > 0) {
                list.addView(UiSheetComponents.createDivider(activity, p));
            }
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(AndroidHelpers.dp(activity, 48));
            row.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 10),
                    AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 10));
            row.setBackground(UiDesign.createRowRipple(p.ripple));

            TextView labelTv = new TextView(activity);
            labelTv.setText(title);
            labelTv.setTextColor(p.textPrimary);
            labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            labelTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            labelTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

            TextView checkTv = new TextView(activity);
            boolean checkedNow = selected.contains(fid);
            checkTv.setText(checkedNow ? "✓" : "");
            checkTv.setTextColor(p.tokens.accentText);
            checkTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
            checkTv.setTypeface(mediumTf);

            LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            LinearLayout.LayoutParams chkLp = UiSheetComponents.wrapWrap();
            if (rtl) {
                chkLp.rightMargin = AndroidHelpers.dp(activity, 10);
                row.addView(checkTv, chkLp);
                row.addView(labelTv, lblLp);
            } else {
                lblLp.rightMargin = AndroidHelpers.dp(activity, 10);
                row.addView(labelTv, lblLp);
                row.addView(checkTv, chkLp);
            }
            row.setOnClickListener(v -> {
                if (selected.contains(fid)) {
                    selected.remove(fid);
                    checkTv.setText("");
                } else {
                    selected.add(fid);
                    checkTv.setText("✓");
                }
            });
            list.addView(row, UiSheetComponents.matchWrap());
        }

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(list, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.ChatAddToFolderTitle))
                .setScrollableView(scroll)
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .setPositiveButton(Translator.get(Keys.Done), () -> {
                    for (Object df : userFolders) {
                        int fid = extractDialogFilterId(df);
                        boolean wasIn = initialChecked.contains(fid);
                        boolean nowIn = selected.contains(fid);
                        if (wasIn == nowIn) continue;
                        sendDialogFilterMembershipUpdate(activity, mcWrap, mc, account, df, dialogId, nowIn);
                    }
                })
                .show();
    }

    @SuppressWarnings("unchecked")
    private static boolean isDialogInFilter(Object df, long dialogId) {
        if (df == null) return false;
        Object always = MappedReflect.getObject(df, "DialogFilter", "alwaysShow");
        if (always instanceof List<?> && ((List<?>) always).contains(dialogId)) {
            return true;
        }
        Object never = MappedReflect.getObject(df, "DialogFilter", "neverShow");
        if (never instanceof List<?> && ((List<?>) never).contains(dialogId)) {
            return false;
        }
        Object dialogsObj = MappedReflect.getObject(df, "DialogFilter", "dialogs");
        if (dialogsObj instanceof List<?>) {
            for (Object d : (List<?>) dialogsObj) {
                if (d == null) continue;
                long did = MappedReflect.getLong(d, "TLRPC$Dialog", "id", 0L);
                if (did == dialogId) return true;
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private static void sendDialogFilterMembershipUpdate(
            Activity activity,
            MessagesController mcWrap,
            Object mc,
            int account,
            Object df,
            long dialogId,
            boolean include) {
        try {
            Object req = ClassLoad.newTlInstance(ClassNames.TL_MESSAGES_UPDATE_DIALOG_FILTER);
            Object tlFilter = ClassLoad.newTlInstance(ClassNames.TL_DIALOG_FILTER);
            if (req == null || tlFilter == null) {
                Toast.makeText(activity, Translator.get(Keys.ChatAddToFolderFailed), Toast.LENGTH_SHORT).show();
                return;
            }

            int fid = extractDialogFilterId(df);
            int mcFlags = MappedReflect.getInt(df, "DialogFilter", "flags", 0);
            int color = MappedReflect.getInt(df, "DialogFilter", "color", -1);
            String name = MappedReflect.getString(df, "DialogFilter", "name");
            Object entitiesObj = MappedReflect.getObject(df, "DialogFilter", "entities");

            boolean contacts = (mcFlags & FLAG_CONTACTS) != 0;
            boolean nonContacts = (mcFlags & FLAG_NON_CONTACTS) != 0;
            boolean groups = (mcFlags & FLAG_GROUPS) != 0;
            boolean broadcasts = (mcFlags & FLAG_CHANNELS) != 0;
            boolean bots = (mcFlags & FLAG_BOTS) != 0;
            boolean excludeMuted = (mcFlags & FLAG_EXCLUDE_MUTED) != 0;
            boolean excludeRead = (mcFlags & FLAG_EXCLUDE_READ) != 0;
            boolean excludeArchived = (mcFlags & FLAG_EXCLUDE_ARCHIVED) != 0;
            boolean titleNoAnimate = MappedReflect.getBoolean(df, "DialogFilter", "title_noanimate", false);
            String emoticon = MappedReflect.getString(df, "DialogFilter", "emoticon");

            // Require pinnedDialogs handle so we never accidentally unpin existing chats on the server
            Object rawPinned = MappedReflect.getObject(df, "DialogFilter", "pinnedDialogs");
            if (rawPinned == null) {
                Toast.makeText(activity, Translator.get(Keys.ChatAddToFolderFailed), Toast.LENGTH_SHORT).show();
                return;
            }

            List<Long> nextAlways = new ArrayList<>();
            Object rawAlways = MappedReflect.getObject(df, "DialogFilter", "alwaysShow");
            if (rawAlways instanceof List<?>) {
                for (Object o : (List<?>) rawAlways) {
                    if (o instanceof Long) nextAlways.add((Long) o);
                }
            }
            List<Long> nextNever = new ArrayList<>();
            Object rawNever = MappedReflect.getObject(df, "DialogFilter", "neverShow");
            if (rawNever instanceof List<?>) {
                for (Object o : (List<?>) rawNever) {
                    if (o instanceof Long) nextNever.add((Long) o);
                }
            }
            if (!applyFolderMembershipToggle(nextAlways, nextNever, dialogId, include, mcFlags)) {
                Toast.makeText(activity, Translator.get(Keys.ChatAddToFolderFailed), Toast.LENGTH_SHORT).show();
                return;
            }

            int tlFlags = 0;
            if (contacts) tlFlags |= TL_FLAG_CONTACTS;
            if (nonContacts) tlFlags |= TL_FLAG_NON_CONTACTS;
            if (groups) tlFlags |= TL_FLAG_GROUPS;
            if (broadcasts) tlFlags |= TL_FLAG_BROADCASTS;
            if (bots) tlFlags |= TL_FLAG_BOTS;
            if (excludeMuted) tlFlags |= TL_FLAG_EXCLUDE_MUTED;
            if (excludeRead) tlFlags |= TL_FLAG_EXCLUDE_READ;
            if (excludeArchived) tlFlags |= TL_FLAG_EXCLUDE_ARCHIVED;
            if (emoticon != null && !emoticon.isEmpty()) tlFlags |= TL_FLAG_EMOTICON;
            if (color >= 0) tlFlags |= TL_FLAG_COLOR;
            if (titleNoAnimate) tlFlags |= TL_FLAG_TITLE_NOANIMATE;

            MappedReflect.setInt(tlFilter, "TLRPC$DialogFilter", "id", fid);
            MappedReflect.setInt(tlFilter, "TLRPC$DialogFilter", "flags", tlFlags);
            MappedReflect.setInt(tlFilter, "TLRPC$DialogFilter", "color", color);
            MappedReflect.setBoolean(tlFilter, "TLRPC$DialogFilter", "contacts", contacts);
            MappedReflect.setBoolean(tlFilter, "TLRPC$DialogFilter", "non_contacts", nonContacts);
            MappedReflect.setBoolean(tlFilter, "TLRPC$DialogFilter", "groups", groups);
            MappedReflect.setBoolean(tlFilter, "TLRPC$DialogFilter", "broadcasts", broadcasts);
            MappedReflect.setBoolean(tlFilter, "TLRPC$DialogFilter", "bots", bots);
            MappedReflect.setBoolean(tlFilter, "TLRPC$DialogFilter", "exclude_muted", excludeMuted);
            MappedReflect.setBoolean(tlFilter, "TLRPC$DialogFilter", "exclude_read", excludeRead);
            MappedReflect.setBoolean(tlFilter, "TLRPC$DialogFilter", "exclude_archived", excludeArchived);
            if (titleNoAnimate) {
                MappedReflect.setBoolean(tlFilter, "TLRPC$DialogFilter", "title_noanimate", true);
            }
            if (emoticon != null && !emoticon.isEmpty()) {
                MappedReflect.setObject(tlFilter, "TLRPC$DialogFilter", "emoticon", emoticon);
            }

            Object twe = ClassLoad.newTlInstance(ClassNames.TL_TEXT_WITH_ENTITIES);
            if (twe != null) {
                MappedReflect.setObject(twe, "TL_textWithEntities", "text", name != null ? name : "");
                MappedReflect.setObject(twe, "TL_textWithEntities", "entities",
                        entitiesObj instanceof List<?> ? new ArrayList<>((List<?>) entitiesObj) : new ArrayList<>());
                MappedReflect.setObject(tlFilter, "TLRPC$DialogFilter", "title", twe);
            }

            ArrayList<Object> includePeers = new ArrayList<>();
            for (Long id : nextAlways) {
                Object ip = mcWrap.getInputPeer(id);
                if (ip != null) includePeers.add(ip);
            }
            ArrayList<Object> excludePeers = new ArrayList<>();
            for (Long id : nextNever) {
                Object ip = mcWrap.getInputPeer(id);
                if (ip != null) excludePeers.add(ip);
            }
            ArrayList<Object> pinnedPeers = new ArrayList<>();
            try {
                Method sizeM = ReflectHelper.findMethodInHierarchy(rawPinned.getClass(), "size");
                Method keyAtM = ReflectHelper.findMethodInHierarchy(rawPinned.getClass(), "keyAt", int.class);
                Method valAtM = ReflectHelper.findMethodInHierarchy(rawPinned.getClass(), "valueAt", int.class);
                if (sizeM == null || keyAtM == null || valAtM == null) {
                    Toast.makeText(activity, Translator.get(Keys.ChatAddToFolderFailed), Toast.LENGTH_SHORT).show();
                    return;
                }
                int n = ((Number) sizeM.invoke(rawPinned)).intValue();
                List<long[]> ordered = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    long pid = ((Number) keyAtM.invoke(rawPinned, i)).longValue();
                    int pos = ((Number) valAtM.invoke(rawPinned, i)).intValue();
                    if (!include && pid == dialogId) continue;
                    ordered.add(new long[]{pid, pos});
                }
                ordered.sort((a, b) -> Long.compare(a[1], b[1]));
                for (long[] entry : ordered) {
                    Object ip = mcWrap.getInputPeer(entry[0]);
                    if (ip != null) pinnedPeers.add(ip);
                }
            } catch (Throwable t) {
                Logger.e(t);
                Toast.makeText(activity, Translator.get(Keys.ChatAddToFolderFailed), Toast.LENGTH_SHORT).show();
                return;
            }
            MappedReflect.setObject(tlFilter, "TLRPC$DialogFilter", "pinned_peers", pinnedPeers);
            MappedReflect.setObject(tlFilter, "TLRPC$DialogFilter", "include_peers", includePeers);
            MappedReflect.setObject(tlFilter, "TLRPC$DialogFilter", "exclude_peers", excludePeers);

            MappedReflect.setInt(req, "TLRPC$TL_messages_updateDialogFilter", "id", fid);
            MappedReflect.setInt(req, "TLRPC$TL_messages_updateDialogFilter", "flags", 1);
            MappedReflect.setObject(req, "TLRPC$TL_messages_updateDialogFilter", "filter", tlFilter);

            ConnectionsManager.getInstance(account).sendRequest(req, RequestDelegate.run((res, err) -> {
                MainThread.post(() -> {
                    if (err != null) {
                        Toast.makeText(activity, Translator.get(Keys.ChatAddToFolderFailed), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    try {
                        Object curAlways = MappedReflect.getObject(df, "DialogFilter", "alwaysShow");
                        Object curNever = MappedReflect.getObject(df, "DialogFilter", "neverShow");
                        if (curAlways instanceof List<?> && curNever instanceof List<?>) {
                            applyFolderMembershipToggle(
                                    (List<Long>) curAlways, (List<Long>) curNever, dialogId, include, mcFlags);
                        }
                        if (!include) {
                            removeDialogFromPinnedSparseArray(
                                    MappedReflect.getObject(df, "DialogFilter", "pinnedDialogs"), dialogId);
                        }
                        invokeUpdateFilterDialogs(mc, df);
                        saveFilterToStorage(mcWrap, df);
                        NotificationCenter.postDialogFiltersUpdated(account);
                        Toast.makeText(activity, Translator.get(Keys.ChatAddToFolderUpdated), Toast.LENGTH_SHORT).show();
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                });
            }));
        } catch (Throwable t) {
            Logger.e(t);
            Toast.makeText(activity, Translator.get(Keys.ChatAddToFolderFailed), Toast.LENGTH_SHORT).show();
        }
    }

    private static void removeDialogFromPinnedSparseArray(Object pinnedArr, long dialogId) {
        if (pinnedArr == null) return;
        try {
            Method delM = ReflectHelper.findMethodInHierarchy(pinnedArr.getClass(), "delete", long.class);
            if (delM != null) {
                delM.setAccessible(true);
                delM.invoke(pinnedArr, dialogId);
            }
        } catch (Throwable ignored) {}
    }

    private static void saveFilterToStorage(MessagesController mcWrap, Object df) {
        if (mcWrap == null || df == null) return;
        try {
            MessagesStorage msWrap = mcWrap.getMessagesStorage();
            Object ms = msWrap != null ? msWrap.getMessagesStorageObject() : null;
            if (ms == null) return;
            Class<?> msCls = ms.getClass();
            String saveIntName = Obfuscate.getMethodName("MessagesStorage", "saveDialogFilterInternal");
            Method saveIntM = findSaveDialogFilterInternal(msCls, saveIntName, df.getClass());
            if (saveIntM == null && !"saveDialogFilterInternal".equals(saveIntName)) {
                saveIntM = findSaveDialogFilterInternal(msCls, "saveDialogFilterInternal", df.getClass());
            }
            if (saveIntM != null && !Modifier.isStatic(saveIntM.getModifiers())) {
                DispatchQueue queue = msWrap.getStorageQueue();
                if (queue != null) {
                    final Method fSave = saveIntM;
                    final int paramCount = fSave.getParameterTypes().length;
                    fSave.setAccessible(true);
                    queue.postRunnable(() -> {
                        try {
                            if (paramCount == 3) {
                                fSave.invoke(ms, df, Boolean.FALSE, Boolean.TRUE);
                            } else if (paramCount == 2) {
                                fSave.invoke(ms, df, Boolean.FALSE);
                            }
                        } catch (Throwable ignored) {}
                    });
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Method findSaveDialogFilterInternal(Class<?> msCls, String name, Class<?> dfCls) {
        if (name == null || name.isEmpty()) return null;
        Method m = ReflectHelper.findMethodExactIfExists(
                msCls, name, dfCls, boolean.class, boolean.class);
        if (m != null) return m;
        // R8 strips the trailing constant boolean parameter on obfuscated builds (atStart remains param 2).
        return ReflectHelper.findMethodExactIfExists(msCls, name, dfCls, boolean.class);
    }

    private static Object instantiateDialogFilter(int id, String name, int flags, int order) {
        Class<?> dfCls = ClassLoad.getClass(ClassNames.DIALOG_FILTER, Utils.classLoader, false);
        if (dfCls == null) return null;
        try {
            Constructor<?> ctor = dfCls.getDeclaredConstructor();
            ctor.setAccessible(true);
            Object df = ctor.newInstance();
            MappedReflect.setInt(df, "DialogFilter", "id", id);
            MappedReflect.setObject(df, "DialogFilter", "name", name != null ? name : "");
            MappedReflect.setInt(df, "DialogFilter", "flags", flags);
            MappedReflect.setInt(df, "DialogFilter", "order", order);
            MappedReflect.setInt(df, "DialogFilter", "color", -1);
            return df;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static void hookUpdateFilterDialogsForCustomCategories() {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        Class<?> dfCls = ClassLoad.getClass(ClassNames.DIALOG_FILTER, Utils.classLoader, false);
        if (mcCls == null || dfCls == null) return;
        String mName = Obfuscate.getMethodName("MessagesController", "updateFilterDialogs");
        Method m = ReflectHelper.findMethodExactIfExists(mcCls, mName, dfCls);
        if (m == null && !"updateFilterDialogs".equals(mName)) {
            m = ReflectHelper.findMethodExactIfExists(mcCls, "updateFilterDialogs", dfCls);
        }
        if (m == null || Modifier.isStatic(m.getModifiers())) return;
        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (Boolean.TRUE.equals(IN_CUSTOM_POPULATE.get())) return;
                if (param.thisObject == null || param.args == null || param.args.length < 1 || param.args[0] == null) {
                    return;
                }
                Object df = param.args[0];
                int fid = extractDialogFilterId(df);
                Category cat = categoryForId(fid);
                if (cat == null || !cat.customPredicate) return;
                populateCustomCategoryFilter(param.thisObject, df, cat);
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static void populateCustomCategoryFilter(Object mc, Object df, Category cat) {
        if (mc == null || df == null || cat == null || !cat.customPredicate) return;
        if (Boolean.TRUE.equals(IN_CUSTOM_POPULATE.get())) return;
        IN_CUSTOM_POPULATE.set(Boolean.TRUE);
        try {
            Object dictObj = MappedReflect.getObject(mc, "MessagesController", "dialogs_dict");
            if (dictObj == null) return;
            Method sizeM = ReflectHelper.findMethodInHierarchy(dictObj.getClass(), "size");
            Method keyAtM = ReflectHelper.findMethodInHierarchy(dictObj.getClass(), "keyAt", int.class);
            Method valAtM = ReflectHelper.findMethodInHierarchy(dictObj.getClass(), "valueAt", int.class);
            if (sizeM == null || keyAtM == null || valAtM == null) return;
            int n = ((Number) sizeM.invoke(dictObj)).intValue();

            int account = MessagesStorage.resolveAccountFromController(mc);
            if (account < 0) account = UserConfig.getSelectedAccount();
            Method getChatM = resolveMcGetChatMethod(mc.getClass());
            ArrayList<Object> matched = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                long did = ((Number) keyAtM.invoke(dictObj, i)).longValue();
                Object dialog = valAtM.invoke(dictObj, i);
                if (dialog == null) continue;
                if (ClassLoad.isTlInstance(dialog, ClassNames.TLRPC_TL_DIALOG_FOLDER, "TL_dialogFolder")) {
                    continue;
                }
                if (MappedReflect.getInt(dialog, "TLRPC$Dialog", "folder_id", 0) != 0) {
                    continue;
                }
                if (HiddenChatsConfig.isHidden(account, did)) {
                    continue;
                }
                boolean creator = false;
                boolean hasAdmin = false;
                if (did < 0L && (cat == Category.OWNER || cat == Category.ADMIN) && getChatM != null) {
                    try {
                        Object chat = getChatM.invoke(mc, Long.valueOf(-did));
                        if (chat != null) {
                            creator = MappedReflect.getBoolean(chat, "TLRPC$Chat", "creator", false);
                            hasAdmin = MappedReflect.getObject(chat, "TLRPC$Chat", "admin_rights") != null;
                        }
                    } catch (Throwable ignored) {}
                }
                int mentions = 0;
                int reactions = 0;
                if (cat == Category.MENTIONED) {
                    mentions = MappedReflect.getInt(dialog, "TLRPC$Dialog", "unread_mentions_count", 0);
                    reactions = MappedReflect.getInt(dialog, "TLRPC$Dialog", "unread_reactions_count", 0);
                }
                if (matchesCustomCategory(cat, did, creator, hasAdmin, mentions, reactions)) {
                    matched.add(dialog);
                }
            }
            matched.sort((a, b) -> Integer.compare(
                    MappedReflect.getInt(b, "TLRPC$Dialog", "last_message_date", 0),
                    MappedReflect.getInt(a, "TLRPC$Dialog", "last_message_date", 0)));

            Object dialogsListObj = MappedReflect.getObject(df, "DialogFilter", "dialogs");
            if (dialogsListObj instanceof List<?>) {
                List<Object> target = (List<Object>) dialogsListObj;
                target.clear();
                target.addAll(matched);
            }
            Object fwdListObj = MappedReflect.getObject(df, "DialogFilter", "dialogsForward");
            if (fwdListObj instanceof List<?>) {
                List<Object> fwd = (List<Object>) fwdListObj;
                fwd.clear();
                fwd.addAll(matched);
            }
            syncUnreadCountFromDialogs(df);
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            IN_CUSTOM_POPULATE.remove();
        }
    }

    private static Method resolveMcGetChatMethod(Class<?> mcCls) {
        if (mcCls == null) return null;
        String mapped = Obfuscate.getMethodName("MessagesController", "getChat");
        for (String name : new String[]{mapped, "getChat"}) {
            if (name == null || name.isEmpty()) continue;
            Method m = ReflectHelper.findMethodExactIfExists(mcCls, name, Long.class);
            if (m != null && !Modifier.isStatic(m.getModifiers())) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static void invokeUpdateFilterDialogs(Object mc, Object df) {
        if (mc == null || df == null) return;
        Category cat = categoryForId(extractDialogFilterId(df));
        if (cat != null && cat.customPredicate) {
            populateCustomCategoryFilter(mc, df, cat);
            return;
        }
        try {
            String mName = Obfuscate.getMethodName("MessagesController", "updateFilterDialogs");
            Method m = ReflectHelper.findMethodExactIfExists(mc.getClass(), mName, df.getClass());
            if (m == null && !"updateFilterDialogs".equals(mName)) {
                m = ReflectHelper.findMethodExactIfExists(mc.getClass(), "updateFilterDialogs", df.getClass());
            }
            if (m != null && !Modifier.isStatic(m.getModifiers())) {
                m.setAccessible(true);
                m.invoke(mc, df);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void removeFilterFromMc(
            Object mc, List<Object> dialogFilters, SparseArray<Object> byId, Object df) {
        try {
            String mName = Obfuscate.getMethodName("MessagesController", "removeFilter");
            Method m = ReflectHelper.findMethodExactIfExists(mc.getClass(), mName, df.getClass());
            if (m == null && !"removeFilter".equals(mName)) {
                m = ReflectHelper.findMethodExactIfExists(mc.getClass(), "removeFilter", df.getClass());
            }
            if (m != null && !Modifier.isStatic(m.getModifiers())) {
                m.setAccessible(true);
                m.invoke(mc, df);
                return;
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        dialogFilters.remove(df);
        int id = extractDialogFilterId(df);
        if (id >= 0) {
            byId.remove(id);
        }
    }

    private static void deleteFilterFromStorage(MessagesController mcWrap, Object df) {
        if (mcWrap == null || df == null) return;
        try {
            MessagesStorage msWrap = mcWrap.getMessagesStorage();
            Object ms = msWrap != null ? msWrap.getMessagesStorageObject() : null;
            if (ms == null) return;
            Class<?> msCls = ms.getClass();

            String wrapName = Obfuscate.getMethodName("MessagesStorage", "deleteDialogFilter");
            Method wrapM = ReflectHelper.findMethodExactIfExists(msCls, wrapName, df.getClass());
            if (wrapM == null && !"deleteDialogFilter".equals(wrapName)) {
                wrapM = ReflectHelper.findMethodExactIfExists(msCls, "deleteDialogFilter", df.getClass());
            }
            if (wrapM != null && !Modifier.isStatic(wrapM.getModifiers())) {
                wrapM.setAccessible(true);
                wrapM.invoke(ms, df);
                return;
            }

            String intName = Obfuscate.getMethodName("MessagesStorage", "deleteDialogFilterInternal");
            Method intM = ReflectHelper.findMethodExactIfExists(msCls, intName, df.getClass());
            if (intM == null && !"deleteDialogFilterInternal".equals(intName)) {
                intM = ReflectHelper.findMethodExactIfExists(msCls, "deleteDialogFilterInternal", df.getClass());
            }
            if (intM != null && !Modifier.isStatic(intM.getModifiers())) {
                DispatchQueue queue = msWrap.getStorageQueue();
                if (queue != null) {
                    final Method fIntM = intM;
                    fIntM.setAccessible(true);
                    queue.postRunnable(() -> {
                        try {
                            fIntM.invoke(ms, df);
                        } catch (Throwable ignored) {}
                    });
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    @SuppressWarnings("unchecked")
    public static List<Object> getMcDialogFiltersList(Object mc) {
        if (mc == null) return null;
        Object val = MappedReflect.getObject(mc, "MessagesController", "dialogFilters");
        return val instanceof List<?> ? (List<Object>) val : null;
    }

    @SuppressWarnings("unchecked")
    private static SparseArray<Object> getMcDialogFiltersById(Object mc) {
        if (mc == null) return null;
        Object val = MappedReflect.getObject(mc, "MessagesController", "dialogFiltersById");
        return val instanceof SparseArray<?> ? (SparseArray<Object>) val : null;
    }

    private static boolean containsDefaultFilter(List<Object> filters) {
        for (Object df : filters) {
            if (extractDialogFilterId(df) == 0) return true;
        }
        return false;
    }

    private static Object findFilterById(List<Object> filters, int targetId) {
        for (Object df : filters) {
            if (extractDialogFilterId(df) == targetId) return df;
        }
        return null;
    }

    public static int extractDialogFilterId(Object df) {
        if (df == null) return -1;
        return MappedReflect.getInt(df, "DialogFilter", "id", -1);
    }

    private static int extractTlFilterId(Object tlFilter) {
        if (tlFilter == null) return -1;
        if (matchesTl(tlFilter, ClassNames.TL_DIALOG_FILTER_DEFAULT)) return 0;
        if (matchesTl(tlFilter, ClassNames.TL_DIALOG_FILTER)
                || matchesTl(tlFilter, ClassNames.TL_DIALOG_FILTER_CHATLIST)) {
            return MappedReflect.getInt(tlFilter, "TLRPC$DialogFilter", "id", -1);
        }
        return -1;
    }

    private static boolean matchesTl(Object obj, String className) {
        if (obj == null || className == null) return false;
        Class<?> mapped = ClassLoad.getClass(className, Utils.classLoader, false);
        if (mapped == null || !mapped.isInstance(obj)) return false;
        String discriminator = Obfuscate.getTlDiscriminator(className);
        return discriminator == null || ClassLoad.matchesTlDiscriminator(obj, mapped, discriminator);
    }
}
