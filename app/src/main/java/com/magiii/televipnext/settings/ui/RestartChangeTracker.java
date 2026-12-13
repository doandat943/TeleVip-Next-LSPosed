package com.magiii.televipnext.settings.ui;

import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.features.ui.font.CustomFontConfig;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Tracks baseline values of {@link ConfigItem#isRestartRequired()} settings during a Settings
 * session so exiting Settings prompts to restart only when a restart-required setting changed.
 */
public final class RestartChangeTracker {

    private final Map<String, Object> baselineValues = new HashMap<>();

    public void captureBaseline(List<ConfigItem> items) {
        baselineValues.clear();
        recordItems(items);
    }

    public boolean hasPendingChanges(List<ConfigItem> items) {
        return countPendingChanges(items) > 0;
    }

    public int countPendingChanges(List<ConfigItem> items) {
        return countChangedItems(items);
    }

    private void recordItems(List<ConfigItem> items) {
        if (items == null) return;
        for (ConfigItem item : items) {
            if (item == null) continue;
            if (item.isRestartRequired() && item.getKey() != null) {
                Object val = readValue(item);
                if (val != null) {
                    baselineValues.put(item.getKey(), val);
                }
            }
            recordItems(item.getChildren());
        }
    }

    private int countChangedItems(List<ConfigItem> items) {
        if (items == null) return 0;
        int count = 0;
        for (ConfigItem item : items) {
            if (item == null) continue;
            if (item.isRestartRequired() && item.getKey() != null) {
                Object val = readValue(item);
                if (val != null && baselineValues.containsKey(item.getKey())
                        && !Objects.equals(baselineValues.get(item.getKey()), val)) {
                    count++;
                }
            }
            count += countChangedItems(item.getChildren());
        }
        return count;
    }

    private static Object readValue(ConfigItem item) {
        int type = item.getType();
        if (type == ConfigItem.SWITCH) {
            return Boolean.valueOf(item.isEnable());
        } else if (type == ConfigItem.TEXT) {
            if (Keys.CustomAppFont.equals(item.getKey())) {
                return CustomFontConfig.serialize(CustomFontConfig.load(null));
            }
            return Integer.valueOf(item.getIntValue());
        }
        return null;
    }
}
