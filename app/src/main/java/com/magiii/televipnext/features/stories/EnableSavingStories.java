package com.magiii.televipnext.features.stories;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.features.system.TelePremium;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

public class EnableSavingStories {

    private static final String EXTRA_ORIG_ALLOW_SHARE = "televip.story.origAllowShare";
    private static final String EXTRA_TARGET_PSV = "televip.story.targetPsv";
    private static final String EXTRA_MENU_ENTERED = "televip.story.menuEntered";
    private static final String EXTRA_LOCAL_PREM_ENTERED = "televip.story.localPremEntered";
    private static final String EXTRA_REAL_PREM_ENTERED = "televip.story.realPremEntered";

    private static final ThreadLocal<int[]> SAVE_MENU_DEPTH =
            ThreadLocal.withInitial(() -> new int[1]);
    private static final ThreadLocal<int[]> STEALTH_ITEM_DEPTH =
            ThreadLocal.withInitial(() -> new int[1]);

    public static volatile boolean isEnable = false;
    private static volatile boolean storyMenuHooked = false;

    static boolean isEnabled() {
        return ConfigManager.enableSavingStories != null
                && ConfigManager.enableSavingStories.isEnable();
    }

    /**
     * Returns true while building the story 3-dot menu (outside {@code createStealthModeItem})
     * so Telegram renders an unlocked "Save to gallery" item even when Local Premium is off.
     */
    public static boolean isStorySaveMenuContextActive() {
        return isEnabled() && isScopeActiveForTesting();
    }

    static boolean isSaveableStoryItem(Object storyItem, String mediaField) {
        if (storyItem == null) return false;
        String clsName = storyItem.getClass().getName();
        if (clsName.contains("TL_storyItemDeleted") || clsName.contains("TL_storyItemSkipped")) {
            return false;
        }
        if (mediaField != null && !mediaField.isEmpty()) {
            Field f = ReflectHelper.findFieldIfExists(storyItem.getClass(), mediaField);
            if (f != null) {
                try {
                    return f.get(storyItem) != null;
                } catch (Throwable ignored) {
                }
            }
        }
        return true;
    }

    static void enterSaveMenuScope() {
        int[] depth = SAVE_MENU_DEPTH.get();
        if (depth != null) depth[0]++;
    }

    static void exitSaveMenuScope() {
        int[] depth = SAVE_MENU_DEPTH.get();
        if (depth != null && depth[0] > 0) depth[0]--;
    }

    static void enterStealthItemScope() {
        int[] depth = STEALTH_ITEM_DEPTH.get();
        if (depth != null) depth[0]++;
    }

    static void exitStealthItemScope() {
        int[] depth = STEALTH_ITEM_DEPTH.get();
        if (depth != null && depth[0] > 0) depth[0]--;
    }

    static boolean isScopeActiveForTesting() {
        int[] saveDepth = SAVE_MENU_DEPTH.get();
        int[] stealthDepth = STEALTH_ITEM_DEPTH.get();
        return saveDepth != null && saveDepth[0] > 0
                && (stealthDepth == null || stealthDepth[0] == 0);
    }

    public static void init() {
        TelePremium.ensureUserConfigHookInstalled();
        if (isEnable) return;
        try {
            Class<?> holderCls = ClassLoad.getClass(ClassNames.STORY_ITEM_HOLDER);
            if (holderCls == null) return;

            isEnable = true;
            HMethod.hookMethod(
                    holderCls,
                    Obfuscate.getMethodName("PeerStoriesView$StoryItemHolder", "allowScreenshots"),
                    new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (isEnabled()) {
                                param.setResult(true);
                            }
                        }
                    });

            ensureStoryMenuScopeHookInstalled();
        } catch (Throwable t) {
            isEnable = false;
            Logger.e(t);
        }
    }

    public static void ensureStoryMenuScopeHookInstalled() {
        TelePremium.ensureUserConfigHookInstalled();
        if (storyMenuHooked) return;
        try {
            if (hookStoryPopupMenu()) {
                storyMenuHooked = true;
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static boolean hookStoryPopupMenu() {
        Class<?> menuCls = ClassLoad.getClass(ClassNames.PEER_STORIES_VIEW_MENU, Utils.classLoader, false);
        Class<?> popupLayoutCls = ClassLoad.getClass(
                ClassNames.ACTION_BAR_POPUP_WINDOW_LAYOUT, Utils.classLoader, false);
        if (menuCls == null || popupLayoutCls == null) return false;

        String onCreateName = Obfuscate.getMethodName("PeerStoriesView$8", "onCreate");
        Method onCreateMethod = ReflectHelper.findMethodExactIfExists(menuCls, onCreateName, popupLayoutCls);
        if (onCreateMethod == null) return false;

        final String menuPsvField = Obfuscate.getFieldName("PeerStoriesView$8", "this$0");
        final String allowShareField = Obfuscate.getFieldName("PeerStoriesView", "allowShare");
        final String currentStoryField = Obfuscate.getFieldName("PeerStoriesView", "currentStory");
        final String storyItemField = Obfuscate.getFieldName("PeerStoriesView$StoryItemHolder", "storyItem");
        final String storyMediaField = Obfuscate.getFieldName("TL_stories$StoryItem", "media");

        HMethod.hookMethod(onCreateMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.thisObject == null) return;
                boolean saveEnabled = isEnabled();
                boolean localPremEnabled = TelePremium.isLocalPremiumEnabled();
                if (!saveEnabled && !localPremEnabled) return;

                if (saveEnabled) {
                    enterSaveMenuScope();
                    param.setObjectExtra(EXTRA_MENU_ENTERED, Boolean.TRUE);
                } else {
                    TelePremium.enterLocalPremiumScope();
                    param.setObjectExtra(EXTRA_LOCAL_PREM_ENTERED, Boolean.TRUE);
                    return;
                }
                try {
                    Object psv = ReflectHelper.getObjectField(param.thisObject, menuPsvField);
                    if (psv == null) return;
                    Field allowField = ReflectHelper.findFieldIfExists(psv.getClass(), allowShareField);
                    if (allowField == null) return;
                    boolean origAllowShare = allowField.getBoolean(psv);
                    if (origAllowShare) return;

                    Object holder = ReflectHelper.getObjectField(psv, currentStoryField);
                    Object storyItem = holder != null
                            ? ReflectHelper.getObjectField(holder, storyItemField)
                            : null;
                    if (!isSaveableStoryItem(storyItem, storyMediaField)) return;

                    allowField.setBoolean(psv, true);
                    param.setObjectExtra(EXTRA_TARGET_PSV, psv);
                    param.setObjectExtra(EXTRA_ORIG_ALLOW_SHARE, Boolean.FALSE);
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                try {
                    Object psv = param.getObjectExtra(EXTRA_TARGET_PSV);
                    Object orig = param.getObjectExtra(EXTRA_ORIG_ALLOW_SHARE);
                    if (psv != null && orig instanceof Boolean) {
                        Field allowField = ReflectHelper.findFieldIfExists(psv.getClass(), allowShareField);
                        if (allowField != null) {
                            allowField.setBoolean(psv, (Boolean) orig);
                        }
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                } finally {
                    if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_MENU_ENTERED))) {
                        exitSaveMenuScope();
                    }
                    if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_LOCAL_PREM_ENTERED))) {
                        TelePremium.exitLocalPremiumScope();
                    }
                }
            }
        });

        Class<?> psvCls = ClassLoad.getClass(ClassNames.PEER_STORIES_VIEW, Utils.classLoader, false);
        if (psvCls == null) return true;
        String stealthName = Obfuscate.getMethodName("PeerStoriesView", "createStealthModeItem");
        Method stealthMethod = ReflectHelper.findMethodExactIfExists(psvCls, stealthName, popupLayoutCls);
        if (stealthMethod == null) {
            stealthMethod = ReflectHelper.findMethodExactIfExists(psvCls, stealthName, psvCls, popupLayoutCls);
        }
        if (stealthMethod == null) return true;

        HMethod.hookMethod(stealthMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (isEnabled() || TelePremium.isLocalPremiumEnabled()) {
                    TelePremium.enterRealPremiumScope();
                    param.setObjectExtra(EXTRA_REAL_PREM_ENTERED, Boolean.TRUE);
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_REAL_PREM_ENTERED))) {
                    TelePremium.exitRealPremiumScope();
                }
            }
        });
        return true;
    }
}
