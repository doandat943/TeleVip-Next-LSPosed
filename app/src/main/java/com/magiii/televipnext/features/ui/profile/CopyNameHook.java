package com.magiii.televipnext.features.ui.profile;

import android.content.Context;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.telegram.virtuals.actionbar.SimpleTextView;
import com.magiii.televipnext.telegram.virtuals.ui.ProfileActivity;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;

import java.lang.reflect.Method;

public class CopyNameHook {

    public static void init() {
        try {
            Class<?> profileClass = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY);
            if (profileClass == null) return;
            Method createView = MappedReflect.resolveMethod(
                    profileClass, "ProfileActivity", "createView", Context.class);
            if (createView == null) return;

            HMethod.hookMethod(createView, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    ProfileActivity profileActivity = new ProfileActivity(param.thisObject);
                    Object[] nameTextViewArray = profileActivity.getNameTextView();
                    if (nameTextViewArray == null || nameTextViewArray.length == 0) return;
                    Object target = nameTextViewArray.length > 1 ? nameTextViewArray[1] : nameTextViewArray[0];
                    if (target == null) return;

                    SimpleTextView simpleTextView = new SimpleTextView(target);
                    if (simpleTextView.getSimpleTextView() != null) {
                        simpleTextView.getSimpleTextView().setOnClickListener(v -> {
                            CharSequence title = simpleTextView.getText();
                            if (title != null) {
                                Context ctx = v.getContext();
                                AndroidHelpers.copyToClipboard(ctx, title.toString());
                                AndroidHelpers.showToast(ctx, Translator.get(Keys.Copied, title), true);
                            }
                        });
                    }
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
