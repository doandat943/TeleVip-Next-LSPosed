package com.magiii.televipnext.features.ui.declutter;

import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;

import java.lang.reflect.Method;

public class HidePinnedMessages {
    public static boolean isEnable = false;

    public static void init() {
        try {
            if (!isEnable) {
                isEnable = true;
                Class<?> chatActivityClass = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY);
                if (chatActivityClass != null) {
                    BaseMethodHook hideHook = new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            if (ConfigManager.hidePinnedMessages.isEnable()) {
                                View button = new ChatActivity(param.thisObject).getPinnedMessageView();
                                if (button != null && button.getVisibility() != View.GONE) {
                                    button.setVisibility(View.GONE);
                                }
                            }
                        }
                    };

                    Method createM = MappedReflect.resolveMethod(
                            chatActivityClass, "ChatActivity", "createPinnedMessageView");
                    if (createM != null) {
                        HMethod.hookMethod(createM, hideHook);
                    }

                    Method updateM = MappedReflect.probeInstanceMethod(
                            chatActivityClass, "ChatActivity", "updatePinnedMessageView", boolean.class, int.class);
                    if (updateM == null) {
                        updateM = MappedReflect.probeInstanceMethod(
                                chatActivityClass, "ChatActivity", "updatePinnedMessageView", int.class, boolean.class);
                    }
                    if (updateM != null) {
                        HMethod.hookMethod(updateM, hideHook);
                    }
                }
            }
        } catch (Throwable e) {
            Logger.e(e);
        }
    }
}
