package com.magiii.televipnext.core.config;

import java.util.List;

/**
 * Pure core preference/hook descriptor backing a TeleVip Next feature toggle, choice picker,
 * sheet-configured module, or expandable switch group.
 *
 * <p>Contains zero UI layout markers (section headers, dividers, and footnotes live exclusively in
 * {@code SettingsScreenSchema}).
 */
public class ConfigItem {

    public static final int SWITCH = 1,
            PICKER = 2,
            SHEET = 3,
            EXPANDABLE_SWITCH = 4;

    private final int type;
    private final String key;
    private final String intKey;
    private String value;
    private boolean restartRequired;
    private volatile boolean enable;
    private Runnable runnable;
    private List<ConfigItem> children;
    private NativeFeatureTarget nativeTarget;

    public ConfigItem(int type, String key, String value, boolean enable, Runnable runnable) {
        this.type = type;
        this.key = key;
        this.intKey = key != null ? (key + "Int") : "nullInt";
        this.value = value;
        this.enable = enable;
        this.runnable = runnable;
    }

    public ConfigItem(int type, String key, boolean restartRequired, boolean enable, Runnable runnable) {
        this.type = type;
        this.key = key;
        this.intKey = key != null ? (key + "Int") : "nullInt";
        this.restartRequired = restartRequired;
        this.enable = enable;
        this.runnable = runnable;
    }

    public ConfigItem(int type, String key, boolean enable, Runnable runnable) {
        this.type = type;
        this.key = key;
        this.intKey = key != null ? (key + "Int") : "nullInt";
        this.enable = enable;
        this.runnable = runnable;
    }

    public ConfigItem(int type, String key, List<ConfigItem> children) {
        this.type = type;
        this.key = key;
        this.intKey = key != null ? (key + "Int") : "nullInt";
        this.children = children;
        syncEnableFromChildren();
    }

    public ConfigItem(int type, String key) {
        this.type = type;
        this.key = key;
        this.intKey = key != null ? (key + "Int") : "nullInt";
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

    public void syncEnableFromChildren() {
        if (children == null || type != EXPANDABLE_SWITCH) return;
        this.enable = getEnabledActiveSwitchChildCount() > 0;
    }

    public int getActiveSwitchChildCount() {
        if (children == null) return 0;
        int count = 0;
        for (ConfigItem child : children) {
            if (child != null && child.getType() == SWITCH) {
                count++;
            }
        }
        return count;
    }

    public int getEnabledActiveSwitchChildCount() {
        if (children == null) return 0;
        int count = 0;
        for (ConfigItem child : children) {
            if (child != null && child.getType() == SWITCH && child.isEnable()) {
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
        return enable;
    }

    public boolean isRestartRequired() { return restartRequired; }

    public void setEnable(boolean value) {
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
