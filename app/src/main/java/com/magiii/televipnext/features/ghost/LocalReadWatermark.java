package com.magiii.televipnext.features.ghost;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteCursor;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteDatabase;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLitePreparedStatement;
import com.magiii.televipnext.telegram.virtuals.messenger.DispatchQueue;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.pipelines.UpdateArrayPipeline;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import com.magiii.televipnext.core.utils.MainThread;
/**
 * Preserves local read positions ({@code read_inbox_max_id}) and unread counts for dialogs
 * read while Ghost Mode's Hide Seen is active, preventing server sync responses
 * ({@code getDialogs}, {@code getPinnedDialogs}, {@code getPeerDialogs},
 * {@code getChannelDifference}, {@code getFullChannel}) and stale cross-device read updates
 * ({@code TL_updateReadHistoryInbox}, {@code TL_updateReadChannelInbox}) from dragging
 * this client back to an older server read position.
 */
public final class LocalReadWatermark {

    private static final String PREF_KEY_PREFIX = "ghost_local_read_wm_";
    static final int MAX_ENTRIES_PER_ACCOUNT = 1024;
    static final int MAX_VALID_MSG_ID = Integer.MAX_VALUE - 1000;
    private static final int MSG_FLAG_OUT = 2;
    private static final long PENDING_PRE_CLEAR_TTL_MS = 5_000L;
    private static final int MAX_PENDING_PRE_CLEAR = 32;

    private static final Object LOCK = new Object();
    private static final Map<Integer, Map<Long, WatermarkEntry>> CACHE = new ConcurrentHashMap<>();
    private static final Map<String, int[]> LAST_SERVER_SUBCOUNTERS =
            Collections.synchronizedMap(new LinkedHashMap<String, int[]>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, int[]> eldest) {
                    return size() > MAX_ENTRIES_PER_ACCOUNT;
                }
            });
    private static final Map<String, Boolean> COUNTED_MENTION_MIDS =
            Collections.synchronizedMap(new LinkedHashMap<String, Boolean>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                    return size() > MAX_ENTRIES_PER_ACCOUNT;
                }
            });
    private static final Map<String, PendingSubCounterClear> PENDING_PRE_CLEAR = new ConcurrentHashMap<>();
    private static final Map<Object, Boolean> RECONCILED_DIALOG_INSTANCES =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static volatile boolean loaded = false;
    private static volatile int cachedDialogsNeedReloadId = Integer.MIN_VALUE;

    private static final class PendingSubCounterClear {
        final int preClearCount;
        final boolean dialogFound;
        final long capturedAtMs;

        PendingSubCounterClear(int preClearCount, boolean dialogFound, long capturedAtMs) {
            this.preClearCount = preClearCount;
            this.dialogFound = dialogFound;
            this.capturedAtMs = capturedAtMs;
        }
    }

    static final class WatermarkEntry {
        int readMaxId;
        int clearedMentionsAtId;
        int clearedMentionsCount;
        int clearedReactionsAtId;
        int clearedReactionsCount;
        int clearedPollVotesAtId;
        int clearedPollVotesCount;
        int lastKnownTopId;
        int cachedServerReadId;
        int cachedReadMaxId;
        int cachedLocallyReadCount = -1;
        long updatedAtMs;

        boolean isEmpty() {
            return readMaxId <= 0
                    && clearedMentionsAtId <= 0
                    && clearedMentionsCount <= 0
                    && clearedReactionsAtId <= 0
                    && clearedReactionsCount <= 0
                    && clearedPollVotesAtId <= 0
                    && clearedPollVotesCount <= 0;
        }
    }

    static final class DialogReconcileResult {
        final boolean modified;
        final boolean pruned;
        final int newReadInboxMaxId;
        final int newUnreadCount;
        final int newUnreadMentions;
        final int newUnreadReactions;
        final int newUnreadPollVotes;
        final boolean needsAsyncUnreadRefinement;

        DialogReconcileResult(
                boolean modified,
                boolean pruned,
                int newReadInboxMaxId,
                int newUnreadCount,
                int newUnreadMentions,
                int newUnreadReactions,
                int newUnreadPollVotes,
                boolean needsAsyncUnreadRefinement) {
            this.modified = modified;
            this.pruned = pruned;
            this.newReadInboxMaxId = newReadInboxMaxId;
            this.newUnreadCount = newUnreadCount;
            this.newUnreadMentions = newUnreadMentions;
            this.newUnreadReactions = newUnreadReactions;
            this.newUnreadPollVotes = newUnreadPollVotes;
            this.needsAsyncUnreadRefinement = needsAsyncUnreadRefinement;
        }
    }

    static final class ReadUpdateReconcileResult {
        final boolean modified;
        final boolean pruned;
        final int newMaxId;
        final int newStillUnreadCount;

        ReadUpdateReconcileResult(boolean modified, boolean pruned, int newMaxId, int newStillUnreadCount) {
            this.modified = modified;
            this.pruned = pruned;
            this.newMaxId = newMaxId;
            this.newStillUnreadCount = newStillUnreadCount;
        }
    }

    private LocalReadWatermark() {}

    public static void init() {
        if (loaded) return;
        loaded = true;
        try {
            hookMarkSubCountersAsRead();
            hookMessagesStoragePutDialogs();
            hookProcessUpdateArray();
            scheduleStartupRepair();
        } catch (Throwable t) {
            loaded = false;
            Logger.e(t);
        }
    }

    // -------------------------------------------------------------------------
    // Pure logic helpers (JVM unit-tested)
    // -------------------------------------------------------------------------

    static boolean isDialogScopeHidden(int account, long dialogId) {
        if (dialogId == 0L || GhostPeerResolver.isEncryptedDialog(dialogId)) return false;
        return GhostPolicy.shouldHideRead(account, dialogId);
    }

    static boolean isReadWatermarkActiveForDialog(int account, long dialogId) {
        if (dialogId == 0L || GhostPeerResolver.isEncryptedDialog(dialogId)) return false;
        long selfId = GhostRpcClassifier.resolveSelfUserId(account);
        if (dialogId > 0L && selfId > 0L && dialogId == selfId) {
            return GhostPolicy.shouldHideOnlineSavedMessages();
        }
        return GhostPolicy.shouldHideRead(account, dialogId);
    }

    static boolean isSubCounterWatermarkActiveForDialog() {
        return GhostPolicy.shouldHideOnlineReadBadges();
    }

    static String serializeEntries(Map<Long, WatermarkEntry> entries) {
        if (entries == null || entries.isEmpty()) return "";
        List<Map.Entry<Long, WatermarkEntry>> valid = new ArrayList<>();
        for (Map.Entry<Long, WatermarkEntry> e : entries.entrySet()) {
            Long did = e.getKey();
            WatermarkEntry wm = e.getValue();
            if (did == null || did == 0L || wm == null || wm.isEmpty()) continue;
            valid.add(e);
        }
        if (valid.isEmpty()) return "";
        if (valid.size() > MAX_ENTRIES_PER_ACCOUNT) {
            valid.sort(Comparator.comparingLong((Map.Entry<Long, WatermarkEntry> e) -> e.getValue().updatedAtMs)
                    .reversed());
            valid = valid.subList(0, MAX_ENTRIES_PER_ACCOUNT);
        }
        StringBuilder sb = new StringBuilder(valid.size() * 32);
        for (Map.Entry<Long, WatermarkEntry> e : valid) {
            WatermarkEntry wm = e.getValue();
            if (sb.length() > 0) sb.append(';');
            sb.append(e.getKey()).append(':')
                    .append(Math.max(0, wm.readMaxId)).append(':')
                    .append(Math.max(0, wm.clearedMentionsAtId)).append(':')
                    .append(Math.max(0, wm.clearedReactionsAtId)).append(':')
                    .append(Math.max(0, wm.clearedPollVotesAtId)).append(':')
                    .append(Math.max(0, wm.lastKnownTopId)).append(':')
                    .append(Math.max(0L, wm.updatedAtMs)).append(':')
                    .append(Math.max(0, wm.clearedReactionsCount)).append(':')
                    .append(Math.max(0, wm.clearedMentionsCount)).append(':')
                    .append(Math.max(0, wm.clearedPollVotesCount));
        }
        return sb.toString();
    }

    static Map<Long, WatermarkEntry> parseEntries(String raw) {
        Map<Long, WatermarkEntry> out = new HashMap<>();
        if (raw == null || raw.isEmpty()) return out;
        String[] rows = raw.split(";");
        for (String row : rows) {
            if (row == null || row.isEmpty()) continue;
            String[] p = row.split(":");
            if (p.length < 2) continue;
            try {
                long did = Long.parseLong(p[0].trim());
                if (did == 0L || GhostPeerResolver.isEncryptedDialog(did)) continue;
                WatermarkEntry wm = new WatermarkEntry();
                wm.readMaxId = parseNonNegInt(p, 1);
                wm.clearedMentionsAtId = parseNonNegInt(p, 2);
                wm.clearedReactionsAtId = parseNonNegInt(p, 3);
                wm.clearedPollVotesAtId = parseNonNegInt(p, 4);
                wm.lastKnownTopId = parseNonNegInt(p, 5);
                wm.updatedAtMs = parseNonNegLong(p, 6);
                wm.clearedReactionsCount = parseNonNegInt(p, 7);
                wm.clearedMentionsCount = parseNonNegInt(p, 8);
                wm.clearedPollVotesCount = parseNonNegInt(p, 9);
                if (!wm.isEmpty()) {
                    out.put(did, wm);
                }
            } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    private static int parseNonNegInt(String[] parts, int idx) {
        if (idx >= parts.length) return 0;
        try {
            return Math.max(0, Integer.parseInt(parts[idx].trim()));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static long parseNonNegLong(String[] parts, int idx) {
        if (idx >= parts.length) return 0L;
        try {
            return Math.max(0L, Long.parseLong(parts[idx].trim()));
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    static DialogReconcileResult reconcileDialogState(
            WatermarkEntry wm,
            int serverReadId,
            int serverTopId,
            int serverUnread,
            int serverMentions,
            int serverReactions,
            int serverPollVotes,
            boolean allowPrune,
            Boolean topMsgOutgoing,
            int exactNewUnreadFromResponse) {
        return reconcileDialogState(
                wm, serverReadId, serverTopId, serverUnread,
                serverMentions, serverReactions, serverPollVotes,
                allowPrune, topMsgOutgoing, exactNewUnreadFromResponse,
                true, true);
    }

    static DialogReconcileResult reconcileDialogState(
            WatermarkEntry wm,
            int serverReadId,
            int serverTopId,
            int serverUnread,
            int serverMentions,
            int serverReactions,
            int serverPollVotes,
            boolean allowPrune,
            Boolean topMsgOutgoing,
            int exactNewUnreadFromResponse,
            boolean applyReadWatermark,
            boolean applySubCounterWatermark) {
        if (wm == null) {
            return new DialogReconcileResult(false, false,
                    serverReadId, serverUnread, serverMentions, serverReactions, serverPollVotes, false);
        }
        if (serverTopId > wm.lastKnownTopId) {
            wm.lastKnownTopId = serverTopId;
        }

        int outRead = serverReadId;
        int outUnread = serverUnread;
        int outMentions = serverMentions;
        int outReactions = serverReactions;
        int outPolls = serverPollVotes;
        boolean modified = false;
        boolean pruned = false;
        boolean needsAsync = false;

        if (applyReadWatermark && wm.readMaxId > 0) {
            if (allowPrune && serverReadId >= wm.readMaxId) {
                wm.readMaxId = 0;
                wm.cachedServerReadId = 0;
                wm.cachedReadMaxId = 0;
                wm.cachedLocallyReadCount = -1;
                pruned = true;
            } else if (wm.readMaxId > serverReadId) {
                outRead = wm.readMaxId;
                modified = true;
                if (serverUnread <= 0 || (serverTopId > 0 && serverTopId <= wm.readMaxId)) {
                    if (outUnread != 0) {
                        outUnread = 0;
                        modified = true;
                    }
                } else {
                    int minFloor = Boolean.TRUE.equals(topMsgOutgoing) ? 0 : 1;
                    if (exactNewUnreadFromResponse >= 0) {
                        int exact = Math.min(serverUnread, Math.max(minFloor, exactNewUnreadFromResponse));
                        if (outUnread != exact) {
                            outUnread = exact;
                            modified = true;
                        }
                    } else if (wm.cachedServerReadId == serverReadId
                            && wm.cachedReadMaxId == wm.readMaxId
                            && wm.cachedLocallyReadCount >= 0) {
                        int exact = Math.min(serverUnread, Math.max(minFloor, serverUnread - wm.cachedLocallyReadCount));
                        if (outUnread != exact) {
                            outUnread = exact;
                            modified = true;
                        }
                    } else if (serverTopId > wm.readMaxId) {
                        long diff = (long) serverTopId - (long) wm.readMaxId;
                        int upper = diff > Integer.MAX_VALUE ? serverUnread : (int) diff;
                        int est = Math.min(serverUnread, Math.max(minFloor, upper));
                        if (outUnread != est) {
                            outUnread = est;
                            modified = true;
                        }
                        needsAsync = true;
                    }
                }
            }
        }

        if (applySubCounterWatermark || applyReadWatermark) {
            SubCounterReconcile mr = reconcileSubCounter(
                    wm.clearedMentionsAtId, wm.clearedMentionsCount, serverMentions, serverTopId, allowPrune);
            if (mr.touched) {
                wm.clearedMentionsAtId = mr.nextAtId;
                wm.clearedMentionsCount = mr.nextCount;
                outMentions = mr.outCount;
                modified |= mr.modified;
                pruned |= mr.pruned;
            }
        }
        if (applySubCounterWatermark) {
            SubCounterReconcile rr = reconcileSubCounter(
                    wm.clearedReactionsAtId, wm.clearedReactionsCount, serverReactions, serverTopId, allowPrune);
            if (rr.touched) {
                wm.clearedReactionsAtId = rr.nextAtId;
                wm.clearedReactionsCount = rr.nextCount;
                outReactions = rr.outCount;
                modified |= rr.modified;
                pruned |= rr.pruned;
            }
            SubCounterReconcile pr = reconcileSubCounter(
                    wm.clearedPollVotesAtId, wm.clearedPollVotesCount, serverPollVotes, serverTopId, allowPrune);
            if (pr.touched) {
                wm.clearedPollVotesAtId = pr.nextAtId;
                wm.clearedPollVotesCount = pr.nextCount;
                outPolls = pr.outCount;
                modified |= pr.modified;
                pruned |= pr.pruned;
            }
        }

        return new DialogReconcileResult(
                modified, pruned, outRead, outUnread, outMentions, outReactions, outPolls, needsAsync);
    }

    private static final class SubCounterReconcile {
        final boolean touched;
        final boolean modified;
        final boolean pruned;
        final int outCount;
        final int nextAtId;
        final int nextCount;

        SubCounterReconcile(boolean touched, boolean modified, boolean pruned, int outCount, int nextAtId, int nextCount) {
            this.touched = touched;
            this.modified = modified;
            this.pruned = pruned;
            this.outCount = outCount;
            this.nextAtId = nextAtId;
            this.nextCount = nextCount;
        }
    }

    private static SubCounterReconcile reconcileSubCounter(
            int clearedAtId, int clearedCount, int serverCount, int serverTopId, boolean allowPrune) {
        if (clearedAtId <= 0 && clearedCount <= 0) {
            return new SubCounterReconcile(false, false, false, serverCount, clearedAtId, clearedCount);
        }
        if (allowPrune && serverCount <= 0) {
            return new SubCounterReconcile(true, false, true, 0, 0, 0);
        }
        if (serverCount > 0) {
            if (clearedCount > 0) {
                int remaining = Math.max(0, serverCount - clearedCount);
                return new SubCounterReconcile(true, remaining != serverCount, false, remaining, clearedAtId, clearedCount);
            }
            if (clearedAtId > 0 && serverTopId > 0 && serverTopId <= clearedAtId) {
                return new SubCounterReconcile(true, true, true, 0, clearedAtId, serverCount);
            }
        }
        return new SubCounterReconcile(false, false, false, serverCount, clearedAtId, clearedCount);
    }

    static ReadUpdateReconcileResult reconcileReadUpdate(
            WatermarkEntry wm,
            int updateMaxId,
            int updateStillUnread,
            int currentLocalUnread) {
        if (wm == null || wm.readMaxId <= 0) {
            return new ReadUpdateReconcileResult(false, false, updateMaxId, updateStillUnread);
        }
        // Strictly greater means another device genuinely read past our local watermark.
        // Equality can come from our own patched dialog feeding reloadDialogsReadValue/loadFullChat.
        if (updateMaxId > wm.readMaxId) {
            wm.readMaxId = 0;
            wm.cachedServerReadId = 0;
            wm.cachedReadMaxId = 0;
            wm.cachedLocallyReadCount = -1;
            return new ReadUpdateReconcileResult(false, true, updateMaxId, updateStillUnread);
        }
        if (updateMaxId < wm.readMaxId) {
            int newStill = updateStillUnread;
            if (updateStillUnread > 0) {
                if (currentLocalUnread >= 0) {
                    newStill = Math.min(updateStillUnread, currentLocalUnread);
                } else if (wm.lastKnownTopId > 0 && wm.lastKnownTopId <= wm.readMaxId) {
                    newStill = 0;
                } else if (wm.cachedServerReadId == updateMaxId
                        && wm.cachedReadMaxId == wm.readMaxId
                        && wm.cachedLocallyReadCount >= 0) {
                    newStill = Math.max(0, updateStillUnread - wm.cachedLocallyReadCount);
                }
            }
            return new ReadUpdateReconcileResult(true, false, wm.readMaxId, newStill);
        }
        return new ReadUpdateReconcileResult(false, false, updateMaxId, updateStillUnread);
    }

    // -------------------------------------------------------------------------
    // Storage management
    // -------------------------------------------------------------------------

    static void recordLocalRead(int account, long dialogId, int maxId) {
        if (dialogId == 0L || GhostPeerResolver.isEncryptedDialog(dialogId) || maxId <= 0 || maxId >= MAX_VALID_MSG_ID) {
            return;
        }
        synchronized (LOCK) {
            Map<Long, WatermarkEntry> map = getAccountMapLocked(account);
            WatermarkEntry wm = map.get(dialogId);
            if (wm == null) {
                wm = new WatermarkEntry();
                map.put(dialogId, wm);
            }
            boolean changed = false;
            if (maxId > wm.readMaxId) {
                wm.readMaxId = maxId;
                wm.cachedLocallyReadCount = -1;
                changed = true;
            }
            if (maxId > wm.lastKnownTopId) {
                wm.lastKnownTopId = maxId;
            }
            if (changed) {
                wm.updatedAtMs = System.currentTimeMillis();
                trimAndSaveLocked(account, map);
            }
        }
    }

    static int computeNextClearedSubCounterCount(
            int prevClearedCount,
            int preClearInMemDelta,
            boolean preClearDeltaCaptured,
            int currentInMemCount,
            int knownServerCount) {
        int prev = Math.max(0, prevClearedCount);
        int server = Math.max(0, knownServerCount);
        if (preClearDeltaCaptured) {
            return Math.max(prev + Math.max(0, preClearInMemDelta), server);
        }
        int observed = Math.max(Math.max(0, currentInMemCount), server);
        int next = Math.max(prev, observed);
        return next > 0 ? next : 1;
    }

    static void recordClearedSubCounter(int account, long dialogId, int atMsgId, int kind) {
        recordClearedSubCounter(account, dialogId, atMsgId, kind, 0, false, 0, 0);
    }

    static void recordClearedSubCounter(int account, long dialogId, int atMsgId, int kind, int clearedCount) {
        recordClearedSubCounter(account, dialogId, atMsgId, kind, 0, false, Math.max(0, clearedCount), Math.max(0, clearedCount));
    }

    static void recordClearedSubCounter(
            int account,
            long dialogId,
            int atMsgId,
            int kind,
            int preClearInMemDelta,
            boolean preClearDeltaCaptured,
            int currentInMemCount,
            int knownServerCount) {
        if (dialogId == 0L || GhostPeerResolver.isEncryptedDialog(dialogId) || atMsgId <= 0 || atMsgId >= MAX_VALID_MSG_ID) {
            return;
        }
        synchronized (LOCK) {
            Map<Long, WatermarkEntry> map = getAccountMapLocked(account);
            WatermarkEntry wm = map.get(dialogId);
            if (wm == null) {
                wm = new WatermarkEntry();
                map.put(dialogId, wm);
            }
            boolean changed = false;
            if (kind == 1) {
                if (atMsgId > wm.clearedMentionsAtId) {
                    wm.clearedMentionsAtId = atMsgId;
                    changed = true;
                }
                int nextCount = computeNextClearedSubCounterCount(
                        wm.clearedMentionsCount, preClearInMemDelta, preClearDeltaCaptured, currentInMemCount, knownServerCount);
                if (nextCount > wm.clearedMentionsCount) {
                    wm.clearedMentionsCount = nextCount;
                    changed = true;
                }
            } else if (kind == 2) {
                if (atMsgId > wm.clearedReactionsAtId) {
                    wm.clearedReactionsAtId = atMsgId;
                    changed = true;
                }
                int nextCount = computeNextClearedSubCounterCount(
                        wm.clearedReactionsCount, preClearInMemDelta, preClearDeltaCaptured, currentInMemCount, knownServerCount);
                if (nextCount > wm.clearedReactionsCount) {
                    wm.clearedReactionsCount = nextCount;
                    changed = true;
                }
            } else if (kind == 3) {
                if (atMsgId > wm.clearedPollVotesAtId) {
                    wm.clearedPollVotesAtId = atMsgId;
                    changed = true;
                }
                int nextCount = computeNextClearedSubCounterCount(
                        wm.clearedPollVotesCount, preClearInMemDelta, preClearDeltaCaptured, currentInMemCount, knownServerCount);
                if (nextCount > wm.clearedPollVotesCount) {
                    wm.clearedPollVotesCount = nextCount;
                    changed = true;
                }
            }
            if (changed) {
                wm.updatedAtMs = System.currentTimeMillis();
                trimAndSaveLocked(account, map);
            }
        }
    }

    static void recordClearedMentionsFromContentRead(
            int account,
            long dialogId,
            int mentionHits,
            boolean allClearedLocally,
            int topMsgId,
            int knownServerMentions) {
        if (dialogId == 0L || GhostPeerResolver.isEncryptedDialog(dialogId) || mentionHits <= 0) {
            return;
        }
        synchronized (LOCK) {
            Map<Long, WatermarkEntry> map = getAccountMapLocked(account);
            WatermarkEntry wm = map.get(dialogId);
            if (wm == null) {
                wm = new WatermarkEntry();
                map.put(dialogId, wm);
            }
            boolean changed = false;
            int nextCount = wm.clearedMentionsCount + mentionHits;
            if (allClearedLocally && knownServerMentions > nextCount) {
                nextCount = knownServerMentions;
            }
            if (nextCount > wm.clearedMentionsCount) {
                wm.clearedMentionsCount = nextCount;
                changed = true;
            }
            if (allClearedLocally && topMsgId > 0 && topMsgId < MAX_VALID_MSG_ID && topMsgId > wm.clearedMentionsAtId) {
                wm.clearedMentionsAtId = topMsgId;
                changed = true;
            }
            if (topMsgId > 0 && topMsgId < MAX_VALID_MSG_ID && topMsgId > wm.lastKnownTopId) {
                wm.lastKnownTopId = topMsgId;
            }
            if (changed) {
                wm.updatedAtMs = System.currentTimeMillis();
                trimAndSaveLocked(account, map);
            }
        }
    }

    public static void onServerCaughtUp(int account, long dialogId, int serverMaxId) {
        if (dialogId == 0L || serverMaxId <= 0) return;
        synchronized (LOCK) {
            Map<Long, WatermarkEntry> map = getAccountMapLocked(account);
            WatermarkEntry wm = map.get(dialogId);
            if (wm == null) return;
            boolean changed = false;
            if (wm.readMaxId > 0 && serverMaxId >= wm.readMaxId) {
                wm.readMaxId = 0;
                wm.cachedServerReadId = 0;
                wm.cachedReadMaxId = 0;
                wm.cachedLocallyReadCount = -1;
                changed = true;
            }
            if (wm.isEmpty()) {
                map.remove(dialogId);
                changed = true;
            }
            if (changed) {
                trimAndSaveLocked(account, map);
            }
        }
    }

    public static void removeWatermark(int account, long dialogId) {
        if (dialogId == 0L) return;
        clearPendingPreClearForDialog(account, dialogId);
        synchronized (LOCK) {
            Map<Long, WatermarkEntry> map = getAccountMapLocked(account);
            if (map.remove(dialogId) != null) {
                trimAndSaveLocked(account, map);
            }
        }
    }

    public static void removeWatermarkAllAccounts(long dialogId) {
        if (dialogId == 0L) return;
        clearPendingPreClearForDialogAllAccounts(dialogId);
        synchronized (LOCK) {
            for (Map.Entry<Integer, Map<Long, WatermarkEntry>> e : CACHE.entrySet()) {
                if (e.getValue() != null && e.getValue().remove(dialogId) != null) {
                    trimAndSaveLocked(e.getKey(), e.getValue());
                }
            }
        }
    }

    private static void clearPendingPreClearForDialog(int account, long dialogId) {
        String prefix = account + ":" + dialogId + ":";
        PENDING_PRE_CLEAR.remove(prefix + "1");
        PENDING_PRE_CLEAR.remove(prefix + "2");
        PENDING_PRE_CLEAR.remove(prefix + "3");
    }

    private static void clearPendingPreClearForDialogAllAccounts(long dialogId) {
        String mid = ":" + dialogId + ":";
        PENDING_PRE_CLEAR.keySet().removeIf(k -> k.contains(mid));
    }

    public static int getRecordedReadMaxId(int account, long dialogId) {
        if (dialogId == 0L) return 0;
        synchronized (LOCK) {
            WatermarkEntry wm = getAccountMapLocked(account).get(dialogId);
            return wm != null ? wm.readMaxId : 0;
        }
    }

    public static int getClearedSubCounterMask(int account, long dialogId) {
        if (dialogId == 0L) return 0;
        synchronized (LOCK) {
            WatermarkEntry wm = getAccountMapLocked(account).get(dialogId);
            if (wm == null) return 0;
            int mask = 0;
            if (wm.clearedMentionsAtId > 0 || wm.clearedMentionsCount > 0) mask |= 1;
            if (wm.clearedReactionsAtId > 0 || wm.clearedReactionsCount > 0) mask |= 2;
            if (wm.clearedPollVotesAtId > 0 || wm.clearedPollVotesCount > 0) mask |= 4;
            return mask;
        }
    }

    static WatermarkEntry getWatermarkSnapshot(int account, long dialogId) {
        synchronized (LOCK) {
            return getAccountMapLocked(account).get(dialogId);
        }
    }

    static void clearCacheForTest() {
        synchronized (LOCK) {
            CACHE.clear();
            LAST_SERVER_SUBCOUNTERS.clear();
            COUNTED_MENTION_MIDS.clear();
            PENDING_PRE_CLEAR.clear();
            RECONCILED_DIALOG_INSTANCES.clear();
        }
    }

    private static Map<Long, WatermarkEntry> getAccountMapLocked(int account) {
        Map<Long, WatermarkEntry> map = CACHE.get(account);
        if (map != null) return map;
        String raw = ConfigPreferences.isInitialized()
                ? ConfigPreferences.getString(PREF_KEY_PREFIX + account)
                : "";
        map = parseEntries(raw);
        CACHE.put(account, map);
        return map;
    }

    private static final long SAVE_DEBOUNCE_MS = 400L;
    private static final java.util.Set<Integer> DIRTY_ACCOUNTS = new java.util.HashSet<>();
    private static boolean saveScheduled = false;

    private static void trimAndSaveLocked(int account, Map<Long, WatermarkEntry> map) {
        if (map.size() > MAX_ENTRIES_PER_ACCOUNT) {
            List<Map.Entry<Long, WatermarkEntry>> list = new ArrayList<>(map.entrySet());
            list.sort(Comparator.comparingLong((Map.Entry<Long, WatermarkEntry> e) -> e.getValue().updatedAtMs));
            int toRemove = map.size() - MAX_ENTRIES_PER_ACCOUNT;
            for (int i = 0; i < toRemove && i < list.size(); i++) {
                map.remove(list.get(i).getKey());
            }
        }
        if (!ConfigPreferences.isInitialized()) return;
        android.os.Handler h = null;
        try {
            h = com.magiii.televipnext.core.utils.ModuleStorage.getStorage();
        } catch (Throwable ignored) {}
        if (h == null) {
            ConfigPreferences.putString(PREF_KEY_PREFIX + account, serializeEntries(map));
            return;
        }
        DIRTY_ACCOUNTS.add(account);
        if (!saveScheduled) {
            saveScheduled = true;
            h.postDelayed(LocalReadWatermark::flushDirtyAccounts, SAVE_DEBOUNCE_MS);
        }
    }

    private static void flushDirtyAccounts() {
        List<Map.Entry<Integer, String>> payloads = new ArrayList<>();
        synchronized (LOCK) {
            saveScheduled = false;
            if (DIRTY_ACCOUNTS.isEmpty()) return;
            for (Integer acc : DIRTY_ACCOUNTS) {
                Map<Long, WatermarkEntry> m = CACHE.get(acc);
                if (m != null) {
                    payloads.add(new java.util.AbstractMap.SimpleEntry<>(acc, serializeEntries(m)));
                }
            }
            DIRTY_ACCOUNTS.clear();
        }
        if (!ConfigPreferences.isInitialized()) return;
        for (Map.Entry<Integer, String> e : payloads) {
            ConfigPreferences.putString(PREF_KEY_PREFIX + e.getKey(), e.getValue());
        }
    }

    // -------------------------------------------------------------------------
    // Outbound RPC interception (called from GhostMode)
    // -------------------------------------------------------------------------

    static void recordBlockedRead(int account, GhostRpcClassifier.RpcInfo info) {
        if (info == null || info.dialogId == 0L || GhostPeerResolver.isEncryptedDialog(info.dialogId)) return;
        try {
            if (info.kind == GhostRpcClassifier.Kind.READ_HISTORY
                    || info.kind == GhostRpcClassifier.Kind.READ_SAVED_HISTORY) {
                recordReadOrResolveTop(account, info.dialogId, info.maxId);
            } else if (info.kind == GhostRpcClassifier.Kind.READ_CONTENTS) {
                recordBlockedContentRead(account, info.dialogId, info.contentMessageIds);
            } else if (info.kind == GhostRpcClassifier.Kind.READ_SUBCOUNTER && info.subCounterKind > 0) {
                final int finalKind = info.subCounterKind;
                PendingSubCounterClear pending = PENDING_PRE_CLEAR.remove(account + ":" + info.dialogId + ":" + finalKind);
                final boolean captured = pending != null
                        && pending.dialogFound
                        && (System.currentTimeMillis() - pending.capturedAtMs) <= PENDING_PRE_CLEAR_TTL_MS;
                final int preClearDelta = captured ? pending.preClearCount : 0;
                final int curInMem;
                final int knownServer;
                if (finalKind == 1) {
                    curInMem = getInMemoryDialogUnreadMentions(account, info.dialogId);
                    knownServer = getKnownServerMentions(account, info.dialogId);
                } else if (finalKind == 2) {
                    curInMem = getInMemoryDialogUnreadReactions(account, info.dialogId);
                    knownServer = getKnownServerReactions(account, info.dialogId);
                } else if (finalKind == 3) {
                    curInMem = getInMemoryDialogUnreadPollVotes(account, info.dialogId);
                    knownServer = getKnownServerPollVotes(account, info.dialogId);
                } else {
                    curInMem = 0;
                    knownServer = 0;
                }
                int knownTop = getInMemoryDialogTopMessage(account, info.dialogId);
                if (knownTop > 0) {
                    recordClearedSubCounter(account, info.dialogId, knownTop, finalKind,
                            preClearDelta, captured, curInMem, knownServer);
                } else {
                    resolveMaxMidAsync(account, info.dialogId, maxMid -> {
                        if (maxMid > 0) {
                            recordClearedSubCounter(account, info.dialogId, maxMid, finalKind,
                                    preClearDelta, captured, curInMem, knownServer);
                        }
                    });
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void recordBlockedContentRead(int account, long dialogId, List<Integer> rawIds) {
        if (dialogId == 0L || GhostPeerResolver.isEncryptedDialog(dialogId)
                || rawIds == null || rawIds.isEmpty()) {
            return;
        }
        List<Integer> candidateIds = new ArrayList<>(rawIds.size());
        for (Integer midObj : rawIds) {
            if (midObj == null || midObj <= 0 || midObj >= MAX_VALID_MSG_ID) continue;
            if (candidateIds.contains(midObj)) continue;
            String dedupKey = account + ":" + dialogId + ":" + midObj;
            if (!COUNTED_MENTION_MIDS.containsKey(dedupKey)) {
                candidateIds.add(midObj);
            }
        }
        if (candidateIds.isEmpty()) return;

        final int knownTop = getInMemoryDialogTopMessage(account, dialogId);
        final int knownServerMentions = Math.max(
                getInMemoryDialogUnreadMentions(account, dialogId),
                getKnownServerMentions(account, dialogId));

        try {
            MessagesStorage ms = MessagesStorage.getInstance(account);
            if (ms == null) return;
            DispatchQueue q = ms.getStorageQueue();
            if (q == null) return;
            // Serialized strictly after Telegram's MessagesStorage#markMentionMessageAsRead on storageQueue.
            q.postRunnable(() -> {
                SQLiteDatabase db = ms.getDatabase();
                if (db == null) return;
                List<Integer> confirmedMentionMids = queryMentionMessageIdsInSql(db, dialogId, candidateIds);
                if (confirmedMentionMids.isEmpty()) return;
                int freshHits = 0;
                for (Integer mid : confirmedMentionMids) {
                    String dedupKey = account + ":" + dialogId + ":" + mid;
                    if (COUNTED_MENTION_MIDS.putIfAbsent(dedupKey, Boolean.TRUE) == null) {
                        freshHits++;
                    }
                }
                if (freshHits <= 0) return;
                int remainingSqlMentions = queryDialogUnreadMentionsInSql(db, dialogId);
                int effectiveTop = knownTop > 0 ? knownTop : queryDialogLastMidInSql(db, dialogId);
                recordClearedMentionsFromContentRead(
                        account, dialogId, freshHits, remainingSqlMentions == 0, effectiveTop, knownServerMentions);
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    static void wrapDialogSyncIfNeeded(int account, Object[] args) {
        if (args == null || args.length < 2 || args[1] == null) return;
        if (!GhostPolicy.isAnyWatermarkPotentiallyActive()) return;
        try {
            Object wrapped = wrapSyncDelegate(args[1], account);
            if (wrapped != null) {
                args[1] = wrapped;
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void recordReadOrResolveTop(int account, long did, int maxId) {
        if (did == 0L || GhostPeerResolver.isEncryptedDialog(did)) return;
        if (maxId > 0 && maxId < MAX_VALID_MSG_ID) {
            recordLocalRead(account, did, maxId);
            return;
        }
        int inMemTop = getInMemoryDialogTopMessage(account, did);
        if (inMemTop > 0 && inMemTop < MAX_VALID_MSG_ID) {
            recordLocalRead(account, did, inMemTop);
            return;
        }
        resolveMaxMidAsync(account, did, resolved -> {
            if (resolved > 0 && resolved < MAX_VALID_MSG_ID) {
                recordLocalRead(account, did, resolved);
            }
        });
    }

    private static Object wrapSyncDelegate(Object origDelegate, int account) {
        Class<?> delegateIface = ClassLoad.getClass(ClassNames.REQUEST_DELEGATE, Utils.classLoader, false);
        if (delegateIface == null || !delegateIface.isInterface() || !delegateIface.isInstance(origDelegate)) {
            return null;
        }
        String runName = Obfuscate.getMethodName("RequestDelegate", "run");
        return Proxy.newProxyInstance(
                delegateIface.getClassLoader(),
                new Class<?>[]{delegateIface},
                (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return method.invoke(origDelegate, args);
                    }
                    if (args != null && args.length == 2
                            && (runName == null || runName.equals(method.getName()))) {
                        if (args[0] != null && args[1] == null && GhostPolicy.isAnyWatermarkPotentiallyActive()) {
                            try {
                                applyToSyncResponse(account, args[0]);
                            } catch (Throwable t) {
                                Logger.e(t);
                            }
                        }
                    }
                    return method.invoke(origDelegate, args);
                });
    }

    // -------------------------------------------------------------------------
    // Inbound sync response reconciliation
    // -------------------------------------------------------------------------

    private static void applyToSyncResponse(int account, Object response) {
        if (response == null) return;

        // 1. TLRPC$messages_Dialogs (TL_messages_dialogs / TL_messages_dialogsSlice)
        Class<?> dlgsCls = ClassLoad.getClass(ClassNames.TL_MESSAGES_DIALOGS, Utils.classLoader, false);
        if (dlgsCls != null && dlgsCls.isInstance(response)) {
            Object dlgsObj = MappedReflect.getObject(response, "TLRPC$messages_Dialogs", "dialogs");
            Object msgsObj = MappedReflect.getObject(response, "TLRPC$messages_Dialogs", "messages");
            if (dlgsObj instanceof List<?>) {
                reconcileDialogList(account, (List<?>) dlgsObj, msgsObj instanceof List<?> ? (List<?>) msgsObj : null, true, false);
            }
            return;
        }

        // 2. TLRPC$TL_messages_peerDialogs (getPinnedDialogs & getPeerDialogs)
        if (ClassLoad.isTlInstance(response, ClassNames.TL_MESSAGES_PEER_DIALOGS, "TL_messages_peerDialogs")) {
            Object dlgsObj = MappedReflect.getObject(response, "TLRPC$TL_messages_peerDialogs", "dialogs");
            Object msgsObj = MappedReflect.getObject(response, "TLRPC$TL_messages_peerDialogs", "messages");
            if (dlgsObj instanceof List<?>) {
                reconcileDialogList(account, (List<?>) dlgsObj, msgsObj instanceof List<?> ? (List<?>) msgsObj : null, true, false);
            }
            return;
        }

        // 3. TLRPC$TL_updates_channelDifferenceTooLong (getChannelDifference)
        if (ClassLoad.isTlInstance(response, ClassNames.TL_UPDATES_CHANNEL_DIFFERENCE_TOO_LONG, "TL_updates_channelDifferenceTooLong")) {
            Object dialog = MappedReflect.getObject(response, "TLRPC$updates_ChannelDifference", "dialog");
            Object msgsObj = MappedReflect.getObject(response, "TLRPC$updates_ChannelDifference", "messages");
            if (dialog != null) {
                List<Object> single = new ArrayList<>(1);
                single.add(dialog);
                reconcileDialogList(account, single, msgsObj instanceof List<?> ? (List<?>) msgsObj : null, true, true);
            }
            return;
        }

        // 4. TLRPC$TL_messages_chatFull (getFullChannel)
        if (ClassLoad.isTlInstance(response, ClassNames.TL_MESSAGES_CHAT_FULL, "TL_messages_chatFull")) {
            Object fullChat = MappedReflect.getObject(response, "TLRPC$TL_messages_chatFull", "full_chat");
            if (fullChat != null) {
                reconcileChatFull(account, fullChat);
            }
        }
    }

    private static void reconcileDialogList(
            int account,
            List<?> dialogs,
            List<?> messages,
            boolean allowPrune,
            boolean fullRecentMessagesInResponse) {
        if (dialogs == null || dialogs.isEmpty()) return;

        Map<Long, List<Object>> msgsByDialog = null;
        if (messages != null && !messages.isEmpty()) {
            msgsByDialog = indexMessagesByDialog(messages);
        }

        if (allowPrune) {
            for (Object d : dialogs) {
                if (d == null || isFolderDialog(d)) continue;
                long did = extractDialogId(d);
                if (did == 0L || GhostPeerResolver.isEncryptedDialog(did)) continue;
                int sm = MappedReflect.getInt(d, "TLRPC$Dialog", "unread_mentions_count");
                int sr = MappedReflect.getInt(d, "TLRPC$Dialog", "unread_reactions_count");
                int sp = MappedReflect.getInt(d, "TLRPC$Dialog", "unread_poll_votes_count");
                rememberServerSubCounters(account, did, sm, sr, sp);
            }
        }

        List<AsyncUnreadJob> asyncJobs = null;
        boolean needSave = false;

        synchronized (LOCK) {
            Map<Long, WatermarkEntry> map = getAccountMapLocked(account);
            if (map.isEmpty()) return;

            for (Object d : dialogs) {
                if (d == null || isFolderDialog(d)) continue;
                if (!allowPrune && RECONCILED_DIALOG_INSTANCES.containsKey(d)) continue;
                long did = extractDialogId(d);
                boolean applyRead = isReadWatermarkActiveForDialog(account, did);
                boolean applySubCounter = did != 0L
                        && !GhostPeerResolver.isEncryptedDialog(did)
                        && isSubCounterWatermarkActiveForDialog();
                if (!applyRead && !applySubCounter) continue;
                WatermarkEntry wm = map.get(did);
                if (wm == null || wm.isEmpty()) continue;

                int serverReadId = MappedReflect.getInt(d, "TLRPC$Dialog", "read_inbox_max_id");
                int serverTopId = MappedReflect.getInt(d, "TLRPC$Dialog", "top_message");
                int serverUnread = MappedReflect.getInt(d, "TLRPC$Dialog", "unread_count");
                int serverMentions = MappedReflect.getInt(d, "TLRPC$Dialog", "unread_mentions_count");
                int serverReactions = MappedReflect.getInt(d, "TLRPC$Dialog", "unread_reactions_count");
                int serverPolls = MappedReflect.getInt(d, "TLRPC$Dialog", "unread_poll_votes_count");

                Boolean topOutgoing = null;
                int exactNewFromResp = -1;
                if (applyRead && msgsByDialog != null && serverTopId > wm.readMaxId && wm.readMaxId > serverReadId) {
                    List<Object> dlgMsgs = msgsByDialog.get(did);
                    if (dlgMsgs != null && !dlgMsgs.isEmpty()) {
                        topOutgoing = findTopMessageOutgoing(dlgMsgs, serverTopId);
                        if (fullRecentMessagesInResponse) {
                            exactNewFromResp = countIncomingAfterWatermarkIfCovered(dlgMsgs, wm.readMaxId);
                        }
                    }
                }

                DialogReconcileResult res = reconcileDialogState(
                        wm, serverReadId, serverTopId, serverUnread,
                        serverMentions, serverReactions, serverPolls,
                        allowPrune, topOutgoing, exactNewFromResp,
                        applyRead, applySubCounter);

                if (res.modified) {
                    if (res.newReadInboxMaxId != serverReadId) {
                        MappedReflect.setInt(d, "TLRPC$Dialog", "read_inbox_max_id", res.newReadInboxMaxId);
                    }
                    if (res.newUnreadCount != serverUnread) {
                        MappedReflect.setInt(d, "TLRPC$Dialog", "unread_count", res.newUnreadCount);
                    }
                    if (res.newUnreadMentions != serverMentions) {
                        MappedReflect.setInt(d, "TLRPC$Dialog", "unread_mentions_count", res.newUnreadMentions);
                    }
                    if (res.newUnreadReactions != serverReactions) {
                        MappedReflect.setInt(d, "TLRPC$Dialog", "unread_reactions_count", res.newUnreadReactions);
                    }
                    if (res.newUnreadPollVotes != serverPolls) {
                        MappedReflect.setInt(d, "TLRPC$Dialog", "unread_poll_votes_count", res.newUnreadPollVotes);
                    }
                }
                if (allowPrune) {
                    RECONCILED_DIALOG_INSTANCES.put(d, Boolean.TRUE);
                }
                if (res.pruned) {
                    if (wm.isEmpty()) {
                        map.remove(did);
                    }
                    needSave = true;
                }
                if (res.needsAsyncUnreadRefinement) {
                    if (asyncJobs == null) asyncJobs = new ArrayList<>();
                    asyncJobs.add(new AsyncUnreadJob(
                            did, serverReadId, wm.readMaxId, serverUnread,
                            res.newUnreadCount, Boolean.TRUE.equals(topOutgoing)));
                }
            }

            if (needSave) {
                trimAndSaveLocked(account, map);
            }
        }

        if (asyncJobs != null) {
            scheduleAsyncUnreadRefinements(account, asyncJobs);
        }
    }

    private static void reconcileChatFull(int account, Object fullChat) {
        long chatId = MappedReflect.getLong(fullChat, "TLRPC$ChatFull", "id");
        if (chatId <= 0L) return;
        long did = -chatId;
        if (!isReadWatermarkActiveForDialog(account, did)) return;

        int serverReadId = MappedReflect.getInt(fullChat, "TLRPC$ChatFull", "read_inbox_max_id");
        int serverUnread = MappedReflect.getInt(fullChat, "TLRPC$ChatFull", "unread_count");

        synchronized (LOCK) {
            Map<Long, WatermarkEntry> map = getAccountMapLocked(account);
            WatermarkEntry wm = map.get(did);
            if (wm == null || wm.readMaxId <= 0) return;

            if (serverReadId >= wm.readMaxId) {
                wm.readMaxId = 0;
                wm.cachedServerReadId = 0;
                wm.cachedReadMaxId = 0;
                wm.cachedLocallyReadCount = -1;
                if (wm.isEmpty()) map.remove(did);
                trimAndSaveLocked(account, map);
                return;
            }

            MappedReflect.setInt(fullChat, "TLRPC$ChatFull", "read_inbox_max_id", wm.readMaxId);
            if (serverUnread > 0) {
                int knownTop = getInMemoryDialogTopMessage(account, did);
                if (knownTop <= 0) knownTop = wm.lastKnownTopId;
                if (knownTop > 0 && knownTop <= wm.readMaxId) {
                    MappedReflect.setInt(fullChat, "TLRPC$ChatFull", "unread_count", 0);
                } else if (wm.cachedServerReadId == serverReadId
                        && wm.cachedReadMaxId == wm.readMaxId
                        && wm.cachedLocallyReadCount >= 0) {
                    int exact = Math.max(0, serverUnread - wm.cachedLocallyReadCount);
                    MappedReflect.setInt(fullChat, "TLRPC$ChatFull", "unread_count", exact);
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // MessagesController#mark*AsRead, MessagesStorage#putDialogsInternal & processUpdateArray hooks
    // -------------------------------------------------------------------------

    private static void hookMarkSubCountersAsRead() {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        if (mcCls == null) return;
        hookSingleMarkSubCounter(mcCls, "markMentionsAsRead", 1, "unread_mentions_count");
        hookSingleMarkSubCounter(mcCls, "markReactionsAsRead", 2, "unread_reactions_count");
        hookSingleMarkSubCounter(mcCls, "markPollVotesAsRead", 3, "unread_poll_votes_count");
    }

    private static void hookSingleMarkSubCounter(
            Class<?> mcCls, String logicalName, int kind, String dialogFieldKey) {
        String mapped = Obfuscate.getMethodName("MessagesController", logicalName);
        String targetName = (mapped != null && !mapped.isEmpty() && !logicalName.equals(mapped))
                ? mapped : logicalName;
        for (Method m : mcCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            if (!targetName.equals(m.getName()) && !logicalName.equals(m.getName())) continue;
            Class<?>[] pt = m.getParameterTypes();
            boolean sigOk = (pt.length == 2 && pt[0] == long.class && pt[1] == long.class)
                    || (pt.length == 1 && pt[0] == long.class);
            if (!sigOk) continue;
            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!isSubCounterWatermarkActiveForDialog()
                            || param.args == null || param.args.length < 1
                            || !(param.args[0] instanceof Long)) {
                        return;
                    }
                    long dialogId = (Long) param.args[0];
                    if (dialogId == 0L || GhostPeerResolver.isEncryptedDialog(dialogId)) return;
                    try {
                        int account = resolveAccount(param.thisObject);
                        Object d = lookupInMemoryDialog(param.thisObject, dialogId);
                        if (d == null) {
                            d = lookupInMemoryDialog(getMessagesControllerInstance(account), dialogId);
                        }
                        long now = System.currentTimeMillis();
                        if (PENDING_PRE_CLEAR.size() >= MAX_PENDING_PRE_CLEAR) {
                            PENDING_PRE_CLEAR.entrySet().removeIf(
                                    e -> e.getValue() == null || (now - e.getValue().capturedAtMs) > PENDING_PRE_CLEAR_TTL_MS);
                            if (PENDING_PRE_CLEAR.size() >= MAX_PENDING_PRE_CLEAR) {
                                PENDING_PRE_CLEAR.clear();
                            }
                        }
                        String key = account + ":" + dialogId + ":" + kind;
                        if (d != null) {
                            int count = Math.max(0, MappedReflect.getInt(d, "TLRPC$Dialog", dialogFieldKey));
                            PENDING_PRE_CLEAR.put(key, new PendingSubCounterClear(count, true, now));
                        } else {
                            PENDING_PRE_CLEAR.put(key, new PendingSubCounterClear(0, false, now));
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            });
        }
    }

    private static void hookMessagesStoragePutDialogs() {
        Class<?> msCls = ClassLoad.getClass(ClassNames.MESSAGES_STORAGE, Utils.classLoader, false);
        Class<?> tlDlgsCls = ClassLoad.getClass(ClassNames.TL_MESSAGES_DIALOGS, Utils.classLoader, false);
        if (msCls == null || tlDlgsCls == null) return;
        String putName = Obfuscate.getMethodName("MessagesStorage", "putDialogsInternal");
        if (putName == null) return;

        for (Method m : msCls.getDeclaredMethods()) {
            if (!putName.equals(m.getName()) || Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) {
                continue;
            }
            Class<?>[] pt = m.getParameterTypes();
            int dlgIdx = -1;
            for (int i = 0; i < pt.length; i++) {
                if (pt[i] == tlDlgsCls) {
                    dlgIdx = i;
                    break;
                }
            }
            if (dlgIdx < 0) continue;
            final int finalDlgIdx = dlgIdx;
            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!GhostPolicy.isAnyWatermarkPotentiallyActive() || param.args == null || param.args.length <= finalDlgIdx) {
                        return;
                    }
                    Object tlDialogs = param.args[finalDlgIdx];
                    if (tlDialogs == null) return;
                    try {
                        int account = resolveAccount(param.thisObject);
                        Object dlgsObj = MappedReflect.getObject(tlDialogs, "TLRPC$messages_Dialogs", "dialogs");
                        Object msgsObj = MappedReflect.getObject(tlDialogs, "TLRPC$messages_Dialogs", "messages");
                        if (dlgsObj instanceof List<?>) {
                            // Never prune on storage put (objects may already have been patched by RequestDelegate)
                            reconcileDialogList(account, (List<?>) dlgsObj,
                                    msgsObj instanceof List<?> ? (List<?>) msgsObj : null, false, false);
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            });
        }
    }

    private static void hookProcessUpdateArray() {
        UpdateArrayPipeline.registerBefore("local_read_watermark", UpdateArrayPipeline.PRIORITY_LOCAL_READ_WATERMARK, ctx -> {
            if (!GhostPolicy.isAnyWatermarkPotentiallyActive()) return;
            List<?> updates = ctx.getUpdatesAsList();
            if (updates == null || updates.isEmpty()) return;
            try {
                reconcileIncomingReadUpdates(ctx.getAccount(), ctx.messagesController, updates);
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    private static void reconcileIncomingReadUpdates(int account, Object mcObj, List<?> updates) {
        boolean needSave = false;
        synchronized (LOCK) {
            Map<Long, WatermarkEntry> map = getAccountMapLocked(account);
            if (map.isEmpty()) return;

            for (Object u : updates) {
                if (u == null) continue;
                boolean isCh = ClassLoad.isTlInstance(u, ClassNames.TL_UPDATE_READ_CHANNEL_INBOX, "TL_updateReadChannelInbox");
                boolean isHist = !isCh && ClassLoad.isTlInstance(u, ClassNames.TL_UPDATE_READ_HISTORY_INBOX, "TL_updateReadHistoryInbox");
                if (!isCh && !isHist) continue;

                long did;
                String clsKey;
                if (isCh) {
                    clsKey = "TL_update$TL_updateReadChannelInbox";
                    long chId = MappedReflect.getLong(u, clsKey, "channel_id");
                    did = chId > 0L ? -chId : 0L;
                } else {
                    clsKey = "TL_update$TL_updateReadHistoryInbox";
                    Object peer = MappedReflect.getObject(u, clsKey, "peer");
                    did = extractPeerDialogId(peer);
                }
                if (!isReadWatermarkActiveForDialog(account, did)) continue;
                WatermarkEntry wm = map.get(did);
                if (wm == null || wm.readMaxId <= 0) continue;

                int updMaxId = MappedReflect.getInt(u, clsKey, "max_id");
                int updStill = MappedReflect.getInt(u, clsKey, "still_unread_count");
                int localUnread = getInMemoryDialogUnreadCount(mcObj, did);

                ReadUpdateReconcileResult res = reconcileReadUpdate(wm, updMaxId, updStill, localUnread);
                if (res.modified) {
                    MappedReflect.setInt(u, clsKey, "max_id", res.newMaxId);
                    if (res.newStillUnreadCount != updStill) {
                        MappedReflect.setInt(u, clsKey, "still_unread_count", res.newStillUnreadCount);
                    }
                }
                if (res.pruned) {
                    if (wm.isEmpty()) map.remove(did);
                    needSave = true;
                }
            }

            if (needSave) {
                trimAndSaveLocked(account, map);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Async SQLite refinement & startup repair (always runs on storageQueue)
    // -------------------------------------------------------------------------

    private static final class AsyncUnreadJob {
        final long dialogId;
        final int serverReadId;
        final int localReadMaxId;
        final int serverUnread;
        final int estimatedUnread;
        final boolean topMsgOutgoing;

        AsyncUnreadJob(
                long dialogId,
                int serverReadId,
                int localReadMaxId,
                int serverUnread,
                int estimatedUnread,
                boolean topMsgOutgoing) {
            this.dialogId = dialogId;
            this.serverReadId = serverReadId;
            this.localReadMaxId = localReadMaxId;
            this.serverUnread = serverUnread;
            this.estimatedUnread = estimatedUnread;
            this.topMsgOutgoing = topMsgOutgoing;
        }
    }

    private static void scheduleAsyncUnreadRefinements(int account, List<AsyncUnreadJob> jobs) {
        if (jobs == null || jobs.isEmpty()) return;
        try {
            MessagesStorage ms = MessagesStorage.getInstance(account);
            if (ms == null) return;
            DispatchQueue q = ms.getStorageQueue();
            if (q == null) return;
            q.postRunnable(() -> {
                SQLiteDatabase db = ms.getDatabase();
                if (db == null) return;
                List<long[]> unreadUpdates = null;
                for (AsyncUnreadJob job : jobs) {
                    int locallyRead = queryIncomingCountBetween(db, job.dialogId, job.serverReadId, job.localReadMaxId);
                    if (locallyRead < 0) continue;
                    synchronized (LOCK) {
                        WatermarkEntry wm = getAccountMapLocked(account).get(job.dialogId);
                        if (wm != null && wm.readMaxId == job.localReadMaxId) {
                            wm.cachedServerReadId = job.serverReadId;
                            wm.cachedReadMaxId = job.localReadMaxId;
                            wm.cachedLocallyReadCount = locallyRead;
                        }
                    }
                    int minFloor = job.topMsgOutgoing ? 0 : 1;
                    int exactUnread = Math.min(job.serverUnread, Math.max(minFloor, job.serverUnread - locallyRead));
                    if (exactUnread != job.estimatedUnread) {
                        updateDialogUnreadInSql(db, job.dialogId, exactUnread);
                        if (unreadUpdates == null) unreadUpdates = new ArrayList<>();
                        unreadUpdates.add(new long[]{job.dialogId, exactUnread});
                    }
                }
                if (unreadUpdates != null && !unreadUpdates.isEmpty()) {
                    final List<long[]> updatesToApply = unreadUpdates;
                    MainThread.post(() -> applyInMemoryUnreadUpdates(account, updatesToApply));
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static final class StartupTarget {
        final int readMaxId;
        final int clearedMentionsAtId;
        final int clearedMentionsCount;
        final int clearedReactionsAtId;
        final int clearedReactionsCount;
        final int clearedPollVotesAtId;
        final int clearedPollVotesCount;

        StartupTarget(
                int readMaxId,
                int clearedMentionsAtId,
                int clearedMentionsCount,
                int clearedReactionsAtId,
                int clearedReactionsCount,
                int clearedPollVotesAtId,
                int clearedPollVotesCount) {
            this.readMaxId = readMaxId;
            this.clearedMentionsAtId = clearedMentionsAtId;
            this.clearedMentionsCount = clearedMentionsCount;
            this.clearedReactionsAtId = clearedReactionsAtId;
            this.clearedReactionsCount = clearedReactionsCount;
            this.clearedPollVotesAtId = clearedPollVotesAtId;
            this.clearedPollVotesCount = clearedPollVotesCount;
        }
    }

    private static final class StartupRepairItem {
        final long dialogId;
        final boolean repairRead;
        final int newReadMaxId;
        final int newUnread;
        final int clearedMentionsAtId;
        final int clearedMentionsCount;
        final int clearedReactionsAtId;
        final int clearedReactionsCount;
        final int clearedPollVotesAtId;
        final int clearedPollVotesCount;
        final int sqlTargetMentions;
        final int sqlTargetReactions;
        final int sqlTargetPollVotes;

        StartupRepairItem(
                long dialogId,
                boolean repairRead,
                int newReadMaxId,
                int newUnread,
                int clearedMentionsAtId,
                int clearedMentionsCount,
                int clearedReactionsAtId,
                int clearedReactionsCount,
                int clearedPollVotesAtId,
                int clearedPollVotesCount,
                int sqlTargetMentions,
                int sqlTargetReactions,
                int sqlTargetPollVotes) {
            this.dialogId = dialogId;
            this.repairRead = repairRead;
            this.newReadMaxId = newReadMaxId;
            this.newUnread = newUnread;
            this.clearedMentionsAtId = clearedMentionsAtId;
            this.clearedMentionsCount = clearedMentionsCount;
            this.clearedReactionsAtId = clearedReactionsAtId;
            this.clearedReactionsCount = clearedReactionsCount;
            this.clearedPollVotesAtId = clearedPollVotesAtId;
            this.clearedPollVotesCount = clearedPollVotesCount;
            this.sqlTargetMentions = sqlTargetMentions;
            this.sqlTargetReactions = sqlTargetReactions;
            this.sqlTargetPollVotes = sqlTargetPollVotes;
        }
    }

    private static final class DialogSqlRow {
        final int inboxMax;
        final int lastMid;
        final int unread;
        final int mentions;
        final int reactions;
        final int pollVotes;
        final boolean hasReactionsCol;
        final boolean hasPollVotesCol;

        DialogSqlRow(
                int inboxMax,
                int lastMid,
                int unread,
                int mentions,
                int reactions,
                int pollVotes,
                boolean hasReactionsCol,
                boolean hasPollVotesCol) {
            this.inboxMax = inboxMax;
            this.lastMid = lastMid;
            this.unread = unread;
            this.mentions = mentions;
            this.reactions = reactions;
            this.pollVotes = pollVotes;
            this.hasReactionsCol = hasReactionsCol;
            this.hasPollVotesCol = hasPollVotesCol;
        }
    }

    static int computeStartupRepairedMentions(
            int curMentions, int curTop, int clearedMentionsAtId, int clearedMentionsCount) {
        return computeStartupRepairedSubCounter(curMentions, curTop, clearedMentionsAtId, clearedMentionsCount);
    }

    static int computeStartupRepairedReactions(
            int curReactions, int curTop, int clearedReactionsAtId, int clearedReactionsCount) {
        return computeStartupRepairedSubCounter(curReactions, curTop, clearedReactionsAtId, clearedReactionsCount);
    }

    static int computeStartupRepairedPollVotes(
            int curPolls, int curTop, int clearedPollVotesAtId, int clearedPollVotesCount) {
        return computeStartupRepairedSubCounter(curPolls, curTop, clearedPollVotesAtId, clearedPollVotesCount);
    }

    static int computeInMemoryRepairedSubCounter(
            int curCount, int curTop, int clearedAtId, int clearedCount, int sqlRepairedTarget) {
        if (curCount <= 0) return curCount;
        if (sqlRepairedTarget >= 0) {
            return Math.min(curCount, sqlRepairedTarget);
        }
        return computeStartupRepairedSubCounter(curCount, curTop, clearedAtId, clearedCount);
    }

    private static int computeStartupRepairedSubCounter(
            int curCount, int curTop, int clearedAtId, int clearedCount) {
        if (curCount <= 0) return curCount;
        if (clearedCount > 0) {
            return Math.max(0, curCount - clearedCount);
        }
        if (clearedAtId > 0 && curTop > 0 && curTop <= clearedAtId) {
            return 0;
        }
        return curCount;
    }

    private static void scheduleStartupRepair() {
        try {
            if (!GhostPolicy.isAnyWatermarkPotentiallyActive()) return;
            int account = UserConfig.getSelectedAccount();
            boolean applySubCounter = isSubCounterWatermarkActiveForDialog();
            Map<Long, StartupTarget> targets = new HashMap<>();
            synchronized (LOCK) {
                Map<Long, WatermarkEntry> map = getAccountMapLocked(account);
                for (Map.Entry<Long, WatermarkEntry> e : map.entrySet()) {
                    long did = e.getKey();
                    WatermarkEntry wm = e.getValue();
                    if (wm == null || did == 0L || GhostPeerResolver.isEncryptedDialog(did)) continue;
                    boolean applyRead = isReadWatermarkActiveForDialog(account, did);
                    int rMax = applyRead ? wm.readMaxId : 0;
                    int cmAt = (applySubCounter || applyRead) ? wm.clearedMentionsAtId : 0;
                    int cmCnt = (applySubCounter || applyRead) ? wm.clearedMentionsCount : 0;
                    int crAt = applySubCounter ? wm.clearedReactionsAtId : 0;
                    int crCnt = applySubCounter ? wm.clearedReactionsCount : 0;
                    int cpAt = applySubCounter ? wm.clearedPollVotesAtId : 0;
                    int cpCnt = applySubCounter ? wm.clearedPollVotesCount : 0;
                    if (rMax > 0 || cmAt > 0 || cmCnt > 0 || crAt > 0 || crCnt > 0 || cpAt > 0 || cpCnt > 0) {
                        targets.put(did, new StartupTarget(rMax, cmAt, cmCnt, crAt, crCnt, cpAt, cpCnt));
                    }
                }
            }
            if (targets.isEmpty()) return;
            MessagesStorage ms = MessagesStorage.getInstance(account);
            if (ms == null) return;
            DispatchQueue q = ms.getStorageQueue();
            if (q == null) return;
            q.postRunnable(() -> {
                SQLiteDatabase db = ms.getDatabase();
                if (db == null) return;
                List<StartupRepairItem> repaired = null;
                for (Map.Entry<Long, StartupTarget> e : targets.entrySet()) {
                    long did = e.getKey();
                    StartupTarget target = e.getValue();
                    boolean repairRead = false;
                    int newUnread = 0;
                    boolean hasMentionRepair = target.clearedMentionsAtId > 0 || target.clearedMentionsCount > 0;
                    boolean hasReactionRepair = target.clearedReactionsAtId > 0 || target.clearedReactionsCount > 0;
                    boolean hasPollRepair = target.clearedPollVotesAtId > 0 || target.clearedPollVotesCount > 0;
                    DialogSqlRow row = queryDialogRow(db, did);
                    if (target.readMaxId > 0 && row != null && row.inboxMax < target.readMaxId) {
                        newUnread = row.unread;
                        if (row.lastMid <= target.readMaxId) {
                            newUnread = 0;
                        } else if (row.unread > 0) {
                            int locallyRead = queryIncomingCountBetween(db, did, row.inboxMax, target.readMaxId);
                            if (locallyRead > 0) {
                                newUnread = Math.max(1, row.unread - locallyRead);
                            }
                        }
                        updateDialogReadAndUnreadInSql(db, did, target.readMaxId, newUnread);
                        repairRead = true;
                    }
                    int sqlTargetMentions = -1;
                    if (hasMentionRepair && row != null && row.mentions > 0) {
                        int targetMentions = computeStartupRepairedMentions(
                                row.mentions, row.lastMid, target.clearedMentionsAtId, target.clearedMentionsCount);
                        if (targetMentions != row.mentions) {
                            updateDialogMentionsInSql(db, did, targetMentions);
                            sqlTargetMentions = targetMentions;
                        }
                    }
                    int sqlTargetReactions = -1;
                    if (hasReactionRepair && row != null && row.hasReactionsCol && row.reactions > 0) {
                        int targetReactions = computeStartupRepairedReactions(
                                row.reactions, row.lastMid, target.clearedReactionsAtId, target.clearedReactionsCount);
                        if (targetReactions != row.reactions) {
                            updateDialogReactionsInSql(db, did, targetReactions);
                            sqlTargetReactions = targetReactions;
                        }
                    }
                    int sqlTargetPollVotes = -1;
                    if (hasPollRepair && row != null && row.hasPollVotesCol && row.pollVotes > 0) {
                        int targetPolls = computeStartupRepairedPollVotes(
                                row.pollVotes, row.lastMid, target.clearedPollVotesAtId, target.clearedPollVotesCount);
                        if (targetPolls != row.pollVotes) {
                            updateDialogPollVotesInSql(db, did, targetPolls);
                            sqlTargetPollVotes = targetPolls;
                        }
                    }
                    if (repairRead || hasMentionRepair || hasReactionRepair || hasPollRepair) {
                        if (repaired == null) repaired = new ArrayList<>();
                        repaired.add(new StartupRepairItem(
                                did, repairRead, target.readMaxId, newUnread,
                                target.clearedMentionsAtId, target.clearedMentionsCount,
                                target.clearedReactionsAtId, target.clearedReactionsCount,
                                target.clearedPollVotesAtId, target.clearedPollVotesCount,
                                sqlTargetMentions, sqlTargetReactions, sqlTargetPollVotes));
                    }
                }
                if (repaired != null && !repaired.isEmpty()) {
                    final List<StartupRepairItem> repairedFinal = repaired;
                    MainThread.post(() -> applyInMemoryRepair(account, repairedFinal));
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static int queryIncomingCountBetween(SQLiteDatabase db, long dialogId, int afterId, int upToId) {
        if (upToId <= afterId) return 0;
        SQLiteCursor cursor = null;
        try {
            cursor = db.queryFinalized(
                    "SELECT COUNT(*) FROM messages_v2 WHERE uid = " + dialogId
                            + " AND mid > " + afterId + " AND mid <= " + upToId + " AND out = 0",
                    new Object[]{});
            if (cursor != null && cursor.next()) {
                return Math.max(0, cursor.intValue(0));
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            if (cursor != null) {
                try { cursor.dispose(); } catch (Throwable ignored) {}
            }
        }
        return -1;
    }

    private static DialogSqlRow queryDialogRow(SQLiteDatabase db, long dialogId) {
        SQLiteCursor cursor = null;
        try {
            cursor = db.queryFinalized(
                    "SELECT inbox_max, last_mid, unread_count, unread_count_i, unread_reactions, unread_poll_votes FROM dialogs WHERE did = " + dialogId,
                    new Object[]{});
            if (cursor != null && cursor.next()) {
                return new DialogSqlRow(
                        cursor.intValue(0), cursor.intValue(1), cursor.intValue(2),
                        cursor.intValue(3), cursor.intValue(4), cursor.intValue(5),
                        true, true);
            }
            return null;
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                try { cursor.dispose(); } catch (Throwable ignored) {}
            }
        }
        cursor = null;
        try {
            cursor = db.queryFinalized(
                    "SELECT inbox_max, last_mid, unread_count, unread_count_i, unread_reactions FROM dialogs WHERE did = " + dialogId,
                    new Object[]{});
            if (cursor != null && cursor.next()) {
                return new DialogSqlRow(
                        cursor.intValue(0), cursor.intValue(1), cursor.intValue(2),
                        cursor.intValue(3), cursor.intValue(4), 0,
                        true, false);
            }
            return null;
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                try { cursor.dispose(); } catch (Throwable ignored) {}
            }
        }
        cursor = null;
        try {
            cursor = db.queryFinalized(
                    "SELECT inbox_max, last_mid, unread_count, unread_count_i FROM dialogs WHERE did = " + dialogId,
                    new Object[]{});
            if (cursor != null && cursor.next()) {
                return new DialogSqlRow(
                        cursor.intValue(0), cursor.intValue(1), cursor.intValue(2),
                        cursor.intValue(3), 0, 0,
                        false, false);
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            if (cursor != null) {
                try { cursor.dispose(); } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    private static List<Integer> queryMentionMessageIdsInSql(
            SQLiteDatabase db, long dialogId, List<Integer> mids) {
        List<Integer> found = new ArrayList<>();
        if (db == null || mids == null || mids.isEmpty()) return found;
        StringBuilder inClause = new StringBuilder(mids.size() * 8);
        for (int i = 0; i < mids.size(); i++) {
            if (i > 0) inClause.append(',');
            inClause.append(mids.get(i));
        }
        String inList = inClause.toString();
        collectMentionIdsFromTable(db, "messages_v2", dialogId, inList, found);
        if (found.size() < mids.size()) {
            collectMentionIdsFromTable(db, "messages_topics", dialogId, inList, found);
        }
        return found;
    }

    private static void collectMentionIdsFromTable(
            SQLiteDatabase db, String table, long dialogId, String inList, List<Integer> out) {
        SQLiteCursor cursor = null;
        try {
            cursor = db.queryFinalized(
                    "SELECT DISTINCT mid FROM " + table + " WHERE uid = " + dialogId
                            + " AND mid IN (" + inList + ") AND mention = 1",
                    new Object[]{});
            while (cursor != null && cursor.next()) {
                int mid = cursor.intValue(0);
                if (mid > 0 && !out.contains(mid)) {
                    out.add(mid);
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                try { cursor.dispose(); } catch (Throwable ignored) {}
            }
        }
    }

    private static int queryDialogUnreadMentionsInSql(SQLiteDatabase db, long dialogId) {
        SQLiteCursor cursor = null;
        try {
            cursor = db.queryFinalized(
                    "SELECT unread_count_i FROM dialogs WHERE did = " + dialogId,
                    new Object[]{});
            if (cursor != null && cursor.next()) {
                return Math.max(0, cursor.intValue(0));
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                try { cursor.dispose(); } catch (Throwable ignored) {}
            }
        }
        return -1;
    }

    private static int queryDialogLastMidInSql(SQLiteDatabase db, long dialogId) {
        SQLiteCursor cursor = null;
        try {
            cursor = db.queryFinalized(
                    "SELECT last_mid FROM dialogs WHERE did = " + dialogId,
                    new Object[]{});
            if (cursor != null && cursor.next()) {
                return Math.max(0, cursor.intValue(0));
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                try { cursor.dispose(); } catch (Throwable ignored) {}
            }
        }
        return 0;
    }

    private static void updateDialogMentionsInSql(SQLiteDatabase db, long did, int mentions) {
        updateDialogSubCounterInSql(db, "UPDATE dialogs SET unread_count_i = ? WHERE did = ?", did, mentions);
    }

    private static void updateDialogReactionsInSql(SQLiteDatabase db, long did, int reactions) {
        updateDialogSubCounterInSql(db, "UPDATE dialogs SET unread_reactions = ? WHERE did = ?", did, reactions);
    }

    private static void updateDialogPollVotesInSql(SQLiteDatabase db, long did, int pollVotes) {
        updateDialogSubCounterInSql(db, "UPDATE dialogs SET unread_poll_votes = ? WHERE did = ?", did, pollVotes);
    }

    private static void updateDialogSubCounterInSql(SQLiteDatabase db, String sql, long did, int value) {
        SQLitePreparedStatement stmt = null;
        try {
            stmt = db.executeFast(sql);
            if (stmt == null) return;
            stmt.requery();
            stmt.bindInteger(1, Math.max(0, value));
            stmt.bindLong(2, did);
            stmt.step();
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            if (stmt != null) {
                try { stmt.dispose(); } catch (Throwable ignored) {}
            }
        }
    }

    private static void updateDialogUnreadInSql(SQLiteDatabase db, long did, int unread) {
        SQLitePreparedStatement stmt = null;
        try {
            stmt = db.executeFast("UPDATE dialogs SET unread_count = ? WHERE did = ?");
            if (stmt == null) return;
            stmt.requery();
            stmt.bindInteger(1, unread);
            stmt.bindLong(2, did);
            stmt.step();
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            if (stmt != null) {
                try { stmt.dispose(); } catch (Throwable ignored) {}
            }
        }
    }

    private static void updateDialogReadAndUnreadInSql(SQLiteDatabase db, long did, int inboxMax, int unread) {
        SQLitePreparedStatement stmt = null;
        try {
            stmt = db.executeFast("UPDATE dialogs SET inbox_max = ?, unread_count = ? WHERE did = ?");
            if (stmt == null) return;
            stmt.requery();
            stmt.bindInteger(1, inboxMax);
            stmt.bindInteger(2, unread);
            stmt.bindLong(3, did);
            stmt.step();
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            if (stmt != null) {
                try { stmt.dispose(); } catch (Throwable ignored) {}
            }
        }
    }

    private static void resolveMaxMidAsync(int account, long dialogId, java.util.function.IntConsumer cb) {
        try {
            MessagesStorage ms = MessagesStorage.getInstance(account);
            if (ms == null) return;
            GhostActions.queryDialogMaxMessageId(ms, dialogId, cb);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void applyInMemoryUnreadUpdates(int account, List<long[]> updates) {
        try {
            Object mc = getMessagesControllerInstance(account);
            if (mc == null) return;
            boolean changed = false;
            for (long[] pair : updates) {
                Object d = lookupInMemoryDialog(mc, pair[0]);
                if (d != null) {
                    int target = (int) pair[1];
                    int cur = MappedReflect.getInt(d, "TLRPC$Dialog", "unread_count");
                    if (cur != target) {
                        MappedReflect.setInt(d, "TLRPC$Dialog", "unread_count", target);
                        changed = true;
                    }
                }
            }
            if (changed) {
                postDialogsNeedReload(account);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void applyInMemoryRepair(int account, List<StartupRepairItem> repaired) {
        try {
            Object mc = getMessagesControllerInstance(account);
            if (mc == null) return;
            boolean changed = false;
            for (StartupRepairItem item : repaired) {
                Object d = lookupInMemoryDialog(mc, item.dialogId);
                if (d != null) {
                    if (item.repairRead) {
                        int curRead = MappedReflect.getInt(d, "TLRPC$Dialog", "read_inbox_max_id");
                        if (curRead < item.newReadMaxId) {
                            MappedReflect.setInt(d, "TLRPC$Dialog", "read_inbox_max_id", item.newReadMaxId);
                            MappedReflect.setInt(d, "TLRPC$Dialog", "unread_count", item.newUnread);
                            changed = true;
                        }
                    }
                    if (item.clearedMentionsAtId > 0 || item.clearedMentionsCount > 0) {
                        int curMentions = MappedReflect.getInt(d, "TLRPC$Dialog", "unread_mentions_count");
                        if (curMentions > 0) {
                            int curTop = MappedReflect.getInt(d, "TLRPC$Dialog", "top_message");
                            int targetMentions = computeInMemoryRepairedSubCounter(
                                    curMentions, curTop, item.clearedMentionsAtId, item.clearedMentionsCount,
                                    item.sqlTargetMentions);
                            if (targetMentions != curMentions) {
                                MappedReflect.setInt(d, "TLRPC$Dialog", "unread_mentions_count", targetMentions);
                                changed = true;
                            }
                        }
                    }
                    if (item.clearedReactionsAtId > 0 || item.clearedReactionsCount > 0) {
                        int curReactions = MappedReflect.getInt(d, "TLRPC$Dialog", "unread_reactions_count");
                        if (curReactions > 0) {
                            int curTop = MappedReflect.getInt(d, "TLRPC$Dialog", "top_message");
                            int targetReactions = computeInMemoryRepairedSubCounter(
                                    curReactions, curTop, item.clearedReactionsAtId, item.clearedReactionsCount,
                                    item.sqlTargetReactions);
                            if (targetReactions != curReactions) {
                                MappedReflect.setInt(d, "TLRPC$Dialog", "unread_reactions_count", targetReactions);
                                changed = true;
                            }
                        }
                    }
                    if (item.clearedPollVotesAtId > 0 || item.clearedPollVotesCount > 0) {
                        int curPolls = MappedReflect.getInt(d, "TLRPC$Dialog", "unread_poll_votes_count");
                        if (curPolls > 0) {
                            int curTop = MappedReflect.getInt(d, "TLRPC$Dialog", "top_message");
                            int targetPolls = computeInMemoryRepairedSubCounter(
                                    curPolls, curTop, item.clearedPollVotesAtId, item.clearedPollVotesCount,
                                    item.sqlTargetPollVotes);
                            if (targetPolls != curPolls) {
                                MappedReflect.setInt(d, "TLRPC$Dialog", "unread_poll_votes_count", targetPolls);
                                changed = true;
                            }
                        }
                    }
                }
            }
            if (changed) {
                postDialogsNeedReload(account);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    // -------------------------------------------------------------------------
    // Message inspection & reflection helpers
    // -------------------------------------------------------------------------

    private static Map<Long, List<Object>> indexMessagesByDialog(List<?> messages) {
        Map<Long, List<Object>> byDialog = new HashMap<>();
        for (Object msg : messages) {
            if (msg == null) continue;
            Object peer = MappedReflect.getObject(msg, "TLRPC$Message", "peer_id");
            long did = extractPeerDialogId(peer);
            if (did == 0L) continue;
            byDialog.computeIfAbsent(did, k -> new ArrayList<>(2)).add(msg);
        }
        return byDialog;
    }

    private static Boolean findTopMessageOutgoing(List<Object> dlgMsgs, int topMessageId) {
        for (Object msg : dlgMsgs) {
            if (msg == null) continue;
            int id = MappedReflect.getInt(msg, "TLRPC$Message", "id");
            if (id == topMessageId) {
                int flags = MappedReflect.getInt(msg, "TLRPC$Message", "flags");
                return (flags & MSG_FLAG_OUT) != 0;
            }
        }
        return null;
    }

    private static int countIncomingAfterWatermarkIfCovered(List<Object> dlgMsgs, int readMaxId) {
        int minId = Integer.MAX_VALUE;
        int incomingAfter = 0;
        for (Object msg : dlgMsgs) {
            if (msg == null) continue;
            int id = MappedReflect.getInt(msg, "TLRPC$Message", "id");
            if (id <= 0) continue;
            if (id < minId) minId = id;
            if (id > readMaxId) {
                int flags = MappedReflect.getInt(msg, "TLRPC$Message", "flags");
                if ((flags & MSG_FLAG_OUT) == 0) {
                    incomingAfter++;
                }
            }
        }
        // Only treat response messages as complete coverage if the slice reaches at or below readMaxId
        return minId <= readMaxId ? incomingAfter : -1;
    }

    private static boolean isFolderDialog(Object dialog) {
        if (dialog == null) return true;
        if (ClassLoad.isTlInstance(dialog, ClassNames.TLRPC_TL_DIALOG_FOLDER, "TL_dialogFolder")) {
            return true;
        }
        Field f = ReflectHelper.findFieldIfExists(dialog.getClass(), "isFolder");
        if (f != null && f.getType() == boolean.class) {
            try {
                return f.getBoolean(dialog);
            } catch (Throwable ignored) {}
        }
        return false;
    }

    private static long extractDialogId(Object dialog) {
        if (dialog == null) return 0L;
        Field idF = ReflectHelper.findFieldIfExists(dialog.getClass(), "id");
        if (idF != null && idF.getType() == long.class) {
            try {
                long v = idF.getLong(dialog);
                if (v != 0L) return v;
            } catch (Throwable ignored) {}
        }
        Object peer = MappedReflect.getObject(dialog, "TLRPC$Dialog", "peer");
        return extractPeerDialogId(peer);
    }

    private static long extractPeerDialogId(Object peer) {
        return GhostPeerResolver.dialogIdFromPeer(peer);
    }

    private static int resolveAccount(Object controllerObj) {
        int acc = MessagesStorage.resolveAccountFromController(controllerObj);
        return acc >= 0 ? acc : UserConfig.getSelectedAccount();
    }

    private static Object getMessagesControllerInstance(int account) {
        try {
            Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
            if (mcCls == null) return null;
            String getInst = Obfuscate.getMethodName("MessagesController", "getInstance");
            if (getInst == null) return null;
            Method m = ReflectHelper.findMethodExactIfExists(mcCls, getInst, int.class);
            if (m == null) return null;
            m.setAccessible(true);
            return m.invoke(null, account);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object lookupInMemoryDialog(Object mc, long dialogId) {
        if (mc == null || dialogId == 0L) return null;
        try {
            String dictField = Obfuscate.getFieldName("MessagesController", "dialogs_dict");
            Field f = ReflectHelper.findFieldIfExists(mc.getClass(), dictField);
            if (f == null && !"dialogs_dict".equals(dictField)) {
                f = ReflectHelper.findFieldIfExists(mc.getClass(), "dialogs_dict");
            }
            if (f == null) return null;
            f.setAccessible(true);
            Object dict = f.get(mc);
            if (dict == null) return null;
            Method getM = findLsaGetMethod(dict.getClass());
            if (getM == null) return null;
            return getM.invoke(dict, dialogId);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findLsaGetMethod(Class<?> lsaCls) {
        Method named = ReflectHelper.findMethodExactIfExists(lsaCls, "get", long.class);
        if (named != null) {
            named.setAccessible(true);
            return named;
        }
        for (Method m : lsaCls.getMethods()) {
            if (!Modifier.isStatic(m.getModifiers())
                    && m.getParameterCount() == 1
                    && m.getParameterTypes()[0] == long.class
                    && m.getReturnType() == Object.class) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static int getInMemoryDialogTopMessage(int account, long dialogId) {
        Object mc = getMessagesControllerInstance(account);
        Object d = lookupInMemoryDialog(mc, dialogId);
        return d != null ? MappedReflect.getInt(d, "TLRPC$Dialog", "top_message") : 0;
    }

    private static int getInMemoryDialogUnreadMentions(int account, long dialogId) {
        Object mc = getMessagesControllerInstance(account);
        Object d = lookupInMemoryDialog(mc, dialogId);
        return d != null ? Math.max(0, MappedReflect.getInt(d, "TLRPC$Dialog", "unread_mentions_count")) : 0;
    }

    private static int getInMemoryDialogUnreadReactions(int account, long dialogId) {
        Object mc = getMessagesControllerInstance(account);
        Object d = lookupInMemoryDialog(mc, dialogId);
        return d != null ? Math.max(0, MappedReflect.getInt(d, "TLRPC$Dialog", "unread_reactions_count")) : 0;
    }

    private static int getInMemoryDialogUnreadPollVotes(int account, long dialogId) {
        Object mc = getMessagesControllerInstance(account);
        Object d = lookupInMemoryDialog(mc, dialogId);
        return d != null ? Math.max(0, MappedReflect.getInt(d, "TLRPC$Dialog", "unread_poll_votes_count")) : 0;
    }

    private static void rememberServerSubCounters(int account, long dialogId, int mentions, int reactions, int pollVotes) {
        String key = account + ":" + dialogId;
        if (mentions <= 0 && reactions <= 0 && pollVotes <= 0) {
            LAST_SERVER_SUBCOUNTERS.remove(key);
        } else {
            LAST_SERVER_SUBCOUNTERS.put(key, new int[]{
                    Math.max(0, mentions), Math.max(0, reactions), Math.max(0, pollVotes)});
        }
    }

    private static int getKnownServerMentions(int account, long dialogId) {
        int[] vals = LAST_SERVER_SUBCOUNTERS.get(account + ":" + dialogId);
        return vals != null ? vals[0] : 0;
    }

    private static int getKnownServerReactions(int account, long dialogId) {
        int[] vals = LAST_SERVER_SUBCOUNTERS.get(account + ":" + dialogId);
        return vals != null ? vals[1] : 0;
    }

    private static int getKnownServerPollVotes(int account, long dialogId) {
        int[] vals = LAST_SERVER_SUBCOUNTERS.get(account + ":" + dialogId);
        return vals != null && vals.length > 2 ? vals[2] : 0;
    }

    private static int getInMemoryDialogUnreadCount(Object mc, long dialogId) {
        Object d = lookupInMemoryDialog(mc, dialogId);
        return d != null ? MappedReflect.getInt(d, "TLRPC$Dialog", "unread_count") : -1;
    }

    private static void postDialogsNeedReload(int account) {
        try {
            int notifId = getDialogsNeedReloadId();
            if (notifId < 0) return;
            Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATION_CENTER, Utils.classLoader, false);
            if (ncCls == null) return;
            String getInst = Obfuscate.getMethodName("NotificationCenter", "getInstance");
            if (ReflectHelper.findMethodExactIfExists(ncCls, getInst, int.class) == null) return;
            Object instance = ReflectHelper.callStaticMethod(ncCls, getInst, account);
            if (instance == null) return;
            String postName = Obfuscate.getMethodName("NotificationCenter", "postNotificationName");
            Method postMethod = postName != null
                    ? ReflectHelper.findMethodExactIfExists(ncCls, postName, int.class, Object[].class)
                    : null;
            boolean reversed = false;
            if (postMethod == null && postName != null) {
                postMethod = ReflectHelper.findMethodExactIfExists(ncCls, postName, Object[].class, int.class);
                if (postMethod != null) reversed = true;
            }
            if (postMethod == null && !"postNotificationName".equals(postName)) {
                postMethod = ReflectHelper.findMethodExactIfExists(ncCls, "postNotificationName", int.class, Object[].class);
            }
            if (postMethod == null) return;
            postMethod.setAccessible(true);
            if (reversed) {
                postMethod.invoke(instance, (Object) new Object[0], notifId);
            } else {
                postMethod.invoke(instance, notifId, (Object) new Object[0]);
            }
        } catch (Throwable ignored) {}
    }

    private static int getDialogsNeedReloadId() {
        if (cachedDialogsNeedReloadId == Integer.MIN_VALUE) {
            try {
                Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATION_CENTER, Utils.classLoader, false);
                String fName = Obfuscate.getFieldName("NotificationCenter", "dialogsNeedReload");
                if (ncCls != null && ReflectHelper.findFieldIfExists(ncCls, fName) != null) {
                    cachedDialogsNeedReloadId = ReflectHelper.getStaticIntField(ncCls, fName);
                } else {
                    cachedDialogsNeedReloadId = -1;
                }
            } catch (Throwable ignored) {
                cachedDialogsNeedReloadId = -1;
            }
        }
        return cachedDialogsNeedReloadId;
    }

}
