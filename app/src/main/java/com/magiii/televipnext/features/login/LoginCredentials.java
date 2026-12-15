package com.magiii.televipnext.features.login;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.util.ArrayList;

/**
 * Resolves host Telegram {@code api_id}, {@code api_hash}, and logged-in account IDs
 * for {@code auth.exportLoginToken} without hardcoding user-selectable credentials.
 */
final class LoginCredentials {

    private static final int OFFICIAL_ANDROID_API_ID = 4;
    private static final String OFFICIAL_ANDROID_API_HASH = "014b35b6184100b085b0d0572f9b5103";

    static final class Credentials {
        final int apiId;
        final String apiHash;

        Credentials(int apiId, String apiHash) {
            this.apiId = apiId;
            this.apiHash = apiHash;
        }
    }

    private LoginCredentials() {}

    static Credentials resolve() {
        int apiId = 0;
        String apiHash = null;
        try {
            Class<?> buildVarsCls = ClassLoad.getClass(ClassNames.BUILD_VARS, Utils.classLoader, false);
            if (buildVarsCls != null) {
                apiId = readStaticIntOrNumber(buildVarsCls, Obfuscate.getFieldName("BuildVars", "APP_ID"), "APP_ID");
                apiHash = readStaticString(buildVarsCls, Obfuscate.getFieldName("BuildVars", "APP_HASH"), "APP_HASH");
            }
        } catch (Throwable ignored) {
        }
        if (apiId <= 0 || apiHash == null || apiHash.trim().isEmpty()) {
            return new Credentials(OFFICIAL_ANDROID_API_ID, OFFICIAL_ANDROID_API_HASH);
        }
        return new Credentials(apiId, apiHash);
    }

    static ArrayList<Long> collectActiveUserIds() {
        ArrayList<Long> ids = new ArrayList<>();
        int maxAccounts = UserConfig.getMaxAccountCount();
        for (int account = 0; account < maxAccounts; account++) {
            try {
                UserConfig uc = UserConfig.getInstance(account);
                if (uc != null && uc.get_UserConfig() != null) {
                    long uid = uc.getClientUserId();
                    if (uid > 0 && !ids.contains(uid)) {
                        ids.add(uid);
                    }
                }
            } catch (IndexOutOfBoundsException e) {
                break;
            } catch (Throwable ignored) {
            }
        }
        return ids;
    }

    private static int readStaticIntOrNumber(Class<?> cls, String mappedField, String fallbackField) {
        String[] candidates = (mappedField != null && !mappedField.equals(fallbackField))
                ? new String[]{ mappedField, fallbackField }
                : new String[]{ fallbackField };
        for (String name : candidates) {
            if (name == null) continue;
            Field f = ReflectHelper.findFieldIfExists(cls, name);
            if (f != null) {
                try {
                    f.setAccessible(true);
                    Object v = f.get(null);
                    if (v instanceof Number) {
                        int n = ((Number) v).intValue();
                        if (n > 0) return n;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return 0;
    }

    private static String readStaticString(Class<?> cls, String mappedField, String fallbackField) {
        String[] candidates = (mappedField != null && !mappedField.equals(fallbackField))
                ? new String[]{ mappedField, fallbackField }
                : new String[]{ fallbackField };
        for (String name : candidates) {
            if (name == null) continue;
            Field f = ReflectHelper.findFieldIfExists(cls, name);
            if (f != null && f.getType() == String.class) {
                try {
                    f.setAccessible(true);
                    Object v = f.get(null);
                    if (v instanceof String && !((String) v).trim().isEmpty()) {
                        return (String) v;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }
}
