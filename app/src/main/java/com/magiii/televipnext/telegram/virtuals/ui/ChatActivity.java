package com.magiii.televipnext.telegram.virtuals.ui;

import android.view.View;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;

public class ChatActivity {

    final Object chatActivity;

    public ChatActivity(Object obj) {
        chatActivity = obj;
    }

    public MessageObject getSelectedObject() {
        return new MessageObject(MappedReflect.getObject(chatActivity, "ChatActivity", "selectedObject"));
    }

    public void closeMenu(boolean animated) {
        if (chatActivity == null) return;
        String mapped = Obfuscate.getMethodName("ChatActivity", "closeMenu");
        for (String mName : new String[]{mapped, "closeMenu"}) {
            if (mName == null || mName.isEmpty()) continue;
            Method m = ReflectHelper.findMethodInHierarchy(chatActivity.getClass(), mName, boolean.class);
            if (m != null) {
                try {
                    m.setAccessible(true);
                    m.invoke(chatActivity, animated);
                    return;
                } catch (Throwable ignored) {}
            }
        }
        try {
            String selField = Obfuscate.getFieldName("ChatActivity", "selectedObject");
            if (selField != null && !selField.isEmpty()) {
                ReflectHelper.setObjectField(chatActivity, selField, null);
            }
        } catch (Throwable ignored) {}
    }

    public Object getActionBar() {
        return MappedReflect.getObject(chatActivity, "BaseFragment", "actionBar");
    }

    public ActionBarMenuItem getHeaderItem() {
        return new ActionBarMenuItem(MappedReflect.getObject(chatActivity, "ChatActivity", "headerItem"));
    }

    public long getDialogId() {
        return MappedReflect.getLong(chatActivity, "ChatActivity", "dialog_id", 0L);
    }

    public int getCurrentAccount() {
        if (chatActivity != null) {
            if (MappedReflect.hasField(chatActivity, "BaseFragment", "currentAccount")) {
                return MappedReflect.getInt(chatActivity, "BaseFragment", "currentAccount", 0);
            }
        }
        try {
            return UserConfig.getSelectedAccount();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public long getTopicId() {
        if (chatActivity == null) return 0L;
        try {
            String mapped = Obfuscate.getMethodName("ChatActivity", "getTopicId");
            for (String mName : new String[]{mapped, "getTopicId"}) {
                if (mName == null || mName.isEmpty()) continue;
                Method m = ReflectHelper.findMethodInHierarchy(chatActivity.getClass(), mName);
                if (m != null && m.getParameterCount() == 0) {
                    m.setAccessible(true);
                    Object r = m.invoke(chatActivity);
                    if (r instanceof Number) {
                        long v = ((Number) r).longValue();
                        if (v > 0L) return v;
                    }
                }
            }
            long topicVal = MappedReflect.getLong(chatActivity, "ChatActivity", "topic_id", 0L);
            if (topicVal > 0L) return topicVal;
            Object mo = MappedReflect.getObject(chatActivity, "ChatActivity", "threadMessageObject");
            if (mo != null) {
                TLRPC.Message owner = new MessageObject(mo).getMessageOwner();
                if (owner != null && owner.get_Message() != null) {
                    int tid = owner.getId();
                    if (tid > 0) return tid;
                }
            }
        } catch (Throwable ignored) {}
        return 0L;
    }

    public View getPinnedMessageView() {
        Object val = MappedReflect.getObject(chatActivity, "ChatActivity", "pinnedMessageView");
        return val instanceof View ? (View) val : null;
    }

    public void scrollToMessageId(int id, int fromMessageId, boolean select, int loadIndex, boolean forceScroll, int forcePinnedMessageId) {
        if (chatActivity == null) return;
        String mName = Obfuscate.getMethodName("ChatActivity", "scrollToMessageId");
        Method m = findScrollToMessageIdMethod(chatActivity.getClass(), mName);
        if (m == null) return;
        Object[] args = buildScrollToMessageIdArgs(
                m.getParameterTypes(), id, fromMessageId, select, loadIndex, forceScroll, forcePinnedMessageId);
        if (args == null) return;
        try {
            m.invoke(chatActivity, args);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public boolean jumpToDate(int date) {
        if (chatActivity == null) return false;
        String mName = Obfuscate.getMethodName("ChatActivity", "jumpToDate");
        Method m = findJumpToDateMethod(chatActivity.getClass(), mName);
        if (m == null) return false;
        try {
            m.invoke(chatActivity, date);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    static Method findJumpToDateMethod(Class<?> cls, String mappedName) {
        if (cls == null) return null;
        for (String name : new String[]{mappedName, "jumpToDate"}) {
            if (name == null || name.isEmpty()) continue;
            Method m = ReflectHelper.findMethodInHierarchy(cls, name, int.class);
            if (m != null) return m;
        }
        return null;
    }

    static Method findScrollToMessageIdMethod(Class<?> cls, String mappedName) {
        if (cls == null) return null;
        for (String name : new String[]{mappedName, "scrollToMessageId"}) {
            if (name == null || name.isEmpty()) continue;
            Method m = ReflectHelper.findMethodInHierarchy(
                    cls, name, int.class, int.class, boolean.class, int.class, boolean.class, int.class);
            if (m != null) return m;
            m = ReflectHelper.findMethodInHierarchy(
                    cls, name, int.class, int.class, int.class, int.class, boolean.class, boolean.class);
            if (m != null) return m;
        }
        return null;
    }

    static Object[] buildScrollToMessageIdArgs(
            Class<?>[] pt,
            int id,
            int fromMessageId,
            boolean select,
            int loadIndex,
            boolean forceScroll,
            int forcePinnedMessageId) {
        if (pt == null) return null;
        if (isStandardSixArg(pt)) {
            return new Object[]{id, fromMessageId, select, loadIndex, forceScroll, forcePinnedMessageId};
        }
        if (isReorderedSixArg(pt)) {
            return new Object[]{id, fromMessageId, loadIndex, forcePinnedMessageId, select, forceScroll};
        }
        return null;
    }

    private static boolean isStandardSixArg(Class<?>[] pt) {
        return pt.length == 6
                && pt[0] == int.class && pt[1] == int.class
                && pt[2] == boolean.class && pt[3] == int.class
                && pt[4] == boolean.class && pt[5] == int.class;
    }

    private static boolean isReorderedSixArg(Class<?>[] pt) {
        return pt.length == 6
                && pt[0] == int.class && pt[1] == int.class
                && pt[2] == int.class && pt[3] == int.class
                && pt[4] == boolean.class && pt[5] == boolean.class;
    }
}
