package com.magiii.televipnext.xposed.pipelines;

import android.content.Context;
import android.view.ViewGroup;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Single Source of Truth lifecycle registry for live Telegram shell fragments
 * ({@code DialogsActivity}, {@code MainTabsActivity}, {@code SettingsActivity},
 * {@code ProfileActivity}, and {@code ChatActivity}).
 *
 * <p>Allows UI features to install zero hooks at boot when disabled and still apply
 * live updates immediately to already-open fragments when enabled from TeleVip Settings.</p>
 */
public final class ActiveDialogsTracker {

    private static final WeakReference<ViewGroup> EMPTY_VIEW_REF = new WeakReference<>(null);

    private static final Map<Object, WeakReference<ViewGroup>> LIVE_DIALOGS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> LIVE_MAIN_TABS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> LIVE_SETTINGS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, WeakReference<ViewGroup>> LIVE_PROFILES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, WeakReference<ViewGroup>> LIVE_CHATS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static volatile boolean initialized = false;

    private ActiveDialogsTracker() {}

    public static void ensureInitialized() {
        if (initialized) return;
        synchronized (ActiveDialogsTracker.class) {
            if (initialized) return;
            initialized = true;
            try {
                installLifecycleHooks();
            } catch (Throwable t) {
                initialized = false;
                Logger.e(t);
            }
        }
    }

    private static void installLifecycleHooks() {
        final Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
        final Class<?> mainTabsCls = ClassLoad.getClass(ClassNames.MAIN_TABS_ACTIVITY, Utils.classLoader, false);
        final Class<?> settingsCls = ClassLoad.getClass(ClassNames.SETTINGS_ACTIVITY, Utils.classLoader, false);
        final Class<?> profileCls = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY, Utils.classLoader, false);
        final Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);

        if (dialogsCls != null) {
            Method createView = resolveCreateView(dialogsCls, "DialogsActivity");
            if (createView != null) {
                HMethod.hookMethod(createView, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        Object frag = param.thisObject;
                        if (frag == null || !dialogsCls.isInstance(frag)) return;
                        ViewGroup root = param.getResult() instanceof ViewGroup ? (ViewGroup) param.getResult() : null;
                        recordDialogs(frag, root);
                    }
                });
            }
        }

        if (mainTabsCls != null) {
            Method createView = resolveCreateView(mainTabsCls, MappingKeys.OWNER_BASE_FRAGMENT);
            if (createView != null) {
                HMethod.hookMethod(createView, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        Object frag = param.thisObject;
                        if (frag != null && mainTabsCls.isInstance(frag)) {
                            recordMainTabs(frag);
                        }
                    }
                });
            }
        }

        Class<?> bfCls = ClassLoad.getClass(ClassNames.BASE_FRAGMENT, Utils.classLoader, false);
        if (bfCls == null) return;

        Method onResumeM = resolveBaseFragmentMethod(bfCls, MappingKeys.METHOD_ON_RESUME, "onResume");
        if (onResumeM != null) {
            HMethod.hookMethod(onResumeM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    Object frag = param.thisObject;
                    if (frag == null) return;
                    if (dialogsCls != null && dialogsCls.isInstance(frag)) {
                        recordDialogs(frag, resolveFragmentRootView(frag));
                    } else if (mainTabsCls != null && mainTabsCls.isInstance(frag)) {
                        recordMainTabs(frag);
                    } else if (settingsCls != null && settingsCls.isInstance(frag)) {
                        recordSettings(frag);
                    } else if (profileCls != null && profileCls.isInstance(frag)) {
                        recordProfile(frag, resolveFragmentRootView(frag));
                    } else if (chatCls != null && chatCls.isInstance(frag)) {
                        recordChat(frag, resolveFragmentRootView(frag));
                    }
                }
            });
        }

        Method onDestroyM = resolveBaseFragmentMethod(bfCls, "onFragmentDestroy", "onFragmentDestroy");
        if (onDestroyM != null) {
            HMethod.hookMethod(onDestroyM, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    onFragmentDestroyed(param.thisObject);
                }
            });
        }
    }

    private static Method resolveCreateView(Class<?> cls, String ownerKey) {
        String mapped = Obfuscate.getMethodName(ownerKey, MappingKeys.METHOD_CREATE_VIEW);
        Method m = ReflectHelper.findMethodInHierarchy(cls, mapped, Context.class);
        if (m == null && !MappingKeys.METHOD_CREATE_VIEW.equals(mapped)) {
            m = ReflectHelper.findMethodInHierarchy(cls, MappingKeys.METHOD_CREATE_VIEW, Context.class);
        }
        return m;
    }

    private static Method resolveBaseFragmentMethod(Class<?> bfCls, String key, String fallback) {
        String mapped = Obfuscate.getMethodName(MappingKeys.OWNER_BASE_FRAGMENT, key);
        Method m = ReflectHelper.findMethodInHierarchy(bfCls, mapped);
        if (m == null && !fallback.equals(mapped)) {
            m = ReflectHelper.findMethodInHierarchy(bfCls, fallback);
        }
        return m;
    }

    private static ViewGroup resolveFragmentRootView(Object frag) {
        if (frag == null) return null;
        try {
            Object v = MappedReflect.getObject(frag, MappingKeys.OWNER_BASE_FRAGMENT, "fragmentView");
            if (v instanceof ViewGroup) {
                return (ViewGroup) v;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static void recordDialogs(Object frag) {
        recordDialogs(frag, null);
    }

    public static void recordDialogs(Object frag, ViewGroup root) {
        if (frag == null) return;
        synchronized (LIVE_DIALOGS) {
            if (root != null) {
                LIVE_DIALOGS.put(frag, new WeakReference<>(root));
            } else if (!LIVE_DIALOGS.containsKey(frag)) {
                LIVE_DIALOGS.put(frag, EMPTY_VIEW_REF);
            }
        }
    }

    public static void recordMainTabs(Object frag) {
        if (frag != null) {
            LIVE_MAIN_TABS.put(frag, Boolean.TRUE);
        }
    }

    public static void recordSettings(Object frag) {
        if (frag != null) {
            LIVE_SETTINGS.put(frag, Boolean.TRUE);
        }
    }

    public static void recordProfile(Object frag, ViewGroup root) {
        if (frag == null) return;
        synchronized (LIVE_PROFILES) {
            if (root != null) {
                LIVE_PROFILES.put(frag, new WeakReference<>(root));
            } else if (!LIVE_PROFILES.containsKey(frag)) {
                LIVE_PROFILES.put(frag, EMPTY_VIEW_REF);
            }
        }
    }

    public static void recordChat(Object frag, ViewGroup root) {
        if (frag == null) return;
        synchronized (LIVE_CHATS) {
            if (root != null) {
                LIVE_CHATS.put(frag, new WeakReference<>(root));
            } else if (!LIVE_CHATS.containsKey(frag)) {
                LIVE_CHATS.put(frag, EMPTY_VIEW_REF);
            }
        }
    }

    public static void onFragmentDestroyed(Object frag) {
        if (frag == null) return;
        LIVE_DIALOGS.remove(frag);
        LIVE_MAIN_TABS.remove(frag);
        LIVE_SETTINGS.remove(frag);
        LIVE_PROFILES.remove(frag);
        LIVE_CHATS.remove(frag);
    }

    public static List<Object> getLiveDialogs() {
        return snapshotKeys(LIVE_DIALOGS);
    }

    public static List<Map.Entry<Object, ViewGroup>> getLiveDialogsWithViews() {
        return snapshotEntries(LIVE_DIALOGS);
    }

    public static List<Object> getLiveMainTabs() {
        return snapshotKeys(LIVE_MAIN_TABS);
    }

    public static List<Object> getLiveSettings() {
        return snapshotKeys(LIVE_SETTINGS);
    }

    public static List<Object> getLiveProfiles() {
        return snapshotKeys(LIVE_PROFILES);
    }

    public static List<Map.Entry<Object, ViewGroup>> getLiveProfilesWithViews() {
        return snapshotEntries(LIVE_PROFILES);
    }

    public static List<Object> getLiveChats() {
        return snapshotKeys(LIVE_CHATS);
    }

    public static List<Map.Entry<Object, ViewGroup>> getLiveChatsWithViews() {
        return snapshotEntries(LIVE_CHATS);
    }

    private static List<Object> snapshotKeys(Map<Object, ?> map) {
        synchronized (map) {
            if (map.isEmpty()) return Collections.emptyList();
            List<Object> out = new ArrayList<>(map.size());
            for (Object key : map.keySet()) {
                if (key != null) {
                    out.add(key);
                }
            }
            return out;
        }
    }

    private static List<Map.Entry<Object, ViewGroup>> snapshotEntries(
            Map<Object, WeakReference<ViewGroup>> map) {
        synchronized (map) {
            if (map.isEmpty()) return Collections.emptyList();
            List<Map.Entry<Object, ViewGroup>> out = new ArrayList<>(map.size());
            for (Map.Entry<Object, WeakReference<ViewGroup>> entry : map.entrySet()) {
                Object key = entry.getKey();
                if (key == null) continue;
                WeakReference<ViewGroup> ref = entry.getValue();
                out.add(new AbstractMap.SimpleImmutableEntry<>(key, ref != null ? ref.get() : null));
            }
            return out;
        }
    }

    public static void clearForTests() {
        LIVE_DIALOGS.clear();
        LIVE_MAIN_TABS.clear();
        LIVE_SETTINGS.clear();
        LIVE_PROFILES.clear();
        LIVE_CHATS.clear();
    }
}
