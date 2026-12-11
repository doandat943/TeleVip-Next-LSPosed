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
import com.magiii.televipnext.application.AndroidUtilities;
import com.magiii.televipnext.application.ApplicationLoaderHook;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.ui.HiddenChatsSheet;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.virtuals.messenger.MessageObject;
import com.magiii.televipnext.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CountDownLatch;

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

    private static final Set<Class<?>> HOOKED_CHAT_CLICK_CLASSES = Collections.synchronizedSet(new HashSet<>());
    private static final Set<Class<?>> HOOKED_DIALOGS_CLICK_CLASSES = Collections.synchronizedSet(new HashSet<>());
    private static final Map<Object, Boolean> ACTIVE_DIALOGS_ACTIVITIES =
            Collections.synchronizedMap(new WeakHashMap<>());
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
            } catch (Throwable t) {
                initialized = false;
                Logger.e(t);
            }
        }
    }

    public static void cancelMaskedNotifications(Context ctx) {
        Context c = ctx != null ? ctx : ApplicationLoaderHook.getApplicationContext();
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

    public static void refreshVisibleDialogsLists() {
        AndroidUtilities.runOnUIThread(() -> {
            List<Object> list;
            synchronized (ACTIVE_DIALOGS_ACTIVITIES) {
                list = new ArrayList<>(ACTIVE_DIALOGS_ACTIVITIES.keySet());
            }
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
        Class<?> moveOwnerCls = ClassLoad.getClass(ClassNames.DIALOGS_ADAPTER, Utils.classLoader, false);
        String moveName = Obfuscate.getMethodName("DialogsAdapter", "moveDialogs");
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
                        int diffA = -1, diffB = -1;
                        for (int i = 0; i < filtered.size(); i++) {
                            if (filtered.get(i) != before.get(i)) {
                                if (diffA < 0) diffA = i;
                                else diffB = i;
                            }
                        }
                        if (diffA >= 0 && diffB > diffA) {
                            Object objA = before.get(diffA);
                            Object objB = before.get(diffB);
                            int origA = orig.indexOf(objA);
                            int origB = orig.indexOf(objB);
                            if (origA >= 0 && origB >= 0 && origA != origB) {
                                Collections.swap(orig, origA, origB);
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
                int acc = UserConfig.getSelectedAccount();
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

            // 2. Scrub other ArrayList fields on DialogsSearchAdapter (recentSearchObjects, etc.)
            for (Field f : adapterObj.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (f.equals(srFld) || f.equals(srnFld)) continue;
                if (ArrayList.class.isAssignableFrom(f.getType())) {
                    scrubListInPlace(safeReadList(adapterObj, f), acc);
                } else {
                    Class<?> sahCls = ClassLoad.getClass(ClassNames.SEARCH_ADAPTER_HELPER, Utils.classLoader, false);
                    if (sahCls != null && sahCls.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        Object sahObj = f.get(adapterObj);
                        if (sahObj != null) {
                            scrubAllArrayListsOfObject(sahObj, acc);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void scrubAllArrayListsOfObject(Object obj, int acc) {
        if (obj == null) return;
        for (Class<?> c = obj.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                // Handle both ArrayList and Nekogram R8-erased Object fields holding ArrayList
                if (ArrayList.class.isAssignableFrom(f.getType()) || f.getType() == Object.class) {
                    try {
                        f.setAccessible(true);
                        Object val = f.get(obj);
                        if (val instanceof ArrayList<?>) {
                            scrubListInPlace((ArrayList<?>) val, acc);
                        }
                    } catch (Throwable ignored) {}
                }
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
        Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATIONS_CONTROLLER, Utils.classLoader, false);
        if (ncCls == null) return;

        // 3a. processNewMessages(ArrayList, boolean, boolean, CountDownLatch[, ...])
        String procName = Obfuscate.getMethodName("NotificationsController", "processNewMessages");
        if (procName != null && !procName.isEmpty()) {
            XposedCompat.hookAllMethods(ncCls, procName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    HiddenChatsConfig.State cfg = HiddenChatsConfig.load();
                    if (!cfg.enabled || !cfg.hasPinConfigured()
                            || cfg.notificationMode == HiddenChatsConfig.NOTIF_NORMAL) {
                        return;
                    }
                    if (param.args == null || param.args.length < 4 || !(param.args[0] instanceof ArrayList<?>)) {
                        return;
                    }
                    int acc = MessagesStorage.resolveAccountFromController(param.thisObject);
                    if (acc < 0) acc = UserConfig.getSelectedAccount();
                    if (!HiddenChatsConfig.hasAnyHiddenInAccount(acc)) return;

                    ArrayList<?> msgs = (ArrayList<?>) param.args[0];
                    if (msgs.isEmpty()) return;

                    ArrayList<Object> kept = new ArrayList<>(msgs.size());
                    boolean strippedHidden = false;
                    for (int i = 0; i < msgs.size(); i++) {
                        Object mo = msgs.get(i);
                        long did = mo != null ? new MessageObject(mo).getDialogId() : 0L;
                        if (did != 0L && HiddenChatsConfig.isHidden(acc, did)) {
                            strippedHidden = true;
                        } else {
                            kept.add(mo);
                        }
                    }
                    if (!strippedHidden) return;

                    if (cfg.notificationMode == HiddenChatsConfig.NOTIF_MASKED) {
                        postMaskedNotification();
                    }

                    if (kept.isEmpty()) {
                        // CRITICAL: decrement CountDownLatch before cancelling call so background thread never deadlocks!
                        if (param.args[3] instanceof CountDownLatch) {
                            ((CountDownLatch) param.args[3]).countDown();
                        }
                        param.setResult(null);
                    } else {
                        param.args[0] = kept;
                    }
                }
            });
        }

        // 3b. showOrUpdateNotification: scrub pushMessages on cold boot / FCM wake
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

                    String pushFieldName = Obfuscate.getFieldName("NotificationsController", "pushMessages");
                    Field pf = ReflectHelper.findFieldIfExists(param.thisObject.getClass(), pushFieldName);
                    if (pf == null && !"pushMessages".equals(pushFieldName)) {
                        pf = ReflectHelper.findFieldIfExists(param.thisObject.getClass(), "pushMessages");
                    }
                    List<?> pushList = pf != null ? safeReadList(param.thisObject, pf) : null;
                    if (pushList != null && !pushList.isEmpty()) {
                        int before = pushList.size();
                        Iterator<?> it = pushList.iterator();
                        while (it.hasNext()) {
                            Object mo = it.next();
                            long did = mo != null ? new MessageObject(mo).getDialogId() : 0L;
                            if (did != 0L && HiddenChatsConfig.isHidden(acc, did)) {
                                it.remove();
                            }
                        }
                        if (pushList.size() < before && cfg.notificationMode == HiddenChatsConfig.NOTIF_MASKED) {
                            postMaskedNotification();
                        }
                    }
                }
            });
        }
    }

    private static void postMaskedNotification() {
        Context ctx = ApplicationLoaderHook.getApplicationContext();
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
                        ACTIVE_DIALOGS_ACTIVITIES.put(param.thisObject, Boolean.TRUE);
                        attachDiscreetTriggers(param.thisObject);
                    }
                });
            }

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

        // 4c. ChatActivity 3-dot (-126 Hide/Unhide) + FLAG_SECURE tracking on open hidden chats
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls != null) {
            String chatCreateName = Obfuscate.getMethodName("ChatActivity", "createView");
            Method chatCreate = ReflectHelper.findMethodInHierarchy(chatCls, chatCreateName, Context.class);
            if (chatCreate != null) {
                HMethod.hookMethod(chatCreate, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        try {
                            ChatActivity chat = new ChatActivity(param.thisObject);
                            long did = chat.getDialogId();
                            int acc = chat.getCurrentAccount();
                            if (did == 0L) return;

                            if (HiddenChatsConfig.isHidden(acc, did)) {
                                HiddenChatsSession.registerOpenHiddenChat(param.thisObject, Utils.getCurrentActivity());
                            }

                            if (!HiddenChatsConfig.isEnabled()) return;
                            ActionBarMenuItem headerItem = chat.getHeaderItem();
                            if (headerItem.getActionBarMenuItem() != null) {
                                boolean currentlyHidden = HiddenChatsConfig.isHidden(acc, did);
                                int icon = SettingsIconResolver.resolveDrawableId(
                                        currentlyHidden ? "msg_unarchive" : "msg_secret", "msg_archive", "msg_info");
                                headerItem.lazilyAddSubItem(
                                        ID_CHAT_MENU_HIDE_CHAT,
                                        icon,
                                        Translator.get(currentlyHidden ? Keys.HiddenChatsUnhideAction : Keys.HiddenChatsHideAction));
                            }

                            Object actionBar = chat.getActionBar();
                            if (actionBar != null) {
                                String cbField = Obfuscate.getFieldName("ActionBar", "actionBarMenuOnItemClick");
                                if (ReflectHelper.findFieldIfExists(actionBar.getClass(), cbField) != null) {
                                    Object listener = ReflectHelper.getObjectField(actionBar, cbField);
                                    if (listener != null) {
                                        hookChatMenuClick(listener.getClass());
                                    }
                                }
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

            // 2. Harmonized title long-press (ActionBar titleTextView + TG 13.4+ DialogStoriesCell)
            com.magiii.televipnext.features.ui.ChatListUxHooks.bindDialogsTitleLongPressTargets(
                    dialogsActivityObj, actionBar);
        } catch (Throwable ignored) {}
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
            if (Boolean.TRUE.equals(amGroup.getTag(TAG_ACTION_MODE_HIDE_INJECTED))) return;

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
            int icon = SettingsIconResolver.resolveDrawableId("msg_secret", "msg_archive", "msg_info");
            new ActionBarMenuItem(overflowItem).lazilyAddSubItem(
                    ID_DIALOGS_HIDE_CHAT, icon, Translator.get(Keys.HiddenChatsHideAction));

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
                                String.format(Locale.getDefault(), Translator.get(Keys.HiddenChatsHiddenCountToast), toHide.size()),
                                Toast.LENGTH_SHORT).show();
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static void hookChatMenuClick(Class<?> listenerCls) {
        if (listenerCls == null || !HOOKED_CHAT_CLICK_CLASSES.add(listenerCls)) return;
        String onItemClickName = Obfuscate.getMethodName("ActionBar$ActionBarMenuOnItemClick", "onItemClick");
        Method m = ReflectHelper.findMethodInHierarchy(listenerCls, onItemClickName, int.class);
        if (m == null) return;

        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof Integer)) return;
                if (((Integer) param.args[0]) != ID_CHAT_MENU_HIDE_CHAT) return;
                param.setResult(null);
                try {
                    Object chatObj = resolveEnclosingInstance(param.thisObject, ClassNames.CHAT_ACTIVITY);
                    if (chatObj == null) return;
                    ChatActivity chat = new ChatActivity(chatObj);
                    long did = chat.getDialogId();
                    int acc = chat.getCurrentAccount();
                    if (did == 0L) return;

                    boolean nextHidden = !HiddenChatsConfig.isHidden(acc, did);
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
        });
    }

    private static ViewGroup findActionModeViewGroup(Object actionBar, String amField) {
        if (actionBar == null) return null;
        try {
            if (amField != null && !amField.isEmpty()
                    && ReflectHelper.findFieldIfExists(actionBar.getClass(), amField) != null) {
                Object v = ReflectHelper.getObjectField(actionBar, amField);
                if (v instanceof ViewGroup) return (ViewGroup) v;
            }
            if (!"actionMode".equals(amField)
                    && ReflectHelper.findFieldIfExists(actionBar.getClass(), "actionMode") != null) {
                Object v = ReflectHelper.getObjectField(actionBar, "actionMode");
                if (v instanceof ViewGroup) return (ViewGroup) v;
            }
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
        if (item instanceof Long) return (Long) item;
        Class<?> cls = item.getClass();

        // 1. TLRPC$Dialog -> id (long)
        Class<?> dialogCls = ClassLoad.getClass(ClassNames.TLRPC_DIALOG, Utils.classLoader, false);
        if (dialogCls != null && dialogCls.isInstance(item)) {
            return readLongFieldMapped(item, "TLRPC$Dialog", "id");
        }
        // 2. TLRPC$User -> id (positive long)
        Class<?> userCls = ClassLoad.getClass(ClassNames.TLRPC_USER, Utils.classLoader, false);
        if (userCls != null && userCls.isInstance(item)) {
            return readLongFieldMapped(item, "TLRPC$User", "id");
        }
        // 3. TLRPC$Chat -> -abs(id)
        Class<?> chatCls = ClassLoad.getClass(ClassNames.TLRPC_CHAT, Utils.classLoader, false);
        if (chatCls != null && chatCls.isInstance(item)) {
            long cid = readLongFieldMapped(item, "TLRPC$Chat", "id");
            return cid != 0L ? -Math.abs(cid) : 0L;
        }
        // 4. MessageObject -> getDialogId()
        Class<?> moCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        if (moCls != null && moCls.isInstance(item)) {
            return new MessageObject(item).getDialogId();
        }
        // 5. Generic wrapper (RecentSearchObject / DialogSearchResult with `did` or `dialog` or `object`)
        for (Field f : cls.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            try {
                f.setAccessible(true);
                if (f.getType() == long.class && ("did".equals(f.getName()) || "dialog_id".equals(f.getName()) || "id".equals(f.getName()))) {
                    long v = f.getLong(item);
                    if (v != 0L) return v;
                }
                if (dialogCls != null && dialogCls.isAssignableFrom(f.getType())) {
                    Object d = f.get(item);
                    if (d != null) return readLongFieldMapped(d, "TLRPC$Dialog", "id");
                }
                if (userCls != null && userCls.isAssignableFrom(f.getType())) {
                    Object u = f.get(item);
                    if (u != null) return readLongFieldMapped(u, "TLRPC$User", "id");
                }
                if (chatCls != null && chatCls.isAssignableFrom(f.getType())) {
                    Object ch = f.get(item);
                    if (ch != null) {
                        long cid = readLongFieldMapped(ch, "TLRPC$Chat", "id");
                        if (cid != 0L) return -Math.abs(cid);
                    }
                }
            } catch (Throwable ignored) {}
        }
        return 0L;
    }

    private static long readLongFieldMapped(Object obj, String clsKey, String rawName) {
        try {
            String mapped = Obfuscate.getFieldName(clsKey, rawName);
            Field f = ReflectHelper.findFieldIfExists(obj.getClass(), mapped);
            if (f == null && !rawName.equals(mapped)) {
                f = ReflectHelper.findFieldIfExists(obj.getClass(), rawName);
            }
            if (f != null && f.getType() == long.class) {
                f.setAccessible(true);
                return f.getLong(obj);
            }
        } catch (Throwable ignored) {}
        return 0L;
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
        return UserConfig.getSelectedAccount();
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
