package com.magiii.televipnext.features.translator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java entity preservation &amp; bilingual merger for Telegram {@code TLRPC$MessageEntity} lists.
 * <p>
 * Preserves spoilers, bold, italic, underline, strike, code, pre, text URLs, blockquotes, and
 * custom emojis across Google, Bing, Yandex, DeepL, and LLM translation via lightweight indexed
 * inline tags ({@code <e0>...</e0>}), and cleanly strips any orphaned tags if a provider mangles them.
 */
public final class TranslationEntityCodec {

    public static final String BILINGUAL_SEPARATOR = "\n\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\n";

    private static final Pattern TAG_TOKEN_RE =
            Pattern.compile("[<\uFF1C]\\s*([/\uFF0F]?)\\s*[eE\u0435\u0415]\\s*(\\d+)\\s*[>\uFF1E]");
    private static final Pattern LEFTOVER_TAG_RE =
            Pattern.compile("[<\uFF1C]\\s*[/\uFF0F]?\\s*[eE\u0435\u0415xX\u0445\u0425]\\s*\\d+\\s*[/\uFF0F]?\\s*[>\uFF1E]");
    private static final Pattern OPAQUE_TOKEN_RE =
            Pattern.compile("[<\uFF1C]\\s*[xX\u0445\u0425]\\s*(\\d+)\\s*[/\uFF0F]?\\s*[>\uFF1E]");
    private static final Pattern CODE_LINE_PREFIX_RE = Pattern.compile(
            "^\\s*(?:\\$\\s+|#!|import\\s+|package\\s+|function\\s+|const\\s+|let\\s+|var\\s+"
                    + "|def\\s+|class\\s+|public\\s+|private\\s+|protected\\s+|return\\s+"
                    + "|SELECT\\s+|INSERT\\s+|UPDATE\\s+|DELETE\\s+"
                    + "|curl\\s+|git\\s+|adb\\s+|npm\\s+|pip\\s+|python3?\\s+|at\\s+[\\w.$]+\\([^)]*\\))");
    private static final Pattern CODE_ASSIGN_RE = Pattern.compile(
            "^\\s*[a-zA-Z_$][\\w.$]*\\s*=\\s*[^=\\s]");

    private TranslationEntityCodec() {}

    /**
     * Lightweight, reflection-free mirror of a single {@code TLRPC$MessageEntity}.
     */
    public static final class EntitySpan {
        public final int offset;
        public final int length;
        /** Original host TLRPC$MessageEntity template object (null in pure JVM unit tests). */
        public final Object templateEntity;
        /** Logical type label used for tests &amp; diagnostics (e.g. "spoiler", "bold"). */
        public final String kind;
        /** Optional language tag for {@code TL_messageEntityPre} (e.g. "java", "bash"). */
        public final String language;

        public EntitySpan(int offset, int length, Object templateEntity, String kind) {
            this(offset, length, templateEntity, kind, null);
        }

        public EntitySpan(int offset, int length, Object templateEntity, String kind, String language) {
            this.offset = offset;
            this.length = length;
            this.templateEntity = templateEntity;
            this.kind = kind != null ? kind : "entity";
            this.language = language;
        }

        public EntitySpan withRange(int newOffset, int newLength) {
            return new EntitySpan(newOffset, newLength, templateEntity, kind, language);
        }
    }

    public static final class EncodedText {
        public final String markedText;
        public final List<EntitySpan> indexedSpans;
        public final List<String> opaqueSlices;

        public EncodedText(String markedText, List<EntitySpan> indexedSpans) {
            this(markedText, indexedSpans, Collections.emptyList());
        }

        public EncodedText(String markedText, List<EntitySpan> indexedSpans, List<String> opaqueSlices) {
            this.markedText = markedText;
            this.indexedSpans = indexedSpans;
            this.opaqueSlices = opaqueSlices != null ? opaqueSlices : Collections.emptyList();
        }
    }

    static boolean isOpaqueEntityKind(String kind) {
        if (kind == null || kind.isEmpty()) return false;
        String lower = kind.toLowerCase(java.util.Locale.ROOT);
        return lower.equals("code")
                || lower.equals("pre")
                || lower.contains("entitycode")
                || lower.contains("entitypre")
                || lower.contains("customemoji");
    }

    static boolean shouldKeepOpaque(EntitySpan span, String slice) {
        if (span == null || span.kind == null || span.kind.isEmpty()) return false;
        String lower = span.kind.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("customemoji")
                || lower.equals("code")
                || lower.contains("entitycode")) {
            return true;
        }
        if (lower.equals("pre") || lower.contains("entitypre")) {
            if (span.language != null && !span.language.trim().isEmpty()) {
                return true;
            }
            return looksLikeSourceCode(slice);
        }
        return false;
    }

    static boolean looksLikeSourceCode(String slice) {
        if (slice == null) return false;
        String trimmed = slice.trim();
        if (trimmed.isEmpty()) return false;
        if (trimmed.contains("=>") || trimmed.contains("->") || trimmed.contains("::")
                || trimmed.contains("==") || trimmed.contains("!=")
                || trimmed.contains("<=") || trimmed.contains(">=")
                || trimmed.contains("&&") || trimmed.contains("||")
                || trimmed.contains("</")) {
            return true;
        }
        int openBrace = trimmed.indexOf('{');
        int closeBrace = trimmed.indexOf('}');
        if (openBrace >= 0 && closeBrace > openBrace) {
            return true;
        }
        String[] lines = trimmed.split("\\r?\\n");
        int syntaxLineCount = 0;
        for (String line : lines) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            if (CODE_LINE_PREFIX_RE.matcher(t).find()) {
                return true;
            }
            if (t.endsWith(";") || t.endsWith("{") || t.equals("}") || CODE_ASSIGN_RE.matcher(t).find()) {
                syntaxLineCount++;
            }
        }
        return syntaxLineCount >= 1 && (trimmed.contains(";") || trimmed.contains("{") || trimmed.contains("}") || syntaxLineCount >= 2);
    }

    public static final class DecodedText {
        public final String plainText;
        public final List<EntitySpan> spans;

        public DecodedText(String plainText, List<EntitySpan> spans) {
            this.plainText = plainText;
            this.spans = spans;
        }
    }

    private static final class MarkerEvent {
        final int pos;
        final boolean isOpen;
        final int id;
        final int spanLength;

        MarkerEvent(int pos, boolean isOpen, int id, int spanLength) {
            this.pos = pos;
            this.isOpen = isOpen;
            this.id = id;
            this.spanLength = spanLength;
        }
    }

    /**
     * Encodes valid in-bounds entity spans into {@code text} as {@code <eN>...</eN>} tags.
     * Supports nested and adjacent spans; skips zero-length or out-of-range spans.
     */
    public static EncodedText encode(String text, List<EntitySpan> spans) {
        if (text == null || text.isEmpty() || spans == null || spans.isEmpty()) {
            return new EncodedText(text != null ? text : "", Collections.emptyList());
        }
        int len = text.length();
        List<EntitySpan> valid = new ArrayList<>();
        for (EntitySpan s : spans) {
            if (s == null || s.length <= 0) continue;
            int start = Math.max(0, Math.min(len, s.offset));
            int end = Math.max(start, Math.min(len, s.offset + s.length));
            if (end > start) {
                valid.add(s.withRange(start, end - start));
            }
        }
        if (valid.isEmpty()) {
            return new EncodedText(text, Collections.emptyList());
        }

        // Sort outer-first (smaller offset, larger length) for clean nesting
        valid.sort((a, b) -> {
            if (a.offset != b.offset) return Integer.compare(a.offset, b.offset);
            return Integer.compare(b.length, a.length);
        });

        // Identify non-overlapping opaque spans (code, custom emoji, tagged/code pre blocks)
        // so MT engines never corrupt code while prose-only untagged <pre> blocks remain translatable
        boolean[] isOpaque = new boolean[valid.size()];
        List<String> opaqueSlices = new ArrayList<>(Collections.nCopies(valid.size(), null));
        int opaqueEnd = -1;
        for (int i = 0; i < valid.size(); i++) {
            EntitySpan s = valid.get(i);
            String slice = text.substring(s.offset, s.offset + s.length);
            if (shouldKeepOpaque(s, slice) && s.offset >= opaqueEnd) {
                isOpaque[i] = true;
                opaqueSlices.set(i, slice);
                opaqueEnd = s.offset + s.length;
            }
        }

        List<MarkerEvent> events = new ArrayList<>(valid.size() * 2);
        for (int i = 0; i < valid.size(); i++) {
            EntitySpan s = valid.get(i);
            if (isOpaque[i]) {
                events.add(new MarkerEvent(s.offset, true, i, s.length));
                continue;
            }
            // Skip spans completely nested inside an opaque span
            boolean insideOpaque = false;
            for (int j = 0; j < valid.size(); j++) {
                if (!isOpaque[j]) continue;
                EntitySpan op = valid.get(j);
                if (s.offset >= op.offset && (s.offset + s.length) <= (op.offset + op.length)) {
                    insideOpaque = true;
                    break;
                }
            }
            if (insideOpaque) continue;
            events.add(new MarkerEvent(s.offset, true, i, s.length));
            events.add(new MarkerEvent(s.offset + s.length, false, i, s.length));
        }

        // At same offset: closes before opens; among closes, shorter (inner) closes first;
        // among opens, longer (outer) opens first.
        events.sort(new Comparator<MarkerEvent>() {
            @Override
            public int compare(MarkerEvent a, MarkerEvent b) {
                if (a.pos != b.pos) return Integer.compare(a.pos, b.pos);
                if (a.isOpen != b.isOpen) return a.isOpen ? 1 : -1;
                if (a.isOpen) {
                    if (a.spanLength != b.spanLength) return Integer.compare(b.spanLength, a.spanLength);
                    return Integer.compare(a.id, b.id);
                } else {
                    if (a.spanLength != b.spanLength) return Integer.compare(a.spanLength, b.spanLength);
                    return Integer.compare(b.id, a.id);
                }
            }
        });

        StringBuilder sb = new StringBuilder(len + valid.size() * 9);
        int cursor = 0;
        for (MarkerEvent ev : events) {
            if (ev.pos > cursor) {
                sb.append(text, cursor, ev.pos);
                cursor = ev.pos;
            }
            if (ev.isOpen && isOpaque[ev.id]) {
                sb.append("<x").append(ev.id).append("/>");
                cursor = Math.max(cursor, ev.pos + ev.spanLength);
            } else {
                sb.append(ev.isOpen ? "<e" : "</e").append(ev.id).append('>');
            }
        }
        if (cursor < len) {
            sb.append(text, cursor, len);
        }
        return new EncodedText(sb.toString(), valid, opaqueSlices);
    }

    /**
     * Decodes a translated string containing {@code <eN>...</eN>} tags back into plain text +
     * repositioned {@link EntitySpan} offsets. Safely strips any stray or unmatched tags.
     */
    public static DecodedText decode(String markedText, List<EntitySpan> indexedSpans) {
        return decode(markedText, indexedSpans, null);
    }

    /**
     * Decodes a translated string containing {@code <eN>...</eN>} tags (including whitespace,
     * uppercase, or full-width CJK bracket variants inserted by translation engines) back into
     * plain text + repositioned {@link EntitySpan} offsets. When {@code originalText} is provided,
     * verbatim URL/mention/hashtag tokens whose wrapper tags were stripped are also recovered.
     */
    public static DecodedText decode(
            String markedText, List<EntitySpan> indexedSpans, String originalText) {
        if (markedText == null || markedText.isEmpty()) {
            return new DecodedText("", Collections.emptyList());
        }
        if (indexedSpans == null || indexedSpans.isEmpty()) {
            // Never strip literal <e0> text from messages that had no encoded entities
            return new DecodedText(markedText, Collections.emptyList());
        }

        // Expand any opaque placeholders (<xN/>) back to wrapped <eN>originalSlice</eN> before decoding
        String expandedMarked = expandOpaquePlaceholders(markedText, indexedSpans, originalText);

        int n = indexedSpans.size();
        int[] openPos = new int[n];
        boolean[] recovered = new boolean[n];
        for (int i = 0; i < n; i++) openPos[i] = -1;

        StringBuilder plain = new StringBuilder(expandedMarked.length());
        List<EntitySpan> out = new ArrayList<>();
        Matcher m = TAG_TOKEN_RE.matcher(expandedMarked);
        int cursor = 0;
        while (m.find()) {
            if (m.start() > cursor) {
                plain.append(expandedMarked, cursor, m.start());
            }
            cursor = m.end();
            String slash = m.group(1);
            boolean isClose = slash != null && !slash.isEmpty();
            int id;
            try {
                id = Integer.parseInt(m.group(2));
            } catch (NumberFormatException ignored) {
                continue;
            }
            if (id < 0 || id >= n) continue;
            int curOutPos = plain.length();
            if (!isClose) {
                if (openPos[id] < 0) {
                    openPos[id] = curOutPos;
                }
            } else if (openPos[id] >= 0) {
                int start = openPos[id];
                int spanLen = curOutPos - start;
                openPos[id] = -1;
                if (spanLen > 0) {
                    out.add(indexedSpans.get(id).withRange(start, spanLen));
                    recovered[id] = true;
                }
            }
        }
        if (cursor < expandedMarked.length()) {
            plain.append(expandedMarked, cursor, expandedMarked.length());
        }

        // Drop unclosed tags cleanly instead of extending a short spoiler/link across the whole message
        String finalPlain = stripLeftoverTagsRemappingSpans(plain.toString(), out);
        if (originalText != null && !originalText.isEmpty() && !finalPlain.isEmpty()) {
            boolean recoveredVerbatim = false;
            for (int i = 0; i < n; i++) {
                if (recovered[i]) continue;
                EntitySpan s = indexedSpans.get(i);
                if (s == null || s.length <= 0 || s.offset < 0
                        || s.offset + s.length > originalText.length()) {
                    continue;
                }
                String slice = originalText.substring(s.offset, s.offset + s.length);
                if (!isRecoverableVerbatimToken(s, slice)) continue;
                int matchPos = findNonOverlappingVerbatim(finalPlain, slice, s, out);
                if (matchPos >= 0) {
                    out.add(s.withRange(matchPos, slice.length()));
                    recovered[i] = true;
                    recoveredVerbatim = true;
                }
            }
            if (recoveredVerbatim && out.size() > 1) {
                out.sort((a, b) -> {
                    if (a.offset != b.offset) return Integer.compare(a.offset, b.offset);
                    return Integer.compare(b.length, a.length);
                });
            }
        }
        return new DecodedText(finalPlain, out);
    }

    private static String expandOpaquePlaceholders(
            String markedText, List<EntitySpan> indexedSpans, String originalText) {
        if (originalText == null || originalText.isEmpty() || markedText.indexOf('<') < 0 && markedText.indexOf('\uFF1C') < 0) {
            return markedText;
        }
        Matcher om = OPAQUE_TOKEN_RE.matcher(markedText);
        if (!om.find()) return markedText;
        StringBuilder sb = new StringBuilder(markedText.length() + 32);
        int cursor = 0;
        do {
            if (om.start() > cursor) {
                sb.append(markedText, cursor, om.start());
            }
            cursor = om.end();
            int id = -1;
            try {
                id = Integer.parseInt(om.group(1));
            } catch (NumberFormatException ignored) {}
            if (id >= 0 && id < indexedSpans.size()) {
                EntitySpan s = indexedSpans.get(id);
                if (s != null && s.offset >= 0 && s.offset + s.length <= originalText.length()) {
                    String origSlice = originalText.substring(s.offset, s.offset + s.length);
                    sb.append("<e").append(id).append('>').append(origSlice).append("</e").append(id).append('>');
                }
            }
        } while (om.find());
        if (cursor < markedText.length()) {
            sb.append(markedText, cursor, markedText.length());
        }
        return sb.toString();
    }

    private static String stripLeftoverTagsRemappingSpans(String text, List<EntitySpan> spans) {
        if (text == null || text.isEmpty()) return "";
        String cur = text;
        for (int pass = 0; pass < 4; pass++) {
            Matcher m = LEFTOVER_TAG_RE.matcher(cur);
            if (!m.find()) break;
            List<int[]> removed = new ArrayList<>();
            StringBuilder sb = new StringBuilder(cur.length());
            int cursor = 0;
            do {
                if (m.start() > cursor) {
                    sb.append(cur, cursor, m.start());
                }
                removed.add(new int[]{m.start(), m.end()});
                cursor = m.end();
            } while (m.find());
            if (cursor < cur.length()) {
                sb.append(cur, cursor, cur.length());
            }
            String next = sb.toString();
            for (int i = spans.size() - 1; i >= 0; i--) {
                EntitySpan s = spans.get(i);
                if (s == null) {
                    spans.remove(i);
                    continue;
                }
                int mappedStart = mapRemovedOffset(s.offset, removed);
                int mappedEnd = mapRemovedOffset(s.offset + s.length, removed);
                int newLen = Math.min(mappedEnd, next.length()) - mappedStart;
                if (mappedStart < 0 || mappedStart >= next.length() || newLen <= 0) {
                    spans.remove(i);
                } else {
                    spans.set(i, s.withRange(mappedStart, newLen));
                }
            }
            cur = next;
        }
        return cur;
    }

    private static int mapRemovedOffset(int pos, List<int[]> removed) {
        int shift = 0;
        for (int[] rem : removed) {
            int rStart = rem[0];
            int rEnd = rem[1];
            if (pos <= rStart) break;
            if (pos >= rEnd) {
                shift += (rEnd - rStart);
            } else {
                shift += (pos - rStart);
                break;
            }
        }
        return pos - shift;
    }

    private static boolean isRecoverableVerbatimToken(EntitySpan span, String slice) {
        if (slice == null || slice.length() < 3 || slice.trim().isEmpty()) {
            return false;
        }
        String lower = slice.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://")
                || lower.startsWith("t.me/") || lower.startsWith("www.")
                || lower.startsWith("mailto:")) {
            return true;
        }
        if ((slice.startsWith("@") || slice.startsWith("#")) && slice.indexOf(' ') < 0) {
            return true;
        }
        if (slice.indexOf('@') > 0 && slice.indexOf('.', slice.indexOf('@')) > slice.indexOf('@') + 1
                && slice.indexOf(' ') < 0) {
            return true;
        }
        String kindLower = span.kind != null ? span.kind.toLowerCase(java.util.Locale.ROOT) : "";
        return slice.length() >= 4
                && (kindLower.contains("url") || kindLower.contains("mention")
                || kindLower.contains("hashtag") || kindLower.contains("email"));
    }

    private static int findNonOverlappingVerbatim(
            String plain, String slice, EntitySpan candidate, List<EntitySpan> existing) {
        int from = 0;
        int len = slice.length();
        while (from <= plain.length() - len) {
            int pos = plain.indexOf(slice, from);
            if (pos < 0) return -1;
            int end = pos + len;
            boolean conflicts = false;
            for (EntitySpan other : existing) {
                int otherEnd = other.offset + other.length;
                if (pos < otherEnd && end > other.offset) {
                    boolean sameTemplate = candidate.templateEntity != null
                            && candidate.templateEntity == other.templateEntity;
                    boolean sameKind = candidate.kind.equals(other.kind);
                    if (sameTemplate || (candidate.templateEntity == null && other.templateEntity == null && sameKind)) {
                        conflicts = true;
                        break;
                    }
                }
            }
            if (!conflicts) return pos;
            from = pos + 1;
        }
        return -1;
    }

    /**
     * Builds a bilingual bubble payload ({@code original + separator + translation}) while preserving
     * and merging entities from BOTH halves with exact offset shifting.
     */
    public static DecodedText buildBilingual(
            String origText,
            List<EntitySpan> origSpans,
            String transText,
            List<EntitySpan> transSpans) {
        return buildBilingual(origText, origSpans, transText, transSpans,
                TranslatorConfig.BILINGUAL_STYLE_PLAIN);
    }

    /**
     * Builds a bilingual bubble payload ({@code original + separator + translation}) while preserving
     * and merging entities from BOTH halves with exact offset shifting, and optionally styling the
     * translated section with a native blockquote and/or italic entity.
     */
    public static DecodedText buildBilingual(
            String origText,
            List<EntitySpan> origSpans,
            String transText,
            List<EntitySpan> transSpans,
            String bilingualStyle) {
        String orig = origText != null ? origText : "";
        String trans = transText != null ? transText : "";
        if (orig.isEmpty() || trans.isEmpty() || orig.trim().equals(trans.trim())) {
            return new DecodedText(trans.isEmpty() ? orig : trans,
                    transSpans != null ? new ArrayList<>(transSpans) : Collections.emptyList());
        }

        String style = TranslatorConfig.normalizeBilingualStyle(bilingualStyle);
        boolean wantQuote = TranslatorConfig.BILINGUAL_STYLE_QUOTE.equals(style)
                || TranslatorConfig.BILINGUAL_STYLE_QUOTE_ITALIC.equals(style);
        boolean wantItalic = TranslatorConfig.BILINGUAL_STYLE_ITALIC.equals(style)
                || TranslatorConfig.BILINGUAL_STYLE_QUOTE_ITALIC.equals(style);
        boolean applyQuote = wantQuote && !hasBlockquoteSpan(transSpans);

        String separator = applyQuote ? "\n" : BILINGUAL_SEPARATOR;
        String combined = orig + separator + trans;
        int shift = orig.length() + separator.length();
        List<EntitySpan> merged = new ArrayList<>();
        if (origSpans != null) {
            for (EntitySpan s : origSpans) {
                if (s != null && s.length > 0 && s.offset >= 0 && s.offset + s.length <= orig.length()) {
                    merged.add(s);
                }
            }
        }
        if (applyQuote) {
            merged.add(new EntitySpan(shift, trans.length(), null, "blockquote"));
        }
        if (transSpans != null) {
            for (EntitySpan s : transSpans) {
                if (s != null && s.length > 0 && s.offset >= 0 && s.offset + s.length <= trans.length()) {
                    merged.add(s.withRange(s.offset + shift, s.length));
                }
            }
        }
        if (wantItalic) {
            merged.add(new EntitySpan(shift, trans.length(), null, "italic"));
        }
        return new DecodedText(combined, merged);
    }

    private static boolean hasBlockquoteSpan(List<EntitySpan> spans) {
        if (spans == null || spans.isEmpty()) return false;
        for (EntitySpan s : spans) {
            if (s == null || s.kind == null) continue;
            if (s.kind.toLowerCase(java.util.Locale.ROOT).contains("blockquote")) {
                return true;
            }
        }
        return false;
    }

    public static String stripLeftoverTags(String text) {
        if (text == null || text.isEmpty()) return "";
        return LEFTOVER_TAG_RE.matcher(text).replaceAll("");
    }
}
