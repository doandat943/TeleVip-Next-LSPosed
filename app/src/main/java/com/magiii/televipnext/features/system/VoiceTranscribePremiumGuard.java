package com.magiii.televipnext.features.system;

import android.util.SparseArray;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.ghost.GhostPeerResolver;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class VoiceTranscribePremiumGuard {

    private static final int MAX_TRACKED_MESSAGES = 32;
    private static final String EXTRA_REAL_PREMIUM_ENTERED = "televip.stt.realPremiumEntered";

    private static final ThreadLocal<Object> CURRENT_TRANSCRIBE_MSG_OBJ = new ThreadLocal<>();

    private static final Map<String, WeakReference<Object>> RECENT_TRANSCRIBE_MESSAGES =
            new LinkedHashMap<String, WeakReference<Object>>(MAX_TRACKED_MESSAGES + 1, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, WeakReference<Object>> eldest) {
                    return size() > MAX_TRACKED_MESSAGES;
                }
            };

    private static volatile boolean initialized = false;
    private static volatile Method cachedTranscribePressedMethod = null;
    private static volatile Field cachedPremiumField = null;
    private static volatile boolean premiumFieldResolved = false;

    private VoiceTranscribePremiumGuard() {}

    public static synchronized void init() {
        if (initialized) return;
        initialized = true;
        try {
            hookTranscribeButton();
            hookDictationAsrLocalToggle();
        } catch (Throwable t) {
            initialized = false;
            Logger.e(t);
        }
    }

    static String buildRequestKey(int account, long dialogId, int msgId) {
        return account + ":" + dialogId + ":" + msgId;
    }

    private static void hookTranscribeButton() {
        Class<?> tbCls = ClassLoad.getClass(ClassNames.TRANSCRIBE_BUTTON, Utils.classLoader, false);
        if (tbCls == null) return;

        Class<?> moCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        Set<Method> hooked = new HashSet<>();

        for (Constructor<?> ctor : tbCls.getDeclaredConstructors()) {
            HMethod.hookConstructor(ctor, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!TelePremium.isFullMode()) return;
                    TelePremium.enterRealPremiumScope();
                    param.setObjectExtra(EXTRA_REAL_PREMIUM_ENTERED, Boolean.TRUE);
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_REAL_PREMIUM_ENTERED))) {
                        TelePremium.exitRealPremiumScope();
                    }
                }
            });
        }

        String onTapName = Obfuscate.getMethodName("TranscribeButton", "onTap");
        if (onTapName != null && !onTapName.isEmpty()) {
            for (Method m : tbCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
                if (!onTapName.equals(m.getName())) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (!(pt.length == 0 || (pt.length == 1 && pt[0] == boolean.class))) continue;
                if (!hooked.add(m)) continue;
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!TelePremium.isFullMode()) return;
                        int acc = resolveAccountFromTranscribeButton(param.thisObject);
                        setTranscribeButtonPremiumField(
                                param.thisObject, TelePremium.isRealServerPremium(acc));
                        TelePremium.enterRealPremiumScope();
                        param.setObjectExtra(EXTRA_REAL_PREMIUM_ENTERED, Boolean.TRUE);
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_REAL_PREMIUM_ENTERED))) {
                            TelePremium.exitRealPremiumScope();
                        }
                    }
                });
            }
        }

        String showLockName = Obfuscate.getMethodName("TranscribeButton", "showTranscribeLock");
        if (showLockName != null && !showLockName.isEmpty()) {
            for (Method m : tbCls.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != boolean.class) continue;
                if (!showLockName.equals(m.getName()) || m.getParameterCount() != 1) continue;
                if (moCls != null && !m.getParameterTypes()[0].isAssignableFrom(moCls)) continue;
                if (!hooked.add(m)) continue;
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!TelePremium.isFullMode()) return;
                        TelePremium.enterRealPremiumScope();
                        param.setObjectExtra(EXTRA_REAL_PREMIUM_ENTERED, Boolean.TRUE);
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_REAL_PREMIUM_ENTERED))) {
                            TelePremium.exitRealPremiumScope();
                        }
                    }
                });
            }
        }

        String staleName = Obfuscate.getMethodName("TranscribeButton", "isLocalStale");
        if (staleName != null && !staleName.isEmpty()) {
            for (Method m : tbCls.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != boolean.class) continue;
                if (!staleName.equals(m.getName()) || m.getParameterCount() != 1) continue;
                if (moCls != null && !m.getParameterTypes()[0].isAssignableFrom(moCls)) continue;
                if (!hooked.add(m)) continue;
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!TelePremium.isFullMode()) return;
                        TelePremium.enterRealPremiumScope();
                        param.setObjectExtra(EXTRA_REAL_PREMIUM_ENTERED, Boolean.TRUE);
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_REAL_PREMIUM_ENTERED))) {
                            TelePremium.exitRealPremiumScope();
                        }
                    }
                });
            }
        }

        Method tpMethod = resolveTranscribePressedMethod(tbCls, moCls);
        if (tpMethod != null && hooked.add(tpMethod)) {
            HMethod.hookMethod(tpMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!TelePremium.isFullMode()) return;
                    Object rawMsgObj = param.args.length > 0 ? param.args[0] : null;
                    boolean open = param.args.length > 1 && Boolean.TRUE.equals(param.args[1]);
                    if (rawMsgObj != null && open) {
                        CURRENT_TRANSCRIBE_MSG_OBJ.set(rawMsgObj);
                        trackRecentMessageObject(rawMsgObj);
                    }
                    TelePremium.enterRealPremiumScope();
                    param.setObjectExtra(EXTRA_REAL_PREMIUM_ENTERED, Boolean.TRUE);
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_REAL_PREMIUM_ENTERED))) {
                        CURRENT_TRANSCRIBE_MSG_OBJ.remove();
                        TelePremium.exitRealPremiumScope();
                    }
                }
            });
        }
    }

    private static void hookDictationAsrLocalToggle() {
        try {
            Class<?> asrCls = ClassLoad.getClass(ClassNames.DICTATION_ASR, Utils.classLoader, false);
            if (asrCls == null) return;
            String mName = Obfuscate.getMethodName("DictationAsr", "isLocalTranscription");
            if (mName == null || mName.isEmpty()) return;
            Method target = ReflectHelper.findMethodExactIfExists(asrCls, mName, int.class);
            if (target == null || !Modifier.isStatic(target.getModifiers())
                    || target.getReturnType() != boolean.class) {
                return;
            }
            HMethod.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!TelePremium.isFullMode()) return;
                    TelePremium.enterRealPremiumScope();
                    param.setObjectExtra(EXTRA_REAL_PREMIUM_ENTERED, Boolean.TRUE);
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_REAL_PREMIUM_ENTERED))) {
                        TelePremium.exitRealPremiumScope();
                    }
                }
            });
        } catch (Throwable t) {
            Logger.w("VoiceTranscribePremiumGuard.hookDictationAsrLocalToggle failed", t);
        }
    }

    public static void cancelNativeTranscribeForRpc(int account, Object req) {
        if (req == null) return;
        try {
            Object peer = MappedReflect.getObject(req, "TL_messages_transcribeAudio", "peer");
            int msgId = MappedReflect.getInt(req, "TL_messages_transcribeAudio", "msg_id");
            long dialogId = GhostPeerResolver.dialogIdFromInputPeer(peer, account);
            cancelNativeTranscribeUi(resolveVoiceMessageObject(account, dialogId, msgId));
        } catch (Throwable t) {
            Logger.w("VoiceTranscribePremiumGuard.cancelNativeTranscribeForRpc failed", t);
        }
    }

    private static Method resolveTranscribePressedMethod(Class<?> tbCls, Class<?> moCls) {
        Method cached = cachedTranscribePressedMethod;
        if (cached != null) return cached;
        if (tbCls == null) return null;
        String mapped = Obfuscate.getMethodName("TranscribeButton", "transcribePressed");
        Method fallback = null;
        for (Method m : tbCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length < 3 || pt[1] != boolean.class) continue;
            if (moCls != null && !pt[0].isAssignableFrom(moCls)) continue;
            if (mapped != null && mapped.equals(m.getName())) {
                m.setAccessible(true);
                cachedTranscribePressedMethod = m;
                return m;
            }
            if ("transcribePressed".equals(m.getName()) && fallback == null) {
                fallback = m;
            }
        }
        if (fallback != null) {
            fallback.setAccessible(true);
            cachedTranscribePressedMethod = fallback;
        }
        return fallback;
    }

    private static void setTranscribeButtonPremiumField(Object button, boolean value) {
        if (button == null) return;
        Field f = resolvePremiumField(button.getClass());
        if (f == null) return;
        try {
            f.setBoolean(button, value);
        } catch (Throwable ignored) {}
    }

    private static Field resolvePremiumField(Class<?> tbCls) {
        if (premiumFieldResolved) return cachedPremiumField;
        premiumFieldResolved = true;
        if (tbCls == null) return null;
        String mapped = Obfuscate.getFieldName("TranscribeButton", "premium");
        if (mapped == null || mapped.isEmpty()) return null;
        Field f = ReflectHelper.findFieldIfExists(tbCls, mapped);
        if (f != null && !Modifier.isStatic(f.getModifiers()) && f.getType() == boolean.class) {
            f.setAccessible(true);
            cachedPremiumField = f;
        }
        return cachedPremiumField;
    }

    private static int resolveAccountFromTranscribeButton(Object button) {
        try {
            Object parent = MappedReflect.getObjectOptional(button, "TranscribeButton", "parent");
            if (parent != null) {
                Method getMsg = MappedReflect.resolveMethod(
                        parent.getClass(), "ChatMessageCell", "getMessageObject");
                if (getMsg != null) {
                    Object msgObj = getMsg.invoke(parent);
                    if (msgObj != null) {
                        int acc = MappedReflect.getInt(msgObj, "MessageObject", "currentAccount", -1);
                        if (acc >= 0) return acc;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return UserConfig.getSelectedAccount();
    }

    private static String extractKeyFromMessageObject(Object rawMsgObj) {
        if (rawMsgObj == null) return null;
        try {
            MessageObject mo = new MessageObject(rawMsgObj);
            TLRPC.Message owner = mo.getMessageOwner();
            Object rawTlMsg = owner != null ? owner.get_Message() : null;
            if (rawTlMsg == null) return null;
            int msgId = MappedReflect.getInt(rawTlMsg, "TLRPC$Message", "id", 0);
            if (msgId <= 0) return null;
            int acc = MappedReflect.getInt(rawMsgObj, "MessageObject", "currentAccount", -1);
            if (acc < 0) acc = UserConfig.getSelectedAccount();
            long dialogId = MessageObject.resolveDialogId(rawMsgObj, rawTlMsg);
            if (dialogId == 0L) return null;
            return buildRequestKey(acc, dialogId, msgId);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void trackRecentMessageObject(Object rawMsgObj) {
        String key = extractKeyFromMessageObject(rawMsgObj);
        if (key == null) return;
        synchronized (RECENT_TRANSCRIBE_MESSAGES) {
            RECENT_TRANSCRIBE_MESSAGES.put(key, new WeakReference<>(rawMsgObj));
        }
    }

    private static void trackRecentMessageObject(int account, long dialogId, int msgId, Object rawMsgObj) {
        if (rawMsgObj == null || msgId <= 0) return;
        String key = buildRequestKey(account, dialogId, msgId);
        synchronized (RECENT_TRANSCRIBE_MESSAGES) {
            RECENT_TRANSCRIBE_MESSAGES.put(key, new WeakReference<>(rawMsgObj));
        }
    }

    private static Object lookupRecentMessageObject(int account, long dialogId, int msgId) {
        String key = buildRequestKey(account, dialogId, msgId);
        synchronized (RECENT_TRANSCRIBE_MESSAGES) {
            WeakReference<Object> ref = RECENT_TRANSCRIBE_MESSAGES.get(key);
            if (ref != null) {
                Object val = ref.get();
                if (val != null) return val;
            }
            if (dialogId != 0L && msgId > 0) {
                String suffix = ":" + dialogId + ":" + msgId;
                for (Map.Entry<String, WeakReference<Object>> e : RECENT_TRANSCRIBE_MESSAGES.entrySet()) {
                    if (e.getKey() != null && e.getKey().endsWith(suffix)) {
                        Object val = e.getValue() != null ? e.getValue().get() : null;
                        if (val != null) return val;
                    }
                }
            }
            return null;
        }
    }

    private static Object resolveVoiceMessageObject(int account, long dialogId, int msgId) {
        Object rawMsgObj = CURRENT_TRANSCRIBE_MSG_OBJ.get();
        if (rawMsgObj != null) {
            trackRecentMessageObject(account, dialogId, msgId, rawMsgObj);
        } else {
            rawMsgObj = lookupRecentMessageObject(account, dialogId, msgId);
        }
        if (rawMsgObj == null && msgId > 0) {
            rawMsgObj = lookupMessageObjectInMemory(account, dialogId, msgId);
        }
        return rawMsgObj;
    }

    private static Object lookupMessageObjectInMemory(int account, long dialogId, int msgId) {
        try {
            MessagesController mc = MessagesController.getInstance(account);
            SparseArray<Object> byIds = mc != null ? mc.getDialogMessagesByIds() : null;
            Object candidate = byIds != null ? byIds.get(msgId) : null;
            if (candidate == null) return null;
            TLRPC.Message owner = new MessageObject(candidate).getMessageOwner();
            Object rawTl = owner != null ? owner.get_Message() : null;
            long candDialogId = MessageObject.resolveDialogId(candidate, rawTl);
            if (dialogId == 0L || candDialogId == dialogId) {
                return candidate;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void cancelNativeTranscribeUi(Object rawMsgObj) {
        if (rawMsgObj == null) return;
        MainThread.post(() -> {
            Class<?> tbCls = ClassLoad.getClass(ClassNames.TRANSCRIBE_BUTTON, Utils.classLoader, false);
            Class<?> moCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
            Method tpMethod = resolveTranscribePressedMethod(tbCls, moCls);
            if (tpMethod == null) return;

            try {
                Class<?>[] pt = tpMethod.getParameterTypes();
                Object[] invokeArgs = new Object[pt.length];
                invokeArgs[0] = rawMsgObj;
                invokeArgs[1] = Boolean.FALSE;
                for (int i = 2; i < pt.length; i++) {
                    if (pt[i] == boolean.class) {
                        invokeArgs[i] = Boolean.FALSE;
                    } else if (pt[i] == int.class) {
                        invokeArgs[i] = 0;
                    }
                }
                tpMethod.invoke(null, invokeArgs);
            } catch (Throwable t) {
                Logger.w("VoiceTranscribePremiumGuard.cancelNativeTranscribeUi failed", t);
            }
        });
    }
}
