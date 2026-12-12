package com.magiii.televipnext.hooks;

import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Single unified hook dispatcher on {@code SendMessagesHelper#sendMessage(SendMessageParams)}.
 * Guarantees deterministic ordering across guards, rewriting interceptors, translation, and splitting.
 */
public final class SendMessagePipeline {

    public static final int PRIORITY_PHOTO_CROP_GUARD = 100;
    public static final int PRIORITY_VOICE_DICTATION = 150;
    public static final int PRIORITY_CONFIRM_SENDING = 200;
    public static final int PRIORITY_SAVE_EDITS = 250;
    public static final int PRIORITY_MENTION_BY_ID = 300;
    public static final int PRIORITY_CLEAN_LINKS = 350;
    public static final int PRIORITY_COMPOSE_TRANSLATE = 400;
    public static final int PRIORITY_AUTO_SPLIT = 500;

    private static final AtomicLong NEXT_SEQ = new AtomicLong(0L);
    private static final Object LOCK = new Object();

    private static volatile Entry[] entries = new Entry[0];
    private static volatile boolean hookInstalled = false;
    private static volatile Method targetMethod;

    public interface Interceptor {
        void onBeforeSend(SendContext ctx);
    }

    public static final class Entry implements PipelineSupport.EntryMeta {
        public final String id;
        public final int priority;
        public final long seq;
        public final Interceptor interceptor;

        public Entry(String id, int priority, long seq, Interceptor interceptor) {
            this.id = id;
            this.priority = priority;
            this.seq = seq;
            this.interceptor = interceptor;
        }

        @Override public String id() { return id; }
        @Override public int priority() { return priority; }
        @Override public long seq() { return seq; }
    }

    public static final class SendContext {
        public final Object helper;
        public final Object sendParams;
        public final Method targetMethod;
        public final int account;
        private boolean cancelled;

        public SendContext(Object helper, Object sendParams, Method targetMethod, int account) {
            this.helper = helper;
            this.sendParams = sendParams;
            this.targetMethod = targetMethod;
            this.account = account;
        }

        public void cancel() {
            this.cancelled = true;
        }

        public boolean isCancelled() {
            return cancelled;
        }
    }

    private SendMessagePipeline() {}

    public static void register(String id, int priority, Interceptor interceptor) {
        if (id == null || id.isEmpty() || interceptor == null) return;
        synchronized (LOCK) {
            Entry added = new Entry(id, priority, NEXT_SEQ.incrementAndGet(), interceptor);
            List<Entry> next = PipelineSupport.upsertSorted(Arrays.asList(entries), added);
            entries = next.toArray(new Entry[0]);
        }
        ensureHookInstalled();
    }

    public static Method getTargetMethod() {
        Method cached = targetMethod;
        if (cached != null) return cached;
        synchronized (LOCK) {
            if (targetMethod != null) return targetMethod;
            Class<?> smhCls = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
            Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
            if (smhCls == null || paramsCls == null) return null;

            String sendName = Obfuscate.getMethodName("SendMessagesHelper", "sendMessageParams");
            Method found = null;
            for (String candidate : new String[]{sendName, "sendMessage"}) {
                if (candidate == null || candidate.isEmpty() || "sendMessageParams".equals(candidate)) {
                    continue;
                }
                Method m = ReflectHelper.findMethodInHierarchy(smhCls, candidate, paramsCls);
                if (m != null && !Modifier.isStatic(m.getModifiers())) {
                    found = m;
                    break;
                }
            }
            if (found == null) {
                for (Method m : smhCls.getDeclaredMethods()) {
                    if (!Modifier.isStatic(m.getModifiers())
                            && m.getReturnType() == void.class
                            && m.getParameterCount() == 1
                            && m.getParameterTypes()[0] == paramsCls) {
                        found = m;
                        break;
                    }
                }
            }
            if (found != null) {
                found.setAccessible(true);
                targetMethod = found;
            }
            return targetMethod;
        }
    }

    public static boolean dispatchBeforeSend(List<Entry> entryList, SendContext ctx) {
        if (entryList == null || entryList.isEmpty() || ctx == null) return false;
        for (int i = 0, n = entryList.size(); i < n; i++) {
            Entry e = entryList.get(i);
            if (e == null || e.interceptor == null) continue;
            try {
                e.interceptor.onBeforeSend(ctx);
            } catch (Throwable t) {
                Logger.e(t);
            }
            if (ctx.isCancelled()) return true;
        }
        return false;
    }

    public static boolean dispatchBeforeSend(Entry[] entryArr, SendContext ctx) {
        if (entryArr == null || entryArr.length == 0 || ctx == null) return false;
        for (int i = 0; i < entryArr.length; i++) {
            Entry e = entryArr[i];
            if (e == null || e.interceptor == null) continue;
            try {
                e.interceptor.onBeforeSend(ctx);
            } catch (Throwable t) {
                Logger.e(t);
            }
            if (ctx.isCancelled()) return true;
        }
        return false;
    }

    public static List<Entry> snapshotEntriesForTest() {
        return Collections.unmodifiableList(new ArrayList<>(Arrays.asList(entries)));
    }

    public static void resetForTest() {
        synchronized (LOCK) {
            entries = new Entry[0];
        }
    }

    private static void ensureHookInstalled() {
        if (hookInstalled) return;
        synchronized (LOCK) {
            if (hookInstalled) return;
            Method m = getTargetMethod();
            Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
            if (m == null || paramsCls == null) return;
            try {
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        Entry[] snapshot = entries;
                        if (snapshot.length == 0 || param.args == null
                                || param.args.length < 1 || param.args[0] == null) {
                            return;
                        }
                        if (!paramsCls.isInstance(param.args[0])) return;
                        int rawAcc = MessagesStorage.resolveAccountFromController(param.thisObject);
                        int acc = rawAcc >= 0 ? rawAcc : UserConfig.getSelectedAccount();
                        Method mRef = param.method instanceof Method ? (Method) param.method : m;
                        SendContext ctx = new SendContext(param.thisObject, param.args[0], mRef, acc);
                        if (dispatchBeforeSend(snapshot, ctx)) {
                            param.setResult(null);
                        }
                    }
                });
                hookInstalled = true;
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }
}
