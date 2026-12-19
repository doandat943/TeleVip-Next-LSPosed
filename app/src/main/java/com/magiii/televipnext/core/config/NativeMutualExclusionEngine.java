package com.magiii.televipnext.core.config;

import android.content.Context;

import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.features.ui.chatlist.BottomBarTabsConfig;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * Manages binding TeleVip Next {@link ConfigItem} entries to native client equivalents and
 * enforcing 1-of-2 mutual exclusion when Experimental coexistence mode is OFF.
 */
public final class NativeMutualExclusionEngine {

    private static volatile boolean allowNativeClientFeatures = false;

    private NativeMutualExclusionEngine() {}

    static ConfigItem bindNative(ConfigItem item) {
        if (item == null || item.getKey() == null) return item;
        NativeFeatureTarget target = resolveAvailableTarget(
                NativeFeatureRegistry.resolve(ClientManager.getCurrent(), item.getKey()),
                Utils.classLoader);
        if (target != null) {
            item.setNativeTarget(target);
        }
        return item;
    }

    public static NativeFeatureTarget resolveAvailableTarget(NativeFeatureTarget target, ClassLoader loader) {
        if (target == null) return null;
        if (loader == null || target.launchMode == NativeFeatureTarget.LaunchMode.INFO_ONLY) {
            return target;
        }
        if (target.optionalInFlavor && !isOptionalBindingAvailable(target)) {
            return resolveAvailableTarget(target.fallbackTarget, loader);
        }
        if (hasTargetClass(target.targetClassName, loader)) {
            return target;
        }
        for (String fb : target.fallbackClassNames) {
            if (hasTargetClass(fb, loader)) {
                return target;
            }
        }
        if (target.fallbackTarget != null) {
            return resolveAvailableTarget(target.fallbackTarget, loader);
        }
        return null;
    }

    private static boolean isOptionalBindingAvailable(NativeFeatureTarget target) {
        if (target.nativeConfigBinding == null) return true;
        String key = target.nativeConfigBinding.cacheMappingKey;
        if (key == null || key.isEmpty() || key.contains("#")) return true;
        String mapped = Obfuscate.getClassName(key);
        return mapped != null && !mapped.equals(key);
    }

    private static boolean hasTargetClass(String className, ClassLoader loader) {
        if (className == null || className.isEmpty()) return false;
        String mapped = Obfuscate.getClassName(className);
        if (mapped != null && !mapped.equals(className)
                && ReflectHelper.findClassIfExists(mapped, loader) != null) {
            return true;
        }
        return ReflectHelper.findClassIfExists(className, loader) != null;
    }

    static void refreshAllowNativeFlagFromPrefs() {
        allowNativeClientFeatures = ConfigPreferences.isInitialized()
                && ConfigPreferences.getBoolean(Keys.AllowNativeClientFeatures);
    }

    public static boolean isAllowNativeClientFeatures() {
        return allowNativeClientFeatures;
    }

    public static void setAllowNativeClientFeatures(Context context, boolean allow) {
        allowNativeClientFeatures = allow;
        if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putBoolean(Keys.AllowNativeClientFeatures, allow);
        }
        if (!allow && context != null) {
            reconcileMutualExclusion(context);
        }
        syncExpandableParents();
        if (!ConfigManager.getItems().isEmpty()) {
            if (allow) {
                FeatureHookBootstrapper.syncToggleableFeatures();
            } else {
                FeatureHookBootstrapper.refreshNativeLiveUiFeatures();
            }
        }
    }

    public static boolean isItemActive(ConfigItem item) {
        if (item == null) return false;
        int type = item.getType();
        if (type == ConfigItem.SWITCH) {
            return item.isEnable();
        }
        if (type == ConfigItem.EXPANDABLE_SWITCH) {
            return item.getEnabledActiveSwitchChildCount() > 0;
        }
        if (type == ConfigItem.PICKER) {
            return item.getIntValue() > 0;
        }
        if (type == ConfigItem.SHEET) {
            String key = item.getKey();
            if (Keys.DeletedMessages.equals(key)) {
                return ConfigManager.isShowDeletedAnyEnabled();
            }
            if (Keys.GhostMode.equals(key)) {
                return (ConfigManager.markReadAfterSend != null && ConfigManager.markReadAfterSend.isEnable())
                        || (ConfigManager.markReadOnReaction != null && ConfigManager.markReadOnReaction.isEnable())
                        || (ConfigManager.ghostQuickToggle != null && ConfigManager.ghostQuickToggle.isEnable())
                        || (ConfigManager.ghostChatIndicator != null && ConfigManager.ghostChatIndicator.isEnable());
            }
            if (Keys.BottomBarTabs.equals(key)) {
                return BottomBarTabsConfig.isCustomized();
            }
            if (Keys.MessageFilters.equals(key)) {
                return MessageFilterConfig.isEnabled();
            }
            if (Keys.StoragePath.equals(key)) {
                return StoragePathConfig.isEnabled();
            }
            return item.isEnable();
        }
        return false;
    }

    public static boolean sameNativeTarget(NativeFeatureTarget a, NativeFeatureTarget b) {
        if (a == null || b == null) return false;
        if (a == b) return true;
        return a.hasSameDestination(b)
                && Objects.equals(a.nativeConfigBinding, b.nativeConfigBinding);
    }

    public static List<NativeFeatureTarget> collectNativeTargets(ConfigItem item) {
        List<NativeFeatureTarget> out = new ArrayList<>();
        if (item == null) return out;
        addUniqueTarget(out, item.getNativeTarget());
        List<ConfigItem> children = item.getChildren();
        if (children != null) {
            for (ConfigItem c : children) {
                if (c != null && c.getType() == ConfigItem.SWITCH) {
                    addUniqueTarget(out, c.getNativeTarget());
                }
            }
        }
        if (Keys.DeletedMessages.equals(item.getKey())) {
            if (ConfigManager.showDeletedPrivate != null && ConfigManager.showDeletedPrivate.isEnable()) {
                addUniqueTarget(out, ConfigManager.showDeletedPrivate.getNativeTarget());
            }
            if (ConfigManager.showDeletedGroups != null && ConfigManager.showDeletedGroups.isEnable()) {
                addUniqueTarget(out, ConfigManager.showDeletedGroups.getNativeTarget());
            }
            if (ConfigManager.showDeletedChannels != null && ConfigManager.showDeletedChannels.isEnable()) {
                addUniqueTarget(out, ConfigManager.showDeletedChannels.getNativeTarget());
            }
        }
        if (Keys.GhostMode.equals(item.getKey())
                && ConfigManager.markReadAfterSend != null && ConfigManager.markReadAfterSend.isEnable()) {
            addUniqueTarget(out, ConfigManager.markReadAfterSend.getNativeTarget());
        }
        return out;
    }

    private static void addUniqueTarget(List<NativeFeatureTarget> out, NativeFeatureTarget target) {
        if (target == null) return;
        for (NativeFeatureTarget existing : out) {
            if (sameNativeTarget(existing, target)) {
                return;
            }
        }
        out.add(target);
    }

    public static boolean disableTeleVipItem(ConfigItem item) {
        return disableTeleVipItem(item, true);
    }

    static boolean disableTeleVipItem(ConfigItem item, boolean runHooks) {
        if (item == null) return false;
        int type = item.getType();
        if (type == ConfigItem.SWITCH) {
            if (!item.isEnable()) return false;
            item.setEnable(false);
            if (runHooks) {
                item.run();
                FeatureHookBootstrapper.refreshLiveUiForKey(item.getKey());
            }
            syncExpandableParents();
            syncShowDeletedMaster();
            return true;
        }
        if (type == ConfigItem.EXPANDABLE_SWITCH) {
            boolean changed = false;
            List<ConfigItem> children = item.getChildren();
            if (children != null) {
                for (ConfigItem c : children) {
                    if (c != null && c.getType() == ConfigItem.SWITCH && c.isEnable()) {
                        c.setEnable(false);
                        if (runHooks) {
                            c.run();
                            FeatureHookBootstrapper.refreshLiveUiForKey(c.getKey());
                        }
                        changed = true;
                    }
                }
            }
            if (item.isEnable()) {
                item.setEnable(false);
                changed = true;
            }
            item.syncEnableFromChildren();
            return changed;
        }
        if (type == ConfigItem.PICKER) {
            if (item.getIntValue() <= 0) return false;
            item.setIntValue(0);
            if (runHooks) {
                item.run();
                FeatureHookBootstrapper.refreshLiveUiForKey(item.getKey());
            }
            return true;
        }
        if (type == ConfigItem.SHEET) {
            String key = item.getKey();
            if (Keys.DeletedMessages.equals(key)) {
                boolean changed = false;
                for (ConfigItem scope : new ConfigItem[]{
                        ConfigManager.showDeletedPrivate,
                        ConfigManager.showDeletedGroups,
                        ConfigManager.showDeletedChannels}) {
                    if (scope != null && scope.isEnable()) {
                        scope.setEnable(false);
                        changed = true;
                    }
                }
                if (item.isEnable()) {
                    item.setEnable(false);
                    changed = true;
                }
                return changed;
            }
            if (Keys.BottomBarTabs.equals(key)) {
                if (!BottomBarTabsConfig.isCustomized() && !item.isEnable()) return false;
                BottomBarTabsConfig.resetToDefaults();
                item.setEnable(false);
                if (runHooks) {
                    FeatureHookBootstrapper.refreshLiveUiForKey(key);
                }
                return true;
            }
            if (Keys.MessageFilters.equals(key)) {
                if (!MessageFilterConfig.isEnabled() && !item.isEnable()) return false;
                MessageFilterConfig.setEnabled(false);
                item.setEnable(false);
                if (runHooks) {
                    FeatureHookBootstrapper.refreshLiveUiForKey(key);
                }
                return true;
            }
            if (Keys.StoragePath.equals(key)) {
                if (!StoragePathConfig.isEnabled() && !item.isEnable()) return false;
                StoragePathConfig.State st = StoragePathConfig.load().copy();
                st.enabled = false;
                StoragePathConfig.save(st);
                item.setEnable(false);
                return true;
            }
            if (item.isEnable()) {
                item.setEnable(false);
                if (runHooks) {
                    item.run();
                    FeatureHookBootstrapper.refreshLiveUiForKey(key);
                }
                return true;
            }
        }
        return false;
    }

    /**
     * Disables all active TeleVip Next items that share the given native target and returns the
     * affected item keys for UI sync.
     */
    public static Set<String> disableTeleVipItemsForTarget(List<ConfigItem> rootItems, NativeFeatureTarget target) {
        Set<String> affectedKeys = new LinkedHashSet<>();
        if (target == null || rootItems == null) return affectedKeys;

        for (ConfigItem item : rootItems) {
            if (item == null) continue;
            if (item.getType() == ConfigItem.EXPANDABLE_SWITCH) {
                boolean childChanged = false;
                List<ConfigItem> children = item.getChildren();
                if (children != null) {
                    for (ConfigItem child : children) {
                        if (child != null && sameNativeTarget(child.getNativeTarget(), target)
                                && disableTeleVipItem(child)) {
                            if (child.getKey() != null) affectedKeys.add(child.getKey());
                            childChanged = true;
                        }
                    }
                }
                if (sameNativeTarget(item.getNativeTarget(), target) && disableTeleVipItem(item)) {
                    childChanged = true;
                    if (children != null) {
                        for (ConfigItem child : children) {
                            if (child != null && child.getKey() != null) {
                                affectedKeys.add(child.getKey());
                            }
                        }
                    }
                }
                if (childChanged) {
                    item.syncEnableFromChildren();
                    if (item.getKey() != null) affectedKeys.add(item.getKey());
                }
            } else if (sameNativeTarget(item.getNativeTarget(), target)) {
                if (disableTeleVipItem(item) && item.getKey() != null) {
                    affectedKeys.add(item.getKey());
                }
            }
        }

        boolean deletedScopeChanged = false;
        for (ConfigItem scope : new ConfigItem[]{
                ConfigManager.showDeletedPrivate,
                ConfigManager.showDeletedGroups,
                ConfigManager.showDeletedChannels}) {
            if (scope != null && sameNativeTarget(scope.getNativeTarget(), target)
                    && disableTeleVipItem(scope)) {
                deletedScopeChanged = true;
            }
        }
        if (deletedScopeChanged) {
            syncShowDeletedMaster();
            affectedKeys.add(Keys.DeletedMessages);
        }
        if (ConfigManager.markReadAfterSend != null
                && sameNativeTarget(ConfigManager.markReadAfterSend.getNativeTarget(), target)
                && disableTeleVipItem(ConfigManager.markReadAfterSend)) {
            affectedKeys.add(Keys.GhostMode);
        }
        return affectedKeys;
    }

    /**
     * Enforces 1-of-2 mutual exclusion when Experimental coexistence mode is OFF:
     * if both TeleVip Next and the client's native option are currently ON, turns OFF TeleVip's
     * duplicate and returns the affected item keys for UI sync.
     */
    public static Set<String> reconcileMutualExclusion(Context context) {
        return reconcileMutualExclusion(context, true);
    }

    static Set<String> reconcileMutualExclusion(Context context, boolean runHooks) {
        if (allowNativeClientFeatures || context == null) return new LinkedHashSet<>();
        Set<String> affectedKeys = reconcileMutualExclusion(
                ConfigManager.getItems(),
                target -> NativeConfigController.getNativeEnabled(context, target),
                runHooks);
        if (runHooks && !affectedKeys.isEmpty()) {
            for (String key : affectedKeys) {
                FeatureHookBootstrapper.refreshLiveUiForKey(key);
            }
        }
        return affectedKeys;
    }

    public static Set<String> reconcileMutualExclusion(
            List<ConfigItem> rootItems, Function<NativeFeatureTarget, Boolean> nativeReader) {
        return reconcileMutualExclusion(rootItems, nativeReader, true);
    }

    private static Set<String> reconcileMutualExclusion(
            List<ConfigItem> rootItems,
            Function<NativeFeatureTarget, Boolean> nativeReader,
            boolean runHooks) {
        Set<String> affectedKeys = new LinkedHashSet<>();
        if (allowNativeClientFeatures || rootItems == null || nativeReader == null) {
            return affectedKeys;
        }
        for (ConfigItem item : rootItems) {
            if (item == null) continue;
            if (item.getType() == ConfigItem.EXPANDABLE_SWITCH) {
                List<ConfigItem> children = item.getChildren();
                boolean childDisabled = false;
                if (children != null) {
                    for (ConfigItem child : children) {
                        if (child != null && child.hasNativeEquivalent() && isItemActive(child)
                                && Boolean.TRUE.equals(nativeReader.apply(child.getNativeTarget()))) {
                            if (disableTeleVipItem(child, runHooks)) {
                                if (child.getKey() != null) affectedKeys.add(child.getKey());
                                childDisabled = true;
                            }
                        }
                    }
                }
                if (item.hasNativeEquivalent() && isItemActive(item)
                        && Boolean.TRUE.equals(nativeReader.apply(item.getNativeTarget()))) {
                    if (disableTeleVipItem(item, runHooks)) {
                        childDisabled = true;
                        if (children != null) {
                            for (ConfigItem child : children) {
                                if (child != null && child.getKey() != null) {
                                    affectedKeys.add(child.getKey());
                                }
                            }
                        }
                    }
                }
                if (childDisabled) {
                    item.syncEnableFromChildren();
                    if (item.getKey() != null) affectedKeys.add(item.getKey());
                }
            } else if (item.hasNativeEquivalent() && isItemActive(item)
                    && Boolean.TRUE.equals(nativeReader.apply(item.getNativeTarget()))) {
                if (disableTeleVipItem(item, runHooks) && item.getKey() != null) {
                    affectedKeys.add(item.getKey());
                }
            }
        }
        boolean deletedChanged = false;
        for (ConfigItem scope : new ConfigItem[]{
                ConfigManager.showDeletedPrivate,
                ConfigManager.showDeletedGroups,
                ConfigManager.showDeletedChannels}) {
            if (scope != null && scope.hasNativeEquivalent() && isItemActive(scope)
                    && Boolean.TRUE.equals(nativeReader.apply(scope.getNativeTarget()))) {
                if (disableTeleVipItem(scope, runHooks)) {
                    deletedChanged = true;
                }
            }
        }
        if (deletedChanged) {
            syncShowDeletedMaster();
            affectedKeys.add(Keys.DeletedMessages);
        }
        if (ConfigManager.markReadAfterSend != null && ConfigManager.markReadAfterSend.hasNativeEquivalent()
                && isItemActive(ConfigManager.markReadAfterSend)
                && Boolean.TRUE.equals(nativeReader.apply(ConfigManager.markReadAfterSend.getNativeTarget()))) {
            if (disableTeleVipItem(ConfigManager.markReadAfterSend, runHooks)) {
                affectedKeys.add(Keys.GhostMode);
            }
        }
        return affectedKeys;
    }

    static void syncShowDeletedMaster() {
        if (ConfigManager.deletedMessages != null) {
            ConfigManager.deletedMessages.setEnable(ConfigManager.isShowDeletedAnyEnabled());
        }
    }

    static void syncExpandableParents() {
        for (ConfigItem item : ConfigManager.getItems()) {
            if (item != null && item.getType() == ConfigItem.EXPANDABLE_SWITCH) {
                item.syncEnableFromChildren();
            }
        }
    }
}
