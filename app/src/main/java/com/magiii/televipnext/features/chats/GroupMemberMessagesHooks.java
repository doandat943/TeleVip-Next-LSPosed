package com.magiii.televipnext.features.chats;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.menus.MenuHubConfig;
import com.magiii.televipnext.settings.NativeFeatureNavigator;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.telegram.virtuals.ui.ProfileActivity;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Adds a "Messages from Sender" option to group member menus in both {@code ProfileActivity}
 * (the Members tab &amp; member search) and {@code ChatUsersActivity} (dedicated Members/Admins/Restricted
 * screens), navigating straight back to the group's {@code ChatActivity} and opening the filtered
 * single-user message list view.
 */
public final class GroupMemberMessagesHooks {

    private static final String EXTRA_PENDING_MENU = "televip_member_search_ctx";
    private static final long[] FRESH_CHAT_POLL_DELAYS_MS = {0L, 40L, 80L, 140L, 240L};

    private static final class PendingMemberMenu {
        final Object fragment;
        final int account;
        final long chatId;
        final long senderId;
        final View anchorView;
        final boolean resultOnly;
        boolean injected;

        PendingMemberMenu(
                Object fragment,
                int account,
                long chatId,
                long senderId,
                View anchorView,
                boolean resultOnly) {
            this.fragment = fragment;
            this.account = account;
            this.chatId = chatId;
            this.senderId = senderId;
            this.anchorView = anchorView;
            this.resultOnly = resultOnly;
        }
    }

    public static final class FragmentStackPlan {
        public final boolean valid;
        public final boolean reuseExisting;
        public final int targetIndex;
        public final long targetChatId;
        public final List<Integer> intermediateIndicesToRemove;
        public final boolean shouldFinishTop;

        private FragmentStackPlan(
                boolean valid,
                boolean reuseExisting,
                int targetIndex,
                long targetChatId,
                List<Integer> intermediateIndicesToRemove,
                boolean shouldFinishTop) {
            this.valid = valid;
            this.reuseExisting = reuseExisting;
            this.targetIndex = targetIndex;
            this.targetChatId = targetChatId;
            this.intermediateIndicesToRemove = intermediateIndicesToRemove != null
                    ? Collections.unmodifiableList(intermediateIndicesToRemove)
                    : Collections.emptyList();
            this.shouldFinishTop = shouldFinishTop;
        }

        static FragmentStackPlan invalid() {
            return new FragmentStackPlan(false, false, -1, 0L, Collections.emptyList(), false);
        }

        static FragmentStackPlan reuse(
                int targetIndex,
                long targetChatId,
                List<Integer> intermediateIndicesToRemove,
                boolean shouldFinishTop) {
            return new FragmentStackPlan(
                    true, true, targetIndex, targetChatId, intermediateIndicesToRemove, shouldFinishTop);
        }

        static FragmentStackPlan openFresh(long targetChatId) {
            return new FragmentStackPlan(true, false, -1, targetChatId, Collections.emptyList(), false);
        }
    }

    private static final ThreadLocal<PendingMemberMenu> PENDING_MEMBER_MENU = new ThreadLocal<>();

    private static volatile boolean initialized = false;
    private static volatile Method itemOptionsAddIconMethod;
    private static volatile Method itemOptionsMakeMethod;
    private static volatile Method itemOptionsShowMethod;

    private GroupMemberMessagesHooks() {}

    // -------------------------------------------------------------------------
    // Pure-Java testable domain helpers
    // -------------------------------------------------------------------------

    public static boolean isFeatureEnabled(MenuHubConfig.State state) {
        if (state == null) return true;
        return !MenuHubConfig.isHidden(state, MenuHubConfig.Scope.MESSAGE, MenuHubConfig.MSG_SEARCH_SENDER)
                || !MenuHubConfig.isHidden(state, MenuHubConfig.Scope.CHAT, MenuHubConfig.CHAT_SEARCH_BY_SENDER);
    }

    public static boolean isEligibleGroupContext(
            long chatId, boolean isBroadcastChannel, int selectType, long senderId) {
        return chatId > 0L && !isBroadcastChannel && selectType == 0 && senderId != 0L;
    }

    public static long resolveParticipantPeerId(
            long chatParticipantUserId,
            long channelPeerUserId,
            long channelPeerChannelId,
            long channelPeerChatId) {
        if (chatParticipantUserId != 0L) return chatParticipantUserId;
        if (channelPeerUserId > 0L) return channelPeerUserId;
        if (channelPeerChannelId > 0L) return -channelPeerChannelId;
        if (channelPeerChatId > 0L) return -channelPeerChatId;
        return 0L;
    }

    /**
     * Plans how to navigate from a member-list screen back to {@code targetChatId}'s group chat:
     * reuses the nearest matching {@code ChatActivity} on the back stack (popping any intermediate
     * fragments above it in reverse order before finishing the top fragment), or opens a fresh
     * {@code ChatActivity} bundle if none matches.
     */
    public static FragmentStackPlan planGroupChatNavigation(
            List<Long> stackDialogIds, List<Boolean> stackIsChatActivity, long targetChatId) {
        if (targetChatId <= 0L) return FragmentStackPlan.invalid();
        long targetDialogId = -targetChatId;
        if (stackDialogIds != null && stackIsChatActivity != null) {
            int n = Math.min(stackDialogIds.size(), stackIsChatActivity.size());
            for (int i = n - 1; i >= 0; i--) {
                if (!Boolean.TRUE.equals(stackIsChatActivity.get(i))) continue;
                Long did = stackDialogIds.get(i);
                if (did != null && did == targetDialogId) {
                    List<Integer> intermediates = new ArrayList<>();
                    for (int j = n - 2; j > i; j--) {
                        intermediates.add(j);
                    }
                    boolean finishTop = i < n - 1;
                    return FragmentStackPlan.reuse(i, targetChatId, intermediates, finishTop);
                }
            }
        }
        return FragmentStackPlan.openFresh(targetChatId);
    }

    // -------------------------------------------------------------------------
    // Hook bootstrap
    // -------------------------------------------------------------------------

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            ChatSenderSearchHelper.ensureSearchListObserverHooked();

            Class<?> ioCls = ClassLoad.getClass(ClassNames.ITEM_OPTIONS, Utils.classLoader, false);
            if (ioCls == null) {
                initialized = false;
                return;
            }
            Method addM = findItemOptionsAddIconMethod(ioCls);
            Method showM = findItemOptionsShowMethod(ioCls);
            Method makeM = findItemOptionsMakeMethod(ioCls);
            if (addM == null || showM == null) {
                initialized = false;
                return;
            }

            itemOptionsAddIconMethod = addM;
            itemOptionsShowMethod = showM;
            itemOptionsMakeMethod = makeM;

            hookItemOptionsShow(showM);
            boolean hookedProfile = hookProfileOnMemberClick();
            boolean hookedChatUsers = hookChatUsersCreateMenu();
            if (!hookedProfile && !hookedChatUsers) {
                initialized = false;
            }
        } catch (Throwable t) {
            initialized = false;
            Logger.e(t);
        }
    }

    private static void hookItemOptionsShow(Method showM) {
        HMethod.hookMethod(showM, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                PendingMemberMenu pending = PENDING_MEMBER_MENU.get();
                if (pending == null || pending.injected || param.thisObject == null) return;
                pending.injected = true;
                try {
                    addSearchMessagesOption(param.thisObject, pending);
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static boolean hookProfileOnMemberClick() {
        Class<?> profCls = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY, Utils.classLoader, false);
        if (profCls == null) return false;
        Method target = findProfileOnMemberClickMethod(profCls);
        if (target == null) return false;

        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.thisObject == null || param.args == null || param.args.length < 4) return;
                if (!Boolean.TRUE.equals(param.args[1])) return; // Long-press only; keep normal profile tap untouched
                if (!isFeatureEnabled(MenuHubConfig.load())) return;

                ProfileActivity profile = new ProfileActivity(param.thisObject);
                long chatId = profile.getChatId();
                int account = profile.getCurrentAccount();
                long senderId = extractParticipantPeerId(param.args[0]);
                boolean broadcastOnly = isBroadcastOnlyChannel(account, chatId);
                if (!isEligibleGroupContext(chatId, broadcastOnly, 0, senderId)) return;

                boolean resultOnly = Boolean.TRUE.equals(param.args[2]);
                View anchor = param.args[3] instanceof View ? (View) param.args[3] : null;
                PendingMemberMenu pending = new PendingMemberMenu(
                        param.thisObject, account, chatId, senderId, anchor, resultOnly);
                param.setObjectExtra(EXTRA_PENDING_MENU, pending);
                if (!resultOnly) {
                    PENDING_MEMBER_MENU.set(pending);
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                finalizeMemberMenuHook(param);
            }
        });
        return true;
    }

    private static boolean hookChatUsersCreateMenu() {
        Class<?> cuaCls = ClassLoad.getClass(ClassNames.CHAT_USERS_ACTIVITY, Utils.classLoader, false);
        if (cuaCls == null) return false;
        Method target = findChatUsersCreateMenuMethod(cuaCls);
        if (target == null) return false;

        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.thisObject == null || param.args == null || param.args.length < 3) return;
                if (param.args[0] == null) return;
                if (!isFeatureEnabled(MenuHubConfig.load())) return;

                int selectType = MappedReflect.getInt(param.thisObject, "ChatUsersActivity", "selectType", 0);
                boolean isChannelFlag = MappedReflect.getBoolean(param.thisObject, "ChatUsersActivity", "isChannel", false);
                long chatId = resolveChatUsersChatId(param.thisObject);
                int account = resolveFragmentAccount(param.thisObject);
                long senderId = extractParticipantPeerId(param.args[0]);
                boolean broadcastOnly = isChannelFlag || isBroadcastOnlyChannel(account, chatId);
                if (!isEligibleGroupContext(chatId, broadcastOnly, selectType, senderId)) return;

                boolean resultOnly = Boolean.TRUE.equals(param.args[1]);
                View anchor = param.args[2] instanceof View ? (View) param.args[2] : null;
                PendingMemberMenu pending = new PendingMemberMenu(
                        param.thisObject, account, chatId, senderId, anchor, resultOnly);
                param.setObjectExtra(EXTRA_PENDING_MENU, pending);
                if (!resultOnly) {
                    PENDING_MEMBER_MENU.set(pending);
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                finalizeMemberMenuHook(param);
            }
        });
        return true;
    }

    private static void finalizeMemberMenuHook(BaseMethodHook.MethodHookParam param) {
        Object raw = param.getObjectExtra(EXTRA_PENDING_MENU);
        if (!(raw instanceof PendingMemberMenu)) return;
        PendingMemberMenu pending = (PendingMemberMenu) raw;
        if (PENDING_MEMBER_MENU.get() == pending) {
            PENDING_MEMBER_MENU.remove();
        }
        if (param.hasThrowable()) return;

        if (pending.resultOnly) {
            if (!Boolean.TRUE.equals(param.getResult())) {
                param.setResult(Boolean.TRUE);
            }
            return;
        }
        if (!pending.injected && !Boolean.TRUE.equals(param.getResult())) {
            if (showStandaloneMemberOptions(pending)) {
                param.setResult(Boolean.TRUE);
            }
        }
    }

    // -------------------------------------------------------------------------
    // ItemOptions injection & standalone fallback
    // -------------------------------------------------------------------------

    private static void addSearchMessagesOption(Object itemOptions, PendingMemberMenu pending) throws Throwable {
        Method addM = itemOptionsAddIconMethod;
        if (itemOptions == null || addM == null || pending == null) return;
        int iconRes = TelegramDrawableResolver.resolveDrawableId("msg_search", "ic_ab_search");
        String label = Translator.get(Keys.SearchSenderMessages);
        final WeakReference<Object> fragRef = new WeakReference<>(pending.fragment);
        final int account = pending.account;
        final long chatId = pending.chatId;
        final long senderId = pending.senderId;
        Runnable action = () -> MainThread.post(() ->
                navigateToGroupAndFilterSender(fragRef.get(), account, chatId, senderId));
        invokeAddIconItem(itemOptions, addM, iconRes, label, action);
    }

    private static boolean showStandaloneMemberOptions(PendingMemberMenu pending) {
        Method makeM = itemOptionsMakeMethod;
        Method showM = itemOptionsShowMethod;
        if (pending == null || makeM == null || showM == null || itemOptionsAddIconMethod == null) {
            return false;
        }
        try {
            View anchor = pending.anchorView;
            if (anchor == null) {
                Object fv = MappedReflect.getObject(pending.fragment, "BaseFragment", "fragmentView");
                if (fv instanceof View) anchor = (View) fv;
            }
            if (anchor == null) return false;
            Object io = makeM.invoke(null, pending.fragment, anchor);
            if (io == null) return false;
            pending.injected = true;
            addSearchMessagesOption(io, pending);
            showM.invoke(io);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    static void invokeAddIconItem(
            Object itemOptions, Method addM, int iconRes, CharSequence label, Runnable action) throws Throwable {
        Class<?>[] pt = addM.getParameterTypes();
        if (pt.length == 3) {
            addM.invoke(itemOptions, iconRes, label, action);
        } else if (pt.length == 4 && pt[2] == boolean.class) {
            addM.invoke(itemOptions, iconRes, label, false, action);
        } else {
            addM.invoke(itemOptions, iconRes, label, action, false);
        }
    }

    // -------------------------------------------------------------------------
    // Group ChatActivity navigation + single-user filtered list launch
    // -------------------------------------------------------------------------

    static void navigateToGroupAndFilterSender(Object sourceFrag, int account, long chatId, long senderId) {
        if (chatId <= 0L || senderId == 0L) return;
        try {
            Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            List<?> stack = resolveFragmentStack(sourceFrag);
            if (chatCls != null && stack != null && !stack.isEmpty()) {
                List<Long> dialogIds = new ArrayList<>(stack.size());
                List<Boolean> isChats = new ArrayList<>(stack.size());
                for (Object frag : stack) {
                    boolean isChat = frag != null && chatCls.isInstance(frag);
                    isChats.add(isChat);
                    dialogIds.add(isChat ? new ChatActivity(frag).getDialogId() : 0L);
                }

                FragmentStackPlan plan = planGroupChatNavigation(dialogIds, isChats, chatId);
                if (plan.valid && plan.reuseExisting
                        && plan.targetIndex >= 0 && plan.targetIndex < stack.size()) {
                    Object targetChat = stack.get(plan.targetIndex);
                    if (popToExistingFragment(stack, plan)) {
                        MainThread.post(() ->
                                ChatSenderSearchHelper.triggerSearchBySender(targetChat, account, senderId));
                        return;
                    }
                }
            }

            openFreshGroupChatAndFilter(account, chatId, senderId);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static boolean popToExistingFragment(List<?> stack, FragmentStackPlan plan) {
        if (stack == null || stack.isEmpty() || !plan.reuseExisting) return false;
        try {
            Object top = stack.get(stack.size() - 1);
            List<Object> intermediates = new ArrayList<>(plan.intermediateIndicesToRemove.size());
            for (int idx : plan.intermediateIndicesToRemove) {
                if (idx < 0 || idx >= stack.size()) return false;
                intermediates.add(stack.get(idx));
            }
            for (Object inter : intermediates) {
                if (!invokeRemoveSelfFromStack(inter)) {
                    return false;
                }
            }
            if (plan.shouldFinishTop) {
                return invokeFinishFragment(top, true);
            }
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static void openFreshGroupChatAndFilter(int account, long chatId, long senderId) {
        Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            if (chatCls == null) return;
            Constructor<?> ctor = chatCls.getDeclaredConstructor(Bundle.class);
            ctor.setAccessible(true);
            Bundle args = new Bundle();
            args.putLong("chat_id", chatId);
            Object newChat = ctor.newInstance(args);
            if (!NativeFeatureNavigator.presentFragment(activity, newChat, false, false)) {
                return;
            }
            dispatchSearchWhenChatReady(new WeakReference<>(newChat), account, senderId, 0);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void dispatchSearchWhenChatReady(
            WeakReference<Object> chatRef, int account, long senderId, int attempt) {
        if (attempt >= FRESH_CHAT_POLL_DELAYS_MS.length) return;
        long delay = FRESH_CHAT_POLL_DELAYS_MS[attempt];
        Runnable check = () -> {
            Object chatFrag = chatRef.get();
            if (chatFrag == null) return;
            Object fv = MappedReflect.getObject(chatFrag, "BaseFragment", "fragmentView");
            if (fv instanceof View) {
                ChatSenderSearchHelper.triggerSearchBySender(chatFrag, account, senderId);
            } else {
                dispatchSearchWhenChatReady(chatRef, account, senderId, attempt + 1);
            }
        };
        if (delay <= 0L) {
            MainThread.post(check);
        } else {
            MainThread.postDelayed(check, delay);
        }
    }

    // -------------------------------------------------------------------------
    // Reflection helpers
    // -------------------------------------------------------------------------

    private static long extractParticipantPeerId(Object participant) {
        if (participant == null) return 0L;
        long chatPartUid = MappedReflect.getLong(participant, "TLRPC$ChatParticipant", "user_id", 0L);
        long peerUid = 0L;
        long peerChanId = 0L;
        long peerChatId = 0L;
        if (chatPartUid == 0L) {
            Object peer = MappedReflect.getObject(participant, "TLRPC$ChannelParticipant", "peer");
            if (peer != null) {
                peerUid = MappedReflect.getLong(peer, "TLRPC$Peer", "user_id", 0L);
                peerChanId = MappedReflect.getLong(peer, "TLRPC$Peer", "channel_id", 0L);
                peerChatId = MappedReflect.getLong(peer, "TLRPC$Peer", "chat_id", 0L);
            }
        }
        return resolveParticipantPeerId(chatPartUid, peerUid, peerChanId, peerChatId);
    }

    private static long resolveChatUsersChatId(Object cuaObj) {
        if (cuaObj == null) return 0L;
        long cid = MappedReflect.getLong(cuaObj, "ChatUsersActivity", "chatId", 0L);
        if (cid > 0L) return cid;
        Object chat = MappedReflect.getObject(cuaObj, "ChatUsersActivity", "currentChat");
        if (chat != null) {
            long id = MappedReflect.getLong(chat, "TLRPC$Chat", "id", 0L);
            if (id > 0L) return id;
        }
        return 0L;
    }

    private static int resolveFragmentAccount(Object frag) {
        int acc = MappedReflect.getInt(frag, "BaseFragment", "currentAccount", -1);
        return acc >= 0 ? acc : UserConfig.getSelectedAccount();
    }

    private static boolean isBroadcastOnlyChannel(int account, long chatId) {
        if (chatId <= 0L) return true;
        try {
            MessagesController mc = MessagesController.getInstance(account);
            Object chat = mc != null ? mc.getChat(chatId) : null;
            if (chat == null) return false;
            boolean broadcast = MappedReflect.getBoolean(chat, "TLRPC$Chat", "broadcast", false);
            boolean megagroup = MappedReflect.getBoolean(chat, "TLRPC$Chat", "megagroup", false);
            return broadcast && !megagroup;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static List<?> resolveFragmentStack(Object frag) {
        if (frag == null) return null;
        try {
            Object parentLayout = MappedReflect.getObject(frag, "BaseFragment", "parentLayout");
            if (parentLayout == null) return null;
            Method getStack = MappedReflect.probeInstanceMethod(
                    parentLayout.getClass(), "ActionBarLayout", "getFragmentStack");
            if (getStack == null) {
                getStack = ReflectHelper.findMethodInHierarchy(parentLayout.getClass(), "getFragmentStack");
            }
            if (getStack == null) return null;
            getStack.setAccessible(true);
            Object res = getStack.invoke(parentLayout);
            return res instanceof List<?> ? (List<?>) res : null;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static boolean invokeRemoveSelfFromStack(Object frag) {
        if (frag == null) return false;
        String mapped = Obfuscate.getMethodName("BaseFragment", "removeSelfFromStackBool");
        for (String name : new String[]{mapped, "removeSelfFromStack"}) {
            if (name == null || name.isEmpty()) continue;
            Method m = ReflectHelper.findMethodInHierarchy(frag.getClass(), name, boolean.class);
            if (m != null) {
                try {
                    m.setAccessible(true);
                    m.invoke(frag, true);
                    return true;
                } catch (Throwable t) {
                    Logger.e(t);
                    return false;
                }
            }
        }
        return false;
    }

    private static boolean invokeFinishFragment(Object frag, boolean animated) {
        if (frag == null) return false;
        String mapped = Obfuscate.getMethodName("BaseFragment", "finishFragmentBool");
        for (String name : new String[]{mapped, "finishFragment"}) {
            if (name == null || name.isEmpty()) continue;
            Method m = ReflectHelper.findMethodInHierarchy(frag.getClass(), name, boolean.class);
            if (m != null) {
                try {
                    m.setAccessible(true);
                    m.invoke(frag, animated);
                    return true;
                } catch (Throwable t) {
                    Logger.e(t);
                    return false;
                }
            }
        }
        return false;
    }

    private static Method findProfileOnMemberClickMethod(Class<?> profCls) {
        String mapped = Obfuscate.getMethodName("ProfileActivity", "onMemberClick");
        for (String name : new String[]{mapped, "onMemberClick"}) {
            if (name == null || name.isEmpty()) continue;
            for (Method m : ReflectHelper.getDeclaredMethodsSafe(profCls)) {
                if (Modifier.isStatic(m.getModifiers()) || !name.equals(m.getName())) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (m.getReturnType() == boolean.class && pt.length == 4
                        && !pt[0].isPrimitive()
                        && pt[1] == boolean.class
                        && pt[2] == boolean.class
                        && pt[3] == View.class) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }

    private static Method findChatUsersCreateMenuMethod(Class<?> cuaCls) {
        String mapped = Obfuscate.getMethodName("ChatUsersActivity", "createMenuForParticipant");
        for (String name : new String[]{mapped, "createMenuForParticipant"}) {
            if (name == null || name.isEmpty()) continue;
            for (Method m : ReflectHelper.getDeclaredMethodsSafe(cuaCls)) {
                if (Modifier.isStatic(m.getModifiers()) || !name.equals(m.getName())) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (m.getReturnType() == boolean.class && pt.length == 3
                        && !pt[0].isPrimitive()
                        && pt[1] == boolean.class
                        && pt[2] == View.class) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }

    private static Method findItemOptionsAddIconMethod(Class<?> ioCls) {
        String mapped = Obfuscate.getMethodName("ItemOptions", "addIconItem");
        for (String name : new String[]{mapped, "add"}) {
            if (name == null || name.isEmpty()) continue;
            Method m3 = ReflectHelper.findMethodInHierarchy(ioCls, name, int.class, CharSequence.class, Runnable.class);
            if (m3 != null) {
                m3.setAccessible(true);
                return m3;
            }
            Method m4a = ReflectHelper.findMethodInHierarchy(
                    ioCls, name, int.class, CharSequence.class, boolean.class, Runnable.class);
            if (m4a != null) {
                m4a.setAccessible(true);
                return m4a;
            }
            Method m4b = ReflectHelper.findMethodInHierarchy(
                    ioCls, name, int.class, CharSequence.class, Runnable.class, boolean.class);
            if (m4b != null) {
                m4b.setAccessible(true);
                return m4b;
            }
        }
        return null;
    }

    private static Method findItemOptionsShowMethod(Class<?> ioCls) {
        String mapped = Obfuscate.getMethodName("ItemOptions", "show");
        for (String name : new String[]{mapped, "show"}) {
            if (name == null || name.isEmpty()) continue;
            Method m = ReflectHelper.findMethodInHierarchy(ioCls, name);
            if (m != null && !Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 0) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static Method findItemOptionsMakeMethod(Class<?> ioCls) {
        Class<?> bfCls = ClassLoad.getClass(ClassNames.BASE_FRAGMENT, Utils.classLoader, false);
        if (bfCls == null) return null;
        String mapped = Obfuscate.getMethodName("ItemOptions", "makeOptions");
        for (String name : new String[]{mapped, "makeOptions"}) {
            if (name == null || name.isEmpty()) continue;
            Method m = ReflectHelper.findMethodInHierarchy(ioCls, name, true, bfCls, View.class);
            if (m != null && ioCls.isAssignableFrom(m.getReturnType())) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }
}
