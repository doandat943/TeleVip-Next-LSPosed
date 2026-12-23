package com.magiii.televipnext.core.config;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Pure core preference/hook descriptor backing a TeleVip Next feature toggle, choice picker,
 * custom-store feature module, or expandable switch group.
 *
 * <p>Contains zero UI layout markers (section headers, dividers, and footnotes live exclusively in
 * {@code SettingsScreenSchema}).
 */
public class ConfigItem {

    public static final int SWITCH = 1,
            PICKER = 2,
            MODULE = 3,
            EXPANDABLE_SWITCH = 4;

    private final int type;
    private final String key;
    private final String intKey;
    private final BooleanSupplier activeSupplier;
    private String value;
    private boolean restartRequired;
    private volatile boolean enable;
    private Runnable runnable;
    private Runnable disableAction;
    private Supplier<Object> restartSnapshotSupplier;
    private List<ConfigItem> children;
    private NativeFeatureTarget nativeTarget;
    private BooleanSupplier supportedSupplier;
    private String unsupportedReasonKey;
    private BooleanSupplier lockedEnabledSupplier;
    private String lockedEnabledReasonKey;

    public ConfigItem(int type, String key, String value, boolean enable, Runnable runnable) {
        this.type = type;
        this.key = key;
        this.intKey = key != null ? (key + "Int") : "nullInt";
        this.activeSupplier = null;
        this.value = value;
        this.enable = enable;
        this.runnable = runnable;
    }

    public ConfigItem(int type, String key, boolean restartRequired, boolean enable, Runnable runnable) {
        this.type = type;
        this.key = key;
        this.intKey = key != null ? (key + "Int") : "nullInt";
        this.activeSupplier = null;
        this.restartRequired = restartRequired;
        this.enable = enable;
        this.runnable = runnable;
    }

    public ConfigItem(int type, String key, boolean enable, Runnable runnable) {
        this.type = type;
        this.key = key;
        this.intKey = key != null ? (key + "Int") : "nullInt";
        this.activeSupplier = null;
        this.enable = enable;
        this.runnable = runnable;
    }

    public ConfigItem(int type, String key, List<ConfigItem> children) {
        this.type = type;
        this.key = key;
        this.intKey = key != null ? (key + "Int") : "nullInt";
        this.activeSupplier = null;
        this.children = children;
        syncEnableFromChildren();
    }

    public ConfigItem(int type, String key) {
        this.type = type;
        this.key = key;
        this.intKey = key != null ? (key + "Int") : "nullInt";
        this.activeSupplier = null;
    }

    private ConfigItem(
            int type,
            String key,
            boolean restartRequired,
            BooleanSupplier activeSupplier,
            Runnable runnable) {
        this.type = type;
        this.key = key;
        this.intKey = key != null ? (key + "Int") : "nullInt";
        this.restartRequired = restartRequired;
        this.activeSupplier = activeSupplier;
        this.enable = false;
        this.runnable = runnable;
    }

    public static ConfigItem module(String key, BooleanSupplier activeSupplier, Runnable initRunnable) {
        return module(key, false, activeSupplier, initRunnable);
    }

    public static ConfigItem module(
            String key, boolean restartRequired, BooleanSupplier activeSupplier, Runnable initRunnable) {
        return new ConfigItem(MODULE, key, restartRequired, activeSupplier, initRunnable);
    }

    public ConfigItem onDisable(Runnable disableAction) {
        this.disableAction = disableAction;
        return this;
    }

    public ConfigItem restartSnapshot(Supplier<Object> snapshotSupplier) {
        this.restartSnapshotSupplier = snapshotSupplier;
        return this;
    }

    public boolean hasDisableAction() {
        return disableAction != null;
    }

    public void invokeDisableAction() {
        if (disableAction != null) {
            disableAction.run();
        }
    }

    public Object readRestartSnapshot() {
        if (restartSnapshotSupplier != null) {
            return restartSnapshotSupplier.get();
        }
        if (type == SWITCH || type == MODULE) {
            return Boolean.valueOf(isEnable());
        }
        if (type == PICKER) {
            return Integer.valueOf(getIntValue());
        }
        return null;
    }

    public int getType() { return type; }
    public String getKey() { return key; }
    public String getValue() { return value; }

    public List<ConfigItem> getChildren() { return children; }

    public boolean hasNativeEquivalent() { return nativeTarget != null; }

    public NativeFeatureTarget getNativeTarget() { return nativeTarget; }

    public ConfigItem setNativeTarget(NativeFeatureTarget target) {
        this.nativeTarget = target;
        return this;
    }

    public ConfigItem supportedWhen(BooleanSupplier supportedSupplier, String unsupportedReasonKey) {
        this.supportedSupplier = supportedSupplier;
        this.unsupportedReasonKey = unsupportedReasonKey;
        return this;
    }

    public boolean isSupported() {
        return supportedSupplier == null || supportedSupplier.getAsBoolean();
    }

    public String getUnsupportedReasonKey() {
        return unsupportedReasonKey;
    }

    public ConfigItem lockedEnabledWhen(BooleanSupplier lockedEnabledSupplier, String reasonKey) {
        this.lockedEnabledSupplier = lockedEnabledSupplier;
        this.lockedEnabledReasonKey = reasonKey;
        return this;
    }

    public boolean isLockedEnabled() {
        return lockedEnabledSupplier != null && lockedEnabledSupplier.getAsBoolean();
    }

    public String getLockedEnabledReasonKey() {
        return lockedEnabledReasonKey;
    }

    public void syncEnableFromChildren() {
        if (children == null || type != EXPANDABLE_SWITCH) return;
        this.enable = getEnabledActiveSwitchChildCount() > 0;
    }

    public int getActiveSwitchChildCount() {
        if (children == null) return 0;
        int count = 0;
        for (ConfigItem child : children) {
            if (child != null && child.getType() == SWITCH && child.isSupported()) {
                count++;
            }
        }
        return count;
    }

    public int getEnabledActiveSwitchChildCount() {
        if (children == null) return 0;
        int count = 0;
        for (ConfigItem child : children) {
            if (child != null && child.getType() == SWITCH && child.isSupported() && child.isEnable()) {
                count++;
            }
        }
        return count;
    }

    public boolean hasAllSwitchChildrenNativeEquivalent() {
        if (children == null) return false;
        int switchCount = 0;
        for (ConfigItem child : children) {
            if (child != null && child.getType() == SWITCH) {
                switchCount++;
                if (!child.hasNativeEquivalent()) {
                    return false;
                }
            }
        }
        return switchCount > 0;
    }

    public NativeFeatureTarget getUnifiedNativeEquivalentChildrenTarget() {
        if (hasNativeEquivalent()) {
            return nativeTarget;
        }
        if (!hasAllSwitchChildrenNativeEquivalent() || children == null) {
            return null;
        }
        NativeFeatureTarget unified = null;
        for (ConfigItem child : children) {
            if (child == null) continue;
            NativeFeatureTarget childTarget = child.getNativeTarget();
            if (childTarget == null) {
                return null;
            }
            if (unified == null) {
                unified = childTarget;
            } else if (!NativeMutualExclusionEngine.sameNativeTarget(unified, childTarget)) {
                return null;
            }
        }
        return unified;
    }

    public boolean isEnable() {
        if (!isSupported()) {
            return false;
        }
        if (isLockedEnabled()) {
            return true;
        }
        if (activeSupplier != null) {
            return activeSupplier.getAsBoolean();
        }
        return enable;
    }

    public boolean isRestartRequired() { return restartRequired; }

    public void setEnable(boolean value) {
        if (isLockedEnabled() || activeSupplier != null) {
            return;
        }
        this.enable = value;
        ConfigPreferences.putBoolean(key, value);
    }

    public int getIntValue() {
        return ConfigPreferences.getInt(intKey);
    }

    public void setIntValue(int value) {
        ConfigPreferences.putInt(intKey, value);
    }

    public String getStringValue() {
        return ConfigPreferences.getString(key);
    }

    public void setStringValue(String value) {
        ConfigPreferences.putString(key, value != null ? value : "");
    }

    public boolean hasRunnable() {
        return runnable != null;
    }

    public void run() {
        if (ConfigManager.isTeleVipPaused()) return;
        if (runnable != null) runnable.run();
    }
}
