package com.magiii.televipnext.features.ui.profile;

import android.text.TextUtils;
import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.classes.TlClassDispatch;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.ghost.GhostPolicy;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.actionbar.SimpleTextView;
import com.magiii.televipnext.telegram.virtuals.messenger.LocaleController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.telegram.virtuals.ui.ProfileActivity;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.pipelines.UpdateArrayPipeline;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Flicker-free Last Seen status handler:
 * <ul>
 *     <li><b>Own status (Hide Online):</b> intercepts {@code ProfileActivity#updateOnlineTextView}
 *     <i>before</i> {@code setTextAnimated} runs (writing {@code ProfileActivity#profileStatusText}
 *     directly) and hooks {@code LocaleController#formatUserStatus} so Telegram never flashes
 *     {@code "online"} or runs conflicting crossfade/color resets. Classic {@code SimpleTextView[]}
 *     builds without {@code updateOnlineTextView} fall back to synchronous post-update patching.</li>
 *     <li><b>Other users (Observed Last Seen):</b> passively records activity from incoming
 *     {@code MessagesController#processUpdateArray} packets (online/offline transitions, typing,
 *     new/edited messages) and fills hidden Last Seen statuses ({@code recently}, {@code within a
 *     week}, {@code within a month}, {@code long time ago}) with the locally observed timestamp
 *     inside Telegram's own {@code LocaleController#formatUserStatus}.</li>
 * </ul>
 */
public class EditOnlineTextView {
    public static boolean isEnable = false;

    static final int STATUS_USE_DATE_ONLINE = 1;
    static final int STATUS_USE_FORMAT_USER_STATUS = 2;
    static final int STATUS_USE_OFFLINE_FALLBACK = 3;

    private static final String PREF_LAST_OFFLINE_PREFIX = "hideOnlineLastOfflineSec_";
    private static final ThreadLocal<Boolean> IN_FORMAT = new ThreadLocal<>();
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

    public static boolean isObservedLastSeenEnabled() {
        if (ConfigManager.observedLastSeen != null) {
            return ConfigManager.observedLastSeen.isEnable();
        }
        return !ConfigPreferences.contains(Keys.ObservedLastSeen)
                || ConfigPreferences.getBoolean(Keys.ObservedLastSeen);
    }

    static String formatObservedInline(String formattedLastSeen) {
        if (formattedLastSeen == null || formattedLastSeen.isEmpty()) return null;
        return formattedLastSeen + " (~)";
    }

    public static void init() {
        try {
            if (isEnable) return;
            isEnable = true;
            installProfileHooks();
            installFormatUserStatusHooks();
            installProcessUpdatesObserver();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void installProfileHooks() {
        Class<?> profileClass = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY);
        if (profileClass == null) return;

        Method updOnline = MappedReflect.probeInstanceMethod(
                profileClass, "ProfileActivity", "updateOnlineTextView");
        if (updOnline == null) {
            updOnline = MappedReflect.probeInstanceMethod(
                    profileClass, "ProfileActivity", "updateOnlineTextView", boolean.class);
        }
        Field statusTextField = MappedReflect.resolveField(
                profileClass, "ProfileActivity", "profileStatusText");

        if (updOnline != null && statusTextField != null) {
            // Modern AnimatedClickableSmallTextView builds: rewrite profileStatusText BEFORE
            // updateOnlineTextView runs setTextAnimated, eliminating double-animation flicker.
            final Field targetField = statusTextField;
            HMethod.hookMethod(updOnline, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    applyOwnStatusBeforeUpdateOnline(param.thisObject, targetField);
                }
            });
            return;
        }

        // Classic SimpleTextView[] builds (no updateOnlineTextView / AnimatedTextView)
        Method updData = MappedReflect.resolveMethod(
                profileClass, "ProfileActivity", "updateProfileData", boolean.class);
        if (updData != null) {
            HMethod.hookMethod(updData, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    applyClassicProfileFallback(param.thisObject);
                }
            });
        }
    }

    private static void installFormatUserStatusHooks() {
        List<Method> formatMethods = LocaleController.getFormatUserStatusMethods();
        if (formatMethods.isEmpty()) return;

        BaseMethodHook hook = new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (Boolean.TRUE.equals(IN_FORMAT.get())) return;
                if (!GhostPolicy.shouldHideOnlineStatus()) return;
                if (param.args == null || param.args.length < 4 || param.args[1] == null) return;
                if (!(param.args[0] instanceof Integer)) return;
                int account = (Integer) param.args[0];
                Object tlUser = param.args[1];
                long uid = MappedReflect.getLong(tlUser, "TLRPC$User", "id", 0L);
                if (uid <= 0L) return;

                UserConfig uc = UserConfig.getInstance(account);
                long selfId = uc != null ? uc.getClientUserId() : 0L;
                if (uid != selfId) return;

                IN_FORMAT.set(Boolean.TRUE);
                try {
                    String target = resolveOwnOfflineStatusText(account, uc, tlUser, uid);
                    if (target != null && !target.isEmpty()) {
                        if (param.args[2] instanceof boolean[] && ((boolean[]) param.args[2]).length > 0) {
                            ((boolean[]) param.args[2])[0] = false;
                        }
                        if (param.args[3] instanceof boolean[] && ((boolean[]) param.args[3]).length > 0) {
                            ((boolean[]) param.args[3])[0] = false;
                        }
                        param.setResult(target);
                    }
                } finally {
                    IN_FORMAT.remove();
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                if (Boolean.TRUE.equals(IN_FORMAT.get())) return;
                if (!isObservedLastSeenEnabled()) return;
                if (param.args == null || param.args.length < 4 || param.args[1] == null) return;
                if (!(param.args[0] instanceof Integer)) return;

                int account = (Integer) param.args[0];
                Object tlUser = param.args[1];
                long uid = MappedReflect.getLong(tlUser, "TLRPC$User", "id", 0L);
                if (uid <= 0L || isExcludedOtherUser(tlUser, uid)) return;

                UserConfig uc = UserConfig.getInstance(account);
                long selfId = uc != null ? uc.getClientUserId() : 0L;
                if (uid == selfId) return;

                boolean online = param.args[2] instanceof boolean[]
                        && ((boolean[]) param.args[2]).length > 0
                        && ((boolean[]) param.args[2])[0];
                long nowSec = System.currentTimeMillis() / 1000L;
                Object status = MappedReflect.getObject(tlUser, "TLRPC$User", "status");
                int expires = status != null
                        ? MappedReflect.getInt(status, "TLRPC$UserStatus", "expires", 0)
                        : 0;

                if (online) {
                    ObservedLastSeenStore.record(uid, (int) nowSec, ObservedLastSeenStore.SOURCE_ONLINE, nowSec);
                    return;
                }
                if (expires > 0) {
                    ObservedLastSeenStore.record(
                            uid, (int) Math.min((long) expires, nowSec), ObservedLastSeenStore.SOURCE_OFFLINE, nowSec);
                    return;
                }
                if (!ObservedLastSeenStore.isHiddenStatusBucket(expires)) {
                    return;
                }
                int observedSec = ObservedLastSeenStore.getObservedEpochForStatus(uid, expires, nowSec);
                if (observedSec <= 0) return;

                IN_FORMAT.set(Boolean.TRUE);
                try {
                    String formatted = LocaleController.formatDateOnline(observedSec);
                    String inline = formatObservedInline(formatted);
                    if (inline != null) {
                        param.setResult(inline);
                    }
                } finally {
                    IN_FORMAT.remove();
                }
            }
        };

        for (Method m : formatMethods) {
            HMethod.hookMethod(m, hook);
        }
    }

    private enum UpdateKind {
        USER_STATUS,
        USER_TYPING,
        CHAT_USER_TYPING,
        CHANNEL_USER_TYPING,
        EDIT_MESSAGE,
        EDIT_CHANNEL_MESSAGE,
        NEW_MESSAGE,
        NEW_CHANNEL_MESSAGE
    }

    private static final TlClassDispatch<UpdateKind> UPDATE_DISPATCH = TlClassDispatch.<UpdateKind>builder()
            .add(ClassNames.TL_UPDATE_USER_STATUS, "TL_updateUserStatus", UpdateKind.USER_STATUS)
            .add(ClassNames.TL_UPDATE_USER_TYPING, "TL_updateUserTyping", UpdateKind.USER_TYPING)
            .add(ClassNames.TL_UPDATE_CHAT_USER_TYPING, "TL_updateChatUserTyping", UpdateKind.CHAT_USER_TYPING)
            .add(ClassNames.TL_UPDATE_CHANNEL_USER_TYPING, "TL_updateChannelUserTyping", UpdateKind.CHANNEL_USER_TYPING)
            .add(ClassNames.TL_UPDATE_EDIT_MESSAGE, "TL_updateEditMessage", UpdateKind.EDIT_MESSAGE)
            .add(ClassNames.TL_UPDATE_EDIT_CHANNEL_MESSAGE, "TL_updateEditChannelMessage", UpdateKind.EDIT_CHANNEL_MESSAGE)
            .add(ClassNames.TL_UPDATE_NEW_MESSAGE, "TL_updateNewMessage", UpdateKind.NEW_MESSAGE)
            .add(ClassNames.TL_UPDATE_NEW_CHANNEL_MESSAGE, "TL_updateNewChannelMessage", UpdateKind.NEW_CHANNEL_MESSAGE)
            .build();

    private static void installProcessUpdatesObserver() {
        UpdateArrayPipeline.registerAfter("observed_last_seen", UpdateArrayPipeline.PRIORITY_OBSERVED_LAST_SEEN, ctx -> {
            if (!isObservedLastSeenEnabled()) return;
            try {
                int account = ctx.getAccount();
                UserConfig uc = UserConfig.getInstance(account);
                long selfId = uc != null ? uc.getClientUserId() : 0L;
                MessagesController mc = ctx.messagesController != null
                        ? new MessagesController(ctx.messagesController)
                        : MessagesController.getInstance(account);
                long nowSec = System.currentTimeMillis() / 1000L;

                List<?> updates = ctx.getUpdatesAsList();
                if (updates != null) {
                    observeUpdates(updates, mc, selfId, nowSec);
                }
                List<?> users = ctx.getUsers();
                if (users != null) {
                    observeUsers(users, selfId, nowSec);
                }
            } catch (Throwable ignored) {
            }
        });
    }

    private static void observeUpdates(List<?> updates, MessagesController mc, long selfId, long nowSec) {
        for (int i = 0, n = updates.size(); i < n; i++) {
            Object upd = updates.get(i);
            UpdateKind kind = UPDATE_DISPATCH.classify(upd);
            if (kind == null) continue;

            switch (kind) {
                case USER_STATUS: {
                    long uid = MappedReflect.getLong(upd, "TL_updateUserStatus", "user_id", 0L);
                    if (uid > 0L && uid != selfId && !isCachedUserExcluded(mc, uid)) {
                        Object st = MappedReflect.getObject(upd, "TL_updateUserStatus", "status");
                        recordFromStatusObject(uid, st, nowSec);
                    }
                    break;
                }
                case USER_TYPING: {
                    long uid = MappedReflect.getLong(upd, "TL_updateUserTyping", "user_id", 0L);
                    if (uid > 0L && uid != selfId && !isCachedUserExcluded(mc, uid)) {
                        ObservedLastSeenStore.record(uid, (int) nowSec, ObservedLastSeenStore.SOURCE_TYPING, nowSec);
                    }
                    break;
                }
                case CHAT_USER_TYPING: {
                    Object peer = MappedReflect.getObject(upd, "TL_updateChatUserTyping", "from_id");
                    long uid = extractPeerUserId(peer);
                    if (uid > 0L && uid != selfId && !isCachedUserExcluded(mc, uid)) {
                        ObservedLastSeenStore.record(uid, (int) nowSec, ObservedLastSeenStore.SOURCE_TYPING, nowSec);
                    }
                    break;
                }
                case CHANNEL_USER_TYPING: {
                    Object peer = MappedReflect.getObject(upd, "TL_updateChannelUserTyping", "from_id");
                    long uid = extractPeerUserId(peer);
                    if (uid > 0L && uid != selfId && !isCachedUserExcluded(mc, uid)) {
                        ObservedLastSeenStore.record(uid, (int) nowSec, ObservedLastSeenStore.SOURCE_TYPING, nowSec);
                    }
                    break;
                }
                case EDIT_MESSAGE:
                case EDIT_CHANNEL_MESSAGE:
                case NEW_MESSAGE:
                case NEW_CHANNEL_MESSAGE: {
                    boolean isEdit = kind == UpdateKind.EDIT_MESSAGE || kind == UpdateKind.EDIT_CHANNEL_MESSAGE;
                    String key = kind == UpdateKind.EDIT_MESSAGE
                            ? "TL_update$TL_updateEditMessage"
                            : kind == UpdateKind.EDIT_CHANNEL_MESSAGE
                            ? "TL_update$TL_updateEditChannelMessage"
                            : kind == UpdateKind.NEW_MESSAGE
                            ? "TL_update$TL_updateNewMessage"
                            : "TL_update$TL_updateNewChannelMessage";
                    Object msg = MappedReflect.getObject(upd, key, "message");
                    if (msg != null && !MappedReflect.getBoolean(msg, "TLRPC$Message", "out", false)) {
                        long senderUid = extractPeerUserId(MappedReflect.getObject(msg, "TLRPC$Message", "from_id"));
                        if (senderUid <= 0L) {
                            senderUid = extractPeerUserId(MappedReflect.getObject(msg, "TLRPC$Message", "peer_id"));
                        }
                        if (senderUid > 0L && senderUid != selfId && !isCachedUserExcluded(mc, senderUid)) {
                            int msgDate = isEdit
                                    ? (int) nowSec
                                    : MappedReflect.getInt(msg, "TLRPC$Message", "date", (int) nowSec);
                            int ts = msgDate > 0 ? (int) Math.min((long) msgDate, nowSec) : (int) nowSec;
                            ObservedLastSeenStore.record(senderUid, ts, ObservedLastSeenStore.SOURCE_MESSAGE, nowSec);
                        }
                    }
                    break;
                }
            }
        }
    }

    private static void observeUsers(List<?> users, long selfId, long nowSec) {
        for (int i = 0, n = users.size(); i < n; i++) {
            Object u = users.get(i);
            if (u == null) continue;
            long uid = MappedReflect.getLong(u, "TLRPC$User", "id", 0L);
            if (uid <= 0L || uid == selfId || isExcludedOtherUser(u, uid)) continue;
            Object st = MappedReflect.getObject(u, "TLRPC$User", "status");
            recordFromStatusObject(uid, st, nowSec);
        }
    }

    private static void recordFromStatusObject(long uid, Object status, long nowSec) {
        if (status == null) return;
        int expires = MappedReflect.getInt(status, "TLRPC$UserStatus", "expires", 0);
        if (ClassLoad.isTlInstance(status, ClassNames.TL_USER_STATUS_ONLINE, "TL_userStatusOnline")) {
            if (expires > nowSec) {
                ObservedLastSeenStore.record(uid, (int) nowSec, ObservedLastSeenStore.SOURCE_ONLINE, nowSec);
            } else if (expires > 0) {
                ObservedLastSeenStore.record(uid, expires, ObservedLastSeenStore.SOURCE_OFFLINE, nowSec);
            }
        } else if (ClassLoad.isTlInstance(status, ClassNames.TL_USER_STATUS_OFFLINE, "TL_userStatusOffline")) {
            if (expires > 0) {
                ObservedLastSeenStore.record(
                        uid, (int) Math.min((long) expires, nowSec), ObservedLastSeenStore.SOURCE_OFFLINE, nowSec);
            }
        }
    }

    private static long extractPeerUserId(Object peer) {
        if (peer == null) return 0L;
        return MappedReflect.getLong(peer, "TLRPC$Peer", "user_id", 0L);
    }

    private static boolean isExcludedOtherUser(Object tlUser, long uid) {
        if (ObservedLastSeenStore.isTelegramServiceUserId(uid)) return true;
        if (tlUser == null) return false;
        return MappedReflect.getBoolean(tlUser, "TLRPC$User", "bot", false)
                || MappedReflect.getBoolean(tlUser, "TLRPC$User", "deleted", false)
                || MappedReflect.getBoolean(tlUser, "TLRPC$User", "support", false)
                || MappedReflect.getBoolean(tlUser, "TLRPC$User", "self", false);
    }

    private static boolean isCachedUserExcluded(MessagesController mc, long uid) {
        if (ObservedLastSeenStore.isTelegramServiceUserId(uid)) return true;
        if (mc == null) return false;
        try {
            Object u = mc.getUser(uid);
            return u != null && isExcludedOtherUser(u, uid);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean shouldRewriteProfileStatus(CharSequence current, String targetText) {
        return current != null
                && current.length() > 0
                && targetText != null
                && !targetText.isEmpty()
                && !targetText.contentEquals(current);
    }

    private static void applyOwnStatusBeforeUpdateOnline(Object profileObj, Field statusTextField) {
        if (profileObj == null || !GhostPolicy.shouldHideOnlineStatus()) return;
        try {
            Object current = statusTextField.get(profileObj);
            CharSequence currentCs = current instanceof CharSequence ? (CharSequence) current : null;
            // Guard premature createView() -> updateOnlineTextView() calls before updateProfileData()
            // populates profileStatusText; writing a non-null string mid-createView triggers needLayout()
            // before fork-specific views (Nekogram/Plus/Nullgram/Nagram) are constructed.
            if (currentCs == null || currentCs.length() == 0) return;

            ProfileActivity pa = new ProfileActivity(profileObj);
            long uid = pa.getUserId();
            UserConfig uc = pa.getUserConfig();
            if (uid == 0L || uc == null || uid != uc.getClientUserId()) return;

            String targetText = resolveOwnOfflineStatusText(pa.getCurrentAccount(), uc, null, uid);
            if (shouldRewriteProfileStatus(currentCs, targetText)) {
                statusTextField.set(profileObj, targetText);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void applyClassicProfileFallback(Object profileObj) {
        if (profileObj == null || !GhostPolicy.shouldHideOnlineStatus()) return;
        try {
            ProfileActivity pa = new ProfileActivity(profileObj);
            long uid = pa.getUserId();
            UserConfig uc = pa.getUserConfig();
            if (uid == 0L || uc == null || uid != uc.getClientUserId()) return;

            Object[] slots = pa.getOnlineTextView();
            if (slots == null || slots.length == 0) return;

            String targetText = resolveOwnOfflineStatusText(pa.getCurrentAccount(), uc, null, uid);
            if (targetText == null || targetText.isEmpty()) return;

            for (Object slot : slots) {
                if (slot == null) continue;
                SimpleTextView stv = new SimpleTextView(slot);
                View view = stv.getSimpleTextView();
                if (view == null) continue;
                CharSequence cur = null;
                try {
                    cur = stv.getText();
                } catch (Throwable ignored) {
                }
                if (!TextUtils.equals(cur, targetText)) {
                    stv.setText(targetText);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static String resolveOwnOfflineStatusText(
            int currentAccount, UserConfig userConfig, Object directUser, long uid) {
        long nowSec = System.currentTimeMillis() / 1000L;
        String formatted = tryFormatLastSeenForUser(currentAccount, directUser, nowSec);
        if (formatted != null) return formatted;

        MessagesController mc = MessagesController.getInstance(currentAccount);
        Object mcUser = null;
        if (mc != null) {
            try {
                mcUser = mc.getUser(uid);
            } catch (Throwable ignored) {
            }
        }
        if (mcUser != null && mcUser != directUser) {
            formatted = tryFormatLastSeenForUser(currentAccount, mcUser, nowSec);
            if (formatted != null) return formatted;
        }

        Object ucUser = null;
        if (userConfig != null) {
            try {
                TLRPC.User cur = userConfig.getCurrentUser();
                if (cur != null) ucUser = cur.getUser();
            } catch (Throwable ignored) {
            }
        }
        if (ucUser != null && ucUser != mcUser && ucUser != directUser) {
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
            boolean alreadyInFormat = Boolean.TRUE.equals(IN_FORMAT.get());
            IN_FORMAT.set(Boolean.TRUE);
            String formatted;
            try {
                formatted = LocaleController.formatUserStatus(currentAccount, tlUser, isOnline);
            } finally {
                if (!alreadyInFormat) {
                    IN_FORMAT.remove();
                }
            }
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
