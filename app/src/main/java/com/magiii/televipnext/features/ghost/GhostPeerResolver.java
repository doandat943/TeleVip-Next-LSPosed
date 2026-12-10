package com.magiii.televipnext.features.ghost;

import android.util.SparseArray;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.virtuals.messenger.MessageObject;
import com.magiii.televipnext.virtuals.messenger.MessagesController;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.util.List;

/**
 * Single unified TL peer, encrypted-chat, and {@link GhostPolicy.ChatScope} resolver.
 * Replaces duplicated peer/dialogId reflection helpers across Ghost Mode modules.
 */
public final class GhostPeerResolver {

    private static final long ENCRYPTED_DIALOG_FLAG = 0x4000000000000000L;
    private static final long SIGN_BIT = 0x8000000000000000L;

    private GhostPeerResolver() {}

    public static boolean isEncryptedDialog(long dialogId) {
        return (dialogId & ENCRYPTED_DIALOG_FLAG) != 0L && (dialogId & SIGN_BIT) == 0L;
    }

    public static long makeEncryptedDialogId(int chatId) {
        if (chatId == 0) return 0L;
        return ENCRYPTED_DIALOG_FLAG | (chatId & 0xFFFFFFFFL);
    }

    public static int getEncryptedChatId(long dialogId) {
        return (int) (dialogId & 0xFFFFFFFFL);
    }

    public static long dialogIdFromInputPeer(Object rawPeer, int account) {
        if (rawPeer == null) return 0L;
        long channelId = readMappedLong(rawPeer, "TLRPC$InputPeer", "channel_id");
        if (channelId > 0L) return -channelId;
        long chatId = readMappedLong(rawPeer, "TLRPC$InputPeer", "chat_id");
        if (chatId > 0L) return -chatId;
        long userId = readMappedLong(rawPeer, "TLRPC$InputPeer", "user_id");
        if (userId > 0L) return userId;
        if (rawPeer.getClass().getSimpleName().contains("Self")) {
            return resolveSelfUserId(account);
        }
        return 0L;
    }

    public static long dialogIdFromInputChannel(Object rawChannel) {
        if (rawChannel == null) return 0L;
        long channelId = readMappedLong(rawChannel, "TLRPC$InputChannel", "channel_id");
        return channelId > 0L ? -channelId : 0L;
    }

    public static long dialogIdFromInputEncryptedChat(Object rawEncPeer) {
        if (rawEncPeer == null) return 0L;
        int chatId = readMappedInt(rawEncPeer, "TLRPC$TL_inputEncryptedChat", "chat_id");
        return chatId != 0 ? makeEncryptedDialogId(chatId) : 0L;
    }

    public static long dialogIdFromPeer(Object rawPeer) {
        if (rawPeer == null) return 0L;
        long channelId = readMappedLong(rawPeer, "TLRPC$Peer", "channel_id");
        if (channelId > 0L) return -channelId;
        long chatId = readMappedLong(rawPeer, "TLRPC$Peer", "chat_id");
        if (chatId > 0L) return -chatId;
        long userId = readMappedLong(rawPeer, "TLRPC$Peer", "user_id");
        return userId > 0L ? userId : 0L;
    }

    /**
     * Resolves the owning {@code dialogId} for {@code TL_messages_readMessageContents} (which carries
     * only message IDs and no peer field) using Telegram's in-memory {@code dialogMessagesByIds} cache
     * first, then falling back to the currently open non-channel {@code ChatActivity}.
     */
    public static long dialogIdFromMessageContentsIds(int account, Object idListObj) {
        if (idListObj instanceof List<?>) {
            List<?> ids = (List<?>) idListObj;
            if (!ids.isEmpty()) {
                try {
                    MessagesController mc = MessagesController.getInstance(account);
                    SparseArray<Object> byIds = mc != null ? mc.getDialogMessagesByIds() : null;
                    if (byIds != null) {
                        for (Object item : ids) {
                            if (!(item instanceof Integer)) continue;
                            Object rawMsgObj = byIds.get((Integer) item);
                            if (rawMsgObj != null) {
                                long did = new MessageObject(rawMsgObj).getDialogId();
                                if (did != 0L) return did;
                            }
                        }
                    }
                } catch (Throwable ignored) {}
            }
        }
        long active = GhostChatMenu.getActiveDialogId(account);
        if (active != 0L && !isEncryptedDialog(active)) {
            GhostPolicy.ChatScope activeScope = resolveChatScope(account, active);
            if (activeScope == GhostPolicy.ChatScope.PRIVATE || activeScope == GhostPolicy.ChatScope.GROUP) {
                return active;
            }
        }
        return 0L;
    }

    /**
     * Classifies {@code dialogId} into {@link GhostPolicy.ChatScope}, accurately separating
     * supergroups ({@code megagroup == true}) from broadcast channels ({@code broadcast && !megagroup}).
     */
    public static GhostPolicy.ChatScope resolveChatScope(int account, long dialogId) {
        if (dialogId == 0L) return GhostPolicy.ChatScope.UNKNOWN;
        if (isEncryptedDialog(dialogId)) return GhostPolicy.ChatScope.SECRET;
        if (dialogId > 0L) return GhostPolicy.ChatScope.PRIVATE;
        try {
            MessagesController mc = MessagesController.getInstance(account);
            Object chat = mc != null ? mc.getChat(-dialogId) : null;
            if (chat != null) {
                boolean broadcast = readMappedBoolean(chat, "TLRPC$Chat", "broadcast");
                boolean megagroup = readMappedBoolean(chat, "TLRPC$Chat", "megagroup");
                return (broadcast && !megagroup)
                        ? GhostPolicy.ChatScope.CHANNEL
                        : GhostPolicy.ChatScope.GROUP;
            }
        } catch (Throwable ignored) {}
        return GhostPolicy.ChatScope.GROUP;
    }

    public static boolean isInputPeerChannel(Object rawPeer) {
        if (rawPeer == null) return false;
        return ClassLoad.isTlInstance(rawPeer, ClassNames.TL_INPUT_PEER_CHANNEL, "TL_inputPeerChannel")
                || readMappedLong(rawPeer, "TLRPC$InputPeer", "channel_id") > 0L;
    }

    public static Object buildInputChannelFromInputPeer(Object rawPeer) {
        if (rawPeer == null) return null;
        try {
            long channelId = readMappedLong(rawPeer, "TLRPC$InputPeer", "channel_id");
            if (channelId <= 0L) return null;
            long accessHash = readMappedLong(rawPeer, "TLRPC$InputPeer", "access_hash");
            Object ic = ClassLoad.newTlInstance(ClassNames.TL_INPUT_CHANNEL);
            if (ic == null) return null;
            setMappedLong(ic, "TLRPC$InputChannel", "channel_id", channelId);
            setMappedLong(ic, "TLRPC$InputChannel", "access_hash", accessHash);
            return ic;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static Object buildInputEncryptedChat(int chatId, long accessHash) {
        if (chatId == 0) return null;
        try {
            Object peer = ClassLoad.newTlInstance(ClassNames.TL_INPUT_ENCRYPTED_CHAT);
            if (peer == null) return null;
            setMappedInt(peer, "TLRPC$TL_inputEncryptedChat", "chat_id", chatId);
            setMappedLong(peer, "TLRPC$TL_inputEncryptedChat", "access_hash", accessHash);
            return peer;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static long resolveSelfUserId(int account) {
        try {
            UserConfig uc = UserConfig.getInstance(account);
            if (uc != null && uc.get_UserConfig() != null) {
                Object ucObj = uc.get_UserConfig();
                String mName = Obfuscate.getMethodName("UserConfig", "getClientUserId");
                if (ReflectHelper.findMethodExactIfExists(ucObj.getClass(), mName) != null) {
                    return (long) ReflectHelper.callMethod(ucObj, mName);
                }
                return uc.getClientUserId();
            }
        } catch (Throwable ignored) {}
        return 0L;
    }

    public static Object readMappedObject(Object target, String classKey, String rawFieldName) {
        if (target == null) return null;
        Class<?> cls = target.getClass();
        String field = Obfuscate.getFieldName(classKey, rawFieldName);
        if (ReflectHelper.findFieldIfExists(cls, field) != null) {
            return ReflectHelper.getObjectField(target, field);
        }
        if (!rawFieldName.equals(field) && ReflectHelper.findFieldIfExists(cls, rawFieldName) != null) {
            return ReflectHelper.getObjectField(target, rawFieldName);
        }
        return null;
    }

    public static int readMappedInt(Object target, String classKey, String rawFieldName) {
        if (target == null) return 0;
        Class<?> cls = target.getClass();
        String field = Obfuscate.getFieldName(classKey, rawFieldName);
        if (ReflectHelper.findFieldIfExists(cls, field) != null) {
            return ReflectHelper.getIntField(target, field);
        }
        if (!rawFieldName.equals(field) && ReflectHelper.findFieldIfExists(cls, rawFieldName) != null) {
            return ReflectHelper.getIntField(target, rawFieldName);
        }
        return 0;
    }

    public static long readMappedLong(Object target, String classKey, String rawFieldName) {
        if (target == null) return 0L;
        Class<?> cls = target.getClass();
        String field = Obfuscate.getFieldName(classKey, rawFieldName);
        if (ReflectHelper.findFieldIfExists(cls, field) != null) {
            return ReflectHelper.getLongField(target, field);
        }
        if (!rawFieldName.equals(field) && ReflectHelper.findFieldIfExists(cls, rawFieldName) != null) {
            return ReflectHelper.getLongField(target, rawFieldName);
        }
        return 0L;
    }

    public static boolean readMappedBoolean(Object target, String classKey, String rawFieldName) {
        if (target == null) return false;
        Class<?> cls = target.getClass();
        String field = Obfuscate.getFieldName(classKey, rawFieldName);
        if (ReflectHelper.findFieldIfExists(cls, field) != null) {
            return ReflectHelper.getBooleanField(target, field);
        }
        if (!rawFieldName.equals(field) && ReflectHelper.findFieldIfExists(cls, rawFieldName) != null) {
            return ReflectHelper.getBooleanField(target, rawFieldName);
        }
        return false;
    }

    public static void setMappedObject(Object target, String classKey, String rawFieldName, Object value) {
        if (target == null) return;
        Class<?> cls = target.getClass();
        String field = Obfuscate.getFieldName(classKey, rawFieldName);
        if (ReflectHelper.findFieldIfExists(cls, field) != null) {
            ReflectHelper.setObjectField(target, field, value);
        } else if (!rawFieldName.equals(field) && ReflectHelper.findFieldIfExists(cls, rawFieldName) != null) {
            ReflectHelper.setObjectField(target, rawFieldName, value);
        }
    }

    public static void setMappedInt(Object target, String classKey, String rawFieldName, int value) {
        if (target == null) return;
        Class<?> cls = target.getClass();
        String field = Obfuscate.getFieldName(classKey, rawFieldName);
        if (ReflectHelper.findFieldIfExists(cls, field) != null) {
            ReflectHelper.setIntField(target, field, value);
        } else if (!rawFieldName.equals(field) && ReflectHelper.findFieldIfExists(cls, rawFieldName) != null) {
            ReflectHelper.setIntField(target, rawFieldName, value);
        }
    }

    public static void setMappedLong(Object target, String classKey, String rawFieldName, long value) {
        if (target == null) return;
        Class<?> cls = target.getClass();
        String field = Obfuscate.getFieldName(classKey, rawFieldName);
        if (ReflectHelper.findFieldIfExists(cls, field) != null) {
            ReflectHelper.setLongField(target, field, value);
        } else if (!rawFieldName.equals(field) && ReflectHelper.findFieldIfExists(cls, rawFieldName) != null) {
            ReflectHelper.setLongField(target, rawFieldName, value);
        }
    }

    public static void setMappedBoolean(Object target, String classKey, String rawFieldName, boolean value) {
        if (target == null) return;
        Class<?> cls = target.getClass();
        String field = Obfuscate.getFieldName(classKey, rawFieldName);
        if (ReflectHelper.findFieldIfExists(cls, field) != null) {
            ReflectHelper.setBooleanField(target, field, value);
        } else if (!rawFieldName.equals(field) && ReflectHelper.findFieldIfExists(cls, rawFieldName) != null) {
            ReflectHelper.setBooleanField(target, rawFieldName, value);
        }
    }
}
