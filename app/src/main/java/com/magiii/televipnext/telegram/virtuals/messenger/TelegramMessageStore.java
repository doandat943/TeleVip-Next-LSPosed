package com.magiii.televipnext.telegram.virtuals.messenger;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteCursor;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteDatabase;
import com.magiii.televipnext.telegram.virtuals.tgnet.NativeByteBuffer;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Single Source of Truth for reading deserialized {@link TLRPC.Message} rows and sender summaries
 * from Telegram's local {@link MessagesStorage} SQLite database ({@code messages_v2} / {@code messages_topics})
 * safely on the storage {@link DispatchQueue}.
 */
public final class TelegramMessageStore {

    public static final long DEFAULT_TIMEOUT_MS = 3_000L;

    public interface DbWork {
        void run(SQLiteDatabase db);
    }

    public interface MessageVisitor {
        void onMessage(int mid, int dateSec, TLRPC.Message message);
    }

    public static final class SenderSummary {
        public final long senderId;
        public final String name;
        public final int messageCount;

        public SenderSummary(long senderId, String name, int messageCount) {
            this.senderId = senderId;
            this.name = name != null && !name.trim().isEmpty() ? name.trim() : "Member";
            this.messageCount = Math.max(0, messageCount);
        }
    }

    private TelegramMessageStore() {}

    public static void runOnStorageQueue(int account, long timeoutMs, DbWork work) {
        if (work == null) return;
        try {
            MessagesStorage ms = MessagesStorage.getInstance(account);
            if (ms == null || ms.getMessagesStorageObject() == null) return;
            DispatchQueue sq = ms.getStorageQueue();
            if (sq == null) return;
            CountDownLatch latch = new CountDownLatch(1);
            sq.postRunnable(() -> {
                try {
                    SQLiteDatabase db = ms.getDatabase();
                    if (db != null) {
                        work.run(db);
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                } finally {
                    latch.countDown();
                }
            });
            latch.await(timeoutMs > 0L ? timeoutMs : DEFAULT_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static TLRPC.Message loadSingleMessage(int account, long dialogId, int msgId) {
        if (dialogId == 0L || msgId <= 0) return null;
        final TLRPC.Message[] holder = {null};
        runOnStorageQueue(account, DEFAULT_TIMEOUT_MS, db -> {
            for (String table : new String[]{"messages_v2", "messages_topics"}) {
                if (holder[0] != null) break;
                SQLiteCursor cursor = null;
                try {
                    cursor = db.queryFinalized(
                            "SELECT data FROM " + table + " WHERE uid = " + dialogId
                                    + " AND mid = " + msgId + " LIMIT 1;",
                            new Object[]{});
                    if (cursor != null && cursor.next()) {
                        TLRPC.Message msg = deserializeCursorBlob(cursor, 0);
                        if (msg != null && msg.get_Message() != null) {
                            holder[0] = msg;
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    disposeQuietly(cursor);
                }
            }
        });
        return holder[0];
    }

    public static Map<Integer, TLRPC.Message> loadMessagesByIds(
            int account, long dialogId, List<Integer> msgIds, long timeoutMs) {
        if (dialogId == 0L || msgIds == null || msgIds.isEmpty()) {
            return Collections.emptyMap();
        }
        final Object outLock = new Object();
        final Map<Integer, TLRPC.Message> out = new HashMap<>();
        String joined = joinInts(msgIds);
        runOnStorageQueue(account, timeoutMs, db -> {
            for (String table : new String[]{"messages_v2", "messages_topics"}) {
                synchronized (outLock) {
                    if (out.size() >= msgIds.size()) break;
                }
                SQLiteCursor cursor = null;
                try {
                    cursor = db.queryFinalized(
                            "SELECT data, mid FROM " + table
                                    + " WHERE uid = " + dialogId + " AND mid IN (" + joined + ");",
                            new Object[]{});
                    if (cursor == null) continue;
                    while (cursor.next()) {
                        int mid = cursor.intValue(1);
                        synchronized (outLock) {
                            if (out.containsKey(mid)) continue;
                        }
                        TLRPC.Message msg = deserializeCursorBlob(cursor, 0);
                        if (msg != null && msg.get_Message() != null) {
                            synchronized (outLock) {
                                out.put(mid, msg);
                            }
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    disposeQuietly(cursor);
                }
            }
        });
        synchronized (outLock) {
            return new HashMap<>(out);
        }
    }

    /**
     * Visits recent messages for {@code (dialogId, topicId)} in DESC {@code mid} order across
     * {@code messages_topics} / {@code messages_v2}, stopping on the first table that yields rows.
     */
    public static void queryRecentMessages(
            int account,
            long dialogId,
            long topicId,
            int minMidExclusive,
            int limit,
            long timeoutMs,
            MessageVisitor visitor) {
        if (dialogId == 0L || limit <= 0 || visitor == null) return;
        runOnStorageQueue(account, timeoutMs, db -> {
            String[] tables = topicId > 0L
                    ? new String[]{"messages_topics", "messages_v2"}
                    : new String[]{"messages_v2", "messages_topics"};
            boolean yieldedAny = false;
            for (String table : tables) {
                if (yieldedAny) break;
                StringBuilder where = new StringBuilder("WHERE uid = ").append(dialogId);
                if (topicId > 0L && "messages_topics".equals(table)) {
                    where.append(" AND topic_id = ").append(topicId);
                }
                if (minMidExclusive > 0) {
                    where.append(" AND mid > ").append(minMidExclusive);
                }
                where.append(" ORDER BY mid DESC LIMIT ").append(limit);

                SQLiteCursor cursor = null;
                try {
                    cursor = db.queryFinalized(
                            "SELECT data, mid, date FROM " + table + " " + where + ";",
                            new Object[]{});
                    if (cursor == null) continue;
                    while (cursor.next()) {
                        int mid = cursor.intValue(1);
                        int dateSec = cursor.intValue(2);
                        TLRPC.Message msg = deserializeCursorBlob(cursor, 0);
                        if (msg != null && msg.get_Message() != null) {
                            yieldedAny = true;
                            visitor.onMessage(mid, dateSec, msg);
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    disposeQuietly(cursor);
                }
            }
        });
    }

    /**
     * Visits local messages for {@code (dialogId, topicId)} within {@code [minDateSec, maxDateSec]}
     * (inclusive when {@code > 0}) in DESC {@code date, mid} order, stopping on the first table
     * that yields rows.
     */
    public static void queryMessagesInTimeRange(
            int account,
            long dialogId,
            long topicId,
            int minDateSec,
            int maxDateSec,
            int limit,
            long timeoutMs,
            MessageVisitor visitor) {
        if (dialogId == 0L || limit <= 0 || visitor == null) return;
        runOnStorageQueue(account, timeoutMs, db -> {
            String[] tables = topicId > 0L
                    ? new String[]{"messages_topics", "messages_v2"}
                    : new String[]{"messages_v2", "messages_topics"};
            boolean yieldedAny = false;
            for (String table : tables) {
                if (yieldedAny) break;
                StringBuilder where = new StringBuilder("WHERE uid = ").append(dialogId);
                if (topicId > 0L && "messages_topics".equals(table)) {
                    where.append(" AND topic_id = ").append(topicId);
                }
                if (minDateSec > 0) {
                    where.append(" AND date >= ").append(minDateSec);
                }
                if (maxDateSec > 0) {
                    where.append(" AND date <= ").append(maxDateSec);
                }
                where.append(" ORDER BY date DESC, mid DESC LIMIT ").append(limit);

                SQLiteCursor cursor = null;
                try {
                    cursor = db.queryFinalized(
                            "SELECT data, mid, date FROM " + table + " " + where + ";",
                            new Object[]{});
                    if (cursor == null) continue;
                    while (cursor.next()) {
                        int mid = cursor.intValue(1);
                        int dateSec = cursor.intValue(2);
                        TLRPC.Message msg = deserializeCursorBlob(cursor, 0);
                        if (msg != null && msg.get_Message() != null) {
                            yieldedAny = true;
                            visitor.onMessage(mid, dateSec, msg);
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    disposeQuietly(cursor);
                }
            }
        });
    }

    /**
     * Scans recent local messages in {@code (dialogId, topicId)} and summarizes the top senders
     * by message count without applying AI-only privacy blocks (safe for general chat search).
     */
    public static List<SenderSummary> collectRecentSenders(
            int account, long dialogId, long topicId, int scanLimit, int maxSenders) {
        if (dialogId == 0L || scanLimit <= 0 || maxSenders <= 0) {
            return Collections.emptyList();
        }
        int safeScan = Math.min(Math.max(10, scanLimit), 500);
        MessagesController mc = null;
        try {
            mc = MessagesController.getInstance(account);
        } catch (Throwable ignored) {}
        final MessagesController controller = mc;
        long selfUid = 0L;
        try {
            UserConfig uc = UserConfig.getInstance(account);
            if (uc != null) selfUid = uc.getClientUserId();
        } catch (Throwable ignored) {}
        final long selfUserId = selfUid;

        final Object lock = new Object();
        final Map<Long, String> nameCache = new HashMap<>();
        final Map<Long, String> names = new LinkedHashMap<>();
        final Map<Long, Integer> counts = new LinkedHashMap<>();
        queryRecentMessages(account, dialogId, topicId, 0, safeScan, 4_000L, (mid, dateSec, msg) -> {
            String text = msg.getMessage();
            if (text == null || text.trim().isEmpty()) return;
            long senderId = extractSenderPeerId(msg, dialogId, selfUserId);
            if (senderId == 0L) return;
            String senderName = resolveSenderName(controller, nameCache, senderId);
            synchronized (lock) {
                counts.put(senderId, counts.getOrDefault(senderId, 0) + 1);
                names.putIfAbsent(senderId, senderName);
            }
        });
        synchronized (lock) {
            return sortTopSenders(names, counts, maxSenders);
        }
    }

    public static List<SenderSummary> sortTopSenders(
            Map<Long, String> names, Map<Long, Integer> counts, int maxSenders) {
        if (counts == null || counts.isEmpty() || maxSenders <= 0) {
            return Collections.emptyList();
        }
        List<SenderSummary> summaries = new ArrayList<>(counts.size());
        for (Map.Entry<Long, Integer> e : counts.entrySet()) {
            summaries.add(new SenderSummary(e.getKey(), names.get(e.getKey()), e.getValue()));
        }
        summaries.sort((a, b) -> {
            int cmp = Integer.compare(b.messageCount, a.messageCount);
            return cmp != 0 ? cmp : a.name.compareToIgnoreCase(b.name);
        });
        return summaries.size() > maxSenders ? new ArrayList<>(summaries.subList(0, maxSenders)) : summaries;
    }

    public static long extractSenderPeerId(TLRPC.Message msg, long dialogId, long selfUserId) {
        long peerId = 0L;
        if (msg != null) {
            try {
                TLRPC.Peer from = msg.getFrom_id();
                if (from != null) {
                    peerId = from.toDialogId();
                }
            } catch (Throwable ignored) {}
            if (peerId == 0L && selfUserId > 0L && dialogId > 0L) {
                Object rawMsg = msg.get_Message();
                if (rawMsg != null && MappedReflect.getBoolean(rawMsg, "TLRPC$Message", "out", false)) {
                    peerId = selfUserId;
                }
            }
        }
        return peerId != 0L ? peerId : dialogId;
    }

    public static String resolveSenderName(MessagesController mc, Map<Long, String> cache, long peerId) {
        if (peerId == 0L) return "Member";
        String cached = cache.get(peerId);
        if (cached != null) return cached;

        boolean isChatPeer = peerId < 0L;
        String resolved = null;
        if (mc != null) {
            try {
                if (isChatPeer) {
                    Object chat = mc.getChat(Math.abs(peerId));
                    if (chat != null) {
                        String title = MappedReflect.getString(chat, "TLRPC$Chat", "title");
                        resolved = title != null && !title.trim().isEmpty() ? title.trim() : null;
                    }
                } else {
                    Object user = mc.getUser(peerId);
                    if (user != null) {
                        resolved = TLRPC.User.formatDisplayName(user);
                    }
                }
            } catch (Throwable ignored) {}
        }

        if (resolved == null || resolved.trim().isEmpty()) {
            resolved = isChatPeer ? "Channel" : ("User " + Math.abs(peerId));
        }
        cache.put(peerId, resolved);
        return resolved;
    }

    private static String joinInts(List<Integer> values) {
        StringBuilder sb = new StringBuilder(values.size() * 6);
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(values.get(i));
        }
        return sb.toString();
    }

    public static TLRPC.Message deserializeCursorBlob(SQLiteCursor cursor, int columnIndex) {
        NativeByteBuffer data = cursor.byteBufferValue(columnIndex);
        if (data == null || data.nativeByteBuffer == null) return null;
        try {
            data.position(0);
            int ctor = data.readInt32(false);
            return TLRPC.Message.TLdeserialize(data, ctor, false);
        } catch (Throwable ignored) {
            return null;
        } finally {
            try { data.reuse(); } catch (Throwable ignored) {}
        }
    }

    private static void disposeQuietly(SQLiteCursor cursor) {
        if (cursor != null) {
            try { cursor.dispose(); } catch (Throwable ignored) {}
        }
    }
}
