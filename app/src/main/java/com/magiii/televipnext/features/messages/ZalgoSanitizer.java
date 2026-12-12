package com.magiii.televipnext.features.messages;

/**
 * Pure-Java script-safe Zalgo / excessive combining-mark sanitizer with UTF-16 offset remapping
 * so Telegram {@code TLRPC$MessageEntity} spans stay aligned after stripping glitch stacks.
 */
public final class ZalgoSanitizer {

    public static final int MAX_COMBINING_MARKS_PER_BASE = 2;

    public static final class SanitizeResult {
        public final String text;
        public final int[] origToNew;
        public final boolean modified;

        SanitizeResult(String text, int[] origToNew, boolean modified) {
            this.text = text;
            this.origToNew = origToNew;
            this.modified = modified;
        }
    }

    private ZalgoSanitizer() {}

    static boolean isFilterableCombiningMark(int cp) {
        // Always preserve Unicode variation selectors (text/emoji presentation & IVS) and skin tones.
        if ((cp >= 0xFE00 && cp <= 0xFE0F)
                || (cp >= 0xE0100 && cp <= 0xE01EF)
                || (cp >= 0x1F3FB && cp <= 0x1F3FF)) {
            return false;
        }
        int type = Character.getType(cp);
        return type == Character.NON_SPACING_MARK
                || type == Character.ENCLOSING_MARK
                || type == Character.COMBINING_SPACING_MARK;
    }

    /**
     * Zero-allocation fast-path check to avoid creating buffers or offset maps on normal messages.
     */
    public static boolean needsSanitization(CharSequence text) {
        if (text == null || text.length() <= MAX_COMBINING_MARKS_PER_BASE) {
            return false;
        }
        int len = text.length();
        int runCount = 0;
        for (int i = 0; i < len; ) {
            int cp = Character.codePointAt(text, i);
            i += Character.charCount(cp);
            if (isFilterableCombiningMark(cp)) {
                runCount++;
                if (runCount > MAX_COMBINING_MARKS_PER_BASE) {
                    return true;
                }
            } else {
                runCount = 0;
            }
        }
        return false;
    }

    public static String sanitize(String input) {
        if (input == null || !needsSanitization(input)) {
            return input;
        }
        return sanitizeWithMap(input).text;
    }

    /**
     * Strips combining marks beyond {@link #MAX_COMBINING_MARKS_PER_BASE} per base character and
     * builds a UTF-16 {@code origToNew} index table of length {@code input.length() + 1}.
     */
    public static SanitizeResult sanitizeWithMap(String input) {
        if (input == null) {
            return new SanitizeResult("", new int[]{0}, false);
        }
        int len = input.length();
        int[] origToNew = new int[len + 1];
        if (!needsSanitization(input)) {
            for (int i = 0; i <= len; i++) {
                origToNew[i] = i;
            }
            return new SanitizeResult(input, origToNew, false);
        }

        StringBuilder sb = new StringBuilder(len);
        int runCount = 0;
        boolean modified = false;
        for (int i = 0; i < len; ) {
            int cp = Character.codePointAt(input, i);
            int charCount = Character.charCount(cp);
            if (isFilterableCombiningMark(cp)) {
                runCount++;
                if (runCount <= MAX_COMBINING_MARKS_PER_BASE) {
                    int outPos = sb.length();
                    origToNew[i] = outPos;
                    if (charCount == 2) origToNew[i + 1] = outPos + 1;
                    sb.appendCodePoint(cp);
                } else {
                    int outPos = sb.length();
                    origToNew[i] = outPos;
                    if (charCount == 2) origToNew[i + 1] = outPos;
                    modified = true;
                }
            } else {
                runCount = 0;
                int outPos = sb.length();
                origToNew[i] = outPos;
                if (charCount == 2) origToNew[i + 1] = outPos + 1;
                sb.appendCodePoint(cp);
            }
            i += charCount;
        }
        origToNew[len] = sb.length();
        return new SanitizeResult(modified ? sb.toString() : input, origToNew, modified);
    }

    /**
     * Remaps a {@code TLRPC$MessageEntity} UTF-16 {@code [offset, offset + length)} range using an
     * offset table produced by {@link #sanitizeWithMap(String)}.
     */
    public static int[] remapEntityRange(int[] origToNew, int origOffset, int origLength) {
        if (origToNew == null || origToNew.length == 0) {
            return new int[]{origOffset, origLength};
        }
        int maxIdx = origToNew.length - 1;
        int start = Math.max(0, Math.min(origOffset, maxIdx));
        long rawEnd = (long) origOffset + Math.max(0L, origLength);
        int end = (int) Math.max(start, Math.min(rawEnd, maxIdx));
        int newStart = origToNew[start];
        int newEnd = origToNew[end];
        return new int[]{newStart, Math.max(0, newEnd - newStart)};
    }
}
