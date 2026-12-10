package com.magiii.televipnext.features.ui;

import android.graphics.Color;
import android.util.SparseArray;
import android.util.SparseIntArray;

import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Pure AMOLED Black surface override for Telegram Night/Dark themes.
 * <p>
 * Turns dark canvas, list, ActionBar, composer panel, and section backgrounds into pure
 * {@code #FF000000} (with subtle {@code #FF0A0A0A} elevated surfaces/dividers) while strictly
 * preserving message bubbles, text contrast, accents, and popup menu colors.
 */
public final class AmoledThemeHook {

    public static final int COLOR_PURE_BLACK = 0xFF000000;
    public static final int COLOR_AMOLED_ELEVATED = 0xFF0B0B0B;
    public static final int COLOR_AMOLED_DIVIDER = 0xFF161616;

    private static final Set<String> PURE_BLACK_KEYS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "windowBackgroundWhite",
            "windowBackgroundGray",
            "windowBackgroundUnchecked",
            "actionBarDefault",
            "actionBarDefaultArchived",
            "actionBarDefaultSearch",
            "chat_messagePanelBackground",
            "chat_emojiPanelBackground",
            "chat_emojiSearchBackground",
            "chats_menuBackground",
            "chats_actionBackground",
            "profile_actionBackground",
            "listSelectorSDK21",
            "player_background",
            "inappPlayerBackground",
            "windowBackgroundWhiteGrayLine",
            "featuredStickers_addButtonPressed"
    )));

    private static final Set<String> ELEVATED_SURFACE_KEYS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "dialogBackground",
            "dialogBackgroundGray",
            "graySection",
            "chats_pinnedOverlay",
            "actionBarActionModeDefault",
            "actionBarActionModeDefaultTop",
            "chat_topPanelBackground",
            "chat_replyPanelLine"
    )));

    private static final Set<String> SUBTLE_DIVIDER_KEYS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "divider",
            "windowBackgroundGrayShadow",
            "chat_messagePanelShadow"
    )));

    private static volatile boolean initialized = false;
    private static volatile Map<Integer, Integer> cachedIntOverrides;

    private AmoledThemeHook() {}

    /**
     * Pure-Java policy deciding whether a Telegram Theme color key name should be overridden
     * in AMOLED Black mode. Returns {@code null} when the key must retain its original theme color
     * (message bubbles, accents, text, popup menus, icons, etc.).
     */
    public static Integer resolveAmoledOverride(String keyName, int originalColor) {
        if (keyName == null || keyName.isEmpty()) return null;
        // Never recolor message bubbles, text, links, accents, or transparent overlays
        if (keyName.startsWith("chat_inBubble") || keyName.startsWith("chat_outBubble")
                || keyName.contains("Text") || keyName.contains("Icon")
                || keyName.contains("Submenu") || keyName.contains("Popup")) {
            return null;
        }
        int alpha = (originalColor >>> 24) & 0xFF;
        if (alpha == 0) return null;

        if (PURE_BLACK_KEYS.contains(keyName)) {
            return alpha == 255 ? COLOR_PURE_BLACK : ((alpha << 24) | (COLOR_PURE_BLACK & 0x00FFFFFF));
        }
        if (ELEVATED_SURFACE_KEYS.contains(keyName)) {
            return alpha == 255 ? COLOR_AMOLED_ELEVATED : ((alpha << 24) | (COLOR_AMOLED_ELEVATED & 0x00FFFFFF));
        }
        if (SUBTLE_DIVIDER_KEYS.contains(keyName)) {
            return alpha == 255 ? COLOR_AMOLED_DIVIDER : ((alpha << 24) | (COLOR_AMOLED_DIVIDER & 0x00FFFFFF));
        }
        return null;
    }

    public static boolean isEnabled() {
        DesignConfig.State st = DesignConfig.getState();
        return st != null && st.amoledBlackTelegram;
    }

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
            if (themeCls == null) return;

            hookApplyThemeMethods(themeCls);
            DesignConfig.addListener(() -> {
                if (isEnabled() && !Theme.isLight()) {
                    applyAmoledToCurrentColors(themeCls);
                }
            });

            if (isEnabled() && !Theme.isLight()) {
                applyAmoledToCurrentColors(themeCls);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookApplyThemeMethods(Class<?> themeCls) {
        String applyName = Obfuscate.getMethodName("Theme", "applyTheme");
        String applyAnimName = Obfuscate.getMethodName("Theme", "applyThemeAnimated");

        for (Method m : themeCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers())) continue;
            String n = m.getName();
            if (n.equals(applyName) || n.equals(applyAnimName)
                    || "applyTheme".equals(n) || "applyThemeAnimated".equals(n)) {
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (isEnabled() && !Theme.isLight()) {
                            applyAmoledToCurrentColors(themeCls);
                        }
                    }
                });
            }
        }
    }

    private static void applyAmoledToCurrentColors(Class<?> themeCls) {
        try {
            Map<Integer, Integer> overrides = getOrBuildKeyOverrides(themeCls);
            if (overrides.isEmpty()) return;

            for (Field f : themeCls.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers())) continue;
                if (!SparseIntArray.class.isAssignableFrom(f.getType())) continue;
                f.setAccessible(true);
                Object val = f.get(null);
                if (!(val instanceof SparseIntArray)) continue;
                SparseIntArray arr = (SparseIntArray) val;
                if (arr.size() < 20) continue;

                for (Map.Entry<Integer, Integer> e : overrides.entrySet()) {
                    int keyId = e.getKey();
                    int idx = arr.indexOfKey(keyId);
                    if (idx >= 0) {
                        int orig = arr.valueAt(idx);
                        int alpha = (orig >>> 24) & 0xFF;
                        if (alpha > 0) {
                            int target = e.getValue();
                            arr.put(keyId, alpha == 255 ? target : ((alpha << 24) | (target & 0x00FFFFFF)));
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    @SuppressWarnings("unchecked")
    private static Map<Integer, Integer> getOrBuildKeyOverrides(Class<?> themeCls) {
        Map<Integer, Integer> cached = cachedIntOverrides;
        if (cached != null) return cached;

        Map<Integer, Integer> built = new HashMap<>();
        try {
            // Path 1: Unobfuscated static int key_<name> fields on Theme
            for (Field f : themeCls.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) || f.getType() != int.class) continue;
                String fn = f.getName();
                if (!fn.startsWith("key_")) continue;
                String keyName = fn.substring(4);
                Integer target = resolveAmoledOverride(keyName, 0xFF1C1C1E);
                if (target != null) {
                    f.setAccessible(true);
                    built.put(f.getInt(null), target);
                }
            }

            // Path 2: R8-safe lookup via ThemeColors SparseArray<String> / HashMap<String, Integer>
            if (built.isEmpty()) {
                Class<?> keyMapperCls = ClassLoad.getClass(ClassNames.THEME_KEY_MAPPER, Utils.classLoader, false);
                if (keyMapperCls != null) {
                    for (Method m : keyMapperCls.getDeclaredMethods()) {
                        if (Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 0
                                && SparseArray.class.isAssignableFrom(m.getReturnType())) {
                            m.setAccessible(true);
                            Object res = m.invoke(null);
                            if (res instanceof SparseArray) {
                                SparseArray<?> sa = (SparseArray<?>) res;
                                for (int i = 0; i < sa.size(); i++) {
                                    Object v = sa.valueAt(i);
                                    if (v instanceof String) {
                                        Integer target = resolveAmoledOverride((String) v, 0xFF1C1C1E);
                                        if (target != null) {
                                            built.put(sa.keyAt(i), target);
                                        }
                                    }
                                }
                            }
                            if (!built.isEmpty()) break;
                        }
                    }
                    if (built.isEmpty()) {
                        for (Field f : keyMapperCls.getDeclaredFields()) {
                            if (Modifier.isStatic(f.getModifiers()) && Map.class.isAssignableFrom(f.getType())) {
                                f.setAccessible(true);
                                Object mapObj = f.get(null);
                                if (mapObj instanceof Map) {
                                    for (Map.Entry<?, ?> entry : ((Map<?, ?>) mapObj).entrySet()) {
                                        if (entry.getKey() instanceof String && entry.getValue() instanceof Integer) {
                                            Integer target = resolveAmoledOverride((String) entry.getKey(), 0xFF1C1C1E);
                                            if (target != null) {
                                                built.put((Integer) entry.getValue(), target);
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}

        if (!built.isEmpty()) {
            cachedIntOverrides = built;
        }
        return built;
    }
}
