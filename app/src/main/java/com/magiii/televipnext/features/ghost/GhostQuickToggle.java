package com.magiii.televipnext.features.ghost;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.ColorFilter;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.features.menus.PopupMenuStyler;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.pipelines.FragmentLifecyclePipeline;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.pipelines.ActiveDialogsTracker;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
/**
 * Integrates Ghost Mode into {@code DialogsActivity} (chat list) across all 21 clients:
 * <ul>
 *     <li><b>Master Quick Toggle</b>: clickable Ghost icon on the chat list top bar that pauses/resumes
 *     the entire Ghost Mode suite in one tap while remembering every sub-toggle and per-chat rule.</li>
 *     <li><b>Native chat-list Mark as Read passthrough</b>: hooks {@code performSelectedDialogsAction}
 *     so Telegram's built-in Mark as Read (action {@code 101}) pushes read receipts to Telegram's server
 *     and clears local watermarks even when Ghost Mode is active.</li>
 *     <li><b>ActionMode Ghost actions</b>: adds explicit <i>Mark as read</i> ({@code -121}) and
 *     <i>Ghost Mode</i> ({@code -122}) sub-items to the chat-list selection overflow menu so users can
 *     mark already-peeked chats read on the server or edit per-chat Ghost rules without opening them.</li>
 * </ul>
 */
public final class GhostQuickToggle {

    private static final int GHOST_TOPBAR_ITEM_ID = -94309;
    private static final int SEARCH_BUTTON_TAG = -47;
    private static final int ACTION_NATIVE_MARK_READ = 101;
    // Signed byte range (-128..-2) for R8 byte-narrowed ActionBarMenuItem$Item.id compatibility.
    static final int ID_DIALOGS_MARK_READ = -121;
    static final int ID_DIALOGS_GHOST_MODE = -122;
    private static final int TAG_ACTION_MODE_INJECTED = 0x5456474D;

    private static volatile boolean initialized = false;

    private static final Map<Object, TopBarEntry> ENTRIES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<Class<?>> HOOKED_CLICK_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final Map<Object, WeakReference<Object>> LISTENER_TO_DIALOGS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final class TopBarEntry {
        final WeakReference<View> buttonViewRef;
        final WeakReference<GhostStatusIconDrawable> drawableRef;

        TopBarEntry(View buttonView, GhostStatusIconDrawable drawable) {
            this.buttonViewRef = buttonView != null ? new WeakReference<>(buttonView) : null;
            this.drawableRef = drawable != null ? new WeakReference<>(drawable) : null;
        }

        View getButtonView() {
            return buttonViewRef != null ? buttonViewRef.get() : null;
        }

        GhostStatusIconDrawable getDrawable() {
            return drawableRef != null ? drawableRef.get() : null;
        }
    }

    private GhostQuickToggle() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
            if (dialogsCls == null) {
                initialized = false;
                return;
            }
            hookTopBar(dialogsCls);
            hookActionMode(dialogsCls);
            hookPerformSelectedDialogsAction(dialogsCls);
        } catch (Throwable t) {
            initialized = false;
            Logger.e(t);
        }
    }

    public static void refreshAll() {
        MainThread.post(() -> {
            List<Object> snapshot = ActiveDialogsTracker.getLiveDialogs();
            for (Object dialogs : snapshot) {
                if (dialogs == null) continue;
                try {
                    if (shouldShowTopBarButton()) {
                        ensureTopBarButton(dialogs, null);
                    }
                    syncTopBarState(dialogs);
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    // -------------------------------------------------------------------------
    // Feature 1: Top-bar Master Quick Toggle on DialogsActivity
    // -------------------------------------------------------------------------

    private static void hookTopBar(Class<?> dialogsCls) {
        String createViewName = Obfuscate.getMethodName("DialogsActivity", "createView");
        Method createViewMethod = ReflectHelper.findMethodExactIfExists(dialogsCls, createViewName, Context.class);
        if (createViewMethod == null && !"createView".equals(createViewName)) {
            createViewMethod = ReflectHelper.findMethodExactIfExists(dialogsCls, "createView", Context.class);
        }
        if (createViewMethod != null) {
            createViewMethod.setAccessible(true);
            HMethod.hookMethod(createViewMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    ENTRIES.remove(param.thisObject);
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    ActiveDialogsTracker.recordDialogs(param.thisObject);
                    if (shouldShowTopBarButton()) {
                        ensureTopBarButton(param.thisObject, (Context) param.args[0]);
                    }
                    syncTopBarState(param.thisObject);
                }
            });
        }

        String updateHeaderVis = Obfuscate.getMethodName("DialogsActivity", "updateHeaderVisibility");
        if (updateHeaderVis != null && ReflectHelper.findMethodExactIfExists(dialogsCls, updateHeaderVis) != null) {
            HMethod.hookMethod(dialogsCls, updateHeaderVis, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    ActiveDialogsTracker.recordDialogs(param.thisObject);
                    if (shouldShowTopBarButton()) {
                        ensureTopBarButton(param.thisObject, null);
                    }
                    syncTopBarState(param.thisObject);
                }
            });
        }

        FragmentLifecyclePipeline.registerOnResumeAfter(frag -> {
            if (!dialogsCls.isInstance(frag)) return;
            GhostConfig.checkAndAutoResumeMasterPause();
            ActiveDialogsTracker.recordDialogs(frag);
            if (shouldShowTopBarButton()) {
                ensureTopBarButton(frag, null);
            }
            syncTopBarState(frag);
        });
    }

    private static boolean shouldShowTopBarButton() {
        return GhostConfig.isQuickToggleEnabled() && GhostPolicy.isAnyGhostConfigured();
    }

    private static void ensureTopBarButton(Object dialogsActivity, Context context) {
        if (dialogsActivity == null) return;
        Object actionBar = getActionBar(dialogsActivity);
        if (actionBar == null) return;
        ViewGroup menu = obtainActionBarMenu(actionBar);
        if (menu == null) return;

        TopBarEntry existing = ENTRIES.get(dialogsActivity);
        View existingView = existing != null ? existing.getButtonView() : null;
        if (existingView != null && existingView.getParent() == menu) {
            return;
        }
        ENTRIES.remove(dialogsActivity);

        Object tagged = menu.findViewWithTag(Integer.valueOf(GHOST_TOPBAR_ITEM_ID));
        if (tagged instanceof View) {
            ImageView iv = findFirstImageView((View) tagged);
            Drawable d = iv != null ? iv.getDrawable() : null;
            if (d instanceof GhostStatusIconDrawable) {
                ENTRIES.put(dialogsActivity, new TopBarEntry((View) tagged, (GhostStatusIconDrawable) d));
                return;
            }
        }

        try {
            Context ctx = context != null ? context : menu.getContext();
            if (ctx == null) return;
            GhostStatusIconDrawable icon = new GhostStatusIconDrawable(ctx, 24);
            icon.setState(GhostConfig.isMasterPaused()
                    ? GhostStatusIconDrawable.STATE_PAUSED
                    : GhostStatusIconDrawable.STATE_ACTIVE);

            View itemView = invokeAddItemDrawable(menu, GHOST_TOPBAR_ITEM_ID, icon);
            if (itemView == null) return;

            itemView.setTag(Integer.valueOf(GHOST_TOPBAR_ITEM_ID));
            itemView.setContentDescription(Translator.get(Keys.GhostModeSettings));
            reorderBeforeSearchOrOverflow(dialogsActivity, menu, itemView);

            itemView.setOnClickListener(v -> {
                boolean nowActive = GhostConfig.toggleMasterQuick();
                AndroidHelpers.showToast(null, Translator.get(nowActive ? Keys.GhostModeEnabled : Keys.GhostModePaused));
            });
            itemView.setOnLongClickListener(v -> {
                showQuickStatusDialog();
                return true;
            });

            ENTRIES.put(dialogsActivity, new TopBarEntry(itemView, icon));
            syncTopBarState(dialogsActivity);
            requestLayoutUp(menu);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void syncTopBarState(Object dialogsActivity) {
        if (dialogsActivity == null) return;
        TopBarEntry entry = ENTRIES.get(dialogsActivity);
        if (entry == null) return;
        View buttonView = entry.getButtonView();
        GhostStatusIconDrawable drawable = entry.getDrawable();
        if (buttonView == null || drawable == null) return;

        ViewGroup menu = buttonView.getParent() instanceof ViewGroup
                ? (ViewGroup) buttonView.getParent() : null;
        int oldVis = buttonView.getVisibility();

        if (!shouldShowTopBarButton()) {
            buttonView.setVisibility(View.GONE);
            if (oldVis != View.GONE && menu != null) requestLayoutUp(menu);
            return;
        }

        boolean paused = GhostConfig.isMasterPaused();
        drawable.setState(paused
                ? GhostStatusIconDrawable.STATE_PAUSED
                : GhostStatusIconDrawable.STATE_ACTIVE);
        syncIconColorFilter(dialogsActivity, menu, buttonView, drawable);

        View overflow = getOverflowItem(dialogsActivity);
        if (overflow != null) {
            buttonView.setAlpha(overflow.getAlpha());
            buttonView.setScaleX(overflow.getScaleX());
            buttonView.setScaleY(overflow.getScaleY());
            buttonView.setVisibility(overflow.getVisibility());
        } else {
            buttonView.setAlpha(1f);
            buttonView.setScaleX(1f);
            buttonView.setScaleY(1f);
            buttonView.setVisibility(View.VISIBLE);
        }
        if (buttonView.getVisibility() != oldVis && menu != null) {
            requestLayoutUp(menu);
        }
    }

    private static void showQuickStatusDialog() {
        Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        boolean paused = GhostConfig.isMasterPaused();
        long remainingMs = paused ? GhostConfig.getMasterPauseRemainingMs() : 0L;
        String remLabel = GhostConfig.formatRemainingDuration(remainingMs);
        String status = Translator.get(paused ? Keys.GhostModeStatusPaused : Keys.GhostModeStatusActive);
        if (paused && !remLabel.isEmpty()) {
            status = status + " (" + remLabel + ")";
        }
        int exceptions = GhostConfig.getVisibleOverrideCount(
                HiddenChatsSession.getConcealedDialogs(UserConfig.getSelectedAccount()));
        String msg = status + (exceptions > 0
                ? (" · " + Translator.get(Keys.GhostChatExceptions) + ": " + exceptions)
                : "");

        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        boolean rtl = Translator.isRtl();
        Typeface mediumTf = AndroidHelpers.mediumTypeface();
        float d = activity.getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);

        TextView sectionTv = new TextView(activity);
        sectionTv.setText(Translator.get(Keys.GhostQuickPauseTitle));
        sectionTv.setTextColor(p.accentBlue);
        sectionTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        sectionTv.setTypeface(mediumTf);
        sectionTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        sectionTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        sectionTv.setPadding(Math.round(4 * d), Math.round(2 * d), Math.round(4 * d), Math.round(6 * d));
        root.addView(sectionTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final long[] durations = {
                GhostConfig.PAUSE_15_MIN_MS,
                GhostConfig.PAUSE_30_MIN_MS,
                GhostConfig.PAUSE_1_HOUR_MS,
                0L
        };
        final String[] labels = {
                Translator.get(Keys.GhostPause15m),
                Translator.get(Keys.GhostPause30m),
                Translator.get(Keys.GhostPause1h),
                Translator.get(Keys.GhostPauseIndefinite)
        };
        final Dialog[] dialogRef = new Dialog[1];

        for (int i = 0; i < durations.length; i++) {
            final long durMs = durations[i];
            final String label = labels[i];

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Math.round(12 * d), Math.round(11 * d), Math.round(12 * d), Math.round(11 * d));

            GradientDrawable rowBg = new GradientDrawable();
            rowBg.setColor(p.accentSoft);
            rowBg.setCornerRadius(Math.round(10 * d));
            row.setBackground(rowBg);
            row.setForeground(UiDesign.createPillRippleOverlay(p.ripple, Math.round(10 * d)));

            TextView titleTv = new TextView(activity);
            titleTv.setText(label);
            titleTv.setTextColor(p.textPrimary);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            titleTv.setTypeface(mediumTf);
            titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

            row.addView(titleTv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            row.setOnClickListener(v -> {
                if (durMs > 0L) {
                    GhostConfig.pauseMasterFor(durMs);
                    AndroidHelpers.showToast(null, Translator.get(Keys.GhostPausedFor, label));
                } else {
                    GhostConfig.setMasterPaused(true);
                    AndroidHelpers.showToast(null, Translator.get(Keys.GhostModePaused));
                }
                if (dialogRef[0] != null) dialogRef[0].dismiss();
            });

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) rlp.topMargin = Math.round(6 * d);
            root.addView(row, rlp);
        }

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        UiDialog.Builder builder = new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.GhostModeSettings))
                .setMessage(msg)
                .setScrollableView(scroll)
                .setNegativeButton(Translator.get(Keys.Cancel), null);
        if (paused) {
            builder.setPositiveButton(Translator.get(Keys.GhostResumeNow), () -> {
                GhostConfig.setMasterPaused(false);
                AndroidHelpers.showToast(null, Translator.get(Keys.GhostModeEnabled));
            });
        }
        dialogRef[0] = builder.show();
    }

    // -------------------------------------------------------------------------
    // Feature 4: Chat-list Mark as Read & Batch Ghost Mode (DialogsActivity)
    // -------------------------------------------------------------------------

    private static void hookPerformSelectedDialogsAction(Class<?> dialogsCls) {
        String methodName = Obfuscate.getMethodName("DialogsActivity", "performSelectedDialogsAction");
        if (methodName == null || methodName.isEmpty()) return;
        XposedCompat.hookAllMethods(dialogsCls, methodName, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                try {
                    if (param.args == null || param.args.length < 2) return;
                    if (!(param.args[0] instanceof List<?>) || !(param.args[1] instanceof Integer)) return;
                    int action = (Integer) param.args[1];
                    if (action != ACTION_NATIVE_MARK_READ) return;
                    if (!GhostPolicy.isAnyWatermarkPotentiallyActive()) return;

                    int account = MappedReflect.getInt(
                            param.thisObject, "BaseFragment", "currentAccount", UserConfig.getSelectedAccount());
                    List<?> dialogs = (List<?>) param.args[0];
                    for (Object item : dialogs) {
                        if (item instanceof Long) {
                            long did = (Long) item;
                            if (did != 0L) {
                                GhostRpcClassifier.allowDialogReadBriefly(account, did, 3500L);
                            }
                        }
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static void hookActionMode(Class<?> dialogsCls) {
        String createAmName = Obfuscate.getMethodName("DialogsActivity", "createActionMode");
        if (createAmName == null || createAmName.isEmpty()) return;
        XposedCompat.hookAllMethods(dialogsCls, createAmName, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                try {
                    if (!GhostPolicy.isAnyGhostConfigured()) return;
                    Object dialogsActivity = param.thisObject;
                    Object actionBar = getActionBar(dialogsActivity);
                    if (actionBar == null) return;
                    ViewGroup actionMode = getActionModeViewGroup(actionBar);
                    if (actionMode == null) return;

                    View otherItem = findLastActionBarMenuItem(actionMode);
                    if (otherItem != null && !Boolean.TRUE.equals(otherItem.getTag(TAG_ACTION_MODE_INJECTED))) {
                        otherItem.setTag(TAG_ACTION_MODE_INJECTED, Boolean.TRUE);
                        ActionBarMenuItem menuItem = new ActionBarMenuItem(otherItem);
                        int readIcon = TelegramDrawableResolver.resolveDrawableId(
                                "msg_markread", "msg_seen", "msg_select");
                        int ghostIcon = TelegramDrawableResolver.resolveDrawableId(
                                "msg_stories_stealth", "msg_stories_stealth2", "msg_mask", "msg_secret", "msg_info");
                        menuItem.addSubItem(ID_DIALOGS_MARK_READ, readIcon, Translator.get(Keys.GhostMarkAsRead));
                        menuItem.addSubItem(ID_DIALOGS_GHOST_MODE, ghostIcon, Translator.get(Keys.GhostModeSettings));
                        PopupMenuStyler.registerActionBarMenu(
                                otherItem,
                                Arrays.asList(ID_DIALOGS_MARK_READ, ID_DIALOGS_GHOST_MODE),
                                0,
                                () -> syncActionModeMarkReadVisibility(otherItem),
                                null);
                    }

                    String cbField = Obfuscate.getFieldName("ActionBar", "actionBarMenuOnItemClick");
                    if (ReflectHelper.findFieldIfExists(actionBar.getClass(), cbField) != null) {
                        Object listener = ReflectHelper.getObjectField(actionBar, cbField);
                        if (listener != null) {
                            LISTENER_TO_DIALOGS.put(listener, new WeakReference<>(dialogsActivity));
                            hookActionModeClick(listener.getClass());
                        }
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    static boolean shouldShowGhostMarkReadInActionMode(
            boolean watermarkActive, boolean nativeReadItemVisible, boolean nativeReadItemIsMarkAsRead) {
        return watermarkActive && !(nativeReadItemVisible && nativeReadItemIsMarkAsRead);
    }

    private static void syncActionModeMarkReadVisibility(View otherItem) {
        try {
            View ghostMarkRead = PopupMenuStyler.findPopupSubItemByTag(otherItem, ID_DIALOGS_MARK_READ);
            if (ghostMarkRead == null) return;
            View nativeRead = PopupMenuStyler.findPopupSubItemByTag(otherItem, ACTION_NATIVE_MARK_READ);
            boolean nativeVisible = nativeRead != null && nativeRead.getVisibility() == View.VISIBLE;
            boolean nativeIsMarkAsRead = false;
            if (nativeVisible) {
                int iconRes = PopupMenuStyler.extractSubItemIconRes(nativeRead);
                int readIcon = TelegramDrawableResolver.resolveDrawableId("msg_markread");
                int unreadIcon = TelegramDrawableResolver.resolveDrawableId("msg_markunread");
                if (iconRes != 0 && (readIcon != 0 || unreadIcon != 0)) {
                    nativeIsMarkAsRead = (unreadIcon == 0 || iconRes != unreadIcon)
                            && (readIcon == 0 || iconRes == readIcon);
                } else {
                    String label = PopupMenuStyler.extractSubItemLabel(nativeRead);
                    String markReadText = resolveTelegramLocaleString("MarkAsRead");
                    String markUnreadText = resolveTelegramLocaleString("MarkAsUnread");
                    if (!markReadText.isEmpty() && markReadText.equals(label)) {
                        nativeIsMarkAsRead = true;
                    } else if (!markUnreadText.isEmpty() && markUnreadText.equals(label)) {
                        nativeIsMarkAsRead = false;
                    } else {
                        nativeIsMarkAsRead = false;
                    }
                }
            }
            boolean show = shouldShowGhostMarkReadInActionMode(
                    GhostPolicy.isAnyWatermarkPotentiallyActive(), nativeVisible, nativeIsMarkAsRead);
            ghostMarkRead.setVisibility(show ? View.VISIBLE : View.GONE);
        } catch (Throwable ignored) {}
    }

    private static String resolveTelegramLocaleString(String key) {
        try {
            Class<?> lcCls = ClassLoad.getClass(ClassNames.LOCALE_CONTROLLER, Utils.classLoader, false);
            if (lcCls == null) return "";
            String getStr = Obfuscate.getMethodName("LocaleController", "getString");
            for (String mName : new String[]{getStr, "getString"}) {
                if (mName == null || mName.isEmpty()) continue;
                Method m = ReflectHelper.findMethodExactIfExists(lcCls, mName, String.class);
                if (m != null && Modifier.isStatic(m.getModifiers())) {
                    Object res = m.invoke(null, key);
                    if (res instanceof String) return ((String) res).trim();
                }
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private static void hookActionModeClick(Class<?> listenerCls) {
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
                        if (id != ID_DIALOGS_MARK_READ && id != ID_DIALOGS_GHOST_MODE) {
                            return;
                        }
                        Object dialogsActivity = resolveOuterDialogsActivity(param.thisObject);
                        if (dialogsActivity == null) return;

                        param.setResult(null);
                        List<?> liveSelected = findSelectedDialogsList(dialogsActivity);
                        List<Long> selected = copySelectedDialogIds(liveSelected);
                        int account = resolveFragmentAccount(dialogsActivity);
                        exitActionModeAndClearSelection(dialogsActivity, liveSelected);
                        if (selected.isEmpty()) return;

                        if (id == ID_DIALOGS_MARK_READ) {
                            markDialogsReadBatch(account, selected);
                        } else if (selected.size() == 1) {
                            GhostChatMenu.showPerChatGhostDialog(account, selected.get(0));
                        } else {
                            showBatchGhostDialog(selected);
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

    private static void markDialogsReadBatch(int account, List<Long> dialogIds) {
        final int total = dialogIds.size();
        if (total == 1) {
            GhostActions.markDialogReadNow(
                    account,
                    dialogIds.get(0),
                    null,
                    () -> AndroidHelpers.showToast(null, Translator.get(Keys.GhostMarkedAsRead)),
                    () -> AndroidHelpers.showToast(null, Translator.get(Keys.GhostMarkAsReadFailed)));
            return;
        }
        final AtomicInteger remaining = new AtomicInteger(total);
        final AtomicInteger succeeded = new AtomicInteger(0);
        Runnable checkDone = () -> {
            if (remaining.decrementAndGet() == 0) {
                int ok = succeeded.get();
                if (ok > 0) {
                    AndroidHelpers.showToast(null, Translator.get(Keys.GhostMarkedCount, ok));
                } else {
                    AndroidHelpers.showToast(null, Translator.get(Keys.GhostMarkAsReadFailed));
                }
            }
        };
        for (Long did : dialogIds) {
            if (did == null || did == 0L) {
                checkDone.run();
                continue;
            }
            GhostActions.markDialogReadNow(account, did, null, () -> {
                succeeded.incrementAndGet();
                checkDone.run();
            }, checkDone);
        }
    }

    private static void showBatchGhostDialog(List<Long> dialogIds) {
        Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        final int count = dialogIds.size();
        new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.CommonCountBadge, Translator.get(Keys.GhostModeSettings), count))
                .setPositiveButton(Translator.get(Keys.GhostAlwaysHide), () -> {
                    for (Long did : dialogIds) {
                        if (did != null && did != 0L) {
                            GhostConfig.setChatOverride(did, GhostConfig.OVERRIDE_FORCE_GHOST, null);
                        }
                    }
                    AndroidHelpers.showToast(null, Translator.get(Keys.GhostBatchUpdated, count));
                })
                .setNeutralButton(Translator.get(Keys.GhostAlwaysVisible), () -> {
                    for (Long did : dialogIds) {
                        if (did != null && did != 0L) {
                            GhostConfig.setChatOverride(did, GhostConfig.OVERRIDE_ALWAYS_VISIBLE, null);
                        }
                    }
                    AndroidHelpers.showToast(null, Translator.get(Keys.GhostBatchUpdated, count));
                })
                .setNegativeButton(Translator.get(Keys.GhostUseDefault), () -> {
                    for (Long did : dialogIds) {
                        if (did != null && did != 0L) {
                            GhostConfig.removeChatOverride(did);
                        }
                    }
                    AndroidHelpers.showToast(null, Translator.get(Keys.GhostBatchUpdated, count));
                })
                .show();
    }

    // -------------------------------------------------------------------------
    // Reflection helpers (reusing mapped ActionBar / DialogsActivity symbols)
    // -------------------------------------------------------------------------

    private static Object getActionBar(Object fragment) {
        if (fragment == null) return null;
        String mapped = Obfuscate.getFieldName("BaseFragment", "actionBar");
        for (String name : new String[]{mapped, "actionBar"}) {
            if (name != null && ReflectHelper.findFieldIfExists(fragment.getClass(), name) != null) {
                Object ab = ReflectHelper.getObjectField(fragment, name);
                if (ab != null) return ab;
            }
        }
        return null;
    }

    private static int resolveFragmentAccount(Object fragment) {
        int acct = MappedReflect.getInt(fragment, "BaseFragment", "currentAccount", -1);
        return acct >= 0 ? acct : UserConfig.getSelectedAccount();
    }

    private static ViewGroup obtainActionBarMenu(Object actionBar) {
        String createMenu = Obfuscate.getMethodName("ActionBar", "createMenu");
        for (String name : new String[]{createMenu, "createMenu", "getMenu"}) {
            if (name != null && !name.isEmpty()
                    && ReflectHelper.findMethodExactIfExists(actionBar.getClass(), name) != null) {
                Object res = ReflectHelper.callMethod(actionBar, name);
                if (res instanceof ViewGroup) return (ViewGroup) res;
            }
        }
        return null;
    }

    private static ViewGroup getActionModeViewGroup(Object actionBar) {
        String getAm = Obfuscate.getMethodName("ActionBar", "getActionMode");
        for (String name : new String[]{getAm, "getActionMode"}) {
            if (name != null && !name.isEmpty()
                    && ReflectHelper.findMethodExactIfExists(actionBar.getClass(), name) != null) {
                Object res = ReflectHelper.callMethod(actionBar, name);
                if (res instanceof ViewGroup) return (ViewGroup) res;
            }
        }
        String amFld = Obfuscate.getFieldName("ActionBar", "actionMode");
        for (String name : new String[]{amFld, "actionMode"}) {
            if (name != null && !name.isEmpty()
                    && ReflectHelper.findFieldIfExists(actionBar.getClass(), name) != null) {
                Object res = ReflectHelper.getObjectField(actionBar, name);
                if (res instanceof ViewGroup) return (ViewGroup) res;
            }
        }
        return null;
    }

    static void hideActionMode(Object dialogsActivity) {
        try {
            Object actionBar = getActionBar(dialogsActivity);
            if (actionBar == null) return;
            String mapped = Obfuscate.getMethodName("ActionBar", "hideActionMode");
            for (String name : new String[]{mapped, "hideActionMode"}) {
                if (name != null && !name.isEmpty()
                        && ReflectHelper.findMethodExactIfExists(actionBar.getClass(), name) != null) {
                    ReflectHelper.callMethod(actionBar, name);
                    return;
                }
            }
            ViewGroup am = getActionModeViewGroup(actionBar);
            if (am != null) {
                am.setVisibility(View.GONE);
            }
        } catch (Throwable ignored) {}
    }

    static void notifyDialogsAdapters(Object dialogsActivity) {
        if (dialogsActivity == null) return;
        IdentityHashMap<Object, Boolean> notified = new IdentityHashMap<>();
        for (Class<?> c = dialogsActivity.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            String pkg = c.getName();
            if (pkg.startsWith("java.") || pkg.startsWith("android.")) break;
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                try {
                    f.setAccessible(true);
                    Object val = f.get(dialogsActivity);
                    if (val == null) continue;
                    if (invokeNotifyIfPresent(val, notified)) {
                        continue;
                    }
                    if (val instanceof Object[]) {
                        for (Object page : (Object[]) val) {
                            if (page == null) continue;
                            for (Class<?> pc = page.getClass(); pc != null && pc != Object.class; pc = pc.getSuperclass()) {
                                String ppkg = pc.getName();
                                if (ppkg.startsWith("java.") || ppkg.startsWith("android.")) break;
                                for (Field pf : pc.getDeclaredFields()) {
                                    if (Modifier.isStatic(pf.getModifiers())) continue;
                                    pf.setAccessible(true);
                                    Object pv = pf.get(page);
                                    if (pv != null) {
                                        invokeNotifyIfPresent(pv, notified);
                                    }
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {}
            }
        }
    }

    private static boolean invokeNotifyIfPresent(Object target, IdentityHashMap<Object, Boolean> notified) {
        try {
            Method notify = ReflectHelper.findMethodInHierarchy(target.getClass(), "notifyDataSetChanged");
            if (notify != null && !Modifier.isStatic(notify.getModifiers())
                    && notify.getParameterCount() == 0) {
                if (notified.put(target, Boolean.TRUE) == null) {
                    notify.setAccessible(true);
                    notify.invoke(target);
                }
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static void exitActionModeAndClearSelection(Object dialogsActivity, List<?> liveSelected) {
        if (liveSelected != null) {
            try {
                liveSelected.clear();
            } catch (Throwable ignored) {}
        }
        hideActionMode(dialogsActivity);
        notifyDialogsAdapters(dialogsActivity);
    }

    private static View findLastActionBarMenuItem(ViewGroup actionMode) {
        Class<?> itemCls = ClassLoad.getClass("org.telegram.ui.ActionBar.ActionBarMenuItem", Utils.classLoader, false);
        View last = null;
        for (int i = 0; i < actionMode.getChildCount(); i++) {
            View child = actionMode.getChildAt(i);
            if (child == null) continue;
            if (itemCls != null ? itemCls.isInstance(child) : (child instanceof ViewGroup)) {
                last = child;
            }
        }
        return last;
    }

    public static List<?> findSelectedDialogsList(Object dialogsActivity) {
        if (dialogsActivity == null) return null;
        String mapped = Obfuscate.getFieldName("DialogsActivity", "selectedDialogs");
        for (String name : new String[]{mapped, "selectedDialogs"}) {
            if (name != null && !name.isEmpty()
                    && ReflectHelper.findFieldIfExists(dialogsActivity.getClass(), name) != null) {
                Object val = ReflectHelper.getObjectField(dialogsActivity, name);
                if (val instanceof List<?>) {
                    return (List<?>) val;
                }
            }
        }
        // Fallback for clients whose addOrRemoveSelectedDialog was inlined (Nicegram, iMe, Telegraph)
        for (Class<?> c = dialogsActivity.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            String pkg = c.getName();
            if (pkg.startsWith("java.") || pkg.startsWith("android.")) break;
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || !ArrayList.class.isAssignableFrom(f.getType())) continue;
                try {
                    f.setAccessible(true);
                    Object val = f.get(dialogsActivity);
                    if (val instanceof List<?>) {
                        List<?> list = (List<?>) val;
                        if (!list.isEmpty() && list.get(0) instanceof Long) {
                            return list;
                        }
                    }
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    public static List<Long> copySelectedDialogIds(List<?> rawList) {
        List<Long> out = new ArrayList<>();
        if (rawList == null) return out;
        for (Object o : rawList) {
            if (o instanceof Long && (Long) o != 0L) out.add((Long) o);
        }
        return out;
    }

    private static List<Long> extractSelectedDialogIds(Object dialogsActivity) {
        return copySelectedDialogIds(findSelectedDialogsList(dialogsActivity));
    }

    private static Object resolveOuterDialogsActivity(Object listener) {
        if (listener == null) return null;
        Class<?> dlgsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
        if (dlgsCls == null) return null;
        WeakReference<Object> ref = LISTENER_TO_DIALOGS.get(listener);
        Object cached = ref != null ? ref.get() : null;
        if (dlgsCls.isInstance(cached)) return cached;
        return resolveOuterDialogsActivity(listener, dlgsCls);
    }

    public static Object resolveOuterDialogsActivity(Object listener, Class<?> dlgsCls) {
        if (listener == null || dlgsCls == null) return null;
        // Pass 1: exact or subtype field declaration
        for (Class<?> c = listener.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && dlgsCls.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        Object val = f.get(listener);
                        if (dlgsCls.isInstance(val)) return val;
                    } catch (Throwable ignored) {}
                }
            }
        }
        // Pass 2: R8 horizontal class merging widens enclosing field to Object or a supertype
        for (Class<?> c = listener.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && !f.getType().isPrimitive()
                        && f.getType().isAssignableFrom(dlgsCls)) {
                    try {
                        f.setAccessible(true);
                        Object val = f.get(listener);
                        if (dlgsCls.isInstance(val)) return val;
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }

    static View invokeAddItemDrawable(ViewGroup menu, int id, Drawable drawable) {
        if (menu == null || drawable == null) return null;
        Class<?> cls = menu.getClass();
        String mapped = Obfuscate.getMethodName("ActionBarMenu", "addItemDrawable");
        for (String name : new String[]{mapped, "addItem"}) {
            if (name == null || name.isEmpty()) continue;
            Method m2 = ReflectHelper.findMethodExactIfExists(cls, name, int.class, Drawable.class);
            if (m2 != null) {
                try {
                    Object res = m2.invoke(menu, id, drawable);
                    if (res instanceof View) return (View) res;
                } catch (Throwable ignored) {}
            }
        }
        // Fallback scan for obfuscated 2-arg (int, Drawable) -> View when mapped name resolved to a 4-arg overload
        for (Class<?> cur = cls; cur != null && cur != ViewGroup.class && cur != Object.class; cur = cur.getSuperclass()) {
            for (Method m : cur.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers())) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length == 2 && pt[0] == int.class && pt[1] == Drawable.class
                        && View.class.isAssignableFrom(m.getReturnType())) {
                    try {
                        m.setAccessible(true);
                        Object res = m.invoke(menu, id, drawable);
                        if (res instanceof View) return (View) res;
                    } catch (Throwable ignored) {}
                }
            }
        }
        int fallbackWidthPx = Math.max(1, AndroidHelpers.dp(menu.getContext(), 48));
        for (String name : new String[]{mapped, "addItem"}) {
            if (name == null || name.isEmpty()) continue;
            Method m4s = ReflectHelper.findMethodExactIfExists(cls, name, int.class, Drawable.class, int.class, String.class);
            if (m4s != null) {
                try {
                    Object res = m4s.invoke(menu, id, drawable, fallbackWidthPx, Translator.get(Keys.GhostModeSettings));
                    if (res instanceof View) return (View) res;
                } catch (Throwable ignored) {}
            }
            Method m4c = ReflectHelper.findMethodExactIfExists(cls, name, int.class, Drawable.class, int.class, CharSequence.class);
            if (m4c != null) {
                try {
                    Object res = m4c.invoke(menu, id, drawable, fallbackWidthPx, Translator.get(Keys.GhostModeSettings));
                    if (res instanceof View) return (View) res;
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    private static View getOverflowItem(Object dialogsActivity) {
        String fld = Obfuscate.getFieldName("DialogsActivity", "overflowItem");
        if (fld == null || ReflectHelper.findFieldIfExists(dialogsActivity.getClass(), fld) == null) return null;
        Object v = ReflectHelper.getObjectField(dialogsActivity, fld);
        return v instanceof View ? (View) v : null;
    }

    private static void reorderBeforeSearchOrOverflow(Object dialogsActivity, ViewGroup menu, View item) {
        View anchor = getOverflowItem(dialogsActivity);
        if (anchor == item || (anchor != null && anchor.getParent() != menu)) anchor = null;
        if (anchor == null) {
            for (int i = 0; i < menu.getChildCount(); i++) {
                View child = menu.getChildAt(i);
                if (child != item && Integer.valueOf(SEARCH_BUTTON_TAG).equals(child.getTag())) {
                    anchor = child;
                    break;
                }
            }
        }
        ViewGroup.LayoutParams lp = item.getLayoutParams();
        if (item.getParent() == menu) menu.removeView(item);
        int idx = anchor != null ? menu.indexOfChild(anchor) : Math.max(0, menu.getChildCount() - 1);
        if (idx < 0 || idx > menu.getChildCount()) idx = menu.getChildCount();
        menu.addView(item, idx, lp);
    }

    private static void syncIconColorFilter(
            Object dialogsActivity, ViewGroup menu, View itemView, Drawable drawable) {
        ImageView targetImg = findFirstImageView(itemView);
        ColorFilter cf = null;
        View overflow = getOverflowItem(dialogsActivity);
        ImageView ovImg = findFirstImageView(overflow);
        if (ovImg != null) cf = ovImg.getColorFilter();
        if (cf == null && menu != null) {
            for (int i = 0; i < menu.getChildCount(); i++) {
                View child = menu.getChildAt(i);
                if (child == itemView) continue;
                ImageView iv = findFirstImageView(child);
                if (iv != null && iv.getColorFilter() != null) {
                    cf = iv.getColorFilter();
                    break;
                }
            }
        }
        if (cf != null) {
            if (targetImg != null && targetImg.getColorFilter() != cf) targetImg.setColorFilter(cf);
            if (drawable != null && drawable.getColorFilter() != cf) drawable.setColorFilter(cf);
        } else if (targetImg != null && targetImg.getColorFilter() != null
                && drawable != null && drawable.getColorFilter() != targetImg.getColorFilter()) {
            drawable.setColorFilter(targetImg.getColorFilter());
        }
    }

    static ImageView findFirstImageView(View view) {
        if (view instanceof ImageView) return (ImageView) view;
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                ImageView found = findFirstImageView(vg.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    static void requestLayoutUp(ViewGroup menu) {
        menu.requestLayout();
        menu.invalidate();
        if (menu.getParent() instanceof View) {
            View parent = (View) menu.getParent();
            parent.requestLayout();
            parent.invalidate();
        }
    }

}
