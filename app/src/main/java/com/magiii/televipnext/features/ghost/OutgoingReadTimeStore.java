package com.magiii.televipnext.features.ghost;

import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.i18n.Translator;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Compact, range-based persistence and lookup store for exact outgoing message read timestamps.
 * <p>
 * Records live outbox read watermarks ({@code prevMaxId < msgId <= maxId -> readAtSec}) as peers
 * read chats in real time, plus exact per-message timestamps harvested from Telegram's own
 * {@code TL_outboxReadDate} responses so they remain available permanently (even past Telegram's
 * 7-day expiry, without Telegram Premium, and when peers hide their Read Time).
 * <p>
 * Pure-Java core: all matching, serialization, eviction, and formatting logic is JVM unit-testable.
 */
public final class OutgoingReadTimeStore {

    public static final byte SOURCE_LIVE = 1;
    public static final byte SOURCE_SERVER = 2;

    static final String PREF_KEY_PREFIX = "ghost_outbox_read_v1_";
    static final int MAX_DIALOGS_PER_ACCOUNT = 512;
    static final int MAX_RANGES_PER_DIALOG = 128;
    private static final long CLOCK_SKEW_TOLERANCE_SEC = 60L;

    private static final Object LOCK = new Object();
    private static final Map<Integer, LinkedHashMap<Long, DialogReadHistory>> ACCOUNTS =
            new ConcurrentHashMap<>();

    public static final class ReadRecord {
        public final int prevKey;
        public final int maxKey;
        public final long readAtSec;
        public final byte source;

        public ReadRecord(int prevKey, int maxKey, long readAtSec, byte source) {
            this.prevKey = prevKey;
            this.maxKey = maxKey;
            this.readAtSec = readAtSec;
            this.source = source;
        }

        public boolean isExactPoint() {
            return prevKey == maxKey - 1;
        }

        public boolean matches(int key) {
            return key > prevKey && key <= maxKey;
        }
    }

    static final class DialogReadHistory {
        int lastKnownOutboxKey;
        final List<ReadRecord> ranges = new ArrayList<>();
    }

    private OutgoingReadTimeStore() {}

    /**
     * Seeds the baseline {@code read_outbox_max_id} for {@code dialogId} without creating any
     * read timestamp entries, so the next live outbox read update knows the exact lower bound.
     */
    public static void seedBaselineIfUnknown(int account, long dialogId, int currentOutboxKey) {
        if (dialogId == 0L || currentOutboxKey <= 0) return;
        synchronized (LOCK) {
            LinkedHashMap<Long, DialogReadHistory> map = getAccountMapLocked(account);
            DialogReadHistory h = map.get(dialogId);
            if (h == null) {
                h = new DialogReadHistory();
                h.lastKnownOutboxKey = currentOutboxKey;
                map.put(dialogId, h);
                trimDialogsLocked(map);
                // Baseline-only entries are intentionally lightweight in memory until a real read event arrives.
                return;
            }
            if (currentOutboxKey > h.lastKnownOutboxKey) {
                h.lastKnownOutboxKey = currentOutboxKey;
            }
        }
    }

    /**
     * Records a live outbox read update (cloud {@code max_id} or secret-chat {@code max_date}).
     *
     * @param knownPrevKey    previous {@code read_outbox_max_id} read from Telegram's dialog before update (0 if unknown)
     * @param prevKeyReliable {@code true} only when {@code knownPrevKey} came from a live in-memory dialog object
     * @param newMaxKey       new {@code max_id} (or {@code max_date} for secret chats)
     * @param readAtSec       Unix epoch seconds when the read update arrived (or secret-chat {@code date})
     * @return {@code true} if a new read range was recorded.
     */
    public static boolean recordLiveOutboxAdvance(
            int account,
            long dialogId,
            int knownPrevKey,
            boolean prevKeyReliable,
            int newMaxKey,
            long readAtSec) {
        if (dialogId == 0L || newMaxKey <= 0 || readAtSec <= 0L) return false;
        synchronized (LOCK) {
            LinkedHashMap<Long, DialogReadHistory> map = getAccountMapLocked(account);
            DialogReadHistory h = map.remove(dialogId);
            if (h == null) {
                h = new DialogReadHistory();
            }

            int trackedPrev = h.lastKnownOutboxKey;
            int prev = Math.max(Math.max(0, knownPrevKey), trackedPrev);
            if (newMaxKey <= prev) {
                map.put(dialogId, h);
                return false;
            }

            // When no baseline is known (e.g. cold process receiving an update for an uncached dialog),
            // tag only the exact top message (newMaxKey - 1, newMaxKey] so historical messages are
            // never stamped with today's timestamp.
            if (prev <= 0 && !prevKeyReliable) {
                prev = newMaxKey - 1;
            }

            h.lastKnownOutboxKey = newMaxKey;
            h.ranges.add(new ReadRecord(prev, newMaxKey, readAtSec, SOURCE_LIVE));
            trimRangesLocked(h);
            map.put(dialogId, h);
            trimDialogsLocked(map);
            saveAccountLocked(account, map);
            return true;
        }
    }

    /**
     * Stores an exact per-message read timestamp returned by Telegram's {@code TL_outboxReadDate}.
     */
    public static boolean recordExactServerReadDate(int account, long dialogId, int msgId, long readAtSec) {
        if (dialogId == 0L || msgId <= 0 || readAtSec <= 0L) return false;
        synchronized (LOCK) {
            LinkedHashMap<Long, DialogReadHistory> map = getAccountMapLocked(account);
            DialogReadHistory h = map.remove(dialogId);
            if (h == null) {
                h = new DialogReadHistory();
            }

            int prev = msgId - 1;
            for (int i = h.ranges.size() - 1; i >= 0; i--) {
                ReadRecord r = h.ranges.get(i);
                if (r.prevKey == prev && r.maxKey == msgId) {
                    if (r.source == SOURCE_SERVER && r.readAtSec == readAtSec) {
                        map.put(dialogId, h);
                        return false;
                    }
                    h.ranges.remove(i);
                }
            }

            if (msgId > h.lastKnownOutboxKey) {
                h.lastKnownOutboxKey = msgId;
            }
            h.ranges.add(new ReadRecord(prev, msgId, readAtSec, SOURCE_SERVER));
            trimRangesLocked(h);
            map.put(dialogId, h);
            trimDialogsLocked(map);
            saveAccountLocked(account, map);
            return true;
        }
    }

    /**
     * Resolves the recorded read timestamp for an outgoing message.
     *
     * @param key       {@code msgId} for cloud chats, or {@code msg.date} for secret chats
     * @param sentAtSec optional message sent timestamp (seconds); used to filter out stale/corrupt ranges
     */
    public static ReadRecord lookup(int account, long dialogId, int key, long sentAtSec) {
        if (dialogId == 0L || key <= 0) return null;
        synchronized (LOCK) {
            LinkedHashMap<Long, DialogReadHistory> map = getAccountMapLocked(account);
            DialogReadHistory h = map.get(dialogId);
            if (h == null || h.ranges.isEmpty()) return null;

            ReadRecord bestServerExact = null;
            ReadRecord bestLiveExact = null;
            ReadRecord bestRange = null;

            for (ReadRecord r : h.ranges) {
                if (!r.matches(key)) continue;
                if (sentAtSec > 0L && r.readAtSec < sentAtSec - CLOCK_SKEW_TOLERANCE_SEC) {
                    continue;
                }
                if (r.isExactPoint()) {
                    if (r.source == SOURCE_SERVER) {
                        bestServerExact = r;
                    } else if (bestLiveExact == null || r.readAtSec < bestLiveExact.readAtSec) {
                        bestLiveExact = r;
                    }
                } else {
                    if (bestRange == null || r.readAtSec < bestRange.readAtSec) {
                        bestRange = r;
                    }
                }
            }

            if (bestServerExact != null) return bestServerExact;
            if (bestLiveExact != null) return bestLiveExact;
            return bestRange;
        }
    }

    // -------------------------------------------------------------------------
    // Formatting helpers (pure Java)
    // -------------------------------------------------------------------------

    public static String formatCompactReadTime(long readAtSec, long nowMs) {
        if (readAtSec <= 0L) return "";
        long readMs = readAtSec * 1000L;
        Calendar nowCal = Calendar.getInstance();
        nowCal.setTimeInMillis(nowMs);
        Calendar readCal = Calendar.getInstance();
        readCal.setTimeInMillis(readMs);

        boolean sameYear = nowCal.get(Calendar.YEAR) == readCal.get(Calendar.YEAR);
        boolean sameDay = sameYear && nowCal.get(Calendar.DAY_OF_YEAR) == readCal.get(Calendar.DAY_OF_YEAR);
        String pattern = sameDay ? "HH:mm:ss" : (sameYear ? "dd/MM HH:mm:ss" : "yyyy-MM-dd HH:mm:ss");
        return new SimpleDateFormat(pattern, Translator.getCurrentLocale()).format(new Date(readMs));
    }

    public static String formatFullTimestamp(long epochSec) {
        if (epochSec <= 0L) return "";
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Translator.getCurrentLocale())
                .format(new Date(epochSec * 1000L));
    }

    public static String formatReadDelta(long sentAtSec, long readAtSec) {
        if (sentAtSec <= 0L || readAtSec <= 0L || readAtSec < sentAtSec) return "";
        long diff = readAtSec - sentAtSec;
        if (diff < 60L) {
            return diff + "s";
        }
        if (diff < 3600L) {
            long m = diff / 60L;
            long s = diff % 60L;
            return s == 0L ? (m + "m") : (m + "m " + s + "s");
        }
        if (diff < 86400L) {
            long h = diff / 3600L;
            long m = (diff % 3600L) / 60L;
            return m == 0L ? (h + "h") : (h + "h " + m + "m");
        }
        long d = diff / 86400L;
        long h = (diff % 86400L) / 3600L;
        return h == 0L ? (d + "d") : (d + "d " + h + "h");
    }

    // -------------------------------------------------------------------------
    // Serialization & bounded persistence
    // -------------------------------------------------------------------------

    static String serializeAccount(Map<Long, DialogReadHistory> map) {
        if (map == null || map.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(map.size() * 48);
        for (Map.Entry<Long, DialogReadHistory> e : map.entrySet()) {
            Long did = e.getKey();
            DialogReadHistory h = e.getValue();
            if (did == null || did == 0L || h == null || h.ranges.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(did).append(':').append(Math.max(0, h.lastKnownOutboxKey)).append(':');
            for (int i = 0; i < h.ranges.size(); i++) {
                ReadRecord r = h.ranges.get(i);
                if (i > 0) sb.append(';');
                sb.append(r.prevKey).append(',')
                        .append(r.maxKey).append(',')
                        .append(r.readAtSec).append(',')
                        .append(r.source);
            }
        }
        return sb.toString();
    }

    static LinkedHashMap<Long, DialogReadHistory> parseAccount(String raw) {
        LinkedHashMap<Long, DialogReadHistory> out = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) return out;
        String[] lines = raw.split("\n");
        for (String line : lines) {
            if (line == null || line.isEmpty()) continue;
            String[] cols = line.split(":", 3);
            if (cols.length < 3) continue;
            try {
                long did = Long.parseLong(cols[0].trim());
                if (did == 0L) continue;
                int lastKey = Math.max(0, Integer.parseInt(cols[1].trim()));
                DialogReadHistory h = new DialogReadHistory();
                h.lastKnownOutboxKey = lastKey;
                String[] rangeParts = cols[2].split(";");
                for (String rp : rangeParts) {
                    if (rp == null || rp.isEmpty()) continue;
                    String[] f = rp.split(",");
                    if (f.length < 3) continue;
                    int prev = Integer.parseInt(f[0].trim());
                    int max = Integer.parseInt(f[1].trim());
                    long sec = Long.parseLong(f[2].trim());
                    byte src = f.length >= 4 ? (byte) Integer.parseInt(f[3].trim()) : SOURCE_LIVE;
                    if (max > prev && max > 0 && sec > 0L) {
                        h.ranges.add(new ReadRecord(prev, max, sec, src));
                        if (max > h.lastKnownOutboxKey) {
                            h.lastKnownOutboxKey = max;
                        }
                    }
                }
                if (!h.ranges.isEmpty()) {
                    trimRangesLocked(h);
                    out.put(did, h);
                }
            } catch (NumberFormatException ignored) {}
        }
        trimDialogsLocked(out);
        return out;
    }

    private static LinkedHashMap<Long, DialogReadHistory> getAccountMapLocked(int account) {
        LinkedHashMap<Long, DialogReadHistory> map = ACCOUNTS.get(account);
        if (map != null) return map;
        String raw = ConfigPreferences.isInitialized()
                ? ConfigPreferences.getString(PREF_KEY_PREFIX + account)
                : null;
        map = parseAccount(raw);
        ACCOUNTS.put(account, map);
        return map;
    }

    private static final long SAVE_DEBOUNCE_MS = 400L;
    private static final java.util.Set<Integer> DIRTY_ACCOUNTS = new java.util.HashSet<>();
    private static boolean saveScheduled = false;

    private static void saveAccountLocked(int account, LinkedHashMap<Long, DialogReadHistory> map) {
        if (!ConfigPreferences.isInitialized()) return;
        android.os.Handler h = null;
        try {
            h = com.magiii.televipnext.core.utils.ModuleStorage.getStorage();
        } catch (Throwable ignored) {}
        if (h == null) {
            ConfigPreferences.putString(PREF_KEY_PREFIX + account, serializeAccount(map));
            return;
        }
        DIRTY_ACCOUNTS.add(account);
        if (!saveScheduled) {
            saveScheduled = true;
            h.postDelayed(OutgoingReadTimeStore::flushDirtyAccounts, SAVE_DEBOUNCE_MS);
        }
    }

    private static void flushDirtyAccounts() {
        List<Map.Entry<Integer, String>> payloads = new ArrayList<>();
        synchronized (LOCK) {
            saveScheduled = false;
            if (DIRTY_ACCOUNTS.isEmpty()) return;
            for (Integer acc : DIRTY_ACCOUNTS) {
                LinkedHashMap<Long, DialogReadHistory> m = ACCOUNTS.get(acc);
                if (m != null) {
                    payloads.add(new java.util.AbstractMap.SimpleEntry<>(acc, serializeAccount(m)));
                }
            }
            DIRTY_ACCOUNTS.clear();
        }
        if (!ConfigPreferences.isInitialized()) return;
        for (Map.Entry<Integer, String> e : payloads) {
            ConfigPreferences.putString(PREF_KEY_PREFIX + e.getKey(), e.getValue());
        }
    }

    private static void trimRangesLocked(DialogReadHistory h) {
        while (h.ranges.size() > MAX_RANGES_PER_DIALOG) {
            h.ranges.remove(0);
        }
    }

    private static void trimDialogsLocked(LinkedHashMap<Long, DialogReadHistory> map) {
        while (map.size() > MAX_DIALOGS_PER_ACCOUNT) {
            Iterator<Long> it = map.keySet().iterator();
            if (!it.hasNext()) break;
            it.next();
            it.remove();
        }
    }

    static void resetForTest() {
        synchronized (LOCK) {
            ACCOUNTS.clear();
        }
    }
}
