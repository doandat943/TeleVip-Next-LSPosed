package com.magiii.televipnext.features.ui.declutter;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Hides Telegram promotional &amp; monetization clutter rows (Telegram Premium, My Stars, My Grams,
 * Wallet, Telegram Business, Send a Gift, Telegram Features, Invite Friends) from Settings and
 * profile/channel menus without ever touching TeleVip Next's own entry row.
 */
public final class HidePremiumClutter {

    private static final Set<String> CLUTTER_LABELS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "telegram premium",
            "my stars",
            "telegram stars",
            "my grams",
            "wallet",
            "telegram business",
            "send a gift",
            "gift premium",
            "telegram features",
            "invite friends",
            "sao của tôi",
            "gửi quà",
            "tặng quà",
            "ví",
            "tính năng telegram",
            "mời bạn bè",
            "telegram для бизнеса",
            "мои звёзды",
            "отправить подарок",
            "возможности telegram",
            "пригласить друзей",
            "disabling ads",
            "отключение рекламы",
            "get ime premium",
            "оформить ime premium",
            "ads in ime",
            "stars for ads",
            "grow faster"
    )));

    private static volatile boolean initialized = false;

    private HidePremiumClutter() {}

    public static boolean isEnabled() {
        return ConfigManager.hidePremiumClutter != null && ConfigManager.hidePremiumClutter.isEnable();
    }

    /**
     * Pure-Java label matcher for promotional/monetization rows in Telegram Settings &amp; Contacts.
     * Supports English and common localized strings while always preserving TeleVip Next rows.
     */
    public static boolean shouldHideClutterLabel(CharSequence text) {
        if (text == null) return false;
        String norm = text.toString().trim().toLowerCase(Locale.ROOT);
        if (norm.isEmpty()) return false;
        if (norm.contains("televip")) return false;
        return CLUTTER_LABELS.contains(norm);
    }

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            hookSettingsCellVisibility();
            hookSettingsActivityRows();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookSettingsCellVisibility() {
        // Cleanly collapse clutter rows inside Telegram's modern SettingsActivity$SettingCell & TextCell
        String[] candidateClasses = new String[]{
                ClassNames.SETTINGS_ACTIVITY_SETTING_CELL,
                ClassNames.TEXT_CELL
        };
        String mappedSettingSet = Obfuscate.getMethodName("SettingsActivity$SettingCell", "set");
        for (String clsName : candidateClasses) {
            Class<?> cls = ClassLoad.getClass(clsName, Utils.classLoader, false);
            if (cls == null) continue;
            boolean isSettingCell = ClassNames.SETTINGS_ACTIVITY_SETTING_CELL.equals(clsName);
            for (Method m : cls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers())) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length >= 1 && (pt[0] == CharSequence.class || pt[0] == String.class)
                        && m.getReturnType() == void.class) {
                    String mn = m.getName();
                    boolean matchesTarget = mn.startsWith("setText")
                            || "set".equals(mn)
                            || (isSettingCell && mappedSettingSet != null && mappedSettingSet.equals(mn))
                            || (mn.length() <= 2 && pt.length >= 2);
                    if (matchesTarget) {
                        HMethod.hookMethod(m, new BaseMethodHook() {
                            @Override
                            protected void afterMethod(MethodHookParam param) {
                                if (!(param.thisObject instanceof View)) return;
                                View cell = (View) param.thisObject;
                                if (!isEnabled()) {
                                    // Always restore previously collapsed recycled cells after toggle-OFF
                                    if (Boolean.TRUE.equals(cell.getTag(0x5456_434C))) {
                                        restoreView(cell);
                                    }
                                    return;
                                }
                                if (param.args == null || param.args.length == 0) return;
                                Object first = param.args[0];
                                if (!(first instanceof CharSequence)) return;
                                if (shouldHideClutterLabel((CharSequence) first)) {
                                    collapseView(cell);
                                } else if (Boolean.TRUE.equals(cell.getTag(0x5456_434C))) {
                                    restoreView(cell);
                                }
                            }
                        });
                    }
                }
            }
        }
    }

    private static void hookSettingsActivityRows() {
        Class<?> profileCls = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY, Utils.classLoader, false);
        if (profileCls != null) {
            Method createView = MappedReflect.resolveMethodInHierarchy(
                    profileCls, "ProfileActivity", "createView", android.content.Context.class);
            if (createView != null) {
                HMethod.hookMethod(createView, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (!isEnabled() || !(param.getResult() instanceof View)) return;
                        scrubGiftButtons((View) param.getResult());
                    }
                });
            }
        }
    }

    private static void scrubGiftButtons(View root) {
        if (root == null) return;
        CharSequence cd = root.getContentDescription();
        if (cd != null && shouldHideClutterLabel(cd)) {
            root.setVisibility(View.GONE);
            return;
        }
        if (root instanceof TextView && shouldHideClutterLabel(((TextView) root).getText())) {
            root.setVisibility(View.GONE);
            return;
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                scrubGiftButtons(vg.getChildAt(i));
            }
        }
    }

    private static void collapseView(View cell) {
        try {
            cell.setTag(0x5456_434C, Boolean.TRUE);
            cell.setVisibility(View.GONE);
            ViewGroup.LayoutParams lp = cell.getLayoutParams();
            if (lp != null && lp.height != 0) {
                if (cell.getTag(0x5456_434D) == null) {
                    cell.setTag(0x5456_434D, lp.height);
                }
                lp.height = 0;
                applyLayoutParamsSafe(cell, lp);
            }
        } catch (Throwable ignored) {}
    }

    private static void restoreView(View cell) {
        try {
            cell.setTag(0x5456_434C, null);
            cell.setVisibility(View.VISIBLE);
            Object savedH = cell.getTag(0x5456_434D);
            cell.setTag(0x5456_434D, null);
            ViewGroup.LayoutParams lp = cell.getLayoutParams();
            if (lp != null) {
                if (savedH instanceof Integer) {
                    lp.height = (Integer) savedH;
                } else if (lp.height == 0) {
                    lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                }
                applyLayoutParamsSafe(cell, lp);
            }
        } catch (Throwable ignored) {}
    }

    private static void applyLayoutParamsSafe(View cell, ViewGroup.LayoutParams lp) {
        if (cell.isInLayout()) {
            cell.post(() -> cell.setLayoutParams(lp));
        } else {
            cell.setLayoutParams(lp);
        }
    }
}
