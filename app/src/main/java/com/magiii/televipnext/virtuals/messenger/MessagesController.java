package com.magiii.televipnext.virtuals.messenger;

import android.content.SharedPreferences;
import android.util.SparseArray;

import com.magiii.televipnext.Class.ClassLoad;
import com.magiii.televipnext.Class.ClassNames;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.virtuals.androidx.LongSparseArray;
import com.magiii.televipnext.virtuals.tgnet.TLRPC;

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

    public void processNewDifferenceParams(int pts, int date, int pts_count) {
        processNewDifferenceParams(-1, pts, date, pts_count);
    }

    public void removePromoDialog() {
        if (messagesController == null) return;
        String methodName = Obfuscate.getMethodName("MessagesController", "removePromoDialog");
        if (ReflectHelper.findMethodExactIfExists(messagesController.getClass(), methodName) != null) {
            ReflectHelper.callMethod(messagesController, methodName);
        }
    }

    /** Native helpers can take InputPeer, channel ID, or a cached Chat. */
    public static Object getInputChannel(TLRPC.InputPeer peer) {
        if (peer == null || peer.getInputPeer() == null) return null;
        Class<?> controller = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER);
        Class<?> channelType = ClassLoad.getClass("org.telegram.tgnet.TLRPC$InputChannel");
        String mapped = Obfuscate.getMethodName("MessagesController", "getInputChannel");
        Object direct = invokeCompatibleInputChannel(
                controller, channelType, mapped, peer.getInputPeer());
        if (direct != null) return direct;
        return getInputChannel(peer.getChannel_id());
    }

    public static Object getInputChannel(long channelId) {
        if (channelId <= 0) return null;
        Class<?> controller = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER);
        Class<?> channelType = ClassLoad.getClass("org.telegram.tgnet.TLRPC$InputChannel");
        String mapped = Obfuscate.getMethodName("MessagesController", "getInputChannel");
        Object fromId = invokeCompatibleInputChannel(
                controller, channelType, mapped, Long.valueOf(channelId));
        if (fromId != null) return fromId;
        try {
            Object chat = getMessagesController().getChat(channelId);
            return invokeCompatibleInputChannel(controller, channelType, mapped, chat);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Object invokeCompatibleInputChannel(
            Class<?> controller, Class<?> expectedReturn, String mapped, Object argument) {
        if (controller == null || expectedReturn == null || argument == null) return null;
        String[] candidates = "getInputChannel".equals(mapped)
                ? new String[]{"getInputChannel"}
                : new String[]{mapped, "getInputChannel"};
        for (String name : candidates) {
            if (name == null || name.isEmpty()) continue;
            for (Class<?> type = controller; type != null; type = type.getSuperclass()) {
                for (Method method : type.getDeclaredMethods()) {
                    if (!Modifier.isStatic(method.getModifiers())
                            || !name.equals(method.getName())
                            || method.getParameterTypes().length != 1
                            || !expectedReturn.isAssignableFrom(method.getReturnType())) continue;
                    Class<?> parameter = method.getParameterTypes()[0];
                    if (!parameter.isInstance(argument)
                            && !(parameter == long.class && argument instanceof Long)) continue;
                    try {
                        method.setAccessible(true);
                        return method.invoke(null, argument);
                    } catch (ReflectiveOperationException | SecurityException ignored) {
                        return null;
                    }
                }
            }
        }
        return null;
    }

    public SparseArray<Object> getDialogMessagesByIds() {
        return (SparseArray<Object>) ReflectHelper.getObjectField(messagesController, Obfuscate.getFieldName("MessagesController", "dialogMessagesByIds"));
    }

    public LongSparseArray getDialogMessage() {
        if (messagesController == null) return null;
        Object val = ReflectHelper.getObjectField(messagesController, Obfuscate.getFieldName("MessagesController", "dialogMessage"));
        return val != null ? new LongSparseArray(val) : null;
    }

    public static SharedPreferences getGlobalMainSettings() {
        return (SharedPreferences) ReflectHelper.callStaticMethod(ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER), Obfuscate.getMethodName("MessagesController", "getGlobalMainSettings"));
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

    public static MessagesController getInstance(int num){
        return new MessagesController(ReflectHelper.callStaticMethod(ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER), Obfuscate.getMethodName("MessagesController", "getInstance"), num));
    }

    public static MessagesController getMessagesController() {
        return getInstance(UserConfig.getSelectedAccount());
    }

    public Object getMessagesControllerObject() {
        return messagesController;
    }

}
