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
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.application.AndroidUtilities;
import com.magiii.televipnext.application.ApplicationLoaderHook;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.ui.UiChatPickerPage;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiDialog;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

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
    // Distinct from ChatHook (-117/-118), MessageFilterHooks (-119), ShowDeletedMessages (-120),
    // and GhostQuickToggle (-121/-122).
    static final int ID_GHOST_MARK_READ = -123;
    static final int ID_GHOST_CHAT_MODE = -124;
    private static final int GHOST_CHAT_HEADER_ITEM_ID = -94311;
    private static final int TAG_CHAT_HEADER_BADGE = 0x54564742;
    private static final int TAG_MENU_LAYOUT_LISTENER = 0x5456474C;
    private static final int TAG_AVATAR_LAYOUT_LISTENER = 0x54564741;
    private static final int TAG_ORIG_RIGHT_MARGIN = 0x54564752;

    private static volatile boolean initialized = false;
    private static final Set<Class<?>> HOOKED_CLICK_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final Map<Integer, Long> ACTIVE_DIALOGS = new ConcurrentHashMap<>();
    private static final Map<Object, HeaderBadgeEntry> HEADER_BADGES =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final class HeaderBadgeEntry {
        final int account;
        final long dialogId;
        final View badgeView;
        final GhostStatusIconDrawable drawable;
        final View headerAnchor;
        final ViewGroup menu;

        HeaderBadgeEntry(
                int account,
                long dialogId,
                View badgeView,
                GhostStatusIconDrawable drawable,
                View headerAnchor,
                ViewGroup menu) {
            this.account = account;
            this.dialogId = dialogId;
            this.badgeView = badgeView;
            this.drawable = drawable;
            this.headerAnchor = headerAnchor;
            this.menu = menu;
        }
    }

    private GhostChatMenu() {}

    public static long getActiveDialogId(int account) {
        Long val = ACTIVE_DIALOGS.get(account);
        return val != null ? val : 0L;
    }

    public static void refreshAllBadges() {
        AndroidUtilities.runOnUIThread(() -> {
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
            String createViewName = Obfuscate.getMethodName("ChatActivity", "createView");
            Method createViewMethod = ReflectHelper.findMethodInHierarchy(chatCls, createViewName, Context.class);
            if (createViewMethod == null) {
                initialized = false;
                return;
            }

            HMethod.hookMethod(createViewMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    try {
                        ChatActivity chat = new ChatActivity(param.thisObject);
                        long dialogId = chat.getDialogId();
                        int account = chat.getCurrentAccount();
                        if (dialogId != 0L) {
                            ACTIVE_DIALOGS.put(account, dialogId);
                        }
                        if (dialogId == 0L) return;

                        ActionBarMenuItem headerItem = chat.getHeaderItem();
                        Object headerObj = headerItem.getActionBarMenuItem();
                        if (headerObj instanceof View) {
                            attachHeaderIndicatorBadge(param.thisObject, account, dialogId, (View) headerObj);
                        }

                        if (!GhostPolicy.shouldShowChatMenuControls(dialogId)) {
                            return;
                        }

                        if (headerObj != null) {
                            if (GhostPolicy.shouldHideRead(account, dialogId)) {
                                int readIcon = SettingsIconResolver.resolveDrawableId(
                                        "msg_markread", "msg_seen", "msg_select");
                                headerItem.lazilyAddSubItem(
                                        ID_GHOST_MARK_READ, readIcon, Translator.get(Keys.GhostMarkAsRead));
                            }
                            int ghostIcon = SettingsIconResolver.resolveDrawableId(
                                    "msg_stories_stealth", "msg_stories_stealth2", "msg_mask", "msg_secret", "msg_info");
                            headerItem.lazilyAddSubItem(
                                    ID_GHOST_CHAT_MODE, ghostIcon, Translator.get(Keys.GhostModeSettings));
                        }

                        Object actionBar = chat.getActionBar();
                        if (actionBar == null) return;
                        String cbField = Obfuscate.getFieldName("ActionBar", "actionBarMenuOnItemClick");
                        if (ReflectHelper.findFieldIfExists(actionBar.getClass(), cbField) == null) return;
                        Object listener = ReflectHelper.getObjectField(actionBar, cbField);
                        if (listener != null) {
                            hookOnItemClick(listener.getClass());
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            });

            String onResumeName = Obfuscate.getMethodName("BaseFragment", "onResume");
            Method onResumeMethod = ReflectHelper.findMethodInHierarchy(chatCls, onResumeName);
            if (onResumeMethod != null) {
                HMethod.hookMethod(onResumeMethod, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        try {
                            GhostConfig.checkAndAutoResumeMasterPause();
                            ChatActivity chat = new ChatActivity(param.thisObject);
                            long dialogId = chat.getDialogId();
                            if (dialogId != 0L) {
                                ACTIVE_DIALOGS.put(chat.getCurrentAccount(), dialogId);
                            }
                            HeaderBadgeEntry entry = HEADER_BADGES.get(param.thisObject);
                            if (entry != null) {
                                syncHeaderBadge(entry);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }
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
        attachMenuLayoutSync(menu, entry);
        syncHeaderBadge(entry);
    }

    private static void attachMenuLayoutSync(ViewGroup menu, HeaderBadgeEntry entry) {
        if (menu == null || entry == null) return;
        Object prev = menu.getTag(TAG_MENU_LAYOUT_LISTENER);
        if (prev instanceof View.OnLayoutChangeListener) {
            menu.removeOnLayoutChangeListener((View.OnLayoutChangeListener) prev);
        }
        View.OnLayoutChangeListener listener = (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (entry.badgeView == null || entry.headerAnchor == null) return;
            boolean anchorShown = entry.headerAnchor.getVisibility() == View.VISIBLE
                    && entry.headerAnchor.getAlpha() > 0.05f;
            boolean wantVisible = shouldDisplayBadge(entry) && anchorShown;
            int targetVis = wantVisible ? View.VISIBLE : View.GONE;
            if (entry.badgeView.getVisibility() != targetVis) {
                entry.badgeView.post(() -> {
                    if (entry.badgeView.getVisibility() != targetVis) {
                        entry.badgeView.setVisibility(targetVis);
                        syncAvatarContainerMargin(entry, wantVisible);
                        GhostQuickToggle.requestLayoutUp(menu);
                    }
                });
            } else {
                syncAvatarContainerMargin(entry, wantVisible);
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
        if (entry == null || entry.badgeView == null) return;
        int oldVis = entry.badgeView.getVisibility();

        boolean anchorShown = entry.headerAnchor == null
                || (entry.headerAnchor.getVisibility() == View.VISIBLE && entry.headerAnchor.getAlpha() > 0.05f);
        if (!shouldDisplayBadge(entry) || !anchorShown) {
            entry.badgeView.setVisibility(View.GONE);
            syncAvatarContainerMargin(entry, false);
            if (oldVis != View.GONE && entry.menu != null) {
                GhostQuickToggle.requestLayoutUp(entry.menu);
            }
            return;
        }

        boolean paused = GhostConfig.isMasterPaused();
        GhostConfig.OverrideEntry ov = GhostConfig.getOverrideEntry(entry.dialogId);
        int mode = ov != null ? ov.mode : GhostConfig.OVERRIDE_DEFAULT;

        if (paused || mode == GhostConfig.OVERRIDE_ALWAYS_VISIBLE) {
            entry.drawable.setState(GhostStatusIconDrawable.STATE_PAUSED);
        } else if (mode == GhostConfig.OVERRIDE_CUSTOM) {
            entry.drawable.setState(GhostStatusIconDrawable.STATE_CUSTOM);
        } else {
            entry.drawable.setState(GhostStatusIconDrawable.STATE_ACTIVE);
        }

        entry.badgeView.setVisibility(View.VISIBLE);
        if (entry.headerAnchor != null) {
            entry.badgeView.setAlpha(entry.headerAnchor.getAlpha());
        }

        ImageView anchorImg = GhostQuickToggle.findFirstImageView(entry.headerAnchor);
        ImageView badgeImg = GhostQuickToggle.findFirstImageView(entry.badgeView);
        ColorFilter cf = anchorImg != null ? anchorImg.getColorFilter() : null;
        if (cf != null) {
            if (badgeImg != null && badgeImg.getColorFilter() != cf) {
                badgeImg.setColorFilter(cf);
            }
            if (entry.drawable.getColorFilter() != cf) {
                entry.drawable.setColorFilter(cf);
            }
        } else if (badgeImg != null && badgeImg.getColorFilter() != null
                && entry.drawable.getColorFilter() != badgeImg.getColorFilter()) {
            entry.drawable.setColorFilter(badgeImg.getColorFilter());
        }

        syncAvatarContainerMargin(entry, true);
        if (oldVis != View.VISIBLE && entry.menu != null) {
            GhostQuickToggle.requestLayoutUp(entry.menu);
        }
    }

    /**
     * Adjusts {@code ChatAvatarContainer}'s rightMargin by our Ghost button's net width so long
     * chat titles ellipsize cleanly inside Telegram's center title area (both Liquid Glass and
     * Classic ActionBar) and never collide with the Ghost button.
     */
    private static void syncAvatarContainerMargin(HeaderBadgeEntry entry, boolean badgeVisible) {
        if (entry == null || entry.menu == null || !(entry.menu.getParent() instanceof ViewGroup)) return;
        ViewGroup actionBar = (ViewGroup) entry.menu.getParent();
        Context ctx = actionBar.getContext();
        if (ctx == null) return;

        View avatarContainer = findChatAvatarContainer(actionBar, entry.menu, ctx);
        if (avatarContainer == null) return;
        attachAvatarLayoutSync(avatarContainer, entry);
        ViewGroup.LayoutParams rawLp = avatarContainer.getLayoutParams();
        if (!(rawLp instanceof ViewGroup.MarginLayoutParams)) return;
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) rawLp;

        Integer origTag = avatarContainer.getTag(TAG_ORIG_RIGHT_MARGIN) instanceof Integer
                ? (Integer) avatarContainer.getTag(TAG_ORIG_RIGHT_MARGIN)
                : null;
        if (origTag == null) {
            origTag = lp.rightMargin;
            avatarContainer.setTag(TAG_ORIG_RIGHT_MARGIN, origTag);
        }

        int extraPx = 0;
        if (badgeVisible) {
            int netW = entry.badgeView.getWidth();
            if (netW <= 0) {
                netW = entry.badgeView.getMeasuredWidth();
            }
            if (netW > 0) {
                ViewGroup.LayoutParams blp = entry.badgeView.getLayoutParams();
                if (blp instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams bml = (ViewGroup.MarginLayoutParams) blp;
                    netW += bml.leftMargin + bml.rightMargin;
                }
                extraPx = Math.max(dp(ctx, 40), Math.min(dp(ctx, 56), netW + dp(ctx, 6)));
            } else {
                extraPx = dp(ctx, 44);
            }
        }

        final int desiredRightMargin = origTag + extraPx;
        if (lp.rightMargin == desiredRightMargin) return;

        Runnable apply = () -> {
            ViewGroup.LayoutParams cur = avatarContainer.getLayoutParams();
            if (cur instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) cur;
                if (mlp.rightMargin != desiredRightMargin) {
                    mlp.rightMargin = desiredRightMargin;
                    avatarContainer.setLayoutParams(mlp);
                }
            }
        };
        if (actionBar.isInLayout() || avatarContainer.isInLayout()) {
            avatarContainer.post(apply);
        } else {
            apply.run();
        }
    }

    /**
     * Re-applies {@code ChatAvatarContainer}'s rightMargin whenever Telegram replaces its
     * {@code LayoutParams} (e.g. {@code ChatActivity#setInPreviewMode} right after {@code createView}).
     */
    private static void attachAvatarLayoutSync(View avatarContainer, HeaderBadgeEntry entry) {
        if (avatarContainer == null || entry == null) return;
        Object prev = avatarContainer.getTag(TAG_AVATAR_LAYOUT_LISTENER);
        if (prev instanceof AvatarLayoutListener && ((AvatarLayoutListener) prev).entry == entry) {
            return;
        }
        if (prev instanceof View.OnLayoutChangeListener) {
            avatarContainer.removeOnLayoutChangeListener((View.OnLayoutChangeListener) prev);
        }
        AvatarLayoutListener listener = new AvatarLayoutListener(entry);
        avatarContainer.setTag(TAG_AVATAR_LAYOUT_LISTENER, listener);
        avatarContainer.addOnLayoutChangeListener(listener);
    }

    private static final class AvatarLayoutListener implements View.OnLayoutChangeListener {
        final HeaderBadgeEntry entry;

        AvatarLayoutListener(HeaderBadgeEntry entry) {
            this.entry = entry;
        }

        @Override
        public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
            boolean wantVisible = entry.badgeView != null && entry.badgeView.getVisibility() == View.VISIBLE;
            syncAvatarContainerMargin(entry, wantVisible);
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
        int minLeft = dp(ctx, 36);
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

    // -------------------------------------------------------------------------
    // 3-dot Overflow Menu Click Hook
    // -------------------------------------------------------------------------

    private static void hookOnItemClick(Class<?> listenerCls) {
        if (listenerCls == null || !HOOKED_CLICK_CLASSES.add(listenerCls)) return;
        try {
            String onItemClickName = Obfuscate.getMethodName("ActionBar$ActionBarMenuOnItemClick", "onItemClick");
            Method m = ReflectHelper.findMethodExactIfExists(listenerCls, onItemClickName, int.class);
            if (m == null) {
                HOOKED_CLICK_CLASSES.remove(listenerCls);
                return;
            }
            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    try {
                        if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof Integer)) {
                            return;
                        }
                        int id = (Integer) param.args[0];
                        if (id != ID_GHOST_MARK_READ && id != ID_GHOST_CHAT_MODE) {
                            return;
                        }
                        Object outerChat = resolveOuterChatActivity(param.thisObject);
                        if (outerChat == null) return;

                        param.setResult(null);
                        ChatActivity chat = new ChatActivity(outerChat);
                        long dialogId = chat.getDialogId();
                        int account = chat.getCurrentAccount();
                        if (dialogId == 0L) return;

                        if (id == ID_GHOST_MARK_READ) {
                            triggerManualMarkRead(account, dialogId);
                        } else {
                            showPerChatGhostDialog(account, dialogId);
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            });
        } catch (Throwable t) {
            HOOKED_CLICK_CLASSES.remove(listenerCls);
            Logger.e(t);
        }
    }

    private static void triggerManualMarkRead(int account, long dialogId) {
        GhostActions.markDialogReadNow(
                account,
                dialogId,
                null,
                () -> showToast(Translator.get(Keys.GhostMarkedAsRead)),
                () -> showToast(Translator.get(Keys.GhostMarkAsReadFailed)));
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
        Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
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
        panelBg.setCornerRadius(dp(activity, 12));
        customPanel.setBackground(panelBg);
        customPanel.setClipToOutline(true);
        customPanel.setPadding(dp(activity, 12), dp(activity, 6), dp(activity, 12), dp(activity, 6));

        final int[] capBits = {
                GhostConfig.CAP_READ,
                GhostConfig.CAP_TYPING_TEXT,
                GhostConfig.CAP_TYPING_MEDIA,
                GhostConfig.CAP_STORY
        };
        final String[] capLabels = {
                Translator.get(Keys.GhostCapRead),
                Translator.get(Keys.GhostCapTyping),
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
            capRow.setPadding(dp(activity, 4), dp(activity, 7), dp(activity, 4), dp(activity, 7));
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
            pill.setPadding(dp(activity, 10), dp(activity, 4), dp(activity, 10), dp(activity, 4));
            capPills[i] = pill;

            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (rtl) {
                pillLp.rightMargin = dp(activity, 8);
                capRow.addView(pill, pillLp);
                capRow.addView(nameTv, nameLp);
            } else {
                nameLp.rightMargin = dp(activity, 8);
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
            row.setPadding(dp(activity, 8), dp(activity, 9), dp(activity, 8), dp(activity, 9));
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
                subLp.topMargin = dp(activity, 2);
                textCol.addView(subTv, subLp);
            }

            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(activity, 18), dp(activity, 18));
            LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (rtl) {
                dotLp.leftMargin = dp(activity, 12);
                row.addView(textCol, textLp);
                row.addView(dot, dotLp);
            } else {
                dotLp.rightMargin = dp(activity, 12);
                row.addView(dot, dotLp);
                row.addView(textCol, textLp);
            }

            row.setOnClickListener(v -> {
                selectedMode[0] = targetMode;
                if (targetMode != GhostConfig.OVERRIDE_CUSTOM) {
                    GhostConfig.setChatOverride(dialogId, targetMode, chatTitle);
                    if (dialogRef[0] != null) dialogRef[0].dismiss();
                    if (onSaved != null) onSaved.run();
                    showToast(Translator.get(Keys.GhostChatOverrideSaved));
                } else {
                    refreshModes.run();
                }
            });
            root.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        LinearLayout.LayoutParams cpLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cpLp.topMargin = dp(activity, 6);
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
                    showToast(Translator.get(Keys.GhostChatOverrideSaved));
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
        bg.setCornerRadius(dp(ctx, 10));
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
            bg.setStroke(dp(ctx, 2), p.accentBlue);
        } else {
            bg.setColor(0x00000000);
            bg.setStroke(dp(ctx, 2), p.textSecondary);
        }
        v.setBackground(bg);
    }

    private static int dp(Context ctx, float dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    private static void showToast(String message) {
        if (message == null || message.isEmpty()) return;
        AndroidUtilities.runOnUIThread(() -> {
            try {
                Context ctx = Utils.getCurrentActivity();
                if (ctx == null) ctx = ApplicationLoaderHook.getApplicationContext();
                if (ctx != null) {
                    Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show();
                }
            } catch (Throwable ignored) {}
        });
    }

    private static Object resolveOuterChatActivity(Object listener) {
        if (listener == null) return null;
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return null;

        for (Class<?> c = listener.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == chatCls) {
                    try {
                        f.setAccessible(true);
                        Object val = f.get(listener);
                        if (chatCls.isInstance(val)) return val;
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }
}
