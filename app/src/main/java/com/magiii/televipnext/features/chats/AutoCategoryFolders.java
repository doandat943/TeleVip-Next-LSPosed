package com.magiii.televipnext.features.chats;

import android.util.SparseArray;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.privacy.PrivacyShieldHooks;
import com.magiii.televipnext.features.ui.chatlist.ChatListConfig;
import com.magiii.televipnext.features.ui.chatlist.ChatListHooks;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.DispatchQueue;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.NotificationCenter;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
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
    static final int TL_FLAG_EXCLUDE_READ = 1 << 12;
    static final int TL_FLAG_EXCLUDE_ARCHIVED = 1 << 13;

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
                true, true, true, true, true, true, true);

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
    private static volatile boolean hooksInstalled = false;

    private AutoCategoryFolders() {}

    public static boolean isReservedAutoCategoryId(int id) {
        return id >= AUTO_CAT_PRIVATE_ID && id <= AUTO_CAT_UNREAD_ID;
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

    private static boolean isDialogUnread(Object dialog) {
        if (dialog == null) return false;
        return MappedReflect.getInt(dialog, "TLRPC$Dialog", "unread_count", 0) > 0
                || MappedReflect.getBoolean(dialog, "TLRPC$Dialog", "unread_mark", false);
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

    private static void invokeUpdateFilterDialogs(Object mc, Object df) {
        if (mc == null || df == null) return;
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
