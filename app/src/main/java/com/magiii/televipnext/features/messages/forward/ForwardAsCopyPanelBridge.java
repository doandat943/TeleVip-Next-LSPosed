package com.magiii.televipnext.features.messages.forward;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.features.media.management.MediaManagementFeature;
import com.magiii.televipnext.features.messages.forward.ForwardAttributionConfig;
import com.magiii.televipnext.features.messages.forward.ForwardAttributionFormatter;
/**
 * Bridges {@code ChatActivity}'s forward preview panel state with the interactive
 * {@link ForwardModePickerSheet} batch lifecycle for {@link ForwardAsCopyHelper}.
 */
final class ForwardAsCopyPanelBridge {

    private static final ThreadLocal<ChatForwardPanelSnapshot> ACTIVE_CHAT_PANEL = new ThreadLocal<>();
    private static PendingForwardBatch activePickerBatch = null;

    private ForwardAsCopyPanelBridge() {}

    static void initChatForwardPanelHook() {
        try {
            Class<?> chatActClass = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            if (chatActClass == null) return;
            String showFieldPanelName = Obfuscate.getMethodName("ChatActivity", "showFieldPanel");
            if (ForwardAsCopyAttribution.isEmptyStr(showFieldPanelName)) return;

            XposedCompat.hookAllMethods(chatActClass, showFieldPanelName, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!ForwardAttributionConfig.isEnabled() || param.thisObject == null || param.args == null
                            || param.args.length < 8 || !(param.args[0] instanceof Boolean)
                            || (Boolean) param.args[0]) {
                        return;
                    }
                    ChatForwardPanelSnapshot snapshot = captureChatPanelSnapshot(param.thisObject);
                    if (snapshot != null) {
                        ACTIVE_CHAT_PANEL.set(snapshot);
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    ACTIVE_CHAT_PANEL.remove();
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    static ChatForwardPanelSnapshot captureChatPanelSnapshot(Object chatActivity) {
        if (chatActivity == null) return null;
        try {
            Object previewParams = MappedReflect.getObject(chatActivity, "ChatActivity", "messagePreviewParams");
            if (previewParams == null) return null;

            Class<?> cls = chatActivity.getClass();
            Field topVisFld = MappedReflect.resolveField(cls, "ChatActivity", "topViewWasVisible");
            boolean hasTopVis = topVisFld != null;
            int topVis = hasTopVis ? readIntLikeField(topVisFld, chatActivity) : 0;

            Field panelShownFld = MappedReflect.resolveField(cls, "ChatActivity", "fieldPanelShown");
            boolean hasPanelShown = panelShownFld != null;
            int panelShown = hasPanelShown ? readIntLikeField(panelShownFld, chatActivity) : 0;

            return new ChatForwardPanelSnapshot(
                    chatActivity, previewParams, topVis, hasTopVis, panelShown, hasPanelShown);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static int readIntLikeField(Field field, Object target) throws IllegalAccessException {
        field.setAccessible(true);
        Class<?> type = field.getType();
        if (type == byte.class) {
            return field.getByte(target);
        } else if (type == short.class) {
            return field.getShort(target);
        }
        return field.getInt(target);
    }

    static final class ChatForwardPanelSnapshot {
        final Object chatActivity;
        final Object savedMessagePreviewParams;
        final int savedTopViewWasVisible;
        final boolean hasTopViewWasVisible;
        final int savedFieldPanelShown;
        final boolean hasFieldPanelShown;

        ChatForwardPanelSnapshot(
                Object chatActivity,
                Object savedMessagePreviewParams,
                int savedTopViewWasVisible,
                boolean hasTopViewWasVisible,
                int savedFieldPanelShown,
                boolean hasFieldPanelShown) {
            this.chatActivity = chatActivity;
            this.savedMessagePreviewParams = savedMessagePreviewParams;
            this.savedTopViewWasVisible = savedTopViewWasVisible;
            this.hasTopViewWasVisible = hasTopViewWasVisible;
            this.savedFieldPanelShown = savedFieldPanelShown;
            this.hasFieldPanelShown = hasFieldPanelShown;
        }

        void markWaitingForSending() {
            setWaitingFlag(true);
        }

        void restorePendingForward() {
            setWaitingFlag(false);
            try {
                MappedReflect.setObject(chatActivity, "ChatActivity", "messagePreviewParams", savedMessagePreviewParams);
                if (hasTopViewWasVisible) {
                    restoreIntField("topViewWasVisible", savedTopViewWasVisible);
                }
                if (hasFieldPanelShown) {
                    restoreIntField("fieldPanelShown", savedFieldPanelShown);
                }
                invokeEnterViewMethod(
                        "setForceShowSendButton",
                        new Class<?>[]{boolean.class, boolean.class},
                        true, true);
            } catch (Throwable t) {
                Logger.e(t);
            }
        }

        private void restoreIntField(String logicalFieldName, int value) throws IllegalAccessException {
            Field f = MappedReflect.resolveField(chatActivity.getClass(), "ChatActivity", logicalFieldName);
            if (f != null) {
                f.setAccessible(true);
                Class<?> type = f.getType();
                if (type == byte.class) {
                    f.setByte(chatActivity, (byte) value);
                } else if (type == short.class) {
                    f.setShort(chatActivity, (short) value);
                } else {
                    f.setInt(chatActivity, value);
                }
            }
        }

        void dismissTopViewAfterSend() {
            setWaitingFlag(false);
            try {
                invokeEnterViewMethod(
                        "hideTopView",
                        new Class<?>[]{boolean.class},
                        true);
            } catch (Throwable t) {
                Logger.e(t);
            }
        }

        private void setWaitingFlag(boolean waiting) {
            MappedReflect.setBoolean(chatActivity, "ChatActivity", "waitingForSendingMessageLoad", waiting);
        }

        private void invokeEnterViewMethod(String logicalMethodName, Class<?>[] paramTypes, Object... args) throws Throwable {
            if (ForwardAsCopyAttribution.isEmptyStr(logicalMethodName)) return;
            Object enterView = MappedReflect.getObject(chatActivity, "ChatActivity", "chatActivityEnterView");
            if (enterView == null) return;
            String mapped = Obfuscate.getMethodName("ChatActivityEnterView", logicalMethodName);
            Method m = !ForwardAsCopyAttribution.isEmptyStr(mapped)
                    ? ReflectHelper.findMethodInHierarchy(enterView.getClass(), mapped, paramTypes)
                    : null;
            if (m == null && !logicalMethodName.equals(mapped)) {
                m = ReflectHelper.findMethodInHierarchy(enterView.getClass(), logicalMethodName, paramTypes);
            }
            if (m != null) {
                m.setAccessible(true);
                m.invoke(enterView, args);
            }
        }
    }

    static final class PendingForwardTarget {
        final Object smhRef;
        final Method hookedMethod;
        final Object[] savedArgs;
        final ArrayList<Object> orderedMsgs;
        final ArrayList<Object> restrictedMsgs;
        final ArrayList<Object> normalMsgs;
        final Set<Object> restrictedSet;
        final boolean removeSaving;
        final long peer;
        final boolean hideCaption;
        final boolean notify;
        final int scheduleDate;
        final int scheduleRepeat;
        final Object replyToTopMsg;
        final long monoForumPeer;
        final ForwardAttributionFormatter.Config attrConfig;

        PendingForwardTarget(
                Object smhRef,
                Method hookedMethod,
                Object[] rawArgs,
                ArrayList<Object> orderedMsgs,
                ArrayList<Object> restrictedMsgs,
                ArrayList<Object> normalMsgs,
                boolean removeSaving,
                long peer,
                boolean hideCaption,
                boolean notify,
                int scheduleDate,
                int scheduleRepeat,
                Object replyToTopMsg,
                long monoForumPeer,
                ForwardAttributionFormatter.Config attrConfig) {
            this.smhRef = smhRef;
            this.hookedMethod = hookedMethod;
            this.savedArgs = rawArgs.clone();
            this.orderedMsgs = new ArrayList<>(orderedMsgs);
            this.restrictedMsgs = new ArrayList<>(restrictedMsgs);
            this.normalMsgs = new ArrayList<>(normalMsgs);
            this.restrictedSet = Collections.newSetFromMap(new IdentityHashMap<>());
            this.restrictedSet.addAll(restrictedMsgs);
            this.removeSaving = removeSaving;
            this.peer = peer;
            this.hideCaption = hideCaption;
            this.notify = notify;
            this.scheduleDate = scheduleDate;
            this.scheduleRepeat = scheduleRepeat;
            this.replyToTopMsg = replyToTopMsg;
            this.monoForumPeer = monoForumPeer;
            this.attrConfig = attrConfig;
        }
    }

    static final class PendingForwardBatch {
        final List<PendingForwardTarget> targets = new ArrayList<>();
        ChatForwardPanelSnapshot chatPanel;
    }

    static boolean showInteractiveForwardPicker(
            Object smhRef,
            Method hookedMethod,
            Object[] rawArgs,
            ArrayList<Object> orderedMsgs,
            ArrayList<Object> restrictedMsgs,
            ArrayList<Object> normalMsgs,
            boolean removeSaving,
            boolean allowNative,
            long peer,
            boolean hideCaption,
            boolean notify,
            int scheduleDate,
            int scheduleRepeat,
            Object replyToTopMsg,
            long monoForumPeer,
            ForwardAttributionFormatter.Config attrConfig) {
        PendingForwardTarget target = new PendingForwardTarget(
                smhRef, hookedMethod, rawArgs, orderedMsgs, restrictedMsgs, normalMsgs, removeSaving,
                peer, hideCaption, notify, scheduleDate, scheduleRepeat, replyToTopMsg, monoForumPeer, attrConfig);

        int autoChoice = ForwardAttributionFormatter.resolveAutoForwardChoice(
                ForwardAttributionConfig.getDefaultForwardMode(), allowNative);
        if (autoChoice != ForwardAttributionFormatter.DEFAULT_MODE_ASK) {
            dispatchTarget(target, autoChoice);
            ChatForwardPanelSnapshot panel = ACTIVE_CHAT_PANEL.get();
            if (panel != null) {
                panel.dismissTopViewAfterSend();
            }
            return true;
        }

        if (MainThread.isMainThread() && activePickerBatch != null) {
            activePickerBatch.targets.add(target);
            return true;
        }

        PendingForwardBatch batch = new PendingForwardBatch();
        batch.targets.add(target);
        batch.chatPanel = ACTIVE_CHAT_PANEL.get();
        if (MainThread.isMainThread()) {
            activePickerBatch = batch;
        }

        int totalCount = MediaManagementFeature.forwardPickerCount(
                restrictedMsgs.size() + normalMsgs.size());
        boolean canNativeForAnyBatch = MediaManagementFeature.forwardPickerAllowsNative(allowNative);
        boolean shown = ForwardModePickerSheet.show(
                totalCount,
                canNativeForAnyBatch,
                choice -> dispatchBatch(batch, choice),
                () -> {
                    if (activePickerBatch == batch) {
                        activePickerBatch = null;
                    }
                },
                () -> {
                    if (batch.chatPanel != null) {
                        batch.chatPanel.restorePendingForward();
                    }
                });
        if (shown && batch.chatPanel != null) {
            batch.chatPanel.markWaitingForSending();
        }
        if (!shown && activePickerBatch == batch) {
            activePickerBatch = null;
        }
        return shown;
    }

    static void dispatchBatch(PendingForwardBatch batch, int choice) {
        if (activePickerBatch == batch) {
            activePickerBatch = null;
        }
        for (PendingForwardTarget t : batch.targets) {
            dispatchTarget(t, choice);
        }
        if (batch.chatPanel != null) {
            batch.chatPanel.dismissTopViewAfterSend();
        }
    }

    static void dispatchTarget(PendingForwardTarget t, int choice) {
        boolean hideSender = choice == ForwardModePickerSheet.CHOICE_HIDE_SENDER;
        int account = ForwardAsCopyHelper.resolveAccount(t.smhRef);
        ArrayList<Object> restrictedCopy = new ArrayList<>();
        ArrayList<Object> unbypassableRestricted = new ArrayList<>();
        for (Object msgObj : t.restrictedMsgs) {
            if (msgObj == null) continue;
            if (t.removeSaving || ForwardAsCopyHelper.isDeletedMessage(msgObj, account)) {
                restrictedCopy.add(msgObj);
            } else {
                unbypassableRestricted.add(msgObj);
            }
        }

        if (choice == ForwardModePickerSheet.CHOICE_SOURCE) {
            ArrayList<Object> orderedCopy = new ArrayList<>(t.orderedMsgs.size());
            ArrayList<Object> sourceUnbypassable = new ArrayList<>();
            for (Object msgObj : t.orderedMsgs) {
                if (msgObj == null) continue;
                if (t.restrictedSet.contains(msgObj)) {
                    if (t.removeSaving || ForwardAsCopyHelper.isDeletedMessage(msgObj, account)) {
                        orderedCopy.add(msgObj);
                    } else {
                        sourceUnbypassable.add(msgObj);
                    }
                } else {
                    orderedCopy.add(msgObj);
                }
            }
            if (!orderedCopy.isEmpty()) {
                ForwardOptions opts = new ForwardOptions(
                        t.smhRef, account, t.peer, false, t.hideCaption,
                        t.notify, t.scheduleDate, t.scheduleRepeat,
                        t.replyToTopMsg, t.monoForumPeer, true, false, t.attrConfig);
                ForwardAsCopyHelper.sendCopies(orderedCopy, opts);
            }
            if (!sourceUnbypassable.isEmpty()) {
                invokeOriginalForward(t.smhRef, t.hookedMethod, t.savedArgs, sourceUnbypassable, false);
            }
            return;
        }

        if (!restrictedCopy.isEmpty()) {
            ForwardOptions opts = new ForwardOptions(
                    t.smhRef, account, t.peer, hideSender, t.hideCaption,
                    t.notify, t.scheduleDate, t.scheduleRepeat,
                    t.replyToTopMsg, t.monoForumPeer, false, false, t.attrConfig);
            ForwardAsCopyHelper.sendCopies(restrictedCopy, opts);
        }

        ArrayList<Object> passthrough = new ArrayList<>(t.normalMsgs);
        passthrough.addAll(unbypassableRestricted);
        if (!passthrough.isEmpty()) {
            invokeOriginalForward(t.smhRef, t.hookedMethod, t.savedArgs, passthrough, hideSender);
        }
    }

    static void invokeOriginalForward(
            Object smhRef, Method hookedMethod, Object[] savedArgs, ArrayList<Object> list, boolean forwardFromMyName) {
        if (hookedMethod == null || list == null || list.isEmpty()) return;
        Object[] argsCopy = savedArgs.clone();
        argsCopy[0] = list;
        argsCopy[2] = Boolean.valueOf(forwardFromMyName);
        ForwardAsCopyHelper.runWithBypassIntercept(() -> {
            try {
                hookedMethod.setAccessible(true);
                hookedMethod.invoke(smhRef, argsCopy);
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }
}
