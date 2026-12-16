package com.magiii.televipnext.features.ai.ui;

import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.BackgroundColorSpan;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.LeadingMarginSpan;
import android.text.style.LineBackgroundSpan;
import android.text.style.QuoteSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.view.View;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.uikit.UiDesign;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java lightweight Markdown parser and Android {@link SpannableStringBuilder} renderer
 * for TeleVip AI streaming responses (+0 KB external dependencies).
 * <p>
 * Supports headings ({@code #}..{@code ####}), horizontal rules ({@code ---}), GFM tables,
 * fenced code blocks, blockquotes, nested bullet &amp; numbered lists, inline {@code **bold**},
 * {@code *italic*}, {@code _italic_}, {@code ~~strike~~}, nested inline styles, {@code `code`},
 * {@code [label](url)}, and clickable {@code [#msgId]} jump-back citations.
 */
public final class AiMarkdownFormatter {

    private static final Pattern CITATION_PATTERN = Pattern.compile("\\[#(\\d{1,10})]");
    private static final Pattern NUMBERED_LIST_PATTERN = Pattern.compile("^\\s*(\\d+)\\.\\s+(.*)$");
    private static final Pattern BULLET_LIST_PATTERN = Pattern.compile("^([ \\t]*)[-*\\u2022]\\s+(.*)$");
    private static final Pattern HEADING_PATTERN = Pattern.compile("^(#{1,4})\\s+(.*)$");
    private static final Pattern DIVIDER_PATTERN = Pattern.compile("^(?:[-*_]\\s*){3,}$");
    private static final Pattern TABLE_SEP_CELL_PATTERN = Pattern.compile("^:?-{2,}:?$");

    public enum BlockType {
        PARAGRAPH,
        HEADING_1,
        HEADING_2,
        HEADING_3,
        HEADING_4,
        CODE_BLOCK,
        QUOTE,
        BULLET,
        NUMBERED,
        DIVIDER,
        TABLE
    }

    public static final class Block {
        public final BlockType type;
        public final String text;
        public final String meta; // language for CODE_BLOCK, number for NUMBERED, indent level for nested BULLET
        public final List<List<String>> tableRows; // non-null for TABLE (row 0 = header)

        public Block(BlockType type, String text, String meta) {
            this(type, text, meta, null);
        }

        public Block(BlockType type, String text, String meta, List<List<String>> tableRows) {
            this.type = type;
            this.text = text != null ? text : "";
            this.meta = meta != null ? meta : "";
            this.tableRows = tableRows;
        }
    }

    public enum InlineKind {
        PLAIN,
        BOLD,
        ITALIC,
        STRIKE,
        CODE,
        CITATION,
        LINK
    }

    public static final class InlineSpanToken {
        public final InlineKind kind;
        public final String text;
        public final String meta; // msgId string for CITATION, url for LINK

        public InlineSpanToken(InlineKind kind, String text, String meta) {
            this.kind = kind;
            this.text = text != null ? text : "";
            this.meta = meta != null ? meta : "";
        }
    }

    public enum SegmentKind {
        PROSE,
        CODE,
        TABLE
    }

    private AiMarkdownFormatter() {}

    /**
     * Extracts unique {@code [#msgId]} message IDs in order of first appearance (JVM testable).
     */
    public static List<Integer> extractCitationIds(String text) {
        if (text == null || text.isEmpty()) return new ArrayList<>();
        Set<Integer> unique = new LinkedHashSet<>();
        Matcher m = CITATION_PATTERN.matcher(text);
        while (m.find()) {
            try {
                int id = Integer.parseInt(m.group(1));
                if (id > 0) unique.add(id);
            } catch (NumberFormatException ignored) {}
        }
        return new ArrayList<>(unique);
    }

    /**
     * Parses Markdown text into ordered structural blocks. Tolerant of incomplete/streaming
     * fenced code blocks and partial tables so live SSE chunks render cleanly without flicker.
     */
    public static List<Block> parseBlocks(String markdown) {
        List<Block> blocks = new ArrayList<>();
        if (markdown == null || markdown.isEmpty()) return blocks;

        String normalized = markdown.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = normalized.split("\n", -1);

        boolean inCode = false;
        String codeLang = "";
        StringBuilder codeBuf = new StringBuilder();
        StringBuilder paraBuf = new StringBuilder();

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String trimmed = line.trim();

            if (trimmed.startsWith("```")) {
                flushParagraph(blocks, paraBuf);
                if (!inCode) {
                    inCode = true;
                    codeLang = trimmed.length() > 3 ? trimmed.substring(3).trim() : "";
                    codeBuf.setLength(0);
                } else {
                    blocks.add(new Block(BlockType.CODE_BLOCK, codeBuf.toString(), codeLang));
                    inCode = false;
                    codeLang = "";
                    codeBuf.setLength(0);
                }
                continue;
            }

            if (inCode) {
                if (codeBuf.length() > 0) codeBuf.append('\n');
                codeBuf.append(line);
                continue;
            }

            if (trimmed.isEmpty()) {
                flushParagraph(blocks, paraBuf);
                continue;
            }

            // GFM Table: header row with '|' followed by separator row (e.g. | --- | --- |)
            if (trimmed.contains("|") && i + 1 < lines.length && isTableSeparatorLine(lines[i + 1])) {
                List<String> headerCells = splitTableRow(trimmed);
                if (!headerCells.isEmpty()) {
                    flushParagraph(blocks, paraBuf);
                    int colCount = headerCells.size();
                    List<List<String>> rows = new ArrayList<>();
                    rows.add(headerCells);
                    i += 2; // advance past header and separator
                    while (i < lines.length) {
                        String rowTrim = lines[i].trim();
                        if (rowTrim.isEmpty() || !rowTrim.contains("|") || rowTrim.startsWith("```")) {
                            i--; // let outer loop process this line
                            break;
                        }
                        rows.add(normalizeTableRow(splitTableRow(rowTrim), colCount));
                        i++;
                    }
                    blocks.add(new Block(BlockType.TABLE, "", "", rows));
                    continue;
                }
            }

            if (DIVIDER_PATTERN.matcher(trimmed).matches()) {
                flushParagraph(blocks, paraBuf);
                blocks.add(new Block(BlockType.DIVIDER, "", ""));
                continue;
            }

            Matcher hm = HEADING_PATTERN.matcher(trimmed);
            if (hm.matches()) {
                flushParagraph(blocks, paraBuf);
                int level = hm.group(1).length();
                BlockType bt;
                if (level == 1) bt = BlockType.HEADING_1;
                else if (level == 2) bt = BlockType.HEADING_2;
                else if (level == 3) bt = BlockType.HEADING_3;
                else bt = BlockType.HEADING_4;
                blocks.add(new Block(bt, hm.group(2).trim(), ""));
                continue;
            }

            if (trimmed.startsWith(">")) {
                flushParagraph(blocks, paraBuf);
                String qText = trimmed.substring(1).trim();
                blocks.add(new Block(BlockType.QUOTE, qText, ""));
                continue;
            }

            Matcher bm = BULLET_LIST_PATTERN.matcher(line);
            if (bm.matches()) {
                flushParagraph(blocks, paraBuf);
                int indentLevel = computeBulletIndentLevel(bm.group(1));
                blocks.add(new Block(BlockType.BULLET, bm.group(2),
                        indentLevel > 0 ? String.valueOf(indentLevel) : ""));
                continue;
            }

            Matcher nm = NUMBERED_LIST_PATTERN.matcher(line);
            if (nm.matches()) {
                flushParagraph(blocks, paraBuf);
                blocks.add(new Block(BlockType.NUMBERED, nm.group(2), nm.group(1)));
                continue;
            }

            if (paraBuf.length() > 0) paraBuf.append('\n');
            paraBuf.append(line);
        }

        if (inCode) {
            blocks.add(new Block(BlockType.CODE_BLOCK, codeBuf.toString(), codeLang));
        }
        flushParagraph(blocks, paraBuf);
        return blocks;
    }

    private static int computeBulletIndentLevel(String leadingWs) {
        if (leadingWs == null || leadingWs.isEmpty()) return 0;
        int cols = 0;
        for (int i = 0; i < leadingWs.length(); i++) {
            cols += leadingWs.charAt(i) == '\t' ? 2 : 1;
        }
        return Math.min(3, cols / 2);
    }

    private static boolean isTableSeparatorLine(String rawLine) {
        if (rawLine == null) return false;
        String t = rawLine.trim();
        if (t.isEmpty() || !t.contains("|") || !t.contains("-")) return false;
        List<String> cells = splitTableRow(t);
        if (cells.isEmpty()) return false;
        for (String cell : cells) {
            if (!TABLE_SEP_CELL_PATTERN.matcher(cell).matches()) return false;
        }
        return true;
    }

    private static List<String> splitTableRow(String trimmedLine) {
        String s = trimmedLine;
        if (s.startsWith("|")) s = s.substring(1);
        if (s.endsWith("|") && !s.endsWith("\\|")) s = s.substring(0, s.length() - 1);
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length() && s.charAt(i + 1) == '|') {
                cur.append('|');
                i++;
            } else if (c == '|') {
                out.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString().trim());
        return out;
    }

    private static List<String> normalizeTableRow(List<String> raw, int colCount) {
        List<String> row = new ArrayList<>(colCount);
        for (int c = 0; c < colCount; c++) {
            row.add(c < raw.size() ? raw.get(c) : "");
        }
        return row;
    }

    private static void flushParagraph(List<Block> out, StringBuilder buf) {
        if (buf.length() == 0) return;
        out.add(new Block(BlockType.PARAGRAPH, buf.toString(), ""));
        buf.setLength(0);
    }

    /**
     * Tokenizes inline Markdown styling and {@code [#msgId]} citations (JVM testable).
     */
    public static List<InlineSpanToken> parseInline(String text) {
        List<InlineSpanToken> tokens = new ArrayList<>();
        if (text == null || text.isEmpty()) return tokens;

        StringBuilder plain = new StringBuilder();
        int n = text.length();
        int i = 0;

        while (i < n) {
            char c = text.charAt(i);

            // Inline code: `...`
            if (c == '`') {
                int end = text.indexOf('`', i + 1);
                if (end > i + 1) {
                    flushPlain(tokens, plain);
                    tokens.add(new InlineSpanToken(InlineKind.CODE, text.substring(i + 1, end), ""));
                    i = end + 1;
                    continue;
                }
            }

            // Bold: **...** or __...__
            if ((c == '*' || c == '_') && i + 1 < n && text.charAt(i + 1) == c) {
                String delim = c == '*' ? "**" : "__";
                int end = text.indexOf(delim, i + 2);
                if (end > i + 2) {
                    // Handle ***bold italic*** or **bold *italic*** by matching the trailing pair
                    if (end + 2 < n && text.charAt(end + 2) == c) {
                        end++;
                    }
                    flushPlain(tokens, plain);
                    tokens.add(new InlineSpanToken(InlineKind.BOLD, text.substring(i + 2, end), ""));
                    i = end + 2;
                    continue;
                }
            }

            // Strikethrough: ~~...~~
            if (c == '~' && i + 1 < n && text.charAt(i + 1) == '~') {
                int end = text.indexOf("~~", i + 2);
                if (end > i + 2) {
                    flushPlain(tokens, plain);
                    tokens.add(new InlineSpanToken(InlineKind.STRIKE, text.substring(i + 2, end), ""));
                    i = end + 2;
                    continue;
                }
            }

            // Italic: *...* (single asterisk not followed by space)
            if (c == '*' && i + 1 < n && text.charAt(i + 1) != '*' && !Character.isWhitespace(text.charAt(i + 1))) {
                int end = text.indexOf('*', i + 1);
                if (end > i + 1 && !Character.isWhitespace(text.charAt(end - 1))) {
                    flushPlain(tokens, plain);
                    tokens.add(new InlineSpanToken(InlineKind.ITALIC, text.substring(i + 1, end), ""));
                    i = end + 1;
                    continue;
                }
            }

            // Italic: _..._ (word-boundary guarded so snake_case_identifiers stay intact)
            if (c == '_' && i + 1 < n && text.charAt(i + 1) != '_'
                    && !Character.isWhitespace(text.charAt(i + 1))
                    && (i == 0 || !isWordChar(text.charAt(i - 1)))) {
                int end = findClosingUnderscore(text, i + 1, n);
                if (end > i + 1) {
                    flushPlain(tokens, plain);
                    tokens.add(new InlineSpanToken(InlineKind.ITALIC, text.substring(i + 1, end), ""));
                    i = end + 1;
                    continue;
                }
            }

            // Citation: [#12345] or Markdown link: [label](url)
            if (c == '[') {
                if (i + 1 < n && text.charAt(i + 1) == '#') {
                    int close = text.indexOf(']', i + 2);
                    if (close > i + 2 && close - (i + 2) <= 10) {
                        String digits = text.substring(i + 2, close);
                        if (isAllDigits(digits)) {
                            flushPlain(tokens, plain);
                            tokens.add(new InlineSpanToken(InlineKind.CITATION, "#" + digits, digits));
                            i = close + 1;
                            continue;
                        }
                    }
                }
                int closeBracket = text.indexOf(']', i + 1);
                if (closeBracket > i + 1 && closeBracket + 1 < n && text.charAt(closeBracket + 1) == '(') {
                    int closeParen = text.indexOf(')', closeBracket + 2);
                    if (closeParen > closeBracket + 2) {
                        String label = text.substring(i + 1, closeBracket);
                        String url = text.substring(closeBracket + 2, closeParen).trim();
                        if (!url.isEmpty() && !url.contains(" ")) {
                            flushPlain(tokens, plain);
                            tokens.add(new InlineSpanToken(InlineKind.LINK, label, url));
                            i = closeParen + 1;
                            continue;
                        }
                    }
                }
            }

            plain.append(c);
            i++;
        }

        flushPlain(tokens, plain);
        return tokens;
    }

    private static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    private static int findClosingUnderscore(String text, int from, int n) {
        int pos = from;
        while (pos < n) {
            int idx = text.indexOf('_', pos);
            if (idx < 0) return -1;
            if (idx > from
                    && !Character.isWhitespace(text.charAt(idx - 1))
                    && (idx + 1 >= n || !isWordChar(text.charAt(idx + 1)))) {
                return idx;
            }
            pos = idx + 1;
        }
        return -1;
    }

    private static void flushPlain(List<InlineSpanToken> tokens, StringBuilder plain) {
        if (plain.length() == 0) return;
        tokens.add(new InlineSpanToken(InlineKind.PLAIN, plain.toString(), ""));
        plain.setLength(0);
    }

    private static boolean isAllDigits(String s) {
        if (s == null || s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    /**
     * Validates a Markdown link URL so only safe external/Telegram schemes ({@code http},
     * {@code https}, {@code tg}) become clickable links (pure-Java, JVM testable).
     */
    public static String resolveSafeLinkUrl(String rawUrl) {
        if (rawUrl == null) return null;
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty()) return null;
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch <= 0x20 || ch == 0x7F) return null;
        }
        int colon = trimmed.indexOf(':');
        if (colon <= 0) return null;
        String scheme = trimmed.substring(0, colon).toLowerCase(Locale.US);
        if ("http".equals(scheme) || "https".equals(scheme)) {
            int prefixLen = scheme.length() + 3;
            if (!trimmed.regionMatches(true, 0, scheme + "://", 0, prefixLen)) {
                return null;
            }
            if (prefixLen >= trimmed.length()) return null;
            char hostStart = trimmed.charAt(prefixLen);
            if (hostStart == '/' || hostStart == '?' || hostStart == '#') return null;
            return trimmed;
        }
        if ("tg".equals(scheme)) {
            if (!trimmed.regionMatches(true, 0, "tg://", 0, 5) || trimmed.length() <= 5) {
                return null;
            }
            return trimmed;
        }
        return null;
    }

    /**
     * Derives the citation badge background from the active palette accent color (JVM testable).
     */
    static int resolveCitationBg(int accentColor, boolean light) {
        return ContrastGuard.withAlpha(accentColor, light ? 34 : 52);
    }

    /**
     * Converts a dp measurement to pixels with safe fallback density for host JVM tests.
     */
    static int dpToPx(float dp, float density) {
        float safeDensity = (!Float.isNaN(density) && !Float.isInfinite(density) && density > 0f)
                ? density : 1f;
        return Math.max(0, Math.round(dp * safeDensity));
    }

    static float resolveDisplayDensity() {
        try {
            Resources res = Resources.getSystem();
            if (res != null && res.getDisplayMetrics() != null && res.getDisplayMetrics().density > 0f) {
                return res.getDisplayMetrics().density;
            }
        } catch (Throwable ignored) {}
        return 1f;
    }

    public static final class Segment {
        public final SegmentKind kind;
        public final boolean isCode;
        public final List<Block> proseBlocks;
        public final String code;
        public final String language;
        public final List<List<String>> tableRows;

        private Segment(
                SegmentKind kind,
                List<Block> proseBlocks,
                String code,
                String language,
                List<List<String>> tableRows) {
            this.kind = kind;
            this.isCode = kind == SegmentKind.CODE;
            this.proseBlocks = proseBlocks;
            this.code = code != null ? code : "";
            this.language = language != null ? language : "";
            this.tableRows = tableRows != null ? tableRows : Collections.emptyList();
        }

        public boolean isTable() {
            return kind == SegmentKind.TABLE;
        }

        public static Segment prose(List<Block> blocks) {
            return new Segment(SegmentKind.PROSE, blocks, "", "", null);
        }

        public static Segment code(String code, String language) {
            return new Segment(SegmentKind.CODE, null, code, language, null);
        }

        public static Segment table(List<List<String>> rows) {
            return new Segment(SegmentKind.TABLE, null, "", "", rows);
        }
    }

    /**
     * Splits Markdown into alternating prose segments, standalone fenced code blocks, and
     * GFM tables so UI cards can render code and tables with native horizontal scrolling.
     */
    public static List<Segment> splitSegments(String markdown) {
        List<Segment> out = new ArrayList<>();
        List<Block> blocks = parseBlocks(markdown);
        List<Block> proseAcc = new ArrayList<>();
        for (Block b : blocks) {
            if (b.type == BlockType.CODE_BLOCK) {
                if (!proseAcc.isEmpty()) {
                    out.add(Segment.prose(new ArrayList<>(proseAcc)));
                    proseAcc.clear();
                }
                out.add(Segment.code(b.text, b.meta));
            } else if (b.type == BlockType.TABLE && b.tableRows != null && !b.tableRows.isEmpty()) {
                if (!proseAcc.isEmpty()) {
                    out.add(Segment.prose(new ArrayList<>(proseAcc)));
                    proseAcc.clear();
                }
                out.add(Segment.table(b.tableRows));
            } else {
                proseAcc.add(b);
            }
        }
        if (!proseAcc.isEmpty()) {
            out.add(Segment.prose(proseAcc));
        }
        return out;
    }

    /**
     * Renders Markdown into an Android {@link SpannableStringBuilder} styled with {@code palette}.
     * If {@code onCitationClick} is non-null, {@code [#12345]} tokens become clickable spans.
     */
    public static SpannableStringBuilder format(
            String markdown,
            UiDesign.Palette palette,
            IntConsumer onCitationClick,
            float density) {
        if (markdown == null || markdown.isEmpty()) return new SpannableStringBuilder();
        return formatBlocks(parseBlocks(markdown), palette, onCitationClick, density);
    }

    public static SpannableStringBuilder formatBlocks(
            List<Block> blocks,
            UiDesign.Palette palette,
            IntConsumer onCitationClick,
            float density) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        if (blocks == null || blocks.isEmpty()) return sb;

        float safeDensity = (!Float.isNaN(density) && !Float.isInfinite(density) && density > 0f)
                ? density : resolveDisplayDensity();
        boolean light = palette == null || palette.light;
        int accentBase = palette != null
                ? (palette.tokens != null ? palette.tokens.accentBlue : palette.accentBlue)
                : 0xFF1C80E8;
        int accentText = palette != null
                ? (palette.tokens != null ? palette.tokens.accentText : palette.accentBlue)
                : 0xFF1C80E8;
        int textPrimary = palette != null ? palette.textPrimary : (light ? 0xFF0F172A : 0xFFFFFFFF);
        int muted = palette != null ? palette.textSecondary : (light ? 0xFF647080 : 0xFF94A3B8);
        int dividerColor = palette != null ? palette.divider : ContrastGuard.withAlpha(textPrimary, 36);
        int codeBg = ContrastGuard.withAlpha(textPrimary, light ? 20 : 38);
        int citationBg = resolveCitationBg(accentBase, light);

        for (int bIdx = 0; bIdx < blocks.size(); bIdx++) {
            Block b = blocks.get(bIdx);
            if (bIdx > 0) {
                Block prev = blocks.get(bIdx - 1);
                boolean tightList = (prev.type == BlockType.BULLET && b.type == BlockType.BULLET)
                        || (prev.type == BlockType.NUMBERED && b.type == BlockType.NUMBERED)
                        || (prev.type == BlockType.QUOTE && b.type == BlockType.QUOTE);
                sb.append(tightList ? "\n" : "\n\n");
            }

            int start = sb.length();
            switch (b.type) {
                case HEADING_1:
                case HEADING_2:
                case HEADING_3:
                case HEADING_4: {
                    appendInline(sb, b.text, accentText, codeBg, citationBg, null, onCitationClick, 0);
                    int end = sb.length();
                    float scale;
                    if (b.type == BlockType.HEADING_1) scale = 1.24f;
                    else if (b.type == BlockType.HEADING_2) scale = 1.14f;
                    else if (b.type == BlockType.HEADING_3) scale = 1.06f;
                    else scale = 1.00f;
                    sb.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    if (scale != 1.00f) {
                        sb.setSpan(new RelativeSizeSpan(scale), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    } else {
                        sb.setSpan(new ForegroundColorSpan(muted), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    break;
                }
                case DIVIDER: {
                    sb.append("\u200B");
                    int end = sb.length();
                    int strokePx = Math.max(1, dpToPx(1f, safeDensity));
                    sb.setSpan(new HorizontalRuleSpan(dividerColor, strokePx),
                            start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new RelativeSizeSpan(0.55f), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                }
                case CODE_BLOCK: {
                    if (!b.meta.isEmpty()) {
                        int lblStart = sb.length();
                        sb.append(b.meta).append('\n');
                        sb.setSpan(new ForegroundColorSpan(muted), lblStart, sb.length(),
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        sb.setSpan(new RelativeSizeSpan(0.82f), lblStart, sb.length(),
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    int codeStart = sb.length();
                    sb.append(b.text);
                    int end = sb.length();
                    sb.setSpan(new TypefaceSpan("monospace"), codeStart, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new RelativeSizeSpan(0.90f), codeStart, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new BackgroundColorSpan(codeBg), codeStart, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    int codeIndent = dpToPx(8f, safeDensity);
                    sb.setSpan(new LeadingMarginSpan.Standard(codeIndent, codeIndent),
                            start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                }
                case QUOTE: {
                    appendInline(sb, b.text, accentText, codeBg, citationBg, muted, onCitationClick, 0);
                    int end = sb.length();
                    QuoteSpan quoteSpan = new QuoteSpan(accentBase, dpToPx(3f, safeDensity), dpToPx(10f, safeDensity));
                    sb.setSpan(quoteSpan, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new StyleSpan(Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                }
                case BULLET: {
                    int indentLevel = 0;
                    if (!b.meta.isEmpty()) {
                        try { indentLevel = Math.max(0, Math.min(3, Integer.parseInt(b.meta))); }
                        catch (NumberFormatException ignored) {}
                    }
                    String bulletGlyph = indentLevel == 0 ? "\u2022 " : (indentLevel == 1 ? "\u25E6 " : "\u25AA ");
                    sb.append(bulletGlyph);
                    appendInline(sb, b.text, accentText, codeBg, citationBg, null, onCitationClick, 0);
                    int end = sb.length();
                    int extraIndent = indentLevel * 14;
                    sb.setSpan(new LeadingMarginSpan.Standard(
                                    dpToPx(4f + extraIndent, safeDensity),
                                    dpToPx(16f + extraIndent, safeDensity)),
                            start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                }
                case NUMBERED: {
                    int numStart = sb.length();
                    sb.append(b.meta).append(". ");
                    sb.setSpan(new StyleSpan(Typeface.BOLD), numStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    appendInline(sb, b.text, accentText, codeBg, citationBg, null, onCitationClick, 0);
                    int end = sb.length();
                    sb.setSpan(new LeadingMarginSpan.Standard(
                                    dpToPx(4f, safeDensity), dpToPx(20f, safeDensity)),
                            start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                }
                case TABLE: {
                    if (b.tableRows != null) {
                        for (int r = 0; r < b.tableRows.size(); r++) {
                            if (r > 0) sb.append('\n');
                            int rStart = sb.length();
                            List<String> row = b.tableRows.get(r);
                            for (int c = 0; c < row.size(); c++) {
                                if (c > 0) sb.append("  \u00B7  ");
                                appendInline(sb, row.get(c), accentText, codeBg, citationBg, null, onCitationClick, 0);
                            }
                            if (r == 0) {
                                sb.setSpan(new StyleSpan(Typeface.BOLD), rStart, sb.length(),
                                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            }
                        }
                    }
                    break;
                }
                case PARAGRAPH:
                default:
                    appendInline(sb, b.text, accentText, codeBg, citationBg, null, onCitationClick, 0);
                    break;
            }
        }
        return sb;
    }

    private static void appendInline(
            SpannableStringBuilder sb,
            String text,
            int accentText,
            int codeBg,
            int citationBg,
            Integer baseTextColor,
            IntConsumer onCitationClick,
            int depth) {
        List<InlineSpanToken> tokens = parseInline(text);
        for (InlineSpanToken tok : tokens) {
            int s = sb.length();
            switch (tok.kind) {
                case BOLD:
                    if (depth < 2) {
                        appendInline(sb, tok.text, accentText, codeBg, citationBg, baseTextColor, onCitationClick, depth + 1);
                    } else {
                        sb.append(tok.text);
                        if (baseTextColor != null) {
                            sb.setSpan(new ForegroundColorSpan(baseTextColor), s, sb.length(),
                                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        }
                    }
                    sb.setSpan(new StyleSpan(Typeface.BOLD), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                case ITALIC:
                    if (depth < 2) {
                        appendInline(sb, tok.text, accentText, codeBg, citationBg, baseTextColor, onCitationClick, depth + 1);
                    } else {
                        sb.append(tok.text);
                        if (baseTextColor != null) {
                            sb.setSpan(new ForegroundColorSpan(baseTextColor), s, sb.length(),
                                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        }
                    }
                    sb.setSpan(new StyleSpan(Typeface.ITALIC), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                case STRIKE:
                    if (depth < 2) {
                        appendInline(sb, tok.text, accentText, codeBg, citationBg, baseTextColor, onCitationClick, depth + 1);
                    } else {
                        sb.append(tok.text);
                        if (baseTextColor != null) {
                            sb.setSpan(new ForegroundColorSpan(baseTextColor), s, sb.length(),
                                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        }
                    }
                    sb.setSpan(new StrikethroughSpan(), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                case CODE:
                    sb.append(tok.text);
                    if (baseTextColor != null) {
                        sb.setSpan(new ForegroundColorSpan(baseTextColor), s, sb.length(),
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    sb.setSpan(new TypefaceSpan("monospace"), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new RelativeSizeSpan(0.90f), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new BackgroundColorSpan(codeBg), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                case CITATION: {
                    int msgId = -1;
                    try {
                        msgId = Integer.parseInt(tok.meta);
                    } catch (NumberFormatException ignored) {}
                    sb.append(tok.text);
                    int e = sb.length();
                    sb.setSpan(new BackgroundColorSpan(citationBg), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new StyleSpan(Typeface.BOLD), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    if (msgId > 0 && onCitationClick != null) {
                        final int targetId = msgId;
                        sb.setSpan(new ClickableSpan() {
                            @Override
                            public void onClick(View widget) {
                                onCitationClick.accept(targetId);
                            }

                            @Override
                            public void updateDrawState(TextPaint ds) {
                                ds.setColor(accentText);
                                ds.setUnderlineText(false);
                            }
                        }, s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    } else {
                        sb.setSpan(new ForegroundColorSpan(accentText), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    break;
                }
                case LINK: {
                    sb.append(tok.text);
                    int e = sb.length();
                    final String safeUrl = resolveSafeLinkUrl(tok.meta);
                    if (safeUrl != null) {
                        sb.setSpan(new ClickableSpan() {
                            @Override
                            public void onClick(View widget) {
                                if (widget == null) return;
                                try {
                                    Context ctx = widget.getContext();
                                    Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl));
                                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                    ctx.startActivity(intent);
                                } catch (Throwable ignored) {}
                            }

                            @Override
                            public void updateDrawState(TextPaint ds) {
                                ds.setColor(accentText);
                                ds.setUnderlineText(true);
                            }
                        }, s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    } else if (baseTextColor != null) {
                        sb.setSpan(new ForegroundColorSpan(baseTextColor), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    break;
                }
                case PLAIN:
                default:
                    sb.append(tok.text);
                    if (baseTextColor != null) {
                        sb.setSpan(new ForegroundColorSpan(baseTextColor), s, sb.length(),
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    break;
            }
        }
    }

    private static final class HorizontalRuleSpan implements LineBackgroundSpan {
        private final int color;
        private final int strokePx;

        HorizontalRuleSpan(int color, int strokePx) {
            this.color = color;
            this.strokePx = Math.max(1, strokePx);
        }

        @Override
        public void drawBackground(
                Canvas canvas, Paint paint, int left, int right, int top, int baseline,
                int bottom, CharSequence text, int start, int end, int lineNumber) {
            int oldColor = paint.getColor();
            Paint.Style oldStyle = paint.getStyle();
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
            float midY = (top + bottom) * 0.5f;
            canvas.drawRect(left, midY - strokePx * 0.5f, right, midY + strokePx * 0.5f, paint);
            paint.setColor(oldColor);
            paint.setStyle(oldStyle);
        }
    }
}
