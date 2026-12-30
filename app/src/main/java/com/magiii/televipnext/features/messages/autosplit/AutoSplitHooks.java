package com.magiii.televipnext.features.messages.autosplit;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.pipelines.SendMessagePipeline;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.features.chats.ChatComposerHooks;
import com.magiii.televipnext.features.messages.confirm.ConfirmSendingHooks;
import com.magiii.televipnext.features.system.TelePremium;
/**
 * Two-layer Auto-Split Long Messages hook across all 21 Telegram clients:
 * <ol>
 *     <li><b>Layer 1 (Scoped one-shot bypass of Telegram's buggy pre-split)</b>:
 *     Hooks {@code ChatActivityEnterView$SplitOwner#splitMethod},
 *     {@code ChatActivityEnterView#supportsSendingNewEntities}, and
 *     {@code MessagesController#getMaxMessageLength} (or {@code maxMessageLength} on Forkgram
 *     Classic) so the intact message + parsed entities arrive at {@code SendMessagesHelper}
 *     without affecting slowmode checks, editing limits, or paid-Star estimates.</li>
 *     <li><b>Layer 2 (Universal smart splitter in {@code SendMessagesHelper#sendMessage(SendMessageParams)})</b>:
 *     Splits pure-text outgoing messages cleanly via {@link AutoSplitEngine}, shallow-clones
 *     entities &amp; {@code SendMessageParams} safely even when R8 strips 0-arg constructors via
 *     {@link XposedCompat#newInstanceSpecial}, and dispatches follow-up chunks sequentially per
 *     {@code (account, peer)} queue.</li>
 * </ol>
 */
public final class AutoSplitHooks {

    private static final int BYPASS_SPLIT_LIMIT = 1_000_000;
    private static final int TELEGRAM_HARD_LIMIT = 4096;
    private static final int MAX_BYPASS_SET = 128;

    private static final Object INIT_LOCK = new Object();
    private static volatile boolean initialized = false;

    private static final ThreadLocal<Boolean> IN_SPLIT_METHOD = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> ARM_MAX_LEN_ONCE = new ThreadLocal<>();
    private static final ThreadLocal<ClassicLengthPatch> CLASSIC_LEN_PATCH = new ThreadLocal<>();

    private static final Map<Object, Boolean> BYPASS_PARAMS = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final java.util.Deque<Object> BYPASS_ORDER = new java.util.ArrayDeque<>(MAX_BYPASS_SET);
    private static final Map<String, PeerSendQueue> PEER_QUEUES = new ConcurrentHashMap<>();

    private static volatile boolean hasGetMaxMessageLengthMethod = true;

    private static final class ClassicLengthPatch {
        final Object mcObj;
        final Field field;
        final int originalValue;

        ClassicLengthPatch(Object mcObj, Field field, int originalValue) {
            this.mcObj = mcObj;
            this.field = field;
            this.originalValue = originalValue;
        }
    }

    private static final class QueuedChunk {
        final Object helperInstance;
        final Object paramsObj;
        final int delayMs;

        QueuedChunk(Object helperInstance, Object paramsObj, int delayMs) {
            this.helperInstance = helperInstance;
            this.paramsObj = paramsObj;
            this.delayMs = delayMs;
        }
    }

    private static final class PeerSendQueue {
        final Queue<QueuedChunk> items = new ArrayDeque<>();
        boolean running = false;
    }

    private AutoSplitHooks() {}

    public static void init() {
        if (initialized) return;
        synchronized (INIT_LOCK) {
            if (initialized) return;
            initialized = true;
            try {
                installLayer1PreSplitBypass();
                installCaptionLimitBypass();
                installLayer2SendMessageSplitter();
            } catch (Throwable t) {
                initialized = false;
                Logger.e(t);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Layer 1: Scoped one-shot bypass of Telegram's upstream pre-split loop
    // -------------------------------------------------------------------------

    private static void installLayer1PreSplitBypass() {
        Class<?> splitOwnerCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY_ENTER_VIEW_SPLIT_OWNER, Utils.classLoader, false);
        Class<?> enterViewCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY_ENTER_VIEW, Utils.classLoader, false);
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        if (splitOwnerCls == null || enterViewCls == null || mcCls == null) return;

        String splitMethodName = Obfuscate.getMethodName("ChatActivityEnterViewSplitOwner", "splitMethod");
        String supportsName = Obfuscate.getMethodName("ChatActivityEnterView", "supportsSendingNewEntities");
        String getMaxName = Obfuscate.getMethodName("MessagesController", "getMaxMessageLength");

        Method getMaxMethod = null;
        if (getMaxName != null && !getMaxName.isEmpty()) {
            getMaxMethod = ReflectHelper.findMethodExactIfExists(mcCls, getMaxName);
        }
        hasGetMaxMessageLengthMethod = (getMaxMethod != null);

        if (getMaxMethod != null) {
            HMethod.hookMethod(getMaxMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(ARM_MAX_LEN_ONCE.get())) {
                        ARM_MAX_LEN_ONCE.remove();
                        if (AutoSplitConfig.isEnabled()) {
                            param.setResult(BYPASS_SPLIT_LIMIT);
                        }
                    }
                }
            });
        }

        if (supportsName != null && !supportsName.isEmpty()) {
            Method supMethod = ReflectHelper.findMethodExactIfExists(enterViewCls, supportsName);
            if (supMethod != null) {
                HMethod.hookMethod(supMethod, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (!Boolean.TRUE.equals(IN_SPLIT_METHOD.get()) || !AutoSplitConfig.isEnabled()) {
                            return;
                        }
                        if (hasGetMaxMessageLengthMethod) {
                            ARM_MAX_LEN_ONCE.set(Boolean.TRUE);
                        } else {
                            // Forkgram Classic reads MessagesController.maxMessageLength field directly
                            patchClassicMaxLengthField();
                        }
                    }
                });
            }
        }

        if (splitMethodName != null && !splitMethodName.isEmpty()) {
            XposedCompat.hookAllMethods(splitOwnerCls, splitMethodName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!AutoSplitConfig.isEnabled()) return;
                    IN_SPLIT_METHOD.set(Boolean.TRUE);
                    ARM_MAX_LEN_ONCE.remove();
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    IN_SPLIT_METHOD.remove();
                    ARM_MAX_LEN_ONCE.remove();
                    restoreClassicMaxLengthField();
                }
            });
        }
    }

    private static void patchClassicMaxLengthField() {
        if (CLASSIC_LEN_PATCH.get() != null) return;
        try {
            int acc = UserConfig.getSelectedAccount();
            MessagesController mc = MessagesController.getInstance(acc);
            if (mc == null || mc.getMessagesControllerObject() == null) return;
            Object mcObj = mc.getMessagesControllerObject();
            String fldName = Obfuscate.getFieldName("MessagesController", "maxMessageLength");
            Field f = ReflectHelper.findFieldIfExists(mcObj.getClass(), fldName);
            if (f == null && !"maxMessageLength".equals(fldName)) {
                f = ReflectHelper.findFieldIfExists(mcObj.getClass(), "maxMessageLength");
            }
            if (f == null || f.getType() != int.class) return;
            f.setAccessible(true);
            int orig = f.getInt(mcObj);
            if (orig > 0 && orig < BYPASS_SPLIT_LIMIT) {
                f.setInt(mcObj, BYPASS_SPLIT_LIMIT);
                CLASSIC_LEN_PATCH.set(new ClassicLengthPatch(mcObj, f, orig));
            }
        } catch (Throwable ignored) {}
    }

    private static void restoreClassicMaxLengthField() {
        ClassicLengthPatch patch = CLASSIC_LEN_PATCH.get();
        if (patch == null) return;
        CLASSIC_LEN_PATCH.remove();
        try {
            patch.field.setInt(patch.mcObj, patch.originalValue);
        } catch (Throwable ignored) {}
    }

    private static void installCaptionLimitBypass() {
        Class<?> ccvCls = ClassLoad.getClass(ClassNames.CAPTION_CONTAINER_VIEW, Utils.classLoader, false);
        if (ccvCls == null) return;
        String limitName = Obfuscate.getMethodName("CaptionContainerView", "getCaptionLimit");
        Method m = null;
        if (limitName != null && !limitName.isEmpty()) {
            m = ReflectHelper.findMethodExactIfExists(ccvCls, limitName);
        }
        if (m == null && !"getCaptionLimit".equals(limitName)) {
            m = ReflectHelper.findMethodExactIfExists(ccvCls, "getCaptionLimit");
        }
        if (m == null || Modifier.isStatic(m.getModifiers()) || m.getReturnType() != int.class) return;
        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                AutoSplitConfig.State cfg = AutoSplitConfig.load();
                if (!cfg.enabled || !cfg.splitLongCaptions || param.thisObject == null) return;
                // Only lift chat media caption limits (dialogId != 0); never touch Story captions.
                long dialogId = MappedReflect.getLong(param.thisObject, "CaptionContainerView", "dialogId", 0L);
                if (dialogId != 0L) {
                    param.setResult(BYPASS_SPLIT_LIMIT);
                }
            }
        });
    }

    // -------------------------------------------------------------------------
    // Layer 2: Universal smart splitter in SendMessagesHelper#sendMessage(SendMessageParams)
    // -------------------------------------------------------------------------

    private static void installLayer2SendMessageSplitter() {
        SendMessagePipeline.register("auto_split", SendMessagePipeline.PRIORITY_AUTO_SPLIT, ctx -> {
            if (!AutoSplitConfig.isEnabled()) {
                return;
            }
            Object paramsObj = ctx.sendParams;
            if (consumeBypass(paramsObj)) {
                return;
            }
            try {
                handleOutgoingParams(ctx.helper, paramsObj);
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    private static void handleOutgoingParams(Object helperInstance, Object paramsObj) {
        AutoSplitConfig.State cfg = AutoSplitConfig.load();
        if (isPureTextEligible(paramsObj)) {
            handlePureTextSplit(helperInstance, paramsObj, cfg);
        } else if (cfg.splitLongCaptions && isMediaCaptionEligible(paramsObj)) {
            handleMediaCaptionSplit(helperInstance, paramsObj, cfg);
        }
    }

    private static void handlePureTextSplit(Object helperInstance, Object paramsObj, AutoSplitConfig.State cfg) {
        String text = MappedReflect.getString(paramsObj, "SendMessageParams", "message");
        if (text == null || text.isEmpty()) return;

        int effectiveLimit = cfg.maxChunkLength;

        // Paid-message safety: never split below 4096 if payStars > 0 (avoids extra Star charges!)
        long payStars = MappedReflect.getLong(paramsObj, "SendMessageParams", "payStars");
        if (payStars > 0L) {
            effectiveLimit = Math.max(effectiveLimit, TELEGRAM_HARD_LIMIT);
        }
        if (text.length() <= effectiveLimit) return;

        Object rawEntitiesObj = MappedReflect.getObject(paramsObj, "SendMessageParams", "entities");
        List<?> origEntities = (rawEntitiesObj instanceof List<?>) ? (List<?>) rawEntitiesObj : null;
        List<AutoSplitEngine.EntitySpan> spans = extractEntitySpans(origEntities);

        List<AutoSplitEngine.Chunk> chunks = AutoSplitEngine.split(text, spans, effectiveLimit);
        if (chunks.size() <= 1) return;

        // Build clones for chunks 1..N-1 BEFORE mutating chunk 0 in-place.
        long peer = MappedReflect.getLong(paramsObj, "SendMessageParams", "peer");
        int acc = MessagesStorage.resolveAccountFromController(helperInstance);
        if (acc < 0) acc = UserConfig.getSelectedAccount();
        String queueKey = acc + ":" + peer;

        List<QueuedChunk> followUps = buildFollowUpChunks(
                helperInstance, paramsObj, origEntities, chunks, cfg, false);
        if (followUps == null) return;

        // All follow-up clones built cleanly; now materialize and apply chunk 0 in-place.
        AutoSplitEngine.Chunk first = chunks.get(0);
        ArrayList<Object> firstEntities = materializeEntities(origEntities, first.entities);
        MappedReflect.setObject(paramsObj, "SendMessageParams", "message", first.text);
        MappedReflect.setObject(paramsObj, "SendMessageParams", "entities", firstEntities);

        if (!followUps.isEmpty()) {
            ChatComposerHooks.invalidateAutoMergeSlot(acc, peer);
            enqueueFollowUpChunks(queueKey, followUps);
        }
    }

    private static void handleMediaCaptionSplit(Object helperInstance, Object paramsObj, AutoSplitConfig.State cfg) {
        String caption = MappedReflect.getString(paramsObj, "SendMessageParams", "caption");
        if (caption == null || caption.isEmpty()) return;

        long payStars = MappedReflect.getLong(paramsObj, "SendMessageParams", "payStars");
        int acc = MessagesStorage.resolveAccountFromController(helperInstance);
        if (acc < 0) acc = UserConfig.getSelectedAccount();
        boolean isRealPremium = TelePremium.isRealServerPremium(acc);
        int captionLimit = AutoSplitEngine.resolveCaptionLimit(isRealPremium, cfg.maxChunkLength, payStars);
        if (captionLimit <= 0 || caption.length() <= captionLimit) return;

        int followUpLimit = Math.max(captionLimit, cfg.maxChunkLength);
        Object rawEntitiesObj = MappedReflect.getObject(paramsObj, "SendMessageParams", "entities");
        List<?> origEntities = (rawEntitiesObj instanceof List<?>) ? (List<?>) rawEntitiesObj : null;
        List<AutoSplitEngine.EntitySpan> spans = extractEntitySpans(origEntities);

        List<AutoSplitEngine.Chunk> chunks = AutoSplitEngine.split(caption, spans, captionLimit, followUpLimit);
        if (chunks.size() <= 1) return;

        long peer = MappedReflect.getLong(paramsObj, "SendMessageParams", "peer");
        String queueKey = acc + ":" + peer;

        List<QueuedChunk> followUps = buildFollowUpChunks(
                helperInstance, paramsObj, origEntities, chunks, cfg, true);
        if (followUps == null) return;

        AutoSplitEngine.Chunk first = chunks.get(0);
        ArrayList<Object> firstEntities = materializeEntities(origEntities, first.entities);
        MappedReflect.setObject(paramsObj, "SendMessageParams", "caption", first.text);
        MappedReflect.setObject(paramsObj, "SendMessageParams", "entities", firstEntities);

        if (!followUps.isEmpty()) {
            ChatComposerHooks.invalidateAutoMergeSlot(acc, peer);
            enqueueFollowUpChunks(queueKey, followUps);
        }
    }

    private static List<QueuedChunk> buildFollowUpChunks(
            Object helperInstance,
            Object paramsObj,
            List<?> origEntities,
            List<AutoSplitEngine.Chunk> chunks,
            AutoSplitConfig.State cfg,
            boolean clearMediaFields) {
        List<QueuedChunk> followUps = new ArrayList<>(chunks.size() - 1);
        for (int i = 1; i < chunks.size(); i++) {
            AutoSplitEngine.Chunk chunk = chunks.get(i);
            Object clone = allocateAndShallowCopy(paramsObj);
            if (clone == null || !MappedReflect.setObject(clone, "SendMessageParams", "message", chunk.text)) {
                Logger.w("AutoSplitHooks: failed to clone/populate SendMessageParams for chunk " + i + ", aborting split");
                return null;
            }
            MappedReflect.setObject(clone, "SendMessageParams", "entities", materializeEntities(origEntities, chunk.entities));

            // Clone HashMap params to avoid concurrent mutation between chunks
            Object origMap = MappedReflect.getObject(paramsObj, "SendMessageParams", "params");
            if (origMap instanceof Map<?, ?>) {
                Map<Object, Object> copiedMap = new HashMap<>((Map<?, ?>) origMap);
                if (clearMediaFields) {
                    // Strip album grouping keys so follow-up text never attaches to the media group.
                    copiedMap.remove("groupId");
                    copiedMap.remove("grouped_id");
                }
                MappedReflect.setObject(clone, "SendMessageParams", "params", copiedMap);
            }

            if (clearMediaFields) {
                clearFollowUpMediaFields(clone);
            }

            // Always clear single-message visual/preview extras on follow-up chunks
            MappedReflect.setObject(clone, "SendMessageParams", "webPage", null);
            MappedReflect.setObject(clone, "SendMessageParams", "mediaWebPage", null);
            MappedReflect.setObject(clone, "SendMessageParams", "sendAnimationData", null);
            MappedReflect.setBoolean(clone, "SendMessageParams", "searchLinks", false);
            MappedReflect.setLong(clone, "SendMessageParams", "effect_id", 0L);

            // Keep replyToTopMsg, scheduleDate, peer intact; clear replyToMsg if configured
            if (cfg.replyFirstChunkOnly) {
                MappedReflect.setObject(clone, "SendMessageParams", "replyToMsg", null);
                MappedReflect.setObject(clone, "SendMessageParams", "replyQuote", null);
                MappedReflect.setObject(clone, "SendMessageParams", "replyToStoryItem", null);
            }

            if (cfg.silentFollowUpChunks) {
                MappedReflect.setBoolean(clone, "SendMessageParams", "notify", false);
            }

            followUps.add(new QueuedChunk(helperInstance, clone, cfg.chunkDelayMs));
        }
        return followUps;
    }

    static void clearFollowUpMediaFields(Object clone) {
        MappedReflect.setObject(clone, "SendMessageParams", "caption", null);
        MappedReflect.setObject(clone, "SendMessageParams", "photo", null);
        MappedReflect.setObject(clone, "SendMessageParams", "document", null);
        MappedReflect.setObject(clone, "SendMessageParams", "path", null);
        MappedReflect.setObject(clone, "SendMessageParams", "videoEditedInfo", null);
        MappedReflect.setBoolean(clone, "SendMessageParams", "hasMediaSpoilers", false);
        MappedReflect.setBoolean(clone, "SendMessageParams", "invert_media", false);
        MappedReflect.setInt(clone, "SendMessageParams", "ttl", 0);
    }

    private static boolean isMediaCaptionEligible(Object paramsObj) {
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "location") != null) return false;
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "user") != null) return false;
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "richMessage") != null) return false;
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "retryMessageObject") != null) return false;
        String caption = MappedReflect.getString(paramsObj, "SendMessageParams", "caption");
        if (caption == null || caption.isEmpty()) return false;
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "photo") != null) return true;
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "document") != null) return true;
        String path = MappedReflect.getString(paramsObj, "SendMessageParams", "path");
        return path != null && !path.isEmpty();
    }

    private static boolean isPureTextEligible(Object paramsObj) {
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "caption") != null) return false;
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "document") != null) return false;
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "photo") != null) return false;
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "location") != null) return false;
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "user") != null) return false;
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "richMessage") != null) return false;
        if (MappedReflect.getObject(paramsObj, "SendMessageParams", "retryMessageObject") != null) return false;
        String path = MappedReflect.getString(paramsObj, "SendMessageParams", "path");
        return path == null || path.isEmpty();
    }

    private static List<AutoSplitEngine.EntitySpan> extractEntitySpans(List<?> origEntities) {
        if (origEntities == null || origEntities.isEmpty()) return Collections.emptyList();
        List<AutoSplitEngine.EntitySpan> spans = new ArrayList<>(origEntities.size());
        for (int i = 0; i < origEntities.size(); i++) {
            Object ent = origEntities.get(i);
            if (ent == null) continue;
            int offset = MappedReflect.getInt(ent, "TLRPC$MessageEntity", "offset");
            int length = MappedReflect.getInt(ent, "TLRPC$MessageEntity", "length");
            if (length <= 0 || offset < 0) continue;
            boolean customEmoji = isCustomEmojiEntity(ent);
            boolean atomic = customEmoji || !isSplittableFormattingEntity(ent);
            spans.add(new AutoSplitEngine.EntitySpan(i, offset, length, atomic, customEmoji));
        }
        return spans;
    }

    private static ArrayList<Object> materializeEntities(
            List<?> origEntities, List<AutoSplitEngine.SlicedEntity> sliced) {
        if (origEntities == null || sliced == null || sliced.isEmpty()) return null;
        ArrayList<Object> out = new ArrayList<>(sliced.size());
        for (AutoSplitEngine.SlicedEntity se : sliced) {
            if (se.originalIndex < 0 || se.originalIndex >= origEntities.size()) continue;
            Object orig = origEntities.get(se.originalIndex);
            if (orig == null) continue;
            Object cloned = allocateAndShallowCopy(orig);
            if (cloned == null) continue;
            MappedReflect.setInt(cloned, "TLRPC$MessageEntity", "offset", se.offset);
            MappedReflect.setInt(cloned, "TLRPC$MessageEntity", "length", se.length);
            out.add(cloned);
        }
        return out.isEmpty() ? null : out;
    }

    private static boolean isCustomEmojiEntity(Object ent) {
        return ClassLoad.isTlInstance(ent, ClassNames.TLRPC_TL_MESSAGE_ENTITY_CUSTOM_EMOJI, "TL_messageEntityCustomEmoji");
    }

    private static boolean isSplittableFormattingEntity(Object ent) {
        return ClassLoad.isTlInstance(ent, ClassNames.TLRPC_TL_MESSAGE_ENTITY_BOLD, "TL_messageEntityBold")
                || ClassLoad.isTlInstance(ent, ClassNames.TLRPC_TL_MESSAGE_ENTITY_ITALIC, "TL_messageEntityItalic")
                || ClassLoad.isTlInstance(ent, ClassNames.TLRPC_TL_MESSAGE_ENTITY_UNDERLINE, "TL_messageEntityUnderline")
                || ClassLoad.isTlInstance(ent, ClassNames.TLRPC_TL_MESSAGE_ENTITY_STRIKE, "TL_messageEntityStrike")
                || ClassLoad.isTlInstance(ent, ClassNames.TLRPC_TL_MESSAGE_ENTITY_SPOILER, "TL_messageEntitySpoiler")
                || ClassLoad.isTlInstance(ent, ClassNames.TLRPC_TL_MESSAGE_ENTITY_BLOCKQUOTE, "TL_messageEntityBlockquote")
                || ClassLoad.isTlInstance(ent, ClassNames.TLRPC_TL_MESSAGE_ENTITY_CODE, "TL_messageEntityCode")
                || ClassLoad.isTlInstance(ent, ClassNames.TLRPC_TL_MESSAGE_ENTITY_PRE, "TL_messageEntityPre")
                || ClassLoad.isTlInstance(ent, ClassNames.TLRPC_TL_MESSAGE_ENTITY_TEXT_URL, "TL_messageEntityTextUrl");
    }

    // -------------------------------------------------------------------------
    // Per-(account, peer) sequential FIFO dispatch
    // -------------------------------------------------------------------------

    private static void enqueueFollowUpChunks(String queueKey, List<QueuedChunk> followUps) {
        PeerSendQueue queue = PEER_QUEUES.computeIfAbsent(queueKey, k -> new PeerSendQueue());
        boolean startNow;
        synchronized (queue) {
            queue.items.addAll(followUps);
            startNow = !queue.running;
            if (startNow) queue.running = true;
        }
        if (startNow) {
            int firstDelay = Math.max(40, followUps.get(0).delayMs);
            MainThread.postDelayed(() -> drainNextChunk(queueKey, queue), firstDelay);
        }
    }

    private static void drainNextChunk(String queueKey, PeerSendQueue queue) {
        QueuedChunk next;
        int followingDelay = 0;
        boolean hasMore;
        synchronized (queue) {
            next = queue.items.poll();
            if (next == null) {
                queue.running = false;
                PEER_QUEUES.remove(queueKey, queue);
                return;
            }
            QueuedChunk peek = queue.items.peek();
            hasMore = (peek != null);
            if (hasMore) {
                followingDelay = Math.max(40, peek.delayMs);
            } else {
                queue.running = false;
                PEER_QUEUES.remove(queueKey, queue);
            }
        }

        try {
            Method m = SendMessagePipeline.getTargetMethod();
            if (m != null && next.helperInstance != null && next.paramsObj != null) {
                markBypass(next.paramsObj);
                ConfirmSendingHooks.markBypass(next.paramsObj);
                ChatComposerHooks.markAutoMergeBypass(next.paramsObj);
                try {
                    m.invoke(next.helperInstance, next.paramsObj);
                } finally {
                    consumeBypass(next.paramsObj);
                    ChatComposerHooks.consumeAutoMergeBypass(next.paramsObj);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }

        if (hasMore) {
            MainThread.postDelayed(() -> drainNextChunk(queueKey, queue), followingDelay);
        }
    }

    static void markBypass(Object obj) {
        if (obj == null) return;
        synchronized (BYPASS_PARAMS) {
            if (!BYPASS_PARAMS.containsKey(obj)) {
                while (BYPASS_PARAMS.size() >= MAX_BYPASS_SET && !BYPASS_ORDER.isEmpty()) {
                    Object oldest = BYPASS_ORDER.pollFirst();
                    if (oldest != null) {
                        BYPASS_PARAMS.remove(oldest);
                    }
                }
                BYPASS_PARAMS.put(obj, Boolean.TRUE);
                BYPASS_ORDER.addLast(obj);
            }
        }
    }

    static boolean consumeBypass(Object obj) {
        if (obj == null) return false;
        synchronized (BYPASS_PARAMS) {
            boolean removed = BYPASS_PARAMS.remove(obj) != null;
            if (removed) {
                java.util.Iterator<Object> it = BYPASS_ORDER.iterator();
                while (it.hasNext()) {
                    if (it.next() == obj) {
                        it.remove();
                        break;
                    }
                }
            }
            return removed;
        }
    }

    static int getBypassCountForTest() {
        synchronized (BYPASS_PARAMS) {
            return BYPASS_PARAMS.size();
        }
    }

    // -------------------------------------------------------------------------
    // R8-safe object allocation & shallow field copy (handles stripped <init>()V)
    // -------------------------------------------------------------------------

    public static Object allocateAndShallowCopy(Object source) {
        if (source == null) return null;
        Class<?> cls = source.getClass();
        Object copy = ReflectHelper.allocateInstance(cls);
        if (copy == null) return null;
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                try {
                    f.setAccessible(true);
                    f.set(copy, f.get(source));
                } catch (Throwable ignored) {}
            }
        }
        return copy;
    }

    // -------------------------------------------------------------------------
    // Mapped reflection helpers
    // -------------------------------------------------------------------------

}
