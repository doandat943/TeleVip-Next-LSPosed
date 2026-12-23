package com.magiii.televipnext.xposed.pipelines;

import android.content.Context;
import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Single Source of Truth lifecycle tracker for live Telegram {@code ChatActivity} fragments.
 *
 * <p>Hooks {@code ChatActivity#createView}, {@code BaseFragment#onResume}, and
 * {@code BaseFragment#onFragmentDestroy} once instead of installing duplicate fragment trackers
 * across AI and Translator features.</p>
 */
public final class ActiveChatTracker {

    public interface CreateViewListener {
        void onChatViewCreated(Object chatFragment, int account, long dialogId);
    }

    public interface CreateViewBeforeListener {
        /** Returns a replacement view to short-circuit {@code ChatActivity#createView}, or {@code null}. */
        View onBeforeChatCreateView(Object chatFragment, Context context);
    }

    public interface CreateViewAnyListener {
        void onChatViewCreatedAny(Object chatFragment, int account, long dialogId);
    }

    private static final Object ACTIVE_LOCK = new Object();
    private static volatile WeakReference<Object> activeChatRef = new WeakReference<>(null);
    private static volatile int activeAccount = -1;
    private static volatile long activeDialogId = 0L;

    private static final Map<String, WeakReference<Object>> FRAGMENTS_BY_DIALOG = new ConcurrentHashMap<>();
    private static final CopyOnWriteArrayList<CreateViewListener> CREATE_VIEW_LISTENERS = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<CreateViewBeforeListener> CREATE_VIEW_BEFORE_LISTENERS = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<CreateViewAnyListener> CREATE_VIEW_ANY_LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile boolean initialized = false;

    private ActiveChatTracker() {}

    public static synchronized void ensureInitialized() {
        if (initialized) return;
        initialized = true;
        try {
            Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            if (chatCls == null) return;

            String createViewName = Obfuscate.getMethodName("ChatActivity", "createView");
            Method cv = ReflectHelper.findMethodInHierarchy(chatCls, createViewName, Context.class);
            if (cv == null && !"createView".equals(createViewName)) {
                cv = ReflectHelper.findMethodInHierarchy(chatCls, "createView", Context.class);
            }
            if (cv != null) {
                HMethod.hookMethod(cv, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (CREATE_VIEW_BEFORE_LISTENERS.isEmpty()) return;
                        Object frag = param.thisObject;
                        if (frag == null || !chatCls.isInstance(frag)) return;
                        Context ctx = (param.args != null && param.args.length > 0 && param.args[0] instanceof Context)
                                ? (Context) param.args[0] : null;
                        for (CreateViewBeforeListener l : CREATE_VIEW_BEFORE_LISTENERS) {
                            try {
                                View replacement = l.onBeforeChatCreateView(frag, ctx);
                                if (replacement != null) {
                                    param.setResult(replacement);
                                    return;
                                }
                            } catch (Throwable t) {
                                Logger.e(t);
                            }
                        }
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        Object frag = param.thisObject;
                        if (frag == null || !chatCls.isInstance(frag)) return;
                        ChatActivity chat = new ChatActivity(frag);
                        int account = chat.getCurrentAccount();
                        long dialogId = chat.getDialogId();
                        record(frag, account, dialogId);
                        for (CreateViewAnyListener l : CREATE_VIEW_ANY_LISTENERS) {
                            try {
                                l.onChatViewCreatedAny(frag, account, dialogId);
                            } catch (Throwable t) {
                                Logger.e(t);
                            }
                        }
                        if (dialogId != 0L) {
                            for (CreateViewListener l : CREATE_VIEW_LISTENERS) {
                                try {
                                    l.onChatViewCreated(frag, account, dialogId);
                                } catch (Throwable t) {
                                    Logger.e(t);
                                }
                            }
                        }
                    }
                });
            }

            FragmentLifecyclePipeline.registerOnResumeAfter(frag -> {
                if (chatCls.isInstance(frag)) {
                    record(frag);
                } else {
                    clearActiveForeground();
                }
            });
            FragmentLifecyclePipeline.registerOnDestroyBefore(frag -> {
                synchronized (ACTIVE_LOCK) {
                    if (activeChatRef.get() == frag) {
                        activeChatRef = new WeakReference<>(null);
                        activeAccount = -1;
                        activeDialogId = 0L;
                    }
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static void registerCreateViewListener(CreateViewListener listener) {
        if (listener == null) return;
        ensureInitialized();
        CREATE_VIEW_LISTENERS.addIfAbsent(listener);
    }

    public static void registerCreateViewBeforeListener(CreateViewBeforeListener listener) {
        if (listener == null) return;
        ensureInitialized();
        CREATE_VIEW_BEFORE_LISTENERS.addIfAbsent(listener);
    }

    public static void registerCreateViewAnyListener(CreateViewAnyListener listener) {
        if (listener == null) return;
        ensureInitialized();
        CREATE_VIEW_ANY_LISTENERS.addIfAbsent(listener);
    }

    public static void record(Object chatFrag) {
        if (chatFrag == null) return;
        try {
            ChatActivity chat = new ChatActivity(chatFrag);
            record(chatFrag, chat.getCurrentAccount(), chat.getDialogId());
        } catch (Throwable ignored) {}
    }

    public static void record(Object chatFrag, int account, long dialogId) {
        if (chatFrag == null) return;
        synchronized (ACTIVE_LOCK) {
            activeChatRef = new WeakReference<>(chatFrag);
            activeAccount = account;
            activeDialogId = dialogId;
        }
        if (dialogId != 0L) {
            pruneDeadEntries();
            FRAGMENTS_BY_DIALOG.put(dialogKey(account, dialogId), new WeakReference<>(chatFrag));
        }
    }

    private static void clearActiveForeground() {
        synchronized (ACTIVE_LOCK) {
            activeChatRef = new WeakReference<>(null);
            activeAccount = -1;
            activeDialogId = 0L;
        }
    }

    public static Object getActiveChatFragment() {
        synchronized (ACTIVE_LOCK) {
            return activeChatRef.get();
        }
    }

    public static int getActiveAccount() {
        synchronized (ACTIVE_LOCK) {
            return activeChatRef.get() != null ? activeAccount : -1;
        }
    }

    public static long getActiveDialogId() {
        synchronized (ACTIVE_LOCK) {
            Object frag = activeChatRef.get();
            if (frag == null) return 0L;
            if (activeDialogId != 0L) return activeDialogId;
            try {
                long did = new ChatActivity(frag).getDialogId();
                activeDialogId = did;
                return did;
            } catch (Throwable ignored) {
                return 0L;
            }
        }
    }

    public static Object getChatFragment(int account, long dialogId) {
        if (dialogId == 0L) return null;
        WeakReference<Object> ref = FRAGMENTS_BY_DIALOG.get(dialogKey(account, dialogId));
        Object frag = ref != null ? ref.get() : null;
        if (frag != null) return frag;
        synchronized (ACTIVE_LOCK) {
            Object active = activeChatRef.get();
            if (active != null && activeDialogId == dialogId && (activeAccount < 0 || activeAccount == account)) {
                return active;
            }
        }
        return null;
    }

    public static Object getChatFragmentForDialog(long dialogId) {
        synchronized (ACTIVE_LOCK) {
            Object active = activeChatRef.get();
            if (active != null && (dialogId == 0L || activeDialogId == dialogId)) {
                return active;
            }
        }
        if (dialogId == 0L) return null;
        String suffix = ":" + dialogId;
        for (Map.Entry<String, WeakReference<Object>> e : FRAGMENTS_BY_DIALOG.entrySet()) {
            if (e.getKey().endsWith(suffix)) {
                Object frag = e.getValue() != null ? e.getValue().get() : null;
                if (frag != null) return frag;
            }
        }
        return null;
    }

    private static String dialogKey(int account, long dialogId) {
        return account + ":" + dialogId;
    }

    private static void pruneDeadEntries() {
        if (FRAGMENTS_BY_DIALOG.size() <= 16) return;
        for (Map.Entry<String, WeakReference<Object>> e : FRAGMENTS_BY_DIALOG.entrySet()) {
            WeakReference<Object> ref = e.getValue();
            if (ref == null || ref.get() == null) {
                FRAGMENTS_BY_DIALOG.remove(e.getKey(), ref);
            }
        }
    }
}
