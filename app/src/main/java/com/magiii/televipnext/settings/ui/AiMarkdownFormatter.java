package com.magiii.televipnext.settings.ui;

import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.BackgroundColorSpan;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.LeadingMarginSpan;
import android.text.style.QuoteSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.view.View;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java lightweight Markdown parser and Android {@link SpannableStringBuilder} renderer
 * for TeleVip AI streaming responses (+0 KB external dependencies).
 * <p>
 * Supports headings ({@code #}/{@code ##}/{@code ###}), fenced code blocks, blockquotes,
 * bullet &amp; numbered lists, inline {@code **bold**}, {@code *italic*}, {@code ~~strike~~},
 * {@code `code`}, {@code [label](url)}, and clickable {@code [#msgId]} jump-back citations.
 */
public final class AiMarkdownFormatter {

    private static final Pattern CITATION_PATTERN = Pattern.compile("\\[#(\\d{1,10})]");
    private static final Pattern NUMBERED_LIST_PATTERN = Pattern.compile("^\\s*(\\d+)\\.\\s+(.*)$");
    private static final Pattern BULLET_LIST_PATTERN = Pattern.compile("^\\s*[-*•]\\s+(.*)$");
    private static final Pattern HEADING_PATTERN = Pattern.compile("^(#{1,3})\\s+(.*)$");

    public enum BlockType {
        PARAGRAPH,
        HEADING_1,
        HEADING_2,
        HEADING_3,
        CODE_BLOCK,
        QUOTE,
        BULLET,
        NUMBERED
    }

    public static final class Block {
        public final BlockType type;
        public final String text;
        public final String meta; // language for CODE_BLOCK, number for NUMBERED

        public Block(BlockType type, String text, String meta) {
            this.type = type;
            this.text = text != null ? text : "";
            this.meta = meta != null ? meta : "";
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
     * fenced code blocks so partial SSE chunks render cleanly without flicker.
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

            Matcher hm = HEADING_PATTERN.matcher(trimmed);
            if (hm.matches()) {
                flushParagraph(blocks, paraBuf);
                int level = hm.group(1).length();
                BlockType bt = level == 1 ? BlockType.HEADING_1
                        : (level == 2 ? BlockType.HEADING_2 : BlockType.HEADING_3);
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
                blocks.add(new Block(BlockType.BULLET, bm.group(1), ""));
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
            // Unclosed fenced block while streaming — still render cleanly as code
            blocks.add(new Block(BlockType.CODE_BLOCK, codeBuf.toString(), codeLang));
        }
        flushParagraph(blocks, paraBuf);
        return blocks;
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

    public static final class Segment {
        public final boolean isCode;
        public final List<Block> proseBlocks;
        public final String code;
        public final String language;

        private Segment(boolean isCode, List<Block> proseBlocks, String code, String language) {
            this.isCode = isCode;
            this.proseBlocks = proseBlocks;
            this.code = code != null ? code : "";
            this.language = language != null ? language : "";
        }

        public static Segment prose(List<Block> blocks) {
            return new Segment(false, blocks, "", "");
        }

        public static Segment code(String code, String language) {
            return new Segment(true, null, code, language);
        }
    }

    /**
     * Splits Markdown into alternating prose segments and standalone fenced code blocks so UI
     * cards can render each code block with a dedicated language header and 1-tap Copy button.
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
            IntConsumer onCitationClick) {
        if (markdown == null || markdown.isEmpty()) return new SpannableStringBuilder();
        return formatBlocks(parseBlocks(markdown), palette, onCitationClick);
    }

    public static SpannableStringBuilder formatBlocks(
            List<Block> blocks,
            UiDesign.Palette palette,
            IntConsumer onCitationClick) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        if (blocks == null || blocks.isEmpty()) return sb;

        boolean light = palette == null || palette.light;
        int accent = palette != null ? palette.accentBlue : 0xFF1C80E8;
        int muted = palette != null ? palette.textSecondary : (light ? 0xFF647080 : 0xFF94A3B8);
        int codeBg = light ? 0x1A0F172A : 0x2EFFFFFF;
        int citationBg = light ? 0x221C80E8 : 0x33409CFF;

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
                case HEADING_3: {
                    appendInline(sb, b.text, accent, codeBg, citationBg, onCitationClick);
                    int end = sb.length();
                    float scale = b.type == BlockType.HEADING_1 ? 1.24f
                            : (b.type == BlockType.HEADING_2 ? 1.14f : 1.06f);
                    sb.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new RelativeSizeSpan(scale), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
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
                    sb.setSpan(new LeadingMarginSpan.Standard(16, 16), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                }
                case QUOTE: {
                    appendInline(sb, b.text, accent, codeBg, citationBg, onCitationClick);
                    int end = sb.length();
                    sb.setSpan(new QuoteSpan(accent), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new ForegroundColorSpan(muted), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new StyleSpan(Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                }
                case BULLET: {
                    sb.append("• ");
                    appendInline(sb, b.text, accent, codeBg, citationBg, onCitationClick);
                    int end = sb.length();
                    sb.setSpan(new LeadingMarginSpan.Standard(12, 34), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                }
                case NUMBERED: {
                    int numStart = sb.length();
                    sb.append(b.meta).append(". ");
                    sb.setSpan(new StyleSpan(Typeface.BOLD), numStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    appendInline(sb, b.text, accent, codeBg, citationBg, onCitationClick);
                    int end = sb.length();
                    sb.setSpan(new LeadingMarginSpan.Standard(10, 38), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                }
                case PARAGRAPH:
                default:
                    appendInline(sb, b.text, accent, codeBg, citationBg, onCitationClick);
                    break;
            }
        }
        return sb;
    }

    private static void appendInline(
            SpannableStringBuilder sb,
            String text,
            int accent,
            int codeBg,
            int citationBg,
            IntConsumer onCitationClick) {
        List<InlineSpanToken> tokens = parseInline(text);
        for (InlineSpanToken tok : tokens) {
            int s = sb.length();
            switch (tok.kind) {
                case BOLD:
                    sb.append(tok.text);
                    sb.setSpan(new StyleSpan(Typeface.BOLD), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                case ITALIC:
                    sb.append(tok.text);
                    sb.setSpan(new StyleSpan(Typeface.ITALIC), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                case STRIKE:
                    sb.append(tok.text);
                    sb.setSpan(new StrikethroughSpan(), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                case CODE:
                    sb.append(' ').append(tok.text).append(' ');
                    sb.setSpan(new TypefaceSpan("monospace"), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new RelativeSizeSpan(0.90f), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new BackgroundColorSpan(codeBg), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                case CITATION: {
                    int msgId = -1;
                    try {
                        msgId = Integer.parseInt(tok.meta);
                    } catch (NumberFormatException ignored) {}
                    sb.append(' ').append(tok.text).append(' ');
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
                                ds.setColor(accent);
                                ds.setUnderlineText(false);
                            }
                        }, s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    } else {
                        sb.setSpan(new ForegroundColorSpan(accent), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    break;
                }
                case LINK:
                    sb.append(tok.text);
                    sb.setSpan(new ForegroundColorSpan(accent), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                case PLAIN:
                default:
                    sb.append(tok.text);
                    break;
            }
        }
    }
}
