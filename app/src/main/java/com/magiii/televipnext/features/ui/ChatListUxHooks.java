package com.magiii.televipnext.features.ui;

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
import android.widget.Toast;

import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.chats.NotificationGuardHooks;
import com.magiii.televipnext.features.ghost.GhostPeerResolver;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsHooks;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.MappingKeys;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.NativeFeatureNavigator;
import com.magiii.televipnext.settings.SettingsManager;
import com.magiii.televipnext.settings.controller.SettingsController;
import com.magiii.televipnext.settings.ui.UiBottomSheet;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiSheetComponents;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.messenger.LocaleController;
import com.magiii.televipnext.virtuals.messenger.MessagesController;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Runtime hooks for Chat List &amp; Navigation UX enhancements:
 * <ul>
 *     <li>Disable Chat Swipe Actions ({@code SharedConfig#getChatSwipeAction})</li>
 *     <li>Turn off View haptic feedback</li>
 *     <li>Custom Chat List Title / Emoji + Long-Press Title Shortcut to TeleVip Settings</li>
 *     <li>Hide Folder Tab Unread Counters</li>
 *     <li>Disable Pull-to-Archive gesture</li>
 *     <li>Hide "Your contacts on Telegram" section in short chat lists</li>
 *     <li>Quiet Contacts permission nag after first decline</li>
 *     <li>Find names written in styled Unicode letters via {@link StyledTextNormalizer}</li>
 *     <li>Open a chosen Telegram folder automatically on launch &amp; 1-tap Folders by Chat Type</li>
 *     <li>Edge-swipe right Side Menu drawer on modern tab-only Telegram clients</li>
 *     <li>Open Chat by Numeric ID &amp; Local Peer Nicknames</li>
 * </ul>
 */
public final class ChatListUxHooks {

    private static final int TAG_TITLE_LONG_PRESS = 0x5456544C;
    private static final int TAG_EDGE_SWIPE_GUARD = 0x5456534D;
    private static final int TAG_EDGE_SWIPE_STATE = 0x5456534E;
    private static final int TAG_PREVIEW_ACTIONS_BAR = 0x54565042;
    private static final String PREF_CONTACTS_PROMPT_SEEN = "televipnext_contacts_prompt_seen";

    private static volatile boolean initialized = false;
    private static volatile boolean launchFolderApplied = false;
    private static final Set<Class<?>> HOOKED_SWIPE_VIEW_CLASSES =
            Collections.synchronizedSet(new HashSet<>());

    private ChatListUxHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            hookDisableSwipeActions();
            hookDisableHaptics();
            hookDialogsUxAndShortcuts();
            hookFolderTabCounters();
            hookHideContactsOnTelegram();
            hookQuietContactsNag();
            hookStyledUnicodeSearch();
            hookLocalPeerAliasDisplay();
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
                        param.setResult(-1);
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

        // 2. Title customization, long-press settings shortcut & edge-swipe quick Side Menu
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
                    ChatListUxConfig.State cfg = ChatListUxConfig.load();
                    try {
                        Object actionBar = MappedReflect.getObject(param.thisObject, "BaseFragment", "actionBar");
                        if (actionBar != null) {
                            if (cfg.enabled && (!cfg.customTitle.isEmpty() || !cfg.titleEmoji.isEmpty())) {
                                String curTitle = readActionBarTitle(actionBar);
                                String custom = ChatListUxConfig.formatCustomChatListTitle(cfg, curTitle);
                                applyActionBarTitle(actionBar, custom);
                            }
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

        // 3. Launch directly into user-chosen folder once per cold launch
        String onResumeName = Obfuscate.getMethodName("DialogsActivity", "onResume");
        Method onResumeM = ReflectHelper.findMethodInHierarchy(dialogsCls, onResumeName);
        if (onResumeM == null && !"onResume".equals(onResumeName)) {
            onResumeM = ReflectHelper.findMethodInHierarchy(dialogsCls, "onResume");
        }
        if (onResumeM != null) {
            HMethod.hookMethod(onResumeM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (launchFolderApplied || param.thisObject == null) return;
                    ChatListUxConfig.State cfg = ChatListUxConfig.load();
                    if (!cfg.enabled || cfg.launchFolderId <= 0) return;
                    int dialogsType = MappedReflect.getInt(param.thisObject, "DialogsActivity", "dialogsType", 0);
                    if (dialogsType != 0) return;
                    launchFolderApplied = true;
                    final Object target = param.thisObject;
                    final int folderId = cfg.launchFolderId;
                    Object fragView = MappedReflect.getObject(target, "BaseFragment", "fragmentView");
                    if (fragView instanceof View) {
                        ((View) fragView).postDelayed(() -> scrollToFolderById(target, folderId), 220L);
                    }
                }
            });
        }

        // 4. Pin unmuted unread chats on top (preserving folder rows & pinned chats first)
        hookPinUnreadChats(dialogsCls);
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
                if (orig.size() <= 1) return;

                int acc = (param.args != null && param.args.length > 0 && param.args[0] instanceof Integer)
                        ? (Integer) param.args[0] : UserConfig.getSelectedAccount();
                final MessagesController mc = MessagesController.getInstance(acc);
                ArrayList<Object> partitioned = partitionDialogsUnreadOnTop(orig, dialog -> {
                    if (dialog == null || ClassLoad.isTlInstance(dialog, ClassNames.TLRPC_TL_DIALOG_FOLDER, "TL_dialogFolder")) {
                        return 0;
                    }
                    if (MappedReflect.getBoolean(dialog, "TLRPC$Dialog", "pinned", false)) {
                        return 0;
                    }
                    boolean hasUnread = MappedReflect.getInt(dialog, "TLRPC$Dialog", "unread_count", 0) > 0
                            || MappedReflect.getBoolean(dialog, "TLRPC$Dialog", "unread_mark", false);
                    if (!hasUnread) return 2;
                    long did = MappedReflect.getLong(dialog, MappingKeys.OWNER_TLRPC_DIALOG, MappingKeys.FIELD_ID, 0L);
                    if (did == 0L) {
                        did = GhostPeerResolver.dialogIdFromPeer(
                                MappedReflect.getObject(dialog, MappingKeys.OWNER_TLRPC_DIALOG, MappingKeys.FIELD_PEER));
                    }
                    if (did != 0L && NotificationGuardHooks.isDialogMuted(mc, did)) {
                        return 2;
                    }
                    return 1;
                });
                boolean changed = partitioned.size() != orig.size();
                if (!changed) {
                    for (int i = 0; i < orig.size(); i++) {
                        if (partitioned.get(i) != orig.get(i)) {
                            changed = true;
                            break;
                        }
                    }
                }
                if (changed) {
                    param.setResult(partitioned);
                }
            }
        });
    }

    private static void scrollToFolderById(Object dialogsActivity, int folderId) {
        try {
            String scrollName = Obfuscate.getMethodName("DialogsActivity", "scrollToFolder");
            Method m = ReflectHelper.findMethodExactIfExists(dialogsActivity.getClass(), scrollName, int.class);
            if (m == null && !"scrollToFolder".equals(scrollName)) {
                m = ReflectHelper.findMethodExactIfExists(dialogsActivity.getClass(), "scrollToFolder", int.class);
            }
            if (m != null) {
                m.setAccessible(true);
                m.invoke(dialogsActivity, folderId);
                return;
            }
            // Fallback: FilterTabsView#selectTabWithId(int, float)
            Object tabsView = MappedReflect.getObject(dialogsActivity, "DialogsActivity", "filterTabsView");
            if (tabsView != null) {
                Method sel = ReflectHelper.findMethodExactIfExists(
                        tabsView.getClass(), "selectTabWithId", int.class, float.class);
                if (sel != null) {
                    sel.setAccessible(true);
                    sel.invoke(tabsView, folderId, 1.0f);
                }
            }
        } catch (Throwable ignored) {}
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
                    Object tabsList = ReflectHelper.getObjectField(param.thisObject, "tabs");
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

    private static void hookLocalPeerAliasDisplay() {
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
                if (param.thisObject == null) return;
                try {
                    com.magiii.televipnext.virtuals.ui.ChatActivity chat =
                            new com.magiii.televipnext.virtuals.ui.ChatActivity(param.thisObject);
                    long did = chat.getDialogId();
                    String alias = LocalPeerAliasStore.getAlias(did);
                    if (alias == null || alias.isEmpty()) return;
                    Object avatarContainer = MappedReflect.getObject(param.thisObject, "ChatActivity", "avatarContainer");
                    if (avatarContainer != null) {
                        Method setTitle = ReflectHelper.findMethodExactIfExists(
                                avatarContainer.getClass(), "setTitle", CharSequence.class);
                        if (setTitle != null) {
                            setTitle.setAccessible(true);
                            setTitle.invoke(avatarContainer, alias);
                        }
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    /**
     * Unified title long-press handler shared by {@link ChatListUxHooks} and {@link HiddenChatsHooks}
     * so neither clobbers the other and toggling either feature OFF takes effect immediately.
     */
    public static void attachUnifiedTitleLongPress(View titleView) {
        if (titleView == null || Boolean.TRUE.equals(titleView.getTag(TAG_TITLE_LONG_PRESS))) return;
        titleView.setTag(TAG_TITLE_LONG_PRESS, Boolean.TRUE);
        titleView.setLongClickable(true);
        titleView.setOnLongClickListener(v -> {
            HiddenChatsConfig.State hs = HiddenChatsConfig.load();
            if (hs.enabled && hs.hasPinConfigured() && hs.triggerTitleLongPress) {
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                HiddenChatsHooks.openVaultWithAuth(Utils.getCurrentActivity());
                return true;
            }
            ChatListUxConfig.State cs = ChatListUxConfig.load();
            if (cs.enabled && cs.longPressTitleOpensSettings) {
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                openTeleVipNextSettings();
                return true;
            }
            return false;
        });
    }

    /**
     * Binds the unified title long-press trigger to ActionBar title view(s) AND Telegram 13.4+
     * {@code DialogStoriesCell} title views.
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
                    if (tvObj instanceof View) {
                        attachUnifiedTitleLongPress((View) tvObj);
                    } else if (tvObj instanceof Object[]) {
                        for (Object el : (Object[]) tvObj) {
                            if (el instanceof View) attachUnifiedTitleLongPress((View) el);
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        // Telegram 13.4+: DialogStoriesCell owns the visible title text on DialogsActivity
        if (dialogsActivity != null) {
            try {
                Object storiesCell = MappedReflect.getObject(dialogsActivity, "DialogsActivity", "dialogStoriesCell");
                if (storiesCell == null) {
                    for (Field f : dialogsActivity.getClass().getDeclaredFields()) {
                        if (Modifier.isStatic(f.getModifiers()) || !View.class.isAssignableFrom(f.getType())) continue;
                        String sn = f.getType().getSimpleName();
                        if (sn.contains("DialogStoriesCell")) {
                            f.setAccessible(true);
                            storiesCell = f.get(dialogsActivity);
                            if (storiesCell != null) break;
                        }
                    }
                }
                if (storiesCell instanceof View) {
                    View storiesView = (View) storiesCell;
                    attachUnifiedTitleLongPress(storiesView);
                    Object storiesTitle = MappedReflect.getObject(storiesCell, "DialogStoriesCell", "titleView");
                    if (storiesTitle instanceof View) {
                        attachUnifiedTitleLongPress((View) storiesTitle);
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
        Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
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
            com.magiii.televipnext.virtuals.ui.ChatActivity chat =
                    new com.magiii.televipnext.virtuals.ui.ChatActivity(chatFrag);
            long did = chat.getDialogId();
            Activity act = Utils.getCurrentActivity();
            if (did != 0L && act != null) {
                openChatById(act, String.valueOf(did));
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
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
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
                if (selfId > 0L) openChatById(activity, String.valueOf(selfId));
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

    /**
     * Lists existing Telegram DialogFilter folders as (folderId -> title) for the Launch Folder picker.
     */
    public static Map<Integer, String> listTelegramFolders() {
        Map<Integer, String> out = new LinkedHashMap<>();
        try {
            MessagesController mc = MessagesController.getInstance(UserConfig.getSelectedAccount());
            if (mc == null || mc.getMessagesControllerObject() == null) return out;
            Object filtersObj = ReflectHelper.getObjectField(mc.getMessagesControllerObject(), "dialogFilters");
            if (!(filtersObj instanceof List<?>)) return out;
            for (Object f : (List<?>) filtersObj) {
                if (f == null) continue;
                int id = ReflectHelper.getIntField(f, "id");
                if (id <= 0) continue;
                Object nameObj = ReflectHelper.getObjectField(f, "name");
                String name = nameObj != null ? nameObj.toString().trim() : ("Folder " + id);
                if (!name.isEmpty()) {
                    out.put(id, name);
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    /**
     * Creates Telegram's 4 standard chat-type folders (Private, Groups, Channels, Bots) if missing.
     * Uses Telegram's native {@code DialogFilter} flags so folders sync across devices.
     */
    public static int createFoldersByChatType() {
        int created = 0;
        try {
            MessagesController mc = MessagesController.getInstance(UserConfig.getSelectedAccount());
            if (mc == null || mc.getMessagesControllerObject() == null) return 0;
            Object rawMc = mc.getMessagesControllerObject();

            // Telegram DialogFilter flags: CONTACTS=1, NON_CONTACTS=2, GROUPS=4, CHANNELS=8, BOTS=16
            String[][] specs = new String[][]{
                    {"Private", "3"},
                    {"Groups", "4"},
                    {"Channels", "8"},
                    {"Bots", "16"}
            };
            Map<Integer, String> existing = listTelegramFolders();
            int nextId = 2;
            for (int id : existing.keySet()) {
                if (id >= nextId) nextId = id + 1;
            }

            Class<?> filterCls = ClassLoad.getClass("org.telegram.messenger.MessagesController$DialogFilter", Utils.classLoader, false);
            if (filterCls == null) return 0;
            Method addFilterM = null;
            for (Method m : rawMc.getClass().getDeclaredMethods()) {
                if ("addFilter".equals(m.getName()) && m.getParameterCount() >= 1
                        && filterCls.isAssignableFrom(m.getParameterTypes()[0])) {
                    addFilterM = m;
                    break;
                }
            }
            if (addFilterM == null) return 0;
            addFilterM.setAccessible(true);

            for (String[] spec : specs) {
                boolean already = false;
                for (String ex : existing.values()) {
                    if (spec[0].equalsIgnoreCase(ex)) {
                        already = true;
                        break;
                    }
                }
                if (already) continue;
                Object filter = ReflectHelper.newInstance(filterCls);
                if (filter == null) continue;
                ReflectHelper.setIntField(filter, "id", nextId++);
                ReflectHelper.setObjectField(filter, "name", spec[0]);
                ReflectHelper.setIntField(filter, "flags", Integer.parseInt(spec[1]));
                if (addFilterM.getParameterCount() == 2) {
                    addFilterM.invoke(rawMc, filter, true);
                } else {
                    addFilterM.invoke(rawMc, filter);
                }
                created++;
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        return created;
    }

    public static boolean openChatById(Activity activity, String rawInput) {
        if (activity == null || activity.isFinishing()) return false;
        long dialogId = ChatListUxConfig.parseOpenByDialogId(rawInput);
        if (dialogId == 0L) {
            Toast.makeText(activity, Translator.get(Keys.ChatListUxOpenByIdInvalid), Toast.LENGTH_SHORT).show();
            return false;
        }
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
        return "Telegram";
    }

    private static void applyActionBarTitle(Object actionBar, String title) {
        try {
            Method m = ReflectHelper.findMethodExactIfExists(actionBar.getClass(), "setTitle", CharSequence.class);
            if (m != null) {
                m.setAccessible(true);
                m.invoke(actionBar, title);
            }
        } catch (Throwable ignored) {}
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
