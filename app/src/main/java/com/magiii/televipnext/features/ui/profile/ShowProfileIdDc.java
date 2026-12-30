package com.magiii.televipnext.features.ui.profile;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.DisplayMetrics;
import android.util.SparseIntArray;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.PopupWindow;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.ui.ProfileActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dedicated top-level TeleVip profile section on {@code ProfileActivity}:
 * renders a separate rounded section card at the top of user, group, and channel profiles
 * showing available TeleVip metadata (numeric ID, Data Center, creation/join date tooltip,
 * and server-provided Phone Country / Registration Month), while collapsing enabled items
 * whose data was not provided by Telegram into a single expandable disclosure row.
 * Automatic non-toggleable native ID/DC rows (e.g. Forkgram, Turrit, Telegraph, Nullgram)
 * are removed cleanly; toggleable native ID clients (including Nicegram) remain handled by
 * {@code NativeFeatureRegistry}.
 */
public class ShowProfileIdDc {

    private static final int VIEW_TYPE_HEADER = 1;
    private static final int VIEW_TYPE_TEXT_DETAIL = 2;
    private static final int VIEW_TYPE_SHADOW = 7;
    private static final int VIEW_TYPE_EMPTY = 11;
    private static final int VIEW_TYPE_BOTTOM_PADDING = 12;
    private static final int VIEW_TYPE_VERSION = 14;
    private static final int VIEW_TYPE_HEADER_EMPTY = 28;
    private static final int VIEW_TYPE_EMPTY2 = 31;

    private static final int TAG_ID_DC_BOUND = 0x54564950;
    private static final int TAG_ORIGINAL_BG = 0x54564951;
    // Collision-free positive DiffUtil IDs above native ProfileActivity row IDs (1..~120).
    static final int DIFF_ID_ID_DC = 0x54560001;
    static final int DIFF_ID_COUNTRY = 0x54560002;
    static final int DIFF_ID_REG_DATE = 0x54560003;
    static final int DIFF_ID_HEADER = 0x54560010;
    static final int DIFF_ID_UNAVAILABLE_TOGGLE_BASE = 0x54560020;
    static final int DIFF_ID_UNAVAILABLE_COUNTRY = 0x54560030;
    static final int DIFF_ID_UNAVAILABLE_REG_DATE = 0x54560031;
    static final int DIFF_ID_SHADOW = 0x54560040;
    private static final String[] NATIVE_ID_ROW_CANDIDATES = {
            "idRow", "tuIdRow"
    };
    private static final String[] NATIVE_DC_ROW_CANDIDATES = {
            "tuDCRow"
    };
    private static final String[] NATIVE_DC_SEPARATORS = {
            " , DC: ", ", DC: ", " · DC: ", " | DC: ", " - DC: ", "\nDC: "
    };

    private static volatile boolean initialized = false;

    private static final Map<Object, InjectedRows> INJECTED_ROWS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> EXPANDED_UNAVAILABLE = Collections.synchronizedMap(new WeakHashMap<>());
    private static final int ICON_CALENDAR = 1;
    private static final int ICON_CHEVRON_COLLAPSED = 2;
    private static final int ICON_CHEVRON_EXPANDED = 3;
    private static final int ICON_INFO = 4;

    private static final class RowIconCache {
        final int kind;
        final int color;
        final Drawable drawable;

        RowIconCache(int kind, int color, Drawable drawable) {
            this.kind = kind;
            this.color = color;
            this.drawable = drawable;
        }
    }

    private static final Map<View, RowIconCache> ROW_ICON_CACHE =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static Drawable getOrCreateRowIcon(View itemView, int kind, int color) {
        RowIconCache cached = ROW_ICON_CACHE.get(itemView);
        if (cached != null && cached.kind == kind && cached.color == color && cached.drawable != null) {
            return cached.drawable;
        }
        Drawable created;
        Context ctx = itemView.getContext();
        switch (kind) {
            case ICON_CALENDAR:
                created = new CalendarIconDrawable(ctx, color);
                break;
            case ICON_CHEVRON_COLLAPSED:
                created = new ChevronIconDrawable(ctx, color, false);
                break;
            case ICON_CHEVRON_EXPANDED:
                created = new ChevronIconDrawable(ctx, color, true);
                break;
            case ICON_INFO:
            default:
                created = new InfoIconDrawable(ctx, color);
                break;
        }
        ROW_ICON_CACHE.put(itemView, new RowIconCache(kind, color, created));
        return created;
    }

    public enum EntryKind {
        HEADER,
        ID_DC,
        PEER_COUNTRY,
        PEER_REG_DATE,
        UNAVAILABLE_TOGGLE,
        UNAVAILABLE_COUNTRY,
        UNAVAILABLE_REG_DATE,
        SHADOW
    }

    public static final class SectionEntry {
        public final EntryKind kind;
        public int position;
        public final int viewType;
        public final int diffId;
        public final String value;
        public final boolean dividerAfter;

        public SectionEntry(
                EntryKind kind, int position, int viewType, int diffId, String value, boolean dividerAfter) {
            this.kind = kind;
            this.position = position;
            this.viewType = viewType;
            this.diffId = diffId;
            this.value = value;
            this.dividerAfter = dividerAfter;
        }

        public boolean isClickable() {
            return viewType == VIEW_TYPE_TEXT_DETAIL;
        }
    }

    public static final class InjectedRows {
        public final List<SectionEntry> entries;
        public final int unavailableCount;
        public final boolean unavailableExpanded;

        public InjectedRows(List<SectionEntry> entries, int unavailableCount, boolean unavailableExpanded) {
            this.entries = entries;
            this.unavailableCount = unavailableCount;
            this.unavailableExpanded = unavailableExpanded;
        }

        public SectionEntry findByPosition(int pos) {
            if (pos < 0 || entries == null) return null;
            for (SectionEntry entry : entries) {
                if (entry.position == pos) {
                    return entry;
                }
            }
            return null;
        }

        public boolean contains(int pos) {
            return findByPosition(pos) != null;
        }

        public boolean hasAny() {
            return entries != null && !entries.isEmpty();
        }

        public int size() {
            return entries != null ? entries.size() : 0;
        }

        public void onRowRemoved(int removedPos) {
            if (entries == null || removedPos < 0) return;
            for (int i = entries.size() - 1; i >= 0; i--) {
                SectionEntry entry = entries.get(i);
                int adjusted = adjustIndexAfterRemoval(entry.position, removedPos);
                if (adjusted < 0) {
                    entries.remove(i);
                } else {
                    entry.position = adjusted;
                }
            }
        }
    }
    private static final ConcurrentHashMap<Class<?>, Method[]> CHAR_SEQ_ACCESSOR_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Method> HEADER_SET_TEXT_CACHE = new ConcurrentHashMap<>();
    private static final ThreadLocal<Boolean> IN_SCAN = new ThreadLocal<>();
    private static WeakReference<PopupWindow> activeHintPopup = new WeakReference<>(null);

    private static Class<?> profileClass;
    private static Class<?> listAdapterClass;
    private static Class<?> textDetailCellClass;

    private static Field rowCountField;
    private static Field listAdapterField;
    private static Field nativeIdRowField;
    private static Field nativeDcRowField;
    private static Field[] rowFields;
    private static Field[] outerThisFields;
    private static Field[] diffOuterThisFields;
    private static volatile Field cachedViewHolderItemViewField;

    private static Method updateRowsIdsMethod;
    private static Method updateListAnimatedMethod;
    private static Method getItemViewTypeMethod;
    private static Method setTextAndValueMethod;
    private static Method setImageMethod;
    private static boolean setImageTakesDesc;
    private static Method setImageClickListenerMethod;
    private static Field textDetailImageViewField;

    public static void init() {
        if (initialized) return;
        try {
            profileClass = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY);
            listAdapterClass = ClassLoad.getClass(ClassNames.PROFILE_LIST_ADAPTER);
            textDetailCellClass = ClassLoad.getClass(ClassNames.TEXT_DETAIL_CELL);
            if (profileClass == null || listAdapterClass == null || textDetailCellClass == null) {
                return;
            }
            ProfilePeerInfoHelper.preloadRegistrationMonthsAsync();

            String updRowsName = Obfuscate.getMethodName("ProfileActivity", "updateRowsIds");
            String rowCountName = Obfuscate.getFieldName("ProfileActivity", "rowCount");
            String listAdapterFieldName = Obfuscate.getFieldName("ProfileActivity", "listAdapter");
            String rowFieldsStr = Obfuscate.getFieldName("ProfileActivity", "rowFields");
            String outerThisStr = Obfuscate.getFieldName("ProfileActivity$ListAdapter", "this$0");

            String getTypeName = Obfuscate.getMethodName("ProfileActivity$ListAdapter", "getItemViewType");
            String onBindName = Obfuscate.getMethodName("ProfileActivity$ListAdapter", "onBindViewHolder");
            String isEnabledName = Obfuscate.getMethodName("ProfileActivity$ListAdapter", "isEnabled");

            String setTvName = Obfuscate.getMethodName("TextDetailCell", "setTextAndValue");
            String setImg1Name = Obfuscate.getMethodName("TextDetailCell", "setImage1");
            String setImg2Name = Obfuscate.getMethodName("TextDetailCell", "setImage2");
            String setImgClkName = Obfuscate.getMethodName("TextDetailCell", "setImageClickListener");
            String imgFieldName = Obfuscate.getFieldName("TextDetailCell", "imageView");

            rowCountField = ReflectHelper.findFieldIfExists(profileClass, rowCountName);
            listAdapterField = ReflectHelper.findFieldIfExists(profileClass, listAdapterFieldName);
            Method updRowsMethod = ReflectHelper.findMethodExactIfExists(profileClass, updRowsName);
            String updAnimName = Obfuscate.getMethodName("ProfileActivity", "updateListAnimated");
            if (updAnimName != null && !updAnimName.isEmpty()) {
                updateListAnimatedMethod = ReflectHelper.findMethodExactIfExists(
                        profileClass, updAnimName, boolean.class, boolean.class);
            }
            if (updateListAnimatedMethod == null && !"updateListAnimated".equals(updAnimName)) {
                updateListAnimatedMethod = ReflectHelper.findMethodExactIfExists(
                        profileClass, "updateListAnimated", boolean.class, boolean.class);
            }

            getItemViewTypeMethod = ReflectHelper.findMethodExactIfExists(listAdapterClass, getTypeName, int.class);
            setTextAndValueMethod = ReflectHelper.findMethodExactIfExists(
                    textDetailCellClass, setTvName, CharSequence.class, CharSequence.class, boolean.class);
            setImageClickListenerMethod = ReflectHelper.findMethodExactIfExists(
                    textDetailCellClass, setImgClkName, View.OnClickListener.class);
            textDetailImageViewField = ReflectHelper.findFieldIfExists(textDetailCellClass, imgFieldName);
            if (textDetailImageViewField == null) {
                for (Field cf : textDetailCellClass.getDeclaredFields()) {
                    if (cf.getType() == ImageView.class) {
                        textDetailImageViewField = cf;
                        break;
                    }
                }
            }

            if (setImg2Name != null && !"setImage2".equals(setImg2Name)) {
                setImageMethod = ReflectHelper.findMethodExactIfExists(
                        textDetailCellClass, setImg2Name, Drawable.class, CharSequence.class);
                if (setImageMethod == null) {
                    setImageMethod = ReflectHelper.findMethodExactIfExists(
                            textDetailCellClass, setImg2Name, Drawable.class, String.class);
                }
                if (setImageMethod != null) {
                    setImageTakesDesc = true;
                }
            }
            if (setImageMethod == null && setImg1Name != null) {
                String name = "setImage1".equals(setImg1Name) ? "setImage" : setImg1Name;
                setImageMethod = ReflectHelper.findMethodExactIfExists(textDetailCellClass, name, Drawable.class);
                setImageTakesDesc = false;
            }
            if (setImageMethod == null) {
                setImageMethod = ReflectHelper.findMethodExactIfExists(
                        textDetailCellClass, "setImage", Drawable.class, CharSequence.class);
                if (setImageMethod != null) {
                    setImageTakesDesc = true;
                } else {
                    setImageMethod = ReflectHelper.findMethodExactIfExists(
                            textDetailCellClass, "setImage", Drawable.class);
                    setImageTakesDesc = false;
                }
            }

            rowFields = resolveRowFields(profileClass, rowFieldsStr);
            outerThisFields = resolveFieldsByCsv(listAdapterClass, outerThisStr);
            boolean suppressAutomaticNative = ConfigManager.showUserID == null
                    || !ConfigManager.showUserID.hasNativeEquivalent();
            if (suppressAutomaticNative) {
                nativeIdRowField = resolveNativeRowField(profileClass, "nativeIdRow", NATIVE_ID_ROW_CANDIDATES);
                nativeDcRowField = resolveNativeRowField(profileClass, "nativeDcRow", NATIVE_DC_ROW_CANDIDATES);
            }

            Method onBindMethod = findMethodByNameAndSuffixParam(listAdapterClass, onBindName, int.class);
            Method isEnabledMethod = findSingleRefParamMethod(listAdapterClass, isEnabledName, boolean.class);

            if (updRowsMethod == null || rowCountField == null || listAdapterField == null
                    || rowFields.length == 0 || outerThisFields.length == 0
                    || getItemViewTypeMethod == null || onBindMethod == null
                    || setTextAndValueMethod == null) {
                Logger.w("ShowProfileIdDc: missing required mapping; aborting init");
                return;
            }

            updateRowsIdsMethod = updRowsMethod;
            updateRowsIdsMethod.setAccessible(true);
            if (updateListAnimatedMethod != null) updateListAnimatedMethod.setAccessible(true);
            rowCountField.setAccessible(true);
            listAdapterField.setAccessible(true);
            getItemViewTypeMethod.setAccessible(true);
            setTextAndValueMethod.setAccessible(true);
            if (setImageMethod != null) setImageMethod.setAccessible(true);
            if (setImageClickListenerMethod != null) setImageClickListenerMethod.setAccessible(true);
            if (textDetailImageViewField != null) textDetailImageViewField.setAccessible(true);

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
                    if (Boolean.TRUE.equals(IN_SCAN.get()) || !isAnyFeatureEnabled()) return;
                    Object profileObj = resolveProfileObj(param.thisObject);
                    InjectedRows rows = getInjectedRows(profileObj);
                    if (rows != null && param.args[0] instanceof Integer) {
                        SectionEntry entry = rows.findByPosition((Integer) param.args[0]);
                        if (entry != null) {
                            param.setResult(entry.viewType);
                        }
                    }
                }
            });

            if (isEnabledMethod != null) {
                HMethod.hookMethod(isEnabledMethod, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!isAnyFeatureEnabled()) return;
                        Object profileObj = resolveProfileObj(param.thisObject);
                        InjectedRows rows = getInjectedRows(profileObj);
                        if (rows == null || !rows.hasAny()) return;
                        View itemView = extractHolderItemView(param.args[0]);
                        if (itemView != null && itemView.getTag() instanceof Integer) {
                            SectionEntry entry = rows.findByPosition((Integer) itemView.getTag());
                            if (entry != null) {
                                param.setResult(entry.isClickable());
                            }
                        }
                    }
                });
            }

            HMethod.hookMethod(onBindMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    Object profileObj = resolveProfileObj(param.thisObject);
                    if (profileObj == null) return;

                    View itemView = extractHolderItemView(param.args[0]);
                    int pos = (int) param.args[1];
                    InjectedRows rows = isAnyFeatureEnabled() ? getInjectedRows(profileObj) : null;
                    SectionEntry entry = rows != null ? rows.findByPosition(pos) : null;

                    if (entry == null) {
                        cleanupRecycledCell(itemView);
                        return;
                    }
                    if (itemView == null) {
                        return;
                    }
                    if (entry.viewType == VIEW_TYPE_TEXT_DETAIL && !textDetailCellClass.isInstance(itemView)) {
                        return;
                    }

                    switch (entry.kind) {
                        case HEADER:
                            bindHeaderCell(itemView, pos);
                            break;
                        case SHADOW:
                            itemView.setTag(pos);
                            break;
                        case ID_DC:
                            bindIdDcCell(profileObj, itemView, pos, entry.dividerAfter);
                            break;
                        case PEER_COUNTRY:
                            bindPeerInfoCell(itemView, pos, entry.value,
                                    Translator.get(Keys.ProfilePhoneCountryLabel), entry.dividerAfter);
                            break;
                        case PEER_REG_DATE:
                            bindPeerInfoCell(itemView, pos, entry.value,
                                    Translator.get(Keys.ProfileRegDateLabel), entry.dividerAfter);
                            break;
                        case UNAVAILABLE_TOGGLE:
                            bindUnavailableToggleCell(profileObj, itemView, pos,
                                    rows.unavailableCount, rows.unavailableExpanded);
                            break;
                        case UNAVAILABLE_COUNTRY:
                            bindUnavailableItemCell(itemView, pos, Translator.get(Keys.ProfilePhoneCountryLabel));
                            break;
                        case UNAVAILABLE_REG_DATE:
                            bindUnavailableItemCell(itemView, pos, Translator.get(Keys.ProfileRegDateLabel));
                            break;
                    }
                    param.setResult(null);
                }
            });

            if (suppressAutomaticNative) {
                hookTelegraphNativeDcView();
                hookNullgramNativeIdView();
            }
            hookProfileDiffCallback();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /**
     * Registers stable DiffUtil IDs for injected rows so ProfileActivity's async
     * updateListAnimated() bursts do not remove and re-insert the ID card row.
     */
    private static void hookProfileDiffCallback() {
        try {
            Class<?> diffCls = ClassLoad.getClass(ClassNames.PROFILE_DIFF_CALLBACK);
            if (diffCls == null) return;

            String fillName = Obfuscate.getMethodName("ProfileActivity$DiffCallback", "fillPositions");
            Method fillMethod = fillName != null
                    ? ReflectHelper.findMethodExactIfExists(diffCls, fillName, SparseIntArray.class)
                    : null;
            if (fillMethod == null) return;

            String diffOuterStr = Obfuscate.getFieldName("ProfileActivity$DiffCallback", "this$0");
            Field[] resolvedOuter = resolveFieldsByCsv(diffCls, diffOuterStr);
            if (resolvedOuter.length == 0 && profileClass != null) {
                for (Field f : diffCls.getDeclaredFields()) {
                    if (!Modifier.isStatic(f.getModifiers()) && f.getType() == profileClass) {
                        f.setAccessible(true);
                        resolvedOuter = new Field[]{f};
                        break;
                    }
                }
            }
            if (resolvedOuter.length == 0) return;
            diffOuterThisFields = resolvedOuter;

            HMethod.hookMethod(fillMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!isAnyFeatureEnabled() || param.args == null || param.args.length == 0) return;
                    if (!(param.args[0] instanceof SparseIntArray)) return;
                    Object profileObj = resolveProfileObj(param.thisObject, diffOuterThisFields);
                    if (profileObj == null) return;
                    registerInjectedDiffPositions((SparseIntArray) param.args[0], getInjectedRows(profileObj));
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    interface DiffPositionSink {
        void put(int position, int id);
    }

    static void registerInjectedDiffPositions(SparseIntArray posToId, InjectedRows rows) {
        if (posToId == null || rows == null) return;
        registerInjectedDiffPositions(posToId::put, rows);
    }

    static void registerInjectedDiffPositions(DiffPositionSink sink, InjectedRows rows) {
        if (sink == null || rows == null || rows.entries == null) return;
        for (SectionEntry entry : rows.entries) {
            if (entry.position >= 0) {
                sink.put(entry.position, entry.diffId);
            }
        }
    }

    private static Field resolveNativeRowField(Class<?> profileCls, String mappedKey, String[] candidates) {
        String mappedName = Obfuscate.getFieldName("ProfileActivity", mappedKey);
        if (mappedName != null && !mappedKey.equals(mappedName)) {
            Field f = ReflectHelper.findFieldIfExists(profileCls, mappedName);
            if (f != null && f.getType() == int.class && !Modifier.isStatic(f.getModifiers())) {
                f.setAccessible(true);
                return f;
            }
        }
        for (String candName : candidates) {
            Field f = ReflectHelper.findFieldIfExists(profileCls, candName);
            if (f != null && f.getType() == int.class && !Modifier.isStatic(f.getModifiers())) {
                f.setAccessible(true);
                return f;
            }
        }
        return null;
    }

    private static void hookTelegraphNativeDcView() {
        try {
            String updName = Obfuscate.getMethodName("ProfileActivity", "telegraphDcUpdate");
            String viewFieldName = Obfuscate.getFieldName("ProfileActivity", "telegraphDcView");
            if (updName == null || "telegraphDcUpdate".equals(updName)
                    || viewFieldName == null || "telegraphDcView".equals(viewFieldName)) {
                return;
            }
            Method updMethod = ReflectHelper.findMethodExactIfExists(profileClass, updName);
            final Field dcViewField = ReflectHelper.findFieldIfExists(profileClass, viewFieldName);
            if (updMethod == null || dcViewField == null) return;
            dcViewField.setAccessible(true);

            HMethod.hookMethod(updMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!isShowIdDcEnabled() || param.thisObject == null) return;
                    try {
                        Object val = dcViewField.get(param.thisObject);
                        if (val instanceof View) {
                            sanitizeInlineDcView((View) val);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookNullgramNativeIdView() {
        try {
            String updName = Obfuscate.getMethodName("ProfileActivity", "nullgramIdUpdate");
            String viewFieldName = Obfuscate.getFieldName("ProfileActivity", "nullgramIdView");
            if (updName == null || "nullgramIdUpdate".equals(updName)
                    || viewFieldName == null || "nullgramIdView".equals(viewFieldName)) {
                return;
            }
            Method updMethod = ReflectHelper.findMethodExactIfExists(
                    profileClass, updName, boolean.class, boolean.class);
            final Field idViewField = ReflectHelper.findFieldIfExists(profileClass, viewFieldName);
            if (updMethod == null || idViewField == null) return;
            idViewField.setAccessible(true);

            HMethod.hookMethod(updMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!isShowIdDcEnabled() || param.thisObject == null) return;
                    boolean showDate = param.args != null && param.args.length > 0
                            && Boolean.TRUE.equals(param.args[0]);
                    try {
                        Object val = idViewField.get(param.thisObject);
                        if (val instanceof View) {
                            ((View) val).setVisibility(showDate ? View.VISIBLE : View.GONE);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void sanitizeInlineDcView(View view) {
        if (view == null) return;
        try {
            Method[] accessors = findCharSeqAccessors(view.getClass());
            Method getter = accessors[0];
            Method setter = accessors[1];
            if (getter == null || setter == null) return;

            Object curObj = getter.invoke(view);
            if (!(curObj instanceof CharSequence)) return;
            String cleaned = stripNativeDcText(curObj.toString());
            if (cleaned != null) {
                setter.invoke(view, cleaned);
                if (cleaned.isEmpty()) {
                    view.setVisibility(View.GONE);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    static Method[] findCharSeqAccessors(Class<?> cls) {
        return CHAR_SEQ_ACCESSOR_CACHE.computeIfAbsent(cls, c -> {
            Method getter = null;
            Method setter = null;
            if (TextView.class.isAssignableFrom(c)) {
                try {
                    getter = TextView.class.getMethod("getText");
                    setter = TextView.class.getMethod("setText", CharSequence.class);
                } catch (NoSuchMethodException ignored) {
                }
                return new Method[]{getter, setter};
            }
            for (Class<?> cur = c; cur != null && cur != View.class && cur != Object.class; cur = cur.getSuperclass()) {
                for (Method m : cur.getDeclaredMethods()) {
                    int mod = m.getModifiers();
                    if (Modifier.isStatic(mod) || m.isBridge() || m.isSynthetic()) continue;
                    Class<?>[] params = m.getParameterTypes();
                    Class<?> ret = m.getReturnType();
                    if (params.length == 0 && ret == CharSequence.class) {
                        if (getter == null || "getText".equals(m.getName())) {
                            getter = m;
                        }
                    } else if (params.length == 1 && params[0] == CharSequence.class
                            && (ret == boolean.class || ret == void.class)) {
                        if (setter == null
                                || "setText".equals(m.getName())
                                || (!"setText".equals(setter.getName()) && ret == boolean.class && setter.getReturnType() != boolean.class)) {
                            setter = m;
                        }
                    }
                }
            }
            if (getter != null) getter.setAccessible(true);
            if (setter != null) setter.setAccessible(true);
            return new Method[]{getter, setter};
        });
    }

    /**
     * Strips automatic client-native "DC: ..." text (standalone or appended after photo date/creator)
     * from profile header subtitle views (e.g. Telegraph).
     * Returns "" to hide the view completely, a cleaned string if only the DC suffix should be
     * stripped, or null if the text does not contain native DC info and should be left untouched.
     */
    public static String stripNativeDcText(String text) {
        if (text == null) return null;
        String trimmed = text.trim();
        if (trimmed.startsWith("DC: ")) {
            return "";
        }
        for (String sep : NATIVE_DC_SEPARATORS) {
            int idx = text.indexOf(sep);
            if (idx >= 0) {
                return text.substring(0, idx).trim();
            }
        }
        return null;
    }

    private static boolean isShowIdDcEnabled() {
        return ConfigManager.showUserID != null && ConfigManager.showUserID.isEnable();
    }

    private static boolean isShowPeerInfoEnabled() {
        return ConfigManager.showProfilePeerInfo != null && ConfigManager.showProfilePeerInfo.isEnable();
    }

    private static boolean isAnyFeatureEnabled() {
        return isShowIdDcEnabled() || isShowPeerInfoEnabled();
    }

    private static void onAfterUpdateRowsIds(Object profileObj) {
        if (profileObj == null) return;
        setInjectedRows(profileObj, null);
        boolean showIdDc = isShowIdDcEnabled();
        boolean showPeerInfo = isShowPeerInfoEnabled();
        if (!showIdDc && !showPeerInfo) return;

        try {
            ProfileActivity pa = new ProfileActivity(profileObj);
            long userId = pa.getUserId();
            long chatId = pa.getChatId();
            if (userId == 0 && chatId == 0) return;

            Object adapter = listAdapterField.get(profileObj);
            int rc = rowCountField.getInt(profileObj);
            if (adapter == null || rc <= 0) return;

            int insertPos;
            IN_SCAN.set(Boolean.TRUE);
            try {
                int[] initialViewTypes = scanViewTypes(adapter, rc);
                if (containsSettingsVersionRow(initialViewTypes)) {
                    return;
                }
                if (showIdDc) {
                    if (removeRowField(profileObj, nativeDcRowField, rowFields, rowCountField, rc) >= 0) {
                        rc--;
                    }
                    if (removeRowField(profileObj, nativeIdRowField, rowFields, rowCountField, rc) >= 0) {
                        rc--;
                    }
                }
                int[] viewTypes = rc == initialViewTypes.length ? initialViewTypes : scanViewTypes(adapter, rc);
                insertPos = resolveSectionInsertPosition(viewTypes);
            } finally {
                IN_SCAN.remove();
            }

            if (insertPos < 0 || insertPos > rc) return;

            boolean isHumanUser = isHumanUserAccount(pa, userId);
            String countryDisp = null;
            String regDisp = null;
            if (isHumanUser) {
                if (showPeerInfo) {
                    ProfilePeerInfoHelper.PeerInfoData peerInfo =
                            ProfilePeerInfoHelper.extractPeerInfo(profileObj, userId, pa.getCurrentAccount());
                    if (peerInfo != null) {
                        Locale tgLocale = ProfilePeerInfoHelper.resolveTelegramLocale();
                        if (peerInfo.hasPhoneCountry()) {
                            countryDisp = ProfilePeerInfoHelper.formatCountryDisplay(peerInfo.phoneCountryCode, tgLocale);
                        }
                        if (peerInfo.hasRegistrationMonth()) {
                            regDisp = ProfilePeerInfoHelper.formatRegistrationMonth(peerInfo.registrationMonth, tgLocale);
                        }
                    }
                } else {
                    ProfilePeerInfoHelper.resolveRegistrationMonth(profileObj, userId, pa.getCurrentAccount());
                }
            }

            boolean expanded = isUnavailableExpanded(profileObj);
            InjectedRows section = buildSection(
                    insertPos, showIdDc, showPeerInfo, isHumanUser, countryDisp, regDisp, expanded);
            if (section == null || !section.hasAny()) {
                return;
            }

            shiftRowFields(profileObj, insertPos, section.size());
            rc += section.size();
            rowCountField.setInt(profileObj, rc);
            setInjectedRows(profileObj, section);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static int[] scanViewTypes(Object adapter, int rc) throws Exception {
        int[] types = new int[rc];
        for (int i = 0; i < rc; i++) {
            types[i] = (int) getItemViewTypeMethod.invoke(adapter, i);
        }
        return types;
    }

    private static boolean containsSettingsVersionRow(int[] viewTypes) {
        for (int vt : viewTypes) {
            if (vt == VIEW_TYPE_VERSION) {
                return true;
            }
        }
        return false;
    }

    private static boolean isHumanUserAccount(ProfileActivity pa, long userId) {
        if (userId <= 0L) return false;
        if (userId == 777000L || userId == 42777L || userId == 333000L) return false;
        try {
            MessagesController mc = pa.getMessagesController();
            Object user = mc != null ? mc.getUser(userId) : null;
            if (user != null && MappedReflect.getBoolean(user, "TLRPC$User", "bot", false)) {
                return false;
            }
        } catch (Throwable ignored) {
        }
        return true;
    }

    /**
     * Resolves the top-of-profile insertion position right after leading empty spacer rows,
     * returning {@code -1} on Settings screens or profiles with no content rows.
     */
    public static int resolveSectionInsertPosition(int[] viewTypes) {
        if (viewTypes == null || viewTypes.length == 0) return -1;
        for (int vt : viewTypes) {
            if (vt == VIEW_TYPE_VERSION) {
                return -1;
            }
        }
        for (int i = 0; i < viewTypes.length; i++) {
            int vt = viewTypes[i];
            if (vt == VIEW_TYPE_EMPTY || vt == VIEW_TYPE_EMPTY2 || vt == VIEW_TYPE_HEADER_EMPTY) {
                continue;
            }
            if (vt == VIEW_TYPE_BOTTOM_PADDING) {
                return -1;
            }
            return i;
        }
        return -1;
    }

    /**
     * Builds the ordered TeleVip profile section card starting at {@code insertPos}:
     * header, all available metadata rows, an optional collapsible disclosure row for enabled
     * items without server data (plus those rows when expanded), and a trailing section shadow.
     */
    public static InjectedRows buildSection(
            int insertPos,
            boolean showIdDc,
            boolean showPeerInfo,
            boolean isHumanUser,
            String countryDisp,
            String regDisp,
            boolean unavailableExpanded) {
        if (insertPos < 0) return null;
        String safeCountry = countryDisp != null && !countryDisp.trim().isEmpty() ? countryDisp.trim() : null;
        String safeReg = regDisp != null && !regDisp.trim().isEmpty() ? regDisp.trim() : null;

        List<SectionEntry> available = new ArrayList<>();
        List<SectionEntry> unavailable = new ArrayList<>();

        if (showIdDc) {
            available.add(new SectionEntry(EntryKind.ID_DC, -1, VIEW_TYPE_TEXT_DETAIL, DIFF_ID_ID_DC, null, false));
        }
        if (showPeerInfo && isHumanUser) {
            if (safeCountry != null) {
                available.add(new SectionEntry(
                        EntryKind.PEER_COUNTRY, -1, VIEW_TYPE_TEXT_DETAIL, DIFF_ID_COUNTRY, safeCountry, false));
            } else {
                unavailable.add(new SectionEntry(
                        EntryKind.UNAVAILABLE_COUNTRY, -1, VIEW_TYPE_TEXT_DETAIL, DIFF_ID_UNAVAILABLE_COUNTRY, null, false));
            }
            if (safeReg != null) {
                available.add(new SectionEntry(
                        EntryKind.PEER_REG_DATE, -1, VIEW_TYPE_TEXT_DETAIL, DIFF_ID_REG_DATE, safeReg, false));
            } else {
                unavailable.add(new SectionEntry(
                        EntryKind.UNAVAILABLE_REG_DATE, -1, VIEW_TYPE_TEXT_DETAIL, DIFF_ID_UNAVAILABLE_REG_DATE, null, false));
            }
        }

        if (available.isEmpty() && unavailable.isEmpty()) {
            return null;
        }

        List<SectionEntry> out = new ArrayList<>();
        int cursor = insertPos;
        out.add(new SectionEntry(EntryKind.HEADER, cursor++, VIEW_TYPE_HEADER, DIFF_ID_HEADER, null, false));

        for (int i = 0; i < available.size(); i++) {
            SectionEntry src = available.get(i);
            boolean dividerAfter = (i == available.size() - 1) && !unavailable.isEmpty();
            out.add(new SectionEntry(src.kind, cursor++, src.viewType, src.diffId, src.value, dividerAfter));
        }

        if (!unavailable.isEmpty()) {
            int toggleDiffId = DIFF_ID_UNAVAILABLE_TOGGLE_BASE + unavailable.size();
            out.add(new SectionEntry(
                    EntryKind.UNAVAILABLE_TOGGLE, cursor++, VIEW_TYPE_TEXT_DETAIL, toggleDiffId, null, false));
            if (unavailableExpanded) {
                for (SectionEntry src : unavailable) {
                    out.add(new SectionEntry(src.kind, cursor++, src.viewType, src.diffId, src.value, false));
                }
            }
        }

        out.add(new SectionEntry(EntryKind.SHADOW, cursor, VIEW_TYPE_SHADOW, DIFF_ID_SHADOW, null, false));
        return new InjectedRows(out, unavailable.size(), unavailableExpanded && !unavailable.isEmpty());
    }

    private static boolean isUnavailableExpanded(Object profileObj) {
        if (profileObj == null) return false;
        synchronized (EXPANDED_UNAVAILABLE) {
            return Boolean.TRUE.equals(EXPANDED_UNAVAILABLE.get(profileObj));
        }
    }

    private static boolean toggleUnavailableExpanded(Object profileObj) {
        if (profileObj == null) return false;
        synchronized (EXPANDED_UNAVAILABLE) {
            boolean next = !Boolean.TRUE.equals(EXPANDED_UNAVAILABLE.get(profileObj));
            if (next) {
                EXPANDED_UNAVAILABLE.put(profileObj, Boolean.TRUE);
            } else {
                EXPANDED_UNAVAILABLE.remove(profileObj);
            }
            return next;
        }
    }

    private static void refreshProfileRows(Object profileObj) {
        if (profileObj == null) return;
        try {
            Method updAnim = updateListAnimatedMethod;
            if (updAnim != null) {
                updAnim.invoke(profileObj, false, false);
                return;
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        try {
            if (updateRowsIdsMethod != null) {
                updateRowsIdsMethod.invoke(profileObj);
            }
            Object adapter = listAdapterField != null ? listAdapterField.get(profileObj) : null;
            if (adapter != null) {
                String mapped = Obfuscate.getMethodName("RecyclerView$Adapter", "notifyDataSetChanged");
                Method notify = mapped != null && !mapped.isEmpty()
                        ? ReflectHelper.findMethodInHierarchy(adapter.getClass(), mapped, false)
                        : null;
                if (notify == null && !"notifyDataSetChanged".equals(mapped)) {
                    notify = ReflectHelper.findMethodInHierarchy(adapter.getClass(), "notifyDataSetChanged", false);
                }
                if (notify != null) {
                    notify.invoke(adapter);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void shiftRowFields(Object profileObj, int insertPos, int delta) throws IllegalAccessException {
        for (Field f : rowFields) {
            int val = f.getInt(profileObj);
            if (val >= insertPos) {
                f.setInt(profileObj, val + delta);
            }
        }
    }

    /**
     * Removes a secondary automatic native row (e.g. Turrit's tuDCRow) by setting its field to -1,
     * shifting all subsequent row indices down by 1, and decrementing rowCount.
     *
     * @return the removed row index, or -1 if the field was absent or inactive.
     */
    static int removeRowField(
            Object profileObj,
            Field targetField,
            Field[] allRowFields,
            Field countField,
            int currentRowCount) throws IllegalAccessException {
        if (profileObj == null || targetField == null || countField == null || currentRowCount <= 0) {
            return -1;
        }
        int row = targetField.getInt(profileObj);
        if (row < 0 || row >= currentRowCount) {
            return -1;
        }
        targetField.setInt(profileObj, -1);
        if (allRowFields != null) {
            for (Field f : allRowFields) {
                int val = f.getInt(profileObj);
                if (val > row) {
                    f.setInt(profileObj, val - 1);
                }
            }
        }
        countField.setInt(profileObj, currentRowCount - 1);
        return row;
    }

    private static int adjustIndexAfterRemoval(int index, int removedPos) {
        if (index > removedPos) return index - 1;
        if (index == removedPos) return -1;
        return index;
    }

    private static void bindHeaderCell(View itemView, int pos) {
        try {
            itemView.setTag(pos);
            String title = Translator.get(Keys.ProfileTeleVipSection);
            if (title == null || title.isEmpty()) {
                title = "TeleVip Next";
            }
            Method setText = resolveHeaderSetTextMethod(itemView.getClass());
            if (setText != null) {
                setText.invoke(itemView, title);
                return;
            }
            if (itemView instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) itemView;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    View child = vg.getChildAt(i);
                    if (child instanceof TextView) {
                        ((TextView) child).setText(title);
                        return;
                    }
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Method resolveHeaderSetTextMethod(Class<?> cls) {
        if (cls == null) return null;
        Method cached = HEADER_SET_TEXT_CACHE.get(cls);
        if (cached != null) return cached;
        Method found = ReflectHelper.findMethodInHierarchy(cls, "setText", false, CharSequence.class);
        if (found != null) {
            found.setAccessible(true);
            HEADER_SET_TEXT_CACHE.putIfAbsent(cls, found);
        }
        return found;
    }

    private static void bindIdDcCell(Object profileObj, View itemView, int pos, boolean needDivider) {
        try {
            ProfileActivity pa = new ProfileActivity(profileObj);
            final long userId = pa.getUserId();
            final long chatId = pa.getChatId();

            MessagesController mc = pa.getMessagesController();
            Object user = userId != 0 && mc != null ? mc.getUser(userId) : null;
            Object chat = userId == 0 && chatId != 0 && mc != null ? mc.getChat(chatId) : null;
            boolean basicGroup = userId == 0 && isBasicLegacyChat(chat);

            String titleText = formatTitleId(userId, chatId);
            final String rawCopyId = formatRawCopyId(userId, chatId, basicGroup);
            int dcId = 0;
            try {
                dcId = resolveEntityDcId(pa, profileObj, user, chat, userId);
            } catch (Throwable ignored) {
            }
            final String dcLine = formatDcLine(dcId);

            setTextAndValueMethod.invoke(itemView, titleText, dcLine, needDivider);

            if (setImageMethod != null) {
                final long chatJoinDateSec = userId == 0 && chat != null ? MappedReflect.getInt(chat, "TLRPC$Chat", "date") : 0;
                final String chatTitle = userId == 0 && chat != null ? MappedReflect.getString(chat, "TLRPC$Chat", "title") : null;
                final boolean chatIsCreator = userId == 0 && chat != null && MappedReflect.getBoolean(chat, "TLRPC$Chat", "creator");
                final boolean chatIsLeft = userId == 0 && chat != null && MappedReflect.getBoolean(chat, "TLRPC$Chat", "left");
                boolean showCalendar = userId > 1 || (chatId != 0 && chatJoinDateSec > 0);
                if (showCalendar) {
                    int iconColor = resolveCalendarAccentColor(itemView);
                    Drawable calDrawable = getOrCreateRowIcon(itemView, ICON_CALENDAR, iconColor);
                    final boolean isSelf = userId > 0 && userId == resolveClientUserId(pa);
                    applyCellImage(itemView, calDrawable, Translator.get(Keys.ApproximateCreationDate), v -> {
                        CharSequence hint = userId > 1
                                ? buildUserCreationHint(profileObj, pa, userId, isSelf)
                                : buildChatDateHint(chatTitle, chatJoinDateSec, chatIsCreator, chatIsLeft);
                        showFloatingHint(v, hint);
                    });
                } else {
                    clearCellImage(itemView);
                }
            }

            String longVal = userId > 0
                    ? "tg://openmessage?user_id=" + userId
                    : ("ID: " + rawCopyId + " | " + dcLine);
            finalizeCellInteraction(itemView, pos, rawCopyId, longVal);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void bindPeerInfoCell(
            View itemView, int pos, String titleValue, String subtitleLabel, boolean needDivider) {
        try {
            String safeTitle = titleValue != null ? titleValue : "";
            String safeSubtitle = subtitleLabel != null ? subtitleLabel : "";
            setTextAndValueMethod.invoke(itemView, safeTitle, safeSubtitle, needDivider);
            clearCellImage(itemView);
            finalizeCellInteraction(itemView, pos, safeTitle, safeTitle);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void bindUnavailableToggleCell(
            Object profileObj, View itemView, int pos, int unavailableCount, boolean expanded) {
        try {
            String title = Translator.getPlural("ProfileUnavailableCount", unavailableCount, unavailableCount);
            String subtitle = Translator.get(expanded
                    ? Keys.ProfileTapToCollapseUnavailable
                    : Keys.ProfileTapToExpandUnavailable);
            int mutedColor = resolveSecondaryIconColor(itemView);
            SpannableString styledTitle = new SpannableString(title != null ? title : "");
            styledTitle.setSpan(new ForegroundColorSpan(mutedColor), 0, styledTitle.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

            setTextAndValueMethod.invoke(itemView, styledTitle, subtitle != null ? subtitle : "", false);

            final View.OnClickListener toggleListener = v -> {
                boolean next = toggleUnavailableExpanded(profileObj);
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                dismissActiveHint();
                bindUnavailableToggleCell(profileObj, itemView, pos, unavailableCount, next);
                refreshProfileRows(profileObj);
            };

            if (setImageMethod != null) {
                Drawable chevron = getOrCreateRowIcon(
                        itemView, expanded ? ICON_CHEVRON_EXPANDED : ICON_CHEVRON_COLLAPSED, mutedColor);
                applyCellImage(itemView, chevron, subtitle, toggleListener);
            } else {
                clearCellImage(itemView);
            }

            finalizeCustomInteraction(itemView, pos, toggleListener, null);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void bindUnavailableItemCell(View itemView, int pos, String subtitleLabel) {
        try {
            String unavailableText = Translator.get(Keys.ProfileUnavailableFromTelegram);
            String safeSubtitle = subtitleLabel != null ? subtitleLabel : "";
            int mutedColor = resolveSecondaryIconColor(itemView);
            SpannableString styledTitle = new SpannableString(unavailableText != null ? unavailableText : "");
            styledTitle.setSpan(new ForegroundColorSpan(mutedColor), 0, styledTitle.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

            setTextAndValueMethod.invoke(itemView, styledTitle, safeSubtitle, false);

            final View.OnClickListener hintListener = v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                showFloatingHint(v, Translator.get(Keys.ProfilePeerInfoUnavailableHint));
            };

            if (setImageMethod != null) {
                Drawable infoIcon = getOrCreateRowIcon(itemView, ICON_INFO, mutedColor);
                applyCellImage(itemView, infoIcon, safeSubtitle, hintListener);
            } else {
                clearCellImage(itemView);
            }

            finalizeCustomInteraction(itemView, pos, hintListener, null);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void applyCellImage(
            View itemView, Drawable drawable, CharSequence contentDesc, View.OnClickListener listener) throws Exception {
        if (setImageTakesDesc) {
            setImageMethod.invoke(itemView, drawable, contentDesc);
        } else {
            setImageMethod.invoke(itemView, drawable);
        }
        applyImageClickListener(itemView, listener);
    }

    private static void finalizeCellInteraction(View itemView, int pos, String clickCopyVal, String longCopyVal) {
        finalizeCustomInteraction(
                itemView,
                pos,
                v -> copyWithFeedback(v, clickCopyVal, false),
                v -> {
                    copyWithFeedback(v, longCopyVal, true);
                    return true;
                });
    }

    private static void finalizeCustomInteraction(
            View itemView, int pos, View.OnClickListener clickListener, View.OnLongClickListener longClickListener) {
        itemView.setTag(pos);
        itemView.setTag(TAG_ID_DC_BOUND, Boolean.TRUE);
        applySelectableBackground(itemView);
        itemView.setOnClickListener(clickListener);
        itemView.setOnLongClickListener(longClickListener);
        itemView.setLongClickable(longClickListener != null);
    }

    private static void clearCellImage(View itemView) throws Exception {
        if (setImageMethod != null) {
            if (setImageTakesDesc) {
                setImageMethod.invoke(itemView, null, null);
            } else {
                setImageMethod.invoke(itemView, (Object) null);
            }
        }
        applyImageClickListener(itemView, null);
    }

    private static void applyImageClickListener(View itemView, View.OnClickListener listener) throws Exception {
        if (setImageClickListenerMethod != null) {
            setImageClickListenerMethod.invoke(itemView, listener);
            return;
        }
        if (textDetailImageViewField != null) {
            ImageView iv = (ImageView) textDetailImageViewField.get(itemView);
            if (iv != null) {
                iv.setOnClickListener(listener);
                if (listener == null) {
                    iv.setClickable(false);
                }
            }
        }
    }

    private static void cleanupRecycledCell(View itemView) {
        if (itemView == null || !Boolean.TRUE.equals(itemView.getTag(TAG_ID_DC_BOUND))) return;
        itemView.setTag(TAG_ID_DC_BOUND, null);
        itemView.setOnClickListener(null);
        itemView.setOnLongClickListener(null);
        itemView.setClickable(false);
        itemView.setLongClickable(false);
        try {
            applyImageClickListener(itemView, null);
        } catch (Throwable ignored) {
        }
        Object origBg = itemView.getTag(TAG_ORIGINAL_BG);
        if (origBg instanceof Drawable) {
            itemView.setBackground((Drawable) origBg);
        } else {
            itemView.setBackground(null);
        }
        itemView.setTag(TAG_ORIGINAL_BG, null);
    }

    private static void applySelectableBackground(View view) {
        if (view.getTag(TAG_ORIGINAL_BG) == null) {
            Drawable bg = view.getBackground();
            view.setTag(TAG_ORIGINAL_BG, bg != null ? bg : Boolean.FALSE);
        }
        try {
            TypedArray ta = view.getContext().obtainStyledAttributes(new int[]{android.R.attr.selectableItemBackground});
            Drawable ripple = ta.getDrawable(0);
            ta.recycle();
            if (ripple != null) {
                view.setBackground(ripple);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void copyWithFeedback(View view, String value, boolean longPress) {
        if (value == null || value.isEmpty()) return;
        Context act = Utils.getCurrentActivity();
        Context ctx = act != null ? act : view.getContext();
        ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("clipboard", value));
        }
        view.performHapticFeedback(longPress ? HapticFeedbackConstants.LONG_PRESS : HapticFeedbackConstants.KEYBOARD_TAP);
    }

    private static int resolveEntityDcId(ProfileActivity pa, Object profileObj, Object user, Object chat, long userId) {
        if (userId != 0) {
            int dc = user != null ? readPhotoDcId(user, "TLRPC$User", "TLRPC$UserProfilePhoto") : 0;
            if (dc > 0) return dc;
            dc = readFullPhotoDcId(profileObj, "userInfo", "profile_photo");
            if (dc > 0) return dc;
            dc = readFullPhotoDcId(profileObj, "userInfo", "fallback_photo");
            if (dc > 0) return dc;
            if (userId > 0 && userId == resolveClientUserId(pa)) {
                return pa.getConnectionsManager().getCurrentDatacenterId();
            }
            return 0;
        }
        if (chat != null) {
            int dc = readPhotoDcId(chat, "TLRPC$Chat", "TLRPC$ChatPhoto");
            if (dc > 0) return dc;
            return readFullPhotoDcId(profileObj, "chatInfo", "chat_photo");
        }
        return 0;
    }

    private static long resolveClientUserId(ProfileActivity pa) {
        try {
            UserConfig uc = pa != null ? pa.getUserConfig() : null;
            return uc != null ? uc.getClientUserId() : 0L;
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static int readPhotoDcId(Object entity, String entityKey, String photoKey) {
        Object photo = MappedReflect.getObject(entity, entityKey, "photo");
        if (photo == null) return 0;
        return MappedReflect.getInt(photo, photoKey, "dc_id");
    }

    private static int readFullPhotoDcId(Object profileObj, String infoKey, String photoFieldName) {
        Object info = MappedReflect.getObject(profileObj, "ProfileActivity", infoKey);
        if (info == null) return 0;
        String infoClassKey = "userInfo".equals(infoKey) ? "TLRPC$UserFull" : "TLRPC$ChatFull";
        Object photo = MappedReflect.getObject(info, infoClassKey, photoFieldName);
        if (photo == null) return 0;
        return MappedReflect.getInt(photo, "TLRPC$Photo", "dc_id");
    }

    static boolean isBasicLegacyChat(Object chat) {
        if (chat == null) return false;
        String name = chat.getClass().getName();
        int dollar = name.lastIndexOf('$');
        String simple = dollar >= 0 ? name.substring(dollar + 1) : name;
        if (simple.startsWith("TL_chat")) {
            return true;
        }
        boolean broadcast = MappedReflect.getBoolean(chat, "TLRPC$Chat", "broadcast", false);
        boolean megagroup = MappedReflect.getBoolean(chat, "TLRPC$Chat", "megagroup", false);
        boolean gigagroup = MappedReflect.getBoolean(chat, "TLRPC$Chat", "gigagroup", false);
        boolean monoforum = MappedReflect.getBoolean(chat, "TLRPC$Chat", "monoforum", false);
        long accessHash = MappedReflect.getLong(chat, "TLRPC$Chat", "access_hash", 0L);
        return !broadcast && !megagroup && !gigagroup && !monoforum && accessHash == 0L;
    }

    /** Formats the primary Profile card title in Nagram XF style (plain positive ID without -100; copy keeps -100). */
    public static String formatTitleId(long userId, long chatId) {
        long id = userId != 0 ? userId : chatId;
        return id != 0 ? String.valueOf(Math.abs(id)) : "";
    }

    /** Formats the unspaced Bot API / Telegram numeric ID copied to clipboard. */
    public static String formatRawCopyId(long userId, long chatId, boolean isBasicGroup) {
        if (userId != 0) {
            return String.valueOf(Math.abs(userId));
        }
        if (chatId != 0) {
            long absChat = Math.abs(chatId);
            return (isBasicGroup ? "-" : "-100") + absChat;
        }
        return "";
    }

    /** Formats the Telegram Data Center subtitle line matching Nagram XF ("DC5 Flora, Singapore"). */
    public static String formatDcLine(int dcId) {
        switch (dcId) {
            case 1:
                return "DC1 Pluto, Miami";
            case 2:
                return "DC2 Venus, Amsterdam";
            case 3:
                return "DC3 Aurora, Miami";
            case 4:
                return "DC4 Vesta, Amsterdam";
            case 5:
                return "DC5 Flora, Singapore";
            default:
                return dcId > 5 ? "DC" + dcId : "ID";
        }
    }

    /** Formats an estimated account creation date in "~ dd.MM.yyyy" UTC format. */
    public static String formatApproxDateShort(long timestampMs) {
        return "~ " + formatUtcDate(timestampMs);
    }

    /** Formats a resolved creation date according to its precision (exact, ~, <, or >). */
    public static String formatCreationDateValue(IdDateEstimator.CreationDateResult result, Locale locale) {
        if (result == null) return "";
        switch (result.precision) {
            case EXACT:
                return ProfilePeerInfoHelper.formatRegistrationMonth(result.registrationMonth, locale);
            case BEFORE:
                return "< " + formatUtcDate(result.timestampMs);
            case AFTER:
                return "> " + formatUtcDate(result.timestampMs);
            case APPROXIMATE:
            default:
                return "~ " + formatUtcDate(result.timestampMs);
        }
    }

    private static String formatUtcDate(long timestampMs) {
        SimpleDateFormat sdf = new SimpleDateFormat("dd.MM.yyyy", Locale.US);
        sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
        return sdf.format(new Date(timestampMs));
    }

    /** Formats a chat/channel join epoch (seconds) with full date, year, and time. */
    public static String formatChatJoinDate(long epochSeconds, Locale locale) {
        return formatChatJoinDate(epochSeconds, locale, TimeZone.getDefault());
    }

    public static String formatChatJoinDate(long epochSeconds, Locale locale, TimeZone timeZone) {
        Locale loc = locale != null ? locale : Locale.getDefault();
        String pattern = "en".equals(loc.getLanguage()) ? "dd.MM.yyyy 'at' HH:mm" : "dd.MM.yyyy, HH:mm";
        SimpleDateFormat sdf = new SimpleDateFormat(pattern, Locale.US);
        sdf.setTimeZone(timeZone != null ? timeZone : TimeZone.getDefault());
        return sdf.format(new Date(epochSeconds * 1000L));
    }

    private static CharSequence buildUserCreationHint(
            Object profileObj, ProfileActivity pa, long userId, boolean isSelf) {
        int currentAccount = pa != null ? pa.getCurrentAccount() : 0;
        String regMonth = ProfilePeerInfoHelper.resolveRegistrationMonth(profileObj, userId, currentAccount);
        long earliestPhotoSec = regMonth != null
                ? 0L
                : ProfilePeerInfoHelper.findEarliestProfilePhotoEpochSec(profileObj, userId, currentAccount);
        IdDateEstimator.CreationDateResult result =
                IdDateEstimator.resolveCreationDate(userId, regMonth, earliestPhotoSec);
        Locale locale = ProfilePeerInfoHelper.resolveTelegramLocale();
        String dateText = formatCreationDateValue(result, locale);
        if (result.precision == IdDateEstimator.Precision.APPROXIMATE) {
            String template = Translator.get(isSelf ? Keys.ProfileCreatedSelfHint : Keys.ProfileCreatedOtherHint);
            return buildBoldPlaceholderText(template, new String[]{"%s"}, new String[]{dateText});
        }
        String label = Translator.get(Keys.ProfileRegDateLabel);
        return buildBoldPlaceholderText(label + ": %s", new String[]{"%s"}, new String[]{dateText});
    }

    /** Resolves the localization key for a channel/group date hint based on creator/membership flags. */
    public static String resolveChatHintKey(boolean isCreator, boolean isLeft) {
        if (isCreator) return Keys.ProfileCreatedChatSelfHint;
        if (isLeft) return Keys.ProfileCreatedChatHint;
        return Keys.ProfileJoinedChatHint;
    }

    private static CharSequence buildChatDateHint(String chatTitle, long joinDateSec, boolean isCreator, boolean isLeft) {
        String safeTitle = (chatTitle != null && !chatTitle.trim().isEmpty()) ? chatTitle.trim() : "this chat";
        String dateText = formatChatJoinDate(joinDateSec, Translator.getCurrentLocale());
        String template = Translator.get(resolveChatHintKey(isCreator, isLeft));
        return buildBoldPlaceholderText(template, new String[]{"%1$s", "%2$s"}, new String[]{safeTitle, dateText});
    }

    private static CharSequence buildBoldPlaceholderText(String template, String[] tokens, String[] values) {
        SpannableStringBuilder sb = new SpannableStringBuilder(template);
        for (int i = 0; i < tokens.length && i < values.length; i++) {
            String tok = tokens[i];
            int idx = sb.toString().indexOf(tok);
            if (idx >= 0) {
                String val = values[i];
                sb.replace(idx, idx + tok.length(), val);
                sb.setSpan(new StyleSpan(Typeface.BOLD), idx, idx + val.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return sb;
    }

    private static void showFloatingHint(View anchor, CharSequence message) {
        if (anchor == null || message == null || message.length() == 0) return;
        dismissActiveHint();

        Context ctx = Utils.getCurrentActivity();
        if (ctx == null) ctx = anchor.getContext();
        final float d = ctx.getResources().getDisplayMetrics().density;
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();

        int maxBubbleW = Math.min(dm.widthPixels - Math.round(24f * d), Math.round(310f * d));
        int caretH = Math.round(7f * d);
        int padH = Math.round(14f * d);
        int padV = Math.round(9f * d);

        TextView tv = new TextView(ctx);
        tv.setText(message);
        tv.setTextColor(0xFFFFFFFF);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
        tv.setLineSpacing(Math.round(2f * d), 1f);
        tv.setPadding(padH, caretH + padV, padH, padV);
        tv.setMaxWidth(maxBubbleW);

        tv.measure(
                View.MeasureSpec.makeMeasureSpec(maxBubbleW, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        );
        int bubbleW = tv.getMeasuredWidth();
        int bubbleH = tv.getMeasuredHeight();

        int[] loc = new int[2];
        anchor.getLocationOnScreen(loc);
        int anchorCenterX = loc[0] + anchor.getWidth() / 2;
        int margin = Math.round(12f * d);
        int popupX = Math.max(margin, Math.min(anchorCenterX - bubbleW / 2, dm.widthPixels - margin - bubbleW));
        int popupY = loc[1] + anchor.getHeight() - Math.round(3f * d);
        float caretX = Math.max(Math.round(14f * d), Math.min(anchorCenterX - popupX, bubbleW - Math.round(14f * d)));

        tv.setBackground(new TooltipBackgroundDrawable(d, caretX, caretH));

        if (!anchor.isAttachedToWindow()) return;

        final PopupWindow popup = new PopupWindow(tv, bubbleW, bubbleH, false);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(6f * d);
        tv.setOnClickListener(v -> popup.dismiss());

        final Runnable autoDismiss = () -> {
            if (popup.isShowing()) {
                try {
                    popup.dismiss();
                } catch (Throwable ignored) {
                }
            }
        };
        final View.OnAttachStateChangeListener detachListener = new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {}

            @Override
            public void onViewDetachedFromWindow(View v) {
                if (popup.isShowing()) {
                    try {
                        popup.dismiss();
                    } catch (Throwable ignored) {
                    }
                }
            }
        };
        popup.setOnDismissListener(() -> {
            anchor.removeCallbacks(autoDismiss);
            anchor.removeOnAttachStateChangeListener(detachListener);
        });
        anchor.addOnAttachStateChangeListener(detachListener);

        activeHintPopup = new WeakReference<>(popup);
        try {
            popup.showAtLocation(anchor, Gravity.NO_GRAVITY, popupX, popupY);
            anchor.postDelayed(autoDismiss, 3500L);
        } catch (Throwable ignored) {
            anchor.removeOnAttachStateChangeListener(detachListener);
        }
    }

    private static void dismissActiveHint() {
        PopupWindow old = activeHintPopup.get();
        if (old != null && old.isShowing()) {
            try {
                old.dismiss();
            } catch (Throwable ignored) {
            }
        }
    }

    private static int resolveCalendarAccentColor(View view) {
        int textColor = resolveSecondaryIconColor(view);
        double lum = (0.299 * Color.red(textColor) + 0.587 * Color.green(textColor) + 0.114 * Color.blue(textColor)) / 255.0;
        return lum > 0.5 ? 0xFF52A8F2 : 0xFF3390EC;
    }

    private static int resolveSecondaryIconColor(View view) {
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            List<TextView> texts = new ArrayList<>();
            for (int i = 0; i < vg.getChildCount(); i++) {
                View child = vg.getChildAt(i);
                if (child instanceof TextView) {
                    texts.add((TextView) child);
                }
            }
            // Prefer valueTextView (child index 1 in TextDetailCell), or fall back to textView / default gray.
            if (texts.size() >= 2) {
                return texts.get(1).getCurrentTextColor();
            }
            if (!texts.isEmpty()) {
                return texts.get(0).getCurrentTextColor();
            }
        }
        return 0xFF7F8C9A;
    }

    private static Object resolveProfileObj(Object holder) {
        return resolveProfileObj(holder, outerThisFields);
    }

    private static Object resolveProfileObj(Object holder, Field[] candidateFields) {
        if (holder == null || candidateFields == null || profileClass == null) return null;
        for (Field f : candidateFields) {
            try {
                Object v = f.get(holder);
                if (profileClass.isInstance(v)) {
                    return v;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static View extractHolderItemView(Object holder) {
        if (holder == null) return null;
        Field f = cachedViewHolderItemViewField;
        if (f == null) {
            Class<?> cur = holder.getClass();
            while (cur != null && cur != Object.class) {
                for (Field cand : cur.getDeclaredFields()) {
                    if (cand.getType() == View.class) {
                        cand.setAccessible(true);
                        cachedViewHolderItemViewField = cand;
                        f = cand;
                        break;
                    }
                }
                if (f != null) break;
                cur = cur.getSuperclass();
            }
        }
        if (f == null) return null;
        try {
            return (View) f.get(holder);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static Field[] resolveUnobfuscatedProfileRowFields(Class<?> profileCls) {
        if (profileCls == null) return new Field[0];
        List<Field> list = new ArrayList<>();
        for (Field f : profileCls.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) || f.getType() != int.class) continue;
            if (isUnobfuscatedProfileRowFieldName(f.getName())) {
                f.setAccessible(true);
                list.add(f);
            }
        }
        return list.toArray(new Field[0]);
    }

    static boolean isUnobfuscatedProfileRowFieldName(String name) {
        if (name == null || name.isEmpty() || "rowCount".equals(name)) return false;
        if (name.endsWith("Row") || name.endsWith("Row2") || name.endsWith("RowEmpty")) return true;
        if ("helpSectionCell".equals(name)
                || "botPermissionsHeader".equals(name)
                || "botPermissionsDivider".equals(name)) {
            return true;
        }
        return name.startsWith("botPermission") && !name.endsWith("ReqId");
    }

    private static Field[] resolveRowFields(Class<?> profileCls, String csv) {
        if (csv != null && !csv.isEmpty() && !"rowFields".equals(csv)) {
            List<Field> list = new ArrayList<>();
            for (String name : csv.split(",")) {
                String trimmed = name.trim();
                if (trimmed.isEmpty()) continue;
                Field f = ReflectHelper.findFieldIfExists(profileCls, trimmed);
                if (f != null && f.getType() == int.class) {
                    f.setAccessible(true);
                    list.add(f);
                }
            }
            if (!list.isEmpty()) {
                return list.toArray(new Field[0]);
            }
        }
        return resolveUnobfuscatedProfileRowFields(profileCls);
    }

    private static Field[] resolveFieldsByCsv(Class<?> cls, String csv) {
        if (csv == null || csv.isEmpty()) return new Field[0];
        List<Field> list = new ArrayList<>();
        for (String name : csv.split(",")) {
            String trimmed = name.trim();
            if (trimmed.isEmpty()) continue;
            Field f = ReflectHelper.findFieldIfExists(cls, trimmed);
            if (f != null) {
                f.setAccessible(true);
                list.add(f);
            }
        }
        return list.toArray(new Field[0]);
    }

    private static Method findMethodByNameAndSuffixParam(Class<?> cls, String name, Class<?> secondParam) {
        if (cls == null || name == null) return null;
        for (Method m : cls.getDeclaredMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (name.equals(m.getName()) && p.length == 2 && p[1] == secondParam) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static Method findSingleRefParamMethod(Class<?> cls, String name, Class<?> retType) {
        if (cls == null || name == null) return null;
        for (Method m : cls.getDeclaredMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (name.equals(m.getName()) && p.length == 1 && !p[0].isPrimitive() && m.getReturnType() == retType) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static InjectedRows getInjectedRows(Object profileObj) {
        if (profileObj == null) return null;
        synchronized (INJECTED_ROWS) {
            return INJECTED_ROWS.get(profileObj);
        }
    }

    private static void setInjectedRows(Object profileObj, InjectedRows rows) {
        if (profileObj == null) return;
        synchronized (INJECTED_ROWS) {
            if (rows == null || !rows.hasAny()) {
                INJECTED_ROWS.remove(profileObj);
            } else {
                INJECTED_ROWS.put(profileObj, rows);
            }
        }
    }

    /**
     * Adjusts injected row positions when another feature (such as HidePhone)
     * removes a row before them in ProfileActivity#updateRowsIds.
     */
    public static void onRowRemoved(Object profileObj, int removedPos) {
        if (profileObj == null || removedPos < 0) return;
        synchronized (INJECTED_ROWS) {
            InjectedRows rows = INJECTED_ROWS.get(profileObj);
            if (rows != null) {
                rows.onRowRemoved(removedPos);
                if (!rows.hasAny()) {
                    INJECTED_ROWS.remove(profileObj);
                }
            }
        }
    }

    /**
     * Self-contained 24dp vector-style calendar drawable (no R$drawable dependency on R8 builds).
     */
    private static final class CalendarIconDrawable extends Drawable {
        private final int sizePx;
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF boxRect = new RectF();

        CalendarIconDrawable(Context ctx, int color) {
            float d = ctx.getResources().getDisplayMetrics().density;
            this.sizePx = Math.round(24f * d);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(1.8f * d);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            strokePaint.setColor(color);

            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(color);
        }

        @Override
        public int getIntrinsicWidth() {
            return sizePx;
        }

        @Override
        public int getIntrinsicHeight() {
            return sizePx;
        }

        @Override
        public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float w = b.width();
            float h = b.height();
            float l = b.left;
            float t = b.top;

            // Outer rounded box
            boxRect.set(l + w * 0.16f, t + h * 0.22f, l + w * 0.84f, t + h * 0.85f);
            canvas.drawRoundRect(boxRect, w * 0.10f, h * 0.10f, strokePaint);

            // Header divider line
            canvas.drawLine(boxRect.left, t + h * 0.42f, boxRect.right, t + h * 0.42f, strokePaint);

            // Top calendar binding rings
            canvas.drawLine(l + w * 0.34f, t + h * 0.13f, l + w * 0.34f, t + h * 0.27f, strokePaint);
            canvas.drawLine(l + w * 0.66f, t + h * 0.13f, l + w * 0.66f, t + h * 0.27f, strokePaint);

            // Day dots inside body
            float r = w * 0.055f;
            float c1 = l + w * 0.34f;
            float c2 = l + w * 0.50f;
            float c3 = l + w * 0.66f;
            float r1 = t + h * 0.56f;
            float r2 = t + h * 0.71f;
            canvas.drawCircle(c1, r1, r, fillPaint);
            canvas.drawCircle(c2, r1, r, fillPaint);
            canvas.drawCircle(c3, r1, r, fillPaint);
            canvas.drawCircle(c1, r2, r, fillPaint);
            canvas.drawCircle(c2, r2, r, fillPaint);
        }

        @Override
        public void setAlpha(int alpha) {
            strokePaint.setAlpha(alpha);
            fillPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            strokePaint.setColorFilter(colorFilter);
            fillPaint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * Self-contained 24dp expand/collapse chevron drawable (no R$drawable dependency on R8 builds).
     */
    private static final class ChevronIconDrawable extends Drawable {
        private final int sizePx;
        private final boolean expanded;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        ChevronIconDrawable(Context ctx, int color, boolean expanded) {
            float d = ctx.getResources().getDisplayMetrics().density;
            this.sizePx = Math.round(24f * d);
            this.expanded = expanded;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.9f * d);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(color);
        }

        @Override
        public int getIntrinsicWidth() {
            return sizePx;
        }

        @Override
        public int getIntrinsicHeight() {
            return sizePx;
        }

        @Override
        public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float w = b.width();
            float h = b.height();
            float cx = b.left + w * 0.50f;
            float halfSpan = w * 0.23f;
            float yTop = b.top + h * 0.40f;
            float yBot = b.top + h * 0.62f;
            path.reset();
            if (expanded) {
                path.moveTo(cx - halfSpan, yBot);
                path.lineTo(cx, yTop);
                path.lineTo(cx + halfSpan, yBot);
            } else {
                path.moveTo(cx - halfSpan, yTop);
                path.lineTo(cx, yBot);
                path.lineTo(cx + halfSpan, yTop);
            }
            canvas.drawPath(path, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * Self-contained 24dp info-circle drawable for unavailable metadata hints.
     */
    private static final class InfoIconDrawable extends Drawable {
        private final int sizePx;
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        InfoIconDrawable(Context ctx, int color) {
            float d = ctx.getResources().getDisplayMetrics().density;
            this.sizePx = Math.round(24f * d);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(1.7f * d);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setColor(color);

            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(color);
        }

        @Override
        public int getIntrinsicWidth() {
            return sizePx;
        }

        @Override
        public int getIntrinsicHeight() {
            return sizePx;
        }

        @Override
        public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float w = b.width();
            float h = b.height();
            float cx = b.left + w * 0.50f;
            float cy = b.top + h * 0.50f;
            float r = Math.min(w, h) * 0.34f;
            canvas.drawCircle(cx, cy, r, strokePaint);
            canvas.drawCircle(cx, cy - r * 0.36f, Math.min(w, h) * 0.048f, fillPaint);
            canvas.drawLine(cx, cy - r * 0.04f, cx, cy + r * 0.44f, strokePaint);
        }

        @Override
        public void setAlpha(int alpha) {
            strokePaint.setAlpha(alpha);
            fillPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            strokePaint.setColorFilter(colorFilter);
            fillPaint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * Dark rounded tooltip bubble with an upward triangle caret aligned to the calendar icon.
     */
    private static final class TooltipBackgroundDrawable extends Drawable {
        private final float density;
        private final float caretX;
        private final int caretH;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path combinedPath = new Path();
        private final Path triPath = new Path();
        private final RectF rect = new RectF();

        TooltipBackgroundDrawable(float density, float caretX, int caretH) {
            this.density = density;
            this.caretX = caretX;
            this.caretH = caretH;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xEB232B33);
        }

        @Override
        protected void onBoundsChange(android.graphics.Rect b) {
            super.onBoundsChange(b);
            combinedPath.reset();
            if (b == null || b.isEmpty()) return;
            float r = 10f * density;
            float halfW = 7f * density;
            rect.set(b.left, b.top + caretH, b.right, b.bottom);

            combinedPath.addRoundRect(rect, r, r, Path.Direction.CW);

            triPath.reset();
            triPath.moveTo(b.left + caretX - halfW, b.top + caretH + 1f);
            triPath.lineTo(b.left + caretX, b.top);
            triPath.lineTo(b.left + caretX + halfW, b.top + caretH + 1f);
            triPath.close();

            combinedPath.op(triPath, Path.Op.UNION);
        }

        @Override
        public void draw(Canvas canvas) {
            if (!combinedPath.isEmpty()) {
                canvas.drawPath(combinedPath, paint);
            }
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
