package com.magiii.televipnext.features.privacy.screenprivacy;

import com.google.gson.Gson;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * RAM-only active toggle plus persisted customization state and pure-Java anonymization rules
 * for Screen Privacy Mode. Always resets to {@code OFF} on cold launch and never mutates Telegram data.
 */
public final class ScreenPrivacyConfig {

    public static final int STYLE_PLACEHOLDER = 0;
    public static final int STYLE_REDACT = 1;
    public static final int TEXT_STYLE_PLACEHOLDER = STYLE_PLACEHOLDER;
    public static final int TEXT_STYLE_REDACT = STYLE_REDACT;

    public static final int AVATAR_STYLE_INITIALS = 0;
    public static final int AVATAR_STYLE_GHOSTS = 1;
    public static final int AVATAR_STYLE_SILHOUETTE = 2;

    public static final int MEDIA_STYLE_FRAME = 0;
    public static final int MEDIA_STYLE_FROSTED = 1;

    public static final String PREF_DATA_KEY = Keys.ScreenPrivacy + "Data";
    public static final String PREF_LEGACY_INT_KEY = Keys.ScreenPrivacy + "Int";

    private static final Gson GSON = new Gson();
    private static final AtomicBoolean ACTIVE = new AtomicBoolean(false);
    private static final AtomicInteger STYLE_GEN = new AtomicInteger(0);
    private static volatile State cachedState;

    public static final class State {
        public int textStyle = STYLE_PLACEHOLDER;
        public int avatarStyle = AVATAR_STYLE_INITIALS;
        public int mediaStyle = MEDIA_STYLE_FRAME;
        public boolean hideNames = true;
        public boolean hideMessages = true;
        public boolean hideAvatars = true;
        public boolean hideMedia = true;
        public boolean hideProfileDetails = true;
        public boolean keepStickers = true;

        public State copy() {
            State out = new State();
            out.textStyle = textStyle;
            out.avatarStyle = avatarStyle;
            out.mediaStyle = mediaStyle;
            out.hideNames = hideNames;
            out.hideMessages = hideMessages;
            out.hideAvatars = hideAvatars;
            out.hideMedia = hideMedia;
            out.hideProfileDetails = hideProfileDetails;
            out.keepStickers = keepStickers;
            return out;
        }
    }

    private static final String[] SAMPLE_SENTENCES = {
            "Sample message text for previewing the chat layout cleanly.",
            "Checking theme colors, spacing, and bubble alignment here.",
            "This placeholder keeps the same message height and wrap.",
            "Neutral preview line for bug reports and UI screenshots.",
            "Layout verification message without any personal content."
    };

    private static final Pattern PATTERN_COUNTER =
            Pattern.compile("^\\d+(?:\\.\\d+)?[KkMm+]?$");
    private static final Pattern PATTERN_CLOCK_OR_DURATION =
            Pattern.compile("^\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s?[AaPp][Mm])?$");
    private static final Pattern PATTERN_FILE_SIZE =
            Pattern.compile("^\\d+(?:\\.\\d+)?\\s?(?:B|KB|MB|GB|TB|KiB|MiB|GiB)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern PATTERN_PERCENT =
            Pattern.compile("^\\d{1,3}%$");
    private static final Pattern PATTERN_DC_LABEL =
            Pattern.compile("^DC\\s?\\d{1,2}$", Pattern.CASE_INSENSITIVE);
    private static final Pattern PATTERN_SHORT_DATE =
            Pattern.compile("^(?:\\d{1,2}[/.-]\\d{1,2}(?:[/.-]\\d{2,4})?|(?:Mon|Tue|Wed|Thu|Fri|Sat|Sun)(?:day)?|(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*\\s+\\d{1,2}(?:,\\s*\\d{4})?|\\d{1,2}\\s+(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*(?:\\s+\\d{4})?)$",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern PATTERN_RELATIVE_TIME =
            Pattern.compile("^(?:\\d+\\s?(?:s|m|h|d|w|mo|y|sec|secs|min|mins|hr|hrs|hour|hours|day|days|week|weeks|month|months|year|years)\\s?ago|just\\s+now|today|yesterday|vừa\\s+xong|\\d+\\s?(?:giây|phút|giờ|ngày|tuần|tháng|năm)\\s+trước)$",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern PATTERN_MEMBER_COUNT =
            Pattern.compile("^[\\d\\s,.\u00A0]+(?:members?|subscribers?|online|participants?|thành\\s+viên|người\\s+đăng\\s+ký)(?:\\s*,\\s*[\\d\\s,.\u00A0]+(?:online|trực\\s+tuyến))?$",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern PATTERN_CONTACTS_SECTION =
            Pattern.compile("^(?:contacts|danh\\s+bạ)\\s*·\\s*\\d+$",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern PATTERN_STATUS_META =
            Pattern.compile("^(?:online|offline|last\\s+seen.*|connecting\\.{0,3}|updating\\.{0,3}|waiting\\s+for\\s+network\\.{0,3}|bot|channel|group|has\\s+access\\s+to\\s+messages|other\\s+members|thành\\s+viên\\s+khác|unavailable|unknown|pinned\\s+messages?|tin\\s+nhắn\\s+đã\\s+ghim|trực\\s+tuyến|ngoại\\s+tuyến|vừa\\s+truy\\s+cập.*)$",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern PATTERN_COMMUNITY_META =
            Pattern.compile("^community\\s+with\\s+\\d+\\s+chats?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern PATTERN_PINNED_HEADER =
            Pattern.compile("^(?:pinned\\s+messages?|tin\\s+nhắn\\s+đã\\s+ghim)(?:\\s+#?\\d+)?$",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern PATTERN_BIRTHDAY_WITH_AGE =
            Pattern.compile("^.+\\(\\d{1,3}\\s+(?:years?\\s+old|tuổi|лет|года?|ans|Jahre|años|歲|岁|歳|세)\\)$",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern PATTERN_BUBBLE_TIME_META =
            Pattern.compile("^(?:(?:edited|đã\\s+sửa|#\\d+|ID\\s+\\d+|\\d+(?:\\.\\d+)?[KkMm]?)\\s*[·•,]?\\s*)*\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s?[AaPp][Mm])?(?:\\s*[·•,]?\\s*(?:edited|đã\\s+sửa|#\\d+|ID\\s+\\d+|\\d+(?:\\.\\d+)?[KkMm]?))*$",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern PATTERN_NUMERIC_ID =
            Pattern.compile("^\\d{6,}$");
    private static final Pattern PATTERN_PHONE_LIKE =
            Pattern.compile("^\\+?[\\d\\s().-]{7,}$");

    private ScreenPrivacyConfig() {}

    public static boolean isActive() {
        return ACTIVE.get();
    }

    public static void setActive(boolean active) {
        ACTIVE.set(active);
    }

    public static boolean toggle() {
        while (true) {
            boolean cur = ACTIVE.get();
            boolean next = !cur;
            if (ACTIVE.compareAndSet(cur, next)) {
                return next;
            }
        }
    }

    public static State getState() {
        State st = cachedState;
        if (st != null) return st;
        if (!ConfigPreferences.isInitialized()) {
            return new State();
        }
        return load();
    }

    public static synchronized State load() {
        State parsed = null;
        String raw = ConfigPreferences.getString(PREF_DATA_KEY);
        if (raw != null && !raw.trim().isEmpty()) {
            parsed = fromJson(raw);
        }
        if (parsed == null) {
            int legacy = ConfigPreferences.contains(PREF_LEGACY_INT_KEY)
                    ? ConfigPreferences.getInt(PREF_LEGACY_INT_KEY)
                    : STYLE_PLACEHOLDER;
            parsed = migrateFromLegacyStyle(legacy);
        }
        sanitize(parsed);
        cachedState = parsed;
        return parsed;
    }

    public static State loadCopy() {
        return load().copy();
    }

    public static synchronized void save(State state) {
        State copy = state != null ? state.copy() : new State();
        sanitize(copy);
        cachedState = copy;
        ConfigPreferences.putString(PREF_DATA_KEY, toJson(copy));
        bumpStyleGeneration();
    }

    static String toJson(State state) {
        State copy = state != null ? state.copy() : new State();
        sanitize(copy);
        return GSON.toJson(copy);
    }

    static State fromJson(String json) {
        if (json == null || json.trim().isEmpty()) return null;
        try {
            State parsed = GSON.fromJson(json, State.class);
            if (parsed == null) return null;
            sanitize(parsed);
            return parsed;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static State migrateFromLegacyStyle(int legacyInt) {
        State st = new State();
        if (legacyInt == STYLE_REDACT) {
            st.textStyle = STYLE_REDACT;
            st.avatarStyle = AVATAR_STYLE_SILHOUETTE;
            st.mediaStyle = MEDIA_STYLE_FROSTED;
        } else {
            st.textStyle = STYLE_PLACEHOLDER;
            st.avatarStyle = AVATAR_STYLE_INITIALS;
            st.mediaStyle = MEDIA_STYLE_FRAME;
        }
        return st;
    }

    static void resetCacheForTests() {
        cachedState = null;
    }

    public static synchronized void invalidateCache() {
        cachedState = null;
        bumpStyleGeneration();
    }

    public static int sanitizeTextStyle(int value) {
        return value == STYLE_REDACT ? STYLE_REDACT : STYLE_PLACEHOLDER;
    }

    public static int sanitizeAvatarStyle(int value) {
        if (value == AVATAR_STYLE_GHOSTS) return AVATAR_STYLE_GHOSTS;
        if (value == AVATAR_STYLE_SILHOUETTE) return AVATAR_STYLE_SILHOUETTE;
        return AVATAR_STYLE_INITIALS;
    }

    public static int sanitizeMediaStyle(int value) {
        return value == MEDIA_STYLE_FROSTED ? MEDIA_STYLE_FROSTED : MEDIA_STYLE_FRAME;
    }

    private static void sanitize(State st) {
        st.textStyle = sanitizeTextStyle(st.textStyle);
        st.avatarStyle = sanitizeAvatarStyle(st.avatarStyle);
        st.mediaStyle = sanitizeMediaStyle(st.mediaStyle);
    }

    public static int getStyle() {
        return getState().textStyle;
    }

    public static int getStyleGeneration() {
        return STYLE_GEN.get();
    }

    public static int bumpStyleGeneration() {
        return STYLE_GEN.incrementAndGet();
    }

    public static String getCurrentStyleLabel() {
        return getStyle() == STYLE_REDACT
                ? Translator.get(Keys.ScreenPrivacyStyleRedact)
                : Translator.get(Keys.ScreenPrivacyStylePlaceholder);
    }

    public static String formatSummaryLabel(
            State st,
            boolean active,
            String onLabel,
            String placeholderLabel,
            String redactLabel,
            String ghostsLabel) {
        State safe = st != null ? st : new State();
        String base = safe.textStyle == STYLE_REDACT ? redactLabel : placeholderLabel;
        if (active) {
            return onLabel + " · " + base;
        }
        if (safe.avatarStyle == AVATAR_STYLE_GHOSTS && safe.hideAvatars) {
            return base + " · " + ghostsLabel;
        }
        return base;
    }

    // -------------------------------------------------------------------------
    // Pure-Java classification & deterministic placeholder generation
    // -------------------------------------------------------------------------

    public static boolean isNonSensitiveMetaText(CharSequence raw) {
        if (raw == null) return true;
        String s = raw.toString().replace('\u00A0', ' ').trim();
        if (s.isEmpty() || "—".equals(s) || "-".equals(s) || "...".equals(s)) {
            return true;
        }
        // Fast guard: obvious handles, links, and phone numbers are always sensitive
        if (s.startsWith("@") || s.contains("t.me/") || s.contains("http://") || s.contains("https://")) {
            return false;
        }
        if (PATTERN_COUNTER.matcher(s).matches()) return true;
        if (PATTERN_CLOCK_OR_DURATION.matcher(s).matches()) return true;
        if (PATTERN_BUBBLE_TIME_META.matcher(s).matches()) return true;
        if (PATTERN_FILE_SIZE.matcher(s).matches()) return true;
        if (PATTERN_PERCENT.matcher(s).matches()) return true;
        if (PATTERN_DC_LABEL.matcher(s).matches()) return true;
        if (PATTERN_SHORT_DATE.matcher(s).matches()) return true;
        if (PATTERN_RELATIVE_TIME.matcher(s).matches()) return true;
        if (PATTERN_MEMBER_COUNT.matcher(s).matches()) return true;
        if (PATTERN_CONTACTS_SECTION.matcher(s).matches()) return true;
        if (PATTERN_COMMUNITY_META.matcher(s).matches()) return true;
        if (PATTERN_PINNED_HEADER.matcher(s).matches()) return true;
        if (PATTERN_STATUS_META.matcher(s).matches()) return true;
        return false;
    }

    public static boolean isCommunityMetaSubtitle(CharSequence raw) {
        if (raw == null) return false;
        return PATTERN_COMMUNITY_META.matcher(raw.toString().replace('\u00A0', ' ').trim()).matches();
    }

    public static boolean isPinnedHeaderLabel(CharSequence raw) {
        if (raw == null) return false;
        return PATTERN_PINNED_HEADER.matcher(raw.toString().replace('\u00A0', ' ').trim()).matches();
    }

    public static String generateEntityName(
            long entityId, boolean isGroup, boolean isChannel, boolean isBot) {
        int num = (int) (Math.floorMod(mix64(entityId), 99L) + 1L);
        String prefix;
        if (isChannel) {
            prefix = "Channel";
        } else if (isGroup) {
            prefix = "Group";
        } else if (isBot) {
            prefix = "Bot";
        } else {
            prefix = "User";
        }
        return String.format(Locale.US, "%s #%02d", prefix, num);
    }

    public static String generateAvatarInitials(
            long entityId, boolean isGroup, boolean isChannel, boolean isBot) {
        char letter;
        if (isChannel) {
            letter = 'C';
        } else if (isGroup) {
            letter = 'G';
        } else if (isBot) {
            letter = 'B';
        } else {
            letter = 'U';
        }
        int digit = (int) (Math.floorMod(mix64(entityId), 9L) + 1L);
        return "" + letter + digit;
    }

    public static int pickAvatarColorIndex(long entityId) {
        return (int) Math.floorMod(mix64(entityId ^ 0x9E3779B97F4A7C15L), 6L);
    }

    public static int pickGhostVariantIndex(long entityId, int variantCount) {
        if (variantCount <= 1) return 0;
        return (int) Math.floorMod(mix64(entityId ^ 0x517CC1B727220A95L), variantCount);
    }

    public static String generatePlaceholderMessage(int targetChars, long seed) {
        int target = Math.max(6, Math.min(400, targetChars));
        int startIdx = (int) Math.floorMod(mix64(seed), SAMPLE_SENTENCES.length);
        StringBuilder sb = new StringBuilder(target + 32);
        int idx = startIdx;
        while (sb.length() < target) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(SAMPLE_SENTENCES[idx % SAMPLE_SENTENCES.length]);
            idx++;
        }
        if (sb.length() <= target) {
            return sb.toString();
        }
        int cut = sb.lastIndexOf(" ", target);
        if (cut < Math.max(4, target / 2)) {
            cut = target;
        }
        String out = sb.substring(0, cut).trim();
        while (out.endsWith(",") || out.endsWith(";") || out.endsWith(":")) {
            out = out.substring(0, out.length() - 1).trim();
        }
        return out.isEmpty() ? SAMPLE_SENTENCES[0].substring(0, Math.min(target, SAMPLE_SENTENCES[0].length())) : out;
    }

    private static boolean isPhoneLike(String s) {
        if (s == null || !PATTERN_PHONE_LIKE.matcher(s).matches()) return false;
        int digits = 0;
        for (int i = 0; i < s.length(); i++) {
            if (Character.isDigit(s.charAt(i))) digits++;
        }
        return digits >= 7;
    }

    public static boolean isSettingsAccountSubtitle(CharSequence raw) {
        if (raw == null) return false;
        String s = raw.toString().replace('\u00A0', ' ').trim();
        if (s.isEmpty()) return false;
        if (s.contains("•") || s.contains("·")) {
            String[] parts = s.split("\\s*[•·]\\s*", -1);
            for (String part : parts) {
                if (part.isEmpty()) continue;
                if (part.startsWith("@") || part.contains("t.me/") || isPhoneLike(part)) {
                    return true;
                }
            }
            return false;
        }
        return s.startsWith("@") || s.contains("t.me/") || isPhoneLike(s);
    }

    public static String generatePlaceholderDetailValue(CharSequence origText) {
        if (origText == null) return "Sample text";
        String s = origText.toString().trim();
        if (s.isEmpty()) return "";
        if (s.contains("•") || s.contains("·")) {
            String[] parts = s.split("\\s*[•·]\\s*", -1);
            if (parts.length == 2) {
                boolean p0Sensitive = parts[0].startsWith("@")
                        || parts[0].contains("t.me/")
                        || parts[0].contains("http://")
                        || parts[0].contains("https://")
                        || isPhoneLike(parts[0]);
                boolean p1Sensitive = parts[1].startsWith("@")
                        || parts[1].contains("t.me/")
                        || parts[1].contains("http://")
                        || parts[1].contains("https://")
                        || isPhoneLike(parts[1]);
                if (p0Sensitive || p1Sensitive) {
                    return generatePlaceholderDetailValue(parts[0])
                            + " • "
                            + generatePlaceholderDetailValue(parts[1]);
                }
            }
        }
        if (s.startsWith("@")) {
            return "@user_demo";
        }
        if (s.contains("t.me/") || s.contains("http://") || s.contains("https://")) {
            return "t.me/hidden_link";
        }
        if (PATTERN_NUMERIC_ID.matcher(s).matches()) {
            return "100000000";
        }
        if (isPhoneLike(s)) {
            return "+00 000 0000";
        }
        if (PATTERN_BIRTHDAY_WITH_AGE.matcher(s).matches() || s.length() <= 18) {
            return "Sample text";
        }
        return generatePlaceholderMessage(Math.min(s.length(), 32), s.hashCode());
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
