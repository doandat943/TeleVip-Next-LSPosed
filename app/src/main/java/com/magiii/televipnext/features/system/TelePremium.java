package com.magiii.televipnext.features.system;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.chats.LocalFolderOrder;
import com.magiii.televipnext.features.stories.EnableSavingStories;
import com.magiii.televipnext.features.stories.StoryPostingPremiumGuard;
import com.magiii.televipnext.features.ui.chatlist.EnableNewsFeed;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

public class TelePremium {

    public static final int MODE_OFF = 0;
    public static final int MODE_SAFE = 1;
    public static final int MODE_FULL = 2;

    private static final String EXTRA_FILE_TRANSFER_REAL_PREMIUM = "televip.fileTransfer.realPremiumEntered";

    private static final ThreadLocal<int[]> REAL_PREMIUM_SCOPE_DEPTH =
            ThreadLocal.withInitial(() -> new int[1]);
    private static final ThreadLocal<int[]> LOCAL_PREMIUM_SCOPE_DEPTH =
            ThreadLocal.withInitial(() -> new int[1]);
    private static final ThreadLocal<ScopeBitStack> LOCAL_PREMIUM_SCOPE_STACK =
            ThreadLocal.withInitial(ScopeBitStack::new);

    static final class ScopeBitStack {
        private long bits0;
        private long bits1;
        int sp;

        boolean push(boolean active) {
            int idx = sp;
            boolean recorded = false;
            if (idx < 64) {
                long mask = 1L << idx;
                bits0 = active ? (bits0 | mask) : (bits0 & ~mask);
                recorded = active;
            } else if (idx < 128) {
                long mask = 1L << (idx - 64);
                bits1 = active ? (bits1 | mask) : (bits1 & ~mask);
                recorded = active;
            }
            sp = idx + 1;
            return recorded;
        }

        boolean pop() {
            if (sp <= 0) return false;
            int idx = --sp;
            if (idx < 64) {
                long mask = 1L << idx;
                boolean active = (bits0 & mask) != 0L;
                bits0 &= ~mask;
                return active;
            }
            if (idx < 128) {
                long mask = 1L << (idx - 64);
                boolean active = (bits1 & mask) != 0L;
                bits1 &= ~mask;
                return active;
            }
            return false;
        }
    }

    private static final Set<Method> HOOKED_METHODS = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final Set<Constructor<?>> HOOKED_CONSTRUCTORS = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final Map<Method, CopyOnWriteArraySet<OwnerGuard>> GUARDED_SCOPE_METHODS =
            new ConcurrentHashMap<>();
    private static final Field[] NO_REF_FIELDS = new Field[0];
    private static final ConcurrentHashMap<Class<?>, Field[]> INSTANCE_REF_FIELDS =
            new ConcurrentHashMap<>();
    private static volatile boolean userConfigHookInstalled = false;
    private static volatile boolean fullModeHooksInstalled = false;
    private static volatile boolean fileTransferScopeHooksInstalled = false;
    private static volatile Method cachedUcGetInstance;
    private static volatile Method cachedUcIsPremium;
    private static volatile boolean ucPremiumMethodsResolved = false;

    static final class OwnerGuard {
        final Class<?> requiredOwnerType;
        final int maxDepth;

        OwnerGuard(Class<?> requiredOwnerType, int maxDepth) {
            this.requiredOwnerType = requiredOwnerType;
            this.maxDepth = maxDepth;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof OwnerGuard)) return false;
            OwnerGuard that = (OwnerGuard) o;
            return maxDepth == that.maxDepth && Objects.equals(requiredOwnerType, that.requiredOwnerType);
        }

        @Override
        public int hashCode() {
            return Objects.hash(requiredOwnerType, maxDepth);
        }
    }

    public static void enterRealPremiumScope() {
        int[] depth = REAL_PREMIUM_SCOPE_DEPTH.get();
        if (depth != null) {
            depth[0]++;
        }
    }

    public static void exitRealPremiumScope() {
        int[] depth = REAL_PREMIUM_SCOPE_DEPTH.get();
        if (depth != null && depth[0] > 0) {
            depth[0]--;
        }
    }

    public static boolean isInRealPremiumScope() {
        int[] depth = REAL_PREMIUM_SCOPE_DEPTH.get();
        return depth != null && depth[0] > 0;
    }

    public static void enterLocalPremiumScope() {
        int[] depth = LOCAL_PREMIUM_SCOPE_DEPTH.get();
        if (depth != null) {
            depth[0]++;
        }
    }

    public static void exitLocalPremiumScope() {
        int[] depth = LOCAL_PREMIUM_SCOPE_DEPTH.get();
        if (depth != null && depth[0] > 0) {
            depth[0]--;
        }
    }

    public static boolean isLocalPremiumScopeActive() {
        int[] depth = LOCAL_PREMIUM_SCOPE_DEPTH.get();
        return depth != null && depth[0] > 0;
    }

    public static int sanitizeMode(int mode) {
        if (mode == MODE_SAFE || mode == MODE_FULL) {
            return mode;
        }
        return MODE_OFF;
    }

    public static int getMode() {
        if (ConfigManager.localPremium == null) {
            return MODE_OFF;
        }
        if (ConfigManager.localPremium.getType() == ConfigItem.PICKER) {
            return sanitizeMode(ConfigManager.localPremium.getIntValue());
        }
        return ConfigManager.localPremium.isEnable() ? MODE_SAFE : MODE_OFF;
    }

    static boolean shouldSpoofUserConfigIsPremium(
            boolean inRealPremiumScope,
            boolean localPremiumEnabled,
            boolean inLocalPremiumScope,
            boolean folderReorderActive,
            boolean storySaveMenuActive) {
        return shouldSpoofUserConfigIsPremium(
                inRealPremiumScope,
                localPremiumEnabled ? MODE_SAFE : MODE_OFF,
                inLocalPremiumScope,
                folderReorderActive,
                storySaveMenuActive,
                false);
    }

    static boolean shouldSpoofUserConfigIsPremium(
            boolean inRealPremiumScope,
            boolean localPremiumEnabled,
            boolean inLocalPremiumScope,
            boolean folderReorderActive,
            boolean storySaveMenuActive,
            boolean translateWholeChatScopeActive) {
        return shouldSpoofUserConfigIsPremium(
                inRealPremiumScope,
                localPremiumEnabled ? MODE_SAFE : MODE_OFF,
                inLocalPremiumScope,
                folderReorderActive,
                storySaveMenuActive,
                translateWholeChatScopeActive);
    }

    static boolean shouldSpoofUserConfigIsPremium(
            boolean inRealPremiumScope,
            int localPremiumMode,
            boolean inLocalPremiumScope,
            boolean folderReorderActive,
            boolean storySaveMenuActive,
            boolean translateWholeChatScopeActive) {
        if (inRealPremiumScope) {
            return false;
        }
        int mode = sanitizeMode(localPremiumMode);
        if (mode == MODE_FULL) {
            return true;
        }
        return (mode == MODE_SAFE && inLocalPremiumScope)
                || folderReorderActive
                || storySaveMenuActive
                || translateWholeChatScopeActive;
    }

    public static boolean isRealServerPremium(int account) {
        enterRealPremiumScope();
        try {
            if (!ucPremiumMethodsResolved) {
                Class<?> ucCls = ClassLoad.getClass(ClassNames.USER_CONFIG, Utils.classLoader, false);
                if (ucCls != null) {
                    String getInstName = Obfuscate.getMethodName("UserConfig", "getInstance");
                    Method gi = ReflectHelper.findMethodExactIfExists(ucCls, getInstName, int.class);
                    if (gi == null && !"getInstance".equals(getInstName)) {
                        gi = ReflectHelper.findMethodExactIfExists(ucCls, "getInstance", int.class);
                    }
                    String isPremName = Obfuscate.getMethodName("UserConfig", "isPremium");
                    Method ip = ReflectHelper.findMethodExactIfExists(ucCls, isPremName);
                    if (ip == null && !"isPremium".equals(isPremName)) {
                        ip = ReflectHelper.findMethodExactIfExists(ucCls, "isPremium");
                    }
                    cachedUcGetInstance = gi;
                    cachedUcIsPremium = ip;
                    ucPremiumMethodsResolved = true;
                }
            }
            Method gi = cachedUcGetInstance;
            Method ip = cachedUcIsPremium;
            if (gi == null || ip == null) return false;
            Object uc = gi.invoke(null, account);
            if (uc == null) return false;
            Object res = ip.invoke(uc);
            return Boolean.TRUE.equals(res);
        } catch (Throwable ignored) {
            return false;
        } finally {
            exitRealPremiumScope();
        }
    }

    public static void ensureUserConfigHookInstalled() {
        if (userConfigHookInstalled) return;
        try {
            Class<?> userConfigCls = ClassLoad.getClass(ClassNames.USER_CONFIG);
            if (userConfigCls == null) return;

            String isPremMethod = Obfuscate.getMethodName("UserConfig", "isPremium");
            Method isPremM = ReflectHelper.findMethodExactIfExists(userConfigCls, isPremMethod);
            if (isPremM == null && !"isPremium".equals(isPremMethod)) {
                isPremM = ReflectHelper.findMethodExactIfExists(userConfigCls, "isPremium");
            }
            if (isPremM == null) return;

            userConfigHookInstalled = true;
            BaseMethodHook spoofHook = new BaseMethodHook() {
                @Override
                public void beforeMethod(MethodHookParam param) {
                    if (shouldSpoofUserConfigIsPremium(
                            isInRealPremiumScope(),
                            getMode(),
                            isLocalPremiumScopeActive(),
                            LocalFolderOrder.isEnabled() && LocalFolderOrder.isFolderReorderContextActive(),
                            EnableSavingStories.isStorySaveMenuContextActive(),
                            com.magiii.televipnext.features.translator.TranslatorHooks.isWholeChatPremiumScopeActive())) {
                        param.setResult(true);
                    }
                }
            };
            if (HOOKED_METHODS.add(isPremM)) {
                HMethod.hookMethod(isPremM, spoofHook);
            }
            Method isPremOrLocalM = resolveScopedMethod(
                    userConfigCls, "UserConfig", "isPremiumOrLocal",
                    Boolean.FALSE, boolean.class);
            if (isPremOrLocalM != null && !isPremOrLocalM.equals(isPremM)
                    && HOOKED_METHODS.add(isPremOrLocalM)) {
                HMethod.hookMethod(isPremOrLocalM, spoofHook);
            }
        } catch (Throwable t) {
            userConfigHookInstalled = false;
            Logger.e(t);
        }
    }

    public static boolean isLocalPremiumEnabled() {
        return getMode() > MODE_OFF;
    }

    public static boolean isSafeMode() {
        return getMode() == MODE_SAFE;
    }

    public static boolean isFullMode() {
        return getMode() == MODE_FULL;
    }

    public static boolean shouldUnlockForkAccountGate(
            boolean localPremiumEnabled,
            boolean inRealPremiumScope) {
        return localPremiumEnabled && !inRealPremiumScope;
    }

    public static void init() {
        ensureUserConfigHookInstalled();
        hookDirectClientPremiumGates();
        hookLocalPremiumAllowlistScopes();
        LocalFolderTags.init();
        LocalFolderTags.onLocalPremiumEnabled();
        LocalPremiumClientRpc.init();
        EnableSavingStories.ensureStoryMenuScopeHookInstalled();
        if (isFullMode()) {
            ensureFullModeHooksInstalled();
        }
    }

    public static synchronized void ensureFullModeHooksInstalled() {
        if (fullModeHooksInstalled) return;
        ensureUserConfigHookInstalled();
        hookFileTransferRealPremiumScopes();
        StoryPostingPremiumGuard.init();
        LocalPremiumServerGuard.init();
        VoiceTranscribePremiumGuard.init();
        EnableNewsFeed.init();
        fullModeHooksInstalled = true;
    }

    private static void hookDirectClientPremiumGates() {
        try {
            Class<?> ucCls = ClassLoad.getClass(ClassNames.USER_CONFIG, Utils.classLoader, false);
            hookDirectTrueGate(resolveBooleanMethod(
                    ucCls, "UserConfig", "hasPremiumOnAccounts", Boolean.TRUE));

            Class<?> forkPrefCls = ClassLoad.getMappedClass(MappingKeys.OWNER_IME_FORK_PREMIUM_PREFERENCE, null);
            hookDirectTrueGate(resolveBooleanMethod(
                    forkPrefCls, MappingKeys.OWNER_IME_FORK_PREMIUM_PREFERENCE,
                    MappingKeys.METHOD_IS_PREMIUM, Boolean.FALSE));

            Class<?> forkHelperCls = ClassLoad.getMappedClass(MappingKeys.OWNER_IME_FORK_PREMIUM_HELPER, null);
            hookDirectTrueGate(resolveBooleanMethod(
                    forkHelperCls, MappingKeys.OWNER_IME_FORK_PREMIUM_HELPER,
                    MappingKeys.METHOD_IME_ANY_ACCOUNT_HAS_PREMIUM, null));

            Class<?> nagramExtCls = ClassLoad.getMappedClass(MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS, null);
            hookDirectTrueGate(resolveBooleanMethod(
                    nagramExtCls, MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS,
                    MappingKeys.METHOD_CHECK, null, boolean.class));
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookLocalPremiumAllowlistScopes() {
        try {
            Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
            hookLocalPremiumScopeMethod(resolveScopedMethod(
                    mcCls, "MessagesController", "lockFiltersInternal",
                    Boolean.FALSE, void.class));

            Class<?> mediaCls = ClassLoad.getClass(ClassNames.TLRPC_MESSAGE_MEDIA, Utils.classLoader, false);
            Class<?> docCls = ClassLoad.getClass(ClassNames.TLRPC_DOCUMENT, Utils.classLoader, false);
            if (mediaCls != null && docCls != null) {
                hookLocalPremiumScopeMethod(resolveScopedMethod(
                        mediaCls, "TLRPC$MessageMedia", "getDocument",
                        Boolean.FALSE, docCls));
            }

            Class<?> liteSwitchCls = ClassLoad.getClass(ClassNames.LITE_MODE_SWITCH_CELL, Utils.classLoader, false);
            hookLocalPremiumScopeMethod(resolveScopedMethod(
                    liteSwitchCls, "LiteModeSettingsActivity$SwitchCell", "preprocessFlagsCount",
                    Boolean.FALSE, int.class, int.class));

            Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            Method caFloodM = resolveScopedMethod(
                    chatCls, "ChatActivity", "showPremiumFloodWaitBulletin",
                    Boolean.FALSE, void.class, boolean.class);
            if (caFloodM == null) {
                caFloodM = resolveScopedMethod(
                        chatCls, "ChatActivity", "showPremiumFloodWaitBulletin",
                        Boolean.FALSE, void.class, boolean.class, boolean.class);
            }
            hookLocalPremiumScopeMethod(caFloodM);

            Class<?> sdcCls = ClassLoad.getClass(ClassNames.SEARCH_DOWNLOADS_CONTAINER, Utils.classLoader, false);
            Method sdcFloodM = resolveScopedMethod(
                    sdcCls, "SearchDownloadsContainer", "showPremiumFloodWaitBulletin",
                    Boolean.FALSE, void.class, boolean.class);
            if (sdcFloodM == null) {
                sdcFloodM = resolveScopedMethod(
                        sdcCls, "SearchDownloadsContainer", "showPremiumFloodWaitBulletin",
                        Boolean.FALSE, void.class, boolean.class, boolean.class);
            }
            hookLocalPremiumScopeMethod(sdcFloodM);
            hookLocalPremiumScopeMethod(resolveScopedMethod(
                    sdcCls, "SearchDownloadsContainer", "checkItemsFloodWait",
                    Boolean.FALSE, void.class));

            Class<?> svpCls = ClassLoad.getClass(ClassNames.SEARCH_VIEW_PAGER, Utils.classLoader, false);
            hookLocalPremiumScopeMethod(resolveScopedMethod(
                    svpCls, "SearchViewPager", "isSpeedItemVisible",
                    Boolean.FALSE, boolean.class));

            hookAvatarConstructorScopes();
            hookFolderTagsScopes();
            hookQrShareScopes();
            hookChatPromoScopes(chatCls);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookAvatarConstructorScopes() {
        Class<?> avatarFragCls = ClassLoad.getClass(
                ClassNames.AVATAR_CONSTRUCTOR_FRAGMENT, Utils.classLoader, false);
        hookLocalPremiumScopeMethod(resolveScopedMethod(
                avatarFragCls, "AvatarConstructorFragment", "isLocked",
                Boolean.FALSE, boolean.class));

        Class<?> bgViewCls = ClassLoad.getClass(
                ClassNames.AVATAR_BG_SELECT_VIEW, Utils.classLoader, false);
        Class<?> bgAdapterCls = ClassLoad.getClass(
                ClassNames.AVATAR_BG_SELECT_ADAPTER, Utils.classLoader, false);
        if (bgViewCls != null && bgAdapterCls != null) {
            for (Method m : resolveAdapterOnBindMethods(
                    bgAdapterCls, "AvatarConstructorFragment$BackgroundSelectView$1")) {
                hookLocalPremiumScopeMethodWithOwnerGuard(m, bgViewCls, 1);
            }
        }
    }

    private static void hookFolderTagsScopes() {
        Class<?> tagsCls = ClassLoad.getClass(ClassNames.DIALOG_CELL_TAGS, Utils.classLoader, false);
        if (tagsCls != null) {
            Method sepUpdate = resolveScopedMethod(
                    tagsCls, "DialogCellTags", "update",
                    Boolean.FALSE, boolean.class, int.class, int.class, long.class);
            if (sepUpdate != null) {
                hookLocalPremiumScopeMethod(sepUpdate, true);
            } else {
                hookLocalPremiumScopeMethod(resolveScopedMethod(
                        tagsCls, "DialogCellTags", "update",
                        Boolean.FALSE, boolean.class, int.class, boolean.class), true);
            }
        }

        Class<?> fsaCls = ClassLoad.getClass(ClassNames.FILTERS_SETUP_ACTIVITY, Utils.classLoader, false);
        hookLocalPremiumScopeMethod(resolveScopedMethod(
                fsaCls, "FiltersSetupActivity", "updateRows",
                Boolean.FALSE, void.class, boolean.class), true);

        Class<?> fsaClickCls = ClassLoad.getClass(
                ClassNames.FILTERS_SETUP_CLICK_OWNER, Utils.classLoader, false);
        if (fsaCls != null && fsaClickCls != null) {
            for (Method m : resolveMethodsByName(
                    fsaClickCls, "FiltersSetupActivity$FolderTagsClickCallback", "onFolderTagsItemClick",
                    null, void.class, 2, 6)) {
                hookLocalPremiumScopeMethodWithOwnerGuard(m, fsaCls, 1);
            }
        }

        Class<?> fsaAdapterCls = ClassLoad.getClass(
                ClassNames.FILTERS_SETUP_LIST_ADAPTER, Utils.classLoader, false);
        if (fsaCls != null && fsaAdapterCls != null) {
            for (Method m : resolveAdapterOnBindMethods(fsaAdapterCls, "FiltersSetupActivity$ListAdapter")) {
                hookLocalPremiumScopeMethodWithOwnerGuard(m, fsaCls, 1);
            }
        }

        Class<?> fcaCls = ClassLoad.getClass(ClassNames.FILTER_CREATE_ACTIVITY, Utils.classLoader, false);
        hookLocalPremiumScopeMethod(resolveScopedMethod(
                fcaCls, "FilterCreateActivity", "updateRows",
                Boolean.FALSE, void.class));
        Method fcaUpdateRowsBool = resolveScopedMethod(
                fcaCls, "FilterCreateActivity", "updateRowsBool",
                Boolean.FALSE, void.class, boolean.class);
        if (fcaUpdateRowsBool == null) {
            fcaUpdateRowsBool = resolveScopedMethod(
                    fcaCls, "FilterCreateActivity", "updateRows",
                    Boolean.FALSE, void.class, boolean.class);
        }
        hookLocalPremiumScopeMethod(fcaUpdateRowsBool);

        Class<?> previewCls = ClassLoad.getClass(
                ClassNames.FILTER_CREATE_HEADER_COLOR_PREVIEW, Utils.classLoader, false);
        if (previewCls != null) {
            hookLocalPremiumScopeConstructors(previewCls);
            hookLocalPremiumScopeMethod(resolveScopedMethod(
                    previewCls, "FilterCreateActivity$HeaderCellColorPreview", "setPreviewColor",
                    Boolean.FALSE, void.class, int.class, boolean.class));
        }

        Class<?> fcaAdapterCls = ClassLoad.getClass(
                ClassNames.FILTER_CREATE_LIST_ADAPTER, Utils.classLoader, false);
        if (fcaCls != null && fcaAdapterCls != null) {
            for (Method m : resolveAdapterOnBindMethods(fcaAdapterCls, "FilterCreateActivity$ListAdapter")) {
                hookLocalPremiumScopeMethodWithOwnerGuard(m, fcaCls, 1);
            }
        }

        Class<?> colorClickCls = ClassLoad.getClass(
                ClassNames.FILTER_CREATE_COLOR_CLICK_OWNER, Utils.classLoader, false);
        if (fcaCls != null && colorClickCls != null) {
            for (Method m : resolveMethodsByName(
                    colorClickCls, "FilterCreateActivity$ColorClickCallback", "onColorSelected",
                    null, void.class, 1, 3)) {
                hookLocalPremiumScopeMethodWithOwnerGuard(m, fcaCls, 2);
            }
        }
    }

    private static void hookQrShareScopes() {
        Class<?> qrViewCls = ClassLoad.getClass(ClassNames.QR_SHARE_VIEW, Utils.classLoader, false);
        hookLocalPremiumScopeMethod(resolveScopedMethod(
                qrViewCls, "QrShareView", "openLayer",
                Boolean.FALSE, void.class, int.class));

        Class<?> qrPanelCls = ClassLoad.getClass(ClassNames.QR_EMOJI_PANEL, Utils.classLoader, false);
        if (qrPanelCls != null) {
            hookLocalPremiumScopeConstructors(qrPanelCls);
        }

        Class<?> qrDelegateCls = ClassLoad.getClass(ClassNames.QR_EMOJI_DELEGATE, Utils.classLoader, false);
        Class<?> qrPickOwnerCls = ClassLoad.getClass(ClassNames.QR_EMOJI_PICK_OWNER, Utils.classLoader, false);
        if (qrDelegateCls != null && qrPickOwnerCls != null) {
            for (Method m : resolveMethodsByName(
                    qrPickOwnerCls, "QrEmojiPickCallback", "onEmojiPicked",
                    Boolean.FALSE, void.class, 2, 2)) {
                hookLocalPremiumScopeMethodWithOwnerGuard(m, qrDelegateCls, 1);
            }
        }
    }

    private static void hookChatPromoScopes(Class<?> chatCls) {
        hookLocalPremiumScopeMethod(resolveScopedMethod(
                chatCls, "ChatActivity", "onBecomeFullyHidden",
                Boolean.FALSE, void.class));

        Class<?> enterDelCls = ClassLoad.getClass(
                ClassNames.CHAT_ACTIVITY_ENTER_VIEW_DELEGATE, Utils.classLoader, false);
        hookLocalPremiumScopeMethod(resolveScopedMethod(
                enterDelCls, "ChatActivity$ChatActivityEnterViewDelegate", "onMessageSend",
                Boolean.FALSE, void.class,
                CharSequence.class, boolean.class, int.class, int.class, long.class));
    }

    static Method resolveBooleanMethod(
            Class<?> cls,
            String ownerKey,
            String rawMethodName,
            Boolean requireStatic,
            Class<?>... paramTypes) {
        return resolveScopedMethod(cls, ownerKey, rawMethodName, requireStatic, boolean.class, paramTypes);
    }

    static Method resolveScopedMethod(
            Class<?> cls,
            String ownerKey,
            String rawMethodName,
            Boolean requireStatic,
            Class<?> returnType,
            Class<?>... paramTypes) {
        if (cls == null || rawMethodName == null || rawMethodName.isEmpty()) return null;
        String mapped = Obfuscate.getMethodName(ownerKey, rawMethodName);
        Method target = findExactMethod(cls, mapped, requireStatic, returnType, paramTypes);
        if (target == null && !rawMethodName.equals(mapped)) {
            target = findExactMethod(cls, rawMethodName, requireStatic, returnType, paramTypes);
        }
        return target;
    }

    static List<Method> resolveAdapterOnBindMethods(Class<?> cls, String ownerKey) {
        List<Method> candidates = resolveMethodsByName(
                cls, ownerKey, "onBindViewHolder", Boolean.FALSE, void.class, 2, 2);
        if (candidates.isEmpty()) return candidates;
        List<Method> filtered = new ArrayList<>(candidates.size());
        for (Method m : candidates) {
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 2 && !pt[0].isPrimitive() && pt[1] == int.class) {
                filtered.add(m);
            }
        }
        return filtered;
    }

    static List<Method> resolveMethodsByName(
            Class<?> cls,
            String ownerKey,
            String rawMethodName,
            Boolean requireStatic,
            Class<?> returnType,
            int minParams,
            int maxParams) {
        if (cls == null || rawMethodName == null || rawMethodName.isEmpty()) {
            return Collections.emptyList();
        }
        String mapped = Obfuscate.getMethodName(ownerKey, rawMethodName);
        List<Method> matches = findDeclaredMethodsMatching(
                cls, mapped, requireStatic, returnType, minParams, maxParams);
        if (matches.isEmpty() && !rawMethodName.equals(mapped)) {
            matches = findDeclaredMethodsMatching(
                    cls, rawMethodName, requireStatic, returnType, minParams, maxParams);
        }
        return matches;
    }

    private static List<Method> findDeclaredMethodsMatching(
            Class<?> cls,
            String methodName,
            Boolean requireStatic,
            Class<?> returnType,
            int minParams,
            int maxParams) {
        if (methodName == null || methodName.isEmpty()) return Collections.emptyList();
        List<Method> out = null;
        for (Method m : cls.getDeclaredMethods()) {
            if (!methodName.equals(m.getName())) continue;
            if (requireStatic != null && Modifier.isStatic(m.getModifiers()) != requireStatic) continue;
            if (returnType != null && m.getReturnType() != returnType) continue;
            int pc = m.getParameterTypes().length;
            if (pc < minParams || pc > maxParams) continue;
            if (out == null) out = new ArrayList<>(2);
            out.add(m);
        }
        return out == null ? Collections.emptyList() : out;
    }

    private static Method findExactMethod(
            Class<?> cls,
            String methodName,
            Boolean requireStatic,
            Class<?> returnType,
            Class<?>... paramTypes) {
        if (methodName == null || methodName.isEmpty()) return null;
        Object[] sig = paramTypes != null ? paramTypes : new Object[0];
        Method m = ReflectHelper.findMethodExactIfExists(cls, methodName, sig);
        if (m == null) return null;
        if (requireStatic != null && Modifier.isStatic(m.getModifiers()) != requireStatic) return null;
        if (returnType != null && m.getReturnType() != returnType) return null;
        return m;
    }

    static boolean matchesOwnerOrField(
            Object self,
            Object[] args,
            Class<?> requiredOwnerType,
            int maxDepth) {
        if (requiredOwnerType == null) return true;
        if (self != null) {
            return holdsOwnerWithinDepth(self, requiredOwnerType, maxDepth);
        }
        if (args != null && args.length > 0 && args[0] != null) {
            return holdsOwnerWithinDepth(args[0], requiredOwnerType, maxDepth);
        }
        return false;
    }

    static boolean matchesAnyOwnerGuard(Object self, Object[] args, Iterable<OwnerGuard> guards) {
        if (guards == null) return false;
        for (OwnerGuard guard : guards) {
            if (guard != null && matchesOwnerOrField(self, args, guard.requiredOwnerType, guard.maxDepth)) {
                return true;
            }
        }
        return false;
    }

    private static boolean holdsOwnerWithinDepth(Object obj, Class<?> requiredOwnerType, int maxDepth) {
        if (obj == null || requiredOwnerType == null) return false;
        if (requiredOwnerType.isInstance(obj)) return true;
        if (maxDepth <= 0) return false;
        for (Field f : getInstanceRefFields(obj.getClass())) {
            try {
                Object val = f.get(obj);
                if (val == null || val == obj) continue;
                if (requiredOwnerType.isInstance(val)) return true;
                if (maxDepth > 1 && !isFrameworkClass(val.getClass())
                        && holdsOwnerWithinDepth(val, requiredOwnerType, maxDepth - 1)) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static Field[] getInstanceRefFields(Class<?> cls) {
        Field[] cached = INSTANCE_REF_FIELDS.get(cls);
        if (cached != null) return cached;
        List<Field> fields = null;
        for (Class<?> c = cls; c != null && c != Object.class && !isFrameworkClass(c); c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                Class<?> ft = f.getType();
                if (ft.isPrimitive() || ft.isArray()
                        || ft == String.class || ft == Class.class
                        || Number.class.isAssignableFrom(ft) || ft == Boolean.class) {
                    continue;
                }
                f.setAccessible(true);
                if (fields == null) fields = new ArrayList<>(4);
                fields.add(f);
            }
        }
        Field[] result = fields == null ? NO_REF_FIELDS : fields.toArray(new Field[0]);
        Field[] existing = INSTANCE_REF_FIELDS.putIfAbsent(cls, result);
        return existing != null ? existing : result;
    }

    private static boolean isFrameworkClass(Class<?> cls) {
        String name = cls.getName();
        return name.startsWith("java.")
                || name.startsWith("javax.")
                || name.startsWith("android.")
                || name.startsWith("androidx.");
    }

    private static void hookDirectTrueGate(Method target) {
        if (target == null || !HOOKED_METHODS.add(target)) return;
        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (shouldUnlockForkAccountGate(isLocalPremiumEnabled(), isInRealPremiumScope())) {
                    param.setResult(true);
                }
            }
        });
    }

    private static void hookLocalPremiumScopeMethod(Method target) {
        hookLocalPremiumScopeMethod(target, false);
    }

    private static void hookLocalPremiumScopeMethod(Method target, boolean hydrateFolderTags) {
        if (target == null || !HOOKED_METHODS.add(target)) return;
        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (hydrateFolderTags) {
                    LocalFolderTags.ensureAccountHydratedFast();
                }
                if (LOCAL_PREMIUM_SCOPE_STACK.get().push(isSafeMode())) {
                    enterLocalPremiumScope();
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                if (LOCAL_PREMIUM_SCOPE_STACK.get().pop()) {
                    exitLocalPremiumScope();
                }
            }
        });
    }

    private static void hookLocalPremiumScopeMethodWithOwnerGuard(
            Method target, Class<?> requiredOwnerType, int maxDepth) {
        if (target == null) return;
        if (requiredOwnerType == null) {
            hookLocalPremiumScopeMethod(target);
            return;
        }
        CopyOnWriteArraySet<OwnerGuard> guards = GUARDED_SCOPE_METHODS.computeIfAbsent(
                target, k -> new CopyOnWriteArraySet<>());
        guards.add(new OwnerGuard(requiredOwnerType, maxDepth));
        if (!HOOKED_METHODS.add(target)) return;
        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                boolean entered = isSafeMode()
                        && matchesAnyOwnerGuard(param.thisObject, param.args, guards);
                if (LOCAL_PREMIUM_SCOPE_STACK.get().push(entered)) {
                    enterLocalPremiumScope();
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                if (LOCAL_PREMIUM_SCOPE_STACK.get().pop()) {
                    exitLocalPremiumScope();
                }
            }
        });
    }

    private static void hookLocalPremiumScopeConstructors(Class<?> cls) {
        if (cls == null) return;
        for (Constructor<?> ctor : cls.getDeclaredConstructors()) {
            if (!HOOKED_CONSTRUCTORS.add(ctor)) continue;
            HMethod.hookConstructor(ctor, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (LOCAL_PREMIUM_SCOPE_STACK.get().push(isSafeMode())) {
                        enterLocalPremiumScope();
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (LOCAL_PREMIUM_SCOPE_STACK.get().pop()) {
                        exitLocalPremiumScope();
                    }
                }
            });
        }
    }

    private static void hookFileTransferRealPremiumScopes() {
        if (fileTransferScopeHooksInstalled) return;
        fileTransferScopeHooksInstalled = true;
        try {
            Class<?> fileLoaderCls = ClassLoad.getClass(ClassNames.FILE_LOADER, Utils.classLoader, false);
            hookRealPremiumScopeMethod(resolveFileTransferMethod(
                    fileLoaderCls, "FileLoader", "checkUploadFileSize", "checkUploadFileSize",
                    true, boolean.class, int.class, long.class));

            Class<?> uploadOpCls = ClassLoad.getClass(ClassNames.FILE_UPLOAD_OPERATION, Utils.classLoader, false);
            hookRealPremiumScopeMethod(resolveFileTransferMethod(
                    uploadOpCls, "FileUploadOperation", "startUploadRequest", "startUploadRequest",
                    false, void.class));

            Class<?> loadOpCls = ClassLoad.getClass(ClassNames.FILE_LOAD_OPERATION, Utils.classLoader, false);
            hookRealPremiumScopeMethod(resolveFileTransferMethod(
                    loadOpCls, "FileLoadOperation", "updateDownloadByteBudget", "updateDownloadByteBudget",
                    false, void.class));
        } catch (Throwable t) {
            fileTransferScopeHooksInstalled = false;
            Logger.e(t);
        }
    }

    static Method resolveFileTransferMethod(
            Class<?> cls,
            String owner,
            String mappedKey,
            String fallbackName,
            boolean expectStatic,
            Class<?> returnType,
            Class<?>... paramTypes) {
        if (cls == null) return null;
        String mapped = Obfuscate.getMethodName(owner, mappedKey);
        Method target = (mapped != null && !mapped.isEmpty())
                ? ReflectHelper.findMethodExactIfExists(cls, mapped, (Object[]) paramTypes)
                : null;
        if (target == null && fallbackName != null && !fallbackName.equals(mapped)) {
            target = ReflectHelper.findMethodExactIfExists(cls, fallbackName, (Object[]) paramTypes);
        }
        if (target == null) return null;
        if (Modifier.isStatic(target.getModifiers()) != expectStatic) return null;
        if (returnType != null && target.getReturnType() != returnType) return null;
        return target;
    }

    private static void hookRealPremiumScopeMethod(Method target) {
        if (target == null || !HOOKED_METHODS.add(target)) return;
        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!isFullMode()) return;
                enterRealPremiumScope();
                param.setObjectExtra(EXTRA_FILE_TRANSFER_REAL_PREMIUM, Boolean.TRUE);
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_FILE_TRANSFER_REAL_PREMIUM))) {
                    exitRealPremiumScope();
                }
            }
        });
    }
}
