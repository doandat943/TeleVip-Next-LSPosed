package com.magiii.televipnext.telegram.virtuals.ui;

import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.ConnectionsManager;
import com.magiii.televipnext.xposed.ReflectHelper;

public class ProfileActivity {

    Object profileActivity;

    public ProfileActivity(Object obj){
        profileActivity = obj;
    }

    public long getChatId(){
        return ReflectHelper.getLongField(profileActivity, Obfuscate.getFieldName("ProfileActivity", "chatId"));
    }

    public long getUserId(){
        return ReflectHelper.getLongField(profileActivity, Obfuscate.getFieldName("ProfileActivity", "userId"));
    }

    public Object[] getNameTextView(){
        Object val = ReflectHelper.getObjectField(profileActivity, Obfuscate.getFieldName("ProfileActivity", "nameTextView"));
        if (val == null) return null;
        if (val instanceof Object[]) return (Object[]) val;
        return new Object[]{val};
    }

    public Object[] getOnlineTextView(){
        Object val = ReflectHelper.getObjectField(profileActivity, Obfuscate.getFieldName("ProfileActivity", "onlineTextView"));
        if (val == null) return null;
        if (val instanceof Object[]) return (Object[]) val;
        return new Object[]{val};
    }

    public void needLayout(boolean animated){
        try {
            if (profileActivity == null) return;
            String m = Obfuscate.getMethodName("ProfileActivity", "needLayout");
            if (ReflectHelper.findMethodExactIfExists(profileActivity.getClass(), m, boolean.class) != null) {
                ReflectHelper.callMethod(profileActivity, m, animated);
            }
        } catch (Throwable ignored) {
        }
    }

    public UserConfig getUserConfig() {
        Object uc = ReflectHelper.callMethod(profileActivity, Obfuscate.getMethodName("BaseFragment", "getUserConfig"));
        return uc != null ? new UserConfig(uc) : null;
    }

    public int getCurrentAccount() {
        int acc = MappedReflect.getInt(profileActivity, "BaseFragment", "currentAccount", -1);
        return acc >= 0 ? acc : UserConfig.getSelectedAccount();
    }

    public MessagesController getMessagesController() {
        return MessagesController.getInstance(getCurrentAccount());
    }

    public ConnectionsManager getConnectionsManager() {
        return ConnectionsManager.getInstance(getCurrentAccount());
    }
}
