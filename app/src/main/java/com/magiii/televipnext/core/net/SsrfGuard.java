package com.magiii.televipnext.core.net;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Locale;

import okhttp3.Dns;

/**
 * Single Source of Truth for SSRF hostname, IP literal, and DNS-resolution guards shared by
 * remote AI tools ({@code AiMcpClient}) and link expansion ({@code ShortLinkResolver}).
 */
public final class SsrfGuard {

    /**
     * OkHttp {@link Dns} resolver that validates the hostname and every resolved {@link InetAddress}
     * at connect time, preventing DNS-rebinding TOCTOU SSRF windows.
     */
    public static final Dns SAFE_DNS = hostname -> {
        if (hostname == null || hostname.trim().isEmpty()) {
            throw new UnknownHostException("Empty hostname");
        }
        String normalized = normalizeHost(hostname);
        if (isLocalOrInternalHostname(normalized)) {
            throw new UnknownHostException("Local/internal hostnames are blocked for security");
        }
        List<InetAddress> addrs = Dns.SYSTEM.lookup(hostname);
        if (addrs == null || addrs.isEmpty()) {
            throw new UnknownHostException("Unable to resolve host: " + hostname);
        }
        for (InetAddress addr : addrs) {
            if (isBlockedInetAddress(addr)) {
                throw new UnknownHostException("Resolved IP is in a blocked private/internal range");
            }
        }
        return addrs;
    };

    private SsrfGuard() {}

    /**
     * Pure-Java syntax and host SSRF check for HTTPS-only remote tool endpoints (no DNS lookup).
     * Returns {@code null} when valid, or a localized human-readable rejection reason.
     */
    public static String validateHttpsEndpointUrlSyntax(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            return Translator.getOrDefault(Keys.AiWebSearchErrEmpty, "Web search endpoint URL is empty");
        }
        URI uri;
        try {
            uri = URI.create(rawUrl.trim());
        } catch (IllegalArgumentException e) {
            return Translator.getOrDefault(Keys.AiWebSearchErrInvalidUrl, "Invalid URL syntax");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            return Translator.getOrDefault(Keys.AiWebSearchErrHttpsRequired, "Web search endpoint must use HTTPS");
        }
        String host = uri.getHost();
        if (host == null || host.trim().isEmpty()) {
            return Translator.getOrDefault(Keys.AiWebSearchErrMissingHost, "Missing hostname");
        }
        String lower = normalizeHost(host);
        if (isLocalOrInternalHostname(lower)) {
            return Translator.getOrDefault(
                    Keys.AiWebSearchErrLocalHost, "Local/internal hostnames are blocked for security");
        }
        if (isIpLiteralBlocked(lower)) {
            return Translator.getOrDefault(
                    Keys.AiWebSearchErrPrivateIp, "Private/loopback IP addresses are blocked for security");
        }
        return null;
    }

    /**
     * Pure-Java check matching local/internal hostnames and private/loopback/link-local/CGNAT IP literals.
     */
    public static boolean isPrivateOrLoopbackHost(String host) {
        if (host == null || host.trim().isEmpty()) return false;
        String lower = normalizeHost(host);
        return isLocalOrInternalHostname(lower) || isIpLiteralBlocked(lower);
    }

    public static boolean isBlockedInetAddress(InetAddress addr) {
        if (addr == null) return true;
        if (addr.isAnyLocalAddress()
                || addr.isLoopbackAddress()
                || addr.isLinkLocalAddress()
                || addr.isSiteLocalAddress()
                || addr.isMulticastAddress()) {
            return true;
        }
        if (addr instanceof Inet4Address) {
            byte[] b = addr.getAddress();
            return isBlockedIpv4(b[0] & 0xFF, b[1] & 0xFF, b[2] & 0xFF, b[3] & 0xFF);
        }
        if (addr instanceof Inet6Address) {
            byte[] b = addr.getAddress();
            return ((b[0] & 0xFF) & 0xFE) == 0xFC;
        }
        return false;
    }

    private static String normalizeHost(String host) {
        String lower = host.trim().toLowerCase(Locale.ROOT);
        if (lower.startsWith("[") && lower.endsWith("]")) {
            return lower.substring(1, lower.length() - 1);
        }
        return lower;
    }

    private static boolean isLocalOrInternalHostname(String lowerHost) {
        return "localhost".equals(lowerHost)
                || lowerHost.endsWith(".localhost")
                || lowerHost.endsWith(".local")
                || lowerHost.endsWith(".internal");
    }

    private static boolean isIpLiteralBlocked(String lowerHost) {
        if (lowerHost.isEmpty()) return true;
        if (lowerHost.contains(":")) {
            try {
                return isBlockedInetAddress(InetAddress.getByName(lowerHost));
            } catch (Throwable ignored) {
                return true;
            }
        }
        String[] parts = lowerHost.split("\\.");
        if (parts.length != 4) return false;
        int[] octets = new int[4];
        for (int i = 0; i < 4; i++) {
            try {
                int v = Integer.parseInt(parts[i]);
                if (v < 0 || v > 255) return false;
                octets[i] = v;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return isBlockedIpv4(octets[0], octets[1], octets[2], octets[3]);
    }

    private static boolean isBlockedIpv4(int a, int b, int c, int d) {
        if (a == 0 || a == 10 || a == 127) return true;
        if (a == 169 && b == 254) return true;
        if (a == 172 && b >= 16 && b <= 31) return true;
        if (a == 192 && b == 168) return true;
        if (a == 100 && b >= 64 && b <= 127) return true;
        return a >= 224;
    }
}
