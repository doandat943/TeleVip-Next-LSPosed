package com.magiii.televipnext.features.chats;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java eligibility policy, per-(account, dialog) latest-message slot tracker, and UTF-16
 * entity offset merger for Auto-Merge Consecutive Outgoing Messages.
 */
public final class AutoMergePolicy {

    public static final int MAX_COMBINED_UTF16_LENGTH = 4096;
    public static final int EDIT_FLAG_ENTITIES = 1 << 3;   // 0x8
    public static final int EDIT_FLAG_MESSAGE = 1 << 11;   // 0x800
    public static final String MERGE_SEPARATOR = "\n";

    public static final class EntityItem {
        public final int offset;
        public final int length;
        public final Object nativeEntity;

        public EntityItem(int offset, int length, Object nativeEntity) {
            this.offset = offset;
            this.length = length;
            this.nativeEntity = nativeEntity;
        }
    }

    public static final class Slot {
        public final int account;
        public final long dialogId;
        public final int topicId;
        public final int messageId;
        public final int replyToMsgId;
        public final String text;
        public final List<EntityItem> entities;
        public final long sentAtMs;
        public final boolean sentBySelf;
        public boolean isStillLatest;
        public boolean inFlight;

        public Slot(
                int account,
                long dialogId,
                int topicId,
                int messageId,
                int replyToMsgId,
                String text,
                List<EntityItem> entities,
                long sentAtMs,
                boolean sentBySelf,
                boolean isStillLatest) {
            this.account = account;
            this.dialogId = dialogId;
            this.topicId = topicId;
            this.messageId = messageId;
            this.replyToMsgId = replyToMsgId;
            this.text = text;
            this.entities = entities != null
                    ? new ArrayList<>(entities)
                    : Collections.emptyList();
            this.sentAtMs = sentAtMs;
            this.sentBySelf = sentBySelf;
            this.isStillLatest = isStillLatest;
            this.inFlight = false;
        }
    }

    public static final class Candidate {
        public final int account;
        public final long dialogId;
        public final int topicId;
        public final int replyToMsgId;
        public final String text;
        public final List<EntityItem> entities;
        public final boolean pureText;
        public final boolean scheduled;
        public final boolean forward;
        public final long payStars;
        public final boolean hasWebPage;
        public final boolean hasRichMessage;
        public final boolean hasRetryMessageObject;
        public final boolean hasEffect;

        public Candidate(
                int account,
                long dialogId,
                int topicId,
                int replyToMsgId,
                String text,
                List<EntityItem> entities,
                boolean pureText,
                boolean scheduled,
                boolean forward,
                long payStars,
                boolean hasWebPage,
                boolean hasRichMessage,
                boolean hasRetryMessageObject,
                boolean hasEffect) {
            this.account = account;
            this.dialogId = dialogId;
            this.topicId = topicId;
            this.replyToMsgId = replyToMsgId;
            this.text = text;
            this.entities = entities != null
                    ? new ArrayList<>(entities)
                    : Collections.emptyList();
            this.pureText = pureText;
            this.scheduled = scheduled;
            this.forward = forward;
            this.payStars = payStars;
            this.hasWebPage = hasWebPage;
            this.hasRichMessage = hasRichMessage;
            this.hasRetryMessageObject = hasRetryMessageObject;
            this.hasEffect = hasEffect;
        }
    }

    public static final class MergeResult {
        public final boolean eligible;
        public final String reason;
        public final String mergedText;
        public final List<EntityItem> mergedEntities;

        private MergeResult(boolean eligible, String reason, String mergedText, List<EntityItem> mergedEntities) {
            this.eligible = eligible;
            this.reason = reason;
            this.mergedText = mergedText;
            this.mergedEntities = mergedEntities;
        }

        public static MergeResult reject(String reason) {
            return new MergeResult(false, reason, null, Collections.emptyList());
        }

        public static MergeResult accept(String mergedText, List<EntityItem> mergedEntities) {
            return new MergeResult(true, "ok", mergedText, mergedEntities);
        }
    }

    private final Map<String, Slot> slots = new HashMap<>();
    private final Map<String, Long> invalidatedAtMs = new HashMap<>();

    public synchronized void recordOutgoing(Slot slot) {
        if (slot == null || slot.dialogId == 0L || slot.messageId <= 0) return;
        String key = key(slot.account, slot.dialogId);
        if (!slot.sentBySelf || slot.text == null || slot.text.isEmpty() || isBotCommand(slot.text)) {
            slots.remove(key);
            invalidatedAtMs.put(key, slot.sentAtMs);
            return;
        }
        Slot existing = slots.get(key);
        if (existing != null && existing.messageId > slot.messageId) {
            return;
        }
        slots.put(key, slot);
        invalidatedAtMs.remove(key);
    }

    /** Invalidates the tracked slot when an incoming, non-text, deleted, or externally edited message appears. */
    public synchronized void invalidate(int account, long dialogId, long nowMs) {
        if (dialogId == 0L) return;
        String key = key(account, dialogId);
        slots.remove(key);
        invalidatedAtMs.put(key, nowMs);
    }

    /** Invalidates only if the affected message ID matches the currently tracked slot and text changed externally. */
    public synchronized void invalidateIfExternalEdit(
            int account, long dialogId, int msgId, String editedText, long nowMs) {
        if (dialogId == 0L || msgId <= 0) return;
        String key = key(account, dialogId);
        Slot s = slots.get(key);
        if (s != null && s.messageId == msgId) {
            if (editedText != null && editedText.equals(s.text)) {
                // Echo of our own committed merge edit; keep slot eligible for chaining.
                return;
            }
            slots.remove(key);
            invalidatedAtMs.put(key, nowMs);
        }
    }

    /** Invalidates all slots across a dialog list or when message ID matches any slot in that account. */
    public synchronized void invalidateIfAnyMessageDeleted(int account, List<Integer> msgIds, long nowMs) {
        if (msgIds == null || msgIds.isEmpty()) return;
        List<String> toRemove = null;
        for (Map.Entry<String, Slot> e : slots.entrySet()) {
            Slot s = e.getValue();
            if (s.account == account && msgIds.contains(s.messageId)) {
                if (toRemove == null) toRemove = new ArrayList<>();
                toRemove.add(e.getKey());
            }
        }
        if (toRemove != null) {
            for (String k : toRemove) {
                slots.remove(k);
                invalidatedAtMs.put(k, nowMs);
            }
        }
    }

    public synchronized Slot getSlot(int account, long dialogId) {
        return slots.get(key(account, dialogId));
    }

    public synchronized boolean isInvalidatedAfter(int account, long dialogId, long msgSentAtMs) {
        Long inv = invalidatedAtMs.get(key(account, dialogId));
        return inv != null && inv >= msgSentAtMs;
    }

    public synchronized boolean tryMarkInFlight(int account, long dialogId, int expectedMessageId) {
        Slot s = slots.get(key(account, dialogId));
        if (s == null || s.messageId != expectedMessageId || s.inFlight || !s.isStillLatest) {
            return false;
        }
        s.inFlight = true;
        return true;
    }

    public synchronized void clearInFlight(int account, long dialogId, int expectedMessageId) {
        Slot s = slots.get(key(account, dialogId));
        if (s != null && s.messageId == expectedMessageId) {
            s.inFlight = false;
        }
    }

    public synchronized void commitMerged(
            int account, long dialogId, int messageId, String mergedText, List<EntityItem> mergedEntities) {
        Slot s = slots.get(key(account, dialogId));
        if (s == null || s.messageId != messageId) return;
        Slot updated = new Slot(
                s.account, s.dialogId, s.topicId, s.messageId, s.replyToMsgId,
                mergedText, mergedEntities, s.sentAtMs, s.sentBySelf, s.isStillLatest);
        slots.put(key(account, dialogId), updated);
    }

    public synchronized void clear() {
        slots.clear();
        invalidatedAtMs.clear();
    }

    public static boolean isEncryptedDialog(long dialogId) {
        return (dialogId & 0x4000000000000000L) != 0L
                && (dialogId & 0x8000000000000000L) == 0L;
    }

    public static MergeResult evaluate(Slot prev, Candidate next, long nowMs, int windowSec) {
        if (prev == null) return MergeResult.reject("no_prev");
        if (!prev.sentBySelf) return MergeResult.reject("prev_not_self");
        if (!prev.isStillLatest) return MergeResult.reject("prev_not_latest");
        if (prev.inFlight) return MergeResult.reject("in_flight");
        if (prev.messageId <= 0) return MergeResult.reject("pending_id");
        if (next == null) return MergeResult.reject("no_next");
        if (!next.pureText) return MergeResult.reject("next_not_pure_text");
        if (next.scheduled) return MergeResult.reject("scheduled");
        if (next.forward) return MergeResult.reject("forward");
        if (next.payStars > 0L) return MergeResult.reject("paid_stars");
        if (next.hasWebPage || next.hasRichMessage || next.hasRetryMessageObject || next.hasEffect) {
            return MergeResult.reject("rich_or_special");
        }
        if (prev.account != next.account || prev.dialogId != next.dialogId || prev.dialogId == 0L) {
            return MergeResult.reject("peer_mismatch");
        }
        if (isEncryptedDialog(prev.dialogId) || isEncryptedDialog(next.dialogId)) {
            return MergeResult.reject("encrypted_dialog");
        }
        if (prev.topicId != next.topicId) return MergeResult.reject("topic_mismatch");
        if (prev.replyToMsgId != next.replyToMsgId) return MergeResult.reject("reply_mismatch");
        if (windowSec <= 0) return MergeResult.reject("window_disabled");
        long windowMs = windowSec * 1000L;
        if (nowMs < prev.sentAtMs || (nowMs - prev.sentAtMs) > windowMs) {
            return MergeResult.reject("window_expired");
        }
        if (prev.text == null || prev.text.isEmpty() || next.text == null || next.text.isEmpty()) {
            return MergeResult.reject("empty_text");
        }
        if (isBotCommand(prev.text) || isBotCommand(next.text)) {
            return MergeResult.reject("bot_command");
        }
        long combinedLen = (long) prev.text.length() + MERGE_SEPARATOR.length() + next.text.length();
        if (combinedLen > MAX_COMBINED_UTF16_LENGTH) {
            return MergeResult.reject("too_long");
        }
        String merged = prev.text + MERGE_SEPARATOR + next.text;
        List<EntityItem> mergedEnts = mergeEntities(
                prev.text.length(), next.text.length(), prev.entities, next.entities);
        return MergeResult.accept(merged, mergedEnts);
    }

    /**
     * Merges UTF-16 entity ranges across {@code prev + "\n" + next}, shifting {@code next}
     * entity offsets by {@code prevLen + 1} and clamping/dropping any out-of-bounds items.
     */
    public static List<EntityItem> mergeEntities(
            int prevLen, int nextLen, List<EntityItem> prevEnts, List<EntityItem> nextEnts) {
        int totalLen = prevLen + MERGE_SEPARATOR.length() + nextLen;
        List<EntityItem> out = new ArrayList<>();
        if (prevEnts != null) {
            for (EntityItem e : prevEnts) {
                if (e == null || e.length <= 0 || e.offset < 0 || e.offset >= prevLen) continue;
                int len = Math.min(e.length, prevLen - e.offset);
                if (len > 0) {
                    out.add(new EntityItem(e.offset, len, e.nativeEntity));
                }
            }
        }
        int shift = prevLen + MERGE_SEPARATOR.length();
        if (nextEnts != null) {
            for (EntityItem e : nextEnts) {
                if (e == null || e.length <= 0 || e.offset < 0 || e.offset >= nextLen) continue;
                int clampedLen = Math.min(e.length, nextLen - e.offset);
                int shiftedOff = e.offset + shift;
                if (clampedLen > 0 && shiftedOff + clampedLen <= totalLen) {
                    out.add(new EntityItem(shiftedOff, clampedLen, e.nativeEntity));
                }
            }
        }
        return out;
    }

    /** Normalizes Telegram's reply header / SendMessageParams thread IDs to {@code [topicId, replyToMsgId]}. */
    public static int[] normalizeThreadIds(int topId, int replyId, boolean forumTopic) {
        int t = Math.max(0, topId);
        int r = Math.max(0, replyId);
        if (t > 0) {
            return new int[]{t, r == 0 ? t : r};
        }
        if (forumTopic && r > 0) {
            return new int[]{r, r};
        }
        return new int[]{0, r};
    }

    /** Clamps Telegram server Unix seconds against slight positive clock skew relative to {@code nowMs}. */
    public static long serverDateSecToSentAtMs(int msgDateSec, long nowMs) {
        if (msgDateSec <= 0) return nowMs;
        long ms = msgDateSec * 1000L;
        if (ms > nowMs && (ms - nowMs) <= 15_000L) {
            return nowMs;
        }
        return ms;
    }

    public static int computeEditFlags(boolean hasEntities) {
        return EDIT_FLAG_MESSAGE | (hasEntities ? EDIT_FLAG_ENTITIES : 0);
    }

    public static boolean isBotCommand(String text) {
        if (text == null) return false;
        String trimmed = text.trim();
        return !trimmed.isEmpty() && trimmed.charAt(0) == '/';
    }

    private static String key(int account, long dialogId) {
        return account + ":" + dialogId;
    }
}
