package com.magiii.televipnext.features.ui.chatlist;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.chats.automation.NotificationGuardHooks;
import com.magiii.televipnext.features.ghost.GhostPeerResolver;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsHooks;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.NativeFeatureNavigator;
import com.magiii.televipnext.settings.SettingsManager;
import com.magiii.televipnext.settings.SettingsController;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.LocaleController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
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
import java.util.function.Predicate;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
/**
 * Runtime hooks for Chat List &amp; Navigation UX enhancements:
 * <ul>
 *     <li>Disable Chat Swipe Actions ({@code SharedConfig#getChatSwipeAction})</li>
 *     <li>Turn off View haptic feedback</li>
 *     <li>Custom Chat List Title / Emoji</li>
 *     <li>Hide Folder Tab Unread Counters</li>
 *     <li>Disable Pull-to-Archive gesture</li>
 *     <li>Hide "Your contacts on Telegram" section in short chat lists</li>
 *     <li>Quiet Contacts permission nag after first decline</li>
 *     <li>Find names written in styled Unicode letters via {@link StyledTextNormalizer}</li>
 *     <li>Pin unmuted unread chats on top &amp; Chat Preview action buttons</li>
 *     <li>Edge-swipe right Side Menu drawer on modern tab-only Telegram clients</li>
 * </ul>
 */
public final class ChatListUxHooks {

    private static final int TAG_TITLE_LONG_PRESS = 0x5456544C;
    private static final int TAG_EDGE_SWIPE_GUARD = 0x5456534D;
    private static final int TAG_EDGE_SWIPE_STATE = 0x5456534E;
    private static final int TAG_PREVIEW_ACTIONS_BAR = 0x54565042;
    private static final String PREF_CONTACTS_PROMPT_SEEN = "televipnext_contacts_prompt_seen";
    /** Telegram {@code DialogsActivity.SWIPE_ACTION_NONE} (checked as {@code == 5} in {@code SwipeController#getMovementFlags}). */
    static final int SWIPE_ACTION_NONE = 5;

    private static volatile boolean initialized = false;
    private static final Set<Class<?>> HOOKED_SWIPE_VIEW_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final Set<Class<?>> HOOKED_FTV_DELEGATES =
            Collections.synchronizedSet(new HashSet<>());
    private static final ThreadLocal<int[]> IN_HIDE_ALL_DIALOGS_SCOPE =
            ThreadLocal.withInitial(() -> new int[]{0});
    private static final Map<Object, Boolean> ACTIVE_MAIN_DIALOGS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> ACTIVE_DIALOGS_ACTION_BARS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> MAIN_STORIES_CELLS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> CUSTOM_APPLIED_STORIES_CELLS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, CharSequence> ORIGINAL_ACTION_BAR_TITLES =
            Collections.synchronizedMap(new WeakHashMap<>());

    private ChatListUxHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            hookDisableSwipeActions();
            hookDisableHaptics();
            hookDialogsUxAndShortcuts();
            hookDialogStoriesTitle();
            hookFolderTabCounters();
            hookHideAllChatsFolderTab();
            hookHideContactsOnTelegram();
            hookQuietContactsNag();
            hookStyledUnicodeSearch();
            hookChatPreviewActionButtons();
        } catch (Throwable t) {
            initialized = false;
            Logger.e(t);
        }
    }

    private static void hookDisableSwipeActions() {
        Class<?> scCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
        if (scCls == null) return;
        String mName = Obfuscate.getMethodName("SharedConfig", "getChatSwipeAction");
        Method m = ReflectHelper.findMethodExactIfExists(scCls, mName, int.class);
        if (m == null && !"getChatSwipeAction".equals(mName)) {
            m = ReflectHelper.findMethodExactIfExists(scCls, "getChatSwipeAction", int.class);
        }
        if (m != null && m.getReturnType() == int.class) {
            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    ChatListUxConfig.State cfg = ChatListUxConfig.load();
                    if (cfg.enabled && cfg.disableChatSwipeActions) {
                        param.setResult(SWIPE_ACTION_NONE);
                    }
                }
            });
        }
    }

    private static void hookDisableHaptics() {
        try {
            BaseMethodHook suppressHook = new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    ChatListUxConfig.State cfg = ChatListUxConfig.load();
                    if (cfg.enabled && cfg.disableHapticFeedback) {
                        param.setResult(Boolean.FALSE);
                    }
                }
            };
            Method m1 = ReflectHelper.findMethodExactIfExists(View.class, "performHapticFeedback", int.class);
            if (m1 != null) HMethod.hookMethod(m1, suppressHook);
            Method m2 = ReflectHelper.findMethodExactIfExists(View.class, "performHapticFeedback", int.class, int.class);
            if (m2 != null) HMethod.hookMethod(m2, suppressHook);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookDialogsUxAndShortcuts() {
        Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
        if (dialogsCls == null) return;

        // 1. Disable pull-to-archive gesture cleanly
        String hasArchiveName = Obfuscate.getMethodName("DialogsActivity", "hasHiddenArchive");
        Method hasArchiveM = ReflectHelper.findMethodExactIfExists(dialogsCls, hasArchiveName);
        if (hasArchiveM == null && !"hasHiddenArchive".equals(hasArchiveName)) {
            hasArchiveM = ReflectHelper.findMethodExactIfExists(dialogsCls, "hasHiddenArchive");
        }
        if (hasArchiveM != null && hasArchiveM.getReturnType() == boolean.class) {
            HMethod.hookMethod(hasArchiveM, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    ChatListUxConfig.State cfg = ChatListUxConfig.load();
                    if (cfg.enabled && cfg.disablePullToArchive) {
                        param.setResult(Boolean.FALSE);
                    }
                }
            });
        }

        // 2. Title customization, Hidden Chats title trigger & edge-swipe quick Side Menu
        String createViewName = Obfuscate.getMethodName("DialogsActivity", "createView");
        Method createViewM = ReflectHelper.findMethodInHierarchy(dialogsCls, createViewName, Context.class);
        if (createViewM == null && !"createView".equals(createViewName)) {
            createViewM = ReflectHelper.findMethodInHierarchy(dialogsCls, "createView", Context.class);
        }
        if (createViewM != null) {
            HMethod.hookMethod(createViewM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject == null) return;
                    try {
                        Object actionBar = MappedReflect.getObject(param.thisObject, "BaseFragment", "actionBar");
                        if (isMainDialogsActivity(param.thisObject)) {
                            ACTIVE_MAIN_DIALOGS.put(param.thisObject, Boolean.TRUE);
                            Object storiesCell = findDialogStoriesCell(param.thisObject);
                            if (storiesCell != null) {
                                MAIN_STORIES_CELLS.put(storiesCell, Boolean.TRUE);
                            }
                            captureOriginalActionBarTitle(actionBar);
                            applyHeaderTitleToDialogs(param.thisObject, false);
                        }
                        if (actionBar != null) {
                            ACTIVE_DIALOGS_ACTION_BARS.put(actionBar, Boolean.TRUE);
                            bindDialogsTitleLongPressTargets(param.thisObject, actionBar);
                        }
                        // Edge-swipe Side Menu for tab-bar Telegram (checked live on touch, never clobbers OnTouchListener)
                        if (param.getResult() instanceof ViewGroup) {
                            attachEdgeSwipeSideMenu((ViewGroup) param.getResult());
                        }
                    } catch (Throwable ignored) {}
                }
            });
        }

        // 3. Re-apply custom home header title on resume & overlay clearance ("Connecting..." -> "Telegram")
        String onResumeName = Obfuscate.getMethodName("DialogsActivity", "onResume");
        Method onResumeM = ReflectHelper.findMethodInHierarchy(dialogsCls, onResumeName);
        if (onResumeM == null && !"onResume".equals(onResumeName)) {
            onResumeM = ReflectHelper.findMethodInHierarchy(dialogsCls, "onResume");
        }
        if (onResumeM != null) {
            HMethod.hookMethod(onResumeM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!isMainDialogsActivity(param.thisObject)) return;
                    ACTIVE_MAIN_DIALOGS.put(param.thisObject, Boolean.TRUE);
                    Object actionBar = MappedReflect.getObject(param.thisObject, "BaseFragment", "actionBar");
                    if (actionBar != null) {
                        ACTIVE_DIALOGS_ACTION_BARS.put(actionBar, Boolean.TRUE);
                        bindDialogsTitleLongPressTargets(param.thisObject, actionBar);
                    }
                    if (ChatListUxConfig.hasCustomHeaderTitle(ChatListUxConfig.load())) {
                        applyHeaderTitleToDialogs(param.thisObject, false);
                    }
                }
            });
        }

        String overlayName = Obfuscate.getMethodName("DialogsActivity", "setTitleOverlayText");
        Method overlayM = ReflectHelper.findMethodInHierarchy(
                dialogsCls, overlayName, String.class, int.class, Runnable.class);
        if (overlayM == null && !"setTitleOverlayText".equals(overlayName)) {
            overlayM = ReflectHelper.findMethodInHierarchy(
                    dialogsCls, "setTitleOverlayText", String.class, int.class, Runnable.class);
        }
        if (overlayM != null) {
            HMethod.hookMethod(overlayM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject == null
                            || !dialogsCls.isInstance(param.thisObject)
                            || !isMainDialogsActivity(param.thisObject)) {
                        return;
                    }
                    ACTIVE_MAIN_DIALOGS.put(param.thisObject, Boolean.TRUE);
                    Object actionBar = MappedReflect.getObject(param.thisObject, "BaseFragment", "actionBar");
                    if (actionBar != null) {
                        ACTIVE_DIALOGS_ACTION_BARS.put(actionBar, Boolean.TRUE);
                        bindDialogsTitleLongPressTargets(param.thisObject, actionBar);
                    }
                    if (param.args == null || param.args.length == 0 || param.args[0] == null) {
                        applyHeaderTitleToDialogs(param.thisObject, true);
                    }
                }
            });
        }

        // 4. Pin unmuted unread chats on top (preserving folder rows & pinned chats first)
        hookPinUnreadChats(dialogsCls);

        // 5. Re-bind Hidden Chats title long-press trigger whenever ActionBar creates titleTextView[0]/[1]
        hookActionBarCreateTitleTextView();
    }

    private static void hookActionBarCreateTitleTextView() {
        Class<?> abCls = ClassLoad.getClass("org.telegram.ui.ActionBar.ActionBar", Utils.classLoader, false);
        if (abCls == null) return;
        String mapped = Obfuscate.getMethodName("ActionBar", "createTitleTextView");
        Method target = findCreateTitleTextViewMethod(abCls, mapped);
        if (target == null && !"createTitleTextView".equals(mapped)) {
            target = findCreateTitleTextViewMethod(abCls, "createTitleTextView");
        }
        if (target == null) return;
        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                Object ab = param.thisObject;
                if (ab != null && ACTIVE_DIALOGS_ACTION_BARS.containsKey(ab)) {
                    bindDialogsTitleLongPressTargets(null, ab);
                }
            }
        });
    }

    private static Method findCreateTitleTextViewMethod(Class<?> abCls, String name) {
        if (abCls == null || name == null || name.isEmpty()) return null;
        Method m = ReflectHelper.findMethodExactIfExists(abCls, name, int.class);
        if (m != null) return m;
        return ReflectHelper.findMethodExactIfExists(abCls, name, int.class, boolean.class);
    }

    private static void hookDialogStoriesTitle() {
        Class<?> dscCls = ClassLoad.getClass(ClassNames.DIALOG_STORIES_CELL, Utils.classLoader, false);
        if (dscCls == null) return;
        String updName = Obfuscate.getMethodName("DialogStoriesCell", "updateItems");
        Method updM = ReflectHelper.findMethodExactIfExists(dscCls, updName, boolean.class, boolean.class);
        if (updM == null && !"updateItems".equals(updName)) {
            updM = ReflectHelper.findMethodExactIfExists(dscCls, "updateItems", boolean.class, boolean.class);
        }
        if (updM == null) return;
        HMethod.hookMethod(updM, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (!isMainStoriesCell(param.thisObject)) return;
                ChatListUxConfig.State cfg = ChatListUxConfig.load();
                if (!ChatListUxConfig.hasCustomHeaderTitle(cfg)) {
                    CUSTOM_APPLIED_STORIES_CELLS.remove(param.thisObject);
                    return;
                }
                boolean animated = param.args != null && param.args.length > 0 && Boolean.TRUE.equals(param.args[0]);
                applyStoriesCellHeaderTitle(param.thisObject, cfg, animated);
            }
        });
    }

    @FunctionalInterface
    interface DialogBucketClassifier {
        /** Bucket 0 = folder/pinned, bucket 1 = unmuted unread, bucket 2 = muted or read. */
        int classifyBucket(Object dialog);
    }

    /**
     * Stably partitions dialogs into 3 buckets:
     * (0) folders &amp; pinned dialogs, (1) unmuted unread dialogs, (2) muted or read dialogs.
     */
    static <T> ArrayList<T> partitionDialogsUnreadOnTop(List<T> orig, DialogBucketClassifier classifier) {
        if (orig == null || orig.size() <= 1 || classifier == null) {
            return orig != null ? new ArrayList<>(orig) : new ArrayList<>();
        }
        ArrayList<T> b0 = new ArrayList<>();
        ArrayList<T> b1 = new ArrayList<>();
        ArrayList<T> b2 = new ArrayList<>();
        for (int i = 0; i < orig.size(); i++) {
            T d = orig.get(i);
            if (d == null) continue;
            int bucket = classifier.classifyBucket(d);
            if (bucket <= 0) b0.add(d);
            else if (bucket == 1) b1.add(d);
            else b2.add(d);
        }
        ArrayList<T> out = new ArrayList<>(b0.size() + b1.size() + b2.size());
        out.addAll(b0);
        out.addAll(b1);
        out.addAll(b2);
        return out;
    }

    private static void hookPinUnreadChats(Class<?> dialogsCls) {
        String getDialogsName = Obfuscate.getMethodName("DialogsActivity", "getDialogsArray");
        Method m = ReflectHelper.findMethodExactIfExists(
                dialogsCls, getDialogsName, int.class, int.class, int.class, boolean.class);
        if (m == null && !"getDialogsArray".equals(getDialogsName)) {
            m = ReflectHelper.findMethodExactIfExists(
                    dialogsCls, "getDialogsArray", int.class, int.class, int.class, boolean.class);
        }
        if (m == null) return;

        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                ChatListUxConfig.State cfg = ChatListUxConfig.load();
                if (!cfg.enabled || !cfg.pinUnreadChatsOnTop) return;
                Object res = param.getResult();
                if (!(res instanceof ArrayList<?>)) return;
                @SuppressWarnings("unchecked")
                ArrayList<Object> orig = (ArrayList<Object>) res;
                final int n = orig.size();
                if (n <= 1) return;

                int acc = (param.args != null && param.args.length > 0 && param.args[0] instanceof Integer)
                        ? (Integer) param.args[0] : UserConfig.getSelectedAccount();
                int[] buckets = new int[n];
                int maxBucket = 0;
                boolean outOfOrder = false;
                boolean hasNull = false;
                MessagesController mc = null;
                boolean mcLoaded = false;
                for (int i = 0; i < n; i++) {
                    Object dialog = orig.get(i);
                    if (dialog == null) {
                        hasNull = true;
                        continue;
                    }
                    int b;
                    if (ClassLoad.isTlInstance(dialog, ClassNames.TLRPC_TL_DIALOG_FOLDER, "TL_dialogFolder")
                            || MappedReflect.getBoolean(dialog, "TLRPC$Dialog", "pinned", false)) {
                        b = 0;
                    } else {
                        boolean hasUnread = MappedReflect.getInt(dialog, "TLRPC$Dialog", "unread_count", 0) > 0
                                || MappedReflect.getBoolean(dialog, "TLRPC$Dialog", "unread_mark", false);
                        if (!hasUnread) {
                            b = 2;
                        } else {
                            if (!mcLoaded) {
                                mc = MessagesController.getInstance(acc);
                                mcLoaded = true;
                            }
                            long did = MappedReflect.getLong(dialog, MappingKeys.OWNER_TLRPC_DIALOG, MappingKeys.FIELD_ID, 0L);
                            if (did == 0L) {
                                did = GhostPeerResolver.dialogIdFromPeer(
                                        MappedReflect.getObject(dialog, MappingKeys.OWNER_TLRPC_DIALOG, MappingKeys.FIELD_PEER));
                            }
                            b = (did != 0L && NotificationGuardHooks.isDialogMuted(mc, did)) ? 2 : 1;
                        }
                    }
                    buckets[i] = b;
                    if (b < maxBucket) {
                        outOfOrder = true;
                    } else {
                        maxBucket = b;
                    }
                }
                if (!outOfOrder && !hasNull) {
                    return;
                }
                ArrayList<Object> partitioned = new ArrayList<>(n);
                for (int targetBucket = 0; targetBucket <= 2; targetBucket++) {
                    for (int i = 0; i < n; i++) {
                        Object d = orig.get(i);
                        if (d != null && buckets[i] == targetBucket) {
                            partitioned.add(d);
                        }
                    }
                }
                param.setResult(partitioned);
            }
        });
    }

    private static void hookHideContactsOnTelegram() {
        Class<?> adapterCls = ClassLoad.getClass(ClassNames.DIALOGS_ADAPTER, Utils.classLoader, false);
        if (adapterCls == null) return;
        String sortName = Obfuscate.getMethodName("DialogsAdapter", "sortOnlineContacts");
        Method m = ReflectHelper.findMethodExactIfExists(adapterCls, sortName, boolean.class);
        if (m == null && !"sortOnlineContacts".equals(sortName)) {
            m = ReflectHelper.findMethodExactIfExists(adapterCls, "sortOnlineContacts", boolean.class);
        }
        if (m == null) return;
        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                ChatListUxConfig.State cfg = ChatListUxConfig.load();
                if (!cfg.enabled || !cfg.hideContactsOnTelegram || param.thisObject == null) return;
                try {
                    Object list = MappedReflect.getObject(param.thisObject, "DialogsAdapter", "onlineContacts");
                    if (list instanceof java.util.List<?>) {
                        ((java.util.List<?>) list).clear();
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    private static void hookQuietContactsNag() {
        try {
            Method reqPerm = ReflectHelper.findMethodExactIfExists(
                    Activity.class, "requestPermissions", String[].class, int.class);
            if (reqPerm == null) return;
            HMethod.hookMethod(reqPerm, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    ChatListUxConfig.State cfg = ChatListUxConfig.load();
                    if (!cfg.enabled || !cfg.quietContactsNag) return;
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof String[])) return;
                    String[] perms = (String[]) param.args[0];
                    boolean isContactsOnly = perms.length > 0;
                    for (String p : perms) {
                        if (!android.Manifest.permission.READ_CONTACTS.equals(p)
                                && !android.Manifest.permission.WRITE_CONTACTS.equals(p)) {
                            isContactsOnly = false;
                            break;
                        }
                    }
                    if (!isContactsOnly) return;
                    if (ConfigPreferences.isInitialized()
                            && ConfigPreferences.getBoolean(PREF_CONTACTS_PROMPT_SEEN)) {
                        param.setResult(null);
                    } else if (ConfigPreferences.isInitialized()) {
                        ConfigPreferences.putBoolean(PREF_CONTACTS_PROMPT_SEEN, true);
                    }
                }
            });
        } catch (Throwable ignored) {}
    }

    private static void hookStyledUnicodeSearch() {
        Class<?> auCls = ClassLoad.getClass(ClassNames.ANDROID_UTILITIES, Utils.classLoader, false);
        if (auCls == null) return;
        String mName = Obfuscate.getMethodName("AndroidUtilities", "translitSafe");
        Method m = ReflectHelper.findMethodExactIfExists(auCls, mName, String.class);
        if (m == null && !"translitSafe".equals(mName)) {
            m = ReflectHelper.findMethodExactIfExists(auCls, "translitSafe", String.class);
        }
        if (m == null || !Modifier.isStatic(m.getModifiers())) return;
        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                ChatListUxConfig.State cfg = ChatListUxConfig.load();
                if (!cfg.enabled || !cfg.findStyledUnicodeNames) return;
                if (param.args != null && param.args.length > 0 && param.args[0] instanceof String) {
                    String orig = (String) param.args[0];
                    String folded = StyledTextNormalizer.foldStyledLetters(orig);
                    if (folded != null && !folded.equals(orig)) {
                        param.args[0] = folded;
                    }
                }
            }
        });
    }

    private static void hookFolderTabCounters() {
        Class<?> tabsCls = ClassLoad.getClass(ClassNames.FILTER_TABS_VIEW, Utils.classLoader, false);
        if (tabsCls == null) return;
        Method checkM = ReflectHelper.findMethodExactIfExists(tabsCls, "checkTabsCounter");
        if (checkM == null) return;
        HMethod.hookMethod(checkM, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                ChatListUxConfig.State cfg = ChatListUxConfig.load();
                if (!cfg.enabled || !cfg.hideFolderTabCounters || param.thisObject == null) return;
                try {
                    Object tabsList = MappedReflect.getObject(param.thisObject, "FilterTabsView", "tabs");
                    if (tabsList instanceof List<?>) {
                        for (Object tab : (List<?>) tabsList) {
                            if (tab == null) continue;
                            try {
                                ReflectHelper.setIntField(tab, "counter", 0);
                            } catch (Throwable ignored) {}
                        }
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    private static void hookHideAllChatsFolderTab() {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
        Class<?> tabsCls = ClassLoad.getClass(ClassNames.FILTER_TABS_VIEW, Utils.classLoader, false);
        Class<?> filterCls = ClassLoad.getClass(ClassNames.DIALOG_FILTER, Utils.classLoader, false);

        if (mcCls != null) {
            String getFiltersName = Obfuscate.getMethodName("MessagesController", "getDialogFilters");
            Method getFiltersM = ReflectHelper.findMethodExactIfExists(mcCls, getFiltersName);
            if (getFiltersM == null && !"getDialogFilters".equals(getFiltersName)) {
                getFiltersM = ReflectHelper.findMethodExactIfExists(mcCls, "getDialogFilters");
            }
            if (getFiltersM != null && getFiltersM.getReturnType() == ArrayList.class) {
                final String isDefaultName = Obfuscate.getMethodName("DialogFilter", "isDefault");
                final Class<?> fFilterCls = filterCls;
                HMethod.hookMethod(getFiltersM, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (IN_HIDE_ALL_DIALOGS_SCOPE.get()[0] <= 0) return;
                        ChatListUxConfig.State cfg = ChatListUxConfig.load();
                        if (!cfg.enabled || !cfg.hideAllChatsTab) return;
                        Object res = param.getResult();
                        if (!(res instanceof ArrayList<?>)) return;
                        ArrayList<Object> filtered = filterOutDefaultDialogFilter(
                                (List<?>) res, item -> isDefaultDialogFilter(item, fFilterCls, isDefaultName));
                        if (filtered != null) {
                            param.setResult(filtered);
                        }
                    }
                });
            }
        }

        if (dialogsCls != null) {
            String callersCsv = Obfuscate.getMethodName("DialogsActivity", "dialogFilterCallers");
            Set<String> callerSet = new HashSet<>();
            if (callersCsv != null && !callersCsv.isEmpty() && !"dialogFilterCallers".equals(callersCsv)) {
                for (String token : callersCsv.split(",")) {
                    String t = token.trim();
                    if (!t.isEmpty()) callerSet.add(t);
                }
            } else {
                Collections.addAll(callerSet,
                        "updateTabsMetadata", "updateViewData",
                        "scrollToFilter", "switchToFilter", "getCurrentFilter");
            }
            for (Method dm : dialogsCls.getDeclaredMethods()) {
                if (Modifier.isStatic(dm.getModifiers()) || !callerSet.contains(dm.getName())) continue;
                HMethod.hookMethod(dm, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        IN_HIDE_ALL_DIALOGS_SCOPE.get()[0]++;
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        int[] depth = IN_HIDE_ALL_DIALOGS_SCOPE.get();
                        if (depth[0] > 0) depth[0]--;
                    }
                });
            }
        }

        if (tabsCls != null) {
            Method setDelegateM = ReflectHelper.findMethodExactIfExists(
                    tabsCls, "setDelegate", (Object[]) findSingleParamType(tabsCls, "setDelegate"));
            if (setDelegateM != null) {
                HMethod.hookMethod(setDelegateM, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (param.args == null || param.args.length == 0 || param.args[0] == null) return;
                        wrapFilterTabsDelegateClass(param.args[0].getClass());
                    }
                });
            }
            Method getDefaultTabM = ReflectHelper.findMethodExactIfExists(tabsCls, "getDefaultTabId");
            Method getFirstTabM = ReflectHelper.findMethodExactIfExists(tabsCls, "getFirstTabId");
            Method getTabsCountM = ReflectHelper.findMethodExactIfExists(tabsCls, "getTabsCount");
            String hasTabName = Obfuscate.getMethodName("FilterTabsView", "hasTab");
            Method hasTabM = ReflectHelper.findMethodExactIfExists(tabsCls, hasTabName, int.class);
            if (hasTabM == null && !"hasTab".equals(hasTabName)) {
                hasTabM = ReflectHelper.findMethodExactIfExists(tabsCls, "hasTab", int.class);
            }
            final Method fGetFirst = getFirstTabM;
            final Method fGetCount = getTabsCountM;
            final Method fHasTab = hasTabM;
            if (getDefaultTabM != null && fGetFirst != null && fGetCount != null && fHasTab != null) {
                HMethod.hookMethod(getDefaultTabM, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        ChatListUxConfig.State cfg = ChatListUxConfig.load();
                        if (!cfg.enabled || !cfg.hideAllChatsTab || param.thisObject == null) return;
                        if (!(param.getResult() instanceof Integer)) return;
                        try {
                            int defId = (Integer) param.getResult();
                            int count = (Integer) fGetCount.invoke(param.thisObject);
                            int firstId = (Integer) fGetFirst.invoke(param.thisObject);
                            boolean hasDef = Boolean.TRUE.equals(fHasTab.invoke(param.thisObject, defId));
                            int effective = resolveEffectiveDefaultTabId(true, defId, firstId, count, hasDef);
                            if (effective != defId) {
                                param.setResult(effective);
                            }
                        } catch (Throwable ignored) {}
                    }
                });
            }
        }
    }

    private static Class<?>[] findSingleParamType(Class<?> cls, String name) {
        for (Method m : cls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && name.equals(m.getName())
                    && m.getParameterTypes().length == 1) {
                return m.getParameterTypes();
            }
        }
        return new Class<?>[]{Object.class};
    }

    private static void wrapFilterTabsDelegateClass(Class<?> delegateCls) {
        if (delegateCls == null || !HOOKED_FTV_DELEGATES.add(delegateCls)) return;
        for (Method m : delegateCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || Modifier.isAbstract(m.getModifiers())) continue;
            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    IN_HIDE_ALL_DIALOGS_SCOPE.get()[0]++;
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    int[] depth = IN_HIDE_ALL_DIALOGS_SCOPE.get();
                    if (depth[0] > 0) depth[0]--;
                }
            });
        }
    }

    private static boolean isDefaultDialogFilter(Object item, Class<?> filterCls, String isDefaultName) {
        if (item == null) return false;
        if (filterCls != null && !filterCls.isInstance(item)) return false;
        try {
            Method m = ReflectHelper.findMethodExactIfExists(item.getClass(), isDefaultName);
            if (m == null && !"isDefault".equals(isDefaultName)) {
                m = ReflectHelper.findMethodExactIfExists(item.getClass(), "isDefault");
            }
            if (m != null && m.getReturnType() == boolean.class) {
                m.setAccessible(true);
                return Boolean.TRUE.equals(m.invoke(item));
            }
        } catch (Throwable ignored) {}
        return false;
    }

    static ArrayList<Object> filterOutDefaultDialogFilter(
            List<?> filters, Predicate<Object> isDefaultFilter) {
        if (filters == null || filters.size() <= 2 || isDefaultFilter == null) {
            return null;
        }
        ArrayList<Object> filtered = new ArrayList<>(filters.size());
        boolean removedDefault = false;
        for (int i = 0, n = filters.size(); i < n; i++) {
            Object item = filters.get(i);
            if (item == null) continue;
            if (!removedDefault && isDefaultFilter.test(item)) {
                removedDefault = true;
                continue;
            }
            filtered.add(item);
        }
        if (!removedDefault || filtered.size() < 2) {
            return null;
        }
        return filtered;
    }

    static int resolveEffectiveDefaultTabId(
            boolean hideAllChats, int defaultTabId, int firstTabId, int tabsCount, boolean hasDefaultTab) {
        if (hideAllChats && tabsCount > 0 && !hasDefaultTab) {
            return firstTabId;
        }
        return defaultTabId;
    }

    public static void refreshFolderTabsOnActiveDialogs() {
        List<Object> snapshot;
        synchronized (ACTIVE_MAIN_DIALOGS) {
            snapshot = new ArrayList<>(ACTIVE_MAIN_DIALOGS.keySet());
        }
        if (snapshot.isEmpty()) return;
        String updName = Obfuscate.getMethodName("DialogsActivity", "updateTabsMetadata");
        MainThread.post(() -> {
            for (Object dialogs : snapshot) {
                if (dialogs == null) continue;
                try {
                    Method m = ReflectHelper.findMethodExactIfExists(
                            dialogs.getClass(), updName, boolean.class, boolean.class);
                    if (m == null && !"updateTabsMetadata".equals(updName)) {
                        m = ReflectHelper.findMethodExactIfExists(
                                dialogs.getClass(), "updateTabsMetadata", boolean.class, boolean.class);
                    }
                    if (m != null) {
                        m.setAccessible(true);
                        m.invoke(dialogs, true, true);
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    /**
     * Attaches the header title long-press handler for {@link HiddenChatsHooks}.
     */
    public static void attachUnifiedTitleLongPress(View titleView) {
        if (titleView == null
                || (Boolean.TRUE.equals(titleView.getTag(TAG_TITLE_LONG_PRESS)) && titleView.isLongClickable())) {
            return;
        }
        titleView.setTag(TAG_TITLE_LONG_PRESS, Boolean.TRUE);
        titleView.setLongClickable(true);
        titleView.setOnLongClickListener(v -> {
            HiddenChatsConfig.State hs = HiddenChatsConfig.load();
            if (hs.enabled && hs.hasPinConfigured() && hs.triggerTitleLongPress) {
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                HiddenChatsHooks.openVaultWithAuth(Utils.getCurrentActivity());
                return true;
            }
            return false;
        });
    }

    /**
     * Binds the unified title long-press trigger to ActionBar title view(s) ONLY.
     * Never attach long-click listeners to {@code DialogStoriesCell} or its {@code titleView},
     * which are {@code MATCH_PARENT}-width overlays sitting above {@code ActionBar} in Telegram 13.4+.
     */
    public static void bindDialogsTitleLongPressTargets(Object dialogsActivity, Object actionBar) {
        if (actionBar != null) {
            View tv = findActionBarTitleView(actionBar);
            if (tv != null && tv != actionBar) {
                attachUnifiedTitleLongPress(tv);
            }
            try {
                String titleFld = Obfuscate.getFieldName("ActionBar", "titleTextView");
                Field tf = ReflectHelper.findFieldIfExists(actionBar.getClass(), titleFld);
                if (tf == null && !"titleTextView".equals(titleFld)) {
                    tf = ReflectHelper.findFieldIfExists(actionBar.getClass(), "titleTextView");
                }
                if (tf != null) {
                    tf.setAccessible(true);
                    Object tvObj = tf.get(actionBar);
                    if (tvObj instanceof View && tvObj != actionBar) {
                        attachUnifiedTitleLongPress((View) tvObj);
                    } else if (tvObj instanceof Object[]) {
                        for (Object el : (Object[]) tvObj) {
                            if (el instanceof View && el != actionBar) {
                                attachUnifiedTitleLongPress((View) el);
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    private static void hookChatPreviewActionButtons() {
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;
        String createViewName = Obfuscate.getMethodName("ChatActivity", "createView");
        Method m = ReflectHelper.findMethodInHierarchy(chatCls, createViewName, Context.class);
        if (m == null && !"createView".equals(createViewName)) {
            m = ReflectHelper.findMethodInHierarchy(chatCls, "createView", Context.class);
        }
        if (m == null) return;
        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                ChatListUxConfig.State cfg = ChatListUxConfig.load();
                if (!cfg.enabled || !cfg.chatPreviewActionButtons || param.thisObject == null) return;
                if (!isFragmentInPreviewMode(param.thisObject)) return;
                if (!(param.getResult() instanceof ViewGroup)) return;
                try {
                    attachChatPreviewActionBar(param.thisObject, (ViewGroup) param.getResult());
                } catch (Throwable ignored) {}
            }
        });
    }

    private static boolean isFragmentInPreviewMode(Object fragment) {
        if (fragment == null) return false;
        if (MappedReflect.getBoolean(fragment, "BaseFragment", "inPreviewMode", false)) {
            return true;
        }
        try {
            Method m = ReflectHelper.findMethodInHierarchy(fragment.getClass(), "isInPreviewMode");
            if (m != null && m.getReturnType() == boolean.class) {
                return Boolean.TRUE.equals(m.invoke(fragment));
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static void attachChatPreviewActionBar(Object chatFrag, ViewGroup root) {
        if (root.findViewWithTag(TAG_PREVIEW_ACTIONS_BAR) != null) return;
        Context ctx = root.getContext();
        if (ctx == null) return;
        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        Typeface mediumTf = AndroidHelpers.mediumTypeface();
        int padH = UiSheetComponents.dp(ctx, 10);
        int padV = UiSheetComponents.dp(ctx, 8);

        LinearLayout bar = new LinearLayout(ctx);
        bar.setTag(TAG_PREVIEW_ACTIONS_BAR);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(padH, padV, padH, padV);
        bar.setBackground(UiDesign.createCardDrawable(p, UiSheetComponents.dp(ctx, 18)));
        bar.setElevation(UiSheetComponents.dp(ctx, 6));

        String openLabel = LocaleController.getString(ctx, "OpenChat");
        if (openLabel == null || openLabel.trim().isEmpty()) {
            openLabel = LocaleController.getString(ctx, "Open");
        }
        if (openLabel == null || openLabel.trim().isEmpty()) {
            openLabel = "Open";
        }
        TextView openBtn = UiSheetComponents.createActionButton(
                ctx, p, mediumTf, openLabel, UiSheetComponents.BUTTON_PRIMARY);
        openBtn.setOnClickListener(v -> expandPreviewChat(chatFrag));

        TextView closeBtn = UiSheetComponents.createActionButton(
                ctx, p, mediumTf, Translator.get(Keys.Cancel), UiSheetComponents.BUTTON_SECONDARY);
        closeBtn.setOnClickListener(v -> finishPreviewChat(chatFrag));

        LinearLayout.LayoutParams btnLp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        btnLp1.setMarginEnd(UiSheetComponents.dp(ctx, 8));
        LinearLayout.LayoutParams btnLp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bar.addView(openBtn, btnLp1);
        bar.addView(closeBtn, btnLp2);

        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        int m = UiSheetComponents.dp(ctx, 12);
        barLp.setMargins(m, 0, m, m);
        root.addView(bar, barLp);
    }

    private static void expandPreviewChat(Object chatFrag) {
        if (chatFrag == null) return;
        try {
            Object parentLayout = MappedReflect.getObject(chatFrag, "BaseFragment", "parentLayout");
            if (parentLayout != null) {
                Method expand = ReflectHelper.findMethodInHierarchy(parentLayout.getClass(), "expandPreviewFragment");
                if (expand != null) {
                    expand.invoke(parentLayout);
                    return;
                }
            }
            Method finishPrev = ReflectHelper.findMethodInHierarchy(chatFrag.getClass(), "finishPreviewFragment");
            if (finishPrev != null) {
                finishPrev.invoke(chatFrag);
            }
            com.magiii.televipnext.telegram.virtuals.ui.ChatActivity chat =
                    new com.magiii.televipnext.telegram.virtuals.ui.ChatActivity(chatFrag);
            long did = chat.getDialogId();
            Activity act = Utils.getCurrentActivity();
            if (did != 0L && act != null) {
                openDialogById(act, did);
            }
        } catch (Throwable ignored) {}
    }

    private static void finishPreviewChat(Object chatFrag) {
        if (chatFrag == null) return;
        try {
            Method finishPrev = ReflectHelper.findMethodInHierarchy(chatFrag.getClass(), "finishPreviewFragment");
            if (finishPrev != null) {
                finishPrev.invoke(chatFrag);
                return;
            }
            String finishBool = Obfuscate.getMethodName("BaseFragment", "finishFragmentBool");
            Method fm = ReflectHelper.findMethodInHierarchy(chatFrag.getClass(), finishBool, boolean.class);
            if (fm == null) fm = ReflectHelper.findMethodInHierarchy(chatFrag.getClass(), "finishFragment", boolean.class);
            if (fm != null) {
                fm.invoke(chatFrag, true);
            }
        } catch (Throwable ignored) {}
    }

    /**
     * Checks whether a touch-down X coordinate is inside the safe inner-edge band for the
     * Quick Side Menu swipe gesture (strictly outside Android's {@code <= 28dp} system back edge).
     */
    static boolean isSafeSideMenuSwipeStart(float downX, int viewWidth, float density, boolean rtl) {
        float d = density > 0f ? density : 1f;
        float systemBackEdgePx = 28f * d;
        float outerBandPx = 76f * d;
        if (rtl && viewWidth > 0) {
            float fromRight = viewWidth - downX;
            return fromRight > systemBackEdgePx && fromRight <= outerBandPx;
        }
        return downX > systemBackEdgePx && downX <= outerBandPx;
    }

    private static void attachEdgeSwipeSideMenu(ViewGroup root) {
        if (root == null || Boolean.TRUE.equals(root.getTag(TAG_EDGE_SWIPE_GUARD))) return;
        root.setTag(TAG_EDGE_SWIPE_GUARD, Boolean.TRUE);
        Class<?> viewCls = root.getClass();
        if (!HOOKED_SWIPE_VIEW_CLASSES.add(viewCls)) return;
        Method interceptM = ReflectHelper.findMethodInHierarchy(viewCls, "onInterceptTouchEvent", MotionEvent.class);
        if (interceptM == null) return;
        HMethod.hookMethod(interceptM, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!BottomBarTabsConfig.isSwipeSideMenu()) return;
                if (!(param.thisObject instanceof View)) return;
                View v = (View) param.thisObject;
                if (!Boolean.TRUE.equals(v.getTag(TAG_EDGE_SWIPE_GUARD))) return;
                if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof MotionEvent)) return;
                MotionEvent ev = (MotionEvent) param.args[0];

                float[] state = v.getTag(TAG_EDGE_SWIPE_STATE) instanceof float[]
                        ? (float[]) v.getTag(TAG_EDGE_SWIPE_STATE) : null;
                if (state == null) {
                    state = new float[]{-1f, -1f};
                    v.setTag(TAG_EDGE_SWIPE_STATE, state);
                }
                float density = v.getResources().getDisplayMetrics().density;
                boolean rtl = Translator.isRtl();
                float triggerDx = 76f * density;
                int action = ev.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    if (isSafeSideMenuSwipeStart(ev.getX(), v.getWidth(), density, rtl)) {
                        state[0] = ev.getX();
                        state[1] = ev.getY();
                    } else {
                        state[0] = -1f;
                    }
                } else if (action == MotionEvent.ACTION_MOVE && state[0] >= 0f) {
                    float dx = rtl ? (state[0] - ev.getX()) : (ev.getX() - state[0]);
                    float dy = Math.abs(ev.getY() - state[1]);
                    if (dx >= triggerDx && dy < dx * 0.55f) {
                        state[0] = -1f;
                        Activity act = Utils.getCurrentActivity();
                        if (act != null && !act.isFinishing()) {
                            showQuickSideMenu(act);
                        }
                        param.setResult(Boolean.TRUE);
                    }
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    state[0] = -1f;
                }
            }
        });
    }

    private static void showQuickSideMenu(Activity activity) {
        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.SideMenuTitle), 0.65f, 440);
            int pad = UiSheetComponents.dp(activity, 14);
            LinearLayout card = UiSheetComponents.createCard(activity, p);
            LinearLayout list = new LinearLayout(activity);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setPadding(pad, pad, pad, pad);

            TextView savedBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(Keys.SideMenuSavedMessages), UiSheetComponents.BUTTON_SECONDARY);
            savedBtn.setOnClickListener(v -> {
                sheet.dismiss();
                long selfId = UserConfig.getInstance(UserConfig.getSelectedAccount()).getClientUserId();
                if (selfId > 0L) openDialogById(activity, selfId);
            });
            list.addView(savedBtn, UiSheetComponents.matchWrap());

            TextView settingsBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(Keys.SettingsTitle), UiSheetComponents.BUTTON_PRIMARY);
            settingsBtn.setOnClickListener(v -> {
                sheet.dismiss();
                openTeleVipNextSettings();
            });
            list.addView(settingsBtn, UiSheetComponents.topMarginLp(activity, 8));

            card.addView(list, UiSheetComponents.matchWrap());
            sheet.content.addView(card, UiSheetComponents.matchWrap());
            sheet.present(p.light);
        } catch (Throwable ignored) {}
    }

    public static boolean openDialogById(Activity activity, long dialogId) {
        if (activity == null || activity.isFinishing() || dialogId == 0L) return false;
        try {
            Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            if (chatCls == null) return false;
            Bundle args = new Bundle();
            if (dialogId > 0L) {
                args.putLong("user_id", dialogId);
            } else {
                args.putLong("chat_id", -dialogId);
            }
            Object chatFrag = ReflectHelper.newInstance(chatCls, args);
            if (chatFrag != null) {
                NativeFeatureNavigator.presentFragment(activity, chatFrag, false, false);
                return true;
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        return false;
    }

    public static void refreshLiveDialogsHeaderTitle() {
        MainThread.post(() -> {
            List<Object> snapshot;
            synchronized (ACTIVE_MAIN_DIALOGS) {
                snapshot = new ArrayList<>(ACTIVE_MAIN_DIALOGS.keySet());
            }
            for (Object d : snapshot) {
                if (d == null || !isMainDialogsActivity(d)) continue;
                try {
                    applyHeaderTitleToDialogs(d, true);
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static boolean isMainDialogsActivity(Object dialogsActivity) {
        if (dialogsActivity == null) return false;
        if (MappedReflect.getInt(dialogsActivity, "DialogsActivity", "dialogsType", 0) != 0) {
            return false;
        }
        if (MappedReflect.getInt(dialogsActivity, "DialogsActivity", "folderId", 0) != 0) {
            return false;
        }
        Object argsObj = MappedReflect.getObject(dialogsActivity, "BaseFragment", "arguments");
        if (argsObj instanceof Bundle) {
            Bundle b = (Bundle) argsObj;
            if (b.getInt("dialogsType", 0) != 0
                    || b.getInt("folderId", 0) != 0
                    || b.getBoolean("onlySelect", false)
                    || b.getLong("bot_id", 0L) != 0L
                    || b.getLong("savedDialogId", 0L) != 0L
                    || b.getLong("monoforumDialogId", 0L) != 0L) {
                return false;
            }
        }
        return true;
    }

    private static boolean isMainStoriesCell(Object storiesCell) {
        if (storiesCell == null) return false;
        if (MAIN_STORIES_CELLS.containsKey(storiesCell)) return true;
        Object parent = MappedReflect.getObject(storiesCell, "DialogStoriesCell", "parentFragment");
        if (parent != null && isMainDialogsActivity(parent)) {
            MAIN_STORIES_CELLS.put(storiesCell, Boolean.TRUE);
            return true;
        }
        return false;
    }

    private static Object findDialogStoriesCell(Object dialogsActivity) {
        if (dialogsActivity == null) return null;
        try {
            Object storiesCell = MappedReflect.getObject(dialogsActivity, "DialogsActivity", "dialogStoriesCell");
            if (storiesCell != null) return storiesCell;
            for (Field f : dialogsActivity.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || !View.class.isAssignableFrom(f.getType())) continue;
                if (f.getType().getSimpleName().contains("DialogStoriesCell")) {
                    f.setAccessible(true);
                    Object v = f.get(dialogsActivity);
                    if (v != null) return v;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static boolean isActionBarInOverlayMode(Object actionBar) {
        if (actionBar == null) return false;
        try {
            Object actionMode = MappedReflect.invoke(actionBar, "ActionBar", "getActionMode");
            if (actionMode instanceof View && ((View) actionMode).getVisibility() == View.VISIBLE
                    && ((View) actionMode).getAlpha() > 0.1f) {
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static void captureOriginalActionBarTitle(Object actionBar) {
        if (actionBar == null || ORIGINAL_ACTION_BAR_TITLES.containsKey(actionBar)) return;
        try {
            Object lastTitle = MappedReflect.getObject(actionBar, "ActionBar", "lastTitle");
            if (lastTitle instanceof CharSequence) {
                ORIGINAL_ACTION_BAR_TITLES.put(actionBar, (CharSequence) lastTitle);
                return;
            }
            String title = readActionBarTitle(actionBar);
            if (title != null && !ChatListUxConfig.isTransientHeaderTitle(title)) {
                ORIGINAL_ACTION_BAR_TITLES.put(actionBar, title);
            }
        } catch (Throwable ignored) {}
    }

    private static void applyHeaderTitleToDialogs(Object dialogsActivity, boolean animated) {
        if (dialogsActivity == null) return;
        ChatListUxConfig.State cfg = ChatListUxConfig.load();
        boolean active = ChatListUxConfig.hasCustomHeaderTitle(cfg);

        Object actionBar = MappedReflect.getObject(dialogsActivity, "BaseFragment", "actionBar");
        if (actionBar != null && !isActionBarInOverlayMode(actionBar)) {
            captureOriginalActionBarTitle(actionBar);
            if (active) {
                String cur = readActionBarTitle(actionBar);
                if (!ChatListUxConfig.isTransientHeaderTitle(cur)) {
                    String custom = ChatListUxConfig.formatCustomChatListTitle(cfg, "Telegram");
                    applyActionBarTitlePreservingRightDrawable(actionBar, custom);
                }
            } else {
                CharSequence orig = ORIGINAL_ACTION_BAR_TITLES.get(actionBar);
                if (orig != null) {
                    applyActionBarTitlePreservingRightDrawable(actionBar, orig);
                }
            }
        }

        Object storiesCell = findDialogStoriesCell(dialogsActivity);
        if (storiesCell != null) {
            MAIN_STORIES_CELLS.put(storiesCell, Boolean.TRUE);
            if (active) {
                applyStoriesCellHeaderTitle(storiesCell, cfg, animated);
            } else {
                clearStoriesCellCustomTitle(storiesCell, animated);
            }
        }
    }

    private static void applyStoriesCellHeaderTitle(
            Object storiesCell, ChatListUxConfig.State cfg, boolean animated) {
        if (storiesCell == null) return;
        try {
            if (MappedReflect.getBoolean(storiesCell, "DialogStoriesCell", "hasOverlayText", false)) {
                return;
            }
            Object curObj = MappedReflect.getObject(storiesCell, "DialogStoriesCell", "currentTitle");
            if (curObj instanceof CharSequence && ChatListUxConfig.isTransientHeaderTitle((CharSequence) curObj)) {
                return;
            }
            String custom = ChatListUxConfig.formatCustomChatListTitle(cfg, "Telegram");
            CUSTOM_APPLIED_STORIES_CELLS.put(storiesCell, Boolean.TRUE);
            Object titleView = MappedReflect.getObject(storiesCell, "DialogStoriesCell", "titleView");
            if (curObj instanceof CharSequence && custom.contentEquals((CharSequence) curObj) && titleView != null) {
                Method getTextM = ReflectHelper.findMethodInHierarchy(titleView.getClass(), "getText");
                Object tvText = getTextM != null ? getTextM.invoke(titleView) : null;
                if (tvText instanceof CharSequence && custom.contentEquals((CharSequence) tvText)) {
                    return;
                }
            }
            MappedReflect.setObject(storiesCell, "DialogStoriesCell", "currentTitle", custom);
            if (titleView != null) {
                invokeAnimatedTextSetText(titleView, custom, animated, true);
            }
            Object animFloat = MappedReflect.getObject(storiesCell, "DialogStoriesCell", "titleAnimatedFloat");
            if (animFloat != null) {
                invokeBoolAnimatorSetValue(animFloat, true, animated);
            }
            if (storiesCell instanceof View) {
                ((View) storiesCell).invalidate();
            }
        } catch (Throwable ignored) {}
    }

    private static void clearStoriesCellCustomTitle(Object storiesCell, boolean animated) {
        if (storiesCell == null || !CUSTOM_APPLIED_STORIES_CELLS.containsKey(storiesCell)) return;
        CUSTOM_APPLIED_STORIES_CELLS.remove(storiesCell);
        try {
            if (MappedReflect.getBoolean(storiesCell, "DialogStoriesCell", "hasOverlayText", false)) {
                return;
            }
            MappedReflect.setObject(storiesCell, "DialogStoriesCell", "currentTitle", null);
            String updName = Obfuscate.getMethodName("DialogStoriesCell", "updateItems");
            Method updM = ReflectHelper.findMethodExactIfExists(
                    storiesCell.getClass(), updName, boolean.class, boolean.class);
            if (updM == null && !"updateItems".equals(updName)) {
                updM = ReflectHelper.findMethodExactIfExists(
                        storiesCell.getClass(), "updateItems", boolean.class, boolean.class);
            }
            if (updM != null) {
                updM.setAccessible(true);
                updM.invoke(storiesCell, animated, true);
                return;
            }
            Object titleView = MappedReflect.getObject(storiesCell, "DialogStoriesCell", "titleView");
            if (titleView != null) {
                invokeAnimatedTextSetText(titleView, null, animated, true);
            }
            Object animFloat = MappedReflect.getObject(storiesCell, "DialogStoriesCell", "titleAnimatedFloat");
            if (animFloat != null) {
                invokeBoolAnimatorSetValue(animFloat, false, animated);
            }
            if (storiesCell instanceof View) {
                ((View) storiesCell).invalidate();
            }
        } catch (Throwable ignored) {}
    }

    private static void invokeAnimatedTextSetText(
            Object titleView, CharSequence text, boolean animated, boolean cancel) {
        try {
            String mName = Obfuscate.getMethodName("AnimatedTextView", "setText");
            Method m = ReflectHelper.findMethodInHierarchy(
                    titleView.getClass(), mName, CharSequence.class, boolean.class, boolean.class);
            if (m == null && !"setText".equals(mName)) {
                m = ReflectHelper.findMethodInHierarchy(
                        titleView.getClass(), "setText", CharSequence.class, boolean.class, boolean.class);
            }
            if (m != null) {
                m.setAccessible(true);
                m.invoke(titleView, text, animated, cancel);
            }
        } catch (Throwable ignored) {}
    }

    private static void invokeBoolAnimatorSetValue(Object animFloat, boolean value, boolean animated) {
        try {
            String mName = Obfuscate.getMethodName("BoolAnimator", "setValue");
            Method m = ReflectHelper.findMethodInHierarchy(
                    animFloat.getClass(), mName, boolean.class, boolean.class);
            if (m == null && !"setValue".equals(mName)) {
                m = ReflectHelper.findMethodInHierarchy(
                        animFloat.getClass(), "setValue", boolean.class, boolean.class);
            }
            if (m != null) {
                m.setAccessible(true);
                m.invoke(animFloat, value, animated);
            }
        } catch (Throwable ignored) {}
    }

    private static void applyActionBarTitlePreservingRightDrawable(Object actionBar, CharSequence title) {
        if (actionBar == null || title == null) return;
        try {
            Object curLast = MappedReflect.getObject(actionBar, "ActionBar", "lastTitle");
            if (curLast == title || (curLast != null && title.equals(curLast))) {
                return;
            }
            Method setTd = findActionBarSetTitleDrawable(actionBar.getClass());
            if (setTd != null) {
                Object rightDrawable = MappedReflect.getObject(actionBar, "ActionBar", "lastRightDrawable");
                Object safeDrawable = (rightDrawable != null && setTd.getParameterTypes()[1].isInstance(rightDrawable))
                        ? rightDrawable : null;
                setTd.setAccessible(true);
                setTd.invoke(actionBar, title, safeDrawable);
                return;
            }
            Method m = ReflectHelper.findMethodExactIfExists(
                    actionBar.getClass(), "setTitle", CharSequence.class);
            if (m != null) {
                m.setAccessible(true);
                m.invoke(actionBar, title);
            }
        } catch (Throwable ignored) {}
    }

    private static Method findActionBarSetTitleDrawable(Class<?> abClass) {
        String setTdName = Obfuscate.getMethodName("ActionBar", "setTitleDrawable");
        for (Class<?> c = abClass; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (m.getParameterCount() != 2) continue;
                Class<?>[] p = m.getParameterTypes();
                if (p[0] == CharSequence.class && !p[1].isPrimitive()
                        && (m.getName().equals(setTdName) || "setTitle".equals(m.getName()))) {
                    return m;
                }
            }
        }
        return null;
    }

    private static void openTeleVipNextSettings() {
        try {
            SettingsController ctrl = SettingsManager.getSettingsController();
            Activity act = Utils.getCurrentActivity();
            if (ctrl != null && act != null && !act.isFinishing()) {
                ctrl.openView();
            }
        } catch (Throwable ignored) {}
    }

    private static String readActionBarTitle(Object actionBar) {
        try {
            Method m = ReflectHelper.findMethodExactIfExists(actionBar.getClass(), "getTitle");
            if (m != null) {
                Object r = m.invoke(actionBar);
                if (r instanceof CharSequence) return r.toString();
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static View findActionBarTitleView(Object actionBar) {
        try {
            Method m = ReflectHelper.findMethodExactIfExists(actionBar.getClass(), "getTitleTextView");
            if (m != null) {
                Object r = m.invoke(actionBar);
                if (r instanceof View) return (View) r;
            }
            if (actionBar instanceof View) {
                return (View) actionBar;
            }
        } catch (Throwable ignored) {}
        return null;
    }
}
