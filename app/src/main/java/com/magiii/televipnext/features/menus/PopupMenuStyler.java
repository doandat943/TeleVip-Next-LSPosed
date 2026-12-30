package com.magiii.televipnext.features.menus;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.text.Spanned;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.design.components.GhostDrawable;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Enforces native visual dividers ("vách ngăn"), canonical ordering (TeleVip Hub entry always last),
 * and distinct multi-tool Hub affordance (2x2 grid icon + item count subtext + right chevron) across
 * Telegram popup menus.
 */
public final class PopupMenuStyler {

    public static final String HUB_BRAND_TITLE = "TeleVip Next";
    public static final int ID_TELEVIP_MENU_DIVIDER = -127;

    private static final int HUB_ITEM_HEIGHT_DP = 56;
    private static final int RIGHT_TEXT_MARGIN_DP = 32;
    private static final int ICON_GUTTER_PADDING_DP = 43;

    /** Span marker placed on the first TeleVip item in {@code fillMessageMenu} when a divider should precede it. */
    public static final class DividerBeforeMarker {}

    /** Span marker placed on the TeleVip Hub item in {@code fillMessageMenu} to carry live count subtext. */
    public static final class HubItemMarker {
        public final String subtext;

        public HubItemMarker(String subtext) {
            this.subtext = subtext;
        }
    }

    private static final class RegisteredMenu {
        final Supplier<List<Integer>> canonicalTeleVipIdsSupplier;
        final int hubId;
        final Runnable preSyncCallback;
        final Supplier<String> hubSubtextSupplier;
        final Consumer<LinearLayout> unifiedSyncCallback;

        RegisteredMenu(
                Supplier<List<Integer>> canonicalTeleVipIdsSupplier,
                int hubId,
                Runnable preSyncCallback,
                Supplier<String> hubSubtextSupplier,
                Consumer<LinearLayout> unifiedSyncCallback) {
            this.canonicalTeleVipIdsSupplier = canonicalTeleVipIdsSupplier;
            this.hubId = hubId;
            this.preSyncCallback = preSyncCallback;
            this.hubSubtextSupplier = hubSubtextSupplier;
            this.unifiedSyncCallback = unifiedSyncCallback;
        }

        List<Integer> resolveCanonicalIds() {
            if (canonicalTeleVipIdsSupplier == null) return Collections.emptyList();
            List<Integer> list = canonicalTeleVipIdsSupplier.get();
            return list != null ? list : Collections.emptyList();
        }
    }

    private static volatile boolean actionBarHookInstalled = false;
    private static volatile boolean messageLayoutHookInstalled = false;

    private static final Map<Object, RegisteredMenu> REGISTERED_MENUS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<View> DECORATED_HUB_VIEWS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private static final ConcurrentHashMap<Class<?>, Field> POPUP_LINEAR_FIELDS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> MENUITEM_POPUP_FIELDS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> SUBITEM_RP_FIELDS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> ITEM_OPTIONS_LINEAR_FIELDS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> ITEM_OPTIONS_POPUP_FIELDS = new ConcurrentHashMap<>();

    private static volatile Class<?> cachedGapViewClass;
    private static volatile Constructor<?> cachedGapViewCtor;
    private static volatile Class<?> cachedPopupLayoutClass;

    static final class SubItemMethods {
        final Method setText;
        final Method setIcon;
        final Method setTextAndIcon3;
        final Method setRightIcon;
        final Method getRightIcon;
        final Method setSubtext;
        final Method getSubtextView;
        final Method setItemHeight;
        final Method getTextView;
        final Method getImageView;
        final Method getIconResId;

        SubItemMethods(
                Method setText,
                Method setIcon,
                Method setTextAndIcon3,
                Method setRightIcon,
                Method getRightIcon,
                Method setSubtext,
                Method getSubtextView,
                Method setItemHeight,
                Method getTextView,
                Method getImageView,
                Method getIconResId) {
            this.setText = setText;
            this.setIcon = setIcon;
            this.setTextAndIcon3 = setTextAndIcon3;
            this.setRightIcon = setRightIcon;
            this.getRightIcon = getRightIcon;
            this.setSubtext = setSubtext;
            this.getSubtextView = getSubtextView;
            this.setItemHeight = setItemHeight;
            this.getTextView = getTextView;
            this.getImageView = getImageView;
            this.getIconResId = getIconResId;
        }
    }

    private static final ConcurrentHashMap<Class<?>, SubItemMethods> SUB_ITEM_METHODS =
            new ConcurrentHashMap<>();

    private PopupMenuStyler() {}

    public static void ensureActionBarMenuItemHook() {
        if (actionBarHookInstalled) return;
        synchronized (PopupMenuStyler.class) {
            if (actionBarHookInstalled) return;
            try {
                Class<?> menuItemCls = ClassLoad.getClass(
                        "org.telegram.ui.ActionBar.ActionBarMenuItem", Utils.classLoader, false);
                if (menuItemCls == null) return;
                String addLazyName = Obfuscate.getMethodName("ActionBarMenuItem", "addLazyItems");
                Method addLazyMethod = ReflectHelper.findMethodExactIfExists(menuItemCls, addLazyName);
                if (addLazyMethod == null && !"layoutLazyItems".equals(addLazyName)) {
                    addLazyMethod = ReflectHelper.findMethodExactIfExists(menuItemCls, "layoutLazyItems");
                }
                if (addLazyMethod == null && !"addLazyItems".equals(addLazyName)) {
                    addLazyMethod = ReflectHelper.findMethodExactIfExists(menuItemCls, "addLazyItems");
                }
                if (addLazyMethod == null) return;
                HMethod.hookMethod(addLazyMethod, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        Object rawMenu = param.thisObject;
                        if (rawMenu == null) return;
                        RegisteredMenu reg = REGISTERED_MENUS.get(rawMenu);
                        if (reg != null) {
                            syncActionBarMenuPopupInternal(rawMenu, reg);
                        }
                    }
                });
                actionBarHookInstalled = true;
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    public static void ensureMessagePopupLayoutHook() {
        if (messageLayoutHookInstalled) return;
        synchronized (PopupMenuStyler.class) {
            if (messageLayoutHookInstalled) return;
            try {
                Class<?> layoutCls = resolvePopupLayoutClass();
                if (layoutCls == null) return;
                Method addViewMethod = ReflectHelper.findMethodExactIfExists(layoutCls, "addView", View.class);
                if (addViewMethod == null) return;
                HMethod.hookMethod(addViewMethod, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        try {
                            if (param.thisObject == null || param.args == null || param.args.length < 1
                                    || !(param.args[0] instanceof View)) {
                                return;
                            }
                            View child = (View) param.args[0];
                            if (!hasMarkerSpan(child, DividerBeforeMarker.class)) {
                                return;
                            }
                            LinearLayout container = findPopupLinearLayout(param.thisObject);
                            if (container == null || !hasVisibleChildNeedingGapBefore(container)) {
                                return;
                            }
                            View gap = createNativeGapView(child);
                            if (gap != null) {
                                int gapH = UiSheetComponents.dp(gap.getContext(), 8);
                                container.addView(gap, new LinearLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT, gapH));
                            }
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        try {
                            if (param.args == null || param.args.length < 1 || !(param.args[0] instanceof View)) {
                                return;
                            }
                            View child = (View) param.args[0];
                            HubItemMarker marker = findFirstMarkerSpan(child, HubItemMarker.class);
                            if (marker != null) {
                                decorateHubSubItem(child, HUB_BRAND_TITLE, marker.subtext);
                            }
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                    }
                });
                messageLayoutHookInstalled = true;
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    public static void registerActionBarMenu(
            Object rawMenuItem,
            List<Integer> canonicalTeleVipIds,
            int hubId,
            Runnable preSyncCallback,
            Supplier<String> hubSubtextSupplier) {
        final List<Integer> snapshot = canonicalTeleVipIds != null
                ? Collections.unmodifiableList(new ArrayList<>(canonicalTeleVipIds))
                : Collections.emptyList();
        registerActionBarMenu(rawMenuItem, () -> snapshot, hubId, preSyncCallback, hubSubtextSupplier);
    }

    public static void registerActionBarMenu(
            Object rawMenuItem,
            Supplier<List<Integer>> canonicalTeleVipIdsSupplier,
            int hubId,
            Runnable preSyncCallback,
            Supplier<String> hubSubtextSupplier) {
        if (rawMenuItem == null) return;
        ensureActionBarMenuItemHook();
        RegisteredMenu existing = REGISTERED_MENUS.get(rawMenuItem);
        final Supplier<List<Integer>> resolvedIds;
        if (existing != null && existing.canonicalTeleVipIdsSupplier != null && canonicalTeleVipIdsSupplier != null) {
            final Supplier<List<Integer>> prevIds = existing.canonicalTeleVipIdsSupplier;
            resolvedIds = () -> {
                LinkedHashSet<Integer> merged = new LinkedHashSet<>();
                List<Integer> prev = prevIds.get();
                if (prev != null) merged.addAll(prev);
                List<Integer> next = canonicalTeleVipIdsSupplier.get();
                if (next != null) merged.addAll(next);
                return new ArrayList<>(merged);
            };
        } else {
            resolvedIds = canonicalTeleVipIdsSupplier != null
                    ? canonicalTeleVipIdsSupplier
                    : (existing != null ? existing.canonicalTeleVipIdsSupplier : Collections::emptyList);
        }
        int resolvedHubId = hubId != 0 ? hubId : (existing != null ? existing.hubId : 0);
        Runnable resolvedPreSync;
        if (existing != null && existing.preSyncCallback != null && preSyncCallback != null
                && existing.preSyncCallback != preSyncCallback) {
            Runnable prev = existing.preSyncCallback;
            resolvedPreSync = () -> {
                prev.run();
                preSyncCallback.run();
            };
        } else {
            resolvedPreSync = preSyncCallback != null
                    ? preSyncCallback
                    : (existing != null ? existing.preSyncCallback : null);
        }
        Supplier<String> resolvedSubtext = hubSubtextSupplier != null
                ? hubSubtextSupplier
                : (existing != null ? existing.hubSubtextSupplier : null);

        RegisteredMenu reg = new RegisteredMenu(resolvedIds, resolvedHubId, resolvedPreSync, resolvedSubtext, null);
        REGISTERED_MENUS.put(rawMenuItem, reg);
        if (findExistingPopupLayout(rawMenuItem) != null) {
            syncActionBarMenuPopupInternal(rawMenuItem, reg);
        }
    }

    public static void registerUnifiedActionBarMenu(
            Object rawMenuItem,
            Consumer<LinearLayout> syncCallback) {
        if (rawMenuItem == null || syncCallback == null) return;
        ensureActionBarMenuItemHook();
        RegisteredMenu reg = new RegisteredMenu(null, 0, null, null, syncCallback);
        REGISTERED_MENUS.put(rawMenuItem, reg);
        LinearLayout container = findPopupLinearLayoutFromMenuItem(rawMenuItem);
        if (container != null) {
            try {
                syncCallback.accept(container);
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    static LinearLayout findPopupLinearLayoutFromMenuItem(Object rawMenuItem) {
        Object popupLayout = findExistingPopupLayout(rawMenuItem);
        return popupLayout != null ? findPopupLinearLayout(popupLayout) : null;
    }

    public static LinearLayout findItemOptionsContainer(Object itemOptions) {
        if (itemOptions == null) return null;
        Object direct = extractFieldByType(itemOptions, LinearLayout.class, ITEM_OPTIONS_LINEAR_FIELDS);
        if (direct instanceof LinearLayout) {
            return (LinearLayout) direct;
        }
        Class<?> popupCls = resolvePopupLayoutClass();
        if (popupCls != null) {
            Object popupLayout = extractFieldByType(itemOptions, popupCls, ITEM_OPTIONS_POPUP_FIELDS);
            if (popupLayout != null) {
                return findPopupLinearLayout(popupLayout);
            }
        }
        return null;
    }

    public static void syncActionBarMenuPopup(Object rawMenuItem) {
        if (rawMenuItem == null) return;
        RegisteredMenu reg = REGISTERED_MENUS.get(rawMenuItem);
        if (reg != null) {
            syncActionBarMenuPopupInternal(rawMenuItem, reg);
        }
    }

    private static void syncActionBarMenuPopupInternal(Object rawMenuItem, RegisteredMenu reg) {
        try {
            if (reg.unifiedSyncCallback != null) {
                LinearLayout unifiedContainer = findPopupLinearLayoutFromMenuItem(rawMenuItem);
                if (unifiedContainer != null) {
                    reg.unifiedSyncCallback.accept(unifiedContainer);
                }
                return;
            }
            if (reg.preSyncCallback != null) {
                reg.preSyncCallback.run();
            }
            Object popupLayout = findExistingPopupLayout(rawMenuItem);
            if (popupLayout == null) return;
            LinearLayout container = findPopupLinearLayout(popupLayout);
            if (container == null) return;

            List<Integer> canonicalIds = reg.resolveCanonicalIds();
            boolean hasTeleVipChild = false;
            boolean hasDividerChild = false;
            View hubView = null;
            View dividerView = null;

            int initialCount = container.getChildCount();
            for (int i = 0; i < initialCount; i++) {
                View child = container.getChildAt(i);
                Object tag = child.getTag();
                if (tag instanceof Integer) {
                    int id = (Integer) tag;
                    if (id == ID_TELEVIP_MENU_DIVIDER) {
                        hasDividerChild = true;
                        dividerView = child;
                    } else if (reg.hubId != 0 && id == reg.hubId) {
                        hasTeleVipChild = true;
                        hubView = child;
                    } else if (canonicalIds.contains(id)) {
                        hasTeleVipChild = true;
                    }
                }
            }

            if (hasTeleVipChild && !hasDividerChild) {
                View addedGap = new ActionBarMenuItem(rawMenuItem).addColoredGap(ID_TELEVIP_MENU_DIVIDER);
                if (addedGap != null) {
                    dividerView = addedGap;
                }
            }

            int count = container.getChildCount();
            if (count == 0) return;

            List<PopupMenuOrdering.LayoutEntry> entries = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                View child = container.getChildAt(i);
                Object tag = child.getTag();
                Integer tagId = tag instanceof Integer ? (Integer) tag : null;
                boolean visible = child.getVisibility() == View.VISIBLE;
                boolean gap = isGapView(child);
                if (dividerView == null && tagId != null && tagId == ID_TELEVIP_MENU_DIVIDER) {
                    dividerView = child;
                }
                if (hubView == null && reg.hubId != 0 && tagId != null && tagId == reg.hubId) {
                    hubView = child;
                }
                entries.add(new PopupMenuOrdering.LayoutEntry(i, tagId, visible, gap));
            }

            PopupMenuOrdering.OrderPlan plan = PopupMenuOrdering.planOrder(
                    entries, ID_TELEVIP_MENU_DIVIDER, canonicalIds, reg.hubId);

            if (dividerView != null) {
                dividerView.setVisibility(plan.showDivider ? View.VISIBLE : View.GONE);
            }

            if (plan.needsReorder) {
                reorderLinearLayoutChildren(container, plan.orderedIndices);
            }

            if (hubView != null) {
                String subtext = reg.hubSubtextSupplier != null ? reg.hubSubtextSupplier.get() : null;
                decorateHubSubItem(hubView, HUB_BRAND_TITLE, subtext);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    static void reorderLinearLayoutChildren(LinearLayout container, List<Integer> orderedIndices) {
        int n = container.getChildCount();
        if (orderedIndices.size() != n) return;
        int firstDiff = -1;
        for (int i = 0; i < n; i++) {
            if (orderedIndices.get(i) != i) {
                firstDiff = i;
                break;
            }
        }
        if (firstDiff < 0) return;

        List<View> viewsToMove = new ArrayList<>(n - firstDiff);
        List<ViewGroup.LayoutParams> paramsToMove = new ArrayList<>(n - firstDiff);
        for (int i = firstDiff; i < n; i++) {
            View child = container.getChildAt(orderedIndices.get(i));
            viewsToMove.add(child);
            paramsToMove.add(child.getLayoutParams());
        }
        for (View v : viewsToMove) {
            container.removeView(v);
        }
        for (int i = 0; i < viewsToMove.size(); i++) {
            View child = viewsToMove.get(i);
            ViewGroup.LayoutParams lp = paramsToMove.get(i);
            if (lp != null) {
                container.addView(child, lp);
            } else {
                container.addView(child);
            }
        }
    }

    /**
     * Replaces the leading icon on a direct-to-TeleVip-Next popup menu entry with TeleVip Next's
     * monochrome outline ghost while leaving the multi-tool Hub grid icon untouched.
     */
    public static void applySubItemGhostIcon(View subItem) {
        if (subItem == null) return;
        Context ctx = subItem.getContext();
        if (ctx == null) return;
        Drawable ghost = GhostDrawable.createMonochromeOutline(UiSheetComponents.dp(ctx, 24));
        SubItemMethods m = resolveSubItemMethods(subItem.getClass());
        applySubItemLeadingIcon(subItem, m, null, ghost);
    }

    static int[] computeIconGutterPadding(
            int left, int top, int right, int bottom, int minStartPx, boolean rtl) {
        if (rtl) {
            return new int[]{left, top, Math.max(right, minStartPx), bottom};
        }
        return new int[]{Math.max(left, minStartPx), top, right, bottom};
    }

    static boolean dispatchSubItemLeadingIcon(
            Object subItem, SubItemMethods m, CharSequence title, Drawable icon) {
        if (subItem == null || icon == null) return false;
        if (m != null && m.setTextAndIcon3 != null && title != null) {
            try {
                m.setTextAndIcon3.invoke(subItem, title, 0, icon);
                return true;
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
        if (m != null && m.setIcon != null) {
            try {
                m.setIcon.invoke(subItem, icon);
                return true;
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
        return false;
    }

    static void applySubItemLeadingIcon(
            View subItem, SubItemMethods m, CharSequence title, Drawable icon) {
        if (subItem == null || icon == null) return;
        CharSequence effectiveTitle = title != null ? title : extractSubItemLabel(subItem);
        boolean applied = dispatchSubItemLeadingIcon(subItem, m, effectiveTitle, icon);
        if (!applied && subItem instanceof ViewGroup) {
            ImageView iv = findFirstImageView((ViewGroup) subItem);
            if (iv != null) {
                iv.setImageDrawable(icon);
            }
        }
        ensureLeadingIconPadding(subItem, m);
    }

    static void ensureLeadingIconPadding(View subItem, SubItemMethods m) {
        if (subItem == null) return;
        Context ctx = subItem.getContext();
        if (ctx == null) return;

        ImageView iconView = null;
        if (m != null && m.getImageView != null) {
            try {
                Object ivObj = m.getImageView.invoke(subItem);
                if (ivObj instanceof ImageView) iconView = (ImageView) ivObj;
            } catch (Throwable ignored) {}
        }
        if (iconView == null && subItem instanceof ViewGroup) {
            iconView = findFirstImageView((ViewGroup) subItem);
        }
        if (iconView != null) {
            iconView.setVisibility(View.VISIBLE);
        }

        int minStartPad = UiSheetComponents.dp(ctx, ICON_GUTTER_PADDING_DP);
        boolean rtl = Translator.isRtl()
                || ctx.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;

        TextView subTv = null;
        if (m != null && m.getSubtextView != null) {
            try {
                Object stObj = m.getSubtextView.invoke(subItem);
                if (stObj instanceof TextView) subTv = (TextView) stObj;
            } catch (Throwable ignored) {}
        }
        TextView tv = null;
        if (m != null && m.getTextView != null) {
            try {
                Object tvObj = m.getTextView.invoke(subItem);
                if (tvObj instanceof TextView) tv = (TextView) tvObj;
            } catch (Throwable ignored) {}
        }
        if (tv == null) {
            tv = findFirstLabelTextView(subItem, subTv);
        }
        if (tv != null) {
            int curStart = rtl ? tv.getPaddingRight() : tv.getPaddingLeft();
            if (curStart < minStartPad) {
                int[] next = computeIconGutterPadding(
                        tv.getPaddingLeft(), tv.getPaddingTop(), tv.getPaddingRight(), tv.getPaddingBottom(),
                        minStartPad, rtl);
                tv.setPadding(next[0], next[1], next[2], next[3]);
            }
            if (subTv != null) {
                int subStart = rtl ? subTv.getPaddingRight() : subTv.getPaddingLeft();
                if (subStart < minStartPad) {
                    subTv.setPadding(tv.getPaddingLeft(), subTv.getPaddingTop(), tv.getPaddingRight(), subTv.getPaddingBottom());
                }
            }
        }
    }

    private static ImageView findFirstImageView(ViewGroup vg) {
        for (int i = 0; i < vg.getChildCount(); i++) {
            View child = vg.getChildAt(i);
            if (child instanceof ImageView) {
                return (ImageView) child;
            }
        }
        return null;
    }

    public static void applyTextToSubItemView(View subItem, CharSequence title) {
        if (subItem == null || title == null) return;
        SubItemMethods m = resolveSubItemMethods(subItem.getClass());
        if (m == null || m.setText == null) return;
        try {
            m.setText.invoke(subItem, title);
        } catch (Throwable ignored) {}
    }

    public static void decorateHubSubItem(View subItem, String title, String subtext) {
        if (subItem == null) return;
        Context ctx = subItem.getContext();
        if (ctx == null) return;
        SubItemMethods m = resolveSubItemMethods(subItem.getClass());
        if (m == null) return;
        try {
            if (m.setText != null && title != null) {
                m.setText.invoke(subItem, title);
            }

            if (DECORATED_HUB_VIEWS.add(subItem)) {
                Drawable grid = UiVectorIcons.hubGridIcon(Color.WHITE, UiSheetComponents.dp(ctx, 24));
                applySubItemLeadingIcon(subItem, m, title, grid);
                if (m.setRightIcon != null) {
                    int rightRes = TelegramDrawableResolver.resolveDrawableId(
                            "msg_arrowright", "arrow_more", "msg_settings");
                    boolean canReplace = m.getRightIcon != null;
                    int effectiveRightRes = rightRes != 0
                            ? rightRes
                            : (canReplace ? android.R.drawable.ic_menu_more : 0);
                    if (effectiveRightRes != 0) {
                        m.setRightIcon.invoke(subItem, effectiveRightRes);
                        if (canReplace) {
                            Object rightObj = m.getRightIcon.invoke(subItem);
                            if (rightObj instanceof ImageView) {
                                Drawable chevron = UiVectorIcons.menuChevronRight(
                                        Color.WHITE, UiSheetComponents.dp(ctx, 20));
                                ((ImageView) rightObj).setImageDrawable(chevron);
                            }
                        }
                    }
                }
            }
            ensureLeadingIconPadding(subItem, m);

            if (m.setSubtext != null && subtext != null && !subtext.trim().isEmpty()) {
                m.setSubtext.invoke(subItem, subtext);
                if (m.getSubtextView != null) {
                    Object subObj = m.getSubtextView.invoke(subItem);
                    if (subObj instanceof TextView) {
                        TextView subTv = (TextView) subObj;
                        ViewGroup.LayoutParams subLp = subTv.getLayoutParams();
                        if (subLp instanceof FrameLayout.LayoutParams) {
                            FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) subLp;
                            int margin = UiSheetComponents.dp(ctx, RIGHT_TEXT_MARGIN_DP);
                            boolean rtl = Translator.isRtl()
                                    || ctx.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
                            if (rtl) {
                                if (flp.leftMargin != margin) {
                                    flp.leftMargin = margin;
                                    subTv.setLayoutParams(flp);
                                }
                            } else {
                                if (flp.rightMargin != margin) {
                                    flp.rightMargin = margin;
                                    subTv.setLayoutParams(flp);
                                }
                            }
                        }
                    }
                }
                if (m.setItemHeight != null) {
                    m.setItemHeight.invoke(subItem, HUB_ITEM_HEIGHT_DP);
                }
                ViewGroup.LayoutParams itemLp = subItem.getLayoutParams();
                int targetH = UiSheetComponents.dp(ctx, HUB_ITEM_HEIGHT_DP);
                if (itemLp != null && itemLp.height > 0 && itemLp.height != targetH) {
                    itemLp.height = targetH;
                    subItem.setLayoutParams(itemLp);
                }
                subItem.setContentDescription(title != null ? (title + ", " + subtext) : subtext);
            } else {
                if (m.getSubtextView != null) {
                    Object subObj = m.getSubtextView.invoke(subItem);
                    if (subObj instanceof TextView) {
                        ((TextView) subObj).setVisibility(View.GONE);
                    }
                }
                if (title != null) {
                    subItem.setContentDescription(title);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    static SubItemMethods resolveSubItemMethods(Class<?> subItemCls) {
        if (subItemCls == null) return null;
        return SUB_ITEM_METHODS.computeIfAbsent(subItemCls, cls -> new SubItemMethods(
                findMethod(cls, "setText", CharSequence.class),
                findMethod(cls, "setIcon", Drawable.class),
                findMethod(cls, "setTextAndIcon", CharSequence.class, int.class, Drawable.class),
                findMethod(cls, "setRightIcon", int.class),
                findMethod(cls, "getRightIcon"),
                findMethod(cls, "setSubtext", CharSequence.class),
                findMethod(cls, "getSubtextView"),
                findMethod(cls, "setItemHeight", int.class),
                findMethod(cls, "getTextView"),
                findMethod(cls, "getImageView"),
                findMethod(cls, "getIconResId")
        ));
    }

    public static View findPopupSubItemByTag(Object rawMenuItem, int itemId) {
        if (rawMenuItem == null) return null;
        LinearLayout container = findPopupLinearLayoutFromMenuItem(rawMenuItem);
        if (container == null) return null;
        Integer target = Integer.valueOf(itemId);
        for (int i = 0, n = container.getChildCount(); i < n; i++) {
            View child = container.getChildAt(i);
            if (child != null && target.equals(child.getTag())) {
                return child;
            }
        }
        return null;
    }

    public static String extractSubItemLabel(View view) {
        if (view == null) return "";
        SubItemMethods m = resolveSubItemMethods(view.getClass());
        TextView subTv = null;
        if (m != null && m.getTextView != null) {
            try {
                Object tvObj = m.getTextView.invoke(view);
                if (tvObj instanceof TextView) {
                    CharSequence cs = ((TextView) tvObj).getText();
                    if (cs != null && cs.length() > 0) {
                        return cs.toString().trim();
                    }
                }
            } catch (Throwable ignored) {}
        }
        if (m != null && m.getSubtextView != null) {
            try {
                Object stObj = m.getSubtextView.invoke(view);
                if (stObj instanceof TextView) subTv = (TextView) stObj;
            } catch (Throwable ignored) {}
        }
        TextView found = findFirstLabelTextView(view, subTv);
        if (found != null && found.getText() != null) {
            return found.getText().toString().trim();
        }
        return "";
    }

    private static TextView findFirstLabelTextView(View view, View skipView) {
        if (view == null || view == skipView) return null;
        if (view instanceof TextView) {
            CharSequence cs = ((TextView) view).getText();
            if (cs != null && cs.toString().trim().length() > 0) {
                return (TextView) view;
            }
            return null;
        }
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                TextView tv = findFirstLabelTextView(vg.getChildAt(i), skipView);
                if (tv != null) return tv;
            }
        }
        return null;
    }

    public static int extractSubItemIconRes(View view) {
        if (view == null) return 0;
        SubItemMethods m = resolveSubItemMethods(view.getClass());
        if (m != null && m.getIconResId != null) {
            try {
                Object res = m.getIconResId.invoke(view);
                if (res instanceof Integer) return (Integer) res;
            } catch (Throwable ignored) {}
        }
        return 0;
    }

    static Drawable extractSubItemDrawable(View view) {
        if (view == null) return null;
        SubItemMethods m = resolveSubItemMethods(view.getClass());
        if (m != null && m.getImageView != null) {
            try {
                Object iv = m.getImageView.invoke(view);
                if (iv instanceof ImageView) {
                    return ((ImageView) iv).getDrawable();
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    static boolean hasVisibleRightIcon(View view) {
        if (view == null) return false;
        SubItemMethods m = resolveSubItemMethods(view.getClass());
        if (m != null && m.getRightIcon != null) {
            try {
                Object ri = m.getRightIcon.invoke(view);
                if (ri instanceof ImageView) {
                    ImageView iv = (ImageView) ri;
                    return iv.getVisibility() == View.VISIBLE && iv.getDrawable() != null;
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    static String resolveResourceEntryName(Context ctx, int resId) {
        if (ctx == null || resId == 0) return null;
        try {
            String name = ctx.getResources().getResourceEntryName(resId);
            return (name != null && !name.trim().isEmpty()) ? name.trim() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>... params) {
        Method m = ReflectHelper.findMethodInHierarchy(cls, name, params);
        if (m != null) m.setAccessible(true);
        return m;
    }

    public static boolean hasVisibleChildNeedingGapBefore(LinearLayout container) {
        boolean hasVisible = false;
        boolean lastVisibleIsGap = false;
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (isGapView(child)) {
                if (hasVisible) {
                    lastVisibleIsGap = true;
                }
            } else {
                hasVisible = true;
                lastVisibleIsGap = false;
            }
        }
        return hasVisible && !lastVisibleIsGap;
    }

    public static View createNativeGapView(View sampleSubItem) {
        if (sampleSubItem == null) return null;
        Context ctx = sampleSubItem.getContext();
        if (ctx == null) return null;
        Constructor<?> ctor = resolveGapViewCtor();
        if (ctor == null) return null;
        try {
            Class<?>[] paramTypes = ctor.getParameterTypes();
            if (paramTypes.length != 2 || !paramTypes[0].isAssignableFrom(ctx.getClass())) {
                return null;
            }
            Object rp = extractFieldByType(sampleSubItem, paramTypes[1], SUBITEM_RP_FIELDS);
            Object viewObj = ctor.newInstance(ctx, rp);
            if (!(viewObj instanceof View)) return null;
            View gap = (View) viewObj;
            int fitTagId = ctx.getResources().getIdentifier("fit_width_tag", "id", ctx.getPackageName());
            if (fitTagId != 0) {
                gap.setTag(fitTagId, 1);
            }
            return gap;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static Constructor<?> resolveGapViewCtor() {
        if (cachedGapViewCtor != null) return cachedGapViewCtor;
        Class<?> gapCls = resolveGapViewClass();
        if (gapCls == null) return null;
        for (Constructor<?> c : gapCls.getDeclaredConstructors()) {
            Class<?>[] pts = c.getParameterTypes();
            if (pts.length == 2 && Context.class.isAssignableFrom(pts[0])) {
                c.setAccessible(true);
                cachedGapViewCtor = c;
                return c;
            }
        }
        return null;
    }

    private static Class<?> resolveGapViewClass() {
        if (cachedGapViewClass != null) return cachedGapViewClass;
        Class<?> cls = ClassLoad.getClass(ClassNames.ACTION_BAR_POPUP_GAP_VIEW, Utils.classLoader, false);
        if (cls != null) {
            cachedGapViewClass = cls;
        }
        return cls;
    }

    static Class<?> resolvePopupLayoutClass() {
        if (cachedPopupLayoutClass != null) return cachedPopupLayoutClass;
        Class<?> cls = ClassLoad.getClass(ClassNames.ACTION_BAR_POPUP_WINDOW_LAYOUT, Utils.classLoader, false);
        if (cls != null) {
            cachedPopupLayoutClass = cls;
        }
        return cls;
    }

    static boolean isGapView(View v) {
        if (v == null) return false;
        Class<?> gapCls = resolveGapViewClass();
        return gapCls != null && gapCls.isInstance(v);
    }

    private static LinearLayout findPopupLinearLayout(Object popupLayout) {
        if (popupLayout == null) return null;
        Object found = extractFieldByType(popupLayout, LinearLayout.class, POPUP_LINEAR_FIELDS);
        return found instanceof LinearLayout ? (LinearLayout) found : null;
    }

    private static Object findExistingPopupLayout(Object rawMenuItem) {
        if (rawMenuItem == null) return null;
        Class<?> popupCls = resolvePopupLayoutClass();
        if (popupCls == null) return null;
        return extractFieldByType(rawMenuItem, popupCls, MENUITEM_POPUP_FIELDS);
    }

    static Object extractFieldByType(
            Object owner, Class<?> expectedType, ConcurrentHashMap<Class<?>, Field> cache) {
        if (owner == null || expectedType == null) return null;
        Class<?> cls = owner.getClass();
        Field cached = cache.get(cls);
        if (cached != null) {
            try {
                Object val = cached.get(owner);
                if (val != null) return val;
            } catch (Throwable ignored) {}
        }
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (!expectedType.isAssignableFrom(f.getType())) continue;
                try {
                    f.setAccessible(true);
                    Object val = f.get(owner);
                    if (val != null) {
                        cache.put(cls, f);
                        return val;
                    }
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    private static boolean hasMarkerSpan(View view, Class<?> spanCls) {
        return findFirstMarkerSpan(view, spanCls) != null;
    }

    private static <T> T findFirstMarkerSpan(View view, Class<T> spanCls) {
        if (view instanceof TextView) {
            CharSequence text = ((TextView) view).getText();
            if (text instanceof Spanned) {
                Spanned sp = (Spanned) text;
                T[] spans = sp.getSpans(0, sp.length(), spanCls);
                if (spans != null && spans.length > 0) {
                    return spans[0];
                }
            }
        } else if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                T found = findFirstMarkerSpan(vg.getChildAt(i), spanCls);
                if (found != null) return found;
            }
        }
        return null;
    }
}
