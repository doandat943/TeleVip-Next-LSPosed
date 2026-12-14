package com.magiii.televipnext.features.ui.profile;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.virtuals.messenger.LocaleController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Extracts and formats server-returned {@code TLRPC$PeerSettings} metadata
 * ({@code phone_country}, {@code registration_month}, change timestamps) for {@code ProfileActivity}.
 */
public final class ProfilePeerInfoHelper {

    public static final class PeerInfoData {
        public final String phoneCountryCode;
        public final String registrationMonth;
        public final int nameChangeDate;
        public final int photoChangeDate;

        public PeerInfoData(String phoneCountryCode, String registrationMonth, int nameChangeDate, int photoChangeDate) {
            this.phoneCountryCode = normalizeCode(phoneCountryCode);
            this.registrationMonth = normalizeMonth(registrationMonth);
            this.nameChangeDate = Math.max(0, nameChangeDate);
            this.photoChangeDate = Math.max(0, photoChangeDate);
        }

        public boolean hasPhoneCountry() {
            return phoneCountryCode != null && !phoneCountryCode.isEmpty();
        }

        public boolean hasRegistrationMonth() {
            return registrationMonth != null && parseRegistrationMonthEpochSec(registrationMonth) > 0L;
        }

        public boolean hasVisibleMetadata() {
            return hasPhoneCountry() || hasRegistrationMonth();
        }
    }

    private ProfilePeerInfoHelper() {}

    /**
     * Reads {@code TLRPC$PeerSettings} from {@code ProfileActivity#userInfo.settings}, falling back
     * to {@link MessagesController#getPeerSettings(long)} with zero extra network RPCs.
     */
    public static PeerInfoData extractPeerInfo(Object profileObj, long userId, int currentAccount) {
        if (userId <= 0L) return null;
        if (profileObj != null) {
            Object userInfo = MappedReflect.getObject(profileObj, "ProfileActivity", "userInfo");
            if (userInfo != null) {
                Object ps = MappedReflect.getObject(userInfo, "TLRPC$UserFull", "settings");
                PeerInfoData data = fromPeerSettingsObj(ps);
                if (data != null && data.hasVisibleMetadata()) {
                    return data;
                }
            }
        }
        try {
            MessagesController mc = MessagesController.getInstance(currentAccount);
            if (mc != null) {
                Object ps = mc.getPeerSettings(userId);
                PeerInfoData data = fromPeerSettingsObj(ps);
                if (data != null && data.hasVisibleMetadata()) {
                    return data;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    static PeerInfoData fromPeerSettingsObj(Object ps) {
        if (ps == null) return null;
        String country = MappedReflect.getString(ps, "TLRPC$PeerSettings", "phone_country");
        String regMonth = MappedReflect.getString(ps, "TLRPC$PeerSettings", "registration_month");
        int nameChange = MappedReflect.getInt(ps, "TLRPC$PeerSettings", "name_change_date", 0);
        int photoChange = MappedReflect.getInt(ps, "TLRPC$PeerSettings", "photo_change_date", 0);
        PeerInfoData data = new PeerInfoData(country, regMonth, nameChange, photoChange);
        return data.hasVisibleMetadata() ? data : null;
    }

    /**
     * Converts an ISO-3166 alpha-2 or Telegram special country code into its flag emoji,
     * matching Telegram's {@code LocaleController.getCountryFlag} mapping.
     */
    public static String countryCodeToFlagEmoji(String rawCode) {
        String code = normalizeCode(rawCode);
        if (code == null || code.length() != 2) return null;
        if ("YL".equals(code)) return null;
        if ("FT".equals(code)) return "\uD83D\uDC8E";
        if ("XG".equals(code)) return "\uD83D\uDEF0";
        if ("XV".equals(code)) return "\uD83C\uDF0D";
        char c1 = code.charAt(0);
        char c2 = code.charAt(1);
        if (c1 < 'A' || c1 > 'Z' || c2 < 'A' || c2 > 'Z') return null;
        return new String(new char[]{
                '\uD83C', (char) (((c1 + 0x1F1A5) & 0x3FF) + 0xDC00),
                '\uD83C', (char) (((c2 + 0x1F1A5) & 0x3FF) + 0xDC00)
        });
    }

    public static String formatCountryDisplay(
            String rawCode,
            Locale locale,
            String fragmentLabel,
            String satelliteLabel,
            String globalLabel) {
        String code = normalizeCode(rawCode);
        if (code == null) return "";
        Locale effectiveLocale = locale != null ? locale : Locale.getDefault();
        String name;
        if ("FT".equals(code)) {
            name = nonEmptyOr(fragmentLabel, "Anonymous Number (Fragment)");
        } else if ("XG".equals(code)) {
            name = nonEmptyOr(satelliteLabel, "Satellite");
        } else if ("XV".equals(code)) {
            name = nonEmptyOr(globalLabel, "Global");
        } else {
            name = new Locale("", code).getDisplayCountry(effectiveLocale);
            if (name == null || name.trim().isEmpty() || name.equalsIgnoreCase(code)) {
                name = code;
            }
        }
        String flag = countryCodeToFlagEmoji(code);
        return flag != null ? flag + " " + name : name;
    }

    public static String formatCountryDisplay(String rawCode, Locale locale) {
        return formatCountryDisplay(
                rawCode,
                locale,
                Translator.get(Keys.ProfileFragmentNumber),
                Translator.get(Keys.ProfileSatelliteNumber),
                Translator.get(Keys.ProfileGlobalNumber));
    }

    /** Parses Telegram's {@code "MM.YYYY"} registration month into midpoint-day local epoch seconds. */
    public static long parseRegistrationMonthEpochSec(String regMonth) {
        String normalized = normalizeMonth(regMonth);
        if (normalized == null) return -1L;
        String[] parts = normalized.split("\\.");
        if (parts.length != 2) return -1L;
        try {
            int month = Integer.parseInt(parts[0].trim());
            int year = Integer.parseInt(parts[1].trim());
            if (month < 1 || month > 12 || year < 2013 || year > 2100) {
                return -1L;
            }
            Calendar cal = Calendar.getInstance();
            cal.clear();
            cal.set(year, month - 1, 1, 12, 0, 0);
            return cal.getTimeInMillis() / 1000L;
        } catch (NumberFormatException ignored) {
            return -1L;
        }
    }

    public static String formatRegistrationMonth(String regMonth, Locale locale) {
        long sec = parseRegistrationMonthEpochSec(regMonth);
        if (sec <= 0L) return regMonth != null ? regMonth : "";
        String tgFormatted = LocaleController.formatYearMont(sec, true);
        if (tgFormatted != null && !tgFormatted.trim().isEmpty()) {
            return capitalizeFirst(tgFormatted.trim(), locale);
        }
        return formatRegistrationMonthJava(sec, locale);
    }

    static String formatRegistrationMonthJava(long epochSec, Locale locale) {
        if (epochSec <= 0L) return "";
        Locale effective = locale != null ? locale : Locale.getDefault();
        SimpleDateFormat sdf = new SimpleDateFormat("LLLL yyyy", effective);
        String formatted = sdf.format(new Date(epochSec * 1000L)).trim();
        return capitalizeFirst(formatted, effective);
    }

    public static Locale resolveTelegramLocale() {
        try {
            Locale loc = new LocaleController().getCurrentLocale();
            if (loc != null) return loc;
        } catch (Throwable ignored) {
        }
        return Locale.getDefault();
    }

    private static String normalizeCode(String raw) {
        if (raw == null) return null;
        String t = raw.trim().toUpperCase(Locale.ROOT);
        return t.isEmpty() ? null : t;
    }

    private static String normalizeMonth(String raw) {
        if (raw == null) return null;
        String t = raw.trim();
        return t.isEmpty() ? null : t;
    }

    private static String nonEmptyOr(String val, String fallback) {
        return val != null && !val.trim().isEmpty() ? val.trim() : fallback;
    }

    static String capitalizeFirst(String text, Locale locale) {
        if (text == null || text.isEmpty()) return "";
        int firstCp = text.codePointAt(0);
        int upperCp = Character.toUpperCase(firstCp);
        if (firstCp == upperCp) return text;
        int charCount = Character.charCount(firstCp);
        return new StringBuilder(text.length())
                .appendCodePoint(upperCp)
                .append(text, charCount, text.length())
                .toString();
    }
}
