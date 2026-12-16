package com.magiii.televipnext.features.ai.core;

import com.magiii.televipnext.core.i18n.Translator;

import java.net.URI;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java URL normalization, local/LAN detection, non-text model filtering,
 * and prompt-injection XML nonce utilities (zero model-name or vendor heuristics).
 */
public final class AiModelUtil {

    private static final SecureRandom RNG = new SecureRandom();
    private static final Pattern CODE_FENCE_RE = Pattern.compile("^```(?:[a-zA-Z0-9_-]+)?\\s*([\\s\\S]*?)\\s*```$");
    private static final Pattern COT_LINE_RE = Pattern.compile("(?m)^\\[COT\\].*(?:\\r?\\n)?");
    private static final Pattern LEAKED_NONCE_TAG_RE = Pattern.compile(
            "</?(?:msg_data_[0-9a-fA-F]{6}|data-[0-9a-fA-F]{6})>\\s*");
    private static final Pattern PRIVATE_172_RE = Pattern.compile("^172\\.(?:1[6-9]|2\\d|3[01])\\..*");

    /** Keywords identifying non-text-generation models returned by /models endpoints. */
    private static final String[] NON_TEXT_MODEL_KEYWORDS = new String[]{
            "whisper", "tts", "stt", "asr-", "-asr", "transcribe", "speech",
            "embed", "embedding", "rerank", "bge-", "e5-", "text-similarity",
            "moderation", "omni-moderation", "guard", "shieldgemma",
            "dall-e", "dalle", "flux", "imagen", "sdxl", "stable-diffusion",
            "midjourney", "ideogram", "recraft", "kolors", "wan2", "sora", "veo",
            "kling", "runway", "luma", "pika", "minimax-video", "cogvideo",
            "music", "lyria", "suno", "udio", "chirp", "bark", "kokoro",
            "realtime", "audio-preview", "live-preview", "aqa", "bison",
            "gecko", "text-bison", "chat-bison", "learnlm", "robotics",
            "computer-use", "deep-research", "ocr-only", "classifier", "detect"
    };

    private AiModelUtil() {}

    /**
     * Normalizes user-entered base URLs to the clean root expected by each standard wire protocol.
     */
    public static String normalizeBaseUrl(String rawUrl, AiProtocol protocol) {
        if (rawUrl == null) return "";
        String url = rawUrl.trim();
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        if (url.isEmpty()) {
            return url;
        }
        String lower = url.toLowerCase(Locale.US);
        if (protocol == AiProtocol.OPENAI_RESPONSES && lower.endsWith("/responses")) {
            url = url.substring(0, url.length() - "/responses".length());
        } else if ((protocol == AiProtocol.OPENAI_CHAT_COMPLETIONS || protocol == AiProtocol.OPENAI_RESPONSES)
                && lower.endsWith("/chat/completions")) {
            url = url.substring(0, url.length() - "/chat/completions".length());
        } else if (protocol == AiProtocol.ANTHROPIC && lower.endsWith("/messages")) {
            url = url.substring(0, url.length() - "/messages".length());
        } else if (protocol == AiProtocol.GEMINI_NATIVE && lower.endsWith("/openai")) {
            url = url.substring(0, url.length() - "/openai".length());
        }
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }

    /**
     * Returns {@code true} when {@code url} points to localhost or an RFC1918/mDNS local LAN host.
     */
    public static boolean isLocalUrl(String url) {
        if (url == null || url.trim().isEmpty()) return false;
        try {
            URI uri = URI.create(url.trim());
            String host = uri.getHost();
            if (host == null || host.isEmpty()) return false;
            String h = host.toLowerCase(Locale.US);
            if (h.startsWith("[") && h.endsWith("]")) {
                h = h.substring(1, h.length() - 1);
            }
            return "localhost".equals(h)
                    || "::1".equals(h)
                    || "0.0.0.0".equals(h)
                    || h.startsWith("127.")
                    || h.startsWith("10.")
                    || h.startsWith("192.168.")
                    || PRIVATE_172_RE.matcher(h).matches()
                    || h.endsWith(".local")
                    || h.endsWith(".lan")
                    || h.endsWith(".internal");
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Filters out embeddings, TTS/STT, image/video generators, moderation, and realtime endpoints
     * when presenting model pickers from {@code /models}.
     */
    public static boolean isTextGenerationModel(String modelId) {
        if (modelId == null || modelId.trim().isEmpty()) return false;
        String lower = modelId.trim().toLowerCase(Locale.US);
        for (String kw : NON_TEXT_MODEL_KEYWORDS) {
            if (lower.contains(kw)) return false;
        }
        return true;
    }

    /**
     * Generates a random 6-hex nonce tag (e.g. {@code data-a9f31c}) to wrap untrusted
     * chat text against prompt-injection attacks.
     */
    public static String randomDataTag() {
        return randomDataTag("data-");
    }

    public static String randomDataTag(String prefix) {
        String p = (prefix != null && !prefix.isEmpty()) ? prefix : "data-";
        return String.format(Locale.US, "%s%06x", p, RNG.nextInt(0xFFFFFF));
    }

    public static String wrapWithTag(String tag, String content) {
        return "<" + tag + ">\n" + (content != null ? content : "") + "\n</" + tag + ">";
    }

    public static String resolveLanguageDisplayName(String langCode) {
        if (langCode != null && !langCode.trim().isEmpty()
                && !Translator.LANG_AUTO.equalsIgnoreCase(langCode.trim())) {
            String tag = langCode.trim().replace("-r", "-").replace('_', '-');
            if ("zh-CN".equalsIgnoreCase(tag) || "zh-Hans".equalsIgnoreCase(tag)) {
                return "Simplified Chinese";
            }
            if ("zh-TW".equalsIgnoreCase(tag) || "zh-Hant".equalsIgnoreCase(tag)) {
                return "Traditional Chinese";
            }
            Locale loc = Locale.forLanguageTag(tag);
            String name = loc.getDisplayLanguage(Locale.ENGLISH);
            if (name != null && !name.trim().isEmpty() && !name.equalsIgnoreCase("und")) {
                return name;
            }
            return tag;
        }
        return resolvePreferredLanguageName();
    }

    public static String resolvePreferredLanguageName() {
        try {
            String code = Translator.getCurrentLangCode();
            if (code != null && !code.trim().isEmpty()
                    && !Translator.LANG_AUTO.equalsIgnoreCase(code.trim())) {
                String tag = code.trim().replace("-r", "-").replace('_', '-');
                Locale loc = Locale.forLanguageTag(tag);
                String name = loc.getDisplayLanguage(Locale.ENGLISH);
                if (name != null && !name.trim().isEmpty() && !name.equalsIgnoreCase("und")) {
                    return name;
                }
            }
        } catch (Throwable ignored) {}
        String def = Locale.getDefault().getDisplayLanguage(Locale.ENGLISH);
        return (def != null && !def.trim().isEmpty()) ? def : "English";
    }

    public static String stripLeakedNonceTags(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        return LEAKED_NONCE_TAG_RE.matcher(raw).replaceAll("");
    }

    /**
     * Strips leaked {@code [COT]} lines, leaked XML nonce tags, optional XML wrapper tags,
     * and outer markdown code fences for clean plain-text outputs (translations / rewrites).
     */
    public static String cleanPlainOutput(String raw, String wrapperTag) {
        if (raw == null) return "";
        String out = stripLeakedNonceTags(COT_LINE_RE.matcher(raw).replaceAll("")).trim();
        if (wrapperTag != null && !wrapperTag.isEmpty()) {
            String open = "<" + wrapperTag + ">";
            String close = "</" + wrapperTag + ">";
            if (out.startsWith(open)) {
                out = out.substring(open.length()).trim();
            }
            if (out.endsWith(close)) {
                out = out.substring(0, out.length() - close.length()).trim();
            }
        }
        Matcher m = CODE_FENCE_RE.matcher(out);
        if (m.matches()) {
            out = m.group(1).trim();
        }
        return out;
    }
}
