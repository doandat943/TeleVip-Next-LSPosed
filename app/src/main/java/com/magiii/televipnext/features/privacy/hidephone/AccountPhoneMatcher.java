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
