package com.magiii.televipnext.features.media;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.SparseArray;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.features.ghost.GhostRpcClassifier;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
public class SecretMediaMarkViewed {

    public static final int OPTION_MARK_SECRET_VIEWED = 8353902;
    private static final String PREFS_NAME = "TeleVipNext_SecretMediaState";
    private static final String KEY_TRACKED = "tracked_keys";
    private static final String KEY_MARKED = "marked_keys";
    private static final int MAX_PERSISTED_KEYS = 500;

    private static volatile boolean isEnable = false;
    private static volatile boolean stateLoaded = false;

    private static final Object INIT_LOCK = new Object();
    private static final Object STATE_LOCK = new Object();
    private static final Object MISSING_FIELD = new Object();
    private static final java.util.Map<Class<?>, Field[]> MS_FIELD_CACHE = new ConcurrentHashMap<>();
    private static final java.util.Map<Class<?>, Object> UNIQUE_LONG_FIELD_CACHE = new ConcurrentHashMap<>();
    private static final java.util.Map<Class<?>, Object> ARRAY_LIST_FIELD_CACHE = new ConcurrentHashMap<>();
    private static final LinkedHashSet<String> trackedSecretKeys = new LinkedHashSet<>();
    private static final LinkedHashSet<String> markedViewedKeys = new LinkedHashSet<>();
    private static final Set<String> protectedLocalKeys = ConcurrentHashMap.newKeySet();

    public static void init() {
        try {
            if (!isEnable) {
                synchronized (INIT_LOCK) {
                    if (!isEnable) {
                        ensureStateLoaded();
                        isEnable = true;
                    }
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static boolean isEligibleForMessage(Object rawMsgObj, int account) {
        if (!KeepDisappearingMedia.isEnabled() || rawMsgObj == null) return false;
        MessageObject messageObject = new MessageObject(rawMsgObj);
        TLRPC.Message message = messageObject.getMessageOwner();
        if (message == null || message.get_Message() == null) return false;

        Object rawMsg = message.get_Message();
        int msgId = message.getId();
        long dialogId = messageObject.getDialogId();
        long randomId = getRandomId(rawMsg);
        boolean out = SecretMediaSave.isOutMessage(rawMsg);
        boolean emptyMedia = isEmptyMedia(rawMsg);
        boolean hasTtl = SecretMediaSave.hasSecretTtl(rawMsg);
        boolean tracked = isTrackedSecretMedia(account, dialogId, msgId);
        boolean marked = isMarkedViewed(account, dialogId, msgId);
        return isEligibleForMarkViewed(dialogId, msgId, randomId, out, emptyMedia, hasTtl, tracked, marked);
    }

    public static void executeMarkAsViewed(Object rawMsgObj, int account) {
        if (!KeepDisappearingMedia.isEnabled() || rawMsgObj == null) return;
        MessageObject messageObject = new MessageObject(rawMsgObj);
        TLRPC.Message message = messageObject.getMessageOwner();
        if (message == null || message.get_Message() == null) return;

        Object rawMsg = message.get_Message();
        int msgId = message.getId();
        if (msgId == 0) return;
        long dialogId = messageObject.getDialogId();
        long randomId = getRandomId(rawMsg);
        handleMarkAsViewedRequest(account, dialogId, msgId, randomId, rawMsg, rawMsgObj);
    }

    private static void handleMarkAsViewedRequest(
            int account, long dialogId, int msgId, long randomId, Object rawMsg, Object rawMsgObj) {
        File localFile = rawMsg != null ? SecretMediaSave.rememberCachedFile(account, dialogId, rawMsg) : null;
        if (localFile != null && localFile.exists() && localFile.length() > 0) {
            sendMarkAsViewedRpc(account, dialogId, msgId, randomId, rawMsgObj);
            return;
        }

        MainThread.post(() -> {
            Activity activity = Utils.getCurrentActivity();
            if (!canShowConfirmationDialog(
                    activity != null,
                    activity != null && activity.isFinishing(),
                    activity != null && activity.isDestroyed())) {
                AndroidHelpers.showToast(null, Translator.get(Keys.MarkAsViewedFailed));
                return;
            }
            new UiDialog.Builder(activity)
                    .setTitle(Translator.get(Keys.MarkAsViewed))
                    .setMessage(Translator.get(Keys.MarkAsViewedNotDownloadedMsg))
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .setPositiveButton(Translator.get(Keys.MarkAsViewedAnyway),
                            () -> sendMarkAsViewedRpc(account, dialogId, msgId, randomId, rawMsgObj))
                    .show();
        });
    }

    static boolean canShowConfirmationDialog(boolean hasActivity, boolean isFinishing, boolean isDestroyed) {
        return hasActivity && !isFinishing && !isDestroyed;
    }

    private static void sendMarkAsViewedRpc(
            int account, long dialogId, int msgId, long randomId, Object rawMsgObj) {
        MainThread.post(() -> {
            String key = buildKey(account, dialogId, msgId);
            boolean addedProtection = false;
            try {
                if ((isEncryptedDialog(dialogId) || msgId < 0) && (dialogId == 0L || randomId == 0L)) {
                    AndroidHelpers.showToast(null, Translator.get(Keys.MarkAsViewedFailed));
                    return;
                }
                addedProtection = protectedLocalKeys.add(key);
                boolean sent;
                GhostRpcClassifier.setAllowContentReadOnCurrentThread(true);
                try {
                    sent = MessagesController.getInstance(account).markMessageContentAsRead(rawMsgObj);
                } finally {
                    GhostRpcClassifier.setAllowContentReadOnCurrentThread(false);
                }
                if (sent) {
                    recordMarkedViewed(account, dialogId, msgId);
                    AndroidHelpers.showToast(null, Translator.get(Keys.MarkedAsViewed));
                } else {
                    if (addedProtection && !isMarkedViewed(account, dialogId, msgId)) {
                        protectedLocalKeys.remove(key);
                    }
                    AndroidHelpers.showToast(null, Translator.get(Keys.MarkAsViewedFailed));
                }
            } catch (Throwable t) {
                if (addedProtection && !isMarkedViewed(account, dialogId, msgId)) {
                    protectedLocalKeys.remove(key);
                }
                Logger.e(t);
                AndroidHelpers.showToast(null, Translator.get(Keys.MarkAsViewedFailed));
            }
        });
    }

    public static void trackSecretMedia(int account, long dialogId, int msgId) {
        if (msgId == 0) return;
        ensureStateLoaded();
        String key = buildKey(account, dialogId, msgId);
        synchronized (STATE_LOCK) {
            if (trackedSecretKeys.add(key)) {
                trimSet(trackedSecretKeys, MAX_PERSISTED_KEYS);
                saveKeySetAsync(KEY_TRACKED, trackedSecretKeys);
            }
        }
    }

    static boolean isTrackedSecretMedia(int account, long dialogId, int msgId) {
        if (msgId == 0) return false;
        ensureStateLoaded();
        synchronized (STATE_LOCK) {
            return trackedSecretKeys.contains(buildKey(account, dialogId, msgId));
        }
    }

    static void recordMarkedViewed(int account, long dialogId, int msgId) {
        if (msgId == 0) return;
        ensureStateLoaded();
        String key = buildKey(account, dialogId, msgId);
        protectedLocalKeys.add(key);
        synchronized (STATE_LOCK) {
            if (markedViewedKeys.add(key)) {
                trimSet(markedViewedKeys, MAX_PERSISTED_KEYS);
                saveKeySetAsync(KEY_MARKED, markedViewedKeys);
            }
        }
    }

    static boolean isMarkedViewed(int account, long dialogId, int msgId) {
        if (msgId == 0) return false;
        ensureStateLoaded();
        synchronized (STATE_LOCK) {
            return markedViewedKeys.contains(buildKey(account, dialogId, msgId));
        }
    }

    static boolean isEligibleForMarkViewed(
            long dialogId,
            int msgId,
            long randomId,
            boolean out,
            boolean emptyMedia,
            boolean hasSecretTtl,
            boolean trackedSecret,
            boolean alreadyMarkedViewed) {
        if (out || emptyMedia || alreadyMarkedViewed) return false;
        if (!hasSecretTtl && !trackedSecret) return false;
        if (isEncryptedDialog(dialogId) || msgId < 0) {
            return dialogId != 0L && randomId != 0L;
        }
        return msgId > 0;
    }

    static boolean isEncryptedDialog(long dialogId) {
        return (dialogId & 0x4000000000000000L) != 0L && (dialogId & 0x8000000000000000L) == 0L;
    }

    /**
     * Filters any locally protected (manually marked-as-viewed) message IDs out of an
     * {@code emptyMessagesMedia} argument list or R8-extracted Runnable's {@link ArrayList} field.
     *
     * @return {@code true} if all message IDs were protected and the cleanup call should be skipped.
     */
    static boolean filterProtectedMids(Object thisObj, Object[] args) {
        if (protectedLocalKeys.isEmpty()) return false;
        ArrayList<?> midList = findMidArrayList(thisObj, args);
        if (midList == null || midList.isEmpty()) return false;
        long dialogId = extractDialogId(thisObj, args);
        if (dialogId == 0L) return false;
        int account = extractAccount(thisObj);
        boolean removedAny = removeProtectedFromList(account, dialogId, midList);
        return removedAny && midList.isEmpty();
    }

    /**
     * Filters any locally protected message IDs out of a {@code createTaskForSecretMedia}
     * {@link SparseArray} argument ({@code time -> ArrayList<Integer>}).
     *
     * @return {@code true} if all entries became empty and the cleanup call should be skipped.
     */
    static boolean filterProtectedSparseArray(Object thisObj, Object[] args) {
        if (protectedLocalKeys.isEmpty() || args == null) return false;
        long dialogId = extractDialogId(thisObj, args);
        if (dialogId == 0L) return false;
        SparseArray<?> sparse = null;
        for (Object arg : args) {
            if (arg instanceof SparseArray) {
                sparse = (SparseArray<?>) arg;
                break;
            }
        }
        if (sparse == null || sparse.size() == 0) return false;
        int account = extractAccount(thisObj);
        boolean removedAny = false;
        for (int i = sparse.size() - 1; i >= 0; i--) {
            Object val = sparse.valueAt(i);
            if (!(val instanceof ArrayList)) continue;
            ArrayList<?> mids = (ArrayList<?>) val;
            if (removeProtectedFromList(account, dialogId, mids)) {
                removedAny = true;
            }
            if (mids.isEmpty()) {
                sparse.removeAt(i);
            }
        }
        return removedAny && sparse.size() == 0;
    }

    private static boolean removeProtectedFromList(int account, long dialogId, ArrayList<?> mids) {
        boolean removedAny = false;
        Iterator<?> it = mids.iterator();
        while (it.hasNext()) {
            Object item = it.next();
            if (item instanceof Integer
                    && protectedLocalKeys.contains(buildKey(account, dialogId, (Integer) item))) {
                it.remove();
                removedAny = true;
            }
        }
        return removedAny;
    }

    private static int extractAccount(Object thisObj) {
        int acc = MessagesStorage.resolveAccountFromController(thisObj);
        if (acc >= 0) return acc;
        if (thisObj != null) {
            Class<?> cls = thisObj.getClass();
            Field[] msFields = MS_FIELD_CACHE.get(cls);
            if (msFields == null) {
                Class<?> msCls = ClassLoad.getClass(ClassNames.MESSAGES_STORAGE);
                if (msCls != null) {
                    ArrayList<Field> found = new ArrayList<>();
                    for (Field f : cls.getDeclaredFields()) {
                        if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                        if (msCls.isAssignableFrom(f.getType())) {
                            f.setAccessible(true);
                            found.add(f);
                        }
                    }
                    msFields = found.toArray(new Field[0]);
                    MS_FIELD_CACHE.put(cls, msFields);
                } else {
                    msFields = new Field[0];
                }
            }
            try {
                for (Field f : msFields) {
                    int nested = MessagesStorage.resolveAccountFromController(f.get(thisObj));
                    if (nested >= 0) return nested;
                }
            } catch (Throwable ignored) {}
        }
        try {
            return Math.max(0, UserConfig.getSelectedAccount());
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static long extractDialogId(Object thisObj, Object[] args) {
        if (args != null) {
            for (Object arg : args) {
                if (arg instanceof Long) {
                    long v = (Long) arg;
                    if (v != 0L) return v;
                }
            }
        }
        if (thisObj != null) {
            Class<?> cls = thisObj.getClass();
            Object cached = UNIQUE_LONG_FIELD_CACHE.get(cls);
            if (cached == null) {
                Field uniqueLong = null;
                int count = 0;
                for (Field f : cls.getDeclaredFields()) {
                    if (!Modifier.isStatic(f.getModifiers()) && f.getType() == long.class) {
                        uniqueLong = f;
                        count++;
                        if (count > 1) {
                            uniqueLong = null;
                            break;
                        }
                    }
                }
                if (count == 1 && uniqueLong != null) {
                    uniqueLong.setAccessible(true);
                    cached = uniqueLong;
                } else {
                    cached = MISSING_FIELD;
                }
                UNIQUE_LONG_FIELD_CACHE.put(cls, cached);
            }
            if (cached instanceof Field) {
                try {
                    return ((Field) cached).getLong(thisObj);
                } catch (Throwable ignored) {}
            }
        }
        return 0L;
    }

    private static ArrayList<?> findMidArrayList(Object thisObj, Object[] args) {
        if (args != null) {
            for (Object arg : args) {
                if (arg instanceof ArrayList) {
                    return (ArrayList<?>) arg;
                }
            }
        }
        if (thisObj != null) {
            Class<?> cls = thisObj.getClass();
            Object cached = ARRAY_LIST_FIELD_CACHE.get(cls);
            if (cached == null) {
                Field found = null;
                for (Field f : cls.getDeclaredFields()) {
                    if (!Modifier.isStatic(f.getModifiers()) && ArrayList.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        found = f;
                        break;
                    }
                }
                cached = found != null ? found : MISSING_FIELD;
                ARRAY_LIST_FIELD_CACHE.put(cls, cached);
            }
            if (cached instanceof Field) {
                try {
                    Object v = ((Field) cached).get(thisObj);
                    if (v instanceof ArrayList) {
                        return (ArrayList<?>) v;
                    }
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    private static boolean isEmptyMedia(Object rawMsg) {
        if (rawMsg == null) return true;
        Object media = MappedReflect.getObject(rawMsg, "TLRPC$Message", "media");
        if (media == null) return true;
        return ClassLoad.isTlInstance(media, ClassNames.TLRPC_MESSAGE_MEDIA_EMPTY, "TL_messageMediaEmpty");
    }

    private static long getRandomId(Object rawMsg) {
        return rawMsg != null ? MappedReflect.getLong(rawMsg, "TLRPC$Message", "random_id", 0L) : 0L;
    }

    private static String buildKey(int account, long dialogId, int msgId) {
        return account + ":" + dialogId + ":" + msgId;
    }

    static Integer parseMsgIdFromKey(String key) {
        if (key == null) return null;
        int last = key.lastIndexOf(':');
        if (last < 0 || last >= key.length() - 1) return null;
        try {
            return Integer.parseInt(key.substring(last + 1));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static void trimSet(LinkedHashSet<String> set, int max) {
        while (set.size() > max) {
            Iterator<String> it = set.iterator();
            if (!it.hasNext()) break;
            it.next();
            it.remove();
        }
    }

    private static void ensureStateLoaded() {
        if (stateLoaded) return;
        synchronized (STATE_LOCK) {
            if (stateLoaded) return;
            try {
                Context ctx = HostApplicationContext.getApplicationContext();
                if (ctx == null) return;
                SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                loadKeysInto(prefs.getString(KEY_TRACKED, ""), trackedSecretKeys, false);
                loadKeysInto(prefs.getString(KEY_MARKED, ""), markedViewedKeys, true);
                stateLoaded = true;
            } catch (Throwable ignored) {}
        }
    }

    private static void loadKeysInto(String raw, LinkedHashSet<String> target, boolean addProtectedKeys) {
        if (raw == null || raw.isEmpty()) return;
        for (String line : raw.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            target.add(trimmed);
            if (addProtectedKeys && isValidScopedKey(trimmed)) {
                protectedLocalKeys.add(trimmed);
            }
        }
        trimSet(target, MAX_PERSISTED_KEYS);
    }

    private static boolean isValidScopedKey(String key) {
        int first = key.indexOf(':');
        int last = key.lastIndexOf(':');
        Integer mid = parseMsgIdFromKey(key);
        return first > 0 && last > first && mid != null && mid != 0;
    }

    private static void saveKeySetAsync(String prefKey, LinkedHashSet<String> set) {
        final String[] snapshot = set.toArray(new String[0]);
        Runnable persist = () -> {
            try {
                Context ctx = HostApplicationContext.getApplicationContext();
                if (ctx == null) return;
                StringBuilder sb = new StringBuilder(snapshot.length * 16);
                for (int i = 0; i < snapshot.length; i++) {
                    if (i > 0) sb.append('\n');
                    sb.append(snapshot[i]);
                }
                ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putString(prefKey, sb.toString())
                        .apply();
            } catch (Throwable ignored) {}
        };
        try {
            com.magiii.televipnext.core.utils.ModuleStorage.ioPool().execute(persist);
        } catch (Throwable ignored) {
            persist.run();
        }
    }

    static void addProtectedKeyForTest(int account, long dialogId, int msgId) {
        protectedLocalKeys.add(buildKey(account, dialogId, msgId));
    }

    static void resetStateForTest() {
        synchronized (STATE_LOCK) {
            stateLoaded = true;
            trackedSecretKeys.clear();
            markedViewedKeys.clear();
            protectedLocalKeys.clear();
        }
    }
}
