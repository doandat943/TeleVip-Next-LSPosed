package com.magiii.televipnext.features.ui.profile;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.ArgsResolver;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.SimpleTextView;
import com.magiii.televipnext.telegram.virtuals.ui.ProfileActivity;

import com.magiii.televipnext.xposed.ReflectHelper;

public class CopyNameHook {

    public static void init() {
        try {
            Class<?> profileClass = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY);
            if (profileClass != null) {
                String createViewName = Obfuscate.getMethodName("ProfileActivity", "createView");
                Class<?>[] params = ArgsResolver.resolveObject("createView", new Class[]{Context.class});
                if (params == null || ReflectHelper.findMethodExactIfExists(profileClass, createViewName, (Object[]) params) == null) {
                    return;
                }

                HMethod.hookMethod(profileClass, createViewName, ArgsResolver.merge("createView", new Class[]{Context.class}, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        final ProfileActivity profileActivity = new ProfileActivity(param.thisObject);

                        Object[] nameTextViewArray = profileActivity.getNameTextView();

                        if (nameTextViewArray != null && nameTextViewArray.length > 0) {
                            Object target = nameTextViewArray.length > 1 ? nameTextViewArray[1] : nameTextViewArray[0];
                            if (target == null) return;

                            SimpleTextView simpleTextView = new SimpleTextView(target);

                            if (simpleTextView.getSimpleTextView() != null) {
                                simpleTextView.getSimpleTextView().setOnClickListener(v -> {
                                    if (simpleTextView.getText() != null) {
                                        String name = Translator.get(Keys.Copied, simpleTextView.getText());
                                        ((ClipboardManager) Utils.getCurrentActivity().getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("clipboard", simpleTextView.getText()));
                                        Toast.makeText(Utils.getCurrentActivity(), name, Toast.LENGTH_LONG).show();
                                    }
                                });
                            }
                        }
                    }
                }));
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
