package com.magiii.televipnext.features.system;

import android.Manifest;
import android.app.Activity;

import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;

/**
 * Suppresses repeated Android Contacts permission dialogs after the first prompt.
 */
public final class QuietContactsNag {

    public static final String PREF_CONTACTS_PROMPT_SEEN = "televipnext_contacts_prompt_seen";

    private static volatile boolean loaded = false;

    private QuietContactsNag() {}

    public static boolean isEnabled() {
        return ConfigManager.quietContactsNag != null
                && ConfigManager.quietContactsNag.isEnable();
    }

    static boolean isContactsOnlyPermissions(String[] perms) {
        if (perms == null || perms.length == 0) return false;
        for (String p : perms) {
            if (!Manifest.permission.READ_CONTACTS.equals(p)
                    && !Manifest.permission.WRITE_CONTACTS.equals(p)) {
                return false;
            }
        }
        return true;
    }

    public static synchronized void init() {
        if (loaded) return;
        try {
            Method reqPerm = ReflectHelper.findMethodExactIfExists(
                    Activity.class, "requestPermissions", String[].class, int.class);
            if (reqPerm == null) return;
            HMethod.hookMethod(reqPerm, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!isEnabled()) return;
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof String[])) {
                        return;
                    }
                    if (!isContactsOnlyPermissions((String[]) param.args[0])) return;
                    if (!ConfigPreferences.isInitialized()) return;
                    if (ConfigPreferences.getBoolean(PREF_CONTACTS_PROMPT_SEEN)) {
                        param.setResult(null);
                    } else {
                        ConfigPreferences.putBoolean(PREF_CONTACTS_PROMPT_SEEN, true);
                    }
                }
            });
            loaded = true;
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
