package com.magiii.televipnext.core.config;

import com.magiii.televipnext.core.logging.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Central registry for live-refreshable TeleVip Next {@link FeatureSpec} descriptors.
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
