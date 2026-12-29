package com.magiii.televipnext.xposed.pipelines;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import com.magiii.televipnext.xposed.HMethod;

/**
 * Single unified Xposed dispatch hub on {@code ConnectionsManager#sendRequestInternal}.
 * Replaces 13 independent per-feature hooks with priority-ordered interceptors and
 * zero-allocation lock-free hot-path dispatch.
 */
public final class OutgoingRpcPipeline {

    public static final int PRIORITY_PRIVACY_SHIELD = 100;
    public static final int PRIORITY_CLEAN_LINKS = 150;
    public static final int PRIORITY_CONFIRM_PAID_REACTION = 175;
    public static final int PRIORITY_GHOST_MODE = 200;
    public static final int PRIORITY_SPONSORED_ADS = 250;
    public static final int PRIORITY_TRANSLATOR = 300;
    public static final int PRIORITY_NATIVE_AI = 310;
    public static final int PRIORITY_CHAT_UX = 400;
    public static final int PRIORITY_STORY_GUARD = 410;
    public static final int PRIORITY_LOCAL_PREMIUM = 415;
    public static final int PRIORITY_FOLDER_ORDER = 420;
    public static final int PRIORITY_AUTO_CATEGORY_FOLDERS = 424;
    public static final int PRIORITY_LOCAL_FOLDERS = 425;
    public static final int PRIORITY_LOCAL_STICKERS = 426;
    public static final int PRIORITY_DOWNLOAD_SPEED = 430;
    public static final int PRIORITY_SAVE_EDITS = 500;
    public static final int PRIORITY_OUTGOING_READ_TIME = 510;
    public static final int PRIORITY_MESSAGE_FILTER_SEARCH = 520;

    private static final AtomicInteger SYNTHETIC_REQ_ID = new AtomicInteger(920_000);
    private static final AtomicLong NEXT_SEQ = new AtomicLong(0L);
    private static final Object LOCK = new Object();

    private static volatile Entry[] entries = new Entry[0];
    private static volatile boolean hookInstalled = false;

    public interface Interceptor {
        void onBeforeSend(RpcContext ctx);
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

    public static final class RpcContext {
        public final Object connectionsManager;
        public final Method targetMethod;
        public final int rawAccount;
        public final int account;
        public final Object request;
        public final Object[] args;
        public final int delegateArgIndex;
        public final boolean returnsInt;
        private boolean cancelled;
        private Object cancelResult;

        public RpcContext(
                Object connectionsManager,
                int rawAccount,
                int account,
                Object request,
                Object[] args,
                int delegateArgIndex,
                boolean returnsInt) {
            this(connectionsManager, null, rawAccount, account, request, args, delegateArgIndex, returnsInt);
        }

        public RpcContext(
                Object connectionsManager,
                Method targetMethod,
                int rawAccount,
                int account,
                Object request,
                Object[] args,
                int delegateArgIndex,
                boolean returnsInt) {
            this.connectionsManager = connectionsManager;
            this.targetMethod = targetMethod;
            this.rawAccount = rawAccount;
            this.account = account;
            this.request = request;
            this.args = args;
            this.delegateArgIndex = delegateArgIndex;
            this.returnsInt = returnsInt;
        }

        public Object replay() throws Throwable {
            if (connectionsManager == null || targetMethod == null || args == null) {
                return null;
            }
            targetMethod.setAccessible(true);
            return targetMethod.invoke(connectionsManager, args);
        }

        public Object getDelegate() {
            return delegateArgIndex >= 0 && args != null && args.length > delegateArgIndex
                    ? args[delegateArgIndex]
                    : null;
        }

        public void setDelegate(Object delegate) {
            if (delegateArgIndex >= 0 && args != null && args.length > delegateArgIndex) {
                args[delegateArgIndex] = delegate;
            }
        }

        public void cancelVoid() {
            this.cancelled = true;
            this.cancelResult = null;
        }

        public void cancel(Object result) {
            this.cancelled = true;
            this.cancelResult = result;
        }

        public void cancelWithSyntheticId() {
            this.cancelled = true;
            this.cancelResult = returnsInt ? SYNTHETIC_REQ_ID.incrementAndGet() : null;
        }

        public boolean isCancelled() {
            return cancelled;
        }

        public Object getCancelResult() {
            return cancelResult;
        }
    }

    private OutgoingRpcPipeline() {}

    public static void register(String id, int priority, Interceptor interceptor) {
        if (id == null || id.isEmpty() || interceptor == null) return;
        synchronized (LOCK) {
            Entry added = new Entry(id, priority, NEXT_SEQ.incrementAndGet(), interceptor);
            List<Entry> next = PipelineSupport.upsertSorted(Arrays.asList(entries), added);
            entries = next.toArray(new Entry[0]);
        }
        ensureHookInstalled();
    }

    public static boolean dispatchBeforeSend(List<Entry> entryList, RpcContext ctx) {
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

    public static boolean dispatchBeforeSend(Entry[] entryArr, RpcContext ctx) {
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

    public static void resetForTest() {
        synchronized (LOCK) {
            entries = new Entry[0];
        }
    }

    private static void ensureHookInstalled() {
        if (hookInstalled) return;
        synchronized (LOCK) {
            if (hookInstalled) return;
            Class<?> cmCls = ClassLoad.getClass(ClassNames.CONNECTIONS_MANAGER, Utils.classLoader, false);
            if (cmCls == null) return;

            Class<?> tlObjCls = ClassLoad.getClass(ClassNames.TL_OBJECT, Utils.classLoader, false);
            Class<?> reqDelegateCls = ClassLoad.getClass(ClassNames.REQUEST_DELEGATE, Utils.classLoader, false);
            if (tlObjCls == null) return;

            String mappedName = Obfuscate.getMethodName("ConnectionsManager", "sendRequestInternal");
            Class<?>[] expectedTypes = new Class[]{
                    tlObjCls,
                    reqDelegateCls,
                    ClassLoad.getClass(ClassNames.REQUEST_DELEGATE_TIMESTAMP, Utils.classLoader, false),
                    ClassLoad.getClass(ClassNames.QUICK_ACK_DELEGATE, Utils.classLoader, false),
                    ClassLoad.getClass(ClassNames.WRITE_TO_SOCKET_DELEGATE, Utils.classLoader, false),
                    int.class, int.class, int.class, boolean.class, int.class
            };
            Set<Method> targets = new LinkedHashSet<>();
            if (isAllNonNull(expectedTypes)) {
                Method exact = mappedName != null
                        ? ReflectHelper.findMethodExactIfExists(cmCls, mappedName, (Object[]) expectedTypes)
                        : null;
                if (exact == null && !"sendRequestInternal".equals(mappedName)) {
                    exact = ReflectHelper.findMethodExactIfExists(cmCls, "sendRequestInternal", (Object[]) expectedTypes);
                }
                if (exact != null && !Modifier.isStatic(exact.getModifiers())) {
                    targets.add(exact);
                }
            }

            if (targets.isEmpty()) {
                for (Method m : cmCls.getDeclaredMethods()) {
                    if (Modifier.isStatic(m.getModifiers())) continue;
                    String n = m.getName();
                    if ((mappedName == null || !mappedName.equals(n)) && !"sendRequestInternal".equals(n)) {
                        continue;
                    }
                    Class<?>[] pt = m.getParameterTypes();
                    if (pt.length < 2 || !tlObjCls.isAssignableFrom(pt[0])) continue;
                    if (reqDelegateCls != null && findParamIndex(pt, reqDelegateCls) < 0) continue;
                    targets.add(m);
                }
            }

            if (targets.isEmpty()) return;

            final ThreadLocal<Boolean> inDispatch = new ThreadLocal<>();
            int hooked = 0;
            for (Method target : targets) {
                target.setAccessible(true);
                int delIdx = reqDelegateCls != null ? findParamIndex(target.getParameterTypes(), reqDelegateCls) : 1;
                if (delIdx < 0) delIdx = 1;
                final int fDelegateIdx = delIdx;
                final boolean fReturnsInt = target.getReturnType() == int.class;
                try {
                    HMethod.hookMethod(target, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (Boolean.TRUE.equals(inDispatch.get())) return;
                            Entry[] snapshot = entries;
                            if (snapshot.length == 0 || param.args == null
                                    || param.args.length == 0 || param.args[0] == null) {
                                return;
                            }
                            inDispatch.set(Boolean.TRUE);
                            try {
                                int rawAcc = MessagesStorage.resolveAccountFromController(param.thisObject);
                                int acc = rawAcc >= 0 ? rawAcc : UserConfig.getSelectedAccount();
                                RpcContext ctx = new RpcContext(
                                        param.thisObject, target, rawAcc, acc, param.args[0],
                                        param.args, fDelegateIdx, fReturnsInt);
                                if (dispatchBeforeSend(snapshot, ctx)) {
                                    param.setResult(ctx.getCancelResult());
                                }
                            } finally {
                                inDispatch.remove();
                            }
                        }
                    });
                    hooked++;
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
            if (hooked > 0) {
                hookInstalled = true;
            }
        }
    }

    private static int findParamIndex(Class<?>[] pt, Class<?> targetType) {
        for (int i = 0; i < pt.length; i++) {
            if (pt[i] == targetType) return i;
        }
        return -1;
    }

    private static boolean isAllNonNull(Class<?>[] arr) {
        for (Class<?> c : arr) {
            if (c == null) return false;
        }
        return true;
    }
}
