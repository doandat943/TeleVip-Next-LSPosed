package com.magiii.televipnext.features.privacy.links;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java safe short-link expander (HEAD with bounded GET fallback + {@code t.co} meta-refresh),
 * redirect-scheme guard, private/loopback IP &amp; Punycode detector, and automatic tracker cleanup.
 */
public final class ShortLinkResolver {

    public static final int MAX_HOPS = 5;
    private static final int CONNECT_TIMEOUT_MS = 4000;
    private static final int READ_TIMEOUT_MS = 4000;
    private static final int MAX_HTML_BYTES = 8192;

    private static final String CLEAN_UA =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";

    private static final Pattern META_REFRESH_URL = Pattern.compile(
            "<meta[^>]+http-equiv\\s*=\\s*[\"']?refresh[\"']?[^>]+content\\s*=\\s*[\"'][^\"']*url\\s*=\\s*([^\"'\\s>]+)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern JS_LOCATION_REPLACE = Pattern.compile(
            "location\\.replace\\s*\\(\\s*[\"'](https?://[^\"']+)[\"']\\s*\\)",
            Pattern.CASE_INSENSITIVE);

    private static final Set<String> SHORTENER_HOSTS = new HashSet<>(Arrays.asList(
            "bit.ly", "bitly.com", "j.mp",
            "tinyurl.com", "t.co", "goo.gl", "ow.ly",
            "is.gd", "v.gd", "rebrand.ly", "cutt.ly", "rb.gy",
            "shorturl.at", "short.gy", "tiny.cc", "buff.ly",
            "lnkd.in", "dlvr.it", "ift.tt", "trib.al",
            "vt.tiktok.com", "vm.tiktok.com",
            "a.co", "amzn.to", "amzn.eu", "amzn.asia",
            "shope.ee", "s.shopee.vn", "shp.ee", "s.lazada.vn",
            "s.click.aliexpress.com", "b23.tv", "vk.cc", "clck.ru"
    ));

    public static final class ResolveResult {
        public final String originalUrl;
        public final String finalUrl;
        public final String cleanedFinalUrl;
        public final List<String> chain;
        public final int strippedParamCount;
        public final boolean success;
        public final boolean blockedNonHttpScheme;
        public final boolean hasPunycodeHost;
        public final boolean hasPrivateOrLoopbackHost;
        public final String errorReason;

        public ResolveResult(
                String originalUrl,
                String finalUrl,
                String cleanedFinalUrl,
                List<String> chain,
                int strippedParamCount,
                boolean success,
                boolean blockedNonHttpScheme,
                boolean hasPunycodeHost,
                boolean hasPrivateOrLoopbackHost,
                String errorReason) {
            this.originalUrl = originalUrl;
            this.finalUrl = finalUrl;
            this.cleanedFinalUrl = cleanedFinalUrl;
            this.chain = chain != null ? Collections.unmodifiableList(chain) : Collections.emptyList();
            this.strippedParamCount = strippedParamCount;
            this.success = success;
            this.blockedNonHttpScheme = blockedNonHttpScheme;
            this.hasPunycodeHost = hasPunycodeHost;
            this.hasPrivateOrLoopbackHost = hasPrivateOrLoopbackHost;
            this.errorReason = errorReason;
        }

        public boolean hasSecurityWarning() {
            return blockedNonHttpScheme || hasPunycodeHost || hasPrivateOrLoopbackHost;
        }
    }

    private ShortLinkResolver() {}

    /**
     * Returns {@code true} if {@code url} is an {@code http(s)} URL belonging to a known link
     * shortener domain with a non-empty path (e.g. {@code https://bit.ly/abc}, NOT {@code https://bit.ly/}).
     */
    public static boolean isShortLink(String url) {
        if (url == null || url.length() < 10) return false;
        String lower = url.toLowerCase(Locale.ROOT);
        int schemeEnd;
        if (lower.startsWith("https://")) {
            schemeEnd = 8;
        } else if (lower.startsWith("http://")) {
            schemeEnd = 7;
        } else {
            return false;
        }
        String host = UrlCleaner.extractHost(url, schemeEnd);
        if (host == null || !SHORTENER_HOSTS.contains(host)) {
            return false;
        }
        int slash = url.indexOf('/', schemeEnd);
        if (slash < 0 || slash + 1 >= url.length()) return false;
        int end = url.length();
        int q = url.indexOf('?', slash);
        if (q >= 0 && q < end) end = q;
        int h = url.indexOf('#', slash);
        if (h >= 0 && h < end) end = h;
        return (end - (slash + 1)) > 0;
    }

    public static ResolveResult resolve(String startUrl, boolean cleanTrackers, AtomicBoolean cancelled) {
        return resolve(startUrl, cleanTrackers, true, cancelled);
    }

    public static ResolveResult resolve(
            String startUrl,
            boolean cleanTrackers,
            boolean unwrapRedirects,
            AtomicBoolean cancelled) {
        List<String> chain = new ArrayList<>();
        chain.add(startUrl);
        String current = startUrl;
        boolean blockedScheme = false;

        try {
            for (int hop = 0; hop < MAX_HOPS; hop++) {
                if (cancelled != null && cancelled.get()) {
                    return buildResult(startUrl, current, chain, cleanTrackers, unwrapRedirects, false, false, false, "cancelled");
                }

                String next = probeSingleHop(current, cancelled);
                if (next == null || next.isEmpty() || next.equals(current)) {
                    break;
                }

                // Resolve relative Location header against current URL
                String resolvedNext = resolveRelativeUrl(current, next);
                if (resolvedNext == null || !isHttpOrHttps(resolvedNext)) {
                    blockedScheme = true;
                    chain.add(next);
                    return buildResult(startUrl, current, chain, cleanTrackers, unwrapRedirects, false, true, false, "blocked_scheme");
                }

                // Loop guard
                if (chain.contains(resolvedNext)) {
                    break;
                }
                chain.add(resolvedNext);
                current = resolvedNext;
            }
            return buildResult(startUrl, current, chain, cleanTrackers, unwrapRedirects, true, blockedScheme, false, null);
        } catch (BlockedPrivateHostException blocked) {
            return buildResult(startUrl, current, chain, cleanTrackers, unwrapRedirects, false, blockedScheme, true, "blocked_private_host");
        } catch (Throwable t) {
            return buildResult(startUrl, current, chain, cleanTrackers, unwrapRedirects, false, blockedScheme, false,
                    t.getClass().getSimpleName());
        }
    }

    private static final class BlockedPrivateHostException extends SecurityException {
        BlockedPrivateHostException(String msg) { super(msg); }
    }

    private static ResolveResult buildResult(
            String originalUrl,
            String finalUrl,
            List<String> chain,
            boolean cleanTrackers,
            boolean unwrapRedirects,
            boolean success,
            boolean blockedScheme,
            boolean blockedPrivateHost,
            String errorReason) {
        String cleaned = finalUrl;
        int stripped = 0;
        if (cleanTrackers) {
            UrlCleaner.CleanResult cr = UrlCleaner.cleanUrlDetailed(finalUrl, unwrapRedirects);
            cleaned = cr.url;
            stripped = cr.removedCount;
        }
        String host = extractHostSafe(cleaned);
        boolean puny = isPunycodeHost(host);
        boolean priv = blockedPrivateHost || isPrivateOrLoopbackHost(host);
        return new ResolveResult(
                originalUrl, finalUrl, cleaned, chain, stripped,
                success, blockedScheme, puny, priv, errorReason);
    }

    private static void validateHostBeforeConnect(String urlStr) throws Exception {
        if (!isHttpOrHttps(urlStr)) {
            throw new SecurityException("Blocked non-HTTP scheme");
        }
        String host = extractHostSafe(urlStr);
        if (host.isEmpty() || isPrivateOrLoopbackHost(host)) {
            throw new BlockedPrivateHostException("Blocked private/loopback host: " + host);
        }
        java.net.InetAddress[] addrs = java.net.InetAddress.getAllByName(host);
        if (addrs == null || addrs.length == 0) {
            throw new java.net.UnknownHostException(host);
        }
        for (java.net.InetAddress addr : addrs) {
            if (com.magiii.televipnext.features.ai.tools.AiWebSearchClient.isBlockedInetAddress(addr)) {
                throw new BlockedPrivateHostException("Blocked resolved IP for host: " + host);
            }
        }
    }

    private static String probeSingleHop(String urlStr, AtomicBoolean cancelled) throws Exception {
        validateHostBeforeConnect(urlStr);
        // 1. Try HEAD first
        HttpURLConnection conn = openConn(urlStr, "HEAD", false);
        int code;
        String location;
        try {
            code = conn.getResponseCode();
            location = conn.getHeaderField("Location");
        } finally {
            conn.disconnect();
        }

        if (code >= 300 && code < 400 && location != null && !location.trim().isEmpty()) {
            return location.trim();
        }

        // 2. Fallback to bounded GET when HEAD rejected (400/403/405/501) OR on hosts like t.co that use HTML meta-refresh
        boolean needGetFallback = (code == 400 || code == 403 || code == 405 || code == 501)
                || (code >= 200 && code < 300 && isMetaRefreshHost(urlStr));
        if (!needGetFallback || (cancelled != null && cancelled.get())) {
            return null;
        }

        HttpURLConnection getConn = openConn(urlStr, "GET", true);
        try {
            int getCode = getConn.getResponseCode();
            String getLoc = getConn.getHeaderField("Location");
            if (getCode >= 300 && getCode < 400 && getLoc != null && !getLoc.trim().isEmpty()) {
                return getLoc.trim();
            }
            if (getCode >= 200 && getCode < 300) {
                String body = readBoundedBody(getConn.getInputStream());
                return extractHtmlRedirectUrl(body);
            }
            return null;
        } finally {
            getConn.disconnect();
        }
    }

    private static HttpURLConnection openConn(String urlStr, String method, boolean withRange) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod(method);
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);
        conn.setUseCaches(false);
        conn.setRequestProperty("User-Agent", CLEAN_UA);
        conn.setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*;q=0.8");
        if (withRange) {
            conn.setRequestProperty("Range", "bytes=0-" + (MAX_HTML_BYTES - 1));
        }
        return conn;
    }

    private static String readBoundedBody(InputStream is) {
        if (is == null) return "";
        try (InputStream in = is) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int total = 0;
            int n;
            while (total < MAX_HTML_BYTES && (n = in.read(buf, 0, Math.min(buf.length, MAX_HTML_BYTES - total))) > 0) {
                out.write(buf, 0, n);
                total += n;
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
            return "";
        }
    }

    static String extractHtmlRedirectUrl(String html) {
        if (html == null || html.isEmpty()) return null;
        Matcher m1 = META_REFRESH_URL.matcher(html);
        if (m1.find()) {
            return m1.group(1).trim();
        }
        Matcher m2 = JS_LOCATION_REPLACE.matcher(html);
        if (m2.find()) {
            return m2.group(1).trim();
        }
        return null;
    }

    private static boolean isMetaRefreshHost(String urlStr) {
        String host = extractHostSafe(urlStr);
        return "t.co".equals(host) || "vt.tiktok.com".equals(host) || "vm.tiktok.com".equals(host);
    }

    static String resolveRelativeUrl(String baseUrl, String location) {
        if (location == null) return null;
        String trimmed = location.trim();
        if (trimmed.isEmpty()) return null;
        // Reject explicit non-http schemes before URI.resolve
        int colon = trimmed.indexOf(':');
        int slash = trimmed.indexOf('/');
        if (colon > 0 && (slash < 0 || colon < slash)) {
            String scheme = trimmed.substring(0, colon).toLowerCase(Locale.ROOT);
            if (!"http".equals(scheme) && !"https".equals(scheme)) {
                return trimmed;
            }
        }
        try {
            return URI.create(baseUrl).resolve(trimmed).toString();
        } catch (Throwable ignored) {
            return trimmed;
        }
    }

    static boolean isHttpOrHttps(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    static String extractHostSafe(String url) {
        if (url == null) return "";
        String lower = url.toLowerCase(Locale.ROOT);
        int schemeEnd = lower.startsWith("https://") ? 8 : (lower.startsWith("http://") ? 7 : -1);
        if (schemeEnd < 0) return "";
        return UrlCleaner.extractHost(url, schemeEnd);
    }

    public static boolean isPunycodeHost(String host) {
        if (host == null || host.isEmpty()) return false;
        String lower = host.toLowerCase(Locale.ROOT);
        if (lower.startsWith("xn--")) return true;
        return lower.contains(".xn--");
    }

    public static boolean isPrivateOrLoopbackHost(String host) {
        if (host == null || host.isEmpty()) return false;
        String h = host.toLowerCase(Locale.ROOT);
        if (h.startsWith("[") && h.endsWith("]")) {
            h = h.substring(1, h.length() - 1);
        }
        if ("localhost".equals(h) || h.endsWith(".localhost") || h.endsWith(".local")
                || h.endsWith(".internal") || "metadata.google.internal".equals(h)
                || "::1".equals(h) || "0:0:0:0:0:0:0:1".equals(h)
                || (h.contains(":") && (h.startsWith("fe80:") || h.startsWith("fc") || h.startsWith("fd")))) {
            return true;
        }
        String[] octets = h.split("\\.");
        if (octets.length == 4) {
            try {
                int a = Integer.parseInt(octets[0]);
                int b = Integer.parseInt(octets[1]);
                int c = Integer.parseInt(octets[2]);
                int d = Integer.parseInt(octets[3]);
                if (a < 0 || a > 255 || b < 0 || b > 255 || c < 0 || c > 255 || d < 0 || d > 255) {
                    return false;
                }
                if (a == 10 || a == 127 || a == 0) return true;
                if (a == 192 && b == 168) return true;
                if (a == 169 && b == 254) return true;
                if (a == 172 && b >= 16 && b <= 31) return true;
                if (a == 100 && b >= 64 && b <= 127) return true;
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
        return false;
    }
}
