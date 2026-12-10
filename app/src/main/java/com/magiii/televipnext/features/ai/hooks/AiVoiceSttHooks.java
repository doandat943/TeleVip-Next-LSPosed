package com.magiii.televipnext.features.ai.hooks;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.features.ai.actions.AiActionRegistry;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiMessage;
import com.magiii.televipnext.features.ai.core.AiPrivacyGuard;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ai.media.AiSttEngine;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.ui.AiResponseSheet;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.sqlite.SQLiteCursor;
import com.magiii.televipnext.virtuals.sqlite.SQLiteDatabase;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.virtuals.messenger.DispatchQueue;
import com.magiii.televipnext.virtuals.messenger.FileLoader;
import com.magiii.televipnext.virtuals.messenger.MessageObject;
import com.magiii.televipnext.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.tgnet.NativeByteBuffer;
import com.magiii.televipnext.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Voice &amp; Round Video Note AI Transcription hooks:
 * <ul>
 *     <li>Hijacks Telegram's native {@code ->A} voice transcription RPC
 *         ({@code TL_messages_transcribeAudio}, {@code 0x269e9a49}) when enabled in AI Platform,
 *         returning a synthetic {@code TL_messages_transcribedAudio} inline under the voice bubble.</li>
 *     <li>Injects <b>Transcribe / Summarize Voice</b> ({@code 8353905}) into the message context
 *         menu on voice messages &amp; round video notes, opening {@link AiResponseSheet} with
 *         verbatim transcript + 1-tap AI summary and follow-up Q&amp;A.</li>
 * </ul>
 */
public final class AiVoiceSttHooks {

    public static final int OPTION_VOICE_STT = 8353905;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final AtomicInteger SYNTHETIC_REQ_ID = new AtomicInteger(940_000);
    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "tv-ai-stt");
        t.setDaemon(true);
        return t;
    });

    private static volatile boolean initialized = false;
    private static volatile WeakReference<Object> lastMenuMsgObjRef;
    private static volatile long lastMenuDialogId;
    private static volatile int lastMenuAccount;

    private AiVoiceSttHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            hookNativeTranscribeRpc();
            hookMessageMenuForVoice();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    // =========================================================================
    // 1. Native ->A Voice Transcribe RPC Hijack
    // =========================================================================

    private static void hookNativeTranscribeRpc() {
        Class<?> cmCls = ClassLoad.getClass(ClassNames.CONNECTIONS_MANAGER, Utils.classLoader, false);
        if (cmCls == null) return;
        String sendName = Obfuscate.getMethodName("ConnectionsManager", "sendRequestInternal");
        if (sendName == null || sendName.isEmpty()) sendName = "sendRequestInternal";

        for (Method m : cmCls.getDeclaredMethods()) {
            if (!m.getName().equals(sendName)) continue;
            if (m.getParameterTypes().length < 2) continue;
            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    AiConfig.State st = AiConfig.getState();
                    if (!st.hijackNativeTranscribe || !st.hasAnyReadyModel()) return;
                    if (param.args == null || param.args.length < 2) return;
                    Object req = param.args[0];
                    Object delegate = param.args[1];
                    if (req == null || delegate == null) return;

                    if (!ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_TRANSCRIBE_AUDIO,
                            "TL_messages_transcribeAudio")) {
                        return;
                    }
                    boolean isVoid = (param.method instanceof Method)
                            && ((Method) param.method).getReturnType() == void.class;
                    param.setResult(isVoid ? null : SYNTHETIC_REQ_ID.incrementAndGet());
                    handleNativeTranscribeRequest(req, delegate);
                }
            });
        }
    }

    private static void handleNativeTranscribeRequest(Object req, Object delegate) {
        final Object peer = readMappedObject(req, "TL_messages_transcribeAudio", "peer");
        final int msgId = readMappedInt(req, "TL_messages_transcribeAudio", "msg_id");
        final int account = UserConfig.getSelectedAccount();
        final long dialogId = NativeTelegramAiHooks.extractInputPeerDialogId(peer);

        EXECUTOR.execute(() -> {
            try {
                if (AiPrivacyGuard.isDialogBlocked(account, dialogId)) {
                    NativeTelegramAiHooks.invokeDelegate(delegate, null,
                            NativeTelegramAiHooks.buildTlError(403, "TELEVIP_AI_PRIVACY_BLOCKED"));
                    return;
                }
                Object rawTlMsg = loadTlMessageFromStorage(account, dialogId, msgId);
                File mediaFile = resolveMediaFile(account, rawTlMsg);
                if (mediaFile == null || !mediaFile.isFile() || mediaFile.length() <= 0L) {
                    NativeTelegramAiHooks.invokeDelegate(delegate, null,
                            NativeTelegramAiHooks.buildTlError(404, "AUDIO_NOT_DOWNLOADED_PLAY_FIRST"));
                    return;
                }

                Activity act = Utils.getCurrentActivity();
                File cacheDir = act != null ? act.getCacheDir() : mediaFile.getParentFile();
                AiSttEngine.SttResult res = AiSttEngine.transcribeFile(mediaFile, cacheDir, true);

                Object resp = createTranscribedAudioResponse(res.transcript);
                if (resp != null) {
                    NativeTelegramAiHooks.invokeDelegate(delegate, resp, null);
                } else {
                    Logger.w("AiVoiceSttHooks: failed to construct TL_messages_transcribedAudio");
                    NativeTelegramAiHooks.invokeDelegate(delegate, null,
                            NativeTelegramAiHooks.buildTlError(500, "TELEVIP_STT_TL_BUILD_FAILED"));
                }
            } catch (Throwable t) {
                Logger.e(t);
                NativeTelegramAiHooks.invokeDelegate(delegate, null,
                        NativeTelegramAiHooks.buildTlError(500, NativeTelegramAiHooks.formatNativeAiError(t)));
            }
        });
    }

    private static Object createTranscribedAudioResponse(String text) {
        Class<?> cls = ClassLoad.getClass(ClassNames.TL_MESSAGES_TRANSCRIBED_AUDIO, Utils.classLoader, false);
        if (cls == null) return null;
        Object inst = NativeTelegramAiHooks.allocateInstanceSafe(cls);
        if (inst == null) return null;
        writeMappedInt(inst, "TL_messages_transcribedAudio", "flags", 0);
        writeMappedBoolean(inst, "TL_messages_transcribedAudio", "pending", false);
        writeMappedLong(inst, "TL_messages_transcribedAudio", "transcription_id", System.currentTimeMillis());
        writeMappedField(inst, "TL_messages_transcribedAudio", "text", text != null ? text : "");
        return inst;
    }

    // =========================================================================
    // 2. Message Context Menu: Transcribe / Summarize Voice & Video Note
    // =========================================================================

    private static void hookMessageMenuForVoice() {
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;

        String fillMenuMethod = Obfuscate.getMethodName("ChatActivity", "fillMessageMenu");
        XposedCompat.hookAllMethods(chatCls, fillMenuMethod, new BaseMethodHook() {
            @Override
            @SuppressWarnings("unchecked")
            protected void afterMethod(MethodHookParam param) {
                if (!AiConfig.isConfigured()) return;
                try {
                    Object rawMsgObj = extractSelectedMessageObject(param);
                    if (rawMsgObj == null) return;

                    MessageObject msgObj = new MessageObject(rawMsgObj);
                    if (!isVoiceOrRoundVideo(msgObj)) return;

                    ChatActivity chat = new ChatActivity(param.thisObject);
                    int account = chat.getCurrentAccount();
                    long dialogId = chat.getDialogId();
                    if (dialogId == 0L) dialogId = msgObj.getDialogId();
                    if (AiPrivacyGuard.isDialogBlocked(account, dialogId)) return;

                    List<ArrayList<?>> allLists = new ArrayList<>();
                    if (param.args != null) {
                        for (Object arg : param.args) {
                            if (arg instanceof ArrayList) allLists.add((ArrayList<?>) arg);
                        }
                    }
                    if (allLists.size() < 2) return;

                    ArrayList<CharSequence> items = null;
                    ArrayList<Integer> icons = null;
                    ArrayList<Integer> options = null;
                    List<ArrayList<Integer>> intLists = new ArrayList<>();

                    for (ArrayList<?> list : allLists) {
                        Object first = firstNonNull(list);
                        if (first instanceof CharSequence) {
                            if (items == null) items = (ArrayList<CharSequence>) list;
                        } else if (first instanceof Integer) {
                            intLists.add((ArrayList<Integer>) list);
                        }
                    }
                    if (items == null) return;

                    for (ArrayList<Integer> intList : intLists) {
                        if (hasResourceId(intList)) icons = intList;
                        else if (options == null) options = intList;
                    }
                    if (options == null) {
                        for (ArrayList<Integer> intList : intLists) {
                            if (intList != icons) { options = intList; break; }
                        }
                    }
                    if (options == null || options.contains(OPTION_VOICE_STT)) return;

                    lastMenuMsgObjRef = new WeakReference<>(rawMsgObj);
                    lastMenuDialogId = dialogId;
                    lastMenuAccount = account;

                    items.add(Translator.get(Keys.AiVoiceTranscribeMenu));
                    options.add(OPTION_VOICE_STT);
                    if (icons != null) {
                        int iconRes = SettingsIconResolver.resolveDrawableId("msg_voice_unmuted", "msg_transcribe", "msg_info");
                        if (iconRes == 0) iconRes = fallbackIconFromList(icons);
                        icons.add(iconRes);
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });

        String processOptionMethod = Obfuscate.getMethodName("ChatActivity", "processSelectedOption");
        XposedCompat.hookAllMethods(chatCls, processOptionMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                try {
                    if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Integer)) {
                        return;
                    }
                    if ((Integer) param.args[0] != OPTION_VOICE_STT) return;
                    param.setResult(null);

                    Object chatFrag = param.thisObject;
                    ChatActivity chat = new ChatActivity(chatFrag);
                    int account = chat.getCurrentAccount();
                    long dialogId = chat.getDialogId();
                    Object rawMsgObj = null;
                    try {
                        MessageObject sel = chat.getSelectedObject();
                        if (sel != null) rawMsgObj = sel.getMessageObject();
                    } catch (Throwable ignored) {}
                    if (rawMsgObj == null && lastMenuMsgObjRef != null) {
                        rawMsgObj = lastMenuMsgObjRef.get();
                    }
                    if (dialogId == 0L) dialogId = lastMenuDialogId;
                    if (account == 0 && lastMenuAccount != 0) account = lastMenuAccount;
                    if (rawMsgObj == null) return;

                    runVoiceTranscriptionFlow(chatFrag, rawMsgObj, account, dialogId);
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static void runVoiceTranscriptionFlow(
            Object chatFrag, Object rawMsgObj, int account, long dialogId) {
        Activity act = Utils.getCurrentActivity();
        if (act == null || act.isFinishing()) return;

        Toast.makeText(act, Translator.get(Keys.AiVoiceTranscribingToast), Toast.LENGTH_SHORT).show();
        EXECUTOR.execute(() -> {
            try {
                MessageObject msgObj = new MessageObject(rawMsgObj);
                TLRPC.Message owner = msgObj.getMessageOwner();
                Object rawTlMsg = owner != null ? owner.get_Message() : null;

                File mediaFile = resolveMediaFile(account, rawTlMsg);
                if (mediaFile == null || !mediaFile.isFile() || mediaFile.length() <= 0L) {
                    MAIN.post(() -> Toast.makeText(
                            act, Translator.get(Keys.AiVoiceNotDownloaded), Toast.LENGTH_SHORT).show());
                    return;
                }

                AiSttEngine.SttResult res = AiSttEngine.transcribeFile(mediaFile, act.getCacheDir(), true);

                if (TextUtils.isEmpty(res.transcript)) {
                    MAIN.post(() -> Toast.makeText(
                            act, Translator.get(Keys.AiVoiceEmptyResult), Toast.LENGTH_SHORT).show());
                    return;
                }

                String lang = Locale.getDefault().getDisplayLanguage(Locale.ENGLISH);
                AiResponseSheet.ActionOption optSummary = new AiResponseSheet.ActionOption(
                        "voice_summarize",
                        Translator.get(Keys.AiVoiceSummarizeAction),
                        "Summarize this voice message transcript clearly in " + lang
                                + " using crisp bullet points and key action items.",
                        AiTaskSlot.DEEP_SUMMARY);
                AiResponseSheet.ActionOption optTranslate = new AiResponseSheet.ActionOption(
                        "voice_translate",
                        Translator.get(Keys.AiVoiceTranslateAction),
                        "Translate this voice transcript naturally into " + lang
                                + ". Output ONLY the translation.",
                        AiTaskSlot.FAST_TRANSLATE);

                String wrappedTranscript = AiActionRegistry.wrapUntrustedData(res.transcript);
                MAIN.post(() -> {
                    AiResponseSheet.LaunchSpec spec = AiResponseSheet.LaunchSpec.builder()
                            .title(Translator.get(Keys.AiVoiceTranscriptTitle))
                            .subtitle(res.model + " · " + String.format(Locale.US, "%.1fs", res.latencyMs / 1000.0))
                            .taskSlot(AiTaskSlot.DEFAULT_CHAT)
                            .systemPrompt("You are assisting the user with a transcribed Telegram voice/video note. "
                                    + "Answer follow-up questions accurately based on the transcript.")
                            .addMessage(AiMessage.user("Voice transcript:\n" + res.transcript))
                            .addMessage(AiMessage.assistant(res.transcript))
                            .autoRun(false)
                            .dialogId(dialogId)
                            .switchableActions(
                                    Arrays.asList(optSummary, optTranslate),
                                    null,
                                    opt -> "Voice message transcript:\n" + wrappedTranscript)
                            .onInsertToComposer(text -> AiMessageMenuHooks.insertIntoComposer(chatFrag, dialogId, text))
                            .build();
                    AiResponseSheet.show(act, spec);
                });
            } catch (Throwable t) {
                Logger.e(t);
                String err = t.getMessage() != null ? t.getMessage() : "Error";
                MAIN.post(() -> Toast.makeText(act,
                        String.format(Locale.US, Translator.get(Keys.AiErrorPrefix), err),
                        Toast.LENGTH_LONG).show());
            }
        });
    }

    // =========================================================================
    // Media & SQLite Helpers
    // =========================================================================

    public static boolean isVoiceOrRoundVideo(MessageObject msgObj) {
        if (msgObj == null || msgObj.getMessageObject() == null) return false;
        try {
            if (msgObj.isVoice()) return true;
        } catch (Throwable ignored) {}

        // Also detect round video notes via MessageObject#isRoundVideo or TLRPC$TL_documentAttributeVideo#round_message
        Object raw = msgObj.getMessageObject();
        try {
            Method m = ReflectHelper.findMethodExactIfExists(raw.getClass(), "isRoundVideo");
            if (m != null) {
                m.setAccessible(true);
                Object r = m.invoke(raw);
                if (Boolean.TRUE.equals(r)) return true;
            }
        } catch (Throwable ignored) {}

        try {
            TLRPC.Message owner = msgObj.getMessageOwner();
            Object tlMsg = owner != null ? owner.get_Message() : null;
            Object media = tlMsg != null ? readMappedObject(tlMsg, "TLRPC$Message", "media") : null;
            Object doc = media != null ? readMappedObject(media, "TLRPC$MessageMedia", "document") : null;
            Object attrs = doc != null ? readMappedObject(doc, "TLRPC$Document", "attributes") : null;
            if (attrs instanceof List) {
                Class<?> videoAttrCls = ClassLoad.getClass(
                        ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO, Utils.classLoader, false);
                Class<?> audioAttrCls = ClassLoad.getClass(
                        ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO, Utils.classLoader, false);
                for (Object a : (List<?>) attrs) {
                    if (a == null) continue;
                    if (videoAttrCls != null && videoAttrCls.isInstance(a)) {
                        if (readBooleanAny(a, "round_message")) return true;
                    }
                    if (audioAttrCls != null && audioAttrCls.isInstance(a)) {
                        if (readBooleanAny(a, "voice")) return true;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static File resolveMediaFile(int account, Object rawTlMsg) {
        if (rawTlMsg == null) return null;
        try {
            String ap = readMappedString(rawTlMsg, "TLRPC$Message", "attachPath");
            if (ap != null && !ap.isEmpty()) {
                File f = new File(ap);
                if (f.isFile() && f.length() > 0L) return f;
            }
        } catch (Throwable ignored) {}
        try {
            FileLoader fl = FileLoader.getInstance(account);
            if (fl != null) {
                File f = fl.getPathToMessage(rawTlMsg);
                if (f != null && f.isFile() && f.length() > 0L) return f;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static Object loadTlMessageFromStorage(int account, long dialogId, int msgId) {
        if (dialogId == 0L || msgId <= 0) return null;
        final Object[] holder = {null};
        try {
            MessagesStorage ms = MessagesStorage.getInstance(account);
            if (ms == null || ms.getMessagesStorageObject() == null) return null;
            DispatchQueue sq = ms.getStorageQueue();
            if (sq == null) return null;
            CountDownLatch latch = new CountDownLatch(1);
            sq.postRunnable(() -> {
                try {
                    SQLiteDatabase db = ms.getDatabase();
                    if (db == null) return;
                    for (String table : new String[]{"messages_v2", "messages_topics"}) {
                        if (holder[0] != null) break;
                        SQLiteCursor c = null;
                        try {
                            c = db.queryFinalized(
                                    "SELECT data FROM " + table + " WHERE uid = " + dialogId
                                            + " AND mid = " + msgId + " LIMIT 1;",
                                    new Object[]{});
                            if (c != null && c.next()) {
                                NativeByteBuffer data = c.byteBufferValue(0);
                                if (data != null && data.nativeByteBuffer != null) {
                                    try {
                                        data.position(0);
                                        int ctor = data.readInt32(false);
                                        TLRPC.Message msg = TLRPC.Message.TLdeserialize(data, ctor, false);
                                        if (msg != null) holder[0] = msg.get_Message();
                                    } finally {
                                        try { data.reuse(); } catch (Throwable ignored) {}
                                    }
                                }
                            }
                        } catch (Throwable ignored) {
                        } finally {
                            if (c != null) try { c.dispose(); } catch (Throwable ignored) {}
                        }
                    }
                } finally {
                    latch.countDown();
                }
            });
            latch.await(3_000L, TimeUnit.MILLISECONDS);
        } catch (Throwable ignored) {}
        return holder[0];
    }

    private static Object extractSelectedMessageObject(BaseMethodHook.MethodHookParam param) {
        if (param.args != null) {
            Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
            for (Object arg : param.args) {
                if (arg != null && msgObjCls != null && msgObjCls.isInstance(arg)) return arg;
            }
        }
        try {
            ChatActivity chat = new ChatActivity(param.thisObject);
            MessageObject sel = chat.getSelectedObject();
            if (sel != null) return sel.getMessageObject();
        } catch (Throwable ignored) {}
        return null;
    }

    private static boolean readBooleanAny(Object obj, String fieldName) {
        try {
            Field f = ReflectHelper.findFieldIfExists(obj.getClass(), fieldName);
            if (f != null && f.getType() == boolean.class) {
                f.setAccessible(true);
                return f.getBoolean(obj);
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static Object readMappedObject(Object obj, String classKey, String fieldKey) {
        if (obj == null) return null;
        String mapped = Obfuscate.getFieldName(classKey, fieldKey);
        for (String name : new String[]{mapped, fieldKey}) {
            if (name == null || name.isEmpty()) continue;
            try {
                Field f = ReflectHelper.findFieldIfExists(obj.getClass(), name);
                if (f != null) {
                    f.setAccessible(true);
                    Object v = f.get(obj);
                    if (v != null) return v;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static String readMappedString(Object obj, String classKey, String fieldKey) {
        Object v = readMappedObject(obj, classKey, fieldKey);
        return v instanceof String ? (String) v : null;
    }

    private static int readMappedInt(Object obj, String classKey, String fieldKey) {
        if (obj == null) return 0;
        String mapped = Obfuscate.getFieldName(classKey, fieldKey);
        for (String name : new String[]{mapped, fieldKey}) {
            if (name == null || name.isEmpty()) continue;
            try {
                Field f = ReflectHelper.findFieldIfExists(obj.getClass(), name);
                if (f != null) {
                    f.setAccessible(true);
                    return f.getInt(obj);
                }
            } catch (Throwable ignored) {}
        }
        return 0;
    }

    private static void writeMappedField(Object obj, String classKey, String fieldKey, Object val) {
        if (obj == null) return;
        String mapped = Obfuscate.getFieldName(classKey, fieldKey);
        for (String name : new String[]{mapped, fieldKey}) {
            if (name == null || name.isEmpty()) continue;
            try {
                Field f = ReflectHelper.findFieldIfExists(obj.getClass(), name);
                if (f != null) { f.setAccessible(true); f.set(obj, val); return; }
            } catch (Throwable ignored) {}
        }
    }

    private static void writeMappedInt(Object obj, String classKey, String fieldKey, int val) {
        if (obj == null) return;
        String mapped = Obfuscate.getFieldName(classKey, fieldKey);
        for (String name : new String[]{mapped, fieldKey}) {
            if (name == null || name.isEmpty()) continue;
            try {
                Field f = ReflectHelper.findFieldIfExists(obj.getClass(), name);
                if (f != null) { f.setAccessible(true); f.setInt(obj, val); return; }
            } catch (Throwable ignored) {}
        }
    }

    private static void writeMappedBoolean(Object obj, String classKey, String fieldKey, boolean val) {
        if (obj == null) return;
        String mapped = Obfuscate.getFieldName(classKey, fieldKey);
        for (String name : new String[]{mapped, fieldKey}) {
            if (name == null || name.isEmpty()) continue;
            try {
                Field f = ReflectHelper.findFieldIfExists(obj.getClass(), name);
                if (f != null) { f.setAccessible(true); f.setBoolean(obj, val); return; }
            } catch (Throwable ignored) {}
        }
    }

    private static void writeMappedLong(Object obj, String classKey, String fieldKey, long val) {
        if (obj == null) return;
        String mapped = Obfuscate.getFieldName(classKey, fieldKey);
        for (String name : new String[]{mapped, fieldKey}) {
            if (name == null || name.isEmpty()) continue;
            try {
                Field f = ReflectHelper.findFieldIfExists(obj.getClass(), name);
                if (f != null) { f.setAccessible(true); f.setLong(obj, val); return; }
            } catch (Throwable ignored) {}
        }
    }

    private static Object firstNonNull(ArrayList<?> list) {
        if (list == null) return null;
        for (Object item : list) if (item != null) return item;
        return null;
    }

    private static boolean hasResourceId(ArrayList<Integer> list) {
        if (list == null) return false;
        for (Integer v : list) if (v != null && (v & 0x7f000000) == 0x7f000000) return true;
        return false;
    }

    private static int fallbackIconFromList(ArrayList<Integer> icons) {
        if (icons != null) {
            for (Integer v : icons) if (v != null && v != 0) return v;
        }
        return 0;
    }
}
