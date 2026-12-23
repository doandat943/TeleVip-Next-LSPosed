package com.magiii.televipnext.features.privacy.links;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java URL tracking parameter stripper with strict scheme guards, domain-scoped rules,
 * percent-encoding preservation, and UTF-16 message entity offset remapping.
 */
public final class UrlCleaner {

    private static final Pattern HTTP_URL_PATTERN =
            Pattern.compile("https?://[^\\s<>\"'\\u200B]+", Pattern.CASE_INSENSITIVE);

    private static final Set<String> TELEGRAPH_PROTECTED_HOSTS = new HashSet<>(Arrays.asList(
            "t.me", "telegram.me", "telegram.dog", "tx.me", "telegra.ph", "graph.org"
    ));

    private static final String[] GLOBAL_PREFIXES = {
            "utm_", "mtm_", "pk_", "hsa_", "oly_", "vero_", "mc_", "ga_",
            "_ga", "_gl", "fb_action_", "__cft__", "__tn__"
    };

    private static final Set<String> GLOBAL_EXACT = new HashSet<>(Arrays.asList(
            "fbclid", "gclid", "gbraid", "wbraid", "dclid", "yclid", "ysclid",
            "msclkid", "ttclid", "twclid", "li_fat_id", "igshid", "igsh",
            "mkt_tok", "mc_cid", "mc_eid", "spm", "scm", "sc_cid",
            "_hsenc", "_hsmi", "hsctatracking", "rb_clickid", "s_cid",
            "icid", "ncid", "sr_share", "wickedid", "epik",
            "guccounter", "guce_referrer", "guce_referrer_sig",
            "irclickid", "irgwc", "zanpid", "awc", "cjevent",
            "wt_mc", "wt_zmc", "at_medium", "at_campaign",
            "at_custom1", "at_custom2", "at_custom3", "at_custom4",
            "ns_mchannel", "ns_source", "ns_campaign", "ns_linkname", "ns_fee",
            "ref_src", "ref_url", "s_kwcid"
    ));

    private static final Set<String> YOUTUBE_PARAMS = new HashSet<>(Arrays.asList(
            "si", "pp", "feature", "kw", "embeds_referring_euri", "source_ve_path"
    ));

    private static final Set<String> X_TWITTER_PARAMS = new HashSet<>(Arrays.asList(
            "s", "t", "cxt", "cn", "src"
    ));

    private static final Set<String> TIKTOK_PARAMS = new HashSet<>(Arrays.asList(
            "_t", "_r", "is_from_webapp", "sender_device", "sender_web_id",
            "is_copy_url", "checksum", "sec_uid", "sec_user_id",
            "share_app_id", "share_author_id", "share_link_id", "u_code",
            "ug_btm", "user_id", "tt_from", "enter_from", "enter_method",
            "refer", "social_sharing"
    ));

    private static final Set<String> SPOTIFY_PARAMS = new HashSet<>(Arrays.asList(
            "si", "context", "sp_cid", "nd", "dlsi", "pi"
    ));

    private static final Set<String> FACEBOOK_PARAMS = new HashSet<>(Arrays.asList(
            "mibextid", "rdid", "share_url", "ref", "refid", "fref",
            "hc_ref", "hc_location", "notif_id", "notif_t", "acontext",
            "sfnsn", "eav", "paipv"
    ));

    private static final Set<String> AMAZON_PARAMS = new HashSet<>(Arrays.asList(
            "tag", "ref", "ref_", "qid", "sr", "keywords", "dib", "dib_tag",
            "sprefix", "crid", "dchild", "pf_rd_r", "pf_rd_p", "pf_rd_m",
            "pf_rd_s", "pf_rd_t", "pf_rd_i", "pf_rd_c",
            "pd_rd_r", "pd_rd_w", "pd_rd_wg",
            "linkcode", "camp", "creative", "creativeasin", "ascsubtag"
    ));

    private static final Set<String> SHOPEE_PARAMS = new HashSet<>(Arrays.asList(
            "sp_atk", "xptdk", "smtt", "uls_trackid", "af_siteid",
            "af_click_lookback", "af_viewthrough_lookback", "is_from_login",
            "mmp_pid", "gads_t_sig"
    ));

    private static final Set<String> LAZADA_PARAMS = new HashSet<>(Arrays.asList(
            "clicktrackinfo", "pvid", "exlaz", "dsource",
            "laz_share_info", "laz_token", "sub_aff_id", "trafficfrom"
    ));

    private static final Set<String> GOOGLE_PARAMS = new HashSet<>(Arrays.asList(
            "ved", "ei", "oq", "gs_lcp", "gs_lcrp", "sclient", "sourceid",
            "aqs", "rlz", "sca_esv", "bih", "biw", "dpr", "sxsrf", "uact", "iflsig"
    ));

    private static final Set<String> REDDIT_PARAMS = new HashSet<>(Arrays.asList(
            "share_id", "rdt", "ref_source", "ref", "correlation_id", "ref_campaign"
    ));

    private static final Set<String> LINKEDIN_PARAMS = new HashSet<>(Arrays.asList(
            "trk", "trkinfo", "originalsubdomain", "lipi", "licu", "rcm",
            "trackingid", "refid", "midtoken", "midsig", "otptoken"
    ));

    private static final Set<String> ALIEXPRESS_PARAMS = new HashSet<>(Arrays.asList(
            "algo_pvid", "algo_exp_id", "pdp_npi", "pdp_ext_f",
            "aff_fcid", "aff_fsk", "aff_platform", "sk", "aff_trace_key",
            "terminal_id", "afsmartredirect", "gatewayadapt"
    ));

    private static final Set<String> BILIBILI_PARAMS = new HashSet<>(Arrays.asList(
            "vd_source", "spm_id_from", "from_spmid", "buvid", "is_story_h5",
            "mid", "plat_id", "share_from", "share_medium", "share_plat",
            "share_session_id", "share_source", "share_tag", "timestamp",
            "unique_k", "up_id", "bbid"
    ));

    public static final class CleanResult {
        public final String url;
        public final int removedCount;

        public CleanResult(String url, int removedCount) {
            this.url = url;
            this.removedCount = removedCount;
        }

        public boolean changed() {
            return removedCount > 0;
        }
    }

    public static final class EntityRange {
        public final int index;
        public int offset;
        public int length;
        public final boolean isCodeOrPre;

        public EntityRange(int index, int offset, int length, boolean isCodeOrPre) {
            this.index = index;
            this.offset = offset;
            this.length = length;
            this.isCodeOrPre = isCodeOrPre;
        }
    }

    public static final class TextCleanResult {
        public final String text;
        public final boolean changed;
        public final int cleanedUrlCount;

        public TextCleanResult(String text, boolean changed, int cleanedUrlCount) {
            this.text = text;
            this.changed = changed;
            this.cleanedUrlCount = cleanedUrlCount;
        }
    }

    private UrlCleaner() {}

    /**
     * Cleans tracking query parameters from an {@code http://} or {@code https://} URL while
     * preserving original percent-encoding and {@code #fragment}.
     */
    public static String cleanUrl(String url) {
        return cleanUrlDetailed(url).url;
    }

    public static CleanResult cleanUrlDetailed(String url) {
        return cleanUrlDetailed(url, true);
    }

    public static CleanResult cleanUrlDetailed(String url, boolean unwrapRedirects) {
        if (url == null || url.isEmpty()) {
            return new CleanResult(url, 0);
        }
        String working = url;
        int removed = 0;

        if (unwrapRedirects) {
            String unwrapped = ClearUrlsRuleEngine.unwrapRedirectUrl(working);
            if (unwrapped != null && !unwrapped.equals(working)) {
                working = unwrapped;
                removed++;
            }
        }

        String afterRaw = ClearUrlsRuleEngine.applyCustomRawRules(working);
        if (afterRaw != null && !afterRaw.equals(working)) {
            working = afterRaw;
            removed++;
        }

        String lowerPrefix = working.length() >= 8
                ? working.substring(0, 8).toLowerCase(Locale.ROOT)
                : working.toLowerCase(Locale.ROOT);
        int schemeEnd;
        if (lowerPrefix.startsWith("https://")) {
            schemeEnd = 8;
        } else if (lowerPrefix.startsWith("http://")) {
            schemeEnd = 7;
        } else {
            return new CleanResult(working, removed);
        }

        int qIdx = working.indexOf('?', schemeEnd);
        if (qIdx < 0) {
            return new CleanResult(working, removed);
        }

        int hashIdx = working.indexOf('#', schemeEnd);
        if (hashIdx >= 0 && hashIdx < qIdx) {
            // '?' only appears inside #fragment — never touch fragment
            return new CleanResult(working, removed);
        }

        String host = extractHost(working, schemeEnd);
        if (host == null || host.isEmpty() || isProtectedTelegramHost(host)) {
            return new CleanResult(working, removed);
        }

        String base = working.substring(0, qIdx);
        String query = hashIdx >= 0 ? working.substring(qIdx + 1, hashIdx) : working.substring(qIdx + 1);
        String fragment = hashIdx >= 0 ? working.substring(hashIdx) : "";
        if (query.isEmpty()) {
            return new CleanResult(working, removed);
        }

        String[] parts = query.split("&", -1);
        List<String> kept = new ArrayList<>(parts.length);
        int queryRemoved = 0;
        List<ClearUrlsRuleEngine.ProviderRule> matchedProviders = ClearUrlsRuleEngine.matchRuleProviders(working);

        for (String part : parts) {
            if (part.isEmpty()) {
                // Keep empty segments only if no cleaning happens; drop redundant empties when cleaning
                continue;
            }
            int eq = part.indexOf('=');
            String rawKey = eq >= 0 ? part.substring(0, eq) : part;
            String keyLower = rawKey.toLowerCase(Locale.ROOT);
            if (shouldStripParam(host, keyLower)
                    || ClearUrlsRuleEngine.shouldStripByMatchedProviders(matchedProviders, keyLower)) {
                queryRemoved++;
            } else {
                kept.add(part);
            }
        }

        if (queryRemoved == 0) {
            return new CleanResult(working, removed);
        }
        removed += queryRemoved;

        StringBuilder sb = new StringBuilder(working.length());
        sb.append(base);
        if (!kept.isEmpty()) {
            sb.append('?');
            for (int i = 0; i < kept.size(); i++) {
                if (i > 0) sb.append('&');
                sb.append(kept.get(i));
            }
        }
        sb.append(fragment);
        return new CleanResult(sb.toString(), removed);
    }

    /**
     * Cleans a clipboard string ONLY when it is a standalone single HTTP(S) URL with no internal
     * whitespace (never modifies multi-word prose, code snippets, or logs).
     */
    public static String cleanStandaloneUrl(CharSequence raw) {
        return cleanStandaloneUrl(raw, true);
    }

    public static String cleanStandaloneUrl(CharSequence raw, boolean unwrapRedirects) {
        if (raw == null) return null;
        String s = raw.toString();
        String trimmed = s.trim();
        if (trimmed.isEmpty()) return s;
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isWhitespace(trimmed.charAt(i))) {
                return s;
            }
        }
        CleanResult res = cleanUrlDetailed(trimmed, unwrapRedirects);
        if (!res.changed()) return s;
        // Preserve leading/trailing whitespace if any
        int lead = s.indexOf(trimmed);
        int trail = lead + trimmed.length();
        return s.substring(0, lead) + res.url + s.substring(trail);
    }

    /**
     * Cleans all HTTP(S) URLs embedded inside {@code text} (skipping URLs inside {@code Code}/{@code Pre}
     * entities) and updates {@code entities} UTF-16 {@code offset}/{@code length} in-place so every
     * rich formatting span stays aligned.
     */
    public static TextCleanResult cleanTextAndRemapEntities(String text, List<EntityRange> entities) {
        return cleanTextAndRemapEntities(text, entities, true);
    }

    public static TextCleanResult cleanTextAndRemapEntities(
            String text, List<EntityRange> entities, boolean unwrapRedirects) {
        if (text == null || text.isEmpty()) {
            return new TextCleanResult(text, false, 0);
        }
        if (!text.contains("?") || (!text.contains("http://") && !text.contains("https://")
                && !text.contains("HTTP://") && !text.contains("HTTPS://"))) {
            return new TextCleanResult(text, false, 0);
        }

        List<EntityRange> safeEntities = entities != null ? entities : Collections.emptyList();
        List<int[]> replacements = new ArrayList<>();
        List<String> replacementStrings = new ArrayList<>();

        Matcher m = HTTP_URL_PATTERN.matcher(text);
        while (m.find()) {
            int start = m.start();
            int end = trimTrailingPunctuation(text, start, m.end());
            if (end <= start) continue;
            if (overlapsCodeEntity(start, end, safeEntities)) continue;

            String rawUrl = text.substring(start, end);
            CleanResult res = cleanUrlDetailed(rawUrl, unwrapRedirects);
            if (res.changed()) {
                replacements.add(new int[]{start, end});
                replacementStrings.add(res.url);
            }
        }

        if (replacements.isEmpty()) {
            return new TextCleanResult(text, false, 0);
        }

        // Build new text
        StringBuilder sb = new StringBuilder(text.length());
        int cursor = 0;
        for (int i = 0; i < replacements.size(); i++) {
            int rStart = replacements.get(i)[0];
            int rEnd = replacements.get(i)[1];
            sb.append(text, cursor, rStart);
            sb.append(replacementStrings.get(i));
            cursor = rEnd;
        }
        sb.append(text, cursor, text.length());
        String newText = sb.toString();

        // Remap each entity's start & end positions accurately using the replacement table
        for (EntityRange e : safeEntities) {
            int origStart = e.offset;
            int origEnd = e.offset + e.length;
            int newStart = mapIndex(origStart, replacements, replacementStrings, false);
            int newEnd = mapIndex(origEnd, replacements, replacementStrings, true);
            if (newStart < 0) newStart = 0;
            if (newEnd > newText.length()) newEnd = newText.length();
            if (newEnd < newStart) newEnd = newStart;
            e.offset = newStart;
            e.length = newEnd - newStart;
        }

        return new TextCleanResult(newText, true, replacements.size());
    }

    private static int mapIndex(
            int origIdx, List<int[]> replacements, List<String> replacementStrings, boolean isEnd) {
        int delta = 0;
        for (int i = 0; i < replacements.size(); i++) {
            int rStart = replacements.get(i)[0];
            int rEnd = replacements.get(i)[1];
            int newLen = replacementStrings.get(i).length();
            int oldLen = rEnd - rStart;
            if (origIdx <= rStart) {
                break;
            } else if (origIdx >= rEnd) {
                delta += (newLen - oldLen);
            } else {
                // Inside the replaced URL span
                int offsetInside = origIdx - rStart;
                int clamped = Math.min(offsetInside, newLen);
                if (isEnd && origIdx > rStart + newLen) {
                    clamped = newLen;
                }
                return rStart + delta + clamped;
            }
        }
        return origIdx + delta;
    }

    private static boolean overlapsCodeEntity(int start, int end, List<EntityRange> entities) {
        for (EntityRange e : entities) {
            if (!e.isCodeOrPre) continue;
            int eStart = e.offset;
            int eEnd = e.offset + e.length;
            if (eStart < end && start < eEnd) {
                return true;
            }
        }
        return false;
    }

    private static int trimTrailingPunctuation(String text, int start, int end) {
        int cur = end;
        while (cur > start) {
            char c = text.charAt(cur - 1);
            if (c == '.' || c == ',' || c == ';' || c == ':' || c == '!' || c == '?') {
                cur--;
            } else if (c == ')' && !hasBalancedChar(text, start, cur, '(', ')')) {
                cur--;
            } else if (c == ']' && !hasBalancedChar(text, start, cur, '[', ']')) {
                cur--;
            } else {
                break;
            }
        }
        return cur;
    }

    private static boolean hasBalancedChar(String text, int start, int end, char open, char close) {
        int balance = 0;
        for (int i = start; i < end; i++) {
            char c = text.charAt(i);
            if (c == open) balance++;
            else if (c == close) balance--;
        }
        return balance >= 0;
    }

    static String extractHost(String url, int schemeEnd) {
        int end = url.length();
        for (int i = schemeEnd; i < url.length(); i++) {
            char c = url.charAt(i);
            if (c == '/' || c == '?' || c == '#') {
                end = i;
                break;
            }
        }
        String authority = url.substring(schemeEnd, end);
        int at = authority.lastIndexOf('@');
        if (at >= 0) {
            authority = authority.substring(at + 1);
        }
        if (authority.startsWith("[")) {
            int close = authority.indexOf(']');
            return close > 0 ? authority.substring(0, close + 1).toLowerCase(Locale.ROOT) : "";
        }
        int colon = authority.indexOf(':');
        String host = colon >= 0 ? authority.substring(0, colon) : authority;
        return host.toLowerCase(Locale.ROOT);
    }

    private static boolean isProtectedTelegramHost(String host) {
        return TELEGRAPH_PROTECTED_HOSTS.contains(host);
    }

    private static boolean shouldStripParam(String host, String keyLower) {
        if (keyLower.isEmpty()) return false;
        if (GLOBAL_EXACT.contains(keyLower)) return true;
        for (String prefix : GLOBAL_PREFIXES) {
            if (keyLower.startsWith(prefix)) return true;
        }
        if (matchesDomain(host, "youtube.com") || matchesDomain(host, "youtu.be")) {
            return YOUTUBE_PARAMS.contains(keyLower);
        }
        if (matchesDomain(host, "x.com") || matchesDomain(host, "twitter.com")) {
            return X_TWITTER_PARAMS.contains(keyLower);
        }
        if (matchesDomain(host, "tiktok.com")) {
            return TIKTOK_PARAMS.contains(keyLower);
        }
        if (matchesDomain(host, "spotify.com")) {
            return SPOTIFY_PARAMS.contains(keyLower);
        }
        if (matchesDomain(host, "facebook.com") || matchesDomain(host, "fb.com") || matchesDomain(host, "fb.watch")) {
            return FACEBOOK_PARAMS.contains(keyLower);
        }
        if (isAmazonHost(host)) {
            return AMAZON_PARAMS.contains(keyLower);
        }
        if (isShopeeHost(host)) {
            return SHOPEE_PARAMS.contains(keyLower);
        }
        if (isLazadaHost(host)) {
            return LAZADA_PARAMS.contains(keyLower);
        }
        if (isGoogleHost(host)) {
            return GOOGLE_PARAMS.contains(keyLower);
        }
        if (matchesDomain(host, "reddit.com")) {
            return REDDIT_PARAMS.contains(keyLower);
        }
        if (matchesDomain(host, "linkedin.com")) {
            return LINKEDIN_PARAMS.contains(keyLower);
        }
        if (matchesDomain(host, "aliexpress.com") || matchesDomain(host, "aliexpress.us")) {
            return ALIEXPRESS_PARAMS.contains(keyLower);
        }
        if (matchesDomain(host, "bilibili.com")) {
            return BILIBILI_PARAMS.contains(keyLower);
        }
        if (matchesDomain(host, "medium.com") || matchesDomain(host, "substack.com")) {
            return "source".equals(keyLower) || "triedredirect".equals(keyLower);
        }
        return false;
    }

    static boolean matchesDomain(String host, String domain) {
        return host.equals(domain) || host.endsWith("." + domain);
    }

    private static boolean isAmazonHost(String host) {
        return host.equals("amazon.com") || host.startsWith("amazon.") || host.contains(".amazon.")
                || host.equals("amzn.to") || host.equals("amzn.eu") || host.equals("amzn.asia");
    }

    private static boolean isShopeeHost(String host) {
        return host.equals("shopee.com") || host.startsWith("shopee.") || host.contains(".shopee.");
    }

    private static boolean isLazadaHost(String host) {
        return host.equals("lazada.com") || host.startsWith("lazada.") || host.contains(".lazada.");
    }

    private static boolean isGoogleHost(String host) {
        return host.equals("google.com") || host.startsWith("google.") || host.contains(".google.");
    }
}
