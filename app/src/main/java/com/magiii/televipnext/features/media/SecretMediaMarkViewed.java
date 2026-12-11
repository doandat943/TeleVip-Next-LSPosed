package com.magiii.televipnext.features.media;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.SparseArray;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.application.AndroidUtilities;
import com.magiii.televipnext.application.ApplicationLoaderHook;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.features.ghost.HideSeen;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.settings.ui.UiDialog;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.messenger.MessageObject;
import com.magiii.televipnext.virtuals.messenger.MessagesController;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.tgnet.ConnectionsManager;
import com.magiii.televipnext.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class SecretMediaMarkViewed {

    private static final int OPTION_MARK_SECRET_VIEWED = 8353902;
    private static final String PREFS_NAME = "TeleVipNext_SecretMediaState";
    private static final String KEY_TRACKED = "tracked_keys";
    private static final String KEY_MARKED = "marked_keys";
    private static final int MAX_PERSISTED_KEYS = 500;

    private static boolean isEnable = false;
    private static boolean stateLoaded = false;

    private static final Object STATE_LOCK = new Object();
    private static final LinkedHashSet<String> trackedSecretKeys = new LinkedHashSet<>();
    private static final LinkedHashSet<String> markedViewedKeys = new LinkedHashSet<>();
    private static final Set<Integer> protectedLocalMids = ConcurrentHashMap.newKeySet();

    private static volatile int lastMenuAccount = 0;
    private static volatile long lastMenuDialogId = 0L;
    private static volatile int lastMenuMsgId = 0;
    private static volatile long lastMenuRandomId = 0L;
    private static volatile WeakReference<Object> lastMenuRawMsg = new WeakReference<>(null);

    public static void init() {
        try {
            if (isEnable) return;
            isEnable = true;

            PreventMedia.ensureSecretCleanupHooksInstalled();
            ensureStateLoaded();

            Class<?> chatActivityClass = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY);
            if (chatActivityClass == null) return;

            String fillMenuMethod = Obfuscate.getMethodName("ChatActivity", "fillMessageMenu");
            XposedCompat.hookAllMethods(chatActivityClass, fillMenuMethod, new BaseMethodHook() {
                @Override
                @SuppressWarnings("unchecked")
                protected void afterMethod(MethodHookParam param) {
                    try {
                        if (!isFeatureActive()) return;
                        Object rawMsgObj = extractSelectedMessageObject(param);
                        if (rawMsgObj == null) return;

                        MessageObject messageObject = new MessageObject(rawMsgObj);
                        TLRPC.Message message = messageObject.getMessageOwner();
                        if (message == null || message.get_Message() == null) return;

                        Object rawMsg = message.get_Message();
                        int msgId = message.getId();
                        long dialogId = messageObject.getDialogId();
                        long randomId = getRandomId(rawMsg);
                        int account = UserConfig.getSelectedAccount();
                        boolean out = isOutMessage(rawMsg);
                        boolean emptyMedia = isEmptyMedia(rawMsg);
                        boolean hasTtl = SecretMediaSave.hasSecretTtl(rawMsg);
                        boolean tracked = isTrackedSecretMedia(account, dialogId, msgId);
                        boolean marked = isMarkedViewed(account, dialogId, msgId);

                        if (!isEligibleForMarkViewed(dialogId, msgId, randomId, out, emptyMedia, hasTtl, tracked, marked)) {
                            return;
                        }

                        List<ArrayList<?>> allLists = new ArrayList<>();
                        if (param.args != null) {
                            for (Object arg : param.args) {
                                if (arg instanceof ArrayList) {
                                    allLists.add((ArrayList<?>) arg);
                                }
                            }
                        }
                        if (allLists.size() < 2) return;

                        ArrayList<CharSequence> items = null;
                        ArrayList<Integer> icons = null;
                        ArrayList<Integer> options = null;
                        List<ArrayList<Integer>> intLists = new ArrayList<>();

                        for (ArrayList<?> list : allLists) {
                            Object first = firstNonNull(list);
                            if (first instanceof CharSequence) {
                                if (items == null) items = (ArrayList<CharSequence>) list;
                            } else if (first instanceof Integer) {
                                intLists.add((ArrayList<Integer>) list);
                            }
                        }
                        if (items == null) return;

                        for (ArrayList<Integer> intList : intLists) {
                            if (hasResourceId(intList)) {
                                icons = intList;
                            } else if (options == null) {
                                options = intList;
                            }
                        }
                        if (options == null) {
                            for (ArrayList<Integer> intList : intLists) {
                                if (intList != icons) {
                                    options = intList;
                                    break;
                                }
                            }
                        }
                        if (options == null || options.contains(OPTION_MARK_SECRET_VIEWED)) return;

                        lastMenuAccount = account;
                        lastMenuDialogId = dialogId;
                        lastMenuMsgId = msgId;
                        lastMenuRandomId = randomId;
                        lastMenuRawMsg = new WeakReference<>(rawMsg);

                        items.add(Translator.get(Keys.MarkAsViewed));
                        options.add(OPTION_MARK_SECRET_VIEWED);
                        if (icons != null) {
                            int iconId = resolveViewedIconResId(icons);
                            icons.add(iconId);
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            });

            String processOptionMethod = Obfuscate.getMethodName("ChatActivity", "processSelectedOption");
            XposedCompat.hookAllMethods(chatActivityClass, processOptionMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    try {
                        if (!isFeatureActive()) return;
                        if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Integer)) {
                            return;
                        }
                        if ((Integer) param.args[0] != OPTION_MARK_SECRET_VIEWED) return;

                        param.setResult(null);

                        int account = UserConfig.getSelectedAccount();
                        long dialogId = 0L;
                        int msgId = 0;
                        long randomId = 0L;
                        Object rawMsg = null;

                        try {
                            MessageObject selected = new ChatActivity(param.thisObject).getSelectedObject();
                            if (selected != null && selected.getMessageObject() != null) {
                                TLRPC.Message message = selected.getMessageOwner();
                                if (message != null && message.get_Message() != null) {
                                    rawMsg = message.get_Message();
                                    msgId = message.getId();
                                    dialogId = selected.getDialogId();
                                    randomId = getRandomId(rawMsg);
                                }
                            }
                        } catch (Throwable ignored) {}

                        if (msgId == 0 && lastMenuMsgId != 0) {
                            account = lastMenuAccount;
                            dialogId = lastMenuDialogId;
                            msgId = lastMenuMsgId;
                            randomId = lastMenuRandomId;
                            rawMsg = lastMenuRawMsg.get();
                        }
                        if (msgId == 0) return;

                        handleMarkAsViewedRequest(account, dialogId, msgId, randomId, rawMsg);
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void handleMarkAsViewedRequest(
            int account, long dialogId, int msgId, long randomId, Object rawMsg) {
        File localFile = rawMsg != null ? SecretMediaSave.rememberCachedFile(account, rawMsg) : null;
        if (localFile != null && localFile.exists() && localFile.length() > 0) {
            sendMarkAsViewedRpc(account, dialogId, msgId, randomId);
            return;
        }

        AndroidUtilities.runOnUIThread(() -> {
            Activity activity = Utils.getCurrentActivity();
            if (activity == null || activity.isFinishing()) {
                sendMarkAsViewedRpc(account, dialogId, msgId, randomId);
                return;
            }
            new UiDialog.Builder(activity)
                    .setTitle(Translator.get(Keys.MarkAsViewed))
                    .setMessage(Translator.get(Keys.MarkAsViewedNotDownloadedMsg))
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .setPositiveButton(Translator.get(Keys.MarkAsViewedAnyway),
                            () -> sendMarkAsViewedRpc(account, dialogId, msgId, randomId))
                    .show();
        });
    }

    private static void sendMarkAsViewedRpc(int account, long dialogId, int msgId, long randomId) {
        try {
            protectedLocalMids.add(msgId);

            if (isEncryptedDialog(dialogId) || msgId < 0) {
                if (dialogId == 0L || randomId == 0L) {
                    showToast(Translator.get(Keys.MarkAsViewedFailed));
                    return;
                }
                boolean sent = MessagesController.getInstance(account).markSecretMessageAsRead(dialogId, randomId);
                if (sent) {
                    recordMarkedViewed(account, dialogId, msgId);
                    showToast(Translator.get(Keys.MarkedAsViewed));
                } else {
                    showToast(Translator.get(Keys.MarkAsViewedFailed));
                }
                return;
            }

            Object req = ClassLoad.newTlInstance(ClassNames.TL_MESSAGES_READ_MESSAGE_CONTENTS);
            if (req == null) {
                showToast(Translator.get(Keys.MarkAsViewedFailed));
                return;
            }
            if (!addMessageIdToReadContentsRequest(req, msgId)) {
                showToast(Translator.get(Keys.MarkAsViewedFailed));
                return;
            }

            if (HideSeen.isHideSeenEnabled()) {
                HideSeen.markAllowedReadRequest(req);
            }
            ConnectionsManager.getInstance(account).sendRequest(req, RequestDelegate.run((response, error) -> {
                if (error == null) {
                    try {
                        Class<?> affectedCls = ClassLoad.getClass(ClassNames.TL_MESSAGES_AFFECTED);
                        if (response != null && affectedCls != null && affectedCls.isInstance(response)) {
                            TLRPC.TL_messages_affectedMessages res = new TLRPC.TL_messages_affectedMessages(response);
                            MessagesController.getInstance(account).processNewDifferenceParams(-1, res.getPts(), -1, res.getPtsCount());
                        }
                    } catch (Throwable ignored) {}
                    recordMarkedViewed(account, dialogId, msgId);
                    showToast(Translator.get(Keys.MarkedAsViewed));
                } else {
                    showToast(Translator.get(Keys.MarkAsViewedFailed));
                }
            }));
        } catch (Throwable t) {
            Logger.e(t);
            showToast(Translator.get(Keys.MarkAsViewedFailed));
        }
    }

    @SuppressWarnings("unchecked")
    private static boolean addMessageIdToReadContentsRequest(Object req, int msgId) {
        try {
            Class<?> cls = req.getClass();
            String idField = Obfuscate.getFieldName("TLRPC$TL_messages_readMessageContents", "id");
            Field f = ReflectHelper.findFieldIfExists(cls, idField);
            if (f == null && !"id".equals(idField)) {
                f = ReflectHelper.findFieldIfExists(cls, "id");
            }
            if (f == null) {
                for (Field cand : cls.getDeclaredFields()) {
                    if (!Modifier.isStatic(cand.getModifiers()) && ArrayList.class.isAssignableFrom(cand.getType())) {
                        f = cand;
                        break;
                    }
                }
            }
            if (f == null) return false;
            f.setAccessible(true);
            ArrayList<Integer> list = (ArrayList<Integer>) f.get(req);
            if (list == null) {
                list = new ArrayList<>();
                f.set(req, list);
            }
            list.add(msgId);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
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
        protectedLocalMids.add(msgId);
        String key = buildKey(account, dialogId, msgId);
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
        if (protectedLocalMids.isEmpty()) return false;
        ArrayList<?> midList = findMidArrayList(thisObj, args);
        if (midList == null || midList.isEmpty()) return false;
        boolean removedAny = false;
        Iterator<?> it = midList.iterator();
        while (it.hasNext()) {
            Object item = it.next();
            if (item instanceof Integer && protectedLocalMids.contains(item)) {
                it.remove();
                removedAny = true;
            }
        }
        return removedAny && midList.isEmpty();
    }

    /**
     * Filters any locally protected message IDs out of a {@code createTaskForSecretMedia}
     * {@link SparseArray} argument ({@code time -> ArrayList<Integer>}).
     *
     * @return {@code true} if all entries became empty and the cleanup call should be skipped.
     */
    static boolean filterProtectedSparseArray(Object[] args) {
        if (protectedLocalMids.isEmpty() || args == null) return false;
        SparseArray<?> sparse = null;
        for (Object arg : args) {
            if (arg instanceof SparseArray) {
                sparse = (SparseArray<?>) arg;
                break;
            }
        }
        if (sparse == null || sparse.size() == 0) return false;
        boolean removedAny = false;
        for (int i = sparse.size() - 1; i >= 0; i--) {
            Object val = sparse.valueAt(i);
            if (!(val instanceof ArrayList)) continue;
            ArrayList<?> mids = (ArrayList<?>) val;
            Iterator<?> it = mids.iterator();
            while (it.hasNext()) {
                Object item = it.next();
                if (item instanceof Integer && protectedLocalMids.contains(item)) {
                    it.remove();
                    removedAny = true;
                }
            }
            if (mids.isEmpty()) {
                sparse.removeAt(i);
            }
        }
        return removedAny && sparse.size() == 0;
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
            try {
                for (Field f : thisObj.getClass().getDeclaredFields()) {
                    if (!Modifier.isStatic(f.getModifiers()) && ArrayList.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        Object v = f.get(thisObj);
                        if (v instanceof ArrayList) {
                            return (ArrayList<?>) v;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static boolean isFeatureActive() {
        return (ConfigManager.preventMedia != null && ConfigManager.preventMedia.isEnable())
                || (ConfigManager.secretMediaSave != null && ConfigManager.secretMediaSave.isEnable());
    }

    private static boolean isOutMessage(Object rawMsg) {
        if (rawMsg == null) return false;
        try {
            String outField = Obfuscate.getFieldName("TLRPC$Message", "out");
            if (ReflectHelper.findFieldIfExists(rawMsg.getClass(), outField) != null) {
                return ReflectHelper.getBooleanField(rawMsg, outField);
            }
            if (!"out".equals(outField) && ReflectHelper.findFieldIfExists(rawMsg.getClass(), "out") != null) {
                return ReflectHelper.getBooleanField(rawMsg, "out");
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean isEmptyMedia(Object rawMsg) {
        if (rawMsg == null) return true;
        try {
            String mediaField = Obfuscate.getFieldName("TLRPC$Message", "media");
            Object media = null;
            if (ReflectHelper.findFieldIfExists(rawMsg.getClass(), mediaField) != null) {
                media = ReflectHelper.getObjectField(rawMsg, mediaField);
            } else if (!"media".equals(mediaField) && ReflectHelper.findFieldIfExists(rawMsg.getClass(), "media") != null) {
                media = ReflectHelper.getObjectField(rawMsg, "media");
            }
            if (media == null) return true;
            return ClassLoad.isTlInstance(media, ClassNames.TLRPC_MESSAGE_MEDIA_EMPTY, "TL_messageMediaEmpty");
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static long getRandomId(Object rawMsg) {
        if (rawMsg == null) return 0L;
        try {
            String field = Obfuscate.getFieldName("TLRPC$Message", "random_id");
            if (ReflectHelper.findFieldIfExists(rawMsg.getClass(), field) != null) {
                return ReflectHelper.getLongField(rawMsg, field);
            }
            if (!"random_id".equals(field) && ReflectHelper.findFieldIfExists(rawMsg.getClass(), "random_id") != null) {
                return ReflectHelper.getLongField(rawMsg, "random_id");
            }
        } catch (Throwable ignored) {}
        return 0L;
    }

    private static Object extractSelectedMessageObject(BaseMethodHook.MethodHookParam param) {
        try {
            Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT);
            if (param.args != null && msgObjCls != null) {
                for (Object arg : param.args) {
                    if (arg != null && msgObjCls.isInstance(arg)) {
                        return arg;
                    }
                }
            }
            if (param.thisObject != null) {
                MessageObject selected = new ChatActivity(param.thisObject).getSelectedObject();
                if (selected != null && selected.getMessageObject() != null) {
                    return selected.getMessageObject();
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static Object firstNonNull(List<?> list) {
        if (list == null) return null;
        for (Object o : list) {
            if (o != null) return o;
        }
        return null;
    }

    private static boolean hasResourceId(List<Integer> list) {
        for (Integer v : list) {
            if (v != null && v >= 0x01000000) return true;
        }
        return false;
    }

    private static int resolveViewedIconResId(List<Integer> existingIcons) {
        int id = SettingsIconResolver.resolveDrawableId("msg_seen", "msg_markread", "msg_select", "msg_info");
        if (id != 0) return id;
        for (Integer existing : existingIcons) {
            if (existing != null && existing >= 0x01000000) {
                return existing;
            }
        }
        return 0;
    }

    private static void showToast(String message) {
        if (message == null || message.isEmpty()) return;
        AndroidUtilities.runOnUIThread(() -> {
            try {
                Context ctx = Utils.getCurrentActivity();
                if (ctx == null) ctx = ApplicationLoaderHook.getApplicationContext();
                if (ctx != null) {
                    Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show();
                }
            } catch (Throwable ignored) {}
        });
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
                Context ctx = ApplicationLoaderHook.getApplicationContext();
                if (ctx == null) return;
                stateLoaded = true;
                SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                loadKeysInto(prefs.getString(KEY_TRACKED, ""), trackedSecretKeys, false);
                loadKeysInto(prefs.getString(KEY_MARKED, ""), markedViewedKeys, true);
            } catch (Throwable ignored) {}
        }
    }

    private static void loadKeysInto(String raw, LinkedHashSet<String> target, boolean addProtectedMids) {
        if (raw == null || raw.isEmpty()) return;
        for (String line : raw.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            target.add(trimmed);
            if (addProtectedMids) {
                Integer mid = parseMsgIdFromKey(trimmed);
                if (mid != null && mid != 0) {
                    protectedLocalMids.add(mid);
                }
            }
        }
        trimSet(target, MAX_PERSISTED_KEYS);
    }

    private static void saveKeySetAsync(String prefKey, LinkedHashSet<String> set) {
        try {
            Context ctx = ApplicationLoaderHook.getApplicationContext();
            if (ctx == null) return;
            StringBuilder sb = new StringBuilder();
            for (String s : set) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(s);
            }
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(prefKey, sb.toString())
                    .apply();
        } catch (Throwable ignored) {}
    }

    static void addProtectedMidForTest(int msgId) {
        protectedLocalMids.add(msgId);
    }

    static void resetStateForTest() {
        synchronized (STATE_LOCK) {
            stateLoaded = true;
            trackedSecretKeys.clear();
            markedViewedKeys.clear();
            protectedLocalMids.clear();
        }
    }
}
