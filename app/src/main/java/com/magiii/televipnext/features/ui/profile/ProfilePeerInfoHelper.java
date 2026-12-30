package com.magiii.televipnext.features.ui.profile;

import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.LocaleController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Extracts, caches, and formats server-returned {@code TLRPC$PeerSettings} metadata
 * ({@code phone_country}, {@code registration_month}, change timestamps) and earliest known
 * profile photo timestamps for {@code ProfileActivity}.
 */
public final class ProfilePeerInfoHelper {

    static final int MAX_CACHED_REG_MONTHS = 1000;
    private static final String PREF_KEY_REG_MONTHS = "observedRegMonthCache";
    private static final long SAVE_DEBOUNCE_MS = 15_000L;

    private static final Object REG_MONTH_LOCK = new Object();
    private static final LinkedHashMap<Long, String> REG_MONTH_CACHE =
            new LinkedHashMap<>(64, 0.75f, true);
    private static final AtomicBoolean REG_MONTH_LOADED = new AtomicBoolean(false);
    private static final AtomicBoolean REG_MONTH_SAVE_SCHEDULED = new AtomicBoolean(false);
    private static volatile ScheduledExecutorService regMonthSaveExecutor;
    private static volatile String lastSavedRegMonthsPayload;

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
     * to {@link MessagesController#getPeerSettings(long)} with zero extra network RPCs. Observed
     * {@code registration_month} values are persisted locally so they remain available after adding
     * a user to contacts.
     */
    public static PeerInfoData extractPeerInfo(Object profileObj, long userId, int currentAccount) {
        if (userId <= 0L) return null;
        PeerInfoData live = extractLivePeerInfo(profileObj, userId, currentAccount);
        if (live != null && live.hasRegistrationMonth()) {
            recordRegistrationMonth(userId, live.registrationMonth);
            return live;
        }
        String cachedMonth = getCachedRegistrationMonth(userId);
        if (cachedMonth != null) {
            if (live != null) {
                return new PeerInfoData(
                        live.phoneCountryCode, cachedMonth, live.nameChangeDate, live.photoChangeDate);
            }
            return new PeerInfoData(null, cachedMonth, 0, 0);
        }
        return live;
    }

    /**
     * Resolves Telegram's official {@code registration_month} ({@code "MM.YYYY"}) for {@code userId}
     * from live {@code PeerSettings} (recording it into the local cache) or from the local cache
     * when Telegram no longer includes it. Never performs network RPCs.
     */
    public static String resolveRegistrationMonth(Object profileObj, long userId, int currentAccount) {
        if (userId <= 0L || ObservedLastSeenStore.isTelegramServiceUserId(userId)) return null;
        PeerInfoData live = extractLivePeerInfo(profileObj, userId, currentAccount);
        if (live != null && live.hasRegistrationMonth()) {
            recordRegistrationMonth(userId, live.registrationMonth);
            return live.registrationMonth;
        }
        return getCachedRegistrationMonth(userId);
    }

    private static PeerInfoData extractLivePeerInfo(Object profileObj, long userId, int currentAccount) {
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

    /**
     * Finds the earliest valid upload timestamp (UTC epoch seconds) across the user's already-loaded
     * profile photos ({@code UserFull.profile_photo}, {@code UserFull.fallback_photo}, and
     * {@code MessagesController.getDialogPhotos(userId).photos}). Never performs network RPCs.
     */
    public static long findEarliestProfilePhotoEpochSec(Object profileObj, long userId, int currentAccount) {
        if (userId <= 0L || ObservedLastSeenStore.isTelegramServiceUserId(userId)) return 0L;
        Object userFull = null;
        if (profileObj != null) {
            userFull = MappedReflect.getObject(profileObj, "ProfileActivity", "userInfo");
        }
        MessagesController mc = null;
        try {
            mc = MessagesController.getInstance(currentAccount);
        } catch (Throwable ignored) {
        }
        if (userFull == null && mc != null) {
            try {
                userFull = mc.getUserFull(userId);
            } catch (Throwable ignored) {
            }
        }
        Object profilePhoto = userFull != null
                ? MappedReflect.getObject(userFull, "TLRPC$UserFull", "profile_photo")
                : null;
        Object fallbackPhoto = userFull != null
                ? MappedReflect.getObject(userFull, "TLRPC$UserFull", "fallback_photo")
                : null;

        List<?> dialogPhotoList = null;
        if (mc != null) {
            try {
                Object dialogPhotos = mc.getDialogPhotos(userId);
                if (dialogPhotos != null) {
                    dialogPhotoList = MappedReflect.getList(
                            dialogPhotos, "MessagesController$DialogPhotos", "photos");
                }
            } catch (Throwable ignored) {
            }
        }
        return findEarliestPhotoEpochSec(
                dialogPhotoList, profilePhoto, fallbackPhoto, System.currentTimeMillis() / 1000L);
    }

    static long findEarliestPhotoEpochSec(
            List<?> dialogPhotos, Object profilePhoto, Object fallbackPhoto, long nowEpochSec) {
        long maxValidSec = (nowEpochSec > 0L ? nowEpochSec : (System.currentTimeMillis() / 1000L)) + 86_400L;
        long earliest = 0L;
        earliest = minValidPhotoEpochSec(earliest, profilePhoto, maxValidSec);
        earliest = minValidPhotoEpochSec(earliest, fallbackPhoto, maxValidSec);
        if (dialogPhotos != null) {
            for (int i = 0, n = dialogPhotos.size(); i < n; i++) {
                earliest = minValidPhotoEpochSec(earliest, dialogPhotos.get(i), maxValidSec);
            }
        }
        return earliest;
    }

    private static long minValidPhotoEpochSec(long currentEarliest, Object photoObj, long maxValidSec) {
        if (photoObj == null) return currentEarliest;
        long dateSec = MappedReflect.getInt(photoObj, "TLRPC$Photo", "date", 0);
        if (dateSec < IdDateEstimator.MIN_VALID_PHOTO_EPOCH_SEC || dateSec > maxValidSec) {
            return currentEarliest;
        }
        return (currentEarliest == 0L || dateSec < currentEarliest) ? dateSec : currentEarliest;
    }

    public static void preloadRegistrationMonthsAsync() {
        if (!ConfigPreferences.isInitialized() || REG_MONTH_LOADED.get()) return;
        try {
            ExecutorService pool = ModuleStorage.ioPool();
            if (pool != null) {
                pool.execute(ProfilePeerInfoHelper::ensureRegMonthsLoaded);
                return;
            }
        } catch (Throwable ignored) {
        }
        ensureRegMonthsLoaded();
    }

    static void recordRegistrationMonth(long userId, String rawMonth) {
        if (userId <= 0L || ObservedLastSeenStore.isTelegramServiceUserId(userId)) return;
        String normalized = normalizeMonth(rawMonth);
        if (normalized == null || parseRegistrationMonthEpochSec(normalized) <= 0L) return;
        ensureRegMonthsLoaded();
        boolean changed;
        synchronized (REG_MONTH_LOCK) {
            String prev = REG_MONTH_CACHE.put(userId, normalized);
            changed = !normalized.equals(prev);
            trimRegMonthCacheLocked();
        }
        if (changed) {
            scheduleRegMonthsSave();
        }
    }

    static String getCachedRegistrationMonth(long userId) {
        if (userId <= 0L || ObservedLastSeenStore.isTelegramServiceUserId(userId)) return null;
        ensureRegMonthsLoaded();
        synchronized (REG_MONTH_LOCK) {
            return REG_MONTH_CACHE.get(userId);
        }
    }

    static String serializeRegistrationMonths() {
        synchronized (REG_MONTH_LOCK) {
            if (REG_MONTH_CACHE.isEmpty()) return "";
            StringBuilder sb = new StringBuilder(REG_MONTH_CACHE.size() * 20);
            boolean first = true;
            for (Map.Entry<Long, String> entry : REG_MONTH_CACHE.entrySet()) {
                if (!first) sb.append(';');
                first = false;
                sb.append(entry.getKey()).append(':').append(entry.getValue());
            }
            return sb.toString();
        }
    }

    static void deserializeRegistrationMonths(String raw) {
        if (raw == null || raw.isEmpty()) return;
        synchronized (REG_MONTH_LOCK) {
            int start = 0;
            int len = raw.length();
            while (start < len) {
                int semi = raw.indexOf(';', start);
                int end = semi >= 0 ? semi : len;
                int colon = raw.indexOf(':', start);
                if (colon > start && colon < end - 1) {
                    try {
                        long uid = Long.parseLong(raw.substring(start, colon));
                        String month = normalizeMonth(raw.substring(colon + 1, end));
                        if (uid > 0L && !ObservedLastSeenStore.isTelegramServiceUserId(uid)
                                && month != null && parseRegistrationMonthEpochSec(month) > 0L) {
                            REG_MONTH_CACHE.putIfAbsent(uid, month);
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
                start = end + 1;
            }
            trimRegMonthCacheLocked();
        }
    }

    private static void trimRegMonthCacheLocked() {
        if (REG_MONTH_CACHE.size() <= MAX_CACHED_REG_MONTHS) return;
        Iterator<Map.Entry<Long, String>> it = REG_MONTH_CACHE.entrySet().iterator();
        while (REG_MONTH_CACHE.size() > MAX_CACHED_REG_MONTHS && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    private static void ensureRegMonthsLoaded() {
        if (!ConfigPreferences.isInitialized()) return;
        if (!REG_MONTH_LOADED.compareAndSet(false, true)) return;
        try {
            String raw = ConfigPreferences.getString(PREF_KEY_REG_MONTHS);
            deserializeRegistrationMonths(raw);
        } catch (Throwable ignored) {
        }
    }

    private static ScheduledExecutorService getRegMonthSaveExecutor() {
        ScheduledExecutorService ex = regMonthSaveExecutor;
        if (ex == null) {
            synchronized (ProfilePeerInfoHelper.class) {
                ex = regMonthSaveExecutor;
                if (ex == null) {
                    ex = Executors.newSingleThreadScheduledExecutor(r -> {
                        Thread t = new Thread(r, "tv-regmonth-io");
                        t.setDaemon(true);
                        return t;
                    });
                    regMonthSaveExecutor = ex;
                }
            }
        }
        return ex;
    }

    private static void scheduleRegMonthsSave() {
        if (!ConfigPreferences.isInitialized()) return;
        if (!REG_MONTH_SAVE_SCHEDULED.compareAndSet(false, true)) return;
        try {
            getRegMonthSaveExecutor().schedule(() -> {
                REG_MONTH_SAVE_SCHEDULED.set(false);
                if (!ConfigPreferences.isInitialized()) return;
                try {
                    String payload = serializeRegistrationMonths();
                    if (!payload.equals(lastSavedRegMonthsPayload)) {
                        lastSavedRegMonthsPayload = payload;
                        ConfigPreferences.putString(PREF_KEY_REG_MONTHS, payload);
                    }
                } catch (Throwable ignored) {
                }
            }, SAVE_DEBOUNCE_MS, TimeUnit.MILLISECONDS);
        } catch (Throwable ignored) {
            REG_MONTH_SAVE_SCHEDULED.set(false);
        }
    }

    static int cachedRegistrationMonthCountForTest() {
        synchronized (REG_MONTH_LOCK) {
            return REG_MONTH_CACHE.size();
        }
    }

    static void clearRegistrationMonthCacheForTest() {
        synchronized (REG_MONTH_LOCK) {
            REG_MONTH_CACHE.clear();
        }
        REG_MONTH_LOADED.set(false);
        REG_MONTH_SAVE_SCHEDULED.set(false);
        lastSavedRegMonthsPayload = null;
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
