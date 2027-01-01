package com.magiii.televipnext.features.messages.autosplit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure-Java natural-boundary, UTF-16-surrogate-safe, and entity-preserving splitter for long
 * Telegram messages.
 *
 * <p>Fixes upstream Telegram pre-split defects:
 * <ul>
 *     <li>Never drops characters on hard cuts ({@code nextStart = cut}, never {@code cut + 1}).</li>
 *     <li>Never bisects UTF-16 surrogate pairs, ZWJ emoji sequences, or atomic entities
 *         (custom emojis, mentions, URLs, hashtags, emails, formatted dates).</li>
 *     <li>Picks the <i>closest</i> paragraph / newline / sentence / whitespace boundary within
 *         the lookback window rather than the earliest newline.</li>
 *     <li>Re-slices splittable formatting entities ({@code Bold}, {@code Italic}, {@code Code},
 *         {@code Pre}, {@code Spoiler}, {@code Blockquote}, {@code TextUrl}, etc.) accurately
 *         across chunk boundaries with strict MTProto bounds invariants.</li>
 * </ul>
 */
public final class AutoSplitEngine {

    private static final char ZWJ = '\u200D';
    private static final char VS16 = '\uFE0F';

    public static final class EntitySpan {
        public final int originalIndex;
        public final int offset;
        public final int length;
        public final boolean atomic;
        public final boolean customEmoji;

        public EntitySpan(int originalIndex, int offset, int length, boolean atomic, boolean customEmoji) {
            this.originalIndex = originalIndex;
            this.offset = offset;
            this.length = length;
            this.atomic = atomic;
            this.customEmoji = customEmoji;
        }
    }

    public static final class SlicedEntity {
        public final int originalIndex;
        public final int offset;
        public final int length;

        public SlicedEntity(int originalIndex, int offset, int length) {
            this.originalIndex = originalIndex;
            this.offset = offset;
            this.length = length;
        }
    }

    public static final class Chunk {
        public final String text;
        public final List<SlicedEntity> entities;

        public Chunk(String text, List<SlicedEntity> entities) {
            this.text = text;
            this.entities = entities != null ? entities : Collections.emptyList();
        }
    }

    private AutoSplitEngine() {}

    /**
     * Resolves the effective caption split limit: {@code 1024} standard / {@code 2048} Premium,
     * capped by {@code maxChunkLength} if smaller. Returns {@code -1} for paid Star messages
     * ({@code payStars > 0}) so they are never split.
     */
    public static int resolveCaptionLimit(boolean isRealPremium, int maxChunkLength, long payStars) {
        if (payStars > 0L) {
            return -1;
        }
        int base = isRealPremium
                ? AutoSplitConfig.CAPTION_LIMIT_PREMIUM
                : AutoSplitConfig.CAPTION_LIMIT_STANDARD;
        return maxChunkLength > 0 ? Math.min(base, maxChunkLength) : base;
    }

    /**
     * Splits {@code text} (and its UTF-16 {@code entities}) into ordered non-empty chunks, each
     * guaranteed to have {@code chunk.text.length() <= maxChunkLength} and valid entity bounds.
     */
    public static List<Chunk> split(String text, List<EntitySpan> entities, int maxChunkLength) {
        return split(text, entities, maxChunkLength, maxChunkLength);
    }

    /**
     * Splits {@code text} using {@code firstChunkLimit} for chunk 0 (e.g. media caption limit
     * 1024/2048) and {@code restChunkLimit} for follow-up chunks (e.g. text limit 4096).
     */
    public static List<Chunk> split(
            String text, List<EntitySpan> entities, int firstChunkLimit, int restChunkLimit) {
        if (text == null || text.isEmpty()) {
            return Collections.emptyList();
        }
        int firstLimit = Math.max(16, firstChunkLimit);
        int restLimit = Math.max(16, restChunkLimit);
        List<EntitySpan> safeEntities = sanitizeEntities(entities, text.length());

        if (text.length() <= firstLimit) {
            Chunk single = buildChunk(text, 0, text.length(), safeEntities, false);
            return single != null ? Collections.singletonList(single) : Collections.emptyList();
        }

        List<Chunk> out = new ArrayList<>();
        int totalLen = text.length();
        int start = 0;

        while (start < totalLen) {
            int limit = out.isEmpty() ? firstLimit : restLimit;
            int lookbackMax = Math.min(600, Math.max(120, limit / 3));
            int remaining = totalLen - start;
            if (remaining <= limit) {
                Chunk last = buildChunk(text, start, totalLen, safeEntities, true);
                if (last != null) out.add(last);
                break;
            }

            int hardEnd = start + limit;
            int minCut = Math.max(start + 1, hardEnd - lookbackMax);
            int cut = findBestCut(text, start, hardEnd, minCut);
            boolean consumedDelimiter = (cut < hardEnd && cut > start
                    && (Character.isWhitespace(text.charAt(cut))
                    || (cut > start && Character.isWhitespace(text.charAt(cut - 1)))));

            // Protect atomic entities (custom emojis, mentions, URLs, etc.) from being bisected.
            int adjusted = avoidBisectingAtomicEntities(cut, start, safeEntities);
            if (adjusted != cut) {
                cut = adjusted;
                consumedDelimiter = false;
            }

            // Never split a UTF-16 surrogate pair or ZWJ/VS16 emoji joiner sequence.
            cut = avoidBisectingGraphemeCluster(text, start, cut);

            // Guarantee strict forward progress even on pathological input.
            if (cut <= start) {
                cut = hardEnd;
                if (cut > start + 1 && Character.isHighSurrogate(text.charAt(cut - 1))) {
                    cut--;
                }
                consumedDelimiter = false;
            }

            Chunk chunk = buildChunk(text, start, cut, safeEntities, true);
            if (chunk != null) {
                out.add(chunk);
            }

            // Advance cleanly: on hard cuts, nextStart == cut (ZERO dropped characters!).
            int nextStart = cut;
            if (consumedDelimiter) {
                // First consume inline whitespace delimiters at a mid-line word/sentence split.
                while (nextStart < totalLen
                        && Character.isWhitespace(text.charAt(nextStart))
                        && !isLineBreak(text.charAt(nextStart))
                        && !isCoveredByCustomEmoji(nextStart, safeEntities)) {
                    nextStart++;
                }
                // Then consume line breaks, stopping before any next-line indentation.
                while (nextStart < totalLen
                        && isLineBreak(text.charAt(nextStart))
                        && !isCoveredByCustomEmoji(nextStart, safeEntities)) {
                    nextStart++;
                }
            }
            if (nextStart <= start) {
                nextStart = cut;
            }
            start = nextStart;
        }
        return out;
    }

    private static int findBestCut(String text, int start, int hardEnd, int minCut) {
        // 1. Closest paragraph break (\n\n) scanning backward from hardEnd
        for (int i = hardEnd; i >= minCut + 1; i--) {
            if (text.charAt(i - 1) == '\n' && i >= start + 2 && text.charAt(i - 2) == '\n') {
                return i - 2;
            }
        }
        // 2. Closest single newline (\n) scanning backward from hardEnd
        for (int i = hardEnd; i >= minCut; i--) {
            if (text.charAt(i - 1) == '\n') {
                return i - 1;
            }
        }
        // 3. Closest sentence boundary (. ! ? followed by whitespace, or CJK fullwidth punctuation)
        for (int i = hardEnd; i >= minCut; i--) {
            char prev = text.charAt(i - 1);
            if (prev == '。' || prev == '！' || prev == '？') {
                return i;
            }
            if ((prev == '.' || prev == '!' || prev == '?')
                    && i < text.length() && Character.isWhitespace(text.charAt(i))) {
                return i;
            }
        }
        // 4. Closest whitespace scanning backward from hardEnd (never inside leading indentation)
        int firstNonIndent = start;
        while (firstNonIndent < hardEnd
                && Character.isWhitespace(text.charAt(firstNonIndent))
                && !isLineBreak(text.charAt(firstNonIndent))) {
            firstNonIndent++;
        }
        for (int i = hardEnd; i >= minCut; i--) {
            if (i - 1 > firstNonIndent && Character.isWhitespace(text.charAt(i - 1))) {
                return i - 1;
            }
        }
        // 5. Hard cut at exact limit (caller protects surrogate pairs & atomic entities)
        return hardEnd;
    }

    private static int avoidBisectingAtomicEntities(int cut, int start, List<EntitySpan> entities) {
        if (entities.isEmpty()) return cut;
        int cur = cut;
        for (int pass = 0; pass < 3; pass++) {
            boolean moved = false;
            for (EntitySpan e : entities) {
                if (!e.atomic) continue;
                int eStart = e.offset;
                int eEnd = e.offset + e.length;
                if (eStart < cur && cur < eEnd) {
                    if (eStart > start) {
                        cur = eStart;
                        moved = true;
                    }
                }
            }
            if (!moved) break;
        }
        return cur;
    }

    private static int avoidBisectingGraphemeCluster(String text, int start, int cut) {
        int cur = cut;
        if (cur <= start || cur >= text.length()) return cur;

        // Back up if right in the middle of a surrogate pair
        if (cur > start + 1 && Character.isHighSurrogate(text.charAt(cur - 1))
                && Character.isLowSurrogate(text.charAt(cur))) {
            cur--;
        }

        // Back up out of ZWJ / VS16 / Fitzpatrick skin-tone modifier clusters (bounded to 16 chars)
        int steps = 0;
        while (cur > start + 1 && steps < 16) {
            char cBefore = text.charAt(cur - 1);
            char cAt = text.charAt(cur);
            if (cBefore == ZWJ || cAt == ZWJ || cAt == VS16 || isSkinToneModifierAt(text, cur)) {
                cur--;
                if (cur > start + 1 && Character.isHighSurrogate(text.charAt(cur - 1))
                        && Character.isLowSurrogate(text.charAt(cur))) {
                    cur--;
                }
                steps++;
            } else {
                break;
            }
        }
        return cur;
    }

    private static boolean isSkinToneModifierAt(String text, int idx) {
        if (idx + 1 >= text.length()) return false;
        char hi = text.charAt(idx);
        char lo = text.charAt(idx + 1);
        return hi == '\uD83C' && lo >= '\uDFFB' && lo <= '\uDFFF';
    }

    private static Chunk buildChunk(
            String text, int rawStart, int rawEnd, List<EntitySpan> entities, boolean trimWhitespace) {
        int effStart = rawStart;
        int effEnd = rawEnd;
        if (trimWhitespace) {
            // Leading trim drops blank lines only so code indentation survives.
            while (effStart < effEnd
                    && isLineBreak(text.charAt(effStart))
                    && !isCoveredByCustomEmoji(effStart, entities)) {
                effStart++;
            }
            // Trailing trim strips any dangling whitespace at the end of the chunk.
            while (effEnd > effStart
                    && Character.isWhitespace(text.charAt(effEnd - 1))
                    && !isCoveredByCustomEmoji(effEnd - 1, entities)) {
                effEnd--;
            }
        }
        if (effStart >= effEnd) return null;

        String chunkText = text.substring(effStart, effEnd);
        int chunkLen = chunkText.length();
        List<SlicedEntity> sliced = new ArrayList<>();
        for (EntitySpan e : entities) {
            int eStart = e.offset;
            int eEnd = e.offset + e.length;
            if (eEnd <= effStart || eStart >= effEnd) continue;

            int s = Math.max(eStart, effStart) - effStart;
            int end = Math.min(eEnd, effEnd) - effStart;
            if (s < 0) s = 0;
            if (end > chunkLen) end = chunkLen;
            int len = end - s;
            if (len > 0) {
                sliced.add(new SlicedEntity(e.originalIndex, s, len));
            }
        }
        return new Chunk(chunkText, sliced);
    }

    private static boolean isLineBreak(char c) {
        return c == '\n' || c == '\r';
    }

    private static boolean isCoveredByCustomEmoji(int pos, List<EntitySpan> entities) {
        for (EntitySpan e : entities) {
            if (e.customEmoji && pos >= e.offset && pos < e.offset + e.length) {
                return true;
            }
        }
        return false;
    }

    private static List<EntitySpan> sanitizeEntities(List<EntitySpan> entities, int textLen) {
        if (entities == null || entities.isEmpty()) return Collections.emptyList();
        List<EntitySpan> out = new ArrayList<>(entities.size());
        for (EntitySpan e : entities) {
            if (e == null || e.length <= 0 || e.offset < 0 || e.offset >= textLen) continue;
            int clampedLen = Math.min(e.length, textLen - e.offset);
            if (clampedLen > 0) {
                out.add(new EntitySpan(e.originalIndex, e.offset, clampedLen, e.atomic, e.customEmoji));
            }
        }
        return out;
    }
}
