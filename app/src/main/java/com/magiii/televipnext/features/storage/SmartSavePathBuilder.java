package com.magiii.televipnext.features.storage;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure-Java path sanitizer and Android MediaStore {@code relative_path} builder for
 * Custom Storage Path &amp; Smart Save Folders.
 */
public final class SmartSavePathBuilder {

    public static final int MAX_SEGMENT_LENGTH = 48;
    public static final int MAX_FILENAME_LENGTH = 120;

    private static final Set<String> KNOWN_VIDEO_EXTENSIONS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "mp4", "m4v", "mov", "mkv", "webm", "avi", "3gp", "3gpp",
            "flv", "wmv", "ts", "m2ts", "mpg", "mpeg", "ogv"
    )));

    private static final Set<String> KNOWN_MEDIA_STRIP_EXTENSIONS = Collections.unmodifiableSet(buildStripExtensions());

    private static final Map<String, String> VIDEO_MIME_TO_EXT = buildVideoMimeToExt();

    private static final Pattern NUMERIC_OR_ID_STEM = Pattern.compile("^-?\\d+(?:_-?\\d+)*$");
    private static final Pattern TELEGRAM_AUTO_VIDEO_NAME = Pattern.compile(
            "^(?:VID_\\d{8}_\\d{6}(?:_\\d+)?|video_\\d{4}-\\d{2}-\\d{2}_\\d{2}-\\d{2}-\\d{2})(?:\\.[^.]+)?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DC_DOC_ID_STEM = Pattern.compile("^\\d+_\\d+$");

    private static Set<String> buildStripExtensions() {
        Set<String> s = new HashSet<>(KNOWN_VIDEO_EXTENSIONS);
        s.add("gif");
        return s;
    }

    private static Map<String, String> buildVideoMimeToExt() {
        Map<String, String> m = new HashMap<>();
        m.put("video/mp4", "mp4");
        m.put("video/webm", "webm");
        m.put("video/x-matroska", "mkv");
        m.put("video/quicktime", "mov");
        m.put("video/3gpp", "3gp");
        m.put("video/x-m4v", "m4v");
        m.put("video/x-msvideo", "avi");
        m.put("video/mpeg", "mpg");
        m.put("video/mp2t", "ts");
        m.put("video/ogg", "ogv");
        return Collections.unmodifiableMap(m);
    }

    private static final String[] FORBIDDEN_CUSTOM_PREFIXES = {
            "/data/", "/system/", "/proc/", "/dev/", "/sys/", "/vendor/", "/apex/", "/product/"
    };

    private SmartSavePathBuilder() {}

    /**
     * Sanitizes a single folder segment (base folder or Telegram chat/channel title) so it is
     * 100% safe for FAT/exFAT/FUSE/MediaProvider paths without losing Unicode characters.
     */
    public static String sanitizeFolderSegment(String raw, String fallback) {
        if (raw == null) return fallback;
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c < 0x20 || c == 0x7F) continue;
            if (c == '/' || c == '\\' || c == ':' || c == '*' || c == '?'
                    || c == '"' || c == '<' || c == '>' || c == '|') {
                sb.append(' ');
            } else {
                sb.append(c);
            }
        }
        String collapsed = sb.toString().replaceAll("\\s+", " ").trim();
        // Strip leading/trailing dots and spaces that break MediaProvider / FAT
        while (collapsed.startsWith(".") || collapsed.startsWith(" ")) {
            collapsed = collapsed.substring(1);
        }
        while (collapsed.endsWith(".") || collapsed.endsWith(" ")) {
            collapsed = collapsed.substring(0, collapsed.length() - 1);
        }
        collapsed = collapsed.replace("..", "_").trim();
        if (collapsed.isEmpty() || ".".equals(collapsed) || "..".equals(collapsed)) {
            return fallback;
        }
        if (collapsed.length() > MAX_SEGMENT_LENGTH) {
            collapsed = collapsed.substring(0, MAX_SEGMENT_LENGTH).trim();
            // Avoid trailing high surrogate
            if (!collapsed.isEmpty() && Character.isHighSurrogate(collapsed.charAt(collapsed.length() - 1))) {
                collapsed = collapsed.substring(0, collapsed.length() - 1);
            }
        }
        return collapsed.isEmpty() ? fallback : collapsed;
    }

    /**
     * Validates and normalizes a user-supplied absolute custom media storage path (Mode A).
     * Rejects system/app-private directories and path traversal segments.
     */
    public static String normalizeCustomPath(String rawPath) {
        if (rawPath == null) return "";
        String trimmed = rawPath.trim();
        if (trimmed.isEmpty()) return "";
        if (!trimmed.startsWith("/")) return "";
        // Collapse repeated slashes and strip trailing slash
        String norm = trimmed.replaceAll("/+", "/");
        if (norm.length() > 1 && norm.endsWith("/")) {
            norm = norm.substring(0, norm.length() - 1);
        }
        if (norm.equals("/") || norm.contains("/../") || norm.endsWith("/..") || norm.contains("\0")) {
            return "";
        }
        String lower = norm.toLowerCase(Locale.ROOT) + "/";
        for (String forbidden : FORBIDDEN_CUSTOM_PREFIXES) {
            if (lower.startsWith(forbidden)) {
                return "";
            }
        }
        return norm;
    }

    private static final String[][] MEDIA_DIR_SUFFIXES = {
            {"stories", "Stories"},
            {"files", "Files"},
            {"documents", "Documents"},
            {"images", "Images"},
            {"video", "Video"},
            {"audio", "Audio"},
            {"downloads", "Downloads"},
    };

    /**
     * Maps a Telegram {@code FileLoader} directory type key to its clean subfolder name under the
     * custom media root. Returns {@code null} for cache/internal keys that must not be redirected.
     */
    public static String mediaSubdirForKey(int key) {
        switch (key) {
            case 0:
            case 100:
                return "Images";
            case 1:
                return "Audio";
            case 2:
            case 101:
                return "Video";
            case 3:
                return "Documents";
            case 4:
                return null; // MEDIA_DIR_CACHE: keep untouched for stability!
            case 5:
                return "Files";
            case 6:
                return "Stories";
            case 7:
                return "Downloads";
            default:
                return null;
        }
    }

    /**
     * Resolves the subfolder name under the custom media root using Telegram's original directory
     * name first when unambiguous, falling back to {@link #mediaSubdirForKey(int)}.
     */
    public static String resolveMediaSubdir(int key, String originalDirName) {
        if (key == 4) {
            return null; // MEDIA_DIR_CACHE: keep untouched for stability!
        }
        if (originalDirName != null) {
            String lower = originalDirName.trim().toLowerCase(Locale.ROOT);
            if ("cache".equals(lower)) {
                return null;
            }
            for (String[] entry : MEDIA_DIR_SUFFIXES) {
                String suffix = entry[0];
                if (lower.equals(suffix)) {
                    return entry[1];
                }
                if (lower.endsWith(suffix) && lower.length() > suffix.length()) {
                    char sep = lower.charAt(lower.length() - suffix.length() - 1);
                    if (sep == ' ' || sep == '_' || sep == '-') {
                        return entry[1];
                    }
                }
            }
        }
        return mediaSubdirForKey(key);
    }

    /**
     * Computes a MediaProvider-compliant {@code relative_path} for an outgoing MediaStore insert.
     * Enforces Android 10–15 primary-directory rules ({@code Pictures/}, {@code Movies/},
     * {@code Music/}, {@code Download/}).
     */
    public static String buildRelativePath(
            String primaryDir, StoragePathConfig.State cfg, String chatName) {
        String safePrimary = sanitizePrimaryDir(primaryDir);
        if (cfg == null || !cfg.enabled || !cfg.smartSaveEnabled) {
            return safePrimary;
        }
        String base = sanitizeFolderSegment(cfg.saveBaseFolder, StoragePathConfig.DEFAULT_BASE_FOLDER);
        StringBuilder sb = new StringBuilder();
        sb.append(safePrimary).append('/').append(base);
        if (cfg.organizeByChat && chatName != null && !chatName.trim().isEmpty()) {
            String safeChat = sanitizeFolderSegment(chatName, "");
            if (!safeChat.isEmpty()) {
                sb.append('/').append(safeChat);
            }
        }
        return sb.toString();
    }

    /**
     * Infers the allowed MediaProvider primary directory from the MediaStore content URI or
     * existing {@code relative_path}.
     */
    public static String resolvePrimaryDir(String uriString, String existingRelPath, boolean saveAllToDownloads) {
        if (saveAllToDownloads) {
            return "Download";
        }
        if (uriString != null) {
            String lower = uriString.toLowerCase(Locale.ROOT);
            if (lower.contains("/images/")) return "Pictures";
            if (lower.contains("/video/")) return "Movies";
            if (lower.contains("/audio/")) return "Music";
            if (lower.contains("/downloads")) return "Download";
        }
        if (existingRelPath != null && !existingRelPath.trim().isEmpty()) {
            String p = existingRelPath.trim();
            int slash = p.indexOf('/');
            String head = slash >= 0 ? p.substring(0, slash) : p;
            return sanitizePrimaryDir(head);
        }
        return "Download";
    }

    public static String buildVaultExportRelativePath(StoragePathConfig.State cfg) {
        if (cfg == null || !cfg.enabled || !cfg.smartSaveEnabled) {
            return "Download";
        }
        String base = sanitizeFolderSegment(cfg.saveBaseFolder, StoragePathConfig.DEFAULT_BASE_FOLDER);
        return "Download/" + base + "/Vault";
    }

    private static String sanitizePrimaryDir(String head) {
        if (head == null) return "Download";
        String lower = head.trim().toLowerCase(Locale.ROOT);
        if ("pictures".equals(lower) || "dcim".equals(lower)) return "Pictures";
        if ("movies".equals(lower)) return "Movies";
        if ("music".equals(lower)) return "Music";
        if ("downloads".equals(lower) || "download".equals(lower)) return "Download";
        return "Download";
    }

    public static boolean isVideoMimeOrExtension(String mimeType, String pathOrName) {
        if (mimeType != null && mimeType.trim().toLowerCase(Locale.ROOT).startsWith("video/")) {
            return true;
        }
        String ext = extractExtensionLower(extractBasename(pathOrName));
        return ext != null && KNOWN_VIDEO_EXTENSIONS.contains(ext);
    }

    public static boolean isNumericOrTelegramIdFileName(String fileName) {
        String base = extractBasename(fileName);
        if (base.isEmpty()) return true;
        String stem = stripAnyExtension(base);
        return stem.isEmpty() || NUMERIC_OR_ID_STEM.matcher(stem).matches();
    }

    public static boolean shouldOverrideVideoSaveName(String existingName, String sourcePathOrName) {
        if (existingName == null || existingName.trim().isEmpty()) {
            return true;
        }
        String existingBase = extractBasename(existingName);
        if (existingBase.isEmpty() || isNumericOrTelegramIdFileName(existingBase)) {
            return true;
        }
        if (TELEGRAM_AUTO_VIDEO_NAME.matcher(existingBase).matches()) {
            return true;
        }
        if (sourcePathOrName != null && !sourcePathOrName.trim().isEmpty()) {
            String srcBase = extractBasename(sourcePathOrName);
            return !srcBase.isEmpty() && existingBase.equalsIgnoreCase(srcBase);
        }
        return false;
    }

    public static String extractDocumentIdCacheKey(String pathOrName) {
        String base = extractBasename(pathOrName);
        if (base.isEmpty()) return null;
        String stem = stripAnyExtension(base);
        return DC_DOC_ID_STEM.matcher(stem).matches() ? stem : null;
    }

    public static String resolveOriginalVideoFileName(
            String rawOriginalName, String sourceFileNameOrDisplayName, String mimeType) {
        if (rawOriginalName == null) return null;
        String base = extractBasename(rawOriginalName);
        if (base.isEmpty()) return null;

        String clean = sanitizeFileNameRaw(base);
        if (clean.isEmpty() || ".".equals(clean) || "..".equals(clean) || isNumericOrTelegramIdFileName(clean)) {
            return null;
        }

        String containerExt = inferContainerVideoExt(sourceFileNameOrDisplayName, mimeType);
        int lastDot = clean.lastIndexOf('.');
        String stem;
        String finalExt;
        if (lastDot > 0 && lastDot + 1 < clean.length()) {
            String candidateExt = clean.substring(lastDot + 1);
            String candidateLower = candidateExt.toLowerCase(Locale.ROOT);
            if (KNOWN_MEDIA_STRIP_EXTENSIONS.contains(candidateLower)) {
                stem = trimDotsAndSpaces(clean.substring(0, lastDot));
                if (containerExt != null && !candidateLower.equals(containerExt)) {
                    finalExt = containerExt;
                } else {
                    finalExt = candidateExt;
                }
            } else {
                stem = clean;
                finalExt = containerExt != null ? containerExt : "mp4";
            }
        } else {
            stem = clean;
            finalExt = containerExt != null ? containerExt : "mp4";
        }

        if (stem.isEmpty() || isNumericOrTelegramIdFileName(stem)) {
            return null;
        }

        int maxStemLen = MAX_FILENAME_LENGTH - 1 - finalExt.length();
        if (maxStemLen <= 0) {
            return null;
        }
        if (stem.length() > maxStemLen) {
            stem = stem.substring(0, maxStemLen);
            if (!stem.isEmpty() && Character.isHighSurrogate(stem.charAt(stem.length() - 1))) {
                stem = stem.substring(0, stem.length() - 1);
            }
            stem = trimDotsAndSpaces(stem);
        }
        if (stem.isEmpty()) {
            return null;
        }
        return stem + "." + finalExt;
    }

    private static String inferContainerVideoExt(String sourceFileNameOrDisplayName, String mimeType) {
        String srcExt = extractExtensionLower(extractBasename(sourceFileNameOrDisplayName));
        if (srcExt != null && KNOWN_VIDEO_EXTENSIONS.contains(srcExt)) {
            return srcExt;
        }
        if (mimeType != null) {
            String norm = mimeType.trim().toLowerCase(Locale.ROOT);
            int semi = norm.indexOf(';');
            if (semi >= 0) norm = norm.substring(0, semi).trim();
            return VIDEO_MIME_TO_EXT.get(norm);
        }
        return null;
    }

    private static String sanitizeFileNameRaw(String raw) {
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c < 0x20 || c == 0x7F) continue;
            if (c == '/' || c == '\\' || c == ':' || c == '*' || c == '?'
                    || c == '"' || c == '<' || c == '>' || c == '|') {
                sb.append(' ');
            } else {
                sb.append(c);
            }
        }
        String collapsed = sb.toString().replaceAll("\\s+", " ");
        collapsed = trimDotsAndSpaces(collapsed);
        collapsed = collapsed.replace("..", "_");
        return trimDotsAndSpaces(collapsed);
    }

    private static String trimDotsAndSpaces(String s) {
        int start = 0;
        int end = s.length();
        while (start < end && (s.charAt(start) == '.' || s.charAt(start) == ' ')) {
            start++;
        }
        while (end > start && (s.charAt(end - 1) == '.' || s.charAt(end - 1) == ' ')) {
            end--;
        }
        return s.substring(start, end);
    }

    private static String extractBasename(String pathOrName) {
        if (pathOrName == null) return "";
        String s = pathOrName.trim();
        int slash = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
        if (slash >= 0) {
            if (slash + 1 >= s.length()) return "";
            s = s.substring(slash + 1).trim();
        }
        return s;
    }

    private static String extractExtensionLower(String baseName) {
        if (baseName == null || baseName.isEmpty()) return null;
        int dot = baseName.lastIndexOf('.');
        if (dot <= 0 || dot + 1 >= baseName.length()) return null;
        return baseName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String stripAnyExtension(String baseName) {
        int dot = baseName.lastIndexOf('.');
        return dot > 0 ? baseName.substring(0, dot) : baseName;
    }
}
