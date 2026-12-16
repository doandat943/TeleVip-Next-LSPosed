package com.magiii.televipnext.telegram.virtuals.messenger;

import android.text.TextUtils;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteCursor;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteDatabase;
import com.magiii.televipnext.telegram.virtuals.tgnet.NativeByteBuffer;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Single Source of Truth for reading deserialized {@link TLRPC.Message} rows from Telegram's local
 * {@link MessagesStorage} SQLite database ({@code messages_v2} / {@code messages_topics}) safely on
 * the storage {@link DispatchQueue}.
 */
public final class TelegramMessageStore {

    public static final long DEFAULT_TIMEOUT_MS = 3_000L;

    public interface DbWork {
        void run(SQLiteDatabase db);
    }

    public interface MessageVisitor {
        void onMessage(int mid, int dateSec, TLRPC.Message message);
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
        runOnStorageQueue(account, timeoutMs, db -> {
            String joined = TextUtils.join(",", msgIds);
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

    private static TLRPC.Message deserializeCursorBlob(SQLiteCursor cursor, int columnIndex) {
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
