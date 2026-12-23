package com.magiii.televipnext.features.media;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.magiii.televipnext.BuildConfig;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Privacy-respecting on-demand lyrics lookup client for {@code lrclib.net}.
 * Never runs in the background — only queries when the user explicitly taps "View Lyrics" on a song,
 * sends strictly the track title and artist name with no cookies/keys, and caches results in memory
 * for the current session.
 */
public final class LrclibLyricsClient {

    private static final String SEARCH_ENDPOINT = "https://lrclib.net/api/search?q=";
    private static final int TIMEOUT_MS = 8_000;
    private static final int MAX_RESPONSE_BYTES = 256 * 1024;
    private static final int MAX_CACHE_ENTRIES = 64;
    private static final Map<String, LyricsResult> SESSION_CACHE =
            java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<String, LyricsResult>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, LyricsResult> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            });
    private static final Pattern LRC_LINE_PATTERN =
            Pattern.compile("\\[(\\d{1,2}):(\\d{2})(?:\\.(\\d{1,3}))?\\]\\s*(.*)");

    public static final class LrcLine {
        public final long timeMs;
        public final String text;

        public LrcLine(long timeMs, String text) {
            this.timeMs = timeMs;
            this.text = text != null ? text : "";
        }
    }

    public static final class LyricsResult {
        public final String trackName;
        public final String artistName;
        public final String plainLyrics;
        public final String syncedLyrics;

        public LyricsResult(String trackName, String artistName, String plainLyrics, String syncedLyrics) {
            this.trackName = trackName != null ? trackName : "";
            this.artistName = artistName != null ? artistName : "";
            this.plainLyrics = plainLyrics != null ? plainLyrics : "";
            this.syncedLyrics = syncedLyrics != null ? syncedLyrics : "";
        }

        public String getBestDisplayText() {
            if (!plainLyrics.trim().isEmpty()) return plainLyrics.trim();
            return stripLrcTimestamps(syncedLyrics).trim();
        }

        public boolean hasLyrics() {
            return !getBestDisplayText().isEmpty();
        }
    }

    private LrclibLyricsClient() {}

    public static LyricsResult lookupBlocking(String title, String artist) {
        String q = buildQuery(title, artist);
        if (q.isEmpty()) return null;
        String cacheKey = q.toLowerCase(Locale.ROOT);
        LyricsResult cached = SESSION_CACHE.get(cacheKey);
        if (cached != null) return cached;

        try {
            String encoded = URLEncoder.encode(q, StandardCharsets.UTF_8.name());
            HttpURLConnection conn = (HttpURLConnection) new URL(SEARCH_ENDPOINT + encoded).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("User-Agent", "TeleVip-Next/" + BuildConfig.VERSION_NAME + " (lrclib on-demand lookup)");
            conn.setRequestProperty("Accept", "application/json");
            try {
                if (conn.getResponseCode() != 200) return null;
                final String body;
                try (InputStream is = conn.getInputStream()) {
                    body = readUtf8Bounded(is, MAX_RESPONSE_BYTES);
                }
                if (body == null) return null;
                LyricsResult parsed = parseSearchResponse(body);
                if (parsed != null && parsed.hasLyrics()) {
                    SESSION_CACHE.put(cacheKey, parsed);
                    return parsed;
                }
            } finally {
                conn.disconnect();
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static String buildQuery(String title, String artist) {
        String t = title != null ? title.trim() : "";
        String a = artist != null ? artist.trim() : "";
        if (t.isEmpty() && a.isEmpty()) return "";
        if (a.isEmpty()) return t;
        if (t.isEmpty()) return a;
        return a + " " + t;
    }

    public static LyricsResult parseSearchResponse(String json) {
        if (json == null || json.trim().isEmpty()) return null;
        try {
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonArray()) return null;
            JsonArray arr = root.getAsJsonArray();
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) continue;
                JsonObject o = el.getAsJsonObject();
                String plain = optStr(o, "plainLyrics");
                String synced = optStr(o, "syncedLyrics");
                if (!plain.trim().isEmpty() || !synced.trim().isEmpty()) {
                    return new LyricsResult(
                            optStr(o, "trackName"),
                            optStr(o, "artistName"),
                            plain,
                            synced);
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /**
     * Strips {@code [mm:ss.xx]} LRC timestamps when only synced lyrics are available.
     */
    public static String stripLrcTimestamps(String lrc) {
        if (lrc == null || lrc.isEmpty()) return "";
        return lrc.replaceAll("\\[\\d{1,2}:\\d{2}(?:\\.\\d{1,3})?\\]\\s*", "");
    }

    /**
     * Parses synced {@code [mm:ss.xx]} LRC lyrics into timestamped lines sorted in file order.
     */
    public static List<LrcLine> parseSyncedLines(String lrc) {
        List<LrcLine> out = new ArrayList<>();
        if (lrc == null || lrc.trim().isEmpty()) return out;
        for (String rawLine : lrc.split("\r?\n")) {
            Matcher m = LRC_LINE_PATTERN.matcher(rawLine.trim());
            if (!m.matches()) continue;
            try {
                long min = Long.parseLong(m.group(1));
                long sec = Long.parseLong(m.group(2));
                String frac = m.group(3);
                long ms = 0L;
                if (frac != null && !frac.isEmpty()) {
                    if (frac.length() == 1) ms = Long.parseLong(frac) * 100L;
                    else if (frac.length() == 2) ms = Long.parseLong(frac) * 10L;
                    else ms = Long.parseLong(frac.substring(0, 3));
                }
                long totalMs = (min * 60_000L) + (sec * 1_000L) + ms;
                String text = m.group(4) != null ? m.group(4).trim() : "";
                if (!text.isEmpty()) {
                    out.add(new LrcLine(totalMs, text));
                }
            } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    /**
     * Finds the active synced lyric line index for {@code positionMs}, or {@code -1} if none yet.
     */
    public static int findActiveLineIndex(List<LrcLine> lines, long positionMs) {
        if (lines == null || lines.isEmpty() || positionMs < 0L) return -1;
        int active = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).timeMs <= positionMs) {
                active = i;
            } else {
                break;
            }
        }
        return active;
    }

    static void putCacheForTest(String key, LyricsResult result) {
        SESSION_CACHE.put(key, result);
    }

    static LyricsResult getCacheForTest(String key) {
        return SESSION_CACHE.get(key);
    }

    static int getCacheSizeForTest() {
        return SESSION_CACHE.size();
    }

    static void clearCacheForTest() {
        SESSION_CACHE.clear();
    }

    private static String optStr(JsonObject o, String key) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull()) return "";
        try {
            return o.get(key).getAsString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    static String readUtf8Bounded(InputStream is, int maxBytes) throws Exception {
        if (is == null) return "";
        if (maxBytes < 0) return null;
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int total = 0;
        int n;
        while ((n = is.read(buf)) != -1) {
            if (n == 0) continue;
            total += n;
            if (total > maxBytes) {
                return null;
            }
            baos.write(buf, 0, n);
        }
        return new String(baos.toByteArray(), StandardCharsets.UTF_8);
    }
}
