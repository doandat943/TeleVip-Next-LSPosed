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
import com.magiii.televipnext.hooks.NotificationsPipeline;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.messenger.MessageObject;
import com.magiii.televipnext.virtuals.messenger.MessagesController;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;

/**
 * Runtime hooks for Smart Notification Controls:
 * <ul>
 *     <li>Silences non-contact DM notifications while keeping contacts, bots &amp; login codes audible</li>
 *     <li>Suppresses mention/reply notifications in muted groups and channels</li>
 *     <li>Enforces Do Not Disturb (DND) session suppression controlled from Notification Guard &amp; Main Menu Hub</li>
 * </ul>
 */
public final class NotificationGuardHooks {

    private static volatile boolean initialized = false;

    private static final class MainHandlerHolder {
        static final Handler INSTANCE = new Handler(Looper.getMainLooper());
    }

    private NotificationGuardHooks() {}

    public static void toggleDndFromMenu() {
        boolean nowOn = NotificationGuardConfig.toggleDnd();
        if (nowOn) {
            init();
        }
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

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            hookNotificationsController();
        } catch (Throwable t) {
            initialized = false;
            Logger.e(t);
        }
    }

    private static void hookNotificationsController() {
        // 1. Intercept processNewMessages via NotificationsPipeline
        NotificationsPipeline.registerFilter(
                "notification_guard",
                NotificationsPipeline.PRIORITY_NOTIFICATION_GUARD,
                ctx -> {
                    if (NotificationGuardConfig.isDndActive()) {
                        ctx.suppressNotificationMatching(msgObj -> {
                            if (msgObj == null) return true;
                            Object owner = MappedReflect.getObject(msgObj, "MessageObject", "messageOwner");
                            long did = owner != null ? MessageObject.resolveDialogId(msgObj, owner) : 0L;
                            return NotificationGuardConfig.shouldSuppressUnderDnd(true, did);
                        });
                        return;
                    }
                    NotificationGuardConfig.State cfg = NotificationGuardConfig.load();
                    if (!cfg.enabled || (!cfg.silenceNonContacts && !cfg.ignoreMentionsInMuted)) return;

                    try {
                        int account = ctx.account;
                        long selfId = UserConfig.getInstance(account).getClientUserId();
                        MessagesController mc = MessagesController.getInstance(account);
                        if (mc == null) return;

                        // Rule A: Ignore mentions/replies in muted groups/channels (keeps observer pipeline intact)
                        if (cfg.ignoreMentionsInMuted) {
                            ctx.suppressNotificationMatching(msgObj -> {
                                if (msgObj == null) return false;
                                Object owner = MappedReflect.getObject(msgObj, "MessageObject", "messageOwner");
                                if (owner == null) return false;
                                long did = MessageObject.resolveDialogId(msgObj, owner);
                                if (did >= 0L) return false;
                                boolean muted = isDialogMuted(mc, did);
                                boolean mentioned = MappedReflect.getBoolean(owner, "TLRPC$Message", "mentioned", false);
                                boolean isReply = MappedReflect.getObject(owner, "TLRPC$Message", "reply_to") != null;
                                return NotificationGuardConfig.shouldSuppressMutedMention(cfg, did, muted, mentioned || isReply);
                            });
                        }

                        // Rule B: Silence non-contact DMs (keeps bots, contacts, reminders, 777000 audible)
                        if (cfg.silenceNonContacts) {
                            for (Object msgObj : ctx.getNotifyMessages()) {
                                if (msgObj == null) continue;
                                Object owner = MappedReflect.getObject(msgObj, "MessageObject", "messageOwner");
                                if (owner == null) continue;
                                long did = MessageObject.resolveDialogId(msgObj, owner);
                                if (did <= 0L) continue;
                                Object user = mc.getUser(did);
                                if (user == null) continue;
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
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                });

        // 2. Suppress in-chat sound while Do Not Disturb is active
        Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATIONS_CONTROLLER, Utils.classLoader, false);
        if (ncCls == null) return;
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
}
