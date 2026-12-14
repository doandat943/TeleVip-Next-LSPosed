package com.magiii.televipnext.features.storage;

import java.util.Locale;

/**
 * Pure-Java path sanitizer and Android MediaStore {@code relative_path} builder for
 * Custom Storage Path &amp; Smart Save Folders.
 */
public final class SmartSavePathBuilder {

    public static final int MAX_SEGMENT_LENGTH = 48;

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
}
