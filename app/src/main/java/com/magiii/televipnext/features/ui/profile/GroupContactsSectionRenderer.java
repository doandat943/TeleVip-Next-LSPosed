package com.magiii.televipnext.features.ui.profile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Renders dedicated {@code "Contacts · N"} and {@code "Other Members"} section cards inside
 * {@code SharedMediaLayout$MembersAdapter} using lightweight native adapter row types plus
 * Telegram 12's {@code TAG_NOT_SECTION} marker on the separator row so {@code SectionsItemDecoration}
 * splits contacts and non-contacts into two separate rounded cards with zero layout thrash.
 */
public final class GroupContactsSectionRenderer {

    static final int VIEW_TYPE_SECTION_HEADER = 71001;
    static final int VIEW_TYPE_SECTION_GAP = 71002;
    static final int TAG_NOT_SECTION = 0xFFFF7F00; // -33024 (RecyclerListView.TAG_NOT_SECTION)

    static final int HEADER_MIN_HEIGHT_DP = 36;
    static final int CARD_GAP_HEIGHT_DP = 12;
    private static final int HEADER_SIDE_PADDING_DP = 20;
    private static final int HEADER_TOP_PADDING_DP = 12;
    private static final int HEADER_BOTTOM_PADDING_DP = 4;
    private static final float HEADER_TEXT_SIZE_SP = 14f;

    private static final int TAG_SYNTHETIC_ROW = 0x5456_4348;
    private static final int TAG_MEMBER_INDEX = 0x5456_4349;
    private static final int TAG_HID_DIVIDER = 0x5456_434A;

    private static final String CLS_MEMBERS_ADAPTER =
            "org.telegram.ui.Components.SharedMediaLayout$MembersAdapter";
    private static final String CLS_MEMBERS_CLICK =
            "org.telegram.ui.Components.SharedMediaLayout$MembersClickListener";
    private static final String CLS_MEMBERS_LONG_CLICK =
            "org.telegram.ui.Components.SharedMediaLayout$MembersLongClickListener";

    enum RowKind {
        CONTACTS_HEADER,
        OTHER_MEMBERS_HEADER,
        SECTION_GAP,
        MEMBER
    }

    static final class RowSlot {
        final RowKind kind;
        final int memberIndex;
        final boolean hideDividerAfter;

        private RowSlot(RowKind kind, int memberIndex, boolean hideDividerAfter) {
            this.kind = kind;
            this.memberIndex = memberIndex;
            this.hideDividerAfter = hideDividerAfter;
        }
    }

    static final class SectionLayout {
        final int contactCount;
        final int totalCount;
        final boolean hasOthers;
        final int adapterItemCount;

        private SectionLayout(int contactCount, int totalCount) {
            this.contactCount = contactCount;
            this.totalCount = totalCount;
            this.hasOthers = contactCount < totalCount;
            this.adapterItemCount = this.hasOthers ? totalCount + 3 : totalCount + 1;
        }

        static SectionLayout of(boolean enabled, int contactCount, int totalCount) {
            if (!enabled || contactCount <= 0 || totalCount <= 0) {
                return null;
            }
            int clamped = Math.min(contactCount, totalCount);
            return new SectionLayout(clamped, totalCount);
        }

        RowSlot classify(int adapterPos) {
            if (adapterPos < 0 || adapterPos >= adapterItemCount) {
                return null;
            }
            if (adapterPos == 0) {
                return new RowSlot(RowKind.CONTACTS_HEADER, -1, false);
            }
            if (adapterPos <= contactCount) {
                int memberIndex = adapterPos - 1;
                boolean hideDivider = hasOthers && adapterPos == contactCount;
                return new RowSlot(RowKind.MEMBER, memberIndex, hideDivider);
            }
            if (hasOthers) {
                if (adapterPos == contactCount + 1) {
                    return new RowSlot(RowKind.SECTION_GAP, -1, false);
                }
                if (adapterPos == contactCount + 2) {
                    return new RowSlot(RowKind.OTHER_MEMBERS_HEADER, -1, false);
                }
                return new RowSlot(RowKind.MEMBER, adapterPos - 3, false);
            }
            return null;
        }

        int adapterPosToMemberIndex(int adapterPos) {
            RowSlot slot = classify(adapterPos);
            return slot != null ? slot.memberIndex : -1;
        }
    }

    static final class SectionCounts {
        final int contactCount;
        final int totalCount;

        SectionCounts(int contactCount, int totalCount) {
            this.contactCount = contactCount;
            this.totalCount = totalCount;
        }
    }

    private static final class SectionHeaderView extends FrameLayout {
        private final TextView titleView;

        SectionHeaderView(Context context) {
            super(context);
            setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            setMinimumHeight(AndroidHelpers.dp(context, HEADER_MIN_HEIGHT_DP));
            setBackgroundColor(0);

            titleView = new TextView(context);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, HEADER_TEXT_SIZE_SP);
            titleView.setTypeface(getMediumTypeface());
            titleView.setSingleLine(true);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            titleView.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            titleView.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            int side = AndroidHelpers.dp(context, HEADER_SIDE_PADDING_DP);
            int top = AndroidHelpers.dp(context, HEADER_TOP_PADDING_DP);
            int bottom = AndroidHelpers.dp(context, HEADER_BOTTOM_PADDING_DP);
            titleView.setPaddingRelative(side, top, side, bottom);
            addView(titleView, new LayoutParams(
                    LayoutParams.MATCH_PARENT,
                    LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER_VERTICAL));
        }

        void bind(String title, boolean accent) {
            UiDesign.Palette palette = UiDesign.Palette.of(Theme.isLight());
            titleView.setText(title);
            titleView.setTextColor(accent ? palette.accentBlue : palette.textSecondary);
        }
    }

    private static final class SectionGapView extends View {
        private final int gapHeightPx;
        private final int insetThresholdPx;
        private final float hairlineStroke;
        private Paint gapPaint;
        private Paint linePaint;

        SectionGapView(Context context) {
            super(context);
            this.gapHeightPx = AndroidHelpers.dp(context, CARD_GAP_HEIGHT_DP);
            this.insetThresholdPx = AndroidHelpers.dp(context, 4);
            this.hairlineStroke = Math.max(1f, context.getResources().getDisplayMetrics().density * 0.5f);
            setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    this.gapHeightPx));
            setTag(TAG_NOT_SECTION);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), gapHeightPx);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (isParentUsingSectionCards()) {
                return;
            }
            if (gapPaint == null) {
                gapPaint = new Paint();
                gapPaint.setStyle(Paint.Style.FILL);
                linePaint = new Paint();
                linePaint.setStyle(Paint.Style.STROKE);
            }
            boolean light = Theme.isLight();
            UiDesign.Palette palette = UiDesign.Palette.of(light);
            int w = getWidth();
            int h = getHeight();
            gapPaint.setColor(light ? 0x10000000 : 0x30000000);
            canvas.drawRect(0f, 0f, w, h, gapPaint);

            linePaint.setStrokeWidth(hairlineStroke);
            linePaint.setColor(scaleAlpha(palette.divider, 0.7f));
            canvas.drawLine(0f, hairlineStroke * 0.5f, w, hairlineStroke * 0.5f, linePaint);
            canvas.drawLine(0f, h - hairlineStroke * 0.5f, w, h - hairlineStroke * 0.5f, linePaint);
        }

        private boolean isParentUsingSectionCards() {
            ViewParent vp = getParent();
            if (!(vp instanceof ViewGroup)) return false;
            ViewGroup vg = (ViewGroup) vp;
            int n = vg.getChildCount();
            for (int i = 0; i < n; i++) {
                View child = vg.getChildAt(i);
                if (child != this && child.getLeft() > insetThresholdPx) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final Map<Object, SectionCounts> COUNTS_BY_CHAT_INFO =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<Boolean> PENDING_HIDE_DIVIDER = new ThreadLocal<>();

    private static volatile boolean hooksInitialized = false;
    private static volatile boolean sectionsActive = false;
    private static volatile Field membersAdapterChatInfoField;
    private static volatile Field cachedHolderItemViewField;
    private static volatile Typeface cachedMediumTypeface;
    private static int clickViewIdx = -1;
    private static int clickPosIdx = -1;
    private static int longViewIdx = -1;
    private static int longPosIdx = -1;

    private GroupContactsSectionRenderer() {}

    // -------------------------------------------------------------------------
    // Shared state updated by GroupContactsFirst
    // -------------------------------------------------------------------------

    /**
     * Records contact/total counts for {@code chatInfo}.
     *
     * @return {@code true} iff counts were previously absent or {@code contactCount} changed.
     */
    static boolean recordSectionCounts(Object chatInfo, int contactCount, int totalCount) {
        if (chatInfo == null) return false;
        int safeContacts = Math.max(0, contactCount);
        int safeTotal = Math.max(0, totalCount);
        if (safeContacts > safeTotal) {
            safeContacts = safeTotal;
        }
        SectionCounts prev = COUNTS_BY_CHAT_INFO.put(chatInfo, new SectionCounts(safeContacts, safeTotal));
        return prev == null || prev.contactCount != safeContacts;
    }

    static SectionCounts getSectionCounts(Object chatInfo) {
        if (chatInfo == null) return null;
        return COUNTS_BY_CHAT_INFO.get(chatInfo);
    }

    // -------------------------------------------------------------------------
    // All-or-nothing adapter + click hook installation
    // -------------------------------------------------------------------------

    static void initSectionHooks() {
        if (hooksInitialized) return;
        synchronized (GroupContactsSectionRenderer.class) {
            if (hooksInitialized) return;
            hooksInitialized = true;
            try {
                Class<?> adapterCls = ClassLoad.getClass(CLS_MEMBERS_ADAPTER, Utils.classLoader, false);
                Class<?> clickCls = ClassLoad.getClass(CLS_MEMBERS_CLICK, Utils.classLoader, false);
                Class<?> longCls = ClassLoad.getClass(CLS_MEMBERS_LONG_CLICK, Utils.classLoader, false);
                if (adapterCls == null || clickCls == null || longCls == null) return;

                Field chatInfoFld = resolveMembersAdapterChatInfoField(adapterCls);
                Method getCountM = findCountMethod(adapterCls,
                        Obfuscate.getMethodName("SharedMediaLayout$MembersAdapter", "getItemCount"));
                Method getTypeM = findViewTypeMethod(adapterCls,
                        Obfuscate.getMethodName("SharedMediaLayout$MembersAdapter", "getItemViewType"));
                Method createVhM = findCreateViewHolderMethod(adapterCls,
                        Obfuscate.getMethodName("SharedMediaLayout$MembersAdapter", "onCreateViewHolder"));
                Method bindVhM = findBindViewHolderMethod(adapterCls,
                        Obfuscate.getMethodName("SharedMediaLayout$MembersAdapter", "onBindViewHolder"));
                Method isEnabledM = findIsEnabledMethod(adapterCls,
                        Obfuscate.getMethodName("SharedMediaLayout$MembersAdapter", "isEnabled"));
                Method clickM = findListenerMethod(clickCls,
                        Obfuscate.getMethodName("SharedMediaLayout$MembersClickListener", "onItemClick"),
                        void.class);
                Method longM = findListenerMethod(longCls,
                        Obfuscate.getMethodName("SharedMediaLayout$MembersLongClickListener", "onItemLongClick"),
                        boolean.class);

                if (chatInfoFld == null || getCountM == null || getTypeM == null
                        || createVhM == null || bindVhM == null || clickM == null || longM == null) {
                    return;
                }

                int[] clickIdx = findViewAndPosArgIndices(clickM.getParameterTypes());
                int[] longIdx = findViewAndPosArgIndices(longM.getParameterTypes());
                if (clickIdx == null || longIdx == null) {
                    return;
                }

                membersAdapterChatInfoField = chatInfoFld;
                clickViewIdx = clickIdx[0];
                clickPosIdx = clickIdx[1];
                longViewIdx = longIdx[0];
                longPosIdx = longIdx[1];

                installAdapterHooks(getCountM, getTypeM, createVhM, bindVhM, isEnabledM);
                installClickHooks(clickM, longM);
                sectionsActive = true;
            } catch (Throwable t) {
                sectionsActive = false;
                Logger.e(t);
            }
        }
    }

    private static void installAdapterHooks(
            Method getCountM,
            Method getTypeM,
            Method createVhM,
            Method bindVhM,
            Method isEnabledM) {
        HMethod.hookMethod(getCountM, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (!sectionsActive || !GroupContactsFirst.isEnabled() || param.hasThrowable()) return;
                Object res = param.getResult();
                if (!(res instanceof Integer)) return;
                int origCount = (Integer) res;
                SectionLayout layout = resolveActiveLayout(param.thisObject, origCount);
                if (layout != null) {
                    param.setResult(layout.adapterItemCount);
                }
            }
        });

        HMethod.hookMethod(getTypeM, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!sectionsActive || !GroupContactsFirst.isEnabled()) return;
                if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof Integer)) return;
                SectionLayout layout = resolveActiveLayout(param.thisObject, -1);
                if (layout == null) return;
                int pos = (Integer) param.args[0];
                RowSlot slot = layout.classify(pos);
                if (slot == null) return;
                if (slot.kind == RowKind.CONTACTS_HEADER || slot.kind == RowKind.OTHER_MEMBERS_HEADER) {
                    param.setResult(VIEW_TYPE_SECTION_HEADER);
                } else if (slot.kind == RowKind.SECTION_GAP) {
                    param.setResult(VIEW_TYPE_SECTION_GAP);
                } else {
                    param.args[0] = slot.memberIndex;
                }
            }
        });

        HMethod.hookMethod(createVhM, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (!sectionsActive || param.hasThrowable()) return;
                if (param.args == null || param.args.length < 2 || !(param.args[1] instanceof Integer)) return;
                int viewType = (Integer) param.args[1];
                if (viewType != VIEW_TYPE_SECTION_HEADER && viewType != VIEW_TYPE_SECTION_GAP) return;
                Object holder = param.getResult();
                if (holder == null) return;

                try {
                    Field itemViewField = resolveHolderItemViewField(holder);
                    if (itemViewField == null) return;
                    View oldView = (View) itemViewField.get(holder);
                    Context ctx = param.args[0] instanceof ViewGroup
                            ? ((ViewGroup) param.args[0]).getContext()
                            : (oldView != null ? oldView.getContext() : null);
                    if (ctx == null) return;

                    View customView = (viewType == VIEW_TYPE_SECTION_HEADER)
                            ? new SectionHeaderView(ctx)
                            : new SectionGapView(ctx);
                    ViewGroup.LayoutParams lp = oldView != null ? oldView.getLayoutParams() : null;
                    if (lp != null) {
                        lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                        lp.height = (viewType == VIEW_TYPE_SECTION_GAP)
                                ? AndroidHelpers.dp(ctx, CARD_GAP_HEIGHT_DP)
                                : ViewGroup.LayoutParams.WRAP_CONTENT;
                        customView.setLayoutParams(lp);
                    }
                    itemViewField.set(holder, customView);
                    if (itemViewField.get(holder) != customView) {
                        sectionsActive = false;
                        Logger.w("GroupContactsSectionRenderer: ViewHolder.itemView swap did not stick; disabling sections");
                    }
                } catch (Throwable t) {
                    sectionsActive = false;
                    Logger.e(t);
                }
            }
        });

        if (isEnabledM != null) {
            HMethod.hookMethod(isEnabledM, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!sectionsActive || param.args == null || param.args.length < 1) return;
                    View itemView = extractHolderItemView(param.args[0]);
                    if (itemView != null && Boolean.TRUE.equals(itemView.getTag(TAG_SYNTHETIC_ROW))) {
                        param.setResult(Boolean.FALSE);
                    }
                }
            });
        }

        HMethod.hookMethod(bindVhM, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                PENDING_HIDE_DIVIDER.remove();
                if (!sectionsActive || param.args == null || param.args.length < 2) return;
                if (!(param.args[1] instanceof Integer)) return;
                View itemView = extractHolderItemView(param.args[0]);
                if (itemView == null) return;

                SectionLayout layout = resolveActiveLayout(param.thisObject, -1);
                if (layout == null) {
                    clearMemberTagsAndDivider(itemView);
                    return;
                }

                int pos = (Integer) param.args[1];
                RowSlot slot = layout.classify(pos);
                if (slot == null) {
                    clearMemberTagsAndDivider(itemView);
                    return;
                }

                if (slot.kind == RowKind.CONTACTS_HEADER || slot.kind == RowKind.OTHER_MEMBERS_HEADER) {
                    itemView.setTag(TAG_SYNTHETIC_ROW, Boolean.TRUE);
                    itemView.setTag(TAG_MEMBER_INDEX, null);
                    if (itemView instanceof SectionHeaderView) {
                        boolean accent = slot.kind == RowKind.CONTACTS_HEADER;
                        ((SectionHeaderView) itemView).bind(
                                formatHeaderTitle(slot.kind, layout.contactCount), accent);
                    }
                    param.setResult(null);
                    return;
                }

                if (slot.kind == RowKind.SECTION_GAP) {
                    itemView.setTag(TAG_SYNTHETIC_ROW, Boolean.TRUE);
                    itemView.setTag(TAG_MEMBER_INDEX, null);
                    itemView.invalidate();
                    param.setResult(null);
                    return;
                }

                restoreDividerIfHidden(itemView);
                itemView.setTag(TAG_SYNTHETIC_ROW, null);
                itemView.setTag(TAG_MEMBER_INDEX, slot.memberIndex);
                param.args[1] = slot.memberIndex;
                if (slot.hideDividerAfter) {
                    PENDING_HIDE_DIVIDER.set(Boolean.TRUE);
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                Boolean hide = PENDING_HIDE_DIVIDER.get();
                if (hide == null) return;
                PENDING_HIDE_DIVIDER.remove();
                if (!Boolean.TRUE.equals(hide) || param.hasThrowable()) return;
                if (param.args == null || param.args.length < 1) return;
                View itemView = extractHolderItemView(param.args[0]);
                if (itemView != null) {
                    itemView.setWillNotDraw(true);
                    itemView.setTag(TAG_HID_DIVIDER, Boolean.TRUE);
                }
            }
        });
    }

    private static void installClickHooks(Method clickM, Method longM) {
        HMethod.hookMethod(clickM, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!sectionsActive || !GroupContactsFirst.isEnabled()) return;
                if (param.args == null || clickViewIdx >= param.args.length || clickPosIdx >= param.args.length) {
                    return;
                }
                Object viewObj = param.args[clickViewIdx];
                if (!(viewObj instanceof View)) return;
                View view = (View) viewObj;
                if (Boolean.TRUE.equals(view.getTag(TAG_SYNTHETIC_ROW))) {
                    param.setResult(null);
                    return;
                }
                Object mappedPos = view.getTag(TAG_MEMBER_INDEX);
                if (mappedPos instanceof Integer) {
                    param.args[clickPosIdx] = mappedPos;
                }
            }
        });

        HMethod.hookMethod(longM, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!sectionsActive || !GroupContactsFirst.isEnabled()) return;
                if (param.args == null || longViewIdx >= param.args.length || longPosIdx >= param.args.length) {
                    return;
                }
                Object viewObj = param.args[longViewIdx];
                if (!(viewObj instanceof View)) return;
                View view = (View) viewObj;
                if (Boolean.TRUE.equals(view.getTag(TAG_SYNTHETIC_ROW))) {
                    param.setResult(Boolean.FALSE);
                    return;
                }
                Object mappedPos = view.getTag(TAG_MEMBER_INDEX);
                if (mappedPos instanceof Integer) {
                    param.args[longPosIdx] = mappedPos;
                }
            }
        });
    }

    private static SectionLayout resolveActiveLayout(Object adapter, int fallbackTotal) {
        if (!GroupContactsFirst.isEnabled()) return null;
        Object chatInfo = readFieldObject(adapter, membersAdapterChatInfoField);
        if (chatInfo == null) return null;
        List<Object> participants = GroupContactsFirst.extractParticipantsList(chatInfo);
        if (participants == null || participants.isEmpty()) return null;
        SectionCounts counts = getSectionCounts(chatInfo);
        if (counts == null || counts.contactCount <= 0) return null;
        int total = fallbackTotal > 0 ? Math.min(fallbackTotal, participants.size()) : participants.size();
        return SectionLayout.of(true, counts.contactCount, total);
    }

    private static void clearMemberTagsAndDivider(View itemView) {
        itemView.setTag(TAG_SYNTHETIC_ROW, null);
        itemView.setTag(TAG_MEMBER_INDEX, null);
        restoreDividerIfHidden(itemView);
    }

    private static void restoreDividerIfHidden(View itemView) {
        if (Boolean.TRUE.equals(itemView.getTag(TAG_HID_DIVIDER))) {
            itemView.setTag(TAG_HID_DIVIDER, null);
            itemView.setWillNotDraw(false);
        }
    }

    private static Typeface getMediumTypeface() {
        Typeface tf = cachedMediumTypeface;
        if (tf == null) {
            tf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            cachedMediumTypeface = tf;
        }
        return tf;
    }

    private static int scaleAlpha(int color, float factor) {
        int a = (color >>> 24) & 0xFF;
        int scaled = Math.max(0, Math.min(255, Math.round(a * factor)));
        return (color & 0x00FFFFFF) | (scaled << 24);
    }

    private static String formatHeaderTitle(RowKind kind, int contactCount) {
        if (kind == RowKind.CONTACTS_HEADER) {
            String tpl = Translator.get(Keys.GroupContactsSectionCount);
            if (tpl == null || tpl.isEmpty()) {
                return "Contacts · " + contactCount;
            }
            try {
                return String.format(Locale.getDefault(), tpl, contactCount);
            } catch (Throwable ignored) {
                return tpl.replace("%d", String.valueOf(contactCount));
            }
        }
        String label = Translator.get(Keys.GroupOtherMembersSection);
        return (label == null || label.isEmpty()) ? "Other Members" : label;
    }

    // -------------------------------------------------------------------------
    // Reflection helpers
    // -------------------------------------------------------------------------

    static int[] findViewAndPosArgIndices(Class<?>[] pt) {
        if (pt == null || pt.length < 2) return null;
        int viewIdx = -1;
        for (int i = 0; i < pt.length; i++) {
            if (pt[i] == View.class) {
                viewIdx = i;
                break;
            }
        }
        if (viewIdx < 0) return null;
        if (viewIdx + 1 < pt.length && pt[viewIdx + 1] == int.class) {
            return new int[]{viewIdx, viewIdx + 1};
        }
        if (viewIdx - 1 >= 0 && pt[viewIdx - 1] == int.class) {
            return new int[]{viewIdx, viewIdx - 1};
        }
        return null;
    }

    private static Method findCountMethod(Class<?> cls, String mapped) {
        Method fallback = null;
        for (Method m : cls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != int.class
                    || m.getParameterTypes().length != 0) {
                continue;
            }
            if (mapped != null && mapped.equals(m.getName())) {
                m.setAccessible(true);
                return m;
            }
            if ("getItemCount".equals(m.getName()) || fallback == null) {
                m.setAccessible(true);
                fallback = m;
            }
        }
        return fallback;
    }

    private static Method findViewTypeMethod(Class<?> cls, String mapped) {
        Method fallback = null;
        for (Method m : cls.getDeclaredMethods()) {
            Class<?>[] pt = m.getParameterTypes();
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != int.class
                    || pt.length != 1 || pt[0] != int.class) {
                continue;
            }
            if (mapped != null && mapped.equals(m.getName())) {
                m.setAccessible(true);
                return m;
            }
            if ("getItemViewType".equals(m.getName()) || fallback == null) {
                m.setAccessible(true);
                fallback = m;
            }
        }
        return fallback;
    }

    private static Method findCreateViewHolderMethod(Class<?> cls, String mapped) {
        Method fallback = null;
        for (Method m : cls.getDeclaredMethods()) {
            Class<?>[] pt = m.getParameterTypes();
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType().isPrimitive()
                    || pt.length != 2 || pt[0] != ViewGroup.class || pt[1] != int.class) {
                continue;
            }
            if (mapped != null && mapped.equals(m.getName())) {
                m.setAccessible(true);
                return m;
            }
            if ("onCreateViewHolder".equals(m.getName()) || fallback == null) {
                m.setAccessible(true);
                fallback = m;
            }
        }
        return fallback;
    }

    private static Method findBindViewHolderMethod(Class<?> cls, String mapped) {
        Method fallback = null;
        for (Method m : cls.getDeclaredMethods()) {
            Class<?>[] pt = m.getParameterTypes();
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class
                    || pt.length != 2 || pt[0].isPrimitive() || pt[1] != int.class) {
                continue;
            }
            if (mapped != null && mapped.equals(m.getName())) {
                m.setAccessible(true);
                return m;
            }
            if ("onBindViewHolder".equals(m.getName()) || fallback == null) {
                m.setAccessible(true);
                fallback = m;
            }
        }
        return fallback;
    }

    private static Method findIsEnabledMethod(Class<?> cls, String mapped) {
        Method fallback = null;
        for (Method m : cls.getDeclaredMethods()) {
            Class<?>[] pt = m.getParameterTypes();
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != boolean.class
                    || pt.length != 1 || pt[0].isPrimitive()) {
                continue;
            }
            if (mapped != null && mapped.equals(m.getName())) {
                m.setAccessible(true);
                return m;
            }
            if ("isEnabled".equals(m.getName()) || fallback == null) {
                m.setAccessible(true);
                fallback = m;
            }
        }
        return fallback;
    }

    private static Method findListenerMethod(Class<?> cls, String mapped, Class<?> returnType) {
        Method fallback = null;
        for (Method m : cls.getDeclaredMethods()) {
            if (m.getReturnType() != returnType) continue;
            if (findViewAndPosArgIndices(m.getParameterTypes()) == null) continue;
            if (mapped != null && mapped.equals(m.getName())) {
                m.setAccessible(true);
                return m;
            }
            if (fallback == null) {
                m.setAccessible(true);
                fallback = m;
            }
        }
        return fallback;
    }

    private static Field resolveMembersAdapterChatInfoField(Class<?> adapterCls) {
        String mapped = Obfuscate.getFieldName("SharedMediaLayout$MembersAdapter", "chatInfo");
        if (mapped != null && !mapped.isEmpty()) {
            Field f = ReflectHelper.findFieldIfExists(adapterCls, mapped);
            if (f != null) {
                f.setAccessible(true);
                return f;
            }
        }
        Class<?> chatFullCls = ClassLoad.getClass(ClassNames.TLRPC_CHAT_FULL, Utils.classLoader, false);
        if (chatFullCls != null) {
            for (Field f : adapterCls.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && chatFullCls.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    return f;
                }
            }
        }
        return ReflectHelper.findFieldIfExists(adapterCls, "chatInfo");
    }

    private static Field resolveHolderItemViewField(Object holder) {
        if (holder == null) return null;
        Field f = cachedHolderItemViewField;
        if (f != null) return f;
        for (Class<?> cur = holder.getClass(); cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Field cand : cur.getDeclaredFields()) {
                if (!Modifier.isStatic(cand.getModifiers()) && cand.getType() == View.class) {
                    cand.setAccessible(true);
                    cachedHolderItemViewField = cand;
                    return cand;
                }
            }
        }
        return null;
    }

    private static Object readFieldObject(Object target, Field field) {
        if (target == null || field == null) return null;
        try {
            return field.get(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static View extractHolderItemView(Object holder) {
        Field f = resolveHolderItemViewField(holder);
        if (f == null) return null;
        try {
            return (View) f.get(holder);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
