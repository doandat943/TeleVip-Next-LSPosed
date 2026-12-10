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

    private static final Pattern TAG_TOKEN_RE = Pattern.compile("<(/?)e(\\d+)>");
    private static final Pattern LEFTOVER_TAG_RE = Pattern.compile("</?e\\d+>");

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

        public EntitySpan(int offset, int length, Object templateEntity, String kind) {
            this.offset = offset;
            this.length = length;
            this.templateEntity = templateEntity;
            this.kind = kind != null ? kind : "entity";
        }

        public EntitySpan withRange(int newOffset, int newLength) {
            return new EntitySpan(newOffset, newLength, templateEntity, kind);
        }
    }

    public static final class EncodedText {
        public final String markedText;
        public final List<EntitySpan> indexedSpans;

        public EncodedText(String markedText, List<EntitySpan> indexedSpans) {
            this.markedText = markedText;
            this.indexedSpans = indexedSpans;
        }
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

        List<MarkerEvent> events = new ArrayList<>(valid.size() * 2);
        for (int i = 0; i < valid.size(); i++) {
            EntitySpan s = valid.get(i);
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
            sb.append(ev.isOpen ? "<e" : "</e").append(ev.id).append('>');
        }
        if (cursor < len) {
            sb.append(text, cursor, len);
        }
        return new EncodedText(sb.toString(), valid);
    }

    /**
     * Decodes a translated string containing {@code <eN>...</eN>} tags back into plain text +
     * repositioned {@link EntitySpan} offsets. Safely strips any stray or unmatched tags.
     */
    public static DecodedText decode(String markedText, List<EntitySpan> indexedSpans) {
        if (markedText == null || markedText.isEmpty()) {
            return new DecodedText("", Collections.emptyList());
        }
        if (indexedSpans == null || indexedSpans.isEmpty()) {
            return new DecodedText(stripLeftoverTags(markedText), Collections.emptyList());
        }

        int n = indexedSpans.size();
        int[] openPos = new int[n];
        for (int i = 0; i < n; i++) openPos[i] = -1;

        StringBuilder plain = new StringBuilder(markedText.length());
        List<EntitySpan> out = new ArrayList<>();
        Matcher m = TAG_TOKEN_RE.matcher(markedText);
        int cursor = 0;
        while (m.find()) {
            if (m.start() > cursor) {
                plain.append(markedText, cursor, m.start());
            }
            cursor = m.end();
            boolean isClose = "/".equals(m.group(1));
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
                }
            }
        }
        if (cursor < markedText.length()) {
            plain.append(markedText, cursor, markedText.length());
        }

        // If a provider dropped a closing tag for a spoiler/entity that opened, close it cleanly at end
        int totalLen = plain.length();
        for (int i = 0; i < n; i++) {
            if (openPos[i] >= 0 && openPos[i] < totalLen) {
                out.add(indexedSpans.get(i).withRange(openPos[i], totalLen - openPos[i]));
            }
        }

        String finalPlain = stripLeftoverTags(plain.toString());
        return new DecodedText(finalPlain, out);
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
        String orig = origText != null ? origText : "";
        String trans = transText != null ? transText : "";
        if (orig.isEmpty() || trans.isEmpty() || orig.trim().equals(trans.trim())) {
            return new DecodedText(trans.isEmpty() ? orig : trans,
                    transSpans != null ? new ArrayList<>(transSpans) : Collections.emptyList());
        }

        String combined = orig + BILINGUAL_SEPARATOR + trans;
        int shift = orig.length() + BILINGUAL_SEPARATOR.length();
        List<EntitySpan> merged = new ArrayList<>();
        if (origSpans != null) {
            for (EntitySpan s : origSpans) {
                if (s != null && s.length > 0 && s.offset >= 0 && s.offset + s.length <= orig.length()) {
                    merged.add(s);
                }
            }
        }
        if (transSpans != null) {
            for (EntitySpan s : transSpans) {
                if (s != null && s.length > 0 && s.offset >= 0 && s.offset + s.length <= trans.length()) {
                    merged.add(s.withRange(s.offset + shift, s.length));
                }
            }
        }
        return new DecodedText(combined, merged);
    }

    public static String stripLeftoverTags(String text) {
        if (text == null || text.isEmpty()) return "";
        return LEFTOVER_TAG_RE.matcher(text).replaceAll("");
    }
}
