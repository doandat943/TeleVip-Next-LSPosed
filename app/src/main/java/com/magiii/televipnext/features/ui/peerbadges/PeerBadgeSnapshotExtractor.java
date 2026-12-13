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

/**
 * Telegram entity reflection cache, peer snapshot extractor, contact/admin role lookups,
 * and R8-safe {@code ImageReceiver} / {@code AvatarStoryParams} accessors for {@link PeerBadges}.
 */
final class PeerBadgeSnapshotExtractor {

    @SuppressWarnings("unused")
    private static final Object SENTINEL_HOLDER = null;

    // Entity & view reflection caches
    private static final ConcurrentHashMap<Class<?>, UserFieldSet> USER_FIELDS_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, ChatFieldSet> CHAT_FIELDS_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, UserFullFieldSet> USER_FULL_FIELDS_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> ADMIN_RIGHTS_FLAGS_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> TL_CONTACT_MUTUAL_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> CHAT_CHANNEL_PARTICIPANT_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> RV_CHAT_ACTIVITY_FIELD_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Boolean> STORY_BAR_CLASS_CACHE = new ConcurrentHashMap<>();
    private static final Field NO_FIELD_SENTINEL = resolveNoFieldSentinel();
    private static final Class<?> CLASS_NOT_FOUND = void.class;

    private static volatile boolean contactsControllerScanned = false;
    private static volatile Method contactsGetInstanceMethod;
    private static volatile Field contactsDictField;

    private static volatile boolean groupAdminReflectionScanned = false;
    private static volatile Class<?> cachedChatActivityClass;
    private static volatile Field chatActivityCurrentChatField;
    private static volatile Field mcChannelAdminsField;
    private static volatile Method lsaGetMethod;
    private static volatile Class<?> cachedChCreatorClass;
    private static volatile Class<?> cachedChAdminClass;
    private static volatile Class<?> cachedChPartBaseClass;
    private static volatile Class<?> cachedGrCreatorClass;
    private static volatile Class<?> cachedGrAdminClass;
    private static volatile Field chatFullParticipantsField;
    private static volatile Field chatParticipantsListField;
    private static volatile Field chatParticipantUserIdField;

    // ImageReceiver & AvatarStoryParams reflection caches
    private static volatile boolean imageReceiverScanned = false;
    private static volatile Field imgXField;
    private static volatile Field imgYField;
    private static volatile Field imgWField;
    private static volatile Field imgHField;
    private static volatile Field imgParentViewField;
    private static volatile Field imgVisibleField;
    private static volatile Field imgAlphaField;
    private static volatile Method imgGetXMethod;
    private static volatile Method imgGetYMethod;
    private static volatile Method imgGetWMethod;
    private static volatile Method imgGetHMethod;
    private static volatile Method imgGetParentViewMethod;
    private static volatile Method imgGetVisibleMethod;
    private static volatile Method imgGetAlphaMethod;

    private static volatile boolean paramsReflectionScanned = false;
    private static volatile Field paramsOrigRectField;
    private static volatile Field paramsIsDialogStoriesCellField;
    private static volatile Field paramsAlphaField;
    private static volatile Method paramsGetAlphaMethod;

    private static volatile Class<?> cachedUserClass;
    private static volatile Class<?> cachedChatClass;
    private static volatile Class<?> cachedChatMessageCellClass;
    private static volatile Class<?> cachedRecyclerViewClass;
    private static volatile Class<?> cachedProfileActivityClass;
    private static volatile Class<?> cachedDialogStoriesCellClass;
    private static volatile Class<?> cachedProfileStoriesViewClass;

    private static final class UserFieldSet {
        final Field id;
        final Field mutualContact;
        final Field closeFriend;
        final Field bot;
        final Field botChatHistory;
        final Field botCanEdit;
        final Field botNoChats;
        final Field botBusiness;
        final Field botInlineGeo;
        final Field botInlinePlaceholder;
        final Field botForumView;
        final Field deleted;
        final Field support;
        final Field contactRequirePremium;
        final Field restricted;
        final Field paidStars;

        UserFieldSet(Class<?> cls) {
            id = findTypedField(cls, "TLRPC$User", "id", long.class);
            mutualContact = findTypedField(cls, "TLRPC$User", "mutual_contact", boolean.class);
            closeFriend = findTypedField(cls, "TLRPC$User", "close_friend", boolean.class);
            bot = findTypedField(cls, "TLRPC$User", "bot", boolean.class);
            botChatHistory = findTypedField(cls, "TLRPC$User", "bot_chat_history", boolean.class);
            botCanEdit = findTypedField(cls, "TLRPC$User", "bot_can_edit", boolean.class);
            botNoChats = findTypedField(cls, "TLRPC$User", "bot_nochats", boolean.class);
            botBusiness = findTypedField(cls, "TLRPC$User", "bot_business", boolean.class);
            botInlineGeo = findTypedField(cls, "TLRPC$User", "bot_inline_geo", boolean.class);
            botInlinePlaceholder = findTypedField(cls, "TLRPC$User", "bot_inline_placeholder", String.class);
            botForumView = findTypedField(cls, "TLRPC$User", "bot_forum_view", boolean.class);
            deleted = findTypedField(cls, "TLRPC$User", "deleted", boolean.class);
            support = findTypedField(cls, "TLRPC$User", "support", boolean.class);
            contactRequirePremium = findTypedField(cls, "TLRPC$User", "contact_require_premium", boolean.class);
            restricted = findTypedField(cls, "TLRPC$User", "restricted", boolean.class);
            paidStars = findTypedField(cls, "TLRPC$User", "send_paid_messages_stars", long.class);
        }
    }

    private static final class ChatFieldSet {
        final Field id;
        final Field creator;
        final Field adminRights;
        final Field moderator;
        final Field broadcast;
        final Field megagroup;
        final Field forum;
        final Field gigagroup;
        final Field monoforum;
        final Field noForwards;
        final Field slowmodeEnabled;
        final Field restricted;
        final Field joinToSend;
        final Field joinRequest;
        final Field paidStars;

        ChatFieldSet(Class<?> cls) {
            id = findTypedField(cls, "TLRPC$Chat", "id", long.class);
            creator = findTypedField(cls, "TLRPC$Chat", "creator", boolean.class);
            adminRights = findAnyField(cls, "TLRPC$Chat", "admin_rights");
            moderator = findTypedField(cls, "TLRPC$Chat", "moderator", boolean.class);
            broadcast = findTypedField(cls, "TLRPC$Chat", "broadcast", boolean.class);
            megagroup = findTypedField(cls, "TLRPC$Chat", "megagroup", boolean.class);
            forum = findTypedField(cls, "TLRPC$Chat", "forum", boolean.class);
            gigagroup = findTypedField(cls, "TLRPC$Chat", "gigagroup", boolean.class);
            monoforum = findTypedField(cls, "TLRPC$Chat", "monoforum", boolean.class);
            noForwards = findTypedField(cls, "TLRPC$Chat", "noforwards", boolean.class);
            slowmodeEnabled = findTypedField(cls, "TLRPC$Chat", "slowmode_enabled", boolean.class);
            restricted = findTypedField(cls, "TLRPC$Chat", "restricted", boolean.class);
            joinToSend = findTypedField(cls, "TLRPC$Chat", "join_to_send", boolean.class);
            joinRequest = findTypedField(cls, "TLRPC$Chat", "join_request", boolean.class);
            paidStars = findTypedField(cls, "TLRPC$Chat", "send_paid_messages_stars", long.class);
        }
    }

    private static final class UserFullFieldSet {
        final Field blocked;
        final Field contactRequirePremium;
        final Field noForwardsPeer;
        final Field voiceForbidden;
        final Field readDatesPrivate;

        UserFullFieldSet(Class<?> cls) {
            blocked = findTypedField(cls, "TLRPC$UserFull", "blocked", boolean.class);
            contactRequirePremium = findTypedField(cls, "TLRPC$UserFull", "contact_require_premium", boolean.class);
            noForwardsPeer = findTypedField(cls, "TLRPC$UserFull", "noforwards_peer_enabled", boolean.class);
            voiceForbidden = findTypedField(cls, "TLRPC$UserFull", "voice_messages_forbidden", boolean.class);
            readDatesPrivate = findTypedField(cls, "TLRPC$UserFull", "read_dates_private", boolean.class);
        }
    }

    private PeerBadgeSnapshotExtractor() {}

    // -------------------------------------------------------------------------
    // Snapshot extraction (User / UserFull / Chat / TeleVip local state)
    // -------------------------------------------------------------------------

    private static final long PARTICIPANTS_CACHE_TTL_MS = 2000L;

    static final class ActiveGroupContext {
        final long chatId;
        final int account;

        ActiveGroupContext(long chatId, int account) {
            this.chatId = chatId;
            this.account = account;
        }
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
            UserFieldSet fs = getUserFields(entity.getClass());
            long uid = readLongField(entity, fs.id);
            return uid > 0L ? uid : 0L;
        }
        if (isChatInstance(entity)) {
            ChatFieldSet fs = getChatFields(entity.getClass());
            long cid = readLongField(entity, fs.id);
            return cid > 0L ? -cid : 0L;
        }
        return 0L;
    }

    static boolean isPlainUserDialogId(long dialogId) {
        return dialogId > 0L && (dialogId >>> 56) == 0L;
    }

    private static PeerSnapshot extractUserSnapshot(
            MessagesController mc, int account, Object user, long userId, Config cfg, boolean forProfile) {
        UserFieldSet fs = getUserFields(user.getClass());
        PeerSnapshot s = new PeerSnapshot();
        s.isChat = false;
        s.peerId = userId > 0L ? userId : readLongField(user, fs.id);
        s.dialogId = s.peerId;

        s.mutualContact = readBoolField(user, fs.mutualContact);
        s.closeFriend = readBoolField(user, fs.closeFriend);
        s.bot = readBoolField(user, fs.bot);
        if (s.bot) {
            s.botCanEdit = readBoolField(user, fs.botCanEdit);
            if (forProfile) {
                s.botChatHistory = readBoolField(user, fs.botChatHistory);
                s.botNoChats = readBoolField(user, fs.botNoChats);
                s.botBusiness = readBoolField(user, fs.botBusiness);
                s.botInlineGeo = readBoolField(user, fs.botInlineGeo);
                s.botInline = readObjField(user, fs.botInlinePlaceholder) instanceof String;
                s.botForumView = readBoolField(user, fs.botForumView);
            }
        }
        s.deleted = readBoolField(user, fs.deleted);
        s.support = readBoolField(user, fs.support);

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
            s.restricted = readBoolField(user, fs.restricted);
            s.contactRequirePremium = readBoolField(user, fs.contactRequirePremium);
            s.paidStars = readLongField(user, fs.paidStars);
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
                    UserFullFieldSet ufs = getUserFullFields(uf.getClass());
                    if (readBoolField(uf, ufs.blocked)) s.blocked = true;
                    if (forProfile) {
                        if (readBoolField(uf, ufs.contactRequirePremium)) s.contactRequirePremium = true;
                        s.noForwardsPeer = readBoolField(uf, ufs.noForwardsPeer);
                        s.voiceForbidden = readBoolField(uf, ufs.voiceForbidden);
                        s.readDatesPrivate = readBoolField(uf, ufs.readDatesPrivate);
                    }
                }
            } catch (Throwable ignored) {}
        }

        populateTeleVipLocalFlags(s, cfg, forProfile);
        return s;
    }

    private static PeerSnapshot extractChatSnapshot(
            Object chat, long chatId, long dialogId, Config cfg, boolean forProfile) {
        ChatFieldSet fs = getChatFields(chat.getClass());
        PeerSnapshot s = new PeerSnapshot();
        s.isChat = true;
        s.peerId = chatId > 0L ? chatId : readLongField(chat, fs.id);
        s.dialogId = dialogId != 0L ? dialogId : (s.peerId > 0L ? -s.peerId : 0L);

        s.creator = readBoolField(chat, fs.creator);
        s.admin = !s.creator && (hasActiveAdminRights(readObjField(chat, fs.adminRights)) || readBoolField(chat, fs.moderator));
        s.broadcast = readBoolField(chat, fs.broadcast);
        s.megagroup = readBoolField(chat, fs.megagroup);
        s.forum = readBoolField(chat, fs.forum);
        s.gigagroup = readBoolField(chat, fs.gigagroup);
        s.monoforum = readBoolField(chat, fs.monoforum);
        if (forProfile) {
            s.restricted = readBoolField(chat, fs.restricted);
            s.noForwards = readBoolField(chat, fs.noForwards);
            s.slowmodeEnabled = readBoolField(chat, fs.slowmodeEnabled);
            s.joinToSend = readBoolField(chat, fs.joinToSend);
            s.joinRequest = readBoolField(chat, fs.joinRequest);
            s.paidStars = readLongField(chat, fs.paidStars);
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

    static ActiveGroupContext resolveActiveGroupContext(View parentView) {
        if (parentView == null) return null;
        Class<?> rvCls = getRecyclerViewClass();
        if (rvCls == null || !rvCls.isInstance(parentView)) return null;
        ensureGroupAdminReflection();
        Class<?> caCls = cachedChatActivityClass;
        Field curChatF = chatActivityCurrentChatField;
        if (caCls == null || curChatF == null) return null;
        try {
            Class<?> pvCls = parentView.getClass();
            Field caField = RV_CHAT_ACTIVITY_FIELD_CACHE.get(pvCls);
            if (caField == null) {
                // ChatActivity's anonymous chatListView extends ChatActivityListView; both carry
                // synthetic this$0 fields of type ChatActivity pointing to the same outer instance.
                Field found = findFirstFieldOfType(pvCls, caCls);
                caField = found != null ? found : NO_FIELD_SENTINEL;
                RV_CHAT_ACTIVITY_FIELD_CACHE.putIfAbsent(pvCls, caField);
            }
            if (caField == NO_FIELD_SENTINEL) return null;
            Object chatActivity = caField.get(parentView);
            if (chatActivity == null) return null;
            Object currentChat = curChatF.get(chatActivity);
            if (currentChat == null || !isChatInstance(currentChat)) return null;
            long chatId = readLongField(currentChat, getChatFields(currentChat.getClass()).id);
            if (chatId <= 0L) return null;
            int acc = MappedReflect.getInt(chatActivity, "BaseFragment", "currentAccount", -1);
            return new ActiveGroupContext(chatId, acc);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static long resolveActiveGroupChatId(View parentView) {
        ActiveGroupContext ctx = resolveActiveGroupContext(parentView);
        return ctx != null ? ctx.chatId : 0L;
    }

    static int lookupGroupMemberRole(MessagesController mc, long chatId, long userId) {
        if (mc == null || chatId <= 0L || userId <= 0L) return PeerBadgeResolver.GROUP_ROLE_NONE;
        ensureGroupAdminReflection();
        Object mcObj = mc.getMessagesControllerObject();
        if (mcObj == null) return PeerBadgeResolver.GROUP_ROLE_NONE;

        // 1. Supergroup admin cache: MessagesController.channelAdmins (LongSparseArray<LongSparseArray<ChannelParticipant>>)
        Field adminsF = mcChannelAdminsField;
        if (adminsF != null) {
            try {
                Object outerLsa = adminsF.get(mcObj);
                if (outerLsa != null) {
                    Method getM = resolveLongSparseArrayGet(outerLsa.getClass());
                    if (getM != null) {
                        Object innerLsa = getM.invoke(outerLsa, chatId);
                        if (innerLsa != null) {
                            Method innerGet = innerLsa.getClass() == outerLsa.getClass()
                                    ? getM : resolveLongSparseArrayGet(innerLsa.getClass());
                            if (innerGet != null) {
                                Object part = innerGet.invoke(innerLsa, userId);
                                if (part != null) {
                                    if (cachedChCreatorClass != null && cachedChCreatorClass.isInstance(part)) {
                                        return PeerBadgeResolver.GROUP_ROLE_OWNER;
                                    }
                                    if (cachedChAdminClass != null && cachedChAdminClass.isInstance(part)) {
                                        return PeerBadgeResolver.GROUP_ROLE_ADMIN;
                                    }
                                }
                            }
                            return PeerBadgeResolver.GROUP_ROLE_NONE;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        // 2. Basic group fallback: MessagesController.getChatFull(chatId).participants.participants
        try {
            Object chatFull = mc.getChatFull(chatId);
            if (chatFull == null) return PeerBadgeResolver.GROUP_ROLE_NONE;
            Field cfPartF = chatFullParticipantsField;
            if (cfPartF == null) {
                cfPartF = findAnyField(chatFull.getClass(), "TLRPC$ChatFull", "participants");
                if (cfPartF != null) chatFullParticipantsField = cfPartF;
            }
            Object cps = readObjField(chatFull, cfPartF);
            if (cps == null) return PeerBadgeResolver.GROUP_ROLE_NONE;
            Field listF = chatParticipantsListField;
            if (listF == null) {
                listF = findAnyField(cps.getClass(), "TLRPC$ChatParticipants", "participants");
                if (listF != null) chatParticipantsListField = listF;
            }
            Object listObj = readObjField(cps, listF);
            if (!(listObj instanceof List)) return PeerBadgeResolver.GROUP_ROLE_NONE;
            List<?> parts = (List<?>) listObj;
            int size = parts.size();
            long now = System.currentTimeMillis();
            CachedParticipantRoles cachedRoles = GROUP_ROLES_CACHE.get(parts);
            if (cachedRoles == null
                    || cachedRoles.size != size
                    || (now - cachedRoles.builtAtMs) >= PARTICIPANTS_CACHE_TTL_MS) {
                Map<Long, Integer> rolesByUser = new HashMap<>(Math.max(4, size));
                for (int i = 0; i < size; i++) {
                    Object p = parts.get(i);
                    if (p == null) continue;
                    Field uidF = chatParticipantUserIdField;
                    if (uidF == null) {
                        uidF = findTypedField(p.getClass(), "TLRPC$ChatParticipant", "user_id", long.class);
                        if (uidF != null) chatParticipantUserIdField = uidF;
                    }
                    if (uidF == null) continue;
                    long uid = readLongField(p, uidF);
                    if (uid <= 0L) continue;
                    int role = PeerBadgeResolver.GROUP_ROLE_NONE;
                    if (cachedGrCreatorClass != null && cachedGrCreatorClass.isInstance(p)) {
                        role = PeerBadgeResolver.GROUP_ROLE_OWNER;
                    } else if (cachedGrAdminClass != null && cachedGrAdminClass.isInstance(p)) {
                        role = PeerBadgeResolver.GROUP_ROLE_ADMIN;
                    } else {
                        // Supergroup ChatFull wraps ChannelParticipant inside TL_chatChannelParticipant
                        Object wrapped = unwrapChannelParticipant(p, cachedChPartBaseClass);
                        if (wrapped != null) {
                            if (cachedChCreatorClass != null && cachedChCreatorClass.isInstance(wrapped)) {
                                role = PeerBadgeResolver.GROUP_ROLE_OWNER;
                            } else if (cachedChAdminClass != null && cachedChAdminClass.isInstance(wrapped)) {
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
        Class<?> cls = chatParticipant.getClass();
        Field f = CHAT_CHANNEL_PARTICIPANT_CACHE.get(cls);
        if (f == null) {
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
            f = found != null ? found : NO_FIELD_SENTINEL;
            CHAT_CHANNEL_PARTICIPANT_CACHE.putIfAbsent(cls, f);
        }
        return f == NO_FIELD_SENTINEL ? null : readObjField(chatParticipant, f);
    }

    private static Method resolveLongSparseArrayGet(Class<?> lsaCls) {
        Method m = lsaGetMethod;
        if (m != null && m.getDeclaringClass().isAssignableFrom(lsaCls)) return m;
        Method found = MappedReflect.resolveMethod(lsaCls, "LongSparseArray", "get", long.class);
        if (found == null) {
            String mapped = Obfuscate.getMethodName("LongSparseArray", "get");
            found = ReflectHelper.findMethodInHierarchy(lsaCls, mapped, false, long.class);
            if (found == null && !"get".equals(mapped)) {
                found = ReflectHelper.findMethodInHierarchy(lsaCls, "get", false, long.class);
            }
        }
        if (found != null) {
            found.setAccessible(true);
            lsaGetMethod = found;
        }
        return found;
    }

    private static void ensureGroupAdminReflection() {
        if (groupAdminReflectionScanned) return;
        synchronized (PeerBadgeSnapshotExtractor.class) {
            if (groupAdminReflectionScanned) return;
            try {
                Class<?> caCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
                cachedChatActivityClass = caCls;
                if (caCls != null) {
                    chatActivityCurrentChatField = findAnyField(caCls, "ChatActivity", "currentChat");
                }
                Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
                if (mcCls != null) {
                    mcChannelAdminsField = findAnyField(mcCls, "MessagesController", "channelAdmins");
                }
                cachedChCreatorClass = ClassLoad.getClass(ClassNames.TL_CHANNEL_PARTICIPANT_CREATOR, Utils.classLoader, false);
                cachedChAdminClass = ClassLoad.getClass(ClassNames.TL_CHANNEL_PARTICIPANT_ADMIN, Utils.classLoader, false);
                if (cachedChCreatorClass != null && cachedChCreatorClass.getSuperclass() != Object.class) {
                    cachedChPartBaseClass = cachedChCreatorClass.getSuperclass();
                } else if (cachedChAdminClass != null && cachedChAdminClass.getSuperclass() != Object.class) {
                    cachedChPartBaseClass = cachedChAdminClass.getSuperclass();
                }
                cachedGrCreatorClass = ClassLoad.getClass(ClassNames.TL_CHAT_PARTICIPANT_CREATOR, Utils.classLoader, false);
                cachedGrAdminClass = ClassLoad.getClass(ClassNames.TL_CHAT_PARTICIPANT_ADMIN, Utils.classLoader, false);
            } catch (Throwable ignored) {}
            groupAdminReflectionScanned = true;
        }
    }

    private static Object lookupContactEntry(int account, long userId) {
        if (userId <= 0L) return null;
        ensureContactsControllerReflection();
        Method getInst = contactsGetInstanceMethod;
        Field dictF = contactsDictField;
        if (getInst == null || dictF == null) return null;
        try {
            int useAcc = account >= 0 ? account : UserConfig.getSelectedAccount();
            Object cc = getInst.invoke(null, useAcc);
            if (cc == null) return null;
            Object dict = dictF.get(cc);
            if (dict instanceof Map) {
                return ((Map<?, ?>) dict).get(Long.valueOf(userId));
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void ensureContactsControllerReflection() {
        if (contactsControllerScanned) return;
        synchronized (PeerBadgeSnapshotExtractor.class) {
            if (contactsControllerScanned) return;
            try {
                Class<?> ccCls = ClassLoad.getClass(ClassNames.CONTACTS_CONTROLLER, Utils.classLoader, false);
                if (ccCls != null) {
                    Method m = MappedReflect.resolveMethod(ccCls, "ContactsController", "getInstance", int.class);
                    if (m != null && Modifier.isStatic(m.getModifiers())) {
                        m.setAccessible(true);
                        contactsGetInstanceMethod = m;
                    }
                    contactsDictField = findAnyField(ccCls, "ContactsController", "contactsDict");
                }
            } catch (Throwable ignored) {}
            contactsControllerScanned = true;
        }
    }

    static boolean readTlContactMutual(Object tlContact) {
        if (tlContact == null) return false;
        Class<?> cls = tlContact.getClass();
        Field f = TL_CONTACT_MUTUAL_CACHE.get(cls);
        if (f == null) {
            Field found = findUniqueDeclaredFieldOfType(cls, "mutual", boolean.class);
            f = found != null ? found : NO_FIELD_SENTINEL;
            TL_CONTACT_MUTUAL_CACHE.putIfAbsent(cls, f);
        }
        if (f == NO_FIELD_SENTINEL) return false;
        try {
            return f.getBoolean(tlContact);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean hasActiveAdminRights(Object adminRights) {
        if (adminRights == null) return false;
        Class<?> cls = adminRights.getClass();
        Field flagsField = ADMIN_RIGHTS_FLAGS_CACHE.get(cls);
        if (flagsField == null) {
            Field found = findUniqueDeclaredFieldOfType(cls, "flags", int.class);
            flagsField = found != null ? found : NO_FIELD_SENTINEL;
            ADMIN_RIGHTS_FLAGS_CACHE.putIfAbsent(cls, flagsField);
        }
        if (flagsField == NO_FIELD_SENTINEL) {
            return true;
        }
        try {
            return flagsField.getInt(adminRights) != 0;
        } catch (Throwable ignored) {
            return false;
        }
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
            if ((dscCls != null && dscCls.isInstance(p))
                    || (psvCls != null && psvCls.isInstance(p))
                    || isStoryBarClassName(p.getClass().getName())) {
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
            cachedChatMessageCellClass = c != null ? c : CLASS_NOT_FOUND;
        }
        return c == CLASS_NOT_FOUND ? null : c;
    }

    static Class<?> getRecyclerViewClass() {
        Class<?> c = cachedRecyclerViewClass;
        if (c == null) {
            c = ClassLoad.getClass(ClassNames.RECYCLER_VIEW, Utils.classLoader, false);
            cachedRecyclerViewClass = c != null ? c : CLASS_NOT_FOUND;
        }
        return c == CLASS_NOT_FOUND ? null : c;
    }

    static Class<?> getProfileActivityClass() {
        Class<?> c = cachedProfileActivityClass;
        if (c == null) {
            c = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY, Utils.classLoader, false);
            cachedProfileActivityClass = c != null ? c : CLASS_NOT_FOUND;
        }
        return c == CLASS_NOT_FOUND ? null : c;
    }

    private static Class<?> getDialogStoriesCellClass() {
        Class<?> c = cachedDialogStoriesCellClass;
        if (c == null) {
            c = ClassLoad.getClass(ClassNames.DIALOG_STORIES_CELL, Utils.classLoader, false);
            cachedDialogStoriesCellClass = c != null ? c : CLASS_NOT_FOUND;
        }
        return c == CLASS_NOT_FOUND ? null : c;
    }

    private static Class<?> getProfileStoriesViewClass() {
        Class<?> c = cachedProfileStoriesViewClass;
        if (c == null) {
            c = ClassLoad.getClass(ClassNames.PROFILE_STORIES_VIEW, Utils.classLoader, false);
            cachedProfileStoriesViewClass = c != null ? c : CLASS_NOT_FOUND;
        }
        return c == CLASS_NOT_FOUND ? null : c;
    }

    static Class<?> getUserClass() {
        Class<?> uc = cachedUserClass;
        if (uc == null) {
            uc = ClassLoad.getClass(ClassNames.TLRPC_USER, Utils.classLoader, false);
            cachedUserClass = uc != null ? uc : CLASS_NOT_FOUND;
        }
        return uc == CLASS_NOT_FOUND ? null : uc;
    }

    private static Class<?> getChatClass() {
        Class<?> cc = cachedChatClass;
        if (cc == null) {
            cc = ClassLoad.getClass(ClassNames.TLRPC_CHAT, Utils.classLoader, false);
            cachedChatClass = cc != null ? cc : CLASS_NOT_FOUND;
        }
        return cc == CLASS_NOT_FOUND ? null : cc;
    }

    private static boolean isUserInstance(Object obj) {
        Class<?> uc = getUserClass();
        return obj != null && uc != null && uc.isInstance(obj);
    }

    private static boolean isChatInstance(Object obj) {
        Class<?> cc = getChatClass();
        return obj != null && cc != null && cc.isInstance(obj);
    }

    private static UserFieldSet getUserFields(Class<?> cls) {
        UserFieldSet fs = USER_FIELDS_CACHE.get(cls);
        if (fs != null) return fs;
        UserFieldSet created = new UserFieldSet(cls);
        USER_FIELDS_CACHE.putIfAbsent(cls, created);
        return created;
    }

    private static ChatFieldSet getChatFields(Class<?> cls) {
        ChatFieldSet fs = CHAT_FIELDS_CACHE.get(cls);
        if (fs != null) return fs;
        ChatFieldSet created = new ChatFieldSet(cls);
        CHAT_FIELDS_CACHE.putIfAbsent(cls, created);
        return created;
    }

    private static UserFullFieldSet getUserFullFields(Class<?> cls) {
        UserFullFieldSet fs = USER_FULL_FIELDS_CACHE.get(cls);
        if (fs != null) return fs;
        UserFullFieldSet created = new UserFullFieldSet(cls);
        USER_FULL_FIELDS_CACHE.putIfAbsent(cls, created);
        return created;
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

            imgGetXMethod = findZeroArgMethod(irCls, "ImageReceiver", "getImageX", float.class);
            imgGetYMethod = findZeroArgMethod(irCls, "ImageReceiver", "getImageY", float.class);
            imgGetWMethod = findZeroArgMethod(irCls, "ImageReceiver", "getImageWidth", float.class);
            imgGetHMethod = findZeroArgMethod(irCls, "ImageReceiver", "getImageHeight", float.class);
            imgGetParentViewMethod = findZeroArgAssignableMethod(irCls, "ImageReceiver", "getParentView", View.class);
            imgGetVisibleMethod = findZeroArgMethod(irCls, "ImageReceiver", "getVisible", boolean.class);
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
            paramsGetAlphaMethod = resolveParamsAlphaGetter(paramsCls);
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
        if (ir == null) return null;
        try {
            if (imgParentViewField != null) {
                Object v = imgParentViewField.get(ir);
                if (v instanceof View) return (View) v;
            }
            if (imgGetParentViewMethod != null) {
                Object v = imgGetParentViewMethod.invoke(ir);
                if (v instanceof View) return (View) v;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    static boolean isImageReceiverVisible(Object ir) {
        if (ir == null) return true;
        try {
            if (imgVisibleField != null) return imgVisibleField.getBoolean(ir);
            if (imgGetVisibleMethod != null) {
                Object v = imgGetVisibleMethod.invoke(ir);
                if (v instanceof Boolean) return (Boolean) v;
            }
        } catch (Throwable ignored) {}
        return true;
    }

    static float readImageReceiverAlpha(Object ir) {
        return readFloat(ir, imgAlphaField, imgGetAlphaMethod, 1f);
    }

    static float readImageReceiverX(Object ir) {
        return readFloat(ir, imgXField, imgGetXMethod, 0f);
    }

    static float readImageReceiverY(Object ir) {
        return readFloat(ir, imgYField, imgGetYMethod, 0f);
    }

    static float readImageReceiverW(Object ir) {
        return readFloat(ir, imgWField, imgGetWMethod, 0f);
    }

    static float readImageReceiverH(Object ir) {
        return readFloat(ir, imgHField, imgGetHMethod, 0f);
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

    static Field findAnyField(Class<?> cls, String owner, String key) {
        if (cls == null || key == null) return null;
        Field f = MappedReflect.resolveField(cls, owner, key);
        if (f != null && !Modifier.isStatic(f.getModifiers())) {
            f.setAccessible(true);
            return f;
        }
        return null;
    }

    static Method findZeroArgMethod(Class<?> cls, String owner, String key, Class<?> exactReturnType) {
        return findZeroArgMethodInternal(cls, owner, key, exactReturnType, true);
    }

    static Method findZeroArgAssignableMethod(Class<?> cls, String owner, String key, Class<?> returnBaseType) {
        return findZeroArgMethodInternal(cls, owner, key, returnBaseType, false);
    }

    private static Method findZeroArgMethodInternal(
            Class<?> cls, String owner, String key, Class<?> returnType, boolean exactMatch) {
        if (cls == null || key == null || returnType == null) return null;
        Method m = MappedReflect.resolveMethod(cls, owner, key);
        if (isMatchingZeroArgMethod(m, returnType, exactMatch)) {
            m.setAccessible(true);
            return m;
        }
        String mapped = owner != null ? Obfuscate.getMethodName(owner, key) : key;
        if (mapped != null && !mapped.isEmpty()) {
            Method hm = ReflectHelper.findMethodInHierarchy(cls, mapped);
            if (isMatchingZeroArgMethod(hm, returnType, exactMatch)) {
                hm.setAccessible(true);
                return hm;
            }
        }
        if (!key.equals(mapped)) {
            Method raw = ReflectHelper.findMethodInHierarchy(cls, key);
            if (isMatchingZeroArgMethod(raw, returnType, exactMatch)) {
                raw.setAccessible(true);
                return raw;
            }
        }
        return null;
    }

    private static boolean isMatchingZeroArgMethod(Method m, Class<?> returnType, boolean exactMatch) {
        if (m == null || Modifier.isStatic(m.getModifiers()) || m.getParameterCount() != 0) {
            return false;
        }
        return exactMatch
                ? m.getReturnType() == returnType
                : returnType.isAssignableFrom(m.getReturnType());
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

    private static long readLongField(Object obj, Field f) {
        if (obj == null || f == null) return 0L;
        try {
            return f.getLong(obj);
        } catch (Throwable ignored) {
            return 0L;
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
