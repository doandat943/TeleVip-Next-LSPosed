package com.magiii.televipnext.telegram.virtuals.messenger;

import android.content.SharedPreferences;
import android.util.SparseArray;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.androidx.LongSparseArray;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

public class MessagesController {
    final Object messagesController;

    public MessagesController(Object instance)
    {
        this.messagesController = instance;
    }

    public void processNewDifferenceParams(int seq, int pts, int date, int pts_count) {
        if (messagesController == null) return;
        Class<?> cls = messagesController.getClass();
        String mName = Obfuscate.getMethodName("MessagesController", "processNewDifferenceParams");
        if (invokeDifferenceMethod(cls, mName, seq, pts, date, pts_count)) {
            return;
        }
        if (!"processNewDifferenceParams".equals(mName)) {
            invokeDifferenceMethod(cls, "processNewDifferenceParams", seq, pts, date, pts_count);
        }
    }

    private boolean invokeDifferenceMethod(Class<?> cls, String name, int seq, int pts, int date, int pts_count) {
        if (name == null) return false;
        if (ReflectHelper.findMethodExactIfExists(cls, name, int.class, int.class, int.class, int.class) != null) {
            ReflectHelper.callMethod(messagesController, name, seq, pts, date, pts_count);
            return true;
        }
        if (ReflectHelper.findMethodExactIfExists(cls, name, int.class, int.class, int.class) != null) {
            ReflectHelper.callMethod(messagesController, name, pts, date, pts_count);
            return true;
        }
        return false;
    }

    public void removePromoDialog() {
        if (messagesController == null) return;
        Method m = MappedReflect.resolveMethod(messagesController.getClass(), "MessagesController", "removePromoDialog");
        if (m != null && !Modifier.isStatic(m.getModifiers())) {
            try {
                m.setAccessible(true);
                m.invoke(messagesController);
            } catch (Throwable ignored) {}
        }
    }

    public static Object getInputChannel(TLRPC.InputPeer peer) {
        if (peer == null || peer.getInputPeer() == null) return null;
        Object rawPeer = peer.getInputPeer();
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER);
        if (mcCls == null) return null;
        String mPeer = Obfuscate.getMethodName("MessagesController", "getInputChannelFromPeer");
        String mCompat = Obfuscate.getMethodName("MessagesController", "getInputChannel");
        for (String name : new String[]{mPeer, mCompat, "getInputChannel"}) {
            if (name == null || name.isEmpty()) continue;
            for (Method m : mcCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) && name.equals(m.getName())
                        && m.getParameterCount() == 1 && m.getParameterTypes()[0].isInstance(rawPeer)) {
                    try {
                        m.setAccessible(true);
                        return m.invoke(null, rawPeer);
                    } catch (Throwable ignored) {
                        return null;
                    }
                }
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    public SparseArray<Object> getDialogMessagesByIds() {
        Object val = MappedReflect.getObject(messagesController, "MessagesController", "dialogMessagesByIds");
        return val instanceof SparseArray ? (SparseArray<Object>) val : null;
    }

    public LongSparseArray getDialogMessage() {
        Object val = MappedReflect.getObject(messagesController, "MessagesController", "dialogMessage");
        return val != null ? new LongSparseArray(val) : null;
    }

    public static SharedPreferences getGlobalMainSettings() {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER);
        if (mcCls == null) return null;
        Method m = MappedReflect.resolveMethod(mcCls, "MessagesController", "getGlobalMainSettings");
        if (m != null && Modifier.isStatic(m.getModifiers())) {
            try {
                m.setAccessible(true);
                Object res = m.invoke(null);
                return res instanceof SharedPreferences ? (SharedPreferences) res : null;
            } catch (Throwable ignored) {}
        }
        return null;
    }

    /**
     * Looks up a cached TLRPC.Chat by positive chat/channel ID, supporting both Long and primitive long overloads.
     */
    public Object getChat(long chatId) {
        return lookupById("getChat", chatId);
    }

    /**
     * Looks up a cached TLRPC.User by user ID, supporting both Long and primitive long overloads.
     */
    public Object getUser(long userId) {
        return lookupById("getUser", userId);
    }

    /**
     * Looks up a cached TLRPC.UserFull by user ID (0ms RAM lookup, returns {@code null} if not loaded).
     */
    public Object getUserFull(long userId) {
        return lookupById("getUserFull", userId);
    }

    /**
     * Looks up cached TLRPC.PeerSettings by dialog ID (0ms RAM lookup, returns {@code null} if not loaded).
     */
    public Object getPeerSettings(long dialogId) {
        return lookupById("getPeerSettings", dialogId);
    }

    /**
     * Looks up a cached TLRPC.ChatFull by positive chat/channel ID (0ms RAM lookup, returns {@code null} if not loaded).
     */
    public Object getChatFull(long chatId) {
        return lookupById("getChatFull", chatId);
    }

    public Object getInputPeer(long dialogId) {
        if (messagesController == null || dialogId == 0L) return null;
        Class<?> cls = messagesController.getClass();
        String mapped = Obfuscate.getMethodName("MessagesController", "getInputPeer");
        if (mapped != null && !mapped.isEmpty()
                && ReflectHelper.findMethodExactIfExists(cls, mapped, long.class) != null) {
            return ReflectHelper.callMethod(messagesController, mapped, dialogId);
        }
        if (!"getInputPeer".equals(mapped)
                && ReflectHelper.findMethodExactIfExists(cls, "getInputPeer", long.class) != null) {
            return ReflectHelper.callMethod(messagesController, "getInputPeer", dialogId);
        }
        return null;
    }

    /** Dispatches a {@code TLRPC$Updates} response into {@code MessagesController#processUpdates(Updates, boolean)}. */
    public boolean processUpdates(Object updates, boolean fromCache) {
        if (messagesController == null || updates == null) return false;
        try {
            Class<?> updatesCls = ClassLoad.getClass(ClassNames.TLRPC_UPDATES);
            if (updatesCls == null || !updatesCls.isInstance(updates)) return false;
            Class<?> mcCls = messagesController.getClass();
            Method target = ReflectHelper.findMethodExactIfExists(mcCls, "processUpdates", updatesCls, boolean.class);
            if (target == null) {
                Method unique = null;
                for (Method m : mcCls.getDeclaredMethods()) {
                    if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class) {
                        Class<?>[] pt = m.getParameterTypes();
                        if (pt.length == 2 && pt[0] == updatesCls && pt[1] == boolean.class) {
                            if (unique != null) return false;
                            unique = m;
                        }
                    }
                }
                target = unique;
            }
            if (target == null) return false;
            target.setAccessible(true);
            target.invoke(messagesController, updates, fromCache);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public Object getEncryptedChat(int chatId) {
        if (messagesController == null || chatId == 0) return null;
        Class<?> cls = messagesController.getClass();
        String mapped = Obfuscate.getMethodName("MessagesController", "getEncryptedChat");
        if (mapped != null && !mapped.isEmpty()) {
            if (ReflectHelper.findMethodExactIfExists(cls, mapped, Integer.class) != null) {
                return ReflectHelper.callMethod(messagesController, mapped, Integer.valueOf(chatId));
            }
            if (ReflectHelper.findMethodExactIfExists(cls, mapped, int.class) != null) {
                return ReflectHelper.callMethod(messagesController, mapped, chatId);
            }
        }
        if (!"getEncryptedChat".equals(mapped)) {
            if (ReflectHelper.findMethodExactIfExists(cls, "getEncryptedChat", Integer.class) != null) {
                return ReflectHelper.callMethod(messagesController, "getEncryptedChat", Integer.valueOf(chatId));
            }
            if (ReflectHelper.findMethodExactIfExists(cls, "getEncryptedChat", int.class) != null) {
                return ReflectHelper.callMethod(messagesController, "getEncryptedChat", chatId);
            }
        }
        return null;
    }

    private Object lookupById(String methodKey, long id) {
        if (messagesController == null) return null;
        Class<?> cls = messagesController.getClass();
        String mapped = Obfuscate.getMethodName("MessagesController", methodKey);
        if (mapped != null && !methodKey.equals(mapped)) {
            if (ReflectHelper.findMethodExactIfExists(cls, mapped, Long.class) != null) {
                return ReflectHelper.callMethod(messagesController, mapped, Long.valueOf(id));
            }
            if (ReflectHelper.findMethodExactIfExists(cls, mapped, long.class) != null) {
                return ReflectHelper.callMethod(messagesController, mapped, id);
            }
        }
        if (ReflectHelper.findMethodExactIfExists(cls, methodKey, Long.class) != null) {
            return ReflectHelper.callMethod(messagesController, methodKey, Long.valueOf(id));
        }
        if (ReflectHelper.findMethodExactIfExists(cls, methodKey, long.class) != null) {
            return ReflectHelper.callMethod(messagesController, methodKey, id);
        }
        return null;
    }

    public MessagesStorage getMessagesStorage() {
        if (messagesController != null) {
            try {
                Class<?> cls = messagesController.getClass();
                String mName = Obfuscate.getMethodName("MessagesController", "getMessagesStorage");
                if (mName != null && !mName.isEmpty()) {
                    java.lang.reflect.Method m = ReflectHelper.findMethodInHierarchy(cls, mName, false);
                    if (m != null) {
                        Object ms = m.invoke(messagesController);
                        if (ms != null) return new MessagesStorage(ms);
                    }
                }
                if (!"getMessagesStorage".equals(mName)) {
                    java.lang.reflect.Method m = ReflectHelper.findMethodInHierarchy(cls, "getMessagesStorage", false);
                    if (m != null) {
                        Object ms = m.invoke(messagesController);
                        if (ms != null) return new MessagesStorage(ms);
                    }
                }
            } catch (Throwable ignored) {}
        }
        return MessagesStorage.getMessagesStorage();
    }

    public static MessagesController getInstance(int num) {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER);
        if (mcCls == null) return new MessagesController(null);
        Method m = MappedReflect.resolveMethod(mcCls, "MessagesController", "getInstance", int.class);
        if (m != null && Modifier.isStatic(m.getModifiers())) {
            try {
                m.setAccessible(true);
                return new MessagesController(m.invoke(null, num));
            } catch (Throwable ignored) {}
        }
        return new MessagesController(null);
    }

    public static MessagesController getMessagesController() {
        return getInstance(UserConfig.getSelectedAccount());
    }

    public boolean markSecretMessageAsRead(long dialogId, long randomId) {
        if (messagesController == null || dialogId == 0L || randomId == 0L) return false;
        Class<?> cls = messagesController.getClass();
        String mapped = Obfuscate.getMethodName("MessagesController", "markMessageAsRead");
        if (invokeSecretMarkRead(cls, mapped, dialogId, randomId)) return true;
        if (!"markMessageAsRead".equals(mapped)) {
            return invokeSecretMarkRead(cls, "markMessageAsRead", dialogId, randomId);
        }
        return false;
    }

    private boolean invokeSecretMarkRead(Class<?> cls, String name, long dialogId, long randomId) {
        if (name == null || name.isEmpty()) return false;
        if (ReflectHelper.findMethodExactIfExists(cls, name, long.class, long.class, int.class) != null) {
            ReflectHelper.callMethod(messagesController, name, dialogId, randomId, Integer.MIN_VALUE);
            return true;
        }
        if (ReflectHelper.findMethodExactIfExists(cls, name, long.class, int.class, long.class) != null) {
            ReflectHelper.callMethod(messagesController, name, dialogId, Integer.MIN_VALUE, randomId);
            return true;
        }
        if (ReflectHelper.findMethodExactIfExists(cls, name, int.class, long.class, long.class) != null) {
            ReflectHelper.callMethod(messagesController, name, Integer.MIN_VALUE, dialogId, randomId);
            return true;
        }
        return false;
    }

    public Object getMessagesControllerObject() {
        return messagesController;
    }

}
