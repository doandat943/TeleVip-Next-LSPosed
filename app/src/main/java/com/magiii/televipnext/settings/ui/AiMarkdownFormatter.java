package com.magiii.televipnext.settings.ui;

import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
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

import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.util.ArrayList;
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
 * Supports headings ({@code #}/{@code ##}/{@code ###}), fenced code blocks, blockquotes,
 * bullet &amp; numbered lists, inline {@code **bold**}, {@code *italic*}, {@code ~~strike~~},
 * {@code `code`}, {@code [label](url)}, and clickable {@code [#msgId]} jump-back citations.
 */
public final class AiMarkdownFormatter {

    private static final Pattern CITATION_PATTERN = Pattern.compile("\\[#(\\d{1,10})]");
    private static final Pattern NUMBERED_LIST_PATTERN = Pattern.compile("^\\s*(\\d+)\\.\\s+(.*)$");
    private static final Pattern BULLET_LIST_PATTERN = Pattern.compile("^\\s*[-*\u2022]\\s+(.*)$");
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
        return format(markdown, palette, onCitationClick, resolveDisplayDensity());
    }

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
            IntConsumer onCitationClick) {
        return formatBlocks(blocks, palette, onCitationClick, resolveDisplayDensity());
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
        int muted = palette != null ? palette.textSecondary : (light ? 0xFF647080 : 0xFF94A3B8);
        int codeBg = light ? 0x1A0F172A : 0x2EFFFFFF;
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
                case HEADING_3: {
                    appendInline(sb, b.text, accentText, codeBg, citationBg, null, onCitationClick);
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
                    int codeIndent = dpToPx(8f, safeDensity);
                    sb.setSpan(new LeadingMarginSpan.Standard(codeIndent, codeIndent),
                            start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                }
                case QUOTE: {
                    // Pass muted as baseTextColor so inline links and citations retain accentText contrast
                    appendInline(sb, b.text, accentText, codeBg, citationBg, muted, onCitationClick);
                    int end = sb.length();
                    QuoteSpan quoteSpan = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                            ? new QuoteSpan(accentBase, dpToPx(3f, safeDensity), dpToPx(10f, safeDensity))
                            : new QuoteSpan(accentBase);
                    sb.setSpan(quoteSpan, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new StyleSpan(Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                }
                case BULLET: {
                    sb.append("\u2022 ");
                    appendInline(sb, b.text, accentText, codeBg, citationBg, null, onCitationClick);
                    int end = sb.length();
                    sb.setSpan(new LeadingMarginSpan.Standard(
                                    dpToPx(4f, safeDensity), dpToPx(16f, safeDensity)),
                            start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                }
                case NUMBERED: {
                    int numStart = sb.length();
                    sb.append(b.meta).append(". ");
                    sb.setSpan(new StyleSpan(Typeface.BOLD), numStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    appendInline(sb, b.text, accentText, codeBg, citationBg, null, onCitationClick);
                    int end = sb.length();
                    sb.setSpan(new LeadingMarginSpan.Standard(
                                    dpToPx(4f, safeDensity), dpToPx(20f, safeDensity)),
                            start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                }
                case PARAGRAPH:
                default:
                    appendInline(sb, b.text, accentText, codeBg, citationBg, null, onCitationClick);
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
            IntConsumer onCitationClick) {
        List<InlineSpanToken> tokens = parseInline(text);
        for (InlineSpanToken tok : tokens) {
            int s = sb.length();
            switch (tok.kind) {
                case BOLD:
                    sb.append(tok.text);
                    if (baseTextColor != null) {
                        sb.setSpan(new ForegroundColorSpan(baseTextColor), s, sb.length(),
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    sb.setSpan(new StyleSpan(Typeface.BOLD), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                case ITALIC:
                    sb.append(tok.text);
                    if (baseTextColor != null) {
                        sb.setSpan(new ForegroundColorSpan(baseTextColor), s, sb.length(),
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    sb.setSpan(new StyleSpan(Typeface.ITALIC), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                case STRIKE:
                    sb.append(tok.text);
                    if (baseTextColor != null) {
                        sb.setSpan(new ForegroundColorSpan(baseTextColor), s, sb.length(),
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    sb.setSpan(new StrikethroughSpan(), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                case CODE:
                    sb.append(' ').append(tok.text).append(' ');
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
}
