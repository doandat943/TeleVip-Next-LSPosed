package com.magiii.televipnext.features.ui.profile;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.ConnectionsManager;
import com.magiii.televipnext.telegram.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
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
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

/**
 * Pins the user's Telegram contacts to the top of group member lists inside {@code ProfileActivity}
 * (both inline member rows and the SharedMediaLayout "Members" tab).
 *
 * <ul>
 *     <li><b>Basic groups &amp; supergroups (&le; 200 members):</b> 100% local stable partition on
 *         {@code ProfileActivity.sortedUsers} inside {@code updateOnlineCount}, preserving Telegram's
 *         online-status ordering within contacts and non-contacts (zero extra network calls).</li>
 *     <li><b>Large supergroups (&gt; 200 members):</b> Immediately partitions loaded participants
 *         locally, and fires one lightweight {@code channels.getParticipants(channelParticipantsContacts)}
 *         RPC per profile open (when members are not hidden) so contacts outside the 200 most recent
 *         members are also surfaced at the top and deduplicated against subsequent pagination.</li>
 * </ul>
 */
public final class GroupContactsFirst {

    private static final int SUPERGROUP_LOCAL_LIMIT = 200;
    private static final int CONTACTS_RPC_LIMIT = 200;
    static final long CONTACTS_CACHE_TTL_MS = 5L * 60_000L;
    static final int CONTACTS_CACHE_MAX_ENTRIES = 64;

    private static final String TL_CHANNELS_GET_PARTICIPANTS =
            ClassNames.TL_CHANNELS_GET_PARTICIPANTS;
    private static final String TL_CHANNEL_PARTICIPANTS_CONTACTS =
            "org.telegram.tgnet.TLRPC$TL_channelParticipantsContacts";
    private static final String TL_CHANNELS_CHANNEL_PARTICIPANTS =
            "org.telegram.tgnet.TLRPC$TL_channels_channelParticipants";
    private static final String TL_CHAT_CHANNEL_PARTICIPANT =
            "org.telegram.tgnet.TLRPC$TL_chatChannelParticipant";
    private static final String TL_CHANNEL_FULL =
            "org.telegram.tgnet.TLRPC$TL_channelFull";

    static final class ContactsCache<T> {
        private static final class CacheEntry<V> {
            final V value;
            final long storedAtMs;

            CacheEntry(V value, long storedAtMs) {
                this.value = value;
                this.storedAtMs = storedAtMs;
            }
        }

        private final long ttlMs;
        private final LinkedHashMap<String, CacheEntry<T>> map;

        ContactsCache(long ttlMs, int maxEntries) {
            this.ttlMs = ttlMs;
            this.map = new LinkedHashMap<String, CacheEntry<T>>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CacheEntry<T>> eldest) {
                    return size() > maxEntries;
                }
            };
        }

        synchronized T get(String key, long nowMs) {
            if (key == null) return null;
            CacheEntry<T> entry = map.get(key);
            if (entry == null) return null;
            if (nowMs < entry.storedAtMs || nowMs - entry.storedAtMs >= ttlMs) {
                map.remove(key);
                return null;
            }
            return entry.value;
        }

        synchronized void put(String key, T value, long nowMs) {
            if (key == null || value == null) return;
            map.put(key, new CacheEntry<>(value, nowMs));
        }

        synchronized int size() {
            return map.size();
        }
    }

    private static final class CachedContacts {
        static final CachedContacts EMPTY =
                new CachedContacts(Collections.emptyList(), Collections.emptyList());

        final List<Object> users;
        final List<Object> wrappedContacts;

        CachedContacts(List<Object> users, List<Object> wrappedContacts) {
            this.users = users == null || users.isEmpty()
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(users));
            this.wrappedContacts = wrappedContacts == null || wrappedContacts.isEmpty()
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(wrappedContacts));
        }
    }

    private static volatile boolean hooked = false;
    private static final Map<Object, Long> FETCHED_PROFILES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Integer> CHAT_INFO_TO_ACCOUNT =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ContactsCache<CachedContacts> CONTACTS_CACHE =
            new ContactsCache<>(CONTACTS_CACHE_TTL_MS, CONTACTS_CACHE_MAX_ENTRIES);
    private static final ThreadLocal<Boolean> IN_REORDER = new ThreadLocal<>();

    private GroupContactsFirst() {}

    public static boolean isEnabled() {
        return ConfigManager.groupContactsFirst != null
                && ConfigManager.groupContactsFirst.isEnable();
    }

    public static void init() {
        if (hooked) return;
        synchronized (GroupContactsFirst.class) {
            if (hooked) return;
            try {
                Class<?> profileCls = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY, Utils.classLoader, false);
                if (profileCls == null) return;

                boolean anyHook = false;

                String updOnlineName = Obfuscate.getMethodName("ProfileActivity", "updateOnlineCount");
                Method updOnlineMethod = findVoidBoolMethod(profileCls, updOnlineName, "updateOnlineCount");
                if (updOnlineMethod != null) {
                    HMethod.hookMethod(updOnlineMethod, new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            if (!isEnabled() || param.hasThrowable() || param.thisObject == null) return;
                            try {
                                applyOnProfile(param.thisObject, false);
                            } catch (Throwable t) {
                                Logger.e(t);
                            }
                        }
                    });
                    anyHook = true;
                }

                String updRowsName = Obfuscate.getMethodName("ProfileActivity", "updateRowsIds");
                Method updRowsMethod = findVoidZeroArgMethod(profileCls, updRowsName, "updateRowsIds");
                if (updRowsMethod != null) {
                    HMethod.hookMethod(updRowsMethod, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (!isEnabled() || param.thisObject == null) return;
                            if (Boolean.TRUE.equals(IN_REORDER.get())) return;
                            try {
                                applyOnProfile(param.thisObject, true);
                            } catch (Throwable t) {
                                Logger.e(t);
                            }
                        }
                    });
                    anyHook = true;
                }

                Class<?> smlCls = ClassLoad.getClass(ClassNames.SHARED_MEDIA_LAYOUT, Utils.classLoader, false);
                Class<?> chatFullCls = ClassLoad.getClass(ClassNames.TLRPC_CHAT_FULL, Utils.classLoader, false);
                if (smlCls != null && chatFullCls != null) {
                    String setChatInfoName = Obfuscate.getMethodName("SharedMediaLayout", "setChatInfo");
                    Method setChatInfoM = findSetChatInfoMethod(smlCls, setChatInfoName, chatFullCls);
                    if (setChatInfoM != null) {
                        HMethod.hookMethod(setChatInfoM, new BaseMethodHook() {
                            @Override
                            protected void beforeMethod(MethodHookParam param) {
                                if (!isEnabled() || param.args == null || param.args.length < 2) return;
                                Object chatInfoArg = param.args[param.args.length - 1];
                                if (chatInfoArg == null) return;
                                Object sortedArg = param.args[0];
                                if (param.args.length == 3 && asIntegerList(sortedArg) == null) {
                                    sortedArg = param.args[1];
                                }
                                try {
                                    applyOnSetChatInfo(sortedArg, chatInfoArg);
                                } catch (Throwable t) {
                                    Logger.e(t);
                                }
                            }
                        });
                    }
                }

                GroupContactsSectionRenderer.initSectionHooks();
                hooked = anyHook;
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Pure-Java sorting & merging primitives (JVM-unit-tested)
    // -------------------------------------------------------------------------

    /**
     * Stably partitions {@code participants} in-place so items matching {@code isContact} appear
     * first while preserving relative order inside both partitions.
     *
     * @return {@code true} iff at least one item moved position.
     */
    public static <T> boolean reorderParticipantsContactsFirst(
            List<T> participants, Predicate<T> isContact) {
        if (participants == null || isContact == null || participants.size() < 2) {
            return false;
        }
        int n = participants.size();
        List<T> contacts = null;
        List<T> others = null;
        boolean seenNonContact = false;
        boolean needsReorder = false;

        for (int i = 0; i < n; i++) {
            T item = participants.get(i);
            boolean contact = item != null && isContact.test(item);
            if (contact) {
                if (seenNonContact) needsReorder = true;
            } else {
                seenNonContact = true;
            }
        }
        if (!needsReorder) return false;

        contacts = new ArrayList<>(n);
        others = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            T item = participants.get(i);
            if (item != null && isContact.test(item)) {
                contacts.add(item);
            } else {
                others.add(item);
            }
        }
        participants.clear();
        participants.addAll(contacts);
        participants.addAll(others);
        return true;
    }

    /**
     * Stably partitions {@code sortedIndices} (indices into {@code participants}) in-place so
     * indices pointing to contacts appear first while preserving relative order inside both groups.
     *
     * @return {@code true} iff the index ordering changed.
     */
    public static boolean reorderSortedIndicesContactsFirst(
            List<Integer> sortedIndices, List<?> participants, Predicate<Object> isContact) {
        if (sortedIndices == null || participants == null || isContact == null || sortedIndices.size() < 2) {
            return false;
        }
        int pSize = participants.size();
        int n = sortedIndices.size();
        boolean seenNonContact = false;
        boolean needsReorder = false;

        for (int i = 0; i < n; i++) {
            Integer idxObj = sortedIndices.get(i);
            boolean contact = false;
            if (idxObj != null) {
                int idx = idxObj;
                if (idx >= 0 && idx < pSize) {
                    Object item = participants.get(idx);
                    contact = item != null && isContact.test(item);
                }
            }
            if (contact) {
                if (seenNonContact) needsReorder = true;
            } else {
                seenNonContact = true;
            }
        }
        if (!needsReorder) return false;

        List<Integer> contactIdx = new ArrayList<>(n);
        List<Integer> otherIdx = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            Integer idxObj = sortedIndices.get(i);
            boolean contact = false;
            if (idxObj != null) {
                int idx = idxObj;
                if (idx >= 0 && idx < pSize) {
                    Object item = participants.get(idx);
                    contact = item != null && isContact.test(item);
                }
            }
            if (contact) {
                contactIdx.add(idxObj);
            } else {
                otherIdx.add(idxObj);
            }
        }
        sortedIndices.clear();
        sortedIndices.addAll(contactIdx);
        sortedIndices.addAll(otherIdx);
        return true;
    }

    /**
     * Prepends contacts from {@code fetchedContacts} that are not already present in
     * {@code participants} (deduplicated by {@code userIdOf}).
     *
     * @return number of newly added contact participants.
     */
    public static <T> int mergeNewContactsFirst(
            List<T> participants, List<T> fetchedContacts, ToLongFunction<T> userIdOf) {
        if (participants == null || fetchedContacts == null || fetchedContacts.isEmpty() || userIdOf == null) {
            return 0;
        }
        Set<Long> seenIds = new HashSet<>(participants.size() * 2 + 16);
        for (int i = 0; i < participants.size(); i++) {
            T existing = participants.get(i);
            if (existing == null) continue;
            long uid = userIdOf.applyAsLong(existing);
            if (uid > 0L) seenIds.add(uid);
        }

        List<T> toPrepend = new ArrayList<>();
        for (int i = 0; i < fetchedContacts.size(); i++) {
            T cand = fetchedContacts.get(i);
            if (cand == null) continue;
            long uid = userIdOf.applyAsLong(cand);
            if (uid > 0L && seenIds.add(uid)) {
                toPrepend.add(cand);
            }
        }
        if (toPrepend.isEmpty()) return 0;
        participants.addAll(0, toPrepend);
        return toPrepend.size();
    }

    /**
     * Pure classifier for whether a user should be promoted to the top of group member lists.
     */
    public static boolean shouldPromoteUser(boolean isContact, boolean isMutualContact,
                                            boolean isSelf, boolean isBot, boolean isDeleted) {
        return (isContact || isMutualContact) && !isSelf && !isBot && !isDeleted;
    }

    // -------------------------------------------------------------------------
    // Runtime ProfileActivity integration
    // -------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private static void applyOnProfile(Object profileFrag, boolean allowServerContactsFetch) {
        Object chatInfo = MappedReflect.getObject(profileFrag, "ProfileActivity", "chatInfo");
        if (chatInfo == null) return;

        List<Object> participants = extractParticipantsList(chatInfo);
        if (participants == null || participants.isEmpty()) return;

        int account = resolveFragmentAccount(profileFrag);
        CHAT_INFO_TO_ACCOUNT.put(chatInfo, account);
        MessagesController mc = MessagesController.getInstance(account);
        if (mc == null || mc.getMessagesControllerObject() == null) return;

        Predicate<Object> isContactParticipant = participant -> isContactParticipant(mc, participant);

        Object rawSorted = MappedReflect.getObject(profileFrag, "ProfileActivity", "sortedUsers");
        List<Integer> sortedUsers = rawSorted instanceof List<?> ? (List<Integer>) rawSorted : null;

        if (sortedUsers != null && !sortedUsers.isEmpty()) {
            boolean reordered = reorderSortedIndicesContactsFirst(sortedUsers, participants, isContactParticipant);
            int contactCount = countContactIndices(sortedUsers, participants, isContactParticipant);
            boolean countsChanged = GroupContactsSectionRenderer.recordSectionCounts(
                    chatInfo, contactCount, sortedUsers.size());
            if ((reordered || countsChanged) && !Boolean.TRUE.equals(IN_REORDER.get())) {
                notifyMembersAdapter(profileFrag);
            }
            return;
        }

        // Large supergroup (> 200 members): sortedUsers is empty, UI renders participants list directly
        boolean reordered = reorderParticipantsContactsFirst(participants, isContactParticipant);
        int contactCount = countContactParticipants(participants, isContactParticipant);
        boolean countsChanged = GroupContactsSectionRenderer.recordSectionCounts(
                chatInfo, contactCount, participants.size());
        if ((reordered || countsChanged) && !Boolean.TRUE.equals(IN_REORDER.get())) {
            notifyMembersAdapter(profileFrag);
        }

        if (!allowServerContactsFetch) return;
        long chatId = MappedReflect.getLong(profileFrag, "ProfileActivity", "chatId", 0L);
        if (chatId <= 0L) return;
        if (!isLargeVisibleSupergroup(chatInfo)) return;

        Long alreadyFetched = FETCHED_PROFILES.get(profileFrag);
        if (alreadyFetched != null && alreadyFetched == chatId) {
            return;
        }
        FETCHED_PROFILES.put(profileFrag, chatId);

        String cacheKey = buildCacheKey(account, chatId);
        CachedContacts cached = CONTACTS_CACHE.get(cacheKey, System.currentTimeMillis());
        if (cached != null) {
            applyMergedContacts(profileFrag, chatInfo, mc, participants, cached, false);
            return;
        }
        fetchSupergroupContactsAsync(profileFrag, account, chatId);
    }

    @SuppressWarnings("unchecked")
    private static void applyOnSetChatInfo(Object rawSorted, Object chatInfo) {
        List<Object> participants = extractParticipantsList(chatInfo);
        if (participants == null || participants.isEmpty()) return;

        Integer cachedAccount = CHAT_INFO_TO_ACCOUNT.get(chatInfo);
        int account = cachedAccount != null ? cachedAccount : safeSelectedAccount();
        MessagesController mc = MessagesController.getInstance(account);
        if (mc == null || mc.getMessagesControllerObject() == null) return;

        Predicate<Object> isContact = p -> isContactParticipant(mc, p);
        List<Integer> sortedUsers = asIntegerList(rawSorted);
        if (sortedUsers != null && !sortedUsers.isEmpty()) {
            reorderSortedIndicesContactsFirst(sortedUsers, participants, isContact);
            int contactCount = countContactIndices(sortedUsers, participants, isContact);
            GroupContactsSectionRenderer.recordSectionCounts(chatInfo, contactCount, sortedUsers.size());
        } else {
            reorderParticipantsContactsFirst(participants, isContact);
            int contactCount = countContactParticipants(participants, isContact);
            GroupContactsSectionRenderer.recordSectionCounts(chatInfo, contactCount, participants.size());
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Integer> asIntegerList(Object raw) {
        if (!(raw instanceof List<?>)) return null;
        List<?> list = (List<?>) raw;
        for (int i = 0; i < list.size(); i++) {
            Object item = list.get(i);
            if (item != null) {
                return item instanceof Integer ? (List<Integer>) list : null;
            }
        }
        return (List<Integer>) list;
    }

    private static int safeSelectedAccount() {
        try {
            return UserConfig.getSelectedAccount();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static String buildCacheKey(int account, long chatId) {
        return account + ":" + chatId;
    }

    private static int countContactParticipants(List<Object> participants, Predicate<Object> isContact) {
        int count = 0;
        for (int i = 0; i < participants.size(); i++) {
            Object p = participants.get(i);
            if (p != null && isContact.test(p)) {
                count++;
            } else {
                break;
            }
        }
        return count;
    }

    private static int countContactIndices(
            List<Integer> sortedIndices, List<Object> participants, Predicate<Object> isContact) {
        int pSize = participants.size();
        int count = 0;
        for (int i = 0; i < sortedIndices.size(); i++) {
            Integer idxObj = sortedIndices.get(i);
            if (idxObj == null) break;
            int idx = idxObj;
            if (idx < 0 || idx >= pSize) break;
            Object p = participants.get(idx);
            if (p != null && isContact.test(p)) {
                count++;
            } else {
                break;
            }
        }
        return count;
    }

    private static boolean isLargeVisibleSupergroup(Object chatInfo) {
        if (chatInfo == null) return false;
        Class<?> channelFullCls = ClassLoad.getClass(TL_CHANNEL_FULL, Utils.classLoader, false);
        if (channelFullCls != null && !channelFullCls.isInstance(chatInfo)) {
            return false;
        }
        int count = readIntField(chatInfo, "participants_count", 0);
        if (count <= SUPERGROUP_LOCAL_LIMIT) {
            return false;
        }
        // Respect server/group-admin hidden-members privacy setting
        if (readBooleanField(chatInfo, "participants_hidden", false)) {
            return false;
        }
        return readBooleanField(chatInfo, "can_view_participants", true);
    }

    private static void fetchSupergroupContactsAsync(Object profileFrag, int account, long chatId) {
        try {
            Class<?> reqCls = ClassLoad.getClass(TL_CHANNELS_GET_PARTICIPANTS, Utils.classLoader, false);
            Class<?> filterCls = ClassLoad.getClass(TL_CHANNEL_PARTICIPANTS_CONTACTS, Utils.classLoader, false);
            if (reqCls == null || filterCls == null) return;

            Object inputChannel = MessagesController.getInputChannel(account, chatId);
            if (inputChannel == null) return;

            Object filter = filterCls.getDeclaredConstructor().newInstance();
            ReflectHelper.setObjectField(filter, "q", "");

            Object req = reqCls.getDeclaredConstructor().newInstance();
            ReflectHelper.setObjectField(req, "channel", inputChannel);
            ReflectHelper.setObjectField(req, "filter", filter);
            ReflectHelper.setIntField(req, "offset", 0);
            ReflectHelper.setIntField(req, "limit", CONTACTS_RPC_LIMIT);

            ConnectionsManager cm = ConnectionsManager.getInstance(account);
            if (cm == null || cm.getInstanceObject() == null) return;

            WeakReference<Object> fragRef = new WeakReference<>(profileFrag);
            Object delegate = RequestDelegate.run((response, error) -> {
                if (error != null || response == null) return;
                MainThread.post(() -> handleFetchedContactsResponse(fragRef.get(), account, chatId, response));
            });
            if (delegate == null) return;

            int reqId = cm.sendRequestWithId(req, delegate);
            if (reqId > 0) {
                bindRequestToFragmentGuid(cm.getInstanceObject(), reqId, profileFrag);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void handleFetchedContactsResponse(
            Object profileFrag, int account, long expectedChatId, Object response) {
        if (profileFrag == null || response == null || !isEnabled()) return;
        try {
            long currentChatId = MappedReflect.getLong(profileFrag, "ProfileActivity", "chatId", 0L);
            if (currentChatId != expectedChatId) return;

            Object chatInfo = MappedReflect.getObject(profileFrag, "ProfileActivity", "chatInfo");
            if (chatInfo == null) return;
            List<Object> participants = extractParticipantsList(chatInfo);
            if (participants == null) return;

            Class<?> respCls = ClassLoad.getClass(TL_CHANNELS_CHANNEL_PARTICIPANTS, Utils.classLoader, false);
            if (respCls != null && !respCls.isInstance(response)) return;

            MessagesController mc = MessagesController.getInstance(account);
            if (mc == null || mc.getMessagesControllerObject() == null) return;

            String cacheKey = buildCacheKey(account, expectedChatId);
            Object rawUsers = readObjectField(response, "users");
            List<Object> usersList = rawUsers instanceof List<?>
                    ? new ArrayList<>((List<?>) rawUsers)
                    : Collections.emptyList();
            if (!usersList.isEmpty()) {
                mc.putUsers(usersList, false);
            }

            Object rawChannelParts = readObjectField(response, "participants");
            if (!(rawChannelParts instanceof List<?>) || ((List<?>) rawChannelParts).isEmpty()) {
                CONTACTS_CACHE.put(cacheKey, CachedContacts.EMPTY, System.currentTimeMillis());
                return;
            }

            Class<?> chatChanPartCls = ClassLoad.getClass(TL_CHAT_CHANNEL_PARTICIPANT, Utils.classLoader, false);
            if (chatChanPartCls == null) return;

            List<Object> wrappedContacts = new ArrayList<>();
            for (Object cp : (List<?>) rawChannelParts) {
                if (cp == null) continue;
                long uid = extractChannelParticipantUserId(cp);
                if (uid <= 0L) continue;
                Object user = mc.getUser(uid);
                if (user != null && !isPromotableUserObject(user)) continue;

                Object wrapped = wrapChannelParticipant(chatChanPartCls, cp, uid);
                if (wrapped != null) {
                    wrappedContacts.add(wrapped);
                }
            }
            CachedContacts cached = wrappedContacts.isEmpty()
                    ? CachedContacts.EMPTY
                    : new CachedContacts(usersList, wrappedContacts);
            CONTACTS_CACHE.put(cacheKey, cached, System.currentTimeMillis());
            if (cached.wrappedContacts.isEmpty()) return;

            applyMergedContacts(profileFrag, chatInfo, mc, participants, cached, true);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void applyMergedContacts(
            Object profileFrag,
            Object chatInfo,
            MessagesController mc,
            List<Object> participants,
            CachedContacts cached,
            boolean putUsersFirst) {
        if (putUsersFirst && !cached.users.isEmpty()) {
            mc.putUsers(cached.users, false);
        }
        if (cached.wrappedContacts.isEmpty()) return;

        Object participantsMap = MappedReflect.getObject(profileFrag, "ProfileActivity", "participantsMap");
        Set<Long> existingIds = new HashSet<>(participants.size() * 2 + 16);
        for (Object p : participants) {
            long uid = extractChatParticipantUserId(p);
            if (uid > 0L) existingIds.add(uid);
        }

        int added = mergeNewContactsFirst(
                participants, cached.wrappedContacts, GroupContactsFirst::extractChatParticipantUserId);
        if (added > 0 && participantsMap != null) {
            for (Object wrapped : cached.wrappedContacts) {
                long uid = extractChatParticipantUserId(wrapped);
                if (uid > 0L && !existingIds.contains(uid)) {
                    putInLongSparseArray(participantsMap, uid, wrapped);
                }
            }
        }

        Predicate<Object> isContact = p -> isContactParticipant(mc, p);
        boolean reordered = reorderParticipantsContactsFirst(participants, isContact);
        int contactCount = countContactParticipants(participants, isContact);
        GroupContactsSectionRenderer.recordSectionCounts(chatInfo, contactCount, participants.size());
        if (added > 0 || reordered) {
            refreshProfileList(profileFrag, chatInfo);
        }
    }

    private static void refreshProfileList(Object profileFrag, Object chatInfo) {
        IN_REORDER.set(Boolean.TRUE);
        try {
            // 1. Update ProfileActivity rows & adapter cleanly
            String updAnimName = Obfuscate.getMethodName("ProfileActivity", "updateListAnimated");
            Method updAnim = findMethod(profileFrag.getClass(), updAnimName, "updateListAnimated", boolean.class, boolean.class);
            if (updAnim != null) {
                updAnim.invoke(profileFrag, Boolean.FALSE, Boolean.FALSE);
            } else {
                String updRowsName = Obfuscate.getMethodName("ProfileActivity", "updateRowsIds");
                Method updRows = findVoidZeroArgMethod(profileFrag.getClass(), updRowsName, "updateRowsIds");
                if (updRows != null) {
                    updRows.invoke(profileFrag);
                }
                Object adapter = MappedReflect.getObject(profileFrag, "ProfileActivity", "listAdapter");
                if (adapter != null) {
                    Method notifyM = ReflectHelper.findMethodInHierarchy(adapter.getClass(), "notifyDataSetChanged");
                    if (notifyM != null) {
                        notifyM.setAccessible(true);
                        notifyM.invoke(adapter);
                    }
                }
            }

            // 2. Also sync SharedMediaLayout "Members" tab if present
            Object sml = MappedReflect.getObject(profileFrag, "ProfileActivity", "sharedMediaLayout");
            Object sortedUsers = MappedReflect.getObject(profileFrag, "ProfileActivity", "sortedUsers");
            if (sml != null && sortedUsers instanceof ArrayList<?>) {
                String setChatInfoName = Obfuscate.getMethodName("SharedMediaLayout", "setChatInfo");
                Method setChatInfo = findSetChatInfoMethod(sml.getClass(), setChatInfoName, chatInfo.getClass());
                if (setChatInfo != null) {
                    setChatInfo.invoke(sml, sortedUsers, chatInfo);
                }
            }
            notifyMembersAdapter(profileFrag);
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            IN_REORDER.remove();
        }
    }

    private static void notifyMembersAdapter(Object profileFrag) {
        if (profileFrag == null) return;
        try {
            Object sml = MappedReflect.getObject(profileFrag, "ProfileActivity", "sharedMediaLayout");
            if (sml == null) return;
            Object adapter = MappedReflect.getObject(sml, "SharedMediaLayout", "chatUsersAdapter");
            if (adapter == null) return;
            String mappedNotify = Obfuscate.getMethodName("RecyclerView$Adapter", "notifyDataSetChanged");
            Method notifyM = findZeroArgVoidMethod(adapter.getClass(), mappedNotify, "notifyDataSetChanged");
            if (notifyM != null) {
                notifyM.invoke(adapter);
            }
        } catch (Throwable ignored) {}
    }

    private static Method findZeroArgVoidMethod(Class<?> cls, String mapped, String fallback) {
        if (cls == null) return null;
        if (mapped != null && !mapped.isEmpty()) {
            Method m = ReflectHelper.findMethodInHierarchy(cls, mapped, false);
            if (m != null && m.getReturnType() == void.class && !Modifier.isStatic(m.getModifiers())) {
                m.setAccessible(true);
                return m;
            }
        }
        if (fallback != null && !fallback.equals(mapped)) {
            Method m = ReflectHelper.findMethodInHierarchy(cls, fallback, false);
            if (m != null && m.getReturnType() == void.class && !Modifier.isStatic(m.getModifiers())) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static boolean isContactParticipant(MessagesController mc, Object chatParticipant) {
        if (mc == null || chatParticipant == null) return false;
        long uid = extractChatParticipantUserId(chatParticipant);
        if (uid <= 0L) return false;
        Object user = mc.getUser(uid);
        return isPromotableUserObject(user);
    }

    private static boolean isPromotableUserObject(Object userObj) {
        if (userObj == null) return false;
        boolean contact = MappedReflect.getBoolean(userObj, "TLRPC$User", "contact", false);
        boolean mutual = MappedReflect.getBoolean(userObj, "TLRPC$User", "mutual_contact", false);
        if (!contact && !mutual) return false;
        boolean self = MappedReflect.getBoolean(userObj, "TLRPC$User", "self", false);
        boolean bot = MappedReflect.getBoolean(userObj, "TLRPC$User", "bot", false);
        boolean deleted = MappedReflect.getBoolean(userObj, "TLRPC$User", "deleted", false);
        return shouldPromoteUser(contact, mutual, self, bot, deleted);
    }

    @SuppressWarnings("unchecked")
    static List<Object> extractParticipantsList(Object chatInfo) {
        Object wrapper = readObjectField(chatInfo, "participants");
        if (wrapper == null) return null;
        Object list = readObjectField(wrapper, "participants");
        return list instanceof List<?> ? (List<Object>) list : null;
    }

    private static long extractChatParticipantUserId(Object chatParticipant) {
        if (chatParticipant == null) return 0L;
        long uid = readLongField(chatParticipant, "user_id", 0L);
        if (uid > 0L) return uid;
        Object chanPart = readObjectField(chatParticipant, "channelParticipant");
        if (chanPart != null) {
            return extractChannelParticipantUserId(chanPart);
        }
        return 0L;
    }

    private static long extractChannelParticipantUserId(Object channelParticipant) {
        if (channelParticipant == null) return 0L;
        Object peer = readObjectField(channelParticipant, "peer");
        if (peer != null) {
            long uid = MappedReflect.getLong(peer, "TLRPC$Peer", "user_id", 0L);
            if (uid > 0L) return uid;
        }
        return readLongField(channelParticipant, "user_id", 0L);
    }

    private static Object wrapChannelParticipant(Class<?> chatChanPartCls, Object channelPart, long uid) {
        try {
            Object wrapped = chatChanPartCls.getDeclaredConstructor().newInstance();
            ReflectHelper.setObjectField(wrapped, "channelParticipant", channelPart);
            ReflectHelper.setLongField(wrapped, "user_id", uid);
            long inviterId = readLongField(channelPart, "inviter_id", 0L);
            int date = readIntField(channelPart, "date", 0);
            try { ReflectHelper.setLongField(wrapped, "inviter_id", inviterId); } catch (Throwable ignored) {}
            try { ReflectHelper.setIntField(wrapped, "date", date); } catch (Throwable ignored) {}
            return wrapped;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void putInLongSparseArray(Object mapObj, long key, Object value) {
        if (mapObj == null || value == null) return;
        try {
            Method putM = ReflectHelper.findMethodExactIfExists(mapObj.getClass(), "put", long.class, Object.class);
            if (putM == null) {
                for (Method m : mapObj.getClass().getDeclaredMethods()) {
                    if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class) {
                        Class<?>[] pt = m.getParameterTypes();
                        if (pt.length == 2 && pt[0] == long.class && pt[1] == Object.class) {
                            putM = m;
                            break;
                        }
                    }
                }
            }
            if (putM != null) {
                putM.setAccessible(true);
                putM.invoke(mapObj, key, value);
            }
        } catch (Throwable ignored) {}
    }

    private static void bindRequestToFragmentGuid(Object cmObj, int reqId, Object profileFrag) {
        if (cmObj == null || reqId <= 0 || profileFrag == null) return;
        try {
            int guid = readIntField(profileFrag, "classGuid", 0);
            if (guid == 0) return;
            Method bindM = ReflectHelper.findMethodExactIfExists(cmObj.getClass(), "bindRequestToGuid", int.class, int.class);
            if (bindM != null) {
                bindM.setAccessible(true);
                bindM.invoke(cmObj, reqId, guid);
            }
        } catch (Throwable ignored) {}
    }

    private static int resolveFragmentAccount(Object frag) {
        int acc = MappedReflect.getInt(frag, "BaseFragment", "currentAccount", -1);
        if (acc >= 0) return acc;
        try {
            return UserConfig.getSelectedAccount();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static Method findVoidBoolMethod(Class<?> cls, String mapped, String fallback) {
        return findMethod(cls, mapped, fallback, boolean.class);
    }

    private static Method findVoidZeroArgMethod(Class<?> cls, String mapped, String fallback) {
        return findMethod(cls, mapped, fallback);
    }

    private static Method findMethod(Class<?> cls, String mapped, String fallback, Class<?>... params) {
        if (cls == null) return null;
        if (mapped != null && !mapped.isEmpty()) {
            Method m = ReflectHelper.findMethodExactIfExists(cls, mapped, (Object[]) params);
            if (m != null && !Modifier.isStatic(m.getModifiers())) {
                m.setAccessible(true);
                return m;
            }
        }
        if (fallback != null && !fallback.equals(mapped)) {
            Method m = ReflectHelper.findMethodExactIfExists(cls, fallback, (Object[]) params);
            if (m != null && !Modifier.isStatic(m.getModifiers())) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static Method findSetChatInfoMethod(Class<?> smlCls, String mapped, Class<?> chatFullRuntimeCls) {
        if (smlCls == null) return null;
        Method threeArgFallback = null;
        for (Class<?> c = smlCls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
                if (!((mapped != null && mapped.equals(m.getName())) || "setChatInfo".equals(m.getName()))) {
                    continue;
                }
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length == 2 && pt[0] == ArrayList.class && pt[1].isAssignableFrom(chatFullRuntimeCls)) {
                    m.setAccessible(true);
                    return m;
                }
                if (threeArgFallback == null
                        && pt.length == 3
                        && pt[0] == ArrayList.class
                        && pt[1] == ArrayList.class
                        && pt[2].isAssignableFrom(chatFullRuntimeCls)) {
                    m.setAccessible(true);
                    threeArgFallback = m;
                }
            }
        }
        return threeArgFallback;
    }

    private static Object readObjectField(Object target, String name) {
        if (target == null || name == null) return null;
        Field f = ReflectHelper.findFieldIfExists(target.getClass(), name);
        if (f == null) return null;
        try {
            f.setAccessible(true);
            return f.get(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int readIntField(Object target, String name, int def) {
        if (target == null || name == null) return def;
        Field f = ReflectHelper.findFieldIfExists(target.getClass(), name);
        if (f == null || f.getType() != int.class) return def;
        try {
            f.setAccessible(true);
            return f.getInt(target);
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static long readLongField(Object target, String name, long def) {
        if (target == null || name == null) return def;
        Field f = ReflectHelper.findFieldIfExists(target.getClass(), name);
        if (f == null || f.getType() != long.class) return def;
        try {
            f.setAccessible(true);
            return f.getLong(target);
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static boolean readBooleanField(Object target, String name, boolean def) {
        if (target == null || name == null) return def;
        Field f = ReflectHelper.findFieldIfExists(target.getClass(), name);
        if (f == null || f.getType() != boolean.class) return def;
        try {
            f.setAccessible(true);
            return f.getBoolean(target);
        } catch (Throwable ignored) {
            return def;
        }
    }
}
