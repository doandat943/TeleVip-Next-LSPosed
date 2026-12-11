package com.magiii.televipnext.bookmark;

import android.util.Log;

import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.virtuals.ui.ChatActivity;
import com.magiii.televipnext.virtuals.ActionBar.ActionBarMenuItem;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Adds a bookmark item to the chat overflow menu using TeleVip's DEX mappings.
 * Weak listener/chat references avoid retaining closed chat screens.
 */
final class BookmarkMenuIntegration {

    // Telegram 13.4+ may store menu IDs as signed bytes; keep the ID in range.
    static final int MENU_ID = -121;

    private static final String TAG = "TeleVipBookmark";
    private static final Map<Object, WeakReference<Object>> LISTENER_TO_CHAT =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<Method> HOOKED_CLICK_METHODS =
            Collections.synchronizedSet(new HashSet<>());

    private BookmarkMenuIntegration() {}

    static boolean attach(Object chat) {
        if (chat == null || XposedCompat.getBackend() == null) return false;
        try {
            ChatActivity wrapped = new ChatActivity(chat);
            ActionBarMenuItem menu = wrapped.getHeaderItem();
            Object menuObject = menu.getActionBarMenuItem();
            Object bar = wrapped.getActionBar();
            if (menuObject == null || bar == null) {
                log(Log.WARN, "MENU_UNAVAILABLE missing header or ActionBar");
                return false;
            }

            String listenerFieldName = Obfuscate.getFieldName(
                    "ActionBar", "actionBarMenuOnItemClick");
            Field listenerField = findInstanceField(bar.getClass(), listenerFieldName);
            if (listenerField == null) {
                log(Log.WARN, "MENU_UNAVAILABLE unmapped ActionBar callback");
                return false;
            }
            Object listener = listenerField.get(bar);
            if (listener == null) {
                log(Log.WARN, "MENU_UNAVAILABLE ActionBar callback is null");
                return false;
            }
            Method click = findMenuClickMethod(listener.getClass(), Obfuscate.getMethodName(
                    "ActionBar$ActionBarMenuOnItemClick", "onItemClick"));
            Method insert = findSubItemMethod(
                    menuObject.getClass(),
                    Obfuscate.getMethodName("ActionBarMenuItem", "lazilyAddSubItem"),
                    Obfuscate.getMethodName("ActionBarMenuItem", "addSubItem"));
            if (click == null || insert == null) {
                log(Log.WARN, "MENU_UNAVAILABLE click or insertion signature mismatched");
                return false;
            }

            if (!hookClickIfNeeded(click)) return false;

            int icon = SettingsIconResolver.resolveDrawableId(
                    "msg_saved", "msg_pin", "msg_archive", "msg_check");
            if (icon == 0) icon = SettingsIconResolver.getIconSettings();
            if (icon == 0) {
                log(Log.WARN, "MENU_UNAVAILABLE no host drawable");
                return false;
            }

            Object item = insert.invoke(menuObject, MENU_ID, icon, Translator.get(Keys.ChatBookmarks));
            if (item == null) {
                log(Log.WARN, "MENU_UNAVAILABLE insertion returned no item");
                return false;
            }

            LISTENER_TO_CHAT.put(listener, new WeakReference<>(chat));
            log(Log.INFO, "MENU_ATTACHED via=dex-mapped-actionbar layout=overflow");
            return true;
        } catch (Throwable t) {
            XposedCompat.log(Log.ERROR, TAG, "MENU_ATTACH_FAILED", t);
            return false;
        }
    }

    private static boolean hookClickIfNeeded(Method click) {
        synchronized (HOOKED_CLICK_METHODS) {
            if (HOOKED_CLICK_METHODS.contains(click)) return true;
            try {
                XposedCompat.hookMethod(click, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (param.args == null || param.args.length != 1
                                || !(param.args[0] instanceof Integer)
                                || ((Integer) param.args[0]) != MENU_ID) return;
                        WeakReference<Object> owner = LISTENER_TO_CHAT.get(param.thisObject);
                        Object chat = owner == null ? null : owner.get();
                        if (chat == null) return;

                        // Only intercept our own added item, never host menu IDs.
                        param.setResult(null);
                        try {
                            ChatBookmarkFeature.showManagerForChat(chat);
                        } catch (Throwable t) {
                            XposedCompat.log(Log.ERROR, TAG, "MENU_ACTION_FAILED", t);
                        }
                    }
                });
                HOOKED_CLICK_METHODS.add(click);
                return true;
            } catch (Throwable t) {
                XposedCompat.log(Log.ERROR, TAG, "MENU_CLICK_HOOK_FAILED", t);
                return false;
            }
        }
    }

    static Field findInstanceField(Class<?> type, String name) {
        if (type == null || name == null || name.isEmpty()) return null;
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) return null;
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    /**
     * The ActionBar's per-chat listener implements an instance void onItemClick(int).
     * The method itself may be R8-renamed; its validated name comes from mappings.
     */
    static Method findMenuClickMethod(Class<?> listener, String mappedName) {
        if (listener == null || mappedName == null || mappedName.isEmpty()) return null;
        for (Class<?> c = listener; c != null; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(mappedName, int.class);
                if (Modifier.isAbstract(m.getModifiers())
                        || Modifier.isStatic(m.getModifiers())
                        || m.getReturnType() != void.class) return null;
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    /**
     * Prefer the host's lazilyAddSubItem; fall back to addSubItem only if
     * the DEX resolver provides it. Validate the parameters and return type:
     * recent obfuscated builds distinguish these overloads by signature.
     */
    static Method findSubItemMethod(Class<?> type, String mappedLazy, String mappedAdd) {
        if (type == null) return null;
        for (String name : new String[]{mappedLazy, mappedAdd}) {
            if (name == null || name.isEmpty()) continue;
            for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                for (Method m : c.getDeclaredMethods()) {
                    Class<?>[] pt = m.getParameterTypes();
                    if (!m.getName().equals(name) || Modifier.isStatic(m.getModifiers())
                            || pt.length != 3 || pt[0] != int.class || pt[1] != int.class
                            || !(pt[2] == String.class || pt[2] == CharSequence.class)
                            || m.getReturnType().isPrimitive()) continue;
                    try {
                        m.setAccessible(true);
                        return m;
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        return null;
    }

    private static void log(int priority, String message) {
        XposedCompat.log(priority, TAG, message);
    }
}
