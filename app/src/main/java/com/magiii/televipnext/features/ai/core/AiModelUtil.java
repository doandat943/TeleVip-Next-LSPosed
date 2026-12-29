package com.magiii.televipnext.features.ai.core;

import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.features.translator.TargetLanguageCatalog;

import java.net.URI;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java URL normalization, local/LAN detection, non-text model filtering,
 * language display resolution, and prompt-injection XML nonce utilities.
 */
public final class AiModelUtil {

    private static final SecureRandom RNG = new SecureRandom();
    private static final Pattern CODE_FENCE_RE = Pattern.compile("^```(?:[a-zA-Z0-9_-]+)?\\s*([\\s\\S]*?)\\s*```$");
    private static final Pattern LEAKED_NONCE_TAG_RE = Pattern.compile(
            "</?(?:msg_data_[0-9a-fA-F]{6,}|data-[0-9a-fA-F]{6,})>\\s*");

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

    static String safeTrim(String s) {
        return s == null ? "" : s.trim();
    }

    static String stripTrailingSlashes(String raw) {
        String s = safeTrim(raw);
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    /**
     * Normalizes user-entered base URLs to the clean root expected by each standard wire protocol.
     */
    public static String normalizeBaseUrl(String rawUrl, AiProtocol protocol) {
        String url = stripTrailingSlashes(rawUrl);
        if (url.isEmpty()) return url;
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
        return stripTrailingSlashes(url);
    }

    /**
     * Returns {@code true} when {@code url} points to localhost or an RFC1918/mDNS local LAN host.
     */
    public static boolean isLocalUrl(String url) {
        String trimmed = safeTrim(url);
        if (trimmed.isEmpty()) return false;
        try {
            String host = URI.create(trimmed).getHost();
            if (host == null || host.isEmpty()) return false;
            String h = host.toLowerCase(Locale.US);
            if (h.startsWith("[") && h.endsWith("]")) {
                h = h.substring(1, h.length() - 1);
            }
            if ("localhost".equals(h) || "::1".equals(h)) return true;
            int[] ipv4 = parseIpv4Literal(h);
            if (ipv4 != null) {
                return (ipv4[0] == 0 && ipv4[1] == 0 && ipv4[2] == 0 && ipv4[3] == 0)
                        || ipv4[0] == 10
                        || ipv4[0] == 127
                        || (ipv4[0] == 169 && ipv4[1] == 254)
                        || (ipv4[0] == 172 && ipv4[1] >= 16 && ipv4[1] <= 31)
                        || (ipv4[0] == 192 && ipv4[1] == 168);
            }
            // Hostnames are only local for the mDNS/LAN suffixes the UI already
            // promises. A public name such as 127.attacker.com must not pass
            // merely because it starts with a private-range prefix.
            return h.endsWith(".local")
                    || h.endsWith(".lan")
                    || h.endsWith(".internal");
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Parses a strict decimal dotted-quad IPv4 literal, or returns null for hostnames/other forms. */
    private static int[] parseIpv4Literal(String host) {
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) return null;
        int[] octets = new int[4];
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            if (part.isEmpty() || part.length() > 3) return null;
            if (part.length() > 1 && part.charAt(0) == '0') return null;
            for (int j = 0; j < part.length(); j++) {
                char c = part.charAt(j);
                if (c < '0' || c > '9') return null;
            }
            int value = Integer.parseInt(part);
            if (value > 255) return null;
            octets[i] = value;
        }
        return octets;
    }

    /**
     * Filters out embeddings, TTS/STT, image/video generators, moderation, and realtime endpoints
     * when presenting model pickers from {@code /models}.
     */
    public static boolean isTextGenerationModel(String modelId) {
        String clean = safeTrim(modelId);
        if (clean.isEmpty()) return false;
        String lower = clean.toLowerCase(Locale.US);
        for (String kw : NON_TEXT_MODEL_KEYWORDS) {
            if (lower.contains(kw)) return false;
        }
        return true;
    }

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

    /**
     * Wraps untrusted message, transcript, or tool-output text in randomized XML nonce delimiters
     * so adversarial content cannot break out and inject instructions.
     */
    public static String wrapUntrustedData(String text) {
        if (text == null || text.isEmpty()) return "";
        return wrapWithTag(randomDataTag("msg_data_"), text);
    }

    public static String resolveLanguageDisplayName(String langCode) {
        String formatted = formatLanguageCode(langCode);
        return formatted != null ? formatted : resolvePreferredLanguageName();
    }

    public static String resolvePreferredLanguageName() {
        String formatted = formatLanguageCode(Translator.getCurrentLangCode());
        if (formatted != null) return formatted;
        String def = Locale.getDefault().getDisplayLanguage(Locale.ENGLISH);
        return (def != null && !def.trim().isEmpty()) ? def : "English";
    }

    private static String formatLanguageCode(String rawCode) {
        String resolved = TargetLanguageCatalog.resolvePromptName(rawCode);
        return resolved.isEmpty() ? null : resolved;
    }

    public static String stripLeakedNonceTags(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        return LEAKED_NONCE_TAG_RE.matcher(raw).replaceAll("");
    }

    /**
     * Strips leaked XML nonce tags and outer markdown code fences for clean plain-text outputs.
     */
    public static String cleanPlainOutput(String raw) {
        if (raw == null) return "";
        String out = stripLeakedNonceTags(raw).trim();
        Matcher m = CODE_FENCE_RE.matcher(out);
        if (m.matches()) {
            out = m.group(1).trim();
        }
        return out;
    }
}
