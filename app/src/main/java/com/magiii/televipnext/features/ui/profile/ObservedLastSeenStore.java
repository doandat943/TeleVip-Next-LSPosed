package com.magiii.televipnext.features.ui.profile;

import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Bounded, monotonic client-side store of passively observed activity timestamps for other users.
 * Never performs any network requests; records timestamps only from updates and status objects
 * already delivered to Telegram by the server.
 */
final class ObservedLastSeenStore {

    static final byte SOURCE_ONLINE = 1;
    static final byte SOURCE_OFFLINE = 2;
    static final byte SOURCE_MESSAGE = 3;
    static final byte SOURCE_TYPING = 4;

    static final int MAX_ENTRIES = 500;
    static final long RECENTLY_WINDOW_SEC = 3L * 86_400L;
    static final long LAST_WEEK_WINDOW_SEC = 7L * 86_400L;
    static final long LAST_MONTH_WINDOW_SEC = 30L * 86_400L;
    static final long RETENTION_SEC = 90L * 86_400L;
    static final long FUTURE_SKEW_TOLERANCE_SEC = 60L;

    static final int EXPIRES_INVISIBLE = -1;
    static final int EXPIRES_RECENTLY = -100;
    static final int EXPIRES_RECENTLY_BY_ME = -1000;
    static final int EXPIRES_LAST_WEEK = -101;
    static final int EXPIRES_LAST_WEEK_BY_ME = -1001;
    static final int EXPIRES_LAST_MONTH = -102;
    static final int EXPIRES_LAST_MONTH_BY_ME = -1002;

    private static final String PREF_KEY = "observedLastSeenCache";
    private static final long SAVE_DEBOUNCE_MS = 30_000L;

    private static volatile ScheduledExecutorService saveExecutor;
    private static volatile String lastSavedPayload;

    static final class Entry {
        final int epochSec;
        final byte source;

        Entry(int epochSec, byte source) {
            this.epochSec = epochSec;
            this.source = source;
        }
    }

    private static final ConcurrentHashMap<Long, Entry> ENTRIES = new ConcurrentHashMap<>();
    private static final AtomicBoolean LOADED = new AtomicBoolean(false);
    private static final AtomicBoolean SAVE_SCHEDULED = new AtomicBoolean(false);

    private ObservedLastSeenStore() {}

    static boolean isTelegramServiceUserId(long userId) {
        return userId == 777000L || userId == 42777L || userId == 333000L || userId == 424343L;
    }

    static boolean isHiddenStatusBucket(int statusExpires) {
        return maxWindowSecondsForHiddenBucket(statusExpires) > 0L;
    }

    static long maxWindowSecondsForHiddenBucket(int statusExpires) {
        switch (statusExpires) {
            case EXPIRES_RECENTLY:
            case EXPIRES_RECENTLY_BY_ME:
                return RECENTLY_WINDOW_SEC;
            case EXPIRES_LAST_WEEK:
            case EXPIRES_LAST_WEEK_BY_ME:
                return LAST_WEEK_WINDOW_SEC;
            case EXPIRES_LAST_MONTH:
            case EXPIRES_LAST_MONTH_BY_ME:
                return LAST_MONTH_WINDOW_SEC;
            case 0:
                return RETENTION_SEC;
            default:
                return 0L;
        }
    }

    static void record(long userId, int epochSec, byte source, long nowSec) {
        if (userId <= 0L || isTelegramServiceUserId(userId)) return;
        if (epochSec <= 0 || epochSec > nowSec + FUTURE_SKEW_TOLERANCE_SEC) return;
        int clamped = (int) Math.min((long) epochSec, nowSec);
        if (clamped <= 0 || nowSec - clamped > RETENTION_SEC) return;

        ensureLoaded(nowSec);
        Entry existing = ENTRIES.get(userId);
        if (existing != null && clamped <= existing.epochSec) {
            return;
        }
        ENTRIES.put(userId, new Entry(clamped, source));
        if (ENTRIES.size() > MAX_ENTRIES) {
            pruneOverflow(nowSec);
        }
        scheduleSave(nowSec);
    }

    static int getObservedEpochForStatus(long userId, int statusExpires, long nowSec) {
        if (userId <= 0L || isTelegramServiceUserId(userId)) return 0;
        long maxWindow = maxWindowSecondsForHiddenBucket(statusExpires);
        if (maxWindow <= 0L) return 0;

        ensureLoaded(nowSec);
        Entry entry = ENTRIES.get(userId);
        if (entry == null || entry.epochSec <= 0 || entry.epochSec > nowSec + FUTURE_SKEW_TOLERANCE_SEC) {
            return 0;
        }
        long age = nowSec - entry.epochSec;
        if (age > maxWindow || age > RETENTION_SEC) {
            return 0;
        }
        return entry.epochSec;
    }

    static String serialize(long nowSec) {
        if (ENTRIES.isEmpty()) return "";
        List<Map.Entry<Long, Entry>> valid = new ArrayList<>(ENTRIES.size());
        for (Map.Entry<Long, Entry> e : ENTRIES.entrySet()) {
            Entry val = e.getValue();
            if (val != null && val.epochSec > 0 && nowSec - val.epochSec <= RETENTION_SEC) {
                valid.add(e);
            }
        }
        if (valid.size() > MAX_ENTRIES) {
            valid.sort(Comparator.comparingInt((Map.Entry<Long, Entry> e) -> e.getValue().epochSec).reversed());
            valid = valid.subList(0, MAX_ENTRIES);
        }
        StringBuilder sb = new StringBuilder(valid.size() * 24);
        for (int i = 0; i < valid.size(); i++) {
            Map.Entry<Long, Entry> e = valid.get(i);
            if (i > 0) sb.append(';');
            sb.append(e.getKey()).append(':').append(e.getValue().epochSec).append(':').append(e.getValue().source);
        }
        return sb.toString();
    }

    static void deserializeIntoStore(String raw, long nowSec) {
        if (raw == null || raw.isEmpty()) return;
        int start = 0;
        int len = raw.length();
        while (start < len) {
            int semi = raw.indexOf(';', start);
            int end = semi >= 0 ? semi : len;
            parseRecord(raw, start, end, nowSec);
            start = end + 1;
        }
        if (ENTRIES.size() > MAX_ENTRIES) {
            pruneOverflow(nowSec);
        }
    }

    private static void parseRecord(String raw, int start, int end, long nowSec) {
        int c1 = raw.indexOf(':', start);
        if (c1 <= start || c1 >= end) return;
        int c2 = raw.indexOf(':', c1 + 1);
        if (c2 <= c1 + 1 || c2 >= end) return;
        try {
            long uid = Long.parseLong(raw.substring(start, c1));
            int epoch = Integer.parseInt(raw.substring(c1 + 1, c2));
            byte src = Byte.parseByte(raw.substring(c2 + 1, end));
            if (uid <= 0L || isTelegramServiceUserId(uid)) return;
            if (epoch <= 0 || epoch > nowSec + FUTURE_SKEW_TOLERANCE_SEC) return;
            if (nowSec - epoch > RETENTION_SEC) return;
            ENTRIES.merge(uid, new Entry(epoch, src),
                    (oldV, newV) -> newV.epochSec > oldV.epochSec ? newV : oldV);
        } catch (NumberFormatException ignored) {
        }
    }

    static void preloadAsync() {
        ensureLoaded(System.currentTimeMillis() / 1000L);
    }

    private static void ensureLoaded(long nowSec) {
        if (!ConfigPreferences.isInitialized()) return;
        if (!LOADED.compareAndSet(false, true)) return;
        Runnable loadTask = () -> {
            try {
                String raw = ConfigPreferences.getString(PREF_KEY);
                deserializeIntoStore(raw, nowSec);
            } catch (Throwable ignored) {
            }
        };
        if (MainThread.isMainThread()) {
            try {
                ExecutorService pool = ModuleStorage.ioPool();
                if (pool != null) {
                    pool.execute(loadTask);
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
        loadTask.run();
    }

    private static void pruneOverflow(long nowSec) {
        List<Map.Entry<Long, Entry>> snapshot = new ArrayList<>(ENTRIES.entrySet());
        for (Map.Entry<Long, Entry> e : snapshot) {
            Entry val = e.getValue();
            if (val == null || nowSec - val.epochSec > RETENTION_SEC) {
                ENTRIES.remove(e.getKey(), val);
            }
        }
        if (ENTRIES.size() <= MAX_ENTRIES) return;
        snapshot = new ArrayList<>(ENTRIES.entrySet());
        snapshot.sort(Comparator.comparingInt(e -> e.getValue().epochSec));
        int toRemove = snapshot.size() - MAX_ENTRIES;
        for (int i = 0; i < toRemove; i++) {
            Map.Entry<Long, Entry> victim = snapshot.get(i);
            ENTRIES.remove(victim.getKey(), victim.getValue());
        }
    }

    private static ScheduledExecutorService getSaveExecutor() {
        ScheduledExecutorService ex = saveExecutor;
        if (ex == null) {
            synchronized (ObservedLastSeenStore.class) {
                ex = saveExecutor;
                if (ex == null) {
                    ex = Executors.newSingleThreadScheduledExecutor(r -> {
                        Thread t = new Thread(r, "tv-lastseen-io");
                        t.setDaemon(true);
                        return t;
                    });
                    saveExecutor = ex;
                }
            }
        }
        return ex;
    }

    private static void scheduleSave(long nowSec) {
        if (!ConfigPreferences.isInitialized()) return;
        if (!SAVE_SCHEDULED.compareAndSet(false, true)) return;
        try {
            getSaveExecutor().schedule(() -> {
                SAVE_SCHEDULED.set(false);
                if (!ConfigPreferences.isInitialized()) return;
                long saveNow = Math.max(nowSec, System.currentTimeMillis() / 1000L);
                try {
                    String payload = serialize(saveNow);
                    if (!payload.equals(lastSavedPayload)) {
                        lastSavedPayload = payload;
                        ConfigPreferences.putString(PREF_KEY, payload);
                    }
                } catch (Throwable ignored) {
                }
            }, SAVE_DEBOUNCE_MS, TimeUnit.MILLISECONDS);
        } catch (Throwable ignored) {
            SAVE_SCHEDULED.set(false);
        }
    }

    static int sizeForTest() {
        return ENTRIES.size();
    }

    static void clearForTest() {
        ENTRIES.clear();
        LOADED.set(false);
        SAVE_SCHEDULED.set(false);
        lastSavedPayload = null;
    }
}
