package com.magiii.televipnext.features.chats;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Pure-Java filter detecting Android/OEM auto-filled screenshot filename captions while preserving
 * genuine user-typed prose.
 */
public final class ScreenshotCaptionFilter {

    private static final String EXT = "(?:\\.(?:png|jpe?g|webp|heic|heif|bmp))?";

    private static final Pattern TIMESTAMP_SCREENSHOT = Pattern.compile(
            "^(?:screenshot|screen[\\s_-]?shot|screen[\\s_-]?capture|screencap|截屏|スクリーンショット|ảnh\\s+chụp\\s+màn\\s+hình)"
                    + "[\\s_-]+(?:from[\\s_-]+|at[\\s_-]+)?"
                    + "\\d{2,4}[-_.\\s]\\d{1,2}[-_.\\s]\\d{1,4}"
                    + "(?:(?:[-_.\\s]+(?:at[-_.\\s]+)?|t)\\d{1,2}[-_.:]\\d{1,2}(?:[-_.:]\\d{1,2})?(?:[-_.]\\d{1,6})?)"
                    + "(?:[-_](?:[a-z0-9._-]+))?"
                    + EXT + "$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern COMPACT_SCREENSHOT = Pattern.compile(
            "^(?:screenshot|screen[\\s_-]?shot|screen[\\s_-]?capture|screencap|截屏)"
                    + "[-_]\\d{8,17}(?:[-_]\\d{1,6})?"
                    + "(?:[-_][a-z0-9._-]+)?"
                    + EXT + "$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern NUMBERED_SCREENSHOT = Pattern.compile(
            "^(?:screenshot|screen[\\s_-]?shot)\\s*\\(\\d{1,6}\\)" + EXT + "$",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern IMAGE_EXT_TAIL = Pattern.compile(
            "\\.(?:png|jpe?g|webp|heic|heif|bmp)$", Pattern.CASE_INSENSITIVE);

    private static final Pattern SCREENSHOT_PREFIX = Pattern.compile(
            "^(?:screenshot|screen[\\s_-]?shot|screen[\\s_-]?capture|screencap|截屏|スクリーンショット|ảnh\\s+chụp\\s+màn\\s+hình)[\\s_\\-(]",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private ScreenshotCaptionFilter() {}

    /**
     * Returns {@code true} only when {@code caption} looks strictly like an auto-filled
     * screenshot filename (never matching user-typed sentences or non-screenshot captions).
     */
    public static boolean shouldDropCaption(String caption, String filePath) {
        if (caption == null) return false;
        String trimmed = caption.trim();
        if (trimmed.isEmpty() || trimmed.indexOf('\n') >= 0 || trimmed.indexOf('\r') >= 0) {
            return false;
        }

        // Exact basename/stem match against a screenshot file path.
        if (filePath != null && !filePath.isEmpty()) {
            String base = basename(filePath);
            String stem = stripImageExtension(base);
            if (!base.isEmpty()
                    && (trimmed.equalsIgnoreCase(base) || trimmed.equalsIgnoreCase(stem))
                    && isLikelyScreenshotFilename(base)) {
                return true;
            }
        }

        return isLikelyScreenshotFilename(trimmed);
    }

    static boolean isLikelyScreenshotFilename(String value) {
        if (value == null || value.isEmpty() || value.length() > 140) return false;
        String lower = value.toLowerCase(Locale.ROOT);
        if (TIMESTAMP_SCREENSHOT.matcher(lower).matches()) return true;
        if (COMPACT_SCREENSHOT.matcher(lower).matches()) return true;
        if (NUMBERED_SCREENSHOT.matcher(lower).matches()) return true;
        return SCREENSHOT_PREFIX.matcher(lower).find()
                && IMAGE_EXT_TAIL.matcher(lower).find()
                && lower.chars().anyMatch(Character::isDigit)
                && !containsProseGap(lower);
    }

    private static boolean containsProseGap(String s) {
        // Reject captions that have multiple spaces around non-date words (e.g. "Screenshot looks great.png")
        String[] parts = s.trim().split("\\s+");
        if (parts.length <= 1) return false;
        for (int i = 1; i < parts.length; i++) {
            String tok = parts[i];
            if ("at".equals(tok) || "from".equals(tok) || "am".equals(tok) || "pm".equals(tok)) continue;
            if ("chụp".equals(tok) || "màn".equals(tok) || "hình".equals(tok)) continue;
            boolean hasDigit = false;
            for (int j = 0; j < tok.length(); j++) {
                if (Character.isDigit(tok.charAt(j))) {
                    hasDigit = true;
                    break;
                }
            }
            if (!hasDigit) return true;
        }
        return false;
    }

    private static String basename(String path) {
        int slash = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    private static String stripImageExtension(String filename) {
        return IMAGE_EXT_TAIL.matcher(filename).replaceFirst("");
    }
}
