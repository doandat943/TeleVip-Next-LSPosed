package com.magiii.televipnext.features.ui.profile;

import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.features.ghost.GhostPolicy;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.actionbar.SimpleTextView;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.LocaleController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.telegram.virtuals.ui.ProfileActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;

public class EditOnlineTextView {
    public static boolean isEnable = false;

    static final int STATUS_USE_DATE_ONLINE = 1;
    static final int STATUS_USE_FORMAT_USER_STATUS = 2;
    static final int STATUS_USE_OFFLINE_FALLBACK = 3;

    private static final String PREF_LAST_OFFLINE_PREFIX = "hideOnlineLastOfflineSec_";
    private static final ThreadLocal<Boolean> IN_APPLY = new ThreadLocal<>();
    private static final ConcurrentHashMap<Integer, Integer> LAST_KNOWN_OFFLINE_SEC =
            new ConcurrentHashMap<>();

    public static void recordOfflineTimestamp(int account, int epochSec) {
        if (epochSec > 0) {
            Integer prev = LAST_KNOWN_OFFLINE_SEC.put(account, epochSec);
            if ((prev == null || prev.intValue() != epochSec) && ConfigPreferences.isInitialized()) {
                ConfigPreferences.putInt(PREF_LAST_OFFLINE_PREFIX + account, epochSec);
            }
        }
    }

    static int resolveRecordedOfflineEpoch(int account, long nowSec) {
        Integer v = LAST_KNOWN_OFFLINE_SEC.get(account);
        if (v == null && ConfigPreferences.isInitialized()) {
            int persisted = ConfigPreferences.getInt(PREF_LAST_OFFLINE_PREFIX + account);
            if (persisted > 0) {
                LAST_KNOWN_OFFLINE_SEC.putIfAbsent(account, persisted);
                v = persisted;
            }
        }
        if (v == null || v <= 0 || v > nowSec) {
            return 0;
        }
        return v;
    }

    static void clearRecordedOfflineTimestampsForTest() {
        LAST_KNOWN_OFFLINE_SEC.clear();
    }

    public static void init() {
        try {
            if (!isEnable) {
                isEnable = true;
                Class<?> profileClass = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY);
                if (profileClass == null) return;

                Method updData = MappedReflect.resolveMethod(
                        profileClass, "ProfileActivity", "updateProfileData", boolean.class);
                if (updData != null) {
                    HMethod.hookMethod(updData, new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            applyToProfile(param.thisObject);
                        }
                    });
                }

                Method updOnline = MappedReflect.probeInstanceMethod(
                        profileClass, "ProfileActivity", "updateOnlineTextView");
                if (updOnline == null) {
                    updOnline = MappedReflect.probeInstanceMethod(
                            profileClass, "ProfileActivity", "updateOnlineTextView", boolean.class);
                }
                if (updOnline != null) {
                    HMethod.hookMethod(updOnline, new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            applyToProfile(param.thisObject);
                        }
                    });
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void applyToProfile(Object profileObj) {
        if (profileObj == null || Boolean.TRUE.equals(IN_APPLY.get())) return;
        IN_APPLY.set(Boolean.TRUE);
        try {
            if (!GhostPolicy.shouldHideOnline()) {
                return;
            }
            final ProfileActivity profileActivity = new ProfileActivity(profileObj);
            Object[] onlineTextViewArray = profileActivity.getOnlineTextView();
            if (onlineTextViewArray == null || onlineTextViewArray.length == 0) return;

            Object hideTarget = onlineTextViewArray.length > 1 ? onlineTextViewArray[1] : onlineTextViewArray[0];
            if (hideTarget == null) return;

            SimpleTextView primaryStv = new SimpleTextView(hideTarget);
            View primaryView = primaryStv.getSimpleTextView();
            if (primaryView == null) return;

            long uid = profileActivity.getUserId();
            UserConfig userConfig = profileActivity.getUserConfig();
            if (uid == 0 || uid != userConfig.getClientUserId()) {
                return;
            }

            CharSequence originalText = safeGetText(primaryStv);
            String targetText = resolveOwnOfflineStatusText(profileActivity, userConfig, uid);
            if (targetText == null || targetText.isEmpty()) {
                return;
            }

            int mutedOfflineColor = resolveMutedOfflineColor();
            boolean changed = applyTextToView(primaryStv, primaryView, targetText, mutedOfflineColor);
            // Update ALL onlineTextViewArray slots (including [0] and [2..n] on newer Telegram builds)
            for (int i = 0; i < onlineTextViewArray.length; i++) {
                Object slot = onlineTextViewArray[i];
                if (slot == null || slot == hideTarget) continue;
                SimpleTextView slotStv = new SimpleTextView(slot);
                View slotView = slotStv.getSimpleTextView();
                if (slotView == null) continue;
                CharSequence slotCur = safeGetText(slotStv);
                if (slotCur != null && (TextUtils.equals(slotCur, originalText) || TextUtils.equals(slotCur, targetText))) {
                    if (applyTextToView(slotStv, slotView, targetText, mutedOfflineColor)) {
                        changed = true;
                    }
                }
            }

            if (changed) {
                if (primaryView.isInLayout()) {
                    primaryView.post(() -> {
                        try {
                            profileActivity.needLayout(false);
                        } catch (Throwable ignored) {}
                    });
                } else {
                    profileActivity.needLayout(false);
                }
            }
        } finally {
            IN_APPLY.remove();
        }
    }

    private static boolean applyTextToView(SimpleTextView stv, View view, String targetText, int offlineColor) {
        CharSequence current = safeGetText(stv);
        boolean textChanged = !TextUtils.equals(current, targetText);
        if (textChanged) {
            stv.setText(targetText);
        }
        boolean colorChanged = applyOfflineTextColor(stv, offlineColor);
        if (!textChanged && !colorChanged) {
            return false;
        }
        if (textChanged) {
            if (view.isInLayout()) {
                view.post(view::requestLayout);
            } else {
                view.requestLayout();
            }
        }
        view.invalidate();
        return true;
    }

    static int resolveMutedOfflineColor() {
        try {
            boolean light = Theme.isLight();
            return light ? 0xFF707579 : 0xFF8E99A4;
        } catch (Throwable ignored) {
            return 0xFF8E99A4;
        }
    }

    private static boolean applyOfflineTextColor(SimpleTextView stv, int targetColor) {
        try {
            TextPaint paint = stv.getTextPaint();
            if (paint != null && paint.getColor() == targetColor) {
                return false;
            }
            View rawView = stv.getSimpleTextView();
            if (rawView != null) {
                Method m = MappedReflect.resolveMethod(
                        rawView.getClass(), "SimpleTextView", "setTextColor", int.class);
                if (m != null) {
                    m.invoke(rawView, targetColor);
                    return true;
                }
            }
            if (paint != null) {
                paint.setColor(targetColor);
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static CharSequence safeGetText(SimpleTextView stv) {
        try {
            return stv.getText();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String resolveOwnOfflineStatusText(
            ProfileActivity profileActivity, UserConfig userConfig, long uid) {
        long nowSec = System.currentTimeMillis() / 1000L;
        int currentAccount = profileActivity != null
                ? profileActivity.getCurrentAccount()
                : UserConfig.getSelectedAccount();
        MessagesController mc = MessagesController.getInstance(currentAccount);

        Object mcUser = null;
        if (mc != null) {
            try {
                mcUser = mc.getUser(uid);
            } catch (Throwable ignored) {
            }
        }
        Object ucUser = null;
        try {
            TLRPC.User cur = userConfig.getCurrentUser();
            if (cur != null) ucUser = cur.getUser();
        } catch (Throwable ignored) {
        }

        String formatted = tryFormatLastSeenForUser(currentAccount, mcUser, nowSec);
        if (formatted != null) return formatted;

        if (ucUser != null && ucUser != mcUser) {
            formatted = tryFormatLastSeenForUser(currentAccount, ucUser, nowSec);
            if (formatted != null) return formatted;
        }

        int recordedSec = resolveRecordedOfflineEpoch(currentAccount, nowSec);
        if (recordedSec > 0) {
            String recordedText = LocaleController.formatDateOnline(recordedSec);
            if (recordedText != null && !recordedText.isEmpty()) {
                return recordedText;
            }
        }

        return Translator.get(Keys.UserOffline);
    }

    private static String tryFormatLastSeenForUser(int currentAccount, Object tlUser, long nowSec) {
        if (tlUser == null) return null;
        Object status = MappedReflect.getObject(tlUser, "TLRPC$User", "status");
        if (status == null) return null;

        int expires = MappedReflect.getInt(status, "TLRPC$UserStatus", "expires", 0);
        int action;
        boolean isOnlineClass = false;
        if (ClassLoad.isTlInstance(status, ClassNames.TL_USER_STATUS_OFFLINE, "TL_userStatusOffline")) {
            if (expires > 0) {
                recordOfflineTimestamp(currentAccount, expires);
                action = STATUS_USE_DATE_ONLINE;
            } else {
                action = STATUS_USE_OFFLINE_FALLBACK;
            }
        } else if (ClassLoad.isTlInstance(status, ClassNames.TL_USER_STATUS_ONLINE, "TL_userStatusOnline")) {
            isOnlineClass = true;
            action = (expires > 0 && expires <= nowSec)
                    ? STATUS_USE_DATE_ONLINE
                    : STATUS_USE_OFFLINE_FALLBACK;
        } else {
            action = decideStatusResolution(status.getClass().getSimpleName(), expires, nowSec);
        }

        if (action == STATUS_USE_DATE_ONLINE) {
            String formatted = LocaleController.formatDateOnline(expires);
            if (formatted != null && !formatted.isEmpty()) {
                return formatted;
            }
        } else if (action == STATUS_USE_FORMAT_USER_STATUS
                || (!isOnlineClass && action == STATUS_USE_OFFLINE_FALLBACK)) {
            boolean[] isOnline = new boolean[1];
            String formatted = LocaleController.formatUserStatus(currentAccount, tlUser, isOnline);
            if (!isOnline[0] && formatted != null && !formatted.isEmpty()) {
                return formatted;
            }
        }
        return null;
    }

    static int decideStatusResolution(String statusSimpleName, int expiresSec, long nowSec) {
        if (statusSimpleName == null || statusSimpleName.isEmpty()) {
            return STATUS_USE_OFFLINE_FALLBACK;
        }
        if (statusSimpleName.contains("Offline")) {
            return expiresSec > 0 ? STATUS_USE_DATE_ONLINE : STATUS_USE_OFFLINE_FALLBACK;
        }
        if (statusSimpleName.contains("Online")) {
            return (expiresSec > 0 && expiresSec <= nowSec)
                    ? STATUS_USE_DATE_ONLINE
                    : STATUS_USE_OFFLINE_FALLBACK;
        }
        if (statusSimpleName.contains("Recently")
                || statusSimpleName.contains("LastWeek")
                || statusSimpleName.contains("LastMonth")
                || statusSimpleName.contains("Empty")) {
            return STATUS_USE_FORMAT_USER_STATUS;
        }
        return STATUS_USE_OFFLINE_FALLBACK;
    }
}
