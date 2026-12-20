package com.magiii.televipnext.features.ui.peerbadges;

import android.graphics.RectF;
import android.view.View;
import android.view.ViewParent;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.filters.MessageSnapshotExtractor;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeResolver.PeerSnapshot;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgesConfig.Config;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Peer snapshot extractor, contact/admin role lookups, and R8-safe
 * {@code ImageReceiver} / {@code AvatarStoryParams} accessors for {@link PeerBadges}.
 */
final class PeerBadgeSnapshotExtractor {

    @SuppressWarnings("unused")
    private static final Object SENTINEL_HOLDER = null;

    // Structural reflection caches for classes/fields not in AutoMap (e.g. R8 synthetic outer pointers)
    private static final ConcurrentHashMap<Class<?>, Field> ADMIN_RIGHTS_FLAGS_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> TL_CONTACT_MUTUAL_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> CHAT_CHANNEL_PARTICIPANT_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> RV_CHAT_ACTIVITY_FIELD_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Boolean> STORY_BAR_CLASS_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Boolean> STORY_BAR_PARENT_CLASS_CACHE = new ConcurrentHashMap<>();
    private static final Field NO_FIELD_SENTINEL = resolveNoFieldSentinel();

    private static volatile Class<?> cachedChatMessageCellClass;
    private static volatile Class<?> cachedRecyclerViewClass;
    private static volatile Class<?> cachedProfileActivityClass;
    private static volatile Class<?> cachedDialogStoriesCellClass;
    private static volatile Class<?> cachedProfileStoriesViewClass;
    private static volatile Class<?> cachedUserClass;
    private static volatile Class<?> cachedChatClass;
    private static volatile Class<?> cachedChatActivityClass;

    // Hot-path ImageReceiver & AvatarStoryParams draw() field caches
    private static volatile boolean imageReceiverScanned = false;
    private static volatile Field imgXField;
    private static volatile Field imgYField;
    private static volatile Field imgWField;
    private static volatile Field imgHField;
    private static volatile Field imgParentViewField;
    private static volatile Field imgVisibleField;
    private static volatile Field imgAlphaField;
    private static volatile Method imgGetAlphaMethod;

    private static volatile boolean paramsReflectionScanned = false;
    private static volatile Field paramsOrigRectField;
    private static volatile Field paramsIsDialogStoriesCellField;
    private static volatile Field paramsAlphaField;
    private static volatile Method paramsGetAlphaMethod;

    private PeerBadgeSnapshotExtractor() {}

    // -------------------------------------------------------------------------
    // Snapshot extraction (User / UserFull / Chat / TeleVip local state)
    // -------------------------------------------------------------------------

    private static final long PARTICIPANTS_CACHE_TTL_MS = 2000L;

    static final class ActiveGroupContext {
        long chatId;
        int account;
    }

    private static final class CachedParticipantRoles {
        final int size;
        final long builtAtMs;
        final Map<Long, Integer> rolesByUserId;

        CachedParticipantRoles(int size, long builtAtMs, Map<Long, Integer> rolesByUserId) {
            this.size = size;
            this.builtAtMs = builtAtMs;
            this.rolesByUserId = rolesByUserId;
        }
    }

    private static final Map<Object, CachedParticipantRoles> GROUP_ROLES_CACHE =
            Collections.synchronizedMap(new WeakHashMap<>());

    static void clearParticipantRoleCache() {
        GROUP_ROLES_CACHE.clear();
    }

    static PeerSnapshot extractSnapshotByDialogId(long dialogId, Config cfg, boolean forProfile) {
        return extractSnapshotByDialogId(UserConfig.getSelectedAccount(), dialogId, cfg, forProfile);
    }

    static PeerSnapshot extractSnapshotByDialogId(
            int account, long dialogId, Config cfg, boolean forProfile) {
        int resolvedAccount = account >= 0 ? account : UserConfig.getSelectedAccount();
        MessagesController mc = MessagesController.getInstance(resolvedAccount);
        return extractSnapshotByDialogId(mc, resolvedAccount, dialogId, cfg, forProfile);
    }

    static PeerSnapshot extractSnapshotByDialogId(
            MessagesController mc, long dialogId, Config cfg, boolean forProfile) {
        return extractSnapshotByDialogId(mc, resolveControllerAccount(mc), dialogId, cfg, forProfile);
    }

    private static PeerSnapshot extractSnapshotByDialogId(
            MessagesController mc, int account, long dialogId, Config cfg, boolean forProfile) {
        if (mc == null || dialogId == 0L) return null;
        // Skip encrypted secret chats (1L << 61) and other high-bit synthetic dialog IDs
        if (dialogId > 0L && !isPlainUserDialogId(dialogId)) {
            return null;
        }
        if (dialogId > 0L) {
            Object user = mc.getUser(dialogId);
            return user != null ? extractUserSnapshot(mc, account, user, dialogId, cfg, forProfile) : null;
        } else {
            long chatId = Math.abs(dialogId);
            Object chat = mc.getChat(chatId);
            return chat != null ? extractChatSnapshot(chat, chatId, dialogId, cfg, forProfile) : null;
        }
    }

    private static int resolveControllerAccount(MessagesController mc) {
        Object raw = mc != null ? mc.getMessagesControllerObject() : null;
        int acc = raw != null ? MappedReflect.getInt(raw, "BaseController", "currentAccount", -1) : -1;
        return acc >= 0 ? acc : UserConfig.getSelectedAccount();
    }

    static long extractDialogIdFromEntity(Object entity) {
        if (entity == null) return 0L;
        if (isUserInstance(entity)) {
            long uid = MappedReflect.getLong(entity, "TLRPC$User", "id", 0L);
            return uid > 0L ? uid : 0L;
        }
        if (isChatInstance(entity)) {
            long cid = MappedReflect.getLong(entity, "TLRPC$Chat", "id", 0L);
            return cid > 0L ? -cid : 0L;
        }
        return 0L;
    }

    static boolean isPlainUserDialogId(long dialogId) {
        return dialogId > 0L && (dialogId >>> 56) == 0L;
    }

    private static PeerSnapshot extractUserSnapshot(
            MessagesController mc, int account, Object user, long userId, Config cfg, boolean forProfile) {
        PeerSnapshot s = new PeerSnapshot();
        s.isChat = false;
        s.peerId = userId > 0L ? userId : MappedReflect.getLong(user, "TLRPC$User", "id", 0L);
        s.dialogId = s.peerId;

        s.mutualContact = MappedReflect.getBoolean(user, "TLRPC$User", "mutual_contact", false);
        s.closeFriend = MappedReflect.getBoolean(user, "TLRPC$User", "close_friend", false);
        s.bot = MappedReflect.getBoolean(user, "TLRPC$User", "bot", false);
        if (s.bot) {
            s.botCanEdit = MappedReflect.getBoolean(user, "TLRPC$User", "bot_can_edit", false);
            if (forProfile) {
                s.botChatHistory = MappedReflect.getBoolean(user, "TLRPC$User", "bot_chat_history", false);
                s.botNoChats = MappedReflect.getBoolean(user, "TLRPC$User", "bot_nochats", false);
                s.botBusiness = MappedReflect.getBoolean(user, "TLRPC$User", "bot_business", false);
                s.botInlineGeo = MappedReflect.getBoolean(user, "TLRPC$User", "bot_inline_geo", false);
                s.botInline = MappedReflect.getString(user, "TLRPC$User", "bot_inline_placeholder") != null;
                s.botForumView = MappedReflect.getBoolean(user, "TLRPC$User", "bot_forum_view", false);
            }
        }
        s.deleted = MappedReflect.getBoolean(user, "TLRPC$User", "deleted", false);
        s.support = MappedReflect.getBoolean(user, "TLRPC$User", "support", false);

        boolean normalHuman = !s.bot && !s.deleted && !s.support;

        // Channel/group participant lists often hold min TL_user objects whose mutual_contact flag
        // is omitted on the wire. Consult ContactsController.contactsDict (SQLite-backed RAM map)
        // so contacts show accurate Mutual badges even right after a cold start.
        if (normalHuman && s.peerId > 0L && !s.mutualContact
                && cfg.isBadgeEnabled(PeerBadgeKind.MUTUAL_CONTACT)) {
            Object tlContact = lookupContactEntry(account, s.peerId);
            if (tlContact != null && readTlContactMutual(tlContact)) {
                s.mutualContact = true;
            }
        }
        if (forProfile) {
            s.restricted = MappedReflect.getBoolean(user, "TLRPC$User", "restricted", false);
            s.contactRequirePremium = MappedReflect.getBoolean(user, "TLRPC$User", "contact_require_premium", false);
            s.paidStars = MappedReflect.getLong(user, "TLRPC$User", "send_paid_messages_stars", 0L);
        }

        if (s.peerId > 0L && cfg.isBadgeEnabled(PeerBadgeKind.BLOCKED)) {
            s.blocked = MessageSnapshotExtractor.isPeerBlockedInTelegram(account, s.peerId);
        }

        boolean needUserFull = s.peerId > 0L && ((!s.blocked && cfg.isBadgeEnabled(PeerBadgeKind.BLOCKED))
                || (forProfile && normalHuman && (cfg.isBadgeEnabled(PeerBadgeKind.PRIVATE_RESTRICTIONS)
                || cfg.isBadgeEnabled(PeerBadgeKind.PREMIUM_REQUIRED))));
        if (needUserFull) {
            try {
                Object uf = mc.getUserFull(s.peerId);
                if (uf != null) {
                    if (MappedReflect.getBoolean(uf, "TLRPC$UserFull", "blocked", false)) s.blocked = true;
                    if (forProfile) {
                        if (MappedReflect.getBoolean(uf, "TLRPC$UserFull", "contact_require_premium", false)) {
                            s.contactRequirePremium = true;
                        }
                        s.noForwardsPeer = MappedReflect.getBoolean(uf, "TLRPC$UserFull", "noforwards_peer_enabled", false);
                        s.voiceForbidden = MappedReflect.getBoolean(uf, "TLRPC$UserFull", "voice_messages_forbidden", false);
                        s.readDatesPrivate = MappedReflect.getBoolean(uf, "TLRPC$UserFull", "read_dates_private", false);
                    }
                }
            } catch (Throwable ignored) {}
        }

        populateTeleVipLocalFlags(s, cfg, forProfile);
        return s;
    }

    private static PeerSnapshot extractChatSnapshot(
            Object chat, long chatId, long dialogId, Config cfg, boolean forProfile) {
        PeerSnapshot s = new PeerSnapshot();
        s.isChat = true;
        s.peerId = chatId > 0L ? chatId : MappedReflect.getLong(chat, "TLRPC$Chat", "id", 0L);
        s.dialogId = dialogId != 0L ? dialogId : (s.peerId > 0L ? -s.peerId : 0L);

        s.creator = MappedReflect.getBoolean(chat, "TLRPC$Chat", "creator", false);
        s.admin = !s.creator && (hasActiveAdminRights(MappedReflect.getObject(chat, "TLRPC$Chat", "admin_rights"))
                || MappedReflect.getBoolean(chat, "TLRPC$Chat", "moderator", false));
        s.broadcast = MappedReflect.getBoolean(chat, "TLRPC$Chat", "broadcast", false);
        s.megagroup = MappedReflect.getBoolean(chat, "TLRPC$Chat", "megagroup", false);
        s.forum = MappedReflect.getBoolean(chat, "TLRPC$Chat", "forum", false);
        s.gigagroup = MappedReflect.getBoolean(chat, "TLRPC$Chat", "gigagroup", false);
        s.monoforum = MappedReflect.getBoolean(chat, "TLRPC$Chat", "monoforum", false);
        if (forProfile) {
            s.restricted = MappedReflect.getBoolean(chat, "TLRPC$Chat", "restricted", false);
            s.noForwards = MappedReflect.getBoolean(chat, "TLRPC$Chat", "noforwards", false);
            s.slowmodeEnabled = MappedReflect.getBoolean(chat, "TLRPC$Chat", "slowmode_enabled", false);
            s.joinToSend = MappedReflect.getBoolean(chat, "TLRPC$Chat", "join_to_send", false);
            s.joinRequest = MappedReflect.getBoolean(chat, "TLRPC$Chat", "join_request", false);
            s.paidStars = MappedReflect.getLong(chat, "TLRPC$Chat", "send_paid_messages_stars", 0L);
        }

        populateTeleVipLocalFlags(s, cfg, forProfile);
        return s;
    }

    private static void populateTeleVipLocalFlags(PeerSnapshot s, Config cfg, boolean forProfile) {
        boolean needShadow = cfg.isBadgeEnabled(PeerBadgeKind.SHADOW_BANNED);
        boolean needWhitelist = forProfile && cfg.isBadgeEnabled(PeerBadgeKind.FILTER_WHITELIST);
        if (!needShadow && !needWhitelist) return;

        MessageFilterConfig.State fst = MessageFilterConfig.getState();
        if (fst == null) return;
        if (needShadow && s.peerId > 0L) {
            long normPeer = MessageFilterConfig.normalizePeerId(s.peerId);
            s.shadowBanned = fst.isShadowBanned(normPeer);
        }
        if (needWhitelist && s.dialogId != 0L) {
            s.filterWhitelisted = fst.isChatWhitelisted(s.dialogId);
        }
    }

    // -------------------------------------------------------------------------
    // Group admin & contact lookups
    // -------------------------------------------------------------------------

    static boolean resolveActiveGroupContext(View parentView, ActiveGroupContext out) {
        if (parentView == null || out == null) return false;
        Class<?> rvCls = getRecyclerViewClass();
        if (rvCls == null || !rvCls.isInstance(parentView)) return false;
        Class<?> caCls = getChatActivityClass();
        if (caCls == null) return false;
        try {
            // ChatActivity's anonymous chatListView extends ChatActivityListView; both carry
            // synthetic this$0 fields of type ChatActivity pointing to the same outer instance.
            Field caField = resolveCachedField(
                    RV_CHAT_ACTIVITY_FIELD_CACHE,
                    parentView.getClass(),
                    cls -> findFirstFieldOfType(cls, caCls));
            if (caField == null) return false;
            Object chatActivity = caField.get(parentView);
            if (chatActivity == null) return false;
            Object currentChat = MappedReflect.getObject(chatActivity, "ChatActivity", "currentChat");
            if (currentChat == null || !isChatInstance(currentChat)) return false;
            long chatId = MappedReflect.getLong(currentChat, "TLRPC$Chat", "id", 0L);
            if (chatId <= 0L) return false;
            out.chatId = chatId;
            out.account = MappedReflect.getInt(chatActivity, "BaseFragment", "currentAccount", -1);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static int lookupGroupMemberRole(MessagesController mc, long chatId, long userId) {
        if (mc == null || chatId <= 0L || userId <= 0L) return PeerBadgeResolver.GROUP_ROLE_NONE;
        Object mcObj = mc.getMessagesControllerObject();
        if (mcObj == null) return PeerBadgeResolver.GROUP_ROLE_NONE;

        Class<?> chCreatorCls = ClassLoad.getClass(ClassNames.TL_CHANNEL_PARTICIPANT_CREATOR, Utils.classLoader, false);
        Class<?> chAdminCls = ClassLoad.getClass(ClassNames.TL_CHANNEL_PARTICIPANT_ADMIN, Utils.classLoader, false);

        // 1. Supergroup admin cache: MessagesController.channelAdmins (LongSparseArray<LongSparseArray<ChannelParticipant>>)
        Object outerLsa = MappedReflect.getObject(mcObj, "MessagesController", "channelAdmins");
        if (outerLsa != null) {
            try {
                Method getM = MappedReflect.resolveMethodInHierarchy(
                        outerLsa.getClass(), "LongSparseArray", "get", long.class);
                if (getM != null) {
                    Object innerLsa = getM.invoke(outerLsa, chatId);
                    if (innerLsa != null) {
                        Method innerGet = innerLsa.getClass() == outerLsa.getClass()
                                ? getM
                                : MappedReflect.resolveMethodInHierarchy(
                                        innerLsa.getClass(), "LongSparseArray", "get", long.class);
                        if (innerGet != null) {
                            Object part = innerGet.invoke(innerLsa, userId);
                            if (part != null) {
                                if (chCreatorCls != null && chCreatorCls.isInstance(part)) {
                                    return PeerBadgeResolver.GROUP_ROLE_OWNER;
                                }
                                if (chAdminCls != null && chAdminCls.isInstance(part)) {
                                    return PeerBadgeResolver.GROUP_ROLE_ADMIN;
                                }
                            }
                        }
                        return PeerBadgeResolver.GROUP_ROLE_NONE;
                    }
                }
            } catch (Throwable ignored) {}
        }

        // 2. Basic group fallback: MessagesController.getChatFull(chatId).participants.participants
        try {
            Object chatFull = mc.getChatFull(chatId);
            Object cps = MappedReflect.getObject(chatFull, "TLRPC$ChatFull", "participants");
            Object listObj = MappedReflect.getObject(cps, "TLRPC$ChatParticipants", "participants");
            if (!(listObj instanceof List)) return PeerBadgeResolver.GROUP_ROLE_NONE;
            List<?> parts = (List<?>) listObj;
            int size = parts.size();
            long now = System.currentTimeMillis();
            CachedParticipantRoles cachedRoles = GROUP_ROLES_CACHE.get(parts);
            if (cachedRoles == null
                    || cachedRoles.size != size
                    || (now - cachedRoles.builtAtMs) >= PARTICIPANTS_CACHE_TTL_MS) {
                Class<?> grCreatorCls = ClassLoad.getClass(ClassNames.TL_CHAT_PARTICIPANT_CREATOR, Utils.classLoader, false);
                Class<?> grAdminCls = ClassLoad.getClass(ClassNames.TL_CHAT_PARTICIPANT_ADMIN, Utils.classLoader, false);
                Class<?> chPartBaseCls = (chCreatorCls != null && chCreatorCls.getSuperclass() != Object.class)
                        ? chCreatorCls.getSuperclass()
                        : ((chAdminCls != null && chAdminCls.getSuperclass() != Object.class)
                                ? chAdminCls.getSuperclass() : null);
                Map<Long, Integer> rolesByUser = new HashMap<>(Math.max(4, size));
                for (int i = 0; i < size; i++) {
                    Object p = parts.get(i);
                    if (p == null) continue;
                    long uid = MappedReflect.getLong(p, "TLRPC$ChatParticipant", "user_id", 0L);
                    if (uid <= 0L) continue;
                    int role = PeerBadgeResolver.GROUP_ROLE_NONE;
                    if (grCreatorCls != null && grCreatorCls.isInstance(p)) {
                        role = PeerBadgeResolver.GROUP_ROLE_OWNER;
                    } else if (grAdminCls != null && grAdminCls.isInstance(p)) {
                        role = PeerBadgeResolver.GROUP_ROLE_ADMIN;
                    } else {
                        // Supergroup ChatFull wraps ChannelParticipant inside TL_chatChannelParticipant
                        Object wrapped = unwrapChannelParticipant(p, chPartBaseCls);
                        if (wrapped != null) {
                            if (chCreatorCls != null && chCreatorCls.isInstance(wrapped)) {
                                role = PeerBadgeResolver.GROUP_ROLE_OWNER;
                            } else if (chAdminCls != null && chAdminCls.isInstance(wrapped)) {
                                role = PeerBadgeResolver.GROUP_ROLE_ADMIN;
                            }
                        }
                    }
                    if (role != PeerBadgeResolver.GROUP_ROLE_NONE) {
                        rolesByUser.put(uid, role);
                    }
                }
                cachedRoles = new CachedParticipantRoles(size, now, rolesByUser);
                GROUP_ROLES_CACHE.put(parts, cachedRoles);
            }
            Integer hitRole = cachedRoles.rolesByUserId.get(userId);
            return hitRole != null ? hitRole : PeerBadgeResolver.GROUP_ROLE_NONE;
        } catch (Throwable ignored) {}
        return PeerBadgeResolver.GROUP_ROLE_NONE;
    }

    static Object unwrapChannelParticipant(Object chatParticipant, Class<?> chPartBaseClass) {
        if (chatParticipant == null) return null;
        Field f = resolveCachedField(
                CHAT_CHANNEL_PARTICIPANT_CACHE,
                chatParticipant.getClass(),
                cls -> {
                    Field found = chPartBaseClass != null
                            ? findUniqueDeclaredFieldOfType(cls, "channelParticipant", chPartBaseClass)
                            : null;
                    if (found == null) {
                        Field named = ReflectHelper.findFieldIfExists(cls, "channelParticipant");
                        if (named != null && !Modifier.isStatic(named.getModifiers())) {
                            named.setAccessible(true);
                            found = named;
                        }
                    }
                    return found;
                });
        return readObjField(chatParticipant, f);
    }

    private static Object lookupContactEntry(int account, long userId) {
        if (userId <= 0L) return null;
        Class<?> ccCls = ClassLoad.getClass(ClassNames.CONTACTS_CONTROLLER, Utils.classLoader, false);
        Method getInst = MappedReflect.resolveStaticMethod(ccCls, "ContactsController", "getInstance", int.class);
        if (getInst == null) return null;
        try {
            int useAcc = account >= 0 ? account : UserConfig.getSelectedAccount();
            Object cc = getInst.invoke(null, useAcc);
            Object dict = MappedReflect.getObject(cc, "ContactsController", "contactsDict");
            if (dict instanceof Map) {
                return ((Map<?, ?>) dict).get(Long.valueOf(userId));
            }
        } catch (Throwable ignored) {}
        return null;
    }

    static boolean readTlContactMutual(Object tlContact) {
        if (tlContact == null) return false;
        Field f = resolveCachedField(
                TL_CONTACT_MUTUAL_CACHE,
                tlContact.getClass(),
                cls -> findUniqueDeclaredFieldOfType(cls, "mutual", boolean.class));
        if (f == null) return false;
        try {
            return f.getBoolean(tlContact);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean hasActiveAdminRights(Object adminRights) {
        if (adminRights == null) return false;
        Field flagsField = resolveCachedField(
                ADMIN_RIGHTS_FLAGS_CACHE,
                adminRights.getClass(),
                cls -> findUniqueDeclaredFieldOfType(cls, "flags", int.class));
        if (flagsField == null) {
            return true;
        }
        try {
            return flagsField.getInt(adminRights) != 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Field resolveCachedField(
            ConcurrentHashMap<Class<?>, Field> cache,
            Class<?> cls,
            Function<Class<?>, Field> finder) {
        Field hit = cache.get(cls);
        if (hit != null) {
            return hit == NO_FIELD_SENTINEL ? null : hit;
        }
        Field found = finder.apply(cls);
        Field stored = found != null ? found : NO_FIELD_SENTINEL;
        Field prev = cache.putIfAbsent(cls, stored);
        Field resolved = prev != null ? prev : stored;
        return resolved == NO_FIELD_SENTINEL ? null : resolved;
    }

    // -------------------------------------------------------------------------
    // Story bar & Telegram class caches
    // -------------------------------------------------------------------------

    static boolean isStoryBarHost(View view) {
        if (view == null) return false;
        Class<?> dscCls = getDialogStoriesCellClass();
        Class<?> psvCls = getProfileStoriesViewClass();
        Class<?> cls = view.getClass();
        Boolean cached = STORY_BAR_CLASS_CACHE.get(cls);
        if (cached == null) {
            boolean match = isStoryBarViewClass(cls, dscCls, psvCls);
            STORY_BAR_CLASS_CACHE.putIfAbsent(cls, match);
            cached = match;
        }
        if (cached) return true;
        ViewParent p = view.getParent();
        for (int hops = 0; p != null && hops < 4; hops++, p = p.getParent()) {
            Class<?> pCls = p.getClass();
            Boolean parentMatch = STORY_BAR_PARENT_CLASS_CACHE.get(pCls);
            if (parentMatch == null) {
                boolean m = (dscCls != null && dscCls.isAssignableFrom(pCls))
                        || (psvCls != null && psvCls.isAssignableFrom(pCls))
                        || isStoryBarClassName(pCls.getName());
                STORY_BAR_PARENT_CLASS_CACHE.putIfAbsent(pCls, m);
                parentMatch = m;
            }
            if (parentMatch) {
                return true;
            }
        }
        return false;
    }

    static boolean isStoryBarViewClass(Class<?> cls, Class<?> dialogStoriesCellCls, Class<?> profileStoriesViewCls) {
        if (cls == null) return false;
        if (isStoryBarClassName(cls.getName())) return true;
        if (dialogStoriesCellCls != null) {
            if (dialogStoriesCellCls.isAssignableFrom(cls)
                    || cls.getEnclosingClass() == dialogStoriesCellCls
                    || findFirstFieldOfType(cls, dialogStoriesCellCls) != null) {
                return true;
            }
        }
        if (profileStoriesViewCls != null) {
            if (profileStoriesViewCls.isAssignableFrom(cls)
                    || cls.getEnclosingClass() == profileStoriesViewCls
                    || findFirstFieldOfType(cls, profileStoriesViewCls) != null) {
                return true;
            }
        }
        return false;
    }

    static boolean isStoryBarClassName(String className) {
        return className != null
                && (className.contains("DialogStoriesCell") || className.contains("ProfileStoriesView"));
    }

    static Class<?> getChatMessageCellClass() {
        Class<?> c = cachedChatMessageCellClass;
        if (c == null) {
            c = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
            if (c != null) cachedChatMessageCellClass = c;
        }
        return c;
    }

    static Class<?> getRecyclerViewClass() {
        Class<?> c = cachedRecyclerViewClass;
        if (c == null) {
            c = ClassLoad.getClass(ClassNames.RECYCLER_VIEW, Utils.classLoader, false);
            if (c != null) cachedRecyclerViewClass = c;
        }
        return c;
    }

    static Class<?> getProfileActivityClass() {
        Class<?> c = cachedProfileActivityClass;
        if (c == null) {
            c = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY, Utils.classLoader, false);
            if (c != null) cachedProfileActivityClass = c;
        }
        return c;
    }

    private static Class<?> getDialogStoriesCellClass() {
        Class<?> c = cachedDialogStoriesCellClass;
        if (c == null) {
            c = ClassLoad.getClass(ClassNames.DIALOG_STORIES_CELL, Utils.classLoader, false);
            if (c != null) cachedDialogStoriesCellClass = c;
        }
        return c;
    }

    private static Class<?> getProfileStoriesViewClass() {
        Class<?> c = cachedProfileStoriesViewClass;
        if (c == null) {
            c = ClassLoad.getClass(ClassNames.PROFILE_STORIES_VIEW, Utils.classLoader, false);
            if (c != null) cachedProfileStoriesViewClass = c;
        }
        return c;
    }

    static Class<?> getUserClass() {
        Class<?> c = cachedUserClass;
        if (c == null) {
            c = ClassLoad.getClass(ClassNames.TLRPC_USER, Utils.classLoader, false);
            if (c != null) cachedUserClass = c;
        }
        return c;
    }

    private static Class<?> getChatClass() {
        Class<?> c = cachedChatClass;
        if (c == null) {
            c = ClassLoad.getClass(ClassNames.TLRPC_CHAT, Utils.classLoader, false);
            if (c != null) cachedChatClass = c;
        }
        return c;
    }

    private static Class<?> getChatActivityClass() {
        Class<?> c = cachedChatActivityClass;
        if (c == null) {
            c = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            if (c != null) cachedChatActivityClass = c;
        }
        return c;
    }

    private static boolean isUserInstance(Object obj) {
        Class<?> uc = getUserClass();
        return obj != null && uc != null && uc.isInstance(obj);
    }

    private static boolean isChatInstance(Object obj) {
        Class<?> cc = getChatClass();
        return obj != null && cc != null && cc.isInstance(obj);
    }

    // -------------------------------------------------------------------------
    // ImageReceiver & AvatarStoryParams R8-safe reflection
    // -------------------------------------------------------------------------

    static void ensureImageReceiverReflection(Object ir) {
        if (imageReceiverScanned || ir == null) return;
        synchronized (PeerBadgeSnapshotExtractor.class) {
            if (imageReceiverScanned) return;
            Class<?> irCls = ClassLoad.getClass(ClassNames.IMAGE_RECEIVER, Utils.classLoader, false);
            if (irCls == null) irCls = ir.getClass();

            imgXField = findTypedField(irCls, "ImageReceiver", "imageX", float.class);
            imgYField = findTypedField(irCls, "ImageReceiver", "imageY", float.class);
            imgWField = findTypedField(irCls, "ImageReceiver", "imageW", float.class);
            imgHField = findTypedField(irCls, "ImageReceiver", "imageH", float.class);
            imgParentViewField = findMappedOrUniqueField(irCls, "ImageReceiver", "parentView", View.class);
            imgVisibleField = findTypedField(irCls, "ImageReceiver", "isVisible", boolean.class);
            imgAlphaField = resolveImageReceiverAlphaField(irCls);
            imgGetAlphaMethod = resolveImageReceiverAlphaGetter(irCls);
            imageReceiverScanned = true;
        }
    }

    static void ensureParamsReflection(Class<?> paramsCls) {
        if (paramsReflectionScanned || paramsCls == null) return;
        synchronized (PeerBadgeSnapshotExtractor.class) {
            if (paramsReflectionScanned) return;
            paramsOrigRectField = findMappedOrUniqueField(paramsCls, "AvatarStoryParams", "originalAvatarRect", RectF.class);
            paramsIsDialogStoriesCellField = findTypedField(paramsCls, "AvatarStoryParams", "isDialogStoriesCell", boolean.class);
            paramsAlphaField = resolveParamsAlphaField(paramsCls);
            paramsGetAlphaMethod = paramsAlphaField == null ? resolveParamsAlphaGetter(paramsCls) : null;
            paramsReflectionScanned = true;
        }
    }

    static Field resolveImageReceiverAlphaField(Class<?> irCls) {
        return findMappedOrUniqueField(irCls, "ImageReceiver", "overrideAlpha", float.class);
    }

    static Method resolveImageReceiverAlphaGetter(Class<?> irCls) {
        return findZeroArgMethod(irCls, "ImageReceiver", "getAlpha", float.class);
    }

    static Field resolveParamsAlphaField(Class<?> paramsCls) {
        return findMappedOrUniqueField(paramsCls, "AvatarStoryParams", "alpha", float.class);
    }

    static Method resolveParamsAlphaGetter(Class<?> paramsCls) {
        return findZeroArgMethod(paramsCls, "AvatarStoryParams", "getAlpha", float.class);
    }

    static View readImageReceiverParentView(Object ir) {
        Object v = readObjField(ir, imgParentViewField);
        return v instanceof View ? (View) v : null;
    }

    static boolean isImageReceiverVisible(Object ir) {
        return imgVisibleField == null || ir == null || readBoolField(ir, imgVisibleField);
    }

    static float readImageReceiverAlpha(Object ir) {
        return readFloat(ir, imgAlphaField, imgGetAlphaMethod, 1f);
    }

    static float readImageReceiverX(Object ir) {
        return readFloat(ir, imgXField, null, 0f);
    }

    static float readImageReceiverY(Object ir) {
        return readFloat(ir, imgYField, null, 0f);
    }

    static float readImageReceiverW(Object ir) {
        return readFloat(ir, imgWField, null, 0f);
    }

    static float readImageReceiverH(Object ir) {
        return readFloat(ir, imgHField, null, 0f);
    }

    static RectF readParamsOriginalRect(Object params) {
        if (params == null || paramsOrigRectField == null) return null;
        try {
            Object v = paramsOrigRectField.get(params);
            if (v instanceof RectF) return (RectF) v;
        } catch (Throwable ignored) {}
        return null;
    }

    static boolean isDialogStoriesCell(Object params) {
        if (params == null || paramsIsDialogStoriesCellField == null) return false;
        return readBoolField(params, paramsIsDialogStoriesCellField);
    }

    static float readParamsAlpha(Object params) {
        return readFloat(params, paramsAlphaField, paramsGetAlphaMethod, 1f);
    }

    static float readFloat(Object target, Field field, Method getter, float defaultValue) {
        if (target == null) return defaultValue;
        try {
            if (field != null) return field.getFloat(target);
            if (getter != null) {
                Object res = getter.invoke(target);
                if (res instanceof Float) return (Float) res;
            }
        } catch (Throwable ignored) {}
        return defaultValue;
    }

    // -------------------------------------------------------------------------
    // Shared reflection utilities (backed by MappedReflect)
    // -------------------------------------------------------------------------

    static Field findMappedOrUniqueField(Class<?> cls, String owner, String key, Class<?> expectedType) {
        Field mapped = findTypedField(cls, owner, key, expectedType);
        if (mapped != null) return mapped;
        return findUniqueFieldOfType(cls, null, expectedType);
    }

    static Field findTypedField(Class<?> cls, String owner, String key, Class<?> expectedType) {
        if (cls == null || key == null || expectedType == null) return null;
        Field f = MappedReflect.resolveField(cls, owner, key);
        if (f != null && !Modifier.isStatic(f.getModifiers()) && f.getType() == expectedType) {
            f.setAccessible(true);
            return f;
        }
        Field raw = ReflectHelper.findFieldIfExists(cls, key);
        if (raw != null && raw != f && !Modifier.isStatic(raw.getModifiers()) && raw.getType() == expectedType) {
            raw.setAccessible(true);
            return raw;
        }
        return null;
    }

    static Method findZeroArgMethod(Class<?> cls, String owner, String key, Class<?> exactReturnType) {
        if (cls == null || key == null || exactReturnType == null) return null;
        Method m = MappedReflect.resolveMethod(cls, owner, key);
        if (isMatchingZeroArgMethod(m, exactReturnType)) {
            m.setAccessible(true);
            return m;
        }
        String mapped = owner != null ? Obfuscate.getMethodName(owner, key) : key;
        if (mapped != null && !mapped.isEmpty()) {
            Method hm = ReflectHelper.findMethodInHierarchy(cls, mapped);
            if (isMatchingZeroArgMethod(hm, exactReturnType)) {
                hm.setAccessible(true);
                return hm;
            }
        }
        if (!key.equals(mapped)) {
            Method raw = ReflectHelper.findMethodInHierarchy(cls, key);
            if (isMatchingZeroArgMethod(raw, exactReturnType)) {
                raw.setAccessible(true);
                return raw;
            }
        }
        return null;
    }

    private static boolean isMatchingZeroArgMethod(Method m, Class<?> returnType) {
        return m != null
                && !Modifier.isStatic(m.getModifiers())
                && m.getParameterCount() == 0
                && m.getReturnType() == returnType;
    }

    static Field findFirstFieldOfType(Class<?> cls, Class<?> exactType) {
        if (cls == null || exactType == null) return null;
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Field f : cur.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == exactType) {
                    f.setAccessible(true);
                    return f;
                }
            }
        }
        return null;
    }

    /**
     * Locates a field by {@code preferredName} (if present), or falls back to the unique non-static
     * field of {@code exactType} declared directly on {@code cls} (avoiding inherited base fields
     * such as {@code TLObject.disableFree} / {@code TLObject.networkType}).
     */
    static Field findUniqueDeclaredFieldOfType(Class<?> cls, String preferredName, Class<?> exactType) {
        if (cls == null || exactType == null) return null;
        if (preferredName != null) {
            Field named = ReflectHelper.findFieldIfExists(cls, preferredName);
            if (named != null && !Modifier.isStatic(named.getModifiers()) && named.getType() == exactType) {
                named.setAccessible(true);
                return named;
            }
        }
        Field unique = null;
        int matches = 0;
        for (Field f : cls.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) && f.getType() == exactType) {
                unique = f;
                matches++;
                if (matches > 1) return null;
            }
        }
        if (matches == 1 && unique != null) {
            unique.setAccessible(true);
            return unique;
        }
        return null;
    }

    static Field findUniqueFieldOfType(Class<?> cls, String preferredName, Class<?> exactType) {
        if (cls == null || exactType == null) return null;
        if (preferredName != null) {
            Field named = ReflectHelper.findFieldIfExists(cls, preferredName);
            if (named != null && !Modifier.isStatic(named.getModifiers()) && named.getType() == exactType) {
                named.setAccessible(true);
                return named;
            }
        }
        Field unique = null;
        int matches = 0;
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Field f : cur.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == exactType) {
                    unique = f;
                    matches++;
                    if (matches > 1) return null;
                }
            }
        }
        if (matches == 1 && unique != null) {
            unique.setAccessible(true);
            return unique;
        }
        return null;
    }

    private static Field resolveNoFieldSentinel() {
        try {
            return PeerBadgeSnapshotExtractor.class.getDeclaredField("SENTINEL_HOLDER");
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean readBoolField(Object obj, Field f) {
        if (obj == null || f == null) return false;
        try {
            return f.getBoolean(obj);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Object readObjField(Object obj, Field f) {
        if (obj == null || f == null) return null;
        try {
            return f.get(obj);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
