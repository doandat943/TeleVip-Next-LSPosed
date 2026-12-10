package com.magiii.televipnext.features.media;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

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
    private static final Map<String, LyricsResult> SESSION_CACHE = new ConcurrentHashMap<>();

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
            conn.setRequestProperty("User-Agent", "TeleVipNext/2.0 (lrclib on-demand lookup)");
            conn.setRequestProperty("Accept", "application/json");
            try {
                if (conn.getResponseCode() != 200) return null;
                String body = readUtf8Bounded(conn.getInputStream(), MAX_RESPONSE_BYTES);
                LyricsResult parsed = parseSearchResponse(body);
                if (parsed != null && parsed.hasLyrics()) {
                    if (SESSION_CACHE.size() > 64) SESSION_CACHE.clear();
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

    private static String optStr(JsonObject o, String key) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull()) return "";
        try {
            return o.get(key).getAsString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String readUtf8Bounded(InputStream is, int maxBytes) throws Exception {
        if (is == null) return "";
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int total = 0;
        int n;
        while ((n = is.read(buf)) > 0) {
            total += n;
            if (total > maxBytes) break;
            baos.write(buf, 0, n);
        }
        return new String(baos.toByteArray(), StandardCharsets.UTF_8);
    }
}
