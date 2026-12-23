package com.magiii.televipnext.settings;

import android.util.SparseIntArray;
import android.view.View;
import android.view.ViewGroup;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Injects the TeleVip Next entry banner into Classic {@code ProfileActivity}-based Settings
 * screens (used by Forkgram Classic and older Telegram forks that keep {@code ProfileActivity}
 * for Settings instead of opening {@code SettingsActivity}).
 * <p>
 * Activates strictly when the adapter contains {@code VIEW_TYPE_VERSION} ({@value #VIEW_TYPE_VERSION}),
 * which is exclusive to Classic Settings mode and mutually exclusive with normal user/chat profiles.
 */
final class ClassicProfileSettingsHook {

    static final int VIEW_TYPE_HEADER = 1;
    static final int VIEW_TYPE_TEXT_DETAIL = 2;
    static final int VIEW_TYPE_SHADOW = 7;
    static final int VIEW_TYPE_VERSION = 14;

    static final int DIFF_ID_TELEVIP_SETTINGS = 0x54560010;
    static final int DIFF_ID_TELEVIP_SETTINGS_SHADOW = 0x54560011;

    private static final int TAG_CLASSIC_BANNER_BOUND = 0x5456_5320;

    private static volatile boolean initialized = false;
    private static final Map<Object, ClassicRows> CLASSIC_ROWS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Integer> CLASSIC_VERSION_ROWS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<Boolean> IN_SCAN = new ThreadLocal<>();

    private static Class<?> profileClass;
    private static Class<?> textDetailCellClass;
    private static Field rowCountField;
    private static Field listAdapterField;
    private static Method updateRowsIdsMethod;
    private static Field[] rowFields;
    private static Field[] adapterOuterFields;
    private static Field[] diffOuterFields;
    private static volatile Field cachedHolderItemViewField;
    private static Method getItemViewTypeMethod;

    static final class ClassicRows {
        final int bannerRow;
        final int shadowRow;

        ClassicRows(int bannerRow, int shadowRow) {
            this.bannerRow = bannerRow;
            this.shadowRow = shadowRow;
        }
    }

    interface DiffPositionSink {
        void put(int position, int id);
    }

    private ClassicProfileSettingsHook() {}

    static void init(final SettingsController settingsController) {
        if (initialized || settingsController == null) return;
        try {
            profileClass = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY, Utils.classLoader, false);
            Class<?> listAdapterClass = ClassLoad.getClass(ClassNames.PROFILE_LIST_ADAPTER, Utils.classLoader, false);
            textDetailCellClass = ClassLoad.getClass(ClassNames.TEXT_DETAIL_CELL, Utils.classLoader, false);
            if (profileClass == null || listAdapterClass == null || textDetailCellClass == null) {
                return;
            }

            String updRowsName = Obfuscate.getMethodName("ProfileActivity", "updateRowsIds");
            String rowCountName = Obfuscate.getFieldName("ProfileActivity", "rowCount");
            String listAdapterFieldName = Obfuscate.getFieldName("ProfileActivity", "listAdapter");
            String rowFieldsStr = Obfuscate.getFieldName("ProfileActivity", "rowFields");
            String outerThisStr = Obfuscate.getFieldName("ProfileActivity$ListAdapter", "this$0");

            String getTypeName = Obfuscate.getMethodName("ProfileActivity$ListAdapter", "getItemViewType");
            String onBindName = Obfuscate.getMethodName("ProfileActivity$ListAdapter", "onBindViewHolder");
            String isEnabledName = Obfuscate.getMethodName("ProfileActivity$ListAdapter", "isEnabled");

            rowCountField = ReflectHelper.findFieldIfExists(profileClass, rowCountName);
            listAdapterField = ReflectHelper.findFieldIfExists(profileClass, listAdapterFieldName);
            Method updRowsMethod = ReflectHelper.findMethodExactIfExists(profileClass, updRowsName);
            getItemViewTypeMethod = ReflectHelper.findMethodExactIfExists(listAdapterClass, getTypeName, int.class);
            Method onBindMethod = findOnBindMethod(listAdapterClass, onBindName);
            Method isEnabledMethod = findSingleRefParamBoolMethod(listAdapterClass, isEnabledName);

            rowFields = resolveRowFields(profileClass, rowFieldsStr);
            adapterOuterFields = resolveOuterFields(listAdapterClass, outerThisStr, profileClass);

            if (updRowsMethod == null || rowCountField == null || listAdapterField == null
                    || rowFields.length == 0 || adapterOuterFields.length == 0
                    || getItemViewTypeMethod == null || onBindMethod == null) {
                return;
            }

            rowCountField.setAccessible(true);
            listAdapterField.setAccessible(true);
            getItemViewTypeMethod.setAccessible(true);
            updRowsMethod.setAccessible(true);
            updateRowsIdsMethod = updRowsMethod;
            initialized = true;

            HMethod.hookMethod(updRowsMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    onAfterUpdateRowsIds(param.thisObject);
                }
            });

            HMethod.hookMethod(getItemViewTypeMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(IN_SCAN.get())) return;
                    if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Integer)) return;
                    Object profileObj = resolveProfileObj(param.thisObject, adapterOuterFields);
                    ClassicRows rows = profileObj != null ? CLASSIC_ROWS.get(profileObj) : null;
                    if (rows == null) return;
                    int pos = (Integer) param.args[0];
                    if (pos == rows.bannerRow) {
                        param.setResult(VIEW_TYPE_TEXT_DETAIL);
                    } else if (pos == rows.shadowRow) {
                        param.setResult(VIEW_TYPE_SHADOW);
                    }
                }
            });

            if (isEnabledMethod != null) {
                HMethod.hookMethod(isEnabledMethod, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (param.args == null || param.args.length < 1) return;
                        View itemView = extractHolderItemView(param.args[0]);
                        if (itemView != null && Boolean.TRUE.equals(itemView.getTag(TAG_CLASSIC_BANNER_BOUND))) {
                            param.setResult(Boolean.TRUE);
                        }
                    }
                });
            }

            HMethod.hookMethod(onBindMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length < 2 || !(param.args[1] instanceof Integer)) return;
                    Object profileObj = resolveProfileObj(param.thisObject, adapterOuterFields);
                    View itemView = extractHolderItemView(param.args[0]);
                    if (itemView == null) return;

                    ClassicRows rows = profileObj != null ? CLASSIC_ROWS.get(profileObj) : null;
                    Integer versionRow = profileObj != null ? CLASSIC_VERSION_ROWS.get(profileObj) : null;
                    int pos = (Integer) param.args[1];
                    if (versionRow != null && pos == versionRow) {
                        ModuleEntryStealth.attachVersionFooterReopenTrigger(itemView, settingsController);
                    }
                    if (rows != null && pos == rows.bannerRow) {
                        if (!textDetailCellClass.isInstance(itemView)) return;
                        SettingsHook.syncTeleVipNextEntryBanner(itemView, true, true);
                        itemView.setTag(TAG_CLASSIC_BANNER_BOUND, Boolean.TRUE);
                        itemView.setClickable(true);
                        itemView.setOnClickListener(v -> {
                            Logger.l("ClassicProfileSettingsHook: opening TeleVip Next Settings");
                            settingsController.openView();
                        });
                        param.setResult(null);
                        return;
                    }
                    if (Boolean.TRUE.equals(itemView.getTag(TAG_CLASSIC_BANNER_BOUND))) {
                        cleanupRecycledBannerCell(itemView);
                    }
                }
            });

            hookProfileDiffCallback();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /**
     * Pure placement rule for Classic Settings ({@code ProfileActivity}): returns the insertion
     * index immediately below the Account section divider (above the Settings header), or {@code -1}
     * if {@code VIEW_TYPE_VERSION} is absent (meaning this {@code ProfileActivity} is a regular
     * profile, not Classic Settings).
     */
    static int computeClassicSettingsInsertPos(int[] viewTypes) {
        if (viewTypes == null || viewTypes.length == 0) return -1;
        boolean hasVersionRow = false;
        int firstShadow = -1;
        int firstHeader = -1;
        for (int i = 0; i < viewTypes.length; i++) {
            int vt = viewTypes[i];
            if (vt == VIEW_TYPE_VERSION) {
                hasVersionRow = true;
            } else if (vt == VIEW_TYPE_SHADOW && firstShadow < 0) {
                firstShadow = i;
            } else if (vt == VIEW_TYPE_HEADER && firstHeader < 0) {
                firstHeader = i;
            }
        }
        if (!hasVersionRow) {
            return -1;
        }
        if (firstShadow >= 0 && firstShadow + 1 < viewTypes.length) {
            return firstShadow + 1;
        }
        if (firstHeader >= 0) {
            return firstHeader;
        }
        return viewTypes.length > 1 ? 1 : 0;
    }

    static void registerClassicDiffPositions(DiffPositionSink sink, ClassicRows rows) {
        if (sink == null || rows == null) return;
        if (rows.bannerRow >= 0) sink.put(rows.bannerRow, DIFF_ID_TELEVIP_SETTINGS);
        if (rows.shadowRow >= 0) sink.put(rows.shadowRow, DIFF_ID_TELEVIP_SETTINGS_SHADOW);
    }

    private static void onAfterUpdateRowsIds(Object profileObj) {
        if (profileObj == null) return;
        CLASSIC_ROWS.remove(profileObj);
        CLASSIC_VERSION_ROWS.remove(profileObj);
        try {
            Object adapter = listAdapterField.get(profileObj);
            int rc = rowCountField.getInt(profileObj);
            if (adapter == null || rc <= 0) return;

            int[] viewTypes = new int[rc];
            int versionRow = -1;
            IN_SCAN.set(Boolean.TRUE);
            try {
                for (int i = 0; i < rc; i++) {
                    int vt = (int) getItemViewTypeMethod.invoke(adapter, i);
                    viewTypes[i] = vt;
                    if (vt == VIEW_TYPE_VERSION) {
                        versionRow = i;
                    }
                }
            } finally {
                IN_SCAN.remove();
            }

            int insertPos = computeClassicSettingsInsertPos(viewTypes);
            if (insertPos < 0 || insertPos > rc) return;

            if (ModuleEntryStealth.isHidden()) {
                if (versionRow >= 0) {
                    CLASSIC_VERSION_ROWS.put(profileObj, versionRow);
                }
                return;
            }

            for (Field f : rowFields) {
                int val = f.getInt(profileObj);
                if (val >= insertPos) {
                    f.setInt(profileObj, val + 2);
                }
            }
            rowCountField.setInt(profileObj, rc + 2);
            CLASSIC_ROWS.put(profileObj, new ClassicRows(insertPos, insertPos + 1));
            if (versionRow >= 0) {
                CLASSIC_VERSION_ROWS.put(profileObj, versionRow >= insertPos ? versionRow + 2 : versionRow);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    static void refreshActiveClassicProfiles() {
        if (!initialized || updateRowsIdsMethod == null || listAdapterField == null) return;
        List<Object> profiles;
        synchronized (CLASSIC_VERSION_ROWS) {
            profiles = new ArrayList<>(CLASSIC_VERSION_ROWS.keySet());
        }
        for (Object profileObj : profiles) {
            if (profileObj == null) continue;
            try {
                updateRowsIdsMethod.invoke(profileObj);
                Object adapter = listAdapterField.get(profileObj);
                if (adapter != null) {
                    Method notifyM = ReflectHelper.findMethodInHierarchy(adapter.getClass(), "notifyDataSetChanged");
                    if (notifyM != null) {
                        notifyM.setAccessible(true);
                        notifyM.invoke(adapter);
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    private static void hookProfileDiffCallback() {
        try {
            Class<?> diffCls = ClassLoad.getClass(ClassNames.PROFILE_DIFF_CALLBACK, Utils.classLoader, false);
            if (diffCls == null) return;

            String fillName = Obfuscate.getMethodName("ProfileActivity$DiffCallback", "fillPositions");
            Method fillMethod = fillName != null
                    ? ReflectHelper.findMethodExactIfExists(diffCls, fillName, SparseIntArray.class)
                    : null;
            if (fillMethod == null) return;

            String diffOuterStr = Obfuscate.getFieldName("ProfileActivity$DiffCallback", "this$0");
            Field[] resolvedOuter = resolveOuterFields(diffCls, diffOuterStr, profileClass);
            if (resolvedOuter.length == 0) return;
            diffOuterFields = resolvedOuter;

            HMethod.hookMethod(fillMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof SparseIntArray)) {
                        return;
                    }
                    Object profileObj = resolveProfileObj(param.thisObject, diffOuterFields);
                    ClassicRows rows = profileObj != null ? CLASSIC_ROWS.get(profileObj) : null;
                    if (rows == null) return;
                    SparseIntArray posToId = (SparseIntArray) param.args[0];
                    registerClassicDiffPositions(posToId::put, rows);
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void cleanupRecycledBannerCell(View itemView) {
        itemView.setTag(TAG_CLASSIC_BANNER_BOUND, null);
        itemView.setOnClickListener(null);
        itemView.setClickable(false);
        if (itemView instanceof ViewGroup) {
            SettingsHook.restoreBannerCell((ViewGroup) itemView);
        }
    }

    private static Object resolveProfileObj(Object holder, Field[] outerFields) {
        if (holder == null || outerFields == null) return null;
        for (Field f : outerFields) {
            try {
                Object val = f.get(holder);
                if (val != null && profileClass != null && profileClass.isInstance(val)) {
                    return val;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static View extractHolderItemView(Object holder) {
        if (holder == null) return null;
        Field cached = cachedHolderItemViewField;
        if (cached != null) {
            try {
                Object v = cached.get(holder);
                if (v instanceof View) return (View) v;
            } catch (Throwable ignored) {}
        }
        for (Class<?> c = holder.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && View.class.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        Object v = f.get(holder);
                        if (v instanceof View) {
                            cachedHolderItemViewField = f;
                            return (View) v;
                        }
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }

    private static Field[] resolveRowFields(Class<?> cls, String csv) {
        if (cls == null || csv == null || csv.isEmpty()) return new Field[0];
        List<Field> list = new ArrayList<>();
        for (String part : csv.split(",")) {
            String name = part.trim();
            if (name.isEmpty()) continue;
            Field f = ReflectHelper.findFieldIfExists(cls, name);
            if (f != null && f.getType() == int.class && !Modifier.isStatic(f.getModifiers())) {
                f.setAccessible(true);
                list.add(f);
            }
        }
        return list.toArray(new Field[0]);
    }

    private static Field[] resolveOuterFields(Class<?> cls, String csv, Class<?> targetType) {
        List<Field> list = new ArrayList<>();
        if (cls != null && csv != null && !csv.isEmpty()) {
            for (String part : csv.split(",")) {
                String name = part.trim();
                if (name.isEmpty()) continue;
                Field f = ReflectHelper.findFieldIfExists(cls, name);
                if (f != null && !Modifier.isStatic(f.getModifiers())) {
                    f.setAccessible(true);
                    list.add(f);
                }
            }
        }
        if (list.isEmpty() && cls != null && targetType != null) {
            for (Field f : cls.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == targetType) {
                    f.setAccessible(true);
                    list.add(f);
                    break;
                }
            }
        }
        return list.toArray(new Field[0]);
    }

    private static Method findOnBindMethod(Class<?> cls, String name) {
        if (cls == null || name == null || name.isEmpty()) return null;
        for (Method m : cls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && name.equals(m.getName())) {
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length == 2 && !pt[0].isPrimitive() && pt[1] == int.class) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }

    private static Method findSingleRefParamBoolMethod(Class<?> cls, String name) {
        if (cls == null || name == null || name.isEmpty()) return null;
        for (Method m : cls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && name.equals(m.getName())
                    && m.getReturnType() == boolean.class) {
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length == 1 && !pt[0].isPrimitive()) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }
}
