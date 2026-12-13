package com.magiii.televipnext.features.filters;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MessageSnapshot;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Extracts a normalized {@link MessageSnapshot} from Telegram's {@code MessageObject},
 * {@code MessageObject$GroupedMessages}, or raw {@code TLRPC$Message} across both
 * unobfuscated forks and R8-obfuscated Official Telegram 13.4+ builds.
 */
public final class MessageSnapshotExtractor {

    private static final ConcurrentHashMap<Class<?>, List<Field>> CHARSEQ_FIELDS_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> GROUP_MESSAGES_LIST_FIELD = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Method> LSIA_INDEX_OF_KEY_CACHE = new ConcurrentHashMap<>();
    private static volatile Field cachedBlockePeersField;
    private static volatile boolean blockePeersScanned = false;
    private static volatile Field cachedMsgOwnerField;
    private static volatile boolean msgOwnerScanned = false;
    private static volatile Field cachedTlIdField;
    private static volatile Field cachedTlDateField;
    private static volatile Field cachedTlGroupedIdField;
    private static volatile Field cachedTlPeerIdField;
    private static volatile Field cachedTlFromIdField;
    private static volatile boolean tlFeedMetaScanned = false;

    /** Lightweight metadata extracted from a {@code MessageObject} for fast feed pruning. */
    public static final class FeedItemMeta {
        public final ChatFeedPruner.ItemKind kind;
        public final int messageId;
        public final int dateSeconds;
        public final long groupedId;

        public FeedItemMeta(ChatFeedPruner.ItemKind kind, int messageId, int dateSeconds, long groupedId) {
            this.kind = kind;
            this.messageId = messageId;
            this.dateSeconds = dateSeconds;
            this.groupedId = groupedId;
        }
    }

    private static final FeedItemMeta SYSTEM_META =
            new FeedItemMeta(ChatFeedPruner.ItemKind.SPECIAL_SYSTEM, 0, 0, 0L);

    private MessageSnapshotExtractor() {}

    /**
     * Extracts lightweight item classification ({@code REAL_MESSAGE} / {@code DATE_HEADER} /
     * {@code SPECIAL_SYSTEM}), message ID, date timestamp, and album {@code grouped_id} using
     * cached reflection handles (O(1) per message).
     */
    public static FeedItemMeta extractFeedItemMeta(Object rawMessageObject) {
        if (rawMessageObject == null) return SYSTEM_META;
        try {
            Object tlMsg = readCachedMessageOwner(rawMessageObject);
            if (tlMsg == null) return SYSTEM_META;
            ensureTlFeedMetaFields(tlMsg.getClass());

            int id = cachedTlIdField != null ? cachedTlIdField.getInt(tlMsg) : 0;
            int date = cachedTlDateField != null ? cachedTlDateField.getInt(tlMsg) : 0;
            if (id != 0) {
                long groupedId = cachedTlGroupedIdField != null ? cachedTlGroupedIdField.getLong(tlMsg) : 0L;
                return new FeedItemMeta(ChatFeedPruner.ItemKind.REAL_MESSAGE, id, date, groupedId);
            }
            if (date > 0) {
                Object peer = cachedTlPeerIdField != null ? cachedTlPeerIdField.get(tlMsg) : null;
                Object from = cachedTlFromIdField != null ? cachedTlFromIdField.get(tlMsg) : null;
                if (peer == null && from == null) {
                    return new FeedItemMeta(ChatFeedPruner.ItemKind.DATE_HEADER, 0, date, 0L);
                }
            }
            return SYSTEM_META;
        } catch (Throwable ignored) {
            return SYSTEM_META;
        }
    }

    /**
     * Extracts a snapshot for a {@code MessageObject}, merging text/caption/links/buttons from
     * sibling items if {@code groupedMessages} (album) is supplied.
     */
    public static MessageSnapshot fromMessageObject(Object rawMessageObject, Object groupedMessages) {
        return fromMessageObject(-1, rawMessageObject, groupedMessages);
    }

    public static MessageSnapshot fromMessageObject(
            int account, Object rawMessageObject, Object groupedMessages) {
        if (rawMessageObject == null) return null;
        List<?> siblings = groupedMessages != null ? extractGroupedMessageList(groupedMessages) : null;
        return fromMessageObjectWithSiblings(account, rawMessageObject, siblings);
    }

    /**
     * Extracts a snapshot for a {@code MessageObject}, merging text/caption/links/buttons from
     * an explicit list of album sibling {@code MessageObject}s (used during feed pruning).
     */
    public static MessageSnapshot fromMessageObjectWithSiblings(Object rawMessageObject, List<?> siblings) {
        return fromMessageObjectWithSiblings(-1, rawMessageObject, siblings);
    }

    public static MessageSnapshot fromMessageObjectWithSiblings(
            int account, Object rawMessageObject, List<?> siblings) {
        if (rawMessageObject == null) return null;
        try {
            int resolvedAccount = resolveMessageAccount(account, rawMessageObject);
            MessageSnapshot snap = extractSingleMessageObject(resolvedAccount, rawMessageObject);
            if (snap == null) return null;

            if (siblings != null && siblings.size() > 1) {
                mergeGroupedSiblings(resolvedAccount, snap, rawMessageObject, siblings);
            }
            return snap;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Extracts a snapshot directly from a raw {@code TLRPC$Message} (used by {@code DownloadController}).
     */
    public static MessageSnapshot fromTlMessage(Object tlMessage) {
        return fromTlMessage(UserConfig.getSelectedAccount(), tlMessage);
    }

    public static MessageSnapshot fromTlMessage(int account, Object tlMessage) {
        if (tlMessage == null) return null;
        try {
            int resolvedAccount = account >= 0 ? account : UserConfig.getSelectedAccount();
            MessageSnapshot snap = new MessageSnapshot();
            populateFromTlMessage(resolvedAccount, snap, tlMessage, null);
            return snap;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Checks whether {@code peerId} is present in Telegram's native {@code MessagesController.blockePeers}.
     */
    public static boolean isPeerBlockedInTelegram(long peerId) {
        return isPeerBlockedInTelegram(UserConfig.getSelectedAccount(), peerId);
    }

    public static boolean isPeerBlockedInTelegram(int account, long peerId) {
        if (peerId == 0L) return false;
        try {
            MessagesController mcWrap = account >= 0
                    ? MessagesController.getInstance(account)
                    : MessagesController.getMessagesController();
            Object mc = mcWrap != null ? mcWrap.getMessagesControllerObject() : null;
            if (mc == null) return false;
            Field f = resolveBlockePeersField(mc.getClass());
            if (f == null) return false;
            Object lsia = f.get(mc);
            if (lsia == null) return false;
            Method idxMethod = resolveIndexOfKeyMethod(lsia.getClass());
            if (idxMethod == null) return false;

            Object r1 = idxMethod.invoke(lsia, peerId);
            if (r1 instanceof Integer && (Integer) r1 >= 0) return true;
            long norm = MessageFilterConfig.normalizePeerId(peerId);
            if (norm > 0L && norm != peerId) {
                Object r2 = idxMethod.invoke(lsia, norm);
                if (r2 instanceof Integer && (Integer) r2 >= 0) return true;
                Object r3 = idxMethod.invoke(lsia, -norm);
                if (r3 instanceof Integer && (Integer) r3 >= 0) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    /**
     * Resolves a human-readable title/name for a Telegram {@code dialogId} or {@code peerId}
     * from {@code MessagesController}'s local cache (0ms, no network).
     */
    public static String resolveLocalPeerTitle(long id) {
        return resolveLocalPeerTitle(UserConfig.getSelectedAccount(), id);
    }

    public static String resolveLocalPeerTitle(int account, long id) {
        int acc = account >= 0 ? account : UserConfig.getSelectedAccount();
        return LocalDialogCatalog.resolvePeerTitle(acc, id);
    }

    public static final class LocalPeerInfo {
        public final long peerId;
        public final String username;
        public final String displayName;

        public LocalPeerInfo(long peerId, String username, String displayName) {
            this.peerId = peerId;
            this.username = username;
            this.displayName = displayName;
        }
    }

    public static String resolveLocalPeerUsername(long id) {
        return resolveLocalPeerUsername(UserConfig.getSelectedAccount(), id);
    }

    public static String resolveLocalPeerUsername(int account, long id) {
        int acc = account >= 0 ? account : UserConfig.getSelectedAccount();
        return LocalDialogCatalog.resolvePeerUsername(acc, id);
    }

    /**
     * Resolves a user or chat by {@code @username} from Telegram's local {@code MessagesController}
     * cache (0ms, no network). Returns {@code null} if not cached locally.
     */
    public static LocalPeerInfo resolveLocalPeerByUsername(String rawUsername) {
        return resolveLocalPeerByUsername(UserConfig.getSelectedAccount(), rawUsername);
    }

    public static LocalPeerInfo resolveLocalPeerByUsername(int account, String rawUsername) {
        String clean = com.magiii.televipnext.telegram.virtuals.tgnet.TelegramChannelClient.normalizeUsername(rawUsername);
        if (clean == null) return null;
        try {
            MessagesController mcWrap = account >= 0
                    ? MessagesController.getInstance(account)
                    : MessagesController.getMessagesController();
            Object mc = mcWrap != null ? mcWrap.getMessagesControllerObject() : null;
            if (mc == null) return null;
            String mName = Obfuscate.getMethodName("MessagesController", "getUserOrChat");
            Method m = ReflectHelper.findMethodExactIfExists(mc.getClass(), mName, String.class);
            if (m == null && !"getUserOrChat".equals(mName)) {
                m = ReflectHelper.findMethodExactIfExists(mc.getClass(), "getUserOrChat", String.class);
            }
            Object entity = m != null ? m.invoke(mc, clean) : null;
            if (entity == null) return null;

            long id = MappedReflect.getLong(entity, "TLRPC$User", "id");
            if (id == 0L) id = MappedReflect.getLong(entity, "TLRPC$Chat", "id");
            if (id == 0L) id = MappedReflect.getLong(entity, "id", 0L);
            long normId = MessageFilterConfig.normalizePeerId(id);
            if (normId <= 0L) return null;

            String title = MappedReflect.getString(entity, "TLRPC$Chat", "title");
            if (title == null || title.trim().isEmpty()) {
                title = TLRPC.User.formatDisplayName(entity);
            }
            return new LocalPeerInfo(normId, clean, title);
        } catch (Throwable ignored) {}
        return null;
    }

    // -------------------------------------------------------------------------
    // Internal extraction
    // -------------------------------------------------------------------------

    private static int resolveMessageAccount(int account, Object rawMessageObject) {
        if (account >= 0) return account;
        if (rawMessageObject != null) {
            int moAcc = MappedReflect.getInt(rawMessageObject, "MessageObject", "currentAccount", -1);
            if (moAcc >= 0) return moAcc;
        }
        return UserConfig.getSelectedAccount();
    }

    private static MessageSnapshot extractSingleMessageObject(int account, Object rawMessageObject) {
        MessageObject mo = new MessageObject(rawMessageObject);
        TLRPC.Message msgWrap = mo.getMessageOwner();
        Object tlMsg = msgWrap != null ? msgWrap.get_Message() : null;
        if (tlMsg == null) return null;

        MessageSnapshot snap = new MessageSnapshot();
        try {
            snap.dialogId = mo.getDialogId();
        } catch (Throwable ignored) {}
        populateFromTlMessage(account, snap, tlMsg, rawMessageObject);
        return snap;
    }

    private static void populateFromTlMessage(
            int account, MessageSnapshot snap, Object tlMsg, Object rawMessageObject) {
        snap.messageId = MappedReflect.getInt(tlMsg, "TLRPC$Message", "id");
        if (snap.dialogId == 0L) {
            snap.dialogId = TLRPC.Peer.toDialogId(MappedReflect.getObject(tlMsg, "TLRPC$Message", "peer_id"));
            if (snap.dialogId == 0L) {
                snap.dialogId = MappedReflect.getLong(tlMsg, "TLRPC$Message", "dialog_id");
            }
        }
        snap.privateChat = snap.dialogId > 0L;
        snap.broadcastChannel = snap.dialogId < 0L
                && (isLocalBroadcastChannel(account, snap.dialogId) || MappedReflect.getBoolean(tlMsg, "post", false));
        snap.outgoing = MappedReflect.getBoolean(tlMsg, "TLRPC$Message", "out", false);

        // Sender ID: prefer from_id, fallback to dialogId (for channel broadcasts where from_id is null)
        Object fromPeer = MappedReflect.getObject(tlMsg, "TLRPC$Message", "from_id");
        long fromId = TLRPC.Peer.toDialogId(fromPeer);
        if (fromId == 0L) {
            fromId = snap.dialogId;
        }
        snap.senderId = fromId;

        long viaBotId = MappedReflect.getLong(tlMsg, "TLRPC$Message", "via_bot_id");
        if (viaBotId != 0L) {
            snap.fromBot = true;
        }

        // Sender name & bot / blocked check
        if (snap.senderId != 0L) {
            snap.senderName = nonNull(resolveLocalPeerTitle(account, snap.senderId));
            if (snap.senderId > 0L && !snap.fromBot) {
                snap.fromBot = isLocalUserBot(account, snap.senderId);
            }
            if (!snap.outgoing) {
                snap.blockedSender = isPeerBlockedInTelegram(account, snap.senderId);
            }
        }

        // Message text / caption
        String rawText = MappedReflect.getString(tlMsg, "TLRPC$Message", "message");
        snap.text = nonNull(rawText);

        // Caption / formatted text fallback from MessageObject if rawText is empty
        if (rawMessageObject != null) {
            String caption = readCharSeqField(rawMessageObject, "caption");
            if (caption != null && !caption.isEmpty()) {
                snap.caption = caption;
            }
            if (snap.text.isEmpty() && snap.caption.isEmpty()) {
                String moText = readCharSeqField(rawMessageObject, "messageText");
                if (moText != null && !moText.isEmpty()) {
                    snap.text = moText;
                }
            }
        }

        // Forwarded metadata (fwd_from)
        Object fwdFrom = MappedReflect.getObject(tlMsg, "TLRPC$Message", "fwd_from");
        if (fwdFrom != null) {
            snap.forwarded = true;
            Object fwdPeer = MappedReflect.getObject(fwdFrom, "TLRPC$MessageFwdHeader", "from_id");
            long fwdId = TLRPC.Peer.toDialogId(fwdPeer);
            if (fwdId != 0L) {
                snap.forwardPeerId = fwdId;
                String title = resolveLocalPeerTitle(account, fwdId);
                String uname = resolveLocalPeerUsername(account, fwdId);
                snap.forwardSourceName = joinParts(" ", title, uname != null ? "@" + uname : null);
            }
            String fromName = MappedReflect.getString(fwdFrom, "TLRPC$MessageFwdHeader", "from_name");
            if (fromName != null && !fromName.trim().isEmpty()) {
                snap.forwardSourceName = joinParts(" ", snap.forwardSourceName, fromName.trim());
            }
        }

        StringBuilder urls = new StringBuilder();
        StringBuilder webpage = new StringBuilder();
        StringBuilder buttons = new StringBuilder();

        // Entities (extract hidden text URLs: TLRPC$TL_messageEntityTextUrl#url)
        Object entitiesObj = MappedReflect.getObject(tlMsg, "TLRPC$Message", "entities");
        if (entitiesObj instanceof List) {
            for (Object ent : (List<?>) entitiesObj) {
                if (ent == null) continue;
                String url = MappedReflect.getString(ent, "TLRPC$MessageEntity", "url");
                if (url != null && !url.trim().isEmpty()) {
                    appendLine(urls, url.trim());
                }
            }
        }

        // Media & WebPage preview
        Object media = MappedReflect.getObject(tlMsg, "TLRPC$Message", "media");
        if (media != null) {
            String mClsName = media.getClass().getSimpleName().toLowerCase(Locale.US);
            String mappedEmpty = Obfuscate.getClassName("org.telegram.tgnet.TLRPC$TL_messageMediaEmpty");
            boolean isEmptyMedia = mClsName.contains("empty")
                    || (mappedEmpty != null && mappedEmpty.equals(media.getClass().getName()));
            if (!isEmptyMedia) {
                Object wp = MappedReflect.getObject(media, "TLRPC$MessageMedia", "webpage");
                if (wp != null) {
                    appendLine(webpage, MappedReflect.getString(wp, "site_name"));
                    appendLine(webpage, MappedReflect.getString(wp, "title"));
                    appendLine(webpage, MappedReflect.getString(wp, "description"));
                    appendLine(urls, MappedReflect.getString(wp, "TLRPC$WebPage", "url"));
                    appendLine(urls, MappedReflect.getString(wp, "display_url"));
                } else {
                    snap.hasMedia = true;
                }
                Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
                if (doc != null) {
                    snap.hasMedia = true;
                    String mime = MappedReflect.getString(doc, "TLRPC$Document", "mime_type");
                    if (mime != null) {
                        String lm = mime.toLowerCase(Locale.US);
                        if (lm.contains("sticker") || lm.contains("webp") || lm.equals("image/gif")) {
                            snap.stickerOrGif = true;
                        }
                    }
                    Object attrs = MappedReflect.getObject(doc, "TLRPC$Document", "attributes");
                    if (attrs instanceof List) {
                        for (Object a : (List<?>) attrs) {
                            if (a == null) continue;
                            String an = a.getClass().getSimpleName().toLowerCase(Locale.US);
                            if (an.contains("sticker") || an.contains("animated")) {
                                snap.stickerOrGif = true;
                                break;
                            }
                        }
                    }
                }
            }
        }

        // Inline keyboard buttons (reply_markup.rows[].buttons[])
        Object markup = MappedReflect.getObject(tlMsg, "reply_markup");
        if (markup != null) {
            Object rows = MappedReflect.getObject(markup, "rows");
            if (rows instanceof List) {
                for (Object row : (List<?>) rows) {
                    if (row == null) continue;
                    Object btns = MappedReflect.getObject(row, "buttons");
                    if (!(btns instanceof List)) continue;
                    for (Object btn : (List<?>) btns) {
                        if (btn == null) continue;
                        snap.hasInlineButtons = true;
                        appendLine(buttons, MappedReflect.getString(btn, "text"));
                        appendLine(urls, MappedReflect.getString(btn, "url"));
                    }
                }
            }
        }

        snap.urls = urls.toString();
        snap.webpageText = webpage.toString();
        snap.buttonTexts = buttons.toString();
    }

    private static void mergeGroupedSiblings(
            int account, MessageSnapshot target, Object selfRaw, List<?> siblings) {
        StringBuilder text = new StringBuilder(nonNull(target.text));
        StringBuilder caption = new StringBuilder(nonNull(target.caption));
        StringBuilder urls = new StringBuilder(nonNull(target.urls));
        StringBuilder buttons = new StringBuilder(nonNull(target.buttonTexts));
        StringBuilder webpage = new StringBuilder(nonNull(target.webpageText));

        for (Object sib : siblings) {
            if (sib == null || sib == selfRaw) continue;
            MessageSnapshot s = extractSingleMessageObject(account, sib);
            if (s == null) continue;
            appendLine(text, s.text);
            appendLine(caption, s.caption);
            appendLine(urls, s.urls);
            appendLine(buttons, s.buttonTexts);
            appendLine(webpage, s.webpageText);
            if (s.hasInlineButtons) target.hasInlineButtons = true;
            if (s.hasMedia) target.hasMedia = true;
            if (s.stickerOrGif) target.stickerOrGif = true;
            if (s.fromBot) target.fromBot = true;
            if (s.forwarded) target.forwarded = true;
            if (target.forwardPeerId == 0L && s.forwardPeerId != 0L) {
                target.forwardPeerId = s.forwardPeerId;
                target.forwardSourceName = s.forwardSourceName;
            }
            if (s.blockedSender) target.blockedSender = true;
        }
        target.text = text.toString();
        target.caption = caption.toString();
        target.urls = urls.toString();
        target.buttonTexts = buttons.toString();
        target.webpageText = webpage.toString();
    }

    static List<?> extractGroupedMessageList(Object groupedMessages) {
        Class<?> cls = groupedMessages.getClass();
        Field f = GROUP_MESSAGES_LIST_FIELD.get(cls);
        if (f == null) {
            f = ReflectHelper.findFieldIfExists(cls, "messages");
            if (f == null) {
                Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
                for (Field cand : cls.getDeclaredFields()) {
                    if (Modifier.isStatic(cand.getModifiers()) || !ArrayList.class.isAssignableFrom(cand.getType())) {
                        continue;
                    }
                    cand.setAccessible(true);
                    try {
                        Object v = cand.get(groupedMessages);
                        if (v instanceof List && !((List<?>) v).isEmpty()) {
                            Object first = ((List<?>) v).get(0);
                            if (msgObjCls == null || msgObjCls.isInstance(first)) {
                                f = cand;
                                break;
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            }
            if (f != null) {
                f.setAccessible(true);
                GROUP_MESSAGES_LIST_FIELD.put(cls, f);
            }
        }
        if (f == null) return null;
        try {
            Object v = f.get(groupedMessages);
            return v instanceof List ? (List<?>) v : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object readCachedMessageOwner(Object rawMessageObject) {
        if (!msgOwnerScanned) {
            msgOwnerScanned = true;
            String mapped = Obfuscate.getFieldName("MessageObject", "messageOwner");
            Field f = ReflectHelper.findFieldIfExists(rawMessageObject.getClass(), mapped);
            if (f == null && !"messageOwner".equals(mapped)) {
                f = ReflectHelper.findFieldIfExists(rawMessageObject.getClass(), "messageOwner");
            }
            if (f != null) {
                f.setAccessible(true);
                cachedMsgOwnerField = f;
            }
        }
        Field f = cachedMsgOwnerField;
        if (f == null) return null;
        try {
            return f.get(rawMessageObject);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void ensureTlFeedMetaFields(Class<?> tlMsgCls) {
        if (tlFeedMetaScanned) return;
        tlFeedMetaScanned = true;
        cachedTlIdField = findMappedField(tlMsgCls, "TLRPC$Message", "id", int.class);
        cachedTlDateField = findMappedField(tlMsgCls, "TLRPC$Message", "date", int.class);
        cachedTlGroupedIdField = findMappedField(tlMsgCls, "TLRPC$Message", "grouped_id", long.class);
        cachedTlPeerIdField = findMappedField(tlMsgCls, "TLRPC$Message", "peer_id", null);
        cachedTlFromIdField = findMappedField(tlMsgCls, "TLRPC$Message", "from_id", null);
    }

    private static Field findMappedField(Class<?> cls, String owner, String name, Class<?> expectedType) {
        String mapped = Obfuscate.getFieldName(owner, name);
        Field f = ReflectHelper.findFieldIfExists(cls, mapped);
        if (f == null && !name.equals(mapped)) {
            f = ReflectHelper.findFieldIfExists(cls, name);
        }
        if (f != null && (expectedType == null || f.getType() == expectedType)) {
            f.setAccessible(true);
            return f;
        }
        return null;
    }

    private static Field resolveBlockePeersField(Class<?> mcCls) {
        if (blockePeersScanned) return cachedBlockePeersField;
        blockePeersScanned = true;
        String mapped = Obfuscate.getFieldName("MessagesController", "blockePeers");
        Field f = ReflectHelper.findFieldIfExists(mcCls, mapped);
        if (f == null && !"blockePeers".equals(mapped)) {
            f = ReflectHelper.findFieldIfExists(mcCls, "blockePeers");
        }
        if (f != null) {
            f.setAccessible(true);
            cachedBlockePeersField = f;
        }
        return cachedBlockePeersField;
    }

    private static Method resolveIndexOfKeyMethod(Class<?> lsiaCls) {
        Method m = LSIA_INDEX_OF_KEY_CACHE.get(lsiaCls);
        if (m != null) return m;
        m = ReflectHelper.findMethodExactIfExists(lsiaCls, "indexOfKey", long.class);
        if (m != null) {
            m.setAccessible(true);
            LSIA_INDEX_OF_KEY_CACHE.put(lsiaCls, m);
        }
        return m;
    }

    /**
     * Returns {@code true} if {@code dialogId} refers to a cached broadcast channel
     * ({@code TLRPC$Chat.broadcast == true}), as opposed to a group / supergroup or private chat.
     */
    public static boolean isLocalBroadcastChannel(long dialogId) {
        return isLocalBroadcastChannel(UserConfig.getSelectedAccount(), dialogId);
    }

    public static boolean isLocalBroadcastChannel(int account, long dialogId) {
        int acc = account >= 0 ? account : UserConfig.getSelectedAccount();
        return LocalDialogCatalog.isBroadcastChannel(acc, dialogId);
    }

    private static boolean isLocalUserBot(int account, long userId) {
        try {
            MessagesController mc = account >= 0
                    ? MessagesController.getInstance(account)
                    : MessagesController.getMessagesController();
            if (mc == null) return false;
            Object user = mc.getUser(userId);
            return user != null && MappedReflect.getBoolean(user, "TLRPC$User", "bot", false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String readCharSeqField(Object obj, String name) {
        Object v = MappedReflect.getObject(obj, "MessageObject", name);
        return v instanceof CharSequence ? v.toString() : null;
    }

    /** Returns all instance non-final {@link CharSequence} fields on a {@code MessageObject} class (cached). */
    static List<Field> getCharSequenceFields(Class<?> cls) {
        List<Field> cached = CHARSEQ_FIELDS_CACHE.get(cls);
        if (cached != null) return cached;
        List<Field> list = new ArrayList<>();
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                int mod = f.getModifiers();
                if (!Modifier.isStatic(mod) && !Modifier.isFinal(mod) && f.getType() == CharSequence.class) {
                    f.setAccessible(true);
                    list.add(f);
                }
            }
        }
        CHARSEQ_FIELDS_CACHE.put(cls, list);
        return list;
    }

    private static void appendLine(StringBuilder sb, String s) {
        if (s == null || s.trim().isEmpty()) return;
        if (sb.length() > 0) sb.append('\n');
        sb.append(s.trim());
    }

    private static String joinParts(String sep, String a, String b) {
        String sa = a != null ? a.trim() : "";
        String sb = b != null ? b.trim() : "";
        if (sa.isEmpty()) return sb;
        if (sb.isEmpty()) return sa;
        return sa + sep + sb;
    }

    private static String nonNull(String s) {
        return s != null ? s : "";
    }
}
