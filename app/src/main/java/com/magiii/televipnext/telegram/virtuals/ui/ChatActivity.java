package com.magiii.televipnext.telegram.virtuals.ui;

import android.view.View;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;

public class ChatActivity {

    final Object chatActivity;

    public ChatActivity(Object obj) {
        chatActivity = obj;
    }

    public MessageObject getSelectedObject() {
        return new MessageObject(ReflectHelper.getObjectField(chatActivity, Obfuscate.getFieldName("ChatActivity", "selectedObject")));
    }

    public Object getActionBar() {
        if (chatActivity == null) return null;
        return ReflectHelper.getObjectField(chatActivity, Obfuscate.getFieldName("BaseFragment", "actionBar"));
    }

    public ActionBarMenuItem getHeaderItem() {
        return new ActionBarMenuItem(ReflectHelper.getObjectField(chatActivity, Obfuscate.getFieldName("ChatActivity", "headerItem")));
    }

    public long getDialogId() {
        if (chatActivity == null) return 0L;
        try {
            String fld = Obfuscate.getFieldName("ChatActivity", "dialog_id");
            if (ReflectHelper.findFieldIfExists(chatActivity.getClass(), fld) != null) {
                return ReflectHelper.getLongField(chatActivity, fld);
            }
            if (!"dialog_id".equals(fld) && ReflectHelper.findFieldIfExists(chatActivity.getClass(), "dialog_id") != null) {
                return ReflectHelper.getLongField(chatActivity, "dialog_id");
            }
        } catch (Throwable ignored) {}
        return 0L;
    }

    public int getCurrentAccount() {
        if (chatActivity == null) return 0;
        try {
            String fld = Obfuscate.getFieldName("BaseFragment", "currentAccount");
            if (ReflectHelper.findFieldIfExists(chatActivity.getClass(), fld) != null) {
                return ReflectHelper.getIntField(chatActivity, fld);
            }
            if (!"currentAccount".equals(fld) && ReflectHelper.findFieldIfExists(chatActivity.getClass(), "currentAccount") != null) {
                return ReflectHelper.getIntField(chatActivity, "currentAccount");
            }
        } catch (Throwable ignored) {}
        return com.magiii.televipnext.telegram.virtuals.messenger.UserConfig.getSelectedAccount();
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
            String topicFld = Obfuscate.getFieldName("ChatActivity", "topic_id");
            for (String fName : new String[]{topicFld, "topic_id"}) {
                if (fName == null || fName.isEmpty()) continue;
                if (ReflectHelper.findFieldIfExists(chatActivity.getClass(), fName) != null) {
                    long v = ReflectHelper.getLongField(chatActivity, fName);
                    if (v > 0L) return v;
                }
            }
            String threadFld = Obfuscate.getFieldName("ChatActivity", "threadMessageObject");
            for (String fName : new String[]{threadFld, "threadMessageObject"}) {
                if (fName == null || fName.isEmpty()) continue;
                if (ReflectHelper.findFieldIfExists(chatActivity.getClass(), fName) != null) {
                    Object mo = ReflectHelper.getObjectField(chatActivity, fName);
                    if (mo != null) {
                        int tid = new MessageObject(mo).getMessageOwner().getId();
                        if (tid > 0) return tid;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return 0L;
    }

    public View getPinnedMessageView() {
        return (View) ReflectHelper.getObjectField(chatActivity, Obfuscate.getFieldName("ChatActivity", "pinnedMessageView"));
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
            m = ReflectHelper.findMethodInHierarchy(
                    cls, name, int.class, int.class, boolean.class, int.class, boolean.class, int.class,
                    Integer.class, byte[].class, Runnable.class);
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
        if (isStandardSixArg(pt)) {
            return new Object[]{id, fromMessageId, select, loadIndex, forceScroll, forcePinnedMessageId};
        }
        if (isReorderedSixArg(pt)) {
            return new Object[]{id, fromMessageId, loadIndex, forcePinnedMessageId, select, forceScroll};
        }
        if (isNineArgCore(pt)) {
            return new Object[]{id, fromMessageId, select, loadIndex, forceScroll, forcePinnedMessageId, null, null, null};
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

    private static boolean isNineArgCore(Class<?>[] pt) {
        return pt.length == 9
                && pt[0] == int.class && pt[1] == int.class
                && pt[2] == boolean.class && pt[3] == int.class
                && pt[4] == boolean.class && pt[5] == int.class
                && pt[6] == Integer.class && pt[7] == byte[].class
                && pt[8] == Runnable.class;
    }
}
