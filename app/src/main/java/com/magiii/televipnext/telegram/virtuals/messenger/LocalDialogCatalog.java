package com.magiii.televipnext.telegram.virtuals.messenger;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.telegram.virtuals.tgnet.TelegramChannelClient;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared read-only catalog over Telegram's locally cached {@link MessagesController} dialogs and peers
 * (0ms, no network calls), working across both unobfuscated forks and R8-obfuscated builds.
 */
public final class LocalDialogCatalog {

    public enum ChatType {
        CHANNEL,
        GROUP,
        PRIVATE
    }

    public static final class DialogInfo {
        public final long dialogId;
        public final String title;
        public final String username;
        public final ChatType type;

        public DialogInfo(long dialogId, String title, String username, ChatType type) {
            this.dialogId = dialogId;
            this.title = title;
            this.username = username;
            this.type = type != null ? type : ChatType.GROUP;
        }
    }

    private static volatile Object cachedMappingEpoch;
    private static volatile Field cachedDialogsDictField;
    private static volatile boolean dialogsDictScanned;
    private static volatile Method cachedGetDialogsMethod;
    private static volatile boolean getDialogsScanned;
    private static volatile Method cachedLsaSizeMethod;
    private static volatile Method cachedLsaValueAtMethod;
    private static volatile Method cachedLsaGetMethod;
    private static volatile Class<?> cachedDialogFolderClass;
    private static volatile boolean dialogFolderClassScanned;

    private static void syncMappingEpoch() {
        Object cur = ObfuscationManager.peekCurrent();
        if (cur != cachedMappingEpoch) {
            synchronized (LocalDialogCatalog.class) {
                if (cur != cachedMappingEpoch) {
                    cachedDialogsDictField = null;
                    dialogsDictScanned = false;
                    cachedGetDialogsMethod = null;
                    getDialogsScanned = false;
                    cachedLsaSizeMethod = null;
                    cachedLsaValueAtMethod = null;
                    cachedLsaGetMethod = null;
                    cachedDialogFolderClass = null;
                    dialogFolderClassScanned = false;
                    cachedMappingEpoch = cur;
                }
            }
        }
    }

    private LocalDialogCatalog() {}

    /**
     * Checks whether {@code dialogId} already exists in {@code MessagesController#dialogs_dict}
     * for {@code account} in O(log N) time without iterating or resolving titles/usernames.
     */
    public static boolean hasDialog(int account, long dialogId) {
        return getDialogObject(account, dialogId) != null;
    }

    public static Object getDialogObject(int account, long dialogId) {
        if (dialogId == 0L) return null;
        try {
            MessagesController mcWrap = MessagesController.getInstance(account);
            Object mc = mcWrap != null ? mcWrap.getMessagesControllerObject() : null;
            if (mc == null) return null;
            Field dictField = resolveDialogsDictField(mc.getClass());
            if (dictField == null) return null;
            Object dict = dictField.get(mc);
            if (dict == null) return null;
            Method getM = resolveLsaGetMethod(dict.getClass());
            if (getM != null) {
                return getM.invoke(dict, dialogId);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static int getDialogUnreadCount(int account, long dialogId) {
        Object dialog = getDialogObject(account, dialogId);
        if (dialog == null) return 0;
        try {
            String fld = Obfuscate.getFieldName("TLRPC$Dialog", "unread_count");
            Field f = ReflectHelper.findFieldIfExists(dialog.getClass(), fld);
            if (f == null && !"unread_count".equals(fld)) {
                f = ReflectHelper.findFieldIfExists(dialog.getClass(), "unread_count");
            }
            if (f != null && f.getType() == int.class) {
                f.setAccessible(true);
                return Math.max(0, f.getInt(dialog));
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    private static Method resolveLsaGetMethod(Class<?> lsaCls) {
        syncMappingEpoch();
        Method cached = cachedLsaGetMethod;
        if (cached != null && cached.getDeclaringClass().isAssignableFrom(lsaCls)) return cached;
        Method named = ReflectHelper.findMethodInHierarchy(lsaCls, "get", false, long.class);
        if (named != null && named.getReturnType() == Object.class) {
            named.setAccessible(true);
            cachedLsaGetMethod = named;
            return named;
        }
        String mapped = Obfuscate.getMethodName("LongSparseArray", "get");
        if (mapped != null && !mapped.isEmpty()) {
            Method m = ReflectHelper.findMethodInHierarchy(lsaCls, mapped, false, long.class);
            if (m != null && m.getReturnType() == Object.class) {
                m.setAccessible(true);
                cachedLsaGetMethod = m;
                return m;
            }
        }
        for (Class<?> cur = lsaCls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Method m : cur.getDeclaredMethods()) {
                String mName = m.getName();
                if (mName.startsWith("remove") || mName.startsWith("delete")) continue;
                if (!Modifier.isStatic(m.getModifiers())
                        && m.getParameterTypes().length == 1
                        && m.getParameterTypes()[0] == long.class
                        && m.getReturnType() == Object.class) {
                    m.setAccessible(true);
                    cachedLsaGetMethod = m;
                    return m;
                }
            }
        }
        return null;
    }

    /**
     * Lists locally cached Telegram dialogs (channels, groups, and private chats) from
     * {@code MessagesController} for the active account in recency order without network calls.
     */
    public static List<DialogInfo> listDialogs() {
        return listDialogs(UserConfig.getSelectedAccount());
    }

    /**
     * Lists locally cached Telegram dialogs for {@code account} in recency order without network calls.
     */
    public static List<DialogInfo> listDialogs(int account) {
        Map<Long, DialogInfo> out = new LinkedHashMap<>();
        try {
            MessagesController mcWrap = account >= 0
                    ? MessagesController.getInstance(account)
                    : MessagesController.getMessagesController();
            Object mc = mcWrap != null ? mcWrap.getMessagesControllerObject() : null;
            if (mc == null) return Collections.emptyList();

            Method getDialogsM = resolveGetDialogsMethod(mc.getClass());
            if (getDialogsM != null) {
                for (int folder : new int[]{0, 1}) {
                    try {
                        Object listObj = getDialogsM.invoke(mc, folder);
                        if (listObj instanceof List) {
                            collectDialogsFromIterable(account, (List<?>) listObj, out);
                        }
                    } catch (Throwable ignored) {}
                }
            }

            Field dictField = resolveDialogsDictField(mc.getClass());
            if (dictField != null) {
                Object dict = dictField.get(mc);
                if (dict != null) {
                    Method sizeM = resolveLsaSizeMethod(dict.getClass());
                    Method valAtM = resolveLsaValueAtMethod(dict.getClass());
                    if (sizeM != null && valAtM != null) {
                        int size = (Integer) sizeM.invoke(dict);
                        List<Object> extra = new ArrayList<>();
                        for (int i = 0; i < size; i++) {
                            Object d = valAtM.invoke(dict, i);
                            if (d != null) extra.add(d);
                        }
                        extra.sort((a, b) -> Integer.compare(
                                MappedReflect.getInt(b, "TLRPC$Dialog", "last_message_date", 0),
                                MappedReflect.getInt(a, "TLRPC$Dialog", "last_message_date", 0)));
                        collectDialogsFromIterable(account, extra, out);
                    }
                }
            }
        } catch (Throwable ignored) {}
        return new ArrayList<>(out.values());
    }

    /**
     * Resolves a locally cached user, group, or channel by {@code @username} with its signed
     * Telegram Android {@code dialogId} ({@code >0} for users, {@code <0} for chats/channels).
     */
    public static DialogInfo resolveDialogByUsername(String rawUsername) {
        String clean = TelegramChannelClient.normalizeUsername(rawUsername);
        if (clean == null) return null;
        try {
            MessagesController mcWrap = MessagesController.getMessagesController();
            Object mc = mcWrap != null ? mcWrap.getMessagesControllerObject() : null;
            if (mc == null) return null;
            String mName = Obfuscate.getMethodName("MessagesController", "getUserOrChat");
            Method m = ReflectHelper.findMethodExactIfExists(mc.getClass(), mName, String.class);
            if (m == null && !"getUserOrChat".equals(mName)) {
                m = ReflectHelper.findMethodExactIfExists(mc.getClass(), "getUserOrChat", String.class);
            }
            Object entity = m != null ? m.invoke(mc, clean) : null;
            if (entity == null) return null;

            Class<?> chatCls = ClassLoad.getClass(ClassNames.TLRPC_CHAT, Utils.classLoader, false);
            boolean isChat = chatCls != null && chatCls.isInstance(entity);
            long rawId = isChat
                    ? MappedReflect.getLong(entity, "TLRPC$Chat", "id")
                    : MappedReflect.getLong(entity, "TLRPC$User", "id");
            if (rawId == 0L) rawId = MappedReflect.getLong(entity, "id", 0L);
            long absId = normalizePeerId(rawId);
            if (absId <= 0L) return null;

            if (chatCls == null) {
                String chatTitle = MappedReflect.getString(entity, "TLRPC$Chat", "title");
                if (chatTitle != null && !chatTitle.trim().isEmpty()) {
                    isChat = true;
                }
            }
            long dialogId = isChat ? -absId : absId;
            ChatType type = isChat
                    ? (MappedReflect.getBoolean(entity, "TLRPC$Chat", "broadcast", false) ? ChatType.CHANNEL : ChatType.GROUP)
                    : ChatType.PRIVATE;
            String title = isChat ? MappedReflect.getString(entity, "TLRPC$Chat", "title") : TLRPC.User.formatDisplayName(entity);
            if (title == null || title.trim().isEmpty()) {
                title = "@" + clean;
            }
            return new DialogInfo(dialogId, title.trim(), clean, type);
        } catch (Throwable ignored) {}
        return null;
    }

    /**
     * Resolves a human-readable title/name for a Telegram {@code dialogId} or {@code peerId}
     * from {@code MessagesController}'s local cache.
     */
    public static String resolvePeerTitle(long id) {
        return resolvePeerTitle(UserConfig.getSelectedAccount(), id);
    }

    public static String resolvePeerTitle(int account, long id) {
        if (id == 0L) return null;
        try {
            MessagesController mc = account >= 0
                    ? MessagesController.getInstance(account)
                    : MessagesController.getMessagesController();
            if (mc == null) return null;
            if (id > 0L) {
                Object user = mc.getUser(id);
                if (user != null) {
                    String name = TLRPC.User.formatDisplayName(user);
                    if (name != null) return name;
                }
            }
            long abs = normalizePeerId(id);
            if (abs > 0L) {
                Object chat = mc.getChat(abs);
                if (chat != null) {
                    String title = MappedReflect.getString(chat, "TLRPC$Chat", "title");
                    if (title != null && !title.trim().isEmpty()) return title.trim();
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static String resolvePeerUsername(long id) {
        return resolvePeerUsername(UserConfig.getSelectedAccount(), id);
    }

    public static String resolvePeerUsername(int account, long id) {
        if (id == 0L) return null;
        try {
            MessagesController mc = account >= 0
                    ? MessagesController.getInstance(account)
                    : MessagesController.getMessagesController();
            if (mc == null) return null;
            long abs = normalizePeerId(id);
            boolean isUser = id > 0L;
            Object entity = isUser ? mc.getUser(id) : mc.getChat(abs);
            if (entity == null) return null;
            String un = isUser
                    ? MappedReflect.getString(entity, "TLRPC$User", "username")
                    : MappedReflect.getString(entity, "TLRPC$Chat", "username");
            if (un != null && !un.trim().isEmpty()) return un.trim();
        } catch (Throwable ignored) {}
        return null;
    }

    /**
     * Returns {@code true} if {@code dialogId} refers to a cached broadcast channel
     * ({@code TLRPC$Chat.broadcast == true}), as opposed to a group/supergroup or private chat.
     */
    public static boolean isBroadcastChannel(long dialogId) {
        return isBroadcastChannel(UserConfig.getSelectedAccount(), dialogId);
    }

    public static boolean isBroadcastChannel(int account, long dialogId) {
        if (dialogId >= 0L) return false;
        try {
            MessagesController mc = account >= 0
                    ? MessagesController.getInstance(account)
                    : MessagesController.getMessagesController();
            if (mc == null) return false;
            long abs = normalizePeerId(dialogId);
            if (abs <= 0L) return false;
            Object chat = mc.getChat(abs);
            return chat != null && MappedReflect.getBoolean(chat, "TLRPC$Chat", "broadcast", false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static ChatType inferChatType(long dialogId) {
        return inferChatType(UserConfig.getSelectedAccount(), dialogId);
    }

    public static ChatType inferChatType(int account, long dialogId) {
        if (dialogId > 0L) return ChatType.PRIVATE;
        return isBroadcastChannel(account, dialogId) ? ChatType.CHANNEL : ChatType.GROUP;
    }

    /**
     * Returns the positive peer ID magnitude (normalizing Bot-API {@code -100xxxxxxxxxx} IDs).
     */
    public static long normalizePeerId(long rawId) {
        if (rawId == 0L) return 0L;
        if (rawId <= -1_000_000_000_000L) {
            return -(rawId + 1_000_000_000_000L);
        }
        return Math.abs(rawId);
    }

    /**
     * Parses a manually entered dialog ID (supporting optional {@code #} prefix and normalizing
     * Bot-API {@code -100xxxxxxxxxx} channel/supergroup IDs to Telegram Android's signed {@code -xxxxxxxxxx}).
     */
    public static Long parseManualDialogId(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.startsWith("#")) s = s.substring(1).trim();
        if (s.isEmpty()) return null;
        try {
            long val = Long.parseLong(s);
            if (val == 0L) return null;
            if (val <= -1_000_000_000_000L) {
                val = val + 1_000_000_000_000L;
            }
            return val;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static void collectDialogsFromIterable(int account, List<?> dialogs, Map<Long, DialogInfo> out) {
        if (dialogs == null) return;
        for (Object d : dialogs) {
            if (d == null || isFolderDialogObject(d)) continue;
            long did = MappedReflect.getLong(d, "TLRPC$Dialog", "id", 0L);
            if (did == 0L) {
                did = TLRPC.Peer.toDialogId(MappedReflect.getObject(d, "TLRPC$Dialog", "peer"));
            }
            if (did == 0L || isEncryptedDialogId(did) || out.containsKey(did)) continue;
            String title = resolvePeerTitle(account, did);
            if (title == null || title.trim().isEmpty()) continue;
            String username = resolvePeerUsername(account, did);
            out.put(did, new DialogInfo(did, title.trim(), username, inferChatType(account, did)));
        }
    }

    private static boolean isEncryptedDialogId(long did) {
        return (did & 0x4000000000000000L) != 0L && (did & 0x8000000000000000L) == 0L;
    }

    private static boolean isFolderDialogObject(Object d) {
        syncMappingEpoch();
        if (!dialogFolderClassScanned) {
            if (Utils.classLoader == null) return false;
            cachedDialogFolderClass = ClassLoad.getClass(ClassNames.TLRPC_TL_DIALOG_FOLDER, Utils.classLoader, false);
            dialogFolderClassScanned = true;
        }
        return cachedDialogFolderClass != null && cachedDialogFolderClass.isInstance(d);
    }

    private static Method resolveGetDialogsMethod(Class<?> mcCls) {
        syncMappingEpoch();
        if (getDialogsScanned) return cachedGetDialogsMethod;
        getDialogsScanned = true;
        String mapped = Obfuscate.getMethodName("MessagesController", "getDialogs");
        Method m = mapped != null ? ReflectHelper.findMethodExactIfExists(mcCls, mapped, int.class) : null;
        if (m == null && !"getDialogs".equals(mapped)) {
            m = ReflectHelper.findMethodExactIfExists(mcCls, "getDialogs", int.class);
        }
        if (m != null && ArrayList.class.isAssignableFrom(m.getReturnType())) {
            m.setAccessible(true);
            cachedGetDialogsMethod = m;
        }
        return cachedGetDialogsMethod;
    }

    private static Field resolveDialogsDictField(Class<?> mcCls) {
        syncMappingEpoch();
        if (dialogsDictScanned) return cachedDialogsDictField;
        dialogsDictScanned = true;
        String mapped = Obfuscate.getFieldName("MessagesController", "dialogs_dict");
        Field f = mapped != null ? ReflectHelper.findFieldIfExists(mcCls, mapped) : null;
        if (f == null && !"dialogs_dict".equals(mapped)) {
            f = ReflectHelper.findFieldIfExists(mcCls, "dialogs_dict");
        }
        if (f != null) {
            f.setAccessible(true);
            cachedDialogsDictField = f;
        }
        return cachedDialogsDictField;
    }

    private static Method resolveLsaSizeMethod(Class<?> lsaCls) {
        syncMappingEpoch();
        Method cached = cachedLsaSizeMethod;
        if (cached != null && cached.getDeclaringClass().isAssignableFrom(lsaCls)) return cached;
        Method exact = ReflectHelper.findMethodExactIfExists(lsaCls, "size");
        if (exact != null && exact.getReturnType() == int.class) {
            exact.setAccessible(true);
            cachedLsaSizeMethod = exact;
            return exact;
        }
        for (Method m : lsaCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == int.class
                    && m.getParameterCount() == 0 && !"hashCode".equals(m.getName())) {
                m.setAccessible(true);
                cachedLsaSizeMethod = m;
                return m;
            }
        }
        return null;
    }

    private static Method resolveLsaValueAtMethod(Class<?> lsaCls) {
        syncMappingEpoch();
        Method cached = cachedLsaValueAtMethod;
        if (cached != null && cached.getDeclaringClass().isAssignableFrom(lsaCls)) return cached;
        Method exact = ReflectHelper.findMethodExactIfExists(lsaCls, "valueAt", int.class);
        if (exact != null && exact.getReturnType() == Object.class) {
            exact.setAccessible(true);
            cachedLsaValueAtMethod = exact;
            return exact;
        }
        for (Method m : lsaCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == Object.class
                    && m.getParameterCount() == 1 && m.getParameterTypes()[0] == int.class) {
                m.setAccessible(true);
                cachedLsaValueAtMethod = m;
                return m;
            }
        }
        return null;
    }
}
