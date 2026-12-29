package com.magiii.televipnext.features.privacy.hidephone;

import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.view.View;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.features.ui.profile.ShowProfileIdDc;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;
import com.magiii.televipnext.xposed.pipelines.ActiveDialogsTracker;
import com.magiii.televipnext.xposed.pipelines.FragmentLifecyclePipeline;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

import com.magiii.televipnext.core.utils.MainThread;
/**
 * Hides, spoilers, or replaces the signed-in user's own phone number across SettingsActivity,
 * UserInfoActivity (Telegram 13.4+ account settings), ProfileActivity (updateRowsIds /
 * TextDetailCell), and VALIDATE_PHONE_NUMBER suggestion banners without mutating TLRPC$User#phone.
 */
public class HidePhone {

    public static final int MODE_OFF = 0;
    public static final int MODE_HIDE = 1;
    public static final int MODE_SPOILER = 2;
    public static final int MODE_CUSTOM = 3;
    public static final String DEFAULT_CUSTOM_PHONE = "+00 000 000 0000";
    private static final int MAX_CUSTOM_PHONE_LEN = 40;
    private static final String[] FAKE_PHONE_TEMPLATES = {
            "+1 555 XXX XXXX",
            "+44 7700 9XXXXX",
            "+84 9XX XXX XXX",
            "+49 15X XXXXXXXX",
            "+81 90 XXXX XXXX",
            "+33 6 XX XX XX XX",
            "+61 4XX XXX XXX"
    };

    /** Returns true when {@code view} carries a phone spoiler managed by TeleVip's HidePhone feature. */
    public static boolean isSpoilerView(View view) {
        return view instanceof TextView && SpoilerRenderer.isModifiedByHidePhone((TextView) view);
    }

    private static final String BULLET_SEP = " \u2022 ";
    private static final String EXTRA_RESTORE_CG_HIDE = "tv_restore_cg_hide";
    private static final String EXTRA_FALLBACK_BLUR = "tv_fallback_blur";

    private static volatile boolean loaded;

    private static final Map<Object, WeakReference<Object>> SETTINGS_ACTIVITIES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> PROFILE_ACTIVITIES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> USER_INFO_ADAPTERS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> SETTINGS_ADAPTERS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ConcurrentHashMap<Class<?>, Optional<Field>> TEXT_DETAIL_TEXT_VIEW_FIELDS =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Optional<Field>> SETTING_CELL_TITLE_FIELDS =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> SETTINGS_SUBTITLE_FALLBACK_FIELDS =
            new ConcurrentHashMap<>();

    private static volatile Method profileUpdateRowsMethod;
    private static volatile Field profilePhoneRowField;
    private static volatile Field profileRowCountField;
    private static volatile Field profileListAdapterField;
    private static volatile Field[] profileRowFields = new Field[0];
    private static volatile Field settingsNativeHidePhoneField;
    private static volatile boolean settingsNativeHidePhoneSearched;

    public static int getMode() {
        if (ConfigManager.hidePhone == null) {
            return MODE_OFF;
        }
        return ConfigManager.hidePhone.getIntValue();
    }

    public static String getCustomPhone() {
        if (!ConfigPreferences.isInitialized()) {
            return "";
        }
        String stored = ConfigPreferences.getString(Keys.HidePhoneCustomNumber);
        return sanitizeCustomPhone(stored);
    }

    public static void setCustomPhone(String raw) {
        if (!ConfigPreferences.isInitialized()) {
            return;
        }
        ConfigPreferences.putString(Keys.HidePhoneCustomNumber, sanitizeCustomPhone(raw));
    }

    public static String sanitizeCustomPhone(String raw) {
        if (raw == null) {
            return "";
        }
        String cleaned = raw.replace('\r', ' ').replace('\n', ' ').trim();
        if (cleaned.length() > MAX_CUSTOM_PHONE_LEN) {
            cleaned = cleaned.substring(0, MAX_CUSTOM_PHONE_LEN).trim();
        }
        return cleaned;
    }

    public static String resolveCustomDisplayPhone(String raw) {
        String s = sanitizeCustomPhone(raw);
        return s.isEmpty() ? DEFAULT_CUSTOM_PHONE : s;
    }

    public static String generateRandomFakePhone() {
        return generateRandomFakePhone(ThreadLocalRandom.current());
    }

    static String generateRandomFakePhone(Random rng) {
        Random r = rng != null ? rng : ThreadLocalRandom.current();
        String tpl = FAKE_PHONE_TEMPLATES[r.nextInt(FAKE_PHONE_TEMPLATES.length)];
        StringBuilder sb = new StringBuilder(tpl.length());
        for (int i = 0; i < tpl.length(); i++) {
            char c = tpl.charAt(i);
            sb.append(c == 'X' ? (char) ('0' + r.nextInt(10)) : c);
        }
        return sanitizeCustomPhone(sb.toString());
    }

    public static void init() {
        if (!loaded) {
            synchronized (HidePhone.class) {
                if (!loaded) {
                    loaded = true;
                    hookSettingsHeader();
                    hookSettingsValidatePhoneBanner();
                    hookUserInfoActivity();
                    hookSettingCellBindView();
                    hookProfilePhoneRow();
                    hookProfilePhoneCell();
                }
            }
        }
        refreshAll();
    }

    public static void refreshAll() {
        List<Object> trackedSettings = ActiveDialogsTracker.getLiveSettings();
        List<Object> trackedProfiles = ActiveDialogsTracker.getLiveProfiles();
        boolean hasSettings = !trackedSettings.isEmpty();
        synchronized (SETTINGS_ACTIVITIES) {
            hasSettings = hasSettings || !SETTINGS_ACTIVITIES.isEmpty();
        }
        boolean hasProfiles = !trackedProfiles.isEmpty();
        synchronized (PROFILE_ACTIVITIES) {
            hasProfiles = hasProfiles || !PROFILE_ACTIVITIES.isEmpty();
        }
        boolean hasAdapters;
        synchronized (USER_INFO_ADAPTERS) {
            hasAdapters = !USER_INFO_ADAPTERS.isEmpty();
        }
        if (!hasAdapters) {
            synchronized (SETTINGS_ADAPTERS) {
                hasAdapters = !SETTINGS_ADAPTERS.isEmpty();
            }
        }
        if (!hasSettings && !hasProfiles && !hasAdapters) {
            return;
        }

        MainThread.post(() -> {
            List<Object> settingsActivities = new ArrayList<>();
            List<Object> settingsUsers = new ArrayList<>();
            java.util.IdentityHashMap<Object, Boolean> seenSettings = new java.util.IdentityHashMap<>();
            synchronized (SETTINGS_ACTIVITIES) {
                for (Map.Entry<Object, WeakReference<Object>> entry : SETTINGS_ACTIVITIES.entrySet()) {
                    Object sa = entry.getKey();
                    if (sa == null || seenSettings.put(sa, Boolean.TRUE) != null) continue;
                    WeakReference<Object> userRef = entry.getValue();
                    Object user = userRef != null ? userRef.get() : null;
                    settingsActivities.add(sa);
                    settingsUsers.add(user);
                }
            }
            for (Object sa : ActiveDialogsTracker.getLiveSettings()) {
                if (sa == null || seenSettings.put(sa, Boolean.TRUE) != null) continue;
                settingsActivities.add(sa);
                settingsUsers.add(null);
            }

            Object fallbackCurrentUser = null;
            boolean fallbackUserChecked = false;
            for (int i = 0; i < settingsActivities.size(); i++) {
                Object sa = settingsActivities.get(i);
                Object user = settingsUsers.get(i);
                try {
                    String m0 = Obfuscate.getMethodName("SettingsActivity", "setInfo0");
                    if (!TextUtils.isEmpty(m0) && ReflectHelper.findMethodExactIfExists(sa.getClass(), m0) != null) {
                        ReflectHelper.callMethod(sa, m0);
                    } else {
                        if (user == null && !fallbackUserChecked) {
                            fallbackUserChecked = true;
                            try {
                                fallbackCurrentUser = UserConfig.getInstance(
                                        UserConfig.getSelectedAccount()).getCurrentUser().getUser();
                            } catch (Throwable ignored) {}
                        }
                        Object effectiveUser = user != null ? user : fallbackCurrentUser;
                        if (effectiveUser != null) {
                            String m1 = Obfuscate.getMethodName("SettingsActivity", "setInfo");
                            Class<?> userCls = ClassLoad.getClass(ClassNames.TLRPC_USER, Utils.classLoader, false);
                            if (!TextUtils.isEmpty(m1) && userCls != null
                                    && ReflectHelper.findMethodExactIfExists(sa.getClass(), m1, userCls) != null) {
                                ReflectHelper.callMethod(sa, m1, effectiveUser);
                            }
                        }
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }

            Method updateRows = profileUpdateRowsMethod;
            if (updateRows != null) {
                List<Object> profileSnapshot = new ArrayList<>();
                java.util.IdentityHashMap<Object, Boolean> seenProfiles = new java.util.IdentityHashMap<>();
                synchronized (PROFILE_ACTIVITIES) {
                    for (Object pa : PROFILE_ACTIVITIES.keySet()) {
                        if (pa != null && seenProfiles.put(pa, Boolean.TRUE) == null) {
                            profileSnapshot.add(pa);
                        }
                    }
                }
                for (Object pa : ActiveDialogsTracker.getLiveProfiles()) {
                    if (pa != null && seenProfiles.put(pa, Boolean.TRUE) == null) {
                        profileSnapshot.add(pa);
                    }
                }
                for (Object pa : profileSnapshot) {
                    try {
                        updateRows.invoke(pa);
                        Field adapterField = profileListAdapterField;
                        if (adapterField != null) {
                            notifyAdapterDataSetChanged(adapterField.get(pa));
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            }
            refreshTrackedUniversalAdapters(USER_INFO_ADAPTERS);
            refreshTrackedUniversalAdapters(SETTINGS_ADAPTERS);
        });
    }

    private static void refreshTrackedUniversalAdapters(Map<Object, Boolean> registry) {
        List<Object> snapshot;
        synchronized (registry) {
            if (registry.isEmpty()) return;
            snapshot = new ArrayList<>(registry.keySet());
        }
        for (Object adapter : snapshot) {
            if (adapter == null) continue;
            try {
                Method upd = findUniversalAdapterUpdateMethod(adapter.getClass());
                if (upd != null) {
                    upd.setAccessible(true);
                    upd.invoke(adapter, false);
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    static Method findUniversalAdapterUpdateMethod(Class<?> adapterClass) {
        if (adapterClass == null) return null;
        String mapped = Obfuscate.getMethodName("UniversalAdapter", "update");
        if (!TextUtils.isEmpty(mapped)) {
            Method m = ReflectHelper.findMethodInHierarchy(adapterClass, mapped, boolean.class);
            if (m != null && !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class) {
                return m;
            }
        }
        if (!"update".equals(mapped)) {
            Method m = ReflectHelper.findMethodInHierarchy(adapterClass, "update", boolean.class);
            if (m != null && !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class) {
                return m;
            }
        }
        for (Method m : adapterClass.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class
                    && m.getParameterCount() == 1 && m.getParameterTypes()[0] == boolean.class) {
                return m;
            }
        }
        return null;
    }

    private static void notifyAdapterDataSetChanged(Object adapter) {
        if (adapter == null) return;
        try {
            String mapped = Obfuscate.getMethodName("RecyclerView$Adapter", "notifyDataSetChanged");
            Method m = !TextUtils.isEmpty(mapped)
                    ? ReflectHelper.findMethodInHierarchy(adapter.getClass(), mapped, false)
                    : null;
            if (m == null && !"notifyDataSetChanged".equals(mapped)) {
                m = ReflectHelper.findMethodInHierarchy(adapter.getClass(), "notifyDataSetChanged", false);
            }
            if (m != null) {
                m.invoke(adapter);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookSettingsHeader() {
        try {
            Class<?> settingsCls = ClassLoad.getClass(ClassNames.SETTINGS_ACTIVITY, Utils.classLoader, false);
            Class<?> userCls = ClassLoad.getClass(ClassNames.TLRPC_USER, Utils.classLoader, false);
            String setInfoName = Obfuscate.getMethodName("SettingsActivity", "setInfo");
            if (settingsCls == null || userCls == null || TextUtils.isEmpty(setInfoName)) {
                return;
            }
            if (ReflectHelper.findMethodExactIfExists(settingsCls, setInfoName, userCls) == null) {
                return;
            }
            HMethod.hookMethod(settingsCls, setInfoName, userCls, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.thisObject == null || getMode() == MODE_OFF) {
                        return;
                    }
                    Field cgHideField = resolveSettingsNativeHidePhoneField(param.thisObject.getClass());
                    if (cgHideField == null) return;
                    try {
                        if (cgHideField.getBoolean(param.thisObject)) {
                            cgHideField.setBoolean(param.thisObject, false);
                            param.setObjectExtra(EXTRA_RESTORE_CG_HIDE, cgHideField);
                        }
                    } catch (Throwable ignored) {
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    Object restoreExtra = param.getObjectExtra(EXTRA_RESTORE_CG_HIDE);
                    try {
                        if (param.hasThrowable() || param.thisObject == null
                                || param.args == null || param.args.length == 0) {
                            return;
                        }
                        Object user = param.args[0];
                        SETTINGS_ACTIVITIES.put(param.thisObject, new WeakReference<>(user));
                        applySettingsHeader(param.thisObject, user);
                    } catch (Throwable t) {
                        Logger.e(t);
                    } finally {
                        if (restoreExtra instanceof Field && param.thisObject != null) {
                            try {
                                ((Field) restoreExtra).setBoolean(param.thisObject, true);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                }
            });
            hookSettingsLifecycle(settingsCls);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookSettingsLifecycle(Class<?> settingsCls) {
        FragmentLifecyclePipeline.registerOnResumeAfter(frag -> {
            if (settingsCls.isInstance(frag)) {
                recoverSettingsSpoiler(frag);
            }
        });
        FragmentLifecyclePipeline.registerOnPauseAfter(frag -> {
            if (settingsCls.isInstance(frag)) {
                recoverSettingsSpoiler(frag);
            }
        });
    }

    private static void recoverSettingsSpoiler(Object settingsActivity) {
        if (settingsActivity == null || getMode() != MODE_SPOILER) {
            return;
        }
        Field subtitleField = resolveSettingsSubtitleField(settingsActivity.getClass());
        TextView subtitleView = readSettingsSubtitleView(settingsActivity, subtitleField);
        if (subtitleView != null && SpoilerRenderer.isModifiedByHidePhone(subtitleView)) {
            SpoilerRenderer.recoverSpoilerView(subtitleView);
            return;
        }
        Field fallbackField = SETTINGS_SUBTITLE_FALLBACK_FIELDS.get(settingsActivity.getClass());
        if (fallbackField != null && !fallbackField.equals(subtitleField)) {
            TextView fallbackView = readSettingsSubtitleView(settingsActivity, fallbackField);
            if (fallbackView != null) {
                SpoilerRenderer.recoverSpoilerView(fallbackView);
                return;
            }
        }
        if (subtitleView != null) {
            SpoilerRenderer.recoverSpoilerView(subtitleView);
        }
    }

    private static Field resolveSettingsSubtitleField(Class<?> cls) {
        Field mapped = findFieldWithFallback(cls, "SettingsActivity", "subtitleView", "subtitleView");
        if (mapped != null && TextView.class.isAssignableFrom(mapped.getType())) {
            return mapped;
        }
        return cls != null ? SETTINGS_SUBTITLE_FALLBACK_FIELDS.get(cls) : null;
    }

    static final class SettingsSubtitleParts {
        final String phonePart;
        final String restPart;
        final String suffixOnly;

        SettingsSubtitleParts(String phonePart, String restPart, String suffixOnly) {
            this.phonePart = phonePart;
            this.restPart = restPart;
            this.suffixOnly = suffixOnly;
        }
    }

    static SettingsSubtitleParts parseSettingsSubtitle(String raw) {
        String safe = raw != null ? raw : "";
        int sepIdx = safe.indexOf(BULLET_SEP);
        String phonePart = sepIdx >= 0 ? safe.substring(0, sepIdx) : safe;
        String restPart = sepIdx >= 0 ? safe.substring(sepIdx) : "";
        String suffixOnly = sepIdx >= 0 ? safe.substring(sepIdx + BULLET_SEP.length()) : "";
        return new SettingsSubtitleParts(phonePart, restPart, suffixOnly);
    }

    interface FieldTextMatcher {
        boolean matches(Field field, Object value);
    }

    static Field findMatchingInstanceField(
            Object owner, Class<?> requiredType, Field skipField, FieldTextMatcher matcher) {
        if (owner == null || requiredType == null || matcher == null) {
            return null;
        }
        for (Class<?> cur = owner.getClass(); cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Field f : cur.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (!requiredType.isAssignableFrom(f.getType())) continue;
                if (skipField != null && f.equals(skipField)) continue;
                try {
                    f.setAccessible(true);
                    Object val = f.get(owner);
                    if (val != null && matcher.matches(f, val)) {
                        return f;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }

    private static Field findSettingsSubtitleFallbackField(
            Object settingsActivity, Field skipField, Object user, boolean matchModifiedOnly) {
        Field cached = SETTINGS_SUBTITLE_FALLBACK_FIELDS.get(settingsActivity.getClass());
        if (cached != null && !cached.equals(skipField)) {
            TextView tv = readSettingsSubtitleView(settingsActivity, cached);
            if (tv != null) {
                if (SpoilerRenderer.isModifiedByHidePhone(tv)) {
                    return cached;
                }
                if (!matchModifiedOnly) {
                    CharSequence cs = tv.getText();
                    SettingsSubtitleParts parts = parseSettingsSubtitle(cs != null ? cs.toString() : "");
                    if (AccountPhoneMatcher.isPhoneForUser(parts.phonePart, user)) {
                        return cached;
                    }
                }
            }
        }
        Field found = findMatchingInstanceField(settingsActivity, TextView.class, skipField, (f, val) -> {
            TextView tv = (TextView) val;
            if (SpoilerRenderer.isModifiedByHidePhone(tv)) {
                return true;
            }
            if (matchModifiedOnly) {
                return false;
            }
            CharSequence cs = tv.getText();
            if (cs == null || cs.length() == 0) {
                return false;
            }
            SettingsSubtitleParts parts = parseSettingsSubtitle(cs.toString());
            return AccountPhoneMatcher.isPhoneForUser(parts.phonePart, user);
        });
        if (found != null) {
            SETTINGS_SUBTITLE_FALLBACK_FIELDS.put(settingsActivity.getClass(), found);
        }
        return found;
    }

    private static TextView readSettingsSubtitleView(Object settingsActivity, Field subtitleField) {
        if (settingsActivity == null || subtitleField == null) {
            return null;
        }
        try {
            Object viewObj = subtitleField.get(settingsActivity);
            return viewObj instanceof TextView ? (TextView) viewObj : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Field resolveSettingsNativeHidePhoneField(Class<?> cls) {
        if (!settingsNativeHidePhoneSearched) {
            Field found = ReflectHelper.findFieldIfExists(cls, "hidePhoneNumber");
            if (found != null && found.getType() == boolean.class) {
                settingsNativeHidePhoneField = found;
            }
            settingsNativeHidePhoneSearched = true;
        }
        return settingsNativeHidePhoneField;
    }

    interface PhonePredicate {
        boolean isOwnPhone(CharSequence text);
    }

    interface PhoneSpanFinder {
        int[] findOwnPhoneSpan(CharSequence text);
    }

    private static void hookUserInfoActivity() {
        try {
            Class<?> userInfoCls = ClassLoad.getClass(ClassNames.USER_INFO_ACTIVITY, Utils.classLoader, false);
            if (userInfoCls == null) return;
            String mappedFill = Obfuscate.getMethodName("UserInfoActivity", "fillItems");
            Method fillMethod = findUserInfoFillItemsMethod(userInfoCls, mappedFill);
            if (fillMethod == null) return;

            HMethod.hookMethod(fillMethod, new BaseMethodHook() {
                @Override
                @SuppressWarnings("unchecked")
                protected void afterMethod(MethodHookParam param) {
                    if (param.hasThrowable() || param.args == null || param.args.length < 2) return;
                    Object adapter = param.args[1];
                    if (adapter != null) {
                        USER_INFO_ADAPTERS.put(adapter, Boolean.TRUE);
                    }
                    int mode = getMode();
                    if (mode == MODE_OFF || !(param.args[0] instanceof List)) return;
                    List<Object> items = (List<Object>) param.args[0];
                    if (items.isEmpty()) return;
                    Class<?> uItemCls = resolveUItemClass(items);
                    if (uItemCls == null) return;
                    Field textField = findFieldWithFallback(uItemCls, "UItem", "text", "text");
                    if (textField == null) return;
                    applyUserInfoItems(items, mode, getCustomPhone(), textField,
                            AccountPhoneMatcher::isCurrentUserPhone);
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    static Method findUserInfoFillItemsMethod(Class<?> userInfoCls, String mappedName) {
        if (userInfoCls == null) return null;
        if (mappedName != null && !mappedName.isEmpty()) {
            for (Method m : userInfoCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
                if (!mappedName.equals(m.getName())) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length == 2 && pt[0] == ArrayList.class && !pt[1].isPrimitive()) {
                    return m;
                }
            }
        }
        Method unique = null;
        int matchCount = 0;
        for (Method m : userInfoCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 2 && pt[0] == ArrayList.class && !pt[1].isPrimitive()) {
                if ("fillItems".equals(m.getName())) {
                    return m;
                }
                unique = m;
                matchCount++;
            }
        }
        return matchCount == 1 ? unique : null;
    }

    static boolean applyUserInfoItems(
            List<Object> items,
            int mode,
            String customPhone,
            Field textField,
            PhonePredicate phonePredicate) {
        if (items == null || items.isEmpty() || mode == MODE_OFF || mode == MODE_SPOILER
                || textField == null || phonePredicate == null) {
            return false;
        }
        boolean modified = false;
        for (int i = items.size() - 1; i >= 0; i--) {
            Object item = items.get(i);
            if (item == null || !textField.getDeclaringClass().isInstance(item)) continue;
            CharSequence text = readCharSequenceField(item, textField);
            if (text == null || !phonePredicate.isOwnPhone(text)) continue;
            if (mode == MODE_HIDE) {
                items.remove(i);
                modified = true;
            } else if (mode == MODE_CUSTOM) {
                try {
                    textField.set(item, resolveCustomDisplayPhone(customPhone));
                    modified = true;
                } catch (Throwable ignored) {}
            }
        }
        return modified;
    }

    private static void hookSettingCellBindView() {
        try {
            Class<?> factoryCls = ReflectHelper.findClassIfExists(
                    Obfuscate.getClassName("org.telegram.ui.SettingsActivity$SettingCell$Factory"),
                    Utils.classLoader);
            if (factoryCls == null) return;
            String mappedBind = Obfuscate.getMethodName("SettingsActivity$SettingCell$Factory", "bindView");
            List<Method> bindMethods = findSettingCellBindViewMethods(factoryCls, mappedBind);
            if (bindMethods.isEmpty()) return;

            BaseMethodHook hook = new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.hasThrowable() || param.args == null || param.args.length < 2) return;
                    if (!(param.args[0] instanceof View) || param.args[1] == null) return;
                    applySettingCellBind(param.args[0], param.args[1]);
                }
            };
            for (Method m : bindMethods) {
                HMethod.hookMethod(m, hook);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    static List<Method> findSettingCellBindViewMethods(Class<?> factoryCls, String mappedName) {
        List<Method> out = new ArrayList<>();
        if (factoryCls == null) return out;
        for (Method m : factoryCls.getDeclaredMethods()) {
            if (m.isBridge() || m.isSynthetic() || Modifier.isStatic(m.getModifiers())
                    || m.getReturnType() != void.class) {
                continue;
            }
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length < 3 || pt[0] != View.class || pt[2] != boolean.class) continue;
            if ((mappedName != null && !mappedName.isEmpty() && mappedName.equals(m.getName()))
                    || "bindView".equals(m.getName())) {
                out.add(m);
            }
        }
        if (!out.isEmpty()) return out;
        for (Method m : factoryCls.getDeclaredMethods()) {
            if (m.isBridge() || m.isSynthetic() || Modifier.isStatic(m.getModifiers())
                    || m.getReturnType() != void.class) {
                continue;
            }
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length >= 3 && pt[0] == View.class && pt[2] == boolean.class) {
                out.add(m);
            }
        }
        return out;
    }

    private static void applySettingCellBind(Object cell, Object uItem) {
        try {
            Field uTextField = findFieldWithFallback(uItem.getClass(), "UItem", "text", "text");
            CharSequence uItemText = uTextField != null ? readCharSequenceField(uItem, uTextField) : null;
            Field titleField = resolveSettingCellTitleViewField(cell, uItemText);
            TextView titleView = readSettingsSubtitleView(cell, titleField);
            if (titleView == null) return;

            CharSequence rawCs = titleView.getText();
            CharSequence checkCs = !TextUtils.isEmpty(uItemText) ? uItemText : rawCs;
            int mode = getMode();
            if (mode == MODE_OFF || !AccountPhoneMatcher.isCurrentUserPhone(checkCs)) {
                if (SpoilerRenderer.isModifiedByHidePhone(titleView)) {
                    SpoilerRenderer.clearAllAndRestoreIfSwapped(
                            cell, titleField, titleView, rawCs != null ? rawCs.toString() : "");
                }
                return;
            }

            if (mode == MODE_HIDE) {
                TextView target = SpoilerRenderer.clearAllAndRestoreIfSwapped(cell, titleField, titleView, null);
                SpoilerRenderer.markModifiedByHidePhone(target);
                target.setText("");
                return;
            }

            if (mode == MODE_CUSTOM) {
                TextView target = SpoilerRenderer.clearAllAndRestoreIfSwapped(cell, titleField, titleView, null);
                SpoilerRenderer.markModifiedByHidePhone(target);
                target.setText(resolveCustomDisplayPhone(getCustomPhone()));
                return;
            }

            // MODE_SPOILER
            SpoilerRenderer.applyCellSpoilerOrBlur(cell, titleField, titleView, checkCs.toString());
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Field resolveSettingCellTitleViewField(Object cell, CharSequence expectedText) {
        if (cell == null) return null;
        Class<?> cls = cell.getClass();
        Optional<Field> cached = SETTING_CELL_TITLE_FIELDS.get(cls);
        if (cached != null) {
            return cached.orElse(null);
        }
        Field mapped = findFieldWithFallback(cls, "SettingsActivity$SettingCell", "titleView", "titleView");
        if (mapped != null && TextView.class.isAssignableFrom(mapped.getType())) {
            SETTING_CELL_TITLE_FIELDS.putIfAbsent(cls, Optional.of(mapped));
            return mapped;
        }
        if (expectedText != null && expectedText.length() > 0) {
            String expected = expectedText.toString();
            Field matched = findMatchingInstanceField(cell, TextView.class, null, (f, val) -> {
                CharSequence tvText = ((TextView) val).getText();
                return tvText != null && expected.equals(tvText.toString());
            });
            if (matched != null) {
                SETTING_CELL_TITLE_FIELDS.putIfAbsent(cls, Optional.of(matched));
                return matched;
            }
            return null;
        }
        Field firstTv = findMatchingInstanceField(cell, TextView.class, null, (f, val) -> true);
        if (firstTv != null) {
            SETTING_CELL_TITLE_FIELDS.putIfAbsent(cls, Optional.of(firstTv));
        }
        return firstTv;
    }

    private static void hookSettingsValidatePhoneBanner() {
        try {
            Class<?> settingsCls = ClassLoad.getClass(ClassNames.SETTINGS_ACTIVITY, Utils.classLoader, false);
            Class<?> fillLambdaCls = ReflectHelper.findClassIfExists(
                    Obfuscate.getClassName("org.telegram.ui.SettingsActivity$FillItemsLambda"),
                    Utils.classLoader);
            Class<?> targetCls = fillLambdaCls != null ? fillLambdaCls : settingsCls;
            if (targetCls == null) return;
            String fillName = fillLambdaCls != null
                    ? Obfuscate.getMethodName("SettingsActivity$FillItemsLambda", "fillItems")
                    : Obfuscate.getMethodName("SettingsActivity", "fillItems");
            if (TextUtils.isEmpty(fillName)) return;

            for (Method m : targetCls.getDeclaredMethods()) {
                if (!fillName.equals(m.getName())) continue;
                boolean takesArrayList = false;
                for (Class<?> pt : m.getParameterTypes()) {
                    if (pt == ArrayList.class) {
                        takesArrayList = true;
                        break;
                    }
                }
                if (!takesArrayList) continue;
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    @SuppressWarnings("unchecked")
                    protected void afterMethod(MethodHookParam param) {
                        if (param.hasThrowable() || param.args == null) return;
                        List<Object> items = null;
                        Object adapter = null;
                        for (Object arg : param.args) {
                            if (arg instanceof ArrayList && items == null) {
                                items = (List<Object>) arg;
                            } else if (arg != null && (settingsCls == null || !settingsCls.isInstance(arg))
                                    && adapter == null) {
                                adapter = arg;
                            }
                        }
                        if (adapter != null) {
                            SETTINGS_ADAPTERS.put(adapter, Boolean.TRUE);
                        }
                        int mode = getMode();
                        if (mode == MODE_OFF || items == null || items.isEmpty()) return;
                        Class<?> uItemCls = resolveUItemClass(items);
                        if (uItemCls == null) return;
                        Field idField = findFieldWithFallback(uItemCls, "UItem", "id", "id");
                        Field textField = findFieldWithFallback(uItemCls, "UItem", "text", "text");
                        Field subtextField = findFieldWithFallback(uItemCls, "UItem", "subtext", "subtext");
                        if (textField == null) return;
                        applySettingsBannerItems(items, mode, getCustomPhone(), idField, textField, subtextField,
                                AccountPhoneMatcher::findCurrentUserPhoneSpan);
                    }
                });
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    static boolean applySettingsBannerItems(
            List<Object> items,
            int mode,
            String customPhone,
            Field idField,
            Field textField,
            Field subtextField,
            PhoneSpanFinder spanFinder) {
        if (items == null || items.isEmpty() || mode == MODE_OFF
                || textField == null || spanFinder == null) {
            return false;
        }
        boolean modified = false;
        for (int i = items.size() - 1; i >= 0; i--) {
            Object item = items.get(i);
            if (item == null || !textField.getDeclaringClass().isInstance(item)) continue;
            CharSequence text = readCharSequenceField(item, textField);
            if (text == null || text.length() == 0) continue;
            int[] span = spanFinder.findOwnPhoneSpan(text);
            if (span == null) continue;
            if (mode == MODE_HIDE) {
                items.remove(i);
                if (i < items.size() && isEmptyShadowUItem(items.get(i), idField, textField, subtextField)) {
                    items.remove(i);
                }
                modified = true;
            } else if (mode == MODE_CUSTOM) {
                String updated = replacePhoneSpan(text, span, resolveCustomDisplayPhone(customPhone));
                try {
                    textField.set(item, updated);
                    modified = true;
                } catch (Throwable ignored) {}
            } else if (mode == MODE_SPOILER) {
                String masked = AccountPhoneMatcher.maskPhonePreservingFormat(
                        text.subSequence(span[0], span[1]));
                String updated = replacePhoneSpan(text, span, masked);
                try {
                    textField.set(item, updated);
                    modified = true;
                } catch (Throwable ignored) {}
            }
        }
        return modified;
    }

    static String replacePhoneSpan(CharSequence text, int[] span, String replacement) {
        if (text == null || span == null || span.length < 2) {
            return text != null ? text.toString() : "";
        }
        int start = Math.max(0, Math.min(span[0], text.length()));
        int end = Math.max(start, Math.min(span[1], text.length()));
        String safeRep = replacement != null ? replacement : "";
        return text.subSequence(0, start).toString() + safeRep + text.subSequence(end, text.length()).toString();
    }

    private static boolean isEmptyShadowUItem(
            Object item, Field idField, Field textField, Field subtextField) {
        if (item == null) return false;
        if (textField != null && readCharSequenceField(item, textField) != null) return false;
        if (subtextField != null && readCharSequenceField(item, subtextField) != null) return false;
        if (idField != null) {
            try {
                if (idField.getInt(item) != 0) return false;
            } catch (Throwable ignored) {}
        }
        for (Class<?> c = item.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (!View.class.isAssignableFrom(f.getType())) continue;
                try {
                    f.setAccessible(true);
                    if (f.get(item) != null) return false;
                } catch (Throwable ignored) {}
            }
        }
        return true;
    }

    private static Class<?> resolveUItemClass(List<Object> items) {
        Class<?> mapped = ClassLoad.getClass(ClassNames.UITEM, Utils.classLoader, false);
        if (mapped != null) return mapped;
        for (Object item : items) {
            if (item != null) return item.getClass();
        }
        return null;
    }

    private static CharSequence readCharSequenceField(Object obj, Field field) {
        if (obj == null || field == null) return null;
        try {
            Object val = field.get(obj);
            return val instanceof CharSequence ? (CharSequence) val : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void hookProfilePhoneRow() {
        try {
            Class<?> profileCls = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY, Utils.classLoader, false);
            if (profileCls == null) return;

            String updRowsName = Obfuscate.getMethodName("ProfileActivity", "updateRowsIds");
            String rowFieldsStr = Obfuscate.getFieldName("ProfileActivity", "rowFields");

            Method updRowsMethod = ReflectHelper.findMethodExactIfExists(profileCls, updRowsName);
            Field phoneField = findFieldWithFallback(profileCls, "ProfileActivity", "phoneRow", "phoneRow");
            Field rowCountFld = findFieldWithFallback(profileCls, "ProfileActivity", "rowCount", "rowCount");
            Field listAdapterFld = findFieldWithFallback(profileCls, "ProfileActivity", "listAdapter", "listAdapter");

            List<Field> resolvedRows = new ArrayList<>();
            if (!TextUtils.isEmpty(rowFieldsStr) && !"rowFields".equals(rowFieldsStr)) {
                for (String name : rowFieldsStr.split(",")) {
                    String trimmed = name.trim();
                    if (trimmed.isEmpty()) continue;
                    Field rf = ReflectHelper.findFieldIfExists(profileCls, trimmed);
                    if (rf != null && rf.getType() == int.class) {
                        resolvedRows.add(rf);
                    }
                }
            }
            if (resolvedRows.isEmpty()) {
                Collections.addAll(resolvedRows, ShowProfileIdDc.resolveUnobfuscatedProfileRowFields(profileCls));
            }

            if (updRowsMethod == null || phoneField == null || rowCountFld == null || resolvedRows.isEmpty()) {
                return;
            }
            if (phoneField.getType() != int.class || rowCountFld.getType() != int.class) {
                return;
            }

            profileUpdateRowsMethod = updRowsMethod;
            profilePhoneRowField = phoneField;
            profileRowCountField = rowCountFld;
            profileListAdapterField = listAdapterFld;
            profileRowFields = resolvedRows.toArray(new Field[0]);

            HMethod.hookMethod(updRowsMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    onAfterProfileUpdateRowsIds(param.thisObject);
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void onAfterProfileUpdateRowsIds(Object profileObj) {
        if (profileObj == null) return;
        PROFILE_ACTIVITIES.put(profileObj, Boolean.TRUE);
        if (getMode() != MODE_HIDE) return;
        if (!AccountPhoneMatcher.isOwnProfile(profileObj)) return;

        try {
            int removedPos = profilePhoneRowField.getInt(profileObj);
            int rc = profileRowCountField.getInt(profileObj);
            if (removedPos < 0 || removedPos >= rc) return;

            profilePhoneRowField.setInt(profileObj, -1);
            for (Field f : profileRowFields) {
                if (f.equals(profilePhoneRowField)) continue;
                int val = f.getInt(profileObj);
                if (val > removedPos) {
                    f.setInt(profileObj, val - 1);
                }
            }
            profileRowCountField.setInt(profileObj, rc - 1);
            ShowProfileIdDc.onRowRemoved(profileObj, removedPos);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookProfilePhoneCell() {
        try {
            Class<?> tdcCls = ClassLoad.getClass(ClassNames.TEXT_DETAIL_CELL, Utils.classLoader, false);
            String setTextName = Obfuscate.getMethodName("TextDetailCell", "setTextAndValue");
            if (tdcCls == null || TextUtils.isEmpty(setTextName)) {
                return;
            }
            BaseMethodHook hook = new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    int mode = getMode();
                    if (mode == MODE_OFF) return;
                    if (param.args == null || param.args.length < 3 || !(param.args[0] instanceof CharSequence)) {
                        return;
                    }
                    CharSequence text = (CharSequence) param.args[0];
                    if (!AccountPhoneMatcher.isCurrentUserPhone(text)) {
                        return;
                    }
                    if (mode == MODE_HIDE) {
                        param.args[0] = "";
                        return;
                    }
                    if (mode == MODE_CUSTOM) {
                        param.args[0] = resolveCustomDisplayPhone(getCustomPhone());
                        return;
                    }
                    if (SpoilerRenderer.hasSpoilerSpan(text)) {
                        return;
                    }
                    TextView tv = findTextDetailTextView(param.thisObject);
                    Object spoilerSpan = SpoilerRenderer.isSpoilersTextView(tv)
                            ? SpoilerRenderer.createTelegramSpoilerSpan()
                            : null;
                    if (spoilerSpan != null) {
                        SpannableString sp = new SpannableString(text);
                        sp.setSpan(spoilerSpan, 0, sp.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        param.args[0] = sp;
                    } else {
                        param.setObjectExtra(EXTRA_FALLBACK_BLUR, Boolean.TRUE);
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    try {
                        if (param.thisObject == null) return;
                        boolean needFallbackBlur = Boolean.TRUE.equals(param.getObjectExtra(EXTRA_FALLBACK_BLUR));
                        if (!needFallbackBlur && !SpoilerRenderer.hasAnyFallbackBlurApplied()) {
                            return;
                        }
                        TextView tv = findTextDetailTextView(param.thisObject);
                        if (tv == null) return;
                        if (needFallbackBlur) {
                            CharSequence current = tv.getText();
                            if (!TextUtils.isEmpty(current)) {
                                SpoilerRenderer.applyFallbackBlur(tv, current.toString(), "");
                            }
                        } else if (SpoilerRenderer.hasActiveFallbackBlur(tv)) {
                            SpoilerRenderer.clearFallbackBlur(tv);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            };
            int hooked = 0;
            for (Method m : tdcCls.getDeclaredMethods()) {
                if (!isProfileSetTextMethod(m)) continue;
                try {
                    XposedCompat.hookMethod(m, hook);
                    hooked++;
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
            if (hooked == 0) {
                try {
                    XposedCompat.hookAllMethods(tdcCls, setTextName, hook);
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static boolean isProfileSetTextMethod(Method m) {
        if (m.isBridge() || m.isSynthetic()
                || Modifier.isStatic(m.getModifiers())
                || m.getReturnType() != void.class) {
            return false;
        }
        Class<?>[] params = m.getParameterTypes();
        if (params.length == 3) {
            if (params[0] != CharSequence.class) return false;
            return (params[1] == CharSequence.class && params[2] == boolean.class)
                    || (params[1] == String.class && params[2] == String.class);
        }
        if (params.length == 4) {
            return params[0] == CharSequence.class
                    && params[1] == CharSequence.class
                    && params[2] == CharSequence.class
                    && params[3] == boolean.class;
        }
        return false;
    }

    private static void applySettingsHeader(Object settingsActivity, Object user) {
        Field subtitleField = resolveSettingsSubtitleField(settingsActivity.getClass());
        TextView subtitleView = readSettingsSubtitleView(settingsActivity, subtitleField);

        int mode = getMode();
        if (mode == MODE_OFF) {
            if (subtitleView == null || !SpoilerRenderer.isModifiedByHidePhone(subtitleView)) {
                Field fallbackField = findSettingsSubtitleFallbackField(settingsActivity, subtitleField, user, true);
                if (fallbackField == null) {
                    return;
                }
                subtitleField = fallbackField;
                subtitleView = readSettingsSubtitleView(settingsActivity, subtitleField);
                if (subtitleView == null || !SpoilerRenderer.isModifiedByHidePhone(subtitleView)) {
                    return;
                }
            }
            CharSequence rawCs = subtitleView.getText();
            String raw = rawCs != null ? rawCs.toString() : "";
            TextView restored = SpoilerRenderer.clearAllAndRestoreIfSwapped(
                    settingsActivity, subtitleField, subtitleView, raw);
            restored.setVisibility(TextUtils.isEmpty(raw) ? View.GONE : View.VISIBLE);
            return;
        }

        String raw = "";
        SettingsSubtitleParts parts = null;
        boolean hasPhonePart = false;
        if (subtitleView != null) {
            CharSequence rawCs = subtitleView.getText();
            raw = rawCs != null ? rawCs.toString() : "";
            parts = parseSettingsSubtitle(raw);
            hasPhonePart = AccountPhoneMatcher.isPhoneForUser(parts.phonePart, user);
        }

        if (!hasPhonePart && (subtitleView == null || !SpoilerRenderer.isModifiedByHidePhone(subtitleView))) {
            Field fallbackField = findSettingsSubtitleFallbackField(settingsActivity, subtitleField, user, false);
            if (fallbackField != null) {
                TextView fallbackView = readSettingsSubtitleView(settingsActivity, fallbackField);
                if (fallbackView != null) {
                    subtitleField = fallbackField;
                    subtitleView = fallbackView;
                    CharSequence fbCs = subtitleView.getText();
                    raw = fbCs != null ? fbCs.toString() : "";
                    parts = parseSettingsSubtitle(raw);
                    hasPhonePart = AccountPhoneMatcher.isPhoneForUser(parts.phonePart, user);
                }
            }
        }

        if (subtitleView == null) return;
        if (!hasPhonePart) {
            if (!SpoilerRenderer.isModifiedByHidePhone(subtitleView)) {
                return;
            }
            TextView restored = SpoilerRenderer.clearAllAndRestoreIfSwapped(
                    settingsActivity, subtitleField, subtitleView, raw);
            restored.setVisibility(TextUtils.isEmpty(raw) ? View.GONE : View.VISIBLE);
            return;
        }

        if (mode == MODE_HIDE) {
            TextView target = SpoilerRenderer.clearAllAndRestoreIfSwapped(
                    settingsActivity, subtitleField, subtitleView, null);
            SpoilerRenderer.markModifiedByHidePhone(target);
            if (!parts.suffixOnly.isEmpty()) {
                target.setText(parts.suffixOnly);
                target.setVisibility(View.VISIBLE);
            } else {
                target.setText("");
                target.setVisibility(View.GONE);
            }
            return;
        }

        if (mode == MODE_CUSTOM) {
            TextView target = SpoilerRenderer.clearAllAndRestoreIfSwapped(
                    settingsActivity, subtitleField, subtitleView, null);
            SpoilerRenderer.markModifiedByHidePhone(target);
            String replacement = resolveCustomDisplayPhone(getCustomPhone());
            target.setText(replacement + parts.restPart);
            target.setVisibility(View.VISIBLE);
            return;
        }

        // MODE_SPOILER
        SpoilerRenderer.applySpoilerOrBlurToView(
                settingsActivity, subtitleField, subtitleView, parts.phonePart, parts.restPart);
    }

    private static TextView findTextDetailTextView(Object container) {
        if (container == null) return null;
        Field field = resolveTextDetailTextViewField(container.getClass());
        if (field == null) return null;
        try {
            Object v = field.get(container);
            return v instanceof TextView ? (TextView) v : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Field resolveTextDetailTextViewField(Class<?> cls) {
        if (cls == null) return null;
        Optional<Field> cached = TEXT_DETAIL_TEXT_VIEW_FIELDS.get(cls);
        if (cached != null) {
            return cached.orElse(null);
        }
        Field resolved = findTextDetailTextViewFieldUncached(cls);
        TEXT_DETAIL_TEXT_VIEW_FIELDS.putIfAbsent(cls, Optional.ofNullable(resolved));
        return resolved;
    }

    private static Field findTextDetailTextViewFieldUncached(Class<?> cls) {
        Field mapped = findFieldWithFallback(cls, "TextDetailCell", "textView", "textView");
        if (mapped != null && TextView.class.isAssignableFrom(mapped.getType())) {
            return mapped;
        }
        Class<?> spoilersCls = SpoilerRenderer.getSpoilersTextViewClass();
        if (spoilersCls != null) {
            for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
                for (Field cand : cur.getDeclaredFields()) {
                    if (Modifier.isStatic(cand.getModifiers())) continue;
                    if (spoilersCls.isAssignableFrom(cand.getType())) {
                        cand.setAccessible(true);
                        return cand;
                    }
                }
            }
        }
        Field valueTextViewField = findFieldWithFallback(cls, "TextDetailCell", "valueTextView", "valueTextView");
        Field fallback = null;
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Field cand : cur.getDeclaredFields()) {
                if (Modifier.isStatic(cand.getModifiers())) continue;
                if (!TextView.class.isAssignableFrom(cand.getType())) continue;
                cand.setAccessible(true);
                if (valueTextViewField != null && cand.equals(valueTextViewField)) {
                    continue;
                }
                if ("valueTextView".equals(cand.getName())) {
                    continue;
                }
                if (fallback == null) {
                    fallback = cand;
                }
            }
        }
        return fallback;
    }

    static Field findFieldWithFallback(Class<?> cls, String mapClass, String mapKey, String fallbackName) {
        if (cls == null) return null;
        String mapped = Obfuscate.getFieldName(mapClass, mapKey);
        Field f = ReflectHelper.findFieldIfExists(cls, mapped);
        if (f == null && fallbackName != null && !fallbackName.equals(mapped)) {
            f = ReflectHelper.findFieldIfExists(cls, fallbackName);
        }
        return f;
    }
}
