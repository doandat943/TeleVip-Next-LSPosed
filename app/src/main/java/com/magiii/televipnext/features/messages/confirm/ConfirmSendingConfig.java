package com.magiii.televipnext.features.messages.confirm;

import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.Locale;

/**
 * Configuration and pure classification/formatting helpers for {@link ConfirmSendingHooks}.
 * Stores master and per-category confirmation toggles in {@link ConfigPreferences},
 * defaulting individual categories to {@code true} so enabling the master switch
 * immediately protects all categories until the user customizes them.
 */
public final class ConfirmSendingConfig {

    public static final int KIND_NONE = 0;
    public static final int KIND_STICKER = 1;
    public static final int KIND_GIF = 2;
    public static final int KIND_VOICE = 3;
    public static final int KIND_ROUND_VIDEO = 4;
    public static final int KIND_CALL_VOICE = 5;
    public static final int KIND_CALL_VIDEO = 6;
    public static final int KIND_PAID_REACTION = 7;
    public static final int KIND_REACTION = 8;
    public static final int KIND_BOT_COMMAND = 9;
    public static final int TOTAL_TYPES = 7;

    private ConfirmSendingConfig() {}

    /**
     * Immutable snapshot of master and per-action confirmation settings.
     */
    public static final class Config {
        public final boolean enabled;
        public final boolean sticker;
        public final boolean gif;
        public final boolean voice;
        public final boolean roundVideo;
        public final boolean call;
        public final boolean paidReaction;
        public final boolean botCommand;

        public Config(
                boolean enabled,
                boolean sticker,
                boolean gif,
                boolean voice,
                boolean roundVideo,
                boolean call,
                boolean paidReaction,
                boolean botCommand) {
            this.enabled = enabled;
            this.sticker = sticker;
            this.gif = gif;
            this.voice = voice;
            this.roundVideo = roundVideo;
            this.call = call;
            this.paidReaction = paidReaction;
            this.botCommand = botCommand;
        }

        public boolean isKindEnabled(int kind) {
            if (!enabled) return false;
            switch (kind) {
                case KIND_STICKER:
                    return sticker;
                case KIND_GIF:
                    return gif;
                case KIND_VOICE:
                    return voice;
                case KIND_ROUND_VIDEO:
                    return roundVideo;
                case KIND_CALL_VOICE:
                case KIND_CALL_VIDEO:
                    return call;
                case KIND_PAID_REACTION:
                case KIND_REACTION:
                    return paidReaction;
                case KIND_BOT_COMMAND:
                    return botCommand;
                default:
                    return false;
            }
        }

        public int enabledTypeCount() {
            int count = 0;
            if (sticker) count++;
            if (gif) count++;
            if (voice) count++;
            if (roundVideo) count++;
            if (call) count++;
            if (paidReaction) count++;
            if (botCommand) count++;
            return count;
        }
    }

    public static Config load() {
        return new Config(
                isEnabled(),
                getStickerEnabled(),
                getGifEnabled(),
                getVoiceEnabled(),
                getRoundVideoEnabled(),
                getCallEnabled(),
                getPaidReactionEnabled(),
                getBotCommandEnabled()
        );
    }

    public static boolean isEnabled() {
        return ConfigPreferences.isInitialized()
                && ConfigPreferences.getBoolean(Keys.ConfirmSending);
    }

    public static void setEnabled(boolean v) {
        if (!ConfigPreferences.isInitialized()) return;
        ConfigPreferences.putBoolean(Keys.ConfirmSending, v);
    }

    public static boolean getStickerEnabled() { return getBoolDefaultTrue(Keys.ConfirmSendSticker); }
    public static void setStickerEnabled(boolean v) { putBool(Keys.ConfirmSendSticker, v); }

    public static boolean getGifEnabled() { return getBoolDefaultTrue(Keys.ConfirmSendGif); }
    public static void setGifEnabled(boolean v) { putBool(Keys.ConfirmSendGif, v); }

    public static boolean getVoiceEnabled() { return getBoolDefaultTrue(Keys.ConfirmSendVoice); }
    public static void setVoiceEnabled(boolean v) { putBool(Keys.ConfirmSendVoice, v); }

    public static boolean getRoundVideoEnabled() { return getBoolDefaultTrue(Keys.ConfirmSendRoundVideo); }
    public static void setRoundVideoEnabled(boolean v) { putBool(Keys.ConfirmSendRoundVideo, v); }

    public static boolean getCallEnabled() { return getBoolDefaultTrue(Keys.ConfirmSendCall); }
    public static void setCallEnabled(boolean v) { putBool(Keys.ConfirmSendCall, v); }

    public static boolean getPaidReactionEnabled() { return getBoolDefaultTrue(Keys.ConfirmSendPaidReaction); }
    public static void setPaidReactionEnabled(boolean v) { putBool(Keys.ConfirmSendPaidReaction, v); }

    public static boolean getBotCommandEnabled() { return getBoolDefaultTrue(Keys.ConfirmSendBotCommand); }
    public static void setBotCommandEnabled(boolean v) { putBool(Keys.ConfirmSendBotCommand, v); }

    private static boolean getBoolDefaultTrue(String key) {
        if (!ConfigPreferences.isInitialized()) return true;
        if (!ConfigPreferences.contains(key)) return true;
        return ConfigPreferences.getBoolean(key);
    }

    private static void putBool(String key, boolean v) {
        if (!ConfigPreferences.isInitialized()) return;
        ConfigPreferences.putBoolean(key, v);
    }

    /**
     * Classifies an outgoing {@code TLRPC$Document} into one of the confirmable message kinds.
     * <ul>
     *     <li>Custom emoji are always excluded.</li>
     *     <li>Stickers take priority over animated attributes so animated stickers never misclassify as GIFs.</li>
     *     <li>Round videos always take priority (they carry {@code videoEditedInfo != null}).</li>
     *     <li>Muted gallery videos sent intentionally as GIFs carry {@code hasVideoEditedInfo = true}
     *         and are excluded so users are not prompted after explicitly confirming in the gallery editor.</li>
     *     <li>Regular gallery videos ({@code roundVideo=false}) and music files ({@code voice=false})
     *         return {@link #KIND_NONE}.</li>
     * </ul>
     */
    public static int classifyDocumentKind(
            boolean isCustomEmoji,
            boolean isSticker,
            boolean isRoundVideo,
            boolean isVoice,
            boolean isGif,
            boolean hasVideoEditedInfo) {
        if (isCustomEmoji) return KIND_NONE;
        if (isSticker) return KIND_STICKER;
        if (isRoundVideo) return KIND_ROUND_VIDEO;
        if (isVoice) return KIND_VOICE;
        if (isGif && !hasVideoEditedInfo) return KIND_GIF;
        return KIND_NONE;
    }

    /**
     * Formats the compact pill status label shown on the Settings row.
     */
    public static String formatSummaryLabel(Config cfg, String onLabel, String offLabel) {
        if (cfg == null || !cfg.enabled) {
            return offLabel;
        }
        int count = cfg.enabledTypeCount();
        if (count <= 0) {
            return offLabel;
        }
        if (count == TOTAL_TYPES) {
            return onLabel;
        }
        return count + "/" + TOTAL_TYPES;
    }

    /**
     * Formats a callee or chat user display name from {@code TLRPC$User} fields without crashing on
     * nulls or blank segments.
     */
    public static String formatCalleeName(String firstName, String lastName, String username) {
        String first = firstName != null ? firstName.trim() : "";
        String last = lastName != null ? lastName.trim() : "";
        if (!first.isEmpty() && !last.isEmpty()) {
            return first + " " + last;
        }
        if (!first.isEmpty()) {
            return first;
        }
        if (!last.isEmpty()) {
            return last;
        }
        String handle = username != null ? username.trim() : "";
        if (handle.startsWith("@")) {
            handle = handle.substring(1).trim();
        }
        return handle.isEmpty() ? "" : ("@" + handle);
    }

    /**
     * Formats a voice/video duration in seconds as {@code m:ss} (or {@code h:mm:ss} for >= 1h).
     * Returns empty string when duration is non-positive or non-finite.
     */
    public static String formatDuration(double durationSec) {
        if (Double.isNaN(durationSec) || Double.isInfinite(durationSec) || durationSec <= 0d) {
            return "";
        }
        long totalSec = Math.max(1L, Math.round(durationSec));
        long hours = totalSec / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        long secs = totalSec % 60L;
        if (hours > 0L) {
            return String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs);
        }
        return String.format(Locale.US, "%d:%02d", mins, secs);
    }

    /**
     * Inserts {@code calleeName} into {@code templateWithName} using literal replacement (never
     * {@code String.format}, which would fail on user display names containing {@code %}),
     * falling back to {@code fallbackWithoutName} when no name is available.
     */
    public static String formatCallPromptMessage(
            String templateWithName,
            String fallbackWithoutName,
            String calleeName) {
        return replacePlaceholderOrFallback(templateWithName, fallbackWithoutName, calleeName);
    }

    /**
     * Builds the Star reaction confirmation prompt without using {@code String.format} on user/chat
     * names that may contain literal {@code %}.
     */
    public static String formatPaidReactionPromptMessage(
            String templateWithRecipient,
            String templateGeneric,
            int starCount,
            String recipientName) {
        String stars = String.valueOf(Math.max(1, starCount));
        String trimmed = recipientName != null ? recipientName.trim() : "";
        if (!trimmed.isEmpty()
                && templateWithRecipient != null
                && templateWithRecipient.contains("%d")
                && templateWithRecipient.contains("%s")) {
            return templateWithRecipient.replace("%d", stars).replace("%s", trimmed);
        }
        if (templateGeneric != null && templateGeneric.contains("%d")) {
            return templateGeneric.replace("%d", stars);
        }
        return templateGeneric != null ? templateGeneric : "";
    }

    /**
     * Builds the reaction confirmation prompt without using {@code String.format} on chat titles
     * that may contain literal {@code %}, prepending the emoji when present.
     */
    public static String formatReactionPromptMessage(
            String templateWithRecipient,
            String fallbackWithoutRecipient,
            String emoji,
            String recipientName) {
        String base = replacePlaceholderOrFallback(templateWithRecipient, fallbackWithoutRecipient, recipientName);
        String trimmedEmoji = emoji != null ? emoji.trim() : "";
        if (!trimmedEmoji.isEmpty() && !base.isEmpty()) {
            return trimmedEmoji + " " + base;
        }
        return base;
    }

    /**
     * Builds the send confirmation message including recipient chat name when resolved and a
     * dedicated duration line for voice / round-video messages.
     */
    public static String formatSendPromptMessage(
            String templateWithRecipient,
            String fallbackWithoutRecipient,
            String recipientName,
            String durationTemplate,
            String formattedDuration) {
        String base = replacePlaceholderOrFallback(
                templateWithRecipient, fallbackWithoutRecipient, recipientName);
        String dur = formattedDuration != null ? formattedDuration.trim() : "";
        if (!dur.isEmpty() && durationTemplate != null && durationTemplate.contains("%s")) {
            return base + "\n" + durationTemplate.replace("%s", dur);
        }
        return base;
    }

    /**
     * Returns {@code true} iff {@code message} is a standalone Telegram bot command token
     * ({@code /command} or {@code /command@bot_username}), excluding multi-word messages with
     * arguments, file paths containing additional slashes, or malformed strings.
     */
    public static boolean isBotCommandMessage(String message) {
        if (message == null) return false;
        String s = message.trim();
        int len = s.length();
        if (len < 2 || s.charAt(0) != '/') return false;
        int at = s.indexOf('@');
        if (at >= 0) {
            if (s.indexOf('@', at + 1) >= 0) return false;
            int cmdLen = at - 1;
            int userLen = len - (at + 1);
            if (cmdLen < 1 || cmdLen > 64 || userLen < 3 || userLen > 64) return false;
            return isAsciiWordRange(s, 1, at) && isAsciiWordRange(s, at + 1, len);
        }
        int cmdLen = len - 1;
        if (cmdLen < 1 || cmdLen > 64) return false;
        return isAsciiWordRange(s, 1, len);
    }

    private static boolean isAsciiWordRange(String s, int start, int end) {
        for (int i = start; i < end; i++) {
            char c = s.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '_';
            if (!ok) return false;
        }
        return true;
    }

    /**
     * Builds the bot command confirmation prompt using safe single-pass literal substitution
     * ({@code %1$s} = command, {@code %2$s} = recipient; generic fallback uses {@code %s} = command).
     */
    public static String formatBotCommandPromptMessage(
            String templateWithRecipient,
            String fallbackWithoutRecipient,
            String commandText,
            String recipientName) {
        String cmd = commandText != null ? commandText.trim() : "";
        String recipient = recipientName != null ? recipientName.trim() : "";
        if (!cmd.isEmpty() && !recipient.isEmpty()
                && templateWithRecipient != null
                && templateWithRecipient.contains("%1$s")
                && templateWithRecipient.contains("%2$s")) {
            return replaceTwoTokens(templateWithRecipient, "%1$s", cmd, "%2$s", recipient);
        }
        if (!cmd.isEmpty() && fallbackWithoutRecipient != null && fallbackWithoutRecipient.contains("%s")) {
            return fallbackWithoutRecipient.replace("%s", cmd);
        }
        return fallbackWithoutRecipient != null ? fallbackWithoutRecipient : "";
    }

    private static String replaceTwoTokens(
            String template, String tokenA, String valA, String tokenB, String valB) {
        int idxA = template.indexOf(tokenA);
        int idxB = template.indexOf(tokenB);
        if (idxA < 0 || idxB < 0) return template;
        StringBuilder sb = new StringBuilder(template.length() + valA.length() + valB.length());
        if (idxA < idxB) {
            sb.append(template, 0, idxA)
                    .append(valA)
                    .append(template, idxA + tokenA.length(), idxB)
                    .append(valB)
                    .append(template, idxB + tokenB.length(), template.length());
        } else {
            sb.append(template, 0, idxB)
                    .append(valB)
                    .append(template, idxB + tokenB.length(), idxA)
                    .append(valA)
                    .append(template, idxA + tokenA.length(), template.length());
        }
        return sb.toString();
    }

    /**
     * Pure path-safety check ensuring cancelled voice/round-video temp cleanup can ONLY ever
     * remove files strictly inside one of the app's own cache directories.
     */
    public static boolean isSafeCacheTempFile(
            String filePath, String internalCacheDir, String externalCacheDir) {
        if (filePath == null || filePath.isEmpty()) return false;
        String normalized = normalizePath(filePath);
        if (normalized.isEmpty() || normalized.contains("/../") || normalized.endsWith("/..")) {
            return false;
        }
        return isStrictlyInsideDir(normalized, internalCacheDir)
                || isStrictlyInsideDir(normalized, externalCacheDir);
    }

    private static boolean isStrictlyInsideDir(String normalizedFile, String dirPath) {
        if (dirPath == null || dirPath.isEmpty()) return false;
        String normDir = normalizePath(dirPath);
        if (normDir.isEmpty()) return false;
        String prefix = normDir.endsWith("/") ? normDir : (normDir + "/");
        return normalizedFile.startsWith(prefix) && normalizedFile.length() > prefix.length();
    }

    private static String normalizePath(String p) {
        String s = p.trim().replace('\\', '/');
        while (s.contains("//")) {
            s = s.replace("//", "/");
        }
        if (s.length() > 1 && s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static String replacePlaceholderOrFallback(
            String templateWithName, String fallbackWithoutName, String value) {
        String trimmed = value != null ? value.trim() : "";
        if (!trimmed.isEmpty() && templateWithName != null && templateWithName.contains("%s")) {
            return templateWithName.replace("%s", trimmed);
        }
        return fallbackWithoutName != null ? fallbackWithoutName : "";
    }
}
