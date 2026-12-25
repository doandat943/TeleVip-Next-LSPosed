package com.magiii.televipnext.features.chats;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.DispatchQueue;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteCursor;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteDatabase;
import com.magiii.televipnext.telegram.virtuals.tgnet.NativeByteBuffer;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Cross-client helper for reading cached forum topics from {@code MessagesStorage},
 * extracting forum {@code topicId} from messages, and constructing synthetic
 * {@code replyToTopMsg} objects for forwarding into specific forum topics.
 */
public final class ForumTopicsHelper {

    public static final long GENERAL_TOPIC_ID = 1L;

    public static final class TopicInfo {
        public final long topicId;
        public final String title;

        public TopicInfo(long topicId, String title) {
            this.topicId = topicId;
            this.title = title != null ? title : "";
        }

        public String displayLabel() {
            String trimmed = title.trim();
            if (!trimmed.isEmpty()) {
                return "#" + trimmed;
            }
            return topicId == GENERAL_TOPIC_ID ? "#General" : ("#" + topicId);
        }
    }

    private ForumTopicsHelper() {}

    /**
     * Returns {@code true} if {@code dialogId} refers to a Telegram Forum supergroup.
     */
    public static boolean isForumDialog(int account, long dialogId) {
        if (dialogId >= 0L) return false;
        try {
            MessagesController mc = MessagesController.getInstance(account);
            Object chat = mc != null ? mc.getChat(-dialogId) : null;
            return chat != null && MappedReflect.getBoolean(chat, "TLRPC$Chat", "forum", false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Extracts the forum topic ID from a raw {@code TLRPC$Message}.
     * Returns {@link #GENERAL_TOPIC_ID} ({@code 1}) when {@code dialogIsForum} is {@code true}
     * and the message has no explicit topic reply header (Telegram's General topic convention).
     */
    public static long extractTopicIdFromMessage(Object rawTlMessage, boolean dialogIsForum) {
        if (rawTlMessage == null) return dialogIsForum ? GENERAL_TOPIC_ID : 0L;
        Object replyTo = MappedReflect.getObject(rawTlMessage, "TLRPC$Message", "reply_to");
        boolean forumTopic = replyTo != null && MappedReflect.getBoolean(
                replyTo, "TLRPC$MessageReplyHeader", "forum_topic", false);
        int replyToMsgId = replyTo != null ? MappedReflect.getInt(
                replyTo, "TLRPC$MessageReplyHeader", "reply_to_msg_id", 0) : 0;
        int replyToTopId = replyTo != null ? MappedReflect.getInt(
                replyTo, "TLRPC$MessageReplyHeader", "reply_to_top_id", 0) : 0;
        return resolveMessageTopicId(replyTo != null, forumTopic, replyToMsgId, replyToTopId, dialogIsForum);
    }

    public static long resolveMessageTopicId(
            boolean hasReplyHeader,
            boolean forumTopic,
            int replyToMsgId,
            int replyToTopId,
            boolean dialogIsForum) {
        if (hasReplyHeader && forumTopic) {
            int tid = replyToTopId > 0 ? replyToTopId : Math.max(0, replyToMsgId);
            if (tid > 0) return tid;
        }
        return dialogIsForum ? GENERAL_TOPIC_ID : 0L;
    }

    /**
     * Formats a concise combined chip/label for a chat + forum topic target.
     */
    public static String formatChatTopicLabel(String chatTitle, String topicTitle, long topicId) {
        String safeChat = chatTitle != null ? chatTitle.trim() : "";
        String topicPart = (topicTitle != null && !topicTitle.trim().isEmpty())
                ? topicTitle.trim()
                : (topicId == GENERAL_TOPIC_ID ? "General" : String.valueOf(topicId));
        if (!topicPart.startsWith("#")) {
            topicPart = "#" + topicPart;
        }
        return safeChat.isEmpty() ? topicPart : (safeChat + " \u00B7 " + topicPart);
    }

    /**
     * Loads cached forum topics for {@code dialogId} from Telegram's {@code topics} SQLite table
     * on the storage queue and delivers results on the main thread.
     */
    public static void loadTopicsAsync(int account, long dialogId, Consumer<List<TopicInfo>> onLoaded) {
        if (onLoaded == null) return;
        if (dialogId >= 0L) {
            MainThread.post(() -> onLoaded.accept(Collections.emptyList()));
            return;
        }
        try {
            MessagesStorage ms = MessagesStorage.getInstance(account);
            if (ms == null) {
                MainThread.post(() -> onLoaded.accept(Collections.emptyList()));
                return;
            }
            Runnable task = () -> {
                List<TopicInfo> result = loadTopicsFromStorage(ms, dialogId);
                MainThread.post(() -> onLoaded.accept(result));
            };
            DispatchQueue q = ms.getStorageQueue();
            if (q != null) {
                q.postRunnable(task);
            } else {
                ModuleStorage.getStorage().post(task);
            }
        } catch (Throwable t) {
            Logger.e(t);
            MainThread.post(() -> onLoaded.accept(Collections.emptyList()));
        }
    }

    private static List<TopicInfo> loadTopicsFromStorage(MessagesStorage ms, long dialogId) {
        Map<Long, TopicInfo> byId = new LinkedHashMap<>();
        SQLiteDatabase db = ms != null ? ms.getDatabase() : null;
        if (db == null) return Collections.emptyList();

        SQLiteCursor cursor = null;
        try {
            cursor = db.queryFinalized(
                    "SELECT topic_id, data FROM topics WHERE did = " + dialogId + " ORDER BY topic_id ASC LIMIT 250;",
                    new Object[]{});
            if (cursor != null) {
                while (cursor.next()) {
                    long topicId = cursor.longValue(0);
                    if (topicId <= 0L) continue;
                    String title = "";
                    NativeByteBuffer data = cursor.byteBufferValue(1);
                    if (data != null && data.nativeByteBuffer != null) {
                        try {
                            Object topicObj = tryDeserializeForumTopic(data);
                            if (topicObj != null) {
                                String parsedTitle = MappedReflect.getString(topicObj, "TLRPC$TL_forumTopic", "title");
                                if (parsedTitle != null && !parsedTitle.trim().isEmpty()) {
                                    title = parsedTitle.trim();
                                }
                            }
                        } finally {
                            try { data.reuse(); } catch (Throwable ignored) {}
                        }
                    }
                    if (title.isEmpty() && topicId == GENERAL_TOPIC_ID) {
                        title = "General";
                    }
                    byId.put(topicId, new TopicInfo(topicId, title));
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            if (cursor != null) {
                try { cursor.dispose(); } catch (Throwable ignored) {}
            }
        }

        List<TopicInfo> out = new ArrayList<>(byId.values());
        out.sort(Comparator.comparingLong(a -> a.topicId));
        return out;
    }

    private static Object tryDeserializeForumTopic(NativeByteBuffer data) {
        if (data == null || data.nativeByteBuffer == null) return null;
        try {
            data.position(0);
            int ctor = data.readInt32(false);
            Class<?> baseCls = ClassLoad.getClass(ClassNames.TL_FORUM_TOPIC_BASE, Utils.classLoader, false);
            if (baseCls != null) {
                String deserName = Obfuscate.getMethodName("TLRPC$ForumTopic", "TLdeserialize");
                Method deserM = findForumTopicDeserializeMethod(baseCls, deserName);
                if (deserM != null) {
                    deserM.setAccessible(true);
                    Object obj = deserM.invoke(null, data.nativeByteBuffer, ctor, Boolean.FALSE);
                    if (obj != null) return obj;
                }
            }
            Object ftObj = ClassLoad.newTlInstance(ClassNames.TL_FORUM_TOPIC);
            if (ftObj != null) {
                String readParams = Obfuscate.getMethodName("TLObject", "readParams");
                Method rpM = findReadParamsMethod(ftObj.getClass(), readParams);
                if (rpM != null) {
                    rpM.setAccessible(true);
                    rpM.invoke(ftObj, data.nativeByteBuffer, Boolean.FALSE);
                    return ftObj;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static Method findForumTopicDeserializeMethod(Class<?> baseCls, String mappedName) {
        for (Method m : baseCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers())) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 3 && pt[1] == int.class && pt[2] == boolean.class) {
                if ((mappedName != null && mappedName.equals(m.getName())) || "TLdeserialize".equals(m.getName())) {
                    return m;
                }
            }
        }
        return null;
    }

    private static Method findReadParamsMethod(Class<?> cls, String mappedName) {
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Method m : cur.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length == 2 && pt[1] == boolean.class) {
                    if ((mappedName != null && mappedName.equals(m.getName())) || "readParams".equals(m.getName())) {
                        return m;
                    }
                }
            }
        }
        return null;
    }

    /**
     * Builds a lightweight synthetic {@code MessageObject} carrying {@code messageOwner.id = topicId}
     * using {@code templateMsgObj}'s concrete runtime {@code MessageObject} and {@code TLRPC$Message}
     * classes so {@code SendMessagesHelper} and {@code ForwardAsCopyServerFastPath} route the
     * forwarded/copied message into the target forum topic.
     */
    public static Object buildSyntheticTopicReplyMessage(
            int account, Object templateMsgObj, long targetDialogId, long topicId) {
        if (templateMsgObj == null || topicId <= 0L || topicId > Integer.MAX_VALUE) return null;
        try {
            Object templateOwner = MappedReflect.getObject(templateMsgObj, "MessageObject", "messageOwner");
            if (templateOwner == null) return null;
            Object syntheticOwner = ReflectHelper.allocateInstance(templateOwner.getClass());
            if (syntheticOwner == null) return null;
            MappedReflect.setInt(syntheticOwner, "TLRPC$Message", "id", (int) topicId);
            MappedReflect.setLong(syntheticOwner, "TLRPC$Message", "dialog_id", targetDialogId);

            Object syntheticMsgObj = ReflectHelper.allocateInstance(templateMsgObj.getClass());
            if (syntheticMsgObj == null) return null;
            MappedReflect.setObject(syntheticMsgObj, "MessageObject", "messageOwner", syntheticOwner);
            MappedReflect.setInt(syntheticMsgObj, "MessageObject", "currentAccount", account);
            return syntheticMsgObj;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }
}
