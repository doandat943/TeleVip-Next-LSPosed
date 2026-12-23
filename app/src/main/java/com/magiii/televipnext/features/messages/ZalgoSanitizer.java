package com.magiii.televipnext.features.messages;

/**
 * Pure-Java script-safe sanitizer for Zalgo stacks, glitch enclosing marks, bidi spoofing
 * overrides, invisible filler/tag spam, and ultra-wide ligature bombs, with UTF-16 offset
 * remapping so Telegram {@code TLRPC$MessageEntity} and Android {@code Spanned} spans stay aligned.
 */
public final class ZalgoSanitizer {

    public static final int MAX_COMBINING_MARKS_PER_BASE = 2;
    private static final int MAX_BRAILLE_BLANK_RUN = 2;
    private static final int MAX_SUBDIVISION_FLAG_TAGS = 30;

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

    /**
     * Fast-lane predicate for BMP ranges guaranteed by Unicode to contain only visible non-combining
     * base glyphs (no controls, whitespace, combining marks, bidi formatters, or invisible fillers).
     */
    private static boolean isSafeVisibleBmp(char c) {
        return (c > 0x20 && c < 0x7F)
                || (c > 0xA0 && c < 0x0300 && c != 0xAD)
                || (c >= 0x0400 && c <= 0x04FF && (c < 0x0483 || c > 0x0489))
                || (c >= 0x0620 && c <= 0x064A)
                || (c >= 0x0E01 && c <= 0x0E2E)
                || (c >= 0x1E00 && c <= 0x1EFF)
                || (c >= 0x3041 && c <= 0x3096)
                || (c >= 0x30A1 && c <= 0x30FA)
                || (c >= 0x4E00 && c <= 0x9FFF)
                || (c >= 0xAC00 && c <= 0xD7A3);
    }

    static boolean isVariationSelector(int cp) {
        return (cp >= 0xFE00 && cp <= 0xFE0F)
                || (cp >= 0xE0100 && cp <= 0xE01EF);
    }

    static boolean isSkinToneModifier(int cp) {
        return cp >= 0x1F3FB && cp <= 0x1F3FF;
    }

    private static boolean isCombiningMarkType(int type) {
        return type == Character.NON_SPACING_MARK
                || type == Character.ENCLOSING_MARK
                || type == Character.COMBINING_SPACING_MARK;
    }

    /**
     * Abusive characters whose Unicode General Category is NOT sufficient to distinguish them
     * (bidi force-overrides in Cf, CGJ/deprecated Khmer in Mn, Hangul fillers in Lo, etc.).
     * All enclosing glitch marks (Me except U+20E3) and C0/C1 controls are handled by General Category.
     */
    private static boolean isAlwaysStrippedCodePoint(int cp, int type) {
        if (type == Character.ENCLOSING_MARK) {
            return cp != 0x20E3; // Strips Cyrillic 0488/0489/A670..A672, 1ABE, 20DD..20E0, 20E2, 20E4
        }
        if (type == Character.CONTROL) {
            return cp != '\n' && cp != '\r' && cp != '\t' && cp != 0x0085;
        }
        return cp == 0x202D || cp == 0x202E // LRO / RLO bidi force-overrides
                || cp == 0x034F // Combining Grapheme Joiner
                || cp == 0x115F || cp == 0x1160 // Hangul fillers (Lo)
                || cp == 0x17B4 || cp == 0x17B5 // Khmer deprecated invisible vowels
                || cp == 0x180E // Mongolian vowel separator
                || (cp >= 0x2061 && cp <= 0x2064) // Invisible math operators
                || cp == 0xFEFF; // BOM / ZWNBSP
    }

    private static boolean isUnicodeTagChar(int cp) {
        return cp >= 0xE0000 && cp <= 0xE007F;
    }

    private static boolean isSubdivisionTagBody(int cp) {
        return (cp >= 0xE0030 && cp <= 0xE0039) || (cp >= 0xE0061 && cp <= 0xE007A);
    }

    private static boolean isBidiOpenEmbed(int cp) {
        return cp == 0x202A || cp == 0x202B;
    }

    private static boolean isBidiOpenIsolate(int cp) {
        return cp == 0x2066 || cp == 0x2067 || cp == 0x2068;
    }

    private static boolean isBidiFormat(int cp) {
        return isBidiOpenEmbed(cp) || cp == 0x202C || isBidiOpenIsolate(cp) || cp == 0x2069;
    }

    private static boolean isZeroWidthFormat(int cp) {
        return (cp >= 0x200B && cp <= 0x200F)
                || cp == 0x00AD
                || cp == 0x2060
                || cp == 0x061C;
    }

    private static boolean isBlankFiller(int cp) {
        return cp == 0x3164 || cp == 0xFFA0;
    }

    private static boolean isUltraWideLigature(int cp) {
        return cp == 0xFDF2 || cp == 0xFDFA || cp == 0xFDFB || cp == 0xFDFD;
    }

    private static boolean isLineSeparatorToSpace(int cp, int type, boolean singleLine) {
        if (cp == 0x0085
                || type == Character.LINE_SEPARATOR
                || type == Character.PARAGRAPH_SEPARATOR) {
            return true;
        }
        return singleLine && (cp == '\n' || cp == '\r' || cp == '\t');
    }

    private static boolean isKeycapBase(int cp) {
        return (cp >= '0' && cp <= '9') || cp == '#' || cp == '*';
    }

    private static boolean isWhitespaceType(int cp, int type) {
        return type == Character.SPACE_SEPARATOR
                || cp == '\n' || cp == '\r' || cp == '\t'
                || Character.isWhitespace(cp);
    }

    private static int matchValidSubdivisionFlagTags(CharSequence text, int tagStart) {
        int len = text.length();
        int idx = tagStart;
        int bodyCount = 0;
        while (idx < len) {
            int cp = Character.codePointAt(text, idx);
            int cc = Character.charCount(cp);
            if (isSubdivisionTagBody(cp)) {
                bodyCount++;
                if (bodyCount > MAX_SUBDIVISION_FLAG_TAGS) return -1;
                idx += cc;
            } else if (cp == 0xE007F) {
                return bodyCount >= 2 ? idx + cc : -1;
            } else {
                return -1;
            }
        }
        return -1;
    }

    /**
     * Zero-allocation fast-path check to avoid creating buffers or offset maps on normal text.
     */
    public static boolean needsSanitization(CharSequence text) {
        return needsSanitization(text, false);
    }

    public static boolean needsSanitization(CharSequence text, boolean singleLine) {
        if (text == null || text.length() == 0) {
            return false;
        }
        int len = text.length();
        boolean hasVisibleBase = false;
        int lastVisibleBase = 0;
        int markRun = 0;
        int zwRun = 0;
        int vsRun = 0;
        int fillerRun = 0;
        int brailleRun = 0;
        int wideLigRun = 0;
        int embedDepth = 0;
        int isolateDepth = 0;
        int validFlagTagEnd = -1;

        for (int i = 0; i < len; ) {
            char c = text.charAt(i);
            if (isSafeVisibleBmp(c)) {
                hasVisibleBase = true;
                lastVisibleBase = c;
                markRun = 0;
                zwRun = 0;
                vsRun = 0;
                fillerRun = 0;
                brailleRun = 0;
                wideLigRun = 0;
                i++;
                continue;
            }
            if (c == ' ') {
                hasVisibleBase = false;
                lastVisibleBase = 0;
                markRun = 0;
                zwRun = 0;
                vsRun = 0;
                fillerRun = 0;
                brailleRun = 0;
                wideLigRun = 0;
                i++;
                continue;
            }

            int cp = Character.codePointAt(text, i);
            int cc = Character.charCount(cp);
            int type = Character.getType(cp);

            if (isLineSeparatorToSpace(cp, type, singleLine) || isAlwaysStrippedCodePoint(cp, type)) {
                return true;
            }
            if (isUnicodeTagChar(cp)) {
                if (i >= validFlagTagEnd) {
                    return true;
                }
                i += cc;
                continue;
            }
            if (isBidiOpenEmbed(cp)) {
                embedDepth++;
                i += cc;
                continue;
            }
            if (cp == 0x202C) {
                if (embedDepth == 0) return true;
                embedDepth--;
                i += cc;
                continue;
            }
            if (isBidiOpenIsolate(cp)) {
                isolateDepth++;
                i += cc;
                continue;
            }
            if (cp == 0x2069) {
                if (isolateDepth == 0) return true;
                isolateDepth--;
                i += cc;
                continue;
            }
            if (isVariationSelector(cp)) {
                vsRun++;
                if (vsRun > 1) return true;
                zwRun = 0;
                fillerRun = 0;
                brailleRun = 0;
                wideLigRun = 0;
                i += cc;
                continue;
            }
            if (isZeroWidthFormat(cp)) {
                zwRun++;
                if (zwRun > 1) return true;
                vsRun = 0;
                fillerRun = 0;
                brailleRun = 0;
                wideLigRun = 0;
                i += cc;
                continue;
            }
            if (cp == 0x20E3) {
                if (!hasVisibleBase || !isKeycapBase(lastVisibleBase) || markRun > 0) {
                    return true;
                }
                markRun++;
                zwRun = 0;
                vsRun = 0;
                fillerRun = 0;
                brailleRun = 0;
                wideLigRun = 0;
                i += cc;
                continue;
            }
            if (isCombiningMarkType(type) && !isSkinToneModifier(cp)) {
                if (!hasVisibleBase) return true;
                markRun++;
                if (markRun > MAX_COMBINING_MARKS_PER_BASE) return true;
                zwRun = 0;
                vsRun = 0;
                fillerRun = 0;
                brailleRun = 0;
                wideLigRun = 0;
                i += cc;
                continue;
            }

            zwRun = 0;
            vsRun = 0;
            markRun = 0;
            if (isBlankFiller(cp)) {
                fillerRun++;
                brailleRun = 0;
                wideLigRun = 0;
                hasVisibleBase = false;
                lastVisibleBase = 0;
                if (fillerRun > 1) return true;
            } else if (cp == 0x2800) {
                brailleRun++;
                fillerRun = 0;
                wideLigRun = 0;
                hasVisibleBase = false;
                lastVisibleBase = 0;
                if (brailleRun > MAX_BRAILLE_BLANK_RUN) return true;
            } else if (isUltraWideLigature(cp)) {
                wideLigRun++;
                fillerRun = 0;
                brailleRun = 0;
                hasVisibleBase = true;
                lastVisibleBase = cp;
                if (wideLigRun > 1) return true;
            } else if (isWhitespaceType(cp, type)) {
                fillerRun = 0;
                brailleRun = 0;
                wideLigRun = 0;
                hasVisibleBase = false;
                lastVisibleBase = 0;
            } else {
                fillerRun = 0;
                brailleRun = 0;
                wideLigRun = 0;
                hasVisibleBase = true;
                lastVisibleBase = cp;
                if (cp == 0x1F3F4 && i + cc < len) {
                    int nextCp = Character.codePointAt(text, i + cc);
                    if (isSubdivisionTagBody(nextCp)) {
                        int end = matchValidSubdivisionFlagTags(text, i + cc);
                        if (end > 0) {
                            validFlagTagEnd = end;
                        }
                    }
                }
            }
            i += cc;
        }
        return embedDepth > 0 || isolateDepth > 0;
    }

    public static String sanitize(String input) {
        if (input == null || !needsSanitization(input, false)) {
            return input;
        }
        return sanitizeWithMap(input, false).text;
    }

    public static String sanitizeSingleLine(String input) {
        if (input == null || !needsSanitization(input, true)) {
            return input;
        }
        return sanitizeWithMap(input, true).text;
    }

    public static SanitizeResult sanitizeWithMap(String input) {
        return sanitizeWithMap(input, false);
    }

    /**
     * Strips/normalizes abusive Unicode sequences and builds a UTF-16 {@code origToNew} index
     * table of length {@code input.length() + 1}.
     */
    public static SanitizeResult sanitizeWithMap(String input, boolean singleLine) {
        if (input == null) {
            return new SanitizeResult("", new int[]{0}, false);
        }
        int len = input.length();
        int[] origToNew = new int[len + 1];
        if (!needsSanitization(input, singleLine)) {
            for (int i = 0; i <= len; i++) {
                origToNew[i] = i;
            }
            return new SanitizeResult(input, origToNew, false);
        }

        boolean[] dropBidi = computeUnmatchedBidiDrops(input);
        StringBuilder sb = new StringBuilder(len);

        boolean hasVisibleBase = false;
        int lastVisibleBase = 0;
        int markRun = 0;
        int zwRun = 0;
        int vsRun = 0;
        int fillerRun = 0;
        int brailleRun = 0;
        int wideLigRun = 0;
        int validFlagTagEnd = -1;
        boolean modified = false;

        for (int i = 0; i < len; ) {
            char c = input.charAt(i);
            if (isSafeVisibleBmp(c)) {
                origToNew[i] = sb.length();
                sb.append(c);
                hasVisibleBase = true;
                lastVisibleBase = c;
                markRun = 0;
                zwRun = 0;
                vsRun = 0;
                fillerRun = 0;
                brailleRun = 0;
                wideLigRun = 0;
                i++;
                continue;
            }
            if (c == ' ') {
                origToNew[i] = sb.length();
                sb.append(' ');
                hasVisibleBase = false;
                lastVisibleBase = 0;
                markRun = 0;
                zwRun = 0;
                vsRun = 0;
                fillerRun = 0;
                brailleRun = 0;
                wideLigRun = 0;
                i++;
                continue;
            }

            int cp = Character.codePointAt(input, i);
            int cc = Character.charCount(cp);
            int type = Character.getType(cp);
            int outPos = sb.length();

            if (isLineSeparatorToSpace(cp, type, singleLine)) {
                origToNew[i] = outPos;
                if (cc == 2) origToNew[i + 1] = outPos;
                sb.append(' ');
                hasVisibleBase = false;
                lastVisibleBase = 0;
                markRun = 0;
                zwRun = 0;
                vsRun = 0;
                fillerRun = 0;
                brailleRun = 0;
                wideLigRun = 0;
                modified = true;
                i += cc;
                continue;
            }
            if (isAlwaysStrippedCodePoint(cp, type)) {
                mapDropped(origToNew, i, cc, outPos);
                modified = true;
                i += cc;
                continue;
            }
            if (isUnicodeTagChar(cp)) {
                if (i < validFlagTagEnd) {
                    mapKept(origToNew, sb, i, cc, cp);
                } else {
                    mapDropped(origToNew, i, cc, outPos);
                    modified = true;
                }
                i += cc;
                continue;
            }
            if (isBidiFormat(cp)) {
                if (dropBidi != null && dropBidi[i]) {
                    mapDropped(origToNew, i, cc, outPos);
                    modified = true;
                } else {
                    mapKept(origToNew, sb, i, cc, cp);
                }
                i += cc;
                continue;
            }
            if (isVariationSelector(cp)) {
                if (vsRun < 1) {
                    vsRun++;
                    zwRun = 0;
                    fillerRun = 0;
                    brailleRun = 0;
                    wideLigRun = 0;
                    mapKept(origToNew, sb, i, cc, cp);
                } else {
                    mapDropped(origToNew, i, cc, outPos);
                    modified = true;
                }
                i += cc;
                continue;
            }
            if (isZeroWidthFormat(cp)) {
                if (zwRun < 1) {
                    zwRun++;
                    vsRun = 0;
                    fillerRun = 0;
                    brailleRun = 0;
                    wideLigRun = 0;
                    mapKept(origToNew, sb, i, cc, cp);
                } else {
                    mapDropped(origToNew, i, cc, outPos);
                    modified = true;
                }
                i += cc;
                continue;
            }
            if (cp == 0x20E3) {
                if (hasVisibleBase && isKeycapBase(lastVisibleBase) && markRun == 0) {
                    markRun++;
                    zwRun = 0;
                    vsRun = 0;
                    fillerRun = 0;
                    brailleRun = 0;
                    wideLigRun = 0;
                    mapKept(origToNew, sb, i, cc, cp);
                } else {
                    mapDropped(origToNew, i, cc, outPos);
                    modified = true;
                }
                i += cc;
                continue;
            }
            if (isCombiningMarkType(type) && !isSkinToneModifier(cp)) {
                if (hasVisibleBase && markRun < MAX_COMBINING_MARKS_PER_BASE) {
                    markRun++;
                    zwRun = 0;
                    vsRun = 0;
                    fillerRun = 0;
                    brailleRun = 0;
                    wideLigRun = 0;
                    mapKept(origToNew, sb, i, cc, cp);
                } else {
                    mapDropped(origToNew, i, cc, outPos);
                    modified = true;
                }
                i += cc;
                continue;
            }

            if (isBlankFiller(cp)) {
                if (fillerRun < 1) {
                    fillerRun++;
                    brailleRun = 0;
                    wideLigRun = 0;
                    zwRun = 0;
                    vsRun = 0;
                    markRun = 0;
                    hasVisibleBase = false;
                    lastVisibleBase = 0;
                    mapKept(origToNew, sb, i, cc, cp);
                } else {
                    mapDropped(origToNew, i, cc, outPos);
                    modified = true;
                }
            } else if (cp == 0x2800) {
                if (brailleRun < MAX_BRAILLE_BLANK_RUN) {
                    brailleRun++;
                    fillerRun = 0;
                    wideLigRun = 0;
                    zwRun = 0;
                    vsRun = 0;
                    markRun = 0;
                    hasVisibleBase = false;
                    lastVisibleBase = 0;
                    mapKept(origToNew, sb, i, cc, cp);
                } else {
                    mapDropped(origToNew, i, cc, outPos);
                    modified = true;
                }
            } else if (isUltraWideLigature(cp)) {
                if (wideLigRun < 1) {
                    wideLigRun++;
                    fillerRun = 0;
                    brailleRun = 0;
                    zwRun = 0;
                    vsRun = 0;
                    markRun = 0;
                    hasVisibleBase = true;
                    lastVisibleBase = cp;
                    mapKept(origToNew, sb, i, cc, cp);
                } else {
                    mapDropped(origToNew, i, cc, outPos);
                    modified = true;
                }
            } else if (isWhitespaceType(cp, type)) {
                fillerRun = 0;
                brailleRun = 0;
                wideLigRun = 0;
                zwRun = 0;
                vsRun = 0;
                markRun = 0;
                hasVisibleBase = false;
                lastVisibleBase = 0;
                mapKept(origToNew, sb, i, cc, cp);
            } else {
                fillerRun = 0;
                brailleRun = 0;
                wideLigRun = 0;
                zwRun = 0;
                vsRun = 0;
                markRun = 0;
                hasVisibleBase = true;
                lastVisibleBase = cp;
                if (cp == 0x1F3F4 && i + cc < len) {
                    int nextCp = Character.codePointAt(input, i + cc);
                    if (isSubdivisionTagBody(nextCp)) {
                        int end = matchValidSubdivisionFlagTags(input, i + cc);
                        if (end > 0) {
                            validFlagTagEnd = end;
                        }
                    }
                }
                mapKept(origToNew, sb, i, cc, cp);
            }
            i += cc;
        }
        origToNew[len] = sb.length();
        return new SanitizeResult(modified ? sb.toString() : input, origToNew, modified);
    }

    private static void mapKept(int[] origToNew, StringBuilder sb, int i, int cc, int cp) {
        int outPos = sb.length();
        origToNew[i] = outPos;
        if (cc == 2) origToNew[i + 1] = outPos + 1;
        sb.appendCodePoint(cp);
    }

    private static void mapDropped(int[] origToNew, int i, int cc, int outPos) {
        origToNew[i] = outPos;
        if (cc == 2) origToNew[i + 1] = outPos;
    }

    private static boolean[] computeUnmatchedBidiDrops(String input) {
        int len = input.length();
        boolean anyBidi = false;
        for (int i = 0; i < len; i++) {
            if (isBidiFormat(input.charAt(i))) {
                anyBidi = true;
                break;
            }
        }
        if (!anyBidi) return null;

        boolean[] drop = new boolean[len];
        int[] embedStack = new int[16];
        int embedTop = 0;
        int[] isoStack = new int[16];
        int isoTop = 0;

        for (int i = 0; i < len; i++) {
            char c = input.charAt(i);
            if (isBidiOpenEmbed(c)) {
                if (embedTop == embedStack.length) {
                    embedStack = java.util.Arrays.copyOf(embedStack, embedStack.length * 2);
                }
                embedStack[embedTop++] = i;
            } else if (c == 0x202C) {
                if (embedTop > 0) {
                    embedTop--;
                } else {
                    drop[i] = true;
                }
            } else if (isBidiOpenIsolate(c)) {
                if (isoTop == isoStack.length) {
                    isoStack = java.util.Arrays.copyOf(isoStack, isoStack.length * 2);
                }
                isoStack[isoTop++] = i;
            } else if (c == 0x2069) {
                if (isoTop > 0) {
                    isoTop--;
                } else {
                    drop[i] = true;
                }
            }
        }
        for (int k = 0; k < embedTop; k++) {
            drop[embedStack[k]] = true;
        }
        for (int k = 0; k < isoTop; k++) {
            drop[isoStack[k]] = true;
        }
        return drop;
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
