package com.magiii.televipnext.features.hiddenchats;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.ghost.GhostPeerResolver;
import com.magiii.televipnext.features.menus.PopupMenuStyler;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.pipelines.NotificationsPipeline;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.sheets.HiddenChatsSheet;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;
import com.magiii.televipnext.xposed.pipelines.ActiveDialogsTracker;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.magiii.televipnext.core.utils.MainThread;
/**
 * 4-layer Hidden Chats Vault engine across all 21 Telegram clients:
 * <ol>
 *     <li><b>Layer 1 (Chat List &amp; Folders)</b>: Filters {@code DialogsActivity#getDialogsArray}
 *         (Main, Archive, all Folders, Forward list without mutating {@code dialogs_dict} or SQLite)
 *         and propagates drag-reorder swaps cleanly.</li>
 *     <li><b>Layer 2 (Search &amp; Share Sheets)</b>: Blocks {@code DialogsSearchAdapter#putRecentSearch},
 *         scrubs hidden chats from {@code DialogsSearchAdapter#getItemCount} (keeping {@code searchResult}
 *         and {@code searchResultNames} in lockstep + {@code SearchAdapterHelper} lists), and scrubs
 *         {@code ShareDialogsAdapter} / {@code ShareSearchAdapter#getItemCount}.</li>
 *     <li><b>Layer 3 (Notifications)</b>: Intercepts {@code NotificationsController#processNewMessages}
 *         and {@code #showOrUpdateNotification} ({@code pushMessages} cold-boot scrub) with 3 modes:
 *         Suppress (default, safely counts down {@code CountDownLatch}), Masked (anonymous local alert),
 *         or Normal. Calls {@code removeNotificationsForDialog} immediately when hiding a chat.</li>
 *     <li><b>Layer 4 (UX &amp; Discreet Triggers)</b>: {@code DialogsActivity} ActionMode ({@code -127}),
 *         {@code ChatActivity} 3-dot ({@code -126} Hide/Unhide), discreet long-press triggers on
 *         Search ({@code -47}) and Top Bar Title, plus {@code FLAG_SECURE} on open hidden chats.</li>
 * </ol>
 */
public final class HiddenChatsHooks {

    // Reserved signed-byte menu IDs (-128..-2) for R8 byte-narrowed ActionBarMenuItem$Item.id
    public static final int ID_CHAT_MENU_HIDE_CHAT = -126;
    public static final int ID_DIALOGS_HIDE_CHAT = -127;

    private static final int SEARCH_BUTTON_TAG = -47;
    private static final int TAG_ACTION_MODE_HIDE_INJECTED = 0x54564843;
    private static final int TAG_TRIGGER_ATTACHED = 0x54564854;
    private static final String MASKED_CHANNEL_ID = "televipnext_hidden_masked";
    private static final int MASKED_NOTIF_ID = 94387;

    private static final Object INIT_LOCK = new Object();
    private static volatile boolean initialized = false;
    private static final HiddenChatsTapDetector TITLE_TAP_DETECTOR = new HiddenChatsTapDetector();

    private static final Set<Class<?>> HOOKED_DIALOGS_CLICK_CLASSES = Collections.synchronizedSet(new HashSet<>());
    private static final ThreadLocal<Boolean> BYPASS_FILTER = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IN_MOVE_DIALOGS = new ThreadLocal<>();
    private static final ThreadLocal<ArrayList<?>> MOVE_ORIG_LIST = new ThreadLocal<>();
    private static final ThreadLocal<ArrayList<?>> MOVE_FILTERED_LIST = new ThreadLocal<>();
    private static final ThreadLocal<List<Object>> MOVE_FILTERED_SNAPSHOT = new ThreadLocal<>();

    private HiddenChatsHooks() {}

    public static void init() {
        if (initialized) return;
        synchronized (INIT_LOCK) {
            if (initialized) return;
            initialized = true;
            try {
                installLayer1ChatListHooks();
                installLayer2SearchAndShareHooks();
                installLayer3NotificationHooks();
                installLayer4UiAndTriggerHooks();
                attachTriggersToLiveDialogs();
                HiddenChatsWifiMonitor.syncRegistration(HostApplicationContext.getApplicationContext());
            } catch (Throwable t) {
                initialized = false;
                Logger.e(t);
            }
        }
    }

    public static void cancelMaskedNotifications(Context ctx) {
        Context c = ctx != null ? ctx : HostApplicationContext.getApplicationContext();
        if (c == null) return;
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(MASKED_NOTIF_ID);
        } catch (Throwable ignored) {}
    }

    public static void removeTelegramNotificationsForDialog(int account, long dialogId) {
        if (dialogId == 0L) return;
        try {
            Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATIONS_CONTROLLER, Utils.classLoader, false);
            if (ncCls == null) return;
            Method getInst = ReflectHelper.findMethodExactIfExists(ncCls,
                    Obfuscate.getMethodName("NotificationsController", "getInstance"), int.class);
            if (getInst == null) {
                getInst = ReflectHelper.findMethodExactIfExists(ncCls, "getInstance", int.class);
            }
            if (getInst == null) {
                for (Method m : ncCls.getDeclaredMethods()) {
                    if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == ncCls
                            && m.getParameterTypes().length == 1 && m.getParameterTypes()[0] == int.class) {
                        getInst = m;
                        break;
                    }
                }
            }
            if (getInst == null) return;
            getInst.setAccessible(true);
            Object ncObj = getInst.invoke(null, account);
            if (ncObj == null) return;

            String rmName = Obfuscate.getMethodName("NotificationsController", "removeNotificationsForDialog");
            Method rm = ReflectHelper.findMethodExactIfExists(ncCls, rmName, long.class);
            if (rm == null && !"removeNotificationsForDialog".equals(rmName)) {
                rm = ReflectHelper.findMethodExactIfExists(ncCls, "removeNotificationsForDialog", long.class);
            }
            if (rm != null) {
                rm.setAccessible(true);
                rm.invoke(ncObj, dialogId);
            }
        } catch (Throwable ignored) {}
    }

    private static void attachTriggersToLiveDialogs() {
        List<Object> live = ActiveDialogsTracker.getLiveDialogs();
        if (live.isEmpty()) return;
        MainThread.post(() -> {
            for (Object da : live) {
                if (da != null) {
                    try {
                        attachDiscreetTriggers(da);
                    } catch (Throwable ignored) {}
                }
            }
        });
    }

    public static void refreshVisibleDialogsLists() {
        MainThread.post(() -> {
            List<Object> list = ActiveDialogsTracker.getLiveDialogs();
            for (Object da : list) {
                if (da == null) continue;
                try {
                    // Trigger adapter update via updateVisibleRows / notifyDataSetChanged on any RecyclerView adapters
                    notifyAdaptersInDialogsActivity(da);
                } catch (Throwable ignored) {}
            }
        });
    }

    // -------------------------------------------------------------------------
    // Layer 1: Chat List & Folders (DialogsActivity#getDialogsArray)
    // -------------------------------------------------------------------------

    private static void installLayer1ChatListHooks() {
        Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
        if (dialogsCls == null) return;

        String getDialogsName = Obfuscate.getMethodName("DialogsActivity", "getDialogsArray");
        Method m = ReflectHelper.findMethodExactIfExists(
                dialogsCls, getDialogsName, int.class, int.class, int.class, boolean.class);
        if (m == null && !"getDialogsArray".equals(getDialogsName)) {
            m = ReflectHelper.findMethodExactIfExists(
                    dialogsCls, "getDialogsArray", int.class, int.class, int.class, boolean.class);
        }
        if (m == null) return;

        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (Boolean.TRUE.equals(BYPASS_FILTER.get()) || !HiddenChatsConfig.isEnabled()) return;
                Object res = param.getResult();
                if (!(res instanceof ArrayList<?>)) return;
                ArrayList<?> orig = (ArrayList<?>) res;
                if (orig.isEmpty()) return;

                int acc = (param.args != null && param.args.length > 0 && param.args[0] instanceof Integer)
                        ? (Integer) param.args[0] : UserConfig.getSelectedAccount();
                if (!HiddenChatsConfig.hasAnyHiddenInAccount(acc)) return;

                boolean foundHidden = false;
                for (int i = 0; i < orig.size(); i++) {
                    long did = extractDialogIdFromObject(orig.get(i));
                    if (did != 0L && HiddenChatsConfig.isHidden(acc, did)) {
                        foundHidden = true;
                        break;
                    }
                }
                if (!foundHidden) return;

                ArrayList<Object> filtered = new ArrayList<>(orig.size());
                for (int i = 0; i < orig.size(); i++) {
                    Object item = orig.get(i);
                    long did = extractDialogIdFromObject(item);
                    if (did == 0L || !HiddenChatsConfig.isHidden(acc, did)) {
                        filtered.add(item);
                    }
                }
                param.setResult(filtered);
                if (Boolean.TRUE.equals(IN_MOVE_DIALOGS.get()) && MOVE_ORIG_LIST.get() == null) {
                    MOVE_ORIG_LIST.set(orig);
                    MOVE_FILTERED_LIST.set(filtered);
                    MOVE_FILTERED_SNAPSHOT.set(new ArrayList<>(filtered));
                }
            }
        });

        // Propagate pinned drag-reorder swaps from filtered copy back to Telegram's backing dialogs ArrayList
        Class<?> moveOwnerCls = ClassLoad.getClass(ClassNames.DIALOGS_MOVE_OWNER, Utils.classLoader, false);
        String moveName = Obfuscate.getMethodName("DialogsMoveOwner", "moveDialogs");
        if (moveOwnerCls != null && moveName != null && !moveName.isEmpty()) {
            XposedCompat.hookAllMethods(moveOwnerCls, moveName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!HiddenChatsConfig.isEnabled()) return;
                    IN_MOVE_DIALOGS.set(Boolean.TRUE);
                    MOVE_ORIG_LIST.remove();
                    MOVE_FILTERED_LIST.remove();
                    MOVE_FILTERED_SNAPSHOT.remove();
                }

                @Override
                @SuppressWarnings({"unchecked", "rawtypes"})
                protected void afterMethod(MethodHookParam param) {
                    ArrayList orig = MOVE_ORIG_LIST.get();
                    ArrayList filtered = MOVE_FILTERED_LIST.get();
                    List<Object> before = MOVE_FILTERED_SNAPSHOT.get();
                    IN_MOVE_DIALOGS.remove();
                    MOVE_ORIG_LIST.remove();
                    MOVE_FILTERED_LIST.remove();
                    MOVE_FILTERED_SNAPSHOT.remove();
                    if (orig == null || filtered == null || before == null || filtered.size() != before.size()) {
                        return;
                    }
                    try {
                        java.util.IdentityHashMap<Object, Boolean> visibleSet =
                                new java.util.IdentityHashMap<>(before.size());
                        for (Object o : before) {
                            if (o != null) visibleSet.put(o, Boolean.TRUE);
                        }
                        List<Integer> origSlots = new ArrayList<>(before.size());
                        for (int i = 0; i < orig.size(); i++) {
                            Object item = orig.get(i);
                            if (item != null && visibleSet.containsKey(item)) {
                                origSlots.add(i);
                            }
                        }
                        if (origSlots.size() == filtered.size()) {
                            for (int i = 0; i < filtered.size(); i++) {
                                orig.set(origSlots.get(i), filtered.get(i));
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            });
        }
    }

    // -------------------------------------------------------------------------
    // Layer 2: Search & Share Sheets (DialogsSearchAdapter, SearchAdapterHelper, ShareAlert)
    // -------------------------------------------------------------------------

    private static void installLayer2SearchAndShareHooks() {
        // 2a. DialogsSearchAdapter: block putRecentSearch + scrub getItemCount
        Class<?> dsaCls = ClassLoad.getClass(ClassNames.DIALOGS_SEARCH_ADAPTER, Utils.classLoader, false);
        if (dsaCls != null) {
            String putRecentName = Obfuscate.getMethodName("DialogsSearchAdapter", "putRecentSearch");
            if (putRecentName != null && !putRecentName.isEmpty()) {
                XposedCompat.hookAllMethods(dsaCls, putRecentName, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!HiddenChatsConfig.isEnabled() || param.args == null || param.args.length < 1) return;
                        if (param.args[0] instanceof Long) {
                            long did = (Long) param.args[0];
                            int acc = resolveAccountFromObj(param.thisObject);
                            if (HiddenChatsConfig.isHidden(acc, did)) {
                                param.setResult(null);
                            }
                        }
                    }
                });
            }

            String dsaCountName = Obfuscate.getMethodName("DialogsSearchAdapter", "getItemCount");
            Method dsaCountM = ReflectHelper.findMethodInHierarchy(dsaCls, dsaCountName);
            if (dsaCountM != null && dsaCountM.getParameterTypes().length == 0) {
                HMethod.hookMethod(dsaCountM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!HiddenChatsConfig.isEnabled() || param.thisObject == null) return;
                        int acc = resolveAccountFromObj(param.thisObject);
                        if (!HiddenChatsConfig.hasAnyHiddenInAccount(acc)) return;
                        scrubDialogsSearchAdapter(param.thisObject, acc);
                    }
                });
            }
        }

        // 2b. ShareDialogsAdapter & ShareSearchAdapter#getItemCount
        hookShareAdapterScrub(ClassNames.SHARE_DIALOGS_ADAPTER, "ShareDialogsAdapter");
        hookShareAdapterScrub(ClassNames.SHARE_SEARCH_ADAPTER, "ShareSearchAdapter");
    }

    private static int resolveShareAdapterAccount(Object adapterObj) {
        int acc = resolveAccountFieldOrNegOne(adapterObj);
        if (acc >= 0) return acc;
        Object shareAlert = resolveEnclosingInstance(adapterObj, ClassNames.SHARE_ALERT);
        acc = resolveAccountFieldOrNegOne(shareAlert);
        return acc >= 0 ? acc : UserConfig.getSelectedAccount();
    }

    private static void hookShareAdapterScrub(String className, String key) {
        Class<?> cls = ClassLoad.getClass(className, Utils.classLoader, false);
        if (cls == null) return;
        String countName = Obfuscate.getMethodName(key, "getItemCount");
        Method m = ReflectHelper.findMethodInHierarchy(cls, countName);
        if (m == null || m.getParameterTypes().length != 0) return;
        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!HiddenChatsConfig.isEnabled() || param.thisObject == null) return;
                int acc = resolveShareAdapterAccount(param.thisObject);
                if (!HiddenChatsConfig.hasAnyHiddenInAccount(acc)) return;
                scrubAllArrayListsOfObject(param.thisObject, acc);
            }
        });
    }

    private static void scrubDialogsSearchAdapter(Object adapterObj, int acc) {
        try {
            // 1. Lockstep scrub of searchResult + searchResultNames
            String srName = Obfuscate.getFieldName("DialogsSearchAdapter", "searchResult");
            String srnName = Obfuscate.getFieldName("DialogsSearchAdapter", "searchResultNames");
            Field srFld = ReflectHelper.findFieldIfExists(adapterObj.getClass(), srName);
            Field srnFld = ReflectHelper.findFieldIfExists(adapterObj.getClass(), srnName);
            List<?> srList = (srFld != null) ? safeReadList(adapterObj, srFld) : null;
            List<?> srnList = (srnFld != null) ? safeReadList(adapterObj, srnFld) : null;

            if (srList != null && !srList.isEmpty()) {
                for (int i = srList.size() - 1; i >= 0; i--) {
                    long did = extractDialogIdFromObject(srList.get(i));
                    if (did != 0L && HiddenChatsConfig.isHidden(acc, did)) {
                        srList.remove(i);
                        if (srnList != null && i < srnList.size()) {
                            srnList.remove(i);
                        }
                    }
                }
            }

            // 2. Scrub other ArrayList fields, LongSparseArray maps, and SearchAdapterHelper
            Class<?> sahCls = ClassLoad.getClass(ClassNames.SEARCH_ADAPTER_HELPER, Utils.classLoader, false);
            Class<?> lsaCls = ClassLoad.getClass(ClassNames.LONG_SPARES_ARRAY, Utils.classLoader, false);
            for (Field f : adapterObj.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (f.equals(srFld) || f.equals(srnFld)) continue;
                if (ArrayList.class.isAssignableFrom(f.getType())) {
                    scrubListInPlace(safeReadList(adapterObj, f), acc);
                } else if (isLongSparseArrayField(f.getType(), lsaCls)) {
                    f.setAccessible(true);
                    scrubLongSparseArray(f.get(adapterObj), acc);
                } else if (sahCls != null && sahCls.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    Object sahObj = f.get(adapterObj);
                    if (sahObj != null) {
                        scrubAllArrayListsOfObject(sahObj, acc);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void scrubAllArrayListsOfObject(Object obj, int acc) {
        if (obj == null) return;
        Class<?> lsaCls = ClassLoad.getClass(ClassNames.LONG_SPARES_ARRAY, Utils.classLoader, false);
        for (Class<?> c = obj.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                // Handle ArrayList, LongSparseArray, and Nekogram R8-erased Object fields holding ArrayList
                if (ArrayList.class.isAssignableFrom(f.getType()) || f.getType() == Object.class) {
                    try {
                        f.setAccessible(true);
                        Object val = f.get(obj);
                        if (val instanceof ArrayList<?>) {
                            scrubListInPlace((ArrayList<?>) val, acc);
                        } else if (val != null && isLongSparseArrayField(val.getClass(), lsaCls)) {
                            scrubLongSparseArray(val, acc);
                        }
                    } catch (Throwable ignored) {}
                } else if (isLongSparseArrayField(f.getType(), lsaCls)) {
                    try {
                        f.setAccessible(true);
                        scrubLongSparseArray(f.get(obj), acc);
                    } catch (Throwable ignored) {}
                }
            }
        }
    }

    private static boolean isLongSparseArrayField(Class<?> type, Class<?> lsaCls) {
        if (type == null) return false;
        if (android.util.LongSparseArray.class.isAssignableFrom(type)) return true;
        return lsaCls != null && lsaCls.isAssignableFrom(type);
    }

    static void scrubLongSparseArray(Object mapObj, int acc) {
        if (mapObj == null) return;
        if (mapObj instanceof android.util.LongSparseArray<?>) {
            android.util.LongSparseArray<?> arr = (android.util.LongSparseArray<?>) mapObj;
            for (int i = arr.size() - 1; i >= 0; i--) {
                long key = arr.keyAt(i);
                long valDid = extractDialogIdFromObject(arr.valueAt(i));
                if ((key != 0L && HiddenChatsConfig.isHidden(acc, key))
                        || (valDid != 0L && HiddenChatsConfig.isHidden(acc, valDid))) {
                    arr.remove(key);
                }
            }
            return;
        }
        com.magiii.televipnext.telegram.virtuals.androidx.LongSparseArray lsa =
                new com.magiii.televipnext.telegram.virtuals.androidx.LongSparseArray(mapObj);
        int size = lsa.size();
        if (size <= 0) return;
        for (int i = size - 1; i >= 0; i--) {
            long key = lsa.keyAt(i);
            long valDid = extractDialogIdFromObject(lsa.valueAt(i));
            if ((key != 0L && HiddenChatsConfig.isHidden(acc, key))
                    || (valDid != 0L && HiddenChatsConfig.isHidden(acc, valDid))) {
                lsa.remove(key);
            }
        }
    }

    private static void scrubListInPlace(List<?> list, int acc) {
        if (list == null || list.isEmpty()) return;
        for (int i = list.size() - 1; i >= 0; i--) {
            long did = extractDialogIdFromObject(list.get(i));
            if (did != 0L && HiddenChatsConfig.isHidden(acc, did)) {
                list.remove(i);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Layer 3: Notifications (Suppress / Masked / Normal + Cold-Boot Scrub)
    // -------------------------------------------------------------------------

    private static void installLayer3NotificationHooks() {
        // 3a. processNewMessages via NotificationsPipeline
        NotificationsPipeline.registerFilter(
                "hidden_chats",
                NotificationsPipeline.PRIORITY_HIDDEN_CHATS,
                ctx -> {
                    HiddenChatsConfig.State cfg = HiddenChatsConfig.load();
                    if (!cfg.enabled || !cfg.hasPinConfigured()
                            || cfg.notificationMode == HiddenChatsConfig.NOTIF_NORMAL) {
                        return;
                    }
                    final int acc = ctx.account;
                    if (!HiddenChatsConfig.hasAnyHiddenInAccount(acc)) return;

                    int removed = ctx.dropCompletely(mo -> {
                        long did = mo != null ? new MessageObject(mo).getDialogId() : 0L;
                        return did != 0L && HiddenChatsConfig.isHidden(acc, did);
                    });
                    if (removed > 0 && cfg.notificationMode == HiddenChatsConfig.NOTIF_MASKED) {
                        postMaskedNotification();
                    }
                });

        Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATIONS_CONTROLLER, Utils.classLoader, false);
        if (ncCls == null) return;

        // 3b. showOrUpdateNotification: scrub pending notification queues/dicts on cold boot / FCM wake
        String showName = Obfuscate.getMethodName("NotificationsController", "showOrUpdateNotification");
        if (showName != null && !showName.isEmpty()) {
            XposedCompat.hookAllMethods(ncCls, showName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    HiddenChatsConfig.State cfg = HiddenChatsConfig.load();
                    if (!cfg.enabled || !cfg.hasPinConfigured()
                            || cfg.notificationMode == HiddenChatsConfig.NOTIF_NORMAL
                            || param.thisObject == null) {
                        return;
                    }
                    int acc = MessagesStorage.resolveAccountFromController(param.thisObject);
                    if (acc < 0) acc = UserConfig.getSelectedAccount();
                    if (!HiddenChatsConfig.hasAnyHiddenInAccount(acc)) return;

                    Class<?> moCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
                    int removed = scrubNotificationQueues(param.thisObject, acc, moCls);
                    if (removed > 0 && cfg.notificationMode == HiddenChatsConfig.NOTIF_MASKED) {
                        postMaskedNotification();
                    }
                }
            });
        }
    }

    static int scrubNotificationQueues(Object notifCtrl, int acc, Class<?> moCls) {
        if (notifCtrl == null || moCls == null) return 0;
        int removed = 0;
        for (Class<?> c = notifCtrl.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                try {
                    f.setAccessible(true);
                    Object val = f.get(notifCtrl);
                    if (val == null) continue;
                    if (val instanceof List<?>) {
                        removed += scrubMessageObjectList((List<?>) val, acc, moCls);
                    } else if (val.getClass().getName().endsWith("LongSparseArray")) {
                        removed += scrubLongSparseArray(val, acc, moCls);
                    }
                } catch (Throwable ignored) {}
            }
        }
        return removed;
    }

    private static int scrubMessageObjectList(List<?> list, int acc, Class<?> moCls) {
        if (list == null || list.isEmpty()) return 0;
        int removed = 0;
        for (int i = list.size() - 1; i >= 0; i--) {
            Object mo = list.get(i);
            if (mo == null || !moCls.isInstance(mo)) continue;
            long did = new MessageObject(mo).getDialogId();
            if (did != 0L && HiddenChatsConfig.isHidden(acc, did)) {
                list.remove(i);
                removed++;
            }
        }
        return removed;
    }

    private static int scrubLongSparseArray(Object lsa, int acc, Class<?> moCls) {
        int removed = 0;
        try {
            Method sizeM = ReflectHelper.findMethodInHierarchy(lsa.getClass(), "size");
            Method valAtM = ReflectHelper.findMethodInHierarchy(lsa.getClass(), "valueAt", int.class);
            Method rmAtM = ReflectHelper.findMethodInHierarchy(lsa.getClass(), "removeAt", int.class);
            if (sizeM == null || valAtM == null || rmAtM == null) return 0;
            sizeM.setAccessible(true);
            valAtM.setAccessible(true);
            rmAtM.setAccessible(true);
            Object szObj = sizeM.invoke(lsa);
            if (!(szObj instanceof Integer)) return 0;
            int size = (Integer) szObj;
            for (int i = size - 1; i >= 0; i--) {
                Object elem = valAtM.invoke(lsa, i);
                if (elem == null) continue;
                if (moCls.isInstance(elem)) {
                    long did = new MessageObject(elem).getDialogId();
                    if (did != 0L && HiddenChatsConfig.isHidden(acc, did)) {
                        rmAtM.invoke(lsa, i);
                        removed++;
                    }
                } else if (elem instanceof List<?>) {
                    removed += scrubMessageObjectList((List<?>) elem, acc, moCls);
                }
            }
        } catch (Throwable ignored) {}
        return removed;
    }

    private static void postMaskedNotification() {
        Context ctx = HostApplicationContext.getApplicationContext();
        if (ctx == null) return;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel ch = new NotificationChannel(
                    MASKED_CHANNEL_ID,
                    Translator.get(Keys.HiddenChatsNotifMasked),
                    NotificationManager.IMPORTANCE_DEFAULT);
            nm.createNotificationChannel(ch);
            Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(ctx.getPackageName());
            PendingIntent pi = launch != null
                    ? PendingIntent.getActivity(ctx, 0, launch,
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
                    : null;

            Notification.Builder b = new Notification.Builder(ctx, MASKED_CHANNEL_ID);
            b.setSmallIcon(android.R.drawable.ic_dialog_email)
                    .setContentTitle(Translator.get(Keys.HiddenChatsMaskedTitle))
                    .setContentText(Translator.get(Keys.HiddenChatsMaskedBody))
                    .setAutoCancel(true);
            if (pi != null) b.setContentIntent(pi);
            nm.notify(MASKED_NOTIF_ID, b.build());
        } catch (Throwable ignored) {}
    }

    // -------------------------------------------------------------------------
    // Layer 4: DialogsActivity ActionMode (-127), ChatActivity 3-dot (-126),
    //          Discreet Search/Title Long-Press Triggers & FLAG_SECURE on Open Chats
    // -------------------------------------------------------------------------

    private static void installLayer4UiAndTriggerHooks() {
        Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
        if (dialogsCls != null) {
            // 4a. Attach discreet long-press triggers on DialogsActivity#createView
            String daCreateName = Obfuscate.getMethodName("DialogsActivity", "createView");
            Method daCreate = ReflectHelper.findMethodExactIfExists(dialogsCls, daCreateName, Context.class);
            if (daCreate != null) {
                HMethod.hookMethod(daCreate, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        ActiveDialogsTracker.recordDialogs(param.thisObject);
                        attachDiscreetTriggers(param.thisObject);
                    }
                });
            }
            com.magiii.televipnext.features.ui.chatlist.ChatListHooks.ensureHiddenChatsTitleTriggerHook();

            // 4b. Inject "Hide Chat" (-127) into DialogsActivity ActionMode menu
            String createAmName = Obfuscate.getMethodName("DialogsActivity", "createActionMode");
            if (createAmName != null && !createAmName.isEmpty()) {
                XposedCompat.hookAllMethods(dialogsCls, createAmName, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        injectDialogsActionModeHideItem(param.thisObject);
                    }
                });
            }
        }

        // 4c. ChatActivity early gate (onFragmentCreate / createView) + 3-dot (-126) + FLAG_SECURE
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls != null) {
            String onCreateName = Obfuscate.getMethodName("BaseFragment", "onFragmentCreate");
            Method onCreateM = ReflectHelper.findMethodInHierarchy(chatCls, onCreateName);
            if (onCreateM == null && !"onFragmentCreate".equals(onCreateName)) {
                onCreateM = ReflectHelper.findMethodInHierarchy(chatCls, "onFragmentCreate");
            }
            if (onCreateM != null && onCreateM.getParameterCount() == 0 && onCreateM.getReturnType() == boolean.class) {
                HMethod.hookMethod(onCreateM, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        try {
                            if (!Boolean.TRUE.equals(param.getResult())) return;
                            ChatActivity chat = new ChatActivity(param.thisObject);
                            long did = chat.getDialogId();
                            int acc = chat.getCurrentAccount();
                            if (did != 0L && HiddenChatsConfig.isHidden(acc, did)
                                    && HiddenChatsConfig.load().hasPinConfigured()
                                    && !HiddenChatsSession.isRealUnlocked()) {
                                param.setResult(Boolean.FALSE);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }

            String chatCreateName = Obfuscate.getMethodName("ChatActivity", "createView");
            Method chatCreate = ReflectHelper.findMethodInHierarchy(chatCls, chatCreateName, Context.class);
            if (chatCreate != null) {
                HMethod.hookMethod(chatCreate, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        try {
                            ChatActivity chat = new ChatActivity(param.thisObject);
                            long did = chat.getDialogId();
                            int acc = chat.getCurrentAccount();
                            if (did != 0L && HiddenChatsConfig.isHidden(acc, did)
                                    && HiddenChatsConfig.load().hasPinConfigured()
                                    && !HiddenChatsSession.isRealUnlocked()) {
                                HiddenChatsSession.closeFragmentImmediate(param.thisObject);
                                if (param.args != null && param.args.length > 0 && param.args[0] instanceof Context) {
                                    param.setResult(new View((Context) param.args[0]));
                                }
                            }
                        } catch (Throwable ignored) {}
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        try {
                            ChatActivity chat = new ChatActivity(param.thisObject);
                            long did = chat.getDialogId();
                            int acc = chat.getCurrentAccount();
                            if (did == 0L) return;

                            if (HiddenChatsConfig.isHidden(acc, did)) {
                                if (HiddenChatsConfig.load().hasPinConfigured()
                                        && !HiddenChatsSession.isRealUnlocked()) {
                                    HiddenChatsSession.closeFragmentImmediate(param.thisObject);
                                    return;
                                }
                                HiddenChatsSession.registerOpenHiddenChat(param.thisObject, Utils.getCurrentActivity());
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }

            String onDestroyName = Obfuscate.getMethodName("BaseFragment", "onFragmentDestroy");
            Method onDestroy = ReflectHelper.findMethodInHierarchy(chatCls, onDestroyName);
            if (onDestroy != null) {
                HMethod.hookMethod(onDestroy, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        HiddenChatsSession.unregisterOpenHiddenChat(param.thisObject, Utils.getCurrentActivity());
                    }
                });
            }
        }
    }

    private static void attachDiscreetTriggers(Object dialogsActivityObj) {
        try {
            Object actionBar = ReflectHelper.getObjectField(
                    dialogsActivityObj, Obfuscate.getFieldName("BaseFragment", "actionBar"));
            if (!(actionBar instanceof ViewGroup)) return;
            ViewGroup abGroup = (ViewGroup) actionBar;

            // 1. Long-press Search button (tag -47)
            View searchView = findViewByTagRecursive(abGroup, SEARCH_BUTTON_TAG);
            if (searchView != null && !Boolean.TRUE.equals(searchView.getTag(TAG_TRIGGER_ATTACHED))) {
                searchView.setTag(TAG_TRIGGER_ATTACHED, Boolean.TRUE);
                searchView.setLongClickable(true);
                searchView.setOnLongClickListener(v -> {
                    HiddenChatsConfig.State st = HiddenChatsConfig.load();
                    if (!st.enabled || !st.hasPinConfigured() || !st.triggerSearchLongPress) return false;
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    openVaultWithAuth(Utils.getCurrentActivity());
                    return true;
                });
            }

            // 2. Harmonized title long-press (ActionBar titleTextView only)
            com.magiii.televipnext.features.ui.chatlist.ChatListHooks.bindDialogsTitleLongPressTargets(
                    dialogsActivityObj, actionBar);
        } catch (Throwable ignored) {}
    }

    public static void handleTitleTap(View titleView) {
        HiddenChatsConfig.State cfg = HiddenChatsConfig.load();
        HiddenChatsTapDetector.Action action = TITLE_TAP_DETECTOR.onTap(
                HiddenChatsSession.monotonicNowMs(), HiddenChatsSession.isUnlocked(), cfg);
        switch (action) {
            case OPEN_VAULT_PIN:
                if (titleView != null) {
                    titleView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                }
                openVaultWithAuth(Utils.getCurrentActivity());
                break;
            case OPEN_VAULT_DIRECT: {
                if (titleView != null) {
                    titleView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                }
                Activity act = Utils.getCurrentActivity();
                HiddenChatsSession.markUnlocked(false);
                cancelMaskedNotifications(act);
                refreshVisibleDialogsLists();
                if (act != null && !act.isFinishing()) {
                    HiddenChatsSheet.showSetupOrUnlocked(act, false, null);
                }
                break;
            }
            case LOCK_NOW: {
                if (titleView != null) {
                    titleView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                }
                HiddenChatsSession.lockNow();
                refreshVisibleDialogsLists();
                Activity act = Utils.getCurrentActivity();
                if (act != null && !act.isFinishing()) {
                    Toast.makeText(act, Translator.get(Keys.HiddenChatsLockedToast), Toast.LENGTH_SHORT).show();
                }
                break;
            }
            case NONE:
            default:
                break;
        }
    }

    public static void openVaultWithAuth(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        HiddenChatsConfig.State st = HiddenChatsConfig.load(activity);
        if (!st.hasPinConfigured()) {
            HiddenChatsSheet.showSetupOrUnlocked(activity, false, null);
            return;
        }
        if (HiddenChatsSession.isUnlocked()) {
            cancelMaskedNotifications(activity);
            HiddenChatsSheet.showSetupOrUnlocked(activity, HiddenChatsSession.isDecoySession(), null);
            return;
        }
        HiddenChatsAuth.promptUnlock(activity, true, decoy -> {
            if (!decoy) cancelMaskedNotifications(activity);
            HiddenChatsSheet.showSetupOrUnlocked(activity, decoy, null);
        });
    }

    private static void injectDialogsActionModeHideItem(Object dialogsActivityObj) {
        if (!HiddenChatsConfig.isEnabled()) return;
        try {
            Object actionBar = ReflectHelper.getObjectField(
                    dialogsActivityObj, Obfuscate.getFieldName("BaseFragment", "actionBar"));
            if (actionBar == null) return;
            String amField = Obfuscate.getFieldName("ActionBar", "actionMode");
            Object actionMode = findActionModeViewGroup(actionBar, amField);
            if (!(actionMode instanceof ViewGroup)) return;

            ViewGroup amGroup = (ViewGroup) actionMode;
            if (Boolean.TRUE.equals(amGroup.getTag(TAG_ACTION_MODE_HIDE_INJECTED))) {
                return;
            }

            // Find the overflow ActionBarMenuItem inside actionMode
            Class<?> menuItemCls = ClassLoad.getClass(ClassNames.ACTION_BAR_MENU_ITEM, Utils.classLoader, false);
            if (menuItemCls == null) return;
            Object overflowItem = null;
            for (int i = amGroup.getChildCount() - 1; i >= 0; i--) {
                View child = amGroup.getChildAt(i);
                if (menuItemCls.isInstance(child)) {
                    overflowItem = child;
                    break;
                }
            }
            if (overflowItem == null) return;

            amGroup.setTag(TAG_ACTION_MODE_HIDE_INJECTED, Boolean.TRUE);
            int icon = TelegramDrawableResolver.resolveDrawableId("msg_secret", "msg_archive", "msg_info");
            new ActionBarMenuItem(overflowItem).addSubItem(
                    ID_DIALOGS_HIDE_CHAT, icon, Translator.get(Keys.HiddenChatsHideAction));
            PopupMenuStyler.registerActionBarMenu(
                    overflowItem, Collections.singletonList(ID_DIALOGS_HIDE_CHAT), 0, null, null);

            String cbField = Obfuscate.getFieldName("ActionBar", "actionBarMenuOnItemClick");
            Object listener = ReflectHelper.getObjectField(actionBar, cbField);
            if (listener != null) {
                hookDialogsActionModeClick(listener.getClass());
            }
        } catch (Throwable ignored) {}
    }

    private static void hookDialogsActionModeClick(Class<?> listenerCls) {
        if (listenerCls == null || !HOOKED_DIALOGS_CLICK_CLASSES.add(listenerCls)) return;
        String onItemClickName = Obfuscate.getMethodName("ActionBar$ActionBarMenuOnItemClick", "onItemClick");
        Method m = ReflectHelper.findMethodInHierarchy(listenerCls, onItemClickName, int.class);
        if (m == null) return;

        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof Integer)) return;
                if (((Integer) param.args[0]) != ID_DIALOGS_HIDE_CHAT) return;
                param.setResult(null);
                try {
                    Object daObj = resolveEnclosingInstance(param.thisObject, ClassNames.DIALOGS_ACTIVITY);
                    if (daObj == null) return;
                    int acc = resolveAccountFromObj(daObj);
                    String selField = Obfuscate.getFieldName("DialogsActivity", "selectedDialogs");
                    Object selObj = ReflectHelper.getObjectField(daObj, selField);
                    if (!(selObj instanceof List<?>)) return;
                    List<Long> toHide = new ArrayList<>();
                    for (Object o : (List<?>) selObj) {
                        if (o instanceof Long && (Long) o != 0L) {
                            toHide.add((Long) o);
                        }
                    }
                    if (toHide.isEmpty()) return;

                    HiddenChatsConfig.setDialogsHiddenBatch(acc, toHide, true);
                    for (Long did : toHide) {
                        removeTelegramNotificationsForDialog(acc, did);
                    }
                    // Exit ActionMode cleanly (mapped + unobfuscated + visibility fallback on R8)
                    Object actionBar = ReflectHelper.getObjectField(
                            daObj, Obfuscate.getFieldName("BaseFragment", "actionBar"));
                    if (actionBar != null) {
                        String hideAmName = Obfuscate.getMethodName("ActionBar", "hideActionMode");
                        Method hideAm = ReflectHelper.findMethodInHierarchy(actionBar.getClass(), hideAmName);
                        if (hideAm == null && !"hideActionMode".equals(hideAmName)) {
                            hideAm = ReflectHelper.findMethodInHierarchy(actionBar.getClass(), "hideActionMode");
                        }
                        if (hideAm != null) {
                            hideAm.setAccessible(true);
                            hideAm.invoke(actionBar);
                        } else {
                            Object am = findActionModeViewGroup(actionBar, Obfuscate.getFieldName("ActionBar", "actionMode"));
                            if (am instanceof View) {
                                ((View) am).setVisibility(View.GONE);
                            }
                        }
                    }
                    ((List<?>) selObj).clear();
                    refreshVisibleDialogsLists();
                    Activity act = Utils.getCurrentActivity();
                    if (act != null && !act.isFinishing()) {
                        Toast.makeText(act,
                                Translator.get(Keys.HiddenChatsHiddenCountToast, toHide.size()),
                                Toast.LENGTH_SHORT).show();
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    public static void toggleHideChatFromMenu(Object chatObj) {
        if (chatObj == null) return;
        try {
            ChatActivity chat = new ChatActivity(chatObj);
            long did = chat.getDialogId();
            int acc = chat.getCurrentAccount();
            if (did == 0L) return;

            boolean nextHidden = !HiddenChatsConfig.isHidden(acc, did);
            if (!nextHidden && HiddenChatsConfig.load().hasPinConfigured()
                    && !HiddenChatsSession.isRealUnlocked()) {
                Activity act = Utils.getCurrentActivity();
                if (act != null && !act.isFinishing()) {
                    HiddenChatsAuth.promptUnlock(act, false, decoy -> {
                        if (!decoy) {
                            completeToggleHideChat(chatObj, acc, did, false);
                        }
                    });
                }
                return;
            }
            completeToggleHideChat(chatObj, acc, did, nextHidden);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void completeToggleHideChat(Object chatObj, int acc, long did, boolean nextHidden) {
        try {
            ChatActivity chat = new ChatActivity(chatObj);
            HiddenChatsConfig.setDialogHidden(acc, did, nextHidden);
            Activity act = Utils.getCurrentActivity();
            if (nextHidden) {
                removeTelegramNotificationsForDialog(acc, did);
                // Close chat immediately after hiding so it vanishes cleanly
                String finishBool = Obfuscate.getMethodName("BaseFragment", "finishFragmentBool");
                Method fm = ReflectHelper.findMethodInHierarchy(chatObj.getClass(), finishBool, boolean.class);
                if (fm != null) {
                    fm.setAccessible(true);
                    fm.invoke(chatObj, true);
                }
            } else {
                // Clear FLAG_SECURE immediately when unhiding an open hidden chat
                HiddenChatsSession.unregisterOpenHiddenChat(chatObj, act);
                updateChatMenuHideLabel(chat, false);
            }
            refreshVisibleDialogsLists();
            if (act != null && !act.isFinishing()) {
                Toast.makeText(act,
                        Translator.get(nextHidden ? Keys.HiddenChatsChatHiddenToast : Keys.HiddenChatsChatUnhiddenToast),
                        Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static ViewGroup findActionModeViewGroup(Object actionBar, String amField) {
        if (actionBar == null) return null;
        try {
            Object v = MappedReflect.getObject(actionBar, "ActionBar", "actionMode");
            if (v instanceof ViewGroup) return (ViewGroup) v;
            // R8 fallback: ActionBar#actionMode is a visible ActionBarMenu child distinct from primary menu
            Class<?> abMenuCls = ClassLoad.getClass(ClassNames.ACTION_BAR_MENU, Utils.classLoader, false);
            if (abMenuCls != null && actionBar instanceof ViewGroup) {
                ViewGroup ab = (ViewGroup) actionBar;
                ViewGroup fallback = null;
                for (int i = ab.getChildCount() - 1; i >= 0; i--) {
                    View c = ab.getChildAt(i);
                    if (abMenuCls.isInstance(c) && c instanceof ViewGroup) {
                        if (c.getVisibility() == View.VISIBLE) return (ViewGroup) c;
                        if (fallback == null) fallback = (ViewGroup) c;
                    }
                }
                return fallback;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void updateChatMenuHideLabel(ChatActivity chat, boolean hidden) {
        try {
            ActionBarMenuItem headerItem = chat.getHeaderItem();
            Object raw = headerItem != null ? headerItem.getActionBarMenuItem() : null;
            if (raw == null) return;
            Method getSub = ReflectHelper.findMethodInHierarchy(raw.getClass(), "getSubItem", int.class);
            if (getSub == null) return;
            Object sub = getSub.invoke(raw, ID_CHAT_MENU_HIDE_CHAT);
            if (sub == null) return;
            Method setText = ReflectHelper.findMethodInHierarchy(sub.getClass(), "setText", CharSequence.class);
            if (setText != null) {
                setText.invoke(sub, Translator.get(hidden ? Keys.HiddenChatsUnhideAction : Keys.HiddenChatsHideAction));
            }
        } catch (Throwable ignored) {}
    }

    // -------------------------------------------------------------------------
    // Generic Dialog / Peer ID Extractor across TLRPC$Dialog, User, Chat, SearchItems
    // -------------------------------------------------------------------------

    private static long extractDialogIdFromObject(Object item) {
        if (item == null) return 0L;
        Class<?> dialogCls = ClassLoad.getClass(ClassNames.TLRPC_DIALOG, Utils.classLoader, false);
        Class<?> userCls = ClassLoad.getClass(ClassNames.TLRPC_USER, Utils.classLoader, false);
        Class<?> chatCls = ClassLoad.getClass(ClassNames.TLRPC_CHAT, Utils.classLoader, false);
        Class<?> moCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        return extractDialogIdFromObject(item, dialogCls, userCls, chatCls, moCls);
    }

    static long extractDialogIdFromObject(
            Object item, Class<?> dialogCls, Class<?> userCls, Class<?> chatCls, Class<?> moCls) {
        if (item == null) return 0L;
        if (item instanceof Long) return (Long) item;
        Class<?> cls = item.getClass();

        // 1. TLRPC$Dialog -> id (long) or peer
        if (dialogCls != null && dialogCls.isInstance(item)) {
            return extractDialogIdFromDialogObj(item);
        }
        // 2. TLRPC$User -> id (positive long)
        if (userCls != null && userCls.isInstance(item)) {
            return MappedReflect.getLong(item, "TLRPC$User", "id");
        }
        // 3. TLRPC$Chat -> -abs(id)
        if (chatCls != null && chatCls.isInstance(item)) {
            long cid = MappedReflect.getLong(item, "TLRPC$Chat", "id");
            return cid != 0L ? -Math.abs(cid) : 0L;
        }
        // 4. MessageObject -> getDialogId()
        if (moCls != null && moCls.isInstance(item)) {
            return new MessageObject(item).getDialogId();
        }
        // 5. Generic wrapper (RecentSearchObject / DialogSearchResult with `did` or `dialog` or `object`)
        long uniqueLongCandidate = 0L;
        int longFieldCount = 0;
        int instanceFieldCount = 0;
        for (Field f : cls.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            instanceFieldCount++;
            try {
                f.setAccessible(true);
                if (f.getType() == long.class) {
                    longFieldCount++;
                    long v = f.getLong(item);
                    if ("did".equals(f.getName()) || "dialog_id".equals(f.getName()) || "id".equals(f.getName())) {
                        if (v != 0L) return v;
                    }
                    if (longFieldCount == 1) {
                        uniqueLongCandidate = v;
                    }
                    continue;
                }
                if (f.getType().isPrimitive()) continue;
                Object val = f.get(item);
                if (val == null) continue;
                if (dialogCls != null && dialogCls.isInstance(val)) {
                    long d = extractDialogIdFromDialogObj(val);
                    if (d != 0L) return d;
                } else if (userCls != null && userCls.isInstance(val)) {
                    long uid = MappedReflect.getLong(val, "TLRPC$User", "id");
                    if (uid != 0L) return uid;
                } else if (chatCls != null && chatCls.isInstance(val)) {
                    long cid = MappedReflect.getLong(val, "TLRPC$Chat", "id");
                    if (cid != 0L) return -Math.abs(cid);
                } else if (moCls != null && moCls.isInstance(val)) {
                    long d = new MessageObject(val).getDialogId();
                    if (d != 0L) return d;
                }
            } catch (Throwable ignored) {}
        }
        // R8-obfuscated small search result wrapper (e.g., RecentSearchObject with obfuscated `long did` + `int date`)
        if (longFieldCount == 1 && instanceFieldCount <= 5 && uniqueLongCandidate != 0L) {
            return uniqueLongCandidate;
        }
        return 0L;
    }

    private static long extractDialogIdFromDialogObj(Object dialog) {
        if (dialog == null) return 0L;
        long did = MappedReflect.getLong(dialog, MappingKeys.OWNER_TLRPC_DIALOG, MappingKeys.FIELD_ID, 0L);
        if (did != 0L) return did;
        return GhostPeerResolver.dialogIdFromPeer(
                MappedReflect.getObject(dialog, MappingKeys.OWNER_TLRPC_DIALOG, MappingKeys.FIELD_PEER));
    }

    private static List<?> safeReadList(Object obj, Field f) {
        try {
            f.setAccessible(true);
            Object val = f.get(obj);
            return val instanceof List<?> ? (List<?>) val : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int resolveAccountFromObj(Object obj) {
        int acc = resolveAccountFieldOrNegOne(obj);
        return acc >= 0 ? acc : UserConfig.getSelectedAccount();
    }

    private static int resolveAccountFieldOrNegOne(Object obj) {
        if (obj != null) {
            try {
                String fld = Obfuscate.getFieldName("BaseFragment", "currentAccount");
                Field f = ReflectHelper.findFieldIfExists(obj.getClass(), fld);
                if (f == null && !"currentAccount".equals(fld)) {
                    f = ReflectHelper.findFieldIfExists(obj.getClass(), "currentAccount");
                }
                if (f != null && f.getType() == int.class) {
                    f.setAccessible(true);
                    return f.getInt(obj);
                }
            } catch (Throwable ignored) {}
        }
        return -1;
    }

    private static Object resolveEnclosingInstance(Object obj, String targetClassName) {
        if (obj == null) return null;
        Class<?> targetCls = ClassLoad.getClass(targetClassName, Utils.classLoader, false);
        if (targetCls == null) return null;
        for (Class<?> c = obj.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && targetCls.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        Object v = f.get(obj);
                        if (v != null) return v;
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }

    private static View findViewByTagRecursive(View root, Object tag) {
        if (root == null) return null;
        if (tag.equals(root.getTag())) return root;
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View found = findViewByTagRecursive(vg.getChildAt(i), tag);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void notifyAdaptersInDialogsActivity(Object daObj) {
        for (Field f : daObj.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            try {
                f.setAccessible(true);
                Object val = f.get(daObj);
                if (val == null) continue;
                Method notify = ReflectHelper.findMethodInHierarchy(val.getClass(), "notifyDataSetChanged");
                if (notify != null && notify.getParameterTypes().length == 0) {
                    notify.setAccessible(true);
                    notify.invoke(val);
                } else if (val instanceof Object[]) {
                    for (Object page : (Object[]) val) {
                        if (page == null) continue;
                        for (Field pf : page.getClass().getDeclaredFields()) {
                            if (Modifier.isStatic(pf.getModifiers())) continue;
                            pf.setAccessible(true);
                            Object pv = pf.get(page);
                            if (pv == null) continue;
                            Method pn = ReflectHelper.findMethodInHierarchy(pv.getClass(), "notifyDataSetChanged");
                            if (pn != null && pn.getParameterTypes().length == 0) {
                                pn.setAccessible(true);
                                pn.invoke(pv);
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
    }
}
