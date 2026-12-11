package com.magiii.televipnext.features.chats;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import com.magiii.televipnext.application.ApplicationLoaderHook;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.virtuals.messenger.MessagesController;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CountDownLatch;

/**
 * Runtime hooks for Smart Notification Controls:
 * <ul>
 *     <li>Silences non-contact DM notifications while keeping contacts, bots &amp; login codes audible</li>
 *     <li>Suppresses mention/reply notifications in muted groups and channels</li>
 *     <li>Provides 1-tap Do Not Disturb (DND) toggle in chat list menu ({@code ID_DIALOGS_DND = -110})</li>
 * </ul>
 */
public final class NotificationGuardHooks {

    /** Signed-byte menu ID (-128..-2) for R8 ActionBarMenuItem narrowing compatibility. */
    public static final int ID_DIALOGS_DND = -110;

    private static volatile boolean initialized = false;
    private static final Set<Class<?>> HOOKED_MENU_CALLBACKS =
            Collections.synchronizedSet(new HashSet<>());

    private static final class MainHandlerHolder {
        static final Handler INSTANCE = new Handler(Looper.getMainLooper());
    }

    private NotificationGuardHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            hookNotificationsController();
            hookDialogsDndMenu();
        } catch (Throwable t) {
            initialized = false;
            Logger.e(t);
        }
    }

    private static void hookNotificationsController() {
        Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATIONS_CONTROLLER, Utils.classLoader, false);
        if (ncCls == null) return;

        // 1. Intercept processNewMessages before notification dispatch
        String procName = Obfuscate.getMethodName("NotificationsController", "processNewMessages");
        Method procMethod = null;
        for (Method m : ncCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())) continue;
            if (procName.equals(m.getName()) || "processNewMessages".equals(m.getName())) {
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length >= 1 && ArrayList.class.isAssignableFrom(pt[0])) {
                    procMethod = m;
                    break;
                }
            }
        }
        if (procMethod != null) {
            HMethod.hookMethod(procMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (NotificationGuardConfig.isDndActive()) {
                        releaseCountDownLatch(param.args);
                        param.setResult(null);
                        return;
                    }
                    NotificationGuardConfig.State cfg = NotificationGuardConfig.load();
                    if (!cfg.enabled || (!cfg.silenceNonContacts && !cfg.ignoreMentionsInMuted)) return;
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof ArrayList)) return;

                    try {
                        int account = MappedReflect.getInt(param.thisObject, "BaseController", "currentAccount",
                                UserConfig.getSelectedAccount());
                        long selfId = UserConfig.getInstance(account).getClientUserId();
                        MessagesController mc = MessagesController.getInstance(account);
                        ArrayList<?> orig = (ArrayList<?>) param.args[0];
                        if (orig.isEmpty()) return;

                        ArrayList<Object> filtered = null;
                        for (int i = 0; i < orig.size(); i++) {
                            Object msgObj = orig.get(i);
                            if (msgObj == null) continue;
                            Object owner = MappedReflect.getObject(msgObj, "MessageObject", "messageOwner");
                            if (owner == null) {
                                if (filtered != null) filtered.add(msgObj);
                                continue;
                            }
                            long did = resolveDialogId(msgObj, owner);

                            // Rule A: Ignore mentions/replies in muted groups/channels
                            if (did < 0L && cfg.ignoreMentionsInMuted && mc != null) {
                                boolean muted = isDialogMuted(mc, did);
                                boolean mentioned = MappedReflect.getBoolean(owner, "TLRPC$Message", "mentioned", false);
                                boolean isReply = MappedReflect.getObject(owner, "TLRPC$Message", "reply_to") != null;
                                if (NotificationGuardConfig.shouldSuppressMutedMention(cfg, did, muted, mentioned || isReply)) {
                                    if (filtered == null) {
                                        filtered = new ArrayList<>(orig.subList(0, i));
                                    }
                                    continue;
                                }
                            }

                            // Rule B: Silence non-contact DMs (keeps bots, contacts, reminders, 777000 audible)
                            if (did > 0L && cfg.silenceNonContacts && mc != null) {
                                Object user = mc.getUser(did);
                                if (user != null) {
                                    boolean isContact = MappedReflect.getBoolean(user, "TLRPC$User", "contact", false)
                                            || MappedReflect.getBoolean(user, "TLRPC$User", "mutual_contact", false);
                                    boolean isBot = MappedReflect.getBoolean(user, "TLRPC$User", "bot", false);
                                    boolean isSupport = MappedReflect.getBoolean(user, "TLRPC$User", "support", false);
                                    if (NotificationGuardConfig.shouldSilenceNonContact(
                                            cfg, did, selfId, isContact, isBot, isSupport)) {
                                        MappedReflect.setBoolean(owner, "TLRPC$Message", "silent", true);
                                    }
                                }
                            }

                            if (filtered != null) filtered.add(msgObj);
                        }

                        if (filtered != null) {
                            if (filtered.isEmpty()) {
                                releaseCountDownLatch(param.args);
                                param.setResult(null);
                            } else {
                                param.args[0] = filtered;
                            }
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            });
        }

        // 2. Suppress in-chat sound while Do Not Disturb is active
        String soundName = Obfuscate.getMethodName("NotificationsController", "playInChatSound");
        Method soundMethod = ReflectHelper.findMethodExactIfExists(ncCls, soundName);
        if (soundMethod == null && !"playInChatSound".equals(soundName)) {
            soundMethod = ReflectHelper.findMethodExactIfExists(ncCls, "playInChatSound");
        }
        if (soundMethod != null) {
            HMethod.hookMethod(soundMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (NotificationGuardConfig.isDndActive()) {
                        param.setResult(null);
                    }
                }
            });
        }
    }

    private static void hookDialogsDndMenu() {
        Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
        if (dialogsCls == null) return;

        String createViewName = Obfuscate.getMethodName("DialogsActivity", "createView");
        Method createViewM = ReflectHelper.findMethodInHierarchy(dialogsCls, createViewName, Context.class);
        if (createViewM == null && !"createView".equals(createViewName)) {
            createViewM = ReflectHelper.findMethodInHierarchy(dialogsCls, "createView", Context.class);
        }
        if (createViewM == null) return;

        HMethod.hookMethod(createViewM, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                NotificationGuardConfig.State cfg = NotificationGuardConfig.load();
                if (!cfg.enabled || !cfg.showDndInChatListMenu || param.thisObject == null) return;
                try {
                    Object otherItem = findDialogsOverflowMenuItem(param.thisObject);
                    if (otherItem != null) {
                        int icon = SettingsIconResolver.resolveDrawableId("msg_mute", "notifications_off", "msg_silent");
                        String title = Translator.get(NotificationGuardConfig.isDndActive()
                                ? Keys.NotificationGuardDndTurnOff : Keys.NotificationGuardDndTurnOn);
                        com.magiii.televipnext.virtuals.actionbar.ActionBarMenuItem menuItem =
                                new com.magiii.televipnext.virtuals.actionbar.ActionBarMenuItem(otherItem);
                        menuItem.lazilyAddSubItem(ID_DIALOGS_DND, icon, title);
                    }

                    Object actionBar = MappedReflect.getObject(param.thisObject, "BaseFragment", "actionBar");
                    if (actionBar == null) return;
                    String cbField = Obfuscate.getFieldName("ActionBar", "actionBarMenuOnItemClick");
                    if (ReflectHelper.findFieldIfExists(actionBar.getClass(), cbField) == null) return;
                    Object listener = ReflectHelper.getObjectField(actionBar, cbField);
                    if (listener != null) {
                        hookOverflowClick(listener.getClass());
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    static void releaseCountDownLatch(Object[] args) {
        if (args == null) return;
        for (Object arg : args) {
            if (arg instanceof CountDownLatch) {
                ((CountDownLatch) arg).countDown();
            }
        }
    }

    private static Object findDialogsOverflowMenuItem(Object dialogsActivity) {
        Object item = MappedReflect.getObject(dialogsActivity, "DialogsActivity", "otherItem");
        if (item != null) return item;
        item = MappedReflect.getObject(dialogsActivity, "DialogsActivity", "menuItem");
        if (item != null) return item;
        try {
            Class<?> menuItemCls = ClassLoad.getClass(ClassNames.ACTION_BAR_MENU_ITEM, Utils.classLoader, false);
            if (menuItemCls != null) {
                for (java.lang.reflect.Field f : dialogsActivity.getClass().getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || !menuItemCls.isAssignableFrom(f.getType())) continue;
                    f.setAccessible(true);
                    Object v = f.get(dialogsActivity);
                    if (v != null && hasSubMenuSafe(v)) {
                        return v;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static boolean hasSubMenuSafe(Object menuItemObj) {
        try {
            String mapped = Obfuscate.getMethodName("ActionBarMenuItem", "hasSubMenu");
            for (String n : new String[]{mapped, "hasSubMenu"}) {
                if (n == null || n.isEmpty()) continue;
                Method m = ReflectHelper.findMethodInHierarchy(menuItemObj.getClass(), n);
                if (m != null && m.getReturnType() == boolean.class) {
                    return Boolean.TRUE.equals(m.invoke(menuItemObj));
                }
            }
            for (java.lang.reflect.Field f : menuItemObj.getClass().getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && ArrayList.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    Object val = f.get(menuItemObj);
                    if (val instanceof ArrayList && !((ArrayList<?>) val).isEmpty()) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static void hookOverflowClick(Class<?> listenerCls) {
        if (!HOOKED_MENU_CALLBACKS.add(listenerCls)) return;
        String clickName = Obfuscate.getMethodName("ActionBar$ActionBarMenuOnItemClick", "onItemClick");
        Method m = ReflectHelper.findMethodInHierarchy(listenerCls, clickName, int.class);
        if (m == null && !"onItemClick".equals(clickName)) {
            m = ReflectHelper.findMethodInHierarchy(listenerCls, "onItemClick", int.class);
        }
        if (m == null) return;
        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Integer)) return;
                if ((Integer) param.args[0] != ID_DIALOGS_DND) return;
                param.setResult(null);
                boolean nowOn = NotificationGuardConfig.toggleDnd();
                MainHandlerHolder.INSTANCE.post(() -> {
                    try {
                        Context ctx = Utils.getCurrentActivity();
                        if (ctx == null) ctx = ApplicationLoaderHook.getApplicationContext();
                        if (ctx != null) {
                            Toast.makeText(ctx,
                                    Translator.get(nowOn
                                            ? Keys.NotificationGuardDndToastOn
                                            : Keys.NotificationGuardDndToastOff),
                                    Toast.LENGTH_SHORT).show();
                        }
                    } catch (Throwable ignored) {}
                });
            }
        });
    }

    public static boolean isDialogMuted(MessagesController mc, long dialogId) {
        Object rawMc = mc != null ? mc.getMessagesController() : null;
        if (rawMc != null) {
            try {
                Class<?> chatCls = ClassLoad.getClass(ClassNames.TLRPC_CHAT, Utils.classLoader, false);
                String mapped = Obfuscate.getMethodName("MessagesController", "isDialogMuted");
                for (String name : new String[]{mapped, "isDialogMuted"}) {
                    if (name == null || name.isEmpty()) continue;
                    if (chatCls != null) {
                        Method m3 = ReflectHelper.findMethodExactIfExists(
                                rawMc.getClass(), name, long.class, long.class, chatCls);
                        if (m3 != null && m3.getReturnType() == boolean.class) {
                            return Boolean.TRUE.equals(m3.invoke(rawMc, dialogId, 0L, null));
                        }
                    }
                    Method m2 = ReflectHelper.findMethodExactIfExists(rawMc.getClass(), name, long.class, long.class);
                    if (m2 != null && m2.getReturnType() == boolean.class) {
                        return Boolean.TRUE.equals(m2.invoke(rawMc, dialogId, 0L));
                    }
                    Method m1 = ReflectHelper.findMethodExactIfExists(rawMc.getClass(), name, long.class);
                    if (m1 != null && m1.getReturnType() == boolean.class) {
                        return Boolean.TRUE.equals(m1.invoke(rawMc, dialogId));
                    }
                }
            } catch (Throwable ignored) {}
        }
        try {
            Context ctx = ApplicationLoaderHook.getApplicationContext();
            if (ctx != null) {
                int acc = rawMc != null
                        ? MappedReflect.getInt(rawMc, "BaseController", "currentAccount", UserConfig.getSelectedAccount())
                        : UserConfig.getSelectedAccount();
                String prefsName = acc == 0 ? "Notifications" : ("Notifications" + acc);
                android.content.SharedPreferences sp = ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE);
                int notify = sp.getInt("notify2_" + dialogId, 0);
                if (notify == 2) return true;
                if (notify == 3) {
                    int until = sp.getInt("notifyuntil_" + dialogId, 0);
                    return until > (int) (System.currentTimeMillis() / 1000L);
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static long resolveDialogId(Object rawMsgObj, Object owner) {
        try {
            String mName = Obfuscate.getMethodName("MessageObject", "getDialogId");
            for (String candidate : new String[]{mName, "getDialogId"}) {
                if (candidate == null || candidate.isEmpty()) continue;
                Method m0 = ReflectHelper.findMethodExactIfExists(rawMsgObj.getClass(), candidate);
                if (m0 != null && !Modifier.isStatic(m0.getModifiers()) && m0.getReturnType() == long.class) {
                    Object r = m0.invoke(rawMsgObj);
                    if (r instanceof Long && (Long) r != 0L) return (Long) r;
                }
                if (owner != null) {
                    for (Method m1 : rawMsgObj.getClass().getDeclaredMethods()) {
                        if (Modifier.isStatic(m1.getModifiers()) && candidate.equals(m1.getName())
                                && m1.getParameterCount() == 1 && m1.getReturnType() == long.class
                                && m1.getParameterTypes()[0].isInstance(owner)) {
                            m1.setAccessible(true);
                            Object r = m1.invoke(null, owner);
                            if (r instanceof Long && (Long) r != 0L) return (Long) r;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        long directDialogId = MappedReflect.getLong(owner, "TLRPC$Message", "dialog_id", 0L);
        if (directDialogId != 0L) return directDialogId;
        Object peerId = MappedReflect.getObject(owner, "TLRPC$Message", "peer_id");
        if (peerId != null) {
            long uid = MappedReflect.getLong(peerId, "TLRPC$Peer", "user_id", 0L);
            if (uid > 0L) return uid;
            long cid = MappedReflect.getLong(peerId, "TLRPC$Peer", "chat_id", 0L);
            if (cid > 0L) return -cid;
            long chid = MappedReflect.getLong(peerId, "TLRPC$Peer", "channel_id", 0L);
            if (chid > 0L) return -chid;
        }
        return 0L;
    }
}
