package com.magiii.televipnext.features.translator;

import android.text.TextUtils;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ghost.GhostPeerResolver;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.translator.TranslationEntityCodec.DecodedText;
import com.magiii.televipnext.features.translator.TranslationEntityCodec.EncodedText;
import com.magiii.televipnext.features.translator.TranslationEntityCodec.EntitySpan;
import com.magiii.televipnext.features.translator.TranslatorConfig.State;
import com.magiii.televipnext.features.translator.TranslatorEngine.TranslationResponse;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.hooks.MessageBubblePipeline;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.ArgsResolver;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.messenger.MessageObject;
import com.magiii.televipnext.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.sqlite.SQLiteCursor;
import com.magiii.televipnext.virtuals.sqlite.SQLiteDatabase;
import com.magiii.televipnext.virtuals.tgnet.NativeByteBuffer;
import com.magiii.televipnext.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Translator 2.0 MTProto &amp; TranslateController interceptor powered by TeleVip AI Core:
 * <ul>
 *     <li>Intercepts {@code TL_messages_translateText} and {@code TL_messages_translateRichMessage}
 *         with R8-safe TL field mappings and {@link XposedCompat#newInstanceSpecial} instantiation.</li>
 *     <li>Eliminates cache-miss reverts ({@code BUG-054}) by querying Telegram's local
 *         {@code MessagesStorage} SQLite ({@code messages_v2} / {@code messages_topics}) on cache misses.</li>
 *     <li>Preserves spoilers and rich formatting entities ({@code BUG-055}) via {@link TranslationEntityCodec}.</li>
 *     <li>Supports bilingual bubble display ({@code FR-074}), Always Show Translate ({@code FR-071}),
 *         and privacy-guarded sliding conversation context for AI Core translation.</li>
 * </ul>
 */
public final class TranslatorHooks {

    private static final int MAX_MSG_CACHE = 3000;
    private static final int MAX_RICH_CACHE = 500;
    private static final int MAX_CONTEXT_DIALOGS = 40;
    private static final int MAX_CONTEXT_PER_DIALOG = 16;
    private static final long SQLITE_FALLBACK_TIMEOUT_MS = 1800L;

    private static volatile boolean initialized = false;

    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "tv-translator");
        t.setDaemon(true);
        return t;
    });

    private static final class CachedMessage {
        final String text;
        final List<EntitySpan> entities;

        CachedMessage(String text, List<EntitySpan> entities) {
            this.text = text != null ? text : "";
            this.entities = entities != null ? entities : Collections.emptyList();
        }
    }

    /** Lightweight LRU cache of (dialogId:msgId) -> original message text + entity spans. */
    private static final Map<String, CachedMessage> MESSAGE_CACHE = Collections.synchronizedMap(
            new LinkedHashMap<String, CachedMessage>(256, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CachedMessage> eldest) {
                    return size() > MAX_MSG_CACHE;
                }
            });

    /** Bounded LRU cache of (dialogId:msgId) -> original TL_iv$RichMessage. */
    private static final Map<String, Object> MESSAGE_RICH_CACHE = Collections.synchronizedMap(
            new LinkedHashMap<String, Object>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Object> eldest) {
                    return size() > MAX_RICH_CACHE;
                }
            });

    /** Per-dialog sliding buffer of recent plain-text messages (msgId -> text) for AI context. */
    private static final Map<Long, LinkedHashMap<Integer, String>> DIALOG_CONTEXT_RING =
            Collections.synchronizedMap(new LinkedHashMap<Long, LinkedHashMap<Integer, String>>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Long, LinkedHashMap<Integer, String>> eldest) {
                    return size() > MAX_CONTEXT_DIALOGS;
                }
            });

    private TranslatorHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            TranslatorConfig.addListener(TranslatorEngine::clearCache);
            AiConfig.addListener(TranslatorEngine::clearCache);
            hookConnectionsManager();
            hookTranslateController();
            hookChatMessageCellCache();
            ComposeTranslateHooks.init();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static boolean isSuppressedByNative() {
        return ConfigManager.translatorProvider != null && ConfigManager.translatorProvider.isNativeBuiltIn();
    }

    static boolean isFeatureEnabled() {
        return !isSuppressedByNative() && TranslatorConfig.isEnabled();
    }

    // -------------------------------------------------------------------------
    // 1. ConnectionsManager#sendRequestInternal: Intercept all translate calls
    // -------------------------------------------------------------------------

    private static void hookConnectionsManager() {
        Class<?> cmCls = ClassLoad.getClass(ClassNames.CONNECTIONS_MANAGER, Utils.classLoader, false);
        if (cmCls == null) return;

        Class<?>[] expectedTypes = new Class[]{
                ClassLoad.getClass(ClassNames.TL_OBJECT),
                ClassLoad.getClass(ClassNames.REQUEST_DELEGATE),
                ClassLoad.getClass(ClassNames.REQUEST_DELEGATE_TIMESTAMP),
                ClassLoad.getClass(ClassNames.QUICK_ACK_DELEGATE),
                ClassLoad.getClass(ClassNames.WRITE_TO_SOCKET_DELEGATE),
                int.class, int.class, int.class, boolean.class, int.class
        };

        HMethod.hookMethod(
                cmCls,
                Obfuscate.getMethodName("ConnectionsManager", "sendRequestInternal"),
                ArgsResolver.merge("sendRequestInternal", expectedTypes, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        try {
                            if (!isFeatureEnabled() || param.args == null || param.args.length < 2) return;
                            Object req = param.args[0];
                            Object delegate = param.args[1];
                            if (req == null || delegate == null) return;

                            boolean isPlainTranslate = isTranslateTextRequest(req);
                            boolean isRichTranslate = !isPlainTranslate && isTranslateRichRequest(req);
                            if (!isPlainTranslate && !isRichTranslate) return;

                            if (isRichTranslate) {
                                handleRichTranslateRequest(param, req, delegate);
                                return;
                            }

                            handlePlainTranslateRequest(param, req, delegate);
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                    }
                })
        );
    }

    private static void handlePlainTranslateRequest(
            BaseMethodHook.MethodHookParam param, Object req, Object delegate) {
        final String reqToLang = readMappedString(req, "TL_messages_translateText", "to_lang");
        final State snapshotState = TranslatorConfig.getMutableCopy();
        final int account = UserConfig.getSelectedAccount();

        // 1. Direct text array (TranslateAlert2, Polls, Bio, Selected Text)
        Object textFieldVal = readMappedObject(req, "TL_messages_translateText", "text");
        if (textFieldVal instanceof List && !((List<?>) textFieldVal).isEmpty()) {
            List<?> rawList = (List<?>) textFieldVal;
            List<CachedMessage> directItems = new ArrayList<>(rawList.size());
            for (Object item : rawList) {
                if (item == null) {
                    directItems.add(new CachedMessage("", Collections.emptyList()));
                } else if (item instanceof CharSequence) {
                    directItems.add(new CachedMessage(item.toString(), Collections.emptyList()));
                } else {
                    String s = readMappedString(item, "TL_textWithEntities", "text");
                    List<EntitySpan> spans = extractEntitySpans(
                            readMappedObject(item, "TL_textWithEntities", "entities"));
                    directItems.add(new CachedMessage(s != null ? s : "", spans));
                }
            }
            param.setResult(null);
            EXECUTOR.execute(() -> runPlainTranslationBatch(
                    account, 0L, null, directItems, false, snapshotState, reqToLang, delegate));
            return;
        }

        // 2. Peer + Message IDs batch (Whole-chat real-time translate & inline chat translate)
        Object peerObj = readMappedObject(req, "TL_messages_translateText", "peer");
        Object idsObj = readMappedObject(req, "TL_messages_translateText", "id");
        if (peerObj == null || !(idsObj instanceof List) || ((List<?>) idsObj).isEmpty()) {
            return;
        }
        final long dialogId = extractInputPeerDialogId(peerObj);
        if (dialogId == 0L) return;

        List<?> rawIds = (List<?>) idsObj;
        final List<Integer> msgIds = new ArrayList<>(rawIds.size());
        final List<CachedMessage> initialItems = new ArrayList<>(rawIds.size());
        final List<Integer> missingIds = new ArrayList<>();
        for (Object idEl : rawIds) {
            if (!(idEl instanceof Number)) return;
            int mid = ((Number) idEl).intValue();
            msgIds.add(mid);
            CachedMessage cached = MESSAGE_CACHE.get(msgCacheKey(dialogId, mid));
            initialItems.add(cached);
            if (cached == null) {
                missingIds.add(mid);
            }
        }

        // Intercept unconditionally — never fall back to Telegram server (PREMIUM_ACCOUNT_REQUIRED)
        param.setResult(null);

        EXECUTOR.execute(() -> {
            if (!missingIds.isEmpty()) {
                Map<Integer, CachedMessage> fromDb = loadMessagesFromStorage(account, dialogId, missingIds);
                for (int i = 0; i < msgIds.size(); i++) {
                    if (initialItems.get(i) == null) {
                        CachedMessage loaded = fromDb.get(msgIds.get(i));
                        initialItems.set(i, loaded != null ? loaded : new CachedMessage("", Collections.emptyList()));
                    }
                }
            }
            runPlainTranslationBatch(
                    account, dialogId, msgIds, initialItems, true, snapshotState, reqToLang, delegate);
        });
    }

    private static void runPlainTranslationBatch(
            int account,
            long dialogId,
            List<Integer> msgIds,
            List<CachedMessage> items,
            boolean isChatBatch,
            State snapshotState,
            String reqToLang,
            Object delegate) {
        try {
            // Privacy guard: never leak Secret Chat or Hidden Chat content to external cloud AI endpoints
            State effectiveState = applyPrivacyGuardForTranslation(account, dialogId, snapshotState);

            List<EncodedText> encodedList = new ArrayList<>(items.size());
            List<String> markedTexts = new ArrayList<>(items.size());
            for (CachedMessage item : items) {
                EncodedText enc = TranslationEntityCodec.encode(item.text, item.entities);
                encodedList.add(enc);
                markedTexts.add(enc.markedText);
            }

            List<String> contextLines = null;
            if (isChatBatch
                    && TranslatorConfig.PROVIDER_OPENAI.equals(effectiveState.provider)
                    && effectiveState.contextWindow > 0
                    && !isPrivacyRestrictedDialog(account, dialogId)) {
                int minId = Integer.MAX_VALUE;
                if (msgIds != null) {
                    for (int mid : msgIds) {
                        if (mid > 0 && mid < minId) minId = mid;
                    }
                }
                contextLines = collectRecentContext(dialogId, minId, effectiveState.contextWindow);
            }

            TranslationResponse res = TranslatorEngine.translateBatch(
                    effectiveState, markedTexts, reqToLang, true, contextLines);

            List<DecodedText> finalPayloads = new ArrayList<>(items.size());
            for (int i = 0; i < items.size(); i++) {
                CachedMessage orig = items.get(i);
                EncodedText enc = encodedList.get(i);
                String translatedRaw = i < res.texts.size() && res.texts.get(i) != null
                        ? res.texts.get(i) : orig.text;
                DecodedText decoded = TranslationEntityCodec.decode(translatedRaw, enc.indexedSpans);
                if (isChatBatch && effectiveState.bilingualMode) {
                    finalPayloads.add(TranslationEntityCodec.buildBilingual(
                            orig.text, orig.entities, decoded.plainText, decoded.spans));
                } else {
                    finalPayloads.add(decoded);
                }
            }

            Object tlResponse = buildPlainTranslateResponse(finalPayloads);
            if (tlResponse != null) {
                new RequestDelegate(delegate).run(tlResponse, null);
            } else {
                new RequestDelegate(delegate).run(null, buildTlError(500, "TRANSLATE_BUILD_FAILED"));
            }
        } catch (Throwable err) {
            Logger.e(err);
            String msg = err.getMessage() != null ? err.getMessage() : "TRANSLATE_FAILED";
            new RequestDelegate(delegate).run(null, buildTlError(500, msg));
        }
    }

    private static State applyPrivacyGuardForTranslation(int account, long dialogId, State st) {
        if (dialogId == 0L || !TranslatorConfig.PROVIDER_OPENAI.equals(st.provider)) {
            return st;
        }
        if (!isPrivacyRestrictedDialog(account, dialogId)) {
            return st;
        }
        AiResolvedModel active = TranslatorEngine.resolveTranslationAiModel(st);
        if (active != null && active.isLocalEndpoint()) {
            // Local LAN/Ollama endpoints stay on device/LAN -> allowed
            return st;
        }
        // Switch silently to non-LLM fallback if autoFallback is enabled, otherwise keep privacy guard
        if (st.autoFallback) {
            State safe = st.copy();
            safe.provider = TranslatorConfig.PROVIDER_GOOGLE;
            return safe;
        }
        return st;
    }

    private static boolean isPrivacyRestrictedDialog(int account, long dialogId) {
        if (dialogId == 0L) return false;
        AiConfig.State ai = AiConfig.getState();
        if (ai.blockSecretChats && GhostPeerResolver.isEncryptedDialog(dialogId)) {
            return true;
        }
        return ai.blockHiddenChats && HiddenChatsConfig.isHidden(account, dialogId);
    }

    // -------------------------------------------------------------------------
    // 2. TranslateController: Unlock whole-chat translate, Always Show & cache
    // -------------------------------------------------------------------------

    private static void hookTranslateController() {
        Class<?> tcCls = ClassLoad.getClass(ClassNames.TRANSLATE_CONTROLLER, Utils.classLoader, false);
        if (tcCls == null) return;

        BaseMethodHook unlockHook = new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!isFeatureEnabled()) return;
                if (TranslatorConfig.getState().unlockChatTranslate) {
                    param.setResult(Boolean.TRUE);
                }
            }
        };

        // isChatTranslateEnabled()Z
        String chatEnabledName = Obfuscate.getMethodName("TranslateController", "isChatTranslateEnabled");
        Method mChatEnabled = ReflectHelper.findMethodExactIfExists(tcCls, chatEnabledName);
        if (mChatEnabled == null && !"isChatTranslateEnabled".equals(chatEnabledName)) {
            mChatEnabled = ReflectHelper.findMethodExactIfExists(tcCls, "isChatTranslateEnabled");
        }
        if (mChatEnabled != null && mChatEnabled.getReturnType() == boolean.class) {
            HMethod.hookMethod(mChatEnabled, unlockHook);
        }

        // isFeatureAvailable()Z
        String feat0Name = Obfuscate.getMethodName("TranslateController", "isFeatureAvailable0");
        Method mFeat0 = ReflectHelper.findMethodExactIfExists(tcCls, feat0Name);
        if (mFeat0 == null) {
            mFeat0 = ReflectHelper.findMethodExactIfExists(tcCls, "isFeatureAvailable");
        }
        if (mFeat0 != null && mFeat0.getReturnType() == boolean.class) {
            HMethod.hookMethod(mFeat0, unlockHook);
        }

        // isFeatureAvailable(long)Z
        String feat1Name = Obfuscate.getMethodName("TranslateController", "isFeatureAvailable1");
        Method mFeat1 = ReflectHelper.findMethodExactIfExists(tcCls, feat1Name, long.class);
        if (mFeat1 == null) {
            mFeat1 = ReflectHelper.findMethodExactIfExists(tcCls, "isFeatureAvailable", long.class);
        }
        if (mFeat1 != null && mFeat1.getReturnType() == boolean.class) {
            HMethod.hookMethod(mFeat1, unlockHook);
        }

        // FR-071: Always Show Translate (bypass "do_not_translate" restricted languages set)
        String restrictedName = Obfuscate.getMethodName("TranslateController", "getRestrictedLanguages");
        Method mRestricted = ReflectHelper.findMethodExactIfExists(tcCls, restrictedName);
        if (mRestricted == null && !"getRestrictedLanguages".equals(restrictedName)) {
            mRestricted = ReflectHelper.findMethodExactIfExists(tcCls, "getRestrictedLanguages");
        }
        if (mRestricted != null) {
            HMethod.hookMethod(mRestricted, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!isFeatureEnabled()) return;
                    if (TranslatorConfig.getState().alwaysShowTranslate) {
                        param.setResult(new HashSet<String>());
                    }
                }
            });
        }

        // Cache MessageObject texts & entities as they enter TranslateController#pushToTranslate
        String pushMapped = Obfuscate.getMethodName("TranslateController", "pushToTranslateMethods");
        BaseMethodHook cacheMsgHook = new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!isFeatureEnabled() || param.args == null || param.args.length == 0) return;
                cacheRawMessageObject(param.args[0]);
            }
        };
        if (pushMapped != null && !pushMapped.isEmpty() && !"pushToTranslateMethods".equals(pushMapped)) {
            for (String part : pushMapped.split(",")) {
                String mn = part.trim();
                if (!mn.isEmpty()) {
                    try {
                        XposedCompat.hookAllMethods(tcCls, mn, cacheMsgHook);
                    } catch (Throwable ignored) {}
                }
            }
        } else {
            try {
                XposedCompat.hookAllMethods(tcCls, "pushToTranslate", cacheMsgHook);
            } catch (Throwable ignored) {}
        }
    }

    // -------------------------------------------------------------------------
    // 3. ChatMessageCell: Passive O(1) cache on cell bind via MessageBubblePipeline
    // -------------------------------------------------------------------------

    private static void hookChatMessageCellCache() {
        MessageBubblePipeline.registerCellBindObserver((cell, rawMsgObj) -> {
            if (!isFeatureEnabled() || rawMsgObj == null) return;
            cacheRawMessageObject(rawMsgObj);
        });
    }

    private static void cacheRawMessageObject(Object rawMsgObj) {
        if (rawMsgObj == null) return;
        try {
            MessageObject mo = new MessageObject(rawMsgObj);
            TLRPC.Message msgWrap = mo.getMessageOwner();
            Object tlMsg = msgWrap != null ? msgWrap.get_Message() : null;
            if (tlMsg == null) return;

            long dialogId = mo.getDialogId();
            int msgId = readMappedInt(tlMsg, "TLRPC$Message", "id");
            if (dialogId == 0L || msgId == 0) return;

            cacheTlMessage(dialogId, msgId, tlMsg);
        } catch (Throwable ignored) {}
    }

    private static CachedMessage cacheTlMessage(long dialogId, int msgId, Object tlMsg) {
        String key = msgCacheKey(dialogId, msgId);
        String text = readMappedString(tlMsg, "TLRPC$Message", "message");
        if (text == null) text = readStringField(tlMsg, "message");
        String safeText = text != null ? text : "";

        Object rawEntities = readMappedObject(tlMsg, "TLRPC$Message", "entities");
        List<EntitySpan> spans = extractEntitySpans(rawEntities);
        CachedMessage entry = new CachedMessage(safeText, spans);
        MESSAGE_CACHE.put(key, entry);

        if (!safeText.trim().isEmpty() && !GhostPeerResolver.isEncryptedDialog(dialogId)) {
            recordDialogContext(dialogId, msgId, safeText);
        }

        Object richMsg = readMappedObject(tlMsg, "TLRPC$Message", "rich_message");
        if (richMsg != null) {
            MESSAGE_RICH_CACHE.put(key, richMsg);
        } else {
            MESSAGE_RICH_CACHE.remove(key);
        }
        return entry;
    }

    private static void recordDialogContext(long dialogId, int msgId, String text) {
        synchronized (DIALOG_CONTEXT_RING) {
            LinkedHashMap<Integer, String> ring = DIALOG_CONTEXT_RING.get(dialogId);
            if (ring == null) {
                ring = new LinkedHashMap<Integer, String>(24, 0.75f, false) {
                    @Override
                    protected boolean removeEldestEntry(Map.Entry<Integer, String> eldest) {
                        return size() > MAX_CONTEXT_PER_DIALOG;
                    }
                };
                DIALOG_CONTEXT_RING.put(dialogId, ring);
            }
            ring.put(msgId, text);
        }
    }

    private static List<String> collectRecentContext(long dialogId, int beforeMsgId, int limit) {
        if (dialogId == 0L || limit <= 0) return Collections.emptyList();
        List<Map.Entry<Integer, String>> older = new ArrayList<>();
        synchronized (DIALOG_CONTEXT_RING) {
            LinkedHashMap<Integer, String> ring = DIALOG_CONTEXT_RING.get(dialogId);
            if (ring == null || ring.isEmpty()) return Collections.emptyList();
            for (Map.Entry<Integer, String> e : ring.entrySet()) {
                if (e.getKey() < beforeMsgId && e.getValue() != null && !e.getValue().trim().isEmpty()) {
                    older.add(e);
                }
            }
        }
        if (older.isEmpty()) return Collections.emptyList();
        older.sort((a, b) -> Integer.compare(a.getKey(), b.getKey()));
        int start = Math.max(0, older.size() - limit);
        List<String> out = new ArrayList<>(older.size() - start);
        for (int i = start; i < older.size(); i++) {
            out.add(older.get(i).getValue());
        }
        return out;
    }

    // -------------------------------------------------------------------------
    // 4. MessagesStorage SQLite Cache-Miss Fallback (Fixes BUG-054)
    // -------------------------------------------------------------------------

    private static Map<Integer, CachedMessage> loadMessagesFromStorage(
            int account, long dialogId, List<Integer> missingIds) {
        Map<Integer, CachedMessage> out = new HashMap<>();
        if (dialogId == 0L || missingIds == null || missingIds.isEmpty()) return out;
        try {
            MessagesStorage ms = MessagesStorage.getInstance(account);
            if (ms == null || ms.getMessagesStorageObject() == null) return out;
            CountDownLatch latch = new CountDownLatch(1);
            Runnable task = () -> {
                try {
                    SQLiteDatabase db = ms.getDatabase();
                    if (db == null) return;
                    String joined = TextUtils.join(",", missingIds);
                    String[] tables = new String[]{"messages_v2", "messages_topics"};
                    for (String table : tables) {
                        if (out.size() >= missingIds.size()) break;
                        SQLiteCursor cursor = null;
                        try {
                            String sql = "SELECT data, mid FROM " + table
                                    + " WHERE uid = " + dialogId + " AND mid IN (" + joined + ");";
                            cursor = db.queryFinalized(sql, new Object[]{});
                            if (cursor == null) continue;
                            while (cursor.next()) {
                                int mid = cursor.intValue(1);
                                if (out.containsKey(mid)) continue;
                                NativeByteBuffer data = cursor.byteBufferValue(0);
                                if (data == null || data.nativeByteBuffer == null) continue;
                                try {
                                    data.position(0);
                                    int ctor = data.readInt32(false);
                                    TLRPC.Message msg = TLRPC.Message.TLdeserialize(data, ctor, false);
                                    Object tlMsg = msg != null ? msg.get_Message() : null;
                                    if (tlMsg != null) {
                                        CachedMessage cached = cacheTlMessage(dialogId, mid, tlMsg);
                                        out.put(mid, cached);
                                    }
                                } catch (Throwable ignored) {
                                } finally {
                                    try { data.reuse(); } catch (Throwable ignored) {}
                                }
                            }
                        } catch (Throwable ignored) {
                        } finally {
                            if (cursor != null) {
                                try { cursor.dispose(); } catch (Throwable ignored) {}
                            }
                        }
                    }
                } finally {
                    latch.countDown();
                }
            };
            com.magiii.televipnext.virtuals.messenger.DispatchQueue sq = ms.getStorageQueue();
            if (sq != null) {
                sq.postRunnable(task);
                latch.await(SQLITE_FALLBACK_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static String msgCacheKey(long dialogId, int msgId) {
        return dialogId + ":" + msgId;
    }

    // -------------------------------------------------------------------------
    // Rich Message translation (with SQLite cache-miss fallback)
    // -------------------------------------------------------------------------

    private static void handleRichTranslateRequest(
            BaseMethodHook.MethodHookParam param, Object req, Object delegate) {
        Class<?> translatedRichCls = ClassLoad.getClass(
                ClassNames.TL_MESSAGES_TRANSLATED_RICH_MESSAGE, Utils.classLoader, false);
        Class<?> richMessageCls = ClassLoad.getClass(
                ClassNames.TL_IV_RICH_MESSAGE, Utils.classLoader, false);
        if (translatedRichCls == null || richMessageCls == null) {
            return;
        }

        final String reqToLang = readMappedString(req, "TL_messages_translateRichMessage", "to_lang");
        final State snapshotState = TranslatorConfig.getMutableCopy();
        final int account = UserConfig.getSelectedAccount();

        // 1. Direct inputRichMessage array
        Object textFieldVal = readMappedObject(req, "TL_messages_translateRichMessage", "text");
        if (textFieldVal instanceof List && !((List<?>) textFieldVal).isEmpty()) {
            List<Object> direct = new ArrayList<>();
            for (Object item : (List<?>) textFieldVal) {
                if (item == null) return;
                direct.add(item);
            }
            RichMessageTranslator.PreparedBatch batch = RichMessageTranslator.prepare(direct, richMessageCls);
            if (batch == null) return;
            param.setResult(null);
            EXECUTOR.execute(() -> executeRichBatch(batch, translatedRichCls, snapshotState, reqToLang, delegate));
            return;
        }

        // 2. Peer + Message IDs batch
        Object peerObj = readMappedObject(req, "TL_messages_translateRichMessage", "peer");
        Object idsObj = readMappedObject(req, "TL_messages_translateRichMessage", "id");
        if (peerObj == null || !(idsObj instanceof List) || ((List<?>) idsObj).isEmpty()) {
            return;
        }
        final long dialogId = extractInputPeerDialogId(peerObj);
        if (dialogId == 0L) return;

        List<?> rawIds = (List<?>) idsObj;
        final List<Integer> msgIds = new ArrayList<>(rawIds.size());
        final List<Object> initialRich = new ArrayList<>(rawIds.size());
        final List<Integer> missingIds = new ArrayList<>();
        for (Object idEl : rawIds) {
            if (!(idEl instanceof Number)) return;
            int mid = ((Number) idEl).intValue();
            msgIds.add(mid);
            Object cached = MESSAGE_RICH_CACHE.get(msgCacheKey(dialogId, mid));
            initialRich.add(cached);
            if (cached == null) missingIds.add(mid);
        }

        if (missingIds.isEmpty()) {
            RichMessageTranslator.PreparedBatch batch = RichMessageTranslator.prepare(initialRich, richMessageCls);
            if (batch == null) return;
            param.setResult(null);
            EXECUTOR.execute(() -> executeRichBatch(batch, translatedRichCls, snapshotState, reqToLang, delegate));
            return;
        }

        // Has misses -> load from MessagesStorage SQLite on worker thread
        param.setResult(null);
        EXECUTOR.execute(() -> {
            try {
                loadMessagesFromStorage(account, dialogId, missingIds);
                for (int i = 0; i < msgIds.size(); i++) {
                    if (initialRich.get(i) == null) {
                        Object loaded = MESSAGE_RICH_CACHE.get(msgCacheKey(dialogId, msgIds.get(i)));
                        if (loaded == null) {
                            new RequestDelegate(delegate).run(null, buildTlError(500, "RICH_CACHE_MISS"));
                            return;
                        }
                        initialRich.set(i, loaded);
                    }
                }
                RichMessageTranslator.PreparedBatch batch = RichMessageTranslator.prepare(initialRich, richMessageCls);
                if (batch == null) {
                    new RequestDelegate(delegate).run(null, buildTlError(500, "RICH_PREPARE_FAILED"));
                    return;
                }
                executeRichBatch(batch, translatedRichCls, snapshotState, reqToLang, delegate);
            } catch (Throwable err) {
                Logger.e(err);
                new RequestDelegate(delegate).run(null, buildTlError(500,
                        err.getMessage() != null ? err.getMessage() : "RICH_TRANSLATE_FAILED"));
            }
        });
    }

    private static void executeRichBatch(
            RichMessageTranslator.PreparedBatch batch,
            Class<?> translatedRichCls,
            State snapshotState,
            String reqToLang,
            Object delegate) {
        try {
            if (batch.hasTranslatableTexts()) {
                TranslationResponse res = TranslatorEngine.translateBatch(
                        snapshotState, batch.coreTexts, reqToLang);
                batch.applyTranslations(res.texts);
            }
            Object tlResponse = batch.buildResponse(translatedRichCls);
            if (tlResponse != null) {
                new RequestDelegate(delegate).run(tlResponse, null);
            } else {
                new RequestDelegate(delegate).run(null, buildTlError(500, "TRANSLATE_BUILD_FAILED"));
            }
        } catch (Throwable err) {
            Logger.e(err);
            String msg = err.getMessage() != null ? err.getMessage() : "TRANSLATE_FAILED";
            new RequestDelegate(delegate).run(null, buildTlError(500, msg));
        }
    }

    // -------------------------------------------------------------------------
    // Entity Extraction, Cloning & TLRPC Response Builders
    // -------------------------------------------------------------------------

    private static List<EntitySpan> extractEntitySpans(Object rawList) {
        if (!(rawList instanceof List) || ((List<?>) rawList).isEmpty()) {
            return Collections.emptyList();
        }
        List<?> list = (List<?>) rawList;
        List<EntitySpan> out = new ArrayList<>(list.size());
        for (Object ent : list) {
            if (ent == null) continue;
            int off = readMappedInt(ent, "TLRPC$MessageEntity", "offset");
            int len = readMappedInt(ent, "TLRPC$MessageEntity", "length");
            if (len > 0 && off >= 0) {
                out.add(new EntitySpan(off, len, ent, ent.getClass().getSimpleName()));
            }
        }
        return out;
    }

    private static Object cloneEntityWithRange(EntitySpan span) {
        if (span == null || span.templateEntity == null) return null;
        try {
            Object template = span.templateEntity;
            Object copy = allocateInstanceSafe(template.getClass());
            if (copy == null) return null;
            for (Class<?> c = template.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    f.set(copy, f.get(template));
                }
            }
            writeMappedInt(copy, "TLRPC$MessageEntity", "offset", span.offset);
            writeMappedInt(copy, "TLRPC$MessageEntity", "length", span.length);
            return copy;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object buildPlainTranslateResponse(List<DecodedText> payloads) {
        try {
            Class<?> respCls = ClassLoad.getClass(
                    ClassNames.TL_MESSAGES_TRANSLATE_RESULT, Utils.classLoader, false);
            Class<?> tweCls = ClassLoad.getClass(ClassNames.TL_TEXT_WITH_ENTITIES, Utils.classLoader, false);
            if (respCls == null || tweCls == null) return null;

            Object respObj = allocateInstanceSafe(respCls);
            if (respObj == null) return null;
            ArrayList<Object> resultList = new ArrayList<>(payloads.size());
            for (DecodedText payload : payloads) {
                Object twe = allocateInstanceSafe(tweCls);
                if (twe == null) continue;
                writeMappedField(twe, "TL_textWithEntities", "text",
                        payload.plainText != null ? payload.plainText : "");
                ArrayList<Object> entList = new ArrayList<>();
                if (payload.spans != null) {
                    for (EntitySpan sp : payload.spans) {
                        Object cloned = cloneEntityWithRange(sp);
                        if (cloned != null) entList.add(cloned);
                    }
                }
                writeMappedField(twe, "TL_textWithEntities", "entities", entList);
                resultList.add(twe);
            }
            writeMappedField(respObj, "TL_messages_translateResult", "result", resultList);
            return respObj;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static Object buildTlError(int code, String message) {
        try {
            Class<?> errCls = ClassLoad.getClass(ClassNames.TL_ERROR, Utils.classLoader, false);
            if (errCls == null) return null;
            Object err = allocateInstanceSafe(errCls);
            if (err == null) return null;
            writeMappedInt(err, "TL_error", "code", code);
            writeMappedField(err, "TL_error", "text", message != null ? message : "TRANSLATE_ERROR");
            return err;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object allocateInstanceSafe(Class<?> cls) {
        if (cls == null) return null;
        try {
            Constructor<?> c = cls.getDeclaredConstructor();
            c.setAccessible(true);
            return c.newInstance();
        } catch (Throwable ignored) {}
        for (Class<?> sup = cls.getSuperclass(); sup != null; sup = sup.getSuperclass()) {
            try {
                Constructor<?> superCtor = sup.getDeclaredConstructor();
                superCtor.setAccessible(true);
                Object inst = XposedCompat.newInstanceSpecial(superCtor, cls);
                if (inst != null) return inst;
            } catch (Throwable ignored) {}
        }
        try {
            Class<?> unsafeCls = Class.forName("sun.misc.Unsafe");
            Field f = unsafeCls.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            Object unsafe = f.get(null);
            Method alloc = unsafeCls.getMethod("allocateInstance", Class.class);
            return alloc.invoke(unsafe, cls);
        } catch (Throwable ignored) {
            return null;
        }
    }

    // -------------------------------------------------------------------------
    // Request / Reflection helpers (R8-safe mapped field access)
    // -------------------------------------------------------------------------

    private static boolean isTranslateTextRequest(Object req) {
        return ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_TRANSLATE_TEXT, "TL_messages_translateText");
    }

    private static boolean isTranslateRichRequest(Object req) {
        return ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_TRANSLATE_RICH_MESSAGE, "TL_messages_translateRichMessage");
    }

    private static long extractInputPeerDialogId(Object inputPeer) {
        if (inputPeer == null) return 0L;
        long cid = readMappedLongField(inputPeer, "TLRPC$InputPeer", "channel_id", 0L);
        if (cid != 0L) return -Math.abs(cid);
        long gid = readMappedLongField(inputPeer, "TLRPC$InputPeer", "chat_id", 0L);
        if (gid != 0L) return -Math.abs(gid);
        long uid = readMappedLongField(inputPeer, "TLRPC$InputPeer", "user_id", 0L);
        if (uid != 0L) return Math.abs(uid);
        try {
            UserConfig uc = UserConfig.getUserConfig();
            if (uc != null) return uc.getClientUserId();
        } catch (Throwable ignored) {}
        return 0L;
    }

    private static Object readMappedObject(Object obj, String classKey, String fieldKey) {
        if (obj == null) return null;
        String mapped = Obfuscate.getFieldName(classKey, fieldKey);
        if (mapped != null && !mapped.isEmpty()) {
            Object v = readObjectField(obj, mapped);
            if (v != null) return v;
        }
        return !fieldKey.equals(mapped) ? readObjectField(obj, fieldKey) : null;
    }

    private static String readMappedString(Object obj, String classKey, String fieldKey) {
        Object v = readMappedObject(obj, classKey, fieldKey);
        return v instanceof String ? (String) v : null;
    }

    private static int readMappedInt(Object obj, String classKey, String fieldKey) {
        if (obj == null) return 0;
        String mapped = Obfuscate.getFieldName(classKey, fieldKey);
        if (mapped != null && !mapped.isEmpty()) {
            try {
                Field f = ReflectHelper.findFieldIfExists(obj.getClass(), mapped);
                if (f != null) {
                    f.setAccessible(true);
                    return f.getInt(obj);
                }
            } catch (Throwable ignored) {}
        }
        try {
            Field f = ReflectHelper.findFieldIfExists(obj.getClass(), fieldKey);
            if (f != null) {
                f.setAccessible(true);
                return f.getInt(obj);
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    private static long readMappedLongField(Object obj, String classKey, String fieldKey, long def) {
        String mapped = Obfuscate.getFieldName(classKey, fieldKey);
        if (mapped != null && !mapped.isEmpty()) {
            long val = readLongField(obj, mapped, Long.MIN_VALUE);
            if (val != Long.MIN_VALUE) return val;
        }
        if (!fieldKey.equals(mapped)) {
            return readLongField(obj, fieldKey, def);
        }
        return def;
    }

    private static void writeMappedField(Object obj, String classKey, String fieldKey, Object value) {
        if (obj == null) return;
        String mapped = Obfuscate.getFieldName(classKey, fieldKey);
        if (mapped != null && !mapped.isEmpty() && setFieldValue(obj, mapped, value)) {
            return;
        }
        if (!fieldKey.equals(mapped)) {
            setFieldValue(obj, fieldKey, value);
        }
    }

    private static void writeMappedInt(Object obj, String classKey, String fieldKey, int value) {
        if (obj == null) return;
        String mapped = Obfuscate.getFieldName(classKey, fieldKey);
        if (mapped != null && !mapped.isEmpty() && setIntFieldValue(obj, mapped, value)) {
            return;
        }
        if (!fieldKey.equals(mapped)) {
            setIntFieldValue(obj, fieldKey, value);
        }
    }

    private static Object readObjectField(Object obj, String fieldName) {
        if (obj == null || fieldName == null) return null;
        try {
            Field f = ReflectHelper.findFieldIfExists(obj.getClass(), fieldName);
            if (f == null) return null;
            f.setAccessible(true);
            return f.get(obj);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String readStringField(Object obj, String fieldName) {
        Object v = readObjectField(obj, fieldName);
        return v instanceof String ? (String) v : null;
    }

    private static long readLongField(Object obj, String fieldName, long def) {
        if (obj == null || fieldName == null) return def;
        try {
            Field f = ReflectHelper.findFieldIfExists(obj.getClass(), fieldName);
            if (f == null) return def;
            f.setAccessible(true);
            return f.getLong(obj);
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static boolean setFieldValue(Object obj, String fieldName, Object value) {
        if (obj == null || fieldName == null) return false;
        try {
            Field f = ReflectHelper.findFieldIfExists(obj.getClass(), fieldName);
            if (f == null) return false;
            f.setAccessible(true);
            f.set(obj, value);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean setIntFieldValue(Object obj, String fieldName, int value) {
        if (obj == null || fieldName == null) return false;
        try {
            Field f = ReflectHelper.findFieldIfExists(obj.getClass(), fieldName);
            if (f == null) return false;
            f.setAccessible(true);
            f.setInt(obj, value);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
