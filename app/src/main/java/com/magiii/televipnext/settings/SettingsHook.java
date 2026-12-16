package com.magiii.televipnext.settings;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.design.components.GhostDrawable;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.tokens.AccentColor;
import com.magiii.televipnext.design.ui.TeleVipNextSettingsBannerView;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.adapters.DrawerLayoutAdapter;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.messenger.LocaleController;
import com.magiii.televipnext.telegram.virtuals.ui.components.UItem;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.magiii.televipnext.xposed.XposedCompat;
import com.magiii.televipnext.xposed.ReflectHelper;

public class SettingsHook {

    static final int MAX_BUILTIN_VIEW_TYPE = 1000;
    private static final int TELEVIPNEXT_ITEM_ID = 8353847;
    private static final int TELEVIPNEXT_SHADOW_ITEM_ID = 8353848;
    private static final String TAG_BANNER_VIEW = "televipnext_settings_banner";
    private static final int TAG_BANNER_ACTIVE = 0x5456_5301;
    private static final int TAG_SAVED_PADDING = 0x5456_5302;
    private static final int TAG_SAVED_MIN_HEIGHT = 0x5456_5303;
    private static final int TAG_SAVED_HEIGHT = 0x5456_5304;
    private static final int TAG_SAVED_CHILD_VIS = 0x5456_5305;

    private static final Set<Class<?>> HOOKED_CELL_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static volatile Method setMeasuredDimensionMethod;

    private Constructor<?> itemConstructor;

    public void newSettings(Class<?> SettingsActivityClass, Class<?> SettingsActivity$SettingCell$FactoryClass, SettingsController settingsController){
        try {

            GhostDrawable ghostDrawable = new GhostDrawable();

            // Hook Factory#bindView directly and pass transparent icon resource so R8-inlined SettingCell#set
            // can never crash with Resources.NotFoundException (works across Telegram 13.4+ & all clients with SettingCell$Factory).
            String bindName = Obfuscate.getMethodName("SettingsActivity$SettingCell$Factory", "bindView");
            List<Method> factoryBindMethods = findFactoryBindViewMethods(SettingsActivity$SettingCell$FactoryClass, bindName);
            if (!factoryBindMethods.isEmpty() && XposedCompat.getBackend() != null) {
                BaseMethodHook bindHook = new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (param.args != null && param.args.length >= 1
                                && param.args[0] instanceof ViewGroup) {
                            ViewGroup cell = (ViewGroup) param.args[0];
                            if (Boolean.TRUE.equals(cell.getTag(TAG_BANNER_ACTIVE))) {
                                restoreBannerCell(cell);
                            }
                        }
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (param.args != null && param.args.length >= 2
                                && param.args[0] instanceof View && param.args[1] != null) {
                            UItem uItem = new UItem(param.args[1]);
                            boolean isTeleVipNext = uItem.getID() == TELEVIPNEXT_ITEM_ID;
                            if (isTeleVipNext) {
                                ImageView iconView = findSettingCellIconView(param.args[0]);
                                if (iconView != null) {
                                    iconView.setImageDrawable(ghostDrawable);
                                }
                            }
                            syncTeleVipNextEntryBanner(param.args[0], isTeleVipNext);
                        }
                    }
                };
                try {
                    for (Method bindMethod : factoryBindMethods) {
                        XposedCompat.hookMethod(bindMethod, bindHook);
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }

            final Class<?> UItemClass = ClassLoad.getClass(ClassNames.UITEM);
            if (UItemClass == null) return;

            final String ofName = Obfuscate.getMethodName("SettingsActivity$SettingCell$Factory", "of");
            Class<?> fillLambdaClass = ReflectHelper.findClassIfExists(
                    Obfuscate.getClassName("org.telegram.ui.SettingsActivity$FillItemsLambda"), Utils.classLoader);
            Class<?> fillTargetClass = fillLambdaClass != null ? fillLambdaClass : SettingsActivityClass;
            String fillMethodName = fillLambdaClass != null
                    ? Obfuscate.getMethodName("SettingsActivity$FillItemsLambda", "fillItems")
                    : Obfuscate.getMethodName("SettingsActivity", "fillItems");
            XposedCompat.hookAllMethods(fillTargetClass, fillMethodName,
                    new BaseMethodHook() {
                        @Override
                        @SuppressWarnings("unchecked")
                        protected void afterMethod(final MethodHookParam param) {
                            ArrayList<Object> arrayList = null;
                            Object adapter = null;
                            for (Object arg : param.args) {
                                if (arg instanceof ArrayList && arrayList == null) {
                                    arrayList = (ArrayList<Object>) arg;
                                } else if (arg != null && !SettingsActivityClass.isInstance(arg) && adapter == null) {
                                    adapter = arg;
                                }
                            }
                            if (arrayList != null) {
                                AtmospherePack pack = AtmosphereEngine.resolveActivePack();
                                boolean tintBadge = pack.isActive()
                                        && DesignConfig.getCurrentAccentColor() == AccentColor.ATMOSPHERE;
                                int color1 = tintBadge ? pack.accentLight : 0xFFF46F6F;
                                int color2 = tintBadge ? pack.secondaryLight : 0xFFDF5555;

                                Object uItem = null;
                                try {
                                    String safeSub = (ConfigPreferences.isInitialized()
                                            && ConfigPreferences.getBoolean(Keys.PauseTeleVipHooks))
                                            ? Translator.get(Keys.SafeModeBadge) : null;
                                    String entryTitle = formatEntryTitle("TeleVip Next", LocaleController.isRTL());
                                    int iconArg = android.R.color.transparent;
                                    Method m6 = ReflectHelper.findMethodExactIfExists(SettingsActivity$SettingCell$FactoryClass, ofName,
                                            int.class, int.class, int.class, int.class, CharSequence.class, CharSequence.class);
                                    if (m6 != null) {
                                        uItem = m6.invoke(null, TELEVIPNEXT_ITEM_ID, color1, color2, iconArg,
                                                entryTitle, safeSub);
                                    } else {
                                        for (Method fm : SettingsActivity$SettingCell$FactoryClass.getDeclaredMethods()) {
                                            Class<?>[] pt = fm.getParameterTypes();
                                            if (Modifier.isStatic(fm.getModifiers()) && fm.getName().equals(ofName) && pt.length == 7
                                                    && pt[0] == int.class && pt[1] == int.class
                                                    && pt[2] == int.class && pt[3] == int.class
                                                    && pt[4] == CharSequence.class && pt[5] == CharSequence.class) {
                                                fm.setAccessible(true);
                                                Object arg6 = pt[6] == boolean.class ? Boolean.FALSE
                                                        : (pt[6] == int.class ? Integer.valueOf(0) : null);
                                                uItem = fm.invoke(null, TELEVIPNEXT_ITEM_ID, color1, color2, iconArg,
                                                        entryTitle, safeSub, arg6);
                                                break;
                                            }
                                        }
                                    }
                                } catch (Throwable t) {
                                    Logger.e(t);
                                }
                                if (uItem == null) return;

                                for (Object existing : arrayList) {
                                    if (existing != null && UItemClass != null && UItemClass.isInstance(existing)) {
                                        if (new UItem(existing).getID() == TELEVIPNEXT_ITEM_ID) return;
                                    }
                                }

                                int targetIdx = -1;
                                for (int i = 0; i < arrayList.size(); i++) {
                                    Object rawElem = arrayList.get(i);
                                    if (rawElem == null || (UItemClass != null && !UItemClass.isInstance(rawElem))) continue;
                                    UItem item = new UItem(rawElem);
                                    if (item.getText() != null && item.getSubtext() != null) {
                                        targetIdx = i;
                                        break;
                                    }
                                }
                                if (targetIdx < 0) {
                                    for (int i = 0; i < arrayList.size(); i++) {
                                        Object rawElem = arrayList.get(i);
                                        if (rawElem == null || (UItemClass != null && !UItemClass.isInstance(rawElem))) continue;
                                        UItem item = new UItem(rawElem);
                                        if (item.getText() != null) {
                                            targetIdx = i;
                                            break;
                                        }
                                    }
                                }
                                if (targetIdx < 0) return;

                                int insertPos = snapToCardStart(arrayList, UItemClass, adapter, targetIdx);
                                arrayList.add(insertPos, uItem);
                                Object shadowItem = createShadowItem(arrayList, UItemClass, insertPos);
                                int insertedCount = 1;
                                if (shadowItem != null) {
                                    arrayList.add(insertPos + 1, shadowItem);
                                    insertedCount = 2;
                                }
                                adjustAdapterSections(adapter, insertPos, insertedCount);
                            }
                        }
                    });

            Class<?> clickLambdaClass = ReflectHelper.findClassIfExists(
                    Obfuscate.getClassName("org.telegram.ui.SettingsActivity$OnClickLambda"), Utils.classLoader);
            Class<?> clickTargetClass = clickLambdaClass != null ? clickLambdaClass : SettingsActivityClass;
            String onClickName = clickLambdaClass != null
                    ? Obfuscate.getMethodName("SettingsActivity$OnClickLambda", "onClick")
                    : Obfuscate.getMethodName("SettingsActivity", "onClick");
            XposedCompat.hookAllMethods(
                    clickTargetClass,
                    onClickName, new BaseMethodHook() {
                        @Override
                        protected void afterMethod(final MethodHookParam param) {
                            if (param.args == null || param.args.length < 1 || param.args.length > 5) return;
                            Object rawItem = null;
                            for (Object arg : param.args) {
                                if (arg != null && UItemClass != null && UItemClass.isInstance(arg)) {
                                    rawItem = arg;
                                    break;
                                }
                            }
                            if (rawItem != null) {
                                UItem uItem = new UItem(rawItem);
                                if (uItem.getID() == TELEVIPNEXT_ITEM_ID) {
                                    Logger.l("SettingsHook: opening TeleVip Settings via " + param.method.getName());
                                    settingsController.openView();
                                }
                            }
                        }
                    });
        } catch (Throwable t){
            Logger.e(t);
        }
    }

    private static List<Method> findFactoryBindViewMethods(Class<?> factoryClass, String bindMethodName) {
        List<Method> matches = new ArrayList<>();
        if (factoryClass == null || bindMethodName == null || bindMethodName.isEmpty()) {
            return matches;
        }
        try {
            for (Method m : factoryClass.getDeclaredMethods()) {
                int mods = m.getModifiers();
                if (Modifier.isStatic(mods) || Modifier.isAbstract(mods)) continue;
                if (!bindMethodName.equals(m.getName())) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (m.getReturnType() == void.class && pt.length >= 2
                        && View.class.isAssignableFrom(pt[0])) {
                    matches.add(m);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
            matches.clear();
        }
        return matches;
    }

    private static String formatEntryTitle(String title, boolean telegramRtl) {
        if (!telegramRtl || title == null || title.isEmpty()) return title;
        return "\u200F\u2066" + title + "\u2069";
    }

    private static Object createShadowItem(ArrayList<Object> arrayList, Class<?> uItemClass, int insertPos) {
        if (uItemClass == null) return null;
        String idFieldName = Obfuscate.getFieldName("UItem", "id");
        try {
            Method asShadow = ReflectHelper.findMethodExactIfExists(uItemClass, "asShadow", CharSequence.class);
            if (asShadow != null && Modifier.isStatic(asShadow.getModifiers())) {
                asShadow.setAccessible(true);
                Object shadow = asShadow.invoke(null, (CharSequence) null);
                if (shadow != null) {
                    setShadowId(uItemClass, shadow, idFieldName);
                    return shadow;
                }
            }
        } catch (Throwable ignored) {}

        try {
            Field viewTypeField = findViewTypeField(uItemClass, idFieldName);
            if (viewTypeField == null) return null;

            Integer shadowViewType = findShadowViewType(arrayList, uItemClass, viewTypeField, insertPos);
            if (shadowViewType == null) return null;

            Object shadow;
            try {
                Constructor<?> ctor2 = uItemClass.getDeclaredConstructor(int.class, boolean.class);
                ctor2.setAccessible(true);
                shadow = ctor2.newInstance(shadowViewType, false);
            } catch (NoSuchMethodException e) {
                Constructor<?> ctor1 = uItemClass.getDeclaredConstructor(int.class);
                ctor1.setAccessible(true);
                shadow = ctor1.newInstance(shadowViewType);
            }
            if (shadow != null) {
                setShadowId(uItemClass, shadow, idFieldName);
            }
            return shadow;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static Field findViewTypeField(Class<?> uItemClass, String idFieldName) {
        Field firstNonStaticInt = null;
        for (Class<?> c = uItemClass.getSuperclass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType() != int.class) continue;
                f.setAccessible(true);
                if (Modifier.isFinal(f.getModifiers())) {
                    return f;
                }
                if (firstNonStaticInt == null) {
                    firstNonStaticInt = f;
                }
            }
        }
        if (firstNonStaticInt != null) return firstNonStaticInt;

        for (Field f : uItemClass.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) || f.getType() != int.class) continue;
            if (idFieldName != null && idFieldName.equals(f.getName())) continue;
            f.setAccessible(true);
            if (Modifier.isFinal(f.getModifiers())) {
                return f;
            }
            if (firstNonStaticInt == null) {
                firstNonStaticInt = f;
            }
        }
        return firstNonStaticInt;
    }

    private static Integer findShadowViewType(
            ArrayList<Object> arrayList, Class<?> uItemClass, Field viewTypeField, int insertPos) {
        if (arrayList == null) return null;
        Integer precedingViewType = null;
        if (insertPos > 0 && insertPos - 1 < arrayList.size()) {
            Object rawPrev = arrayList.get(insertPos - 1);
            if (rawPrev != null && uItemClass.isInstance(rawPrev)) {
                try {
                    UItem prev = new UItem(rawPrev);
                    if (prev.getText() == null && prev.getSubtext() == null && prev.getID() == 0) {
                        int vt = viewTypeField.getInt(rawPrev);
                        if (vt > 0 && vt < MAX_BUILTIN_VIEW_TYPE) {
                            precedingViewType = vt;
                        }
                    }
                } catch (Throwable ignored) {}
            }
        }

        List<Integer> candidates = new ArrayList<>();
        for (int i = 0; i < arrayList.size(); i++) {
            if (i == insertPos) continue;
            Object raw = arrayList.get(i);
            if (raw == null || !uItemClass.isInstance(raw)) continue;
            UItem item = new UItem(raw);
            if (item.getText() == null && item.getSubtext() == null) {
                try {
                    candidates.add(viewTypeField.getInt(raw));
                } catch (Throwable ignored) {}
            }
        }
        return pickShadowViewType(candidates, precedingViewType);
    }

    static Integer pickShadowViewType(List<Integer> candidateViewTypes, Integer precedingViewType) {
        if (candidateViewTypes == null) return null;
        Map<Integer, Integer> counts = new LinkedHashMap<>();
        for (Integer vt : candidateViewTypes) {
            if (vt == null || vt <= 0 || vt >= MAX_BUILTIN_VIEW_TYPE) continue;
            Integer prev = counts.get(vt);
            counts.put(vt, prev == null ? 1 : prev + 1);
        }
        if (counts.isEmpty()) return null;

        boolean validPreceding = precedingViewType != null
                && precedingViewType > 0
                && precedingViewType < MAX_BUILTIN_VIEW_TYPE;
        Integer bestVt = null;
        int bestCount = 0;
        for (Map.Entry<Integer, Integer> entry : counts.entrySet()) {
            int vt = entry.getKey();
            int count = entry.getValue();
            if (bestVt == null || count > bestCount) {
                bestVt = vt;
                bestCount = count;
            } else if (count == bestCount) {
                boolean vtIsPreceding = validPreceding && vt == precedingViewType;
                boolean bestIsPreceding = validPreceding && bestVt.equals(precedingViewType);
                if (vtIsPreceding && !bestIsPreceding) {
                    bestVt = vt;
                } else if (!bestIsPreceding && vt < bestVt) {
                    bestVt = vt;
                }
            }
        }
        return bestVt;
    }

    private static final class SectionListInfo {
        final ArrayList<Object> list;
        final Class<?> secClass;
        final Field startField;
        final Field endField;

        SectionListInfo(ArrayList<Object> list, Class<?> secClass, Field startField, Field endField) {
            this.list = list;
            this.secClass = secClass;
            this.startField = startField;
            this.endField = endField;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<SectionListInfo> findSectionLists(Object adapter) {
        List<SectionListInfo> result = new ArrayList<>();
        if (adapter == null) return result;
        try {
            for (Class<?> c = adapter.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    if (!ArrayList.class.isAssignableFrom(f.getType())) continue;
                    f.setAccessible(true);
                    Object val = f.get(adapter);
                    if (!(val instanceof ArrayList<?>)) continue;
                    ArrayList<?> rawList = (ArrayList<?>) val;
                    if (rawList.isEmpty()) continue;

                    Object sample = null;
                    for (Object elem : rawList) {
                        if (elem != null) {
                            sample = elem;
                            break;
                        }
                    }
                    if (sample == null) continue;
                    Class<?> secClass = sample.getClass();
                    if (secClass.getSuperclass() != Object.class) continue;

                    List<Field> intFields = new ArrayList<>(2);
                    boolean hasOtherFields = false;
                    for (Field sf : secClass.getDeclaredFields()) {
                        if (Modifier.isStatic(sf.getModifiers())) continue;
                        if (sf.getType() == int.class) {
                            sf.setAccessible(true);
                            intFields.add(sf);
                        } else {
                            hasOtherFields = true;
                            break;
                        }
                    }
                    if (!hasOtherFields && intFields.size() == 2) {
                        Field[] ordered = orderSectionFields(intFields.get(0), intFields.get(1), rawList, secClass);
                        result.add(new SectionListInfo((ArrayList<Object>) rawList, secClass, ordered[0], ordered[1]));
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    /**
     * Resolves {@code (startField, endField)} on {@code UniversalAdapter$Section} reliably across
     * both unobfuscated builds (where DEX alphabetical order places {@code "end"} before {@code "start"})
     * and R8-obfuscated builds (via live invariant {@code start <= end} or open trailing {@code end == -1}).
     */
    private static Field[] orderSectionFields(Field f0, Field f1, List<?> rawList, Class<?> secClass) {
        String n0 = f0.getName();
        String n1 = f1.getName();
        if ("start".equals(n0) || "end".equals(n1)) {
            return new Field[]{f0, f1};
        }
        if ("start".equals(n1) || "end".equals(n0)) {
            return new Field[]{f1, f0};
        }
        int f0IsStartVotes = 0;
        int f1IsStartVotes = 0;
        for (Object elem : rawList) {
            if (elem == null || !secClass.isInstance(elem)) continue;
            try {
                int v0 = f0.getInt(elem);
                int v1 = f1.getInt(elem);
                if (v0 >= 0 && v1 == -1) {
                    f0IsStartVotes += 2;
                } else if (v1 >= 0 && v0 == -1) {
                    f1IsStartVotes += 2;
                } else if (v0 >= 0 && v1 >= 0 && v0 != v1) {
                    if (v0 < v1) f0IsStartVotes++;
                    else f1IsStartVotes++;
                }
            } catch (Throwable ignored) {}
        }
        return f1IsStartVotes > f0IsStartVotes ? new Field[]{f1, f0} : new Field[]{f0, f1};
    }

    private static int snapToCardStart(
            ArrayList<Object> arrayList, Class<?> uItemClass, Object adapter, int targetIdx) {
        int insertPos = targetIdx;
        try {
            for (SectionListInfo info : findSectionLists(adapter)) {
                for (Object sec : info.list) {
                    if (sec == null || !info.secClass.isInstance(sec)) continue;
                    int start = info.startField.getInt(sec);
                    int end = info.endField.getInt(sec);
                    if (start >= 0 && start <= insertPos && (end < 0 || insertPos <= end)) {
                        insertPos = Math.min(insertPos, start);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        while (insertPos > 0) {
            Object prevRaw = arrayList.get(insertPos - 1);
            if (prevRaw == null || (uItemClass != null && !uItemClass.isInstance(prevRaw))) {
                break;
            }
            UItem prev = new UItem(prevRaw);
            if (prev.getText() == null && prev.getSubtext() == null) {
                break;
            }
            insertPos--;
        }
        return insertPos;
    }

    private static Object allocateSectionInstance(Class<?> secClass) {
        try {
            Constructor<?> ctor = secClass.getDeclaredConstructor();
            ctor.setAccessible(true);
            return ctor.newInstance();
        } catch (Throwable ignored) {
            return ReflectHelper.allocateInstance(secClass);
        }
    }

    private static void adjustAdapterSections(Object adapter, int insertPos, int insertedCount) {
        if (adapter == null || insertedCount <= 0) return;
        for (SectionListInfo info : findSectionLists(adapter)) {
            try {
                boolean hasSectionStartingAtInsertPos = false;
                int newSecIdx = -1;
                for (int i = 0; i < info.list.size(); i++) {
                    Object sec = info.list.get(i);
                    if (sec == null || !info.secClass.isInstance(sec)) continue;
                    if (info.startField.getInt(sec) == insertPos) {
                        hasSectionStartingAtInsertPos = true;
                        newSecIdx = i;
                        break;
                    }
                }
                Object newSec = null;
                if (hasSectionStartingAtInsertPos && newSecIdx >= 0) {
                    newSec = allocateSectionInstance(info.secClass);
                    if (newSec == null) continue;
                    info.startField.setInt(newSec, insertPos);
                    info.endField.setInt(newSec, insertPos);
                }
                for (int i = 0; i < info.list.size(); i++) {
                    Object sec = info.list.get(i);
                    if (sec == null || !info.secClass.isInstance(sec)) continue;
                    int oldStart = info.startField.getInt(sec);
                    int oldEnd = info.endField.getInt(sec);
                    if (oldStart >= insertPos) {
                        info.startField.setInt(sec, oldStart + insertedCount);
                        if (oldEnd >= 0) {
                            info.endField.setInt(sec, oldEnd + insertedCount);
                        }
                    } else if (oldEnd >= insertPos) {
                        info.endField.setInt(sec, oldEnd + insertedCount);
                    }
                }
                if (newSec != null && newSecIdx >= 0) {
                    info.list.add(newSecIdx, newSec);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void setShadowId(Class<?> uItemClass, Object shadow, String idFieldName) {
        if (shadow == null || idFieldName == null) return;
        try {
            Field idField = ReflectHelper.findFieldIfExists(uItemClass, idFieldName);
            if (idField != null) {
                idField.setAccessible(true);
                idField.setInt(shadow, TELEVIPNEXT_SHADOW_ITEM_ID);
            }
        } catch (Throwable ignored) {}
    }

    private static void restoreBannerCell(ViewGroup cell) {
        cell.setTag(TAG_BANNER_ACTIVE, Boolean.FALSE);
        View existing = cell.findViewWithTag(TAG_BANNER_VIEW);
        if (existing != null) {
            existing.setVisibility(View.GONE);
        }
        for (int i = 0; i < cell.getChildCount(); i++) {
            View child = cell.getChildAt(i);
            if (child == existing) continue;
            Object savedVis = child.getTag(TAG_SAVED_CHILD_VIS);
            int vis = (savedVis instanceof Integer) ? (Integer) savedVis : View.VISIBLE;
            child.setVisibility(vis);
        }
        Object savedPad = cell.getTag(TAG_SAVED_PADDING);
        if (savedPad instanceof int[] && ((int[]) savedPad).length == 4) {
            int[] pads = (int[]) savedPad;
            cell.setPadding(pads[0], pads[1], pads[2], pads[3]);
        }
        Object savedMinH = cell.getTag(TAG_SAVED_MIN_HEIGHT);
        if (savedMinH instanceof Integer) {
            cell.setMinimumHeight((Integer) savedMinH);
        }
        Object savedH = cell.getTag(TAG_SAVED_HEIGHT);
        ViewGroup.LayoutParams lp = cell.getLayoutParams();
        if (lp != null && savedH instanceof Integer && (Integer) savedH != Integer.MIN_VALUE) {
            if (lp.height != (Integer) savedH) {
                lp.height = (Integer) savedH;
                cell.setLayoutParams(lp);
            }
        }
        cell.requestLayout();
    }

    private static void syncTeleVipNextEntryBanner(Object cellObj, boolean isTeleVipNextRow) {
        if (!(cellObj instanceof ViewGroup)) return;
        try {
            ViewGroup cell = (ViewGroup) cellObj;
            boolean wasActive = Boolean.TRUE.equals(cell.getTag(TAG_BANNER_ACTIVE));

            if (!isTeleVipNextRow) {
                if (!wasActive) return;
                restoreBannerCell(cell);
                return;
            }

            ensureSettingCellLayoutHooks(cell.getClass());
            int bannerH = Math.round(
                    TeleVipNextSettingsBannerView.BANNER_HEIGHT_DP * cell.getResources().getDisplayMetrics().density);

            View existing = cell.findViewWithTag(TAG_BANNER_VIEW);
            if (!wasActive) {
                cell.setTag(TAG_SAVED_PADDING, new int[]{
                        cell.getPaddingLeft(), cell.getPaddingTop(),
                        cell.getPaddingRight(), cell.getPaddingBottom()
                });
                cell.setTag(TAG_SAVED_MIN_HEIGHT, cell.getMinimumHeight());
                ViewGroup.LayoutParams curLp = cell.getLayoutParams();
                cell.setTag(TAG_SAVED_HEIGHT, curLp != null ? curLp.height : Integer.MIN_VALUE);

                for (int i = 0; i < cell.getChildCount(); i++) {
                    View child = cell.getChildAt(i);
                    if (child == existing) continue;
                    child.setTag(TAG_SAVED_CHILD_VIS, child.getVisibility());
                    child.setVisibility(View.GONE);
                }
                cell.setTag(TAG_BANNER_ACTIVE, Boolean.TRUE);
            } else {
                for (int i = 0; i < cell.getChildCount(); i++) {
                    View child = cell.getChildAt(i);
                    if (child != existing && child.getVisibility() != View.GONE) {
                        child.setVisibility(View.GONE);
                    }
                }
            }

            cell.setPadding(0, 0, 0, 0);
            cell.setMinimumHeight(bannerH);
            ViewGroup.LayoutParams lp = cell.getLayoutParams();
            if (lp != null && lp.height != bannerH) {
                lp.height = bannerH;
                cell.setLayoutParams(lp);
            }

            TeleVipNextSettingsBannerView banner;
            if (existing instanceof TeleVipNextSettingsBannerView) {
                banner = (TeleVipNextSettingsBannerView) existing;
            } else {
                banner = new TeleVipNextSettingsBannerView(cell.getContext());
                banner.setTag(TAG_BANNER_VIEW);
                ViewGroup.LayoutParams bLp;
                if (cell instanceof LinearLayout) {
                    bLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, bannerH);
                } else if (cell instanceof FrameLayout) {
                    bLp = new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, bannerH, Gravity.FILL);
                } else {
                    bLp = new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, bannerH);
                }
                cell.addView(banner, bLp);
            }
            banner.setVisibility(View.VISIBLE);
            banner.refreshFromConfig();
            banner.bringToFront();
            cell.requestLayout();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void ensureSettingCellLayoutHooks(Class<?> cellCls) {
        if (cellCls == null || XposedCompat.getBackend() == null) return;
        if (cellCls == LinearLayout.class || cellCls == FrameLayout.class || cellCls == ViewGroup.class) return;
        if (!HOOKED_CELL_CLASSES.add(cellCls)) return;

        try {
            Method onMeasure = ReflectHelper.findMethodExactIfExists(cellCls, "onMeasure", int.class, int.class);
            if (onMeasure != null) {
                XposedCompat.hookMethod(onMeasure, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (!(param.thisObject instanceof ViewGroup)) return;
                        ViewGroup cell = (ViewGroup) param.thisObject;
                        if (!Boolean.TRUE.equals(cell.getTag(TAG_BANNER_ACTIVE))) return;
                        View banner = cell.findViewWithTag(TAG_BANNER_VIEW);
                        if (banner == null || banner.getVisibility() != View.VISIBLE) return;

                        int w = cell.getMeasuredWidth();
                        if (w <= 0 && param.args != null && param.args.length >= 1 && param.args[0] instanceof Integer) {
                            w = View.MeasureSpec.getSize((Integer) param.args[0]);
                        }
                        if (w <= 0) return;
                        int targetH = Math.round(
                                TeleVipNextSettingsBannerView.BANNER_HEIGHT_DP
                                        * cell.getResources().getDisplayMetrics().density);
                        banner.measure(
                                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(targetH, View.MeasureSpec.EXACTLY));
                        setMeasuredDimensionSafe(cell, w, targetH);
                    }
                });
            }

            Method onLayout = ReflectHelper.findMethodExactIfExists(
                    cellCls, "onLayout", boolean.class, int.class, int.class, int.class, int.class);
            if (onLayout != null) {
                XposedCompat.hookMethod(onLayout, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (!(param.thisObject instanceof ViewGroup)) return;
                        ViewGroup cell = (ViewGroup) param.thisObject;
                        if (!Boolean.TRUE.equals(cell.getTag(TAG_BANNER_ACTIVE))) return;
                        View banner = cell.findViewWithTag(TAG_BANNER_VIEW);
                        if (banner == null || banner.getVisibility() != View.VISIBLE) return;
                        if (param.args != null && param.args.length >= 5) {
                            int l = (Integer) param.args[1];
                            int t = (Integer) param.args[2];
                            int r = (Integer) param.args[3];
                            int b = (Integer) param.args[4];
                            banner.layout(0, 0, Math.max(0, r - l), Math.max(0, b - t));
                        }
                    }
                });
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void setMeasuredDimensionSafe(View view, int width, int height) {
        try {
            Method m = setMeasuredDimensionMethod;
            if (m == null) {
                m = View.class.getDeclaredMethod("setMeasuredDimension", int.class, int.class);
                m.setAccessible(true);
                setMeasuredDimensionMethod = m;
            }
            m.invoke(view, width, height);
        } catch (Throwable ignored) {}
    }

    private static ImageView findSettingCellIconView(Object cell) {
        if (cell == null) return null;
        try {
            Field iconField = ReflectHelper.findFieldIfExists(
                    cell.getClass(), Obfuscate.getFieldName("SettingsActivity$SettingCell", "iconView"));
            if (iconField != null) {
                iconField.setAccessible(true);
                Object v = iconField.get(cell);
                if (v instanceof ImageView) return (ImageView) v;
            }
        } catch (Throwable ignored) {}

        if (cell instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) cell;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View child = vg.getChildAt(i);
                if (child instanceof FrameLayout) {
                    FrameLayout fl = (FrameLayout) child;
                    for (int j = 0; j < fl.getChildCount(); j++) {
                        View inner = fl.getChildAt(j);
                        if (inner instanceof ImageView) {
                            return (ImageView) inner;
                        }
                    }
                }
            }
        }

        for (Field f : cell.getClass().getDeclaredFields()) {
            if (ImageView.class.isAssignableFrom(f.getType())) {
                try {
                    f.setAccessible(true);
                    Object v = f.get(cell);
                    if (v instanceof ImageView) return (ImageView) v;
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    public void oldSettings(SettingsController settingsController){
        final Class<?> itemClass = ReflectHelper.findClassIfExists(Obfuscate.getClassName("org.telegram.ui.Adapters.DrawerLayoutAdapter$Item"), Utils.classLoader);

        if (itemClass != null) {
            HMethod.hookMethod(
                    ClassLoad.getClass(ClassNames.DRAWER_LAYOUT_ADAPTER),
                    Obfuscate.getMethodName("DrawerLayoutAdapter", "resetItems"),
                    new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) throws Throwable {

                            DrawerLayoutAdapter drawerLayoutAdapter = new DrawerLayoutAdapter(param.thisObject);

                            ArrayList<?> items = drawerLayoutAdapter.getItems();

                            if (itemConstructor == null) {
                                itemConstructor = itemClass.getDeclaredConstructor(int.class, CharSequence.class, int.class);
                                itemConstructor.setAccessible(true);
                            }

                            boolean safeMode = ConfigPreferences.isInitialized()
                                    && ConfigPreferences.getBoolean(Keys.PauseTeleVipHooks);
                            String drawerLabel = safeMode
                                    ? "TeleVip Next (" + Translator.get(Keys.SafeModeBadge) + ")"
                                    : "TeleVip Next";
                            Object newItem = itemConstructor.newInstance(
                                    TELEVIPNEXT_ITEM_ID,
                                    formatEntryTitle(drawerLabel, LocaleController.isRTL()),
                                    TelegramDrawableResolver.getIconSettings());

                            if (items instanceof ArrayList<?>) {
                                ArrayList<Object> typedItems = (ArrayList<Object>) items;
                                typedItems.add(newItem);
                            }
                        }
                    }
            );

            BaseMethodHook onCreateHook = new BaseMethodHook() {
                @Override
                protected void afterMethod(final MethodHookParam param) {

                    Object Launch = param.thisObject;

                    Object drawerLayoutAdapter = ReflectHelper.getObjectField(Launch, Obfuscate.getFieldName("LaunchActivity", "drawerLayoutAdapter"));
                    if (drawerLayoutAdapter != null && param.args != null && param.args.length >= 2) {
                        Object args = param.args[1];

                        Object res = ReflectHelper.callMethod(drawerLayoutAdapter, Obfuscate.getMethodName("DrawerLayoutAdapter", "getId"), args);
                        if (res instanceof Integer && (Integer) res == TELEVIPNEXT_ITEM_ID) {

                            Object drawerLayoutContainer = ReflectHelper.getObjectField(Launch, Obfuscate.getFieldName("LaunchActivity", "drawerLayoutContainer"));
                            if (drawerLayoutContainer != null) {
                                String closeMethod = Obfuscate.getMethodName("DrawerLayoutContainer", "closeDrawer");
                                Class<?> dlcClass = drawerLayoutContainer.getClass();
                                if (ReflectHelper.findMethodExactIfExists(dlcClass, closeMethod) != null) {
                                    ReflectHelper.callMethod(drawerLayoutContainer, closeMethod);
                                } else if (ReflectHelper.findMethodExactIfExists(dlcClass, closeMethod, boolean.class) != null) {
                                    ReflectHelper.callMethod(drawerLayoutContainer, closeMethod, true);
                                }
                            }

                            settingsController.openView();
                        }

                    }
                }
            };

            if (ClassLoad.getClass(ClassNames.LAUNCH_ACTIVITY) != null) {

                Method onCreateMethod = null;
                Class<?> launchCls = ClassLoad.getClass(ClassNames.LAUNCH_ACTIVITY);
                if (launchCls != null) {
                    Class<?>[] onCreateParamTypes = new Class[]{android.view.View.class, int.class, float.class, float.class};
                    String expectedOnCreate = Obfuscate.getMethodName("LaunchActivity", "onCreate");
                    for (Method method : launchCls.getDeclaredMethods()) {
                        int mod = method.getModifiers();
                        if (Modifier.isStatic(mod) || method.getReturnType() != void.class) continue;
                        if (Arrays.equals(method.getParameterTypes(), onCreateParamTypes)) {
                            onCreateMethod = method;
                            if (expectedOnCreate != null && expectedOnCreate.equals(method.getName())) {
                                break;
                            }
                        }
                    }
                }

                if (onCreateMethod == null) {
                    Logger.w("Failed to hook onCreateMethod! Reason: No method found, " + Utils.issue);
                    return;
                }

                XposedCompat.hookMethod(onCreateMethod, onCreateHook);
            }
        }

    }
}

