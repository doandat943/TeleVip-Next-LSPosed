package com.magiii.televipnext.features.ui;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.NativeFeatureNavigator;
import com.magiii.televipnext.settings.SettingsManager;
import com.magiii.televipnext.settings.controller.SettingsController;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.virtuals.ui.ProfileActivity;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Method;

/**
 * Runtime hooks for Chat List &amp; Interface UX enhancements:
 * <ul>
 *     <li>Disable Chat Swipe Actions ({@code SharedConfig#getChatSwipeAction})</li>
 *     <li>Turn off View haptic feedback</li>
 *     <li>Custom Chat List Title / Emoji + Long-Press Title Shortcut to TeleVip Settings</li>
 *     <li>Hide Folder Tab Unread Counters</li>
 *     <li>Open Chat by Numeric ID &amp; Local Peer Nicknames</li>
 * </ul>
 */
public final class ChatListUxHooks {

    private static final int TAG_TITLE_LONG_PRESS = 0x5456544C;
    private static volatile boolean initialized = false;

    private ChatListUxHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            hookDisableSwipeActions();
            hookDisableHaptics();
            hookDialogsTitleAndShortcut();
            hookFolderTabCounters();
            hookLocalPeerAliasDisplay();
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
                        // -1 = SharedConfig.SWIPE_ACTION_NONE (no sideways swipe action)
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

    private static void hookDialogsTitleAndShortcut() {
        Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
        if (dialogsCls == null) return;

        String createViewName = Obfuscate.getMethodName("DialogsActivity", "createView");
        Method createViewM = ReflectHelper.findMethodInHierarchy(dialogsCls, createViewName, Context.class);
        if (createViewM == null && !"createView".equals(createViewName)) {
            createViewM = ReflectHelper.findMethodInHierarchy(dialogsCls, "createView", Context.class);
        }
        if (createViewM == null) return;

        HMethod.hookMethod(createViewM, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (param.thisObject == null) return;
                ChatListUxConfig.State cfg = ChatListUxConfig.load();
                if (!cfg.enabled) return;
                try {
                    Object actionBar = MappedReflect.getObject(param.thisObject, "BaseFragment", "actionBar");
                    if (actionBar == null) return;

                    // Apply custom chat list title/emoji if configured
                    if (!cfg.customTitle.isEmpty() || !cfg.titleEmoji.isEmpty()) {
                        String curTitle = readActionBarTitle(actionBar);
                        String custom = ChatListUxConfig.formatCustomChatListTitle(cfg, curTitle);
                        applyActionBarTitle(actionBar, custom);
                    }

                    // Attach long-press shortcut on ActionBar title view to open TeleVip Settings
                    if (cfg.longPressTitleOpensSettings) {
                        View titleView = findActionBarTitleView(actionBar);
                        if (titleView != null && !Boolean.TRUE.equals(titleView.getTag(TAG_TITLE_LONG_PRESS))) {
                            titleView.setTag(TAG_TITLE_LONG_PRESS, Boolean.TRUE);
                            titleView.setLongClickable(true);
                            titleView.setOnLongClickListener(v -> {
                                try {
                                    SettingsController ctrl = SettingsManager.getSettingsController();
                                    Activity act = Utils.getCurrentActivity();
                                    if (ctrl != null && act != null && !act.isFinishing()) {
                                        ctrl.openView();
                                        return true;
                                    }
                                } catch (Throwable ignored) {}
                                return false;
                            });
                        }
                    }
                } catch (Throwable ignored) {}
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
                    if (tabsList instanceof java.util.List<?>) {
                        for (Object tab : (java.util.List<?>) tabsList) {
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
        // Apply local-only peer nickname on ChatActivity header title (never modifies TLRPC$User/Chat)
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
     * Opens a Telegram user, group, or channel directly by numeric ID (including Bot API {@code -100...}).
     */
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
