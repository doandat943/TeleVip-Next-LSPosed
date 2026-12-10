package com.magiii.televipnext.features.messages;

import android.os.Handler;
import android.os.Looper;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.messenger.MessagesController;
import com.magiii.televipnext.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Constructor;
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
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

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

    private static final Set<Object> BYPASS_PARAMS = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Map<String, PeerSendQueue> PEER_QUEUES = new ConcurrentHashMap<>();

    private static volatile Method sendParamsMethodObj;
    private static volatile boolean hasGetMaxMessageLengthMethod = true;

    private static final class MainHandlerHolder {
        static final Handler INSTANCE = new Handler(Looper.getMainLooper());
    }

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

    // -------------------------------------------------------------------------
    // Layer 2: Universal smart splitter in SendMessagesHelper#sendMessage(SendMessageParams)
    // -------------------------------------------------------------------------

    private static void installLayer2SendMessageSplitter() {
        Class<?> smhCls = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
        Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
        if (smhCls == null || paramsCls == null) return;

        String methodName = Obfuscate.getMethodName("SendMessagesHelper", "sendMessageParams");
        Method target = ReflectHelper.findMethodExactIfExists(smhCls, methodName, paramsCls);
        if (target == null && !"sendMessage".equals(methodName)) {
            target = ReflectHelper.findMethodExactIfExists(smhCls, "sendMessage", paramsCls);
        }
        if (target == null) return;
        target.setAccessible(true);
        sendParamsMethodObj = target;

        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!AutoSplitConfig.isEnabled() || param.args == null || param.args.length == 0) {
                    return;
                }
                Object paramsObj = param.args[0];
                if (paramsObj == null || consumeBypass(paramsObj)) {
                    return;
                }
                try {
                    handleOutgoingParams(param.thisObject, paramsObj);
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static void handleOutgoingParams(Object helperInstance, Object paramsObj) {
        if (!isPureTextEligible(paramsObj)) return;

        String text = readMappedString(paramsObj, "SendMessageParams", "message");
        if (text == null || text.isEmpty()) return;

        AutoSplitConfig.State cfg = AutoSplitConfig.load();
        int effectiveLimit = cfg.maxChunkLength;

        // Paid-message safety: never split below 4096 if payStars > 0 (avoids extra Star charges!)
        long payStars = readMappedLong(paramsObj, "SendMessageParams", "payStars");
        if (payStars > 0L) {
            effectiveLimit = Math.max(effectiveLimit, TELEGRAM_HARD_LIMIT);
        }
        if (text.length() <= effectiveLimit) return;

        Object rawEntitiesObj = readMappedObject(paramsObj, "SendMessageParams", "entities");
        List<?> origEntities = (rawEntitiesObj instanceof List<?>) ? (List<?>) rawEntitiesObj : null;
        List<AutoSplitEngine.EntitySpan> spans = extractEntitySpans(origEntities);

        List<AutoSplitEngine.Chunk> chunks = AutoSplitEngine.split(text, spans, effectiveLimit);
        if (chunks.size() <= 1) return;

        // Mutate chunk 0 in-place so the current sendMessage(params) call dispatches it immediately.
        AutoSplitEngine.Chunk first = chunks.get(0);
        writeMappedObject(paramsObj, "SendMessageParams", "message", first.text);
        writeMappedObject(paramsObj, "SendMessageParams", "entities", materializeEntities(origEntities, first.entities));

        // Build clones for chunks 1..N-1 BEFORE chunk 0 finishes mutating internal fields.
        long peer = readMappedLong(paramsObj, "SendMessageParams", "peer");
        int acc = MessagesStorage.resolveAccountFromController(helperInstance);
        if (acc < 0) acc = UserConfig.getSelectedAccount();
        String queueKey = acc + ":" + peer;

        List<QueuedChunk> followUps = new ArrayList<>(chunks.size() - 1);
        for (int i = 1; i < chunks.size(); i++) {
            AutoSplitEngine.Chunk chunk = chunks.get(i);
            Object clone = allocateAndShallowCopy(paramsObj);
            if (clone == null) {
                Logger.w("AutoSplitHooks: failed to clone SendMessageParams for chunk " + i);
                break;
            }
            writeMappedObject(clone, "SendMessageParams", "message", chunk.text);
            writeMappedObject(clone, "SendMessageParams", "entities", materializeEntities(origEntities, chunk.entities));

            // Clone HashMap params to avoid concurrent mutation between chunks
            Object origMap = readMappedObject(paramsObj, "SendMessageParams", "params");
            if (origMap instanceof Map<?, ?>) {
                writeMappedObject(clone, "SendMessageParams", "params", new HashMap<>((Map<?, ?>) origMap));
            }

            // Always clear single-message visual/preview extras on follow-up chunks
            writeMappedObject(clone, "SendMessageParams", "webPage", null);
            writeMappedObject(clone, "SendMessageParams", "mediaWebPage", null);
            writeMappedObject(clone, "SendMessageParams", "sendAnimationData", null);
            writeMappedBoolean(clone, "SendMessageParams", "searchLinks", false);
            writeMappedLong(clone, "SendMessageParams", "effect_id", 0L);

            // Keep replyToTopMsg intact for forum topics / discussion threads; clear replyToMsg if configured
            if (cfg.replyFirstChunkOnly) {
                writeMappedObject(clone, "SendMessageParams", "replyToMsg", null);
                writeMappedObject(clone, "SendMessageParams", "replyQuote", null);
                writeMappedObject(clone, "SendMessageParams", "replyToStoryItem", null);
            }

            if (cfg.silentFollowUpChunks) {
                writeMappedBoolean(clone, "SendMessageParams", "notify", false);
            }

            followUps.add(new QueuedChunk(helperInstance, clone, cfg.chunkDelayMs));
        }

        if (!followUps.isEmpty()) {
            enqueueFollowUpChunks(queueKey, followUps);
        }
    }

    private static boolean isPureTextEligible(Object paramsObj) {
        if (readMappedObject(paramsObj, "SendMessageParams", "caption") != null) return false;
        if (readMappedObject(paramsObj, "SendMessageParams", "document") != null) return false;
        if (readMappedObject(paramsObj, "SendMessageParams", "photo") != null) return false;
        if (readMappedObject(paramsObj, "SendMessageParams", "location") != null) return false;
        if (readMappedObject(paramsObj, "SendMessageParams", "user") != null) return false;
        if (readMappedObject(paramsObj, "SendMessageParams", "richMessage") != null) return false;
        if (readMappedObject(paramsObj, "SendMessageParams", "retryMessageObject") != null) return false;
        String path = readMappedString(paramsObj, "SendMessageParams", "path");
        return path == null || path.isEmpty();
    }

    private static List<AutoSplitEngine.EntitySpan> extractEntitySpans(List<?> origEntities) {
        if (origEntities == null || origEntities.isEmpty()) return Collections.emptyList();
        List<AutoSplitEngine.EntitySpan> spans = new ArrayList<>(origEntities.size());
        for (int i = 0; i < origEntities.size(); i++) {
            Object ent = origEntities.get(i);
            if (ent == null) continue;
            int offset = readMappedInt(ent, "TLRPC$MessageEntity", "offset");
            int length = readMappedInt(ent, "TLRPC$MessageEntity", "length");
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
            writeMappedInt(cloned, "TLRPC$MessageEntity", "offset", se.offset);
            writeMappedInt(cloned, "TLRPC$MessageEntity", "length", se.length);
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
            MainHandlerHolder.INSTANCE.postDelayed(() -> drainNextChunk(queueKey, queue), firstDelay);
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
            Method m = sendParamsMethodObj;
            if (m != null && next.helperInstance != null && next.paramsObj != null) {
                markBypass(next.paramsObj);
                ConfirmSendingHooks.markBypass(next.paramsObj);
                m.invoke(next.helperInstance, next.paramsObj);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }

        if (hasMore) {
            MainHandlerHolder.INSTANCE.postDelayed(() -> drainNextChunk(queueKey, queue), followingDelay);
        }
    }

    private static void markBypass(Object obj) {
        if (obj == null) return;
        synchronized (BYPASS_PARAMS) {
            if (BYPASS_PARAMS.size() >= MAX_BYPASS_SET) {
                BYPASS_PARAMS.clear();
            }
            BYPASS_PARAMS.add(obj);
        }
    }

    private static boolean consumeBypass(Object obj) {
        if (obj == null) return false;
        synchronized (BYPASS_PARAMS) {
            return BYPASS_PARAMS.remove(obj);
        }
    }

    // -------------------------------------------------------------------------
    // R8-safe object allocation & shallow field copy (handles stripped <init>()V)
    // -------------------------------------------------------------------------

    static Object allocateAndShallowCopy(Object source) {
        if (source == null) return null;
        Class<?> cls = source.getClass();
        Object copy = allocateInstanceSafe(cls);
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

    private static Object allocateInstanceSafe(Class<?> cls) {
        // 1. Direct 0-arg constructor when preserved
        try {
            Constructor<?> c = cls.getDeclaredConstructor();
            c.setAccessible(true);
            return c.newInstance();
        } catch (Throwable ignored) {}

        // 2. XposedCompat.newInstanceSpecial walking up to nearest superclass 0-arg ctor
        //    (handles R8-stripped SendMessageParams & TLRPC$MessageEntity subclasses on 10/21 APKs)
        for (Class<?> sup = cls.getSuperclass(); sup != null; sup = sup.getSuperclass()) {
            try {
                Constructor<?> superCtor = sup.getDeclaredConstructor();
                superCtor.setAccessible(true);
                Object inst = XposedCompat.newInstanceSpecial(superCtor, cls);
                if (inst != null) return inst;
            } catch (Throwable ignored) {}
        }

        // 3. Last-resort Unsafe.allocateInstance (for non-Xposed or fallback environments)
        try {
            Class<?> unsafeCls = Class.forName("sun.misc.Unsafe");
            Field f = unsafeCls.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            Object unsafe = f.get(null);
            return unsafeCls.getMethod("allocateInstance", Class.class).invoke(unsafe, cls);
        } catch (Throwable ignored) {
            return null;
        }
    }

    // -------------------------------------------------------------------------
    // Mapped reflection helpers
    // -------------------------------------------------------------------------

    private static Field resolveField(Object obj, String classKey, String rawField) {
        if (obj == null) return null;
        Class<?> cls = obj.getClass();
        String mapped = Obfuscate.getFieldName(classKey, rawField);
        Field f = ReflectHelper.findFieldIfExists(cls, mapped);
        if (f == null && !rawField.equals(mapped)) {
            f = ReflectHelper.findFieldIfExists(cls, rawField);
        }
        if (f != null) f.setAccessible(true);
        return f;
    }

    private static Object readMappedObject(Object obj, String classKey, String rawField) {
        try {
            Field f = resolveField(obj, classKey, rawField);
            return f != null ? f.get(obj) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String readMappedString(Object obj, String classKey, String rawField) {
        Object v = readMappedObject(obj, classKey, rawField);
        return v instanceof String ? (String) v : null;
    }

    private static int readMappedInt(Object obj, String classKey, String rawField) {
        try {
            Field f = resolveField(obj, classKey, rawField);
            return f != null ? f.getInt(obj) : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static long readMappedLong(Object obj, String classKey, String rawField) {
        try {
            Field f = resolveField(obj, classKey, rawField);
            return f != null ? f.getLong(obj) : 0L;
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static void writeMappedObject(Object obj, String classKey, String rawField, Object val) {
        try {
            Field f = resolveField(obj, classKey, rawField);
            if (f != null) f.set(obj, val);
        } catch (Throwable ignored) {}
    }

    private static void writeMappedInt(Object obj, String classKey, String rawField, int val) {
        try {
            Field f = resolveField(obj, classKey, rawField);
            if (f != null) f.setInt(obj, val);
        } catch (Throwable ignored) {}
    }

    private static void writeMappedLong(Object obj, String classKey, String rawField, long val) {
        try {
            Field f = resolveField(obj, classKey, rawField);
            if (f != null) f.setLong(obj, val);
        } catch (Throwable ignored) {}
    }

    private static void writeMappedBoolean(Object obj, String classKey, String rawField, boolean val) {
        try {
            Field f = resolveField(obj, classKey, rawField);
            if (f != null) f.setBoolean(obj, val);
        } catch (Throwable ignored) {}
    }
}
