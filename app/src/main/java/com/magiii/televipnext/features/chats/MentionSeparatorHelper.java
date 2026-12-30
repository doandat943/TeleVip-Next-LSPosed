package com.magiii.televipnext.features.chats;

import java.util.regex.Pattern;

/**
 * Pure-Java helper for inserting a trailing separator ({@code ", "} or {@code ": "}) after an
 * autocompleted {@code @mention} without firing on manual typing or duplicating punctuation.
 */
public final class MentionSeparatorHelper {

    public static final int MODE_OFF = 0;
    public static final int MODE_COMMA = 1;
    public static final int MODE_COLON = 2;

    private static final Pattern AUTOCOMPLETE_MENTION_PATTERN =
            Pattern.compile("^@[A-Za-z0-9_]{2,64}[ \\u00A0]?$");

    private static final String TRAILING_PUNCTUATION = ",.:;!?)]}>，：；！？";

    private MentionSeparatorHelper() {}

    public static int normalizeMode(int mode) {
        if (mode == MODE_COMMA || mode == MODE_COLON) return mode;
        return MODE_OFF;
    }

    public static String separatorForMode(int mode) {
        switch (mode) {
            case MODE_COMMA:
                return ", ";
            case MODE_COLON:
                return ": ";
            default:
                return "";
        }
    }

    /**
     * Returns the replacement string (e.g. {@code "@alice, "} or {@code "@alice: "}) when
     * {@code inserted} is an autocompleted mention in {@code ChatActivityEnterView#replaceWithText},
     * or {@code null} when no modification should be made.
     */
    public static String buildReplacement(
            CharSequence existingText, int replaceStart, int replaceEnd, CharSequence inserted, int mode) {
        String sep = separatorForMode(mode);
        if (sep.isEmpty() || inserted == null) return null;
        String raw = inserted.toString();
        if (!AUTOCOMPLETE_MENTION_PATTERN.matcher(raw).matches()) {
            return null;
        }
        if (hasFollowingPunctuation(existingText, replaceEnd)) {
            return null;
        }
        String stem = stripSingleTrailingSpace(raw);
        return stem + sep;
    }

    /**
     * Fallback detector for {@code TextWatcher} when {@code replaceWithText} is unavailable:
     * requires a single multi-character insertion ({@code count >= 4}) matching {@code @username }.
     */
    public static String detectAutocompleteInsertion(
            CharSequence fullText, int start, int count, int mode) {
        String sep = separatorForMode(mode);
        if (sep.isEmpty() || fullText == null || count < 4 || start < 0) return null;
        int end = start + count;
        if (end > fullText.length()) return null;
        if (start > 0 && isUsernameChar(fullText.charAt(start - 1))) return null;
        String chunk = fullText.subSequence(start, end).toString();
        if (!chunk.endsWith(" ") && !chunk.endsWith("\u00A0")) return null;
        if (!AUTOCOMPLETE_MENTION_PATTERN.matcher(chunk).matches()) return null;
        if (hasFollowingPunctuation(fullText, end)) return null;
        return stripSingleTrailingSpace(chunk) + sep;
    }

    /** Number of trailing whitespace chars (0 or 1) that the separator replaces. */
    public static int trailingSpaceLength(CharSequence inserted) {
        if (inserted == null || inserted.length() == 0) return 0;
        char last = inserted.charAt(inserted.length() - 1);
        return (last == ' ' || last == '\u00A0') ? 1 : 0;
    }

    private static String stripSingleTrailingSpace(String s) {
        if (!s.isEmpty()) {
            char last = s.charAt(s.length() - 1);
            if (last == ' ' || last == '\u00A0') {
                return s.substring(0, s.length() - 1);
            }
        }
        return s;
    }

    private static boolean hasFollowingPunctuation(CharSequence existingText, int end) {
        if (existingText == null) return false;
        int i = Math.max(0, end);
        while (i < existingText.length()) {
            char c = existingText.charAt(i);
            if (c == ' ' || c == '\t' || c == '\u00A0') {
                i++;
                continue;
            }
            return TRAILING_PUNCTUATION.indexOf(c) >= 0;
        }
        return false;
    }

    private static boolean isUsernameChar(char c) {
        return (c >= 'a' && c <= 'z')
                || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9')
                || c == '_' || c == '@';
    }
}
