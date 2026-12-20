package com.magiii.televipnext.features.filters;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.filters.MessageFilterConfig.State;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.pipelines.OutgoingRpcPipeline;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Extended Message Filter hooks:
 * <ul>
 *     <li><b>Quote Mask (FR-067)</b>: non-destructively masks quoted reply preview display fields
 *         only during {@code ChatMessageCell#setMessageObject} when replying to a shadow-banned
 *         user, restoring them immediately afterwards so shared {@code MessageObject} and
 *         {@code TLRPC$Message} state is never corrupted and toggling OFF restores originals cleanly.</li>
 *     <li><b>Block User Reactions (FR-068)</b>: non-destructively filters {@code recent_reactions}
 *         authored by shadow-banned users during cell bind and restores immediately afterwards.</li>
 *     <li><b>Public / Hashtag Search Channel Blocker (FR-064)</b>: prunes messages from
 *         shadow-banned channels and matching spam rules out of {@code TL_messages_searchGlobal}
 *         and {@code TL_channels_searchPosts} RPC responses.</li>
 * </ul>
 */
public final class MessageFilterExtensions {

    private static final String EXTRA_QUOTE_BACKUP = "tvf_ext_quote_backup";
    private static final String EXTRA_REACTIONS_BACKUP = "tvf_ext_reactions_backup";
    private static final String FALLBACK_QUOTE_PLACEHOLDER = "[Quote hidden]";

    private static volatile boolean quoteAndReactionsHooked = false;
    private static volatile boolean publicSearchHooked = false;

    // Cached structural R8 field resolutions per MessageObject runtime class
    private static final ConcurrentHashMap<Class<?>, Field> CACHED_REPLY_FIELD = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, List<Field>> CACHED_REPLY_CANDIDATES = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, List<Field>> CACHED_QUOTE_DISPLAY_FIELDS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> CACHED_QUOTE_TEXT_FIELD = new ConcurrentHashMap<>();

    private static final class MissingFieldMarker {
        @SuppressWarnings("unused")
        byte unused;
    }

    private static final Field NO_QUOTE_TEXT_FIELD = MissingFieldMarker.class.getDeclaredFields()[0];

    // Per-thread active scope guards prevent redundant masking across 5-arg -> 6-arg setMessageObject overloads
    private static final ThreadLocal<Set<Object>> ACTIVE_MASKED_REPLIES =
            ThreadLocal.withInitial(() -> Collections.newSetFromMap(new IdentityHashMap<>()));
    private static final ThreadLocal<Set<Object>> ACTIVE_MASKED_REACTIONS =
            ThreadLocal.withInitial(() -> Collections.newSetFromMap(new IdentityHashMap<>()));

    /** Reversible scoped backup for reply display {@link CharSequence} fields (never mutates TLRPC$Message). */
    static final class QuoteMaskBackup {
        final Object replyMessageObject;
        final List<Field> fields = new ArrayList<>(2);
        final List<Object> originalValues = new ArrayList<>(2);
        Object quoteHeaderTarget;
        Field quoteTextField;
        Object originalQuoteText;
        private boolean restored = false;

        QuoteMaskBackup(Object replyMessageObject) {
            this.replyMessageObject = replyMessageObject;
        }

        boolean isEmpty() {
            return fields.isEmpty() && quoteTextField == null;
        }

        void restore() {
            if (restored) return;
            restored = true;
            try {
                for (int i = 0; i < fields.size(); i++) {
                    try {
                        fields.get(i).set(replyMessageObject, originalValues.get(i));
                    } catch (Throwable ignored) {}
                }
                if (quoteTextField != null && quoteHeaderTarget != null) {
                    try {
                        quoteTextField.set(quoteHeaderTarget, originalQuoteText);
                    } catch (Throwable ignored) {}
                }
            } finally {
                ACTIVE_MASKED_REPLIES.get().remove(replyMessageObject);
            }
        }
    }

    /** Reversible scoped backup for {@code TLRPC$MessageReactions.recent_reactions} via non-destructive reference swap. */
    static final class ReactionsMaskBackup {
        final Object reactionsObj;
        final Field recentField;
        final Object originalRecent;
        private boolean restored = false;

        ReactionsMaskBackup(Object reactionsObj, Field recentField, Object originalRecent) {
            this.reactionsObj = reactionsObj;
            this.recentField = recentField;
            this.originalRecent = originalRecent;
        }

        void restore() {
            if (restored) return;
            restored = true;
            try {
                if (reactionsObj != null && recentField != null) {
                    recentField.set(reactionsObj, originalRecent);
                }
            } catch (Throwable ignored) {
            } finally {
                ACTIVE_MASKED_REACTIONS.get().remove(reactionsObj);
            }
        }
    }

    private MessageFilterExtensions() {}

    public static void init() {
        syncHooks(MessageFilterConfig.getState());
    }

    static void syncHooks(State st) {
        if (st == null || !st.enabled) return;
        boolean needQuoteOrReact = (st.quoteMaskEnabled || st.blockShadowBannedReactions) && !quoteAndReactionsHooked;
        boolean needPublicSearch = st.filterPublicSearchChannels && !publicSearchHooked;
        if (!needQuoteOrReact && !needPublicSearch) return;
        synchronized (MessageFilterExtensions.class) {
            try {
                if ((st.quoteMaskEnabled || st.blockShadowBannedReactions) && !quoteAndReactionsHooked) {
                    quoteAndReactionsHooked = true;
                    hookQuoteMaskAndReactions();
                }
                if (st.filterPublicSearchChannels && !publicSearchHooked) {
                    publicSearchHooked = true;
                    hookPublicSearchResponses();
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    private static void hookQuoteMaskAndReactions() {
        Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
        Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        if (cellCls == null || msgObjCls == null) return;

        List<Method> targets = findSetMessageObjectMethods(cellCls, msgObjCls);
        if (targets.isEmpty()) return;

        BaseMethodHook hook = new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.args == null || param.args.length == 0 || param.args[0] == null) return;
                State st = MessageFilterConfig.getState();
                if (st == null || !st.enabled) return;

                Object msgObj = param.args[0];
                if (st.quoteMaskEnabled) {
                    QuoteMaskBackup qb = applyScopedQuoteMask(
                            msgObj, st, Translator.get(Keys.FilterQuoteMaskedPlaceholder));
                    if (qb != null) {
                        param.setObjectExtra(EXTRA_QUOTE_BACKUP, qb);
                    }
                }
                if (st.blockShadowBannedReactions) {
                    ReactionsMaskBackup rb = applyScopedReactionsMask(msgObj, st);
                    if (rb != null) {
                        param.setObjectExtra(EXTRA_REACTIONS_BACKUP, rb);
                    }
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                Object qb = param.getObjectExtra(EXTRA_QUOTE_BACKUP);
                if (qb instanceof QuoteMaskBackup) {
                    ((QuoteMaskBackup) qb).restore();
                }
                Object rb = param.getObjectExtra(EXTRA_REACTIONS_BACKUP);
                if (rb instanceof ReactionsMaskBackup) {
                    ((ReactionsMaskBackup) rb).restore();
                }
            }
        };

        for (Method m : targets) {
            try {
                HMethod.hookMethod(m, hook);
            } catch (Throwable ignored) {}
        }
    }

    private static List<Method> findSetMessageObjectMethods(Class<?> cellCls, Class<?> msgObjCls) {
        List<Method> publicMatches = new ArrayList<>();
        List<Method> anyMatches = new ArrayList<>();
        for (Method m : cellCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            Class<?>[] pts = m.getParameterTypes();
            if ((pts.length == 5 || pts.length == 6)
                    && pts[0] == msgObjCls
                    && pts[2] == boolean.class
                    && pts[3] == boolean.class
                    && pts[4] == boolean.class
                    && (pts.length == 5 || pts[5] == boolean.class)) {
                m.setAccessible(true);
                anyMatches.add(m);
                if (Modifier.isPublic(m.getModifiers())) {
                    publicMatches.add(m);
                }
            }
        }
        return !publicMatches.isEmpty() ? publicMatches : anyMatches;
    }

    /**
     * Temporarily masks display {@link CharSequence} fields ({@code messageText} / {@code caption},
     * with R8-safe structural fallback) on {@code messageObject.replyMessageObject} without ever
     * mutating shared {@code TLRPC$Message.message}. Caller MUST call {@link QuoteMaskBackup#restore()}
     * in {@code afterMethod} / {@code finally}.
     */
    static QuoteMaskBackup applyScopedQuoteMask(Object messageObject, State st, String placeholder) {
        if (messageObject == null || st == null || !st.enabled || !st.quoteMaskEnabled) {
            return null;
        }
        try {
            Object replyMo = resolveReplyMessageObject(messageObject);
            if (replyMo == null || replyMo == messageObject) return null;

            Object replyOwner = MappedReflect.getObject(replyMo, "MessageObject", "messageOwner");
            if (replyOwner == null) return null;
            long senderId = extractPeerId(MappedReflect.getObject(replyOwner, "TLRPC$Message", "from_id"));
            if (senderId == 0L) {
                senderId = extractPeerId(MappedReflect.getObject(replyOwner, "TLRPC$Message", "peer_id"));
            }
            if (senderId == 0L) return null;
            boolean nativelyBlocked = !st.isShadowBanned(senderId)
                    && st.hideBlockedUsers
                    && MessageSnapshotExtractor.isPeerBlockedInTelegram(senderId);
            if (!shouldMaskQuotedSender(st, senderId, nativelyBlocked)) return null;

            Set<Object> activeSet = ACTIVE_MASKED_REPLIES.get();
            if (!activeSet.add(replyMo)) {
                return null;
            }

            String maskText = (placeholder != null && !placeholder.isEmpty())
                    ? placeholder
                    : FALLBACK_QUOTE_PLACEHOLDER;

            List<Field> displayFields = resolveQuoteDisplayFields(replyMo, replyOwner);
            QuoteMaskBackup backup = new QuoteMaskBackup(replyMo);
            try {
                for (int i = 0, n = displayFields.size(); i < n; i++) {
                    Field f = displayFields.get(i);
                    Object curVal = f.get(replyMo);
                    if (curVal instanceof CharSequence && ((CharSequence) curVal).length() > 0) {
                        backup.fields.add(f);
                        backup.originalValues.add(curVal);
                        f.set(replyMo, maskText);
                    }
                }
                if (backup.isEmpty() && !displayFields.isEmpty()) {
                    Field primary = displayFields.get(0);
                    Object curVal = primary.get(replyMo);
                    backup.fields.add(primary);
                    backup.originalValues.add(curVal);
                    primary.set(replyMo, maskText);
                }
                Object msgOwner = MappedReflect.getObject(messageObject, "MessageObject", "messageOwner");
                Object replyTo = msgOwner != null ? MappedReflect.getObject(msgOwner, "TLRPC$Message", "reply_to") : null;
                if (replyTo != null) {
                    Field qf = resolveQuoteTextField(replyTo.getClass());
                    if (qf != null) {
                        Object curQuote = qf.get(replyTo);
                        if (curQuote instanceof String && !((String) curQuote).isEmpty()) {
                            backup.quoteHeaderTarget = replyTo;
                            backup.quoteTextField = qf;
                            backup.originalQuoteText = curQuote;
                            qf.set(replyTo, maskText);
                        }
                    }
                }
            } catch (Throwable t) {
                backup.restore();
                return null;
            }
            if (backup.isEmpty()) {
                activeSet.remove(replyMo);
                return null;
            }
            return backup;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static boolean shouldMaskQuotedSender(State st, long senderId, boolean nativelyBlocked) {
        if (st == null || !st.enabled || !st.quoteMaskEnabled || senderId == 0L) return false;
        if (st.isShadowBanned(senderId)) return true;
        return st.hideBlockedUsers && nativelyBlocked;
    }

    static Field resolveQuoteTextField(Class<?> cls) {
        if (cls == null) return null;
        Field cached = CACHED_QUOTE_TEXT_FIELD.get(cls);
        if (cached != null) {
            return cached == NO_QUOTE_TEXT_FIELD ? null : cached;
        }
        Field raw = ReflectHelper.findFieldIfExists(cls, "quote_text");
        if (isWritableStringField(raw)) {
            raw.setAccessible(true);
            CACHED_QUOTE_TEXT_FIELD.put(cls, raw);
            return raw;
        }
        Field unique = null;
        boolean ambiguous = false;
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (isWritableStringField(f)) {
                    if (unique != null) {
                        ambiguous = true;
                        break;
                    }
                    f.setAccessible(true);
                    unique = f;
                }
            }
            if (ambiguous) break;
        }
        Field resolved = (!ambiguous && unique != null) ? unique : NO_QUOTE_TEXT_FIELD;
        CACHED_QUOTE_TEXT_FIELD.put(cls, resolved);
        return resolved == NO_QUOTE_TEXT_FIELD ? null : resolved;
    }

    private static boolean isWritableStringField(Field f) {
        if (f == null) return false;
        int mod = f.getModifiers();
        return !Modifier.isStatic(mod) && !Modifier.isFinal(mod) && f.getType() == String.class;
    }

    /**
     * Resolves {@code MessageObject#replyMessageObject} via {@link MappedReflect} first, falling back
     * on R8 builds to structural self-typed field discovery disambiguated by
     * {@code messageOwner.reply_to.reply_to_msg_id == candidate.messageOwner.id}.
     */
    static Object resolveReplyMessageObject(Object messageObject) {
        if (messageObject == null) return null;
        Class<?> cls = messageObject.getClass();

        Field verified = CACHED_REPLY_FIELD.get(cls);
        if (verified != null) {
            try {
                return verified.get(messageObject);
            } catch (Throwable ignored) {}
        }

        Field mapped = MappedReflect.resolveField(cls, "MessageObject", "replyMessageObject");
        if (mapped != null && !Modifier.isStatic(mapped.getModifiers())) {
            mapped.setAccessible(true);
            CACHED_REPLY_FIELD.put(cls, mapped);
            try {
                return mapped.get(messageObject);
            } catch (Throwable ignored) {
                return null;
            }
        }

        // R8 structural fallback: scan non-static self-typed fields on MessageObject
        List<Field> candidates = CACHED_REPLY_CANDIDATES.computeIfAbsent(cls, MessageFilterExtensions::scanSelfTypedFields);
        if (candidates.isEmpty()) return null;
        if (candidates.size() == 1) {
            Field sole = candidates.get(0);
            CACHED_REPLY_FIELD.put(cls, sole);
            try {
                return sole.get(messageObject);
            } catch (Throwable ignored) {
                return null;
            }
        }

        Object owner = MappedReflect.getObject(messageObject, "MessageObject", "messageOwner");
        int replyToMsgId = 0;
        if (owner != null) {
            Object replyTo = MappedReflect.getObject(owner, "TLRPC$Message", "reply_to");
            if (replyTo != null) {
                replyToMsgId = MappedReflect.getInt(replyTo, "TLRPC$MessageReplyHeader", "reply_to_msg_id", 0);
            }
        }

        Object fallbackCandidate = null;
        for (int i = 0, n = candidates.size(); i < n; i++) {
            Field f = candidates.get(i);
            try {
                Object cand = f.get(messageObject);
                if (cand == null || cand == messageObject) continue;
                Object candOwner = MappedReflect.getObject(cand, "MessageObject", "messageOwner");
                if (candOwner == null || candOwner == owner) continue;
                if (replyToMsgId != 0) {
                    int candId = MappedReflect.getInt(candOwner, "TLRPC$Message", "id", 0);
                    if (candId == replyToMsgId) {
                        CACHED_REPLY_FIELD.put(cls, f);
                        return cand;
                    }
                }
                if (fallbackCandidate == null) {
                    fallbackCandidate = cand;
                }
            } catch (Throwable ignored) {}
        }
        return fallbackCandidate;
    }

    private static List<Field> scanSelfTypedFields(Class<?> cls) {
        List<Field> out = new ArrayList<>(2);
        Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                Class<?> ft = f.getType();
                if (ft == cls || (msgObjCls != null && ft == msgObjCls)) {
                    f.setAccessible(true);
                    out.add(f);
                }
            }
        }
        return out;
    }

    /**
     * Resolves display text fields ({@code messageText}, {@code caption}) on {@code replyMo} using
     * {@link MappedReflect}, falling back on R8 builds to non-static non-final fields declared with
     * exact type {@link CharSequence} (never touching {@link String} metadata/path fields unless no
     * {@link CharSequence} field exists and a {@link String} field matches {@code replyOwner.message}).
     */
    static List<Field> resolveQuoteDisplayFields(Object replyMo, Object replyOwner) {
        Class<?> cls = replyMo.getClass();
        List<Field> cached = CACHED_QUOTE_DISPLAY_FIELDS.get(cls);
        if (cached != null) {
            if (!cached.isEmpty()) return cached;
        } else {
            List<Field> resolved = new ArrayList<>(4);
            Field msgTextF = MappedReflect.resolveField(cls, "MessageObject", "messageText");
            if (isWritableCharSeqField(msgTextF)) {
                msgTextF.setAccessible(true);
                resolved.add(msgTextF);
            }
            Field captionF = MappedReflect.resolveField(cls, "MessageObject", "caption");
            if (isWritableCharSeqField(captionF) && !resolved.contains(captionF)) {
                captionF.setAccessible(true);
                resolved.add(captionF);
            }
            if (resolved.isEmpty()) {
                // R8 structural fallback: Telegram declares MessageObject#messageText & #caption as CharSequence
                for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
                    for (Field f : c.getDeclaredFields()) {
                        int mod = f.getModifiers();
                        if (Modifier.isStatic(mod) || Modifier.isFinal(mod)) continue;
                        if (f.getType() == CharSequence.class) {
                            f.setAccessible(true);
                            resolved.add(f);
                        }
                    }
                }
            }
            CACHED_QUOTE_DISPLAY_FIELDS.put(cls, resolved);
            if (!resolved.isEmpty()) {
                return resolved;
            }
        }

        // Last-resort fallback for forks/obfuscated wrappers with String-typed display fields matching replyOwner.message
        String origTlMsg = replyOwner != null ? MappedReflect.getString(replyOwner, "TLRPC$Message", "message") : null;
        if (origTlMsg == null || origTlMsg.isEmpty()) {
            return Collections.emptyList();
        }
        List<Field> valueMatched = new ArrayList<>(2);
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                int mod = f.getModifiers();
                if (Modifier.isStatic(mod) || Modifier.isFinal(mod) || f.getType() != String.class) continue;
                try {
                    f.setAccessible(true);
                    Object v = f.get(replyMo);
                    if (origTlMsg.equals(v)) {
                        valueMatched.add(f);
                    }
                } catch (Throwable ignored) {}
            }
        }
        return valueMatched;
    }

    private static boolean isWritableCharSeqField(Field f) {
        if (f == null) return false;
        int mod = f.getModifiers();
        return !Modifier.isStatic(mod)
                && !Modifier.isFinal(mod)
                && CharSequence.class.isAssignableFrom(f.getType());
    }

    @SuppressWarnings("unchecked")
    static ReactionsMaskBackup applyScopedReactionsMask(Object messageObject, State st) {
        if (messageObject == null || st == null || !st.enabled || !st.blockShadowBannedReactions) {
            return null;
        }
        try {
            Object owner = MappedReflect.getObject(messageObject, "MessageObject", "messageOwner");
            if (owner == null) return null;
            Object reactions = MappedReflect.getObject(owner, "TLRPC$Message", "reactions");
            if (reactions == null) return null;
            Field recentField = MappedReflect.resolveField(
                    reactions.getClass(), "TLRPC$MessageReactions", "recent_reactions");
            if (recentField == null || Modifier.isStatic(recentField.getModifiers())
                    || Modifier.isFinal(recentField.getModifiers())) {
                return null;
            }
            Object recentObj = recentField.get(reactions);
            if (!(recentObj instanceof List)) return null;
            List<Object> recent = (List<Object>) recentObj;
            if (recent.isEmpty()) return null;

            boolean hasBlocked = false;
            for (int i = 0, n = recent.size(); i < n; i++) {
                Object peerReaction = recent.get(i);
                if (peerReaction == null) continue;
                long pid = extractPeerId(MappedReflect.getObject(peerReaction, "TLRPC$MessagePeerReaction", "peer_id"));
                if (pid != 0L && st.isShadowBanned(pid)) {
                    hasBlocked = true;
                    break;
                }
            }
            if (!hasBlocked) return null;

            Set<Object> activeSet = ACTIVE_MASKED_REACTIONS.get();
            if (!activeSet.add(reactions)) {
                return null;
            }

            ReactionsMaskBackup backup = new ReactionsMaskBackup(reactions, recentField, recentObj);
            try {
                List<Object> filtered = new ArrayList<>(Math.max(0, recent.size() - 1));
                for (int i = 0, n = recent.size(); i < n; i++) {
                    Object peerReaction = recent.get(i);
                    if (peerReaction == null) {
                        filtered.add(null);
                        continue;
                    }
                    long pid = extractPeerId(MappedReflect.getObject(peerReaction, "TLRPC$MessagePeerReaction", "peer_id"));
                    if (pid == 0L || !st.isShadowBanned(pid)) {
                        filtered.add(peerReaction);
                    }
                }
                recentField.set(reactions, filtered);
            } catch (Throwable t) {
                backup.restore();
                return null;
            }
            return backup;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void hookPublicSearchResponses() {
        Class<?> delegateIface = ClassLoad.getClass(ClassNames.REQUEST_DELEGATE, Utils.classLoader, false);
        if (delegateIface == null || !delegateIface.isInterface()) return;

        OutgoingRpcPipeline.register(
                "message_filter_search",
                OutgoingRpcPipeline.PRIORITY_MESSAGE_FILTER_SEARCH,
                ctx -> {
                    State st = MessageFilterConfig.getState();
                    if (st == null || !st.enabled || !st.filterPublicSearchChannels) return;
                    Object req = ctx.request;
                    if (!isPublicSearchRequest(req)) return;
                    Object origDelegate = ctx.getDelegate();
                    if (origDelegate == null) return;

                    ctx.setDelegate(Proxy.newProxyInstance(
                            delegateIface.getClassLoader(),
                            new Class<?>[]{delegateIface},
                            (proxy, method, args) -> {
                                if (method.getDeclaringClass() == Object.class) {
                                    return method.invoke(origDelegate, args);
                                }
                                if (args != null && args.length >= 2 && args[0] != null && args[1] == null) {
                                    pruneSearchResponseMessages(args[0], MessageFilterConfig.getState());
                                }
                                return method.invoke(origDelegate, args);
                            }));
                });
    }

    static boolean isPublicSearchRequest(Object req) {
        if (req == null) return false;
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_SEARCH_GLOBAL, "TL_messages_searchGlobal")
                || ClassLoad.isTlInstance(req, ClassNames.TL_CHANNELS_SEARCH_POSTS, "TL_channels_searchPosts")) {
            return true;
        }
        // Safe unobfuscated fallback for newer variants such as TL_channels_searchPublicPosts
        if (!ClientManager.isTgnetObfuscated()) {
            String name = req.getClass().getName();
            return name.contains("searchGlobal")
                    || name.contains("searchPosts")
                    || name.contains("searchPublicPosts");
        }
        return false;
    }

    static int pruneSearchResponseMessages(Object response, State st) {
        if (response == null || st == null || !st.enabled || !st.filterPublicSearchChannels) return 0;
        int removed = 0;
        try {
            Object msgsObj = MappedReflect.getObject(response, "TLRPC$messages_Messages", "messages");
            if (!(msgsObj instanceof List)) return 0;
            List<?> msgs = (List<?>) msgsObj;
            if (msgs.isEmpty()) return 0;

            MessageFilterEngine.CompiledEvaluator evaluator = MessageFilterEngine.compile(st);
            for (Iterator<?> it = msgs.iterator(); it.hasNext(); ) {
                Object tlMsg = it.next();
                if (tlMsg == null) continue;
                long peerId = extractPeerId(MappedReflect.getObject(tlMsg, "TLRPC$Message", "peer_id"));
                long fromId = extractPeerId(MappedReflect.getObject(tlMsg, "TLRPC$Message", "from_id"));
                if ((peerId != 0L && st.isShadowBanned(peerId))
                        || (fromId != 0L && st.isShadowBanned(fromId))) {
                    it.remove();
                    removed++;
                    continue;
                }
                String text = MappedReflect.getString(tlMsg, "TLRPC$Message", "message");
                if (text != null && !text.isEmpty() && matchesAnyActiveKeywordRule(text, evaluator)) {
                    it.remove();
                    removed++;
                }
            }
        } catch (Throwable ignored) {}
        return removed;
    }

    static boolean matchesAnyActiveKeywordRule(String text, State st) {
        if (text == null || text.isEmpty() || st == null || st.rules == null) return false;
        return matchesAnyActiveKeywordRule(text, MessageFilterEngine.compile(st));
    }

    private static boolean matchesAnyActiveKeywordRule(
            String text, MessageFilterEngine.CompiledEvaluator evaluator) {
        if (text == null || text.isEmpty() || evaluator == null) return false;
        MessageFilterEngine.MessageSnapshot snap = new MessageFilterEngine.MessageSnapshot();
        snap.text = text;
        snap.dialogId = -1000000000001L;
        snap.broadcastChannel = true;
        MessageFilterEngine.MatchResult res = evaluator.evaluate(snap);
        return res != null && res.isMatched();
    }

    private static long extractPeerId(Object peerObj) {
        if (peerObj == null) return 0L;
        long uid = MappedReflect.getLong(peerObj, "TLRPC$Peer", "user_id", 0L);
        if (uid > 0L) return uid;
        long chid = MappedReflect.getLong(peerObj, "TLRPC$Peer", "channel_id", 0L);
        if (chid > 0L) return chid;
        long cid = MappedReflect.getLong(peerObj, "TLRPC$Peer", "chat_id", 0L);
        return cid > 0L ? cid : 0L;
    }

    static void clearReflectionCachesForTests() {
        CACHED_REPLY_FIELD.clear();
        CACHED_REPLY_CANDIDATES.clear();
        CACHED_QUOTE_DISPLAY_FIELDS.clear();
        CACHED_QUOTE_TEXT_FIELD.clear();
    }
}
