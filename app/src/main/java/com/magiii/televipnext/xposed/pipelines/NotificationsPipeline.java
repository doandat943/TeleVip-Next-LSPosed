package com.magiii.televipnext.xposed.pipelines;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import com.magiii.televipnext.xposed.HMethod;

/**
 * Single unified hook dispatcher on {@code NotificationsController#processNewMessages}.
 * Separates notification-only suppression (DND/silencing) from complete message dropping
 * (Hidden Chats / spam filters) and guarantees {@link CountDownLatch} release on cancel.
 */
public final class NotificationsPipeline {

    public static final int PRIORITY_HIDDEN_CHATS = 100;
    public static final int PRIORITY_MESSAGE_FILTER = 200;
    public static final int PRIORITY_NOTIFICATION_GUARD = 300;
    public static final int PRIORITY_AUTO_REPLY = 400;
    public static final int PRIORITY_AUTO_FORWARD = 500;

    private static final String EXTRA_CTX = "np_ctx";
    private static final AtomicLong NEXT_SEQ = new AtomicLong(0L);
    private static final Object LOCK = new Object();

    private static volatile FilterEntry[] filterEntries = new FilterEntry[0];
    private static volatile ObserverEntry[] observerEntries = new ObserverEntry[0];
    private static volatile boolean hookInstalled = false;

    public interface Filter {
        void onBeforeProcess(NotificationContext ctx);
    }

    public interface Observer {
        void onMessagesProcessed(NotificationContext ctx);
    }

    public static final class FilterEntry implements PipelineSupport.EntryMeta {
        public final String id;
        public final int priority;
        public final long seq;
        public final Filter filter;

        public FilterEntry(String id, int priority, long seq, Filter filter) {
            this.id = id;
            this.priority = priority;
            this.seq = seq;
            this.filter = filter;
        }

        @Override public String id() { return id; }
        @Override public int priority() { return priority; }
        @Override public long seq() { return seq; }
    }

    public static final class ObserverEntry implements PipelineSupport.EntryMeta {
        public final String id;
        public final int priority;
        public final long seq;
        public final Observer observer;

        public ObserverEntry(String id, int priority, long seq, Observer observer) {
            this.id = id;
            this.priority = priority;
            this.seq = seq;
            this.observer = observer;
        }

        @Override public String id() { return id; }
        @Override public int priority() { return priority; }
        @Override public long seq() { return seq; }
    }

    public static final class NotificationContext {
        public final Object controller;
        public final int account;
        public final Object[] args;
        private ArrayList<Object> notifyMessages;
        private ArrayList<Object> observerMessages;
        private boolean notifyModified;
        private boolean suppressAllNotifications;

        public NotificationContext(
                Object controller, int account, Object[] args, ArrayList<Object> rawMessages) {
            this.controller = controller;
            this.account = account;
            this.args = args;
            ArrayList<Object> safe = rawMessages != null ? rawMessages : new ArrayList<>(0);
            this.notifyMessages = safe;
            this.observerMessages = safe;
        }

        public List<Object> getNotifyMessages() {
            return notifyMessages;
        }

        public ArrayList<Object> getNotifyMessagesMutableCopy() {
            return notifyMessages;
        }

        public List<Object> getObserverMessages() {
            return observerMessages;
        }

        public boolean isNotifyModified() {
            return notifyModified;
        }

        public boolean isSuppressAllNotifications() {
            return suppressAllNotifications;
        }

        /**
         * Suppresses Telegram notifications for the entire batch while keeping
         * {@link #getObserverMessages()} intact for Auto-Reply / Auto-Forward observers.
         */
        public void suppressAllNotifications() {
            this.suppressAllNotifications = true;
        }

        /**
         * Removes matching items from BOTH notifications and downstream observers.
         */
        public int dropCompletely(Predicate<Object> predicate) {
            if (predicate == null) return 0;
            boolean sameList = (observerMessages == notifyMessages);
            ArrayList<Object> nextNotify = filterOut(notifyMessages, predicate);
            int removedNotify = 0;
            if (nextNotify != null) {
                removedNotify = notifyMessages.size() - nextNotify.size();
                notifyMessages = nextNotify;
                notifyModified = true;
                if (nextNotify.isEmpty()) {
                    suppressAllNotifications = true;
                }
            }
            ArrayList<Object> nextObs = (sameList && nextNotify != null)
                    ? nextNotify
                    : (sameList ? null : filterOut(observerMessages, predicate));
            int removedObs = 0;
            if (nextObs != null) {
                removedObs = observerMessages.size() - nextObs.size();
                observerMessages = nextObs;
            }
            return Math.max(removedNotify, removedObs);
        }

        /**
         * Suppresses notifications for matching items while keeping them visible to observers.
         */
        public int suppressNotificationMatching(Predicate<Object> predicate) {
            if (predicate == null) return 0;
            ArrayList<Object> nextNotify = filterOut(notifyMessages, predicate);
            if (nextNotify == null) return 0;
            int removed = notifyMessages.size() - nextNotify.size();
            notifyMessages = nextNotify;
            notifyModified = true;
            if (nextNotify.isEmpty()) {
                suppressAllNotifications = true;
            }
            return removed;
        }

        private static ArrayList<Object> filterOut(
                ArrayList<Object> source, Predicate<Object> dropPredicate) {
            if (source == null || source.isEmpty()) return null;
            ArrayList<Object> kept = null;
            for (int i = 0, n = source.size(); i < n; i++) {
                Object item = source.get(i);
                boolean drop = false;
                try {
                    drop = dropPredicate.test(item);
                } catch (Throwable ignored) {}
                if (drop) {
                    if (kept == null) {
                        kept = new ArrayList<>(n);
                        for (int j = 0; j < i; j++) {
                            kept.add(source.get(j));
                        }
                    }
                } else if (kept != null) {
                    kept.add(item);
                }
            }
            return kept;
        }
    }

    private NotificationsPipeline() {}

    public static void registerFilter(String id, int priority, Filter filter) {
        if (id == null || id.isEmpty() || filter == null) return;
        synchronized (LOCK) {
            FilterEntry added = new FilterEntry(id, priority, NEXT_SEQ.incrementAndGet(), filter);
            List<FilterEntry> next = PipelineSupport.upsertSorted(Arrays.asList(filterEntries), added);
            filterEntries = next.toArray(new FilterEntry[0]);
        }
        ensureHookInstalled();
    }

    public static void registerObserver(String id, int priority, Observer observer) {
        if (id == null || id.isEmpty() || observer == null) return;
        synchronized (LOCK) {
            ObserverEntry added = new ObserverEntry(id, priority, NEXT_SEQ.incrementAndGet(), observer);
            List<ObserverEntry> next = PipelineSupport.upsertSorted(Arrays.asList(observerEntries), added);
            observerEntries = next.toArray(new ObserverEntry[0]);
        }
        ensureHookInstalled();
    }

    public static void dispatchFilters(List<FilterEntry> filters, NotificationContext ctx) {
        if (filters == null || filters.isEmpty() || ctx == null) return;
        for (int i = 0, n = filters.size(); i < n; i++) {
            FilterEntry e = filters.get(i);
            if (e == null || e.filter == null) continue;
            try {
                e.filter.onBeforeProcess(ctx);
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    public static void dispatchFilters(FilterEntry[] filters, NotificationContext ctx) {
        if (filters == null || filters.length == 0 || ctx == null) return;
        for (int i = 0; i < filters.length; i++) {
            FilterEntry e = filters[i];
            if (e == null || e.filter == null) continue;
            try {
                e.filter.onBeforeProcess(ctx);
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    public static void dispatchObservers(List<ObserverEntry> observers, NotificationContext ctx) {
        if (observers == null || observers.isEmpty() || ctx == null) return;
        for (int i = 0, n = observers.size(); i < n; i++) {
            ObserverEntry e = observers.get(i);
            if (e == null || e.observer == null) continue;
            try {
                e.observer.onMessagesProcessed(ctx);
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    public static void dispatchObservers(ObserverEntry[] observers, NotificationContext ctx) {
        if (observers == null || observers.length == 0 || ctx == null) return;
        for (int i = 0; i < observers.length; i++) {
            ObserverEntry e = observers[i];
            if (e == null || e.observer == null) continue;
            try {
                e.observer.onMessagesProcessed(ctx);
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    public static void resetForTest() {
        synchronized (LOCK) {
            filterEntries = new FilterEntry[0];
            observerEntries = new ObserverEntry[0];
        }
    }

    private static void ensureHookInstalled() {
        if (hookInstalled) return;
        synchronized (LOCK) {
            if (hookInstalled) return;
            Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATIONS_CONTROLLER, Utils.classLoader, false);
            if (ncCls == null) return;
            String procName = Obfuscate.getMethodName("NotificationsController", "processNewMessages");
            int hooked = 0;
            for (Method m : ncCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers())) continue;
                String n = m.getName();
                if ((procName == null || !procName.equals(n)) && !"processNewMessages".equals(n)) {
                    continue;
                }
                Class<?>[] pt = m.getParameterTypes();
                if (m.getReturnType() != void.class
                        || (pt.length != 4 && pt.length != 5)
                        || !ArrayList.class.isAssignableFrom(pt[0])
                        || pt[1] != boolean.class
                        || pt[2] != boolean.class
                        || pt[3] != CountDownLatch.class) {
                    continue;
                }
                try {
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        @SuppressWarnings("unchecked")
                        protected void beforeMethod(MethodHookParam param) {
                            FilterEntry[] fSnap = filterEntries;
                            ObserverEntry[] oSnap = observerEntries;
                            if (fSnap.length == 0 && oSnap.length == 0) return;
                            if (param.args == null || param.args.length < 1
                                    || !(param.args[0] instanceof ArrayList<?>)) {
                                return;
                            }
                            int rawAcc = MessagesStorage.resolveAccountFromController(param.thisObject);
                            int acc = rawAcc >= 0 ? rawAcc : UserConfig.getSelectedAccount();
                            NotificationContext ctx = new NotificationContext(
                                    param.thisObject, acc, param.args, (ArrayList<Object>) param.args[0]);
                            if (fSnap.length > 0) {
                                dispatchFilters(fSnap, ctx);
                            }
                            if (ctx.isSuppressAllNotifications()
                                    || (ctx.isNotifyModified() && ctx.getNotifyMessages().isEmpty())) {
                                releaseCountDownLatches(param.args);
                                param.setResult(null);
                                if (oSnap.length > 0 && !ctx.getObserverMessages().isEmpty()) {
                                    dispatchObservers(oSnap, ctx);
                                }
                                return;
                            }
                            if (ctx.isNotifyModified()) {
                                param.args[0] = ctx.getNotifyMessagesMutableCopy();
                            }
                            param.setObjectExtra(EXTRA_CTX, ctx);
                        }

                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            NotificationContext ctx = (NotificationContext) param.getObjectExtra(EXTRA_CTX);
                            if (ctx == null) return;
                            ObserverEntry[] oSnap = observerEntries;
                            if (oSnap.length > 0 && !ctx.getObserverMessages().isEmpty()) {
                                dispatchObservers(oSnap, ctx);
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

    private static void releaseCountDownLatches(Object[] args) {
        if (args == null) return;
        for (Object arg : args) {
            if (arg instanceof CountDownLatch) {
                ((CountDownLatch) arg).countDown();
            }
        }
    }
}
