package com.magiii.televipnext.features.chats.automation;

import android.content.Context;
import android.widget.Toast;

import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.pipelines.NotificationsPipeline;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import com.magiii.televipnext.core.utils.MainThread;
/**
 * Runtime hooks for Smart Notification Controls:
 * <ul>
 *     <li>Silences non-contact DM notifications while keeping contacts, bots &amp; login codes audible</li>
 *     <li>Suppresses mention/reply notifications in muted groups and channels</li>
 *     <li>Enforces Do Not Disturb (DND) session suppression controlled from Main Menu Hub</li>
 * </ul>
 */
public final class NotificationGuardHooks {

    private static volatile boolean initialized = false;
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, MutedMethodPlan> MUTED_METHOD_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static final class MutedMethodPlan {
        final Method m3;
        final Method m2;
        final Method m1;

        MutedMethodPlan(Method m3, Method m2, Method m1) {
            this.m3 = m3;
            this.m2 = m2;
            this.m1 = m1;
        }
    }

    private static MutedMethodPlan resolveMutedMethodPlan(Class<?> mcCls) {
        MutedMethodPlan cached = MUTED_METHOD_CACHE.get(mcCls);
        if (cached != null) return cached;
        Method m3 = null, m2 = null, m1 = null;
        Class<?> chatCls = ClassLoad.getClass(ClassNames.TLRPC_CHAT, Utils.classLoader, false);
        String mapped = Obfuscate.getMethodName("MessagesController", "isDialogMuted");
        for (String name : new String[]{mapped, "isDialogMuted"}) {
            if (name == null || name.isEmpty()) continue;
            if (m3 == null && chatCls != null) {
                Method cand = ReflectHelper.findMethodExactIfExists(mcCls, name, long.class, long.class, chatCls);
                if (cand != null && !Modifier.isStatic(cand.getModifiers()) && cand.getReturnType() == boolean.class) {
                    cand.setAccessible(true);
                    m3 = cand;
                }
            }
            if (m3 == null && chatCls == null) {
                Method cand = findMutedMethod3Fallback(mcCls, name);
                if (cand != null) {
                    cand.setAccessible(true);
                    m3 = cand;
                }
            }
            if (m2 == null) {
                Method cand = ReflectHelper.findMethodExactIfExists(mcCls, name, long.class, long.class);
                if (cand != null && !Modifier.isStatic(cand.getModifiers()) && cand.getReturnType() == boolean.class) {
                    cand.setAccessible(true);
                    m2 = cand;
                }
            }
            if (m1 == null) {
                Method cand = ReflectHelper.findMethodExactIfExists(mcCls, name, long.class);
                if (cand != null && !Modifier.isStatic(cand.getModifiers()) && cand.getReturnType() == boolean.class) {
                    cand.setAccessible(true);
                    m1 = cand;
                }
            }
        }
        MutedMethodPlan plan = new MutedMethodPlan(m3, m2, m1);
        MUTED_METHOD_CACHE.put(mcCls, plan);
        return plan;
    }

    private static Method findMutedMethod3Fallback(Class<?> mcCls, String name) {
        for (Class<?> c = mcCls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || !name.equals(m.getName())
                        || m.getReturnType() != boolean.class) {
                    continue;
                }
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length == 3 && pt[0] == long.class && pt[1] == long.class && !pt[2].isPrimitive()) {
                    return m;
                }
            }
        }
        return null;
    }

    private NotificationGuardHooks() {}

    public static void toggleDndFromMenu() {
        boolean nowOn = NotificationGuardConfig.toggleDnd();
        if (nowOn) {
            init();
        }
        MainThread.post(() -> {
            try {
                Context ctx = Utils.getCurrentActivity();
                if (ctx == null) ctx = HostApplicationContext.getApplicationContext();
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

                        // Single-pass filter evaluating both muted-mention and non-contact DM rules
                        final boolean checkMutedMentions = cfg.ignoreMentionsInMuted;
                        final boolean checkNonContacts = cfg.silenceNonContacts;
                        ctx.suppressNotificationMatching(msgObj -> {
                            if (msgObj == null) return false;
                            Object owner = MappedReflect.getObject(msgObj, "MessageObject", "messageOwner");
                            if (owner == null) return false;
                            long did = MessageObject.resolveDialogId(msgObj, owner);
                            if (checkMutedMentions && did < 0L) {
                                Object replyTo = MappedReflect.getObject(owner, "TLRPC$Message", "reply_to");
                                boolean forumTopic = replyTo != null && MappedReflect.getBoolean(
                                        replyTo, "TLRPC$MessageReplyHeader", "forum_topic", false);
                                int replyToMsgId = replyTo != null ? MappedReflect.getInt(
                                        replyTo, "TLRPC$MessageReplyHeader", "reply_to_msg_id", 0) : 0;
                                int replyToTopId = replyTo != null ? MappedReflect.getInt(
                                        replyTo, "TLRPC$MessageReplyHeader", "reply_to_top_id", 0) : 0;
                                ReplyAndTopic rt = resolveReplyAndTopic(
                                        replyTo != null, forumTopic, replyToMsgId, replyToTopId);
                                boolean muted = isDialogMuted(mc, did, rt.topicId);
                                boolean mentioned = MappedReflect.getBoolean(owner, "TLRPC$Message", "mentioned", false);
                                if (NotificationGuardConfig.shouldSuppressMutedMention(
                                        cfg, did, muted, mentioned || rt.isReply)) {
                                    return true;
                                }
                            }
                            if (checkNonContacts && did > 0L) {
                                Object user = mc.getUser(did);
                                boolean isContact = user != null && (MappedReflect.getBoolean(user, "TLRPC$User", "contact", false)
                                        || MappedReflect.getBoolean(user, "TLRPC$User", "mutual_contact", false));
                                boolean isBot = user != null && MappedReflect.getBoolean(user, "TLRPC$User", "bot", false);
                                boolean isSupport = user != null && MappedReflect.getBoolean(user, "TLRPC$User", "support", false);
                                return NotificationGuardConfig.shouldSilenceNonContact(
                                        cfg, did, selfId, isContact, isBot, isSupport);
                            }
                            return false;
                        });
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

    static final class ReplyAndTopic {
        final boolean isReply;
        final long topicId;

        ReplyAndTopic(boolean isReply, long topicId) {
            this.isReply = isReply;
            this.topicId = topicId;
        }
    }

    static ReplyAndTopic resolveReplyAndTopic(
            boolean hasReplyHeader, boolean forumTopic, int replyToMsgId, int replyToTopId) {
        if (!hasReplyHeader) {
            return new ReplyAndTopic(false, 0L);
        }
        if (!forumTopic) {
            return new ReplyAndTopic(true, 0L);
        }
        long topicId = replyToTopId > 0 ? replyToTopId : Math.max(0, replyToMsgId);
        boolean actualReply = replyToTopId > 0 && replyToMsgId > 0 && replyToMsgId != replyToTopId;
        return new ReplyAndTopic(actualReply, topicId);
    }

    public static boolean isDialogMuted(MessagesController mc, long dialogId) {
        return isDialogMuted(mc, dialogId, 0L);
    }

    public static boolean isDialogMuted(MessagesController mc, long dialogId, long topicId) {
        Object rawMc = mc != null ? mc.getMessagesControllerObject() : null;
        if (rawMc != null) {
            try {
                MutedMethodPlan plan = resolveMutedMethodPlan(rawMc.getClass());
                if (plan.m3 != null) {
                    Object chatArg = null;
                    if (dialogId < 0L && dialogId != Long.MIN_VALUE) {
                        try {
                            Object rawChat = mc.getChat(-dialogId);
                            if (rawChat != null && plan.m3.getParameterTypes()[2].isInstance(rawChat)) {
                                chatArg = rawChat;
                            }
                        } catch (Throwable ignored) {}
                    }
                    return Boolean.TRUE.equals(plan.m3.invoke(rawMc, dialogId, topicId, chatArg));
                }
                if (plan.m2 != null) {
                    return Boolean.TRUE.equals(plan.m2.invoke(rawMc, dialogId, topicId));
                }
                if (topicId == 0L && plan.m1 != null) {
                    return Boolean.TRUE.equals(plan.m1.invoke(rawMc, dialogId));
                }
            } catch (Throwable ignored) {}
        }
        try {
            Context ctx = HostApplicationContext.getApplicationContext();
            if (ctx != null) {
                int acc = rawMc != null
                        ? MappedReflect.getInt(rawMc, "BaseController", "currentAccount", UserConfig.getSelectedAccount())
                        : UserConfig.getSelectedAccount();
                String prefsName = acc == 0 ? "Notifications" : ("Notifications" + acc);
                android.content.SharedPreferences sp = ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE);
                int nowSec = (int) (System.currentTimeMillis() / 1000L);
                if (topicId != 0L) {
                    String topicNotifyKey = "notify2_" + dialogId + "_" + topicId;
                    if (sp.contains(topicNotifyKey)) {
                        int topicNotify = sp.getInt(topicNotifyKey, 0);
                        if (topicNotify == 2) return true;
                        if (topicNotify == 3) {
                            return sp.getInt("notifyuntil_" + dialogId + "_" + topicId, 0) > nowSec;
                        }
                        return false;
                    }
                }
                int notify = sp.getInt("notify2_" + dialogId, 0);
                if (notify == 2) return true;
                if (notify == 3) {
                    int until = sp.getInt("notifyuntil_" + dialogId, 0);
                    return until > nowSec;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }
}
