package com.magiii.televipnext.features.messages;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;

import java.lang.reflect.Constructor;
import java.util.List;

/**
 * Sanitizes incoming/bound {@code TLRPC$Message} text and captions before {@code MessageObject}
 * builds {@code textLayoutBlocks}, remapping entity offsets cleanly.
 */
public final class ZalgoFilterHooks {

    private static volatile boolean initialized = false;

    private ZalgoFilterHooks() {}

    public static boolean isEnabled() {
        return ConfigManager.filterZalgoText != null && ConfigManager.filterZalgoText.isEnable();
    }

    public static void init() {
        if (initialized) return;
        synchronized (ZalgoFilterHooks.class) {
            if (initialized) return;
            try {
                Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
                Class<?> tlMsgCls = ClassLoad.getClass(ClassNames.MESSAGE, Utils.classLoader, false);
                if (msgObjCls == null || tlMsgCls == null) return;

                BaseMethodHook hook = new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!isEnabled() || param.args == null) return;
                        for (Object arg : param.args) {
                            if (arg != null && tlMsgCls.isInstance(arg)) {
                                sanitizeTlMessage(arg);
                            }
                        }
                    }
                };
                for (Constructor<?> ctor : msgObjCls.getDeclaredConstructors()) {
                    HMethod.hookConstructor(ctor, hook);
                }
                initialized = true;
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    private static void sanitizeTlMessage(Object tlMsg) {
        try {
            String raw = MappedReflect.getString(tlMsg, "TLRPC$Message", "message");
            if (raw == null || raw.length() < 4 || !ZalgoSanitizer.needsSanitization(raw)) {
                return;
            }
            ZalgoSanitizer.SanitizeResult res = ZalgoSanitizer.sanitizeWithMap(raw);
            if (!res.modified) {
                return;
            }
            MappedReflect.setObject(tlMsg, "TLRPC$Message", "message", res.text);

            Object rawEntities = MappedReflect.getObject(tlMsg, "TLRPC$Message", "entities");
            if (rawEntities instanceof List<?>) {
                List<?> entities = (List<?>) rawEntities;
                for (int i = entities.size() - 1; i >= 0; i--) {
                    Object ent = entities.get(i);
                    if (ent == null) continue;
                    int offset = MappedReflect.getInt(ent, "TLRPC$MessageEntity", "offset", -1);
                    int length = MappedReflect.getInt(ent, "TLRPC$MessageEntity", "length", -1);
                    if (offset < 0 || length <= 0) continue;
                    int[] remapped = ZalgoSanitizer.remapEntityRange(res.origToNew, offset, length);
                    if (remapped[1] <= 0) {
                        entities.remove(i);
                    } else {
                        MappedReflect.setInt(ent, "TLRPC$MessageEntity", "offset", remapped[0]);
                        MappedReflect.setInt(ent, "TLRPC$MessageEntity", "length", remapped[1]);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }
}
