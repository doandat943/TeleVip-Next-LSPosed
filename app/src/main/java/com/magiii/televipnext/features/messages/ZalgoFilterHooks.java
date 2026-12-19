package com.magiii.televipnext.features.messages;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/**
 * Sanitizes incoming/bound {@code TLRPC$Message} text and captions before {@code MessageObject}
 * builds {@code textLayoutBlocks}, remapping entity offsets cleanly.
 */
public final class ZalgoFilterHooks {

    private static volatile boolean initialized = false;

    private ZalgoFilterHooks() {}

    public static boolean isEnabled() {
        MessageFilterConfig.State st = MessageFilterConfig.getState();
        return st != null && st.enabled && st.filterZalgoText;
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

    static void sanitizeTlMessage(Object tlMsg) {
        if (tlMsg == null) return;
        synchronized (tlMsg) {
            try {
                String raw = MappedReflect.getString(tlMsg, "TLRPC$Message", "message");
                if (raw == null || raw.length() < 4 || !ZalgoSanitizer.needsSanitization(raw)) {
                    return;
                }
                ZalgoSanitizer.SanitizeResult res = ZalgoSanitizer.sanitizeWithMap(raw);
                if (!res.modified) {
                    return;
                }

                Object rawEntities = MappedReflect.getObject(tlMsg, "TLRPC$Message", "entities");
                ArrayList<Object> clonedEntities = null;
                if (rawEntities instanceof List<?>) {
                    List<?> entities = (List<?>) rawEntities;
                    clonedEntities = new ArrayList<>(entities.size());
                    for (int i = 0; i < entities.size(); i++) {
                        Object ent = entities.get(i);
                        if (ent == null) continue;
                        Object copy = cloneEntity(ent);
                        if (copy == null) {
                            return;
                        }
                        int offset = MappedReflect.getInt(ent, "TLRPC$MessageEntity", "offset", -1);
                        int length = MappedReflect.getInt(ent, "TLRPC$MessageEntity", "length", -1);
                        if (offset >= 0 && length > 0) {
                            int[] remapped = ZalgoSanitizer.remapEntityRange(res.origToNew, offset, length);
                            if (remapped[1] <= 0) {
                                continue;
                            }
                            MappedReflect.setInt(copy, "TLRPC$MessageEntity", "offset", remapped[0]);
                            MappedReflect.setInt(copy, "TLRPC$MessageEntity", "length", remapped[1]);
                        }
                        clonedEntities.add(copy);
                    }
                }
                if (clonedEntities != null) {
                    MappedReflect.setObject(tlMsg, "TLRPC$Message", "entities", clonedEntities);
                }
                MappedReflect.setObject(tlMsg, "TLRPC$Message", "message", res.text);
            } catch (Throwable ignored) {}
        }
    }

    private static Object cloneEntity(Object ent) {
        try {
            Object copy = ReflectHelper.allocateInstance(ent.getClass());
            if (copy == null) return null;
            for (Class<?> c = ent.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    f.set(copy, f.get(ent));
                }
            }
            return copy;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
