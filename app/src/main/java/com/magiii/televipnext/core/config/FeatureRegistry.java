package com.magiii.televipnext.core.config;

import com.magiii.televipnext.logging.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Central Single-Source-of-Truth registry for TeleVip Next {@link FeatureSpec} descriptors.
 * <p>
 * Preserves registration order and provides safe lookup, tab/section filtering, backup key
 * aggregation, hook initialization, and live UI refresh dispatch.
 */
public final class FeatureRegistry {

    private static final FeatureRegistry DEFAULT = new FeatureRegistry();

    private final Map<String, FeatureSpec> specs = new LinkedHashMap<>();

    public static FeatureRegistry getDefault() {
        return DEFAULT;
    }

    public synchronized FeatureSpec register(FeatureSpec spec) {
        if (spec == null) {
            throw new IllegalArgumentException("FeatureSpec cannot be null");
        }
        specs.put(spec.key, spec);
        return spec;
    }

    public synchronized FeatureSpec get(String key) {
        return key != null ? specs.get(key) : null;
    }

    public synchronized boolean contains(String key) {
        return key != null && specs.containsKey(key);
    }

    public synchronized int size() {
        return specs.size();
    }

    public synchronized List<FeatureSpec> all() {
        return Collections.unmodifiableList(new ArrayList<>(specs.values()));
    }

    public synchronized List<FeatureSpec> byTab(FeatureSpec.Tab tab) {
        if (tab == null) return Collections.emptyList();
        List<FeatureSpec> out = new ArrayList<>();
        for (FeatureSpec spec : specs.values()) {
            if (spec.tab == tab) {
                out.add(spec);
            }
        }
        return Collections.unmodifiableList(out);
    }

    public synchronized List<FeatureSpec> bySection(String sectionKey) {
        if (sectionKey == null) return Collections.emptyList();
        List<FeatureSpec> out = new ArrayList<>();
        for (FeatureSpec spec : specs.values()) {
            if (sectionKey.equals(spec.sectionKey)) {
                out.add(spec);
            }
        }
        return Collections.unmodifiableList(out);
    }

    public synchronized Map<String, FeatureSpec.ExtraBackupKey> collectBackupKeys() {
        Map<String, FeatureSpec.ExtraBackupKey> out = new LinkedHashMap<>();
        for (FeatureSpec spec : specs.values()) {
            out.putAll(spec.collectAllBackupKeys());
        }
        return Collections.unmodifiableMap(out);
    }

    public void initAllHooks() {
        List<FeatureSpec> snapshot = all();
        for (FeatureSpec spec : snapshot) {
            if (spec.hookInitializer != null) {
                try {
                    spec.hookInitializer.run();
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        }
    }

    public boolean refreshLiveUi(String key) {
        FeatureSpec spec = get(key);
        if (spec == null || spec.liveUiRefresher == null) return false;
        try {
            spec.liveUiRefresher.run();
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    public void refreshAllLiveUi() {
        List<FeatureSpec> snapshot = all();
        for (FeatureSpec spec : snapshot) {
            if (spec.liveUiRefresher != null) {
                try {
                    spec.liveUiRefresher.run();
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        }
    }

    public synchronized void clear() {
        specs.clear();
    }
}
