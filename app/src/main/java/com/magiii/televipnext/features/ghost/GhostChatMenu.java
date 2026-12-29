package com.magiii.televipnext.features.ghost;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.ColorFilter;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.design.uikit.UiChatPickerPage;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.pipelines.ActiveChatTracker;
import com.magiii.televipnext.xposed.pipelines.FragmentLifecyclePipeline;

import java.lang.ref.WeakReference;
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
import java.util.concurrent.ConcurrentHashMap;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
/**
 * Integrates Ghost Mode directly into {@code ChatActivity} across all 21 clients:
 * <ul>
 *     <li><b>Header indicator badge</b>: clickable Ghost icon beside the chat's 3-dot button that shows
 *     live Ghost status (active / custom / paused or whitelisted); tap opens per-chat Ghost settings,
 *     long-press marks the chat read on the server.</li>
 *     <li><b>3-dot overflow menu</b>: <i>Mark as read</i> ({@code -123}) and <i>Ghost Mode</i> ({@code -124}).</li>
 *     <li><b>Per-chat Ghost Dialog</b>: switch between Default / Always Ghost / Always Visible /
 *     <b>Custom granular per-capability controls</b> (Read, Typing, Media/Voice, Stories).</li>
 *     <li><b>Active chat tracker</b>: tracks open {@code (account, dialogId)} for peerless RPCs.</li>
 * </ul>
 */
public final class GhostChatMenu {

    // Signed byte range (-128..-2) for R8 byte-narrowed ActionBarMenuItem$Item.id compatibility.
    // Distinct from ChatNavigationHelper (-117/-118), MessageFilterHooks (-119), ShowDeletedMessages (-120),
    // and GhostQuickToggle (-121/-122).
    private static final int GHOST_CHAT_HEADER_ITEM_ID = -94311;
    private static final int CHAT_MENU_ATTACH_ID = 14;
    private static final int TAG_CHAT_HEADER_BADGE = 0x54564742;
    private static final int TAG_MENU_LAYOUT_LISTENER = 0x5456474C;

    private static volatile boolean initialized = false;
    private static final Map<Integer, Long> ACTIVE_DIALOGS = new ConcurrentHashMap<>();
    private static final Map<Object, HeaderBadgeEntry> HEADER_BADGES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<View, HeaderBadgeEntry> AVATAR_ENTRIES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<Method> HOOKED_AVATAR_MEASURE_METHODS =
            Collections.synchronizedSet(new HashSet<>());
    private static final Map<Class<?>, List<Field>> ACTION_BAR_CUSTOM_FIELDS_CACHE =
            new ConcurrentHashMap<>();
    private static final Object MISSING_FIELD_SENTINEL = new Object();
    private static final Map<String, Object> NAMED_FIELD_CACHE = new ConcurrentHashMap<>();

    private static final class HeaderBadgeEntry {
        final int account;
        final long dialogId;
        final WeakReference<View> badgeViewRef;
        final WeakReference<GhostStatusIconDrawable> drawableRef;
        final WeakReference<View> headerAnchorRef;
        final WeakReference<ViewGroup> menuRef;
        WeakReference<View> avatarContainerRef;

        HeaderBadgeEntry(
                int account,
                long dialogId,
                View badgeView,
                GhostStatusIconDrawable drawable,
                View headerAnchor,
                ViewGroup menu) {
            this.account = account;
            this.dialogId = dialogId;
            this.badgeViewRef = badgeView != null ? new WeakReference<>(badgeView) : null;
            this.drawableRef = drawable != null ? new WeakReference<>(drawable) : null;
            this.headerAnchorRef = headerAnchor != null ? new WeakReference<>(headerAnchor) : null;
            this.menuRef = menu != null ? new WeakReference<>(menu) : null;
        }

        View getBadgeView() {
            return badgeViewRef != null ? badgeViewRef.get() : null;
        }

        GhostStatusIconDrawable getDrawable() {
            return drawableRef != null ? drawableRef.get() : null;
        }

        View getHeaderAnchor() {
            return headerAnchorRef != null ? headerAnchorRef.get() : null;
        }

        ViewGroup getMenu() {
            return menuRef != null ? menuRef.get() : null;
        }

        View getAvatarContainer() {
            return avatarContainerRef != null ? avatarContainerRef.get() : null;
        }

        void setAvatarContainer(View avatar) {
            this.avatarContainerRef = avatar != null ? new WeakReference<>(avatar) : null;
        }
    }

    private GhostChatMenu() {}

    public static long getActiveDialogId(int account) {
        Long val = ACTIVE_DIALOGS.get(account);
        if (val != null && val != 0L) return val;
        if (ActiveChatTracker.getActiveAccount() == account) {
            return ActiveChatTracker.getActiveDialogId();
        }
        return 0L;
    }

    public static void refreshAllBadges() {
        MainThread.post(() -> {
            List<HeaderBadgeEntry> snapshot;
            synchronized (HEADER_BADGES) {
                snapshot = new ArrayList<>(HEADER_BADGES.values());
            }
            for (HeaderBadgeEntry entry : snapshot) {
                if (entry != null) {
                    syncHeaderBadge(entry);
                }
            }
        });
    }

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            if (chatCls == null) {
                initialized = false;
                return;
            }
            ActiveChatTracker.registerCreateViewListener((chatFragment, account, dialogId) -> {
                try {
                    if (dialogId != 0L) {
                        ACTIVE_DIALOGS.put(account, dialogId);
                    }
                    if (dialogId == 0L) return;

                    ChatActivity chat = new ChatActivity(chatFragment);
                    com.magiii.televipnext.telegram.virtuals.actionbar.ActionBarMenuItem headerItem = chat.getHeaderItem();
                    Object headerObj = headerItem.getActionBarMenuItem();
                    if (headerObj instanceof View) {
                        attachHeaderIndicatorBadge(chatFragment, account, dialogId, (View) headerObj);
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            });

            FragmentLifecyclePipeline.registerOnResumeAfter(frag -> {
                if (!chatCls.isInstance(frag)) return;
                try {
                    GhostConfig.checkAndAutoResumeMasterPause();
                    ChatActivity chat = new ChatActivity(frag);
                    long dialogId = chat.getDialogId();
                    if (dialogId != 0L) {
                        ACTIVE_DIALOGS.put(chat.getCurrentAccount(), dialogId);
                    }
                    HeaderBadgeEntry entry = HEADER_BADGES.get(frag);
                    if (entry != null) {
                        syncHeaderBadge(entry);
                    }
                } catch (Throwable ignored) {}
            });

            FragmentLifecyclePipeline.registerOnDestroyBefore(frag -> {
                if (!chatCls.isInstance(frag)) return;
                HeaderBadgeEntry entry = HEADER_BADGES.remove(frag);
                if (entry != null) {
                    View avatar = entry.getAvatarContainer();
                    if (avatar != null) {
                        AVATAR_ENTRIES.remove(avatar);
                    }
                }
            });
        } catch (Throwable t) {
            initialized = false;
            Logger.e(t);
        }
    }

    // -------------------------------------------------------------------------
    // Feature 2: Visual Ghost Indicator Badge on ChatActivity Header
    // -------------------------------------------------------------------------

    private static void attachHeaderIndicatorBadge(
            Object chatActivityObj, int account, long dialogId, View headerView) {
        if (!(headerView.getParent() instanceof ViewGroup)) return;
        ViewGroup menu = (ViewGroup) headerView.getParent();
        Context ctx = menu.getContext();
        if (ctx == null) return;

        View existing = menu.findViewWithTag(Integer.valueOf(TAG_CHAT_HEADER_BADGE));
        if (existing != null) {
            ImageView iv = GhostQuickToggle.findFirstImageView(existing);
            Drawable existingDrawable = iv != null ? iv.getDrawable() : null;
            if (existingDrawable instanceof GhostStatusIconDrawable) {
                HeaderBadgeEntry entry = new HeaderBadgeEntry(
                        account, dialogId, existing, (GhostStatusIconDrawable) existingDrawable, headerView, menu);
                HEADER_BADGES.put(chatActivityObj, entry);
                ensureAvatarContainerBound(entry);
                attachMenuLayoutSync(menu, entry);
                syncHeaderBadge(entry);
                return;
            }
        }

        // Create a native ActionBarMenuItem via ActionBarMenu#addItem(int, Drawable) so Telegram 13.4+
        // Liquid Glass wraps [ghost + 3-dot] together in the right frosted capsule, shrinks the center
        // title pill cleanly, applies -5dp glass margins, and handles theme tinting & ripple natively.
        GhostStatusIconDrawable drawable = new GhostStatusIconDrawable(ctx, 24);
        View badgeItem = GhostQuickToggle.invokeAddItemDrawable(menu, GHOST_CHAT_HEADER_ITEM_ID, drawable);
        if (badgeItem == null) return;

        badgeItem.setTag(Integer.valueOf(TAG_CHAT_HEADER_BADGE));
        badgeItem.setContentDescription(Translator.get(Keys.GhostModeSettings));

        ViewGroup.LayoutParams lp = badgeItem.getLayoutParams();
        if (badgeItem.getParent() == menu) {
            menu.removeView(badgeItem);
        }
        int idx = menu.indexOfChild(headerView);
        if (idx < 0 || idx > menu.getChildCount()) idx = menu.getChildCount();
        menu.addView(badgeItem, idx, lp);

        badgeItem.setOnClickListener(v -> showPerChatGhostDialog(account, dialogId));
        badgeItem.setOnLongClickListener(v -> {
            if (GhostPolicy.shouldHideRead(account, dialogId)) {
                triggerManualMarkRead(account, dialogId);
                return true;
            }
            showPerChatGhostDialog(account, dialogId);
            return true;
        });

        HeaderBadgeEntry entry = new HeaderBadgeEntry(account, dialogId, badgeItem, drawable, headerView, menu);
        HEADER_BADGES.put(chatActivityObj, entry);
        ensureAvatarContainerBound(entry);
        attachMenuLayoutSync(menu, entry);
        syncHeaderBadge(entry);
    }

    private static View resolveVisibleMenuAnchor(HeaderBadgeEntry entry) {
        if (entry == null) return null;
        View headerAnchor = entry.getHeaderAnchor();
        ViewGroup menu = entry.getMenu();
        View badgeView = entry.getBadgeView();
        ViewGroup actionBar = (menu != null && menu.getParent() instanceof ViewGroup)
                ? (ViewGroup) menu.getParent() : null;
        View avatar = entry.getAvatarContainer();
        int rightMargin = 0;
        if (avatar != null && avatar.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            rightMargin = Math.max(0, ((ViewGroup.MarginLayoutParams) avatar.getLayoutParams()).rightMargin);
        }
        boolean headerVisible = isAnchorVisible(headerAnchor);
        if (shouldSuppressHeaderBadgeForFloatingAvatar(
                actionBar, avatar, rightMargin, headerAnchor, headerVisible)) {
            return null;
        }
        return findVisibleMenuAnchor(headerAnchor, menu, badgeView);
    }

    static boolean shouldSuppressHeaderBadgeForFloatingAvatar(
            Object actionBar,
            Object avatarContainer,
            int avatarRightMargin,
            Object headerAnchor,
            boolean headerAnchorVisible) {
        if (actionBar == null || headerAnchor == null) {
            return false;
        }
        Boolean forceHidden = readBooleanField(headerAnchor, "forceHidden");
        if (hasCherrygramMenuPillAvatar(actionBar)
                && (!headerAnchorVisible || Boolean.TRUE.equals(forceHidden))) {
            return true;
        }
        if (Boolean.TRUE.equals(forceHidden)) {
            return hasCenteredSecondaryAvatarOnActionBar(actionBar, avatarContainer, avatarRightMargin)
                    || hasAvatarOptionsMenuItem(avatarContainer, headerAnchor);
        }
        return forceHidden == null
                && !headerAnchorVisible
                && hasCenteredSecondaryAvatarOnActionBar(actionBar, avatarContainer, avatarRightMargin);
    }

    private static boolean hasCherrygramMenuPillAvatar(Object actionBar) {
        return readObjectField(actionBar, "cgMenuPillAvatar") != null
                || readObjectField(actionBar, "cgMenuPillAvatarContainer") != null;
    }

    private static boolean hasCenteredSecondaryAvatarOnActionBar(
            Object actionBar, Object avatarContainer, int avatarRightMargin) {
        if (readObjectField(actionBar, "chatAvatarContainer2") != null
                || readObjectField(actionBar, "cgMenuPillAvatarContainer") != null) {
            return true;
        }
        return avatarContainer != null
                && isCenteredSecondaryAvatarContainer(actionBar, avatarContainer, avatarRightMargin);
    }

    private static boolean hasAvatarOptionsMenuItem(Object avatarContainer, Object headerAnchor) {
        if (avatarContainer == null || headerAnchor == null) return false;
        Object wired = readObjectField(avatarContainer, "avatarOptionsMenuItem");
        return wired != null && wired == headerAnchor;
    }

    private static Field findCachedDeclaredField(Class<?> cls, String fieldName) {
        if (cls == null || fieldName == null) return null;
        String key = cls.getName() + "#" + fieldName;
        Object cached = NAMED_FIELD_CACHE.get(key);
        if (cached == MISSING_FIELD_SENTINEL) return null;
        if (cached instanceof Field) return (Field) cached;
        for (Class<?> cur = cls; cur != null && cur != ViewGroup.class && cur != Object.class; cur = cur.getSuperclass()) {
            try {
                Field f = cur.getDeclaredField(fieldName);
                if (Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                NAMED_FIELD_CACHE.put(key, f);
                return f;
            } catch (NoSuchFieldException ignored) {
            } catch (Throwable ignored) {
                break;
            }
        }
        NAMED_FIELD_CACHE.put(key, MISSING_FIELD_SENTINEL);
        return null;
    }

    private static Object readObjectField(Object target, String fieldName) {
        if (target == null) return null;
        Field f = findCachedDeclaredField(target.getClass(), fieldName);
        if (f == null) return null;
        try {
            return f.get(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Boolean readBooleanField(Object target, String fieldName) {
        if (target == null) return null;
        Field f = findCachedDeclaredField(target.getClass(), fieldName);
        if (f == null || (f.getType() != boolean.class && f.getType() != Boolean.class)) return null;
        try {
            Object val = f.get(target);
            return val instanceof Boolean ? (Boolean) val : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static View findVisibleMenuAnchor(View headerAnchor, ViewGroup menu, View badgeView) {
        if (isAnchorVisible(headerAnchor)) {
            return headerAnchor;
        }
        View attachView = menu != null ? menu.findViewWithTag(Integer.valueOf(CHAT_MENU_ATTACH_ID)) : null;
        return selectVisibleMenuAnchor(headerAnchor, attachView, badgeView);
    }

    static View selectVisibleMenuAnchor(View headerAnchor, View attachView, View badgeView) {
        if (isAnchorVisible(headerAnchor)) {
            return headerAnchor;
        }
        if (attachView != badgeView && isAnchorVisible(attachView)) {
            return attachView;
        }
        return null;
    }

    private static boolean isAnchorVisible(View v) {
        return v != null && v.getVisibility() == View.VISIBLE && v.getAlpha() > 0.05f;
    }

    private static void attachMenuLayoutSync(ViewGroup menu, HeaderBadgeEntry entry) {
        if (menu == null || entry == null) return;
        Object prev = menu.getTag(TAG_MENU_LAYOUT_LISTENER);
        if (prev instanceof View.OnLayoutChangeListener) {
            menu.removeOnLayoutChangeListener((View.OnLayoutChangeListener) prev);
        }
        View.OnLayoutChangeListener listener = (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            View badgeView = entry.getBadgeView();
            View headerAnchor = entry.getHeaderAnchor();
            if (badgeView == null || headerAnchor == null) return;
            View activeAnchor = resolveVisibleMenuAnchor(entry);
            boolean wantVisible = shouldDisplayBadge(entry) && activeAnchor != null;
            int targetVis = wantVisible ? View.VISIBLE : View.GONE;
            if (badgeView.getVisibility() != targetVis) {
                badgeView.post(() -> {
                    if (badgeView.getVisibility() != targetVis) {
                        badgeView.setVisibility(targetVis);
                        requestAvatarRelayout(entry);
                        GhostQuickToggle.requestLayoutUp(menu);
                    }
                });
            } else if (wantVisible && ((right - left) != (oldRight - oldLeft) || entry.getAvatarContainer() == null)) {
                View avatar = ensureAvatarContainerBound(entry);
                if (avatar != null) {
                    avatar.post(avatar::requestLayout);
                }
            }
        };
        menu.setTag(TAG_MENU_LAYOUT_LISTENER, listener);
        menu.addOnLayoutChangeListener(listener);
    }

    private static boolean shouldDisplayBadge(HeaderBadgeEntry entry) {
        if (entry == null || !GhostConfig.isChatIndicatorEnabled() || !GhostPolicy.isAnyGhostConfigured()) {
            return false;
        }
        if (GhostConfig.isMasterPaused()) return true;
        GhostConfig.OverrideEntry ov = GhostConfig.getOverrideEntry(entry.dialogId);
        int mode = ov != null ? ov.mode : GhostConfig.OVERRIDE_DEFAULT;
        if (mode == GhostConfig.OVERRIDE_ALWAYS_VISIBLE || mode == GhostConfig.OVERRIDE_CUSTOM) {
            return true;
        }
        return GhostPolicy.isChatEffectivelyHidden(entry.account, entry.dialogId);
    }

    private static void syncHeaderBadge(HeaderBadgeEntry entry) {
        if (entry == null) return;
        View badgeView = entry.getBadgeView();
        GhostStatusIconDrawable drawable = entry.getDrawable();
        if (badgeView == null || drawable == null) return;
        View headerAnchor = entry.getHeaderAnchor();
        ViewGroup menu = entry.getMenu();
        int oldVis = badgeView.getVisibility();

        View activeAnchor = headerAnchor == null
                ? null
                : resolveVisibleMenuAnchor(entry);
        boolean anchorShown = headerAnchor == null || activeAnchor != null;
        if (!shouldDisplayBadge(entry) || !anchorShown) {
            badgeView.setVisibility(View.GONE);
            if (oldVis != View.GONE) {
                requestAvatarRelayout(entry);
                if (menu != null) {
                    GhostQuickToggle.requestLayoutUp(menu);
                }
            }
            return;
        }

        boolean paused = GhostConfig.isMasterPaused();
        GhostConfig.OverrideEntry ov = GhostConfig.getOverrideEntry(entry.dialogId);
        int mode = ov != null ? ov.mode : GhostConfig.OVERRIDE_DEFAULT;

        if (paused || mode == GhostConfig.OVERRIDE_ALWAYS_VISIBLE) {
            drawable.setState(GhostStatusIconDrawable.STATE_PAUSED);
        } else if (mode == GhostConfig.OVERRIDE_CUSTOM) {
            drawable.setState(GhostStatusIconDrawable.STATE_CUSTOM);
        } else {
            drawable.setState(GhostStatusIconDrawable.STATE_ACTIVE);
        }

        badgeView.setVisibility(View.VISIBLE);
        if (activeAnchor != null) {
            badgeView.setAlpha(activeAnchor.getAlpha());
        }

        ImageView anchorImg = GhostQuickToggle.findFirstImageView(activeAnchor != null ? activeAnchor : headerAnchor);
        ImageView badgeImg = GhostQuickToggle.findFirstImageView(badgeView);
        ColorFilter cf = anchorImg != null ? anchorImg.getColorFilter() : null;
        if (cf != null) {
            if (badgeImg != null && badgeImg.getColorFilter() != cf) {
                badgeImg.setColorFilter(cf);
            }
            if (drawable.getColorFilter() != cf) {
                drawable.setColorFilter(cf);
            }
        } else if (badgeImg != null && badgeImg.getColorFilter() != null
                && drawable.getColorFilter() != badgeImg.getColorFilter()) {
            drawable.setColorFilter(badgeImg.getColorFilter());
        }

        boolean wasAttached = entry.getAvatarContainer() != null;
        ensureAvatarContainerBound(entry);
        if (oldVis != View.VISIBLE || !wasAttached) {
            requestAvatarRelayout(entry);
        }
        if (oldVis != View.VISIBLE && menu != null) {
            GhostQuickToggle.requestLayoutUp(menu);
        }
    }

    /**
     * Clamps {@code ChatAvatarContainer}'s measure width spec directly inside {@code onMeasure} so
     * long titles + mute/verified icons ellipsize inside Telegram's center title capsule (both
     * Liquid Glass and Classic ActionBar) without fighting {@code SizeNotifierFrameLayout.onMeasure}'s
     * per-pass {@code rightMargin} resets.
     */
    private static View ensureAvatarContainerBound(HeaderBadgeEntry entry) {
        if (entry == null) return null;
        ViewGroup menu = entry.getMenu();
        if (menu == null || !(menu.getParent() instanceof ViewGroup)) {
            return null;
        }
        ViewGroup actionBar = (ViewGroup) menu.getParent();
        View existing = entry.getAvatarContainer();
        if (existing != null && existing.getParent() == actionBar) {
            AVATAR_ENTRIES.put(existing, entry);
            ensureAvatarMeasureHooked(existing);
            return existing;
        }
        Context ctx = actionBar.getContext();
        if (ctx == null) return null;

        View avatarContainer = findChatAvatarContainer(actionBar, menu, ctx);
        if (avatarContainer == null) return null;
        entry.setAvatarContainer(avatarContainer);
        AVATAR_ENTRIES.put(avatarContainer, entry);
        ensureAvatarMeasureHooked(avatarContainer);
        return avatarContainer;
    }

    private static void ensureAvatarMeasureHooked(View avatarContainer) {
        if (avatarContainer == null) return;
        Method onMeasure = ReflectHelper.findMethodInHierarchy(
                avatarContainer.getClass(), "onMeasure", int.class, int.class);
        if (onMeasure == null || !HOOKED_AVATAR_MEASURE_METHODS.add(onMeasure)) return;
        HMethod.hookMethod(onMeasure, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                clampAvatarMeasureSpec(param);
            }
        });
    }

    private static void clampAvatarMeasureSpec(BaseMethodHook.MethodHookParam param) {
        try {
            if (!(param.thisObject instanceof View) || param.args == null || param.args.length < 1
                    || !(param.args[0] instanceof Integer)) {
                return;
            }
            View avatar = (View) param.thisObject;
            HeaderBadgeEntry entry = AVATAR_ENTRIES.get(avatar);
            View badgeView = entry != null ? entry.getBadgeView() : null;
            ViewGroup menu = entry != null ? entry.getMenu() : null;
            if (entry == null || badgeView == null || badgeView.getVisibility() != View.VISIBLE) {
                return;
            }
            if (!(avatar.getParent() instanceof ViewGroup)) return;
            ViewGroup actionBar = (ViewGroup) avatar.getParent();
            Context ctx = actionBar.getContext();
            if (ctx == null) return;

            ViewGroup.LayoutParams badgeLp = badgeView.getLayoutParams();
            if (badgeLp != null && badgeLp.width == 0) {
                return;
            }

            int leftMargin = 0;
            int rightMargin = 0;
            ViewGroup.LayoutParams lp = avatar.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                leftMargin = Math.max(0, mlp.leftMargin);
                rightMargin = Math.max(0, mlp.rightMargin);
            }
            if (isCenteredSecondaryAvatarContainer(actionBar, avatar, rightMargin)) {
                return;
            }

            int widthSpec = (Integer) param.args[0];
            int passedMode = View.MeasureSpec.getMode(widthSpec);
            int passedSize = View.MeasureSpec.getSize(widthSpec);
            int actionBarW = actionBar.getMeasuredWidth();
            if (actionBarW <= 0) actionBarW = actionBar.getWidth();

            int menuOccupiedW = computeVisibleMenuOccupiedWidth(menu);
            if (menuOccupiedW <= 0) {
                menuOccupiedW = AndroidHelpers.dp(ctx, 88);
            }

            int clampedWidth = clampAvatarContainerWidth(
                    passedSize, actionBarW, leftMargin, menuOccupiedW, AndroidHelpers.dp(ctx, 14), AndroidHelpers.dp(ctx, 110));
            if (clampedWidth < passedSize) {
                int targetMode = (passedMode == View.MeasureSpec.EXACTLY)
                        ? View.MeasureSpec.EXACTLY : View.MeasureSpec.AT_MOST;
                param.args[0] = View.MeasureSpec.makeMeasureSpec(clampedWidth, targetMode);
            }
        } catch (Throwable ignored) {}
    }

    static boolean isCenteredSecondaryAvatarContainer(Object actionBar, Object avatar, int rightMargin) {
        if (actionBar == null || avatar == null) return false;
        List<Field> fields = getActionBarCustomFields(actionBar.getClass());
        if (fields.isEmpty()) return false;
        Class<?> matchedType = null;
        for (Field f : fields) {
            if (!f.getType().isAssignableFrom(avatar.getClass())) continue;
            Object val;
            try {
                val = f.get(actionBar);
            } catch (Throwable ignored) {
                continue;
            }
            if (val == avatar) {
                String name = f.getName();
                if ("chatAvatarContainer2".equals(name) || "cgMenuPillAvatarContainer".equals(name)) {
                    return true;
                }
                matchedType = f.getType();
            }
        }
        if (matchedType == null || rightMargin > 0) return false;
        int sameTypeCount = 0;
        boolean hasNullSibling = false;
        for (Field f : fields) {
            if (f.getType() != matchedType) continue;
            sameTypeCount++;
            try {
                if (f.get(actionBar) == null) {
                    hasNullSibling = true;
                }
            } catch (Throwable ignored) {}
        }
        return sameTypeCount >= 2 && hasNullSibling;
    }

    private static List<Field> getActionBarCustomFields(Class<?> cls) {
        List<Field> cached = ACTION_BAR_CUSTOM_FIELDS_CACHE.get(cls);
        if (cached != null) return cached;
        List<Field> found = new ArrayList<>();
        for (Class<?> cur = cls; cur != null && cur != ViewGroup.class && cur != Object.class; cur = cur.getSuperclass()) {
            for (Field f : cur.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                Class<?> ft = f.getType();
                if (ft.isPrimitive() || ft.isArray() || ft == Object.class) continue;
                String name = ft.getName();
                if (name.startsWith("android.") || name.startsWith("java.")) continue;
                try {
                    f.setAccessible(true);
                    found.add(f);
                } catch (Throwable ignored) {}
            }
        }
        List<Field> immutable = found.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(found);
        ACTION_BAR_CUSTOM_FIELDS_CACHE.put(cls, immutable);
        return immutable;
    }

    static int clampAvatarContainerWidth(
            int passedWidth,
            int actionBarWidth,
            int leftMargin,
            int menuOccupiedWidth,
            int extraGapPx,
            int minWidthPx) {
        if (passedWidth <= 0 || actionBarWidth <= 0 || menuOccupiedWidth <= 0) {
            return passedWidth;
        }
        int maxAllowed = actionBarWidth - Math.max(0, leftMargin) - menuOccupiedWidth - Math.max(0, extraGapPx);
        int floor = Math.min(passedWidth, Math.max(0, minWidthPx));
        int clamped = Math.max(floor, maxAllowed);
        return Math.min(passedWidth, clamped);
    }

    static int computeVisibleMenuOccupiedWidth(ViewGroup menu) {
        if (menu == null) return 0;
        int cursor = menu.getPaddingLeft();
        int minLeft = Integer.MAX_VALUE;
        int maxRight = Integer.MIN_VALUE;
        int visibleCount = 0;
        int count = menu.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = menu.getChildAt(i);
            if (child == null || child.getVisibility() == View.GONE) continue;
            int w = child.getMeasuredWidth();
            if (w <= 0) w = child.getWidth();
            int leftM = 0;
            int rightM = 0;
            ViewGroup.LayoutParams clp = child.getLayoutParams();
            if (clp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams ml = (ViewGroup.MarginLayoutParams) clp;
                leftM = ml.leftMargin;
                rightM = ml.rightMargin;
            }
            cursor += leftM;
            int childLeft = cursor;
            int childRight = childLeft + w;
            if (childLeft < minLeft) minLeft = childLeft;
            if (childRight > maxRight) maxRight = childRight;
            cursor = childRight + rightM;
            visibleCount++;
        }
        int span = (visibleCount > 0 && maxRight > minLeft) ? (maxRight - minLeft) : 0;
        int menuW = Math.max(menu.getMeasuredWidth(), menu.getWidth());
        int menuRightMargin = 0;
        ViewGroup.LayoutParams mlp = menu.getLayoutParams();
        if (mlp instanceof ViewGroup.MarginLayoutParams) {
            menuRightMargin = Math.max(0, ((ViewGroup.MarginLayoutParams) mlp).rightMargin);
        }
        return Math.max(menuW, span) + menuRightMargin;
    }

    private static void requestAvatarRelayout(HeaderBadgeEntry entry) {
        View avatar = ensureAvatarContainerBound(entry);
        if (avatar == null) return;
        if (avatar.isInLayout()) {
            avatar.post(avatar::requestLayout);
        } else {
            avatar.requestLayout();
        }
    }

    private static View findChatAvatarContainer(ViewGroup actionBar, ViewGroup menu, Context ctx) {
        // 1. Direct lookup via ActionBar#setChatAvatarContainer(ChatAvatarContainer) field (Telegram 13.4+ Liquid Glass)
        try {
            Class<?> avatarCls = null;
            for (Method m : actionBar.getClass().getMethods()) {
                if ("setChatAvatarContainer".equals(m.getName()) && m.getParameterTypes().length == 1) {
                    avatarCls = m.getParameterTypes()[0];
                    break;
                }
            }
            if (avatarCls != null) {
                for (Class<?> c = actionBar.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                    for (Field f : c.getDeclaredFields()) {
                        if (!Modifier.isStatic(f.getModifiers()) && f.getType() == avatarCls) {
                            f.setAccessible(true);
                            Object val = f.get(actionBar);
                            if (val instanceof View && ((View) val).getParent() == actionBar) {
                                return (View) val;
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}

        // 2. Scan ActionBar children for ChatAvatarContainer (public getTitleTextView / getAvatarImageView)
        for (int i = 0; i < actionBar.getChildCount(); i++) {
            View child = actionBar.getChildAt(i);
            if (child == null || child == menu || !(child instanceof FrameLayout)) continue;
            Class<?> cls = child.getClass();
            if (ReflectHelper.findMethodInHierarchy(cls, "getTitleTextView") != null
                    || ReflectHelper.findMethodInHierarchy(cls, "getAvatarImageView") != null) {
                return child;
            }
        }

        // 3. Fallback heuristic for forks that obfuscate ChatAvatarContainer method names
        int minLeft = AndroidHelpers.dp(ctx, 36);
        for (int i = 0; i < actionBar.getChildCount(); i++) {
            View child = actionBar.getChildAt(i);
            if (child == null || child == menu) continue;
            if (!(child instanceof FrameLayout)) continue;
            if (((ViewGroup) child).getChildCount() < 2) continue;
            ViewGroup.LayoutParams lp = child.getLayoutParams();
            if (lp instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) lp;
                if (flp.leftMargin >= minLeft) {
                    return child;
                }
            }
        }
        return null;
    }

    public static String resolveHubStatusBadge(int account, long dialogId) {
        if (GhostConfig.isMasterPaused()) {
            return Translator.get(Keys.GhostModeStatusPaused);
        }
        GhostConfig.OverrideEntry ov = GhostConfig.getOverrideEntry(dialogId);
        int mode = ov != null ? ov.mode : GhostConfig.OVERRIDE_DEFAULT;
        if (mode == GhostConfig.OVERRIDE_ALWAYS_VISIBLE) {
            return Translator.get(Keys.CopyAttrOff);
        }
        if (mode == GhostConfig.OVERRIDE_CUSTOM) {
            return Translator.get(Keys.GhostCustomMode);
        }
        if (mode == GhostConfig.OVERRIDE_FORCE_GHOST || GhostPolicy.isAnyGhostConfigured()) {
            return Translator.get(Keys.CopyAttrOn);
        }
        return null;
    }

    public static void triggerManualMarkRead(int account, long dialogId) {
        GhostActions.markDialogReadNow(
                account,
                dialogId,
                null,
                () -> AndroidHelpers.showToast(null, Translator.get(Keys.GhostMarkedAsRead)),
                () -> AndroidHelpers.showToast(null, Translator.get(Keys.GhostMarkAsReadFailed)));
    }

    // -------------------------------------------------------------------------
    // Feature 3: Per-Chat Ghost Dialog with Presets + Granular Custom Controls
    // -------------------------------------------------------------------------

    public static void showPerChatGhostDialog(int account, long dialogId) {
        showPerChatGhostDialog(account, dialogId, null);
    }

    public static void showPerChatGhostDialog(int account, long dialogId, Runnable onSaved) {
        Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        boolean rtl = Translator.isRtl();
        Typeface mediumTf = AndroidHelpers.mediumTypeface();
        GhostConfig.OverrideEntry existing = GhostConfig.getOverrideEntry(dialogId);
        int initialMode = existing != null ? existing.mode : GhostConfig.OVERRIDE_DEFAULT;

        String resolvedTitle = UiChatPickerPage.resolveChatDisplayName(dialogId, existing != null ? existing.title : null);
        if (TextUtils.isEmpty(resolvedTitle)) {
            resolvedTitle = "Chat " + dialogId;
        }
        final String chatTitle = resolvedTitle;

        final int[] selectedMode = {initialMode};
        final int[] customHide = {existing != null ? existing.hideMask : 0};
        final int[] customShow = {existing != null ? existing.showMask : 0};

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);

        final int[] modes = {
                GhostConfig.OVERRIDE_DEFAULT,
                GhostConfig.OVERRIDE_FORCE_GHOST,
                GhostConfig.OVERRIDE_ALWAYS_VISIBLE,
                GhostConfig.OVERRIDE_CUSTOM
        };
        final String[] labels = {
                Translator.get(Keys.GhostUseDefault),
                Translator.get(Keys.GhostAlwaysHide),
                Translator.get(Keys.GhostAlwaysVisible),
                Translator.get(Keys.GhostCustomMode)
        };
        final String[] descs = {
                null,
                Translator.get(Keys.GhostAlwaysHideDesc),
                Translator.get(Keys.GhostAlwaysVisibleDesc),
                Translator.get(Keys.GhostCustomRulesDesc)
        };

        final View[] modeDots = new View[modes.length];
        final TextView[] modeTitles = new TextView[modes.length];

        LinearLayout customPanel = new LinearLayout(activity);
        customPanel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(p.accentSoft);
        panelBg.setCornerRadius(AndroidHelpers.dp(activity, 12));
        customPanel.setBackground(panelBg);
        customPanel.setClipToOutline(true);
        customPanel.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 6), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 6));

        final int[] capBits = {
                GhostConfig.CAP_READ,
                GhostConfig.CAP_TYPING_TEXT,
                GhostConfig.CAP_TYPING_RECORDING,
                GhostConfig.CAP_TYPING_MEDIA,
                GhostConfig.CAP_STORY
        };
        final String[] capLabels = {
                Translator.get(Keys.GhostCapRead),
                Translator.get(Keys.GhostCapTyping),
                Translator.get(Keys.GhostCapRecording),
                Translator.get(Keys.GhostCapMedia),
                Translator.get(Keys.GhostCapStories)
        };
        final TextView[] capPills = new TextView[capBits.length];

        Runnable refreshCustomPills = () -> {
            for (int i = 0; i < capBits.length; i++) {
                int bit = capBits[i];
                int st = (customHide[0] & bit) != 0
                        ? GhostConfig.STATE_HIDE
                        : ((customShow[0] & bit) != 0 ? GhostConfig.STATE_SHOW : GhostConfig.STATE_DEFAULT);
                styleCapStatePill(activity, p, capPills[i], st);
            }
        };

        for (int i = 0; i < capBits.length; i++) {
            final int bit = capBits[i];
            LinearLayout capRow = new LinearLayout(activity);
            capRow.setOrientation(LinearLayout.HORIZONTAL);
            capRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            capRow.setGravity(Gravity.CENTER_VERTICAL);
            capRow.setPadding(AndroidHelpers.dp(activity, 4), AndroidHelpers.dp(activity, 7), AndroidHelpers.dp(activity, 4), AndroidHelpers.dp(activity, 7));
            capRow.setBackground(UiDesign.createRowRipple(p.ripple));

            TextView nameTv = new TextView(activity);
            nameTv.setText(capLabels[i]);
            nameTv.setTextColor(p.textPrimary);
            nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            nameTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            nameTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

            TextView pill = new TextView(activity);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            pill.setTypeface(mediumTf);
            pill.setSingleLine(true);
            pill.setPadding(AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 4), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 4));
            capPills[i] = pill;

            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (rtl) {
                pillLp.rightMargin = AndroidHelpers.dp(activity, 8);
                capRow.addView(pill, pillLp);
                capRow.addView(nameTv, nameLp);
            } else {
                nameLp.rightMargin = AndroidHelpers.dp(activity, 8);
                capRow.addView(nameTv, nameLp);
                capRow.addView(pill, pillLp);
            }

            capRow.setOnClickListener(v -> {
                int cur = (customHide[0] & bit) != 0
                        ? GhostConfig.STATE_HIDE
                        : ((customShow[0] & bit) != 0 ? GhostConfig.STATE_SHOW : GhostConfig.STATE_DEFAULT);
                int next = (cur + 1) % 3;
                customHide[0] &= ~bit;
                customShow[0] &= ~bit;
                if (next == GhostConfig.STATE_HIDE) customHide[0] |= bit;
                else if (next == GhostConfig.STATE_SHOW) customShow[0] |= bit;
                refreshCustomPills.run();
            });
            customPanel.addView(capRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        final Dialog[] dialogRef = new Dialog[1];

        Runnable refreshModes = () -> {
            for (int i = 0; i < modes.length; i++) {
                boolean sel = (modes[i] == selectedMode[0]);
                styleRadioDot(activity, p, modeDots[i], sel);
                modeTitles[i].setTextColor(sel ? p.accentBlue : p.textPrimary);
                modeTitles[i].setTypeface(sel ? mediumTf : Typeface.DEFAULT);
            }
            customPanel.setVisibility(selectedMode[0] == GhostConfig.OVERRIDE_CUSTOM ? View.VISIBLE : View.GONE);
            refreshCustomPills.run();
        };

        for (int i = 0; i < modes.length; i++) {
            final int targetMode = modes[i];
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 9), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 9));
            row.setBackground(UiDesign.createRowRipple(p.ripple));

            View dot = new View(activity);
            modeDots[i] = dot;

            LinearLayout textCol = new LinearLayout(activity);
            textCol.setOrientation(LinearLayout.VERTICAL);

            TextView titleTv = new TextView(activity);
            titleTv.setText(labels[i]);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            modeTitles[i] = titleTv;
            textCol.addView(titleTv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            if (!TextUtils.isEmpty(descs[i])) {
                TextView subTv = new TextView(activity);
                subTv.setText(descs[i]);
                subTv.setTextColor(p.textSecondary);
                subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                subLp.topMargin = AndroidHelpers.dp(activity, 2);
                textCol.addView(subTv, subLp);
            }

            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(activity, 18), AndroidHelpers.dp(activity, 18));
            LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (rtl) {
                dotLp.leftMargin = AndroidHelpers.dp(activity, 12);
                row.addView(textCol, textLp);
                row.addView(dot, dotLp);
            } else {
                dotLp.rightMargin = AndroidHelpers.dp(activity, 12);
                row.addView(dot, dotLp);
                row.addView(textCol, textLp);
            }

            row.setOnClickListener(v -> {
                selectedMode[0] = targetMode;
                if (targetMode != GhostConfig.OVERRIDE_CUSTOM) {
                    GhostConfig.setChatOverride(dialogId, targetMode, chatTitle);
                    if (dialogRef[0] != null) dialogRef[0].dismiss();
                    if (onSaved != null) onSaved.run();
                    AndroidHelpers.showToast(null, Translator.get(Keys.GhostChatOverrideSaved));
                } else {
                    refreshModes.run();
                }
            });
            root.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        LinearLayout.LayoutParams cpLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cpLp.topMargin = AndroidHelpers.dp(activity, 6);
        root.addView(customPanel, cpLp);
        refreshModes.run();

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        String dialogSubtitle = chatTitle;
        if (GhostConfig.isMasterPaused()) {
            String rem = GhostConfig.formatRemainingDuration(GhostConfig.getMasterPauseRemainingMs());
            String pausedNote = Translator.get(Keys.GhostModeStatusPaused)
                    + (rem.isEmpty() ? "" : (" (" + rem + ")"));
            dialogSubtitle = chatTitle + " · " + pausedNote;
        }

        UiDialog.Builder builder = new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.GhostChatModeTitle))
                .setMessage(dialogSubtitle)
                .setScrollableView(scroll)
                .setPositiveButton(Translator.get(Keys.Done), () -> {
                    if (selectedMode[0] == GhostConfig.OVERRIDE_CUSTOM) {
                        GhostConfig.setCustomChatOverride(dialogId, customHide[0], customShow[0], chatTitle);
                    } else {
                        GhostConfig.setChatOverride(dialogId, selectedMode[0], chatTitle);
                    }
                    if (onSaved != null) onSaved.run();
                    AndroidHelpers.showToast(null, Translator.get(Keys.GhostChatOverrideSaved));
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null);

        if (GhostPolicy.shouldHideRead(account, dialogId)) {
            builder.setNeutralButton(Translator.get(Keys.GhostMarkAsRead),
                    () -> triggerManualMarkRead(account, dialogId));
        }
        dialogRef[0] = builder.show();
    }

    private static void styleCapStatePill(Context ctx, UiDesign.Palette p, TextView pill, int state) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(AndroidHelpers.dp(ctx, 10));
        if (state == GhostConfig.STATE_HIDE) {
            pill.setText(Translator.get(Keys.GhostStateHide));
            pill.setTextColor(0xFFFFFFFF);
            bg.setColor(0xFF6D4CE6);
        } else if (state == GhostConfig.STATE_SHOW) {
            pill.setText(Translator.get(Keys.GhostStateShow));
            pill.setTextColor(0xFFFFFFFF);
            bg.setColor(0xFF15803D);
        } else {
            pill.setText(Translator.get(Keys.GhostStateDefault));
            pill.setTextColor(p.textSecondary);
            bg.setColor(p.nativeMutedPillBg);
        }
        pill.setBackground(bg);
    }

    private static void styleRadioDot(Context ctx, UiDesign.Palette p, View v, boolean selected) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        if (selected) {
            bg.setColor(p.accentBlue);
            bg.setStroke(AndroidHelpers.dp(ctx, 2), p.accentBlue);
        } else {
            bg.setColor(0x00000000);
            bg.setStroke(AndroidHelpers.dp(ctx, 2), p.textSecondary);
        }
        v.setBackground(bg);
    }

}
