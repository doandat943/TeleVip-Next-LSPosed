package com.magiii.televipnext.xposed.pipelines;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Single unified Xposed dispatch hub on {@code MessagesController#processUpdateArray}.
 * Consolidates 7 independent per-feature hooks into priority-ordered lock-free snapshots.
 */
public final class UpdateArrayPipeline {

    public static final int PRIORITY_SHOW_DELETED = 100;
    public static final int PRIORITY_EDIT_HISTORY = 150;
    public static final int PRIORITY_LOCAL_READ_WATERMARK = 200;
    public static final int PRIORITY_OUTGOING_READ_TIME = 250;
    public static final int PRIORITY_LOCAL_FOLDER_ORDER = 300;
    public static final int PRIORITY_AUTO_CATEGORY_FOLDERS = 305;
    public static final int PRIORITY_LOCAL_UNLIMITED_FOLDERS = 310;
    public static final int PRIORITY_OBSERVED_LAST_SEEN = 400;
    public static final int PRIORITY_AUTO_MERGE = 450;

    private static final AtomicLong NEXT_SEQ = new AtomicLong(0L);
    private static final Object LOCK = new Object();

    private static volatile Entry[] beforeEntries = new Entry[0];
    private static volatile Entry[] afterEntries = new Entry[0];
    private static volatile boolean hookInstalled = false;

    public interface Interceptor {
        void onProcessUpdateArray(UpdateArrayContext ctx);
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

    public static final class UpdateArrayContext {
        public final Object messagesController;
        public final Object[] args;
        private int resolvedAccount = -2;

        public UpdateArrayContext(Object messagesController, Object[] args) {
            this.messagesController = messagesController;
            this.args = args;
        }

        public int getAccount() {
            if (resolvedAccount == -2) {
                int acc = messagesController != null
                        ? MessagesStorage.resolveAccountFromController(messagesController)
                        : -1;
                resolvedAccount = acc >= 0 ? acc : UserConfig.getSelectedAccount();
            }
            return resolvedAccount;
        }

        @SuppressWarnings("unchecked")
        public ArrayList<Object> getUpdates() {
            if (args == null || args.length == 0 || !(args[0] instanceof ArrayList)) {
                return null;
            }
            return (ArrayList<Object>) args[0];
        }

        public List<?> getUpdatesAsList() {
            if (args == null || args.length == 0 || !(args[0] instanceof List)) {
                return null;
            }
            return (List<?>) args[0];
        }

        public void setUpdates(ArrayList<Object> updated) {
            if (args != null && args.length > 0) {
                args[0] = updated;
            }
        }

        public List<?> getUsers() {
            if (args == null || args.length <= 1 || !(args[1] instanceof List)) {
                return null;
            }
            return (List<?>) args[1];
        }
    }

    private UpdateArrayPipeline() {}

    public static void registerBefore(String id, int priority, Interceptor interceptor) {
        if (id == null || id.isEmpty() || interceptor == null) return;
        synchronized (LOCK) {
            Entry added = new Entry(id, priority, NEXT_SEQ.incrementAndGet(), interceptor);
            List<Entry> next = PipelineSupport.upsertSorted(Arrays.asList(beforeEntries), added);
            beforeEntries = next.toArray(new Entry[0]);
        }
        ensureHookInstalled();
    }

    public static void registerAfter(String id, int priority, Interceptor interceptor) {
        if (id == null || id.isEmpty() || interceptor == null) return;
        synchronized (LOCK) {
            Entry added = new Entry(id, priority, NEXT_SEQ.incrementAndGet(), interceptor);
            List<Entry> next = PipelineSupport.upsertSorted(Arrays.asList(afterEntries), added);
            afterEntries = next.toArray(new Entry[0]);
        }
        ensureHookInstalled();
    }

    public static void dispatch(Entry[] entryArr, UpdateArrayContext ctx) {
        if (entryArr == null || entryArr.length == 0 || ctx == null) return;
        for (int i = 0; i < entryArr.length; i++) {
            Entry e = entryArr[i];
            if (e == null || e.interceptor == null) continue;
            try {
                e.interceptor.onProcessUpdateArray(ctx);
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    public static void resetForTest() {
        synchronized (LOCK) {
            beforeEntries = new Entry[0];
            afterEntries = new Entry[0];
        }
    }

    private static void ensureHookInstalled() {
        if (hookInstalled) return;
        synchronized (LOCK) {
            if (hookInstalled) return;
            Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
            if (mcCls == null) return;
            String methodName = Obfuscate.getMethodName("MessagesController", "processUpdateArray");
            if (methodName == null || methodName.isEmpty()) {
                methodName = "processUpdateArray";
            }

            BaseMethodHook hook = new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    Entry[] snap = beforeEntries;
                    if (snap.length == 0 || param.args == null || param.args.length == 0) return;
                    dispatch(snap, new UpdateArrayContext(param.thisObject, param.args));
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    Entry[] snap = afterEntries;
                    if (snap.length == 0 || param.args == null || param.args.length == 0) return;
                    dispatch(snap, new UpdateArrayContext(param.thisObject, param.args));
                }
            };

            int hooked = 0;
            String fallbackName = "processUpdateArray";
            for (Method m : ReflectHelper.getDeclaredMethodsSafe(mcCls)) {
                if (java.lang.reflect.Modifier.isStatic(m.getModifiers())) continue;
                String name = m.getName();
                if (!methodName.equals(name) && !fallbackName.equals(name)) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length < 1 || !List.class.isAssignableFrom(pt[0])) continue;
                HMethod.hookMethod(m, hook);
                hooked++;
            }
            if (hooked > 0) {
                hookInstalled = true;
            } else {
                XposedCompat.hookAllMethods(mcCls, methodName, hook);
                hookInstalled = true;
            }
        }
    }
}
