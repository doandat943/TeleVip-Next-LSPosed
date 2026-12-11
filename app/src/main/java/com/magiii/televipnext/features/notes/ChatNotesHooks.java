package com.magiii.televipnext.features.notes;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.application.AndroidUtilities;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.NativeFeatureNavigator;
import com.magiii.televipnext.settings.ui.ChatNoteEditorSheet;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.vault.VaultDatabase;
import com.magiii.televipnext.vault.VaultModels.ChatNote;
import com.magiii.televipnext.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.virtuals.messenger.LocalDialogCatalog;
import com.magiii.televipnext.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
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
 * Integrates Private Notes directly into {@code ChatActivity} across all 21 Telegram clients:
 * <ul>
 *     <li><b>3-dot overflow menu item</b> ({@code ID_CHAT_MENU_PRIVATE_NOTE = -125}) to add/edit
 *         the private note for the current chat.</li>
 *     <li><b>Floating Pinned Note Banner</b> attached to {@code BaseFragment#fragmentView} with
 *         dynamic {@code translationY} computed below {@code actionBar} and any top-anchored visible
 *         panels (works on both Classic and Liquid Glass), auto-hidden during Search/ActionMode,
 *         with one-tap editing and per-session dismiss.</li>
 * </ul>
 */
public final class ChatNotesHooks {

    // Reserved signed-byte menu ID (-128..-2), distinct from all other TeleVip menu items.
    public static final int ID_CHAT_MENU_PRIVATE_NOTE = -125;
    private static final int TAG_NOTE_BANNER = 0x54564E42;

    private static final Object INIT_LOCK = new Object();
    private static volatile boolean initialized = false;

    private static final Set<Class<?>> HOOKED_CLICK_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final Map<Object, BannerEntry> ACTIVE_BANNERS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> DISMISSED_SESSIONS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final class BannerEntry {
        final WeakReference<Object> chatActivityRef;
        final int account;
        final long dialogId;
        final FrameLayout rootContainer;
        final View headerItemView;
        final View actionBarView;
        final LinearLayout bannerView;
        final TextView noteTextView;
        final View.OnLayoutChangeListener layoutListener;

        BannerEntry(
                Object chatActivityObj,
                int account,
                long dialogId,
                FrameLayout rootContainer,
                View headerItemView,
                View actionBarView,
                LinearLayout bannerView,
                TextView noteTextView,
                View.OnLayoutChangeListener layoutListener) {
            this.chatActivityRef = new WeakReference<>(chatActivityObj);
            this.account = account;
            this.dialogId = dialogId;
            this.rootContainer = rootContainer;
            this.headerItemView = headerItemView;
            this.actionBarView = actionBarView;
            this.bannerView = bannerView;
            this.noteTextView = noteTextView;
            this.layoutListener = layoutListener;
        }
    }

    private ChatNotesHooks() {}

    public static boolean isShowBannerEnabled() {
        if (!ConfigPreferences.isInitialized()) return true;
        return !ConfigPreferences.contains(Keys.ChatNotesShowBanner)
                || ConfigPreferences.getBoolean(Keys.ChatNotesShowBanner);
    }

    public static void setShowBannerEnabled(boolean enabled) {
        if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putBoolean(Keys.ChatNotesShowBanner, enabled);
        }
        refreshAllBanners();
    }

    public static void init() {
        if (initialized) return;
        synchronized (INIT_LOCK) {
            if (initialized) return;
            initialized = true;
            try {
                VaultDatabase.warmCacheAsync();
                ChatNotesProfileHook.init();
                installChatActivityHooks();
            } catch (Throwable t) {
                initialized = false;
                Logger.e(t);
            }
        }
    }

    public static void refreshAllBanners() {
        AndroidUtilities.runOnUIThread(() -> {
            List<BannerEntry> snapshot;
            synchronized (ACTIVE_BANNERS) {
                snapshot = new ArrayList<>(ACTIVE_BANNERS.values());
            }
            for (BannerEntry entry : snapshot) {
                if (entry != null) {
                    syncBanner(entry);
                }
            }
        });
    }

    public static boolean openChat(Activity activity, long dialogId) {
        if (activity == null || activity.isFinishing() || dialogId == 0L) return false;
        try {
            Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            if (chatCls == null) return false;
            Constructor<?> ctor = chatCls.getDeclaredConstructor(Bundle.class);
            ctor.setAccessible(true);
            Bundle args = new Bundle();
            if (dialogId > 0L) {
                if ((dialogId & 0x4000000000000000L) != 0L) {
                    args.putInt("enc_id", (int) (dialogId & 0xFFFFFFFFL));
                } else {
                    args.putLong("user_id", dialogId);
                }
            } else {
                args.putLong("chat_id", -dialogId);
            }
            Object fragment = ctor.newInstance(args);
            return NativeFeatureNavigator.presentFragment(activity, fragment, false, false);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static void installChatActivityHooks() {
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;

        String createViewName = Obfuscate.getMethodName("ChatActivity", "createView");
        Method createViewMethod = ReflectHelper.findMethodInHierarchy(chatCls, createViewName, Context.class);
        if (createViewMethod != null) {
            HMethod.hookMethod(createViewMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    try {
                        ChatActivity chat = new ChatActivity(param.thisObject);
                        long dialogId = chat.getDialogId();
                        int account = chat.getCurrentAccount();
                        if (dialogId == 0L) return;

                        ActionBarMenuItem headerItem = chat.getHeaderItem();
                        Object headerObj = headerItem.getActionBarMenuItem();
                        if (headerObj != null) {
                            int icon = SettingsIconResolver.resolveDrawableId(
                                    "msg_edit", "msg_log", "msg_list", "msg_info");
                            headerItem.lazilyAddSubItem(
                                    ID_CHAT_MENU_PRIVATE_NOTE, icon, Translator.get(Keys.PrivateChatNote));
                        }

                        Object actionBar = chat.getActionBar();
                        if (actionBar != null) {
                            String cbField = Obfuscate.getFieldName("ActionBar", "actionBarMenuOnItemClick");
                            if (ReflectHelper.findFieldIfExists(actionBar.getClass(), cbField) != null) {
                                Object listener = ReflectHelper.getObjectField(actionBar, cbField);
                                if (listener != null) {
                                    hookOnItemClick(listener.getClass());
                                }
                            }
                        }

                        attachPinnedNoteBanner(param.thisObject, account, dialogId,
                                headerObj instanceof View ? (View) headerObj : null,
                                actionBar instanceof View ? (View) actionBar : null);
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            });
        }

        String onResumeName = Obfuscate.getMethodName("BaseFragment", "onResume");
        Method onResumeMethod = ReflectHelper.findMethodInHierarchy(chatCls, onResumeName);
        if (onResumeMethod != null) {
            HMethod.hookMethod(onResumeMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    BannerEntry entry = ACTIVE_BANNERS.get(param.thisObject);
                    if (entry != null) {
                        syncBanner(entry);
                    }
                }
            });
        }

        String onDestroyName = Obfuscate.getMethodName("BaseFragment", "onFragmentDestroy");
        Method onDestroyMethod = ReflectHelper.findMethodInHierarchy(chatCls, onDestroyName);
        if (onDestroyMethod != null) {
            HMethod.hookMethod(onDestroyMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    cleanupChatBanner(param.thisObject);
                }
            });
        }
    }

    private static void hookOnItemClick(Class<?> listenerCls) {
        if (listenerCls == null || !HOOKED_CLICK_CLASSES.add(listenerCls)) return;
        String onItemClickName = Obfuscate.getMethodName("ActionBar$ActionBarMenuOnItemClick", "onItemClick");
        Method m = ReflectHelper.findMethodInHierarchy(listenerCls, onItemClickName, int.class);
        if (m == null && !"onItemClick".equals(onItemClickName)) {
            m = ReflectHelper.findMethodInHierarchy(listenerCls, "onItemClick", int.class);
        }
        if (m == null) return;

        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof Integer)) {
                    return;
                }
                if (((Integer) param.args[0]) != ID_CHAT_MENU_PRIVATE_NOTE) return;
                param.setResult(null);
                try {
                    Object chatObj = resolveEnclosingChatActivity(param.thisObject);
                    if (chatObj == null) return;
                    ChatActivity chat = new ChatActivity(chatObj);
                    long dialogId = chat.getDialogId();
                    int account = chat.getCurrentAccount();
                    if (dialogId == 0L) return;

                    Activity act = Utils.getCurrentActivity();
                    if (act == null || act.isFinishing()) return;
                    String title = LocalDialogCatalog.resolvePeerTitle(dialogId);
                    DISMISSED_SESSIONS.remove(chatObj);
                    ChatNoteEditorSheet.show(act, account, dialogId, title, () -> {
                        refreshAllBanners();
                        ChatNotesProfileHook.refreshVisibleProfiles();
                    });
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static void attachPinnedNoteBanner(
            Object chatActivityObj, int account, long dialogId, View headerItemView, View actionBarView) {
        View fragView = getFragmentView(chatActivityObj);
        if (!(fragView instanceof FrameLayout)) return;
        FrameLayout root = (FrameLayout) fragView;
        Context ctx = root.getContext();
        if (ctx == null) return;

        cleanupChatBanner(chatActivityObj);

        boolean light = Theme.isLight();
        boolean rtl = Translator.isRtl();
        UiDesign.Palette p = UiDesign.Palette.of(light);
        Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);

        LinearLayout banner = new LinearLayout(ctx);
        banner.setTag(TAG_NOTE_BANNER);
        banner.setOrientation(LinearLayout.HORIZONTAL);
        banner.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setPadding(dp(ctx, 12), dp(ctx, 8), dp(ctx, 12), dp(ctx, 8));
        banner.setElevation(dp(ctx, 3));
        banner.setClipToOutline(true);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(ctx, 12));
        bg.setColor(light ? Color.argb(242, 255, 251, 235) : Color.argb(240, 42, 38, 28));
        bg.setStroke(Math.max(1, dp(ctx, 0.8f)),
                light ? Color.argb(90, 217, 155, 0) : Color.argb(100, 245, 195, 68));
        banner.setBackground(bg);
        banner.setForeground(UiDesign.createPillRippleOverlay(p.ripple, dp(ctx, 12)));

        TextView pinBadge = new TextView(ctx);
        pinBadge.setText("\uD83D\uDCCC");
        pinBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        LinearLayout.LayoutParams pinLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) pinLp.leftMargin = dp(ctx, 8);
        else pinLp.rightMargin = dp(ctx, 8);

        TextView noteTv = new TextView(ctx);
        noteTv.setTextColor(light ? Color.rgb(66, 46, 6) : Color.rgb(252, 235, 185));
        noteTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        noteTv.setTypeface(mediumTf);
        noteTv.setMaxLines(2);
        noteTv.setEllipsize(TextUtils.TruncateAt.END);
        noteTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        noteTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        TextView closeBtn = new TextView(ctx);
        closeBtn.setText("\u00D7");
        closeBtn.setTextColor(light ? Color.rgb(138, 102, 20) : Color.rgb(220, 195, 130));
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        closeBtn.setGravity(Gravity.CENTER);
        closeBtn.setPadding(dp(ctx, 8), dp(ctx, 2), dp(ctx, 8), dp(ctx, 2));
        final WeakReference<Object> chatWeakRef = new WeakReference<>(chatActivityObj);
        closeBtn.setOnClickListener(v -> {
            Object chatObj = chatWeakRef.get();
            if (chatObj != null) {
                DISMISSED_SESSIONS.put(chatObj, Boolean.TRUE);
            }
            banner.setVisibility(View.GONE);
        });

        if (rtl) {
            banner.addView(closeBtn);
            banner.addView(noteTv, noteLp);
            banner.addView(pinBadge, pinLp);
        } else {
            banner.addView(pinBadge, pinLp);
            banner.addView(noteTv, noteLp);
            banner.addView(closeBtn);
        }

        banner.setOnClickListener(v -> {
            Activity act = Utils.getCurrentActivity();
            if (act == null || act.isFinishing()) return;
            String title = LocalDialogCatalog.resolvePeerTitle(dialogId);
            ChatNoteEditorSheet.show(act, account, dialogId, title, () -> {
                refreshAllBanners();
                ChatNotesProfileHook.refreshVisibleProfiles();
            });
        });

        banner.setVisibility(View.GONE);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        lp.leftMargin = dp(ctx, 10);
        lp.rightMargin = dp(ctx, 10);
        root.addView(banner, lp);

        final BannerEntry[] holder = new BannerEntry[1];
        View.OnLayoutChangeListener listener = (v, l, t, r, b, ol, ot, or, ob) -> {
            if (holder[0] != null) {
                updateBannerPositionAndVisibility(holder[0]);
            }
        };
        root.addOnLayoutChangeListener(listener);
        if (actionBarView != null) actionBarView.addOnLayoutChangeListener(listener);

        BannerEntry entry = new BannerEntry(
                chatActivityObj, account, dialogId, root, headerItemView, actionBarView, banner, noteTv, listener);
        holder[0] = entry;
        ACTIVE_BANNERS.put(chatActivityObj, entry);
        syncBanner(entry);
    }

    private static void syncBanner(BannerEntry entry) {
        if (entry == null || entry.bannerView == null) return;
        Object chatObj = entry.chatActivityRef.get();
        if (chatObj == null || !isShowBannerEnabled() || Boolean.TRUE.equals(DISMISSED_SESSIONS.get(chatObj))) {
            setBannerVisibilitySafe(entry, View.GONE, false);
            return;
        }
        ChatNote note = VaultDatabase.getNoteFast(entry.account, entry.dialogId);
        if (note == null || !note.pinned || note.noteText.trim().isEmpty()) {
            setBannerVisibilitySafe(entry, View.GONE, false);
            return;
        }
        String trimmed = note.noteText.trim();
        if (!TextUtils.equals(entry.noteTextView.getText(), trimmed)) {
            entry.noteTextView.setText(trimmed);
        }
        updateBannerPositionAndVisibility(entry);
    }

    private static void updateBannerPositionAndVisibility(BannerEntry entry) {
        if (entry == null || entry.bannerView == null) return;
        Object chatObj = entry.chatActivityRef.get();
        if (chatObj == null || !isShowBannerEnabled() || Boolean.TRUE.equals(DISMISSED_SESSIONS.get(chatObj))) {
            setBannerVisibilitySafe(entry, View.GONE, false);
            return;
        }
        ChatNote note = VaultDatabase.getNoteFast(entry.account, entry.dialogId);
        if (note == null || !note.pinned || note.noteText.trim().isEmpty()) {
            setBannerVisibilitySafe(entry, View.GONE, false);
            return;
        }
        // Auto-hide when ChatActivity enters Search or ActionMode (headerItem hidden)
        if (entry.headerItemView != null && entry.headerItemView.getVisibility() != View.VISIBLE) {
            setBannerVisibilitySafe(entry, View.GONE, false);
            return;
        }

        int topOffset = computeTopPanelBottom(entry);
        float targetY = topOffset + dp(entry.bannerView.getContext(), 6);
        if (Math.abs(entry.bannerView.getTranslationY() - targetY) > 0.5f) {
            entry.bannerView.setTranslationY(targetY);
        }
        setBannerVisibilitySafe(entry, View.VISIBLE, true);
    }

    private static void setBannerVisibilitySafe(BannerEntry entry, int targetVis, boolean ensureFront) {
        LinearLayout banner = entry.bannerView;
        FrameLayout root = entry.rootContainer;
        if (banner == null || root == null) return;
        boolean visDiffers = banner.getVisibility() != targetVis;
        boolean needsFront = ensureFront
                && root.getChildCount() > 1
                && root.indexOfChild(banner) != root.getChildCount() - 1;
        if (!visDiffers && !needsFront) return;

        Runnable apply = () -> {
            if (banner.getVisibility() != targetVis) {
                banner.setVisibility(targetVis);
            }
            if (ensureFront
                    && root.getChildCount() > 1
                    && root.indexOfChild(banner) != root.getChildCount() - 1) {
                banner.bringToFront();
            }
        };
        if (banner.isInLayout() || root.isInLayout()) {
            banner.post(apply);
        } else {
            apply.run();
        }
    }

    private static int computeTopPanelBottom(BannerEntry entry) {
        int maxBottom = 0;
        if (entry.actionBarView != null && entry.actionBarView.getVisibility() == View.VISIBLE) {
            int abBottom = Math.round(entry.actionBarView.getBottom() + entry.actionBarView.getTranslationY());
            if (abBottom > maxBottom) maxBottom = abBottom;
        }
        // Check pinned message bar / top panels inside fragmentView (height <= 96dp and near top)
        Context ctx = entry.rootContainer.getContext();
        int maxPanelHeight = dp(ctx, 96);
        int maxTopAnchor = maxBottom + dp(ctx, 140);
        int childCount = entry.rootContainer.getChildCount();
        for (int i = 0; i < childCount; i++) {
            View child = entry.rootContainer.getChildAt(i);
            if (child == null || child == entry.bannerView || child == entry.actionBarView) continue;
            if (child.getVisibility() != View.VISIBLE || child.getAlpha() < 0.1f) continue;
            int h = child.getHeight();
            if (h <= 0 || h > maxPanelHeight) continue;
            int top = Math.round(child.getTop() + child.getTranslationY());
            int bottom = top + h;
            if (top >= 0 && top <= maxTopAnchor && bottom > maxBottom && bottom < maxTopAnchor + maxPanelHeight) {
                maxBottom = bottom;
            }
        }
        if (maxBottom <= 0) {
            maxBottom = dp(ctx, 88);
        }
        return maxBottom;
    }

    private static void cleanupChatBanner(Object chatActivityObj) {
        if (chatActivityObj == null) return;
        BannerEntry prev = ACTIVE_BANNERS.remove(chatActivityObj);
        DISMISSED_SESSIONS.remove(chatActivityObj);
        if (prev != null) {
            try {
                prev.rootContainer.removeOnLayoutChangeListener(prev.layoutListener);
                if (prev.actionBarView != null) {
                    prev.actionBarView.removeOnLayoutChangeListener(prev.layoutListener);
                }
                prev.rootContainer.removeView(prev.bannerView);
            } catch (Throwable ignored) {}
        }
    }

    private static View getFragmentView(Object fragmentObj) {
        if (fragmentObj == null) return null;
        try {
            String mapped = Obfuscate.getFieldName("BaseFragment", "fragmentView");
            Field f = ReflectHelper.findFieldIfExists(fragmentObj.getClass(), mapped);
            if (f == null && !"fragmentView".equals(mapped)) {
                f = ReflectHelper.findFieldIfExists(fragmentObj.getClass(), "fragmentView");
            }
            if (f != null) {
                f.setAccessible(true);
                Object v = f.get(fragmentObj);
                if (v instanceof View) return (View) v;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static Object resolveEnclosingChatActivity(Object listenerObj) {
        if (listenerObj == null) return null;
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return null;
        for (Class<?> c = listenerObj.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && chatCls.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        Object v = f.get(listenerObj);
                        if (v != null) return v;
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }

    private static int dp(Context ctx, float dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }
}
