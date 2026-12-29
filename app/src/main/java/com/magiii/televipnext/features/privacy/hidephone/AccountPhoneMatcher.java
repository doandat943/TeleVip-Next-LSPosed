package com.magiii.televipnext.features.privacy.hidephone;

import android.text.TextUtils;

import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.telegram.virtuals.ui.ProfileActivity;

import java.util.HashSet;
import java.util.Set;

/**
 * Matches phone numbers and profile ownership against signed-in Telegram accounts
 * without mutating TLRPC$User#phone.
 */
final class AccountPhoneMatcher {

    private static final int MIN_PHONE_DIGITS = 4;
    private static final long PHONE_CACHE_TTL_NS = 10_000_000_000L;

    private static final class PhoneDigitsCache {
        final Set<String> digits;
        final long expiresAtNs;
        final int selectedAccount;

        PhoneDigitsCache(Set<String> digits, long expiresAtNs, int selectedAccount) {
            this.digits = digits;
            this.expiresAtNs = expiresAtNs;
            this.selectedAccount = selectedAccount;
        }
    }

    private static volatile PhoneDigitsCache phoneDigitsCache;

    private AccountPhoneMatcher() {
    }

    static void invalidateCache() {
        phoneDigitsCache = null;
    }

    private static boolean hasAtLeastDigits(CharSequence cs, int minDigits) {
        if (cs == null || cs.length() < minDigits) return false;
        int found = 0;
        for (int i = 0; i < cs.length(); i++) {
            char c = cs.charAt(i);
            if (c >= '0' && c <= '9') {
                if (++found >= minDigits) return true;
            }
        }
        return false;
    }

    private static Set<String> getCachedAccountPhoneDigits() {
        long nowNs = System.nanoTime();
        int selected;
        try {
            selected = UserConfig.getSelectedAccount();
        } catch (Throwable ignored) {
            selected = 0;
        }
        PhoneDigitsCache snap = phoneDigitsCache;
        if (snap != null && snap.selectedAccount == selected && (nowNs - snap.expiresAtNs) < 0L) {
            return snap.digits;
        }
        Set<String> digits = new HashSet<>();
        anyAccountMatches(uc -> {
            TLRPC.User u = uc.getCurrentUser();
            if (u != null && u.getUser() != null) {
                String userDigits = extractDigits(u.getPhone());
                if (!userDigits.isEmpty()) {
                    digits.add(userDigits);
                }
            }
            return false;
        });
        phoneDigitsCache = new PhoneDigitsCache(digits, nowNs + PHONE_CACHE_TTL_NS, selected);
        return digits;
    }

    interface AccountPredicate {
        boolean test(UserConfig uc) throws Throwable;
    }

    static boolean anyAccountMatches(AccountPredicate predicate) {
        try {
            int selected = UserConfig.getSelectedAccount();
            int maxAccounts = UserConfig.getMaxAccountCount();
            for (int acc = -1; acc < maxAccounts; acc++) {
                int idx = acc == -1 ? selected : acc;
                if (idx < 0 || (acc >= 0 && idx == selected)) continue;
                try {
                    UserConfig uc = UserConfig.getInstance(idx);
                    if (uc == null || uc.get_UserConfig() == null) continue;
                    if (predicate.test(uc)) {
                        return true;
                    }
                } catch (IndexOutOfBoundsException e) {
                    if (acc >= 0) break;
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    static boolean isOwnProfile(Object profileObj) {
        try {
            long userId = new ProfileActivity(profileObj).getUserId();
            if (userId == 0L) return false;
            try {
                UserConfig ownUc = new ProfileActivity(profileObj).getUserConfig();
                if (ownUc != null && ownUc.get_UserConfig() != null) {
                    long clientId = ownUc.getClientUserId();
                    if (clientId != 0L) {
                        return userId == clientId;
                    }
                }
            } catch (Throwable ignored) {
            }
            return anyAccountMatches(uc -> userId == uc.getClientUserId());
        } catch (Throwable ignored) {
        }
        return false;
    }

    static boolean isCurrentUserPhone(CharSequence candidate) {
        if (!hasAtLeastDigits(candidate, MIN_PHONE_DIGITS)) return false;
        String candDigits = extractDigits(candidate);
        if (candDigits.length() < MIN_PHONE_DIGITS) return false;
        return getCachedAccountPhoneDigits().contains(candDigits);
    }

    static int[] findCurrentUserPhoneSpan(CharSequence text) {
        if (!hasAtLeastDigits(text, MIN_PHONE_DIGITS)) return null;
        return findPhoneSpan(text, getCachedAccountPhoneDigits());
    }

    static int[] findPhoneSpan(CharSequence text, Set<String> targetDigitStrings) {
        if (text == null || text.length() < MIN_PHONE_DIGITS
                || targetDigitStrings == null || targetDigitStrings.isEmpty()) {
            return null;
        }
        int len = text.length();
        int[] digitPos = new int[len];
        char[] digitChars = new char[len];
        int digitCount = 0;
        for (int i = 0; i < len; i++) {
            char c = text.charAt(i);
            if (c >= '0' && c <= '9') {
                digitPos[digitCount] = i;
                digitChars[digitCount] = c;
                digitCount++;
            }
        }
        if (digitCount < MIN_PHONE_DIGITS) return null;
        String allDigits = new String(digitChars, 0, digitCount);

        java.util.List<String> sortedTargets = new java.util.ArrayList<>(targetDigitStrings);
        sortedTargets.sort((a, b) -> Integer.compare(
                b != null ? b.length() : 0, a != null ? a.length() : 0));

        for (String target : sortedTargets) {
            if (target == null || target.length() < MIN_PHONE_DIGITS) continue;
            int searchFrom = 0;
            while (searchFrom <= digitCount - target.length()) {
                int dStart = allDigits.indexOf(target, searchFrom);
                if (dStart < 0) break;
                int dEnd = dStart + target.length();
                int cStart = digitPos[dStart];
                int cEnd = digitPos[dEnd - 1] + 1;
                if (isIsolatedPhoneSpan(text, cStart, cEnd)) {
                    int expandedStart = expandLeadingPlus(text, cStart);
                    return new int[]{expandedStart, cEnd};
                }
                searchFrom = dStart + 1;
            }
        }
        return null;
    }

    private static boolean isIsolatedPhoneSpan(CharSequence text, int cStart, int cEnd) {
        if (cStart > 0 && isAsciiDigit(text.charAt(cStart - 1))) {
            return false;
        }
        if (cEnd < text.length() && isAsciiDigit(text.charAt(cEnd))) {
            return false;
        }
        for (int i = cStart; i < cEnd; i++) {
            char c = text.charAt(i);
            if (!isAsciiDigit(c) && !isPhoneSeparatorChar(c)) {
                return false;
            }
        }
        return true;
    }

    private static int expandLeadingPlus(CharSequence text, int cStart) {
        int idx = cStart - 1;
        while (idx >= 0 && (text.charAt(idx) == '(' || isBidiFormatChar(text.charAt(idx)))) {
            idx--;
        }
        if (idx >= 0 && text.charAt(idx) == '+') {
            return idx;
        }
        return cStart;
    }

    private static boolean isAsciiDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isPhoneSeparatorChar(char c) {
        return c == ' ' || c == '-' || c == '(' || c == ')' || c == '.'
                || c == '\u00A0' || c == '\u202F' || c == '\u2009' || c == '\u2011'
                || isBidiFormatChar(c);
    }

    private static boolean isBidiFormatChar(char c) {
        return c == '\u200E' || c == '\u200F' || c == '\u202A' || c == '\u202C'
                || c == '\u2066' || c == '\u2067' || c == '\u2068' || c == '\u2069';
    }

    static String maskPhonePreservingFormat(CharSequence phone) {
        if (phone == null || phone.length() == 0) return "";
        StringBuilder sb = new StringBuilder(phone.length());
        for (int i = 0; i < phone.length(); i++) {
            char c = phone.charAt(i);
            sb.append(isAsciiDigit(c) ? '\u2022' : c);
        }
        return sb.toString();
    }

    static boolean isPhoneForUser(String phonePart, Object userObj) {
        if (TextUtils.isEmpty(phonePart)) return false;
        if (phonePart.length() < MIN_PHONE_DIGITS || !hasAtLeastDigits(phonePart, MIN_PHONE_DIGITS)) return false;
        String partDigits = extractDigits(phonePart);
        if (userObj != null) {
            try {
                String userPhone = new TLRPC.User(userObj).getPhone();
                String userDigits = extractDigits(userPhone);
                if (!userDigits.isEmpty() && partDigits.equals(userDigits)) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return phonePart.startsWith("+") && partDigits.length() >= MIN_PHONE_DIGITS;
    }

    static String extractDigits(CharSequence cs) {
        if (cs == null || cs.length() == 0) return "";
        StringBuilder sb = new StringBuilder(cs.length());
        for (int i = 0; i < cs.length(); i++) {
            char c = cs.charAt(i);
            if (c >= '0' && c <= '9') {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
