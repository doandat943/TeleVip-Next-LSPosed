package com.magiii.televipnext.settings;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.SparseIntArray;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.components.GhostDrawable;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.LocaleController;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Injects a native Classic-styled TeleVip Next entry row into Classic {@code ProfileActivity}-based
 * Settings screens (used by Forkgram Classic and older Telegram forks that keep
 * {@code ProfileActivity} for Settings instead of opening {@code SettingsActivity}).
 * <p>
 * Mirrors {@code TextCell} geometry ({@value #ROW_HEIGHT_DP}dp flat edge-to-edge row, 24dp outline
 * ghost icon at 21dp inset, 16sp title at 71dp inset, zero rounded card border) and activates
 * strictly when the adapter contains {@code VIEW_TYPE_VERSION} ({@value #VIEW_TYPE_VERSION}).
 */
final class ClassicProfileSettingsHook {

    static final int VIEW_TYPE_HEADER = 1;
    static final int VIEW_TYPE_TEXT_DETAIL = 2;
    static final int VIEW_TYPE_SHADOW = 7;
    static final int VIEW_TYPE_VERSION = 14;

    static final int ROW_HEIGHT_DP = 50;
    private static final int ICON_SIZE_DP = 24;
    private static final int ICON_START_DP = 21;
    private static final int TEXT_START_DP = 71;
    private static final int END_PADDING_DP = 21;

    static final int DIFF_ID_TELEVIP_SETTINGS = 0x54560010;
    static final int DIFF_ID_TELEVIP_SETTINGS_SHADOW = 0x54560011;

    private static final String TAG_CLASSIC_ROW_VIEW = "televipnext_classic_settings_row";
    private static final int TAG_CLASSIC_ROW_BOUND = 0x5456_5320;
    private static final int TAG_SAVED_PADDING = 0x5456_5321;
    private static final int TAG_SAVED_MIN_HEIGHT = 0x5456_5322;
    private static final int TAG_SAVED_HEIGHT = 0x5456_5323;
    private static final int TAG_SAVED_CHILD_VIS = 0x5456_5324;
    private static final int TAG_SAVED_FOREGROUND = 0x5456_5325;

    private static volatile boolean initialized = false;
    private static final Map<Object, ClassicRows> CLASSIC_ROWS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<Boolean> IN_SCAN = new ThreadLocal<>();
    private static final Set<Class<?>> HOOKED_CELL_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static volatile Method setMeasuredDimensionMethod;

    private static Class<?> profileClass;
    private static Class<?> textDetailCellClass;
    private static Field rowCountField;
    private static Field listAdapterField;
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
                        if (itemView != null && Boolean.TRUE.equals(itemView.getTag(TAG_CLASSIC_ROW_BOUND))) {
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
                    int pos = (Integer) param.args[1];
                    if (rows != null && pos == rows.bannerRow) {
                        if (!(itemView instanceof ViewGroup) || !textDetailCellClass.isInstance(itemView)) {
                            return;
                        }
                        bindClassicSettingsRow((ViewGroup) itemView, settingsController);
                        param.setResult(null);
                        return;
                    }
                    if (Boolean.TRUE.equals(itemView.getTag(TAG_CLASSIC_ROW_BOUND))) {
                        restoreClassicSettingsCell(itemView);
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

    private static void bindClassicSettingsRow(ViewGroup cell, final SettingsController settingsController) {
        try {
            ensureClassicCellLayoutHooks(cell.getClass());
            Context ctx = cell.getContext();
            int rowH = AndroidHelpers.dp(ctx, ROW_HEIGHT_DP);
            boolean wasBound = Boolean.TRUE.equals(cell.getTag(TAG_CLASSIC_ROW_BOUND));
            View existing = cell.findViewWithTag(TAG_CLASSIC_ROW_VIEW);

            if (!wasBound) {
                cell.setTag(TAG_SAVED_PADDING, new int[]{
                        cell.getPaddingLeft(), cell.getPaddingTop(),
                        cell.getPaddingRight(), cell.getPaddingBottom()
                });
                cell.setTag(TAG_SAVED_MIN_HEIGHT, cell.getMinimumHeight());
                ViewGroup.LayoutParams curLp = cell.getLayoutParams();
                cell.setTag(TAG_SAVED_HEIGHT, curLp != null ? curLp.height : Integer.MIN_VALUE);
                cell.setTag(TAG_SAVED_FOREGROUND, cell.getForeground());

                for (int i = 0; i < cell.getChildCount(); i++) {
                    View child = cell.getChildAt(i);
                    if (child == existing) continue;
                    child.setTag(TAG_SAVED_CHILD_VIS, child.getVisibility());
                    child.setVisibility(View.GONE);
                }
                cell.setTag(TAG_CLASSIC_ROW_BOUND, Boolean.TRUE);
            } else {
                for (int i = 0; i < cell.getChildCount(); i++) {
                    View child = cell.getChildAt(i);
                    if (child != existing && child.getVisibility() != View.GONE) {
                        child.setVisibility(View.GONE);
                    }
                }
            }

            cell.setPadding(0, 0, 0, 0);
            cell.setMinimumHeight(rowH);
            ViewGroup.LayoutParams lp = cell.getLayoutParams();
            if (lp != null && lp.height != rowH) {
                lp.height = rowH;
                cell.setLayoutParams(lp);
            }
            applySelectableForeground(cell);

            FrameLayout rowView;
            if (existing instanceof FrameLayout) {
                rowView = (FrameLayout) existing;
            } else {
                rowView = new FrameLayout(ctx);
                rowView.setTag(TAG_CLASSIC_ROW_VIEW);
                ViewGroup.LayoutParams rLp = (cell instanceof FrameLayout)
                        ? new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowH, Gravity.FILL)
                        : new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowH);
                cell.addView(rowView, rLp);
            }
            populateClassicRowContent(rowView);
            rowView.setVisibility(View.VISIBLE);
            rowView.bringToFront();

            cell.setClickable(true);
            cell.setOnClickListener(v -> {
                Logger.l("ClassicProfileSettingsHook: opening TeleVip Settings");
                settingsController.openView();
            });
            cell.requestLayout();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void populateClassicRowContent(FrameLayout rowView) {
        Context ctx = rowView.getContext();
        if (ctx == null) return;
        boolean light = Theme.isLight();
        boolean rtl = LocaleController.isRTL() || Translator.isRtl();
        boolean safeMode = ConfigPreferences.isInitialized()
                && ConfigPreferences.getBoolean(Keys.PauseTeleVipHooks);
        UiDesign.Palette p = UiDesign.Palette.of(light);

        // Matches Forkgram Classic / Telegram TextCell Day (#1A1D21) and Night primary icon/text polarity.
        int primaryColor = light ? 0xFF1A1D21 : p.textPrimary;
        int iconSize = AndroidHelpers.dp(ctx, ICON_SIZE_DP);
        int iconStart = AndroidHelpers.dp(ctx, ICON_START_DP);
        int textStart = AndroidHelpers.dp(ctx, TEXT_START_DP);
        int endPad = AndroidHelpers.dp(ctx, END_PADDING_DP);

        rowView.removeAllViews();

        ImageView iconIv = new ImageView(ctx);
        GhostDrawable ghost = GhostDrawable.createMonochromeOutline(iconSize);
        ghost.setColorFilter(new PorterDuffColorFilter(primaryColor, PorterDuff.Mode.SRC_IN));
        iconIv.setImageDrawable(ghost);
        iconIv.setScaleType(ImageView.ScaleType.CENTER);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(
                iconSize, iconSize, Gravity.CENTER_VERTICAL | (rtl ? Gravity.RIGHT : Gravity.LEFT));
        if (rtl) {
            iconLp.rightMargin = iconStart;
        } else {
            iconLp.leftMargin = iconStart;
        }
        rowView.addView(iconIv, iconLp);

        LinearLayout textRow = new LinearLayout(ctx);
        textRow.setOrientation(LinearLayout.HORIZONTAL);
        textRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        textRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView titleTv = new TextView(ctx);
        titleTv.setText("TeleVip Next");
        titleTv.setTextColor(primaryColor);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        titleTv.setTypeface(Typeface.DEFAULT);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        TextView valueTv = null;
        if (safeMode) {
            valueTv = new TextView(ctx);
            valueTv.setText(Translator.get(Keys.SafeModeBadge));
            valueTv.setTextColor(p.accentBlue);
            valueTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            valueTv.setTypeface(Typeface.DEFAULT);
            valueTv.setSingleLine(true);
        }

        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            if (valueTv != null) {
                LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                vLp.rightMargin = AndroidHelpers.dp(ctx, 8);
                textRow.addView(valueTv, vLp);
            }
            textRow.addView(titleTv, titleLp);
        } else {
            textRow.addView(titleTv, titleLp);
            if (valueTv != null) {
                LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                vLp.leftMargin = AndroidHelpers.dp(ctx, 8);
                textRow.addView(valueTv, vLp);
            }
        }

        FrameLayout.LayoutParams textRowLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        if (rtl) {
            textRowLp.leftMargin = endPad;
            textRowLp.rightMargin = textStart;
        } else {
            textRowLp.leftMargin = textStart;
            textRowLp.rightMargin = endPad;
        }
        rowView.addView(textRow, textRowLp);
    }

    private static void restoreClassicSettingsCell(View itemView) {
        itemView.setTag(TAG_CLASSIC_ROW_BOUND, null);
        itemView.setOnClickListener(null);
        itemView.setClickable(false);
        if (!(itemView instanceof ViewGroup)) return;
        ViewGroup cell = (ViewGroup) itemView;

        View existing = cell.findViewWithTag(TAG_CLASSIC_ROW_VIEW);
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
        Object savedFg = cell.getTag(TAG_SAVED_FOREGROUND);
        cell.setForeground(savedFg instanceof Drawable ? (Drawable) savedFg : null);
        cell.requestLayout();
    }

    private static void applySelectableForeground(View view) {
        try {
            TypedArray ta = view.getContext().obtainStyledAttributes(
                    new int[]{android.R.attr.selectableItemBackground});
            try {
                Drawable ripple = ta.getDrawable(0);
                if (ripple != null) {
                    view.setForeground(ripple);
                }
            } finally {
                ta.recycle();
            }
        } catch (Throwable ignored) {}
    }

    private static void ensureClassicCellLayoutHooks(Class<?> cellCls) {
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
                        if (!Boolean.TRUE.equals(cell.getTag(TAG_CLASSIC_ROW_BOUND))) return;
                        View row = cell.findViewWithTag(TAG_CLASSIC_ROW_VIEW);
                        if (row == null || row.getVisibility() != View.VISIBLE) return;

                        int w = cell.getMeasuredWidth();
                        if (w <= 0 && param.args != null && param.args.length >= 1 && param.args[0] instanceof Integer) {
                            w = View.MeasureSpec.getSize((Integer) param.args[0]);
                        }
                        if (w <= 0) return;
                        int targetH = AndroidHelpers.dp(cell.getContext(), ROW_HEIGHT_DP);
                        row.measure(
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
                        if (!Boolean.TRUE.equals(cell.getTag(TAG_CLASSIC_ROW_BOUND))) return;
                        View row = cell.findViewWithTag(TAG_CLASSIC_ROW_VIEW);
                        if (row == null || row.getVisibility() != View.VISIBLE) return;
                        if (param.args != null && param.args.length >= 5) {
                            int l = (Integer) param.args[1];
                            int t = (Integer) param.args[2];
                            int r = (Integer) param.args[3];
                            int b = (Integer) param.args[4];
                            row.layout(0, 0, Math.max(0, r - l), Math.max(0, b - t));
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

    private static void onAfterUpdateRowsIds(Object profileObj) {
        if (profileObj == null) return;
        CLASSIC_ROWS.remove(profileObj);
        try {
            Object adapter = listAdapterField.get(profileObj);
            int rc = rowCountField.getInt(profileObj);
            if (adapter == null || rc <= 0) return;

            int[] viewTypes = new int[rc];
            IN_SCAN.set(Boolean.TRUE);
            try {
                for (int i = 0; i < rc; i++) {
                    viewTypes[i] = (int) getItemViewTypeMethod.invoke(adapter, i);
                }
            } finally {
                IN_SCAN.remove();
            }

            int insertPos = computeClassicSettingsInsertPos(viewTypes);
            if (insertPos < 0 || insertPos > rc) return;

            for (Field f : rowFields) {
                int val = f.getInt(profileObj);
                if (val >= insertPos) {
                    f.setInt(profileObj, val + 2);
                }
            }
            rowCountField.setInt(profileObj, rc + 2);
            CLASSIC_ROWS.put(profileObj, new ClassicRows(insertPos, insertPos + 1));
        } catch (Throwable t) {
            Logger.e(t);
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
